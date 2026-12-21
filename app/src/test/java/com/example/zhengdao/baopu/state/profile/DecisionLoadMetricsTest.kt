// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百三十二批 · 决策负载度量判据测试（R1–R5 ＋ 参考批次同批接/不接对照 ＋ 健康带边界）。
package com.example.zhengdao.baopu.state.profile

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class DecisionLoadMetricsTest {

    private val now = ProfileFixtures.NOW

    private fun fresh(): UserValues = ProfileFixtures.values(observedAtMs = now)

    private fun stale(): UserValues = ProfileFixtures.values(observedAtMs = now - 40L * UserValues.DAY_MS)

    private fun conflictValues(): UserValues = ProfileFixtures.values(
        observedAtMs = now,
        conflict = UserValueConflict(UserValueAxis.FAMILY, listOf("陪家人", "拼事业")),
    )

    private fun cards(vararg items: CardTask): List<CardTask> = items.toList()

    private fun normal(perScene: Int = 0, perDay: Int = 0): CardTask =
        CardTask(CardKind.NORMAL, SceneCounters(perScene, perDay))

    private fun promo(): CardTask = CardTask(CardKind.PROMO)

    /** 同一批参考请求：8 条 / 2 场 / 16 张候选卡，覆盖弹、忍、不弹（含 Skip 不进分母）。 */
    private fun referenceBatch(): List<DecisionTask> = listOf(
        DecisionTask("r1", "S1", now, fresh(), UserState(), cards(normal(), normal())),
        DecisionTask("r2", "S1", now, fresh(), UserState(pressure = UserPressure.HIGH), cards(normal(), normal())),
        DecisionTask("r3", "S1", now, fresh(), UserState(), cards(promo(), normal())),
        DecisionTask("r4", "S1", now, stale(), UserState(), cards(normal(), normal())),
        DecisionTask("r5", "S2", now, conflictValues(), UserState(), cards(normal(), normal())),
        DecisionTask("r6", "S2", now, fresh(), UserState(), cards(normal(), normal(perScene = 2))),
        DecisionTask("r7", "S2", now, fresh(), UserState(), cards(normal(), normal(perDay = 5))),
        DecisionTask("r8", "S2", now, fresh(), UserState(), cards(normal(), normal())),
    )

    private fun show(): CardOutcome = CardOutcome.Show("按显式权重项 家庭 3 提示", "现在")

    private fun hold(): CardOutcome = CardOutcome.Hold("高压：此刻不打扰", "压力回落后")

    private fun skip(): CardOutcome = CardOutcome.Skip("促销卡不弹", "不适用")

    private fun sample(
        id: String = "q1",
        scene: String = "S1",
        link: ProfileLink = ProfileLink.ON,
        rounds: List<DecisionRoundSample> = listOf(DecisionRoundSample(1, 0, listOf(show()))),
    ): DecisionRequestSample = DecisionRequestSample(id, scene, now, link, rounds)

    private data class CardTask(val card: CardKind, val counters: SceneCounters = SceneCounters(0, 0))

    private data class DecisionTask(
        val requestId: String,
        val sceneId: String,
        val atMs: Long,
        val values: UserValues,
        val state: UserState = UserState(),
        val cards: List<CardTask>,
    )

    /** 同一批请求跑一遍：OFF＝不接画像（逐卡一轮、每轮重推 1 次）；ON＝接画像（一轮、权重直给）。 */
    private fun runBatch(tasks: List<DecisionTask>, link: ProfileLink): List<DecisionRequestSample> =
        tasks.map { task -> if (link == ProfileLink.ON) runOn(task) else runOff(task) }

    private fun runOn(task: DecisionTask): DecisionRequestSample {
        val outcomes = task.cards.map { cardTask ->
            CardDecision.decide(
                CardDecisionInput(cardTask.card, task.values, task.state, cardTask.counters),
                task.atMs,
            )
        }
        return DecisionRequestSample(
            requestId = task.requestId,
            sceneId = task.sceneId,
            atMs = task.atMs,
            profileLink = ProfileLink.ON,
            rounds = listOf(DecisionRoundSample(roundNo = 1, redundantInference = 0, cardOutcomes = outcomes)),
        )
    }

    private fun runOff(task: DecisionTask): DecisionRequestSample {
        val rounds = task.cards.mapIndexed { index, cardTask ->
            val inferred = reInferPreference(task.atMs)
            val outcome = CardDecision.decide(
                CardDecisionInput(cardTask.card, inferred, UserState(), SceneCounters(0, 0)),
                task.atMs,
            )
            DecisionRoundSample(roundNo = index + 1, redundantInference = 1, cardOutcomes = listOf(outcome))
        }
        return DecisionRequestSample(
            requestId = task.requestId,
            sceneId = task.sceneId,
            atMs = task.atMs,
            profileLink = ProfileLink.OFF,
            rounds = rounds,
        )
    }

    /** 不接画像时的「重新推断用户偏好」：冷启动全轴低档、新鲜、无冲突（每轮计 1 次推断）。 */
    private fun reInferPreference(nowMs: Long): UserValues = UserValues(
        userWeights = UserValueAxis.entries.map { axis -> UserValueWeight(axis, UserValueWeight.MIN_LEVEL) },
        observedAtMs = nowMs,
        conflict = null,
    )

    private fun stripComments(source: String): String {
        val noBlock = source.replace(Regex("/\\*[\\s\\S]*?\\*/"), " ")
        return noBlock.lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }
    }

    @Test
    fun `R1_三读数各有定义口径取数点_缺一项即红`() {
        val findings = DecisionLoadMetrics.specFindings()
        assertTrue("口径卡不应有红：${findings.map { it.line() }}", findings.isEmpty())
        assertEquals(
            listOf("decisionRounds", "redundantInference", "suppressedPops"),
            DecisionLoadMetrics.SPECS.map { it.key },
        )
        DecisionLoadMetrics.SPECS.forEach { spec ->
            assertTrue("${spec.key} 缺定义", spec.definition.isNotBlank())
            assertTrue("${spec.key} 缺口径", spec.caliber.isNotBlank())
            assertTrue("${spec.key} 缺取数点", spec.samplingPoint.isNotBlank() && spec.samplingPoint.contains(".kt"))
            assertTrue("${spec.key} 缺单位", spec.unit.isNotBlank())
        }
        val broken = DecisionLoadMetrics.SPECS.mapIndexed { i, s ->
            if (i == 1) s.copy(samplingPoint = "") else s
        }
        assertTrue(
            "取数点缺失必须红",
            DecisionLoadMetrics.specFindings(broken).any {
                it.code == DecisionLoadMetrics.R1_SPEC_MISSING && it.why.contains("redundantInference.samplingPoint")
            },
        )
        val missing = DecisionLoadMetrics.SPECS.filter { it.key != DecisionLoadMetrics.KEY_SUPPRESSED_POPS }
        assertTrue(
            "整条读数缺失必须红",
            DecisionLoadMetrics.specFindings(missing).any {
                it.code == DecisionLoadMetrics.R1_SPEC_MISSING && it.why.contains("suppressedPops")
            },
        )
    }

    @Test
    fun `参考批次_同批请求接不接各跑一遍_三读数与归因精确`() {
        val batch = referenceBatch()
        val off = runBatch(batch, ProfileLink.OFF)
        val on = runBatch(batch, ProfileLink.ON)

        val onReading = DecisionLoadMetrics.aggregate(on)
        assertEquals(8, onReading.requests)
        assertEquals(8, onReading.decisionRoundsTotal)
        assertEquals("1/1", onReading.decisionRoundsPerRequest?.text())
        assertEquals(0, onReading.redundantInferenceTotal)
        assertEquals("0/1", onReading.redundantInferencePerRequest?.text())
        assertEquals(6, onReading.holds)
        assertEquals(7, onReading.shows)
        assertEquals(3, onReading.skips)
        assertEquals("6/13", onReading.suppressedPops?.text())
        assertEquals(SuppressedPopBand.HEALTHY, onReading.suppressedPopsBand)

        val offReading = DecisionLoadMetrics.aggregate(off)
        assertEquals(8, offReading.requests)
        assertEquals(16, offReading.decisionRoundsTotal)
        assertEquals("2/1", offReading.decisionRoundsPerRequest?.text())
        assertEquals(16, offReading.redundantInferenceTotal)
        assertEquals("2/1", offReading.redundantInferencePerRequest?.text())
        assertEquals(0, offReading.holds)
        assertEquals(15, offReading.shows)
        assertEquals(1, offReading.skips)
        assertEquals("0/1", offReading.suppressedPops?.text())
        assertEquals(SuppressedPopBand.MISWIRED_LOW, offReading.suppressedPopsBand)

        on.zip(batch).forEach { (s, task) ->
            assertEquals(1, s.decisionRounds)
            assertEquals(0, s.redundantInference)
            assertEquals(task.cards.size, s.cardOutcomes.size)
        }
        off.zip(batch).forEach { (s, task) ->
            assertEquals(task.cards.size, s.decisionRounds)
            assertEquals(task.cards.size, s.redundantInference)
            assertEquals(task.cards.size, s.cardOutcomes.size)
        }

        val cmp = DecisionLoadMetrics.compare(off, on)
        assertTrue("同批同模式才可归因", cmp.attributable)
        assertTrue(cmp.sameRequestSet)
        assertTrue(cmp.modesValid)
        assertEquals((1..8).map { "r$it" }, cmp.requestIds)
        assertTrue(cmp.verdict().contains("可归因"))
        assertTrue(cmp.verdict().contains("8 条"))
        assertEquals(-8, cmp.decisionRoundsDelta)
        assertEquals("-1/1", cmp.decisionRoundsPerRequestDelta?.text())
        assertEquals(-16, cmp.redundantInferenceDelta)
        assertEquals("-2/1", cmp.redundantInferencePerRequestDelta?.text())
        assertEquals("6/13", cmp.suppressedPopsDelta?.text())
        val lines = cmp.evidenceLines()
        assertEquals(4, lines.size)
        assertTrue(lines[0].startsWith("decisionRounds｜"))
        assertTrue(lines[1].startsWith("redundantInference｜"))
        assertTrue(lines[2].startsWith("suppressedPops｜"))
        assertTrue(lines[2].contains("接歪了（<10%）"))
        assertTrue(lines[2].contains("健康（20%–60%）"))
        assertTrue(lines[3].contains("可归因"))
    }

    @Test
    fun `每场与每日读数_精确分数_空窗口无样本`() {
        val on = runBatch(referenceBatch(), ProfileLink.ON)
        val s1 = DecisionLoadMetrics.byScene(on, "S1")
        assertEquals(4, s1.requests)
        assertEquals(4, s1.decisionRoundsTotal)
        assertEquals("1/1", s1.decisionRoundsPerRequest?.text())
        assertEquals(0, s1.redundantInferenceTotal)
        assertEquals(4, s1.holds)
        assertEquals(3, s1.shows)
        assertEquals(1, s1.skips)
        assertEquals("4/7", s1.suppressedPops?.text())
        assertEquals(SuppressedPopBand.HEALTHY, s1.suppressedPopsBand)

        val s2 = DecisionLoadMetrics.byScene(on, "S2")
        assertEquals(4, s2.requests)
        assertEquals(2, s2.holds)
        assertEquals(4, s2.shows)
        assertEquals(2, s2.skips)
        assertEquals("1/3", s2.suppressedPops?.text())
        assertEquals(SuppressedPopBand.HEALTHY, s2.suppressedPopsBand)

        val day = DecisionLoadMetrics.byDay(on, DecisionLoadMetrics.dayOf(now))
        assertEquals(8, day.requests)
        assertEquals("6/13", day.suppressedPops?.text())
        assertEquals(SuppressedPopBand.HEALTHY, day.suppressedPopsBand)

        val empty = DecisionLoadMetrics.byDay(on, DecisionLoadMetrics.dayOf(now) + 1L)
        assertEquals(0, empty.requests)
        assertNull(empty.decisionRoundsPerRequest)
        assertNull(empty.redundantInferencePerRequest)
        assertNull(empty.suppressedPops)
        assertEquals(SuppressedPopBand.NO_SAMPLE, empty.suppressedPopsBand)
        assertEquals(SuppressedPopBand.NO_SAMPLE, DecisionLoadMetrics.aggregate(emptyList()).suppressedPopsBand)
    }

    @Test
    fun `R3_弹卡抑制率健康带_低于10或高于90判接歪了`() {
        assertEquals(SuppressedPopBand.NO_SAMPLE, SuppressedPopBand.of(0, 0))
        assertEquals(SuppressedPopBand.MISWIRED_LOW, SuppressedPopBand.of(9, 100))
        assertEquals(SuppressedPopBand.LOW, SuppressedPopBand.of(10, 100))
        assertEquals(SuppressedPopBand.LOW, SuppressedPopBand.of(19, 100))
        assertEquals(SuppressedPopBand.HEALTHY, SuppressedPopBand.of(20, 100))
        assertEquals(SuppressedPopBand.HEALTHY, SuppressedPopBand.of(60, 100))
        assertEquals(SuppressedPopBand.HIGH, SuppressedPopBand.of(61, 100))
        assertEquals(SuppressedPopBand.HIGH, SuppressedPopBand.of(90, 100))
        assertEquals(SuppressedPopBand.MISWIRED_HIGH, SuppressedPopBand.of(91, 100))
        assertTrue(SuppressedPopBand.MISWIRED_LOW.label.contains("接歪了"))
        assertTrue(SuppressedPopBand.MISWIRED_HIGH.label.contains("接歪了"))
        assertTrue(SuppressedPopBand.HEALTHY.label.contains("20%–60%"))
        assertEquals("6/13", ExactFraction.of(6, 13).text())
        assertEquals(SuppressedPopBand.HEALTHY, SuppressedPopBand.of(6, 13))
    }

    @Test
    fun `Skip不进分母_弹忍比例另计_分数精确不估算`() {
        val one = sample(
            rounds = listOf(
                DecisionRoundSample(1, 0, listOf(show(), hold(), skip(), skip())),
                DecisionRoundSample(2, 1, listOf(hold())),
            ),
        )
        val reading = DecisionLoadMetrics.aggregate(listOf(one))
        assertEquals(1, reading.requests)
        assertEquals(2, reading.decisionRoundsTotal)
        assertEquals(1, reading.redundantInferenceTotal)
        assertEquals(2, reading.holds)
        assertEquals(1, reading.shows)
        assertEquals(2, reading.skips)
        assertEquals("2/3", reading.suppressedPops?.text())
        assertEquals("2/1", reading.decisionRoundsPerRequest?.text())
        assertEquals("1/1", reading.redundantInferencePerRequest?.text())
        assertFalse("读数行不许写估算字样", reading.line().contains("约"))
        assertTrue(reading.line().contains("2/3"))
        assertEquals("1/1", ExactFraction.of(16, 16).text())
        assertEquals("2/1", ExactFraction.of(16, 8).text())
        assertEquals("0/1", ExactFraction.of(0, 15).text())
        assertEquals("-1/1", (ExactFraction.of(1, 1) - ExactFraction.of(2, 1)).text())
        var threw = false
        try {
            DecisionRoundSample(1, -1, emptyList())
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue("负重复推断必须拒", threw)
        threw = false
        try {
            DecisionRequestSample(
                "q", "S", now, ProfileLink.ON,
                listOf(DecisionRoundSample(2, 0, emptyList())),
            )
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue("轮次必须从 1 连续", threw)
    }

    @Test
    fun `R2_归因必须同批同模式_缺对照或请求集不一致不给归因`() {
        val off = runBatch(referenceBatch(), ProfileLink.OFF)
        val on = runBatch(referenceBatch(), ProfileLink.ON)

        val missing = DecisionLoadMetrics.compare(off, on.dropLast(1))
        assertFalse("少一条请求不算同批", missing.sameRequestSet)
        assertFalse(missing.attributable)
        assertEquals(listOf("r8"), missing.missingIds)
        assertTrue(missing.verdict().contains("不可归因"))
        assertTrue(missing.verdict().contains("请求集不一致"))

        val extra = DecisionLoadMetrics.compare(off, on + sample(id = "r9", link = ProfileLink.ON))
        assertFalse(extra.sameRequestSet)
        assertFalse(extra.attributable)
        assertEquals(listOf("r9"), extra.extraIds)

        val wrongMode = DecisionLoadMetrics.compare(off, off)
        assertFalse("两侧都 OFF 模式不对", wrongMode.modesValid)
        assertFalse(wrongMode.attributable)
        assertTrue(wrongMode.verdict().contains("OFF"))

        val noBaseline = DecisionLoadMetrics.compare(emptyList(), on)
        assertFalse(noBaseline.attributable)
        assertTrue(noBaseline.verdict().contains("为空"))

        val dup = DecisionLoadMetrics.compare(off + off.first(), on)
        assertFalse("重复 requestId 不算同批", dup.sameRequestSet)
        assertFalse(dup.attributable)
    }

    @Test
    fun `R5_不做综合评分_新文件无公开顶层声明`() {
        val raw = SrcRoots.find(
            "app/src/main/java/com/example/zhengdao/baopu/state/profile/DecisionLoadMetrics.kt",
        ).readText()
        val code = stripComments(raw)
        listOf("score", "总分", "加权", "综合评分", "efficiency").forEach { tok ->
            assertFalse("生产代码不许出现 $tok", code.contains(tok))
        }
        val publicTop = Regex(
            """^(?!(?:internal|private)\b)(?:data\s+|enum\s+|sealed\s+|abstract\s+|open\s+)?(?:class|object|interface|fun|val|var|const)\b""",
            RegexOption.MULTILINE,
        ).findAll(code).map { it.value }.toList()
        assertTrue("顶层声明一律 internal/private：$publicTop", publicTop.isEmpty())
        val line = DecisionLoadMetrics.line()
        assertFalse(line.contains("综合评分") || line.contains("总分") || line.contains("score"))
        assertTrue(line.contains("不设综合效率评分"))
        assertTrue(line.contains("decisionRounds"))
        assertTrue(line.contains("redundantInference"))
        assertTrue(line.contains("suppressedPops"))
        assertTrue(line.contains("20%–60%"))
        assertTrue(line.contains("接歪了"))
        assertTrue(line.contains("同一批"))
    }
}