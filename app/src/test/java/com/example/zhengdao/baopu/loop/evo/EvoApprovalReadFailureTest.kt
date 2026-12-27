// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百一十一批 · 审批账读取失败不得伪装空账（故障注入＋重试恢复＋回归）：
// R1 空账 Success 与读失败 ReadFailed / 坏行 Malformed 有类型和 UI 区分；
// R2 文件存在但读不出来、坏 JSON／截断行、UI 不画 0 条、故障解除后重试恢复；
// R3 1510 审批中间态与 1469 审批链不回归。
package com.example.zhengdao.baopu.loop.evo

import com.example.zhengdao.baopu.state.simulate.SimStep
import com.example.zhengdao.baopu.worldmodel.WorldModel
import java.io.File
import java.nio.file.Files
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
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

internal class EvoApprovalReadFailureTest {

    private val dirs = mutableListOf<File>()
    private val now = 1_700_000_000_000L

    private fun ws(): File = Files.createTempDirectory("evo-1511-").toFile().also { dirs += it }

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

    /** 真 I/O 故障注入：用同名目录顶替提案账，读字节必抛 IOException（跨平台稳定）。 */
    private fun breakProposals(root: File): File {
        val p = EvoLedger(root).file(EvoFiles.PROPOSALS)
        assertTrue("提案账应存在", p.isFile)
        assertTrue(p.delete())
        assertTrue(p.mkdir())
        return p
    }

    private fun assertNotDisplayedAsEmpty(line: String) {
        assertFalse("读失败不得显示「无待批」：$line", line.contains("无待批"))
        assertFalse("读失败不得显示「待批 0」：$line", line.contains("待批 0"))
        assertFalse("读失败不是无工作区 absent：$line", line.contains("absent"))
        assertTrue("必须给出可重试错误：$line", line.contains("可重试"))
    }

    @Test
    fun `R1_账本不存在_空账Success且门面与UI都是无待批`() {
        val root = ws()
        val ledger = EvoLedger(root)
        assertTrue("账本文件不存在", !ledger.file(EvoFiles.PROPOSALS).exists())
        val lines = ledger.readLinesResult(EvoFiles.PROPOSALS)
        assertTrue(lines is EvoReadResult.Success && lines.data.isEmpty())
        val proposals = ledger.proposalsResult()
        assertTrue(proposals is EvoReadResult.Success && proposals.data.isEmpty())
        val pending = EvoApprovalUi.pending(root)
        assertTrue(pending is EvoReadResult.Success && pending.data.isEmpty())
        val line = EvoApprovalUi.pendingLine(root.path)
        assertTrue("空账才允许显示无待批：$line", line.contains("待批 0｜无待批"))
        assertEquals(SimStep.evoPendingApprovalsLine(root.path), WorldModel.evoPendingApprovals(root.path))

        val store = EvoApprovalStore(root)
        store.refresh()
        assertNull("空账不得有读取错误", store.state.value.readFailure)
        assertTrue(store.state.value.cards.isEmpty())
    }

    @Test
    fun `R1_文件存在但读失败_ReadFailed且UI不画0条`() {
        val root = ws()
        submitOk(root, "p-1511-io")
        val goodLine = EvoLedger(root).file(EvoFiles.PROPOSALS).readLines(Charsets.UTF_8).single()
        val blocked = breakProposals(root)

        val raw = EvoLedger(root).readLinesResult(EvoFiles.PROPOSALS)
        assertTrue("读盘 I/O 失败必须 ReadFailed", raw is EvoReadResult.ReadFailed)
        assertEquals(EvoFiles.PROPOSALS, (raw as EvoReadResult.ReadFailed).file)

        val proposals = EvoLedger(root).proposalsResult()
        assertTrue("提案账读失败必须 ReadFailed，不得空账", proposals is EvoReadResult.ReadFailed)
        val pending = EvoApprovalUi.pending(root)
        assertTrue("pending() 必须把 ReadFailed 传上去", pending is EvoReadResult.ReadFailed)
        assertTrue((pending as EvoReadResult.Failure<*>).uiText.contains("可重试"))

        val line = EvoApprovalUi.pendingLine(root.path)
        assertNotDisplayedAsEmpty(line)
        assertTrue("门面行须指出读失败：$line", line.contains("读取失败"))
        assertEquals(SimStep.evoPendingApprovalsLine(root.path), WorldModel.evoPendingApprovals(root.path))

        val store = EvoApprovalStore(root)
        store.refresh()
        val failure = store.state.value.readFailure
        assertTrue("UI 状态须带可重试错误", failure is EvoReadResult.ReadFailed)
        assertTrue(failure!!.uiText.contains("可重试"))
        assertTrue("读失败时不得展示待批卡", store.state.value.cards.isEmpty())

        assertTrue("解除故障", blocked.delete())
        EvoLedger(root).file(EvoFiles.PROPOSALS).writeText(goodLine + "\n", Charsets.UTF_8)
        store.refresh()
        assertNull("恢复后须清读取错误", store.state.value.readFailure)
        assertEquals(listOf("p-1511-io"), store.state.value.cards.map { it.id })
    }

