// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百五十七批 · 高潮·不应期与风险细则：口径常量。
// 全档位、零数值、不做医学。外部只给档（912）；缺参 absent(reason)。
//
// 只做字符串引用，不 import 邻单类型、不改 926/907/810/906：
//   · 硬度只引 810/906 的 EHS 0–4；
//   · 分离原则只引 907 S3（反射性勃起≠性欲）；
//   · 反射类型只引 926 四类（夜勃/晨勃/尿勃/摩擦）；
//   · 射精前兆只引 1022 三征；时间推进走 892（已合，不另造）。
// 784/911 未合 ⇒ absent(pending:<号>)；不写疾病名（POIS/早泄只是「真实可分离」的例）。
package com.example.zhengdao.baopu.state.erect

/** 本单唯一来源口径。 */
internal const val AFTERGLOW_SOURCE: String =
    "派工单-第九百五十七批（高潮·不应期与风险细则：只给档·不做医学·默认恢复）＋本项目工程假设"

/** 口径成形日。 */
internal const val AFTERGLOW_AS_OF: String = "2026-12-19"

/** 硬度字符串引用口径：810/906 已合，EHS 0–4，0=FLACCID。本包不重立刻度、不新增分级。 */
internal const val AFTERGLOW_HARDNESS_REF: String = "EHS 0–4（810/906）"

/** 时间推进字符串引用口径：892 已合，走 SimStep 八阶段，不另造时间曲线。 */
internal const val AFTERGLOW_TIME_REF: String = "892 SimStep 八阶段"

/** 分离原则字符串引用口径：907 S3「反射性勃起≠性欲」，本单不另立口径。 */
internal const val AFTERGLOW_SEPARATION_REF: String = "907 S3"

/** 反射类型字符串引用口径：926 四类，本单不应期与之并列、不混。 */
internal const val AFTERGLOW_REFLEX_REF: String = "926 四类反射（夜勃/晨勃/尿勃/摩擦）"

/** 射精前兆字符串引用口径：1022 三征（呼吸乱/肌肉绷/渗液），只引用、不另立。 */
internal const val AFTERGLOW_PREMONITION_REF: String = "1022 射精前兆三征"

/** 未合依赖的缺席口径——推演里标 absent(pending:<号>)，不拿默认顶。 */
internal const val AFTERGLOW_PENDING_CLIMAX: String = "absent(pending:784)" // 784 高潮与射出判定，豆包在做、未合
internal const val AFTERGLOW_PENDING_FREQUENCY: String = "absent(pending:911)" // 911 性活动频率档，未合

/** 默认恢复口径：当次短/中、次日基本恢复——「睡一觉就回来了」。 */
internal const val AFTERGLOW_RECOVERY_DEFAULT_LABEL: String = "短"
internal const val AFTERGLOW_NEXT_DAY_DEFAULT_LABEL: String = "基本恢复"

/** 912 口径：对外只给档名与依据。 */
internal const val AFTERGLOW_GRADES_ONLY: String = "912：对外只给档，不写计量点值"
