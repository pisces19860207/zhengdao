// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百一十六批 · 判据：R1–R7 ＋ 追加形状库差异下限 ＋ 眼镜／纹身／腋毛。
// 只回答「红不红、为什么红」：不修断言、不补档、不排序。零 IO、零时钟、零随机。
//
// 三态沿用 805 的 Verdict（过／须核／红）：红压须核、须核压过。
// 缺项由 FaceClaim 可空字段构造得出；同场差异由 scene() 两两比，不靠调用方自觉。
package com.example.zhengdao.baopu.state.face

import com.example.zhengdao.baopu.state.bodyparts.PubertyTier
import com.example.zhengdao.baopu.state.bodyparts.Verdict
import com.example.zhengdao.baopu.state.bodytype.AgeTier
import com.example.zhengdao.baopu.state.pubichair.DensityGrade
import com.example.zhengdao.baopu.state.pubichair.EdgeGrade

internal object FaceChecks {

    const val S1_COMPLETE: String = "F-S1-COMPLETE"
    const val S1_SHAPE: String = "F-S1-SHAPE-COMPLETE"
    const val S2_HANDSOME: String = "F-S2-DEFAULT-HANDSOME"
    const val S2_SCENE_COMBO: String = "F-S2-SCENE-COMBO"
    const val S2_REPEAT: String = "F-S2-REPEAT"
    const val S3_MOUTH_STATES: String = "F-S3-MOUTH-STATES"
    const val S3_MOUTH_DEFORM: String = "F-S3-MOUTH-DEFORM"
    const val HINT_MOUTH_MENTION: String = "F-HINT-MOUTH-MENTION"
    const val S4_HAIRLINE: String = "F-S4-HAIRLINE-CONFLICT"
    const val HINT_HAIR_OCC: String = "F-HINT-HAIR-OCC"
    const val HINT_HAIRLINE_YOUNG: String = "F-HINT-HAIRLINE-YOUNG"
    const val S4_BEARD_AGE: String = "F-S4-BEARD-AGE"
    const val HINT_BEARD_YOUNG: String = "F-HINT-BEARD-YOUNG"
    const val HINT_BEARD_OCC: String = "F-HINT-BEARD-OCC"
    const val S5_HAIR_COLOR: String = "F-S5-HAIR-COLOR"
    const val S5_AXILLARY_COLOR: String = "F-S5-AXILLARY-COLOR"
    const val S6_NUMERIC: String = "F-S6-NUMERIC"
    const val GUARD_EVAL: String = "F-GUARD-EVALUATION"
    const val GUARD_ATTRIBUTION: String = "F-GUARD-ATTRIBUTION"
    const val SHAPE_ALL_SAME: String = "F-SHAPE-ALL-SAME"
    const val SHAPE_DIFF: String = "F-SHAPE-DIFF-BELOW-MIN"
    const val HINT_ACCESSORY: String = "F-HINT-ACCESSORY-ONLY"
    const val HINT_TATTOO_POS: String = "F-HINT-TATTOO-NO-POS"
    const val TATTOO_COVER: String = "F-TATTOO-COVERAGE"
    const val TATTOO_TABOO: String = "F-TATTOO-TABOO"
    const val AX_SIDE: String = "F-AXILLARY-SIDE"
    const val AX_NO_STUBBLE: String = "F-AXILLARY-NO-STUBBLE"
    const val AX_SHAVED_DENSE: String = "F-AXILLARY-SHAVED-DENSE"
    const val S4_AX_AGE: String = "F-S4-AXILLARY-AGE"
    const val HINT_AX_AGE: String = "F-HINT-AXILLARY-AGE"
    const val AX_CHANGE: String = "F-AXILLARY-CHANGE"
    const val HAIR_CHANGE: String = "F-HAIR-CHANGE-NO-BASIS"
    const val HAIR_PARTING: String = "F-HAIR-PARTING"
    const val BEARD_LENGTH: String = "F-BEARD-LENGTH"
    const val GLASSES_GLARE: String = "F-GLASSES-GLARE"
    const val HINT_SYMMETRY: String = "F-HINT-SYMMETRY-NONE"
    const val HINT_AGE: String = "F-HINT-AGE-MISSING"

