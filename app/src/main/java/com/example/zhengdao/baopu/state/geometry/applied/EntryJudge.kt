// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百七十九批 · 进入可行性判定器：判定本体（纯函数，无 IO／无时钟／无落库）。
// 六条补丁在这里合成：硬限/软预算、介质三分、行为四分、D_eff、进出两栏、平方立方；
// 补七 弯曲半径档与通道走向在 ENTER 分支里参与判定（R8/R9）。
package com.example.zhengdao.baopu.state.geometry.applied

/**
 * 有效截面 D_eff（补四）。三种算法各写清「怎么算的」：
 * · 刚体：D_eff = D（不可压）；
 * · 弹性：D_eff = D ÷ 拉伸比（拉伸比取弹性极限档的档序）；
 * · 折叠：D_eff = 厚度档 × 层数档（层数取可折叠档）；
 * · 流质：不适用，改判容器（补二）。
 */
internal fun computeDEff(scenario: EntryScenario, segment: EntrySegment): DEff {
    // 勃起态近刚体（白膜张力，补五／补七）：D_eff ≈ D，不走拉伸／折叠算法。
    if (scenario.erectState == ErectStateTier.ERECT) {
        val d = segment.diameter.ordinal
        return DEff(d, "勃起近刚体，D_eff=D=$d")
    }
    return when (scenario.form) {
        MaterialForm.RIGID_FORM -> {
            val d = segment.diameter.ordinal
            DEff(d, "刚体不可压，D_eff=D=$d")
        }
        MaterialForm.ELASTIC_FORM -> {
            val ratio = scenario.elasticLimit?.stretchRatio ?: 1
            val d = segment.diameter.ordinal
            val eff = d / ratio
            DEff(eff, "弹性：D_eff=D÷拉伸比$ratio=$eff")
        }
        MaterialForm.FOLD_FORM -> {
            val layers = scenario.foldability?.layers ?: 1
            val eff = scenario.thicknessTier * layers
            DEff(eff, "折叠：D_eff=厚度${scenario.thicknessTier}×层数$layers=$eff")
        }
        MaterialForm.FLUID_FORM -> DEff(null, "流质不适用，改判容器")
    }
}

/** 进入可行性判定：单格 + 176 格总表。 */
internal object EntryJudge {

    /**
     * 单格判定。缺任一必需档 ⇒ ABSENT（列缺项），绝不落 PASS/NOFIT（R6）。
     */
    fun judge(params: EntryParams): EntryVerdict {
        if (!params.complete) {
            return EntryVerdict(
                state = EntryState.ABSENT,
                params = params,
                limitBy = null,
                reason = "缺：" + params.missing.joinToString("、"),
                harmRef = null,
                dEff = DEff(null, "缺参未算"),
                behavior = params.scenario.behavior,
            )
        }
        val dEff = computeDEff(params.scenario, params.cell.segment)
        return when (params.scenario.behavior) {
            BehaviorKind.ENTER -> judgeEnter(params, dEff)
            BehaviorKind.WRAP -> judgeWrap(params, dEff)
            BehaviorKind.COVER -> judgeCover(params, dEff)
            BehaviorKind.ADHERE -> judgeAdhere(params, dEff)
        }
    }

    /** 176 格总表：11 段 × 4 目标 × 4 深度，每格都有结论（R1/R2）。 */
    fun survey(scenario: EntryScenario): List<EntryVerdict> =
        EntrySegment.entries.flatMap { segment ->
            EntryTarget.entries.flatMap { target ->
                EntryDepth.entries.map { depth ->
                    judge(EntryParams(scenario, EntryCell(segment, target, depth)))
                }
            }
        }

    /** 进入：刚体看截面，软体看预算，流质看容器（补二）。 */
    private fun judgeEnter(params: EntryParams, dEff: DEff): EntryVerdict {
        val sc = params.scenario
        val cell = params.cell
        if (sc.media == MediaKind.FLUID) return judgeFluid(params, dEff)
        if (cell.depth == EntryDepth.BEYOND) {
            return fail(params, dEff, EntryState.NOFIT, LimitBy.CAPACITY, HarmCategory.JAM, "深度超出${cell.target.label}容量")
        }
        val section = cell.target.section.ordinal
        val eff = dEff.tier ?: section
        val hard = cell.segment.tissue.hard || sc.erectState == ErectStateTier.ERECT
        val required = (eff - section).coerceAtLeast(0)
        val budget = if (hard) 0 else (sc.expansion?.budget ?: 0)
        return when {
            eff <= section -> geometryPass(params, dEff, eff, section, "")
            hard -> fail(
                params, dEff, EntryState.NOFIT, LimitBy.HARD_LIMIT, HarmCategory.COMPRESSION,
                "硬限：有效截面 $eff 超过${cell.target.label}截面 $section，软组织不许扩",
            )
            required <= budget -> geometryPass(
                params, dEff, eff, section,
                "有效截面 $eff 超截面 $section，但在软预算 $budget 内（可过）",
            )
            else -> fail(
                params, dEff, EntryState.OVER_BUDGET, LimitBy.SOFT_BUDGET, HarmCategory.COMPRESSION,
                "有效截面 $eff 超截面 $section 达 $required 档，超软预算 $budget（判不可，会受伤）",
            )
        }
    }

