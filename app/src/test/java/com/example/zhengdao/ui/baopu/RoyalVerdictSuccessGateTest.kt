// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百九十八批 · 御批成功回执闸（P1，1472 后续缺口）：
//   R1 普通御案／冲突御案两条入口都由权威账 record 的返回值决定后续；
//   R2 失败注入（record 返回 null）⇒ 不 onUserSignal、不 onPicked、不 tick、卡片仍在；
//      恢复后重试只成功消费一次；变异与源码闸证明学习层无独立消费口；
//   R3 不回归 1472「先写权威账再内存/通知」成功语义。
package com.example.zhengdao.ui.baopu

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.DecisionActor
import com.example.zhengdao.baopu.DecisionDraft
import com.example.zhengdao.baopu.DecisionKind
import com.example.zhengdao.baopu.DecisionLedger
import com.example.zhengdao.baopu.agent.ConflictRoyalWiring
import com.example.zhengdao.baopu.agent.RoyalConflictResult
import com.example.zhengdao.baopu.agent.LearnWiring
import com.example.zhengdao.baopu.agent.RoyalDecision
import com.example.zhengdao.baopu.agent.RoyalDecisionLedger
import com.example.zhengdao.baopu.agent.RoyalVerdict
import com.example.zhengdao.baopu.agent.UserSignal
import com.example.zhengdao.baopu.inspect.OpinionConflict
import com.example.zhengdao.baopu.inspect.OpinionConflictSide
import com.example.zhengdao.baopu.inspect.Severity
import com.example.zhengdao.baopu.inspect.Source
import com.example.zhengdao.baopu.userprofile.SimulatedUserStore
import com.example.zhengdao.baopu.userprofile.SimulatedUserWiring
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

internal class RoyalVerdictSuccessGateTest {

    private companion object {
        const val BASE = 1_796_875_200_000L
        const val GIST = "测试类"
        const val OPINION_ID = "op:1498"
    }

    private lateinit var root: File
    private lateinit var productsDir: File
    private var previousRoot: File? = null

    @Before
    fun setUp() {
        root = Files.createTempDirectory("zd1498-mem").toFile()
        productsDir = Files.createTempDirectory("zd1498-products").toFile()
        previousRoot = DecisionLedger.installedRoot()
        DecisionLedger.install(root)
        RoyalDecisionLedger.resetForTest()
        LearnWiring.resetForTest()
        SimulatedUserWiring.resetForTest()
    }

    @After
    fun tearDown() {
        SimulatedUserWiring.resetForTest()
        LearnWiring.resetForTest()
        RoyalDecisionLedger.resetForTest()
        DecisionLedger.uninstallForTest()
        previousRoot?.let { DecisionLedger.install(it) }
        root.deleteRecursively()
        productsDir.deleteRecursively()
    }

    private fun conflict(key: String): OpinionConflict = OpinionConflict(
        eventKey = "ev:1498:$key",
        a = OpinionConflictSide("太假", Severity.MAJOR, Source.AUDIT),
        b = OpinionConflictSide("太套路", Severity.MAJOR, Source.PATROL),
        at = BASE - 10_000L,
        evidence = listOf("event:$key"),
    )

    private fun opLines(op: String): Int =
        SimulatedUserStore.fileIn(root).readText(Charsets.UTF_8).lines().count { it.contains("\"op\":\"$op\"") }

    // ── R1/R2：注入 record 失败，两条入口各验一次 ─────────────────────────────

    @Test
    fun R1_普通御案_record失败不学习不推进_恢复后重试只消费一次() {
        var fail = true
        var learnCalls = 0
        var tick = 0
        val recordArgs = mutableListOf<Pair<String, RoyalVerdict>>()

        fun pick(): RoyalVerdictReceipt = RoyalVerdictGate.ordinary(
            opinionId = OPINION_ID,
            verdict = RoyalVerdict.APPROVE,
            record = { id, v ->
                recordArgs += id to v
                if (fail) null else RoyalDecision(id, v, BASE)
            },
            onLearned = { learnCalls += 1 },
            onAdvance = { tick += 1 },
            failureReason = { "账没落上（IOException）" },
        )

        val failed = pick()
        assertFalse("权威账失败不得给成功回执", failed.confirmed)
        assertTrue("失败必须给用户可见原因：${failed.reason}", failed.reason.contains("御批没记上"))
        assertTrue("原因须带落账失败细节：${failed.reason}", failed.reason.contains("账没落上"))
        assertEquals("失败不触发学习", 0, learnCalls)
        assertEquals("失败不推进 UI 进度（原卡仍在，可重试）", 0, tick)
        assertEquals("失败时原意见 id 与裁定未被改动", listOf(OPINION_ID to RoyalVerdict.APPROVE), recordArgs)

        fail = false
        val ok = pick()
        assertTrue("恢复后重试必须成功", ok.confirmed)
        assertEquals("成功回执无错误文案", "", ok.reason)
        assertEquals("恢复后只成功消费一次学习", 1, learnCalls)
        assertEquals("恢复后只推进一次", 1, tick)
    }

