// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段A · 收工入账端到端测试：
// settle 落事件/世界状态/冲突/两队列；未消解 ≥1 经 537 既有通道上浮到决策中心冲突组；
// 御批账有裁定后自动消解并记「上浮解除」；UNKNOWN >20% 门槛；治理中心只读快照。
package com.example.zhengdao.baopu.loop

import com.example.zhengdao.baopu.DecisionLedger
import com.example.zhengdao.baopu.MemoryLayout
import com.example.zhengdao.baopu.agent.OpinionConflicts
import com.example.zhengdao.baopu.agent.OpinionWiring
import com.example.zhengdao.baopu.agent.RoyalDecisionLedger
import com.example.zhengdao.baopu.agent.RoyalVerdict
import com.example.zhengdao.baopu.loop.evo.ChancellorVote
import com.example.zhengdao.baopu.loop.evo.EvoCounterexample
import com.example.zhengdao.baopu.loop.evo.EvoFiles
import com.example.zhengdao.baopu.loop.evo.EvoLedger
import com.example.zhengdao.baopu.loop.evo.EvoFixtures
import com.example.zhengdao.baopu.loop.evo.EvoParamKey
import com.example.zhengdao.baopu.loop.evo.EvoProposalStatus
import com.example.zhengdao.baopu.loop.evo.EvoService
import com.example.zhengdao.baopu.loop.evo.ParamChange
import com.example.zhengdao.baopu.state.simulate.SimCodes
import com.example.zhengdao.baopu.state.simulate.SimConflict
import com.example.zhengdao.baopu.state.simulate.SimDim
import com.example.zhengdao.baopu.worldmodel.WorldSimRuntime
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

internal class LoopSurfaceTest {

    private val dirs = mutableListOf<File>()
    private lateinit var globalDir: File

    private fun newDir(prefix: String): File = Files.createTempDirectory(prefix).toFile().also { dirs += it }

    @Before
    fun setUp() {
        globalDir = newDir("loop-global-")
        DecisionLedger.resetForTest()
        RoyalDecisionLedger.resetForTest()
        DecisionLedger.install(globalDir)
        val dummy = newDir("loop-products-")
        OpinionWiring.installConflictProducts { dummy }
    }

    @After
    fun cleanup() {
        OpinionWiring.installConflictProducts { null }
        RoyalDecisionLedger.resetForTest()
        DecisionLedger.resetForTest()
        dirs.forEach { runCatching { it.deleteRecursively() } }
    }

    private fun simConflict() = SimConflict(
        beat = 1,
        dim = SimDim.SHAPE_EXTENT,
        first = "730",
        firstLevel = 2,
        second = "727",
        secondLevel = 0,
    )

    private fun world(sim: WorldSimRuntime.SimReading?): WorldStateRead = WorldStateRead(
        activityGrades = listOf("中", "低"),
        activityWindow = "近三日",
        activitySource = "活动读数",
        weightMassSource = "重量读数",
        weightVolume = listOf("积液", "适中"),
        rankDirection = "常态",
        sim = sim,
    )

