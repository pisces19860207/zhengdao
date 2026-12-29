// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百二十七批 · 冲突御批重试幂等与 950 去重：
//   稳定事件键（冲突 id＋裁定＋决定时刻；同一本地自然日内重试复用决定时刻，隔日/改裁新键）：
//   同一事件重试不追加御批权威账、不重复触发 950、208 恰一条；208 失败可区分「权威已生效、208 待补」；
//   950 部分写失败不谎报完整成功且重试只补缺项；合法后续新决定不被吞；1504 旧行兼容不改写历史。
package com.example.zhengdao.baopu.agent

import com.example.zhengdao.baopu.DecisionActor
import com.example.zhengdao.baopu.DecisionDraft
import com.example.zhengdao.baopu.DecisionKind
import com.example.zhengdao.baopu.DecisionLedger
import com.example.zhengdao.baopu.inspect.OpinionConflict
import com.example.zhengdao.baopu.inspect.OpinionConflictSide
import com.example.zhengdao.baopu.inspect.Severity
import com.example.zhengdao.baopu.inspect.Source
import com.example.zhengdao.baopu.state.profile.Confidence
import com.example.zhengdao.baopu.state.profile.LookbackOutcome
import com.example.zhengdao.baopu.state.profile.PredictionLedger
import com.example.zhengdao.baopu.state.profile.RejectReason
import com.example.zhengdao.baopu.state.profile.SimulatedUserReading
import com.example.zhengdao.baopu.userprofile.SimulatedUserStore
import com.example.zhengdao.baopu.userprofile.SimulatedUserWiring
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

internal class ConflictRoyalRetryDedupeTest {

    private companion object {
        /** 2026-12-10 12:00 UTC+8（避开午夜，同日/隔日边界稳定）。 */
        const val BASE = 1_796_875_200_000L
        const val DAY = 24L * 60L * 60L * 1000L
    }

    private lateinit var root: File
    private var previousRoot: File? = null

    @Before
    fun setUp() {
        root = Files.createTempDirectory("zd1527-mem").toFile()
        previousRoot = DecisionLedger.installedRoot()
        DecisionLedger.install(root)
        RoyalDecisionLedger.resetForTest()
        SimulatedUserWiring.resetForTest()
        SimulatedUserReading.resetViewForTest()
        SimulatedUserStore.installAppendFailureForTest(null)
    }

    @After
    fun tearDown() {
        SimulatedUserStore.installAppendFailureForTest(null)
        SimulatedUserWiring.resetForTest()
        SimulatedUserReading.resetViewForTest()
        RoyalDecisionLedger.resetForTest()
        DecisionLedger.uninstallForTest()
        previousRoot?.let { DecisionLedger.install(it) }
        root.deleteRecursively()
    }

    private fun conflict(key: String): OpinionConflict = OpinionConflict(
        eventKey = "ev:1527:$key",
        a = OpinionConflictSide("漏账", Severity.CRITICAL, Source.PATROL),
        b = OpinionConflictSide("账实不符", Severity.MAJOR, Source.AUDIT),
        at = BASE - 10_000L,
        evidence = listOf("event:$key"),
    )

    private fun rows() = DecisionLedger.read(root)

    private fun simText(): String = runCatching { SimulatedUserStore.fileIn(root).readText(Charsets.UTF_8) }.getOrDefault("")

    private fun simBytes(): ByteArray = runCatching { SimulatedUserStore.fileIn(root).readBytes() }.getOrDefault(ByteArray(0))

    private fun royalBytes(): ByteArray = runCatching { RoyalDecisionLedger.fileIn(root).readBytes() }.getOrDefault(ByteArray(0))

    private fun royalLines(): Int =
        runCatching { RoyalDecisionLedger.fileIn(root).readText(Charsets.UTF_8).lines().count { it.isNotBlank() } }
            .getOrDefault(0)

