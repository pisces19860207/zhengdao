// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百五十一批 · 776 队列消费闭环测试：
// R1 四态生命周期与迁移守卫；R2 用户补证更新候选（不改状态/值/批准位）；
// R3 冲突裁定后退出队列并关联最终裁定；R4 处理失败重新入队可重试；
// R5 既有段A语义不回归、不改主判定；R6 接线 WorldModel 门面可读 + SimStep 可达；R7 硬规七。
package com.example.zhengdao.baopu.loop

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.DecisionLedger
import com.example.zhengdao.baopu.MemoryLayout
import com.example.zhengdao.baopu.agent.OpinionWiring
import com.example.zhengdao.baopu.agent.RoyalDecisionLedger
import com.example.zhengdao.baopu.state.simulate.SimCodes
import com.example.zhengdao.baopu.state.simulate.SimConflict
import com.example.zhengdao.baopu.state.simulate.SimDim
import com.example.zhengdao.baopu.state.simulate.SimStep
import com.example.zhengdao.baopu.worldmodel.WorldModel
import com.example.zhengdao.baopu.worldmodel.WorldSimRuntime
import com.example.zhengdao.baopu.worldproto.WorldProtoStore
import java.io.File
import java.nio.file.Files
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

internal class LoopQueueCloseTest {

    private val dirs = mutableListOf<File>()
    private lateinit var globalDir: File

    private fun newDir(prefix: String): File = Files.createTempDirectory(prefix).toFile().also { dirs += it }

    private fun ws(): File = newDir("loop-close-ws-")

    private fun ev(line: Int = 3) = listOf(Evidence("file", "file:doc/a.md", line))

    @Before
    fun setUp() {
        globalDir = newDir("loop-close-global-")
        DecisionLedger.resetForTest()
        RoyalDecisionLedger.resetForTest()
        DecisionLedger.install(globalDir)
        OpinionWiring.installConflictProducts { null }
    }

    @After
    fun cleanup() {
        OpinionWiring.installConflictProducts { null }
        RoyalDecisionLedger.resetForTest()
        DecisionLedger.resetForTest()
        WorldSimRuntime.resetForTest()
        dirs.forEach { runCatching { it.deleteRecursively() } }
    }

    private fun simConflict() = SimConflict(1, SimDim.SHAPE_EXTENT, "730", 2, "727", 0)

    private fun world(sim: WorldSimRuntime.SimReading?): WorldStateRead = WorldStateRead(
        activityGrades = listOf("中", "低"),
        activityWindow = "近三日",
        activitySource = "活动读数",
        weightMassSource = "重量读数",
        weightVolume = listOf("积液", "适中"),
        rankDirection = "常态",
        sim = sim,
    )

    private fun conflictWorld(): File {
        val ws = ws()
        val products = MemoryLayout.productsDir(ws).also { it.mkdirs() }
        OpinionWiring.installConflictProducts { products }
        return ws
    }

    private fun writeDecision(cardKey: String, verdict: String, atMs: Long) {
        val decision = JSONObject()
            .put("v", 1)
            .put("op", cardKey)
            .put("verdict", verdict)
            .put("at", atMs)
            .put("day", "2026-12-22")
            .put("card", cardKey)
        File(globalDir, RoyalDecisionLedger.FILE_NAME).appendText(decision.toString() + "\n")
    }

    private fun src(rel: String): String = SrcRoots.find(rel).readText()

    private fun flat(text: String): String = text.replace(Regex("\\s+"), " ")

    // ── R1：四态状态机与迁移守卫 ─────────────────────────────────────────────

    @Test
    fun `R1_四态迁移表与终态不可逆`() {
        assertEquals(4, QueueState.entries.size)
        assertTrue(QueueState.PENDING.canGoTo(QueueState.PROCESSING))
        assertFalse(QueueState.PENDING.canGoTo(QueueState.PENDING))
        assertFalse(QueueState.PENDING.canGoTo(QueueState.RESOLVED))
        assertFalse(QueueState.PENDING.canGoTo(QueueState.REJECTED))
        assertTrue(QueueState.PROCESSING.canGoTo(QueueState.RESOLVED))
        assertTrue(QueueState.PROCESSING.canGoTo(QueueState.REJECTED))
        assertTrue("处理失败可回待处理重入", QueueState.PROCESSING.canGoTo(QueueState.PENDING))
        assertFalse(QueueState.PROCESSING.canGoTo(QueueState.PROCESSING))
        listOf(QueueState.RESOLVED, QueueState.REJECTED).forEach { terminal ->
            assertFalse(terminal.active)
            QueueState.entries.forEach { next -> assertFalse(terminal.canGoTo(next)) }
        }
        assertTrue(QueueState.PENDING.active && QueueState.PROCESSING.active)
        val queuesSrc = flat(src("app/src/main/java/com/example/zhengdao/baopu/loop/LoopQueues.kt"))
        assertTrue(queuesSrc.contains("fun canGoTo(next: QueueState): Boolean = when (this)"))
        assertTrue(queuesSrc.contains("PENDING -> next == PROCESSING"))
        assertTrue(queuesSrc.contains("PROCESSING -> next == RESOLVED || next == REJECTED || next == PENDING"))
        assertTrue(queuesSrc.contains("RESOLVED, REJECTED -> false"))
    }