    @Test
    fun `收工入账落事件世界状态冲突与错题队列`() {
        val ws = newDir("loop-ws-")
        val products = MemoryLayout.productsDir(ws).also { it.mkdirs() }
        OpinionWiring.installConflictProducts { products }
        val sim = WorldSimRuntime.SimReading(SimCodes.CONFLICT, 1, 7, listOf(simConflict()), 0, 2)
        val out = LoopService.settle(ws, 1_000L, 7L, world = { world(sim) })
        assertEquals(ConflictVerdict.CONFLICT, out.verdict)
        assertEquals(1, out.conflictsAdded)
        assertEquals(1, out.wrongAdded)
        assertEquals(0, out.gapAdded)
        assertEquals(1, out.surfaced)
        assertTrue(out.escalation.contains(EscalationThreshold.CONFLICT_UNRESOLVED))
        val ledger = LoopLedger(ws)
        val kinds = ledger.events().map { it.kind }
        assertTrue(kinds.contains(LoopEventKind.ROUND_SETTLED))
        assertTrue(kinds.contains(LoopEventKind.WORLD_STATE))
        assertTrue(kinds.contains(LoopEventKind.CONFLICT))
        assertTrue(kinds.contains(LoopEventKind.ESCALATION))
        val worldEvent = ledger.events().first { it.kind == LoopEventKind.WORLD_STATE }
        assertEquals(SchemaTerm.STATE, worldEvent.term)
        assertEquals("SIM-CONFLICT", worldEvent.fields["simCode"])
        assertEquals("1", worldEvent.fields["simConflicts"])
        assertTrue(worldEvent.evidence.any { it.ref.contains("WorldModel.kt") })
        val conflict = ledger.conflicts().single()
        assertEquals(SimDim.SHAPE_EXTENT.label, conflict.target)
        assertTrue(conflict.beforeEvidence.isNotEmpty() && conflict.nowEvidence.isNotEmpty())
        val wrong = LoopQueues(ws).wrong().single()
        assertEquals(SimDim.SHAPE_EXTENT.label, wrong.target)
        assertTrue(wrong.summary.contains("SIM-CONFLICT"))
        assertEquals("错题条目要带两边证据", 2, wrong.evidence.size)
        assertTrue(wrong.evidence.all { LoopRefs.jumpable(it.locator()) })
        assertTrue(LoopRefs.jumpable(wrong.ref))
        assertTrue("错题队列不该混进缺口", LoopQueues(ws).gap().isEmpty())
    }

    @Test
    fun `未消解冲突经既有通道进决策中心冲突组且御批后可消解`() {
        val ws = newDir("loop-ws-")
        val products = MemoryLayout.productsDir(ws).also { it.mkdirs() }
        OpinionWiring.installConflictProducts { products }
        val sim = WorldSimRuntime.SimReading(SimCodes.CONFLICT, 1, 7, listOf(simConflict()), 0, 2)
        val first = LoopService.settle(ws, 1_000L, 7L, world = { world(sim) })
        assertEquals(1, first.surfaced)
        val conflicts = OpinionConflicts.readAll(products)
        assertEquals(1, conflicts.size)
        val oc = conflicts.single()
        val ledger = LoopLedger(ws)
        assertEquals(oc.id, LoopEscalation.opinionConflictOf(ledger.conflicts().single()).id)
        assertTrue("证据带两边定位与闭环冲突号", oc.evidence.any { it.contains("sim:trace/") } && oc.evidence.any { it.startsWith("loop:") })
        // 人拍板：批（按御批账既有行格式落 御批.jsonl；直跑 JVM 不走 android.util.Log 的 record 路径）
        val decision = org.json.JSONObject()
            .put("v", 1)
            .put("op", oc.id)
            .put("verdict", "approve")
            .put("at", 1_500L)
            .put("day", "2026-12-20")
            .put("card", oc.id)
        File(globalDir, RoyalDecisionLedger.FILE_NAME).appendText(decision.toString() + "\n")
        assertTrue(LoopEscalation.unresolved(ledger.conflicts(), RoyalDecisionLedger.replay()).isEmpty())
        val second = LoopService.settle(ws, 2_000L, 7L, world = { world(sim) })
        assertEquals("同一冲突不重复入账", 0, second.conflictsAdded)
        assertEquals("已消解不再重复上浮", 0, second.surfaced)
        assertTrue(second.escalation.isEmpty())
        assertTrue(
            "上浮解除要留一行账",
            ledger.events().any { it.kind == LoopEventKind.ESCALATION && it.summary.contains("解除") },
        )
    }

