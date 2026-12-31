// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十九批 · 950 真反馈闭环：预测账生产写入 / 真实反馈入口＋持久化 / 三率 /
// <70% 先修词表 / 冷启动中立 / 不替用户拍板 / 周月触发 / applyLearning 真更画像层。
// 全部经生产类真跑（真实临时目录＋御批账＋冲突旁证＋决策账），不是自述。
package com.example.zhengdao.baopu.userprofile

import com.example.zhengdao.baopu.DecisionLedger
import com.example.zhengdao.baopu.agent.ConflictRoyalWiring
import com.example.zhengdao.baopu.agent.OpinionConflicts
import com.example.zhengdao.baopu.agent.OpinionWiring
import com.example.zhengdao.baopu.agent.RoyalDecisionLedger
import com.example.zhengdao.baopu.agent.RoyalVerdict
import com.example.zhengdao.baopu.inspect.OpinionConflict
import com.example.zhengdao.baopu.inspect.OpinionConflictSide
import com.example.zhengdao.baopu.inspect.Severity
import com.example.zhengdao.baopu.inspect.Source
import com.example.zhengdao.baopu.state.profile.CalibrationActionKind
import com.example.zhengdao.baopu.state.profile.CalibrationDirection
import com.example.zhengdao.baopu.state.profile.Confidence
import com.example.zhengdao.baopu.state.profile.LookbackOutcome
import com.example.zhengdao.baopu.state.profile.PredictionLedger
import com.example.zhengdao.baopu.state.profile.ProbeAnswer
import com.example.zhengdao.baopu.state.profile.ProfileLayer
import com.example.zhengdao.baopu.state.profile.RejectReason
import com.example.zhengdao.baopu.state.profile.SimulatedUserLoop
import com.example.zhengdao.baopu.state.profile.SimulatedUserProfile
import com.example.zhengdao.baopu.state.profile.SimulatedUserReading
import com.example.zhengdao.baopu.state.profile.SimulatedUserChecks
import com.example.zhengdao.baopu.state.simulate.SimStep
import com.example.zhengdao.baopu.worldmodel.WorldModel
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

internal class SimulatedUserFeedbackLoopTest {

    private companion object {
        /** 2026-12-10 12:00 UTC+8（月内、周中，避开周末/跨月边界）。 */
        const val BASE = 1_796_875_200_000L
        const val DAY = 24L * 60L * 60L * 1000L
    }

    private lateinit var root: File
    private lateinit var productsDir: File
    private var previousRoot: File? = null

    @Before
    fun setUp() {
        root = Files.createTempDirectory("zd1449-mem").toFile()
        productsDir = Files.createTempDirectory("zd1449-products").toFile()
        previousRoot = DecisionLedger.installedRoot()
        DecisionLedger.install(root)
        SimulatedUserWiring.resetForTest()
        SimulatedUserReading.resetViewForTest()
        RoyalDecisionLedger.resetForTest()
        OpinionWiring.resetForTest()
        OpinionWiring.installConflictProducts { productsDir }
    }

    @After
    fun tearDown() {
        SimulatedUserWiring.resetForTest()
        SimulatedUserReading.resetViewForTest()
        RoyalDecisionLedger.resetForTest()
        OpinionWiring.resetForTest()
        DecisionLedger.uninstallForTest()
        previousRoot?.let { DecisionLedger.install(it) }
        root.deleteRecursively()
        productsDir.deleteRecursively()
    }

    private fun conflict(key: String, aGist: String = "太假", bGist: String = "太套路"): OpinionConflict =
        OpinionConflict(
            eventKey = "ev:1449:$key",
            a = OpinionConflictSide(aGist, Severity.MAJOR, Source.AUDIT),
            b = OpinionConflictSide(bGist, Severity.MAJOR, Source.PATROL),
            at = BASE - 10_000L,
            evidence = listOf("event:$key"),
        )

    /** 真实上浮：写 `.conflicts.jsonl`（与 LoopEscalation.surfaceUnresolved 同一落点/同一函数）。 */
    private fun surface(vararg conflicts: OpinionConflict) {
        val written = OpinionWiring.recordConflicts(conflicts.toList(), BASE - 5_000L)
        assertEquals("冲突旁证应真写入", conflicts.size, written)
    }

    private fun reasonOf(reason: RejectReason, atMs: Long): ExplicitReason =
        ExplicitReason(reason, reason.label, atMs)

    private fun state(): SimulatedUserState = SimulatedUserStore.load(root)

    private fun ledgerText(): String = SimulatedUserStore.fileIn(root).readText(Charsets.UTF_8)

