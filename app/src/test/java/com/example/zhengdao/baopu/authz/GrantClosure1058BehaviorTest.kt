// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千零五十八批（2026-12-02 授权闭环修复）**行为门禁**：
// G1 批准契约不落 USER 行 / G2 点开工才落 / G4 空勾选回逐次问。
// 源码侧（含 V1/V2 靶心）见 GrantClosure1058SourceTest。
package com.example.zhengdao.baopu.authz

import com.example.zhengdao.baopu.DecisionActor
import com.example.zhengdao.baopu.DecisionKind
import com.example.zhengdao.baopu.DecisionLedger
import com.example.zhengdao.baopu.DecisionRecord
import com.example.zhengdao.baopu.PlanRules
import com.example.zhengdao.baopu.PlanStore
import com.example.zhengdao.baopu.agent.PlanController
import com.example.zhengdao.baopu.agent.ToolOutcome
import com.example.zhengdao.baopu.agent.startTaskGrant
import com.example.zhengdao.baopu.plan.PlanContractBoard
import java.io.File
import java.nio.file.Files
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GrantClosure1058BehaviorTest {

    private lateinit var ws: File
    private lateinit var ledgerRoot: File

    @Before
    fun setup() {
        ws = Files.createTempDirectory("baopu-1058-ws").toFile()
        ledgerRoot = Files.createTempDirectory("baopu-1058-ledger").toFile()
        DecisionLedger.install(ledgerRoot)
        TaskGrantRuntime.resetForTest()
        TaskGrantBoard.resetForTest()
        PlanContractBoard.resetForTest()
    }

    @After
    fun teardown() {
        TaskGrantRuntime.resetForTest()
        TaskGrantBoard.resetForTest()
        PlanContractBoard.resetForTest()
        DecisionLedger.uninstallForTest()
        listOf(ws, ledgerRoot).forEach { it.deleteRecursively() }
    }

    private fun contractJson(): JSONObject = JSONObject()
        .put("goal", "整理稿子")
        .put("steps", JSONArray().put(JSONObject().put("risk", "R1")))
        .put("touches", JSONArray().put("资料库/产物"))
        .put("readonly", JSONArray())
        .put("expected_asks", 1)
        .put("stop_if", JSONArray())

    private fun planArgs(): JSONObject = JSONObject().put(
        "items",
        JSONArray().put(JSONObject().put("text", "整理稿子").put("status", PlanRules.STATUS_TODO)),
    ).put("contract", contractJson())

    private class Store : PlanStore {
        override fun insert(sessionId: Long, payload: String) = Unit
        override fun latest(sessionId: Long): String? = null
    }

    private fun grantRows(): List<DecisionRecord> =
        DecisionLedger.read(ledgerRoot).filter { it.kind == DecisionKind.TOOL_GRANT }

    /** 真走一遍「她批准计划 → 契约入效」的生产路径。 */
    private fun approveAndSubmit(): TaskGrantFacts {
        File(ws, "资料库/产物/a.md").also { f ->
            f.parentFile?.mkdirs()
            if (!f.exists()) f.writeText("初稿")
        }
        val c = PlanController(
            sessionId = { 7L },
            store = Store(),
            log = { },
            workspaceRoot = { ws.absolutePath },
        )
        val args = planArgs()
        val declared = c.previewContract(args) ?: error("夹具没拿到契约")
        c.answerContractCard(declared, true)
        assertTrue("契约该生效", (c.submit(args) as ToolOutcome.Ok).text.contains("契约已生效"))
        return TaskGrantBoard.currentOffer()?.facts ?: error("契约入效该挂候选")
    }

    @Test
    fun `G1_行为_批准契约不落USER行也不装授权`() {
        approveAndSubmit()
        assertEquals(
            "契约入效不许落 USER 批准行：G1 红在 PlanController 的 noteCandidate 分支",
            emptyList<DecisionRecord>(), grantRows(),
        )
        assertNull(
            "契约入效不许装上免问授权（不点开工就还得逐次问）",
            TaskGrantRuntime.active(TaskGrantWire.monoMs()),
        )
        assertTrue("只挂候选＝没开单", TaskGrantBoard.openedGrantId().isEmpty())
    }

    @Test
    fun `G2_行为_点开工前零行_点后才有一条USER行`() {
        val facts = approveAndSubmit()
        assertTrue("点开工前不许有批准行", grantRows().isEmpty())
        val offer = TaskGrantBoard.currentOffer()!!
        val r = startTaskGrant(offer, AuthzFixtures.fullSelection(facts), ws)
        assertTrue("开工该成交：${r.reason}", r.installed)
        assertEquals(
            "点开工才落一条 USER 批准行：G2 红在 DecisionLedger.record",
            listOf(DecisionActor.USER), grantRows().map { it.actor },
        )
        assertEquals("只落一条，不重复", 1, grantRows().size)
        assertEquals("开过的单记在板上", offer.grant.grantId, TaskGrantBoard.openedGrantId())
    }

    @Test
    fun `G4_默认空勾选_开单被引擎挡回逐次问`() {
        val facts = approveAndSubmit()
        assertTrue(
            "默认必须一个都不勾（V1 恢复全勾就红在这里）",
            defaultGrantSelection(facts).empty,
        )
        val offer = TaskGrantBoard.currentOffer()!!
        val r = startTaskGrant(offer, defaultGrantSelection(facts), ws)
        assertFalse("空勾选不许装上授权", r.installed)
        assertTrue(
            "V3 靶心：早退理由必须逐字说逐次问，删掉就红",
            r.reason.contains("逐次问"),
        )
        assertTrue("没成交就不落账", grantRows().isEmpty())
        assertTrue("没成交就没有开过的单", TaskGrantBoard.openedGrantId().isEmpty())
        assertNull("没成交就没有免问授权", TaskGrantRuntime.active(TaskGrantWire.monoMs()))
    }
}
