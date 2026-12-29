// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百七十二批 · 950 拟真用户反馈写入一致性（P1，776/950 返修）：
//   R1 游标逐消息推进：学习写失败停在成功消息，重试补齐且不重复；
//   R2 reason/learn、probe/review 半写可识别补写、重试幂等；
//   R3 御批权威账落盘成功才更内存/通知 950，写失败不通知，重复御批不重复记；
//   R4 applyVocabFix 两笔追加均看返回值，写失败不虚报 vocab_fix。
package com.example.zhengdao.baopu.userprofile

import com.example.zhengdao.baopu.DecisionLedger
import com.example.zhengdao.baopu.agent.ConflictRoyalWiring
import com.example.zhengdao.baopu.agent.RoyalConflictStatus
import com.example.zhengdao.baopu.agent.OpinionWiring
import com.example.zhengdao.baopu.agent.RoyalDecisionLedger
import com.example.zhengdao.baopu.agent.RoyalVerdict
import com.example.zhengdao.baopu.inspect.OpinionConflict
import com.example.zhengdao.baopu.inspect.OpinionConflictSide
import com.example.zhengdao.baopu.inspect.Severity
import com.example.zhengdao.baopu.inspect.Source
import com.example.zhengdao.baopu.state.profile.CalibrationActionKind
import com.example.zhengdao.baopu.state.profile.Confidence
import com.example.zhengdao.baopu.state.profile.DissentCase
import com.example.zhengdao.baopu.state.profile.LearningTarget
import com.example.zhengdao.baopu.state.profile.LookbackOutcome
import com.example.zhengdao.baopu.state.profile.PredictionLedger
import com.example.zhengdao.baopu.state.profile.ProbeAnswer
import com.example.zhengdao.baopu.state.profile.ProfileLayer
import com.example.zhengdao.baopu.state.profile.RejectReason
import com.example.zhengdao.baopu.state.profile.SimUserFeedback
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

internal class SimulatedUserWriteConsistencyTest {

    private companion object {
        const val BASE = 1_796_875_200_000L
        const val DAY = 24L * 60L * 60L * 1000L
    }

    private lateinit var root: File
    private lateinit var productsDir: File
    private var previousRoot: File? = null