    private fun opLines(op: String): Int = simText().lines().count { it.contains("\"op\":\"$op\"") }

    private fun seedPendingPrediction(c: OpinionConflict) {
        val pid = SimulatedUserWiring.predictionIdOf(c.id)
        assertTrue(
            SimulatedUserStore.appendPrediction(
                root,
                PredictionLedger.record(pid, RejectReason.TOO_FAKE, Confidence.LOW, BASE - 5_000L),
            ),
        )
    }

    @Test
    fun `故障窗口_208失败保留卡_重试只补208_重启对账与再次重试幂等`() {
        val c = conflict("fault-window")
        seedPendingPrediction(c)
        assertTrue("用同名目录强制 208 追加失败", DecisionLedger.fileIn(root).mkdirs())

        val first = ConflictRoyalWiring.record(c, RoyalVerdict.REJECT, BASE)
        assertEquals(RoyalConflictStatus.AUTHORITY_EFFECTIVE_PENDING, first.status)
        assertTrue("权威已生效", first.authorityEffective)
        assertTrue("208 待补", first.missing208)
        assertFalse("950 已成功", first.missing950)
        assertNull("208 行尚未写入", first.record)
        assertNotNull("权威行存在", first.decision)
        assertEquals("conflict:${c.id}:reject:$BASE", first.eventKey)
        assertEquals("权威账恰一行", 1, royalLines())
        assertTrue("208 此时为空", rows().isEmpty())
        assertEquals("950 求证一行", 1, opLines(SimulatedUserStore.OP_PROBE))
        assertEquals("950 回看一行", 1, opLines(SimulatedUserStore.OP_REVIEW))
        assertEquals("950 异见一行", 1, opLines(SimulatedUserStore.OP_DISSENT))
        assertEquals(LookbackOutcome.HIT, SimulatedUserStore.load(root).predictions.single().outcome)

        val royalBefore = royalBytes()
        val simBefore = simBytes()
        assertTrue("解除 208 写失败", DecisionLedger.fileIn(root).delete())

        val retry = ConflictRoyalWiring.record(c, RoyalVerdict.REJECT, BASE + 5_000L)
        assertEquals(RoyalConflictStatus.COMPLETE, retry.status)
        assertTrue("重试补齐为完整成功", retry.complete)
        assertNotNull("208 已补", retry.record)
        assertEquals("重试复用同一事件键", first.eventKey, retry.eventKey)
        assertEquals("重试沿用首次决定时刻", BASE, retry.record?.atMs)
        assertTrue("重试不追加权威账", royalBefore.contentEquals(royalBytes()))
        assertTrue("重试不重发已成功的 950", simBefore.contentEquals(simBytes()))
        assertEquals("208 恰一行", 1, rows().size)
        assertEquals(first.eventKey, rows().single().evidence)

        RoyalDecisionLedger.resetForTest()
        SimulatedUserWiring.resetForTest()
        val reconcile = ConflictRoyalWiring.reconcile()
        assertFalse(reconcile.aborted)
        assertEquals(0, reconcile.appended)
        assertEquals(1, reconcile.duplicate)
        assertEquals(1, rows().size)
        assertTrue("重启对账不改权威账", royalBefore.contentEquals(royalBytes()))
        assertTrue("重启对账不重发 950", simBefore.contentEquals(simBytes()))

        val again = ConflictRoyalWiring.record(c, RoyalVerdict.REJECT, BASE + 10_000L)
        assertEquals(RoyalConflictStatus.COMPLETE, again.status)
        assertTrue("208 成功后再次重试不改权威账", royalBefore.contentEquals(royalBytes()))
        assertTrue("208 成功后再次重试不重发 950", simBefore.contentEquals(simBytes()))
        assertEquals("208 仍恰一行", 1, rows().size)
        val reconcile2 = ConflictRoyalWiring.reconcile()
        assertEquals(0, reconcile2.appended)
        assertEquals(1, reconcile2.duplicate)
        assertEquals(1, rows().size)
    }

