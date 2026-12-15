// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百九十二批 · 推演引擎：⑥ 跨场结转（825）在引擎里的五个下场。
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.baopu.state.carryover.JumpTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class SimCarryoverTest {

    @Test
    fun `825_引擎替它推一格_十项都往后走`() {
        val start = SceneState.start(carry = SimScenarios.carryBefore())
        val beats = listOf(SimBeat(carry = CarryoverBeat(tier = JumpTier.HOURS)))
        val done = doneOf(SimEngine.advance(start, beats))
        val stage = done.trace.steps.single().stages.first { it.part == "825 跨场结转" }
        assertEquals(StageStatus.RAN, stage.status)
        assertTrue("要写明这是引擎推进的一格", stage.read.contains("引擎推进"))
        assertNotNull(done.state.carry)
    }

    @Test
    fun `825_外来清单合法_复核放行并承到下一拍`() {
        val start = SceneState.start(carry = SimScenarios.carryBefore())
        val done = doneOf(SimEngine.advance(start, listOf(SimScenarios.overnightBeat(SimScenarios.carryKept()))))
        val stage = done.trace.steps.single().stages.first { it.part == "825 跨场结转" }
        assertEquals(StageStatus.RAN, stage.status)
        assertTrue(stage.read.contains("复核外来清单"))
    }

    @Test
    fun `825_睡一夜伤口凭空没了_判红并拒绝整拍`() {
        val start = SceneState.start(carry = SimScenarios.carryBefore())
        val refused = refusedOf(SimEngine.advance(start, listOf(SimScenarios.overnightBeat(SimScenarios.carryVanished()))))
        assertEquals(SimCodes.PART_RED, refused.code)
        val stage = refused.trace.steps.single().stages.first { it.part == "825 跨场结转" }
        assertEquals(StageStatus.BLOCKED, stage.status)
        assertTrue("要点名是 825 判红", refused.detail.contains("825"))
    }

    @Test
    fun `825_首场没有上一场清单_记前置缺而不是造一张空表`() {
        val done = doneOf(SimEngine.advance(SceneState.start(), listOf(SimScenarios.overnightBeat(SimScenarios.carryKept()))))
        val stage = done.trace.steps.single().stages.first { it.part == "825 跨场结转" }
        assertEquals("首场没有余量可承", StageStatus.ABSENT, stage.status)
    }

    @Test
    fun `825_没跨场就不调_记跳过`() {
        val done = doneOf(SimEngine.advance(SceneState.start(), listOf(SimBeat())))
        val stage = done.trace.steps.single().stages.first { it.part == "825 跨场结转" }
        assertEquals(StageStatus.SKIPPED, stage.status)
    }
}