    @Test
    fun R1_冲突御案_record失败不触发onPicked_恢复后重试只消费一次() {
        var fail = true
        var picked = 0
        val c = conflict("inject")
        val recordArgs = mutableListOf<Pair<String, RoyalVerdict>>()

        fun pick(): RoyalVerdictReceipt = RoyalVerdictGate.conflict(
            conflict = c,
            verdict = RoyalVerdict.REJECT,
            record = { cf, v ->
                recordArgs += cf.id to v
                if (fail) {
                    RoyalConflictResult.failed("未装配落点")
                } else {
                    val rec = DecisionLedger.record(
                        DecisionDraft(
                            kind = DecisionKind.ADVISOR_OPINION,
                            actor = DecisionActor.USER,
                            reason = "test",
                            evidence = "conflict:${cf.id}:${v.wire}:$BASE",
                            before = "a",
                            after = v.cn,
                            atMs = BASE,
                            reversible = false,
                        ),
                    )!!
                    RoyalConflictResult.complete(rec, RoyalDecision(cf.id, v, BASE), "conflict:${cf.id}:${v.wire}:$BASE")
                }
            },
            onAdvance = { picked += 1 },
            failureReason = { "未装配落点" },
        )

        val failed = pick()
        assertFalse("权威账失败不得给成功回执", failed.confirmed)
        assertTrue("失败给用户可见原因：${failed.reason}", failed.reason.contains("未装配落点"))
        assertEquals("失败不触发 onPicked", 0, picked)
        assertEquals("原冲突与裁定原样保留供重试", listOf(c.id to RoyalVerdict.REJECT), recordArgs)

        fail = false
        val ok = pick()
        assertTrue("恢复后重试成功", ok.confirmed)
        assertEquals("重试只成功消费一次", 1, picked)
    }

    // ── R2/R3：真实权威账失败注入（与 1472 R3 同款目录占名手法）──────────────

    @Test
    fun R2_普通御案真账写失败不学习不推进_恢复重试只记一笔() {
        val ledgerPath = RoyalDecisionLedger.fileIn(root)
        assertTrue("用同名目录强制御批账追加失败", ledgerPath.mkdirs())
        var tick = 0

        fun pick(): RoyalVerdictReceipt = RoyalVerdictGate.ordinary(
            opinionId = OPINION_ID,
            verdict = RoyalVerdict.REJECT,
            record = { id, v -> RoyalDecisionLedger.record(id, v, BASE) },
            onLearned = { LearnWiring.onUserSignal(UserSignal.ofRoyal(it), GIST, OPINION_ID, BASE) },
            onAdvance = { tick += 1 },
            failureReason = { RoyalDecisionLedger.lastError },
        )

        val failed = pick()
        assertFalse("真账写失败不得确认", failed.confirmed)
        assertTrue("失败原因来自权威账：${failed.reason}", failed.reason.contains("账没落上"))
        assertEquals("不 tick", 0, tick)
        assertEquals("不触发学习信号", 0, LearnWiring.signalsOf(GIST).size)
        assertTrue("权威账不得出现幽灵裁定", RoyalDecisionLedger.replay().isEmpty())
        assertTrue("压制表不得看幽灵裁定（原卡仍在）", RoyalDecisionLedger.suppressedIds(BASE).isEmpty())
        assertFalse("1472 的 950 反馈不得提前触发", SimulatedUserStore.fileIn(root).exists())
        assertTrue("失败时 lastError 非空", RoyalDecisionLedger.lastError != null)

        assertTrue(ledgerPath.delete())
        val ok = pick()
        assertTrue("解除失败后重试成功", ok.confirmed)
        assertEquals("lastError 成功后清零", null, RoyalDecisionLedger.lastError)
        assertEquals("只成功推进一次", 1, tick)
        assertEquals("学习信号只一笔（不会因失败提前消费）", 1, LearnWiring.signalsOf(GIST).size)
        assertEquals("权威账只一笔", 1, RoyalDecisionLedger.replay().size)
        assertTrue("成功后原卡才从队列划掉", RoyalDecisionLedger.suppressedIds(BASE).contains(OPINION_ID))
        assertEquals("950 反馈只记一笔", 1, opLines(SimulatedUserStore.OP_MISS))
        assertEquals("重试成功后无错误残留", "", ok.reason)
    }

