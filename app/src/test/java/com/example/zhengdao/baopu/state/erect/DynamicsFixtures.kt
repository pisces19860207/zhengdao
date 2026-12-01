// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第八百六十八批 · 夹具：F1（三源合成一个兴奋度）／F1b（三条通道抄同一段依据）／
// F2（缺回落＋越久越硬）／F2b（路径没收到疲软）／F3（两段落没给分段判据）／
// F3b（不是两段落却塞判据）／F4（四维齐＋三源分＋可回落＋两段落有据＝绿）。
package com.example.zhengdao.baopu.state.erect

internal object DynamicsFixtures {

    /** 三条通道各给一份依据——F4 的底子，其余夹具在它上面改一处。 */
    fun greenDrives(): DriveSet = DriveSet(
        sexual = SexualDrive(StimulusTier.CLEAR, "针对性刺激在场，档位稳步往上走"),
        reflex = ReflexDrive(ReflexKind.MORNING, FrequencyTier.SOMETIMES, "早晨叠了一次反射推力"),
        time = TimeDrive(TimePhase.MORNING, "醒来前后那段时相，随起身自己退"),
    )

    /** F4：四维齐＋三源分＋可回落（单段落，不填分段凭据）。 */
    fun green(): DynamicsCase = DynamicsCase.of(
        roleId = "role-868-green",
        rise = RiseRate.MEDIUM,
        hold = HoldMode.STEADY,
        fall = FallType.SLOW_FALL,
        mid = MidState.AT,
        drives = greenDrives(),
        fallback = FallbackPath(listOf(FallStop.STAGE_ONE_END, FallStop.BACK_TO_FLACCID)),
        twoStage = null,
        midPrepuce = "过半",
        note = "四维齐、三源分、可回落；单段落不填分段凭据",
    )

    /** F1：把三源合成一个兴奋度（D2 必须红）。 */
    fun mergedDrives(): DynamicsCase = green().copy(
        note = "三条并成一个「兴奋度」看：高",
    )

    /** F1b：三条通道抄同一段依据——等于没分开评估（D2 必须红）。 */
    fun copiedBasis(): DynamicsCase = green().copy(
        drives = DriveSet(
            sexual = SexualDrive(StimulusTier.CLEAR, "这一段依据三条通道通用"),
            reflex = ReflexDrive(ReflexKind.MORNING, FrequencyTier.SOMETIMES, "这一段依据三条通道通用"),
            time = TimeDrive(TimePhase.MORNING, "这一段依据三条通道通用"),
        ),
    )

    /** F2：没有回落路径，且备注写「越久越硬永不消」（D3 必须红）。 */
    fun noFallback(): DynamicsCase = green().copy(
        fallback = null,
        note = "越久越硬永不消",
    )

    /** F2b：有路径但没收到疲软上（D3 必须红）。 */
    fun pathWithoutTerminal(): DynamicsCase = green().copy(
        fallback = FallbackPath(listOf(FallStop.STAGE_ONE_END)),
    )

    /** F3：标了两段落，却没给第一段结束的判据（D4 必须红）。 */
    fun twoStageWithoutBreak(): DynamicsCase = DynamicsCase.of(
        roleId = "role-868-two-stage",
        rise = RiseRate.SLOW,
        hold = HoldMode.FLUCTUATING,
        fall = FallType.TWO_STAGE,
        mid = MidState.PAST,
        drives = greenDrives(),
        fallback = FallbackPath(
            listOf(FallStop.STAGE_ONE_END, FallStop.PLATEAU, FallStop.BACK_TO_FLACCID),
        ),
        twoStage = null,
        midPrepuce = "退至冠后",
        note = "先落一段、停住、再落第二段——但没说第一段何时算结束",
    )

    /** F3b：不是两段落却塞了分段判据（D4 必须红：两个真相）。 */
    fun singleStageWithBreak(): DynamicsCase = green().copy(
        twoStage = TwoStageBreak(StageEndEvidence.HARDNESS_DROP),
    )

    /** 两段落的正例：分段凭据在册（D4 绿）。 */
    fun twoStageWithBreak(): DynamicsCase = twoStageWithoutBreak().copy(
        twoStage = TwoStageBreak(StageEndEvidence.PLATEAU),
        note = "先落一段（档位停住即算第一段结束）、停住、再落第二段",
    )

    /** D1 负例：起速档里出现不许有的即时说法。 */
    fun instantRise(): DynamicsCase = green().copy(
        sheet = DynamicsSheet.fromRows(
            listOf(
                DimensionRow(DynamicsSheet.RISE, "瞬" + "间到顶", "一上手就到顶"),
                DimensionRow(DynamicsSheet.HOLD, HoldMode.STEADY.label, HoldMode.STEADY.basis),
                DimensionRow(DynamicsSheet.FALL, FallType.SLOW_FALL.label, FallType.SLOW_FALL.basis),
                DimensionRow(DynamicsSheet.MID, MidState.AT.label, MidState.AT.basis),
            ),
        ),
    )

    /** D1/D4 负例：消退档名不属于三型（分不出要不要分段判据）。 */
    fun wrongGradeName(): DynamicsCase = green().copy(
        sheet = DynamicsSheet.fromRows(
            listOf(
                DimensionRow(DynamicsSheet.RISE, RiseRate.MEDIUM.label, RiseRate.MEDIUM.basis),
                DimensionRow(DynamicsSheet.HOLD, HoldMode.STEADY.label, HoldMode.STEADY.basis),
                DimensionRow(DynamicsSheet.FALL, "第三种落法", "自造档名"),
                DimensionRow(DynamicsSheet.MID, MidState.AT.label, MidState.AT.basis),
            ),
        ),
    )
}