    @Test
    fun `208失败_先重启对账只补208_之后重试幂等`() {
        val c = conflict("reconcile-first")
        assertTrue(DecisionLedger.fileIn(root).mkdirs())
        val first = ConflictRoyalWiring.record(c, RoyalVerdict.REJECT, BASE)
        assertEquals(RoyalConflictStatus.AUTHORITY_EFFECTIVE_PENDING, first.status)
        val royalBefore = royalBytes()
        val simBefore = simBytes()
        assertTrue(DecisionLedger.fileIn(root).delete())

        RoyalDecisionLedger.resetForTest()
        SimulatedUserWiring.resetForTest()
        val reconcile = ConflictRoyalWiring.reconcile()
        assertEquals(1, reconcile.appended)
        assertEquals(0, reconcile.failed)
        assertEquals(1, rows().size)
        assertEquals("conflict:${c.id}:reject:$BASE", rows().single().evidence)
        assertTrue("对账不重写权威账", royalBefore.contentEquals(royalBytes()))
        assertTrue("对账不重发 950", simBefore.contentEquals(simBytes()))

        val retry = ConflictRoyalWiring.record(c, RoyalVerdict.REJECT, BASE + 3_000L)
        assertEquals(RoyalConflictStatus.COMPLETE, retry.status)
        assertEquals(1, rows().size)
        assertEquals(1, royalLines())
        assertTrue("对账补齐后重试不再写账", royalBefore.contentEquals(royalBytes()))
        assertTrue("对账补齐后重试不再写 950", simBefore.contentEquals(simBytes()))
    }

    @Test
    fun `权威账写失败_不写208不通知950_返回失败_解除后重试各一次`() {
        val c = conflict("authority-fail")
        assertTrue("用同名目录强制御批账追加失败", RoyalDecisionLedger.fileIn(root).mkdirs())
        val failed = ConflictRoyalWiring.record(c, RoyalVerdict.REJECT, BASE)
        assertEquals(RoyalConflictStatus.AUTHORITY_FAILED, failed.status)
        assertFalse("权威未生效", failed.authorityEffective)
        assertNull(failed.record)
        assertNull(failed.decision)
        assertTrue("失败原因可见：${failed.reason}", failed.reason.isNotBlank())
        assertTrue("权威账无幽灵行", RoyalDecisionLedger.replay().isEmpty())
        assertTrue("208 不得先于权威账", rows().isEmpty())
        assertFalse("950 不得收到未落盘裁定的反馈", SimulatedUserStore.fileIn(root).exists())

        assertTrue("解除权威账写失败", RoyalDecisionLedger.fileIn(root).delete())
        val ok = ConflictRoyalWiring.record(c, RoyalVerdict.REJECT, BASE + 1_000L)
        assertEquals(RoyalConflictStatus.COMPLETE, ok.status)
        assertEquals(1, royalLines())
        assertEquals(1, rows().size)
        assertEquals(1, opLines(SimulatedUserStore.OP_MISS))
        assertEquals(1, opLines(SimulatedUserStore.OP_DISSENT))
        assertEquals(0, opLines(SimulatedUserStore.OP_LEARN))

        val again = ConflictRoyalWiring.record(c, RoyalVerdict.REJECT, BASE + 2_000L)
        assertEquals(RoyalConflictStatus.COMPLETE, again.status)
        assertEquals(1, royalLines())
        assertEquals(1, rows().size)
        assertEquals(1, opLines(SimulatedUserStore.OP_MISS))
        assertEquals(1, opLines(SimulatedUserStore.OP_DISSENT))
    }