    /** 全量单角色判定，次序固定，便于夹具逐条对号。 */
    fun review(claim: FaceClaim): List<FaceFinding> {
        val out = ArrayList<FaceFinding>(20)
        completeness(claim)?.let { out += it }
        shapeCompleteness(claim)?.let { out += it }
        defaultHandsome(claim)?.let { out += it }
        out += textGates(claim)
        out += mouthChecks(claim)
        out += hairChecks(claim)
        out += beardChecks(claim)
        out += glassesChecks(claim)
        out += tattooChecks(claim)
        out += axillaryChecks(claim)
        symmetryHint(claim)?.let { out += it }
        ageHint(claim)?.let { out += it }
        return out
    }

    /** 三态合成：一红顶万绿。 */
    fun verdictOf(findings: List<FaceFinding>): Verdict = when {
        findings.any { it.verdict == Verdict.DENY } -> Verdict.DENY
        findings.any { it.verdict == Verdict.NEED_CHECK } -> Verdict.NEED_CHECK
        else -> Verdict.PASS
    }

    fun summary(findings: List<FaceFinding>): String {
        val pass = findings.count { it.verdict == Verdict.PASS }
        val hint = findings.count { it.verdict == Verdict.NEED_CHECK }
        val deny = findings.count { it.verdict == Verdict.DENY }
        return "过 " + cn(pass) + "／须核 " + cn(hint) + "／红 " + cn(deny)
    }

    private fun cn(n: Int): String = when {
        n < 10 -> CN_DIGITS[n]
        n < 20 -> "十" + if (n == 10) "" else CN_DIGITS[n - 10]
        else -> CN_DIGITS[n / 10] + "十" + if (n % 10 == 0) "" else CN_DIGITS[n % 10]
    }

    /** 单角色唯一出口：汇总一行＋逐条结论。 */
    fun sceneLine(claims: List<FaceClaim>): String {
        val findings = claims.flatMap { review(it) } + scene(claims)
        val head = summary(findings)
        FaceGuard.rejectDigits(head)
        findings.forEach { FaceGuard.rejectDigits(it.why) }
        return head + "\n" + findings.joinToString("\n") { it.line() }
    }

    private fun deny(code: String, why: String): FaceFinding = FaceFinding(Verdict.DENY, code, why)

    private fun hint(code: String, why: String): FaceFinding = FaceFinding(Verdict.NEED_CHECK, code, why)

    private fun ruleOf(code: String): String =
        FaceCatalog.CONTRADICTIONS.first { it.code == code }.rule

    // ── R1 五类齐（并含追加的眼镜／纹身／腋毛） ────────────────────────────

    private fun completeness(claim: FaceClaim): FaceFinding? {
        val missing = ArrayList<String>()
        if (claim.bone == null) missing += "脸型"
        if (claim.eyes == null) missing += "眼"
        if (claim.brows == null) missing += "眉"
        if (claim.nose == null) missing += "鼻"
        if (claim.ears == null) missing += "耳"
        if (claim.skin == null) missing += "皮肤"
        if (claim.mouth == null) missing += "嘴型"
        if (claim.hair == null) missing += "发型"
        if (claim.beard == null) missing += "胡须"
        if (claim.glasses == null) missing += "眼镜"
        if (claim.tattoo == null) missing += "纹身"
        if (claim.axillary == null) missing += "腋毛"
        if (missing.isEmpty()) return null
        return deny(
            S1_COMPLETE,
            claim.roleId + "：判据一 五类齐（并含眼镜／纹身／腋毛）：缺 " + missing.joinToString("、") +
                "——每类给档，不许拿默认档凑",
        )
    }

    /** 追加形状库：六组形状齐（缺一组 ⇒ 红）。 */
    private fun shapeCompleteness(claim: FaceClaim): FaceFinding? {
        val missing = ArrayList<String>()
        if (claim.eyes == null) missing += ShapeGroup.EYE.label
        if (claim.nose == null) missing += ShapeGroup.NOSE.label
        if (claim.mouth == null) missing += ShapeGroup.LIP.label
        if (claim.ears == null) missing += ShapeGroup.EAR.label
        if (claim.brows == null) missing += ShapeGroup.BROW.label
        if (claim.bone == null) missing += ShapeGroup.BONE.label
        if (missing.isEmpty()) return null
        return deny(
            S1_SHAPE,
            claim.roleId + "：六组五官形状不齐，缺 " + missing.joinToString("、") +
                "——" + FaceCatalog.SHAPE_REJECT,
        )
    }

    // ── R2 默认帅哥无依据 ⇒ 红 ────────────────────────────────────────────

