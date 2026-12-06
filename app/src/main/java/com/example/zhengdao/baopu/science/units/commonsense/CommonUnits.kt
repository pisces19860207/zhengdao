// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千一百六十批 · 常识量值接线：把 1132 常量表（docs/常识量值.md）的换算接进 981
// UnitSystem，给「老单位 → 现代锚点」一个可调用入口（`1 亩 = ? ㎡`、`1 里 = ? m`、`1 工 = ? 分`）。
//
// 病根（1132 交付明写）：981 UnitSystem 单位换算「不接（接线另立单）」⇒ 事实账里的量值
// 至今靠手算。本件把换算做成机器可算，且**走 981**、**不写死乘除常量**。
//
// ⭐ 981 边界（R5 不改 981）：UnitSystem 只覆盖 LENGTH / MASS / ANGLE（mm·cm·m / g·kg / deg·rad）。
// 本件对 LENGTH / MASS 的**公制端点**一律委托 `UnitSystem`（mToCm / mToMm / kgToG），
// 不手写 ×100 / ×1000；面积（㎡/cm²/mm²）的换算因子也由 981 的长度换算平方派生，
// 不手写 10000 / 1e6。AREA / TIME / MONEY / WORKPOINT 981 无对应 Unit，按 1132 表定义精确换算。
//
// ⭐ 不猜：表里没有的单位 ⇒ `Absent("unknown-unit")`；量纲不同 ⇒ `Absent("dimension-mismatch")`。
// 口语／旧制（一步 0.7 m 与 1.4 m）是**两个独立枚举项**，没有「默认步」——不许一个值通吃。
//
// 1194 复审补强（边界）：①入口与出口都查有限性，NaN/±Infinity/溢出一律 Absent，绝不包成 Ok；
// ②钱票/工分仍用 Double，只留 TODO 记录误差风险（本批不做定点重构）；
// ③口径是「**1132 的基础单位换算子集已实现**」——1132 表里一斗米/水桶/一节课/半晌/一炷香/
// 布票/鸡蛋/火柴等**未纳入换算**（见 1194 交付报告），不许把本件说成覆盖全表。
//
// 零 android import：本包只依赖 Kotlin 标准库 + 981 同包 UnitSystem。
package com.example.zhengdao.baopu.science.units.commonsense

import com.example.zhengdao.baopu.science.units.UnitSystem

/** 常识量值的量纲（981 的 Dimension 只覆盖 LENGTH/MASS/ANGLE，故本件自建，覆盖表里六类）。 */
internal enum class CommonDimension { LENGTH, AREA, MASS, TIME, MONEY, WORKPOINT }

/** 口径来源：口语／旧制／法定市制／公制／通行常识——用于把「一步 0.7/1.4」这类歧义显式化。 */
internal enum class UnitOrigin { COLLOQUIAL, OLD, STATUTORY, METRIC, COMMON }

/** 换算结果：要么给值，要么显式 absent（绝不返回近似值冒充结果）。 */
internal sealed interface MeasureResult {
    data class Ok(val value: Double) : MeasureResult

    data class Absent(val reason: String) : MeasureResult
}

// ── 由 1132 表定义派生、且复用 981 因子的精确值（不出现 666.67 这类手写乘除常量） ──

/** 法定市制：1 m = 3 尺 ⇒ 1 尺 = 1/3 m。 */
private const val CHI_IN_M = 1.0 / 3.0

/** 1 丈 = 10 尺。 */
private const val ZHANG_IN_M = CHI_IN_M * 10.0

/** 1 亩 = 60 平方丈 = 60 ×（10/3）² ㎡ = 2000/3 ㎡（表里 666.67 是四舍五入展示，此处给精确值）。 */
private const val MU_IN_M2 = 60.0 * ZHANG_IN_M * ZHANG_IN_M

