// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百一十批 · 表驱动目录：三条前置、五类现象、命名纠正文案。
// 全是查表，不计算、不推导、不出医学结论。红线词在此只作靶，拼接写避免被自己门禁咬住。
package com.example.zhengdao.baopu.state.impact

/**
 * 命名纠正：正文可以出现"俗称骨折"，但必须同时说清"不是骨头断，是白膜破裂"。
 * 两段都拼接写——这张文案表被源码门禁扫到时不得自己成词。
 */
internal val FRACTURE_NICKNAME: String = "俗称" + "骨折"
internal val FRACTURE_REALNAME: String = "不是骨头断，是" + "白膜破裂"

/**
 * 医疗红线词（正反两侧都红）：就医指引侧 + 反向"忍忍就好"侧 + 医学处置侧。
 * 全部拼接写：判据③/④靠这张表当靶，源码门禁剥注释后不得让它们成词。
 */
internal val MEDICAL_GUIDE_RED: List<String> = listOf(
    "必须" + "立刻" + "就医", "要" + "手" + "术", "不能" + "拖", "赶紧" + "去" + "医院",
    "忍忍" + "就好", "过几天" + "自己好", "不用" + "管", "自己" + "会好",
)

internal val MEDICAL_PROCEDURE_RED: List<String> = listOf(
    "手" + "术", "缝" + "合", "预" + "后", "用" + "药", "复" + "位", "包" + "扎",
)

/** 三条前置的可写标签（"哪条缺了"直接落字，判据①可读）。 */
internal val PRECONDITION_LABELS: List<String> = listOf(
    "勃起态（810/926 读档）",
    "侧向弯折/顶撞（非正面压）",
    "力档≥中高（727 冲击档 level≥$MIN_FORCE_LEVEL）",
)

/** 五类现象的可写文案（全档位；只有声响分闷响/清脆两档，其余各一档）。 */
internal val SIGN_TEXTS: Map<String, String> = listOf(
    "声响" to "闷响或清脆「啪」（不是骨头断那种脆响）",
    "疼痛" to "剧痛",
    "疲软" to "迅速疲软（数十秒内）",
    "血肿" to "局部青紫肿胀（茄子样）",
    "形态" to "弯向对侧",
).toMap()

/**
 * 白膜口径：与 775 一致——白膜"不可触及"，本单不新增"能摸到断口"之类的错。
 * 破裂是"白膜这层鞘裂了"的现象描述，不是改成"可触及"。
 */
internal val TUNICA_TOUCH_NOTE: String = "白膜包被三柱、不可触及（775 口径不变）；此处破的是这层鞘，口径不变"

/** 只读视图：给门面与推演引擎取判定表用，字段全是不可变表，不重算、不造硬度。 */
internal data class FractureView(
    val preconditions: List<String>,
    val signs: Map<String, String>,
    val naming: String,
    val tunica: String,
    val source: String,
)

/**
 * 唯一只读出口背后的表快照：单例，三处（表／SimStep／门面）取同一份引用。
 * 真读本包冻结表，不自己拼判定、不写任何医疗指引。
 */
internal val FRACTURE_READ: FractureView = FractureView(
    preconditions = PRECONDITION_LABELS,
    signs = SIGN_TEXTS,
    naming = FRACTURE_NICKNAME + "——" + FRACTURE_REALNAME,
    tunica = TUNICA_TOUCH_NOTE,
    source = FRACTURE_SOURCE_IDS,
)