    private fun defaultHandsome(claim: FaceClaim): FaceFinding? {
        if (claim.basis.isNotBlank()) return null
        val token = FaceGuard.defaultHandsomeHit(claim.note)
        val structural = FaceCatalog.isDefaultHandsome(claim)
        if (token == null && !structural) return null
        val what = token?.let { "描写里写了「" + it + "」" } ?: "整套配置是浓眉／高鼻梁／薄唇／三七分"
        return deny(
            S2_HANDSOME,
            claim.roleId + "：" + what + "，却没给依据——" + ruleOf("C-FACE-HANDSOME-NO-BASIS") +
                "（" + FaceGuard.DEFAULT_HANDSOME_REJECT + "）",
        )
    }

    // ── 文字闸：数值／颜值评价／归因 ──────────────────────────────────────

    private fun textGates(claim: FaceClaim): List<FaceFinding> {
        val text = claim.note + "｜" + (claim.tattoo?.note ?: "")
        val out = ArrayList<FaceFinding>(3)
        FaceGuard.numericHit(text)?.let { hit ->
            out += deny(
                S6_NUMERIC,
                claim.roleId + "：判据六 禁数值——命中「" + hit + "」；" + ruleOf("C-NUMERIC"),
            )
        }
        FaceGuard.evalHit(text)?.let { hit ->
            out += deny(GUARD_EVAL, claim.roleId + "：命中评价词「" + hit + "」——" + FaceGuard.EVAL_REJECT)
        }
        FaceGuard.attributionHit(text)?.let { hit ->
            out += deny(
                GUARD_ATTRIBUTION,
                claim.roleId + "：命中归因词「" + hit + "」——" + FaceGuard.ATTRIBUTION_REJECT,
            )
        }
        return out
    }

    // ── R3 嘴型四态：至少两态，形变可辨 ───────────────────────────────────

    private fun mouthChecks(claim: FaceClaim): List<FaceFinding> {
        val mouth = claim.mouth ?: return emptyList()
        val out = ArrayList<FaceFinding>(4)
        if (mouth.states.size < 2) {
            out += deny(
                S3_MOUTH_STATES,
                claim.roleId + "：嘴型至少含静息＋说话／笑／紧抿中的一态；现只有 " +
                    mouth.states.joinToString("、") { it.label },
            )
        }
        val rest = mouth.restPose
        MouthState.entries.filter { it != MouthState.REST }.forEach { state ->
            val pose = mouth.poseOf(state) ?: return@forEach
            val changed = when (state) {
                MouthState.SPEAK -> pose.speakChanged(rest)
                MouthState.SMILE -> pose.smileChanged(rest)
                MouthState.PRESS -> pose.pressChanged(rest)
                MouthState.REST -> true
            }
            if (!changed) {
                out += deny(
                    S3_MOUTH_DEFORM,
                    claim.roleId + "：嘴型「" + state.label + "」与静息态形变不可辨——" +
                        ruleOf("C-MOUTH-SHAPE-UNCHANGED"),
                )
            }
        }
        out += mouthMentionHints(claim, mouth)
        return out
    }

    private fun mouthMentionHints(claim: FaceClaim, mouth: MouthProfile): List<FaceFinding> {
        val out = ArrayList<FaceFinding>(3)
        val pairs = listOf(
            MouthState.SMILE to FaceGuard.smileHit(claim.note),
            MouthState.SPEAK to FaceGuard.speakHit(claim.note),
            MouthState.PRESS to FaceGuard.pressHit(claim.note),
        )
        pairs.forEach { (state, hit) ->
            if (hit != null && mouth.poseOf(state) == null) {
                out += hint(
                    HINT_MOUTH_MENTION,
                    claim.roleId + "：描写写了「" + hit + "」却没给「" + state.label +
                        "」态的形变——" + FaceGuard.MOUTH_MENTION_REJECT,
                )
            }
        }
        return out
    }

    // ── R4／R5 发型、胡须、颜色与年龄 ────────────────────────────────────