    @Test
    fun `R1_队列生命周期迁移守卫与出队`() {
        val root = ws()
        val q = LoopQueues(root)
        assertTrue(q.addWrong("w1", "形状", "错题", "ledger:冲突账.jsonl#c1", ev(), BItemp(1L, 2L)))
        assertFalse("待处理不能直接已解", q.resolve(QueueKind.WRONG, "w1", "ledger:御批.jsonl#k", 10L))
        assertFalse("待处理不能直接驳回", q.reject(QueueKind.WRONG, "w1", "不成立", 10L))
        assertFalse("待处理不能直接算失败", q.fail(QueueKind.WRONG, "w1", "未开始处理", 10L))
        assertEquals(QueueState.PENDING, q.find(QueueKind.WRONG, "w1")!!.state)
        assertTrue(q.claim(QueueKind.WRONG, "w1", 11L))
        assertEquals(QueueState.PROCESSING, q.wrong().single().state)
        assertFalse("处理中不得重复占用", q.claim(QueueKind.WRONG, "w1", 12L))
        assertFalse("空落点不得已解", q.resolve(QueueKind.WRONG, "w1", "", 12L))
        assertFalse("不可跳落点不得已解", q.resolve(QueueKind.WRONG, "w1", "no-scheme", 12L))
        assertEquals(QueueState.PROCESSING, q.find(QueueKind.WRONG, "w1")!!.state)
        assertTrue(q.resolve(QueueKind.WRONG, "w1", "ledger:御批.jsonl#cf:k", 13L))
        assertTrue("已解退出在队清单", q.wrong().isEmpty())
        val done = q.all(QueueKind.WRONG).single()
        assertEquals(QueueState.RESOLVED, done.state)
        assertEquals("ledger:御批.jsonl#cf:k", done.resolutionRef)
        assertTrue(LoopRefs.jumpable(done.resolutionRef))
        assertFalse("终态不可回处理中", q.claim(QueueKind.WRONG, "w1", 14L))
        assertFalse("终态不可再失败重入", q.fail(QueueKind.WRONG, "w1", "x", 14L))
        assertFalse("终态不可改驳回", q.reject(QueueKind.WRONG, "w1", "x", 14L))
        assertFalse("同 key 不再重复堆", q.addWrong("w1", "形状", "错题", "ledger:冲突账.jsonl#c1", ev(), BItemp(1L, 2L)))

        assertTrue(q.addGap("g1", "身.体力", "待补", "ledger:缺口队列.jsonl#g1", ev(), BItemp(1L, 2L)))
        assertTrue(q.claim(QueueKind.GAP, "g1", 20L))
        assertTrue(q.reject(QueueKind.GAP, "g1", "证据不成立", 21L, "ledger:缺口队列.jsonl#g1"))
        assertTrue("驳回也退出在队清单", q.gap().isEmpty())
        val rejected = q.all(QueueKind.GAP).single()
        assertEquals(QueueState.REJECTED, rejected.state)
        assertEquals("证据不成立", rejected.note)
        assertEquals("ledger:缺口队列.jsonl#g1", rejected.resolutionRef)
        assertEquals(2, q.all(QueueKind.WRONG).size + q.all(QueueKind.GAP).size)
    }

    // ── R2：用户补证据 → 候选更新 ─────────────────────────────────────────────

