// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百九十五批（2026-11-29）· 立绘比例不变量：档位闭集。
//
// 为什么要有这一批：外观卡（869）、躯干（848）、骨点（866）、地形、三轴、下体形状都有了，
// 但**没有一条说"什么算比例错"** ⇒ 「头大身短」「五五分」拦不住，因为从没定义过。
// 用户原话：「画图时至少别出现人物比例不对」。
//
// 本文件的档名全是 **○ 本项目约定**，不宣称任何医学或人体测量学标准：
// · 八条不变量给的是区间（见 [ProportionCatalog]），区间只用来判"落没落在外面"；
// · 头的档（少年／成年／高个）、身高档（矮／中／高／很高）是画风档，不是发育分期，
//   更不是诊断口径——档名里不带任何判词，理由与 805 的三态判定同一条。
package com.example.zhengdao.baopu.state.bodyparts

/** 本单唯一来源口径（与邻单同格式）。头部三条比例另有 660 的实测出处，见 [ProportionCatalog.origenOf]。 */
const val PROPORTION_SOURCE: String =
    "派工单-2026-11-29-第九百九十五批（立绘比例不变量）＋660 docs/facts/body-proportions.json"
const val PROPORTION_AS_OF: String = "2026-11-29"

/**
 * 八条不变量。判据只问一件事：这条比值落没落在约定区间外。
 * [caliber] 是**分子／分母**的书面口径，写清楚是为了不让后来人把肩峰宽读成衣服肩宽
 * （660 的 body-proportions.json 明写两者不许混用，差两三厘米）。
 */
enum class RatioAxis(val level: Int, val cn: String, val caliber: String) {
    HEAD_BODY(0, "头身比", "身高／头高"),
    SHOULDER(1, "肩宽比", "肩峰宽／身高"),
    PUBIC(2, "耻骨高比", "耻骨高／身高"),
    ARM_SPAN(3, "臂展比", "臂展／身高"),
    HAND(4, "手长比", "手长／身高"),
    FOOT(5, "足长比", "足长／身高"),
    NECK(6, "颈头比", "颈长／头高"),
    SHIN_THIGH(7, "小腿大腿比", "小腿／大腿"),
    ;

    companion object {
        /** 表的规模锁：八条，加一条就必须改表与测试计数。 */
        const val COUNT: Int = 8

        fun of(level: Int): RatioAxis = entries[level.coerceIn(0, COUNT - 1)]
    }
}

/**
 * 头身比档（画风档，○ 约定）。分档区间在 [ProportionCatalog.headTierRange]。
 * [OVER] 是硬红档：九头身以上不是"更大的高个"，是画出来会头身不成比例的那一档。
 */
enum class HeadUnitTier(val level: Int, val label: String) {
    SHORT(0, "少年"),
    ADULT(1, "成年"),
    TALL(2, "高个"),
    OVER(3, "超九头"),
    ;

    companion object {
        const val COUNT: Int = 4
    }
}

/**
 * 身高档（○ 约定）。四档沿用 815 体脂档的"低／中／高／很高"命名习惯，不另造词。
 * 档名只说高低，不说好坏，也不带任何判词。
 */
enum class StatureBand(val level: Int, val label: String) {
    LOW(0, "矮"),
    MID(1, "中"),
    HIGH(2, "高"),
    TALLEST(3, "很高"),
    ;

    companion object {
        const val COUNT: Int = 4
    }
}

/**
 * 肩宽档：肩峰宽／身高 相对 660 人群区间的**位置**（低于下限／区间内／高于上限）。
 * 只有三档，档名取 817 卡字段 body.frame 的"窄／中／宽"，不新造词。
 */
enum class ShoulderBand(val level: Int, val label: String) {
    NARROW(0, "窄"),
    MID(1, "中"),
    WIDE(2, "宽"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/**
 * 体型档：逐字取 817 卡字段 `body.frame` 的三个档名。卡源未绑（853 未落地）⇒ 块里是"未定"，
 * 本包不编一个默认体型出来。
 */
enum class BuildBand(val level: Int, val label: String) {
    NARROW(0, "窄"),
    MID(1, "中"),
    WIDE(2, "宽"),
    ;

    companion object {
        const val COUNT: Int = 3

        /** 卡字段词 → 档；不在三档之内一律 null（不收近义词，也不猜）。 */
        fun ofWord(word: String): BuildBand? = entries.firstOrNull { it.label == word.trim() }
    }
}