    // ── G1：预测账生产写入（预测 id / 理由类别 / 置信）＋落盘 ──────────────

    @Test
    fun G1_预测账生产写入_真实冲突上浮按理由先验记预测并成为持续账() {
        val c1 = conflict("g1")
        surface(c1)
        val report = SimulatedUserWiring.tick(root, productsDir, listOf(reasonOf(RejectReason.TOO_FORMULAIC, BASE - 60_000L)), BASE)
        assertTrue("收工一跳应有写入：${report.summary}", report.wrote > 0)

        val onDisk = SimulatedUserStore.fileIn(root)
        assertTrue("持续账必须真落盘到 抱朴记忆/拟真用户/预测账.jsonl：${onDisk.path}", onDisk.isFile)
        assertTrue("落盘含预测行", ledgerText().contains("\"op\":\"${SimulatedUserStore.OP_PREDICTION}\""))

        val s = state()
        assertEquals("一条上浮冲突一条预测", 1, s.predictions.size)
        val p = s.predictions.single()
        assertEquals("预测 id 绑定卡键", SimulatedUserWiring.predictionIdOf(c1.id), p.id)
        assertEquals("理由类别取用户真实显式理由", RejectReason.TOO_FORMULAIC, p.reason)
        assertEquals("1 条证据 ⇒ 低置信", Confidence.LOW, p.confidence)
        assertEquals("先记预测待回看", LookbackOutcome.PENDING, p.outcome)
        assertNull(p.reviewedAtMs)

        // 用户显式理由 → applyLearning(PROFILE) 真更新画像层（只口味层，带原话证据）
        assertEquals(1, s.explicitReasons.size)
        assertEquals(1, s.profileClaims.size)
        val claim = s.profileClaims.single()
        assertEquals("只更新画像层（口味层）", ProfileLayer.TASTE, claim.layer)
        assertEquals("不要「太套路」", claim.text)
        assertTrue("证据指向用户原话", claim.evidence.cite().contains("太套路"))
        assertTrue("画像时效内可读", SimulatedUserProfile(s.profileClaims).freshAt(ProfileLayer.TASTE, BASE).isNotEmpty())
        assertTrue("画像不是空/非冷启动", !SimulatedUserProfile(s.profileClaims).coldStart)

        // 动态口径：读到真账（不是固定说明）
        val line = WorldModel.simulatedUser()
        println("[1449-line][运行中] $line")
        assertTrue("状态应为运行中：$line", line.contains("状态=运行中"))
        assertTrue("动态预测数：$line", line.contains("预测=1"))
        assertTrue("动态待回看：$line", line.contains("待回看=1"))
        assertTrue("画像层条目：$line", line.contains("画像层=1条"))
        assertEquals(SimStep.simulatedUserReading(), line)
    }

    // ── G2：真实反馈入口（御批）＋持久化 → 命中/误否/漏否三态 ───────────────

