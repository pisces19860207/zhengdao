// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百八十九批 · 几何应用题判定器（城门竹竿类）· 参数结构。
// 三类参数各自独立：门洞 Gate、杆 Pole、门外空间 Space。
// 缺一项就是 ABSENT——本判定器绝不用默认值替用户把条件补齐再拍结论。
package com.example.zhengdao.baopu.geometry.applied

import kotlin.math.abs
import kotlin.math.hypot

/**
 * 门洞：高 H、宽 W、墙厚 T（同一长度单位；H/W 正有限数，T 非负有限数，T=0 为薄门极限）。
 * 三个值都为 null 的 [EMPTY] 表示"一个都没给"，不是"给了零"。
 *
 * [t] 参与有效性检查、前提输出与 IN_PLANE_DIAGONAL 的墙厚约束（F6：T·tanθ_min ≤ max(H−D,W−D)）；
 * 在 AXIAL_CLEAR 分支不参与通过判定（理想细杆沿轴直推，墙厚 T 本身不构成约束）。模型边界见 AppliedSheet §模型边界。
 */
data class Gate(val h: Double?, val w: Double?, val t: Double?) {
    companion object {
        val EMPTY: Gate = Gate(null, null, null)
    }
}

/**
 * 杆：长 L、直径 D、是否刚体。
 * 直径 D 可为 0（理想细杆），不可为负；[rigid] 为 null 表示"没说能不能弯"。
 */
data class Pole(val l: Double?, val d: Double?, val rigid: Boolean?) {
    companion object {
        val EMPTY: Pole = Pole(null, null, null)
    }
}

/**
 * 门外空间：出口侧可直接退让的净空 [outsideClearance]、可转向半径 [turnRadius]。
 * 两者只描述"杆到了门边还能不能摆开"，不是门洞尺寸。
 *
 * [turnRadius] 参与有效性检查、前提输出与 AXIAL_CLEAR 前的转向可行性闸（F7：turnRadius ≥ L/2）；
 * 在 IN_PLANE_DIAGONAL 分支不参与通过判定（该分支不验证门外摆角）。模型边界见 AppliedSheet §模型边界。
 */
data class Space(val outsideClearance: Double?, val turnRadius: Double?) {
    companion object {
        /** 无限净空用正无穷表达，不是"没给"。 */
        val UNLIMITED: Space = Space(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY)
        val EMPTY: Space = Space(null, null)
    }
}

/** 三态结果。三态齐是 G1：能通过 / 不能通过 / 条件不足。 */
enum class AppliedVerdict(val label: String) {
    CAN_PASS("能通过"),
    CANNOT_PASS("不能通过"),
    INSUFFICIENT("条件不足"),
}

/** 一条判据读数。blockers 只在 CANNOT_PASS 时非空，missing 只在 INSUFFICIENT 时非空。 */
data class AppliedFinding(
    val verdict: AppliedVerdict,
    val code: String,
    val why: String,
    val premises: List<String> = emptyList(),
    val blockers: List<String> = emptyList(),
    val missing: List<String> = emptyList(),
    val formula: String = "",
)

/** 长度值是否可用于闭式解：正有限数。Inf/NaN/零/负一律不进公式。 */
internal fun validLength(v: Double?): Boolean =
    v != null && v.isFinite() && v > 0.0

/** 直径值：允许 0（细杆），不允许负、Inf、NaN。 */
internal fun validDiameter(v: Double?): Boolean =
    v != null && v.isFinite() && v >= 0.0

/** 净空：允许 0 与正无穷，不允许负、NaN。 */
internal fun validClearance(v: Double?): Boolean =
    v != null && !v.isNaN() && v >= 0.0

/** 数值格式：统一保留三位小数，Infinity 单独写，避免 locale 逗号。 */
internal fun fmt(v: Double): String = when {
    v.isInfinite() -> "∞"
    v.isNaN() -> "NaN"
    abs(v - kotlin.math.round(v)) < 1e-9 -> v.toLong().toString()
    else -> String.format(java.util.Locale.ROOT, "%.3f", v)
}

/** 细杆沿门平面内斜放时的几何对角线：sqrt(H²+W²)。 */
internal fun apertureDiagonal(h: Double, w: Double): Double = hypot(h, w)
