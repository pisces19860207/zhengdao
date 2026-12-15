// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百九十二批 · 推演引擎：判据③（冲突必须报，不许静默取一）。
//
// 三条正例（真撞、同档不算撞、跨拍不算撞）＋ 三条反例（谁都不许把冲突悄悄吞掉）。
package com.example.zhengdao.baopu.state.simulate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

internal class SimConflictTest {

    @Test
    fun `判据三_热天说更垂_挤压说压扁_同一拍必须报冲突`() {
        val beats = listOf(SimBeat(thermo = SimScenarios.thermoHot(), pose = SimScenarios.poseWithCompression()))
        val refused = refusedOf(SimEngine.advance(SceneState.start(), beats))
        assertEquals(SimCodes.CONFLICT, refused.code)
        val conflict = refused.trace.conflicts.single()
        assertEquals(SimDim.SHAPE_EXTENT, conflict.dim)
        assertEquals("730", conflict.first)
        assertEquals("727", conflict.second)
        assertTrue("两边的档必须真的不同", conflict.firstLevel != conflict.secondLevel)
    }

    @Test
    fun `判据三_冲突时不出终态_也不落一半的账`() {
        val beats = listOf(SimBeat(thermo = SimScenarios.thermoHot(), pose = SimScenarios.poseWithCompression()))
        val refused = refusedOf(SimEngine.advance(SceneState.start(), beats))
        val step = refused.trace.steps.single()
        assertEquals("冲突的那笔不许落进档表", 1, step.conflicts.size)
        assertEquals("同维只留第一笔（730 的 2），727 的 0 不落", 1, step.wrote.count { it.dim == SimDim.SHAPE_EXTENT })
        assertEquals(2, step.wrote.first { it.dim == SimDim.SHAPE_EXTENT }.level)
    }

    @Test
    fun `判据三_两个部件给同一档_算一致不算冲突`() {
        // 冷天 730 把垂度压到 0；同一拍挤压 727 也落 0 —— 同档，必须放行。
        val beats = listOf(SimBeat(thermo = SimScenarios.thermoCold(), pose = SimScenarios.poseWithCompression()))
        val done = doneOf(SimEngine.advance(SceneState.start(), beats))
        val step = done.trace.steps.single()
        assertEquals(0, step.conflicts.size)
        assertTrue("一致要记账（否则看不出两条来路对上了）", step.agreements >= 1)
        assertEquals(0, done.state.level(SimDim.SHAPE_EXTENT))
    }

    @Test
    fun `判据三_跨拍不算冲突_上一拍的档这一拍变是正常的推进`() {
        val beats = listOf(
            SimBeat(thermo = SimScenarios.thermoHot()),
            SimBeat(thermo = SimScenarios.thermoCold()),
        )
        val done = doneOf(SimEngine.advance(SceneState.start(), beats))
        assertEquals("0 冲突", 0, done.trace.conflicts.size)
        assertEquals("第二拍落到冷档", 0, done.state.level(SimDim.SHAPE_EXTENT))
    }

    @Test
    fun `判据三_725的姿态档与835的步态后果撞车_也报冲突`() {
        val beats = listOf(
            SimBeat(events = listOf(SimScenarios.strikeEvent())),
            SimBeat(pose = SimScenarios.poseJointCom(), events = listOf(SimScenarios.gaitEvent(joint = 4))),
        )
        val refused = refusedOf(SimEngine.advance(SceneState.start(), beats))
        assertEquals(SimCodes.CONFLICT, refused.code)
        val conflict = refused.trace.conflicts.single()
        assertEquals(SimDim.JOINT_ANGLE, conflict.dim)
        assertEquals("725", conflict.first)
        assertEquals("835", conflict.second)
        assertTrue("重心两边同档，只该记一致、不该跟着红", refused.trace.steps[1].agreements >= 1)
        assertEquals("冲突只一条", 1, refused.trace.conflicts.size)
    }

    @Test
    fun `判据三_拒绝理由要点名哪一维与哪两条来路`() {
        val beats = listOf(SimBeat(thermo = SimScenarios.thermoHot(), pose = SimScenarios.poseWithCompression()))
        val refused = refusedOf(SimEngine.advance(SceneState.start(), beats))
        assertTrue("要点名是哪一维撞了", refused.detail.contains(SimDim.SHAPE_EXTENT.label))
        assertTrue("要点名两条来路", refused.detail.contains("先由") && refused.detail.contains("又由"))
    }
}