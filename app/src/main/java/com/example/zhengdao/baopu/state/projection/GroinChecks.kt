// GZAG · 抱朴 · :policy · 第875批（2026-12-25）· 原创纯判定。
//
// 875 主判据：
// · 三层不混算：本体形状只作引用、衣物可见度（687）只作一致性互检；
// · 不许由本体直接推外观：须≥两项驱动（本体＋衣物 或 体脂＋姿势），且 groinBulge 至少引用三条、
//   跨 A/B/C 三侧（不足只提示，§八①）；体脂方向必须写明（缺 ⇒ 提示，§四⑤）；
// · 五字段齐、groinMode 三档分别给（缺 ⇒ 红）；只给姿态不给裤型 ⇒ 红；
// · §七两对象姿态纠正、§八十四变量完整性矩阵。
// 2026-12-26 返修：上游关键变量缺位走 Absent＋pending（不猜档）；引用只算真正读到且 Known 的变量。
// 2026-12-26 第1514批：引用账按输出轴（groinBulge／groinAxis）隔离，逐项与真实使用一致。
package com.example.zhengdao.baopu.state.projection

import com.example.zhengdao.baopu.body.SilhouetteTier
import com.example.zhengdao.baopu.state.garment.Tightness

internal object GroinChecks {

    fun judge(e: GroinEvidence): GroinVerdict {
        val pose = e.pose.knownOrNull()
            ?: return GroinVerdict.Absent(listOf("groinPose"), setOf("pending:875"), emptyList())
        val matrix = GroinMatrixReader.read(e)
        val inputReds = collectInputReds(e, matrix)
        val fits = GroinMode.entries.associateWith { GroinGradeTable.coverFit(it, e) }
        val missingModes = fits.filterValues { it == null }.keys.toList()
        // 派工单 §四①：groinMode 必须三档分别给，缺 ⇒ 红（不再悄悄缺项后转 Absent）。
        val modeReds = missingModes.map { mode ->
            red("GROIN_MODE_MISSING", "groinMode 必须三档分别给：缺${mode.label}档（覆盖侧输入不足）⇒ 红")
        }
        if (inputReds.isNotEmpty() || modeReds.isNotEmpty()) return GroinVerdict.Refused(inputReds + modeReds)

        val poseReadings = resolvePoseReadings(e, pose)
        val missing = missingInputs(e, pose, poseReadings)
        if (missing.isNotEmpty()) {
            // 上游关键变量缺位：Absent＋真实 pending，不拿 null 当默认档。
            return GroinVerdict.Absent(missing, matrix.pendingTickets() + "pending:875", absentHints(pose, missing))
        }

        val state = e.groinState.knownOrNull() ?: error("missingInputs 已拦截 groinState")
        val thermal = e.groinThermal.knownOrNull() ?: error("missingInputs 已拦截 groinThermal")
        val modeBulges = gradeModes(e, pose, poseReadings, fits, state, thermal)
        val verdictReds = collectVerdictReds(e, pose, poseReadings, modeBulges)
        if (verdictReds.isNotEmpty()) return GroinVerdict.Refused(verdictReds)

        val outerFit = fits.getValue(GroinMode.OUTERWEAR) ?: error("missingModes 已拦截外裤贴合档")
        val primary = modeBulges.first { it.mode == GroinMode.OUTERWEAR }.bulge
        val scrotum = poseReadings.first { it.target == GroinObject.SCROTUM }.outcome
        val citations = citationsOf(e, pose, matrix, GroinCitationAxis.BULGE)
        val axisCitations = citationsOf(e, pose, matrix, GroinCitationAxis.AXIS)
        val hints = collectHints(e, pose, poseReadings, primary, citations)
        val data = GroinVerdictData(
            groinBulge = primary,
            groinModeReadings = modeBulges,
            groinAxis = GroinGradeTable.axisOf(
                e.orientation.knownOrNull(), e.groinAsym.knownOrNull(), outerFit, pose, scrotum,
            ),
            groinCover = GroinGradeTable.coverShape(outerFit, pose, state, scrotum),
            groinPose = pose,
            poseReadings = poseReadings,
            bendReadings = resolveBendReadings(e, pose),
            citations = citations,
            axisCitations = axisCitations,
            hints = hints,
            matrix = matrix,
            sentence = "",
        )
        return GroinVerdict.Graded(data.copy(sentence = GroinTextGuard.sentenceOf(data)), hints)
    }

