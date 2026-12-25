// GZAG · 抱朴 · :policy · 第875批（2026-12-25）· 原创纯判定。
//
// 875 主判据：
// · 三层不混算：本体形状只作引用、衣物可见度（687）只作一致性互检；
// · 不许由本体直接推外观：须≥两项驱动（本体＋衣物 或 体脂＋姿势），且 groinBulge 至少引用三条、
//   跨 A/B/C 三侧；体脂方向必须写明；
// · 五字段齐、groinMode 三档分别给；只给姿态不给裤型 ⇒ 红；
// · §七两对象姿态纠正、§八十四变量完整性矩阵。
package com.example.zhengdao.baopu.state.projection

import com.example.zhengdao.baopu.body.SilhouetteTier
import com.example.zhengdao.baopu.state.garment.Tightness

internal object GroinChecks {

    fun judge(e: GroinEvidence): GroinVerdict {
        val pose = e.pose.knownOrNull()
            ?: return GroinVerdict.Absent(listOf("groinPose"), setOf("pending:875"), emptyList())
        val matrix = GroinMatrixReader.read(e)
        val inputReds = collectInputReds(e, pose, matrix)
        if (inputReds.isNotEmpty()) return GroinVerdict.Refused(inputReds)

        val poseReadings = resolvePoseReadings(e, pose)
        val bendReadings = resolveBendReadings(e, pose)
        val modeBulges = gradeModes(e, pose, poseReadings)
        val verdictReds = collectVerdictReds(e, pose, matrix, poseReadings, modeBulges)
        if (verdictReds.isNotEmpty()) return GroinVerdict.Refused(verdictReds)

        val missing = modeBulges.mapNotNull { it.missing }
        if (missing.isNotEmpty()) {
            val pending = matrix.pendingTickets() + if (missing.isNotEmpty()) setOf("pending:875") else emptySet()
            return GroinVerdict.Absent(missing, pending, emptyList())
        }

        val primary = modeBulges.first { it.mode == GroinMode.OUTERWEAR }.bulge!!
        val scrotum = poseReadings.first { it.target == GroinObject.SCROTUM }.outcome
        val fit = GroinGradeTable.coverFit(GroinMode.OUTERWEAR, e) ?: CoverFit.BARE
        val hints = collectHints(e, pose, poseReadings, primary)
        val data = GroinVerdictData(
            groinBulge = primary,
            groinModeReadings = modeBulges.map { ModeBulge(it.mode, it.bulge!!, it.basis) },
            groinAxis = GroinGradeTable.axisOf(
                e.orientation.knownOrNull(), e.groinAsym.knownOrNull(), fit, pose, scrotum,
            ),
            groinCover = GroinGradeTable.coverShape(fit, pose, e.groinState.knownOrNull(), scrotum),
            groinPose = pose,
            poseReadings = poseReadings,
            bendReadings = bendReadings,
            citations = citationsOf(e, pose, matrix),
            hints = hints,
            matrix = matrix,
            sentence = "",
        )
        return GroinVerdict.Graded(data.copy(sentence = GroinTextGuard.sentenceOf(data)), hints)
    }

    /** 两对象姿态读数：显式读数优先，缺省按 §七表推出，保证两对象分别给。 */
    fun resolvePoseReadings(e: GroinEvidence, pose: GroinPose): List<PoseObjectReading> =
        GroinObject.entries.map { target ->
            e.poseReadings.firstOrNull { it.target == target && it.pose == pose }
                ?: PoseObjectReading(
                    target, pose,
                    GroinPoseTable.expected(target, pose, e.groinThermal.knownOrNull(), e.scrotSlackTier.knownOrNull()),
                    "§七姿态表·${target.label}·${pose.label}",
                )
        }

    fun resolveBendReadings(e: GroinEvidence, pose: GroinPose): List<BendReading> =
        if (pose == GroinPose.BEND) GroinObject.entries.mapNotNull { GroinPoseTable.bendReadingOf(e, it) }
        else emptyList()

