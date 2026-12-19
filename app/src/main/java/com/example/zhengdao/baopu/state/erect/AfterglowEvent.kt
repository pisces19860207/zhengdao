// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百五十七批 · 一条「高潮后」声明的输入模型：
// 六档（基础）＋五档（追加）＋背景因素闭集＋叙述文本。
// 档字段都用非空类型（类型保证非空），叙述文本里查失真说法（一枪倒/病因/处置/神化/绝对化）。
package com.example.zhengdao.baopu.state.erect

/**
 * 一条高潮后声明：档位 + 叙述。
 *
 * 默认值方向必须反：不应期默认「短」不是「很长」；当次恢复默认「短」不是「长」；
 * 次日状态默认「基本恢复」——「睡一觉就回来了」。次日能力默认「基本恢复」。
 */
internal data class AfterglowCase(
    // 基础六档
    val refractory: RefractoryTier = RefractoryTier.SHORT,
    val recovery: RecoveryTier = RecoveryTier.SHORT,
    val secondRound: SecondRoundTier = SecondRoundTier.MEDIUM,
    val pressureAche: PressureAcheTier = PressureAcheTier.FAINT,
    val dryness: DrynessTier = DrynessTier.MEDIUM,
    val safety: SafetyBoundary = SafetyBoundary.CAUTION,
    // 追加五档
    val roundCount: RoundCountTier = RoundCountTier.ONE,
    val decline: DeclineTier = DeclineTier.SLIGHT,
    val nextDay: NextDayTier = NextDayTier.RECOVERED,
    val nextDayLibido: NextDayLibido = NextDayLibido.NORMAL,
    val nextDayAbility: NextDayAbility = NextDayAbility.RECOVERED,
    // 背景因素闭集（E11：明显未恢复必须挂一个）
    val factors: Set<RecoveryFactor> = emptySet(),
    // 叙述文本（判据查这里有没有失真说法）
    val narration: String = "",
) {
    /** 次日「明显未恢复」是否挂了背景因素。 */
    fun hasRecoveryFactor(): Boolean = factors.isNotEmpty()

    /** 一条声明的档位读数（不含叙述；叙述单独由 sceneLine 过闸）。 */
    fun gradesLine(): String = listOf(
        "不应期=" + refractory.label,
        "当次恢复=" + recovery.label,
        "二次=" + secondRound.label,
        "胀痛=" + pressureAche.label,
        "干涸=" + dryness.label,
        "安全=" + safety.label,
        "轮次=" + roundCount.label,
        "递减=" + decline.label,
        "次日=" + nextDay.label,
        "次日性欲=" + nextDayLibido.label,
        "次日能力=" + nextDayAbility.label,
        if (factors.isEmpty()) "因素=无" else "因素=" + factors.joinToString("、") { it.label },
    ).joinToString("｜")
}
