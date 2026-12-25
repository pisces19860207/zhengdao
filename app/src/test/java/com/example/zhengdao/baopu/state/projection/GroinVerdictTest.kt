// GZAG · 抱朴 · :policy · 第875批（2026-12-25）· 纯内存行为测试。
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private fun <T> known(v: T, b: String = "测试给定依据"): GroinField<T> = GroinField.Known(v, b)
private fun absent(why: String, ticket: String): GroinField<Nothing> = GroinField.Absent(why, "pending:$ticket")

private fun full(): GroinEvidence = GroinEvidence(
    bodyShape = known(BodyShapeRef("814", "中等", "814 本体档只读引用")),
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

private fun graded(e: GroinEvidence): GroinVerdictData =
    ((GroinChecks.judge(e) as? GroinVerdict.Graded)?.data)
        ?: throw AssertionError("期望 Graded，实为 ${GroinChecks.judge(e)}")

private fun redCodes(e: GroinEvidence): Set<String> =
    (GroinChecks.judge(e) as? GroinVerdict.Refused)?.findings?.map { it.code }?.toSet()
        ?: emptySet()

private fun hintCodes(e: GroinEvidence): Set<String> =
    when (val v = GroinChecks.judge(e)) {
        is GroinVerdict.Graded -> v.findings.map { it.code }.toSet()
        else -> emptySet()
    }

class GroinVerdictTest {

    @Test
    fun `五字段齐_groinMode三档分别给_总述无数值与模糊词`() {
        val v = graded(full())
        assertTrue(v.groinBulge.level in 0..3)
        assertEquals(GroinMode.entries, v.groinModeReadings.map { it.mode })
        assertTrue(v.groinAxis in GroinAxis.entries)
        assertTrue(v.groinCover in GroinCover.entries)
        assertEquals(GroinPose.STAND, v.groinPose)
        assertTrue(v.sentence.length <= 40)
        assertFalse(GroinTextGuard.hasNumericMeasurement(v.sentence))
        assertFalse(listOf("大概", "可能", "也许", "或许", "似乎").any { it in v.sentence })
    }

    @Test
    fun `十四变量四侧矩阵齐_字段键唯一`() {
        val m = graded(full()).matrix
        assertEquals(MatrixVariable.COUNT, m.cells.size)
        assertEquals(4, MatrixSide.entries.size)
        assertEquals(MatrixVariable.entries, m.cells.map { it.variable })
        assertTrue(GroinMatrixContract.violations().isEmpty())
        assertTrue(m.cells.any { it.variable.fieldKey == "groinPants" })
        assertTrue(m.cells.any { it.variable.fieldKey == "groinLayers" })
        assertTrue(m.cells.any { it.variable.fieldKey == "groinFabric" })
        assertTrue(m.cells.any { it.variable.fieldKey == "groinSeam" })
        assertTrue(m.cells.any { it.variable.fieldKey == "groinState" })
        assertTrue(m.cells.any { it.variable.fieldKey == "groinThermal" })
        assertTrue(m.cells.any { it.variable.fieldKey == "groinAsym" })
    }

    @Test
    fun `groinBulge至少引用三条并跨本体覆盖状态三侧`() {
        val v = graded(full())
        assertTrue("引用数 ${v.citations.size} 须≥3", v.citations.size >= 3)
        assertTrue(v.citations.map { it.side }.containsAll(listOf(MatrixSide.BODY, MatrixSide.COVER, MatrixSide.STATE)))
        assertTrue(v.citations.none { it.variable?.side == MatrixSide.OBSERVE })
    }

    @Test
    fun `只给姿态不给裤型判红`() {
        assertTrue("POSE_WITHOUT_PANTS" in redCodes(full().copy(groinPants = absent("裤型未给", "875"))))
    }

    @Test
    fun `只给本体不推外观_缺裤型判红`() {
        val onlyBody = GroinEvidence(
            pose = known(GroinPose.STAND),
            bodyShape = known(BodyShapeRef("814", "大", "814 只读引用")),
            orientation = known(BodyOrientation.FLAT),
            prepuceCover = known(AreaLevel.OVER_HALF),
        )
        val codes = redCodes(onlyBody)
        assertTrue("POSE_WITHOUT_PANTS" in codes)
        val cites = GroinChecks.citationsOf(onlyBody, GroinPose.STAND, GroinMatrixReader.read(onlyBody))
        assertTrue("只给本体缺覆盖侧引用", MatrixSide.COVER !in cites.map { it.side })
    }

    @Test
    fun `只有裤型与姿态缺本体与体脂_驱动不足判红`() {
        val onlyPants = GroinEvidence(
            pose = known(GroinPose.STAND),
            groinPants = known(PantsSpec(PantsCut.TIGHT, WaistHeight.MID)),
        )
        val codes = redCodes(onlyPants)
        assertTrue("DRIVER_INSUFFICIENT" in codes)
        assertTrue("CITATION_INSUFFICIENT" in codes)
    }

    @Test
    fun `体脂驱动缺方向判红`() {
        assertTrue("FAT_DIR_MISSING" in redCodes(full().copy(fatDirection = absent("方向未写明", "875"))))
    }

    @Test
    fun `体脂方向两种都可能_反鼓高于抚平_坐姿软态对照`() {
        val base = full().copy(pose = known(GroinPose.SIT), groinState = known(ErectState.SOFT))
        val smooth = graded(base.copy(fatDirection = known(FatDirection.SMOOTH)))
        val more = graded(base.copy(fatDirection = known(FatDirection.MORE_BULGE)))
        assertTrue("抚平=${smooth.groinBulge.level} 反鼓=${more.groinBulge.level}",
            more.groinBulge.level > smooth.groinBulge.level)
    }

    @Test
    fun `与687矛盾_687隐藏而外裤极明显判红`() {
        val strong = full().copy(
            groinState = known(ErectState.HARD), groinThermal = known(ThermalTightness.HOT_LOOSE),
            visibility687 = known(VisibilityRef(SilhouetteTier.HIDDEN, "687 隐藏")),
        )
        assertTrue("VISIBILITY_CONTRADICTION" in redCodes(strong))
    }

    @Test
    fun `禁数值_cm角度判红`() {
        assertTrue("NUMERIC_MEASUREMENT" in redCodes(full().copy(claimText = "外观凸起 3.2cm，角度 25度")))
    }

    @Test
    fun `写顶起但未标groinState判红_已标则放行`() {
        val noState = full().copy(groinState = absent("未给", "810"), claimText = "顶起一块")
        assertTrue("TOP_LIFT_WITHOUT_STATE" in redCodes(noState))
        assertEquals(GroinBulge.STRONG, graded(full().copy(claimText = "顶起一块")).groinBulge)
    }

    @Test
    fun `写轮廓却无裆缝或材质给提示`() {
        val noSeam = full().copy(groinSeam = absent("未给", "875"), claimText = "贴出轮廓")
        assertTrue("CONTOUR_WITHOUT_SEAM_OR_FABRIC" in hintCodes(noSeam))
        val noFabric = full().copy(groinFabric = absent("未给", "687"), claimText = "贴出轮廓")
        assertTrue(GroinChecks.judge(noFabric) is GroinVerdict.Absent)
    }

    @Test
    fun `姿态表两对象_阴茎站最显坐蹲不显`() {
        assertEquals(PoseOutcome.STRONG, GroinPoseTable.expected(GroinObject.PENILE_OUTLINE, GroinPose.STAND, null, null))
        assertEquals(PoseOutcome.HIDDEN, GroinPoseTable.expected(GroinObject.PENILE_OUTLINE, GroinPose.SIT, null, null))
        assertEquals(PoseOutcome.HIDDEN, GroinPoseTable.expected(GroinObject.PENILE_OUTLINE, GroinPose.SQUAT, null, null))
    }

    @Test
    fun `姿态表两对象_阴囊坐明显蹲最显_站看冷热`() {
        assertEquals(PoseOutcome.CLEAR, GroinPoseTable.expected(GroinObject.SCROTUM, GroinPose.SIT, null, ScrotTier.T2))
        assertEquals(PoseOutcome.STRONG, GroinPoseTable.expected(GroinObject.SCROTUM, GroinPose.SQUAT, null, ScrotTier.T2))
        assertEquals(PoseOutcome.CLEAR, GroinPoseTable.expected(GroinObject.SCROTUM, GroinPose.STAND, ThermalTightness.HOT_LOOSE, null))
        assertEquals(PoseOutcome.HIDDEN, GroinPoseTable.expected(GroinObject.SCROTUM, GroinPose.STAND, ThermalTightness.COLD_TIGHT, null))
    }

    @Test
    fun `判读输出两对象分别给_不只写裆部`() {
        val v = graded(full().copy(claimText = "裆部明显"))
        assertEquals(GroinObject.entries, v.poseReadings.map { it.target })
        assertTrue("OBJECTS_NOT_SPLIT" in v.hints.map { it.code })
    }

    @Test
    fun `坐蹲写阴茎极显给提示`() {
        val e = full().copy(
            pose = known(GroinPose.SIT),
            poseReadings = listOf(
                PoseObjectReading(GroinObject.PENILE_OUTLINE, GroinPose.SIT, PoseOutcome.STRONG, "紧身裤半勃"),
                PoseObjectReading(GroinObject.SCROTUM, GroinPose.SIT, PoseOutcome.CLEAR, "沉到腿间"),
            ),
        )
        assertTrue("SIT_SQUAT_PENILE_EXTREME" in hintCodes(e))
    }

    @Test
    fun `坐蹲写阴囊不显无依据给提示_冷缩则不给`() {
        val readings = listOf(
            PoseObjectReading(GroinObject.PENILE_OUTLINE, GroinPose.SQUAT, PoseOutcome.HIDDEN, "压向腹"),
            PoseObjectReading(GroinObject.SCROTUM, GroinPose.SQUAT, PoseOutcome.HIDDEN, "未给依据"),
        )
        val noReason = full().copy(pose = known(GroinPose.SQUAT), poseReadings = readings)
        assertTrue("SIT_SQUAT_SCROTUM_NOT_VISIBLE" in hintCodes(noReason))
        val cold = noReason.copy(groinThermal = known(ThermalTightness.COLD_TIGHT))
        assertFalse("SIT_SQUAT_SCROTUM_NOT_VISIBLE" in hintCodes(cold))
    }

    @Test
    fun `弯腰无两对象结果依据判红_补齐则出档`() {
        val bend = full().copy(pose = known(GroinPose.BEND))
        assertTrue("BEND_OUTCOME_UNDECIDED" in redCodes(bend))
        val filled = bend.copy(
            bendReadings = listOf(
                BendReading(GroinObject.PENILE_OUTLINE, BendOutcome.SUPPRESSED, BendBasis.FOLD, "衣褶吞掉"),
                BendReading(GroinObject.SCROTUM, BendOutcome.SHOWN, BendBasis.WAIST, "低腰压向后"),
            ),
        )
        val v = graded(filled)
        assertEquals(listOf(BendOutcome.SUPPRESSED, BendOutcome.SHOWN), v.bendReadings.map { it.outcome })
    }

    @Test
    fun `阴囊不怎么显须由slackTier紧或冷缩推出`() {
        val low = full().copy(
            pose = known(GroinPose.SIT),
            groinState = known(ErectState.SOFT),
            groinPants = known(PantsSpec(PantsCut.WIDE, WaistHeight.HIGH)),
            groinLayers = known(LayersSpec(LayerCount.SINGLE, Tightness.LOOSE, Tightness.LOOSE)),
            groinFabric = known(
                FabricSpecRef(
                    "厚帆布", ClothDrapeTier.LOOSE, ClothClingTier.OFF,
                    ClothSheerTier.OPAQUE, ClothThickness.THICK, ClothElasticity.NON_ELASTIC,
                ),
            ),
            groinSeam = known(SeamSpec(SeamRoute.SIDE, lifted = false)),
            fatDirection = known(FatDirection.SMOOTH),
            poseReadings = listOf(
                PoseObjectReading(GroinObject.PENILE_OUTLINE, GroinPose.SIT, PoseOutcome.HIDDEN, "压向大腿"),
                PoseObjectReading(GroinObject.SCROTUM, GroinPose.SIT, PoseOutcome.HIDDEN, "平躺压"),
            ),
        )
        assertTrue("SCROTUM_LOW_WITHOUT_TIGHT_SLACK" in redCodes(low))
        assertFalse("SCROTUM_LOW_WITHOUT_TIGHT_SLACK" in redCodes(low.copy(scrotSlackTier = known(ScrotTier.T0))))
        assertFalse("SCROTUM_LOW_WITHOUT_TIGHT_SLACK" in redCodes(low.copy(groinThermal = known(ThermalTightness.COLD_TIGHT))))
    }

    @Test
    fun `上游缺位出Absent带pending不编数值`() {
        val v = GroinChecks.judge(full().copy(groinFabric = absent("687 材质未给", "687")))
        assertTrue(v is GroinVerdict.Absent)
        val a = v as GroinVerdict.Absent
        assertTrue("pending:687" in a.pending)
        assertTrue(a.missing.isNotEmpty())
    }

    @Test
    fun `全空证据出Absent带pending不默认站姿`() {
        val v = GroinChecks.judge(GroinEvidence())
        assertTrue(v is GroinVerdict.Absent)
        assertTrue("pending:875" in (v as GroinVerdict.Absent).pending)
    }

    @Test
    fun `同输入两次逐字一致_观察侧不改变档次`() {
        val e = full()
        assertEquals(GroinChecks.judge(e), GroinChecks.judge(e))
        val other = e.copy(groinObserve = known(ObserveRef(ViewAngle.SIDE, LightAngle.FLAT)))
        assertEquals(graded(e).groinBulge, graded(other).groinBulge)
    }

    @Test
    fun `三档同体对照_裸内裤外裤同出三档且可不同`() {
        val tightOuter = full()
        val looseOuter = full().copy(
            groinPants = known(PantsSpec(PantsCut.WIDE, WaistHeight.HIGH)),
            groinLayers = known(LayersSpec(LayerCount.SINGLE, Tightness.LOOSE, Tightness.LOOSE)),
            groinFabric = known(
                FabricSpecRef(
                    "厚帆布", ClothDrapeTier.LOOSE, ClothClingTier.OFF,
                    ClothSheerTier.OPAQUE, ClothThickness.THICK, ClothElasticity.NON_ELASTIC,
                ),
            ),
            groinSeam = known(SeamSpec(SeamRoute.SIDE, lifted = false)),
        )
        assertEquals(GroinMode.entries, graded(tightOuter).groinModeReadings.map { it.mode })
        assertEquals(GroinMode.entries, graded(looseOuter).groinModeReadings.map { it.mode })
        val a = graded(tightOuter).groinModeReadings.first { it.mode == GroinMode.OUTERWEAR }.bulge
        val b = graded(looseOuter).groinModeReadings.first { it.mode == GroinMode.OUTERWEAR }.bulge
        assertTrue("紧身外裤 $a 应不低于阔腿外裤 $b", a.level >= b.level)
    }
}