    @Test
    fun R2_冲突御案真账写失败不触发onPicked不写208不反馈_恢复重试只一次() {
        val ledgerPath = RoyalDecisionLedger.fileIn(root)
        assertTrue("用同名目录强制御批账追加失败", ledgerPath.mkdirs())
        val c = conflict("ledger-fail")
        var picked = 0

        fun pick(): RoyalVerdictReceipt = RoyalVerdictGate.conflict(
            conflict = c,
            verdict = RoyalVerdict.REJECT,
            record = { cf, v -> ConflictRoyalWiring.record(cf, v, BASE) },
            onAdvance = { picked += 1 },
            failureReason = { RoyalDecisionLedger.lastError ?: DecisionLedger.lastError },
        )

        val failed = pick()
        assertFalse("真账写失败不得确认", failed.confirmed)
        assertTrue("失败原因可见：${failed.reason}", failed.reason.contains("账没落上"))
        assertEquals("不触发 onPicked", 0, picked)
        assertTrue("权威账无幽灵行", RoyalDecisionLedger.replay().isEmpty())
        assertTrue("208 不先于权威账落盘", DecisionLedger.read(root).isEmpty())
        assertFalse("950 不提前反馈", SimulatedUserStore.fileIn(root).exists())

        assertTrue(ledgerPath.delete())
        val ok = pick()
        assertTrue("恢复后重试成功", ok.confirmed)
        assertEquals("只成功推进一次", 1, picked)
        assertEquals("权威账一笔", 1, RoyalDecisionLedger.replay().size)
        assertEquals("208 一笔", 1, DecisionLedger.read(root).size)
        assertEquals("950 漏否一笔", 1, opLines(SimulatedUserStore.OP_MISS))
        assertEquals("950 异见一笔", 1, opLines(SimulatedUserStore.OP_DISSENT))

        SimulatedUserWiring.tick(root, productsDir, emptyList(), BASE + 1_000L)
        assertEquals("收工同步不重复漏否", 1, opLines(SimulatedUserStore.OP_MISS))
        assertEquals("收工同步不重复异见", 1, opLines(SimulatedUserStore.OP_DISSENT))
    }

    @Test
    fun R3_冲突御案_权威已生效208待补回执可区分且不推进_补齐后才确认() {
        val c = conflict("pending-receipt")
        var phase = 0
        var picked = 0

        fun pick(): RoyalVerdictReceipt = RoyalVerdictGate.conflict(
            conflict = c,
            verdict = RoyalVerdict.REJECT,
            record = { cf, v ->
                if (phase == 0) {
                    RoyalConflictResult.pending(
                        decision = RoyalDecision(cf.id, v, BASE),
                        record = null,
                        eventKey = "conflict:${cf.id}:reject:$BASE",
                        missing208 = true,
                        missing950 = false,
                        reason = "御批已生效，208 待补，请再点一次补齐",
                    )
                } else {
                    val rec = DecisionLedger.record(
                        DecisionDraft(
                            kind = DecisionKind.ADVISOR_OPINION,
                            actor = DecisionActor.USER,
                            reason = "御案冲突裁决（已驳）：太假／太套路",
                            evidence = "conflict:${cf.id}:reject:$BASE",
                            before = "AUDIT:太假 ／ PATROL:太套路",
                            after = "已驳",
                            atMs = BASE,
                            reversible = false,
                        ),
                    )!!
                    RoyalConflictResult.complete(rec, RoyalDecision(cf.id, v, BASE), "conflict:${cf.id}:reject:$BASE")
                }
            },
            onAdvance = { picked += 1 },
            failureReason = { "未装配落点" },
        )

        val pending = pick()
        assertFalse("部分成功不得给完整成功回执（1498 回执闸不放松）", pending.confirmed)
        assertTrue("权威已生效必须可区分", pending.effective)
        assertEquals(RoyalReceiptStatus.EFFECTIVE_PENDING, pending.status)
        assertTrue("用户可见文案须写明已生效：${pending.reason}", pending.reason.contains("已生效"))
        assertTrue("用户可见文案须写明 208 待补：${pending.reason}", pending.reason.contains("208 待补"))
        assertEquals("208 待补时保留原卡不推进", 0, picked)

        phase = 1
        val ok = pick()
        assertTrue("补齐后回执确认", ok.confirmed)
        assertEquals(RoyalReceiptStatus.CONFIRMED, ok.status)
        assertEquals("补齐后才推进一次", 1, picked)
    }