    /** 输入侧硬判据（红）。 */
    private fun collectInputReds(e: GroinEvidence, pose: GroinPose, matrix: GroinMatrix): List<GroinFinding> {
        val out = ArrayList<GroinFinding>()
        if (e.groinPants is GroinField.Absent) {
            out += red("POSE_WITHOUT_PANTS", "只给姿态不给裤型 ⇒ 红；裤型/裤腰是决定性变量")
        }
        if (e.bodyFat is GroinField.Known && e.fatDirection !is GroinField.Known) {
            out += red("FAT_DIR_MISSING", "体脂驱动必须写明方向（抚平／反而更鼓）")
        }
        if (pose == GroinPose.BEND) {
            GroinObject.entries.forEach { target ->
                if (GroinPoseTable.bendReadingOf(e, target) == null) {
                    out += red("BEND_OUTCOME_UNDECIDED", "${target.label}弯腰须落显/不显之一并给裤腰/衣褶/前倾角依据")
                }
            }
        }
        val claim = e.claimText.orEmpty()
        if (GroinTextGuard.hasNumericMeasurement(claim)) {
            out += red("NUMERIC_MEASUREMENT", "外观隆起禁数值（cm/角度）")
        }
        if (GroinTextGuard.claimsLiftWithoutState(claim, e.groinState)) {
            out += red("TOP_LIFT_WITHOUT_STATE", "写「顶起」却未标 groinState（软/半勃/硬）⇒ 红")
        }
        if (GroinMatrixContract.violations().isNotEmpty()) {
            out += red("MATRIX_CONTRACT", "十四变量四侧矩阵目录自检失败")
        }
        if (matrix.cells.size != MatrixVariable.COUNT) {
            out += red("MATRIX_SIZE", "完整性矩阵必须十四变量齐")
        }
        return out
    }

    /** 三档分别给（裸／内裤／外裤）；任一档缺覆盖输入即收集缺项，不编数值。 */
    private fun gradeModes(
        e: GroinEvidence,
        pose: GroinPose,
        poseReadings: List<PoseObjectReading>,
    ): List<GradedMode> {
        val rank = poseReadings.maxOf { it.outcome.rank }
        return GroinMode.entries.map { mode ->
            val fit = GroinGradeTable.coverFit(mode, e)
            if (fit == null) {
                GradedMode(mode, null, "缺覆盖侧输入", "$mode 档覆盖输入不足")
            } else {
                val bulge = GroinGradeTable.gradeMode(
                    mode, fit, rank, e.groinState.knownOrNull(), e.fatDirection.knownOrNull(),
                    e.groinThermal.knownOrNull(),
                )
                val basis = listOf(
                    "覆盖=${fit.label}",
                    "姿态=${pose.label}",
                    "体脂方向=${e.fatDirection.knownOrNull()?.label ?: "未给"}",
                ).joinToString("＋")
                GradedMode(mode, bulge, basis, null)
            }
        }
    }

    /** 引用账：≥3 条、跨 A/B/C 三侧，且姿势不混进观察侧。 */
    fun citationsOf(e: GroinEvidence, pose: GroinPose, matrix: GroinMatrix): List<GroinCitation> {
        val out = ArrayList<GroinCitation>()
        matrix.cells.forEach { cell ->
            if (cell.variable.side == MatrixSide.OBSERVE || cell.state == MatrixCellState.ABSENT) return@forEach
            val driver = driverOf(cell.variable, e)
            out += GroinCitation(
                cell.variable.side, cell.variable, driver,
                "${cell.variable.fieldKey}=${cell.value}", cell.variable.ticket,
            )
        }
        out += GroinCitation(MatrixSide.STATE, null, DriverKind.POSE, "groinPose=${pose.label}", "875")
        return out
    }

    private fun driverOf(v: MatrixVariable, e: GroinEvidence): DriverKind = when (v) {
        MatrixVariable.BODY_ORIENT, MatrixVariable.BODY_SIZE,
        MatrixVariable.BODY_PREPUCE, MatrixVariable.BODY_CONTENT,
        MatrixVariable.BODY_SLACK, MatrixVariable.BODY_ASYM -> DriverKind.BODY
        MatrixVariable.COVER_PANTS, MatrixVariable.COVER_LAYERS,
        MatrixVariable.COVER_FABRIC, MatrixVariable.COVER_SEAM -> DriverKind.COVER
        MatrixVariable.STATE_ERECT -> DriverKind.STATE
        MatrixVariable.STATE_THERMAL -> DriverKind.THERMAL
        MatrixVariable.STATE_BUILD -> if (e.fatDirection is GroinField.Known) DriverKind.BODYFAT
        else if (e.groinHair is GroinField.Known) DriverKind.HAIR else DriverKind.STATE
        MatrixVariable.OBSERVE_VIEW -> DriverKind.STATE
    }

