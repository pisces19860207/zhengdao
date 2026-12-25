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
import org.junit.Assert.assertNull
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

private fun standReadings(scrotum: PoseOutcome = PoseOutcome.CLEAR): List<PoseObjectReading> = listOf(
    PoseObjectReading(GroinObject.PENILE_OUTLINE, GroinPose.STAND, PoseOutcome.STRONG, "站姿显"),
    PoseObjectReading(GroinObject.SCROTUM, GroinPose.STAND, scrotum, "站姿阴囊读数"),
)

private fun bendBoth(outcome: BendOutcome): List<BendReading> = listOf(
    BendReading(
        GroinObject.PENILE_OUTLINE, outcome, BendBasis.FOLD,
        if (outcome == BendOutcome.SHOWN) "衣褶没吞掉，轮廓仍显" else "衣褶吞掉轮廓",
    ),
    BendReading(
        GroinObject.SCROTUM, outcome, BendBasis.WAIST,
        if (outcome == BendOutcome.SHOWN) "低腰，袋体仍显" else "裤腰压下袋体",
    ),
)

private val plainFabric = FabricSpecRef(
    "棉", ClothDrapeTier.CLOSE, ClothClingTier.OFF,
    ClothSheerTier.OPAQUE, ClothThickness.MEDIUM, ClothElasticity.NON_ELASTIC,
)

private fun fitProbe(
    pants: PantsSpec = PantsSpec(PantsCut.BOXER, WaistHeight.MID),
    layers: LayersSpec = LayersSpec(LayerCount.SINGLE, Tightness.LOOSE, Tightness.LOOSE),
    fabric: FabricSpecRef = plainFabric,
    seam: SeamSpec = SeamSpec(SeamRoute.CENTER, lifted = false),
): GroinEvidence = full().copy(
    groinPants = known(pants),
    groinLayers = known(layers),
    groinFabric = known(fabric),
    groinSeam = known(seam),
)

