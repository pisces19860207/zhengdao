// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百七十八批 · 950 周求证、月度重放与词表闭环（P2 · 776 反馈闭环）：
//   R1 周求证：真实 UI 入口可达 + 真实问题（不造假题）+ +/− 真落盘且与回看一致 + 重复幂等 + 空态不写；
//   R2 月度重放：历史异见真进**当前判定链**（当前理由先验）产对照并落账，不可重放如实标注，
//      只计数不算通过（同批样本可区分当前/历史结果）；
//   R3 词表降格：只落「词表修订建议」，不得称已校准/已修复；
//   R4 reasonPriorOf 口径：只能称「最近理由先验」，不得称学成的用户决策偏好模型。
// Compose 仪器测试本机未跑（NOT_RUN，见交付报告）：入口可达用源码门禁 + 状态测试替代。
package com.example.zhengdao.baopu.userprofile

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.DecisionLedger
import com.example.zhengdao.baopu.agent.ConflictRoyalWiring
import com.example.zhengdao.baopu.agent.OpinionWiring
import com.example.zhengdao.baopu.agent.RoyalDecisionLedger
import com.example.zhengdao.baopu.agent.RoyalVerdict
import com.example.zhengdao.baopu.inspect.OpinionConflict
import com.example.zhengdao.baopu.inspect.OpinionConflictSide
import com.example.zhengdao.baopu.inspect.Severity
import com.example.zhengdao.baopu.inspect.Source
import com.example.zhengdao.baopu.state.profile.Confidence
import com.example.zhengdao.baopu.state.profile.DissentReplayCase
import com.example.zhengdao.baopu.state.profile.LookbackOutcome
import com.example.zhengdao.baopu.state.profile.PredictionLedger
import com.example.zhengdao.baopu.state.profile.ProbeAnswer
import com.example.zhengdao.baopu.state.profile.RejectReason
import com.example.zhengdao.baopu.state.profile.SimulatedUserLoop
import com.example.zhengdao.baopu.state.profile.SimulatedUserReading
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

internal class SimulatedUserWeeklyMonthlyClosureTest {

    private companion object {
        /** 2026-12-10 12:00 UTC+8（与 1449/1472 同基准：月内、周中）。 */
        const val BASE = 1_796_875_200_000L
        const val DAY = 24L * 60L * 60L * 1000L
    }

    private lateinit var root: File
    private lateinit var productsDir: File
    private var previousRoot: File? = null

    @Before
    fun setUp() {
        root = Files.createTempDirectory("zd1478-mem").toFile()
        productsDir = Files.createTempDirectory("zd1478-products").toFile()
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
        SimulatedUserStore.installAppendFailureForTest(null)
        SimulatedUserReading.resetViewForTest()
        RoyalDecisionLedger.resetForTest()
        OpinionWiring.resetForTest()
        DecisionLedger.uninstallForTest()
        previousRoot?.let { DecisionLedger.install(it) }
        root.deleteRecursively()
        productsDir.deleteRecursively()
    }

    private fun conflict(key: String, aGist: String = "太假"): OpinionConflict =
        OpinionConflict(
            eventKey = "ev:1478:$key",
            a = OpinionConflictSide(aGist, Severity.MAJOR, Source.AUDIT),
            b = OpinionConflictSide("太套路", Severity.MAJOR, Source.PATROL),
            at = BASE - 10_000L,
            evidence = listOf("event:$key"),
        )

    private fun surface(vararg conflicts: OpinionConflict) {
        val written = OpinionWiring.recordConflicts(conflicts.toList(), BASE - 5_000L)
        assertEquals("冲突旁证应真写入", conflicts.size, written)
    }

    private fun state(): SimulatedUserState = SimulatedUserStore.load(root)

    private fun opLines(op: String): Int =
        SimulatedUserStore.fileIn(root).readText(Charsets.UTF_8).lines().count { it.contains("\"op\":\"$op\"") }

    /** res XML（SrcRoots 语料外）：测试 cwd 是 app/，兜底仓库根相对路径。 */
    private fun resXml(rel: String): String {
        val f = java.io.File(rel).takeIf { it.isFile } ?: java.io.File("app/$rel")
        return f.readText(Charsets.UTF_8)
    }

