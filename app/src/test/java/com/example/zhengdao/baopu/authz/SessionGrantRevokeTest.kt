// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千一百零四批 · 会话级授权收回的行为判据（R1–R5 ＋ 三条变异）。
// 纪律：走真的撤销链（ConfirmFlow::revokeGrants，范围授权＋租约）、真的 208 账（临时目录），
// 不 mock 账本、不拿「调用过」当「撤掉了」。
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

class SessionGrantRevokeTest {

    private fun tmp(name: String): File = Files.createTempDirectory("1104-session-$name").toFile()

    private class FakeStore : PendingStore {
        override fun clear(sessionId: Long) = Unit
        override fun load(sessionId: Long): PendingRow? = null
    }

    /** 真的确认流程（只用它的全撤口；账本与租约都是真的）。 */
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

    @After
    fun tearDown() {
        ConfirmGrants.resetForTest()
        LeaseStore.resetForTest()
        LeaseLedger.resetForTest()
    }

    private fun grantScope(sessionId: Long = 1L, host: String = "a.example"): String {
        val key = "browser_click|{\"url\":\"https://$host\"}"
        ConfirmGrants.grant(sessionId, key, "browser_click", ConfirmScope.THIS_SESSION)
        return key
    }

    private fun grantLease(sessionId: Long = 1L): String = LeaseStore.grant(
        LeaseOffer(
            cls = "browser",
            scope = LeaseScope(LeaseScope.Kind.HOST, "a.example"),
            cap = 5,
            ttlMs = 600_000L,
        ),
        sessionId,
        "card-1104",
        1_000L,
    ).id

    private fun revokeAll(root: File, flow: ConfirmFlow, atMs: Long = 10_000L) =
        SessionGrantRevoke.revoke(1L, flow::revokeGrants, atMs, root)

    // ── R1/R2：会话结束那一口真把会话级授权收掉（V1 靶心）──────────────────

    @Test
    fun `R1_R2 会话收口撤掉本会话授权与租约_撤完不再命中`() {
        val root = tmp("r12")
        LeaseLedger.installRoot { root }
        val flow = realFlow(root)
        val key = grantScope()
        val leaseId = grantLease()
        assertTrue("撤前范围授权在", ConfirmGrants.covers(1L, key, "browser_click"))
        assertEquals("撤前租约在", 1, LeaseStore.active(1L).size)

        val out = revokeAll(root, flow)

        assertEquals("撤掉两张（范围授权＋租约）", 2, out.count)
        assertTrue(out.accounted)
        assertFalse("撤后不再免卡（V1：只改文案这里仍是 true）", ConfirmGrants.covers(1L, key, "browser_click"))
        assertTrue("撤后租约不在", LeaseStore.active(1L).isEmpty())
        assertTrue("生效中的范围授权清单也空了", ConfirmGrants.activeGrants(1L).isEmpty())
        assertTrue(
            "租约那一侧也按既有词表记了撤销（why=user）",
            LeaseLedger.rowsFor(leaseId).any { it.optString("why") == "user" },
        )
    }

    // ── R3：幂等（V2 靶心）───────────────────────────────────────────────

    @Test
    fun `R3 重复收回不报错不重复记账`() {
        val root = tmp("r3")
        val flow = realFlow(root)
        grantScope()
        grantLease()

        val first = revokeAll(root, flow)
        val second = revokeAll(root, flow, atMs = 11_000L) // 同一会话再收一次：真撤返 0

        assertEquals(2, first.count)
        assertEquals("第二次没得撤，报 0 而不是抛", 0, second.count)
        assertFalse("第二次不假装落账", second.accounted)
        assertEquals(
            "208 上只有一行（V2：重复记账这里会变 2）",
            1,
            DecisionLedger.read(root).count { it.evidence.startsWith(SessionGrantRevoke.EVIDENCE_PREFIX) },
        )
    }

    @Test
    fun `R3b 没有任何授权时收口是空操作_不写空账`() {
        val root = tmp("r3b")
        val flow = realFlow(root)
        val out = revokeAll(root, flow)
        assertTrue("没得撤就报 0", out.count == 0)
        assertFalse("不写空账", out.accounted)
        assertTrue("账本里没有会话收口行", DecisionLedger.read(root).none {
            it.evidence.startsWith(SessionGrantRevoke.EVIDENCE_PREFIX)
        })
    }

    // ── R4：落账四格（V3 靶心）───────────────────────────────────────────

    @Test
    fun `R4 账上写清谁收何时收了几张`() {
        val root = tmp("r4")
        val flow = realFlow(root)
        grantScope()
        grantLease()

        val out = revokeAll(root, flow, atMs = 12_345L)
        val row = DecisionLedger.read(root).single {
            it.evidence.startsWith(SessionGrantRevoke.EVIDENCE_PREFIX)
        }

        assertTrue(out.accounted)
        assertEquals("谁收：会话收口是自动动作，不冒充人按的撤销钮", DecisionActor.AUTO, row.actor)
        assertEquals("何时：时钟给的那个毫秒", 12_345L, row.atMs)
        assertEquals("哪个会话", 1L, row.sessionId)
        assertEquals("借用既有 TOOL_GRANT 那一格，不新造 kind", DecisionKind.TOOL_GRANT, row.kind)
        assertTrue("几张：理由里写死 2 张", row.reason.contains("2 张"))
        assertTrue("几张：before 那一格也带张数", row.before.contains("2"))
        assertTrue("证据键带会话号与时刻", row.evidence.startsWith("session_revoke:1:12345"))
        assertFalse("收回没有反方向，不许标可回滚", row.reversible)
    }

    // ── R5：977 已落的 run 级行为一个字没变 ───────────────────────────────

    @Test
    fun `R5 run收尾仍只清本次运行与本技能_本会话授权照旧跨运行`() {
        val root = tmp("r5")
        val flow = realFlow(root)
        val runKey = "browser_click|{\"url\":\"https://run\"}"
        val skillKey = "browser_click|{\"url\":\"https://skill\"}"
        val sessionKey = "browser_click|{\"url\":\"https://session\"}"
        ConfirmGrants.grant(1L, runKey, "browser_click", ConfirmScope.THIS_RUN)
        ConfirmGrants.grant(1L, skillKey, "browser_click", ConfirmScope.THIS_SKILL)
        ConfirmGrants.grant(1L, sessionKey, "browser_click", ConfirmScope.THIS_SESSION)

        flow.endRun(1L)

        assertFalse("THIS_RUN 仍失效", ConfirmGrants.covers(1L, runKey, "browser_click"))
        assertFalse("THIS_SKILL 仍失效", ConfirmGrants.covers(1L, skillKey, "browser_click"))
        assertTrue("THIS_SESSION 仍跨运行（157/977 口径）", ConfirmGrants.covers(1L, sessionKey, "browser_click"))
        assertEquals(
            "run 收尾的审计 tag 没被改成会话收口",
            2,
            ConfirmGrants.auditFor(1L).count { it.decision == ConfirmAuditDecision.RUN_ENDED },
        )
    }
}
