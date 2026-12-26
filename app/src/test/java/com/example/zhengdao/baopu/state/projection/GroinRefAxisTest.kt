// GZAG · 抱朴 · :policy · 第1514批（2026-12-26）· 引用账按输出轴隔离（纯内存）。
package com.example.zhengdao.baopu.state.projection

import com.example.zhengdao.SrcRoots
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

private fun <T> kf(v: T): GroinField<T> = GroinField.Known(v, "1514 测试给定依据")
private fun af(ticket: String): GroinField<Nothing> = GroinField.Absent("1514 上游未给", "pending:$ticket")

private val axisOnlyVars = setOf(MatrixVariable.BODY_ORIENT, MatrixVariable.BODY_ASYM)
private val bulgeOnlyVars = setOf(MatrixVariable.STATE_ERECT, MatrixVariable.STATE_BUILD)
private val sharedCoverVars = setOf(
    MatrixVariable.COVER_PANTS, MatrixVariable.COVER_LAYERS,
    MatrixVariable.COVER_FABRIC, MatrixVariable.COVER_SEAM,
)

private fun refAxisEvidence(): GroinEvidence = GroinEvidence(
    bodyShape = kf(BodyShapeRef("814", "中等", "814 只读引用")),
    orientation = kf(BodyOrientation.FLAT),
    prepuceCover = kf(AreaLevel.OVER_HALF),
    scrotContentTier = kf(ScrotTier.T2),
    scrotSlackTier = kf(ScrotTier.T2),
    groinAsym = kf(AsymState.SYMMETRIC),
    groinPants = kf(PantsSpec(PantsCut.TIGHT, WaistHeight.MID)),
    groinLayers = kf(LayersSpec(LayerCount.DOUBLE, Tightness.REGULAR, Tightness.TIGHT)),
    groinFabric = kf(
        FabricSpecRef(
            "针织内裤(棉)", ClothDrapeTier.CLOSE, ClothClingTier.HALF,
            ClothSheerTier.OPAQUE, ClothThickness.THIN, ClothElasticity.ELASTIC,
        ),
    ),
    groinSeam = kf(SeamSpec(SeamRoute.CENTER, lifted = true)),
    underwearCover = kf(
        UnderwearCover(
            PantsCut.BOXER, WaistHeight.MID, Tightness.REGULAR,
            FabricSpecRef(
                "针织内裤(棉)", ClothDrapeTier.CLOSE, ClothClingTier.HALF,
                ClothSheerTier.OPAQUE, ClothThickness.THIN, ClothElasticity.ELASTIC,
            ),
            SeamSpec(SeamRoute.CENTER, lifted = false),
        ),
    ),
    groinState = kf(ErectState.HALF),
    groinThermal = kf(ThermalTightness.NEUTRAL),
    bodyFat = kf(BodyFatTier.MID),
    fatDirection = kf(FatDirection.MORE_BULGE),
    groinHair = kf(HairDensity.MEDIUM),
    groinAge = kf(AgeTier.YOUNG),
    groinObserve = kf(ObserveRef(ViewAngle.FRONT, LightAngle.SIDE_LIGHT)),
    pose = kf(GroinPose.STAND),
    visibility687 = kf(VisibilityRef(SilhouetteTier.VISIBLE, "687 可见度")),
)

private fun refAxisStandReadings(): List<PoseObjectReading> = listOf(
    PoseObjectReading(GroinObject.PENILE_OUTLINE, GroinPose.STAND, PoseOutcome.STRONG, "站姿显"),
    PoseObjectReading(GroinObject.SCROTUM, GroinPose.STAND, PoseOutcome.CLEAR, "站姿阴囊读数"),
)

private fun gradedOf(e: GroinEvidence): GroinVerdictData =
    (GroinChecks.judge(e) as? GroinVerdict.Graded)?.data
        ?: throw AssertionError("期望 Graded，实为 ${GroinChecks.judge(e)}")

class GroinRefAxisTest {

