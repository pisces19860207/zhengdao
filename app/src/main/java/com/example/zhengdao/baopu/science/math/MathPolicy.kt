// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百八十一批 · MathPolicy：科学域数学口径底座（EPS 三档＋lerp/clamp 单实现）。
// 980 盘点：容差常量散装（TOLERANCE/EPS/tolerance 口径）、lerp/clamp 自造 21 处/20 文件，
// 无统一入口。本件立**三档容差**与**lerp/clamp 唯一实现**；首批迁移 ≥30 处，每处留原值注释。
//
// 三档取值与 geometry 内核（Gjk/Epa，655/822 校准）主流值对齐：
//   STRICT=1e-12（Gjk REL_EPS/DUP_REL 同值）、FINE=1e-9（EPA_EPS_ABS/WEIGHT_REL 同值）、
//   COARSE=1e-3（CavityTolerances.CONTACT_EPS_REL 同值）。
// ⭐ 领域标定值**不入档**：1e-7（CavityTolerances.SETTLE_TOL_CM）、1e-4（Draw.number）、
//   1e-16/1e-8（Gjk 物理接触口径）、0.05/0.10/0.20（业务相对容差）等留在原地——
//   它们是带批量编号的校准值，迁移＝改口径，不属于本单「零行为变化」范围。
//
// 零 android import：本包只依赖 Kotlin 标准库。
package com.example.zhengdao.baopu.science.math

object MathPolicy {

    // ── EPS 三档 ──────────────────────────────────────────────────

    /** 严档 1e-12：进度/奇异/可视类判据。原散装：BearingSampler.kt:153 `1E-12`、SolarSolver.kt:123 `1e-12`。 */
    const val EPS_STRICT = 1e-12

    /** 细档 1e-9：数值比较/插值/地板类判据。原散装：EvolutionCompare.kt:116、Draw.kt:259、HeightField.kt:285、SolarSolver.kt:123、PortraitAppearanceTool.kt:224。 */
    const val EPS_FINE = 1e-9

    /** 粗档 1e-3：物理接触相对容差。原散装：CavityTolerances.kt:16 `CONTACT_EPS_REL = 1e-3`。 */
    const val EPS_COARSE = 1e-3

    // ── lerp 单实现 ───────────────────────────────────────────────

    /**
     * 线性插值唯一实现。原式（逐位一致，勿改写求值序）：
     * `low + (high - low) * t`（FormTables.kt:39、BodyFacts.kt:76）。
     * 注意 `low * (1 - t) + high * t` 在 IEEE754 下**不等价**——禁换写法。
     */
    fun lerp(low: Double, high: Double, t: Double): Double = low + (high - low) * t

    // ── clamp 单实现族 ────────────────────────────────────────────
    // 与 stdlib coerceIn 同构：min>max 抛 IllegalArgumentException；NaN 原样通过
    // （NaN<lo / NaN>hi 均为 false）；±0 保号。四类型各一份实现，其余一律委托。

    fun clampInt(v: Int, lo: Int, hi: Int): Int {
        require(lo <= hi) { "钳制区间倒置：max $hi < min $lo" }
        if (v < lo) return lo
        if (v > hi) return hi
        return v
    }

    fun clampLong(v: Long, lo: Long, hi: Long): Long {
        require(lo <= hi) { "钳制区间倒置：max $hi < min $lo" }
        if (v < lo) return lo
        if (v > hi) return hi
        return v
    }

    fun clampFloat(v: Float, lo: Float, hi: Float): Float {
        require(lo <= hi) { "钳制区间倒置：max $hi < min $lo" }
        if (v < lo) return lo
        if (v > hi) return hi
        return v
    }

    fun clampDouble(v: Double, lo: Double, hi: Double): Double {
        require(lo <= hi) { "钳制区间倒置：max $hi < min $lo" }
        if (v < lo) return lo
        if (v > hi) return hi
        return v
    }

    /** 单位区间钳制：与 `.coerceIn(0.0, 1.0)` 逐位一致（首批迁移 5 处散装）。 */
    fun clamp01(v: Double): Double = clampDouble(v, 0.0, 1.0)
}
