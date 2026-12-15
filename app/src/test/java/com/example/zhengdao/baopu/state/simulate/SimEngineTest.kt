// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百九十二批 · 推演引擎：正例（推演口真的把六步串起来了）。
package com.example.zhengdao.baopu.state.simulate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class SimEngineTest {

    @Test
    fun `推演口_三拍走完_返回终态与逐拍账`() {
        val run = SimEngine.advance(SimScenarios.start(), SimScenarios.beats3())
        assertTrue(run is SimRun.Done)
        val done = run as SimRun.Done
        assertEquals(SimCodes.OK, done.trace.code)
        assertEquals(3, done.trace.steps.size)
        assertEquals(3, done.state.beat)
        assertEquals(listOf(1, 2, 3), done.trace.steps.map { it.beat })
    }

    @Test
    fun `每拍落九个阶段_顺序与调度表一致`() {
        val done = SimEngine.advance(SimScenarios.start(), SimScenarios.beats3()) as SimRun.Done
        val first = done.trace.steps.first()
        assertEquals(
            listOf(
                "657 环境", "730 温湿提睾", "806 体表水流", "780 三液", "655/686/727 姿态受力",
                "810/926/731/734/1009 阴茎状态", "827/883/728/929/658/1072 体表与整体状态推进",
                "835 因果链", "825 跨场结转",
            ),
            first.stages.map { it.part },
        )
        // 八段（③ 是两件：806 与 780）＝ 九行；1347 补第⑤段，1357 补第⑥段体表与整体状态。
        assertEquals(9, first.stages.size)
    }

    @Test
    fun `第一拍_657与730与780与806与727都真调过`() {
        val done = SimEngine.advance(SimScenarios.start(), SimScenarios.beats3()) as SimRun.Done
        val stages = done.trace.steps.first().stages
        listOf("657 环境", "730 温湿提睾", "806 体表水流", "780 三液", "655/686/727 姿态受力").forEach { part ->
            val stage = stages.first { it.part == part }
            assertEquals("$part 应当真调过", StageStatus.RAN, stage.status)
            assertTrue("$part 的读数不该是空的", stage.read.isNotBlank())
        }
    }

    @Test
    fun `档表_第一拍就把657的四档与730的六档落到状态上`() {
        val done = SimEngine.advance(SimScenarios.start(), SimScenarios.beats3()) as SimRun.Done
        val state = done.state
        assertNotNull("657 的产汗档必须落", state.level(SimDim.ENV_SWEAT))
        assertNotNull("657 的体感档必须落", state.level(SimDim.SENSE_FEEL))
        assertNotNull("730 的垂度档必须落", state.level(SimDim.SHAPE_EXTENT))
        assertNotNull("730 的提睾档必须落", state.level(SimDim.CREMASTERIC))
        assertNotNull("727 的伤情档必须落", state.level(SimDim.INJURY))
        assertNotNull("686 的接触档必须落", state.level(SimDim.CONTACT))
        assertNotNull("901 的出口档必须落", state.level(SimDim.POSE_GATE))
        assertEquals("901 的三态之一：通过", 0, state.level(SimDim.POSE_GATE))
    }

    @Test
    fun `状态槽_657的投影与780的体都带着走_下一拍能接着推`() {
        val done = SimEngine.advance(SimScenarios.start(), SimScenarios.beats3()) as SimRun.Done
        assertNotNull("环境槽必须有值", done.state.env)
        assertNotNull("温湿槽必须有值", done.state.thermo)
        assertNotNull("液体槽必须有值（第一拍就调了 780）", done.state.fluid)
        assertNotNull("姿态槽必须有值", done.state.pose)
        assertEquals("事件进了日志", 1, done.state.log.events.size)
    }

    @Test
    fun `缺输入的一拍_记跳过而不是造零`() {
        val beats = listOf(SimBeat())
        val done = SimEngine.advance(SimScenarios.start(), beats) as SimRun.Done
        val stages = done.trace.steps.first().stages
        stages.forEach { assertEquals(it.part + " 没输入就该记跳过", StageStatus.SKIPPED, it.status) }
        assertNull("没有 657 输入，产汗档不许出现", done.state.level(SimDim.ENV_SWEAT))
        assertEquals("一拍也算一拍", 1, done.state.beat)
    }

    @Test
    fun `780没有上一拍的体_记前置缺_不拿默认顶`() {
        val beats = listOf(SimBeat(fluid = SimScenarios.fluidDry()))
        val run = SimEngine.advance(SceneState.start(), beats) as SimRun.Done
        val stage = run.trace.steps.first().stages.first { it.part == "780 三液" }
        assertEquals(StageStatus.ABSENT, stage.status)
        assertNull("没推出来的档不许出现", run.state.level(SimDim.FLUID_VOLUME))
    }

    @Test
    fun `835只写变了的维_与上一拍同值时不谎报写入`() {
        val beats = listOf(
            SimBeat(events = listOf(SimScenarios.strikeEvent())),
            SimBeat(events = emptyList()),
        )
        val done = SimEngine.advance(SceneState.start(), beats) as SimRun.Done
        val second = done.trace.steps[1].stages.first { it.part == "835 因果链" }
        assertEquals("第二拍没有新事件，投影不变 ⇒ 不写", 0, second.wrote.size)
        assertEquals("第二拍日志还在（累计一条）", 1, done.state.log.events.size)
    }

    @Test
    fun `拍号连续_起点不是零拍时也接着往上数`() {
        val start = SimScenarios.start().copy(beat = 4)
        val run = SimEngine.advance(start, listOf(SimBeat(), SimBeat())) as SimRun.Done
        assertEquals(listOf(5, 6), run.trace.steps.map { it.beat })
        assertEquals(6, run.state.beat)
    }

    @Test
    fun `三拍一共调了十二次部件_每拍都有真调`() {
        val done = SimEngine.advance(SimScenarios.start(), SimScenarios.beats3()) as SimRun.Done
        assertTrue(done.trace.ok)
        // 第 1 拍 5 件（657/730/806/780/727）；第 2 拍 4 件（657/730/780/727，806 这一拍没给 claim）；
        // 第 3 拍 3 件（657/730/835，这一拍只有环境与事件）。
        assertEquals(12, done.trace.calledTotal())
    }
}
