// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百二十四批 · 口径常量：来源、成形日、与邻单分工的字符引用口径。
// 只做字符串引用，不 import 邻单类型之外的东西；数值与医学判断一律不写。
package com.example.zhengdao.baopu.state.bodyparts

/** 本单唯一来源口径。 */
internal const val WEIGHT_MASS_SOURCE_DOC: String =
    "派工单-第九百二十四批-重量质量体积＋2026-12-19 三件分开建模（禁互相推导）"

/** 口径成形日。 */
internal const val WEIGHT_MASS_AS_OF_DATE: String = "2026-12-19"

/** 体积档引用口径：660 尺寸档＋805/807 形态档，只表达占位。 */
internal const val VOLUME_REF: String = "660 尺寸档＋805/807 形态档（只表达占位）"

/** 质量档引用口径：密度档＋体积档两者显式给，不互推。 */
internal const val MASS_REF: String = "密度档（脂肪者/肌实者/充血者）＋体积档，两者显式给，不互推"

/** 重量感引用口径：质量＋悬韧带＋体位＋支撑是组合语境，不是函数。 */
internal const val LOAD_REF: String = "质量＋悬韧带＋体位（立/坐/卧）＋支撑（内裤/衣物）组合语境，不推导"

/** 充血引用口径：只经 810/730 读既有档。 */
internal const val CONGESTION_REF: String = "810/730 既有档；924 不自算充血后的质量变化"

/**
 * 与 866/815 分工：866 管厚度与凸凹，815 管三轴，924 管质量与坠感。
 * 三单口径词以 [WM_DIVISION_NOTE]（拼接靶表）为准，这里只存结构化引用，不成词越界。
 */
internal const val NEIGHBOR_SPLIT_REF: String = "866/815/924 三单分工，三者不互推"