    private fun hairChecks(claim: FaceClaim): List<FaceFinding> {
        val hair = claim.hair ?: return emptyList()
        val out = ArrayList<FaceFinding>(6)
        if (hair.parting == PartingStyle.SIDE && hair.partingSide == Side.NONE) {
            out += deny(HAIR_PARTING, claim.roleId + "：侧分必须带方向（左／右）")
        }
        if (hair.hairline == Hairline.M_RECEDING && hair.front == FrontStyle.FULL_FRINGE) {
            out += deny(
                S4_HAIRLINE,
                claim.roleId + "：M型退发际线配齐刘海——" + ruleOf("C-HAIR-RECEDING-FRINGE"),
            )
        }
        if (hair.hairline == Hairline.M_RECEDING && claim.ageTier == AgeTier.YOUNG && claim.basis.isBlank()) {
            out += hint(
                HINT_HAIRLINE_YOUNG,
                claim.roleId + "：M型退与青年档联动，却没给依据——发际线要与年龄档一致",
            )
        }
        if (claim.work == WorkContext.CONSTRUCTION &&
            (hair.styling == Styling.SET || FaceGuard.greasyHit(claim.note) != null)
        ) {
            out += hint(
                HINT_HAIR_OCC,
                claim.roleId + "：工地场景写定型油头一丝不乱——" + ruleOf("C-HAIR-OCC-GREASY"),
            )
        }
        out += hairChangeChecks(claim, hair)
        colorAgeFinding(
            claim.roleId, "发色", hair.color, claim.ageTier, hair.grayBasis, hair.dyeBasis, S5_HAIR_COLOR,
        )?.let { out += it }
        return out
    }

    private fun hairChangeChecks(claim: FaceClaim, hair: HairProfile): List<FaceFinding> {
        val out = ArrayList<FaceFinding>(4)
        hair.changes.filter { it.basis.isBlank() }.forEach { change ->
            out += deny(HAIR_CHANGE, claim.roleId + "：头发变化「" + change.kind.label + "」没给时间依据")
        }
        val kinds = hair.changes.filter { it.basis.isNotBlank() }.map { it.kind }.toSet()
        if (hair.styling == Styling.WET && HairChangeKind.WET !in kinds) {
            out += deny(HAIR_CHANGE, claim.roleId + "：造型＝湿却没给「淋湿了」的时间依据")
        }
        val base = hair.baseline ?: return out
        out += hairBaselineFindings(claim, hair, base, kinds)
        return out
    }

    private fun hairBaselineFindings(
        claim: FaceClaim,
        hair: HairProfile,
        base: HairState,
        kinds: Set<HairChangeKind>,
    ): List<FaceFinding> {
        val out = ArrayList<FaceFinding>(4)
        if (hair.length.ordinal < base.length.ordinal && HairChangeKind.CUT !in kinds) {
            out += deny(HAIR_CHANGE, claim.roleId + "：头发变短却没给「剪了」的时间依据")
        }
        if (hair.length.ordinal > base.length.ordinal && HairChangeKind.GROW !in kinds) {
            out += deny(HAIR_CHANGE, claim.roleId + "：头发变长却没给「长了」的时间依据")
        }
        if (hair.color != base.color && HairChangeKind.DYE !in kinds) {
            out += deny(HAIR_CHANGE, claim.roleId + "：发色变了却没给「染了」的时间依据")
        }
        val styleChanged = hair.parting != base.parting || hair.texture != base.texture ||
            hair.front != base.front || hair.styling != base.styling
        val styleKinds = setOf(HairChangeKind.CUT, HairChangeKind.GROW, HairChangeKind.RESTYLE, HairChangeKind.WET)
        if (styleChanged && styleKinds.none { it in kinds }) {
            out += deny(HAIR_CHANGE, claim.roleId + "：发型变了却没给时间依据（剪了／长了／淋湿了／重梳了）")
        }
        return out
    }

    private fun colorAgeFinding(
        roleId: String,
        label: String,
        color: HairColor,
        ageTier: AgeTier?,
        grayBasis: String,
        dyeBasis: String,
        code: String,
    ): FaceFinding? {
        if (color == HairColor.DYED) {
            if (dyeBasis.isNotBlank()) return null
            return deny(code, roleId + "：" + label + "＝染却没给染发依据——" + ruleOf("C-HAIR-COLOR-AGE"))
        }
        val anyBasis = grayBasis.isNotBlank() || dyeBasis.isNotBlank()
        if (color == HairColor.GRAY) {
            if (ageTier == null) return hint(HINT_AGE, roleId + "：" + label + "＝灰白，但年龄档缺失，无法校验联动")
            if (ageTier == AgeTier.YOUNG && !anyBasis) {
                return deny(code, roleId + "：青年档写" + label + "＝灰白却无依据——" + ruleOf("C-HAIR-COLOR-AGE"))
            }
            if (ageTier == AgeTier.MID && !anyBasis) {
                return hint(code, roleId + "：中年档写" + label + "＝灰白，需补早白依据")
            }
            return null
        }
        if (ageTier == AgeTier.ELDER && dyeBasis.isBlank()) {
            return deny(
                code,
                roleId + "：老年档写" + label + "＝" + color.label + "却无染发依据——" + ruleOf("C-HAIR-COLOR-AGE"),
            )
        }
        return null
    }