    /** R1：全证据下两轴引用账各自等于真实使用集，且每条引用带正确归轴。 */
    @Test
    fun `R1_两轴引用账逐项等于真实使用集`() {
        val e = refAxisEvidence()
        val m = GroinMatrixReader.read(e)
        val bulge = GroinChecks.citationsOf(e, GroinPose.STAND, m, GroinCitationAxis.BULGE)
        val axis = GroinChecks.citationsOf(e, GroinPose.STAND, m, GroinCitationAxis.AXIS)
        val v = gradedOf(e)

        assertEquals(bulge.map { it.variable }, v.citations.map { it.variable })
        assertEquals(axis.map { it.variable }, v.axisCitations.map { it.variable })
        assertEquals(
            sharedCoverVars + setOf(
                MatrixVariable.BODY_CONTENT, MatrixVariable.BODY_SLACK,
                MatrixVariable.STATE_ERECT, MatrixVariable.STATE_THERMAL, MatrixVariable.STATE_BUILD,
            ),
            bulge.map { it.variable }.toSet(),
        )
        assertEquals(
            sharedCoverVars + axisOnlyVars + setOf(
                MatrixVariable.BODY_CONTENT, MatrixVariable.BODY_SLACK, MatrixVariable.STATE_THERMAL,
            ),
            axis.map { it.variable }.toSet(),
        )
        assertTrue(bulge.all { it.axis == GroinCitationAxis.BULGE })
        assertTrue(axis.all { it.axis == GroinCitationAxis.AXIS })
        assertTrue(bulge.none { it.variable in axisOnlyVars })
        assertTrue(axis.none { it.variable in bulgeOnlyVars })
        assertTrue(bulge.none { it.side == MatrixSide.OBSERVE })
        assertTrue(axis.none { it.side == MatrixSide.OBSERVE })
    }

    /** R1 核心缺陷回归：只有走向轴变量、缺隆起度真输入时，不得算成 groinBulge 的本体侧引用凑三条。 */
    @Test
    fun `R1_只有走向轴变量缺隆起度真输入_不算本体侧引用凑三条`() {
        val e = refAxisEvidence().copy(
            orientation = kf(BodyOrientation.UP),
            groinAsym = kf(AsymState.ONE_SIDE),
            scrotContentTier = af("730"),
            scrotSlackTier = af("730"),
            bodyShape = af("814"),
            prepuceCover = af("804"),
            bodyFat = af("815"),
            fatDirection = af("875"),
            groinHair = af("807"),
            groinAge = af("815"),
            poseReadings = refAxisStandReadings(),
        )
        val verdict = GroinChecks.judge(e)
        assertTrue("期望 Graded，实为 $verdict", verdict is GroinVerdict.Graded)
        val v = (verdict as GroinVerdict.Graded).data
        val codes = verdict.findings.map { it.code }
        assertTrue("走向轴变量不许凑出本体侧引用：$codes", "CITATION_INSUFFICIENT" in codes)
        assertTrue("两驱动不足亦须提示：$codes", "DRIVER_INSUFFICIENT" in codes)
        assertTrue(v.citations.none { it.side == MatrixSide.BODY })
        assertTrue(v.citations.none { it.variable in axisOnlyVars })
        assertEquals(
            sharedCoverVars + setOf(MatrixVariable.STATE_ERECT, MatrixVariable.STATE_THERMAL),
            v.citations.map { it.variable }.toSet(),
        )
        // 走向轴自己的引用仍保留
        assertTrue(v.axisCitations.map { it.variable }.toSet().containsAll(axisOnlyVars))
        assertTrue(MatrixSide.BODY in v.axisCitations.map { it.side })
        assertEquals(GroinAxis.BOUND, v.groinAxis)

        // 去掉 orientation/asym 后 groinBulge、三档、形态、总述逐字不变（数值行为不变）
        val noAxisVars = gradedOf(e.copy(orientation = af("810"), groinAsym = af("731")))
        assertEquals(v.groinBulge, noAxisVars.groinBulge)
        assertEquals(v.groinModeReadings, noAxisVars.groinModeReadings)
        assertEquals(v.groinCover, noAxisVars.groinCover)
        assertEquals(v.sentence, noAxisVars.sentence)
        // asym 单独改变 groinAxis，但依然不进 groinBulge 引用账
        val asymOnly = gradedOf(e.copy(orientation = kf(BodyOrientation.FLAT)))
        assertEquals(GroinAxis.SIDE, asymOnly.groinAxis)
        assertTrue(asymOnly.citations.none { it.variable in axisOnlyVars })
    }

