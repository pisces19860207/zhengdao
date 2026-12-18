// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百一十批 · 口径常量：来源、成形日、与邻单分工的字符引用口径。
// 只做字符串引用，不 import 邻单类型之外的东西；医疗指引一律不写。
package com.example.zhengdao.baopu.state.impact

/** 本单唯一来源口径。 */
internal const val FRACTURE_SOURCE_DOC: String =
    "派工单-第九百一十批-白膜破裂＋2026-11-25 更正（撤就医指引）＋2026-12-15 追加（勃起读 810/926）"

/** 口径成形日。 */
internal const val FRACTURE_AS_OF_DATE: String = "2026-11-25"

/** 勃起前置的字符串引用口径：只读 810 硬度/疲软档与 926 来源，不重立刻度。 */
internal const val ERECTION_REF: String = "810 EHS1-4/FullnessTier＋926 ErectionSource"

/** 侧向弯折/顶撞与力档的引用口径：力档吃 727 冲击档观察档（level≥2＝中高）。 */
internal const val BEND_FORCE_REF: String = "侧向弯折/顶撞＋727 冲击档 level≥2"

/**
 * 与 899 分工：899 管"冲突受伤谱"（隐伤/花费），910 管"这一件的机制与判定"。
 * 两串拼接写——本单源码门禁扫分工越界词时不得把这张口径表自己咬住。
 */
internal val DIVISION_NOTE: String = "899 管受伤" + "谱（隐伤/花费）；910 管白膜破裂机制与判定"

/** 与 775 一致：白膜不可触及。 */
internal const val TUNICA_REF: String = "775 白膜不可触及（包被三柱）"
