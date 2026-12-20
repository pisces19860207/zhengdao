// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段C · 全链路测试：
// 左右相任一否决即停并上浮；都批但反例没查全不放行；人批一屏三行（禁整段结论）；
// 人批后才写生效参数；连续 5 次全批必须给「你在放水」提示；五门槛扩到段C 可评。
package com.example.zhengdao.baopu.loop.evo

import com.example.zhengdao.baopu.MemoryLayout
import com.example.zhengdao.baopu.agent.OpinionConflicts
import com.example.zhengdao.baopu.agent.OpinionWiring
import com.example.zhengdao.baopu.loop.EscalationThreshold
import com.example.zhengdao.baopu.loop.LoopEscalation
import com.example.zhengdao.baopu.loop.LoopEventKind
import com.example.zhengdao.baopu.loop.LoopLedger
import com.example.zhengdao.baopu.loop.LoopTally
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class EvoFlowTest {

    private val dirs = mutableListOf<File>()

    private fun ws(): File = Files.createTempDirectory("evo-flow-").toFile().also { dirs += it }

    @After
    fun cleanup() {
        dirs.forEach { runCatching { it.deleteRecursively() } }
    }

    private fun installProducts(root: File): File {
        val products = MemoryLayout.productsDir(root).also { it.mkdirs() }
        OpinionWiring.installConflictProducts { products }
        return products
    }

    private fun submitOk(root: File, id: String, nowMs: Long): EvoSubmitResult =
        EvoService.submit(
            root, EvoFixtures.proposal(id = id), ChancellorVote.APPROVE, ChancellorVote.APPROVE, listOf("ce1"), nowMs,
        )

    @Test
    fun `左右相任一否决即停不进人批且上浮决策中心`() {
        val root = ws()
        val products = installProducts(root)
        val p = EvoFixtures.proposal(id = "p-veto")
        val r = EvoService.submit(root, p, ChancellorVote.APPROVE, ChancellorVote.VETO, listOf("ce1"), 1_000L)
        assertEquals(EvoProposalStatus.VETOED, r.status)
        assertEquals(ReviewOutcome.STOPPED_VETO, r.review)
        assertTrue(r.escalations.contains(EscalationThreshold.DUAL_VETO))
        assertEquals(1, r.surfaced)
        val ledger = EvoLedger(root)
        assertEquals(EvoProposalStatus.VETOED, ledger.proposals().last { it.id == "p-veto" }.status)
        assertTrue("不进人批", ledger.proposals().none { it.status == EvoProposalStatus.PENDING_HUMAN })
        assertTrue(ledger.approvals().isEmpty())
        assertEquals(0.20, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
        assertFalse(EvoService.approveByUser(root, "p-veto", 1_100L).approved)
        assertTrue(LoopLedger(root).events().any { it.kind == LoopEventKind.ESCALATION && it.fields["thresholds"] == "DUAL_VETO" })
        assertTrue(OpinionConflicts.readAll(products).any { it.eventKey == "evo:veto:p-veto" })
        // 反向：左否右批也停
        val r2 = EvoService.submit(root, p.copy(id = "p-veto-2"), ChancellorVote.VETO, ChancellorVote.APPROVE, listOf("ce1"), 2_000L)
        assertEquals(EvoProposalStatus.VETOED, r2.status)
        assertEquals(ReviewOutcome.STOPPED_VETO, r2.review)
    }

    @Test
    fun `双审都批但反例没查全也不放行`() {
        val root = ws()
        installProducts(root)
        val r = EvoService.submit(root, EvoFixtures.proposal(id = "p-ce"), ChancellorVote.APPROVE, ChancellorVote.APPROVE, emptyList(), 1_000L)
        assertEquals(EvoProposalStatus.BLOCKED, r.status)
        assertEquals(ReviewOutcome.INVALID_COUNTEREXAMPLE, r.review)
        assertTrue(r.violations.contains(EvoViolation.NO_COUNTEREXAMPLE))
        val r2 = EvoService.submit(root, EvoFixtures.proposal(id = "p-ce2"), ChancellorVote.APPROVE, ChancellorVote.APPROVE, listOf("other"), 2_000L)
        assertEquals(EvoProposalStatus.BLOCKED, r2.status)
        assertTrue(EvoLedger(root).proposals().none { it.status == EvoProposalStatus.PENDING_HUMAN })
    }

    @Test
    fun `人批一屏只许三行且禁整段结论`() {
        val p = EvoFixtures.proposal()
        val lines = EvoApprovalCard.lines(p)
        assertEquals(3, lines.size)
        assertEquals(3, EvoApprovalCard.render(p).lines().size)
        assertTrue(lines[0].startsWith("改什么：") && lines[0].contains("UNKNOWN 占比阈值") && lines[0].contains("0.25"))
        assertTrue(lines[1].startsWith("影响谁："))
        assertEquals("反例几条：1 条", lines[2])
        assertTrue(EvoApprovalCard.violations(lines).isEmpty())
        assertTrue(EvoApprovalCard.compliant(lines))
        val four = lines + "建议批准：这条改动整体稳妥，建议直接批准执行"
        assertTrue(EvoApprovalCard.violations(four).contains(CardViolation.WRONG_LINE_COUNT))
        assertTrue(EvoApprovalCard.violations(four).contains(CardViolation.FORBIDDEN_CONCLUSION))
        assertFalse(EvoApprovalCard.compliant(four))
        val conclusion = listOf(lines[0], lines[1], lines[2] + "；综上建议采纳")
        assertTrue(EvoApprovalCard.violations(conclusion).contains(CardViolation.FORBIDDEN_CONCLUSION))
        val badPrefix = listOf("改什么：x", "影响谁：y", "备注：多出来的结论")
        assertTrue(EvoApprovalCard.violations(badPrefix).contains(CardViolation.MISSING_PREFIX))
        assertFalse(EvoApprovalCard.compliant(badPrefix))
    }

    @Test
    fun `只有人批才写生效参数且连续5次全批触发你在放水`() {
        val root = ws()
        val products = installProducts(root)
        val ledger = EvoLedger(root)
        for (i in 1..5) {
            val r = submitOk(root, "p$i", 1_000L * i)
            assertEquals(EvoProposalStatus.PENDING_HUMAN, r.status)
            assertEquals(i, ledger.proposals().count { it.status == EvoProposalStatus.PENDING_HUMAN })
        }
        assertEquals("未人批不生效", 0.20, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
        for (i in 1..4) {
            val a = EvoService.approveByUser(root, "p$i", 10_000L + i)
            assertTrue(a.approved)
            assertNull("第 $i 次全批还不至于提醒", a.reminder)
            assertEquals(0.25, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
        }
        val last = EvoService.approveByUser(root, "p5", 10_005L)
        assertTrue(last.approved)
        assertNotNull(last.reminder)
        assertTrue(last.reminder!!.contains("你在放水"))
        assertEquals(1, last.surfaced)
        assertEquals(5, EvoService.consecutiveApprovals(root))
        assertTrue(OpinionConflicts.readAll(products).any { it.eventKey == "evo:leniency:p5" })
        val esc = LoopLedger(root).events().last { it.kind == LoopEventKind.ESCALATION }
        assertEquals("FIVE_APPROVALS", esc.fields["thresholds"])
        val snapshot = EvoGovernance.summary(root)
        assertTrue(snapshot, snapshot.contains("待批 0"))
        assertTrue(snapshot, snapshot.contains("需提醒"))
        assertTrue(File(ledger.dir, EvoFiles.PROPOSALS).isFile)
        assertTrue(File(ledger.dir, EvoFiles.REVIEWS).isFile)
        assertTrue(File(ledger.dir, EvoFiles.APPROVALS).isFile)
        assertTrue(File(ledger.dir, EvoFiles.EFFECTIVE).isFile)
        // 再提交一条并人驳：不写生效参数，连续全批清零
        assertEquals(EvoProposalStatus.PENDING_HUMAN, submitOk(root, "p6", 20_000L).status)
        val beforeEff = ledger.effectiveRows().size
        assertTrue(EvoService.rejectByUser(root, "p6", 20_100L))
        assertFalse(EvoService.approveByUser(root, "p6", 20_200L).approved)
        assertEquals("人驳不写生效参数", beforeEff, ledger.effectiveRows().size)
        assertEquals(0, EvoService.consecutiveApprovals(root))
        assertTrue(EvoLedger(root).approvals().last().approved.not())
    }

    @Test
    fun `放水提醒边界与五条门槛段C可评`() {
        assertNull(LeniencyReminder.of(listOf(true, true, true, true)))
        assertTrue(LeniencyReminder.of(listOf(true, true, true, true, true))!!.contains("你在放水"))
        assertNull("中间一次人驳即清零", LeniencyReminder.of(listOf(true, true, false, true, true, true)))
        assertTrue(LeniencyReminder.of(listOf(true, true, true, true, true, true))!!.contains("连续 5 次全批"))
        assertNull("阈值参数调到 6：5 次还不够", LeniencyReminder.of(listOf(true, true, true, true, true), limit = 6))
        assertEquals(
            listOf(EscalationThreshold.DUAL_VETO),
            LoopEscalation.evaluate(LoopTally(0, 0, 0, dualVeto = true)),
        )
        assertEquals(
            listOf(EscalationThreshold.BUDGET_EXCEEDED),
            LoopEscalation.evaluate(LoopTally(0, 0, 0, budgetExceeded = true)),
        )
        assertTrue(LoopEscalation.evaluate(LoopTally(0, 0, 0, consecutiveFullApprovals = 4)).isEmpty())
        assertEquals(
            listOf(EscalationThreshold.FIVE_APPROVALS),
            LoopEscalation.evaluate(LoopTally(0, 0, 0, consecutiveFullApprovals = 5)),
        )
        assertEquals(
            listOf(EscalationThreshold.DUAL_VETO, EscalationThreshold.BUDGET_EXCEEDED, EscalationThreshold.FIVE_APPROVALS),
            LoopEscalation.evaluate(LoopTally(0, 0, 0, dualVeto = true, budgetExceeded = true, consecutiveFullApprovals = 5)),
        )
        assertTrue("阈值可传生效参数：0.25 时 25% 不触发", LoopEscalation.evaluate(LoopTally(0, 4, 1), unknownLimit = 0.25).isEmpty())
        assertEquals(
            listOf(EscalationThreshold.UNKNOWN_OVER_RATIO),
            LoopEscalation.evaluate(LoopTally(0, 4, 1), unknownLimit = 0.20),
        )
    }
}