    @Test
    fun G2_真实反馈入口_驳命中_批误否_无预测漏否_持久化重启可读() {
        val cMiss = conflict("miss")
        val cHit = conflict("hit")
        val cFalse = conflict("false")
        surface(cMiss, cHit, cFalse)

        // 未预测就驳：真实反馈入口（御案冲突卡）→ 记漏否并立即落盘
        ConflictRoyalWiring.record(cMiss, RoyalVerdict.REJECT, BASE - 1_000L)
        val afterMiss = state()
        assertEquals("无预测的驳记漏否", 1, afterMiss.misses.size)
        assertEquals(cMiss.id, afterMiss.misses.single().target)
        assertEquals("缺理由记 unknown 不编", RejectReason.UNKNOWN, afterMiss.misses.single().reason)
        assertEquals(1, afterMiss.dissents.size)

        // 收工：理由先验入库 → 给剩余两条已上浮冲突记预测
        SimulatedUserWiring.tick(root, productsDir, listOf(reasonOf(RejectReason.TOO_FAKE, BASE - 50_000L)), BASE)
        val predicted = state()
        assertEquals("两条待拍板冲突各一条预测", 2, predicted.predictions.size)
        assertTrue(predicted.predictions.all { it.outcome == LookbackOutcome.PENDING })
        assertTrue("已裁过的卡不补预测", predicted.predictions.none { it.id == SimulatedUserWiring.predictionIdOf(cMiss.id) })

        // 真实反馈：驳 ⇒ +（确认预测）＋回看命中；批 ⇒ −（预测错）＋回看误否
        ConflictRoyalWiring.record(cHit, RoyalVerdict.REJECT, BASE + 1_000L)
        ConflictRoyalWiring.record(cFalse, RoyalVerdict.APPROVE, BASE + 2_000L)

        // 模拟重启：只从盘上读（无任何内存状态）
        val reloaded = SimulatedUserStore.load(root)
        val hit = reloaded.predictions.single { it.id == SimulatedUserWiring.predictionIdOf(cHit.id) }
        val wrong = reloaded.predictions.single { it.id == SimulatedUserWiring.predictionIdOf(cFalse.id) }
        assertEquals("驳 ⇒ 命中", LookbackOutcome.HIT, hit.outcome)
        assertEquals("批 ⇒ 误否", LookbackOutcome.FALSE_REJECT, wrong.outcome)
        assertEquals("求证回答 2 条落盘", 2, reloaded.probes.size)
        assertEquals(ProbeAnswer.PLUS, reloaded.probes.single { it.predictionId == hit.id }.answer)
        assertEquals(ProbeAnswer.MINUS, reloaded.probes.single { it.predictionId == wrong.id }.answer)
        assertEquals("漏否仍 1 条（不重复记）", 1, reloaded.misses.size)
        assertEquals("建议—拍板异见 3 条（漏否卡＋命中卡＋误否卡）", 3, reloaded.dissents.size)

        val text = ledgerText()
        for (op in listOf("probe", "review", "miss", "dissent")) {
            assertTrue("落盘账应有 $op 行", text.contains("\"op\":\"$op\""))
        }

        val rates = PredictionLedger.rates(reloaded.ledger)
        assertEquals("命中 1 / 误否 1 / 漏否 1", 3, rates.total)
        assertEquals(33, rates.hitPct)
        assertEquals(33, rates.falseRejectPct)
        assertEquals(33, rates.missPct)
        assertEquals(CalibrationDirection.BOTH_OFF, rates.direction)

        // 重复收工不重记（幂等）
        SimulatedUserWiring.tick(root, productsDir, emptyList(), BASE + 3_000L)
        val again = state()
        assertEquals(2, again.probes.size)
        assertEquals(1, again.misses.size)
        assertEquals(3, again.dissents.size)
    }

    // ── G3：三率可算（82 / 9 / 9）＋门面动态可读 ───────────────────────────

    @Test
    fun G3_三率可算_真实反馈累积82_9_9且门面与推演同一口径() {
        val predicted = (0..9).map { conflict("g3-$it") }
        surface(*predicted.toTypedArray())
        SimulatedUserWiring.tick(root, productsDir, listOf(reasonOf(RejectReason.TOO_SLOW, BASE - 9_000L)), BASE)
        assertEquals("10 条预测", 10, state().predictions.size)

        // 第 11 条在预测之后才上浮并被驳 ⇒ 漏否（我们没预测它）
        val late = conflict("g3-late")
        surface(late)
        ConflictRoyalWiring.record(late, RoyalVerdict.REJECT, BASE + 500L)

        predicted.take(9).forEachIndexed { i, c ->
            ConflictRoyalWiring.record(c, RoyalVerdict.REJECT, BASE + 1_000L + i)
        }
        ConflictRoyalWiring.record(predicted.last(), RoyalVerdict.APPROVE, BASE + 2_000L)

        val s = state()
        val rates = PredictionLedger.rates(s.ledger)
        assertEquals(11, rates.total)
        assertEquals("命中率 82%", 82, rates.hitPct)
        assertEquals("误否率 9%", 9, rates.falseRejectPct)
        assertEquals("漏否率 9%", 9, rates.missPct)
        assertEquals(CalibrationDirection.BALANCED, rates.direction)

        val fromFacade = WorldModel.simulatedUser()
        println("[1449-line][三率] $fromFacade")
        val fromStep = SimStep.simulatedUserReading()
        assertEquals("门面与推演出口同一口径", fromStep, fromFacade)
        assertTrue("动态三率：$fromFacade", fromFacade.contains("三率=命中82%/误否9%/漏否9%/方向=平衡"))
        assertTrue("动态计数：$fromFacade", fromFacade.contains("预测=10（待回看=0 命中=9 误否=1 漏否=1）"))
        assertTrue("状态运行中：$fromFacade", fromFacade.contains("状态=运行中"))
    }

    // ── G4：命中率 <70% ⇒ 先修词表（有动作记录），不加大置信 ────────────────

