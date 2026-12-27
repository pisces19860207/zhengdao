// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百六十九批 · 776 自进化人工审批入口的端到端与接线测试（返修补强）：
// R1 审批 UI 生产入口（store 点击行为：IO 线程、连点被吞、按钮禁用）；
// R2 真 786 生产者 → 真 grader 报告 → 收据 → 自动提案 → 独立双审；
// R3 批准→生效→effectiveValue 变化 / 驳回不生效 / 旧收据换档后不复发；
// R4 启动恢复（真后台线程）与轮询重读；R6 硬规七。
package com.example.zhengdao.baopu.loop.evo

import com.example.zhengdao.baopu.MemoryLayout
import com.example.zhengdao.baopu.agent.OpinionWiring
import com.example.zhengdao.baopu.loop.BItemp
import com.example.zhengdao.baopu.loop.LoopRecord
import com.example.zhengdao.baopu.loop.LoopService
import com.example.zhengdao.baopu.loop.LoopStatus
import com.example.zhengdao.baopu.loop.SchemaTerm
import com.example.zhengdao.baopu.state.simulate.SimStep
import com.example.zhengdao.baopu.worldmodel.WorldModel
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

internal class EvoUserApprovalEntryTest {

    private val dirs = mutableListOf<File>()
    private val now = 1_700_000_000_000L

    private fun ws(): File = Files.createTempDirectory("evo-1469-").toFile().also { dirs += it }

    @After
    fun cleanup() {
        dirs.forEach { runCatching { it.deleteRecursively() } }
    }

    private fun source(rel: String): String {
        val candidates = listOf(File(rel), File("app/$rel"), File("..").resolve(rel))
        return candidates.firstOrNull { it.isFile }?.readText(Charsets.UTF_8)
            ?: throw AssertionError("找不到源码 $rel（cwd=${File(".").absolutePath}）")
    }

    private fun repoRoot(): File {
        var d: File? = File("").absoluteFile
        while (d != null) {
            if (File(d, "docs/evals/narrative/grader/grade.py").isFile) return d
            d = d.parentFile
        }
        return File("").absoluteFile
    }