    /** 建立先验＋当前周求证轮次：3 条同理由证据 ⇒ 高置信；周抽 3 条。 */
    private fun seedWeeklyRound() {
        val conflicts = (1..4).map { conflict("wk-$it") }
        surface(*conflicts.toTypedArray())
        val reasons = (1..3).map { ExplicitReason(RejectReason.TOO_FAKE, "太假", BASE - it * 1_000L) }
        SimulatedUserWiring.tick(root, productsDir, reasons, BASE)
        val round = state().probeRounds.single()
        assertEquals(SimulatedUserLoop.WEEKLY_HIGH_CONFIDENCE, round.ids.size)
    }

    // ── R1：周求证（真实入口 + 真实问题 + 真落盘 + 幂等 + 空态不写）────────────

    @Test
    fun R1_空态不写_无轮次面板为空_答题不落账不造假题() {
        assertNull("无轮次 ⇒ 面板 null（UI 如实空态）", SimulatedUserWiring.weeklyProbePanel(BASE, root))
        val report = SimulatedUserWiring.answerWeeklyProbe("pred:none", true, BASE, root)
        assertFalse("无轮次时答题不落账", report)
        assertFalse("空态零写入（不建账文件）", SimulatedUserStore.fileIn(root).exists())
    }

    @Test
    fun R1_周求证面板读当前周真实轮次_问题与已答状态齐() {
        seedWeeklyRound()
        val panel = SimulatedUserWiring.weeklyProbePanel(BASE, root)
        assertNotNull(panel)
        assertEquals("本周轮次周键一致", SimulatedUserWiring.weekKeyOf(BASE), panel!!.week)
        assertEquals("最多 3 条真实问题", 3, panel.rows.size)
        assertTrue("问题来自真实轮次文本", panel.rows.all { it.question.contains("高置信预测") })
        assertTrue("初始全部未答", panel.rows.all { !it.answered })
        assertTrue("预测 id 绑定轮次", panel.rows.map { it.predictionId } == state().probeRounds.single().ids)

        // 下一周：无新轮次 ⇒ 面板 null（不拿上周的问题冒充本周）
        assertNull("下周无轮次 ⇒ null", SimulatedUserWiring.weeklyProbePanel(BASE + 8L * DAY, root))
    }

    @Test
    fun R1_周求证正负回答落盘_回看与预测一致_重复幂等_不重复记账() {
        seedWeeklyRound()
        val panel = SimulatedUserWiring.weeklyProbePanel(BASE, root)!!
        val pidPlus = panel.rows[0].predictionId
        val pidMinus = panel.rows[1].predictionId

        // +：用户确认预测 ⇒ 回看命中
        assertTrue(SimulatedUserWiring.answerWeeklyProbe(pidPlus, true, BASE + 1_000L, root))
        var s = state()
        assertEquals(ProbeAnswer.PLUS, s.probes.single { it.predictionId == pidPlus }.answer)
        assertEquals(LookbackOutcome.HIT, s.predictions.single { it.id == pidPlus }.outcome)
        assertEquals("回看落一笔", 1, opLines(SimulatedUserStore.OP_REVIEW))

        // 重复 +：幂等不落账
        val reviewLines = opLines(SimulatedUserStore.OP_REVIEW)
        assertFalse("重复回答不重复记账", SimulatedUserWiring.answerWeeklyProbe(pidPlus, true, BASE + 2_000L, root))
        s = state()
        assertEquals("求证回答不重复", 1, s.probes.count { it.predictionId == pidPlus })
        assertEquals("回看不重复", reviewLines, opLines(SimulatedUserStore.OP_REVIEW))

        // 改口 −（已答过）：不冲突记账
        assertFalse("已答过改口不落账", SimulatedUserWiring.answerWeeklyProbe(pidPlus, false, BASE + 3_000L, root))
        assertEquals(1, state().probes.count { it.predictionId == pidPlus })

        // −：用户否定预测 ⇒ 回看误否
        assertTrue(SimulatedUserWiring.answerWeeklyProbe(pidMinus, false, BASE + 4_000L, root))
        s = state()
        assertEquals(ProbeAnswer.MINUS, s.probes.single { it.predictionId == pidMinus }.answer)
        assertEquals(LookbackOutcome.FALSE_REJECT, s.predictions.single { it.id == pidMinus }.outcome)

        // 面板已答状态与账一致；未知 id 不落账
        val after = SimulatedUserWiring.weeklyProbePanel(BASE, root)!!
        assertTrue(after.rows.first { it.predictionId == pidPlus }.answered)
        assertEquals("+", after.rows.first { it.predictionId == pidPlus }.answerLabel)
        assertFalse(SimulatedUserWiring.answerWeeklyProbe("pred:not-exist", true, BASE + 5_000L, root))
        assertEquals("未知 id 不落求证行", 2, s.probes.size)
    }

