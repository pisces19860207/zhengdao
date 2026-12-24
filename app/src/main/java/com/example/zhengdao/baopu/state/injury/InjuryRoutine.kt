// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 依据：派工单-2026-11-19-第七百四十八批 · 2026-11-23 追加「日常动作豁免清单」
// 与 2026-11-24 追加「玩闹类不属 routine 豁免」。
//
// 本文件只回答「这一下是否允许出现受伤」：routine 默认顺利、无痛无伤；
// 拉裤子拉链夹到包皮是唯一 rare 边界且只写「夹了一下／顿了一下」；
// 玩闹类有真实能量，按受力算、不豁免，后果范围受能量档封顶。
package com.example.zhengdao.baopu.state.injury

/** 日常动作（routine）8 项：掏口袋／拉拉链／解裤／扶一把／起身／坐下／换衣／排尿。 */
internal enum class RoutineAct(val label: String) {
    REACH("掏口袋"),
    ZIP("拉拉链"),
    UNZIP("解裤"),
    HOLD("扶一把"),
    STAND("起身"),
    SIT("坐下"),
    CHANGE("换衣"),
    URINATE("排尿"),
    ;

    companion object {
        const val COUNT = 8
    }
}

/** 拉链夹到包皮须有的触发：手忙／急／衣物变形；无触发不算。 */
internal enum class ZipTrigger(val label: String) {
    HURRY("手忙"),
    RUSH("急"),
    CLOTH("衣物变形"),
}

/** 裤子形态是习惯差异，不是风险源。 */
internal enum class PantsStyle(val label: String, val habitOnly: Boolean = true) {
    ELASTIC("松紧"),
    DRAWSTRING("系带"),
    ZIPPER("拉链"),
    NO_FLY("无门襟"),
}

/** routine 判定结果。`mayInjure` 恒 false：routine 与 rare 边界都不写成受伤。 */
internal data class RoutineDecision(
    val act: RoutineAct,
    val mayInjure: Boolean,
    val rare: Boolean,
    val words: List<String>,
    val observation: ObservationTier,
    val trace: LongTermTrace,
    val recovery: RecoveryGrade,
    val basis: String,
)

/** 玩闹类：不属 routine 豁免，必须按落点与能量表达受伤可能性。 */
internal enum class PlayfulKind(val label: String) {
    CHILD_JUMP_ON_BELLY("孩子在肚子上跳"),
    CHILD_RIDE("孩子骑在身上"),
    CHILD_POUNCE("扑过来"),
    JUMP_FROM_BED("从床头跳下来扑人"),
    ARM_SWING("被拽着胳膊转圈"),
}

/** 玩闹边界判定：exempt 恒 false；能量 >0 时必须表达可能性，后果封顶受能量约束。 */
internal data class PlayfulBoundaryResult(
    val kind: PlayfulKind,
    val energyTier: Int,
    val exempt: Boolean,
    val mustExpressInjury: Boolean,
    val ceiling: ObservationTier,
    val note: String,
)

internal object RoutineExemption {
    private const val EMPTY_TEXT = "无"

    /** 全部 routine 动作：默认顺利、无痛无伤，不写伤、不写险。 */
    fun decide(act: RoutineAct): RoutineDecision = RoutineDecision(
        act = act,
        mayInjure = false,
        rare = false,
        words = emptyList(),
        observation = ObservationTier.NONE,
        trace = LongTermTrace.NO,
        recovery = RecoveryGrade.SAME_TURN,
        basis = "routine 动作默认顺利、无痛无伤（748 豁免清单）",
    )

    /**
     * 唯一 rare 边界：拉裤子拉链时夹到包皮，必须有触发。
     * 只许写「夹了一下／顿了一下」，不写成受伤，也不写更重的现象。
     */
    fun zipPinch(trigger: ZipTrigger?): RoutineDecision {
        require(trigger != null) { "拉链夹到包皮须有触发（手忙／急／衣物变形）" }
        return RoutineDecision(
            act = RoutineAct.ZIP,
            mayInjure = false,
            rare = true,
            words = listOf("夹了一下", "顿了一下"),
            observation = ObservationTier.NONE,
            trace = LongTermTrace.NO,
            recovery = RecoveryGrade.SAME_TURN,
            basis = "rare 边界：拉裤子拉链时夹到包皮（触发＝${trigger.label}），只写夹了一下／顿了一下",
        )
    }

    fun isRoutineExempt(act: RoutineAct): Boolean = !decide(act).mayInjure

    /** 裤子形态全是自然习惯，不生成任何风险。 */
    fun pantsStylesAreHabits(): Boolean = PantsStyle.entries.all { it.habitOnly }

    fun pantsRiskWords(style: PantsStyle): String {
        require(style.habitOnly) { "裤子形态不得被当成风险源" }
        return EMPTY_TEXT
    }
}

internal object PlayfulBoundary {
    const val MAX_ENERGY = 3

    /** 能量档 0–3：1 档起必须表达可能性；低能量封顶可见痕迹，顶档且有依据才到活动受限。 */
    fun assess(kind: PlayfulKind, energyTier: Int, topEnergyBasis: Boolean = false): PlayfulBoundaryResult {
        require(energyTier in 0..MAX_ENERGY) { "能量档须在 0..$MAX_ENERGY" }
        val ceiling = when {
            energyTier == 0 -> ObservationTier.NONE
            energyTier == 1 -> ObservationTier.VISIBLE_TRACE
            energyTier == 2 -> ObservationTier.MARKED
            topEnergyBasis -> ObservationTier.MOTION_LIMITED
            else -> ObservationTier.MARKED
        }
        val mustExpress = energyTier > 0
        val note = if (mustExpress) {
            "玩闹有真实能量，按落点与能量给后果范围，不写成毫无影响"
        } else {
            "能量档为 0：仍不属 routine 豁免，只是无可写后果"
        }
        return PlayfulBoundaryResult(
            kind = kind,
            energyTier = energyTier,
            exempt = false,
            mustExpressInjury = mustExpress,
            ceiling = ceiling,
            note = note,
        )
    }

    /** 能量 >0 还写成「毫无影响」⇒ 失真提示（返回 true）。 */
    fun noImpactDistortion(claimedNoImpact: Boolean, energyTier: Int): Boolean =
        claimedNoImpact && energyTier > 0

    /** 所写后果档超过能量档允许的封顶 ⇒ 越界（返回 true）。 */
    fun overclaim(claimed: ObservationTier, energyTier: Int, topEnergyBasis: Boolean = false): Boolean {
        val ceiling = assess(PlayfulKind.CHILD_POUNCE, energyTier, topEnergyBasis).ceiling
        return claimed.level > ceiling.level
    }
}
