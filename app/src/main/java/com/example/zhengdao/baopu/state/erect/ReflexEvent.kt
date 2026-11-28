// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百二十六批 · 事件与声明：
// · [ReflexEvent] 是落库事件——source 必填、libido 默认未证明（默认方向反）；
// · [ReflexClaim] 是叙述抽取的候选——source 可空，缺来源按反射（不默认性欲）。
//
// 两者都不含硬度分级（只字符串引用 EHS 0–4）、不含时间曲线（只引 868）、不下医学结论。
package com.example.zhengdao.baopu.state.erect

import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard

/**
 * 落库事件：一次反射性勃起的结构化读数。
 * source 是构造必填项，没有默认值——「每个事件必带来源」的结构落点。
 * libido 默认 UNKNOWN（未证明），不是「有」——默认方向必须反。
 */
data class ReflexEvent(
    val kind: ReflexKind,
    val frequency: FrequencyTier,
    val duration: DurationTier,
    val noticed: NoticedTier,
    val resolution: ResolutionTier,
    val source: ErectionSource,
    val libido: LibidoTier = LibidoTier.UNKNOWN,
    val narration: String = "",
) {
    // narration 是**待判定的原始输入**，可含违规词——违规由 ReflexChecks 判据出账（MEDICAL-LEAK／ABILITY-LEAK），
    // 不在构造期拒绝（否则判据拿不到坏输入，F7/F9/F10 无法产出红结论）。闸只作用于出口 line()。

    /** 唯一出口：只出档名与来源标签，过 805 三闸＋本包四闸。 */
    fun line(): String {
        val text = listOf(
            "类=" + kind.label,
            "频度=" + frequency.label,
            "时长=" + duration.label,
            "察觉=" + noticed.label,
            "消退=" + resolution.label,
            "来源=" + source.label,
            "libido=" + libido.label,
        ).joinToString("｜")
        gate(text)
        return text
    }
}

/**
 * 叙述抽取的候选：来源字段可空——外部叙述没写明来源时就是 null。
 * [effectiveSource] 是「缺来源按反射」的唯一落点：null → UNSPECIFIED（反射），绝不脑补 SEXUAL。
 */
data class ReflexClaim(
    val kind: ReflexKind,
    val frequency: FrequencyTier,
    val duration: DurationTier,
    val noticed: NoticedTier,
    val resolution: ResolutionTier,
    val source: ErectionSource?,
    val libido: LibidoTier = LibidoTier.UNKNOWN,
    val narration: String = "",
    /** 缺陷注入点：缺来源时被错误地脑补成性欲（F2／变异 V2）。正常声明恒为 false。 */
    val imposedSexual: Boolean = false,
) {
    /** 缺来源按反射：只有显式 SEXUAL、或被错误脑补时才是性欲来源；否则按反射处理。 */
    fun effectiveSource(): ErectionSource =
        if (imposedSexual) ErectionSource.SEXUAL else (source ?: ErectionSource.UNSPECIFIED)

    fun toEvent(): ReflexEvent = ReflexEvent(
        kind, frequency, duration, noticed, resolution, effectiveSource(), libido, narration,
    )
}

/** 事件与声明出口共用的一道闸：805 三道（长度/百分比、色号、诊断）＋本包四闸。 */
private fun gate(text: String) {
    BodyPartGuard.rejectMeasures(text)
    BodyPartGuard.rejectDiagnosis(text)
    BodyPartGuard.rejectAbsoluteColor(text)
    ReflexGuard.rejectAbility(text)
    ReflexGuard.rejectMedical(text)
}
