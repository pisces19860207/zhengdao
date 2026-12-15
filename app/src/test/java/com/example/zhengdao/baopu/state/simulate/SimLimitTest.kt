// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百九十二批 · 推演引擎：判据④（步数上限 6，超了明确拒绝）与步长固定。
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.baopu.state.thermo.ThermoClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

internal class SimLimitTest {

    @Test
    fun `判据四_上限就是六拍_与730同一读数`() {
        assertEquals(6, SimClock.MAX_STEPS)
        assertEquals("与 730 的 ThermoClock 同一读数", ThermoClock.MAX_STEPS, SimClock.MAX_STEPS)
    }

    @Test
    fun `判据四_正好六拍可以走`() {
        val done = doneOf(SimEngine.advance(SceneState.start(), List(6) { SimBeat() }))
        assertEquals(6, done.trace.steps.size)
        assertEquals(6, done.state.beat)
    }

    @Test
    fun `判据四_七拍被拒绝_不是截断成六拍`() {
        val refused = refusedOf(SimEngine.advance(SceneState.start(), List(7) { SimBeat() }))
        assertEquals(SimCodes.STEP_LIMIT, refused.code)
        assertEquals("拒绝时一拍都不该走", 0, refused.trace.steps.size)
        assertTrue(refused.detail.contains("7"))
        assertTrue(refused.detail.contains("6"))
    }

    @Test
    fun `判据四_想把上限调大_连门都进不去`() {
        val refused = refusedOf(SimEngine.advance(SceneState.start(), List(2) { SimBeat() }, maxSteps = 7))
        assertEquals(SimCodes.STEP_CAP, refused.code)
    }

    @Test
    fun `判据四_调用方能把上限往小调_但不能超`() {
        val tight = refusedOf(SimEngine.advance(SceneState.start(), List(4) { SimBeat() }, maxSteps = 3))
        assertEquals(SimCodes.STEP_LIMIT, tight.code)

        val loose = doneOf(SimEngine.advance(SceneState.start(), List(3) { SimBeat() }, maxSteps = 3))
        assertEquals(3, loose.trace.steps.size)
    }

    @Test
    fun `判据四_零拍也是拒绝_推演口不空转`() {
        val refused = refusedOf(SimEngine.advance(SceneState.start(), emptyList()))
        assertEquals(SimCodes.NO_BEAT, refused.code)
    }

    @Test
    fun `步长固定_730的入参不是一拍就当场拒绝`() {
        val refused = refusedOf(
            SimEngine.advance(SceneState.start(), listOf(SimBeat(thermo = SimScenarios.thermoHot(steps = 3)))),
        )
        assertEquals(SimCodes.STEP_SIZE, refused.code)
        assertTrue(refused.detail.contains("steps=3"))
    }

    @Test
    fun `步长固定_引擎不替调用方把六拍拆成六次一拍`() {
        val refused = refusedOf(
            SimEngine.advance(SceneState.start(), listOf(SimBeat(thermo = SimScenarios.thermoHot(steps = 6)))),
        )
        assertEquals("拒绝，而不是悄悄拆成六拍", SimCodes.STEP_SIZE, refused.code)
    }

    @Test
    fun `拒绝也有账_红在哪一拍要看得见`() {
        val beats = listOf(
            SimBeat(thermo = SimScenarios.thermoHot()),
            SimBeat(thermo = SimScenarios.thermoHot(steps = 2)),
        )
        val refused = refusedOf(SimEngine.advance(SceneState.start(), beats))
        assertEquals("第二拍也进了账", 2, refused.trace.steps.size)
        assertEquals(StageStatus.BLOCKED, refused.trace.steps[1].stages.first { it.part == "730 温湿提睾" }.status)
        assertEquals("第一拍是好的", StageStatus.RAN, refused.trace.steps[0].stages.first { it.part == "730 温湿提睾" }.status)
    }
}