    @Test
    fun `R2_用户补证据更新候选并出队且不改状态值批准位`() {
        val root = ws()
        val candidate = LoopRecord(
            id = "c1", term = SchemaTerm.ATTRIBUTE, subject = "身", predicate = "体重", value = "180",
            time = BItemp(10L, 20L), evidence = listOf(Evidence("file", "file:doc/a.md", 1)),
        )
        assertTrue(LoopService.propose(root, candidate) is RecordWrite.Admitted)
        val q = LoopQueues(root)
        assertEquals(QueueState.PENDING, q.gap().single().state)
        val before = LoopLedger(root).records().single()
        assertEquals(1, before.evidence.size)

        val res = LoopQueueClose.supplyEvidence(root, "c1", listOf(Evidence("file", "file:doc/b.md", 7)), 100L)
        assertEquals(EvidenceSupplyResult.UPDATED, res)
        val ledger = LoopLedger(root)
        val after = ledger.records().single()
        assertEquals("c1", after.id)
        assertEquals("主判定状态不动", LoopStatus.UNKNOWN, after.status)
        assertEquals("值不动", "180", after.value)
        assertFalse("不自动人批", after.approvedByUser)
        assertEquals(2, after.evidence.size)
        assertEquals("file:doc/a.md:1", after.evidence[0].locator())
        assertEquals("file:doc/b.md:7", after.evidence[1].locator())
        assertEquals("validTime 不动", 10L, after.time.validTimeMs)
        assertEquals(100L, after.time.transactionTimeMs)
        val storedEv = WorldProtoStore(root).findEvidence("ev:c1:1")
        assertNotNull("新证据进 world_evidence", storedEv)
        assertEquals("doc/b.md", storedEv!!.doc)
        assertEquals(7, storedEv.line)
        assertTrue("补证后不重复计数", ledger.records().size == 1)
        assertTrue("补证前旧版本仍可按事务时间回放", ledger.recordsAsOf(10L, 20L).single().evidence.size == 1)
        assertEquals(2, ledger.recordsAsOf(10L, 100L).single().evidence.size)
        val tally = LoopEscalation.tallyOf(ledger, emptyList())
        assertEquals(1, tally.candidatesTotal)
        assertEquals(1, tally.candidatesUnknown)

        assertTrue("补证缺口已解并退出队列", q.gap().isEmpty())
        val closed = q.all(QueueKind.GAP).single()
        assertEquals(QueueState.RESOLVED, closed.state)
        assertEquals("ledger:" + LedgerFiles.RECORDS + "#c1", closed.resolutionRef)
        val jump = LoopRefs.parse(closed.resolutionRef)!!
        assertEquals(RefKind.LEDGER, jump.kind)
        assertEquals("c1", jump.anchor)
    }

    @Test
    fun `R2_补证输入非法不动队列_错题候选不被补证直接出队`() {
        val root = ws()
        assertTrue(
            LoopService.propose(
                root,
                LoopRecord(
                    "c1", SchemaTerm.ATTRIBUTE, "身", "体重", "180", BItemp(10L, 20L),
                    evidence = listOf(Evidence("file", "file:doc/a.md", 1)),
                ),
            ) is RecordWrite.Admitted,
        )
        val q = LoopQueues(root)
        assertEquals(EvidenceSupplyResult.INVALID, LoopQueueClose.supplyEvidence(root, "c1", emptyList(), 50L))
        assertEquals(
            EvidenceSupplyResult.INVALID,
            LoopQueueClose.supplyEvidence(root, "c1", listOf(Evidence("file", "no-line", 0)), 50L),
        )
        val still = q.gap().single()
        assertEquals(QueueState.PENDING, still.state)
        assertEquals(0, still.attempts)
        assertEquals(EvidenceSupplyResult.NO_ITEM, LoopQueueClose.supplyEvidence(root, "missing", ev(), 50L))
        assertEquals(1, LoopLedger(root).records().single().evidence.size)

        val wrong = LoopRecord(
            "c2", SchemaTerm.ATTRIBUTE, "身", "体重", "190", BItemp(10L, 20L), status = LoopStatus.CONFLICT,
            evidence = listOf(Evidence("file", "file:doc/c.md", 5)),
        )
        assertTrue(LoopService.propose(root, wrong) is RecordWrite.Admitted)
        assertEquals(
            "错题候选要等冲突裁定，补证不直接出队",
            EvidenceSupplyResult.NO_ITEM,
            LoopQueueClose.supplyEvidence(root, "c2", listOf(Evidence("file", "file:doc/b.md", 2)), 60L),
        )
        assertEquals(QueueState.PENDING, q.wrong().single().state)
        assertEquals(1, LoopLedger(root).records().first { it.id == "c2" }.evidence.size)
    }