    @Test
    fun `950异见部分写失败_不谎报完整_重试只补缺项不重复已写`() {
        val c = conflict("dissent-partial")
        SimulatedUserStore.installAppendFailureForTest { it == SimulatedUserStore.OP_DISSENT }
        val first = ConflictRoyalWiring.record(c, RoyalVerdict.REJECT, BASE)
        assertEquals(RoyalConflictStatus.AUTHORITY_EFFECTIVE_PENDING, first.status)
        assertTrue("权威已生效", first.authorityEffective)
        assertTrue("950 反馈待补", first.missing950)
        assertFalse("208 已写", first.missing208)
        assertNotNull(first.record)
        assertTrue("部分成功原因明确：${first.reason}", first.reason.contains("已生效"))
        assertTrue("部分成功原因写明缺项：${first.reason}", first.reason.contains("950 反馈待补"))
        assertEquals(1, royalLines())
        assertEquals(1, rows().size)
        assertEquals("漏否已成功只记一次", 1, opLines(SimulatedUserStore.OP_MISS))
        assertEquals("异见写失败未落", 0, opLines(SimulatedUserStore.OP_DISSENT))

        SimulatedUserStore.installAppendFailureForTest(null)
        val retry = ConflictRoyalWiring.record(c, RoyalVerdict.REJECT, BASE + 2_000L)
        assertEquals(RoyalConflictStatus.COMPLETE, retry.status)
        assertFalse(retry.missing950)
        assertFalse(retry.missing208)
        assertEquals(1, royalLines())
        assertEquals(1, rows().size)
        assertEquals("重试不重复漏否", 1, opLines(SimulatedUserStore.OP_MISS))
        assertEquals("重试补齐异见一条", 1, opLines(SimulatedUserStore.OP_DISSENT))
        assertEquals("此路径不触发画像/词表学习", 0, opLines(SimulatedUserStore.OP_LEARN))
        val state = SimulatedUserStore.load(root)
        assertTrue("画像学习未落", state.profileClaims.isEmpty())
        assertTrue("词表学习未落", state.vocabNotes.isEmpty())

        val again = ConflictRoyalWiring.record(c, RoyalVerdict.REJECT, BASE + 3_000L)
        assertEquals(RoyalConflictStatus.COMPLETE, again.status)
        assertEquals(1, opLines(SimulatedUserStore.OP_MISS))
        assertEquals(1, opLines(SimulatedUserStore.OP_DISSENT))
    }

    @Test
    fun `950回看部分写失败_重试补齐回看且不重复探针与异见`() {
        val c = conflict("review-partial")
        seedPendingPrediction(c)
        SimulatedUserStore.installAppendFailureForTest { it == SimulatedUserStore.OP_REVIEW }
        val first = ConflictRoyalWiring.record(c, RoyalVerdict.REJECT, BASE)
        assertEquals(RoyalConflictStatus.AUTHORITY_EFFECTIVE_PENDING, first.status)
        assertTrue(first.missing950)
        assertFalse(first.missing208)
        assertEquals(1, royalLines())
        assertEquals(1, rows().size)
        assertEquals("求证已落一条", 1, opLines(SimulatedUserStore.OP_PROBE))
        assertEquals("回看写失败未落", 0, opLines(SimulatedUserStore.OP_REVIEW))
        assertEquals("回看失败时异见仍按独立项落盘一条", 1, opLines(SimulatedUserStore.OP_DISSENT))

        SimulatedUserStore.installAppendFailureForTest(null)
        val retry = ConflictRoyalWiring.record(c, RoyalVerdict.REJECT, BASE + 2_000L)
        assertEquals(RoyalConflictStatus.COMPLETE, retry.status)
        assertEquals(1, royalLines())
        assertEquals(1, rows().size)
        assertEquals("求证不重复", 1, opLines(SimulatedUserStore.OP_PROBE))
        assertEquals("回看补齐一条", 1, opLines(SimulatedUserStore.OP_REVIEW))
        assertEquals("异见补齐一条", 1, opLines(SimulatedUserStore.OP_DISSENT))
        assertEquals(LookbackOutcome.HIT, SimulatedUserStore.load(root).predictions.single().outcome)
    }

