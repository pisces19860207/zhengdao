// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百二十六批 · 性欲档与梦遗（个体差异）：口径常量与来源。
//
// 硬边界：
//   · 性欲 ≠ 能力：高欲＋长不应期＝想做做不了（焦躁）；低欲＋短不应期＝能做不想；
//   · 不许把 libidoTier 当 ejaculation 次数（实际次数另走 911 活动频率档）；
//   · 只给档、不做医学判定、不做「如何提高/降低性欲」的指导、不做激素检测与药物建议；
//   · 不改 825（排量/不应期）与 784（高潮判定）；只读引用，分列不互推。
package com.example.zhengdao.baopu.state.drive

/** 本单唯一来源口径。 */
internal const val DRIVE_SOURCE: String =
    "派工单-第八百二十六批-性欲与梦遗（个体差异）＋用户 2026-11-22 原话＋本项目工程假设"

/** 口径成形日。 */
internal const val DRIVE_AS_OF: String = "2026-12-20"

/** 本包只产档位与关系，不做医学判定。 */
internal const val DRIVE_NOTE: String = "档位与关系模型，非医学判定"

/** 梦遗素材依据（与 1419 同源：睡眠中的射精反射）。 */
internal const val SRC_NOCTURNAL: String = "00-00-男性-生理总纲.txt:67-68"

/** 性欲／反射／能力／次数四维分离口径（引 907 分离清单 S3 的延伸，不另立清单）。 */
internal const val REF_SEPARATION_907: String = "907 分离清单（性欲 ≠ 反射 ≠ 能力 ≠ 实际次数）"

/** 实际次数维是 911 活动频率档：本包只把档当独立字段读，不从性欲档换算。 */
internal const val REF_ACTIVITY_911: String = "911 活动频率档"

/** 不应期档：957 Afterglow（无/短/长/很长）只读引用，不改。 */
internal const val REF_AFTERGLOW_957: String = "957 不应期档（无/短/长/很长）"

/** 排量档：825 口径 0–3（无/微/中/多）只读引用，不改。 */
internal const val REF_VOLUME_825: String = "825 排量档（无/微/中/多）"

/** 高潮判定：784 正主，本包不改、不重算。 */
internal const val REF_CLIMAX_784: String = "784 高潮判定（不改）"

/** 射精链：1419（梦遗＝睡眠变体；本包只做频率与触发，不重做射精链）。 */
internal const val REF_EJACULATION_1419: String = "1419 射精链（梦遗＝睡眠变体）"

/** 前液／尿道腺体分泌：803 待派（absent(pending:803)），本包只接无意识渗漏的成分口径。 */
internal const val REF_PRECUM_803: String = "absent(pending:803) 前液／尿道腺体分泌口径"

/** 术语层对照：只许术语层 CSBD，不作判定。 */
internal const val TERM_LAYER_CSBD: String = "术语层对照：CSBD（仅术语，不作判定）"

/** 无意识渗漏的硬标签：写时必须随文（个体差异大），不写因果。 */
internal const val SEEP_TAG: String = "个体差异大"

/** 禁欲与梦遗：医学上没有充分证据，不写因果。 */
internal const val ABSTINENCE_NO_CAUSE: String = "不写禁欲与梦遗的因果"

/** 刚排出后的短窗口径：记忆窗（布尔），不是输出数值。 */
internal const val RECENT_EMISSION_WINDOW_NOTE: String = "刚排出后短期窗（布尔记忆，不写数值）"