    private fun sha256(file: File): String =
        MessageDigest.getInstance("SHA-256")
            .digest(file.readBytes().toString(Charsets.UTF_8).replace("\r\n", "\n").toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun python(): String? {
        for (cmd in listOf("python3", "python")) {
            val ok = runCatching {
                val p = ProcessBuilder(cmd, "-c", "import sys; sys.exit(0 if sys.version_info[0]==3 else 1)")
                    .redirectErrorStream(true).start()
                p.inputStream.readBytes()
                p.waitFor() == 0
            }.getOrDefault(false)
            if (ok) return cmd
        }
        return null
    }

    private fun items(): List<JSONObject> =
        File(repoRoot(), "docs/evals/narrative/items.jsonl").readLines()
            .filter { it.isNotBlank() }.map { JSONObject(it) }

    /**
     * 造两臂**不同的**真实预测（producer 拒绝改前=改后同一份）：
     * - 改前：把一条真值「支持」答成「矛盾」（准确率 99%）；
     * - 改后：全对（100%、幻觉 0）⇒ 无回退、可过闸；
     * - degradeUnknown：改后把「未知」都答成「支持」⇒ 幻觉率变差，校闸必拦。
     */
    private fun writePred(file: File, variant: String) {
        var flipped = false
        val text = items().joinToString("\n") { item ->
            val truth = item.getString("verdict")
            val verdict = when {
                variant == "degraded" -> if (truth == "未知") "支持" else truth
                variant == "base" && truth == "支持" && !flipped -> {
                    flipped = true
                    "矛盾"
                }
                else -> truth
            }
            JSONObject().put("id", item.getString("id")).put("verdict", verdict).toString()
        }
        file.writeText(text + "\n", Charsets.UTF_8)
    }

    /** 走真生产者 tools/evo-eval-report.py：真跑 786 grade.py（经 eval-narrative 入口）→ 报告＋收据落盘。 */
    private fun produce786(root: File, degradeUnknown: Boolean = false, fromValue: Double = 0.20, nowMs: Long = now) {
        val py = python()
        assumeTrue("本机无 python3/python，跳过真跑 786 判分器", py != null)
        val tmp = Files.createTempDirectory("evo-1469-pred-").toFile()
        try {
            val base = File(tmp, "base.jsonl").also { writePred(it, "base") }
            val cand = File(tmp, "cand.jsonl").also { writePred(it, if (degradeUnknown) "degraded" else "cand") }
            val proc = ProcessBuilder(
                py!!, File(repoRoot(), "tools/evo-eval-report.py").absolutePath,
                "--ws", root.absolutePath,
                "--base-pred", base.absolutePath, "--cand-pred", cand.absolutePath,
                "--from-value", fromValue.toString(), "--now-ms", nowMs.toString(),
            ).directory(repoRoot()).redirectErrorStream(true).start()
            val out = proc.inputStream.readBytes().toString(Charsets.UTF_8)
            assertEquals("786 生产者失败：$out", 0, proc.waitFor())
        } finally {
            tmp.deleteRecursively()
        }
        assertTrue("收据应落盘", File(EvoLedger(root).dir, EvoEvalContract.RECEIPT).isFile)
    }

    /** 旧版手写报告（无收据、无 input sha）——只用于证明它现在不再被认。 */
    private fun oldReportJson(accuracyNumerator: Int = 100): String =
        "{" +
            "\"schema\":\"narrative-eval-report/1\"," +
            "\"input\":{\"valid\":100}," +
            "\"truth\":{\"total\":100,\"sha256\":\"${EvoFixtures.SHA}\",\"counts\":{\"支持\":40,\"矛盾\":42,\"未知\":18}}," +
            "\"metrics\":{" +
            "\"overall_accuracy\":{\"numerator\":$accuracyNumerator,\"denominator\":100,\"rate\":${accuracyNumerator / 100.0}}," +
            "\"hallucination_rate\":{\"numerator\":0,\"denominator\":18,\"rate\":0.0}" +
            "}}"

    /** 真实 UNKNOWN 记录（走 LoopService.propose 落 world_fact 真账），5 条使占比 > 20%。 */
    private fun seedRealUnknown(root: File, count: Int = 5) {
        for (i in 1..count) {
            val rec = LoopRecord(
                id = "cand-$i",
                term = SchemaTerm.ATTRIBUTE,
                subject = "场景",
                predicate = "属性$i",
                value = "待审$i",
                time = BItemp(now + i, now + i),
                status = LoopStatus.UNKNOWN,
            )
            assertTrue(LoopService.propose(root, rec) is com.example.zhengdao.baopu.loop.RecordWrite.Admitted)
        }
    }

    private fun productsOf(root: File): File =
        MemoryLayout.productsDir(root).also { it.mkdirs() }.also { OpinionWiring.installConflictProducts { it } }

    // ── R1：审批 UI 生产入口（真点击行为，不只扫源码）──────────────────────

    @Test
    fun `R1_人点才批_IO线程写盘_在途同卡连点被吞_按钮禁用`() {
        val center = source("app/src/main/java/com/example/zhengdao/ui/baopu/DecisionCenterScreen.kt")
        val panel = source("app/src/main/java/com/example/zhengdao/ui/baopu/EvoApprovalPanel.kt")
        assertTrue("决策中心提案页签必须用 EvoApprovalStore", center.contains("EvoApprovalStore(wsRoot)"))
        assertTrue("提案页签必须周期轮询重读（不靠 tick）", center.contains("evoStore.poll()"))
        assertTrue("审批栏按钮须按 busy 禁用", panel.contains("enabled = !busy"))
        assertTrue("审批栏批准钮须走 store 的人点入口", panel.contains("store.approveClick(card.id, scope)"))
        assertTrue("审批栏驳回钮须走 store 的人点入口", panel.contains("store.rejectClick(card.id, scope)"))
        val auto = source("app/src/main/java/com/example/zhengdao/baopu/loop/evo/EvoAutoProposal.kt")
            .lines().joinToString("\n") { it.substringBefore("//") }
            .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
        assertFalse("生产自动提案绝不许自动批准", auto.contains("approveByUser") || auto.contains("rejectByUser"))

        val root = ws()
        productsOf(root)
        EvoService.submit(
            root, EvoFixtures.proposal(id = "p-ui"), ChancellorVote.APPROVE, ChancellorVote.APPROVE,
            listOf("ce1"), now,
        )
        val pendingResult = EvoApprovalUi.pending(root)
        assertTrue("空/正常账应为 Success", pendingResult is EvoReadResult.Success)
        val cards = (pendingResult as EvoReadResult.Success).data
        assertEquals(1, cards.size)
        assertEquals("p-ui", cards.single().id)
        assertEquals(3, cards.single().lines.size)
        assertTrue(EvoApprovalCard.compliant(cards.single().lines))
        assertTrue(EvoApprovalUi.pendingLine(root.path).contains("待批 1"))
        assertTrue("空路径 ⇒ absent", EvoApprovalUi.pendingLine(null).contains("absent"))

        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val calls = AtomicInteger()
        val ioThread = arrayOf<String?>(null)
        val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "evo-test-io") }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val store = EvoApprovalStore(
                root,
                approveFn = { r, id, at ->
                    calls.incrementAndGet()
                    ioThread[0] = Thread.currentThread().name
                    started.countDown()
                    assertTrue("测试闸未放行", release.await(5, TimeUnit.SECONDS))
                    EvoService.approveByUser(r, id, at)
                },
                io = executor.asCoroutineDispatcher(),
            )
            assertTrue("首点应受理", store.approveClick("p-ui", scope))
            assertTrue("写盘应切到 IO 线程", started.await(5, TimeUnit.SECONDS))
            assertTrue("在途时卡片 busy ⇒ 按钮 disabled", "p-ui" in store.state.value.busy)
            assertFalse("同卡连点必须被吞", store.approveClick("p-ui", scope))
            assertFalse("在途再点驳回也被吞", store.rejectClick("p-ui", scope))
            release.countDown()
            runBlocking { withTimeout(5_000) { store.state.first { it.busy.isEmpty() } } }
            assertEquals("真实批写只发生一次", 1, calls.get())
            assertTrue(
                "写盘发生在注入的 IO 线程（实际=${ioThread[0]}）",
                ioThread[0].orEmpty().startsWith("evo-test-io"),
            )
            assertEquals("已批准：p-ui", store.state.value.note)
            assertTrue("批后 store 重读：待批卡清空", store.state.value.cards.isEmpty())
        } finally {
            scope.cancel()
            executor.shutdownNow()
        }
        assertFalse("已批后二次批准必须拒", EvoService.approveByUser(root, "p-ui", now + 3).approved)
        assertEquals(1, EvoLedger(root).effectiveRows().size)
        assertEquals(0.25, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
        assertTrue("人批后待批栏清空", (EvoApprovalUi.pending(root) as EvoReadResult.Success).data.isEmpty())
    }

    // ── R2/R3：真 786 生产者 → 自动提案 → 双审 → 人批 → 生效 ─────────────

    @Test
    fun `R2_R3_真786生产者到双审到人批生效_旧收据换档后不复发`() {
        val root = ws()
        productsOf(root)
        seedRealUnknown(root)
        produce786(root, nowMs = now)
        assertEquals(0.20, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)

        // 生产链：TriggerWiring → LoopWiring.onRunSettled → LoopService.settle → EvoAutoProposal.consider → EvoService.submit
        val outcome = LoopService.settle(root, now, 42L)
        assertTrue("真账 UNKNOWN 占比 5/5 越 20% 应上浮", outcome.escalation.isNotEmpty())
        val ledger = EvoLedger(root)
        val pending = ledger.proposals().filter { it.status == EvoProposalStatus.PENDING_HUMAN }
        assertEquals(1, pending.size)
        val id = pending.single().id
        assertTrue(id.startsWith("auto:unknown:"))
        val review = ledger.reviews().single { it.proposalId == id }
        assertEquals("自动提案须过左右相双审", ReviewOutcome.PASS_TO_HUMAN, review.outcome)
        assertEquals(ChancellorVote.APPROVE, review.left)
        assertEquals(ChancellorVote.APPROVE, review.right)
        assertEquals(
            "右相 checked 必须是真的已核 id（不是自报）",
            pending.single().counterexamples.map { it.id }.toSet(),
            review.checked.toSet(),
        )
        assertTrue("不自动批准：人批账仍空", ledger.approvals().isEmpty())
        assertEquals("人批前不生效", 0.20, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
        assertEquals(1, (EvoApprovalUi.pending(root) as EvoReadResult.Success).data.size)

        // 用户 12-17 定：WorldModel 门面可读 ＋ SimStep 可达
        val line = WorldModel.evoPendingApprovals(root.path)
        assertEquals(SimStep.evoPendingApprovalsLine(root.path), line)
        assertTrue(line, line.contains("待批 1") && line.contains("改什么：") && line.contains(id))
        assertTrue(WorldModel.evoPendingApprovals(null).contains("absent"))

        // 真人点「批准」
        assertTrue(EvoService.approveByUser(root, id, now + 1).approved)
        assertEquals(0.25, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
        assertTrue(EvoLedger(root).authorizedEffectives().any { it.proposalId == id && it.to == 0.25 })
        assertTrue(EvoApprovalTxn.audit(EvoLedger(root)).clean)
        assertTrue((EvoApprovalUi.pending(root) as EvoReadResult.Success).data.isEmpty())

        // 旧收据（fromValue=0.20）不能给 0.25 再升档：再收工不产生新提案（原漏掉的真缺口）
        LoopService.settle(root, now + 2, 42L)
        assertEquals(1, EvoLedger(root).proposals().size)
        assertEquals(1, EvoLedger(root).proposals().count { it.id == id })
        assertEquals(1, EvoLedger(root).effectiveRows().size)
        assertEquals(0.25, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)

        // 换一张对当前 0.25 生效值的新收据，才可继续下一档 0.25 → 0.30
        produce786(root, fromValue = 0.25, nowMs = now + 3)
        LoopService.settle(root, now + 4, 42L)
        val second = EvoLedger(root).proposals().single { it.status == EvoProposalStatus.PENDING_HUMAN }
        assertTrue(second.id != id)
        assertTrue(EvoService.approveByUser(root, second.id, now + 5).approved)
        assertEquals(0.30, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
        assertTrue(EvoApprovalTxn.audit(EvoLedger(root)).clean)
    }

    @Test
    fun `R3_人驳不写生效参数_effectiveValue不变`() {
        val root = ws()
        productsOf(root)
        seedRealUnknown(root)
        produce786(root)
        LoopService.settle(root, now, 7L)
        val id = EvoLedger(root).proposals().single { it.status == EvoProposalStatus.PENDING_HUMAN }.id
        assertTrue(EvoService.rejectByUser(root, id, now + 1))
        assertEquals(EvoProposalStatus.REJECTED, EvoLedger(root).proposals().last { it.id == id }.status)
        assertTrue("人驳不写生效参数", EvoLedger(root).effectiveRows().isEmpty())
        assertEquals(0.20, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
        assertFalse(EvoService.approveByUser(root, id, now + 2).approved)
    }

    @Test
    fun `R2_负例_无收据无触发假报告判分回退均不产待批`() {
        val noReport = ws()
        productsOf(noReport)
        seedRealUnknown(noReport)
        LoopService.settle(noReport, now, 1L)
        assertTrue("无 786 收据/报告零提案", EvoLedger(noReport).proposals().isEmpty())

        val handwritten = ws()
        productsOf(handwritten)
        seedRealUnknown(handwritten)
        val handwrittenDir = EvoLedger(handwritten).dir.also { it.mkdirs() }
        File(handwrittenDir, EvoAutoProposal.BASELINE_REPORT).writeText(oldReportJson())
        File(handwrittenDir, EvoAutoProposal.CANDIDATE_REPORT).writeText(oldReportJson(100))
        LoopService.settle(handwritten, now, 1L)
        assertTrue("手写假报告（无收据）不再被认", EvoLedger(handwritten).proposals().isEmpty())

        val noTrigger = ws()
        productsOf(noTrigger)
        produce786(noTrigger)
        LoopService.settle(noTrigger, now, 1L)
        assertTrue("无真实 UNKNOWN 越阈零提案", EvoLedger(noTrigger).proposals().isEmpty())

        val regression = ws()
        productsOf(regression)
        seedRealUnknown(regression)
        produce786(regression, degradeUnknown = true)
        LoopService.settle(regression, now, 1L)
        val last = EvoLedger(regression).proposals().lastOrNull()
        assertNotNull("786 判分回退必须被拦下并留提案", last)
        assertFalse("回退提案不得进人批", last!!.status == EvoProposalStatus.PENDING_HUMAN)
        assertEquals(0.20, EvoService.effectiveValue(regression, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)

        val tampered = ws()
        productsOf(tampered)
        seedRealUnknown(tampered)
        produce786(tampered)
        val receiptFile = File(EvoLedger(tampered).dir, EvoEvalContract.RECEIPT)
        receiptFile.writeText(JSONObject(receiptFile.readText()).put("fromValue", 0.25).toString(), Charsets.UTF_8)
        LoopService.settle(tampered, now, 1L)
        assertTrue("收据 fromValue 与当前生效值不符 ⇒ 不认", EvoLedger(tampered).proposals().isEmpty())
    }

    @Test
    fun `R2_真值SHA钉死_与items文件及生产者一致`() {
        val items = File(repoRoot(), "docs/evals/narrative/items.jsonl")
        assertEquals(EvoTruth786.PINNED_SHA256, sha256(items))
        assertEquals(64, EvoTruth786.PINNED_SHA256.length)
        val tool = File(repoRoot(), "tools/evo-eval-report.py").readText(Charsets.UTF_8)
        assertTrue("生产者与 Kotlin 必须钉同一把真值 SHA", tool.contains(EvoTruth786.PINNED_SHA256))
    }

    // ── R4：启动恢复触发（真后台线程）＋ 周期重读 ─────────────────────────

    @Test
    fun `R4_启动恢复_冷启后台线程真补写且幂等_收工恢复语义不变`() {
        val app = source("app/src/main/java/com/example/zhengdao/ZhengdaoApp.kt")
        assertTrue("冷启必须装启动恢复", app.contains("EvoStartupRecovery.install(this)"))
        val root = ws()
        productsOf(root)
        EvoService.submit(
            root, EvoFixtures.proposal(id = "p-boot"), ChancellorVote.APPROVE, ChancellorVote.APPROVE,
            listOf("ce1"), now,
        )
        // 模拟上次进程在「审批账已落 approved=true、生效参数没写完」时中断
        assertTrue(EvoLedger(root).appendApproval(EvoApprovalRecord("p-boot", true, now + 1)))
        assertTrue(EvoApprovalTxn.audit(EvoLedger(root)).count(EvoTxnDefect.UNSETTLED_APPROVAL) == 1)
        assertEquals(0.20, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)

        val worker = EvoStartupRecovery.start(root, now + 2)
        worker.join(5_000)
        assertFalse("后台恢复线程应在 5 秒内结束", worker.isAlive)
        assertEquals(0.25, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
        assertTrue(EvoApprovalTxn.audit(EvoLedger(root)).clean)
        assertTrue("再次恢复幂等", EvoApprovalTxn.recover(root, now + 3).recovered.isEmpty())

        // 收工恢复语义不变（行为）：同样的半途审批经 settle 也能补齐
        val root2 = ws()
        productsOf(root2)
        EvoService.submit(
            root2, EvoFixtures.proposal(id = "p-settle"), ChancellorVote.APPROVE, ChancellorVote.APPROVE,
            listOf("ce1"), now,
        )
        assertTrue(EvoLedger(root2).appendApproval(EvoApprovalRecord("p-settle", true, now + 1)))
        LoopService.settle(root2, now + 2, 9L)
        assertEquals(0.25, EvoService.effectiveValue(root2, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
    }

    @Test
    fun `R4_轮询重读_后台新提案无需tick也进store`() = runBlocking {
        val root = ws()
        productsOf(root)
        val store = EvoApprovalStore(root)
        val job = launch {
            store.poll(intervalMs = 1L, delayNext = {
                if (EvoLedger(root).proposals().isEmpty()) {
                    EvoService.submit(
                        root, EvoFixtures.proposal(id = "p-poll"), ChancellorVote.APPROVE, ChancellorVote.APPROVE,
                        listOf("ce1"), now,
                    )
                }
                delay(1)
            })
        }
        try {
            val seen = withTimeout(5_000) { store.state.first { it.cards.any { c -> c.id == "p-poll" } } }
            assertEquals(listOf("p-poll"), seen.cards.map { it.id })
        } finally {
            job.cancelAndJoin()
        }
    }

    // ── R6：硬规七 ────────────────────────────────────────────────────────

    @Test
    fun `R6_硬规七_新增顶层声明全internal`() {
        listOf(
            "app/src/main/java/com/example/zhengdao/baopu/loop/evo/EvoAutoProposal.kt",
            "app/src/main/java/com/example/zhengdao/baopu/loop/evo/EvoStartupRecovery.kt",
            "app/src/main/java/com/example/zhengdao/baopu/loop/evo/EvoApprovalUi.kt",
            "app/src/main/java/com/example/zhengdao/baopu/loop/evo/EvoApprovalStore.kt",
            "app/src/main/java/com/example/zhengdao/baopu/loop/evo/EvoEvalReceipt.kt",
            "app/src/main/java/com/example/zhengdao/baopu/loop/evo/EvoChancellors.kt",
            "app/src/main/java/com/example/zhengdao/ui/baopu/EvoApprovalPanel.kt",
        ).forEach { rel ->
            val bad = source(rel).lines().filter { line ->
                line.isNotEmpty() && !line.startsWith(" ") && !line.startsWith("\t") &&
                    Regex("^(?:public\\s+|protected\\s+)?(?:(?:sealed|abstract|open|data|enum|value|annotation|inline|suspend|const|external|operator|infix|tailrec|lateinit)\\s+)*(?:class|object|interface|fun|val|var|typealias)\\b")
                        .containsMatchIn(line) &&
                    !line.startsWith("internal ") && !line.startsWith("private ")
            }
            assertTrue("$rel 出现公开顶层声明（硬规七）：$bad", bad.isEmpty())
        }
    }
}
