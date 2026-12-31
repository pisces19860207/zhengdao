// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百六十三批 · 776 提案 ID 唯一性：
// 同 ID 已存在（任何状态）一律拒收、不写任何新行；已批准＋已生效后重复提交不得打回 PENDING_HUMAN、
// 不得改 effectiveValue；新 ID 照常可走；WorldModel 门面可读＋SimStep 可达；硬规七。
package com.example.zhengdao.baopu.loop.evo

import com.example.zhengdao.baopu.loop.LoopLedger
import com.example.zhengdao.baopu.state.simulate.EvoProposalReadPort
import com.example.zhengdao.baopu.state.simulate.SimStep
import com.example.zhengdao.baopu.worldmodel.WorldModel
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class EvoProposalIdUniqueTest {

    private val dirs = mutableListOf<File>()

    private fun ws(): File = Files.createTempDirectory("evo-unique-").toFile().also { dirs += it }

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

    private fun submit(
        root: File,
        id: String,
        nowMs: Long,
        left: ChancellorVote = ChancellorVote.APPROVE,
        right: ChancellorVote = ChancellorVote.APPROVE,
        checked: List<String> = listOf("ce1"),
    ): EvoSubmitResult =
        EvoService.submit(root, EvoFixtures.proposal(id = id), left, right, checked, nowMs)

    private fun rows(root: File, name: String): List<String> {
        val f = EvoLedger(root).file(name)
        return if (f.isFile) f.readLines(Charsets.UTF_8).filter { it.isNotBlank() } else emptyList()
    }

    @Test
    fun `R2_已批准且生效后同ID重复提交被拒_状态与生效值不变`() {
        val root = ws()
        assertEquals(EvoProposalStatus.PENDING_HUMAN, submit(root, "p-dup", 1_000L).status)
        assertTrue(EvoService.approveByUser(root, "p-dup", 1_500L).approved)
        val ledger = EvoLedger(root)
        assertEquals(EvoProposalStatus.APPROVED, ledger.proposals().last { it.id == "p-dup" }.status)
        assertEquals(0.25, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
        assertEquals(1, ledger.authorizedEffectives().count { it.proposalId == "p-dup" })
        val before = mapOf(
            EvoFiles.PROPOSALS to rows(root, EvoFiles.PROPOSALS),
            EvoFiles.REVIEWS to rows(root, EvoFiles.REVIEWS),
            EvoFiles.APPROVALS to rows(root, EvoFiles.APPROVALS),
            EvoFiles.EFFECTIVE to rows(root, EvoFiles.EFFECTIVE),
        )
        assertEquals(2, before.getValue(EvoFiles.PROPOSALS).size)

        // 同 ID 重复提交（双审全批、反例齐）也必须被拒，不写新行、不吞错
        val dup = submit(root, "p-dup", 2_000L)
        assertEquals(EvoProposalStatus.DUPLICATE, dup.status)
        assertEquals(EvoSubmitFail.DUPLICATE_ID, dup.fail)
        assertNotNull("失败码必须带人读原因，不吞错", dup.fail!!.cn)
        assertNull("双审前即拒收，没有双审结论", dup.review)
        assertTrue(dup.violations.isEmpty() && dup.escalations.isEmpty())
        assertEquals(0, dup.surfaced)

        // 四本账逐行不变：没有追加任何新行
        before.forEach { (name, lines) -> assertEquals("$name 不得新增行", lines, rows(root, name)) }
        val after = EvoLedger(root)
        assertEquals(
            "状态必须仍是已批，不得打回待批",
            EvoProposalStatus.APPROVED,
            after.proposals().single { it.id == "p-dup" }.status,
        )
        assertTrue("不得出现待批", after.proposals().none { it.status == EvoProposalStatus.PENDING_HUMAN })
        assertEquals("effectiveValue 不变", 0.25, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
        assertEquals(1, after.authorizedEffectives().count { it.proposalId == "p-dup" })
        assertTrue("1446 审批事务仍干净", EvoApprovalTxn.audit(after).clean)
        // 已批者再批仍按原语义 DUPLICATE（未被重复提交搅乱）
        val again = EvoService.approveByUser(root, "p-dup", 2_100L)
        assertFalse(again.approved)
        assertEquals(EvoApproveFail.DUPLICATE, again.fail)
    }

    @Test
    fun `R1_任何状态已存在一律拒收且不写新行_新ID照常可走`() {
        val root = ws()
        // 待批
        assertEquals(EvoProposalStatus.PENDING_HUMAN, submit(root, "p-pending", 1_000L).status)
        val rP = submit(root, "p-pending", 2_000L)
        assertEquals(EvoProposalStatus.DUPLICATE, rP.status)
        assertEquals(EvoSubmitFail.DUPLICATE_ID, rP.fail)
        assertEquals(
            EvoProposalStatus.PENDING_HUMAN,
            EvoLedger(root).proposals().single { it.id == "p-pending" }.status,
        )
        assertEquals(1, rows(root, EvoFiles.PROPOSALS).size)
        assertEquals(1, rows(root, EvoFiles.REVIEWS).size)

        // 人驳
        assertEquals(EvoProposalStatus.PENDING_HUMAN, submit(root, "p-rej", 3_000L).status)
        assertTrue(EvoService.rejectByUser(root, "p-rej", 3_100L))
        val propBeforeRej = rows(root, EvoFiles.PROPOSALS).size
        val revBeforeRej = rows(root, EvoFiles.REVIEWS).size
        assertEquals(EvoProposalStatus.DUPLICATE, submit(root, "p-rej", 3_200L).status)
        assertEquals(EvoProposalStatus.REJECTED, EvoLedger(root).proposals().single { it.id == "p-rej" }.status)
        assertEquals(propBeforeRej, rows(root, EvoFiles.PROPOSALS).size)
        assertEquals(revBeforeRej, rows(root, EvoFiles.REVIEWS).size)

        // 双审否决（含上浮事件与冲突账）
        val rV = submit(root, "p-veto", 4_000L, right = ChancellorVote.VETO)
        assertEquals(EvoProposalStatus.VETOED, rV.status)
        val propBeforeVeto = rows(root, EvoFiles.PROPOSALS).size
        val eventsBefore = LoopLedger(root).events().size
        val rV2 = submit(root, "p-veto", 4_100L)
        assertEquals(EvoProposalStatus.DUPLICATE, rV2.status)
        assertEquals(0, rV2.surfaced)
        assertEquals(EvoProposalStatus.VETOED, EvoLedger(root).proposals().single { it.id == "p-veto" }.status)
        assertEquals(propBeforeVeto, rows(root, EvoFiles.PROPOSALS).size)
        assertEquals("重复提交不得再记上浮事件", eventsBefore, LoopLedger(root).events().size)

        // 硬闸拦下
        assertEquals(EvoProposalStatus.BLOCKED, submit(root, "p-blocked", 5_000L, checked = emptyList()).status)
        val propBeforeBlocked = rows(root, EvoFiles.PROPOSALS).size
        val rB2 = submit(root, "p-blocked", 5_100L)
        assertEquals(EvoProposalStatus.DUPLICATE, rB2.status)
        assertEquals(EvoProposalStatus.BLOCKED, EvoLedger(root).proposals().single { it.id == "p-blocked" }.status)
        assertEquals(propBeforeBlocked, rows(root, EvoFiles.PROPOSALS).size)

        // 新 ID 照常可走；换负载（不同参数改动）但同 ID 仍拒收
        val fresh = submit(root, "p-new", 6_000L)
        assertEquals(EvoProposalStatus.PENDING_HUMAN, fresh.status)
        assertNull(fresh.fail)
        val other = EvoFixtures.proposal(
            id = "p-new",
            changes = listOf(ParamChange(EvoParamKey.CONFLICT_SURFACE_MIN, 0, 1)),
            counterexamples = listOf(EvoCounterexample("ce2", "边界：1 条冲突", "档1 上浮")),
        )
        val rOther = EvoService.submit(root, other, ChancellorVote.APPROVE, ChancellorVote.APPROVE, listOf("ce2"), 6_100L)
        assertEquals(EvoProposalStatus.DUPLICATE, rOther.status)
        assertEquals(EvoSubmitFail.DUPLICATE_ID, rOther.fail)
        assertEquals(
            "同 ID 只此一条待批提案",
            1,
            EvoLedger(root).proposals().count { it.id == "p-new" && it.status == EvoProposalStatus.PENDING_HUMAN },
        )
    }

    @Test
    fun `W1_接入_WorldModel门面可读且SimStep可达`() {
        val worldModel = flat(src("app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt"))
        val simStep = flat(src("app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt"))
        val port = flat(
            src("app/src/main/java/com/example/zhengdao/baopu/state/simulate/EvoProposalReadPort.kt")
                .lines().filterNot { it.trim().startsWith("//") }.joinToString("\n"),
        )
        assertTrue(
            "门面只转发 SimStep",
            worldModel.contains(
                "fun evoProposalIdTaken(rootPath: String?, proposalId: String): Boolean = " +
                    "SimStep.evoProposalIdTaken(rootPath, proposalId)",
            ),
        )
        assertTrue("门面登记 file:行 到 SimStep", worldModel.contains("state/simulate/SimStep.kt:evoProposalIdTaken"))
        assertTrue(
            "SimStep 只读出口转发中性口",
            simStep.contains(
                "fun evoProposalIdTaken(rootPath: String?, proposalId: String): Boolean = " +
                    "EvoProposalReadPort.taken(rootPath, proposalId)",
            ),
        )
        assertTrue("中性口转发 1463 兼容 Boolean 查重", port.contains("EvoGovernance.proposalIdTaken(rootPath, proposalId)"))
        assertTrue("中性口转发 1484 三态查重", port.contains("EvoGovernance.proposalIdCheck(rootPath, proposalId)"))

        val root = ws()
        assertEquals(EvoProposalStatus.PENDING_HUMAN, submit(root, "p-wire", 1_000L).status)
        val path = root.absolutePath
        assertEquals(EvoProposalIdVerdict.EXISTS, EvoProposalReadPort.check(path, "p-wire").verdict)
        assertEquals(EvoProposalIdVerdict.ABSENT, EvoProposalReadPort.check(path, "p-absent").verdict)
        assertEquals(EvoProposalIdVerdict.UNKNOWN, EvoProposalReadPort.check(null, "p-wire").verdict)
        assertTrue(WorldModel.evoProposalIdTaken(path, "p-wire"))
        assertEquals(
            "门面与 SimStep 同一份读数",
            SimStep.evoProposalIdTaken(path, "p-wire"),
            WorldModel.evoProposalIdTaken(path, "p-wire"),
        )
        assertFalse(WorldModel.evoProposalIdTaken(path, "p-absent"))
        assertFalse(WorldModel.evoProposalIdTaken(null, "p-wire"))
        assertFalse(WorldModel.evoProposalIdTaken("", "p-wire"))
        assertFalse(WorldModel.evoProposalIdTaken(path, " "))
        assertEquals("只读查重不写任何行", 1, rows(root, EvoFiles.PROPOSALS).size)
        assertTrue(EvoService.approveByUser(root, "p-wire", 1_500L).approved)
        assertTrue("已批仍在账 ⇒ 仍占用", WorldModel.evoProposalIdTaken(path, "p-wire"))
    }

    @Test
    fun `R5_硬规七_查重在submit最前且新增顶层声明全internal`() {
        val service = flat(
            src("app/src/main/java/com/example/zhengdao/baopu/loop/evo/EvoService.kt")
                .lines().filterNot { it.trim().startsWith("//") }.joinToString("\n"),
        )
        assertTrue(
            "submit 开头先三态查重，再进 EvoGuard/双审；UNKNOWN ⇒ LEDGER_UNREADABLE 拒收",
            service.contains(
                "val (dedupe, dedupeReason) = ledger.proposalIdCheck(proposal.id) " +
                    "if (dedupe == EvoProposalIdVerdict.EXISTS) { return EvoSubmitResult( " +
                    "EvoProposalStatus.DUPLICATE, null, emptyList(), emptyList(), 0, EvoSubmitFail.DUPLICATE_ID, ) } " +
                    "if (dedupe == EvoProposalIdVerdict.UNKNOWN) { return EvoSubmitResult( " +
                    "EvoProposalStatus.UNSAVED, null, emptyList(), emptyList(), 0, " +
                    "EvoSubmitFail.LEDGER_UNREADABLE, dedupeReason, ) } val bad = EvoGuard.violations(proposal)",
            ),
        )
        val ledger = flat(src("app/src/main/java/com/example/zhengdao/baopu/loop/evo/EvoLedger.kt"))
        assertTrue(
            "提案账提供唯一三态查重真相源，读失败/坏行归类无法确认",
            ledger.contains("fun proposalIdCheck(proposalId: String): EvoProposalIdCheck = when (val r = proposalsResult())") &&
                ledger.contains("is EvoReadResult.Failure -> EvoProposalIdCheck(EvoProposalIdVerdict.UNKNOWN, r.uiText)"),
        )
        val newFile = src("app/src/main/java/com/example/zhengdao/baopu/state/simulate/EvoProposalReadPort.kt")
        val bad = newFile.lines().filter { line ->
            line.isNotEmpty() && !line.startsWith(" ") && !line.startsWith("\t") &&
                Regex(
                    "^(?:public\\s+|protected\\s+)?(?:(?:sealed|abstract|open|data|enum|value|annotation|inline|suspend|const|external|operator|infix|tailrec|lateinit)\\s+)*(?:class|object|interface|fun|val|var|typealias)\\b",
                ).containsMatchIn(line) &&
                !line.startsWith("internal ") && !line.startsWith("private ")
        }
        assertTrue("新文件出现公开顶层声明（硬规七）：$bad", bad.isEmpty())
        // 边界：EvoGuard／双审／786 判分闭集（第一千四百零六批扩：叙事＋排序两把 786 判分器）
        assertEquals(2, GraderAuthority.entries.size)
        assertEquals(
            listOf("UNKNOWN_RATIO_LIMIT", "FIVE_APPROVALS_N", "CONFLICT_SURFACE_MIN", "SNN_RANK_REL"),
            EvoParamKey.entries.map { it.name },
        )
    }
}
