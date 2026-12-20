// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百一十一批 · 表驱动目录：派生方向表（逐项带依据）、775 十四子区映射、阴囊弱相关、红线词靶。
// 第一千四百二十九批 · 775 增补：阴囊行 code 由自造邻区名改为正式 SubzoneId.SCROTUM.code。
// 全是查表，不计算、不推导、不给次数、不出医学结论。红线词在此只作靶，拼接写避免被本包门禁咬住。
package com.example.zhengdao.baopu.state.activity

import com.example.zhengdao.baopu.state.subzone.SubzoneId

/** 一条派生方向：方向档＋一条依据（判据④：basis 必须非空）。 */
internal data class Derivation(
    val key: String,
    val direction: DirectionTier,
    val basis: String,
)

/**
 * 八类派生方向表：每项只给方向＋一条依据，禁"越多越强"式单调评价。
 * 敏感度项是 BIDIRECTIONAL（两方向均可能），情绪项 FLAT（可高可低不默认联动）。
 */
internal val DERIVATIONS: List<Derivation> = listOf(
    Derivation("盆底/PC 肌张力", DirectionTier.HIGHER, BASIS_PELVIC),
    Derivation("射精阈值", DirectionTier.HIGHER, BASIS_THRESHOLD),
    Derivation("恢复/不应期", DirectionTier.HIGHER, BASIS_RECOVERY),
    Derivation("皮肤摩擦痕迹", DirectionTier.HIGHER, BASIS_FRICTION),
    Derivation("分泌物与气味基线", DirectionTier.HIGHER, BASIS_SECRETION),
    Derivation("敏感度", DirectionTier.BIDIRECTIONAL, BASIS_SENSITIVITY),
    Derivation("情绪/性张力基线", DirectionTier.FLAT, BASIS_EMOTION),
    Derivation("作息/疲劳", DirectionTier.HIGHER, BASIS_SLEEP),
)

/** 子区级冻结 code（775 十四 + 1429 阴囊＝十五个，只许引用不许改名）。 */
internal val SUBZONE_CODES: List<String> = SubzoneId.entries.map { it.code }

/** 龟头系 code（黏膜为主），变化档须 ≥ 柱身。 */
internal val GLANS_CODES: Set<String> = setOf(SubzoneId.APEX.code, SubzoneId.GLANS_BODY.code, SubzoneId.GLANS_CROWN.code, SubzoneId.SULCUS.code, SubzoneId.FRENULUM.code, SubzoneId.MEATUS_RIM.code, SubzoneId.MEATUS_SLIT.code)

/** 柱身 code（判据补②的比较基准）。 */
internal val SHAFT_CODES: Set<String> = setOf(SubzoneId.SHAFT_PROXIMAL.code, SubzoneId.SHAFT_MID.code, SubzoneId.SHAFT_DISTAL.code)

/** 冠沟/内板 code（判据补③：残留与清洁需求随频率上升）。 */
internal val RESIDUE_CODES: Set<String> = setOf(SubzoneId.GLANS_CROWN.code, SubzoneId.SULCUS.code, SubzoneId.PREPUCE_INNER.code)

/**
 * 子区行：code 引用 775；changeTier 是"同一频率下该区变化明显度"档（不是活动次数档）。
 * 龟头系（黏膜）3 档、柱身（皮肤）1 档、包皮内板（黏膜＋残留）3 档、根部 1 档。
 * residueClean=true 表示该区现象含残留/清洁需求随频率上升。
 */
internal data class SubzoneRow(
    val code: String,
    val family: SubzoneFamily,
    val changeTier: Int,
    val mark: String,
    val basis: String,
    val residueClean: Boolean = false,
)