    @Test
    fun G4_命中率低于70先修词表_落动作记录与词表修订且永不加大置信() {
        val predicted = (0..10).map { conflict("g4-$it") }
        surface(*predicted.toTypedArray())
        // 首次收工：预测已记但尚无回看（total=0 ⇒ 不触发校准动作）
        SimulatedUserWiring.tick(root, productsDir, listOf(reasonOf(RejectReason.TOO_SHALLOW, BASE - 9_000L)), BASE)
        assertTrue("首轮无回看不触发修词表", state().actions.isEmpty())

        // 预测之后才上浮的漏否 1 条
        val late = conflict("g4-late")
        surface(late)
        ConflictRoyalWiring.record(late, RoyalVerdict.REJECT, BASE + 200L)
        // 8 命中 + 3 误否 ⇒ 12 分母，命中 8/12 = 67% < 70%
        predicted.take(8).forEachIndexed { i, c ->
            ConflictRoyalWiring.record(c, RoyalVerdict.REJECT, BASE + 1_000L + i)
        }
        predicted.drop(8).forEachIndexed { i, c ->
            ConflictRoyalWiring.record(c, RoyalVerdict.APPROVE, BASE + 3_000L + i)
        }
        val before = state()
        val rates = PredictionLedger.rates(before.ledger)
        assertEquals("命中率 67% < 70%", 67, rates.hitPct)
        assertEquals(12, rates.total)
        assertTrue("低命中尚未修词表（动作空）", before.actions.isEmpty())

        // 下月收工：月度校准 ⇒ 低命中 ⇒ 记词表修订建议（1478 降格：只记录，不自动改词表）
        val nextMonth = BASE + 41L * DAY
        SimulatedUserWiring.tick(root, productsDir, emptyList(), nextMonth)
        val after = state()
        assertEquals("只落一条词表修订建议动作", 1, after.actions.size)
        assertEquals(CalibrationActionKind.VOCAB_FIX, after.actions.single().kind)
        assertTrue("动作写明词表修订建议", after.actions.single().note.contains("词表修订建议"))
        assertTrue("如实写明未自动改词表", after.actions.single().note.contains("未自动改词表"))
        assertFalse("绝不出现加大置信", after.actions.any { it.kind == CalibrationActionKind.RAISE_CONFIDENCE })
        assertEquals("词表建议真落盘 1 条", 1, after.vocabNotes.size)
        assertTrue(after.vocabNotes.single().contains("不加大置信"))
        val cal = after.calibrations.single { it.month == SimulatedUserWiring.monthKeyOf(nextMonth) }
        assertEquals("映射到动作记录", "vocab_fix", cal.action)
        assertEquals(67, cal.hitPct)

        val line = WorldModel.simulatedUser()
        assertTrue("口径显示词表建议次数：$line", line.contains("词表建议=1次/记1条"))
        assertTrue("口径显示命中率：$line", line.contains("命中67%"))
        assertFalse("1478 降格：口径不得称词表已修复", line.contains("词表修="))
        assertFalse("1478 降格：口径不得称已校准", line.contains("已校准"))

        // 再下月：已有修词表动作 ⇒ 不重复记、也不加大置信
        SimulatedUserWiring.tick(root, productsDir, emptyList(), BASE + 72L * DAY)
        val later = state()
        assertEquals(1, later.actions.size)
        assertEquals(1, later.vocabNotes.size)
        assertFalse(later.actions.any { it.kind == CalibrationActionKind.RAISE_CONFIDENCE })
        val laterCal = later.calibrations.last()
        assertEquals("none", laterCal.action)
    }

    // ── G5：冷启动中立/absent（无数据零写入、不猜）＋有数据变动态 ──────────

    @Test
    fun G5_冷启动中立_无数据零写入零猜测_口径absent_有数据转动态() {
        val coldReport = SimulatedUserWiring.tick(root, productsDir, emptyList(), BASE)
        assertEquals("冷启动零写入", 0, coldReport.wrote)
        assertFalse("冷启动不建账文件", SimulatedUserStore.fileIn(root).exists())
        assertFalse(state().hasData)

        val cold = WorldModel.simulatedUser()
        println("[1449-line][冷启动] $cold")
        assertEquals(SimStep.simulatedUserReading(), cold)
        assertEquals(SimulatedUserReading.line(), cold)
        assertTrue("无数据标冷启动中立：$cold", cold.contains("状态=冷启动中立（无数据·absent）"))
        assertTrue("保留静态口径：$cold", cold.contains("冷启动=中立只按规则"))
        assertTrue(cold.contains("三源=显式表达/行为证据/历史裁定"))
        assertTrue(cold.contains("回看=命中/误否/漏否"))
        assertFalse("无数据不许写运行中", cold.contains("状态=运行中"))
        assertFalse("冷启动不许猜口味", cold.contains("重口"))
        assertNull(
            "左相冷启动仍中立（既有 S7 不回归）",
            SimulatedUserChecks.coldStart(null, com.example.zhengdao.baopu.state.profile.LeftPhaseSimulator.options(listOf("甲", "乙"), null, BASE)),
        )

        // 有真数据后：同一条 line() 变动态（不是固定口径）
        val c = conflict("g5")
        surface(c)
        SimulatedUserWiring.tick(root, productsDir, listOf(reasonOf(RejectReason.TOO_FAKE, BASE - 1_000L)), BASE)
        val dynamic = WorldModel.simulatedUser()
        assertTrue("有数据转运行中：$dynamic", dynamic.contains("状态=运行中"))
        assertTrue(dynamic.contains("预测=1"))
        assertFalse("动态口径不等于冷启动行", dynamic == cold)
    }

