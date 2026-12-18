// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零二十二批 · 射精前兆三征（呼吸乱／肌肉绷／渗液）· 修正版口径。
//
// 三征不是必经阶段，是可选征象：软射、睡眠（梦遗）、反射性可以三征全无；
// 个体差异下有人一辈子没有呼吸乱这类前兆。
// · 三征各自独立三值：存在／未见／未知（未知＝没描述，不许当「没有」）；
// · 射精类型：conscious／flaccid／nocturnal／reflex（反射引 926）；
// · 两条不可推断写死：未见前兆 ≠ 不会射；有前兆 ≠ 即将射；
// · 四类液体事件分开：渗液／流精（oozeEvent 独立轴）／射精／射后残留。
//
// 呼吸档对齐 730 的实现侧节拍口径：ThermoClock 的 DT／MAX_STEPS／1-3-6 拍预算
// （state/thermo/ThermoClock.kt:29,32,41,43）。本文件只读引用 730 常量，不改 730。
// 与 780 黏稠档分列（量≠稠）；与 868 四维零重复；与 926 四类反射只引用不另立。
// 零 IO、零随机、零真实时钟读取、零装配：同一张单跑两遍，结论逐字一致。
package com.example.zhengdao.baopu.state.erect

import com.example.zhengdao.baopu.state.thermo.ThermoClock

/** 本单唯一来源口径。 */
internal const val PREMONITION_SOURCE: String =
    "派工单-2026-12-19-第一千零二十二批（射精前兆三征·修正版：征象独立三值·射精类型·四类液体事件分开）＋本项目工程假设"

/** 口径成形日。 */
internal const val PREMONITION_AS_OF: String = "2026-12-19"

/** 呼吸档对齐口径：730 实现侧节拍（1/3/6 拍）。 */
internal const val PREMONITION_BREATH_REF_730: String =
    "730 ThermoClock 实现侧节拍口径（state/thermo/ThermoClock.kt:29,32,41,43；DT=1／MAX_STEPS=6／快中慢 1-3-6 拍）"

/** 渗液与 780 黏稠档分列的引用口径：量≠稠。 */
internal const val PREMONITION_VISCOSITY_REF_780: String =
    "780 FluidGrades.kt:49-59 黏稠档（稀薄/偏稀/稠/黏稠）——本单渗液档只记量，量≠稠，与黏稠分列"

/** 与 868 四维的分工引用口径。 */
internal const val PREMONITION_DYNAMICS_REF_868: String =
    "868 四维（起速／维持／消退／半硬态）仍归 868；本单只补前兆三征＋类型＋oozeEvent，零重复"

/** 反射类型引用口径：926 四类反射与频度。 */
internal const val PREMONITION_REFLEX_REF_926: String =
    "926 四类反射（夜勃／晨勃／尿勃／摩擦）与频度三档——类型=反射只引用，不另立"

/** 912 口径：对外只给档名与依据。 */
internal const val PREMONITION_GRADES_ONLY_912: String = "912：对外只给档，不写计量点值"

/** 产品红线：不写医学结论／医疗建议。 */
internal const val PREMONITION_BOUNDARY_24E6615: String = "24e6615：不写医学结论／医疗建议"

/**
 * 呼吸档与 730 节拍口径的对齐桥：只读 730 [ThermoClock] 的实现侧常量。
 * 四档全部落在 730 的三档节拍预算（快 1／中 3／慢 6 拍）之内，不另写秒。
 */
internal object BreathCadence730 {
    /** 730 固定步长（无量纲一拍）。 */
    val DT: Int get() = ThermoClock.DT

    /** 730 单次推进上限（六拍）。 */
    val MAX_STEPS: Int get() = ThermoClock.MAX_STEPS

    /** 730 快／中／慢三档恢复预算（1／3／6 拍，实现侧自定口径）。 */
    fun recoveryBudget(level: Int): Int = ThermoClock.recoveryBeats(level)

    /** 呼吸四档各自落在 730 的哪一档拍预算里（只给档序，不出秒）。 */
    fun beatBudgetLevel(tier: BreathTier): Int = when (tier) {
        BreathTier.EVEN -> 0
        BreathTier.SLIGHTLY_FAST -> 0
        BreathTier.CHAOTIC -> 1
        BreathTier.INTERMITTENT -> 2
    }

    /** 呼吸档对应的 730 拍预算值（1／3／6）。 */
    fun beatBudget(tier: BreathTier): Int = recoveryBudget(beatBudgetLevel(tier))

    /** 实核 730 常量仍是 1/3/6 口径；730 被改动时本单判据会红。 */
    fun aligned(): Boolean =
        DT == 1 && MAX_STEPS == 6 && (0..2).map { recoveryBudget(it) } == listOf(1, 3, 6)

    fun line(): String =
        "呼吸节拍对齐 730 实现侧口径：DT=" + DT + "／上限=" + MAX_STEPS +
            "／快中慢=" + (0..2).joinToString("-") { recoveryBudget(it).toString() }
}