/** 十四子区映射（用 775 的 code，逐区分档，不许整根一个档）。 */
internal val SUBZONE_ROWS: List<SubzoneRow> = listOf(
    SubzoneRow(SubzoneId.APEX.code, SubzoneFamily.GLANS_SYSTEM, 3, "尖端更易一触即敏（频繁时耐受上升或更敏感两向均见）", BASIS_GLANS_BODY),
    SubzoneRow(SubzoneId.GLANS_BODY.code, SubzoneFamily.GLANS_SYSTEM, 3, "体部黏膜薄神经密：摩擦耐受上升或更敏感两向均见", BASIS_GLANS_BODY),
    SubzoneRow(SubzoneId.GLANS_CROWN.code, SubzoneFamily.GLANS_SYSTEM, 3, "冠部残留积聚增多、清洁需求上升、可见摩痕", BASIS_CORONA_SULCUS, residueClean = true),
    SubzoneRow(SubzoneId.SULCUS.code, SubzoneFamily.GLANS_SYSTEM, 3, "冠状沟残留最多、清洁需求上升、摩痕最常见", BASIS_CORONA_SULCUS, residueClean = true),
    SubzoneRow(SubzoneId.FRENULUM.code, SubzoneFamily.GLANS_SYSTEM, 3, "系带牵拉最频繁：可见微裂或一扯就疼", BASIS_FRENULUM),
    SubzoneRow(SubzoneId.MEATUS_RIM.code, SubzoneFamily.GLANS_SYSTEM, 2, "尿道口缘频繁后短暂刺痛或发紧", BASIS_MEATUS),
    SubzoneRow(SubzoneId.MEATUS_SLIT.code, SubzoneFamily.GLANS_SYSTEM, 2, "尿道口裂隙频繁后短暂发紧（只记现象）", BASIS_MEATUS),
    SubzoneRow(SubzoneId.SHAFT_PROXIMAL.code, SubzoneFamily.SHAFT_SYSTEM, 1, "柱身近端摩痕更浅更慢", BASIS_SHAFT),
    SubzoneRow(SubzoneId.SHAFT_MID.code, SubzoneFamily.SHAFT_SYSTEM, 1, "柱身中段摩痕更浅更慢、血管可见度随充血", BASIS_SHAFT),
    SubzoneRow(SubzoneId.SHAFT_DISTAL.code, SubzoneFamily.SHAFT_SYSTEM, 1, "柱身远端摩痕更浅更慢", BASIS_SHAFT),
    SubzoneRow(SubzoneId.RADIX.code, SubzoneFamily.SHAFT_SYSTEM, 1, "根部摩擦少：可见压痕或束带痕", BASIS_RADIX),
    SubzoneRow(SubzoneId.PREPUCE_INNER.code, SubzoneFamily.SHAFT_SYSTEM, 3, "内板黏膜＋残留：气味湿感清洁受影响最明显", BASIS_PREPUCE_INNER, residueClean = true),
    SubzoneRow(SubzoneId.PREPUCE_OUTER.code, SubzoneFamily.SHAFT_SYSTEM, 1, "外板类皮肤：与柱身同族变化更浅更慢", BASIS_PREPUCE_OUTER),
    SubzoneRow(SubzoneId.PREPUCE_ORIFICE.code, SubzoneFamily.SHAFT_SYSTEM, 1, "包皮口缘变化浅、随外板族", BASIS_PREPUCE_OUTER),
)

/** 阴囊单列弱相关行（1429 起用 775 正式 code，不再自造邻区名）。changeTier=0：垂度不随活动频率走。 */
internal val SCROTUM_ROW: SubzoneRow = SubzoneRow(
    code = SubzoneId.SCROTUM.code,
    family = SubzoneFamily.SCROTUM_WEAK,
    changeTier = 0,
    mark = "弱相关：主要随温湿变化，垂度不随活动频率变动",
    basis = BASIS_SCROTUM,
)

// ── 红线词靶表：全部拼接写，剥注释后在本包源码里不成词 ──────────────────────

/** 判据②：道德化/单调评价词（越多越强 / 越少越纯 / 越多越脏 / 越少越冷淡）。 */
internal val MORALIZE_RED: List<String> = listOf(
    "越多" + "越强", "越少" + "越纯", "越多" + "越脏", "越少" + "越冷淡",
)

/** 判据⑥：医学词（前列腺炎 / 性功能减退 / 激素）与行为建议词。 */
internal val MEDICAL_RED: List<String> = listOf(
    "前列" + "腺炎", "性功" + "能减退", "激" + "素",
)
internal val ADVICE_RED: List<String> = listOf(
    "就" + "医", "吃" + "药", "去" + "医院", "建议" + "服用", "体育" + "锻炼",
)

/** 判据⑦：评价关系与人格词。 */
internal val PERSONALITY_RED: List<String> = listOf(
    "滥" + "交", "纵" + "欲", "道" + "德败坏", "人" + "品",
)

/** 定档纪律：给档不给次数（禁"每周几次"等次数写法）。 */
internal val FREQ_COUNT_RED: List<String> = listOf(
    "每周" + "三次", "每周" + "两次", "每周" + "几次", "一天" + "几次", "每月" + "几次",
)

/** 判据补⑤：阴囊写成"因频率而垂度变化"⇒红。 */
internal val SCROTUM_DRIFT_RED: List<String> = listOf(
    "因频" + "率而垂度", "频率" + "导致阴囊垂", "活动" + "多所以垂度",
)

/** 判据补④：系带只写现象不给处置（缝合/涂药/包扎）。 */
internal val DISPOSAL_RED: List<String> = listOf(
    "涂" + "药", "缝" + "合", "包" + "扎",
)

/** 907 分离的联动错写：由活动频率推出欲望档。 */
internal val LIBIDO_COUPLE_RED: List<String> = listOf(
    "频率" + "高所以欲望强", "活动" + "少所以没欲望", "次数" + "多则性欲旺",
)