    private fun beardChecks(claim: FaceClaim): List<FaceFinding> {
        val beard = claim.beard ?: return emptyList()
        val out = ArrayList<FaceFinding>(3)
        val noShape = beard.shape == BeardShape.NONE
        if (noShape != (beard.length == BeardLength.NONE)) {
            out += deny(BEARD_LENGTH, claim.roleId + "：胡须形态与长度档必须一致（无胡须⇔长度无）")
        }
        if (claim.ageTier == AgeTier.YOUNG && beard.shape == BeardShape.FULL) {
            if (beard.trim != BeardTrim.NATURAL) {
                out += deny(S4_BEARD_AGE, claim.roleId + "：少年档写全须修整——" + ruleOf("C-BEARD-YOUNG-FULL"))
            } else {
                out += hint(HINT_BEARD_YOUNG, claim.roleId + "：少年档写全须（自然），需依据")
            }
        }
        if (claim.work == WorkContext.CONSTRUCTION &&
            beard.shape == BeardShape.FULL && beard.trim == BeardTrim.NEAT
        ) {
            out += hint(HINT_BEARD_OCC, claim.roleId + "：工地场景写全须精修，与职业场景不一致")
        }
        return out
    }

    // ── 眼镜与纹身外观档 ──────────────────────────────────────────────────

    private fun glassesChecks(claim: FaceClaim): List<FaceFinding> {
        val glasses = claim.glasses ?: return emptyList()
        val lensless = glasses.frame == GlassesFrame.NONE || glasses.frame == GlassesFrame.CONTACT
        if (lensless && glasses.glare != LensGlare.NONE) {
            return listOf(
                deny(
                    GLASSES_GLARE,
                    claim.roleId + "：镜框＝" + glasses.frame.label + " 却标镜片反光＝" + glasses.glare.label,
                ),
            )
        }
        return emptyList()
    }

    private fun tattooChecks(claim: FaceClaim): List<FaceFinding> {
        val tattoo = claim.tattoo ?: return emptyList()
        val out = ArrayList<FaceFinding>(5)
        out += tattooSlotHints(claim, tattoo)
        // 只有确实有纹身时才把整句描写纳入纹身措辞闸；无纹身者的「整个背都湿了」「念经文」不是纹身描写。
        val text = if (tattoo.kind == TattooKind.NONE) "" else claim.note + "｜" + tattoo.note
        out += tattooCoverFindings(claim, tattoo, text)
        FaceGuard.tattooTabooHit(text)?.let { hit ->
            out += deny(TATTOO_TABOO, claim.roleId + "：纹身命中「" + hit + "」——" + FaceGuard.TATTOO_TABOO_REJECT)
        }
        return out
    }

    private fun tattooSlotHints(claim: FaceClaim, tattoo: TattooProfile): List<FaceFinding> {
        val out = ArrayList<FaceFinding>(3)
        val hasPos = tattoo.pos != TattooPos.NONE
        val hasSize = tattoo.size != TattooSize.NONE
        if (tattoo.kind != TattooKind.NONE && (!hasPos || !hasSize)) {
            out += hint(
                HINT_TATTOO_POS,
                claim.roleId + "：写有纹身却不给位置与大小——必须给 tattooPos 与 tattooSize",
            )
        }
        if (tattoo.kind == TattooKind.NONE && (hasPos || hasSize)) {
            out += hint(HINT_TATTOO_POS, claim.roleId + "：纹身类型＝无，却给了位置或大小档")
        }
        if (tattoo.kind == TattooKind.SMALL && tattoo.size == TattooSize.LARGE) {
            out += hint(HINT_TATTOO_POS, claim.roleId + "：小图案却标大覆盖面积档")
        }
        return out
    }

