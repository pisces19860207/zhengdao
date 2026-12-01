// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百六十七批 · 下体形状拟真三件（分级／合法组合／过渡态）：档位闭集。
//
// 为什么要有这一批：形状族里已经有 920（长／粗／头相对大小三轴）、848（躯干骨架）、
// 866（骨点）、810（勃起五件，含皮量）、939（发育四档），但**没有一层说"这些档能不能
// 同时存在"**。单看每一档都合法，凑在一起就写成了不可能的身子（「极短极粗还没发育」
// 「疲软比勃起还长」）。
//
// 本文件只定义档，不写判据（判据在 GenitalShapeJudge.kt）：
// · [ShapeAxis]：七轴。前五轴＝派工单要的五组形态档；后两轴是组合判据要用的情境（不属五组）；
// · 长／粗／发育档**直接用 920／939 的既有枚举**，本文件一个档都不重立（S6）；
// · 弯／头型／皮量三轴本仓此前没有，在这里立，并在 [ShapeAxis.caliber] 写明各自的上位出处；
// · 只到 L2 复合代理：[AssemblyLevel] 的第三档（曲面／网格）在本层永不合法（S5）。
//
// 全档位、零数值：label 只有中文档名，level 只表先后，不是任何物理量。
// 顶层声明一律 internal：本单是纯口径层，公开面零变化（硬规七）。
package com.example.zhengdao.baopu.state.bodyparts

import com.example.zhengdao.baopu.state.prepuce.SkinAmount

/** 本单唯一来源口径（与邻单同格式）。每条结论都引用它，不许出处不明。 */
internal const val GENITAL_SHAPE_SOURCE: String =
    "派工单-2026-12-01-第八百六十七批（下体形状拟真三件）＋920／848／866／810／939 既有档位"

/** 口径成形日：档位定义、组合表与夹具都以这一天为准。 */
internal const val GENITAL_SHAPE_AS_OF: String = "2026-12-01"

/**
 * 七轴。
 *
 * [inFive] 为 true 的五个是本单要的「五组形态档」；[PUBERTY] 与 [PHASE] 只是组合判据要读的
 * 情境轴——把它们算进五组，会让「五组齐」这句话失去意义（S1 的计数锁因此按 [FIVE] 数）。
 *
 * [tierCount] 是该轴的档数：五组形态档各四档（0–3），发育档四档（939 原生四档），
 * 时相三档（疲软／半勃／勃起）。档数写在这里而不是散在各枚举里，判据才能一格一格遍历。
 */
internal enum class ShapeAxis(
    val order: Int,
    val label: String,
    val tierCount: Int,
    val inFive: Boolean,
    val caliber: String,
) {
    LENGTH(0, "长", 4, true, "取 920 LengthTier 四档（短／偏短／中／长）＋848 躯干耻骨位给可见起点"),
    GIRTH(1, "粗", 4, true, "取 920 Girth 四档（细／偏细／中等／粗）"),
    CURVE(2, "弯", 4, true, "○ 本项目约定：810 ErectProfile 只记勃起变化方向，静态弯曲度本仓此前无档"),
    GLANS(3, "头型", 4, true, "○ 本项目约定：920 GlansTier 只给相对大小，形状本仓此前无档（660 g.glansTip 为字段位）"),
    SKIN(4, "皮量", 4, true, "取 810 SkinAmount 三档细分（0／1＝不足，2＝适中，3＝富余），不另立第二套"),
    PUBERTY(5, "发育档", 4, false, "取 939 PubertyTier 四档（未起／初起／渐显／定型），本单不改一档"),
    PHASE(6, "时相", 3, false, "疲软／半勃／勃起：半勃属 868（尚未落地），本单只给三档不细分"),
    ;

    companion object {
        const val COUNT: Int = 7

        /** 五组形态档。S1 的「五组齐」按这张表数，不按 [entries]。 */
        val FIVE: List<ShapeAxis> = listOf(LENGTH, GIRTH, CURVE, GLANS, SKIN)

        init {
            require(entries.size == COUNT) { "七轴一个不多一个不少" }
            require(entries.map { it.order } == (0 until COUNT).toList()) { "轴序须从零连续" }
            require(FIVE.size == 5 && FIVE.all { it.inFive }) { "五组形态档必须恰好五个" }
            require(entries.filter { !it.inFive } == listOf(PUBERTY, PHASE)) { "情境轴只有发育档与时相" }
        }
    }
}

