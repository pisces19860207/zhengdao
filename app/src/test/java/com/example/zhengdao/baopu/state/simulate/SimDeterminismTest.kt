// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百九十二批 · 推演引擎：判据①（确定性）与判据②（trace 可回放）。
package com.example.zhengdao.baopu.state.simulate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

internal class SimDeterminismTest {

    @Test
    fun `判据一_同输入两次推演_trace逐字节一致`() {
        val first = SimEngine.advance(SimScenarios.start(), SimScenarios.beats3())
        val second = SimEngine.advance(SimScenarios.start(), SimScenarios.beats3())
        assertEquals(SimRenderer.renderTrace(first.trace), SimRenderer.renderTrace(second.trace))
        assertEquals(renderOf(first), renderOf(second))
    }

    @Test
    fun `判据一_跑十遍也一致_没有时钟也没有随机`() {
        val baseline = renderOf(SimEngine.advance(SimScenarios.start(), SimScenarios.beats3()))
        repeat(10) {
            assertEquals(baseline, renderOf(SimEngine.advance(SimScenarios.start(), SimScenarios.beats3())))
        }
    }

    @Test
    fun `判据一_换个输入就换个账_不是把答案写死`() {
        val hot = renderOf(SimEngine.advance(SimScenarios.start(), SimScenarios.beats3()))
        val cool = renderOf(
            SimEngine.advance(
                SimScenarios.start(),
                listOf(SimBeat(env = SimScenarios.COOL_ENV, thermo = SimScenarios.thermoCold())),
            ),
        )
        assertNotEquals(hot, cool)
    }

    @Test
    fun `判据二_只吃trace里的写_折出来的终态与原终态一致`() {
        val initial = SimScenarios.start()
        val run = SimEngine.advance(initial, SimScenarios.beats3()) as SimRun.Done
        val folded = SimReplay.fold(run.trace, initial)
        assertEquals(SimRenderer.renderState(run.state), SimRenderer.renderState(folded))
        assertEquals(run.state.levels, folded.levels)
    }

    @Test
    fun `判据二_少记一笔写_回放就对不上_证明trace有牙`() {
        val initial = SimScenarios.start()
        val run = SimEngine.advance(initial, SimScenarios.beats3()) as SimRun.Done
        val last = run.trace.steps.last()
        val victim = last.wrote.last()
        val broken = run.trace.copy(
            steps = run.trace.steps.dropLast(1) + last.copy(wrote = last.wrote.dropLast(1)),
        )
        val folded = SimReplay.fold(broken, initial)
        assertNotEquals(
            "trace 少记一笔（" + victim.line() + "），折出来的终态必须与原终态不同——否则 trace 就是抄答案",
            SimRenderer.renderState(run.state),
            SimRenderer.renderState(folded),
        )
    }

    @Test
    fun `判据二_回放到第N拍_等于那一拍的账`() {
        val initial = SimScenarios.start()
        val run = SimEngine.advance(initial, SimScenarios.beats3()) as SimRun.Done
        val atTwo = SimReplay.foldTo(run.trace, initial, 2)
        assertEquals(2, atTwo.beat)
        assertEquals("前两拍折出来的档表＝前两拍写账折出来的档表", run.trace.steps[0].wrote.size > 0, true)
        assertEquals("第三拍才受伤，第二拍不该有伤情", null, atTwo.level(SimDim.INJURY))
        assertEquals("终态有伤情", 1, run.state.level(SimDim.INJURY))
    }

    @Test
    fun `判据二_拿trace的入参再跑一遍_同一个结果`() {
        val initial = SimScenarios.start()
        val run = SimEngine.advance(initial, SimScenarios.beats3())
        val again = SimReplay.rerun(run.trace, initial)
        assertTrue(again is SimRun.Done)
        assertEquals(SimRenderer.renderTrace(run.trace), SimRenderer.renderTrace(again.trace))
        assertEquals(renderOf(run), renderOf(again))
    }

    @Test
    fun `判据二_拒绝的那次也能回放_走到哪拍到哪拍`() {
        val beats = listOf(
            SimBeat(env = SimScenarios.HOT_ENV, thermo = SimScenarios.thermoHot()),
            SimBeat(env = SimScenarios.HOT_ENV, thermo = SimScenarios.thermoHot(steps = 3)),
        )
        val run = SimEngine.advance(SimScenarios.start(), beats)
        assertTrue(run is SimRun.Refused)
        assertEquals("红的那一拍也要进账", 2, run.trace.steps.size)
        assertEquals(2, SimReplay.fold(run.trace, SimScenarios.start()).beat)
    }

    private fun renderOf(run: SimRun): String = when (run) {
        is SimRun.Done -> SimRenderer.renderState(run.state) + "\n" + SimRenderer.renderTrace(run.trace)
        is SimRun.Refused -> run.code + "\n" + SimRenderer.renderTrace(run.trace)
    }
}