    private fun tattooCoverFindings(claim: FaceClaim, tattoo: TattooProfile, text: String): List<FaceFinding> {
        val out = ArrayList<FaceFinding>(2)
        if (tattoo.kind == TattooKind.LARGE && tattoo.size == TattooSize.SMALL) {
            out += deny(TATTOO_COVER, claim.roleId + "：大图案却标 size＝小——" + ruleOf("C-TATTOO-COVERAGE"))
        }
        FaceGuard.tattooCoverHit(text)?.let { hit ->
            if (tattoo.size != TattooSize.LARGE) {
                out += deny(
                    TATTOO_COVER,
                    claim.roleId + "：写了「" + hit + "」却标 size＝" + tattoo.size.label +
                        "——" + ruleOf("C-TATTOO-COVERAGE"),
                )
            }
        }
        return out
    }

    // ── 腋毛：照 1010 枚举；左右、年龄／青春期、颜色、变化依据 ────────────

    private fun axillaryChecks(claim: FaceClaim): List<FaceFinding> {
        val ax = claim.axillary ?: return emptyList()
        val out = ArrayList<FaceFinding>(6)
        val badSide = (ax.laterality == Laterality.SYMMETRIC) != (ax.side == Side.NONE)
        if (badSide) {
            out += deny(AX_SIDE, claim.roleId + "：腋毛左右——对称不带方向，不对称必须带左或右")
        }
        // 与 1010 HairChecks 的 C1/C2 同口径：无毛不能留茬，密不能同时剃过。
        if (ax.density == DensityGrade.NONE && ax.edge == EdgeGrade.STUBBLE) {
            out += deny(AX_NO_STUBBLE, claim.roleId + "：腋毛无毛＋边界留茬——矛盾组合")
        }
        if (ax.density == DensityGrade.DENSE && ax.edge == EdgeGrade.SHAVED) {
            out += deny(AX_SHAVED_DENSE, claim.roleId + "：腋毛密＋边界剃过——矛盾组合")
        }
        axillaryAgeChecks(claim, ax)?.let { out += it }
        if (ax.pubertyTierHint(claim)) {
            out += hint(HINT_AX_AGE, claim.roleId + "：青年档腋毛＝密且未给青春期档，需补依据")
        }
        colorAgeFinding(
            claim.roleId, "腋毛颜色", ax.color, claim.ageTier, ax.colorBasis, ax.colorBasis, S5_AXILLARY_COLOR,
        )?.let { out += it }
        out += axillaryChangeChecks(claim, ax)
        return out
    }

    private fun AxillaryProfile.pubertyTierHint(claim: FaceClaim): Boolean =
        claim.pubertyTier == null && claim.ageTier == AgeTier.YOUNG && density == DensityGrade.DENSE

    private fun axillaryAgeChecks(claim: FaceClaim, ax: AxillaryProfile): FaceFinding? {
        val tier = claim.pubertyTier
        val bad = when (tier) {
            PubertyTier.NOT_STARTED -> ax.density != DensityGrade.NONE
            PubertyTier.EARLY -> ax.density == DensityGrade.DENSE
            else -> false
        }
        if (!bad) return null
        return deny(
            S4_AX_AGE,
            claim.roleId + "：青春期档＝" + tier!!.label + " 却写腋毛分布＝" + ax.density.label +
                "——" + ruleOf("C-AXILLARY-AGE"),
        )
    }

    private fun axillaryChangeChecks(claim: FaceClaim, ax: AxillaryProfile): List<FaceFinding> {
        val out = ArrayList<FaceFinding>(3)
        ax.changes.filter { it.basis.isBlank() }.forEach { change ->
            out += deny(AX_CHANGE, claim.roleId + "：腋毛变化「" + change.kind.label + "」没给时间依据")
        }
        val kinds = ax.changes.filter { it.basis.isNotBlank() }.map { it.kind }.toSet()
        val base = ax.baseline ?: return out
        out += axillaryDensityFindings(claim, ax, base, kinds)
        out += axillaryEdgeFindings(claim, ax, base, kinds)
        return out
    }