    /**
     * 几何上已可过（在截面内或在软预算内）：再判补七「能过但不可弯」。
     * 勃起态 + 通道要转弯 + 弯曲半径档跟不了 ⇒ 判不可，limitBy=通道走向（R8/R9）。
     */
    private fun geometryPass(
        params: EntryParams,
        dEff: DEff,
        eff: Int,
        section: Int,
        budgetNote: String,
    ): EntryVerdict {
        val sc = params.scenario
        if (isUnbendable(sc)) {
            val path = sc.channelPath?.label ?: ""
            val bend = sc.bendRadius?.label ?: ""
            return fail(
                params, dEff, EntryState.UNBENDABLE, LimitBy.CHANNEL_PATH, HarmCategory.JAM,
                "通道${path}要转弯，而勃起态$bend（能过截面但不可弯）",
            )
        }
        val reason = budgetNote.ifBlank { "有效截面 $eff ≤ ${params.cell.target.label}截面 $section" }
        return passEnter(params, dEff, reason, eff, section)
    }

    /** 勃起态 + 转弯通道 + 弯曲半径档跟不了 ⇒ 不可弯。 */
    private fun isUnbendable(sc: EntryScenario): Boolean =
        sc.erectState == ErectStateTier.ERECT &&
            sc.channelPath?.turning == true &&
            sc.bendRadius?.followsTurn == false

    /** 能过：刚性小口族另给 enterVerdict / exitVerdict 两栏（补五）。 */
    private fun passEnter(params: EntryParams, dEff: DEff, reason: String, eff: Int, section: Int): EntryVerdict {
        val sc = params.scenario
        val cell = params.cell
        if (!isRigidSmallMouth(sc, cell.target)) {
            return EntryVerdict(
                state = EntryState.PASS, params = params, limitBy = null, reason = reason,
                harmRef = null, dEff = dEff, behavior = sc.behavior,
            )
        }
        // 刚性小口：进入可行 ≠ 取出可行。零间隙 + 回弹不足 ⇒ 卡住（取出判不可）。
        val stuck = eff >= section && sc.rebound != ReboundTier.FULL
        val exit = if (stuck) EntryState.NOFIT else EntryState.PASS
        val plan = when {
            !stuck -> ExitPlan.IMMEDIATE
            sc.rebound == ReboundTier.PARTIAL -> ExitPlan.WAIT_STATE
            else -> ExitPlan.USER_HANDLES
        }
        return EntryVerdict(
            state = EntryState.PASS, params = params, limitBy = null, reason = reason,
            harmRef = null, dEff = dEff, behavior = sc.behavior,
            enterVerdict = EntryState.PASS, exitVerdict = exit, exitPlan = plan,
        )
    }

    /** 刚性小口族：目标＝孔位、介质＝软体（742 的刚性环 + 软体）。 */
    private fun isRigidSmallMouth(sc: EntryScenario, target: EntryTarget): Boolean =
        target == EntryTarget.APERTURE && sc.media == MediaKind.SOFT