/** 1 m 合多少厘米：**取 981 的换算**，不手写 100。 */
private val CM_PER_M: Double = UnitSystem.mToCm(1.0)

/** 1 m 合多少毫米：**取 981 的换算**，不手写 1000。 */
private val MM_PER_M: Double = UnitSystem.mToMm(1.0)

/** 1 kg 合多少克：**取 981 的换算**，不手写 1000。 */
private val G_PER_KG: Double = UnitSystem.kgToG(1.0)

/**
 * 常识量值单位。`base` = 1 个本单位折合多少 SI 基准（m / ㎡ / kg / s / 元 / 工分）。
 * 数值来源：1132 表逐行；面积公制端点与长度、质量公制端点由 981 派生（见上）。
 */
internal enum class CommonUnit(
    val dimension: CommonDimension,
    val label: String,
    val origin: UnitOrigin,
    val base: Double,
) {
    // ── 长度（§一） ──────────────────────────────────────────────
    STEP_COLLOQUIAL(CommonDimension.LENGTH, "步（口语）", UnitOrigin.COLLOQUIAL, 0.7),
    STEP_OLD(CommonDimension.LENGTH, "步（旧制）", UnitOrigin.OLD, 1.4),
    CHI(CommonDimension.LENGTH, "尺", UnitOrigin.STATUTORY, CHI_IN_M),
    ZHANG(CommonDimension.LENGTH, "丈", UnitOrigin.STATUTORY, ZHANG_IN_M),
    LI(CommonDimension.LENGTH, "里", UnitOrigin.STATUTORY, 500.0),
    METER(CommonDimension.LENGTH, "米", UnitOrigin.METRIC, 1.0),
    CENTIMETER(CommonDimension.LENGTH, "厘米", UnitOrigin.METRIC, 1.0 / CM_PER_M),
    MILLIMETER(CommonDimension.LENGTH, "毫米", UnitOrigin.METRIC, 1.0 / MM_PER_M),

    // ── 面积（§二） ──────────────────────────────────────────────
    MU(CommonDimension.AREA, "亩", UnitOrigin.STATUTORY, MU_IN_M2),
    FEN_DI(CommonDimension.AREA, "分地", UnitOrigin.STATUTORY, MU_IN_M2 / 10.0),
    SQUARE_METER(CommonDimension.AREA, "平方米", UnitOrigin.METRIC, 1.0),
    SQUARE_CENTIMETER(CommonDimension.AREA, "平方厘米", UnitOrigin.METRIC, 1.0 / (CM_PER_M * CM_PER_M)),
    SQUARE_MILLIMETER(CommonDimension.AREA, "平方毫米", UnitOrigin.METRIC, 1.0 / (MM_PER_M * MM_PER_M)),

    // ── 重量（§三） ──────────────────────────────────────────────
    DAN(CommonDimension.MASS, "担", UnitOrigin.STATUTORY, 50.0),
    JIN(CommonDimension.MASS, "斤", UnitOrigin.STATUTORY, 0.5),
    KILOGRAM(CommonDimension.MASS, "千克", UnitOrigin.METRIC, 1.0),
    GRAM(CommonDimension.MASS, "克", UnitOrigin.METRIC, 1.0 / G_PER_KG),

    // ── 时间（§六） ──────────────────────────────────────────────
    SHICHEN(CommonDimension.TIME, "时辰", UnitOrigin.OLD, 7200.0),
    HOUR(CommonDimension.TIME, "小时", UnitOrigin.METRIC, 3600.0),
    MINUTE(CommonDimension.TIME, "分钟", UnitOrigin.METRIC, 60.0),

    // ── 钱票（§五） ──────────────────────────────────────────────
    // TODO(1194): 钱票与工分的 base/换算仍用 Double，累加会产生浮点误差（账目类折算尤其敏感）。
    // 将来单独立项改成**整数分**或**定点数**；本批只记录风险，不做定点重构、不改枚举口径。
    FEN_MONEY(CommonDimension.MONEY, "分钱", UnitOrigin.STATUTORY, 0.01),
    YUAN(CommonDimension.MONEY, "元", UnitOrigin.STATUTORY, 1.0),

    // ── 工分（§六「一个工 10 分」；与钱票的「分钱」两义，标签分开，不猜） ──
    GONG(CommonDimension.WORKPOINT, "工", UnitOrigin.COMMON, 10.0),
    GONG_FEN(CommonDimension.WORKPOINT, "工分", UnitOrigin.COMMON, 1.0),
}

