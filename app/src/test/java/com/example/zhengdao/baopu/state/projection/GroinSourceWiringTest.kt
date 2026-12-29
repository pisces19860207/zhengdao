// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百一十九批 · 875 总装接线的行为测试（正例／负例／缺省＋1514 输出轴隔离）。
package com.example.zhengdao.baopu.state.projection

import com.example.zhengdao.baopu.body.ClothClingTier
import com.example.zhengdao.baopu.body.ClothDrapeTier
import com.example.zhengdao.baopu.body.ClothElasticity
import com.example.zhengdao.baopu.body.ClothSheerTier
import com.example.zhengdao.baopu.body.ClothThickness
import com.example.zhengdao.baopu.body.SilhouetteTier
import com.example.zhengdao.baopu.state.bodytype.AgeTier
import com.example.zhengdao.baopu.state.bodytype.BodyFatTier
import com.example.zhengdao.baopu.state.garment.Tightness
import com.example.zhengdao.baopu.state.prepuce.AreaLevel
import com.example.zhengdao.baopu.state.simulate.SimBeat
import com.example.zhengdao.baopu.state.simulate.SimEngine
import com.example.zhengdao.baopu.state.simulate.SimRun
import com.example.zhengdao.baopu.state.simulate.SimRenderer
import com.example.zhengdao.baopu.state.simulate.SceneState
import com.example.zhengdao.baopu.state.subzone.SubzoneId
import com.example.zhengdao.baopu.worldmodel.WorldModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GroinSourceWiringTest {

    private val surfaceStage = "827/883/728/929/658/1072 体表与整体状态推进"

    private fun <T> known(v: T): GroinField<T> = GroinField.Known(v, "1519 总装测试依据")

    private fun fullEvidence(): GroinEvidence = GroinEvidence(
        bodyShape = known(BodyShapeRef("814", "中等", "814 只读引用")),
        orientation = known(BodyOrientation.FLAT),
        prepuceCover = known(AreaLevel.OVER_HALF),
        scrotContentTier = known(ScrotTier.T2),
        scrotSlackTier = known(ScrotTier.T2),
        groinAsym = known(AsymState.SYMMETRIC),
        groinPants = known(PantsSpec(PantsCut.TIGHT, WaistHeight.MID)),
        groinLayers = known(LayersSpec(LayerCount.DOUBLE, Tightness.REGULAR, Tightness.TIGHT)),
        groinFabric = known(
            FabricSpecRef(
                "针织内裤(棉)", ClothDrapeTier.CLOSE, ClothClingTier.HALF,
                ClothSheerTier.OPAQUE, ClothThickness.THIN, ClothElasticity.ELASTIC,
            ),
        ),
        groinSeam = known(SeamSpec(SeamRoute.CENTER, lifted = true)),
        underwearCover = known(
            UnderwearCover(
                PantsCut.BOXER, WaistHeight.MID, Tightness.REGULAR,
                FabricSpecRef(
                    "针织内裤(棉)", ClothDrapeTier.CLOSE, ClothClingTier.HALF,
                    ClothSheerTier.OPAQUE, ClothThickness.THIN, ClothElasticity.ELASTIC,
                ),
                SeamSpec(SeamRoute.CENTER, lifted = false),
            ),
        ),
        groinState = known(ErectState.HALF),
        groinThermal = known(ThermalTightness.NEUTRAL),
        bodyFat = known(BodyFatTier.MID),
        fatDirection = known(FatDirection.MORE_BULGE),
        groinHair = known(HairDensity.MEDIUM),
        groinAge = known(AgeTier.YOUNG),
        groinObserve = known(ObserveRef(ViewAngle.FRONT, LightAngle.SIDE_LIGHT)),
        pose = known(GroinPose.STAND),
        visibility687 = known(VisibilityRef(SilhouetteTier.VISIBLE, "687 可见度")),
    )

    private fun surfaceNote(beat: SimBeat): String {
        val done = SimEngine.advance(SceneState.start(), listOf(beat)) as SimRun.Done
        return done.trace.steps.single().stages.first { it.part == surfaceStage }.note
    }

    @Test
    fun 正例_775全表真读且875判据经门面进推演() {
        assertEquals(SubzoneId.entries.map { it.code }.toSet(), GroinSource.subzoneCodes())
        val scene = GroinSceneInput(fullEvidence(), "shaftMid")
        val verdict = WorldModel.groinVerdict(scene)
        assertTrue("期望 Graded，实为 $verdict", verdict is GroinVerdict.Graded)
        val direct = GroinChecks.judge(scene.evidence) as GroinVerdict.Graded
        val line = WorldModel.groinLine(scene)
        assertEquals(direct.data.groinBulge.label, line.substringAfter("groinBulge=").substringBefore("｜"))
        assertTrue(line.startsWith(GroinSource.TAG + "｜"))

        val note = surfaceNote(SimBeat(groin = scene))
        assertTrue("⑥ 段 note 须真消费 875：${note}", note.contains(line))
    }

    @Test
    fun 正例_1514两轴引用隔离不混进隆起账() {
        val data = (WorldModel.groinVerdict(GroinSceneInput(fullEvidence(), "corona")) as GroinVerdict.Graded).data
        val line = GroinSource.line(GroinSceneInput(fullEvidence(), "corona"))
        val bulgePart = line.substringAfter("bulge引用=").substringBefore("｜")
        val axisPart = line.substringAfter("axis引用=").substringBefore("｜")
        assertTrue("走向轴变量不许进 bulge 账：$bulgePart",
            listOf("BODY_ORIENT", "BODY_ASYM").none { it in bulgePart })
        assertTrue("走向轴变量须在 axis 账：$axisPart", "BODY_ORIENT" in axisPart && "BODY_ASYM" in axisPart)
        assertTrue("隆起侧状态不许进 axis 账：$axisPart",
            listOf("STATE_ERECT", "STATE_BUILD").none { it in axisPart })
        assertEquals(data.citations, (GroinChecks.judge(fullEvidence()) as GroinVerdict.Graded).data.citations)
    }

    @Test
    fun 负例_775子区码越界与硬判据红都明确输出() {
        val badCode = GroinSceneInput(fullEvidence(), "not-a-frozen-code")
        assertNull(WorldModel.groinVerdict(badCode))
        assertEquals("外观隆起(875)｜absent(775子区码越界)", WorldModel.groinLine(badCode))

        val noPants = fullEvidence().copy(
            groinPants = GroinField.Absent("只给姿态未给裤型", "pending:875"),
        )
        val refused = WorldModel.groinVerdict(GroinSceneInput(noPants, "shaftMid"))
        assertTrue("须为 Refused，实为 $refused", refused is GroinVerdict.Refused)
        assertTrue(WorldModel.groinLine(GroinSceneInput(noPants, "shaftMid")).contains("红|POSE_WITHOUT_PANTS"))
    }

    @Test
    fun 缺省_未给875不补默认档且旧trace逐字节等价() {
        assertNull(WorldModel.groinVerdict(null))
        assertEquals("", WorldModel.groinLine(null))
        assertEquals("", GroinSource.line(null))
        assertEquals("", surfaceNote(SimBeat()))

        val absent = WorldModel.groinVerdict(GroinSceneInput(GroinEvidence(), "shaftMid"))
        assertTrue("须为 Absent，实为 $absent", absent is GroinVerdict.Absent)
        val line = WorldModel.groinLine(GroinSceneInput(GroinEvidence(), "shaftMid"))
        assertTrue("缺省须写 absent 与 pending：$line", line.contains("absent(") && line.contains("pending:875"))
        assertFalse("缺省不得伪装成正常档", line.contains("groinBulge="))
        val emptyRun = SimEngine.advance(SceneState.start(), listOf(SimBeat())) as SimRun.Done
        val emptyTrace = SimRenderer.renderTrace(emptyRun.trace)
        assertFalse("空拍 trace 不得出现 875 读数", emptyTrace.contains(GroinSource.TAG))
    }
}