    /** 出档侧硬判据：驱动对、跨三侧引用、与 687 一致性、阴囊「不怎么显」须有依据。 */
    private fun collectVerdictReds(
        e: GroinEvidence,
        pose: GroinPose,
        matrix: GroinMatrix,
        poseReadings: List<PoseObjectReading>,
        modes: List<GradedMode>,
    ): List<GroinFinding> {
        val out = ArrayList<GroinFinding>()
        val citations = citationsOf(e, pose, matrix)
        val drivers = citations.map { it.driver }.toSet()
        val sides = citations.map { it.side }.toSet()
        if (citations.size < 3 || !sides.containsAll(listOf(MatrixSide.BODY, MatrixSide.COVER, MatrixSide.STATE))) {
            out += red("CITATION_INSUFFICIENT", "groinBulge 判定须≥3条引用且跨本体/覆盖/状态三侧")
        }
        val bodyCover = DriverKind.BODY in drivers && DriverKind.COVER in drivers
        val fatPose = DriverKind.BODYFAT in drivers && DriverKind.POSE in drivers
        if (!bodyCover && !fatPose) {
            out += red("DRIVER_INSUFFICIENT", "不许由本体直接推外观：须本体＋衣物 或 体脂＋姿势")
        }
        val visible = e.visibility687.knownOrNull()
        val outer = modes.first { it.mode == GroinMode.OUTERWEAR }.bulge
        if (visible?.tier == SilhouetteTier.HIDDEN && outer == GroinBulge.STRONG) {
            out += red("VISIBILITY_CONTRADICTION", "687 判隐藏而本单判极明显 ⇒ 与衣物可见度矛盾")
        }
        val scrotum = poseReadings.first { it.target == GroinObject.SCROTUM }.outcome
        val tightSlack = e.scrotSlackTier.knownOrNull() == ScrotTier.T0
        val cold = e.groinThermal.knownOrNull() == ThermalTightness.COLD_TIGHT
        if (outer == GroinBulge.NONE && !tightSlack && !cold) {
            out += red("SCROTUM_LOW_WITHOUT_TIGHT_SLACK", "阴囊「不怎么显」须由 slackTier 紧或冷缩推出，不许凭空")
        }
        return out
    }

    /** 提示（不拒绝出档，按 875 §四⑤／§七／§八）。 */
    private fun collectHints(
        e: GroinEvidence,
        pose: GroinPose,
        poseReadings: List<PoseObjectReading>,
        primary: GroinBulge,
    ): List<GroinFinding> {
        val out = ArrayList<GroinFinding>()
        val claim = e.claimText.orEmpty()
        if (GroinTextGuard.claimsGenericGroin(claim)) {
            out += hint("OBJECTS_NOT_SPLIT", "只写「裆部明显」⇒ 提示：阴茎轮廓与阴囊须分别给")
        }
        if (GroinTextGuard.claimsContourWithoutSurface(claim, e.groinSeam, e.groinFabric)) {
            out += hint("CONTOUR_WITHOUT_SEAM_OR_FABRIC", "写「轮廓」却不给 groinSeam 或材质 ⇒ 提示")
        }
        val seated = pose == GroinPose.SIT || pose == GroinPose.SQUAT
        val penile = poseReadings.first { it.target == GroinObject.PENILE_OUTLINE }.outcome
        val scrotum = poseReadings.first { it.target == GroinObject.SCROTUM }.outcome
        if (seated && penile.rank >= PoseOutcome.STRONG.rank) {
            out += hint("SIT_SQUAT_PENILE_EXTREME", "坐/蹲写阴茎极显 ⇒ 提示：须给紧身裤/半勃依据")
        }
        val cold = e.groinThermal.knownOrNull() == ThermalTightness.COLD_TIGHT
        val tightUnderwear = e.groinLayers.knownOrNull()?.innerTightness == Tightness.TIGHT
        if (seated && scrotum.rank <= PoseOutcome.HIDDEN.rank && !cold && !tightUnderwear) {
            out += hint("SIT_SQUAT_SCROTUM_NOT_VISIBLE", "坐/蹲写阴囊不显 ⇒ 提示：须给冷缩/紧内裤依据")
        }
        if (primary == GroinBulge.STRONG && e.groinSeam !is GroinField.Known) {
            out += hint("STRONG_WITHOUT_SEAM", "极明显却未给裆缝 ⇒ 提示：轮廓多来自缝与布")
        }
        return out
    }

    private fun red(code: String, detail: String): GroinFinding = GroinFinding(FindingLevel.RED, code, detail)
    private fun hint(code: String, detail: String): GroinFinding = GroinFinding(FindingLevel.HINT, code, detail)

    private data class GradedMode(
        val mode: GroinMode,
        val bulge: GroinBulge?,
        val basis: String,
        val missing: String?,
    )
}