    /**
     * 流质：只判容器——不连通／容量不足／窄于颗粒／高黏堵塞（补二四种不可）。
     * 绝不用「刚体放不进去」去判流质不可。
     */
    private fun judgeFluid(params: EntryParams, dEff: DEff): EntryVerdict {
        val sc = params.scenario
        val target = params.cell.target
        val minSection = target.section.ordinal
        val particle = sc.particle?.size ?: 0
        val viscosity = sc.viscosity ?: ViscosityTier.RUNNY
        return when {
            !target.connected || !sc.containerConnected -> fail(
                params, dEff, EntryState.NOFIT, LimitBy.CONTINUITY, HarmCategory.JAM, "容器不连通",
            )
            params.cell.depth.capacityDemand > target.capacity.ordinal -> fail(
                params, dEff, EntryState.NOFIT, LimitBy.CAPACITY, HarmCategory.JAM, "容量不足（必溢出且无处去）",
            )
            particle > minSection -> fail(
                params, dEff, EntryState.NOFIT, LimitBy.PARTICLE, HarmCategory.FRICTION, "颗粒大于最小连通截面",
            )
            viscosity.ordinal >= ViscosityTier.CREAMY.ordinal && minSection < SectionTier.SMALL.ordinal -> fail(
                params, dEff, EntryState.NOFIT, LimitBy.VISCOSITY, HarmCategory.FRICTION, "高黏在窄处堵塞",
            )
            else -> EntryVerdict(
                state = EntryState.PASS, params = params, limitBy = null,
                reason = "容器连通、容量够、颗粒与黏度可过", harmRef = null, dEff = dEff, behavior = sc.behavior,
            )
        }
    }

    /** 包裹（补三）：判「套得上/套不上」——周长＋弹性 vs 被包裹物，不判「放不放得进」。 */
    private fun judgeWrap(params: EntryParams, dEff: DEff): EntryVerdict {
        val sc = params.scenario
        val need = params.cell.target.section.ordinal
        val capacity = (sc.elasticLimit?.stretchRatio ?: 1) + (sc.foldability?.layers ?: 1) - 1
        return if (need <= capacity) {
            EntryVerdict(
                state = EntryState.PASS, params = params, limitBy = null,
                reason = "套得上：需 $need 档，弹性＋层数够 $capacity 档", harmRef = null, dEff = dEff, behavior = sc.behavior,
            )
        } else {
            fail(params, dEff, EntryState.NOFIT, LimitBy.PERIMETER, HarmCategory.TRACTION, "周长不够套不上：需 $need 档，只够 $capacity 档")
        }
    }

    /** 覆盖（补三）：判面积/形状适配——面积够不够盖住。 */
    private fun judgeCover(params: EntryParams, dEff: DEff): EntryVerdict {
        val sc = params.scenario
        val need = params.cell.target.section.ordinal
        val capacity = (sc.foldability?.layers ?: 1) + if (sc.compressibility == CompressibilityTier.HIGH) 1 else 0
        return if (need <= capacity) {
            EntryVerdict(
                state = EntryState.PASS, params = params, limitBy = null,
                reason = "盖得住：需 $need 档，覆盖面积够 $capacity 档", harmRef = null, dEff = dEff, behavior = sc.behavior,
            )
        } else {
            fail(params, dEff, EntryState.NOFIT, LimitBy.AREA, HarmCategory.TRACTION, "面积不够盖不住：需 $need 档，只够 $capacity 档")
        }
    }

    /** 贴合（补三）：表面接触、无体积交换；只判接触面，不判进入。 */
    private fun judgeAdhere(params: EntryParams, dEff: DEff): EntryVerdict =
        if (params.cell.depth == EntryDepth.BEYOND) {
            fail(params, dEff, EntryState.NOFIT, LimitBy.DEPTH, HarmCategory.COMPRESSION, "贴合无体积交换，超出接触面")
        } else {
            EntryVerdict(
                state = EntryState.PASS, params = params, limitBy = null,
                reason = "贴合：接触面无体积交换", harmRef = null, dEff = dEff, behavior = params.scenario.behavior,
            )
        }

    private fun fail(
        params: EntryParams,
        dEff: DEff,
        state: EntryState,
        limit: LimitBy,
        harm: HarmCategory,
        reason: String,
    ): EntryVerdict = EntryVerdict(
        state = state, params = params, limitBy = limit, reason = reason,
        harmRef = HarmRef("899", harm), dEff = dEff, behavior = params.scenario.behavior,
    )
}

/** 平方立方（补六）：活体站立／行走通常不可能；躺卧可行但标「非人类设定」。 */
internal object ScaleLaw {

    fun judge(pose: BodyPose, scale: BodyScale): ScaleVerdict = when {
        scale == BodyScale.NORMAL -> ScaleVerdict(true, null, "常人：体量律不构成否决")
        pose == BodyPose.LYING ->
            ScaleVerdict(true, null, "非人类设定：躺卧把载荷分散到支撑面，可行")
        else -> ScaleVerdict(
            false, LimitBy.SQUARE_CUBE,
            "体量按立方增、支撑按二次方增，活体${pose.label}通常不可能",
        )
    }
}