    @Test
    fun `R2_R4_补证写失败重新入队且重试成功`() {
        val root = ws()
        val candidate = LoopRecord(
            "c1", SchemaTerm.ATTRIBUTE, "身", "体重", "180", BItemp(10L, 20L),
            evidence = listOf(Evidence("file", "file:doc/a.md", 1)),
        )
        assertTrue(LoopService.propose(root, candidate) is RecordWrite.Admitted)
        val q = LoopQueues(root)
        val failed = LoopQueueClose.supplyEvidence(
            root, "c1", listOf(Evidence("file", "file:doc/b.md", 7)), 100L,
            writeEvidence = { _, _, _, _ -> false },
        )
        assertEquals(EvidenceSupplyResult.WRITE_FAILED, failed)
        val back = q.gap().single()
        assertEquals("失败回待处理重新入队", QueueState.PENDING, back.state)
        assertEquals(1, back.attempts)
        assertEquals("补证落账失败", back.note)
        assertEquals("候选证据没被脏改", 1, LoopLedger(root).records().single().evidence.size)

        val retried = LoopQueueClose.supplyEvidence(root, "c1", listOf(Evidence("file", "file:doc/b.md", 7)), 200L)
        assertEquals(EvidenceSupplyResult.UPDATED, retried)
        assertTrue(q.gap().isEmpty())
        val closed = q.all(QueueKind.GAP).single()
        assertEquals(QueueState.RESOLVED, closed.state)
        assertEquals(1, closed.attempts)
        assertEquals(2, LoopLedger(root).records().single().evidence.size)
    }

    // ── R3：冲突消解 → 退出队列并关联最终裁定 ───────────────────────────────

    private fun adjudicatedConflict(verdict: String): Triple<File, String, LoopQueues> {
        val root = conflictWorld()
        val sim = WorldSimRuntime.SimReading(SimCodes.CONFLICT, 1, 7, listOf(simConflict()), 0, 2)
        val first = LoopService.settle(root, 1_000L, 7L, world = { world(sim) })
        assertEquals(ConflictVerdict.CONFLICT, first.verdict)
        val conflict = LoopLedger(root).conflicts().single()
        val cardKey = LoopEscalation.opinionConflictOf(conflict).id
        writeDecision(cardKey, verdict, 1_500L)
        return Triple(root, cardKey, LoopQueues(root))
    }

    @Test
    fun `R3_批裁定后错题退出队列并可追到最终裁定`() {
        val root = conflictWorld()
        val sim = WorldSimRuntime.SimReading(SimCodes.CONFLICT, 1, 7, listOf(simConflict()), 0, 2)
        LoopService.settle(root, 1_000L, 7L, world = { world(sim) })
        val conflict = LoopLedger(root).conflicts().single()
        val cardKey = LoopEscalation.opinionConflictOf(conflict).id
        val q = LoopQueues(root)
        assertEquals(QueueState.PENDING, q.wrong().single().state)
        val idle = LoopQueueClose.consume(root, 1_100L, RoyalDecisionLedger.replay())
        assertEquals(0, idle.resolved)
        assertEquals("未裁定的条目留在待处理，不空转 claim", QueueState.PENDING, q.find(QueueKind.WRONG, "conflict:" + conflict.id)!!.state)
        assertEquals(0, q.find(QueueKind.WRONG, "conflict:" + conflict.id)!!.attempts)

        writeDecision(cardKey, "approve", 1_500L)
        val decisions = RoyalDecisionLedger.replay()
        val decision = LoopQueueClose.adjudicationOf(conflict, decisions)
        assertNotNull(decision)
        val out = LoopService.settle(root, 2_000L, 7L, world = { world(sim) })
        assertEquals("不改主判定", ConflictVerdict.CONFLICT, out.verdict)
        assertEquals(0, out.conflictsAdded)
        assertEquals(1, out.queueResolved)
        assertEquals(0, out.queueRequeued)
        assertEquals("已解退出在队清单", 0, q.wrong().size)
        val closed = q.all(QueueKind.WRONG).single()
        assertEquals(QueueState.RESOLVED, closed.state)
        assertEquals(LoopQueueClose.adjudicationRef(decision!!), closed.resolutionRef)
        assertEquals("ledger:" + RoyalDecisionLedger.FILE_NAME + "#" + cardKey, closed.resolutionRef)
        val jump = LoopRefs.parse(closed.resolutionRef)!!
        assertEquals(RefKind.LEDGER, jump.kind)
        assertEquals(RoyalDecisionLedger.FILE_NAME, jump.target)
        assertEquals(cardKey, jump.anchor)
        val rows = File(globalDir, RoyalDecisionLedger.FILE_NAME).readLines().map { JSONObject(it) }
        val linked = rows.single { it.optString("card") == jump.anchor }
        assertEquals("可追到最终裁定本身", "approve", linked.optString("verdict"))
        assertEquals(1_500L, linked.optLong("at"))
        assertTrue("裁定后未消解冲突清空", LoopEscalation.unresolved(LoopLedger(root).conflicts(), decisions).isEmpty())
        assertTrue("冲突账本身保留", LoopLedger(root).conflicts().size == 1)
    }