/**
 * 弯 0–3。**只给弯的度数档，不给方向**——方向是 810 [ErectAngle] 的账，
 * 两件事写进一个字段就会互相顶替（这和 810「五套枚举互不通兑」同一条纪律）。
 */
internal enum class CurveTier(val level: Int, val label: String) {
    STRAIGHT(0, "直"),
    SLIGHT(1, "微弯"),
    CLEAR(2, "明显弯"),
    STRONG(3, "大弯"),
    ;

    companion object {
        const val LAST = 3
        fun of(level: Int): CurveTier = entries[level.coerceIn(0, LAST)]
    }
}

/**
 * 头型 0–3（**形状**，不是大小）。相对大小仍归 920 [GlansTier]，两者不许互相顶替：
 * 「相对很大」可以说，但说不成「锥顶」；「锥顶」也不说明它大。
 */
internal enum class GlansShapeTier(val level: Int, val label: String) {
    ROUND(0, "圆钝"),
    DOME(1, "半球"),
    CONE(2, "锥顶"),
    FLAT(3, "偏扁"),
    ;

    companion object {
        const val LAST = 3
        fun of(level: Int): GlansShapeTier = entries[level.coerceIn(0, LAST)]
    }
}

/**
 * 皮量 0–3：对 810 [SkinAmount] 三档的**细分**，不是第二套真相。
 *
 * 810 只有三档（不足／适中／富余），派工单要四档，所以把「不足」拆成紧／偏紧两档；
 * 三档到四档的对应关系在构造处逐一写出，且 [SkinAmount] 三档一个都不许落空
 * （见 [GenitalShapeCatalog] 的 init：三档都要有至少一档指回来）。
 */
internal enum class SkinTier(val level: Int, val label: String, val skin: SkinAmount) {
    TIGHT(0, "紧", SkinAmount.SPARSE),
    LEAN(1, "偏紧", SkinAmount.SPARSE),
    ENOUGH(2, "适中", SkinAmount.MODERATE),
    AMPLE(3, "富余", SkinAmount.AMPLE),
    ;

    companion object {
        const val LAST = 3
        fun of(level: Int): SkinTier = entries[level.coerceIn(0, LAST)]
    }
}

/**
 * 时相三档。**这不是硬度档**：硬度是 810 的 [HardnessTier]／[FullnessTier]，本单只问
 * 「在疲软／半勃／勃起哪一段」，不问多硬。
 *
 * 三档之外不立第四档：「半勃」已经是一个中间态，再切细就变成「无休止的中间态」，
 * 正是本单 S4 要拦的那种写法。
 */
internal enum class PhaseTier(val level: Int, val label: String) {
    FLACCID(0, "疲软"),
    SEMI(1, "半勃"),
    ERECT(2, "勃起"),
    ;

    companion object {
        const val LAST = 2

        init {
            require(entries.size == 3) { "时相只有三档：疲软／半勃／勃起" }
        }

        fun of(level: Int): PhaseTier = entries[level.coerceIn(0, LAST)]
    }
}

/**
 * 几何层级。本单**只做前两级**：
 * · [L1_PROXY] 单个代理体（一个柱／一个球）；
 * · [L2_COMPOSITE] 复合代理（几个代理体拼起来，仍由档位驱动）；
 * · [L3_SURFACE] 曲面／网格（细分曲面、布线、UV 那一套）——本层永不合法，出现即红（S5）。
 */
internal enum class AssemblyLevel(val level: Int, val label: String, val allowed: Boolean) {
    L1_PROXY(1, "单代理", true),
    L2_COMPOSITE(2, "复合代理", true),
    L3_SURFACE(3, "曲面网格", false),
    ;

    companion object {
        const val LAST = 3

        /** 本层的上限：只到复合代理。 */
        val CEILING: AssemblyLevel = L2_COMPOSITE

        init {
            require(entries.size == 3) { "层级三档：单代理／复合代理／" + L3_SURFACE.label }
            require(entries.count { it.allowed } == 2 && !L3_SURFACE.allowed) {
                "只有前两级合法：" + L3_SURFACE.label + "在本层永不合法"
            }
        }

        fun of(level: Int): AssemblyLevel = entries[level.coerceIn(1, LAST) - 1]
    }
}