    private fun axillaryDensityFindings(
        claim: FaceClaim,
        ax: AxillaryProfile,
        base: AxillaryBaseline,
        kinds: Set<AxillaryChangeKind>,
    ): List<FaceFinding> {
        val out = ArrayList<FaceFinding>(2)
        if (ax.density.ordinal < base.density.ordinal && AxillaryChangeKind.SHAVED !in kinds) {
            out += deny(AX_CHANGE, claim.roleId + "：腋毛分布变稀却没给「剃了」的时间依据——" + ruleOf("C-AXILLARY-CHANGE"))
        }
        if (ax.density.ordinal > base.density.ordinal && AxillaryChangeKind.GROWN !in kinds) {
            out += deny(AX_CHANGE, claim.roleId + "：腋毛分布变密却没给「长了」的时间依据——" + ruleOf("C-AXILLARY-CHANGE"))
        }
        return out
    }

    private fun axillaryEdgeFindings(
        claim: FaceClaim,
        ax: AxillaryProfile,
        base: AxillaryBaseline,
        kinds: Set<AxillaryChangeKind>,
    ): List<FaceFinding> {
        if (ax.edge == base.edge) return emptyList()
        val need = when {
            ax.edge == EdgeGrade.SHAVED || ax.edge == EdgeGrade.STUBBLE -> AxillaryChangeKind.SHAVED
            base.edge == EdgeGrade.SHAVED || base.edge == EdgeGrade.STUBBLE -> AxillaryChangeKind.GROWN
            ax.density.ordinal < base.density.ordinal -> AxillaryChangeKind.SHAVED
            else -> AxillaryChangeKind.GROWN
        }
        if (need in kinds) return emptyList()
        return listOf(
            deny(
                AX_CHANGE,
                claim.roleId + "：腋毛边界由「" + base.edge.label + "」变「" + ax.edge.label +
                    "」却没给「" + need.label + "」的时间依据——" + ruleOf("C-AXILLARY-CHANGE"),
            ),
        )
    }

    // ── 对称性与年龄档提示 ────────────────────────────────────────────────

    private fun symmetryHint(claim: FaceClaim): FaceFinding? {
        val symmetry = claim.bone?.symmetry ?: return null
        if (symmetry.level != SymmetryLevel.NONE || claim.basis.isNotBlank()) return null
        return hint(HINT_SYMMETRY, claim.roleId + "：对称性写「无」——完全没有不对称的脸几乎不存在，需给依据")
    }

    private fun ageHint(claim: FaceClaim): FaceFinding? {
        if (claim.ageTier != null) return null
        return hint(HINT_AGE, claim.roleId + "：年龄档缺失——发际线／胡须／发色／腋毛的联动无法校验")
    }

    // ── 同场差异（R2 后半＋追加差异下限） ────────────────────────────────

    /** 同场判定：两两比形状与雷同项；≥3 人再查组合是否至少两处不同。 */
    fun scene(claims: List<FaceClaim>): List<FaceFinding> {
        val main = claims.filter { it.main }
        val out = ArrayList<FaceFinding>(8)
        // 原单②「多角色雷同」与「≥3 人组合」对全场角色生效；只有追加的五官形状差异下限限「主要角色」。
        for (i in claims.indices) {
            for (j in i + 1 until claims.size) {
                out += repeatHints(claims[i], claims[j])
            }
        }
        for (i in main.indices) {
            for (j in i + 1 until main.size) {
                out += shapeDiffFindings(main[i], main[j])
            }
        }
        if (claims.size >= 3) sceneCombo(claims = claims)?.let { out += it }
        return out
    }

    private fun comboShared(a: FaceClaim, b: FaceClaim): List<String> {
        val shared = ArrayList<String>(3)
        if (a.bone != null && b.bone != null && a.bone.faceShape == b.bone.faceShape) {
            shared += "脸型=" + a.bone.faceShape.label
        }
        if (a.hair != null && b.hair != null && a.hair.length == b.hair.length) {
            shared += "发长=" + a.hair.length.label
        }
        if (a.hair != null && b.hair != null && a.hair.front == b.hair.front) {
            shared += "前额=" + a.hair.front.label
        }
        return shared
    }

    private fun repeatHints(a: FaceClaim, b: FaceClaim): List<FaceFinding> {
        val shared = comboShared(a, b)
        if (shared.size < 2) return emptyList()
        if (a.duplicateNote.isNotBlank() || b.duplicateNote.isNotBlank()) return emptyList()
        return listOf(
            hint(
                S2_REPEAT,
                "「" + a.roleId + "」与「" + b.roleId + "」雷同 " + cn(shared.size) + " 项（" +
                    shared.joinToString("、") + "）且无说明——多角色不得共享同一组合",
            ),
        )
    }