    @Test
    fun `R3_驳裁定同样退出队列并关联最终裁定`() {
        val (root, cardKey, q) = adjudicatedConflict("reject")
        val sim = WorldSimRuntime.SimReading(SimCodes.CONFLICT, 1, 7, listOf(simConflict()), 0, 2)
        val out = LoopService.settle(root, 2_000L, 7L, world = { world(sim) })
        assertEquals(ConflictVerdict.CONFLICT, out.verdict)
        assertEquals(1, out.queueRejected)
        assertEquals(0, out.queueResolved)
        assertTrue("驳回也退出在队清单", q.wrong().isEmpty())
        val closed = q.all(QueueKind.WRONG).single()
        assertEquals(QueueState.REJECTED, closed.state)
        assertEquals("ledger:" + RoyalDecisionLedger.FILE_NAME + "#" + cardKey, closed.resolutionRef)
        assertTrue(closed.note.contains("已驳"))
        val anchor = LoopRefs.parse(closed.resolutionRef)!!.anchor
        val row = File(globalDir, RoyalDecisionLedger.FILE_NAME).readLines().map { JSONObject(it) }
            .single { it.optString("card") == anchor }
        assertEquals("reject", row.optString("verdict"))
    }

    // ── R4：处理失败 → 重新入队 ──────────────────────────────────────────────

    @Test
    fun `R4_消费写盘失败重新入队且再次消费成功`() {
        val (root, cardKey, _) = adjudicatedConflict("approve")
        val gated = LoopQueues(root) { _, line ->
            runCatching { JSONObject(line).optString("state") }.getOrNull() != QueueState.RESOLVED.wire
        }
        val decisions = RoyalDecisionLedger.replay()
        val first = LoopQueueClose.consume(root, 2_000L, decisions, gated)
        assertEquals(0, first.resolved)
        assertEquals(1, first.requeued)
        val q = LoopQueues(root)
        val back = q.wrong().single()
        assertEquals(QueueState.PENDING, back.state)
        assertEquals(1, back.attempts)
        assertEquals("解决落账失败", back.note)

        val second = LoopQueueClose.consume(root, 3_000L, decisions)
        assertEquals(1, second.resolved)
        assertEquals(0, second.requeued)
        assertTrue(q.wrong().isEmpty())
        val done = q.all(QueueKind.WRONG).single()
        assertEquals(QueueState.RESOLVED, done.state)
        assertEquals(1, done.attempts)
        assertEquals("ledger:" + RoyalDecisionLedger.FILE_NAME + "#" + cardKey, done.resolutionRef)
    }

    @Test
    fun `R4_队列层直接失败重入保留重入次数并允许再次处理`() {
        val root = ws()
        val q = LoopQueues(root)
        assertTrue(q.addGap("g1", "身.体力", "待补", "ledger:缺口队列.jsonl#g1", ev(), BItemp(1L, 2L)))
        assertTrue(q.claim(QueueKind.GAP, "g1", 10L))
        assertTrue(q.fail(QueueKind.GAP, "g1", "临时落账失败", 11L))
        val back = q.gap().single()
        assertEquals(QueueState.PENDING, back.state)
        assertEquals(1, back.attempts)
        assertEquals("临时落账失败", back.note)
        assertTrue(q.claim(QueueKind.GAP, "g1", 12L))
        assertTrue(q.fail(QueueKind.GAP, "g1", "再次失败", 13L))
        assertEquals(2, q.gap().single().attempts)
        assertTrue(q.claim(QueueKind.GAP, "g1", 14L))
        assertTrue(q.resolve(QueueKind.GAP, "g1", "ledger:缺口队列.jsonl#g1", 15L))
        assertTrue(q.gap().isEmpty())
        assertEquals(2, q.all(QueueKind.GAP).single().attempts)
    }

    // ── R6：接线 WorldModel 门面可读 + SimStep 可达 ───────────────────────────

