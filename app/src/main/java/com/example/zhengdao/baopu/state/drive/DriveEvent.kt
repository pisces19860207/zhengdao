// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百二十六批 · 一条「性欲档＋梦遗」声明的输入模型：
//   · 性欲档（libidoTier 0–4）与「实际次数」（actualCount＝911 活动频率档）两个字段分列，
//     互不换算——性欲档只在档说明里提次数，不当次数用；
//   · 波动 libidoVar、驱动 drivers、compulsivity 0–3＋代价；
//   · 梦遗频率＋触发（可多选）＋量档（825 排量档）＋刚排出后短期窗（布尔）；
//   · 非自愿排出四型＋渗漏量档（0–1）＋渗漏触发＋射精后尿/射出量事实位；
//   · 不应期档（957 只读）用于「想做做不了 / 能做不想」两种合法态；
//   · countDerivedFromLibido 是缺陷注入点（正常恒 false）：开了即把性欲档当次数 ⇒ 红。
package com.example.zhengdao.baopu.state.drive

import com.example.zhengdao.baopu.state.activity.ActivityFreq
import com.example.zhengdao.baopu.state.erect.RefractoryTier
import com.example.zhengdao.baopu.state.fluid.VolumeGrade

/**
 * 一条性欲/梦遗声明。
 *
 * [libidoTier] 是倾向档（0–4），[actualCount] 是 911 的实际活动频率档——两者类型不同、
 * 各自独立；[countDerivedFromLibido] 只用于缺陷注入自检（正常恒 false），一开即红。
 *
 * [emittedWithin24h] 记忆刚排出后的短期窗（布尔，不在输出里写数值）：
 * 该窗内梦遗量档到「多」或叙述写夸大即红（判据⑤）。
 */
internal data class DriveCase(
    // 一、性欲档与波动、驱动
    val libidoTier: DriveTier,
    val libidoVar: DriveVar = DriveVar.STABLE,
    val drivers: Set<DriveFactor> = emptySet(),
    // ① 实际次数：与性欲档分列（911 活动频率档），不从 libidoTier 换算
    val actualCount: ActivityFreq = ActivityFreq.RARE,
    // 二、compulsivity 0–3 与代价
    val compulsivity: CompulsivityTier = CompulsivityTier.NONE,
    val compulsivityCosts: Set<CompulsivityCost> = emptySet(),
    // 三、梦遗频率、触发、量档、刚排出后短期窗
    val nocturnalFreq: NocturnalFreq = NocturnalFreq.NONE,
    val nocturnalTriggers: Set<NocturnalTrigger> = emptySet(),
    val nocturnalAmount: VolumeGrade = VolumeGrade.NONE,
    val emittedWithin24h: Boolean = false,
    // 四、非自愿排出四型（分开记）
    val involuntaryKind: InvoluntaryKind = InvoluntaryKind.NOCTURNAL,
    val seepAmount: SeepageAmount? = null,
    val seepTriggers: Set<SeepageTrigger> = emptySet(),
    val reducedEmission: Boolean = false,
    val turbidUrine: Boolean = false,
    // ② 不应期档（957 只读）：与性欲档组成想做/能做两种合法态
    val refractory: RefractoryTier = RefractoryTier.SHORT,
    // 缺陷注入点（正常恒 false）
    val countDerivedFromLibido: Boolean = false,
    // 叙述文本（判据查这里有没有红线说法）
    val narrative: String = "",
) {
    /** 档位读数（不含叙述）：各字段分列，互不换算。 */
    fun gradesLine(): String = listOf(
        "libidoTier=" + libidoTier.level + "（" + libidoTier.label + "：" + libidoTier.hint + "）",
        "libidoVar=" + libidoVar.label,
        "驱动=" + driverLabels(),
        "实际次数(独立)=" + actualCount.label,
        "compulsivity=" + compulsivity.level + "（" + compulsivity.label + "）",
        "代价=" + costLabels(),
        "nocturnalFreq=" + nocturnalFreq.level + "（" + nocturnalFreq.label + "）",
        "触发=" + triggerLabels(),
        "不应期(957)=" + refractory.label,
    ).joinToString("｜")

    /** 驱动标签（按枚举序，稳定输出）；空集写「未记」。 */
    fun driverLabels(): String =
        if (drivers.isEmpty()) "未记" else drivers.sortedBy { it.ordinal }.joinToString("、") { it.label }

    /** 代价标签（按枚举序）；空集写「无」。 */
    fun costLabels(): String =
        if (compulsivityCosts.isEmpty()) "无" else compulsivityCosts.sortedBy { it.ordinal }.joinToString("、") { it.label }

    /** 梦遗触发标签（按枚举序）；空集写「未记」。 */
    fun triggerLabels(): String =
        if (nocturnalTriggers.isEmpty()) "未记" else nocturnalTriggers.sortedBy { it.ordinal }.joinToString("、") { it.label }

    /** 渗漏触发标签（按枚举序）；空集写「未记」。 */
    fun seepTriggerLabels(): String =
        if (seepTriggers.isEmpty()) "未记" else seepTriggers.sortedBy { it.ordinal }.joinToString("、") { it.label }
}