    @Test
    fun `无推演trace判UNKNOWN进缺口队列且无问题不弹卡`() {
        val ws = newDir("loop-ws-")
        val products = MemoryLayout.productsDir(ws).also { it.mkdirs() }
        OpinionWiring.installConflictProducts { products }
        val out = LoopService.settle(ws, 1_000L, 7L, world = { world(null) })
        assertEquals(ConflictVerdict.UNKNOWN, out.verdict)
        assertEquals(0, out.conflictsAdded)
        assertEquals(1, out.gapAdded)
        assertEquals(0, out.surfaced)
        assertTrue(out.escalation.isEmpty())
        assertTrue(OpinionConflicts.readAll(products).isEmpty())
        assertTrue(LoopQueues(ws).wrong().isEmpty())
        val gap = LoopQueues(ws).gap().single()
        assertEquals("world-sim", gap.target)
        assertTrue(LoopRefs.jumpable(gap.ref))
    }

    @Test
    fun `候选默认UNKNOWN进缺口队列而CONFLICT进错题队列互不混`() {
        val ws = newDir("loop-ws-")
        val unknown = LoopRecord("c1", SchemaTerm.ATTRIBUTE, "身", "体重", "180", BItemp(10L, 20L))
        assertTrue(LoopService.propose(ws, unknown) is RecordWrite.Admitted)
        val conflict = unknown.copy(id = "c2", status = LoopStatus.CONFLICT)
        assertTrue(LoopService.propose(ws, conflict) is RecordWrite.Admitted)
        val bad = unknown.copy(id = "c3", status = LoopStatus.CONFIRMED)
        assertTrue(LoopService.propose(ws, bad) is RecordWrite.Rejected)
        val queues = LoopQueues(ws)
        assertEquals(1, queues.gap().size)
        assertEquals("cand:c1", queues.gap().single().key)
        assertEquals(1, queues.wrong().size)
        assertEquals("cand:c2", queues.wrong().single().key)
        assertEquals(2, LoopLedger(ws).records().size)
    }

    @Test
    fun `上浮门槛五条写明且段A只评两条`() {
        assertEquals(5, EscalationThreshold.entries.size)
        assertEquals(
            listOf("CONFLICT 未消解 ≥1 条", "UNKNOWN 占比 > 20%"),
            EscalationThreshold.entries.filter { it.segment == "段A" }.map { it.cn },
        )
        assertEquals(3, EscalationThreshold.entries.count { it.segment == "段C" })
        assertTrue(EscalationThreshold.entries.any { it.cn.contains("左右相") })
        assertTrue(EscalationThreshold.entries.any { it.cn.contains("预算超限") })
        assertTrue(EscalationThreshold.entries.any { it.cn.contains("连续 5 次全批") })
        assertTrue(LoopEscalation.evaluate(LoopTally(0, 5, 1)).isEmpty())
        assertEquals(
            listOf(EscalationThreshold.UNKNOWN_OVER_RATIO),
            LoopEscalation.evaluate(LoopTally(0, 5, 2)),
        )
        assertTrue("分母 0 不触发占比门槛", LoopEscalation.evaluate(LoopTally(0, 0, 0)).isEmpty())
        assertEquals(
            listOf(EscalationThreshold.CONFLICT_UNRESOLVED),
            LoopEscalation.evaluate(LoopTally(1, 0, 0)),
        )
        assertEquals(0.20, LoopEscalation.unknownRatio(LoopTally(0, 5, 1)), 0.0001)
    }

    @Test
    fun `UNKNOWN占比超阈值进上浮事件`() {
        val ws = newDir("loop-ws-")
        val products = MemoryLayout.productsDir(ws).also { it.mkdirs() }
        OpinionWiring.installConflictProducts { products }
        val sim = WorldSimRuntime.SimReading(SimCodes.OK, 1, 7, emptyList(), 0, 2)
        assertTrue(LoopService.propose(ws, LoopRecord("u1", SchemaTerm.ATTRIBUTE, "身", "体重", "1", BItemp(1L, 1L))) is RecordWrite.Admitted)
        assertTrue(LoopService.propose(ws, LoopRecord("u2", SchemaTerm.ATTRIBUTE, "身", "胸围", "2", BItemp(1L, 1L))) is RecordWrite.Admitted)
        val out = LoopService.settle(ws, 1_000L, 7L, world = { world(sim) })
        assertEquals(ConflictVerdict.PASS, out.verdict)
        assertEquals(listOf(EscalationThreshold.UNKNOWN_OVER_RATIO), out.escalation)
        assertEquals(0, out.surfaced)
        assertTrue("无冲突时不得往冲突组塞卡", OpinionConflicts.readAll(products).isEmpty())
        assertTrue(LoopLedger(ws).events().any { it.kind == LoopEventKind.ESCALATION && it.fields["thresholds"] == "UNKNOWN_OVER_RATIO" })
    }

