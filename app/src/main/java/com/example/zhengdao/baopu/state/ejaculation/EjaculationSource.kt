// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百一十九批 · 射精链 v0：口径常量与来源依据（file:行）。
//
// 依据：派工单-第1419批-射精链v0.md ＋ 桌面素材「男性/」：
//   · 00-00-男性-生理总纲.txt:54（射精、高潮与不应期分离总纲）
//   · 00-00-男性-生理总纲.txt:67-68（梦遗：睡眠中的射精反射）
//   · 03_男性-状态氛围.txt:207-208（早泄：阈值极低、弱渗出拉丝）
//   · 03_男性-状态氛围.txt:221-222（无手射：不碰阴茎、核心/PC 肌绷紧渗出）
//   · 03_男性-状态氛围.txt:235-236（流精／软着射：疲软或半勃连续流）
//
// 边界：全档位、不写时间与容量数值；不做医学；与 810/868/730/780/1379 分列、不互推。
package com.example.zhengdao.baopu.state.ejaculation

/** 本单唯一来源口径。 */
internal const val EJACULATION_SOURCE: String =
    "派工单-第1419批-射精链v0（2026-12-19）＋男性素材（生理总纲:54/67、状态氛围:207/221/235）＋本项目工程假设"

/** 口径成形日。 */
internal const val EJACULATION_AS_OF: String = "2026-12-19"

/** 本包只产档位与关系，不做医学判定。 */
internal const val EJACULATION_NOTE: String = "档位与关系模型，非医学判定"

/** 来源 file:行（相对桌面「男性」文件夹；行号与素材 key/value 对齐）。 */
internal const val SRC_SEPARATION: String = "00-00-男性-生理总纲.txt:54"
internal const val SRC_NOCTURNAL: String = "00-00-男性-生理总纲.txt:67-68"
internal const val SRC_PREMATURE: String = "03_男性-状态氛围.txt:207-208"
internal const val SRC_HANDS_FREE: String = "03_男性-状态氛围.txt:221-222"
internal const val SRC_SOFT_FLOW: String = "03_男性-状态氛围.txt:235-236"

/** 与既有档分列的引用口径（只做字符串引用，不 import 邻单类型、不互推）。 */
internal const val REF_810_EHS: String = "810/906 硬度 EHS 0–4"
internal const val REF_868_DYNAMICS: String = "868 四维"
internal const val REF_730_RHYTHM: String = "730 节拍"
internal const val REF_780_VISCOSITY: String = "780 黏稠"
internal const val REF_1379_FLUID: String = "1379 液体"

/** 四段链每段的依据（每段都带 file:行；不写数值）。 */
internal const val BASIS_AROUSAL: String = "唤起档依据：" + SRC_SEPARATION
internal const val BASIS_PLATEAU: String = "平台档依据：" + SRC_PREMATURE + "（临界点前持续攀高）"
internal const val BASIS_EMISSION: String = "泄精档依据：" + SRC_SEPARATION + "＋" + SRC_SOFT_FLOW
internal const val BASIS_EXPULSION: String = "射出档依据：" + SRC_SEPARATION + "＋" + SRC_SOFT_FLOW
internal const val BASIS_RECOVERY: String = "消退/不应期依据：" + SRC_SEPARATION