    /**
     * 两对象姿态读数：显式读数优先；弯腰（§七④）只认 BendReading，
     * 由 SHOWN/SUPPRESSED 变成「明显/不显」并进入 poseRank → 最终档。
     */
    fun resolvePoseReadings(e: GroinEvidence, pose: GroinPose): List<PoseObjectReading> =
        GroinObject.entries.mapNotNull { target ->
            val explicit = if (pose == GroinPose.BEND) {
                null
            } else {
                e.poseReadings.firstOrNull { it.target == target && it.pose == pose }
            }
            explicit ?: if (pose == GroinPose.BEND) {
                bendPoseReading(e, target)
            } else {
                GroinPoseTable.expected(
                    target, pose, e.groinThermal.knownOrNull(), e.scrotSlackTier.knownOrNull(),
                    e.scrotContentTier.knownOrNull(),
                )?.let { PoseObjectReading(target, pose, it, "§七姿态表·${target.label}·${pose.label}") }
            }
        }

    private fun bendPoseReading(e: GroinEvidence, target: GroinObject): PoseObjectReading? {
        val reading = GroinPoseTable.bendReadingOf(e, target) ?: return null
        return PoseObjectReading(
            target, GroinPose.BEND, GroinPoseTable.poseOutcomeOf(reading.outcome),
            "§七④·${reading.basis.label}·${reading.detail}",
        )
    }

    fun resolveBendReadings(e: GroinEvidence, pose: GroinPose): List<BendReading> =
        if (pose == GroinPose.BEND) GroinObject.entries.mapNotNull { GroinPoseTable.bendReadingOf(e, it) }
        else emptyList()