    @Test
    fun R1_周求证半写可重试_求证已落回看缺失补齐不重复() {
        seedWeeklyRound()
        val pid = SimulatedUserWiring.weeklyProbePanel(BASE, root)!!.rows[0].predictionId
        // 半写：只落求证行（模拟上次写回看时失败）
        assertTrue(
            SimulatedUserStore.appendProbe(
                root, SimulatedUserLoop.recordProbeAnswer(pid, ProbeAnswer.PLUS, BASE + 1_000L),
            ),
        )
        // 再答同答案：求证幂等，但 PENDING 预测缺回看 ⇒ 补齐回看
        assertTrue(SimulatedUserWiring.answerWeeklyProbe(pid, true, BASE + 2_000L, root))
        val s = state()
        assertEquals("求证回答不重复", 1, s.probes.count { it.predictionId == pid })
        assertEquals("缺的回看补齐", LookbackOutcome.HIT, s.predictions.single { it.id == pid }.outcome)
    }

    // ── R2：月度重放（真进当前判定链 + 对照落账 + 不可重放如实标注）────────────

    /** 旧格式异见行（无 cardKey）：直接追加原样 JSON 模拟历史账。 */
    private fun appendLegacyDissent(suggestion: String, decision: String, atMs: Long) {
        val f = SimulatedUserStore.fileIn(root)
        f.parentFile?.mkdirs()
        f.appendText(
            "{\"v\":1,\"op\":\"dissent\",\"suggestion\":\"$suggestion\"," +
                "\"userDecision\":\"$decision\",\"at\":$atMs}\n",
            Charsets.UTF_8,
        )
    }

