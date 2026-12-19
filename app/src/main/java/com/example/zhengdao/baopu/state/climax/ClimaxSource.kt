// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百八十四批 · 高潮与射出判定（个体差异 × 偏好匹配 × 情境调制）· 口径常量。
//
// 与 735 分工：735 管通道与排出形态（射出／流出）＋触发三分类；本单只判「会不会发生」，
// 不重定义 735 的两型与三分类。
// 引用既有件，不另造档：810／926／957／1022／781／734／658；未合件写 absent(pending:<号>)，不自算。
// 三态 likely／possible／unlikely（不用概率）；依据链 ≥2 条；固定标注「个体差异优先于规则」。
// 零 IO、零随机、零真实时钟；不做医学判断、不预测时间与次数、不做行为指导。
package com.example.zhengdao.baopu.state.climax

/** 本单唯一来源口径。 */
internal const val CLIMAX_SOURCE =
    "派工单-第七百八十四批（高潮与射出判定：个体差异×偏好匹配×情境调制）＋本项目工程假设"

/** 口径成形日。 */
internal const val CLIMAX_AS_OF = "2026-12-19"

/** 固定标注：每条判定输出都必须带这句，缺 ⇒ 红。 */
internal const val CLIMAX_ANNOTATION = "个体差异优先于规则"

/** 边界统一附言。 */
internal const val CLIMAX_DISCLAIMER = "非医疗判断"

/** 与既有件的引用口径（只引不改）。 */
internal const val REF_735 = "735 排出形态两型＋触发三分类（只引用，不重定义）"
internal const val REF_734 = "734 节律饱和与长期适应（SensitivityCurve 只引用）"
internal const val REF_781 = "781 敏感／愉悦两轴（未合：absent(pending:781)，不自算）"
internal const val REF_658 = "658 疲劳／出汗／心率档（Fatigue 只引用）"
internal const val REF_810 = "810 勃起硬度 EHS（只引用，本单不判硬度）"
internal const val REF_926 = "926 无性欲勃起（只引用，本单不判反射性）"
internal const val REF_957 = "957 不应期（未合：absent(pending:957)，不自算）"
internal const val REF_1022 = "1022 射精前兆三征（可选征象，不参与是否发生的判定）"
internal const val REF_748 = "748 伤情后果（未合：absent(pending:748)；本单不写伤情）"

/** 未合件的 absent 口径：不许自算，原样带在引用件行里。 */
internal const val PENDING_781 = "absent(pending:781)"
internal const val PENDING_957 = "absent(pending:957)"
internal const val PENDING_748 = "absent(pending:748)"