// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千零八十一批（2026-12-02）· 撤销授权/租约接线的**判据**（派工单 R1–R5 ＋ 三条变异）。
//
// 三条纪律：
// 1. 走**真的撤销链**（`ConfirmFlow::revokeGrants`，不是桩），走真的两侧账本（ConfirmGrants／LeaseStore）；
// 2. 「停」用假口数调用（[RunStopPort]），判据是**撤销成功那一刻调了没**——V2（只保证"下次启动不跑"）
//    在这一条上必红；
// 3. 账行走真的 208（临时目录），逐格钉：kind／actor／at／evidence／rollback_ref／reversible。
package com.example.zhengdao.baopu.authz

import com.example.zhengdao.baopu.ConfirmAuditDecision
import com.example.zhengdao.baopu.ConfirmGrants
import com.example.zhengdao.baopu.ConfirmScope
import com.example.zhengdao.baopu.DecisionActor
import com.example.zhengdao.baopu.DecisionKind
import com.example.zhengdao.baopu.DecisionLedger
import com.example.zhengdao.baopu.PendingRow
import com.example.zhengdao.baopu.PendingStore
import com.example.zhengdao.baopu.agent.ConfirmFlow
import com.example.zhengdao.baopu.agent.GuardPipeline
import com.example.zhengdao.baopu.agent.ToolCall
import com.example.zhengdao.baopu.agent.ToolGroup
import com.example.zhengdao.baopu.agent.ToolOutcome
import com.example.zhengdao.baopu.agent.ToolPermission
import com.example.zhengdao.baopu.agent.ToolRegistry
import com.example.zhengdao.baopu.agent.ToolRunner
import com.example.zhengdao.baopu.agent.ToolSpec
import java.io.File
import java.nio.file.Files
import java.util.concurrent.Executors
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveGrantRevokeTest {

    private fun tmp(name: String): File = Files.createTempDirectory("1081-revoke-$name").toFile()

    private class FakeStore : PendingStore {
        override fun clear(sessionId: Long) = Unit
        override fun load(sessionId: Long): PendingRow? = null
    }

    /** 真的确认流程（撤销链的宿主；本文件只用它的 `revokeGrants` 那一口）。 */
    private fun realFlow(root: File): ConfirmFlow {
        val reg = ToolRegistry().apply {
            register(
                ToolSpec(
                    name = "browser_click",
                    description = "探针：网页点击",
                    inputSchema = JSONObject().put("type", "object"),
                    permission = ToolPermission.CONFIRM,
                ) { ToolOutcome.Ok("点了") },
            )
            setGroupApproved(ToolGroup.BROWSER, true)
        }
        return ConfirmFlow(
            pipeline = GuardPipeline(reg, { root }, { null }, ToolRunner(Executors.newSingleThreadExecutor())),
            store = FakeStore(),
            onPersistPending = { _, _, _, _, _, _, _ -> },
            onRequestCard = { },
        )
    }

    /** 假的「现在就停」口：只数调用（生产实现＝引擎那条停止闸）。 */
    private class CountingStop(private val running: Boolean = true) : RunStopPort {
        val sessions = mutableListOf<Long>()
        override fun stopNow(sessionId: Long): Boolean {
            sessions += sessionId
            return running
        }
    }

    /**
     * 假的**回执**口（第一千一百零七批）：`settled` 控制「窗口内有没有看到终态」。
     *
     * 这个假口就是 V1／V2 的靶心所在：真实现读的是引擎 `state`；这里把它压成一个布尔，
     * 于是「等到没等到」这件事在 JVM 里可判。
     */
    private class FakeAwait(private val settled: Boolean) : StopAwaitPort {
        var calls = 0
        var lastTimeoutMs = -1L
        override fun awaitStopped(timeoutMs: Long): Boolean {
            calls += 1
            lastTimeoutMs = timeoutMs
            return settled
        }
    }

    @After
    fun tearDown() {
        ConfirmGrants.resetForTest()
        LeaseStore.resetForTest()
    }

    private fun grantScope(sessionId: Long = 1L, tool: String = "browser_click"): String {
        val key = "$tool|{\"url\":\"https://a.example\"}"
        ConfirmGrants.grant(sessionId, key, tool, ConfirmScope.THIS_SESSION)
        return key
    }

    private fun lease(sessionId: Long = 1L, host: String = "a.example", now: Long = 1_000L): LeaseGrant =
        LeaseStore.grant(
            LeaseOffer(
                cls = "browser",
                scope = LeaseScope(LeaseScope.Kind.HOST, host),
                cap = 5,
                ttlMs = 600_000L,
            ),
            sessionId,
            "card-1",
            now,
        )

    private fun hitOf(host: String, sessionId: Long = 1L, opId: String = "op-1", now: Long = 2_000L): LeaseVerdict =
        LeaseStore.hit(
            sessionId = sessionId,
            cls = "browser",
            targets = emptyList(),
            args = JSONObject().put("url", "https://$host/x"),
            cost = 1,
            opId = opId,
            nowMs = now,
        )

    // ── R1：按钮真的调到撤销链（撤掉就没了）───────────────────────────────

    @Test
    fun `R1 范围授权撤销_真走revokeGrants_撤完不再命中`() {
        val root = tmp("r1")
        val flow = realFlow(root)
        val key = grantScope()
        assertTrue("撤销前：这个 key 被覆盖", ConfirmGrants.covers(1L, key, "browser_click"))

        val out = LiveGrantRevoke.revoke(
            target = LiveGrantTarget(LiveGrantKind.SCOPE, 1L, key, label = "网页点击"),
            revokeGrants = flow::revokeGrants,
            nowMs = 10_000L,
            root = root,
        )

        assertTrue("撤成了：$out", out is LiveRevokeOutcome.Revoked)
        assertEquals("撤掉 1 条", 1, (out as LiveRevokeOutcome.Revoked).count)
        assertFalse("撤完不再命中覆盖（V1 靶心：只改文案的话这里仍是 true）", ConfirmGrants.covers(1L, key, "browser_click"))
        assertEquals(
            "审计账上是「撤销」而不是别的",
            ConfirmAuditDecision.REVOKED,
            ConfirmGrants.auditFor(1L).last().decision,
        )
    }

    // ── R2：撤销那一刻正在跑 ⇒ 立即停（V2 靶心）──────────────────────────

    @Test
    fun `R2 撤成功那一刻就叫停_且报出停过`() {
        val root = tmp("r2")
        val flow = realFlow(root)
        val key = grantScope()
        val stop = CountingStop()
        val await = FakeAwait(settled = true)

        val out = LiveGrantRevoke.revoke(
            target = LiveGrantTarget(LiveGrantKind.SCOPE, 1L, key),
            revokeGrants = flow::revokeGrants,
            stop = stop,
            awaitStop = await,
            nowMs = 11_000L,
            root = root,
        ) as LiveRevokeOutcome.Revoked

        assertEquals("叫停收到了被撤的那个会话", listOf(1L), stop.sessions)
        assertEquals("确认到终态才叫「已停止」（第一千一百零七批）", StopReceipt.Stopped, out.stop)
        assertEquals("等的是默认 3 秒窗口", LiveGrantRevoke.STOP_CONFIRM_TIMEOUT_MS, await.lastTimeoutMs)
    }

    @Test
    fun `R2b 没撤成不许叫停_拿别人的动作停别人的活是错的`() {
        val root = tmp("r2b")
        val flow = realFlow(root)
        val stop = CountingStop()
        val await = FakeAwait(settled = true)

        val out = LiveGrantRevoke.revoke(
            target = LiveGrantTarget(LiveGrantKind.SCOPE, 9L, "不存在的 key"),
            revokeGrants = flow::revokeGrants,
            stop = stop,
            awaitStop = await,
            nowMs = 12_000L,
            root = root,
        )

        assertTrue("没得撤 ⇒ Nothing", out is LiveRevokeOutcome.Nothing)
        assertTrue("一次都不许叫停", stop.sessions.isEmpty())
        assertEquals("没撤成连回执口都不该碰", 0, await.calls)
    }

    // ── R1（1107）：**「已停止」必须等来终态**，不许一发起就说停 ────────────

    @Test
    fun `R1 有活且等到终态才是已停止`() {
        val root = tmp("r1-stop")
        val flow = realFlow(root)
        val key = grantScope()

        val out = LiveGrantRevoke.revoke(
            target = LiveGrantTarget(LiveGrantKind.SCOPE, 1L, key),
            revokeGrants = flow::revokeGrants,
            stop = CountingStop(running = true),
            awaitStop = FakeAwait(settled = true),
            nowMs = 13_000L,
            root = root,
        ) as LiveRevokeOutcome.Revoked

        assertEquals("等到终态 ⇒ Stopped", StopReceipt.Stopped, out.stop)
    }

    @Test
    fun `R1b 有活但没等到终态只能是Stopping_超时要标出来`() {
        val root = tmp("r1b-stop")
        val flow = realFlow(root)
        val key = grantScope()

        val out = LiveGrantRevoke.revoke(
            target = LiveGrantTarget(LiveGrantKind.SCOPE, 1L, key),
            revokeGrants = flow::revokeGrants,
            stop = CountingStop(running = true),
            awaitStop = FakeAwait(settled = false),
            nowMs = 14_000L,
            root = root,
        ) as LiveRevokeOutcome.Revoked

        // V1（一发起就报「已停止」）在这一条上必红：那时候 out.stop 会是 Stopped。
        assertEquals(
            "没等到终态 ⇒ Stopping(timedOut=true)（V1 靶心）",
            StopReceipt.Stopping(timedOut = true),
            out.stop,
        )
    }

    @Test
    fun `R1c 本来没活就是NotRunning_不是停掉了什么`() {
        val root = tmp("r1c-stop")
        val flow = realFlow(root)
        val key = grantScope()
        val await = FakeAwait(settled = true)

        val out = LiveGrantRevoke.revoke(
            target = LiveGrantTarget(LiveGrantKind.SCOPE, 1L, key),
            revokeGrants = flow::revokeGrants,
            stop = CountingStop(running = false),
            awaitStop = await,
            nowMs = 15_000L,
            root = root,
        ) as LiveRevokeOutcome.Revoked

        assertEquals("没活在跑 ⇒ NotRunning", StopReceipt.NotRunning, out.stop)
        assertEquals("没活就不该去等回执", 0, await.calls)
    }

    @Test
    fun `R1d 没给回执口_只能说请求已发不是已停止`() {
        val root = tmp("r1d-stop")
        val flow = realFlow(root)
        val key = grantScope()

        val out = LiveGrantRevoke.revoke(
            target = LiveGrantTarget(LiveGrantKind.SCOPE, 1L, key),
            revokeGrants = flow::revokeGrants,
            stop = CountingStop(running = true),
            // 不给 awaitStop：旧行为（1081）就是这一支 ⇒ 必须老实说「请求已发」。
            nowMs = 16_000L,
            root = root,
        ) as LiveRevokeOutcome.Revoked

        assertEquals(
            "没有回执口 ⇒ Stopping(timedOut=false)，绝不许是 Stopped",
            StopReceipt.Stopping(timedOut = false),
            out.stop,
        )
    }

    // ── R4（1107）：顺序是法条——停口被叫到时授权必须已经撤掉 ──────────────

    @Test
    fun `R4b 先撤再停_停口被叫到那一刻授权已经不在`() {
        val root = tmp("r4b-order")
        val flow = realFlow(root)
        val key = grantScope()
        assertTrue("前置：撤之前这个 key 被覆盖", ConfirmGrants.covers(1L, key, "browser_click"))

        var coversWhenStopCalled: Boolean? = null
        var coversWhenAwaitCalled: Boolean? = null
        val stop = RunStopPort { _ ->
            coversWhenStopCalled = ConfirmGrants.covers(1L, key, "browser_click")
            true
        }
        val await = StopAwaitPort { _ ->
            coversWhenAwaitCalled = ConfirmGrants.covers(1L, key, "browser_click")
            true
        }

        LiveGrantRevoke.revoke(
            target = LiveGrantTarget(LiveGrantKind.SCOPE, 1L, key),
            revokeGrants = flow::revokeGrants,
            stop = stop,
            awaitStop = await,
            nowMs = 17_000L,
            root = root,
        )

        // V3（停止先于撤销）在这一条上必红：那时候两个读数都会是 true。
        assertEquals("停口被叫到时授权必须已经撤掉（V3 靶心）", false, coversWhenStopCalled)
        assertEquals("等回执时也必须是撤完之后（V3 靶心②）", false, coversWhenAwaitCalled)
    }

    // ── R3：落账四格（谁撤／何时／撤哪张／原因；V3 靶心）──────────────────

    @Test
    fun `R3 撤销落账_actor是用户_四格齐`() {
        val root = tmp("r3")
        val flow = realFlow(root)
        val key = grantScope()
        val now = 1_700_000_000_000L

        val out = LiveGrantRevoke.revoke(
            target = LiveGrantTarget(LiveGrantKind.SCOPE, 1L, key, label = "网页点击 · 本会话内"),
            revokeGrants = flow::revokeGrants,
            nowMs = now,
            root = root,
            reason = "你在记录页撤销了「网页点击 · 本会话内」",
        ) as LiveRevokeOutcome.Revoked
        assertTrue("撤成且落上了账", out.accounted)

        val row = DecisionLedger.read(root).first()
        println("R3 样例账行：" + row.toJson())
        assertEquals("kind＝借既有 TOOL_GRANT 这一格", DecisionKind.TOOL_GRANT, row.kind)
        assertEquals("谁撤：人（V3 靶心：写成系统/AUTO 这里就红）", DecisionActor.USER, row.actor)
        assertEquals("何时", now, row.atMs)
        assertEquals("撤哪张（evidence 前缀＋目标）", LiveGrantRevoke.EVIDENCE_PREFIX + key, row.evidence)
        // 账本自己会把不可回滚行的 rollback_ref 清空（`DecisionLedger.build` ②③ 的「只能降级」）：
        // 撤掉之后没有反向可走，这里空着就是「不可再撤」在账上的机械体现，不是漏填。
        assertEquals("不可回滚 ⇒ 回滚引用被账本清空", "", row.rollbackRef)
        assertTrue("原因", row.reason.contains("撤销"))
        assertEquals("会话", 1L, row.sessionId)
        assertFalse("撤销没有反方向：不可再撤", row.reversible)
    }

    // ── R4：撤完不再复用（再请求要重新问）────────────────────────────────

    @Test
    fun `R4a 租约撤销后不再命中_再请求要重新问`() {
        val root = tmp("r4a")
        val flow = realFlow(root)
        val g = lease()
        assertTrue("撤销前：命中", hitOf("a.example") is LeaseVerdict.Hit)

        val out = LiveGrantRevoke.revoke(
            target = LiveGrantTarget(LiveGrantKind.LEASE, 1L, g.id, label = "browser · 站点"),
            revokeGrants = flow::revokeGrants,
            nowMs = 20_000L,
            root = root,
        ) as LiveRevokeOutcome.Revoked
        assertEquals("撤掉这张租约", 1, out.count)

        val after = hitOf("a.example", opId = "op-2", now = 21_000L)
        assertEquals("再请求 ⇒ 已撤销（不是「从没授过」）", LeaseVerdict.Miss(LeaseMissReason.REVOKED), after)
    }

    @Test
    fun `R4b 只撤点的那一张_同会话别的租约照用`() {
        val root = tmp("r4b")
        val flow = realFlow(root)
        val a = lease(host = "a.example", now = 1_000L)
        val b = lease(host = "b.example", now = 1_500L)

        LiveGrantRevoke.revoke(
            target = LiveGrantTarget(LiveGrantKind.LEASE, 1L, a.id),
            revokeGrants = flow::revokeGrants,
            nowMs = 20_000L,
            root = root,
        )

        assertTrue("撤的是 a，a 不命中", hitOf("a.example") is LeaseVerdict.Miss)
        assertTrue("b 照用（撤哪张就是哪张）", hitOf("b.example", opId = "op-b") is LeaseVerdict.Hit)
        assertEquals("活着 1 张", 1, LeaseStore.active(1L).size)
        assertTrue("b 还在活表里", LeaseStore.active(1L).any { it.id == b.id })
    }

    // ── R5：失败形态明说（无可撤／已过期／账没装配／链抛了）───────────────

    @Test
    fun `R5 撤第二次_明确回没得撤_不静默`() {
        val root = tmp("r5")
        val flow = realFlow(root)
        val key = grantScope()

        LiveGrantRevoke.revoke(
            target = LiveGrantTarget(LiveGrantKind.SCOPE, 1L, key),
            revokeGrants = flow::revokeGrants,
            nowMs = 30_000L,
            root = root,
        )
        val again = LiveGrantRevoke.revoke(
            target = LiveGrantTarget(LiveGrantKind.SCOPE, 1L, key),
            revokeGrants = flow::revokeGrants,
            nowMs = 31_000L,
            root = root,
        )
        assertTrue("第二次：Nothing（界面据此说「已经不在了」）", again is LiveRevokeOutcome.Nothing)
        assertEquals("账上只有第一次那一条", 1, DecisionLedger.read(root).size)
    }

    @Test
    fun `R5b 账本没装配_撤成但如实报没落上`() {
        val root = tmp("r5b")
        val flow = realFlow(root)
        val key = grantScope()

        val out = LiveGrantRevoke.revoke(
            target = LiveGrantTarget(LiveGrantKind.SCOPE, 1L, key),
            revokeGrants = flow::revokeGrants,
            nowMs = 40_000L,
            root = null,
        ) as LiveRevokeOutcome.Revoked

        assertEquals("撤销照完成", 1, out.count)
        assertFalse("没落上账要说得出来", out.accounted)
    }

    @Test
    fun `R5c 撤销链抛了_如实回Failed不吞`() {
        val out = LiveGrantRevoke.revoke(
            target = LiveGrantTarget(LiveGrantKind.SCOPE, 1L, "k"),
            revokeGrants = { _, _ -> throw IllegalStateException("disk") },
            nowMs = 50_000L,
        )
        assertEquals(LiveRevokeOutcome.Failed("IllegalStateException"), out)
    }

    // ── 行 id 往返（界面 ↔ 控制器只传这一格）──────────────────────────────

    @Test
    fun `行id往返_两种前缀都认得_别的行一律null`() {
        val scopeId = LiveGrantRevoke.rowIdOf(LiveGrantKind.SCOPE, "browser_click|{\"a\":1}")
        val leaseId = LiveGrantRevoke.rowIdOf(LiveGrantKind.LEASE, "ls-1-1")
        assertEquals("browser_click|{\"a\":1}", LiveGrantRevoke.targetOfRowId(scopeId, 1L)?.ref)
        assertEquals(LiveGrantKind.LEASE, LiveGrantRevoke.targetOfRowId(leaseId, 1L)?.kind)
        assertEquals(null, LiveGrantRevoke.targetOfRowId("undo:always:files", 1L))
        assertEquals(null, LiveGrantRevoke.targetOfRowId("live:nonsense:", 1L))
        assertEquals(null, LiveGrantRevoke.targetOfRowId("live:lease:", 1L))
    }
}