    // ── 周/月真触发：周最多 3 条高置信、每周只一轮；月重放近 30 天最近 3 条 ──

    @Test
    fun 周月触发_每周3条高置信只跑一轮_每月重放最近3条异见() {
        val conflicts = (1..4).map { conflict("wr-$it") }
        surface(*conflicts.toTypedArray())
        val reasons = listOf(
            reasonOf(RejectReason.TOO_FAKE, BASE - 3_000L),
            reasonOf(RejectReason.TOO_FAKE, BASE - 2_000L),
            reasonOf(RejectReason.TOO_FAKE, BASE - 1_000L),
        )
        SimulatedUserWiring.tick(root, productsDir, reasons, BASE)
        val s = state()
        assertEquals("3 条同理由证据 ⇒ 高置信", 4, s.predictions.count { it.confidence == Confidence.HIGH })
        val round = s.probeRounds.single()
        assertEquals("每周只抽 3 条高置信", SimulatedUserLoop.WEEKLY_HIGH_CONFIDENCE, round.ids.size)
        assertEquals(3, round.questions.size)
        assertTrue(round.questions.all { it.contains("+") && it.contains("−") })
        assertTrue("周求证真落盘", ledgerText().contains("\"op\":\"${SimulatedUserStore.OP_PROBE_ROUND}\""))

        // 同周再收工：不重复抽
        SimulatedUserWiring.tick(root, productsDir, emptyList(), BASE + 3_600_000L)
        assertEquals("同周只一轮", 1, state().probeRounds.size)
        // 下一周：新一轮
        SimulatedUserWiring.tick(root, productsDir, emptyList(), BASE + 8L * DAY)
        assertEquals("下一周再来一轮", 2, state().probeRounds.size)

        // 月度异见重放：在下月收工前落真实拍板（近 30 天 4 条 + 40 天前 1 条旧分歧）
        val nextMonth = BASE + 41L * DAY
        val old = conflict("old")
        surface(old)
        ConflictRoyalWiring.record(old, RoyalVerdict.REJECT, nextMonth - 40L * DAY)
        for (i in 1..4) {
            val c = conflict("rule-$i")
            surface(c)
            ConflictRoyalWiring.record(c, RoyalVerdict.REJECT, nextMonth - i * DAY)
        }
        SimulatedUserWiring.tick(root, productsDir, emptyList(), nextMonth)
        val replay = SimulatedUserLoop.monthlyDissentReplay(state().dissents, nextMonth)
        assertEquals("重放只取近 30 天最近 3 条真实拍板", 3, replay.cases.size)
        assertEquals(
            "按时间最近优先（1 天前 / 2 天前 / 3 天前）",
            listOf(nextMonth - DAY, nextMonth - 2 * DAY, nextMonth - 3 * DAY),
            replay.cases.map { it.atMs },
        )
        val lastRound = state().replayRounds.last()
        assertEquals("月重放落盘条数", 3, lastRound.count)
        assertEquals(SimulatedUserWiring.monthKeyOf(nextMonth), lastRound.month)
    }

    @Test
    fun 动态口径经中性只读口读盘刷新_无装配根时冷启动() {
        assertNotNull(SimulatedUserReading.render(SimulatedUserStore.viewNow()))
        val c = conflict("port")
        surface(c)
        ConflictRoyalWiring.record(c, RoyalVerdict.REJECT, BASE - 100L)
        // 直接走世界模型门面（内部经 SimStep → 中性口读盘 bind）
        val line = WorldModel.simulatedUser()
        assertTrue("中性口读盘后口启动态：$line", line.contains("状态=运行中"))
        assertTrue(line.contains("漏否=1"))
        assertEquals(
            "真实冲突旁证可读回（给源真有数据）",
            c.id,
            OpinionConflicts.readAll(productsDir).single().id,
        )
    }
}
