// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百二十六批 · 无性欲勃起（夜勃/晨勃/尿勃/摩擦）判定层：口径常量。
//
// 方向必须反：libido 默认不是「有」，是「未证明」。
// 907 已把「反射性勃起 ≠ 性欲」写成原则（S3）；本单是落地，不另立口径。
// 本包只做字符串引用，不 import 邻单类型；硬度只引 EHS 0–4（906 已合），不新增分级。
package com.example.zhengdao.baopu.state.erect

/** 本单唯一来源口径。 */
const val REFLEX_SOURCE: String =
    "派工单-2026-11-28-第九百二十六批（无性欲勃起：夜勃/晨勃/尿勃/摩擦）＋本项目工程假设"

/** 口径成形日。 */
const val REFLEX_AS_OF: String = "2026-11-28"

/** 硬度字符串引用口径：906 已合，EHS 0–4，0=FLACCID。本包不重立刻度、不新增分级。 */
const val REFLEX_HARDNESS_REF: String = "EHS 0–4"

/** 时间进程的字符串引用口径：只引用 868 实测，不自己写时间曲线。 */
const val TIME_REF: String = "868"

/** 分离原则的字符串引用口径：907 分离清单 S3「反射性勃起≠性欲」，不另立口径。 */
const val SEPARATION_REF: String = "907 S3"

/** libido 缺省的档名：未证明，不是「有」。E2 源码断言钉的就是它。 */
const val LIBIDO_DEFAULT_LABEL: String = "未证明"