    /** 输入侧硬判据（红）。缺输入不是红：只有明文的硬规则（姿势无裤型/数值/顶起无状态）才在这里拒档。 */
    private fun collectInputReds(e: GroinEvidence, matrix: GroinMatrix): List<GroinFinding> {
        val out = ArrayList<GroinFinding>()
        if (e.groinPants is GroinField.Absent) {
            out += red("POSE_WITHOUT_PANTS", "只给姿态不给裤型 ⇒ 红；裤型/裤腰是决定性变量")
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

    /**
     * 哪些是「关键变量」：真正决定档位读数的输入。
     * 缺 state / thermal，或缺推导姿态读数所需的 content/slack → Absent（待补，不猜）。
     * 明确给了 poseReadings 时，content/slack 不参与本次推导，缺了也不必拦。
     */
    private fun missingInputs(e: GroinEvidence, pose: GroinPose, poseReadings: List<PoseObjectReading>): List<String> {
        val out = ArrayList<String>()
        if (e.groinState !is GroinField.Known) out += "groinState"
        if (e.groinThermal !is GroinField.Known) out += "groinThermal"
        GroinObject.entries.forEach { target ->
            if (poseReadings.any { it.target == target }) return@forEach
            if (pose == GroinPose.BEND) {
                out += "bendReadings:${target.name}"
                return@forEach
            }
            when (target) {
                GroinObject.PENILE_OUTLINE -> out += "poseReadings:${target.name}"
                GroinObject.SCROTUM -> {
                    val before = out.size
                    if (e.scrotSlackTier !is GroinField.Known) out += "scrotSlackTier"
                    if (e.scrotContentTier !is GroinField.Known) out += "scrotContentTier"
                    if (e.groinThermal !is GroinField.Known) out += "groinThermal"
                    if (out.size == before) out += "poseReadings:${target.name}"
                }
            }
        }
        return out.distinct()
    }

    /** 弯腰缺 BendReading：只出「提示」（§七④），不按红拒档。 */
    private fun absentHints(pose: GroinPose, missing: List<String>): List<GroinFinding> {
        if (pose != GroinPose.BEND) return emptyList()
        return GroinObject.entries
            .filter { "bendReadings:${it.name}" in missing }
            .map {
                hint(
                    "BEND_BASIS_MISSING",
                    "${it.label}弯腰须落显/不显之一并给裤腰/衣褶/前倾角依据 ⇒ 缺依据只提示",
                )
            }
    }

    /** 三档分别给（裸／内裤／外裤）；state/thermal 已由 missingInputs 保证非空。 */
    private fun gradeModes(
        e: GroinEvidence,
        pose: GroinPose,
        poseReadings: List<PoseObjectReading>,
        fits: Map<GroinMode, CoverFit?>,
        state: ErectState,
        thermal: ThermalTightness,
    ): List<ModeBulge> {
        val rank = poseReadings.maxOf { it.outcome.rank }
        val hair = e.groinHair.knownOrNull()
        val age = e.groinAge.knownOrNull()
        val bodyFat = e.bodyFat.knownOrNull()
        val fatDir = e.fatDirection.knownOrNull()
        return GroinMode.entries.map { mode ->
            val fit = fits.getValue(mode) ?: error("missingModes 已拦截 ${mode.label} 贴合档")
            val waist = when (mode) {
                GroinMode.BARE -> null
                GroinMode.UNDERWEAR -> e.underwearCover.knownOrNull()?.waist
                GroinMode.OUTERWEAR -> e.groinPants.knownOrNull()?.waist
            }
            val bulge = GroinGradeTable.gradeMode(
                mode, fit, rank, state, fatDir, thermal, hair, age, bodyFat, waist,
            )
            val basis = listOf(
                "覆盖=${fit.label}",
                "姿态=${pose.label}",
                "勃起态=${state.label}",
                "体脂方向=${fatDir?.label ?: "未给"}",
            ).joinToString("＋")
            ModeBulge(mode, bulge, basis)
        }
    }

    /**
     * 引用账按输出轴隔离：只记「本次该轴判档真正读到、且状态 KNOWN」的矩阵变量。
     * 不含观察侧、不含 None/Absent、不算 POSE 占位（pose 是读数的姿态轴，不是矩阵驱动）。
     *
     * - [GroinCitationAxis.BULGE]：coverFit(OUTERWEAR)＋gradeMode（state/thermal/build/waist）
     *   ＋推导姿态读数所需 content/slack；不含 BODY_ORIENT／BODY_ASYM（只进 axisOf）。
     * - [GroinCitationAxis.AXIS]：axisOf 的 orientation/asym＋外裤贴合档＋阴囊姿态读数来源；
     *   不含 STATE_ERECT／STATE_BUILD（不进 axisOf）。
     */
    fun citationsOf(
        e: GroinEvidence,
        pose: GroinPose,
        matrix: GroinMatrix,
        axis: GroinCitationAxis = GroinCitationAxis.BULGE,
    ): List<GroinCitation> {
        val used = LinkedHashMap<MatrixVariable, String>()
        fun add(v: MatrixVariable, basis: String? = null) = addKnown(used, matrix, v, basis)

        // 共用：外裤贴合档 coverFit(OUTERWEAR) 真读这四项，同时进入 gradeMode 与 axisOf
        add(MatrixVariable.COVER_PANTS)
        add(MatrixVariable.COVER_LAYERS)
        add(MatrixVariable.COVER_FABRIC)
        add(MatrixVariable.COVER_SEAM)

        if (scrotumDerived(e, pose)) {
            // GroinPoseTable.expected(SCROTUM) 真读 content/slack/thermal
            add(MatrixVariable.BODY_CONTENT)
            add(MatrixVariable.BODY_SLACK)
            if (axis == GroinCitationAxis.AXIS) add(MatrixVariable.STATE_THERMAL)
        }
        when (axis) {
            GroinCitationAxis.BULGE -> {
                add(MatrixVariable.STATE_ERECT)
                add(MatrixVariable.STATE_THERMAL)
                if (buildUsed(e)) add(MatrixVariable.STATE_BUILD, buildBasisOf(e))
            }
            GroinCitationAxis.AXIS -> {
                add(MatrixVariable.BODY_ORIENT)
                add(MatrixVariable.BODY_ASYM)
            }
        }

        return used.map { (v, b) ->
            GroinCitation(v.side, v, driverOf(v, e), "${v.fieldKey}=$b", v.ticket, axis)
        }
    }

    private fun addKnown(
        used: MutableMap<MatrixVariable, String>,
        matrix: GroinMatrix,
        v: MatrixVariable,
        basis: String? = null,
    ) {
        if (matrix.cellOf(v).state != MatrixCellState.KNOWN) return
        if (v !in used) used[v] = basis ?: matrix.cellOf(v).value
    }

    /** 阴囊姿态读数是否由 GroinPoseTable.expected 推导（而非显式读数或 BendReading）。 */
    private fun scrotumDerived(e: GroinEvidence, pose: GroinPose): Boolean =
        pose != GroinPose.BEND &&
            e.poseReadings.none { it.target == GroinObject.SCROTUM && it.pose == pose }

    /** STATE_BUILD 真进入 gradeMode 的体脂/毛发/年龄条件。 */
    private fun buildUsed(e: GroinEvidence): Boolean =
        e.groinHair.knownOrNull() != null || e.groinAge.knownOrNull() != null ||
            (e.bodyFat.knownOrNull() != null && e.fatDirection.knownOrNull() != null)

    private fun buildBasisOf(e: GroinEvidence): String = listOfNotNull(
        e.bodyFat.knownOrNull()?.let { "体脂${it.label}" },
        e.fatDirection.knownOrNull()?.let { "方向${it.label}" },
        e.groinHair.knownOrNull()?.let { "毛发${it.label}" },
        e.groinAge.knownOrNull()?.let { "年龄${it.label}" },
    ).joinToString("·")

    private fun driverOf(v: MatrixVariable, e: GroinEvidence): DriverKind = when (v) {
        MatrixVariable.BODY_ORIENT, MatrixVariable.BODY_SIZE,
        MatrixVariable.BODY_PREPUCE, MatrixVariable.BODY_CONTENT,
        MatrixVariable.BODY_SLACK, MatrixVariable.BODY_ASYM -> DriverKind.BODY
        MatrixVariable.COVER_PANTS, MatrixVariable.COVER_LAYERS,
        MatrixVariable.COVER_FABRIC, MatrixVariable.COVER_SEAM -> DriverKind.COVER
        MatrixVariable.STATE_ERECT -> DriverKind.STATE
        MatrixVariable.STATE_THERMAL -> DriverKind.THERMAL
        MatrixVariable.STATE_BUILD -> when {
            e.bodyFat is GroinField.Known || e.fatDirection is GroinField.Known -> DriverKind.BODYFAT
            e.groinHair is GroinField.Known -> DriverKind.HAIR
            else -> DriverKind.STATE
        }
        MatrixVariable.OBSERVE_VIEW -> DriverKind.STATE
    }

    /** 出档侧硬判据：687 一致性、阴囊低显须有依据（用 SCROTUM 实际 outcome，不是外裤档）。 */
    private fun collectVerdictReds(
        e: GroinEvidence,
        pose: GroinPose,
        poseReadings: List<PoseObjectReading>,
        modes: List<ModeBulge>,
    ): List<GroinFinding> {
        val out = ArrayList<GroinFinding>()
        val outer = modes.first { it.mode == GroinMode.OUTERWEAR }.bulge
        val visible = e.visibility687.knownOrNull()
        if (visible?.tier == SilhouetteTier.HIDDEN && outer == GroinBulge.STRONG) {
            out += red("VISIBILITY_CONTRADICTION", "687 判隐藏而本单判极明显 ⇒ 与衣物可见度矛盾")
        }
        val scrotum = poseReadings.first { it.target == GroinObject.SCROTUM }.outcome
        if (pose == GroinPose.STAND && scrotum == PoseOutcome.HIDDEN) {
            val tightSlack = e.scrotSlackTier.knownOrNull() == ScrotTier.T0
            val tightUnderwear = e.underwearCover.knownOrNull()?.tightness == Tightness.TIGHT
            val leanContent = e.scrotContentTier.knownOrNull() == ScrotTier.T0
            val cold = e.groinThermal.knownOrNull() == ThermalTightness.COLD_TIGHT
            if (!tightSlack && !tightUnderwear && !leanContent && !cold) {
                out += red(
                    "SCROTUM_LOW_WITHOUT_TIGHT_SLACK",
                    "阴囊不显须由 slackTier 紧／contentTier 少／冷缩／紧内裤推出，不许凭空",
                )
            }
        }
        return out
    }

    /** 提示（不拒绝出档，按 875 §四⑤／§七／§八①）。 */
    private fun collectHints(
        e: GroinEvidence,
        pose: GroinPose,
        poseReadings: List<PoseObjectReading>,
        primary: GroinBulge,
        citations: List<GroinCitation>,
    ): List<GroinFinding> =
        citationHints(e, citations) + claimHints(e) + poseHints(e, pose, poseReadings, primary)

    /** 提示路径只吃 groinBulge 引用账；走向轴变量不参与隆起度的三侧/两驱动核对。 */
    private fun citationHints(e: GroinEvidence, bulgeCitations: List<GroinCitation>): List<GroinFinding> {
        val out = ArrayList<GroinFinding>()
        val sides = bulgeCitations.map { it.side }.toSet()
        if (bulgeCitations.size < 3 || !sides.containsAll(listOf(MatrixSide.BODY, MatrixSide.COVER, MatrixSide.STATE))) {
            out += hint("CITATION_INSUFFICIENT", "groinBulge 判定须≥3条真实引用且跨本体/覆盖/状态三侧 ⇒ 提示")
        }
        val drivers = bulgeCitations.map { it.driver }.toSet() + DriverKind.POSE
        val bodyCover = DriverKind.BODY in drivers && DriverKind.COVER in drivers
        val fatPose = DriverKind.BODYFAT in drivers && DriverKind.POSE in drivers
        if (!bodyCover && !fatPose) {
            out += hint("DRIVER_INSUFFICIENT", "至少两项驱动（本体＋衣物 或 体脂＋姿势）不足 ⇒ 提示")
        }
        if (e.bodyFat is GroinField.Known && e.fatDirection !is GroinField.Known) {
            out += hint("FAT_DIR_MISSING", "体脂驱动必须写明方向（抚平／反而更鼓）⇒ 提示")
        }
        return out
    }

    private fun claimHints(e: GroinEvidence): List<GroinFinding> {
        val out = ArrayList<GroinFinding>()
        val claim = e.claimText.orEmpty()
        if (GroinTextGuard.hasVagueTerms(claim)) {
            out += hint("VAGUE_CLAIM", "claimText 含模糊词 ⇒ 提示")
        }
        if (GroinTextGuard.claimsGenericGroin(claim)) {
            out += hint("OBJECTS_NOT_SPLIT", "只写「裆部明显」⇒ 提示：阴茎轮廓与阴囊须分别给")
        }
        if (GroinTextGuard.claimsContourWithoutSurface(claim, e.groinSeam, e.groinFabric)) {
            out += hint("CONTOUR_WITHOUT_SEAM_OR_FABRIC", "写「轮廓」却不给 groinSeam 或材质 ⇒ 提示")
        }
        return out
    }

    private fun poseHints(
        e: GroinEvidence,
        pose: GroinPose,
        poseReadings: List<PoseObjectReading>,
        primary: GroinBulge,
    ): List<GroinFinding> {
        val out = ArrayList<GroinFinding>()
        val seated = pose == GroinPose.SIT || pose == GroinPose.SQUAT
        val penile = poseReadings.first { it.target == GroinObject.PENILE_OUTLINE }.outcome
        val scrotum = poseReadings.first { it.target == GroinObject.SCROTUM }.outcome
        if (seated && penile.rank >= PoseOutcome.STRONG.rank) {
            out += hint("SIT_SQUAT_PENILE_EXTREME", "坐/蹲写阴茎极显 ⇒ 提示：须给紧身裤/半勃依据")
        }
        val cold = e.groinThermal.knownOrNull() == ThermalTightness.COLD_TIGHT
        val tightUnderwear = e.underwearCover.knownOrNull()?.tightness == Tightness.TIGHT
        if (seated && scrotum == PoseOutcome.HIDDEN && !cold && !tightUnderwear) {
            out += hint("SIT_SQUAT_SCROTUM_NOT_VISIBLE", "坐/蹲写阴囊不显 ⇒ 提示：须给冷缩/紧内裤依据")
        }
        if (primary == GroinBulge.STRONG && e.groinSeam !is GroinField.Known) {
            out += hint("STRONG_WITHOUT_SEAM", "极明显却未给裆缝 ⇒ 提示：轮廓多来自缝与布")
        }
        return out
    }

    private fun red(code: String, detail: String): GroinFinding = GroinFinding(FindingLevel.RED, code, detail)
    private fun hint(code: String, detail: String): GroinFinding = GroinFinding(FindingLevel.HINT, code, detail)
}
