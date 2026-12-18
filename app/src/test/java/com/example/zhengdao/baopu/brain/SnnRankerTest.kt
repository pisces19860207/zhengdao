// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百三十三批 · 类脑排序器行为用例（判据①–⑥＋追加边界）。
package com.example.zhengdao.baopu.brain

import com.example.zhengdao.baopu.state.profile.CardDecision
import com.example.zhengdao.baopu.state.profile.CardDecisionInput
import com.example.zhengdao.baopu.state.profile.CardKind
import com.example.zhengdao.baopu.state.profile.CardOutcome
import com.example.zhengdao.baopu.state.profile.LeftPhaseBridge
import com.example.zhengdao.baopu.state.profile.MediatorProfileBridge
import com.example.zhengdao.baopu.state.profile.RightChancellorBridge
import com.example.zhengdao.baopu.state.profile.SceneCounters
import com.example.zhengdao.baopu.state.profile.UserMood
import com.example.zhengdao.baopu.state.profile.UserPressure
import com.example.zhengdao.baopu.state.profile.UserState
import com.example.zhengdao.baopu.state.profile.UserValueAxis
import com.example.zhengdao.baopu.state.profile.UserValueConflict
import com.example.zhengdao.baopu.state.profile.UserValueWeight
import com.example.zhengdao.baopu.state.profile.UserValues
import com.example.zhengdao.baopu.state.profile.UserTimeBudget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SnnRankerTest {

    private val scene = RankScene(valueTier = 2, stateTier = 1)

    private fun candidate(id: String, relevance: Int, urgency: Int, rule: Int) =
        RankCandidate(id, relevance, urgency, rule)

    // ── ① 开关默认开；关 ⇒ 原样返回（逐字节一致） ─────────────────────────────
    @Test
    fun `开关默认开_关时原样返回不增删不改序`() {
        assertTrue("默认必须开", SnnRankSwitch.ENABLED_DEFAULT)
        val input = listOf(
            candidate("b", 3, 2, 3),
            candidate("a", 1, 0, 1),
            candidate("c", 2, 1, 2),
        )
        val off = SnnRanker.rank(input, scene, enabled = false)
        assertFalse("关时 enabled=false", off.enabled)
        assertEquals("关时必须原样返回", input.map { it.id }, off.ids())
        assertFalse("关时 changed=false", off.changed)
        assertTrue("关时理由为空（逐字节一致）", off.ordered.all { it.reason.isEmpty() })
        assertEquals("关时 rankIds 原样", input.map { it.id }, SnnRanker.rankIds(input, scene, enabled = false))
    }

    // ── ② 同集合断言：输入集合 = 输出集合 ────────────────────────────────────
    @Test
    fun `同集合_开与关都不增不删且重复id按多重集对账`() {
        val input = listOf(
            candidate("x", 0, 0, 0),
            candidate("y", 3, 3, 3),
            candidate("z", 1, 2, 1),
            candidate("x", 2, 1, 2),
        )
        val on = SnnRanker.rank(input, scene, enabled = true)
        assertEquals("候选数不变", input.size, on.ordered.size)
        assertEquals("多重集不变", input.map { it.id }.sorted(), on.ids().sorted())
        assertTrue("enabled 标记为真", on.enabled)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `同集合断言_多一个少一个当场红`() {
        val input = listOf(candidate("a", 1, 1, 1))
        SnnRanker.requireSameSet(
            input,
            listOf(RankedCandidate(candidate("b", 1, 1, 1), RankFiring(0, 0), 0, "")),
        )
    }

    @Test
    fun `档位越界当场红`() {
        val bad = runCatching { candidate("a", 4, 0, 0) }.exceptionOrNull()
        assertNotNull("相关度档越界必须红", bad)
        assertTrue(bad is IllegalArgumentException)
        val badScene = runCatching { RankScene(0, -1) }.exceptionOrNull()
        assertTrue("上下文档越界必须红", badScene is IllegalArgumentException)
    }

    // ── ③ 稳定排序：同分按原序 ───────────────────────────────────────────────
    @Test
    fun `稳定排序_同档候选保持原序`() {
        val input = listOf(
            candidate("one", 2, 1, 1),
            candidate("two", 2, 1, 1),
            candidate("three", 2, 1, 1),
        )
        val out = SnnRanker.rank(input, scene, enabled = true)
        assertEquals("同档必须保持原序", listOf("one", "two", "three"), out.ids())
        assertFalse("未变序", out.changed)
    }

    // ── ④ 确定性：同输入两次排序逐位一致 ───────────────────────────────────
    @Test
    fun `确定性_同输入两次排序逐位一致`() {
        val input = listOf(
            candidate("a", 3, 0, 3),
            candidate("b", 2, 3, 2),
            candidate("c", 1, 1, 1),
            candidate("d", 3, 2, 2),
        )
        val first = SnnRanker.rank(input, scene, enabled = true)
        val second = SnnRanker.rank(input, scene, enabled = true)
        assertEquals("两次结果逐位一致", first.toString(), second.toString())
        assertEquals("ids 逐位一致", first.ids(), second.ids())
    }

    // ── ⑤ 可解释：每项给理由，只给档不给权重数值 ─────────────────────────────
    @Test
    fun `可解释_每项附放电特征档且无权重数值`() {
        val input = (0..3).map { i -> candidate("c$i", (i + 1) % 4, (3 - i) % 4, i) }
        val out = SnnRanker.rank(input, scene, enabled = true)
        for (item in out.ordered) {
            assertTrue("理由必须列出放电档：${item.reason}", item.reason.contains("放电档="))
            assertTrue("理由必须列出适应档：${item.reason}", item.reason.contains("适应档="))
            assertFalse("已作废的兴奋档不得再出现在理由：${item.reason}", item.reason.contains("兴奋档"))
            assertFalse("不许出现权重数值字样：${item.reason}", item.reason.contains("权重"))
            assertFalse("不许出现百分号：${item.reason}", item.reason.contains("%"))
            assertFalse("不许出现小数权重：${item.reason}", Regex("\\d+\\.\\d+").containsMatchIn(item.reason))
            assertTrue(
                "档位必须落在 0..3：${item.firing}",
                item.firing.turgorTier in 0..3 && item.firing.adaptTier in 0..3,
            )
        }
        val fired = out.ordered.first()
        assertTrue(
            "被提前项写「被提前」，未提前写「未提前」：${fired.reason}",
            fired.reason.startsWith("被提前") || fired.reason.startsWith("未提前"),
        )
    }

    // ── ⑥ 与规则对拍一致率 ≥80% ─────────────────────────────────────────────
    private data class AgreementCase(
        val scene: RankScene,
        val candidates: List<RankCandidate>,
    )

    private val fixtures: List<AgreementCase> = listOf(
        AgreementCase(
            RankScene(3, 3),
            listOf(
                candidate("a", 3, 2, 3),
                candidate("b", 2, 1, 2),
                candidate("c", 1, 0, 1),
                candidate("d", 0, 0, 0),
            ),
        ),
        AgreementCase(
            RankScene(2, 1),
            listOf(
                candidate("a", 0, 0, 0),
                candidate("b", 3, 3, 3),
                candidate("c", 1, 1, 1),
                candidate("d", 2, 2, 2),
            ),
        ),
        AgreementCase(
            RankScene(1, 2),
            listOf(
                candidate("a", 3, 0, 3),
                candidate("b", 0, 3, 0),
                candidate("c", 2, 1, 2),
                candidate("d", 1, 2, 1),
            ),
        ),
        AgreementCase(
            RankScene(3, 0),
            listOf(
                candidate("a", 3, 3, 1),
                candidate("b", 3, 2, 3),
                candidate("c", 0, 0, 0),
            ),
        ),
        AgreementCase(
            RankScene(0, 3),
            listOf(
                candidate("a", 0, 0, 0),
                candidate("b", 2, 0, 2),
                candidate("c", 3, 0, 3),
                candidate("d", 1, 0, 1),
            ),
        ),
        AgreementCase(
            RankScene(2, 2),
            listOf(
                candidate("a", 1, 3, 2),
                candidate("b", 1, 1, 1),
                candidate("c", 3, 2, 3),
                candidate("d", 0, 0, 0),
            ),
        ),
    )

    private fun ruleOrder(case: AgreementCase): List<String> =
        case.candidates
            .sortedWith(
                compareByDescending<RankCandidate> { it.ruleTier }
                    .thenByDescending { it.relevanceTier }
                    .thenBy { it.urgencyTier },
            )
            .map { it.id }

    @Test
    fun `一致率_与规则排序对拍不低于80百分比`() {
        val rates = fixtures.map { case ->
            val rule = ruleOrder(case)
            val snn = SnnRanker.rankIds(case.candidates, case.scene, enabled = true)
            assertEquals("同集合", rule.sorted(), snn.sorted())
            RankAgreement.concordance(rule, snn) ?: 0.0
        }
        val avg = rates.average()
        println("SNN-RANK agreement per-case=$rates avg=" + String.format(java.util.Locale.ROOT, "%.4f", avg))
        fixtures.forEachIndexed { i, case ->
            val rule = ruleOrder(case)
            val snn = SnnRanker.rank(case.candidates, case.scene, enabled = true)
            println("SNN-RANK case$i rule=$rule snn=${snn.ids()} reason=" + snn.ordered.joinToString("; ") {
                "${it.candidate.id}:" + SnnRanker.stimulusTier(it.candidate, case.scene) + "/" +
                    "t${it.firing.turgorTier}d${it.firing.adaptTier}"
            })
        }
        assertTrue("一致率必须 ≥0.80，实为 $avg（各例 $rates）", avg >= 0.80)
    }

    // ── ⑥附：1400 排序键＝放电档降序 → 适应档降序 → 原序（兴奋度档已作废移除） ──
    @Test
    fun `排序键_比较器按放电档降序再适应档降序_同档按原序`() {
        fun item(id: String, turgor: Int, adapt: Int, index: Int) = RankedCandidate(
            candidate(id, 0, 0, 0),
            RankFiring(turgor, adapt),
            index,
            "",
        )
        val input = listOf(
            item("a", 2, 1, 0),
            item("b", 2, 3, 1),
            item("c", 3, 0, 2),
            item("d", 2, 3, 3),
            item("e", 1, 3, 4),
        )
        assertEquals(
            "放电档降序→同放电档按适应档降序→同两档按原序",
            listOf("c", "b", "d", "a", "e"),
            input.sortedWith(SnnRanker.RANK_ORDER).map { it.candidate.id },
        )
    }

    @Test
    fun `排序键_实测排序与明示比较器一致且同档保持原序`() {
        var sameBoth = 0
        var adaptDecided = 0
        for (case in fixtures) {
            val out = SnnRanker.rank(case.candidates, case.scene, enabled = true)
            val expected = case.candidates.mapIndexed { index, c ->
                Triple(c, SnnRanker.firingOf(c, case.scene), index)
            }.sortedWith(
                compareByDescending<Triple<RankCandidate, RankFiring, Int>> { it.second.turgorTier }
                    .thenByDescending { it.second.adaptTier }
                    .thenBy { it.third },
            ).map { it.first.id }
            assertEquals("排序必须等价于 放电档降序→适应档降序→原序：$case", expected, out.ids())
            val ordered = out.ordered
            for (i in 0 until ordered.size - 1) {
                val a = ordered[i]
                val b = ordered[i + 1]
                assertTrue("放电档不得升序", a.firing.turgorTier >= b.firing.turgorTier)
                if (a.firing.turgorTier == b.firing.turgorTier) {
                    assertTrue("同放电档时适应档不得升序", a.firing.adaptTier >= b.firing.adaptTier)
                    if (a.firing.adaptTier == b.firing.adaptTier) {
                        assertTrue("同两档时必须保持原序", a.originalIndex < b.originalIndex)
                        sameBoth += 1
                    } else {
                        adaptDecided += 1
                    }
                }
            }
        }
        println("SNN-RANK order-key adaptDecided=$adaptDecided sameBoth=$sameBoth")
        assertTrue("至少要有同放电档同适应档的稳定原序对（否则稳定键没测到）", sameBoth > 0)
    }

    @Test
    fun `成对一致率边界_空对返回null且异集拒收`() {
        assertEquals(null, RankAgreement.concordance(listOf("a"), listOf("a")))
        val bad = runCatching { RankAgreement.concordance(listOf("a", "b"), listOf("a", "c")) }
        assertTrue("异集必须拒收", bad.isFailure)
        assertEquals(1.0, RankAgreement.concordance(listOf("a", "b"), listOf("a", "b"))!!, 0.0)
        assertEquals(0.0, RankAgreement.concordance(listOf("a", "b"), listOf("b", "a"))!!, 0.0)
    }

    // ── 追加①：人格 values/states 走档位映射表，不塞连续值 ──────────────────
    @Test
    fun `人格档位映射表_逐档取值固定`() {
        assertEquals("values=0,1,2,3|pressure=0,1,3|mood=0,1,2|budget=0,1,2", PersonaTierMap.tableSnapshot())
        assertEquals(1, PersonaTierMap.valueTier(1))
        assertEquals(2, PersonaTierMap.valueTier(2))
        assertEquals(3, PersonaTierMap.valueTier(3))
        assertEquals("高压映射 3 档", 3, PersonaTierMap.stateTier(2, 0, 0))
        assertEquals("时间预算 NONE 映射 2 档", 2, PersonaTierMap.stateTier(0, 0, 2))
        assertEquals("三轴取最高档", 3, PersonaTierMap.stateTier(2, 2, 2))
        assertTrue("values 档 0 必须拒收", runCatching { PersonaTierMap.valueTier(0) }.isFailure)
        assertTrue("states 枚举序越界必须拒收", runCatching { PersonaTierMap.stateTier(3, 0, 0) }.isFailure)
    }

    @Test
    fun `映射表驱动上下文档位_可复算`() {
        val values = sampleValues()
        val state = UserState(pressure = UserPressure.HIGH, mood = UserMood.TIRED, timeBudget = UserTimeBudget.TIGHT)
        assertEquals(3, PersonaTierMap.valueTier(values.top().level))
        assertEquals(3, PersonaTierMap.stateTier(state.pressure.ordinal, state.mood.ordinal, state.timeBudget.ordinal))
        val a = candidate("a", 2, 1, 2)
        val b = candidate("b", 1, 0, 1)
        val s = RankScene(3, 3)
        val first = SnnRanker.rank(listOf(a, b), s, enabled = true)
        val second = SnnRanker.rank(listOf(a, b), s, enabled = true)
        assertEquals(first.toString(), second.toString())
    }

    // ── 追加②：弹卡三信号在 why 里分列（开关开时） ───────────────────────────
    @Test
    fun `弹卡三信号分列_各自带标签且不合并成单一分数`() {
        val conflict = UserValueConflict(UserValueAxis.FAMILY, listOf("先顾家", "先顾事业"))
        val input = CardDecisionInput(
            CardKind.NORMAL,
            sampleValues(conflict = conflict),
            UserState(pressure = UserPressure.HIGH),
            SceneCounters(0, 0),
        )
        val out = CardDecision.decide(input, FIXED_NOW, enabled = true)
        val why = out.why
        assertTrue("必须有 values冲突 段：$why", why.contains("values冲突：未决（家庭）"))
        assertTrue("必须有 state高压 段：$why", why.contains("state高压：是（高压）"))
        assertTrue("必须有 SNN优先级 段：$why", why.contains("SNN优先级：放电档="))
        assertTrue("SNN优先级 段必须含适应档：$why", why.contains("适应档="))
        assertFalse("已作废的兴奋档不得再出现在 why：$why", why.contains("兴奋档"))
        val iVal = why.indexOf("values冲突：")
        val iState = why.indexOf("state高压：")
        val iSnn = why.indexOf("SNN优先级：")
        assertTrue("三段必须都存在且分列", iVal >= 0 && iState > iVal && iSnn > iState)
        // 判定结论不变：冲突未决仍然是 Skip，when 原样。
        assertTrue(out is CardOutcome.Skip)
        assertEquals("用户二选一后", out.`when`)
        // 三信号不合并：三段的取值各自独立可读，无综合评分/总分字样。
        assertFalse("不许出现综合评分", why.contains("综合评分"))
        assertFalse("不许出现总分", why.contains("总分"))
    }

    @Test
    fun `开关关_弹卡why与931基线逐字节一致`() {
        val input = CardDecisionInput(CardKind.NORMAL, sampleValues(), UserState(), SceneCounters(0, 0))
        val off = CardDecision.decide(input, FIXED_NOW, enabled = false)
        assertTrue(off is CardOutcome.Show)
        assertEquals("按显式权重项 家庭 3 提示（逐轴档位，可逐项核对）", off.why)
        assertEquals("现在", off.`when`)
    }

    @Test
    fun `开关开不改判定结论_各分支类型与when与关时一致`() {
        val cases = listOf(
            CardDecisionInput(CardKind.NORMAL, sampleValues(), UserState(), SceneCounters(0, 0)),
            CardDecisionInput(CardKind.NORMAL, sampleValues(), UserState(pressure = UserPressure.HIGH), SceneCounters(0, 0)),
            CardDecisionInput(CardKind.NORMAL, sampleValues(), UserState(), SceneCounters(2, 0)),
            CardDecisionInput(CardKind.NORMAL, sampleValues(), UserState(), SceneCounters(0, 5)),
            CardDecisionInput(CardKind.PROMO, sampleValues(), UserState(), SceneCounters(0, 0)),
            CardDecisionInput(
                CardKind.NORMAL,
                sampleValues(conflict = UserValueConflict(UserValueAxis.CAREER, listOf("A", "B"))),
                UserState(),
                SceneCounters(0, 0),
            ),
            CardDecisionInput(
                CardKind.NORMAL,
                sampleValues(observedAtMs = FIXED_NOW - 40L * UserValues.DAY_MS),
                UserState(),
                SceneCounters(0, 0),
            ),
        )
        for (input in cases) {
            val off = CardDecision.decide(input, FIXED_NOW, enabled = false)
            val on = CardDecision.decide(input, FIXED_NOW, enabled = true)
            assertEquals("判定类型不许变", off.javaClass, on.javaClass)
            assertEquals("when 不许变", off.`when`, on.`when`)
            assertFalse("关时 why 不得带 933 分列信号（逐字节一致）", off.why.contains("values冲突："))
            assertFalse("关时 why 不得带 SNN 优先级", off.why.contains("SNN优先级："))
            assertTrue("开时 why 以关时 why 开头（只追加分列归因）：${on.why}", on.why.startsWith(off.why))
            assertTrue("开时 why 必须分列三信号", on.why.contains("values冲突：") &&
                on.why.contains("state高压：") && on.why.contains("SNN优先级："))
        }
    }

    // ── 追加③：右相只提示（hint 类型），不参与验收判定链 ────────────────────
    @Test
    fun `右相排序仍是RightHint且开关关原序`() {
        val input = CardDecisionInput(CardKind.NORMAL, sampleValues(), UserState(), SceneCounters(0, 0))
        val on = RightChancellorBridge.rankedHints(input, FIXED_NOW, enabled = true)
        val off = RightChancellorBridge.rankedHints(input, FIXED_NOW, enabled = false)
        assertEquals("开关关时三条原序", 3, off.size)
        assertEquals("开关开同集合", off.size, on.size)
        assertTrue("产出类型只许 RightHint", on.all { it is com.example.zhengdao.baopu.state.profile.RightHint })
        assertTrue("提示文本不许出现否决/打回/FAIL", on.all { h ->
            !h.text.contains("否决") && !h.text.contains("打回") && !h.text.contains("FAIL") &&
                !h.why.contains("否决") && !h.why.contains("打回") && !h.why.contains("FAIL")
        })
        val again = RightChancellorBridge.rankedHints(input, FIXED_NOW, enabled = true)
        assertEquals("确定性", on, again)
    }

    // ── 调解器与左相：只排顺序、同集合 ─────────────────────────────────────
    @Test
    fun `调解器选项_开关开同集合_关与基线一致`() {
        val values = sampleValues()
        val state = UserState()
        val baseline = MediatorProfileBridge.optionsAfterReading(values, state, listOf("继续"), enabled = false)
        val on = MediatorProfileBridge.optionsAfterReading(values, state, listOf("继续"), enabled = true)
        assertEquals("关与 931 基线逐字一致", baseline.why, "读画像后仍给 ${baseline.options.size} 条（权重项 家庭 3 只用来排先后，不用来删选项）")
        assertEquals("同集合", baseline.options.sorted(), on.options.sorted())
        assertTrue("仍 ≥2 项", on.options.size >= 2)
        assertEquals("确定性", on, MediatorProfileBridge.optionsAfterReading(values, state, listOf("继续"), enabled = true))
    }

    @Test
    fun `左相选项_开关关原样_开同集合且不读画像`() {
        val options = listOf("继续", "换件事", "存档，下次继续", "先说说看")
        val state = UserState(pressure = UserPressure.MEDIUM, mood = UserMood.TIRED)
        assertEquals("关时原样", options, LeftPhaseBridge.orderOptions(options, state, enabled = false))
        val on = LeftPhaseBridge.orderOptions(options, state, enabled = true)
        assertEquals("开时同集合", options.sorted(), on.sorted())
        assertEquals("确定性", on, LeftPhaseBridge.orderOptions(options, state, enabled = true))
    }

    private fun sampleValues(
        observedAtMs: Long = FIXED_NOW,
        conflict: UserValueConflict? = null,
    ): UserValues = UserValues(
        userWeights = UserValueAxis.entries.map { axis ->
            UserValueWeight(
                axis = axis,
                level = when (axis) {
                    UserValueAxis.FAMILY -> 3
                    UserValueAxis.FACE -> 2
                    else -> 1
                },
            )
        },
        observedAtMs = observedAtMs,
        conflict = conflict,
    )

    private companion object {
        const val FIXED_NOW = 1_790_000_000_000L
    }
}