    private fun sceneCombo(claims: List<FaceClaim>): FaceFinding? {
        val differing = ArrayList<String>()
        val same = ArrayList<String>()
        COMBO_NAMES.forEachIndexed { index, name ->
            val values = claims.mapNotNull { comboValue(it, index) }
            if (values.size == claims.size && values.distinct().size >= 2) differing += name else same += name
        }
        if (differing.size >= 2) return null
        return hint(
            S2_SCENE_COMBO,
            "同场 " + cn(claims.size) + " 名角色：脸型×发长×前额只有 " + cn(differing.size) +
                " 处不同（" + (differing.joinToString("、").ifBlank { "无" }) + "），雷同项：" +
                same.joinToString("、") + "——三人以上组合至少要有两处不同",
        )
    }

    private fun comboValue(claim: FaceClaim, index: Int): String? = when (index) {
        0 -> claim.bone?.faceShape?.label
        1 -> claim.hair?.length?.label
        else -> claim.hair?.front?.label
    }

    private fun groupTuples(claim: FaceClaim): Map<ShapeGroup, List<String>>? {
        val eyes = claim.eyes ?: return null
        val nose = claim.nose ?: return null
        val mouth = claim.mouth ?: return null
        val ears = claim.ears ?: return null
        val brows = claim.brows ?: return null
        val bone = claim.bone ?: return null
        return linkedMapOf(
            ShapeGroup.EYE to listOf(eyes.shape.label, eyes.lid.label, eyes.canthus.label, eyes.depth.label),
            ShapeGroup.NOSE to listOf(nose.bridge.label, nose.tip.label, nose.alaWidth.label, nose.nostrilShow.label),
            ShapeGroup.LIP to listOf(mouth.shape.lipShape.label, mouth.cupidsBow.label, mouth.corner.label),
            ShapeGroup.EAR to listOf(ears.protrude.label, ears.lobe.label),
            ShapeGroup.BROW to listOf(brows.shape.label, brows.weight.label),
            ShapeGroup.BONE to listOf(bone.cheekbone.label, bone.jawWidth.label, bone.chinShape.label),
        )
    }

    private fun accessoriesDiffer(a: FaceClaim, b: FaceClaim): Boolean {
        val hairDiff = a.hair != null && b.hair != null && a.hair.state != b.hair.state
        val glassesDiff = a.glasses != null && b.glasses != null && a.glasses.frame != b.glasses.frame
        val beardDiff = a.beard != null && b.beard != null && a.beard.shape != b.beard.shape
        return hairDiff || glassesDiff || beardDiff
    }

    private fun shapeDiffFindings(a: FaceClaim, b: FaceClaim): List<FaceFinding> {
        val ta = groupTuples(a) ?: return emptyList()
        val tb = groupTuples(b) ?: return emptyList()
        val differing = ShapeGroup.entries.filter { ta[it] != tb[it] }
        val same = ShapeGroup.entries.filter { ta[it] == tb[it] }
        val accessory = accessoriesDiffer(a, b)
        val out = ArrayList<FaceFinding>(2)
        when {
            differing.isEmpty() -> {
                out += deny(
                    SHAPE_ALL_SAME,
                    "「" + a.roleId + "」与「" + b.roleId + "」六组五官形状全同（" +
                        same.joinToString("、") { it.label } + "）——" + ruleOf("C-SHAPE-ALL-SAME"),
                )
                if (accessory) out += hint(HINT_ACCESSORY, accessoryWhy(a, b))
            }
            differing.size < 2 -> {
                out += deny(
                    SHAPE_DIFF,
                    "「" + a.roleId + "」与「" + b.roleId + "」五官形状只有 " + cn(differing.size) +
                        " 项不同（" + differing.joinToString("、") { it.label } + "）——同场主要角色至少两项形状不同",
                )
                if (accessory) out += hint(HINT_ACCESSORY, accessoryWhy(a, b))
            }
        }
        return out
    }

    private fun accessoryWhy(a: FaceClaim, b: FaceClaim): String =
        "「" + a.roleId + "」与「" + b.roleId + "」只换了配件（发型／眼镜／胡子）——" +
            ruleOf("C-ACCESSORY-ONLY")

    private val COMBO_NAMES: List<String> = FaceCatalog.COMBO_FIELDS

    private val CN_DIGITS: List<String> = listOf("零", "一", "二", "三", "四", "五", "六", "七", "八", "九")
}
