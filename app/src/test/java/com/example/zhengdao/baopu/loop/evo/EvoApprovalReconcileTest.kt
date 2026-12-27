// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百二十二批 · EvoApprovalStore.reconcile 不得忽略其他生效审计缺陷：
// N1 EFFECTIVE_MISMATCH / N2 DUPLICATE_EFFECTIVE / N3 EFFECTIVE_WITHOUT_APPROVAL
// 三个「unfinished() 为空但审计不干净」负例均不得显示「恢复完成」；
// P1 审计全干净才翻终态；R1 无 pendingRecovery 早返＋源码门禁；E1 审计异常不得吞成干净。
package com.example.zhengdao.baopu.loop.evo

import java.io.File
import java.nio.file.Files
import java.util.concurrent.ExecutorService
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class EvoApprovalReconcileTest {

    private val dirs = mutableListOf<File>()
    private val now = 1_700_000_000_000L
    private val pendingText = EvoApproveState.DECISION_RECORDED_PENDING_RECOVERY.cn

    private fun ws(): File = Files.createTempDirectory("evo-1522-").toFile().also { dirs += it }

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

    private class Fixture(
        val store: EvoApprovalStore,
        private val scope: CoroutineScope,
        private val executor: ExecutorService,
    ) : AutoCloseable {
        override fun close() {
            scope.cancel()
            executor.shutdownNow()
        }
    }

    /** 1510 故障注入把 store 推到 pendingRecovery：批准提交点落账、[blockedFile] 写失败。 */
    private fun pendingFixture(
        root: File,
        id: String,
        blockedFile: String = EvoFiles.EFFECTIVE,
        read: ((File) -> EvoReadResult<List<EvoPendingCard>>)? = null,
    ): Fixture {
        submitOk(root, id)
        val failing = EvoLedger(root, writeGate = { name -> name != blockedFile })
        val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "evo-1522-io") }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val store = EvoApprovalStore(
            root,
            read = read ?: { EvoApprovalUi.pending(it) },
            approveFn = { r, pid, at -> EvoService.approveByUser(r, pid, at, failing) },
            io = executor.asCoroutineDispatcher(),
        )
        assertTrue(store.approveClick(id, scope))
        runBlocking { withTimeout(5_000) { store.state.first { it.busy.isEmpty() && it.note != null } } }
        assertEquals(setOf(id), store.state.value.pendingRecovery)
        assertTrue(store.state.value.note!!.contains(pendingText))
        return Fixture(store, scope, executor)
    }

    private fun assertNotFinalized(ui: EvoApprovalUiState, id: String) {
        assertFalse("审计不干净不得显示恢复完成：${ui.note}", ui.note.orEmpty().contains("恢复完成"))
        assertFalse("审计不干净不得显示已批准并生效：${ui.note}", ui.note.orEmpty().contains("已批准并生效"))
        assertEquals("缺陷提案必须保留可恢复态", setOf(id), ui.pendingRecovery)
        assertTrue("仍应保留 1510 中间态提示：${ui.note}", ui.note.orEmpty().contains(pendingText))
        assertNull(ui.readFailure)
    }

    @Test
    fun `N1_EFFECTIVE_MISMATCH_unfinished为空仍不得显示恢复完成`() {
        val root = ws()
        val id = "p-1522-mismatch"
        pendingFixture(root, id).use { f ->
            val l = EvoLedger(root)
            assertTrue("生效参数与提案改动不符", l.appendEffective(EffectiveParam(EvoParamKey.UNKNOWN_RATIO_LIMIT, 0.10, 0.25, id, now + 2)))
            val audit = EvoApprovalTxn.audit(EvoLedger(root))
            assertEquals(1, audit.count(EvoTxnDefect.EFFECTIVE_MISMATCH))
            assertTrue("旧判据 unfinished() 在这里为空：没未完成事务 ≠ 审计干净", audit.unfinished().isEmpty())
            assertFalse(audit.clean)
            f.store.refresh()
            assertNotFinalized(f.store.state.value, id)
        }
    }

    @Test
    fun `N2_DUPLICATE_EFFECTIVE_unfinished为空仍不得显示恢复完成`() {
        val root = ws()
        val id = "p-1522-dup"
        pendingFixture(root, id).use { f ->
            val l = EvoLedger(root)
            assertTrue(l.appendEffective(EffectiveParam(EvoParamKey.UNKNOWN_RATIO_LIMIT, 0.20, 0.25, id, now + 2)))
            assertTrue("补齐一条时应干净", EvoApprovalTxn.audit(EvoLedger(root)).clean)
            assertTrue("同提案第二条生效参数", l.appendEffective(EffectiveParam(EvoParamKey.UNKNOWN_RATIO_LIMIT, 0.20, 0.25, id, now + 3)))
            val audit = EvoApprovalTxn.audit(EvoLedger(root))
            assertEquals(1, audit.count(EvoTxnDefect.DUPLICATE_EFFECTIVE))
            assertTrue("旧判据 unfinished() 在这里为空", audit.unfinished().isEmpty())
            assertFalse(audit.clean)
            f.store.refresh()
            assertNotFinalized(f.store.state.value, id)
        }
    }

    @Test
    fun `N3_EFFECTIVE_WITHOUT_APPROVAL_unfinished为空仍不得显示恢复完成`() {
        val root = ws()
        val id = "p-1522-orphan"
        pendingFixture(root, id).use { f ->
            val l = EvoLedger(root)
            assertTrue(l.appendEffective(EffectiveParam(EvoParamKey.UNKNOWN_RATIO_LIMIT, 0.20, 0.25, id, now + 2)))
            assertTrue("补齐后应干净", EvoApprovalTxn.audit(EvoLedger(root)).clean)
            assertTrue("模拟审批账丢失：生效行在、批准记录不在", l.file(EvoFiles.APPROVALS).delete())
            val audit = EvoApprovalTxn.audit(EvoLedger(root))
            assertEquals(1, audit.count(EvoTxnDefect.EFFECTIVE_WITHOUT_APPROVAL))
            assertTrue("旧判据 unfinished() 在这里为空", audit.unfinished().isEmpty())
            assertFalse(audit.clean)
            f.store.refresh()
            assertNotFinalized(f.store.state.value, id)
        }
    }

    @Test
    fun `P1_审计全干净的正常恢复才翻终态`() {
        val root = ws()
        val id = "p-1522-clean"
        pendingFixture(root, id).use { f ->
            val report = EvoStartupRecovery.recoverAt(root, now + 2)
            assertEquals(listOf(id), report!!.recovered)
            assertTrue(report.failed.isEmpty() && report.unrecoverable.isEmpty() && report.audit.clean)
            f.store.refresh()
            val ui = f.store.state.value
            assertTrue("干净恢复才给终态提示：${ui.note}", ui.note.orEmpty().contains("已批准并生效") && ui.note.orEmpty().contains("恢复完成"))
            assertTrue(ui.pendingRecovery.isEmpty())
            assertNull(ui.readFailure)
            assertEquals(0.25, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
        }
    }

    @Test
    fun `R1_无pendingRecovery早返且判定覆盖全部审计缺陷`() {
        val root = ws()
        val store = EvoApprovalStore(root, read = { EvoReadResult.Success(emptyList()) })
        store.refresh()
        assertEquals(EvoApprovalUiState(), store.state.value)

        val readFailed = EvoApprovalStore(root, read = { EvoReadResult.ReadFailed(EvoFiles.PROPOSALS, "读盘闸模拟失败") })
        readFailed.refresh()
        assertNull("早返不得凭空造终态 note", readFailed.state.value.note)
        assertTrue(readFailed.state.value.readFailure is EvoReadResult.ReadFailed)
        assertTrue(readFailed.state.value.pendingRecovery.isEmpty())

        val code = src("app/src/main/java/com/example/zhengdao/baopu/loop/evo/EvoApprovalStore.kt")
            .lines().filterNot { it.trim().startsWith("//") }.joinToString("\n")
        val body = code.substringAfter("private fun reconcile(").substringBefore("suspend fun poll(")
        assertTrue("无 pendingRecovery 必须早返", body.contains("if (s.pendingRecovery.isEmpty()) return s"))
        assertTrue("按 proposalId 核对该提案的全部 findings", body.contains("audit.findings.any { it.proposalId == id }"))
        assertFalse("不得只取 unfinished()", body.contains("unfinished()"))
        assertFalse("不得只滤 UNSETTLED_APPROVAL", body.contains("UNSETTLED_APPROVAL"))
        assertTrue("审计异常不得吞成干净", body.contains("runCatching") && body.contains("?: return s"))
        assertEquals(
            "审计缺陷闭集五类均须由 findings 覆盖",
            listOf("UNSETTLED_APPROVAL", "UNSETTLED_REJECT", "EFFECTIVE_WITHOUT_APPROVAL", "EFFECTIVE_MISMATCH", "DUPLICATE_EFFECTIVE"),
            EvoTxnDefect.entries.map { it.name },
        )
    }

    @Test
    fun `E1_审计读异常不得吞成干净且故障解除后正常翻终态`() {
        val root = ws()
        val id = "p-1522-ex"
        // read 注入 Success，保证 refresh 走 applyRead 的 Success 分支进入 reconcile；真实审计读盘仍打在磁盘上
        pendingFixture(root, id, read = { EvoReadResult.Success(emptyList()) }).use { f ->
            val p = EvoLedger(root).file(EvoFiles.PROPOSALS)
            val goodLines = p.readLines(Charsets.UTF_8)
            assertTrue(p.delete())
            assertTrue(p.mkdir())
            val thrown = runCatching { EvoApprovalTxn.audit(EvoLedger(root)) }.exceptionOrNull()
            assertTrue("审计真抛异常（非静默空账）：$thrown", thrown is EvoLedgerReadException)
            f.store.refresh()
            assertNotFinalized(f.store.state.value, id)
            assertTrue(p.delete())
            p.writeText(goodLines.joinToString("\n") + "\n", Charsets.UTF_8)
            assertEquals(listOf(id), EvoStartupRecovery.recoverAt(root, now + 2)!!.recovered)
            f.store.refresh()
            val ui = f.store.state.value
            assertTrue("故障解除且审计干净后才翻终态：${ui.note}", ui.note.orEmpty().contains("恢复完成"))
            assertTrue(ui.pendingRecovery.isEmpty())
        }
    }
}