private fun withoutBodySide(): GroinEvidence = full().copy(
    bodyShape = absent("814 本体档位未给", "814"),
    orientation = absent("810 走向未给", "810"),
    prepuceCover = absent("804/831 未给", "804"),
    scrotContentTier = absent("730 contentTier 未给", "730"),
    scrotSlackTier = absent("730 slackTier 未给", "730"),
    groinAsym = absent("731 未给", "731"),
    poseReadings = standReadings(),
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
        assertFalse(GroinTextGuard.hasVagueTerms(v.sentence))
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
    fun `引用只算真正读到的Known变量_不含观察侧与pose占位`() {
        val v = graded(full())
        assertTrue(v.citations.all { it.variable != null })
        assertTrue(v.citations.none { it.variable?.side == MatrixSide.OBSERVE })
        assertTrue(v.citations.all { v.matrix.cellOf(it.variable!!).state == MatrixCellState.KNOWN })
        assertEquals(v.citations.size, v.citations.map { it.variable }.toSet().size)
        // 本体大小档是只读引用（不解释上游标签），不拿来凑引用
        assertTrue(v.citations.none { it.variable == MatrixVariable.BODY_SIZE })
        // 真正参与档位/形态的驱动在引用里
        assertTrue(v.citations.any { it.variable == MatrixVariable.BODY_CONTENT })
        assertTrue(v.citations.any { it.variable == MatrixVariable.COVER_SEAM })
        assertTrue(v.citations.any { it.variable == MatrixVariable.STATE_BUILD })
    }

    @Test
    fun `None的矩阵格不进引用`() {
        val e = full().copy(groinPants = GroinField.None("此场景无外裤层"))
        val m = GroinMatrixReader.read(e)
        assertEquals(MatrixCellState.NONE, m.cellOf(MatrixVariable.COVER_PANTS).state)
        val cites = GroinChecks.citationsOf(e, GroinPose.STAND, m)
        assertTrue(cites.none { it.variable == MatrixVariable.COVER_PANTS })
        assertTrue(cites.none { it.variable == null })
    }

    @Test
    fun `引用不足且缺A侧只提示_仍出档`() {
        val e = withoutBodySide()
        val v = GroinChecks.judge(e)
        assertTrue("缺A侧不该被拒：$v", v is GroinVerdict.Graded)
        val codes = v.findings.map { it.code }
        assertTrue("CITATION_INSUFFICIENT" in codes)
        assertTrue(v.findings.none { it.level == FindingLevel.RED })
    }

    @Test
    fun `无A侧且无体脂_两驱动不足只提示不拒档`() {
        val e = withoutBodySide().copy(
            bodyFat = absent("815 体脂未给", "815"),
            fatDirection = absent("方向未给", "875"),
            groinHair = absent("807 毛发未给", "807"),
            groinAge = absent("815 年龄未给", "815"),
        )
        val v = GroinChecks.judge(e)
        assertTrue("缺多变量也不该拿缺输入当红：$v", v is GroinVerdict.Graded)
        val codes = v.findings.map { it.code }
        assertTrue("DRIVER_INSUFFICIENT" in codes)
        assertTrue("CITATION_INSUFFICIENT" in codes)
        assertTrue(v.findings.none { it.level == FindingLevel.RED })
    }

    @Test
    fun `只给姿态不给裤型判红`() {
        val codes = redCodes(full().copy(groinPants = absent("裤型未给", "875")))
        assertTrue("POSE_WITHOUT_PANTS" in codes)
        assertTrue("GROIN_MODE_MISSING" in codes)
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
    fun `只有裤型与姿态_三档缺项判红`() {
        val onlyPants = GroinEvidence(
            pose = known(GroinPose.STAND),
            groinPants = known(PantsSpec(PantsCut.TIGHT, WaistHeight.MID)),
        )
        val codes = redCodes(onlyPants)
        assertTrue("GROIN_MODE_MISSING" in codes)
    }

    @Test
    fun `体脂驱动缺方向是提示_仍出档`() {
        val e = full().copy(fatDirection = absent("方向未写明", "875"))
        val v = GroinChecks.judge(e)
        assertTrue(v is GroinVerdict.Graded)
        val codes = v.findings.map { it.code }
        assertTrue("FAT_DIR_MISSING" in codes)
        assertTrue(v.findings.none { it.level == FindingLevel.RED })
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
    fun `禁数值_大小写与中文数词同样判红`() {
        assertTrue(GroinTextGuard.hasNumericMeasurement("3.2CM"))
        assertTrue(GroinTextGuard.hasNumericMeasurement("3.2Mm"))
        assertTrue(GroinTextGuard.hasNumericMeasurement("三厘米"))
        assertTrue(GroinTextGuard.hasNumericMeasurement("二十度"))
        assertTrue(GroinTextGuard.hasNumericMeasurement("两公分"))
        assertTrue(GroinTextGuard.hasNumericMeasurement("三点五厘米"))
        assertFalse(GroinTextGuard.hasNumericMeasurement("轮廓可见，没写尺寸"))
        listOf("凸起 3.2CM", "长三厘米", "约二十度", "两公分", "三点五厘米").forEach { claim ->
            assertTrue("应判数值：$claim", "NUMERIC_MEASUREMENT" in redCodes(full().copy(claimText = claim)))
        }
    }

    @Test
    fun `claimText模糊词只提示_模板句仍拒模糊词`() {
        val v = graded(full().copy(claimText = "大概是明显"))
        assertTrue(v.hints.any { it.level == FindingLevel.HINT && it.code == "VAGUE_CLAIM" })
        assertTrue(GroinTextGuard.hasVagueTerms("大概"))
        assertTrue(GroinTextGuard.hasVagueTerms("也许"))
        assertFalse(GroinTextGuard.hasVagueTerms("明显"))
        assertFalse(GroinTextGuard.hasNumericMeasurement("明显"))
        assertTrue(v.sentence.length <= 40 && !GroinTextGuard.hasVagueTerms(v.sentence))
    }

    @Test
    fun `写顶起但未标groinState判红_已标则放行`() {
        val noState = full().copy(groinState = absent("未给", "810"), claimText = "顶起一块")
        assertTrue("TOP_LIFT_WITHOUT_STATE" in redCodes(noState))
        assertEquals(GroinBulge.STRONG, graded(full().copy(claimText = "顶起一块")).groinBulge)
    }

    @Test
    fun `写轮廓却无裆缝给提示_缺材质归三档缺项红`() {
        val noSeam = full().copy(groinSeam = absent("未给", "875"), claimText = "贴出轮廓")
        assertTrue("CONTOUR_WITHOUT_SEAM_OR_FABRIC" in hintCodes(noSeam))
        assertTrue(GroinChecks.judge(noSeam) is GroinVerdict.Graded)
        val noFabric = full().copy(groinFabric = absent("未给", "687"), claimText = "贴出轮廓")
        assertTrue(GroinChecks.judge(noFabric) is GroinVerdict.Refused)
        assertTrue("GROIN_MODE_MISSING" in redCodes(noFabric))
    }

    @Test
    fun `姿态表两对象_阴茎站最显坐蹲不显`() {
        assertEquals(PoseOutcome.STRONG, GroinPoseTable.expected(GroinObject.PENILE_OUTLINE, GroinPose.STAND, null, null))
        assertEquals(PoseOutcome.HIDDEN, GroinPoseTable.expected(GroinObject.PENILE_OUTLINE, GroinPose.SIT, null, null))
        assertEquals(PoseOutcome.HIDDEN, GroinPoseTable.expected(GroinObject.PENILE_OUTLINE, GroinPose.SQUAT, null, null))
    }

    @Test
    fun `姿态表两对象_阴囊坐明显蹲最显_站看冷热`() {
        assertEquals(PoseOutcome.CLEAR, GroinPoseTable.expected(GroinObject.SCROTUM, GroinPose.SIT, ThermalTightness.NEUTRAL, ScrotTier.T2, ScrotTier.T2))
        assertEquals(PoseOutcome.STRONG, GroinPoseTable.expected(GroinObject.SCROTUM, GroinPose.SQUAT, ThermalTightness.NEUTRAL, ScrotTier.T2, ScrotTier.T2))
        assertEquals(PoseOutcome.CLEAR, GroinPoseTable.expected(GroinObject.SCROTUM, GroinPose.STAND, ThermalTightness.HOT_LOOSE, ScrotTier.T2, ScrotTier.T2))
        assertEquals(PoseOutcome.HIDDEN, GroinPoseTable.expected(GroinObject.SCROTUM, GroinPose.STAND, ThermalTightness.COLD_TIGHT, ScrotTier.T2, ScrotTier.T2))
    }

    @Test
    fun `阴囊姿态表读contentTier_缺输入不猜`() {
        assertEquals(PoseOutcome.SLIGHT, GroinPoseTable.expected(GroinObject.SCROTUM, GroinPose.STAND, ThermalTightness.NEUTRAL, ScrotTier.T2, ScrotTier.T0))
        assertEquals(PoseOutcome.CLEAR, GroinPoseTable.expected(GroinObject.SCROTUM, GroinPose.STAND, ThermalTightness.NEUTRAL, ScrotTier.T2, ScrotTier.T3))
        assertNull(GroinPoseTable.expected(GroinObject.SCROTUM, GroinPose.SIT, ThermalTightness.NEUTRAL, null, ScrotTier.T2))
        assertNull(GroinPoseTable.expected(GroinObject.SCROTUM, GroinPose.SIT, ThermalTightness.NEUTRAL, ScrotTier.T2, null))
        assertNull(GroinPoseTable.expected(GroinObject.SCROTUM, GroinPose.SIT, null, ScrotTier.T2, ScrotTier.T2))
        assertNull(GroinPoseTable.expected(GroinObject.PENILE_OUTLINE, GroinPose.BEND, ThermalTightness.NEUTRAL, ScrotTier.T2, ScrotTier.T2))
        assertNull(GroinPoseTable.expected(GroinObject.SCROTUM, GroinPose.BEND, ThermalTightness.NEUTRAL, ScrotTier.T2, ScrotTier.T2))
    }

    @Test
    fun `阴囊contentTier实际改变档位`() {
        val base = full().copy(pose = known(GroinPose.SIT), groinState = known(ErectState.SOFT), scrotSlackTier = known(ScrotTier.T0))
        val lean = graded(base.copy(scrotContentTier = known(ScrotTier.T0)))
        val ample = graded(base.copy(scrotContentTier = known(ScrotTier.T3)))
        assertEquals(PoseOutcome.SLIGHT, lean.poseReadings.first { it.target == GroinObject.SCROTUM }.outcome)
        assertEquals(PoseOutcome.CLEAR, ample.poseReadings.first { it.target == GroinObject.SCROTUM }.outcome)
        assertTrue("content T3 ${ample.groinBulge.level} 应高于 T0 ${lean.groinBulge.level}",
            ample.groinBulge.level > lean.groinBulge.level)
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
    fun `坐蹲阴囊不显例外查underwearCover紧度不是layers紧度`() {
        val readings = listOf(
            PoseObjectReading(GroinObject.PENILE_OUTLINE, GroinPose.SQUAT, PoseOutcome.HIDDEN, "压向腹"),
            PoseObjectReading(GroinObject.SCROTUM, GroinPose.SQUAT, PoseOutcome.HIDDEN, "压挤"),
        )
        val e = full().copy(
            pose = known(GroinPose.SQUAT),
            groinLayers = known(LayersSpec(LayerCount.DOUBLE, Tightness.TIGHT, Tightness.TIGHT)),
            poseReadings = readings,
        )
        // layers.innerTightness 是紧的，但内裤本身（underwearCover.tightness）只是常规 ⇒ 仍应提示
        assertTrue("SIT_SQUAT_SCROTUM_NOT_VISIBLE" in hintCodes(e))
        val tightUnderwear = e.copy(
            underwearCover = known(e.underwearCover.knownOrNull()!!.copy(tightness = Tightness.TIGHT)),
        )
        assertFalse("SIT_SQUAT_SCROTUM_NOT_VISIBLE" in hintCodes(tightUnderwear))
    }

    @Test
    fun `弯腰缺依据是提示不是红_补齐后才出档`() {
        val bend = full().copy(pose = known(GroinPose.BEND))
        val v = GroinChecks.judge(bend)
        assertTrue("弯腰缺依据应先属于缺项，不是红：$v", v is GroinVerdict.Absent)
        v as GroinVerdict.Absent
        assertTrue(v.findings.any { it.level == FindingLevel.HINT && it.code == "BEND_BASIS_MISSING" })
        assertTrue(v.findings.none { it.level == FindingLevel.RED })
        assertTrue(v.missing.any { it == "bendReadings:PENILE_OUTLINE" })
        assertTrue(v.missing.any { it == "bendReadings:SCROTUM" })
        assertTrue("pending:875" in v.pending)

        val g = graded(bend.copy(bendReadings = bendBoth(BendOutcome.SHOWN)))
        assertEquals(
            listOf(PoseOutcome.CLEAR, PoseOutcome.CLEAR),
            g.poseReadings.map { it.outcome },
        )
        assertEquals(listOf(BendOutcome.SHOWN, BendOutcome.SHOWN), g.bendReadings.map { it.outcome })
    }

    @Test
    fun `弯腰_SHOWN与SUPPRESSED确实改变档位与姿态读数`() {
        val shown = graded(full().copy(pose = known(GroinPose.BEND), bendReadings = bendBoth(BendOutcome.SHOWN)))
        val suppressed = graded(full().copy(pose = known(GroinPose.BEND), bendReadings = bendBoth(BendOutcome.SUPPRESSED)))
        assertTrue("SHOWN ${shown.groinBulge.level} 应高于 SUPPRESSED ${suppressed.groinBulge.level}",
            shown.groinBulge.level > suppressed.groinBulge.level)
        assertEquals(PoseOutcome.CLEAR, shown.poseReadings.first { it.target == GroinObject.SCROTUM }.outcome)
        assertEquals(PoseOutcome.HIDDEN, suppressed.poseReadings.first { it.target == GroinObject.SCROTUM }.outcome)
        assertEquals(
            listOf(BendOutcome.SUPPRESSED, BendOutcome.SUPPRESSED),
            suppressed.bendReadings.map { it.outcome },
        )
        assertTrue(GroinChecks.resolveBendReadings(full(), GroinPose.STAND).isEmpty())
    }

    @Test
    fun `阴囊不显判据看SCROTUM结果而非外裤档位`() {
        assertEquals(GroinBulge.STRONG, graded(full()).groinBulge)
        val hiddenScrotum = full().copy(poseReadings = standReadings(scrotum = PoseOutcome.HIDDEN))
        val v = GroinChecks.judge(hiddenScrotum)
        assertTrue(v is GroinVerdict.Refused)
        val codes = v.findings.map { it.code }
        assertTrue("SCROTUM_LOW_WITHOUT_TIGHT_SLACK" in codes)
    }

    @Test
    fun `阴囊不显可由slack_content_thermal_紧内裤解释`() {
        val base = full().copy(poseReadings = standReadings(scrotum = PoseOutcome.HIDDEN))
        assertTrue(GroinChecks.judge(base) is GroinVerdict.Refused)
        assertTrue(GroinChecks.judge(base.copy(scrotSlackTier = known(ScrotTier.T0))) is GroinVerdict.Graded)
        assertTrue(GroinChecks.judge(base.copy(scrotContentTier = known(ScrotTier.T0))) is GroinVerdict.Graded)
        assertTrue(GroinChecks.judge(base.copy(groinThermal = known(ThermalTightness.COLD_TIGHT))) is GroinVerdict.Graded)
        val tightUnderwear = base.copy(
            underwearCover = known(base.underwearCover.knownOrNull()!!.copy(tightness = Tightness.TIGHT)),
        )
        assertTrue(GroinChecks.judge(tightUnderwear) is GroinVerdict.Graded)
    }

    @Test
    fun `缺groinState走Absent带pending810不猜档`() {
        val v = GroinChecks.judge(full().copy(groinState = absent("810 勃起态未给", "810")))
        assertTrue(v is GroinVerdict.Absent)
        v as GroinVerdict.Absent
        assertTrue("groinState" in v.missing)
        assertTrue("pending:810" in v.pending)
        assertTrue(v.findings.none { it.level == FindingLevel.RED })
    }

    @Test
    fun `缺groinThermal走Absent带pending730不猜档`() {
        val v = GroinChecks.judge(full().copy(groinThermal = absent("730 冷热松紧未给", "730")))
        assertTrue(v is GroinVerdict.Absent)
        v as GroinVerdict.Absent
        assertTrue("groinThermal" in v.missing)
        assertTrue("pending:730" in v.pending)
    }

    @Test
    fun `缺slackTier不按非T0猜档_需要它时Absent`() {
        val v = GroinChecks.judge(full().copy(scrotSlackTier = absent("730 slackTier 未落地", "730")))
        assertTrue(v is GroinVerdict.Absent)
        v as GroinVerdict.Absent
        assertTrue("scrotSlackTier" in v.missing)
        assertTrue("pending:730" in v.pending)
    }

    @Test
    fun `缺contentTier需要它时Absent`() {
        val v = GroinChecks.judge(full().copy(scrotContentTier = absent("730 contentTier 未落地", "730")))
        assertTrue(v is GroinVerdict.Absent)
        assertTrue("scrotContentTier" in (v as GroinVerdict.Absent).missing)
    }

    @Test
    fun `显式poseReadings给出后slack_content缺位不拦`() {
        val e = full().copy(
            scrotSlackTier = absent("730 slackTier 未落地", "730"),
            scrotContentTier = absent("730 contentTier 未落地", "730"),
            poseReadings = standReadings(),
        )
        assertTrue(GroinChecks.judge(e) is GroinVerdict.Graded)
    }

    @Test
    fun `小变量缺位仍可出档_不要求任何变量缺就拒`() {
        val e = full().copy(
            bodyShape = absent("814 未给", "814"),
            prepuceCover = absent("804 未给", "804"),
            groinHair = absent("807 未给", "807"),
            groinAge = absent("815 未给", "815"),
            groinAsym = absent("731 未给", "731"),
            groinObserve = absent("859 未给", "859"),
        )
        assertTrue(GroinChecks.judge(e) is GroinVerdict.Graded)
    }

    @Test
    fun `三档缺项_缺underwearCover判红不再Absent`() {
        val v = GroinChecks.judge(full().copy(underwearCover = absent("内裤档未给", "875")))
        assertTrue("缺三档之一必须是红，不是 Absent：$v", v is GroinVerdict.Refused)
        val f = (v as GroinVerdict.Refused).findings
        assertTrue(f.any { it.code == "GROIN_MODE_MISSING" && it.detail.contains("内裤") })
    }

    @Test
    fun `三档缺项_缺fabric判红不再Absent`() {
        val v = GroinChecks.judge(full().copy(groinFabric = absent("687 材质未给", "687")))
        assertTrue(v is GroinVerdict.Refused)
        assertTrue((v as GroinVerdict.Refused).findings.any { it.code == "GROIN_MODE_MISSING" })
    }

    @Test
    fun `三档缺项_缺layers判红不再Absent`() {
        val v = GroinChecks.judge(full().copy(groinLayers = absent("881 叠层未给", "881")))
        assertTrue(v is GroinVerdict.Refused)
        assertTrue((v as GroinVerdict.Refused).findings.any { it.code == "GROIN_MODE_MISSING" })
    }

    @Test
    fun `矩阵全None保留NONE不伪造pending815`() {
        val e = full().copy(
            bodyFat = GroinField.None("明确无体脂此层"),
            fatDirection = GroinField.None("明确无方向此层"),
            groinHair = GroinField.None("明确无毛发此层"),
            groinAge = GroinField.None("明确无年龄此层"),
        )
        val m = GroinMatrixReader.read(e)
        val c = m.cellOf(MatrixVariable.STATE_BUILD)
        assertEquals(MatrixCellState.NONE, c.state)
        assertNull(c.pending)
        assertEquals(4, c.parts.size)
        assertTrue(c.parts.all { it.state == MatrixCellState.NONE })
        assertFalse("pending:815" in m.pendingTickets())
    }

    @Test
    fun `矩阵部分Known不抹其余None与Absent票`() {
        val e = full().copy(
            bodyFat = known(BodyFatTier.MID),
            fatDirection = GroinField.None("方向无此层"),
            groinHair = absent("807 未给", "807"),
            groinAge = GroinField.None("年龄无此层"),
        )
        val m = GroinMatrixReader.read(e)
        val c = m.cellOf(MatrixVariable.STATE_BUILD)
        assertEquals(MatrixCellState.KNOWN, c.state)
        assertEquals(4, c.parts.size)
        assertEquals(MatrixCellState.KNOWN, c.parts.first { it.fieldKey == "bodyFat" }.state)
        assertEquals(MatrixCellState.NONE, c.parts.first { it.fieldKey == "fatDirection" }.state)
        assertEquals(MatrixCellState.ABSENT, c.parts.first { it.fieldKey == "groinHair" }.state)
        assertEquals("pending:807", c.parts.first { it.fieldKey == "groinHair" }.pending)
        assertTrue("pending:807" in m.pendingTickets())
        assertFalse("pending:815" in m.pendingTickets())
    }

    @Test
    fun `矩阵Absent保留真实票据不造票`() {
        val m = GroinMatrixReader.read(
            full().copy(groinThermal = GroinField.Absent("657 冷热未给", "pending:657")),
        )
        val c = m.cellOf(MatrixVariable.STATE_THERMAL)
        assertEquals(MatrixCellState.ABSENT, c.state)
        assertEquals("pending:657", c.pending)
        assertTrue("pending:657" in m.pendingTickets())
        assertFalse("pending:730" in m.pendingTickets())
    }

    @Test
    fun `矩阵标量None保留NONE`() {
        val m = GroinMatrixReader.read(full().copy(groinThermal = GroinField.None("温度无此层")))
        val c = m.cellOf(MatrixVariable.STATE_THERMAL)
        assertEquals(MatrixCellState.NONE, c.state)
        assertNull(c.pending)
        assertTrue(m.pendingTickets().isEmpty())
    }

    @Test
    fun `上游缺位出Absent带pending不编数值`() {
        val v = GroinChecks.judge(full().copy(groinState = absent("810 勃起态未给", "810")))
        assertTrue(v is GroinVerdict.Absent)
        val a = v as GroinVerdict.Absent
        assertTrue("pending:810" in a.pending)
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

    @Test
    fun `原先不读的材质与层数缝线变量确实改变贴合档`() {
        val base = fitProbe()
        assertEquals(CoverFit.CONTOUR, GroinGradeTable.coverFit(GroinMode.OUTERWEAR, base))
        assertEquals(
            CoverFit.COMPRESS,
            GroinGradeTable.coverFit(GroinMode.OUTERWEAR, base.copy(groinFabric = known(plainFabric.copy(thickness = ClothThickness.THIN)))),
        )
        assertEquals(
            CoverFit.LOOSE,
            GroinGradeTable.coverFit(GroinMode.OUTERWEAR, base.copy(groinFabric = known(plainFabric.copy(thickness = ClothThickness.THICK)))),
        )
        assertEquals(
            CoverFit.COMPRESS,
            GroinGradeTable.coverFit(GroinMode.OUTERWEAR, base.copy(groinFabric = known(plainFabric.copy(elasticity = ClothElasticity.ELASTIC)))),
        )
        assertEquals(
            CoverFit.COMPRESS,
            GroinGradeTable.coverFit(GroinMode.OUTERWEAR, base.copy(groinFabric = known(plainFabric.copy(sheer = ClothSheerTier.SHEER)))),
        )
        assertEquals(
            CoverFit.LOOSE,
            GroinGradeTable.coverFit(GroinMode.OUTERWEAR, base.copy(groinFabric = known(plainFabric.copy(fabricName = "牛仔布")))),
        )
        assertEquals(
            CoverFit.COMPRESS,
            GroinGradeTable.coverFit(GroinMode.OUTERWEAR, base.copy(groinLayers = known(LayersSpec(LayerCount.DOUBLE, Tightness.LOOSE, Tightness.LOOSE)))),
        )
        assertEquals(
            CoverFit.COMPRESS,
            GroinGradeTable.coverFit(GroinMode.OUTERWEAR, base.copy(groinSeam = known(SeamSpec(SeamRoute.CENTER, lifted = true)))),
        )
        assertEquals(
            CoverFit.CONTOUR,
            GroinGradeTable.coverFit(GroinMode.OUTERWEAR, base.copy(groinSeam = known(SeamSpec(SeamRoute.SIDE, lifted = true)))),
        )
    }

    @Test
    fun `腰高_毛发_年龄_体脂实际参与档位修正`() {
        fun gm(
            waist: WaistHeight? = WaistHeight.MID,
            hair: HairDensity? = null,
            age: AgeTier? = null,
            bodyFat: BodyFatTier? = null,
            fatDir: FatDirection? = null,
        ): GroinBulge = GroinGradeTable.gradeMode(
            GroinMode.OUTERWEAR, CoverFit.CONTOUR, 1, ErectState.SOFT, fatDir, ThermalTightness.NEUTRAL,
            hair = hair, age = age, bodyFat = bodyFat, waist = waist,
        )
        assertTrue(gm(waist = WaistHeight.LOW).level > gm(waist = WaistHeight.HIGH).level)
        assertTrue(gm(hair = HairDensity.SPARSE).level > gm(hair = HairDensity.DENSE).level)
        assertTrue(gm(age = AgeTier.ELDER).level > gm(age = AgeTier.YOUNG).level)
        assertTrue(gm(bodyFat = BodyFatTier.MID, fatDir = FatDirection.MORE_BULGE).level >
            gm(bodyFat = BodyFatTier.MID, fatDir = FatDirection.SMOOTH).level)
        assertEquals(gm(bodyFat = null, fatDir = FatDirection.MORE_BULGE), gm(bodyFat = null, fatDir = FatDirection.SMOOTH))
    }

    @Test
    fun `毛发_年龄_腰高在最终判读里可观察`() {
        val base = full().copy(
            pose = known(GroinPose.SIT),
            groinState = known(ErectState.SOFT),
            fatDirection = known(FatDirection.SMOOTH),
        )
        assertEquals(1, graded(base).groinBulge.level)
        assertTrue(graded(base.copy(groinHair = known(HairDensity.DENSE))).groinBulge.level < 1)
        assertTrue(graded(base.copy(groinAge = known(AgeTier.ELDER))).groinBulge.level > 1)
        val high = graded(base.copy(groinPants = known(PantsSpec(PantsCut.TIGHT, WaistHeight.HIGH))))
        val low = graded(base.copy(groinPants = known(PantsSpec(PantsCut.TIGHT, WaistHeight.LOW))))
        assertTrue("低腰 ${low.groinBulge.level} 应高于高腰 ${high.groinBulge.level}", low.groinBulge.level > high.groinBulge.level)
    }
}