    /** R2：真正参与隆起度的输入一个不少；公式未用的体脂不记入账。 */
    @Test
    fun `R2_真正参与隆起度的输入一个不少_公式未用不记账`() {
        val e = refAxisEvidence()
        val bulge = gradedOf(e).citations.map { it.variable }.toSet()
        assertTrue(
            "隆起度真输入缺项：$bulge",
            bulge.containsAll(
                sharedCoverVars + setOf(
                    MatrixVariable.BODY_CONTENT, MatrixVariable.BODY_SLACK,
                    MatrixVariable.STATE_ERECT, MatrixVariable.STATE_THERMAL, MatrixVariable.STATE_BUILD,
                ),
            ),
        )
        // 仅 bodyFat Known、方向/毛发/年龄 Absent：fatLevel/buildLevel 均不动 ⇒ STATE_BUILD 不记账
        val noBuildEffect = e.copy(fatDirection = af("875"), groinHair = af("807"), groinAge = af("815"))
        val vb = gradedOf(noBuildEffect)
        assertFalse(MatrixVariable.STATE_BUILD in vb.citations.map { it.variable }.toSet())
        assertEquals(gradedOf(e.copy(bodyFat = af("815"))).groinBulge, vb.groinBulge)
    }

    /** R2：走向轴账只含 axisOf 真正读到的输入，不含 STATE_ERECT／STATE_BUILD。 */
    @Test
    fun `R2_走向轴账不含ERECT与BUILD_含外裤贴合与阴囊读数来源`() {
        val v = gradedOf(refAxisEvidence())
        val axisVars = v.axisCitations.map { it.variable }.toSet()
        assertTrue(
            "走向轴真输入缺项：$axisVars",
            axisVars.containsAll(
                sharedCoverVars + axisOnlyVars + setOf(
                    MatrixVariable.BODY_CONTENT, MatrixVariable.BODY_SLACK, MatrixVariable.STATE_THERMAL,
                ),
            ),
        )
        assertFalse(MatrixVariable.STATE_ERECT in axisVars)
        assertFalse(MatrixVariable.STATE_BUILD in axisVars)
        assertFalse(MatrixVariable.BODY_SIZE in axisVars)
        assertFalse(MatrixVariable.BODY_PREPUCE in axisVars)
        assertFalse(MatrixVariable.OBSERVE_VIEW in axisVars)
    }

    /** R2：显式姿态读数时两轴都停记 content/slack；thermal 仍进隆起度、不进走向轴。 */
    @Test
    fun `R2_显式姿态读数时按真实使用收窄两轴引用`() {
        val e = refAxisEvidence().copy(poseReadings = refAxisStandReadings())
        val v = gradedOf(e)
        val bulge = v.citations.map { it.variable }.toSet()
        val axis = v.axisCitations.map { it.variable }.toSet()
        assertFalse(MatrixVariable.BODY_CONTENT in bulge)
        assertFalse(MatrixVariable.BODY_SLACK in bulge)
        assertTrue(MatrixVariable.STATE_THERMAL in bulge)
        assertFalse(MatrixVariable.BODY_CONTENT in axis)
        assertFalse(MatrixVariable.BODY_SLACK in axis)
        assertFalse(MatrixVariable.STATE_THERMAL in axis)
        assertTrue(axis.containsAll(axisOnlyVars + sharedCoverVars))
    }

    /** R2：弯腰 BendReading 推导姿态读数时两轴都不记 content/slack。 */
    @Test
    fun `R2_弯腰读数时两轴都不计content_slack`() {
        val bend = refAxisEvidence().copy(
            pose = kf(GroinPose.BEND),
            scrotContentTier = af("730"),
            scrotSlackTier = af("730"),
            bendReadings = listOf(
                BendReading(GroinObject.PENILE_OUTLINE, BendOutcome.SHOWN, BendBasis.FOLD, "衣褶没吞掉"),
                BendReading(GroinObject.SCROTUM, BendOutcome.SHOWN, BendBasis.WAIST, "低腰袋体仍显"),
            ),
        )
        val v = gradedOf(bend)
        val bulge = v.citations.map { it.variable }.toSet()
        val axis = v.axisCitations.map { it.variable }.toSet()
        assertFalse(MatrixVariable.BODY_CONTENT in bulge)
        assertFalse(MatrixVariable.BODY_SLACK in bulge)
        assertTrue(MatrixVariable.STATE_THERMAL in bulge)
        assertFalse(MatrixVariable.BODY_CONTENT in axis)
        assertFalse(MatrixVariable.BODY_SLACK in axis)
        assertFalse(MatrixVariable.STATE_THERMAL in axis)
        assertTrue(axis.containsAll(axisOnlyVars))
    }

