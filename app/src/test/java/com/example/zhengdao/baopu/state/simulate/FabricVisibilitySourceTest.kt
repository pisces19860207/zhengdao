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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1519 · 687 + 1532 显式缺席语义：FabricVisibilityWire 真接世界模型/推演步的行为测试。 */
class FabricVisibilitySourceTest {

    /** 测试夹具显式给全六项（不靠输入契约默认值；不代表生产真源）。 */
    private val stand = FabricSceneInput(
        fabricName = "12oz牛仔",
        posture = SilhouettePosture.STAND,
        pressure = ExternalPressure.NONE,
        colorDepth = ColorDepth.MEDIUM,
        wetFilm = 0,
        beatsElapsed = 0,
    )

    private fun surfaceNote(beat: SimBeat): String {
        val done = SimEngine.advance(SceneState.start(), listOf(beat)) as SimRun.Done
        return done.trace.steps.single().stages.first { it.part == SURFACE_STAGE }.note
    }

    /** 仅用于测试对照：显式确认夹具四因素齐全后直呼 687 原生口。 */
    private fun directGrade(input: FabricSceneInput) = FabricVisibilityWire.grade(
        FabricVisibilityWire.FIXTURE, input.fabricName, input.posture,
        requireNotNull(input.pressure), requireNotNull(input.colorDepth),
        requireNotNull(input.wetFilm), requireNotNull(input.beatsElapsed),
    )

    @Test
    fun 正例_Wire同源分档与来源标签进推演() {
        val direct = directGrade(stand)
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
    fun 负例_只给部分因素不静默补NONE_MEDIUM_0() {
        val partials = listOf(
            "pressure" to stand.copy(pressure = null),
            "colorDepth" to stand.copy(colorDepth = null),
            "wetFilm" to stand.copy(wetFilm = null),
            "beatsElapsed" to stand.copy(beatsElapsed = null),
        )
        for ((field, partial) in partials) {
            assertNull("缺 $field 不得产出完整判读", FabricVisibilitySource.verdictOf(partial))
            assertNull("门面缺 $field 须走 absent", WorldModel.fabricVisibility(partial))
            assertEquals("缺 $field 附注须空串", "", FabricVisibilitySource.line(partial))
            assertEquals(listOf(field), FabricVisibilitySource.missingFactors(partial))
            assertFalse("推演不得静默写 687 判定：${field}", surfaceNote(SimBeat(fabric = partial)).contains("687 布料可见度"))
        }
        // 即便其余因素都是非默认档，缺一项仍整条缺席，不猜 beatsElapsed=0。
        val almostFull = stand.copy(
            pressure = ExternalPressure.OBJECT,
            colorDepth = ColorDepth.DARK,
            wetFilm = 3,
            beatsElapsed = null,
        )
        assertNull(WorldModel.fabricVisibility(almostFull))
        assertEquals(listOf("beatsElapsed"), FabricVisibilitySource.missingFactors(almostFull))
        assertEquals("", surfaceNote(SimBeat(fabric = almostFull)))
    }

    @Test
    fun 正例_显式完整输入四因素组合与687既有档不回归() {
        val wetDecayed = stand.copy(pressure = ExternalPressure.HAND, colorDepth = ColorDepth.DARK, wetFilm = 3, beatsElapsed = 2)
        val direct = directGrade(wetDecayed)
        assertEquals(direct, WorldModel.fabricVisibility(wetDecayed))
        val graded = direct as FabricVisibilityVerdict.Graded
        assertEquals("687 湿衰减 3-2=1 不回归", 1, graded.table.wetFilm)
        assertTrue("手压须进 H 变化档", graded.table.zones.any { "手压" in it.heightBand.grade })
        assertTrue("深色不透不回归", graded.table.zones.all { it.sheerTier == com.example.zhengdao.baopu.body.ClothSheerTier.OPAQUE })
        assertTrue("推演附注须真含显式完整判读", surfaceNote(SimBeat(fabric = wetDecayed)).contains(graded.sentence))
    }

    @Test
    fun 缺省_未给面料姿态即absent_不补默认档() {
        assertNull("门面缺输入返 null（absent）", WorldModel.fabricVisibility(null))
        assertEquals("", FabricVisibilitySource.line(null))
        assertEquals(listOf("FabricSceneInput"), FabricVisibilitySource.missingFactors(null))
        assertEquals("", surfaceNote(SimBeat()))
    }

    private companion object {
        const val SURFACE_STAGE = "827/883/728/929/658/1072 体表与整体状态推进"
    }
}
