// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十七批 · CONFLICT_SURFACE_MIN 死参数修复：生效值真接上浮判定（R2/R3）＋门面可达。
package com.example.zhengdao.baopu.loop.evo

import com.example.zhengdao.baopu.loop.EscalationThreshold
import com.example.zhengdao.baopu.loop.LoopEscalation
import com.example.zhengdao.baopu.loop.LoopTally
import com.example.zhengdao.baopu.state.simulate.SimStep
import com.example.zhengdao.baopu.worldmodel.WorldModel
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

internal class ConflictSurfaceMinTest {

    private val dirs = mutableListOf<File>()
    private fun ws(): File = Files.createTempDirectory("evo-cmin-").toFile().also { dirs += it }

    @After
    fun cleanup() {
        dirs.forEach { runCatching { it.deleteRecursively() } }
    }

    /** 走完整提案→双审→人批链路改一档：grade 0=1 条，1=2 条，2=3 条（一次只改一档是硬闸）。 */
    private fun approveTo(root: File, id: String, fromGrade: Int, toGrade: Int, nowMs: Long) {
        val ce = EvoCounterexample("ce-c", "边界：1 条未消解冲突", "档1 上浮；档2/3 不上浮")
        val p = EvoFixtures.proposal(
            id = id,
            changes = listOf(ParamChange(EvoParamKey.CONFLICT_SURFACE_MIN, fromGrade, toGrade)),
            counterexamples = listOf(ce),
        )
        val r = EvoService.submit(root, p, ChancellorVote.APPROVE, ChancellorVote.APPROVE, listOf(ce.id), nowMs)
        assertEquals("双审都批才进人批", EvoProposalStatus.PENDING_HUMAN, r.status)
        assertTrue(EvoService.approveByUser(root, id, nowMs + 1).approved)
    }

    @Test
    fun `R3_默认档仍是1条_行为与改前一致`() {
        val root = ws()
        assertEquals("没批过取注册表当前档", 1, LoopEscalation.conflictMinOf(root))
        assertEquals(1.0, EvoService.effectiveValue(root, EvoParamKey.CONFLICT_SURFACE_MIN), 1e-9)
        val tally = LoopTally(1, 0, 0)
        assertEquals(listOf(EscalationThreshold.CONFLICT_UNRESOLVED), LoopEscalation.evaluate(tally))
        assertEquals(
            "真接后默认路径输出逐字不变",
            LoopEscalation.evaluate(tally),
            LoopEscalation.evaluate(tally, conflictMin = LoopEscalation.conflictMinOf(root)),
        )
        assertTrue(
            "0 条冲突不上浮",
            LoopEscalation.evaluate(LoopTally(0, 0, 0), conflictMin = LoopEscalation.conflictMinOf(root)).isEmpty(),
        )
    }

    @Test
    fun `R2_生效档2时一条冲突不上浮两条才上浮`() {
        val root = ws()
        approveTo(root, "p-cmin-2", 0, 1, 1_000L)
        assertEquals(2, LoopEscalation.conflictMinOf(root))
        assertEquals(2.0, EvoService.effectiveValue(root, EvoParamKey.CONFLICT_SURFACE_MIN), 1e-9)
        val min = LoopEscalation.conflictMinOf(root)
        assertTrue("档2：1 条不上浮", LoopEscalation.evaluate(LoopTally(1, 0, 0), conflictMin = min).isEmpty())
        assertEquals(
            listOf(EscalationThreshold.CONFLICT_UNRESOLVED),
            LoopEscalation.evaluate(LoopTally(2, 0, 0), conflictMin = min),
        )
    }

    @Test
    fun `R2_生效档3时两条冲突也不上浮三条才上浮`() {
        val root = ws()
        approveTo(root, "p-cmin-3a", 0, 1, 2_000L)
        approveTo(root, "p-cmin-3b", 1, 2, 3_000L)
        assertEquals(3, LoopEscalation.conflictMinOf(root))
        val min = LoopEscalation.conflictMinOf(root)
        assertTrue("档3：2 条不上浮", LoopEscalation.evaluate(LoopTally(2, 0, 0), conflictMin = min).isEmpty())
        assertEquals(
            listOf(EscalationThreshold.CONFLICT_UNRESOLVED),
            LoopEscalation.evaluate(LoopTally(3, 0, 0), conflictMin = min),
        )
    }

    @Test
    fun `门面与SimStep都可读生效档_缺路径回默认`() {
        val root = ws()
        approveTo(root, "p-cmin-wire", 0, 1, 4_000L)
        val path = root.absolutePath
        assertEquals(2, SimStep.conflictSurfaceMin(path))
        assertEquals("门面与 SimStep 同一份读数", SimStep.conflictSurfaceMin(path), WorldModel.conflictSurfaceMin(path))
        assertEquals(1, SimStep.conflictSurfaceMin(null))
        assertEquals(1, WorldModel.conflictSurfaceMin(null))
        assertEquals(1, WorldModel.conflictSurfaceMin(""))
    }
}