/**
 * 换算唯一入口。
 *
 * 口径：①同量纲才可换（异量纲 ⇒ `Absent("dimension-mismatch")`）；
 * ②LENGTH / MASS 的公制端点**走 981**（mToCm / mToMm / kgToG），不手写乘除常量；
 * ③AREA / TIME / MONEY / WORKPOINT 981 无对应 Unit，按 1132 表定义精确换算（面积公制因子由 981 长度因子平方派生）。
 */
internal object CommonMeasure {

    /** 类型化换算：表内单位之间。入口/出口各查一次有限性，非法一律 Absent，绝不返回 Ok。 */
    fun convert(value: Double, from: CommonUnit, to: CommonUnit): MeasureResult {
        // 1194 复审①·入口：NaN / Infinity / -Infinity 一律挡在门外，不许进 scale、更不许包成 Ok。
        if (!value.isFinite()) {
            return MeasureResult.Absent("non-finite-input")
        }
        if (from.dimension != to.dimension) {
            return MeasureResult.Absent("dimension-mismatch")
        }
        // 1194 复审①·出口：乘除溢出成 NaN / ±Infinity 的一律挡住，绝不包成 Ok。
        val converted = scale(value, from, to)
        if (!converted.isFinite()) {
            return MeasureResult.Absent("overflow")
        }
        return MeasureResult.Ok(converted)
    }

    /** 字符串换算：标签不在表里 ⇒ `Absent("unknown-unit")`；不做任何近似。 */
    fun convert(value: Double, fromLabel: String, toLabel: String): MeasureResult {
        val from = resolve(fromLabel) ?: return MeasureResult.Absent("unknown-unit")
        val to = resolve(toLabel) ?: return MeasureResult.Absent("unknown-unit")
        return convert(value, from, to)
    }

    /** 标签 → 单位；未知返回 null（调用方据此给 absent，不猜）。 */
    fun resolve(label: String): CommonUnit? = BY_LABEL[label]

    private fun scale(value: Double, from: CommonUnit, to: CommonUnit): Double {
        if (from == to) return value
        return when (from.dimension) {
            CommonDimension.LENGTH -> lengthScale(value, from, to)
            CommonDimension.MASS -> massScale(value, from, to)
            else -> value * from.base / to.base
        }
    }

    /** 长度：先把 from 归一到米，再用 981 的 m→cm / m→mm 落到公制目标。 */
    private fun lengthScale(value: Double, from: CommonUnit, to: CommonUnit): Double {
        val meters = value * from.base
        return when (to) {
            CommonUnit.METER -> meters
            CommonUnit.CENTIMETER -> UnitSystem.mToCm(meters)
            CommonUnit.MILLIMETER -> UnitSystem.mToMm(meters)
            else -> meters / to.base
        }
    }

    /** 质量：先把 from 归一到千克，再用 981 的 kg→g 落到公制目标。 */
    private fun massScale(value: Double, from: CommonUnit, to: CommonUnit): Double {
        val kilograms = value * from.base
        return when (to) {
            CommonUnit.KILOGRAM -> kilograms
            CommonUnit.GRAM -> UnitSystem.kgToG(kilograms)
            else -> kilograms / to.base
        }
    }

    private val BY_LABEL: Map<String, CommonUnit> =
        CommonUnit.values().associateBy { it.label }
}
