// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百六十九批 · 776 自进化人工审批入口的端到端与接线测试：
// R1 审批 UI 生产入口；R2 自动提案生产链；R3 批准→生效→effectiveValue 变化 / 驳回不生效；
// R4 启动恢复；R6 硬规七（新增顶层声明全 internal、人工审批不可被自动代替）。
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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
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
        val candidates = listOf(
            File(rel),
            File("app/$rel"),
            File("..").resolve(rel),
        )
        return candidates.firstOrNull { it.isFile }?.readText(Charsets.UTF_8)
            ?: throw AssertionError("找不到源码 $rel（cwd=${File(".").absolutePath}）")
    }

    /** 786 grade.py 判分报告（schema/truth/分母全按 EvoFixtures 口径）。 */
    private fun reportJson(accuracyNumerator: Int = 100, hallNumerator: Int = 0): String =
        "{" +
            "\"schema\":\"narrative-eval-report/1\"," +
            "\"input\":{\"valid\":100}," +
            "\"truth\":{\"total\":100,\"sha256\":\"${EvoFixtures.SHA}\",\"counts\":{\"支持\":40,\"矛盾\":42,\"未知\":18}}," +
            "\"metrics\":{" +
            "\"overall_accuracy\":{\"numerator\":$accuracyNumerator,\"denominator\":100,\"rate\":${accuracyNumerator / 100.0}}," +
            "\"hallucination_rate\":{\"numerator\":$hallNumerator,\"denominator\":18,\"rate\":${hallNumerator / 18.0}}" +
            "}}"

    private fun install786(root: File, accuracyNumerator: Int = 100, hallNumerator: Int = 0) {
        val dir = EvoLedger(root).dir.also { it.mkdirs() }
        File(dir, EvoAutoProposal.BASELINE_REPORT).writeText(reportJson(), Charsets.UTF_8)
        File(dir, EvoAutoProposal.CANDIDATE_REPORT).writeText(reportJson(accuracyNumerator, hallNumerator), Charsets.UTF_8)
    }

    /** 真实 UNKNOWN 记录（走 LoopService.propose 落 world_fact 真账），至少 5 条使占比 > 20% 且余 2 条以上。 */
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

    // ── R1：审批 UI 有生产入口 ────────────────────────────────────────────

    @Test
    fun `R1_审批UI有生产入口_三行卡且人点才批驳`() {
        val center = source("app/src/main/java/com/example/zhengdao/ui/baopu/DecisionCenterScreen.kt")
        val panel = source("app/src/main/java/com/example/zhengdao/ui/baopu/EvoApprovalPanel.kt")
        assertTrue("决策中心提案页签必须挂人工审批栏", center.contains("EvoApprovalPanel(wsRoot, evoCards)"))
        assertTrue("审批栏必须真调人批批准", panel.contains("EvoService.approveByUser("))
        assertTrue("审批栏必须真调人批驳回", panel.contains("EvoService.rejectByUser("))
        assertTrue("审批栏不自己判参数", !panel.contains("appendEffective"))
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
        val cards = EvoApprovalUi.pending(root)
        assertEquals(1, cards.size)
        assertEquals("p-ui", cards.single().id)
        assertEquals(3, cards.single().lines.size)
        assertTrue(EvoApprovalCard.compliant(cards.single().lines))
        assertTrue(EvoApprovalUi.pendingLine(root.path).contains("待批 1"))
        assertTrue("空路径 ⇒ absent", EvoApprovalUi.pendingLine(null).contains("absent"))
        assertTrue(EvoService.approveByUser(root, "p-ui", now + 1).approved)
        assertTrue("人批后待批栏清空", EvoApprovalUi.pending(root).isEmpty())
    }

    // ── R2/R3：真实触发 → 自动提案 → 双审 → 人批 → 生效（effectiveValue 变化）──

    @Test
    fun `R2_R3_自动提案到双审到人批生效_endToEnd`() {
        val root = ws()
        productsOf(root)
        seedRealUnknown(root)
        install786(root)
        assertEquals(0.20, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)

        // 生产链：TriggerWiring → LoopWiring.onRunSettled → LoopService.settle → EvoAutoProposal.consider → EvoService.submit
        val outcome = LoopService.settle(root, now, 42L)
        assertTrue("真账 UNKNOWN 占比 5/5 越 20% 应上浮", outcome.escalation.isNotEmpty())
        val ledger = EvoLedger(root)
        val pending = ledger.proposals().filter { it.status == EvoProposalStatus.PENDING_HUMAN }
        assertEquals(1, pending.size)
        val id = pending.single().id
        assertTrue(id.startsWith("auto:unknown:"))
        assertEquals(
            "自动提案须过左右相双审",
            ReviewOutcome.PASS_TO_HUMAN,
            ledger.reviews().single { it.proposalId == id }.outcome,
        )
        assertTrue("不自动批准：人批账仍空", ledger.approvals().isEmpty())
        assertEquals("人批前不生效", 0.20, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
        assertEquals(1, EvoApprovalUi.pending(root).size)

        // 用户 12-17 定：WorldModel 门面可读 ＋ SimStep 可达
        val line = WorldModel.evoPendingApprovals(root.path)
        assertEquals(SimStep.evoPendingApprovalsLine(root.path), line)
        assertTrue(line, line.contains("待批 1") && line.contains("改什么：") && line.contains(id))
        assertTrue(WorldModel.evoPendingApprovals(null).contains("absent"))

        // 真人点「批准」
        val approve = EvoService.approveByUser(root, id, now + 1)
        assertTrue(approve.approved)
        assertEquals(0.25, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
        assertTrue(EvoLedger(root).authorizedEffectives().any { it.proposalId == id && it.to == 0.25 })
        assertTrue(EvoApprovalTxn.audit(EvoLedger(root)).clean)
        assertTrue(EvoApprovalUi.pending(root).isEmpty())

        // 再收工一次：1463 同 ID 拒收，不重复提案、不重复生效
        LoopService.settle(root, now + 2, 42L)
        assertEquals(1, EvoLedger(root).proposals().count { it.id == id })
        assertEquals(1, EvoLedger(root).effectiveRows().size)
        assertEquals(0.25, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
    }

    @Test
    fun `R3_人驳不写生效参数_effectiveValue不变`() {
        val root = ws()
        productsOf(root)
        seedRealUnknown(root)
        install786(root)
        LoopService.settle(root, now, 7L)
        val id = EvoLedger(root).proposals().single { it.status == EvoProposalStatus.PENDING_HUMAN }.id
        assertTrue(EvoService.rejectByUser(root, id, now + 1))
        assertEquals(EvoProposalStatus.REJECTED, EvoLedger(root).proposals().last { it.id == id }.status)
        assertTrue("人驳不写生效参数", EvoLedger(root).effectiveRows().isEmpty())
        assertEquals(0.20, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
        assertFalse(EvoService.approveByUser(root, id, now + 2).approved)
    }

    @Test
    fun `R2_负例_缺786报告或真触发或反例不产待批提案`() {
        val noReport = ws()
        productsOf(noReport)
        seedRealUnknown(noReport)
        LoopService.settle(noReport, now, 1L)
        assertTrue("无 786 报告零提案", EvoLedger(noReport).proposals().isEmpty())

        val noTrigger = ws()
        productsOf(noTrigger)
        install786(noTrigger)
        LoopService.settle(noTrigger, now, 1L)
        assertTrue("无真实 UNKNOWN 越阈零提案", EvoLedger(noTrigger).proposals().isEmpty())

        val regression = ws()
        productsOf(regression)
        seedRealUnknown(regression)
        install786(regression, accuracyNumerator = 90)
        LoopService.settle(regression, now, 1L)
        val last = EvoLedger(regression).proposals().lastOrNull()
        assertNotNull("786 判分回退必须被左相拦下", last)
        assertFalse("回退提案不得进人批", last!!.status == EvoProposalStatus.PENDING_HUMAN)
        assertTrue(EvoService.effectiveValue(regression, EvoParamKey.UNKNOWN_RATIO_LIMIT) == 0.20)
    }

    // ── R4：启动恢复触发 ──────────────────────────────────────────────────

    @Test
    fun `R4_启动恢复触发_补写未落完审批且幂等`() {
        val app = source("app/src/main/java/com/example/zhengdao/ZhengdaoApp.kt")
        val loop = source("app/src/main/java/com/example/zhengdao/baopu/loop/LoopService.kt")
        assertTrue("冷启必须装启动恢复", app.contains("EvoStartupRecovery.install(this)"))
        assertTrue("收工恢复语义不动", loop.contains("EvoApprovalTxn.recover(wsRoot, nowMs)"))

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

        val report = EvoStartupRecovery.recoverAt(root, now + 2)
        assertNotNull(report)
        assertEquals(listOf("p-boot"), report!!.recovered)
        assertTrue(report.audit.clean)
        assertEquals(0.25, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
        assertTrue("再次恢复幂等", EvoStartupRecovery.recoverAt(root, now + 3)!!.recovered.isEmpty())
    }

    // ── R6：硬规七 ────────────────────────────────────────────────────────

    @Test
    fun `R6_硬规七_新增顶层声明全internal`() {
        listOf(
            "app/src/main/java/com/example/zhengdao/baopu/loop/evo/EvoAutoProposal.kt",
            "app/src/main/java/com/example/zhengdao/baopu/loop/evo/EvoStartupRecovery.kt",
            "app/src/main/java/com/example/zhengdao/baopu/loop/evo/EvoApprovalUi.kt",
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
