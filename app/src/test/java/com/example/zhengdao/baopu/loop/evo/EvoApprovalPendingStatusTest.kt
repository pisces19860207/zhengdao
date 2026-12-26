// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百一十批 · 776 审批提交点与 UI 状态一致的故障注入测试：
// F-P1 提交点成功后「提案状态」写失败；F-P2 提交点成功后「生效参数」写失败；
// F-P3 提交点本身失败（负例：必须仍报未批准）；F-P4 重复点击幂等与 1469 审批链不回归；
// F-P5 API/UI/门面三处文案同源与硬规七。
package com.example.zhengdao.baopu.loop.evo

import com.example.zhengdao.baopu.worldmodel.WorldModel
import java.io.File
import java.nio.file.Files
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal class EvoApprovalPendingStatusTest {

    private val dirs = mutableListOf<File>()
    private val now = 1_700_000_000_000L
    private val pendingText = EvoApproveState.DECISION_RECORDED_PENDING_RECOVERY.cn

    private fun ws(): File = Files.createTempDirectory("evo-1510-").toFile().also { dirs += it }

    @After
    fun cleanup() {
        dirs.forEach { runCatching { it.deleteRecursively() } }
    }

    private fun src(rel: String): String {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            val f = File(dir, rel)
            if (f.isFile) return f.readText(Charsets.UTF_8)
            dir = dir.parentFile
        }
        error("找不到源码：$rel")
    }

    private fun submitOk(root: File, id: String) {
        assertEquals(
            EvoProposalStatus.PENDING_HUMAN,
            EvoService.submit(
                root, EvoFixtures.proposal(id = id), ChancellorVote.APPROVE, ChancellorVote.APPROVE,
                listOf("ce1"), now,
            ).status,
        )
    }

    /** 故障注入全流程：提交点成功、[blockedFile] 后续写失败 → API/UI → 重试 → 启动恢复 → 终态幂等。 */
    private fun faultInjection(
        blockedFile: String,
        expectedFail: EvoApproveFail,
        expectStatusRow: Boolean,
        expectProposalRowsAfterRecovery: Int,
    ) {
        val root = ws()
        val id = "p-1510-${blockedFile}"
        submitOk(root, id)
        val failing = EvoLedger(root, writeGate = { name -> name != blockedFile })

        // ① 首次批准：提交点已落账，后续写失败 ⇒ 中间态，绝不报「未批准」
        val first = EvoService.approveByUser(root, id, now + 1, ledger = failing)
        assertFalse("后续写失败不得报终态批准", first.approved)
        assertEquals(EvoApproveState.DECISION_RECORDED_PENDING_RECOVERY, first.state)
        assertEquals(expectedFail, first.fail)
        assertTrue(first.uiText.contains(pendingText))
        assertTrue(first.uiNote(id).contains(pendingText))
        assertFalse("已过提交点不得说未批准", first.uiNote(id).contains("未批准"))
        assertTrue("UI 文案必须由 API 账态同源生成", first.uiNote(id).contains(first.uiText.substringBefore("（")))
        val afterFirst = EvoLedger(root)
        assertTrue("提交点 approved=true 必须落账", afterFirst.hasApprovedRecord(id))
        assertEquals(
            if (expectStatusRow) EvoProposalStatus.APPROVED else EvoProposalStatus.PENDING_HUMAN,
            afterFirst.proposals().last { it.id == id }.status,
        )
        assertTrue("后续写失败时生效参数不得落账", afterFirst.effectiveRowsFor(id).isEmpty())
        assertEquals(0.20, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
        assertEquals(1, EvoApprovalTxn.audit(afterFirst).count(EvoTxnDefect.UNSETTLED_APPROVAL))
        val line = WorldModel.approvalTxn(root.path)
        assertTrue("门面只读行也要可读出决定已落账：$line", line.contains(pendingText))

        // ② UI store 真实点击：note 与账态一致，不出现「未批准」
        val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "evo-1510-io") }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val store = EvoApprovalStore(
                root,
                approveFn = { r, pid, at -> EvoService.approveByUser(r, pid, at, failing) },
                io = executor.asCoroutineDispatcher(),
            )
            assertTrue(store.approveClick(id, scope))
            runBlocking { withTimeout(5_000) { store.state.first { it.busy.isEmpty() && it.note != null } } }
            val ui = store.state.value
            assertTrue("UI 不得把已落账的决定说成未批准：${ui.note}", ui.note!!.contains(pendingText))
            assertFalse(ui.note.contains("未批准"))
            assertEquals(setOf(id), ui.pendingRecovery)

            // ③ 用户重试：不报 DUPLICATE 错误拒绝、也不伪装终态成功，仍是同一中间态
            val retry = EvoService.approveByUser(root, id, now + 2)
            assertFalse(retry.approved)
            assertEquals(EvoApproveState.DECISION_RECORDED_PENDING_RECOVERY, retry.state)
            assertEquals("兼容 1446 账态归因，但 state/uiNote 不许报未批准", EvoApproveFail.DUPLICATE, retry.fail)
            assertTrue(retry.uiNote(id).contains(pendingText))
            assertFalse(retry.uiNote(id).contains("未批准"))
            assertEquals(1, EvoLedger(root).approvals().count { it.approved })
            assertTrue("重试不得偷写生效参数", EvoLedger(root).effectiveRowsFor(id).isEmpty())

            // ④ 启动恢复补齐：只生效一次，再恢复幂等
            val report = EvoStartupRecovery.recoverAt(root, now + 3)
            assertEquals(listOf(id), report!!.recovered)
            assertTrue(report.failed.isEmpty() && report.unrecoverable.isEmpty() && report.audit.clean)
            assertEquals(1, EvoLedger(root).effectiveRowsFor(id).size)
            assertEquals(
                "提案账总行数（恢复不多补状态行）",
                expectProposalRowsAfterRecovery,
                File(EvoLedger(root).dir, EvoFiles.PROPOSALS).readLines().size,
            )
            assertEquals(0.25, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)

            // ⑤ 恢复补齐后 UI 轮询把中间态翻成终态
            store.refresh()
            assertTrue("恢复完成应给终态提示：${store.state.value.note}", store.state.value.note!!.contains("恢复完成"))
            assertTrue(store.state.value.pendingRecovery.isEmpty())

            // ⑥ 之后重复批准：幂等反馈，不重写任何账
            val again = EvoService.approveByUser(root, id, now + 4)
            assertFalse(again.approved)
            assertEquals(EvoApproveState.ALREADY_DECIDED, again.state)
            assertEquals(EvoApproveFail.DUPLICATE, again.fail)
            assertEquals("决定已落账，不重复生效：$id", again.uiNote(id))
            assertEquals(1, EvoLedger(root).approvals().count { it.approved })
            assertEquals(1, EvoLedger(root).effectiveRowsFor(id).size)
            assertTrue(EvoApprovalTxn.recover(root, now + 5).recovered.isEmpty())
        } finally {
            scope.cancel()
            executor.shutdownNow()
        }
    }

    @Test
    fun `F_P1_提交点后提案状态写失败_中间态到恢复终态一致`() = faultInjection(
        blockedFile = EvoFiles.PROPOSALS,
        expectedFail = EvoApproveFail.STATUS_NOT_PERSISTED,
        expectStatusRow = false,
        expectProposalRowsAfterRecovery = 2,
    )

    @Test
    fun `F_P2_提交点后生效参数写失败_中间态到恢复终态一致`() = faultInjection(
        blockedFile = EvoFiles.EFFECTIVE,
        expectedFail = EvoApproveFail.EFFECTIVE_NOT_PERSISTED,
        expectStatusRow = true,
        expectProposalRowsAfterRecovery = 2,
    )

    @Test
    fun `F_P3_提交点本身写失败_必须仍报未批准且可重来`() {
        val root = ws()
        val id = "p-1510-commit"
        submitOk(root, id)
        val failing = EvoLedger(root, writeGate = { name -> name != EvoFiles.APPROVALS })
        val r = EvoService.approveByUser(root, id, now + 1, ledger = failing)
        assertFalse(r.approved)
        assertEquals(EvoApproveState.NOT_APPROVED, r.state)
        assertEquals(EvoApproveFail.APPROVAL_NOT_PERSISTED, r.fail)
        assertEquals("未批准：审批记录未落盘", r.uiNote(id))
        assertTrue("提交点没落，不是中间态", EvoApprovalTxn.audit(EvoLedger(root)).clean)
        val again = EvoService.approveByUser(root, id, now + 2)
        assertTrue("提交点没落时重试应可正常批准", again.approved)
        assertEquals(EvoApproveState.APPROVED, again.state)
        assertEquals(0.25, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
    }

    @Test
    fun `F_P4_重复批准幂等反馈且1469审批链不回归`() {
        val root = ws()
        val id = "p-1510-idem"
        submitOk(root, id)
        assertTrue(EvoService.approveByUser(root, id, now + 1).approved)
        val second = EvoService.approveByUser(root, id, now + 2)
        assertFalse(second.approved)
        assertEquals(EvoApproveState.ALREADY_DECIDED, second.state)
        assertEquals(EvoApproveFail.DUPLICATE, second.fail)
        assertEquals("决定已落账，不重复生效：$id", second.uiNote(id))
        assertFalse(second.uiNote(id).contains("未批准"))
        assertEquals(1, EvoLedger(root).effectiveRows().size)

        val service = src("app/src/main/java/com/example/zhengdao/baopu/loop/evo/EvoService.kt")
        val store = src("app/src/main/java/com/example/zhengdao/baopu/loop/evo/EvoApprovalStore.kt")
        assertTrue("1469 统一事务锁仍在", service.contains("synchronized(EvoApprovalMutex.lock)"))
        assertTrue("1469 独立双审仍在", service.contains("EvoDualReview.decide("))
        assertTrue(
            "1469 收据校验仍在",
            src("app/src/main/java/com/example/zhengdao/baopu/loop/evo/EvoAutoProposal.kt")
                .contains("EvoEvalContract.verify("),
        )
        assertTrue(
            "1508 报告字节 SHA 绑定仍在",
            src("app/src/main/java/com/example/zhengdao/baopu/loop/evo/EvoEvalReceipt.kt")
                .contains("baselineReportSha256") && src("app/src/main/java/com/example/zhengdao/baopu/loop/evo/EvoEvalReceipt.kt")
                .contains("candidateReportSha256"),
        )
        assertTrue("1469 轮询仍在", src("app/src/main/java/com/example/zhengdao/ui/baopu/DecisionCenterScreen.kt").contains("evoStore.poll()"))
        assertTrue("1469 连点禁用仍在", src("app/src/main/java/com/example/zhengdao/ui/baopu/EvoApprovalPanel.kt").contains("enabled = !busy"))
        assertTrue("1469 启动恢复仍在", src("app/src/main/java/com/example/zhengdao/ZhengdaoApp.kt").contains("EvoStartupRecovery.install(this)"))
        assertTrue("UI 文案必须取 API 同一来源", store.contains("result.uiNote(proposalId)"))
        assertTrue("恢复补齐后 note 翻终态", store.contains("reconcile("))
    }

    @Test
    fun `F_P5_四态文案同源且新增顶层声明全internal`() {
        assertEquals("已批准", EvoApproveState.APPROVED.cn)
        assertEquals("决定已落账，等待恢复/生效", EvoApproveState.DECISION_RECORDED_PENDING_RECOVERY.cn)
        assertEquals("决定已落账，不重复生效", EvoApproveState.ALREADY_DECIDED.cn)
        assertEquals("未批准", EvoApproveState.NOT_APPROVED.cn)
        assertEquals("未批准：没有待批提案", EvoApproveResult.notApproved(EvoApproveFail.NOT_PENDING).uiText)
        assertEquals(
            "决定已落账，等待恢复/生效（提案状态未落盘）",
            EvoApproveResult.pendingRecovery(EvoApproveFail.STATUS_NOT_PERSISTED).uiText,
        )
        assertEquals("决定已落账，不重复生效", EvoApproveResult.alreadyDecided().uiText)
        assertEquals("已批准：p-x", EvoApproveResult.approved(null, 0).uiNote("p-x"))

        listOf(
            "app/src/main/java/com/example/zhengdao/baopu/loop/evo/EvoService.kt",
            "app/src/main/java/com/example/zhengdao/baopu/loop/evo/EvoApprovalTxn.kt",
            "app/src/main/java/com/example/zhengdao/baopu/loop/evo/EvoApprovalStore.kt",
        ).forEach { rel ->
            val bad = src(rel).lines().filter { line ->
                line.isNotEmpty() && !line.startsWith(" ") && !line.startsWith("\t") &&
                    Regex("^(?:public\\s+|protected\\s+)?(?:(?:sealed|abstract|open|data|enum|value|annotation|inline|suspend|const|external|operator|infix|tailrec|lateinit)\\s+)*(?:class|object|interface|fun|val|var|typealias)\\b")
                        .containsMatchIn(line) &&
                    !line.startsWith("internal ") && !line.startsWith("private ")
            }
            assertTrue("$rel 出现公开顶层声明（硬规七）：$bad", bad.isEmpty())
        }
    }
}