    /** R1 敏感用例：引用账归轴归错，本用例即红（含负例自检，拒绝恒真判据）。 */
    @Test
    fun `R1_改引用账归轴就红_源码分支敏感用例`() {
        val body = citationsOfBody()
        assertTrue("判据须咬住真实归轴分支：${attributionViolations(body)}", attributionViolations(body).isEmpty())
        val moveOrientToBulge = body.replace(
            "GroinCitationAxis.BULGE -> {",
            "GroinCitationAxis.BULGE -> { add(MatrixVariable.BODY_ORIENT)",
        )
        assertTrue("负例一须被咬住", attributionViolations(moveOrientToBulge).isNotEmpty())
        val dropAsymFromAxis = body.replace("add(MatrixVariable.BODY_ASYM)", "")
        assertTrue("负例二须被咬住", attributionViolations(dropAsymFromAxis).isNotEmpty())
        val moveErectToAxis = body.replace(
            "GroinCitationAxis.AXIS -> {",
            "GroinCitationAxis.AXIS -> { add(MatrixVariable.STATE_ERECT)",
        )
        assertTrue("负例三须被咬住", attributionViolations(moveErectToAxis).isNotEmpty())
    }

    private fun citationsOfBody(): String {
        val file = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/state/projection/GroinChecks.kt")
        val text = file.readText(Charsets.UTF_8)
        val start = text.indexOf("fun citationsOf(")
        assertTrue("找不到 citationsOf", start >= 0)
        val pOpen = text.indexOf('(', start)
        val pClose = matchDelim(text, pOpen, '(', ')')
        val bOpen = text.indexOf('{', pClose + 1)
        assertTrue("找不到函数体", bOpen >= 0)
        val bClose = matchDelim(text, bOpen, '{', '}')
        return text.substring(bOpen + 1, bClose)
    }

    /** 配平 delimiter，跳过字符串字面量（避免参数默认值/插值里的括号误配）。 */
    private fun matchDelim(text: String, start: Int, open: Char, close: Char): Int {
        var depth = 0
        var i = start
        var inStr = false
        while (i < text.length) {
            val c = text[i]
            if (inStr) {
                if (c == '\\') { i += 2; continue }
                if (c == '"') inStr = false
            } else {
                when (c) {
                    '"' -> inStr = true
                    open -> depth++
                    close -> { depth--; if (depth == 0) return i }
                }
            }
            i++
        }
        error("配平失败：$open")
    }

    private fun attributionViolations(body: String): List<String> {
        val out = ArrayList<String>()
        val whenAt = body.indexOf("when (axis)")
        if (whenAt < 0) return listOf("找不到 when(axis) 分轴")
        val before = body.substring(0, whenAt)
        val bulgeAt = body.indexOf("GroinCitationAxis.BULGE ->", whenAt)
        val axisAt = body.indexOf("GroinCitationAxis.AXIS ->", bulgeAt)
        if (bulgeAt < 0 || axisAt < 0) return listOf("找不到两轴分支")
        val bulgeBranch = body.substring(bulgeAt, axisAt)
        val axisBranch = body.substring(axisAt)
        listOf("BODY_ORIENT", "BODY_ASYM").forEach { v ->
            if ("MatrixVariable.$v" in before || "MatrixVariable.$v" in bulgeBranch) out += "$v 落进 BULGE 账"
            if ("MatrixVariable.$v" !in axisBranch) out += "$v 未进 AXIS 账"
        }
        listOf("STATE_ERECT", "STATE_BUILD").forEach { v ->
            if ("MatrixVariable.$v" !in bulgeBranch) out += "$v 未进 BULGE 账"
            if ("MatrixVariable.$v" in axisBranch) out += "$v 落进 AXIS 账"
        }
        return out
    }
}