    // ── R1 源码闸：两条 UI 入口都由回执决定后续，且带负例自检 ─────────────────

    @Test
    fun R1_源码闸_两入口均由回执决定后续_负例必被咬住() {
        val screen = SrcRoots.find("app/src/main/java/com/example/zhengdao/ui/baopu/DecisionCenterScreen.kt")
            .readText(Charsets.UTF_8)
        val ordinaryGate = "RoyalVerdictGate.ordinary("
        val conflictGate = "RoyalVerdictGate.conflict("
        assertEquals("普通御案入口恰一处走回执闸", 1, occurrences(screen, ordinaryGate))
        assertEquals("冲突御案入口恰一处走回执闸", 1, occurrences(screen, conflictGate))
        assertEquals("学习入口全生产 UI 仅一处", 1, occurrences(screen, "LearnWiring.onUserSignal("))
        assertEquals("普通御案 record 仅在闸内注入一次", 1, occurrences(screen, "RoyalDecisionLedger.record("))
        assertEquals("冲突御案 record 仅在闸内注入一次", 1, occurrences(screen, "ConflictRoyalWiring.record("))
        val ordinaryAt = screen.indexOf(ordinaryGate)
        val conflictAt = screen.indexOf(conflictGate)
        val learnAt = screen.indexOf("LearnWiring.onUserSignal(")
        val ordinaryRecordAt = screen.indexOf("RoyalDecisionLedger.record(")
        val conflictRecordAt = screen.indexOf("ConflictRoyalWiring.record(")
        assertTrue("学习入口必须在普通回执闸之后", ordinaryAt < learnAt)
        assertTrue("学习入口必须在冲突闸之前（普通段内）", learnAt < conflictAt)
        assertTrue("普通 record 注入在普通闸内", ordinaryAt < ordinaryRecordAt && ordinaryRecordAt < conflictAt)
        assertTrue("冲突 record 注入在冲突闸内", conflictAt < conflictRecordAt)
        val gateSrc = SrcRoots.find("app/src/main/java/com/example/zhengdao/ui/baopu/RoyalVerdictGate.kt")
            .readText(Charsets.UTF_8)
        assertEquals("普通与冲突两条入口都走失败回执构造", 2, occurrences(gateSrc, "RoyalVerdictReceipt.failed("))
        assertTrue("失败原因在 UI 上给用户可见（错误色＋可重试提示）",
            screen.contains("royalError?.let") && screen.contains("zhengdaoErrorText()"))
        assertEquals("普通/冲突入口都把权威账失败原因透传给 UI", 2, occurrences(screen, "failureReason ="))

        // 负例注入：旧的不检查返回值的写法必须被本闸咬住（判据不许恒真）
        val bad = "RoyalDecisionLedger.record(row.id, it)\nLearnWiring.onUserSignal(UserSignal.ofRoyal(it), row.gist, row.id)\ntick += 1"
        assertFalse("裸 record 不得出现在生产 UI", screen.contains(bad))
        assertTrue("负例注入必被源码闸识别", !bad.contains(ordinaryGate) && bad.contains("RoyalDecisionLedger.record("))
    }

    private fun occurrences(text: String, needle: String): Int {
        var n = 0
        var i = 0
        while (true) {
            i = text.indexOf(needle, i)
            if (i < 0) return n
            n += 1
            i += needle.length
        }
    }
}