    @Test
    fun `R2_读盘闸故障注入与重试可恢复`() = runBlocking {
        val root = ws()
        submitOk(root, "p-1511-gate")
        val broken = AtomicBoolean(true)
        val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "evo-1511-io") }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val ledger = EvoLedger(root, readGate = { name ->
                if (name == EvoFiles.PROPOSALS && broken.get()) false else true
            })
        val raw = ledger.readLinesResult(EvoFiles.PROPOSALS)
        assertTrue("读盘闸拒绝 ⇒ ReadFailed", raw is EvoReadResult.ReadFailed)
        assertTrue((raw as EvoReadResult.ReadFailed).error.contains("读盘闸"))
        val throwing = EvoLedger(root, readGate = { throw java.io.IOException("模拟磁盘读异常") })
        val ioFail = throwing.proposalsResult()
        assertTrue("真实 IOException 必须进 catch ⇒ ReadFailed", ioFail is EvoReadResult.ReadFailed)
        assertTrue("异常信息须透出：${(ioFail as EvoReadResult.Failure<*>).uiText}",
            ioFail.error.contains("IOException") && ioFail.error.contains("模拟磁盘读异常"))
        broken.set(false)
            assertTrue("闸关闭后恢复 Success", ledger.proposalsResult() is EvoReadResult.Success)
            broken.set(true)

            val store = EvoApprovalStore(
                root,
                read = { if (broken.get()) EvoReadResult.ReadFailed(EvoFiles.PROPOSALS, "读盘闸模拟失败") else EvoApprovalUi.pending(it) },
                io = executor.asCoroutineDispatcher(),
            )
            store.refresh()
            assertTrue(store.state.value.readFailure is EvoReadResult.ReadFailed)
            assertTrue(store.state.value.cards.isEmpty())

            broken.set(false)
            store.retryRead(scope)
            val recovered = withTimeout(5_000) { store.state.first { it.readFailure == null && it.cards.size == 1 } }
            assertEquals("p-1511-gate", recovered.cards.single().id)
        } finally {
            broken.set(false)
            scope.cancel()
            executor.shutdownNow()
        }
    }

    @Test
    fun `R2_坏JSON与部分行_明确Malformed不静默当无待批`() {
        val root = ws()
        submitOk(root, "p-1511-good")
        val f = EvoLedger(root).file(EvoFiles.PROPOSALS)
        val good = f.readLines(Charsets.UTF_8).single()
        // 一条合法行 + 一条坏 JSON + 一条截断行：绝不能只吃合法行画成 1 条，更不能画成 0 条
        f.writeText(listOf(good, "{\"id\":\"broken\"", "{\"id\":\"cut\",").joinToString("\n") + "\n", Charsets.UTF_8)

        val proposals = EvoLedger(root).proposalsResult()
        assertTrue("坏行必须 Malformed", proposals is EvoReadResult.Malformed)
        assertEquals(2, (proposals as EvoReadResult.Malformed).badLines)
        val pending = EvoApprovalUi.pending(root)
        assertTrue("pending() 必须传 Malformed", pending is EvoReadResult.Malformed)
        val line = EvoApprovalUi.pendingLine(root.path)
        assertNotDisplayedAsEmpty(line)
        assertTrue("门面行须指出格式异常：$line", line.contains("格式异常"))
        assertTrue("须给出坏行计数：$line", line.contains("2 行"))

        val store = EvoApprovalStore(root)
        store.refresh()
        assertTrue("UI 须收到 Malformed", store.state.value.readFailure is EvoReadResult.Malformed)
        assertTrue("部分行不得画成合法待批卡", store.state.value.cards.isEmpty())
    }

    @Test
    fun `R2_UI不把失败画成0条且重试恢复后显示真卡片`() {
        val panel = src("app/src/main/java/com/example/zhengdao/ui/baopu/EvoApprovalPanel.kt")
        val center = src("app/src/main/java/com/example/zhengdao/ui/baopu/DecisionCenterScreen.kt")
        assertTrue("失败态必须显示错误文案", panel.contains("failure.uiText"))
        assertTrue("失败态必须提供重试按钮", panel.contains("store.retryRead(scope)") && panel.contains("重试读取"))
        assertTrue("失败态禁止显示无待批字样", !panel.contains("无待批"))
        assertTrue("页签空态须排除读取失败", center.contains("evoUi.readFailure == null"))

        val root = ws()
        submitOk(root, "p-1511-retry")
        val goodLine = EvoLedger(root).file(EvoFiles.PROPOSALS).readLines(Charsets.UTF_8).single()
        val blocked = breakProposals(root)
        val line = EvoApprovalUi.pendingLine(root.path)
        assertNotDisplayedAsEmpty(line)
        val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "evo-1511-retry-io") }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val store = EvoApprovalStore(root, io = executor.asCoroutineDispatcher())
            store.refresh()
            assertTrue("先进入可重试错误态", store.state.value.readFailure is EvoReadResult.ReadFailed)
            assertFalse("失败态不得有空态标志", store.state.value.readFailure == null && store.state.value.cards.isEmpty())

            assertTrue(blocked.delete())
            EvoLedger(root).file(EvoFiles.PROPOSALS).writeText(goodLine + "\n", Charsets.UTF_8)
            store.retryRead(scope)
            val ok = runBlocking { withTimeout(5_000) { store.state.first { it.readFailure == null && it.cards.size == 1 } } }
            assertEquals("p-1511-retry", ok.cards.single().id)
            assertTrue(EvoApprovalUi.pendingLine(root.path).contains("待批 1"))
        } finally {
            scope.cancel()
            executor.shutdownNow()
        }
    }

    @Test
    fun `R3_1510审批中间态与1469审批链不回归_且读失败不清中间态`() {
        val root = ws()
        val id = "p-1511-1510"
        submitOk(root, id)
        assertEquals(1, (EvoApprovalUi.pending(root) as EvoReadResult.Success).data.size)

        // 1510：提交点已落、生效写失败 ⇒ 中间态，且 store.pendingRecovery 不丢
        val failing = EvoLedger(root, writeGate = { name -> name != EvoFiles.EFFECTIVE })
        val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "evo-1511-1510-io") }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val store = EvoApprovalStore(
                root,
                approveFn = { r, pid, at -> EvoService.approveByUser(r, pid, at, failing) },
                io = executor.asCoroutineDispatcher(),
            )
            assertTrue(store.approveClick(id, scope))
            runBlocking { withTimeout(5_000) { store.state.first { it.busy.isEmpty() && it.note != null } } }
            assertEquals(setOf(id), store.state.value.pendingRecovery)
            assertTrue(store.state.value.note!!.contains(EvoApproveState.DECISION_RECORDED_PENDING_RECOVERY.cn))
            assertTrue(EvoApprovalTxn.audit(EvoLedger(root)).count(EvoTxnDefect.UNSETTLED_APPROVAL) == 1)

            val goodLines = EvoLedger(root).file(EvoFiles.PROPOSALS).readLines(Charsets.UTF_8)
            val blocked = breakProposals(root)
            store.refresh()
            assertTrue("读失败也不能清掉 1510 中间态", store.state.value.readFailure is EvoReadResult.ReadFailed)
            assertEquals(setOf(id), store.state.value.pendingRecovery)

            // 1469 启动恢复补齐，读故障解除后 reconcile 把中间态翻终态
            assertTrue(blocked.delete())
            EvoLedger(root).file(EvoFiles.PROPOSALS).writeText(goodLines.joinToString("\n") + "\n", Charsets.UTF_8)
            val report = EvoStartupRecovery.recoverAt(root, now + 2)
            assertEquals(listOf(id), report!!.recovered)
            assertTrue(report.audit.clean)
            store.refresh()
            assertNull("恢复后错误态清零", store.state.value.readFailure)
            assertTrue("note 翻终态", store.state.value.note!!.contains("恢复完成"))
            assertTrue(store.state.value.pendingRecovery.isEmpty())
            assertEquals(0.25, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
            assertTrue(EvoApprovalTxn.audit(EvoLedger(root)).clean)
        } finally {
            scope.cancel()
            executor.shutdownNow()
        }
    }
}