    @Test
    fun R2_月度重放真进当前判定链_历史拍板与当前判定逐条对照落账() {
        val nextMonth = BASE + 41L * DAY
        // 近 30 天真实拍板：2 条驳（与当前先验一致）＋ 1 条批（与当前先验不一致）
        val cReject1 = conflict("rp-r1", "太假")
        val cReject2 = conflict("rp-r2", "太假")
        val cApprove = conflict("rp-a", "太假")
        surface(cReject1, cReject2, cApprove)
        ConflictRoyalWiring.record(cReject1, RoyalVerdict.REJECT, nextMonth - 3L * DAY)
        ConflictRoyalWiring.record(cReject2, RoyalVerdict.REJECT, nextMonth - 2L * DAY)
        ConflictRoyalWiring.record(cApprove, RoyalVerdict.APPROVE, nextMonth - 1L * DAY)
        // 旧行（无卡片键）：最近 30 天内，但缺可重放输入
        appendLegacyDissent("太假／太套路", "已驳", nextMonth - 1L * DAY + 500L)

        // 月收工：带上当前显式理由（当前判定链的先验来源）
        val reason = ExplicitReason(RejectReason.TOO_FAKE, "太假", nextMonth - 6L * DAY)
        val report = SimulatedUserWiring.tick(root, productsDir, listOf(reason), nextMonth)
        assertEquals("收工不报失败：${report.summary}", 0, report.failed)

        val s = state()
        assertEquals("重放轮次 1 条", 1, s.replayRounds.size)
        assertEquals("重放 3 条（近 30 天最近 3 条：含旧行）", 3, s.replayRounds.single().count)
        assertEquals("逐条对照行落账", 3, s.replayCases.size)
        assertTrue("对照行真落盘", opLines(SimulatedUserStore.OP_REPLAY_CASE) == 3)

        val byAt = s.replayCases.associateBy { it.caseAtMs }
        // 可重放：当前判定＝当前理由先验链预测「用户会驳回」；历史 已驳 ⇒ 一致、已批 ⇒ 不一致
        // （重放取近 30 天最近 3 条：旧行(1天前+500ms)、已批(1天前)、已驳(2天前)；3 天前的落选）
        val r1 = byAt[nextMonth - 2L * DAY]!!
        assertTrue("有卡片键且有建议 ⇒ 可重放", r1.replayable)
        assertEquals("当前判定来自当前理由先验（词表词）", RejectReason.TOO_FAKE.label, r1.currentReason)
        assertEquals(Confidence.LOW.name, r1.currentConfidence)
        assertEquals(SimulatedUserLoop.REPLAY_PREDICTED_VERDICT, r1.currentVerdict)
        assertTrue("历史已驳 vs 当前预测驳回 ⇒ 一致", r1.consistent)
        val a1 = byAt[nextMonth - 1L * DAY]!!
        assertTrue(a1.replayable)
        assertFalse("历史已批 vs 当前预测驳回 ⇒ 不一致（同批样本可区分，证明真走了当前链）", a1.consistent)
        // 旧行：缺输入如实标注，不冒充对照
        val legacy = s.replayCases.first { !it.replayable }
        assertEquals("", legacy.cardKey)
        assertTrue("不可重放原因如实写", legacy.unreplayableReason.contains("无卡片键"))
        assertFalse("不可重放不冒充一致", legacy.consistent)
        assertEquals("不可重放不给当前判定", "", legacy.currentVerdict)

        // 月度动作/三率校准照常基于真实账
        assertNotNull("月校准照常落", s.calibrations.singleOrNull { it.month == SimulatedUserWiring.monthKeyOf(nextMonth) })

        // 幂等：重试不重复落对照行/轮次/校准
        SimulatedUserWiring.tick(root, productsDir, emptyList(), nextMonth + 1_000L)
        val again = state()
        assertEquals("对照行不重复", 3, again.replayCases.size)
        assertEquals("重放轮次不重复", 1, again.replayRounds.size)
        assertEquals("校准不重复", 1, again.calibrations.size)
    }

    @Test
    fun R2_无先验时不冒充当前判定_对照如实标冷启动不可重放() {
        val nextMonth = BASE + 41L * DAY
        val c = conflict("rp-cold")
        surface(c)
        ConflictRoyalWiring.record(c, RoyalVerdict.REJECT, nextMonth - 1L * DAY)
        // 无任何显式理由（冷启动）：收工零写理由，月触发只重放
        val report = SimulatedUserWiring.tick(root, productsDir, emptyList(), nextMonth)
        assertEquals("收工不报失败：${report.summary}", 0, report.failed)
        val s = state()
        assertTrue("重放行在", s.replayRounds.size == 1)
        val outcome = s.replayCases.single()
        assertFalse("无先验不给当前判定（不猜）", outcome.replayable)
        assertTrue("冷启动原因如实", outcome.unreplayableReason.contains("先验"))
        assertFalse(outcome.consistent)
    }

    @Test
    fun R2_回放对照行写失败不落轮次与校准_重试补齐幂等() {
        val nextMonth = BASE + 41L * DAY
        val c = conflict("rp-fail")
        surface(c)
        ConflictRoyalWiring.record(c, RoyalVerdict.REJECT, nextMonth - 1L * DAY)
        SimulatedUserWiring.tick(root, productsDir, listOf(ExplicitReason(RejectReason.TOO_FAKE, "太假", BASE)), BASE)
        SimulatedUserStore.installAppendFailureForTest { it == SimulatedUserStore.OP_REPLAY_CASE }
        val failed = SimulatedUserWiring.tick(root, productsDir, emptyList(), nextMonth)
        assertTrue("对照行写失败须上报：${failed.summary}", failed.failed > 0)
        val month = SimulatedUserWiring.monthKeyOf(nextMonth)
        var s = state()
        assertEquals("对照行失败不落重放轮次（与 1472 同口径）", 0, s.replayRounds.count { it.month == month })
        assertEquals("对照行失败不落校准", 0, s.calibrations.count { it.month == month })

        SimulatedUserStore.installAppendFailureForTest(null)
        val ok = SimulatedUserWiring.tick(root, productsDir, emptyList(), nextMonth + 1_000L)
        assertEquals("重试成功：${ok.summary}", 0, ok.failed)
        s = state()
        assertEquals(1, s.replayRounds.count { it.month == month })
        assertEquals(1, s.calibrations.count { it.month == month })
        assertEquals(1, s.replayCases.size)
    }