    @Test
    fun `R6_WorldModel门面可读且SimStep可达并只读不写盘`() {
        val root = ws()
        val q = LoopQueues(root)
        assertTrue(q.addWrong("w1", "形状", "错题", "ledger:冲突账.jsonl#c1", ev(), BItemp(1L, 2L)))
        assertTrue(q.addGap("g1", "身.体力", "待补", "ledger:缺口队列.jsonl#g1", ev(), BItemp(1L, 2L)))
        assertTrue(q.claim(QueueKind.WRONG, "w1", 10L))
        val expected = "[队列闭环] 错题 待0/处1/解0/驳0｜缺口 待1/处0/解0/驳0"
        val dir = LedgerFiles.dirOf(root)
        val beforeFiles = dir.list()!!.sorted()
        val beforeBytes = beforeFiles.associateWith { File(dir, it).readBytes().toList() }
        val viaModel = WorldModel.loopQueue(root.path)
        val viaSim = SimStep.loopQueueLine(root.path)
        assertEquals(expected, viaModel)
        assertEquals(viaModel, viaSim)
        val afterFiles = dir.list()!!.sorted()
        assertEquals("只读不增文件", beforeFiles, afterFiles)
        assertEquals(
            "只读不改内容",
            beforeBytes,
            afterFiles.associateWith { File(dir, it).readBytes().toList() },
        )
        assertTrue(WorldModel.loopQueue(null).contains("absent"))
        assertTrue(WorldModel.loopQueue("").contains("absent"))
        assertTrue(q.resolve(QueueKind.WRONG, "w1", "ledger:御批.jsonl#k", 20L))
        assertTrue(WorldModel.loopQueue(root.path).contains("错题 待0/处0/解1/驳0"))

        val world = flat(src("app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt"))
        val sim = flat(src("app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt"))
        val port = src("app/src/main/java/com/example/zhengdao/baopu/state/simulate/LoopQueueReadPort.kt")
        val service = flat(src("app/src/main/java/com/example/zhengdao/baopu/loop/LoopService.kt"))
        assertTrue(world.contains("fun loopQueue(rootPath: String?): String = SimStep.loopQueueLine(rootPath)"))
        assertTrue(world.contains("state/simulate/SimStep.kt:loopQueueLine"))
        assertTrue(sim.contains("fun loopQueueLine(rootPath: String?): String = LoopQueueReadPort.line(rootPath)"))
        assertTrue(port.contains("LoopQueueStatus.line(rootPath)"))
        assertTrue(port.contains("internal object LoopQueueReadPort"))
        assertTrue(service.contains("LoopQueueClose.consume(wsRoot, nowMs, decisions)"))
    }

    // ── R5 / R7：既有语义不回归与硬规七 ───────────────────────────────────────

    @Test
    fun `R5_R7_段A主判定入口保留且新增顶层声明全internal`() {
        val service = flat(src("app/src/main/java/com/example/zhengdao/baopu/loop/LoopService.kt"))
        assertTrue(service.contains("LoopConflictGate.fromSimTrace("))
        val ledger = flat(src("app/src/main/java/com/example/zhengdao/baopu/loop/LoopLedger.kt"))
        assertTrue(ledger.contains("UnknownRules.check(record, resolvedConflictIds)"))
        val closeSrc = src("app/src/main/java/com/example/zhengdao/baopu/loop/LoopQueueClose.kt")
        assertTrue(closeSrc.contains("internal object LoopQueueClose"))
        assertTrue(closeSrc.contains("internal object LoopQueueStatus"))
        val code = closeSrc.replace(Regex("(?m)^\\s*//.*$"), "")
        listOf("evolution.", "EvoProposal", "自进化提案", "grader").forEach { token ->
            assertFalse("队列消费闭环不得碰段C/判分器：$token", code.contains(token))
        }
        val decl = Regex(
            "^(?:public\\s+|protected\\s+)?(?:(?:sealed|abstract|open|data|enum|value|annotation|inline|suspend|const|external|operator|infix|tailrec|lateinit)\\s+)*(?:class|object|interface|fun|val|var|typealias)\\b",
        )
        val dir = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/loop")
        dir.listFiles { f: File -> f.isFile && f.extension == "kt" }!!.forEach { file ->
            file.readLines().filter { line ->
                line.isNotEmpty() && !line.startsWith(" ") && !line.startsWith("\t") &&
                    decl.containsMatchIn(line) && !line.startsWith("internal ") && !line.startsWith("private ")
            }.forEach { bad -> assertTrue("${file.name} 出现公开顶层声明：$bad", false) }
        }
        val port = src("app/src/main/java/com/example/zhengdao/baopu/state/simulate/LoopQueueReadPort.kt")
        assertTrue(port.lines().first { it.startsWith("package ") }.contains("com.example.zhengdao.baopu.state.simulate"))
    }

    // ── R8（1476）：PROCESSING 租约、过期回收与防双跑 ─────────────────────────

