// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.baopu.body.ColorDepth
import com.example.zhengdao.baopu.body.ExternalPressure
import com.example.zhengdao.baopu.body.FabricVisibilityVerdict
import com.example.zhengdao.baopu.body.FabricVisibilityWire
import com.example.zhengdao.baopu.body.SilhouettePosture
import com.example.zhengdao.baopu.body.SilhouetteState
import com.example.zhengdao.baopu.worldmodel.WorldModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1519 · 687：FabricVisibilityWire 真接世界模型/推演步的行为测试（正例/负例/缺省）。 */
class FabricVisibilitySourceTest {

    private val stand = FabricSceneInput("12oz牛仔", SilhouettePosture.STAND)

    private fun surfaceNote(beat: SimBeat): String {
        val done = SimEngine.advance(SceneState.start(), listOf(beat)) as SimRun.Done
        return done.trace.steps.single().stages.first { it.part == SURFACE_STAGE }.note
    }

    @Test
    fun 正例_Wire同源分档与来源标签进推演() {
        val direct = FabricVisibilityWire.grade(
            FabricVisibilityWire.FIXTURE, stand.fabricName, stand.posture,
            stand.pressure, stand.colorDepth, stand.wetFilm, stand.beatsElapsed,
        )
        val fromFacade = WorldModel.fabricVisibility(stand)
        assertEquals(direct, fromFacade)
        val table = (fromFacade as FabricVisibilityVerdict.Graded).table
        assertEquals(5, table.zones.size)
        assertEquals(direct.sentence, FabricVisibilitySource.line(stand).substringAfterLast("｜"))
        assertTrue("扩展属性来源标 ○ 设定", FabricVisibilitySource.line(stand).contains("来源=○ 设定"))

        val note = surfaceNote(SimBeat(fabric = stand))
        assertTrue("⑥ 段须真消费 687：${note}", note.contains("687 布料可见度｜来源=○ 设定｜" + table.summary))
    }

    @Test
    fun 正例_姿态与压迫真改分档_不覆写687阈值() {
        val sit = stand.copy(posture = SilhouettePosture.SIT)
        val pressed = stand.copy(pressure = ExternalPressure.HAND)
        val base = WorldModel.fabricVisibility(stand) as FabricVisibilityVerdict.Graded
        val changed = WorldModel.fabricVisibility(sit) as FabricVisibilityVerdict.Graded
        val hand = WorldModel.fabricVisibility(pressed) as FabricVisibilityVerdict.Graded
        assertNotEquals("换姿态总述必须变", base.sentence, changed.sentence)
        assertNotEquals("手压 H 档必须变", base.table.zones, hand.table.zones)
        assertEquals("同输入逐位一致", WorldModel.fabricVisibility(stand), base)
    }

    @Test
    fun 负例_表外面料走687原生拒绝_不猜正常档() {
        val unknown = stand.copy(fabricName = "不存在的尼龙")
        val verdict = WorldModel.fabricVisibility(unknown)
        assertTrue("须为 Refused", verdict is FabricVisibilityVerdict.Refused)
        assertEquals(SilhouetteState.REFUSED_NO_FABRIC, verdict!!.state)
        assertEquals("与 Wire 直接判读一致", FabricVisibilityWire.grade(
            FabricVisibilityWire.FIXTURE, unknown.fabricName, unknown.posture,
        ), verdict)
        val note = surfaceNote(SimBeat(fabric = unknown))
        assertTrue("拒绝口径须进推演：${note}", note.contains("来源=表外拒绝｜" + verdict.sentence))
    }

    @Test
    fun 缺省_未给面料姿态即absent_不补默认档() {
        assertNull("门面缺输入返 null（absent）", WorldModel.fabricVisibility(null))
        assertEquals("", FabricVisibilitySource.line(null))
        assertEquals("", surfaceNote(SimBeat()))
    }

    private companion object {
        const val SURFACE_STAGE = "827/883/728/929/658/1072 体表与整体状态推进"
    }
}