    // ── R3/R4：词表降格口径 ＋ reasonPriorOf 口径（源码门禁）──────────────────

    @Test
    fun R3_词表降格_动作与账只称建议_不得称已校准已修复() {
        val wiring = SrcRoots
            .find("app/src/main/java/com/example/zhengdao/baopu/userprofile/SimulatedUserWiring.kt")
            .readText()
        assertTrue("接线层如实写「未自动改词表」", wiring.contains("未自动改词表"))
        assertFalse("不得称真修生产词表", wiring.contains("真落词表修订"))
        val checks = SrcRoots
            .find("app/src/main/java/com/example/zhengdao/baopu/state/profile/SimulatedUserChecks.kt")
            .readText()
        assertTrue("口径行改称词表建议", checks.contains("词表建议="))
        assertFalse("口径行不得再称「词表修=」", checks.contains("词表修="))
        val ledger = SrcRoots
            .find("app/src/main/java/com/example/zhengdao/baopu/state/profile/PredictionLedger.kt")
            .readText()
        assertTrue("动作标签降格为词表修订建议", ledger.contains("VOCAB_FIX(\"词表修订建议\")"))
        // 旧账兼容：VOCAB_FIX 动作键与 learn VOCAB 行不变（旧行可读）
        assertTrue(ledger.contains("CalibrationActionKind.VOCAB_FIX") || ledger.contains("VOCAB_FIX("))
    }

    @Test
    fun R4_reasonPriorOf只能称最近理由先验_不得称学成偏好模型() {
        val wiring = SrcRoots
            .find("app/src/main/java/com/example/zhengdao/baopu/userprofile/SimulatedUserWiring.kt")
            .readText()
        assertTrue("口径：最近理由先验", wiring.contains("最近理由先验"))
        assertFalse("不得称学成的用户决策偏好模型", wiring.contains("偏好模型"))
        assertFalse("不得称已学成", wiring.contains("已学成"))
    }

    @Test
    fun R1_UI入口可达_御案页签经控制器到落盘的调用链齐() {
        val screen = SrcRoots
            .find("app/src/main/java/com/example/zhengdao/ui/baopu/DecisionCenterScreen.kt")
            .readText()
        assertTrue("御案页签渲染周求证组", screen.contains("WeeklyProbeGroup("))
        assertTrue("面板经控制器读", screen.contains("controller.weeklyProbePanel()"))
        assertTrue("回答经控制器落盘", screen.contains("controller.answerWeeklyProbe("))
        assertTrue("无轮次不渲染（如实空态，不造假题）", screen.contains("probes?.let { panel ->"))
        val section = SrcRoots
            .find("app/src/main/java/com/example/zhengdao/ui/baopu/WeeklyProbeSection.kt")
            .readText()
        assertTrue("回答回调接到控制器", section.contains("onAnswer(row.predictionId, true)"))
        assertTrue("已答行禁点（幂等）", section.contains("row.answered"))
        val controller = SrcRoots
            .find("app/src/main/java/com/example/zhengdao/ui/baopu/BaopuChatController.kt")
            .readText()
        assertTrue("控制器委托接线层（UI→controller→wiring→store）", controller.contains("SimulatedUserWiring.weeklyProbePanel("))
        assertTrue(controller.contains("SimulatedUserWiring.answerWeeklyProbe("))
        // 文案资源中英齐（MissingTranslation 闸）；res XML 不在 SrcRoots 语料内，直接按文件解析
        val zh = resXml("src/main/res/values/strings_baopu_royal.xml")
        val en = resXml("src/main/res/values-en/strings_baopu_royal.xml")
        for (key in listOf("probe_group_title", "probe_group_hint", "probe_already_answered")) {
            assertTrue("中文文案含 $key", zh.contains("name=\"$key\""))
            assertTrue("英文文案含 $key", en.contains("name=\"$key\""))
        }
    }
}