    @Test
    fun `R8_生产settle路径回收过期PROCESSING并重新claim完成`() {
        val (root, cardKey, q) = adjudicatedConflict("approve")
        val sim = WorldSimRuntime.SimReading(SimCodes.CONFLICT, 1, 7, listOf(simConflict()), 0, 2)
        val key = q.wrong().single().key
        val first = q.claimLease(QueueKind.WRONG, key, 1_600L, 1_000L) ?: error("首次认领应成功")
        assertTrue(q.fail(QueueKind.WRONG, key, "上一轮失败原因", 1_601L, first.owner))
        val crash = q.claimLease(QueueKind.WRONG, key, 1_700L, 1_000L) ?: error("崩溃前认领应成功")
        assertEquals(QueueState.PROCESSING, q.find(QueueKind.WRONG, key)!!.state)
        assertEquals(1, q.find(QueueKind.WRONG, key)!!.attempts)
        assertEquals("上一轮失败原因", q.find(QueueKind.WRONG, key)!!.lastFailure)
        assertEquals(crash.owner, q.find(QueueKind.WRONG, key)!!.leaseOwner)

        val unexpired = LoopService.settle(root, 2_699L, 7L, world = { world(sim) })
        assertEquals("未到期生产收工不回收", 0, unexpired.queueResolved)
        assertEquals(QueueState.PROCESSING, q.find(QueueKind.WRONG, key)!!.state)
        assertEquals(crash.owner, q.find(QueueKind.WRONG, key)!!.leaseOwner)

        val gone = LoopService.settle(root, 2_700L, 7L, world = { world(sim) })
        assertEquals("到期点生产 settle 回收后重新 claim 并完成", 1, gone.queueResolved)
        val done = q.all(QueueKind.WRONG).single()
        assertEquals(QueueState.RESOLVED, done.state)
        assertEquals(1, done.attempts)
        assertEquals("上一轮失败原因", done.lastFailure)
        assertEquals("ledger:" + RoyalDecisionLedger.FILE_NAME + "#" + cardKey, done.resolutionRef)
        assertEquals("", done.leaseOwner)

        val linesBefore = q.fileOf(QueueKind.WRONG).readLines().size
        val again = LoopService.settle(root, 2_800L, 7L, world = { world(sim) })
        assertEquals(0, again.queueResolved)
        assertEquals(linesBefore, q.fileOf(QueueKind.WRONG).readLines().size)
        assertEquals(QueueState.RESOLVED, q.find(QueueKind.WRONG, key)!!.state)
    }

    @Test
    fun `R8_consume边界_未到期不动_到期回收_重复claim只成一个`() {
        val root = ws()
        val q = LoopQueues(root)
        assertTrue(q.addGap("g1", "身.体力", "待补", "ledger:缺口队列.jsonl#g1", ev(), BItemp(1L, 2L)))
        val first = q.claimLease(QueueKind.GAP, "g1", 1_000L, 100L) ?: error("认领应成功")
        val file = q.fileOf(QueueKind.GAP)
        val before = file.readLines().size

        val early = LoopQueueClose.consume(root, 1_099L, emptyList())
        assertEquals(0, early.recovered)
        assertEquals(before, file.readLines().size)
        assertEquals(0, q.find(QueueKind.GAP, "g1")!!.attempts)
        assertEquals(QueueState.PROCESSING, q.find(QueueKind.GAP, "g1")!!.state)
        assertTrue("未到期第二个 claim 失败", q.claimLease(QueueKind.GAP, "g1", 1_099L, 100L) == null)
        assertEquals(before, file.readLines().size)

        val onTime = LoopQueueClose.consume(root, 1_100L, emptyList())
        assertEquals(1, onTime.recovered)
        val back = q.find(QueueKind.GAP, "g1")!!
        assertEquals(QueueState.PENDING, back.state)
        assertEquals(0, back.attempts)
        assertEquals("", back.leaseOwner)
        assertEquals(first.owner != "", true)
        assertEquals(0, LoopQueueClose.consume(root, 1_100L, emptyList()).recovered)
        val again = q.claimLease(QueueKind.GAP, "g1", 1_100L, 100L) ?: error("回收后应可认领")
        assertTrue(q.claimLease(QueueKind.GAP, "g1", 1_101L, 100L) == null)
        assertTrue(again.owner != first.owner)
        assertTrue(q.resolve(QueueKind.GAP, "g1", "ledger:缺口队列.jsonl#g1", 1_102L, again.owner))
    }

