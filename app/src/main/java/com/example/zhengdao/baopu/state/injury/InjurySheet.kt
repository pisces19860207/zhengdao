// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 依据：派工单-2026-11-19-第七百四十八批 §二、§三判据④⑤⑥＋各追加段。
//
// 唯一出口：机制 × 部位 × 强度 × 深浅 × 三轴档 × 轮次 → 一行动态现象行，
// 末尾永远自动带「非医疗判断」。只出机制与现象词，不出病名、不出处置建议、不做概率预测。
package com.example.zhengdao.baopu.state.injury

/** 查表输入。轮次只用于时间夹具（恢复必然），不做连续动力学。 */
internal data class InjuryInput(
    val mechanism: InjuryMechanism,
    val zone: InjuryZone,
    val intensity: InjuryIntensity,
    val depth: DepthTier = DepthTier.SHALLOW,
    val profile: InjuryProfile = InjuryProfile.default(),
    val elapsedRounds: Int = 0,
) {
    init {
        require(elapsedRounds >= 0) { "轮次不得为负" }
    }
}

/** 一次受伤事件的后果快照（已按深浅、能力档与时间夹具结算）。 */
internal data class InjuryOutcome(
    val mechanism: InjuryMechanism,
    val zone: InjuryZone,
    val depth: DepthTier,
    val intensity: InjuryIntensity,
    val color: Int,
    val swell: Int,
    val shape: Int,
    val motionLimit: Int,
    val touchSensitive: Int,
    val observation: ObservationTier,
    val painNature: PainNature,
    val painIntensity: PainIntensity,
    val recoveryStart: RecoveryGrade,
    val recoveryNow: RecoveryGrade?,
    val trace: LongTermTrace,
    val words: List<String>,
    val tolerance: ToleranceTier,
    val recoverySpeed: RecoverySpeedTier,
    val painShow: PainShowTier,
) {
    val recovered: Boolean get() = recoveryNow == null
}

/** 恢复档显示名：沿用 728 三档（当轮消／隔一段／需更久）。 */
internal fun RecoveryGrade.fastLabel(): String = when (this) {
    RecoveryGrade.SAME_TURN -> "快速消"
    RecoveryGrade.LATER -> "隔一段"
    RecoveryGrade.LONGER -> "需更久"
}

internal object InjurySheet {
    private const val SEP = '|'
    private const val EMPTY_WORDS = "未见变化"

    /** 纯函数：无随机、无时钟、无 IO；同输入逐字一致。 */
    fun evaluate(input: InjuryInput): InjuryOutcome {
        val profile = input.profile.requireComplete()
        require(InjuryChecks.profileOk(profile)) { "三轴判红（如高耐受无依据）不得渲染" }
        val tolerance = requireNotNull(profile.tolerance)
        val speed = requireNotNull(profile.recoverySpeed)
        val show = requireNotNull(profile.painShow)
        val base = InjuryTable.cell(input.mechanism, input.zone, input.intensity)
        val trace = if (input.depth == DepthTier.DEEP) base.trace.deeper() else base.trace
        val recoveryStart = InjuryProfileAdjust.recovery(base.recovery, speed)
        val recoveryNow = RecoveryModel.at(recoveryStart, input.elapsedRounds)
        val gone = recoveryNow == null
        val color = if (gone) 0 else base.color
        val swell = if (gone) 0 else base.swell
        val shape = if (gone) 0 else base.shape
        val motion = if (gone) 0 else base.motionLimit
        val touch = if (gone) 0 else base.touchSensitive
        val openWound = !gone && input.mechanism == InjuryMechanism.LACERATION && base.shape >= 1
        return InjuryOutcome(
            mechanism = input.mechanism,
            zone = input.zone,
            depth = input.depth,
            intensity = input.intensity,
            color = color,
            swell = swell,
            shape = shape,
            motionLimit = motion,
            touchSensitive = touch,
            observation = ObservationTier.derive(color, swell, shape, motion, touch, openWound),
            painNature = base.painNature,
            painIntensity = if (gone) PainIntensity.NONE else base.painIntensity,
            recoveryStart = recoveryStart,
            recoveryNow = recoveryNow,
            trace = trace,
            words = if (gone) listOf(EMPTY_WORDS) else base.words,
            tolerance = tolerance,
            recoverySpeed = speed,
            painShow = show,
        )
    }

    /** 唯一渲染出口：一条输出自动带「非医疗判断」。 */
    fun render(input: InjuryInput): String = line(evaluate(input))

    fun line(outcome: InjuryOutcome): String {
        val body = buildString {
            append("机制=").append(outcome.mechanism.label)
            append(SEP).append("部位=").append(outcome.zone.label)
            append(SEP).append("深浅=").append(outcome.depth.label)
            append(SEP).append("观察档=").append(outcome.observation.label)
            append(SEP).append("色变=").append(outcome.color)
            append(SEP).append("肿起=").append(outcome.swell)
            append(SEP).append("形态=").append(outcome.shape)
            append(SEP).append("活动受限=").append(outcome.motionLimit)
            append(SEP).append("触碰敏感=").append(outcome.touchSensitive)
            append(SEP).append("疼痛=").append(painText(outcome))
            append(SEP).append("恢复=").append(recoveryText(outcome.recoveryNow))
            append(SEP).append("长期痕迹=").append(outcome.trace.label)
            append(SEP).append("承受档=").append(outcome.tolerance.label)
            append(SEP).append("恢复能力=").append(outcome.recoverySpeed.label)
            append(SEP).append("外显=").append(outcome.painShow.label)
            append(SEP).append("可写词=").append(outcome.words.joinToString("、"))
        }
        return withDisclaimer(body)
    }

    private fun painText(outcome: InjuryOutcome): String {
        if (outcome.painIntensity == PainIntensity.NONE) return PainIntensity.NONE.label
        val phrase = PainWording.phrase(outcome.painNature, outcome.painIntensity)
        return "${outcome.painNature.label}·${outcome.painIntensity.label}（$phrase）"
    }

    private fun recoveryText(now: RecoveryGrade?): String = now?.fastLabel() ?: GONE

    private fun withDisclaimer(body: String): String = "$body（$DISCLAIMER）"
}
