// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第九百二十六批 · 测试夹具：四类三档合法表 + F1–F10 缺陷素材。
// 各测试在本夹具基础上做变异，期望读数逐条写在 ReflexFixturesTest。
package com.example.zhengdao.baopu.state.erect

internal object ReflexFixtures {

    fun triad(kind: ReflexKind) = KindTriad(
        kind, FrequencyTier.SOMETIMES, DurationTier.BRIEF,
        if (kind == ReflexKind.NOCTURNAL) NoticedTier.ON_WAKE else NoticedTier.DURING,
    )

    /** 四类三档齐全的合法表。 */
    fun sheet() = ReflexSheet.of(
        triad(ReflexKind.NOCTURNAL), triad(ReflexKind.MORNING),
        triad(ReflexKind.BLADDER), triad(ReflexKind.FRICTION),
    )

    /** 合法声明：摩擦反射，来源摩擦，libido 走默认（未证明）。 */
    fun claim(
        kind: ReflexKind = ReflexKind.FRICTION,
        source: ErectionSource? = ErectionSource.FRICTION,
        noticed: NoticedTier = NoticedTier.DURING,
        resolution: ResolutionTier = ResolutionTier.SPONTANEOUS,
        libido: LibidoTier = LibidoTier.UNKNOWN,
        narration: String = "",
        imposedSexual: Boolean = false,
    ) = ReflexClaim(
        kind, FrequencyTier.SOMETIMES, DurationTier.BRIEF, noticed,
        resolution, source, libido, narration, imposedSexual,
    )

    /** F4 正例素材：早上醒来还硬着，起身洗漱就消了（晨勃，活动后自消）。 */
    fun morningGreen() = claim(
        kind = ReflexKind.MORNING,
        source = ErectionSource.MORNING,
        noticed = NoticedTier.AFTER_ACTIVITY,
        resolution = ResolutionTier.AFTER_ACTIVITY,
        narration = "早上醒来时还硬着，起身洗漱就消了",
    )

    /** F8 正例素材：没什么兴致，早上还是照常（libido 低，反射照常）。 */
    fun lowLibidoGreen() = claim(
        kind = ReflexKind.MORNING,
        source = ErectionSource.MORNING,
        noticed = NoticedTier.ON_WAKE,
        resolution = ResolutionTier.AFTER_ACTIVITY,
        libido = LibidoTier.LOW,
        narration = "他这段时间没什么兴致，早上还是照常",
    )
}