    @Test
    fun `合法后续新决定_隔日再裁与同日改裁各为新事件不被吞`() {
        val c = conflict("new-decisions")
        val first = ConflictRoyalWiring.record(c, RoyalVerdict.HOLD, BASE)
        assertEquals(RoyalConflictStatus.COMPLETE, first.status)
        assertEquals("conflict:${c.id}:hold:$BASE", first.eventKey)
        assertEquals(1, royalLines())
        assertEquals(1, rows().size)

        val nextDay = ConflictRoyalWiring.record(c, RoyalVerdict.HOLD, BASE + DAY)
        assertEquals(RoyalConflictStatus.COMPLETE, nextDay.status)
        assertEquals("隔日再裁是新事件键", "conflict:${c.id}:hold:${BASE + DAY}", nextDay.eventKey)
        assertEquals(2, royalLines())
        assertEquals(2, rows().size)
        assertEquals(
            setOf("conflict:${c.id}:hold:$BASE", "conflict:${c.id}:hold:${BASE + DAY}"),
            rows().map { it.evidence }.toSet(),
        )

        val changed = ConflictRoyalWiring.record(c, RoyalVerdict.APPROVE, BASE + DAY + 1_000L)
        assertEquals(RoyalConflictStatus.COMPLETE, changed.status)
        assertEquals("改裁是新事件键", "conflict:${c.id}:approve:${BASE + DAY + 1_000L}", changed.eventKey)
        assertEquals(3, royalLines())
        assertEquals(3, rows().size)
        assertEquals(
            setOf(
                "conflict:${c.id}:hold:$BASE",
                "conflict:${c.id}:hold:${BASE + DAY}",
                "conflict:${c.id}:approve:${BASE + DAY + 1_000L}",
            ),
            rows().map { it.evidence }.toSet(),
        )

        val replay = ConflictRoyalWiring.record(c, RoyalVerdict.APPROVE, BASE + DAY + 5_000L)
        assertEquals(RoyalConflictStatus.COMPLETE, replay.status)
        assertEquals("同日同裁定重放不新增事件", 3, royalLines())
        assertEquals(3, rows().size)
    }

    @Test
    fun `1504旧格式行兼容_重试认领旧208不重写历史也不重复权威账`() {
        val c = conflict("legacy-compat")
        assertNotNull(RoyalDecisionLedger.record(c.id, RoyalVerdict.APPROVE, BASE, suggestion = "漏账／账实不符"))
        assertNotNull(
            DecisionLedger.recordTo(
                root,
                DecisionDraft(
                    kind = DecisionKind.ADVISOR_OPINION,
                    actor = DecisionActor.USER,
                    reason = "御案冲突裁决（已批）：漏账／账实不符",
                    evidence = "conflict:${c.id}",
                    before = "PATROL:漏账 ／ AUDIT:账实不符",
                    after = "已批",
                    atMs = BASE,
                    reversible = false,
                ),
            ),
        )
        val legacyBytes = DecisionLedger.fileIn(root).readBytes()
        val simBefore = simBytes()

        val retry = ConflictRoyalWiring.record(c, RoyalVerdict.APPROVE, BASE + 3_000L)
        assertEquals(RoyalConflictStatus.COMPLETE, retry.status)
        assertEquals("旧格式 208 行被认领返回", "conflict:${c.id}", retry.record?.evidence)
        assertEquals("旧事件键仍为稳定键", "conflict:${c.id}:approve:$BASE", retry.eventKey)
        assertEquals(1, royalLines())
        assertEquals(1, rows().size)
        assertTrue("历史 208 行字节不变且不追改", legacyBytes.contentEquals(DecisionLedger.fileIn(root).readBytes()))
        assertTrue("已有 950 反馈不重复写", simBefore.contentEquals(simBytes()))
    }
}
