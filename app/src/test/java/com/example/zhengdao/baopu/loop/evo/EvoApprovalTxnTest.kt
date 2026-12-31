// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十六批 · 776 审批写入可恢复事务测试：
// F1 审批写失败不报批准；F2 生效写失败不报批准；F3 半途崩后重启识别未完成并幂等恢复；
// F4 同一提案二次批准被拒且只生效一次；F5 正常批准成功并持久；F6/F7 submit/reject 写失败不报成功；
// R1 源码门禁（每笔 append 返回值都检查）；R2 生效参数只认已落盘批准记录；接入（WorldModel/SimStep）；硬规七。
package com.example.zhengdao.baopu.loop.evo

import com.example.zhengdao.baopu.state.simulate.SimStep
import com.example.zhengdao.baopu.worldmodel.WorldModel
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class EvoApprovalTxnTest {

    private val dirs = mutableListOf<File>()

    private fun ws(): File = Files.createTempDirectory("evo-txn-").toFile().also { dirs += it }

    @After
    fun cleanup() {
        dirs.forEach { runCatching { it.deleteRecursively() } }
    }

    private fun src(rel: String): String {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            val f = File(dir, rel)
            if (f.isFile) return f.readText()
            dir = dir.parentFile
        }
        error("找不到源码：$rel")
    }

    private fun flat(text: String): String = text.replace(Regex("\\s+"), " ")

    private fun submitOk(root: File, id: String, nowMs: Long): EvoSubmitResult =
        EvoService.submit(root, EvoFixtures.proposal(id = id), ChancellorVote.APPROVE, ChancellorVote.APPROVE, listOf("ce1"), nowMs)

    private fun ledgerSrc(): String {
        val text = src("app/src/main/java/com/example/zhengdao/baopu/loop/evo/EvoLedger.kt")
        return text.lines().filterNot { it.trim().startsWith("//") }.joinToString("\n")
    }

    @Test
    fun `F1_appendApproval失败_不报批准且不写状态与生效`() {
        val root = ws()
        assertEquals(EvoProposalStatus.PENDING_HUMAN, submitOk(root, "p1", 1_000L).status)
        val failing = EvoLedger(root, writeGate = { name -> name != EvoFiles.APPROVALS })
        val r = EvoService.approveByUser(root, "p1", 1_500L, ledger = failing)
        assertFalse("审批记录没落盘不得报批准", r.approved)
        assertEquals(EvoApproveFail.APPROVAL_NOT_PERSISTED, r.fail)
        val after = EvoLedger(root)
        assertTrue("审批账不得有行", after.approvals().isEmpty())
        assertTrue("生效账不得有行", after.effectiveRows().isEmpty())
        assertEquals(EvoProposalStatus.PENDING_HUMAN, after.proposals().last { it.id == "p1" }.status)
        assertEquals(0.20, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
        assertTrue("什么都没落，不是未完成事务", EvoApprovalTxn.audit(after).clean)
    }

    @Test
    fun `F2_appendEffective失败_不报批准且生效不算数`() {
        val root = ws()
        submitOk(root, "p2", 1_000L)
        val failing = EvoLedger(root, writeGate = { name -> name != EvoFiles.EFFECTIVE })
        val r = EvoService.approveByUser(root, "p2", 1_500L, ledger = failing)
        assertFalse("生效参数没落盘不得报批准", r.approved)
        assertEquals(EvoApproveFail.EFFECTIVE_NOT_PERSISTED, r.fail)
        val after = EvoLedger(root)
        assertTrue(after.effectiveRows().isEmpty())
        assertEquals("没生效行不许改生效值", 0.20, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
        val audit = EvoApprovalTxn.audit(after)
        assertEquals(1, audit.count(EvoTxnDefect.UNSETTLED_APPROVAL))
        assertEquals(listOf("p2"), audit.unfinished().map { it.proposalId })
        assertTrue(WorldModel.approvalTxn(root.path).contains("未完成 1"))
    }

    @Test
    fun `F3_半途崩重启能识别未完成并恢复且幂等`() {
        val root = ws()
        submitOk(root, "p3", 1_000L)
        // 模拟写完审批记录就崩：提案状态与生效参数都没来得及写
        assertTrue(EvoLedger(root).appendApproval(EvoApprovalRecord("p3", true, 1_500L)))
        // 重启：全新 EvoLedger 从盘上盘点（无内存残留）
        val audit = EvoApprovalTxn.audit(EvoLedger(root))
        assertEquals(1, audit.count(EvoTxnDefect.UNSETTLED_APPROVAL))
        assertEquals("缺已批状态", audit.unfinished().single().detail)
        assertTrue("未完成时不得生效", EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT) == 0.20)
        assertTrue(WorldModel.approvalTxn(root.path).contains("未完成 1"))
        val report = EvoApprovalTxn.recover(root, 2_000L)
        assertEquals(listOf("p3"), report.recovered)
        assertTrue(report.failed.isEmpty() && report.unrecoverable.isEmpty())
        assertTrue(report.audit.clean)
        assertEquals(EvoProposalStatus.APPROVED, EvoLedger(root).proposals().last { it.id == "p3" }.status)
        assertEquals(1, EvoLedger(root).effectiveRowsFor("p3").size)
        assertEquals(0.25, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
        assertTrue(WorldModel.approvalTxn(root.path).contains("未完成 0"))
        // 幂等：再恢复不重复补写
        val again = EvoApprovalTxn.recover(root, 3_000L)
        assertTrue(again.recovered.isEmpty())
        assertEquals(1, EvoLedger(root).effectiveRowsFor("p3").size)
        assertEquals(2, File(EvoLedger(root).dir, EvoFiles.PROPOSALS).readLines().size)

        // 另一半：崩在已写已批状态之后、生效参数之前
        val root2 = ws()
        submitOk(root2, "p3b", 1_000L)
        val l2 = EvoLedger(root2)
        val stored = l2.proposals().last { it.id == "p3b" }
        assertTrue(l2.appendApproval(EvoApprovalRecord("p3b", true, 1_600L)))
        assertTrue(l2.appendProposal(stored.copy(status = EvoProposalStatus.APPROVED, atMs = 1_600L)))
        val audit2 = EvoApprovalTxn.audit(EvoLedger(root2))
        assertEquals("缺生效参数", audit2.unfinished().single().detail)
        val report2 = EvoApprovalTxn.recover(root2, 2_000L)
        assertEquals(listOf("p3b"), report2.recovered)
        assertEquals(1, EvoLedger(root2).effectiveRowsFor("p3b").size)
        assertEquals(2, File(EvoLedger(root2).dir, EvoFiles.PROPOSALS).readLines().size)
        assertEquals(0.25, EvoService.effectiveValue(root2, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
    }

    @Test
    fun `F4_同一提案二次批准被拒且只生效一次`() {
        val root = ws()
        submitOk(root, "p4", 1_000L)
        assertTrue(EvoService.approveByUser(root, "p4", 1_500L).approved)
        val effBefore = EvoLedger(root).effectiveRows().size
        val approvalsBefore = EvoLedger(root).approvals().size
        val second = EvoService.approveByUser(root, "p4", 1_600L)
        assertFalse("二次批准必须拒", second.approved)
        assertEquals(EvoApproveFail.DUPLICATE, second.fail)
        assertEquals(1, effBefore)
        assertEquals(effBefore, EvoLedger(root).effectiveRows().size)
        assertEquals(approvalsBefore, EvoLedger(root).approvals().size)
        assertEquals(1, EvoLedger(root).authorizedEffectives().count { it.proposalId == "p4" })

        // 状态行停在待批（如状态写丢失）但批准与生效已在盘：再点批准同样被拒，不写第二条生效
        val root2 = ws()
        submitOk(root2, "p4b", 1_000L)
        val l2 = EvoLedger(root2)
        assertTrue(l2.appendApproval(EvoApprovalRecord("p4b", true, 1_100L)))
        assertTrue(l2.appendEffective(EffectiveParam(EvoParamKey.UNKNOWN_RATIO_LIMIT, 0.20, 0.25, "p4b", 1_100L)))
        val dup = EvoService.approveByUser(root2, "p4b", 1_200L)
        assertFalse(dup.approved)
        assertEquals(EvoApproveFail.DUPLICATE, dup.fail)
        assertEquals(1, EvoLedger(root2).effectiveRowsFor("p4b").size)
        assertEquals("状态未补前不算生效", 0.20, EvoService.effectiveValue(root2, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
        val rep = EvoApprovalTxn.recover(root2, 2_000L)
        assertEquals(listOf("p4b"), rep.recovered)
        assertEquals("恢复只补状态不重写生效", 1, EvoLedger(root2).effectiveRowsFor("p4b").size)
        assertEquals(0.25, EvoService.effectiveValue(root2, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
        assertTrue(rep.audit.clean)
    }

    @Test
    fun `F5_正常批准成功并持久`() {
        val root = ws()
        val s = submitOk(root, "p5", 1_000L)
        assertEquals(EvoProposalStatus.PENDING_HUMAN, s.status)
        assertNull(s.fail)
        val r = EvoService.approveByUser(root, "p5", 2_000L)
        assertTrue(r.approved)
        assertNull(r.fail)
        assertNull("单次全批未到放水次数", r.reminder)
        val after = EvoLedger(root)
        assertEquals(EvoProposalStatus.APPROVED, after.proposals().last { it.id == "p5" }.status)
        assertTrue(after.approvals().last { it.proposalId == "p5" }.approved)
        val eff = after.effectiveRows().single { it.proposalId == "p5" }
        assertEquals(EvoParamKey.UNKNOWN_RATIO_LIMIT, eff.param)
        assertEquals(0.20, eff.from, 1e-9)
        assertEquals(0.25, eff.to, 1e-9)
        assertEquals(0.25, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
        assertTrue(EvoApprovalTxn.audit(after).clean)
        assertTrue(WorldModel.approvalTxn(root.path).startsWith("[审批事务] 未完成 0"))
    }

    @Test
    fun `F6_submit写失败不报待批且不落提案`() {
        val root = ws()
        val badReview = EvoLedger(root, writeGate = { it != EvoFiles.REVIEWS })
        val r = EvoService.submit(
            root, EvoFixtures.proposal(id = "p-review"), ChancellorVote.APPROVE, ChancellorVote.APPROVE,
            listOf("ce1"), 1_000L, ledger = badReview,
        )
        assertEquals(EvoProposalStatus.UNSAVED, r.status)
        assertEquals(EvoSubmitFail.REVIEW_NOT_PERSISTED, r.fail)
        assertFalse("写失败不得报待批", r.status == EvoProposalStatus.PENDING_HUMAN)
        assertTrue(EvoLedger(root).reviews().isEmpty())
        assertTrue(EvoLedger(root).proposals().isEmpty())

        val root2 = ws()
        val badProposal = EvoLedger(root2, writeGate = { it != EvoFiles.PROPOSALS })
        val r2 = EvoService.submit(
            root2, EvoFixtures.proposal(id = "p-prop"), ChancellorVote.APPROVE, ChancellorVote.APPROVE,
            listOf("ce1"), 1_000L, ledger = badProposal,
        )
        assertEquals(EvoProposalStatus.UNSAVED, r2.status)
        assertEquals(EvoSubmitFail.PROPOSAL_NOT_PERSISTED, r2.fail)
        assertTrue(EvoLedger(root2).proposals().isEmpty())
        assertTrue(EvoLedger(root2).reviews().isNotEmpty())
    }

    @Test
    fun `F7_人驳写失败不报成功且重启识别未完成并恢复`() {
        val root = ws()
        submitOk(root, "p7", 1_000L)
        val badProposal = EvoLedger(root, writeGate = { it != EvoFiles.PROPOSALS })
        assertFalse("人驳状态没落盘不得报成功", EvoService.rejectByUser(root, "p7", 1_500L, ledger = badProposal))
        val after = EvoLedger(root)
        assertEquals(EvoProposalStatus.PENDING_HUMAN, after.proposals().last { it.id == "p7" }.status)
        assertEquals(1, EvoApprovalTxn.audit(after).count(EvoTxnDefect.UNSETTLED_REJECT))
        val report = EvoApprovalTxn.recover(root, 2_000L)
        assertEquals(listOf("p7"), report.recovered)
        assertEquals(EvoProposalStatus.REJECTED, EvoLedger(root).proposals().last { it.id == "p7" }.status)
        assertTrue("人驳仍不写生效参数", EvoLedger(root).effectiveRows().isEmpty())
        assertTrue(EvoApprovalTxn.audit(EvoLedger(root)).clean)
    }

    @Test
    fun `R1_每笔append返回值都检查且写盘闸可负例`() {
        val service = src("app/src/main/java/com/example/zhengdao/baopu/loop/evo/EvoService.kt")
        val code = service.lines().filterNot { it.trim().startsWith("//") }.joinToString("\n")
        val flatCode = flat(code)
        listOf(
            "if (!ledger.appendReview(EvoReviewRecord(proposal.id, left, right, checkedCounterexampleIds, outcome, nowMs)))",
            "if (!ledger.appendApproval(EvoApprovalRecord(proposalId, true, nowMs)))",
            "if (!ledger.appendProposal(stored.copy(status = EvoProposalStatus.APPROVED, atMs = nowMs)))",
            "if (!ledger.appendEffective(EffectiveParam(change.param, change.fromValue(), change.toValue(), proposalId, nowMs)))",
            "if (!ledger.appendApproval(EvoApprovalRecord(proposalId, false, nowMs))) return false",
            "if (!ledger.appendProposal(stored.copy(status = EvoProposalStatus.REJECTED, atMs = nowMs))) return false",
            "if (!save(ledger, proposal, EvoProposalStatus.BLOCKED, false, nowMs))",
            "if (!save(ledger, proposal, EvoProposalStatus.BLOCKED, true, nowMs))",
            "if (!save(ledger, proposal, EvoProposalStatus.PENDING_HUMAN, true, nowMs))",
            "if (!save(ledger, proposal, EvoProposalStatus.VETOED, true, nowMs))",
            "if (!ledger.hasApprovedRecord(proposalId))",
        ).forEach { snippet ->
            assertTrue("缺返回值检查：$snippet", flatCode.contains(flat(snippet)))
        }
        val appendCalls = Regex("ledger\\.append(?:Approval|Proposal|Effective|Review)\\(").findAll(code).toList()
        assertTrue("应至少 7 处 append 调用", appendCalls.size >= 7)
        appendCalls.forEach { m ->
            val start = code.lastIndexOf('\n', m.range.first).let { if (it < 0) 0 else it + 1 }
            val end = code.indexOf('\n', m.range.first).let { if (it < 0) code.length else it }
            val line = code.substring(start, end).trim()
            assertTrue(
                "append 返回值必须检查：$line",
                line.startsWith("if (!ledger.append") || line.startsWith("): Boolean = ledger.appendProposal("),
            )
        }
        val ledger = flat(ledgerSrc())
        listOf(
            "fun appendProposal(p: StoredEvoProposal): Boolean = appendLine(",
            "fun appendReview(r: EvoReviewRecord): Boolean = appendLine(",
            "fun appendApproval(r: EvoApprovalRecord): Boolean = appendLine(",
            "fun appendEffective(e: EffectiveParam): Boolean = appendLine(",
            "if (writeGate?.invoke(name) == false)",
        ).forEach { snippet -> assertTrue("EvoLedger 缺：$snippet", ledger.contains(flat(snippet))) }
        // 写盘闸负例：gate 拒写时 append 必须报 false（不是静默成功）
        val root = ws()
        val denied = EvoLedger(root, writeGate = { false })
        val sample = StoredEvoProposal("x", emptyList(), emptyList(), EvoProposalStatus.BLOCKED, 1L, false, GraderAuthority.NARRATIVE_786.wire)
        assertFalse(denied.appendProposal(sample))
        assertFalse(denied.appendReview(EvoReviewRecord("x", ChancellorVote.APPROVE, ChancellorVote.APPROVE, emptyList(), ReviewOutcome.PASS_TO_HUMAN, 1L)))
        assertFalse(denied.appendApproval(EvoApprovalRecord("x", true, 1L)))
        assertFalse(denied.appendEffective(EffectiveParam(EvoParamKey.UNKNOWN_RATIO_LIMIT, 0.20, 0.25, "x", 1L)))
        assertTrue(EvoLedger(root).proposals().isEmpty())
        assertTrue(EvoLedger(root).approvals().isEmpty())
        assertTrue(EvoLedger(root).effectiveRows().isEmpty())
    }

    @Test
    fun `R2_生效参数必须对应已落盘批准记录_无批准或重复都不算数`() {
        val root = ws()
        val l = EvoLedger(root)
        assertTrue(l.appendEffective(EffectiveParam(EvoParamKey.UNKNOWN_RATIO_LIMIT, 0.20, 0.25, "p-orphan", 1_000L)))
        assertEquals("无批准记录的生效行不算数", 0.20, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
        assertTrue(l.authorizedEffectives().isEmpty())
        val audit = EvoApprovalTxn.audit(EvoLedger(root))
        assertEquals(1, audit.count(EvoTxnDefect.EFFECTIVE_WITHOUT_APPROVAL))
        assertTrue(WorldModel.approvalTxn(root.path).contains("无批准生效 1"))

        // 有批准记录但生效行与提案改动对不上：不算数
        val root2 = ws()
        submitOk(root2, "p-mis", 1_000L)
        val l2 = EvoLedger(root2)
        val stored = l2.proposals().last { it.id == "p-mis" }
        assertTrue(l2.appendApproval(EvoApprovalRecord("p-mis", true, 1_100L)))
        assertTrue(l2.appendProposal(stored.copy(status = EvoProposalStatus.APPROVED, atMs = 1_100L)))
        assertTrue(l2.appendEffective(EffectiveParam(EvoParamKey.UNKNOWN_RATIO_LIMIT, 0.10, 0.25, "p-mis", 1_100L)))
        assertEquals(0.20, EvoService.effectiveValue(root2, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
        assertEquals(1, EvoApprovalTxn.audit(EvoLedger(root2)).count(EvoTxnDefect.EFFECTIVE_MISMATCH))
        assertTrue(WorldModel.approvalTxn(root2.path).contains("改动不符 1"))

        // 同一提案两行生效：重复行全不算数
        val root3 = ws()
        submitOk(root3, "p-dup", 1_000L)
        assertTrue(EvoService.approveByUser(root3, "p-dup", 1_500L).approved)
        val l3 = EvoLedger(root3)
        assertTrue(l3.appendEffective(EffectiveParam(EvoParamKey.UNKNOWN_RATIO_LIMIT, 0.20, 0.25, "p-dup", 1_600L)))
        assertEquals(2, l3.effectiveRowsFor("p-dup").size)
        assertEquals(1, EvoApprovalTxn.audit(EvoLedger(root3)).count(EvoTxnDefect.DUPLICATE_EFFECTIVE))
        assertTrue(WorldModel.approvalTxn(root3.path).contains("重复生效 1"))
        assertTrue("重复生效行一律不算数", l3.authorizedEffectives().none { it.proposalId == "p-dup" })
        assertEquals(0.20, EvoService.effectiveValue(root3, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
    }

    @Test
    fun `W1_接入_WorldModel门面可读且SimStep可达`() {
        val worldModel = flat(src("app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt"))
        val simStep = flat(src("app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt"))
        val port = flat(
            src("app/src/main/java/com/example/zhengdao/baopu/state/simulate/EvoApprovalReadPort.kt")
                .lines().filterNot { it.trim().startsWith("//") }.joinToString("\n"),
        )
        assertTrue(
            "门面只转发 SimStep",
            worldModel.contains("fun approvalTxn(rootPath: String?): String = SimStep.evoApprovalTxnLine(rootPath)"),
        )
        assertTrue("门面登记 file:行 到 SimStep", worldModel.contains("state/simulate/SimStep.kt:evoApprovalTxnLine"))
        assertTrue(
            "SimStep 只读出口转发中性口",
            simStep.contains("fun evoApprovalTxnLine(rootPath: String?): String = EvoApprovalReadPort.line(rootPath)"),
        )
        assertTrue("中性口转发审批事务盘点", port.contains("EvoApprovalTxn.statusLine(rootPath)"))
        val loopService = flat(src("app/src/main/java/com/example/zhengdao/baopu/loop/LoopService.kt"))
        assertTrue("收工旁路接恢复入口", loopService.contains("EvoApprovalTxn.recover(wsRoot, nowMs)"))
        // 功能可达：真盘上未完成事务经门面只读回显（盘点不写盘、不恢复）
        val root = ws()
        submitOk(root, "p-wire", 1_000L)
        assertTrue(EvoLedger(root).appendApproval(EvoApprovalRecord("p-wire", true, 1_200L)))
        val line = WorldModel.approvalTxn(root.path)
        assertEquals(SimStep.evoApprovalTxnLine(root.path), line)
        assertTrue(line.startsWith("[审批事务]"))
        assertTrue(line, line.contains("未完成 1") && line.contains("p-wire"))
        assertTrue("空路径 ⇒ absent", WorldModel.approvalTxn(null).contains("absent"))
        assertEquals("只读不回写", 1, EvoApprovalTxn.audit(EvoLedger(root)).count(EvoTxnDefect.UNSETTLED_APPROVAL))
        assertTrue(EvoLedger(root).effectiveRows().isEmpty())
    }

    @Test
    fun `R5_硬规七_新增顶层声明全internal且776边界不扩`() {
        listOf(
            "app/src/main/java/com/example/zhengdao/baopu/loop/evo/EvoApprovalTxn.kt",
            "app/src/main/java/com/example/zhengdao/baopu/state/simulate/EvoApprovalReadPort.kt",
        ).forEach { rel ->
            val text = src(rel)
            val bad = text.lines().filter { line ->
                line.isNotEmpty() && !line.startsWith(" ") && !line.startsWith("\t") &&
                    Regex("^(?:public\\s+|protected\\s+)?(?:(?:sealed|abstract|open|data|enum|value|annotation|inline|suspend|const|external|operator|infix|tailrec|lateinit)\\s+)*(?:class|object|interface|fun|val|var|typealias)\\b")
                        .containsMatchIn(line) &&
                    !line.startsWith("internal ") && !line.startsWith("private ")
            }
            assertTrue("$rel 出现公开顶层声明（硬规七）：$bad", bad.isEmpty())
        }
        assertEquals(2, GraderAuthority.entries.size)
        assertEquals("786-narrative-eval", GraderAuthority.NARRATIVE_786.wire)
        assertEquals(
            listOf("UNKNOWN_RATIO_LIMIT", "FIVE_APPROVALS_N", "CONFLICT_SURFACE_MIN", "SNN_RANK_REL"),
            EvoParamKey.entries.map { it.name },
        )
    }
}
