// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百八十一批 · UnitSystem：科学域单位制底座（换算单一入口）。
// 980 盘点：全仓 0 命中「UnitSystem」，单位以后缀命名散装（form 三件 GenitalModel 79 /
// HeightField 37 / BodyFrame 31 处 Cm/Mm/Kg/Deg 后缀），量纲错配无从拦截。本件先立换算
// 单一入口并覆盖 form 三件已在用的单位；**不重命名任何既有字段**（radiusMm/heightCm 等
// 照旧），迁移只把散装换算式改道到本入口。
//
// ⭐ 逐位口径：换算不走「基准因子链」。toBase/fromBase 两次乘除会破坏 IEEE754 逐位等价
// （÷10.0 与 ×0.1 不等价，见 ScienceParityTest 负例）。本入口是**同量纲直连对表**：
// 每条公式与迁移前生产散装式逐位一致，未直连的组合一律返回 null 拒猜因子。
//
// 零 android import：本包只依赖 Kotlin 标准库（kotlin.math.PI）。
package com.example.zhengdao.baopu.science.units

import kotlin.math.PI

/** 量纲：跨维换算必须查不到（返回 null），不许猜因子。 */
enum class Dimension {
    LENGTH,
    MASS,
    ANGLE,
}

/** 单位枚举：symbol 用词干，对应 form 三件既有后缀命名（Mm/Cm/Kg/Deg…）。 */
enum class Unit(val dimension: Dimension, val symbol: String) {
    MILLIMETER(Dimension.LENGTH, "mm"),
    CENTIMETER(Dimension.LENGTH, "cm"),
    METER(Dimension.LENGTH, "m"),
    GRAM(Dimension.MASS, "g"),
    KILOGRAM(Dimension.MASS, "kg"),
    DEGREE(Dimension.ANGLE, "deg"),
    RADIAN(Dimension.ANGLE, "rad"),
}

/**
 * 单位换算唯一入口。每条直连公式旁注「原式」＝迁移前生产代码的散装写法（981 首批迁移）。
 * 增补新换算必须同时：①给逐位对拍（ScienceParityTest / UnitSystemTest）；②登记本表。
 */
object UnitSystem {

    // ── 长度：mm/cm/m ──────────────────────────────────────────────

    /** 原式：`x / MM_PER_CM`（GenitalModel.kt:75 等 16 处，MM_PER_CM=10.0）。 */
    fun mmToCm(v: Double): Double = v / 10.0

    /** 原式：`x * MM_PER_CM`（GenitalModel.kt:304）。 */
    fun cmToMm(v: Double): Double = v * 10.0

    /** 原式：`x / CM_PER_M`（HumanBodySpec.kt:156，CM_PER_M=100.0）。 */
    fun cmToM(v: Double): Double = v / 100.0

    /** cm→m 的反向（首批生产无用点，为闭环补；对拍钉逐位）。 */
    fun mToCm(v: Double): Double = v * 100.0

    /** 原式：无（988 计算器单位表自建语义零改；此处按 ÷1000.0 直连口径首立）。 */
    fun mmToM(v: Double): Double = v / 1000.0

    /** 原式：无（同上闭环补）。 */
    fun mToMm(v: Double): Double = v * 1000.0

    // ── 质量：g/kg ────────────────────────────────────────────────

    /** 原式：无（form 三件 BodyFrame 只有 weightKg 命名，无换算用点；闭环口径首立）。 */
    fun kgToG(v: Double): Double = v * 1000.0

    /** 原式：无（同上）。 */
    fun gToKg(v: Double): Double = v / 1000.0

    // ── 角度：deg/rad ─────────────────────────────────────────────

    /** 原式：`curvature * d * PI / 180.0`（GenitalModel.kt:322）、`d * PI / 180.0`（SolarSolver.rad）。 */
    fun degToRad(v: Double): Double = v * PI / 180.0

    /** 原式：`r * 180.0 / PI`（SolarSolver.deg，981 迁移）。 */
    fun radToDeg(v: Double): Double = v * 180.0 / PI

    // ── 表驱动的通用口 ────────────────────────────────────────────

    /**
     * 通用换算：同维查直连表；同单位原样返回；跨维或未直连返回 null——**不许猜因子**，
     * 要新组合就在上面加直连 fun 并配逐位对拍。
     */
    fun convert(v: Double, from: Unit, to: Unit): Double? {
        if (from == to) return v
        if (from.dimension != to.dimension) return null
        return direct[from to to]?.invoke(v)
    }

    /** 全量直连表：convert 的唯一后端；每条指向同一条直连 fun（单一实现两份入口）。 */
    private val direct: Map<Pair<Unit, Unit>, (Double) -> Double> = mapOf(
        (Unit.MILLIMETER to Unit.CENTIMETER) to { v -> mmToCm(v) },
        (Unit.CENTIMETER to Unit.MILLIMETER) to { v -> cmToMm(v) },
        (Unit.CENTIMETER to Unit.METER) to { v -> cmToM(v) },
        (Unit.METER to Unit.CENTIMETER) to { v -> mToCm(v) },
        (Unit.MILLIMETER to Unit.METER) to { v -> mmToM(v) },
        (Unit.METER to Unit.MILLIMETER) to { v -> mToMm(v) },
        (Unit.KILOGRAM to Unit.GRAM) to { v -> kgToG(v) },
        (Unit.GRAM to Unit.KILOGRAM) to { v -> gToKg(v) },
        (Unit.DEGREE to Unit.RADIAN) to { v -> degToRad(v) },
        (Unit.RADIAN to Unit.DEGREE) to { v -> radToDeg(v) },
    )
}