    @Before
    fun setUp() {
        root = Files.createTempDirectory("zd1472-mem").toFile()
        productsDir = Files.createTempDirectory("zd1472-products").toFile()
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

    private fun conflict(key: String): OpinionConflict =
        OpinionConflict(
            eventKey = "ev:1472:$key",
            a = OpinionConflictSide("太假", Severity.MAJOR, Source.AUDIT),
            b = OpinionConflictSide("太套路", Severity.MAJOR, Source.PATROL),
            at = BASE - 10_000L,
            evidence = listOf("event:$key"),
        )

    private fun state(): SimulatedUserState = SimulatedUserStore.load(root)

    private fun ledgerText(): String = SimulatedUserStore.fileIn(root).readText(Charsets.UTF_8)

    private fun opLines(op: String): Int = ledgerText().lines().count { it.contains("\"op\":\"$op\"") }

    /** 真实上浮：写 `.conflicts.jsonl`（与 LoopEscalation.surfaceUnresolved 同一落点/同一函数）。 */
    private fun surface(vararg conflicts: OpinionConflict) {
        val written = OpinionWiring.recordConflicts(conflicts.toList(), BASE - 5_000L)
        assertEquals("冲突旁证应真写入", conflicts.size, written)
    }

    /** 旧格式异见行（1503 之前无 cardKey 字段）：直接追加原样 JSON，模拟升级前的历史账。 */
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
    fun R1_游标逐消息推进_学习失败停在成功消息_重试不丢不重() {
        val rows = listOf(
            UserMessageRow(10L, BASE - 3_000L, "太假，受不了"),
            UserMessageRow(11L, BASE - 2_000L, "太套路"),
        )
        var learnCalls = 0
        SimulatedUserStore.installAppendFailureForTest { op ->
            op == SimulatedUserStore.OP_LEARN && ++learnCalls == 2
        }
        val first = SimulatedUserWiring.settleRows(root, productsDir, rows, BASE)
        assertTrue("第二条学习写失败必须上报 failed：${first.summary}", first.failed > 0)
        val mid = state()
        assertEquals("游标停在已成功的第一条", 10L, mid.lastMessageId)
        assertEquals("两条理由均已识别（不在失败处丢表达）", 2, mid.explicitReasons.size)
        assertEquals("只有第一条画像学习已落盘", 1, mid.profileClaims.size)
        assertTrue("失败的那条学习未落盘", mid.profileClaims.none { it.text == "不要「太套路」" })
        assertEquals("游标行只落第一条", 1, opLines(SimulatedUserStore.OP_CURSOR))

        SimulatedUserStore.installAppendFailureForTest(null)
        val second = SimulatedUserWiring.settleRows(root, productsDir, rows, BASE + 1_000L)
        assertEquals("重试不再有写失败：${second.summary}", 0, second.failed)
        val done = state()
        assertEquals("游标推进到第二条", 11L, done.lastMessageId)
        assertEquals("理由不重复", 2, done.explicitReasons.size)
        assertEquals("画像学习补齐且不重复", 2, done.profileClaims.size)
        assertTrue(done.profileClaims.any { it.text == "不要「太套路」" })
        assertEquals("已落盘理由行仅两笔", 2, opLines(SimulatedUserStore.OP_REASON))
        assertEquals("已落盘学习行仅两笔", 2, opLines(SimulatedUserStore.OP_LEARN))
        assertEquals("游标行两条", 2, opLines(SimulatedUserStore.OP_CURSOR))

        SimulatedUserWiring.settleRows(root, productsDir, rows, BASE + 2_000L)
        val again = state()
        assertEquals(11L, again.lastMessageId)
        assertEquals(2, again.explicitReasons.size)
        assertEquals(2, again.profileClaims.size)
        assertEquals(2, opLines(SimulatedUserStore.OP_CURSOR))
    }

    @Test
    fun R2_理由与学习半写双向可恢复且不重复() {
        // 半写 A：只有理由行，学习行缺失
        val reasonAt = BASE - 6_000L
        val reason = ExplicitReason(RejectReason.TOO_SLOW, "太慢", reasonAt)
        assertTrue(SimulatedUserStore.appendReason(root, reason))
        val report = SimulatedUserWiring.tick(root, productsDir, listOf(reason), BASE)
        assertEquals("缺学习半笔可补写：${report.summary}", 0, report.failed)
        var s = state()
        assertEquals(1, s.explicitReasons.size)
        assertEquals(1, s.profileClaims.size)
        assertEquals("不要「太慢」", s.profileClaims.single().text)
        SimulatedUserWiring.tick(root, productsDir, listOf(reason), BASE + 1_000L)
        s = state()
        assertEquals("重试不重复理由", 1, s.explicitReasons.size)
        assertEquals("重试不重复学习", 1, s.profileClaims.size)

        // 半写 B：只有学习行，理由行缺失（清掉账文件换一题重来）
        assertTrue(SimulatedUserStore.fileIn(root).delete())
        val reasonAt2 = BASE - 5_000L
        val reason2 = ExplicitReason(RejectReason.TOO_FAKE, "太假", reasonAt2)
        assertTrue(
            SimulatedUserStore.appendLearn(
                root, LearningTarget.PROFILE, ProfileLayer.TASTE, "不要「太假」", "太假", reasonAt2,
            ),
        )
        val report2 = SimulatedUserWiring.tick(root, productsDir, listOf(reason2), BASE)
        assertEquals("缺理由半笔可补写：${report2.summary}", 0, report2.failed)
        s = state()
        assertEquals(1, s.explicitReasons.size)
        assertEquals(1, s.profileClaims.size)
        assertEquals(RejectReason.TOO_FAKE, s.explicitReasons.single().reason)
        SimulatedUserWiring.tick(root, productsDir, listOf(reason2), BASE + 1_000L)
        s = state()
        assertEquals(1, s.explicitReasons.size)
        assertEquals(1, s.profileClaims.size)
    }

    @Test
    fun R2_求证与回看半写双向可恢复且不重复() {
        // 半写 A：预测 + 求证回答已落，回看缺失
        val cProbe = conflict("half-probe")
        val pid = SimulatedUserWiring.predictionIdOf(cProbe.id)
        assertTrue(
            SimulatedUserStore.appendPrediction(
                root, PredictionLedger.record(pid, RejectReason.TOO_FAKE, Confidence.LOW, BASE - 5_000L),
            ),
        )
        assertTrue(
            SimulatedUserStore.appendProbe(
                root, SimulatedUserLoop.recordProbeAnswer(pid, ProbeAnswer.PLUS, BASE),
            ),
        )
        assertNotNull(ConflictRoyalWiring.record(cProbe, RoyalVerdict.REJECT, BASE))
        var s = state()
        assertEquals(LookbackOutcome.HIT, s.predictions.single { it.id == pid }.outcome)
        assertEquals("求证回答不重复", 1, s.probes.count { it.predictionId == pid })
        assertEquals("回看补齐一笔", 1, opLines(SimulatedUserStore.OP_REVIEW))
        assertNotNull(ConflictRoyalWiring.record(cProbe, RoyalVerdict.REJECT, BASE))
        s = state()
        assertEquals("重复御批不重复求证", 1, s.probes.count { it.predictionId == pid })
        assertEquals("重复御批不重复回看", 1, opLines(SimulatedUserStore.OP_REVIEW))

        // 半写 B：预测 + 回看已落，求证回答缺失
        val cReview = conflict("half-review")
        val pid2 = SimulatedUserWiring.predictionIdOf(cReview.id)
        val now2 = BASE + 1_000L
        assertTrue(
            SimulatedUserStore.appendPrediction(
                root, PredictionLedger.record(pid2, RejectReason.TOO_FAKE, Confidence.LOW, now2 - 5_000L),
            ),
        )
        assertTrue(SimulatedUserStore.appendReview(root, pid2, SimUserFeedback.REJECTED, now2))
        assertNotNull(ConflictRoyalWiring.record(cReview, RoyalVerdict.REJECT, now2))
        s = state()
        assertEquals(LookbackOutcome.HIT, s.predictions.single { it.id == pid2 }.outcome)
        assertEquals("缺的求证回答补齐一笔", 1, s.probes.count { it.predictionId == pid2 })
        assertTrue(s.probes.any { it.predictionId == pid2 && it.answer == ProbeAnswer.PLUS })
        assertEquals("回看不重复补写", 2, opLines(SimulatedUserStore.OP_REVIEW))
    }

    @Test
    fun R3_权威账写失败不更内存不通知_恢复后落账且反馈只记一笔() {
        val ledgerPath = RoyalDecisionLedger.fileIn(root)
        assertTrue("用同名目录强制御批账追加失败", ledgerPath.mkdirs())
        val c = conflict("ledger-fail")
        val failed = ConflictRoyalWiring.record(c, RoyalVerdict.REJECT, BASE)
        assertEquals("御批账未落盘不得返回裁定", RoyalConflictStatus.AUTHORITY_FAILED, failed.status)
        assertNull("失败时无裁定行", failed.decision)
        assertNull("失败时无 208 行", failed.record)
        assertTrue("replay 不得显示未落盘裁定", RoyalDecisionLedger.replay().isEmpty())
        assertTrue("压制表不得看幽灵裁定", RoyalDecisionLedger.suppressedIds(BASE).isEmpty())
        assertTrue("208 不得先于权威账落盘", DecisionLedger.read(root).isEmpty())
        assertFalse("950 不得收到未落盘裁定的反馈", SimulatedUserStore.fileIn(root).exists())

        assertTrue(ledgerPath.delete())
        assertNotNull("强制失败解除后同笔可重试", ConflictRoyalWiring.record(c, RoyalVerdict.REJECT, BASE))
        assertTrue("御批权威账真落盘", ledgerPath.isFile)
        assertEquals(1, RoyalDecisionLedger.replay().size)
        assertEquals("208 随后落一笔", 1, DecisionLedger.read(root).size)
        var s = state()
        assertEquals("漏否记一笔", 1, s.misses.size)
        assertEquals("异见记一笔", 1, s.dissents.size)
        assertEquals(1, opLines(SimulatedUserStore.OP_MISS))
        assertEquals(1, opLines(SimulatedUserStore.OP_DISSENT))

        SimulatedUserWiring.tick(root, productsDir, emptyList(), BASE + 1_000L)
        s = state()
        assertEquals("收工同步回放不重复漏否", 1, s.misses.size)
        assertEquals("收工同步回放不重复异见", 1, s.dissents.size)
        assertEquals(1, opLines(SimulatedUserStore.OP_MISS))
        assertEquals(1, opLines(SimulatedUserStore.OP_DISSENT))
    }

    @Test
    fun R4_修词表落盘失败不虚报_两次追加失败均可重试补齐() {
        val t0 = BASE - 20_000L
        for (i in 0 until 8) {
            val pid = "p:h$i"
            assertTrue(
                SimulatedUserStore.appendPrediction(
                    root, PredictionLedger.record(pid, RejectReason.TOO_FAKE, Confidence.LOW, t0),
                ),
            )
            assertTrue(SimulatedUserStore.appendReview(root, pid, SimUserFeedback.REJECTED, t0 + 500L))
        }
        for (i in 8 until 11) {
            val pid = "p:f$i"
            assertTrue(
                SimulatedUserStore.appendPrediction(
                    root, PredictionLedger.record(pid, RejectReason.TOO_FAKE, Confidence.LOW, t0),
                ),
            )
            assertTrue(SimulatedUserStore.appendReview(root, pid, SimUserFeedback.ACCEPTED, t0 + 500L))
        }
        assertTrue(
            SimulatedUserStore.appendMiss(
                root, PredictionLedger.recordMiss(t0 + 600L, "late", RejectReason.UNKNOWN, "用户驳：late"),
            ),
        )
        val nextMonth = BASE + 41L * DAY
        val month = SimulatedUserWiring.monthKeyOf(nextMonth)

        // 1) learn 追加失败：不得落 action，也不得落 calibration 假称 vocab_fix
        SimulatedUserStore.installAppendFailureForTest { it == SimulatedUserStore.OP_LEARN }
        val failLearn = SimulatedUserWiring.tick(root, productsDir, emptyList(), nextMonth)
        assertTrue("learn 失败须上报", failLearn.failed > 0)
        var s = state()
        assertEquals("learn 失败不落 action", 0, s.actions.size)
        assertEquals("learn 失败无词表修订", 0, s.vocabNotes.size)
        assertTrue("learn 失败不落 calibration", s.calibrations.none { it.month == month })

        // 2) action 追加失败：learn 可先落，但不得虚报 vocab_fix
        SimulatedUserStore.installAppendFailureForTest { it == SimulatedUserStore.OP_ACTION }
        val failAction = SimulatedUserWiring.tick(root, productsDir, emptyList(), nextMonth + 1_000L)
        assertTrue("action 失败须上报", failAction.failed > 0)
        s = state()
        assertEquals("action 失败不落动作", 0, s.actions.size)
        assertEquals("learn 半笔可识别", 1, s.vocabNotes.size)
        assertTrue("action 失败不落 calibration", s.calibrations.none { it.month == month })

        // 3) 解除失败：补 action 与 calibration，词表修订不重复
        SimulatedUserStore.installAppendFailureForTest(null)
        val ok = SimulatedUserWiring.tick(root, productsDir, emptyList(), nextMonth + 2_000L)
        assertEquals("重试成功：${ok.summary}", 0, ok.failed)
        s = state()
        assertEquals("动作只一笔", 1, s.actions.size)
        assertEquals(CalibrationActionKind.VOCAB_FIX, s.actions.single().kind)
        assertEquals("词表修订只一笔", 1, s.vocabNotes.size)
        val cal = s.calibrations.single { it.month == month }
        assertEquals("成功后才报 vocab_fix", "vocab_fix", cal.action)
    }

    @Test
    fun R2_同毫秒不同卡异见各留一条_同卡重放不双记() {
        val cA = conflict("same-ms-a")
        val cB = conflict("same-ms-b").copy(
            a = OpinionConflictSide("太假B", Severity.MAJOR, Source.AUDIT),
        )
        assertNotNull(ConflictRoyalWiring.record(cA, RoyalVerdict.REJECT, BASE))
        assertNotNull(ConflictRoyalWiring.record(cB, RoyalVerdict.REJECT, BASE))
        var s = state()
        assertEquals("同毫秒同裁定的不同卡必须各留一条异见", 2, s.dissents.size)
        assertEquals(
            setOf("太假／太套路", "太假B／太套路"),
            s.dissents.map { it.suggestion }.toSet(),
        )
        assertNotNull("同卡同时刻重放不重复异见", ConflictRoyalWiring.record(cA, RoyalVerdict.REJECT, BASE))
        s = state()
        assertEquals("同卡同时刻重放不重复异见", 2, s.dissents.size)
    }

    @Test
    fun R4_月重放写失败不得落校准_重试补齐两笔() {
        val t0 = BASE - 20_000L
        assertTrue(
            SimulatedUserStore.appendPrediction(
                root, PredictionLedger.record("p:replay", RejectReason.TOO_FAKE, Confidence.LOW, t0),
            ),
        )
        assertTrue(
            SimulatedUserStore.appendReview(root, "p:replay", SimUserFeedback.REJECTED, t0 + 500L),
        )
        val nextMonth = BASE + 41L * DAY
        val month = SimulatedUserWiring.monthKeyOf(nextMonth)
        SimulatedUserStore.installAppendFailureForTest { it == SimulatedUserStore.OP_REPLAY_ROUND }
        val failed = SimulatedUserWiring.tick(root, productsDir, emptyList(), nextMonth)
        assertTrue("回放写失败须上报：${failed.summary}", failed.failed > 0)
        var s = state()
        assertEquals("回放失败不落重放行", 0, s.replayRounds.size)
        assertEquals("回放失败不得先落校准（否则下跳早退永久漏回放）", 0, s.calibrations.size)

        SimulatedUserStore.installAppendFailureForTest(null)
        val ok = SimulatedUserWiring.tick(root, productsDir, emptyList(), nextMonth + 1_000L)
        assertEquals("重试成功：${ok.summary}", 0, ok.failed)
        s = state()
        assertEquals(1, s.replayRounds.size)
        assertEquals(1, s.calibrations.size)
        assertEquals(month, s.calibrations.single().month)
        SimulatedUserWiring.tick(root, productsDir, emptyList(), nextMonth + 2_000L)
        s = state()
        assertEquals("重放不回潮", 1, s.replayRounds.size)
        assertEquals("校准不重复", 1, s.calibrations.size)
    }

    // ── 1503：异见同毫秒去重边界（卡片键为真正身份；建议原文独立保存）──────────

    @Test
    fun R1_1503_同毫秒不同卡_有建议与缺建议回退各留一条() {
        val cA = conflict("fallback-a")
        surface(cA)
        assertNotNull(ConflictRoyalWiring.record(cA, RoyalVerdict.REJECT, BASE))
        val cardB = "cf:ev:1472:fallback-b:missing"
        assertNotNull(RoyalDecisionLedger.record(cardB, RoyalVerdict.REJECT, BASE))
        var s = state()
        assertEquals("实时入口只落有建议原文的那张卡", 1, s.dissents.size)
        assertEquals(cA.id, s.dissents.single().cardKey)
        assertEquals("太假／太套路", s.dissents.single().suggestion)

        // 收工同步：A 按卡片键去重；B 无旁证 ⇒ suggestionOf 回退成 cardKey，仍必须单独留一条
        val report = SimulatedUserWiring.tick(root, productsDir, emptyList(), BASE + 1_000L)
        assertEquals("收工同步不报失败：${report.summary}", 0, report.failed)
        s = state()
        assertEquals("同毫秒同裁定不同卡各留一条（第一张有建议、第二张缺建议回退）", 2, s.dissents.size)
        val a = s.dissents.single { it.cardKey == cA.id }
        val b = s.dissents.single { it.cardKey == cardB }
        assertEquals("太假／太套路", a.suggestion)
        assertEquals("缺建议回退值独立保存，不兼作身份", cardB, b.suggestion)
        assertTrue("两张卡同裁定同时刻", a.userDecision == "已驳" && b.userDecision == "已驳" && a.atMs == BASE && b.atMs == BASE)
        assertEquals("落盘异见行两笔", 2, opLines(SimulatedUserStore.OP_DISSENT))
        assertTrue("落盘行带卡片键", ledgerText().contains("\"cardKey\":\"$cardB\""))
    }

    @Test
    fun R1_1503_不同卡建议原文相同_同毫秒同裁定各留一条() {
        val c1 = conflict("same-text-a")
        val c2 = conflict("same-text-b")
        surface(c1, c2)
        assertNotNull(ConflictRoyalWiring.record(c1, RoyalVerdict.REJECT, BASE))
        assertNotNull(ConflictRoyalWiring.record(c2, RoyalVerdict.REJECT, BASE))
        val s = state()
        assertEquals("不同卡相同建议原文不得互相吞掉", 2, s.dissents.size)
        assertEquals(setOf(c1.id, c2.id), s.dissents.map { it.cardKey }.toSet())
        assertEquals(setOf("太假／太套路"), s.dissents.map { it.suggestion }.toSet())
        assertEquals(2, opLines(SimulatedUserStore.OP_DISSENT))
    }

    @Test
    fun R1_1503_不同卡建议都缺失回退_同毫秒同裁定各留一条() {
        val k1 = "cf:ev:1472:no-evidence-1"
        val k2 = "cf:ev:1472:no-evidence-2"
        assertNotNull(RoyalDecisionLedger.record(k1, RoyalVerdict.REJECT, BASE))
        assertNotNull(RoyalDecisionLedger.record(k2, RoyalVerdict.REJECT, BASE))
        assertEquals("实时入口缺建议原文不落盘", 0, state().dissents.size)
        SimulatedUserWiring.tick(root, productsDir, emptyList(), BASE + 1_000L)
        val s = state()
        assertEquals("两张卡都缺建议回退也必须各留一条", 2, s.dissents.size)
        assertEquals(setOf(k1, k2), s.dissents.map { it.cardKey }.toSet())
        assertEquals(setOf(k1, k2), s.dissents.map { it.suggestion }.toSet())
        assertEquals(2, opLines(SimulatedUserStore.OP_DISSENT))
    }

    @Test
    fun R1_1503_同卡同裁定同毫秒重放_有建议与缺建议两方向都幂等() {
        val cReal = conflict("idem-real")
        surface(cReal)
        assertNotNull(ConflictRoyalWiring.record(cReal, RoyalVerdict.REJECT, BASE))
        assertNotNull(ConflictRoyalWiring.record(cReal, RoyalVerdict.REJECT, BASE))
        SimulatedUserWiring.tick(root, productsDir, emptyList(), BASE + 1_000L)
        var s = state()
        assertEquals("同卡有建议原文重放只留一条", 1, s.dissents.size)
        assertEquals(cReal.id, s.dissents.single().cardKey)
        assertEquals("太假／太套路", s.dissents.single().suggestion)

        val kFallback = "cf:ev:1472:idem-fallback"
        assertNotNull(RoyalDecisionLedger.record(kFallback, RoyalVerdict.REJECT, BASE))
        assertNotNull(RoyalDecisionLedger.record(kFallback, RoyalVerdict.REJECT, BASE))
        SimulatedUserWiring.tick(root, productsDir, emptyList(), BASE + 1_000L)
        s = state()
        assertEquals("同卡缺建议回退重放只留一条", 2, s.dissents.size)
        val fb = s.dissents.single { it.cardKey == kFallback }
        assertEquals(kFallback, fb.suggestion)
        SimulatedUserWiring.tick(root, productsDir, emptyList(), BASE + 2_000L)
        assertEquals("再次收工仍不双记", 2, state().dissents.size)
    }

    @Test
    fun R2_1503_旧格式行无cardKey_读入混存存回语义与迁移规则() {
        val legacySuggestion = "太假／太套路"
        appendLegacyDissent(legacySuggestion, "已驳", BASE)
        var s = state()
        assertEquals("旧行缺 cardKey 仍能读", 1, s.dissents.size)
        val legacy = s.dissents.single()
        assertEquals("旧行不伪造卡片键", "", legacy.cardKey)
        assertTrue(legacy.legacy)
        assertEquals(legacySuggestion, legacy.suggestion)

        // 新行（不同卡、不同建议）与旧行混存：互不吞
        assertTrue(SimulatedUserStore.appendDissent(root, DissentCase("新建议", "已驳", BASE, "card-new")))
        s = state()
        assertEquals("旧行与新行混存各留一条", 2, s.dissents.size)
        assertTrue(s.dissents.any { it.cardKey == "" && it.suggestion == legacySuggestion })
        assertTrue(s.dissents.any { it.cardKey == "card-new" && it.suggestion == "新建议" })

        // 迁移规则：旧行缺键只能按旧三元组（建议＋裁定＋时刻）识别，同建议同裁定同刻的新卡不双记
        assertTrue(SimulatedUserStore.appendDissent(root, DissentCase(legacySuggestion, "已驳", BASE, "card-other")))
        s = state()
        assertEquals("旧行按旧三元组去重，升级重放不双记", 2, s.dissents.size)

        // 新行按卡片键去重：同卡同裁定同刻不同建议也视为重复；不同卡同建议各留
        assertTrue(SimulatedUserStore.appendDissent(root, DissentCase("另一建议", "已驳", BASE, "card-new")))
        assertTrue(SimulatedUserStore.appendDissent(root, DissentCase("新建议", "已驳", BASE, "card-third")))
        s = state()
        assertEquals("新行按卡片键判重，不同卡同建议并存", 3, s.dissents.size)
        assertEquals(setOf("", "card-new", "card-third"), s.dissents.map { it.cardKey }.toSet())
        assertEquals(
            "新行建议原文独立保存，不被卡片键覆盖",
            "新建议",
            s.dissents.single { it.cardKey == "card-new" }.suggestion,
        )

        // 存回（append-only）：旧行原样保留无 cardKey，新行带 cardKey；重启再读语义一致
        val rawLines = ledgerText().lines().filter { it.contains("\"op\":\"${SimulatedUserStore.OP_DISSENT}\"") }
        assertEquals("文件为追加不改写：5 条原始行", 5, rawLines.size)
        assertFalse("旧行原样无 cardKey", rawLines[0].contains("cardKey"))
        assertTrue("新行写 cardKey", rawLines[1].contains("\"cardKey\":\"card-new\""))
        val reloaded = SimulatedUserStore.load(root)
        assertEquals("重启再读仍 3 条（旧行按旧三元组、新行按卡片键）", 3, reloaded.dissents.size)
        assertEquals(setOf("", "card-new", "card-third"), reloaded.dissents.map { it.cardKey }.toSet())
    }

    @Test
    fun R2_1503_旧行在册时真实入口与收工同步不双记_不伪造卡片键() {
        appendLegacyDissent("太假／太套路", "已驳", BASE)
        val c = conflict("legacy-sync")
        surface(c)
        assertNotNull(ConflictRoyalWiring.record(c, RoyalVerdict.REJECT, BASE))
        SimulatedUserWiring.tick(root, productsDir, emptyList(), BASE + 1_000L)
        val s = state()
        assertEquals("旧行按旧三元组识别，升级后真实入口与收工重放不双记", 1, s.dissents.size)
        assertEquals("旧行保持无卡片键，不伪造历史关联", "", s.dissents.single().cardKey)
        assertEquals("太假／太套路", s.dissents.single().suggestion)
        assertEquals(1, opLines(SimulatedUserStore.OP_DISSENT))
    }
}