    @Test
    fun `治理中心只读快照可读`() {
        val ws = newDir("loop-ws-")
        assertEquals("尚无入账", LoopGovernance.snapshot(ws))
        val products = MemoryLayout.productsDir(ws).also { it.mkdirs() }
        OpinionWiring.installConflictProducts { products }
        val sim = WorldSimRuntime.SimReading(SimCodes.CONFLICT, 1, 7, listOf(simConflict()), 0, 2)
        LoopService.settle(ws, 1_000L, 7L, world = { world(sim) })
        val text = LoopGovernance.snapshot(ws)
        assertTrue(text, text.contains("事件 "))
        assertTrue(text, text.contains("未消解冲突 1"))
        assertTrue(text, text.contains("错题 1"))
        assertTrue(text, text.contains("缺口 0"))
        assertTrue(text, text.contains("上浮门槛：CONFLICT 未消解 ≥1 条"))
        assertFalse(text.contains("尚无入账"))
    }

    @Test
    fun `1447生效档2时单条冲突既不记上浮也不进决策中心`() {
        val ws = newDir("loop-cmin-ws-")
        val products = MemoryLayout.productsDir(ws).also { it.mkdirs() }
        OpinionWiring.installConflictProducts { products }
        val ce = EvoCounterexample("ce-c", "边界：1 条未消解冲突", "档1 上浮；档2 不上浮")
        val p = EvoFixtures.proposal(
            id = "p-cmin-prod",
            changes = listOf(ParamChange(EvoParamKey.CONFLICT_SURFACE_MIN, 0, 1)),
            counterexamples = listOf(ce),
        )
        assertEquals(
            EvoProposalStatus.PENDING_HUMAN,
            EvoService.submit(ws, p, ChancellorVote.APPROVE, ChancellorVote.APPROVE, listOf(ce.id), 1_000L).status,
        )
        assertTrue(EvoService.approveByUser(ws, "p-cmin-prod", 1_001L).approved)

        val sim = WorldSimRuntime.SimReading(SimCodes.CONFLICT, 1, 7, listOf(simConflict()), 0, 2)
        val out = LoopService.settle(ws, 2_000L, 7L, world = { world(sim) })
        assertEquals(1, out.conflictsAdded)
        assertFalse("生效档2：1 条冲突不上浮", out.escalation.contains(EscalationThreshold.CONFLICT_UNRESOLVED))
        assertEquals("生效档2：不往决策中心塞卡", 0, out.surfaced)
        assertTrue(OpinionConflicts.readAll(products).isEmpty())
        assertFalse("治理中心只读详情同步生效档", LoopGovernance.snapshot(ws).contains("上浮门槛：CONFLICT 未消解"))
        // 反向：默认档 1 仍上浮——须同时去掉生效行与已批记录：1446 的 settle 先 recover，
        // 只删生效行时已落盘 approved=true 会作提交点把档2 生效行补回。
        assertTrue(EvoLedger(ws).file(EvoFiles.EFFECTIVE).delete())
        assertTrue(EvoLedger(ws).file(EvoFiles.APPROVALS).delete())
        val again = LoopService.settle(ws, 3_000L, 7L, world = { world(sim) })
        assertTrue("默认档 1 行为不变", again.escalation.contains(EscalationThreshold.CONFLICT_UNRESOLVED))
    }
}