    @Test
    fun `R8_旧格式PROCESSING经真实consume回收且保留备注`() {
        val root = ws()
        val q = LoopQueues(root)
        assertTrue(q.addGap("legacy", "身.体力", "待补", "ledger:缺口队列.jsonl#legacy", ev(), BItemp(1L, 2L)))
        q.fileOf(QueueKind.GAP).appendText(
            """{"v":1,"op":"state","kind":"gap","id":"gap:legacy","key":"legacy","state":"processing","attempts":3,"resRef":"","note":"旧备注","at":1000}""" + "\n",
        )
        val file = q.fileOf(QueueKind.GAP)
        val before = file.readLines().size
        assertEquals(0, LoopQueueClose.consume(root, 1_000L + QueueLeasePolicy.TTL_MS - 1L, emptyList()).recovered)
        assertEquals(before, file.readLines().size)
        assertEquals(QueueState.PROCESSING, q.find(QueueKind.GAP, "legacy")!!.state)
        assertEquals(1, LoopQueueClose.consume(root, 1_000L + QueueLeasePolicy.TTL_MS, emptyList()).recovered)
        val back = q.find(QueueKind.GAP, "legacy")!!
        assertEquals(QueueState.PENDING, back.state)
        assertEquals(3, back.attempts)
        assertEquals("旧备注", back.note)
        assertEquals("", back.leaseOwner)
        val lease = q.claimLease(QueueKind.GAP, "legacy", 2_000L) ?: error("回收后应可认领")
        assertTrue(q.resolve(QueueKind.GAP, "legacy", "ledger:缺口队列.jsonl#legacy", 2_001L, lease.owner))
        assertEquals(3, q.all(QueueKind.GAP).single().attempts)
    }

    @Test
    fun `R8_consume回收写闸拒绝不改状态_恢复后可回收`() {
        val root = ws()
        val q = LoopQueues(root)
        assertTrue(q.addGap("g1", "身.体力", "待补", "ledger:缺口队列.jsonl#g1", ev(), BItemp(1L, 2L)))
        val lease = q.claimLease(QueueKind.GAP, "g1", 1_000L, 100L) ?: error("认领应成功")
        val file = q.fileOf(QueueKind.GAP)
        val before = file.readLines().size
        val gated = LoopQueues(root) { _, _ -> false }
        val denied = LoopQueueClose.consume(root, 1_100L, emptyList(), gated)
        assertEquals(0, denied.recovered)
        assertEquals(before, file.readLines().size)
        val still = LoopQueues(root).find(QueueKind.GAP, "g1")!!
        assertEquals(QueueState.PROCESSING, still.state)
        assertEquals(lease.owner, still.leaseOwner)
        assertEquals(1, LoopQueueClose.consume(root, 1_100L, emptyList()).recovered)
        assertEquals(QueueState.PENDING, LoopQueues(root).find(QueueKind.GAP, "g1")!!.state)
    }

    @Test
    fun `R8_生产LoopQueueClose经claimLease并按租约令牌操作`() {
        val close = flat(src("app/src/main/java/com/example/zhengdao/baopu/loop/LoopQueueClose.kt"))
        val queues = flat(src("app/src/main/java/com/example/zhengdao/baopu/loop/LoopQueues.kt"))
        val service = flat(src("app/src/main/java/com/example/zhengdao/baopu/loop/LoopService.kt"))
        assertTrue(close.contains("val recovered = queues.recoverExpired(nowMs)"))
        assertTrue(close.contains("queues.claimLease(item.kind, item.key, nowMs)"))
        assertFalse("生产路径不得走旧无令牌 claim", close.contains("queues.claim("))
        assertTrue(close.contains("queues.resolve(item.kind, item.key, ref, nowMs, owner)"))
        assertTrue(close.contains("queues.resolve(item.kind, item.key, disp.ref, nowMs, owner)"))
        assertTrue(close.contains("queues.reject(item.kind, item.key, disp.note, nowMs, disp.ref, owner)"))
        assertTrue(close.contains("queues.fail(item.kind, item.key, reason, nowMs, leaseOwner)"))
        assertTrue(close.contains("queues.fail(item.kind, item.key, \"解决落账失败\", nowMs, owner)"))
        assertTrue(service.contains("LoopQueueClose.consume(wsRoot, nowMs, decisions)"))
        val consumeAt = close.indexOf("fun consume(")
        val recoverAt = close.indexOf("val recovered = queues.recoverExpired(nowMs)")
        val pendingAt = close.indexOf("val pending = (queues.wrong() + queues.gap()).filter")
        assertTrue("回收须在消费前", consumeAt >= 0 && recoverAt > consumeAt && pendingAt > recoverAt)
        assertTrue(queues.contains("nowMs >= item.leaseExpiresAtMs"))
        assertFalse("核心逻辑不得偷用墙钟", queues.contains("System.current" + "TimeMillis("))
    }
}
