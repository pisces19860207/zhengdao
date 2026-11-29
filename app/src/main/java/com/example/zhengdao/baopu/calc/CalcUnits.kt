// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百八十八批 · 单位层：量纲 + 换算因子。同量纲可加（先归一到基准单位），
// 异量纲报错且点名**两个原始单位**，绝不猜测换算。
//
// 与 981 的关系：981 规划的 `UnitSystem + MathPolicy` 在源码中尚未落地
// （docs/科学域现状.md:145 明记「全仓 0 命中」），本表是 calc 包**内部**用量，
// 不改、不伪装、不预占 981 的任何语义；将来 981 落地，桥接只换这张表的数据源。
package com.example.zhengdao.baopu.calc

/** 量纲：只有量纲相同才允许加减；换算因子都是精确有理数。 */
internal enum class CalcDimension(val label: String) {
    MASS("质量"),
    LENGTH("长度"),
    TIME("时间"),
    VOLUME("体积"),
    DIMENSIONLESS("无量纲"),
}

/** 一个单位：后缀名、量纲、从该单位到基准单位的精确因子。 */
internal data class CalcUnit(
    val symbol: String,
    val dimension: CalcDimension,
    val toBase: Rat,
)

/** 带单位的值：[value] 恒为**基准单位**下的精确值，[unit] 保留用户写的后缀供回显。 */
internal data class CalcMeasure(val value: Exact, val unit: CalcUnit?) {

    /** 把基准值换成 [target] 单位下的精确值（分母不为零已由 [Rat.div] 保证）。 */
    fun scaledIn(target: CalcUnit?): Exact =
        if (target == null) value else value / Exact(target.toBase)

    /** 换成另一个单位回显（同量纲）。 */
    fun displayIn(target: CalcUnit?): String {
        val scaled = scaledIn(target)
        val suffix = target?.symbol.orEmpty()
        return "${scaled.exactText()}$suffix | ${scaled.decimalText()}$suffix"
    }

    companion object {
        fun scalar(value: Exact) = CalcMeasure(value, null)
    }
}

internal object CalcUnits {

    /** 基准单位：kg / m / s / L；因子为「1 个本单位 = 多少基准单位」。 */
    private val TABLE: List<CalcUnit> = listOf(
        CalcUnit("kg", CalcDimension.MASS, Rat.ONE),
        CalcUnit("g", CalcDimension.MASS, Rat.of(1, 1000)),
        CalcUnit("mg", CalcDimension.MASS, Rat.of(1, 1_000_000)),
        CalcUnit("t", CalcDimension.MASS, Rat.of(1000, 1)),
        CalcUnit("m", CalcDimension.LENGTH, Rat.ONE),
        CalcUnit("cm", CalcDimension.LENGTH, Rat.of(1, 100)),
        CalcUnit("mm", CalcDimension.LENGTH, Rat.of(1, 1000)),
        CalcUnit("km", CalcDimension.LENGTH, Rat.of(1000, 1)),
        CalcUnit("s", CalcDimension.TIME, Rat.ONE),
        CalcUnit("min", CalcDimension.TIME, Rat.of(60, 1)),
        CalcUnit("h", CalcDimension.TIME, Rat.of(3600, 1)),
        CalcUnit("L", CalcDimension.VOLUME, Rat.ONE),
        CalcUnit("mL", CalcDimension.VOLUME, Rat.of(1, 1000)),
    )

    /** 别名 → 标准后缀（大小写不敏感；中文名也收，避免用户写「千克」被当成未知）。 */
    private val ALIASES: Map<String, String> = mapOf(
        "kg" to "kg", "千克" to "kg", "公斤" to "kg",
        "g" to "g", "克" to "g",
        "mg" to "mg", "毫克" to "mg",
        "t" to "t", "吨" to "t",
        "m" to "m", "米" to "m",
        "cm" to "cm", "厘米" to "cm",
        "mm" to "mm", "毫米" to "mm",
        "km" to "km", "千米" to "km", "公里" to "km",
        "s" to "s", "秒" to "s",
        "min" to "min", "分钟" to "min",
        "h" to "h", "小时" to "h",
        "l" to "L", "升" to "L",
        "ml" to "mL", "毫升" to "mL",
    )

    private val BY_SYMBOL: Map<String, CalcUnit> = TABLE.associateBy { it.symbol }

    val symbols: Set<String> = ALIASES.keys

    fun find(raw: String): CalcUnit? {
        val key = ALIASES[raw.lowercase()] ?: ALIASES[raw] ?: return null
        return BY_SYMBOL[key]
    }

    /** 把用户写的单位值归一到基准单位；[raw] 必须已经过 [find] 校验。 */
    fun normalize(value: Exact, raw: String): CalcMeasure {
        val unit = find(raw) ?: throw CalcException("不认识的单位后缀「$raw」")
        return CalcMeasure(value * Exact(unit.toBase), unit)
    }

    /**
     * 加减的唯一入口：同量纲才可算；异量纲点名两个原始单位。
     * 两个都是无量纲（unit=null）时按标量相加。
     */
    fun add(left: CalcMeasure, right: CalcMeasure, op: String): CalcMeasure {
        val lu = left.unit
        val ru = right.unit
        if (lu == null && ru == null) {
            return CalcMeasure(if (op == "+") left.value + right.value else left.value - right.value, null)
        }
        if (lu == null || ru == null) {
            throw CalcException(
                "不能把${describe(lu)}和${describe(ru)}用「$op」相加减：一边没有单位，另一边有；不猜换算。",
            )
        }
        if (lu.dimension != ru.dimension) {
            throw CalcException(
                "不能把「${lu.symbol}」（${lu.dimension.label}）和「${ru.symbol}」（${ru.dimension.label}）" +
                    "用「$op」相加减：量纲不同，不猜换算。",
            )
        }
        // 右值先归一到基准，再与左值相加；结果保留左值单位作回显。
        val rightInBase = right.value
        val result = if (op == "+") left.value + rightInBase else left.value - rightInBase
        return CalcMeasure(result, lu)
    }

    /** 乘除：只允许**一边带单位**（量纲不变）；两边都带单位就明确拒绝，不造新量纲。 */
    fun multiply(left: CalcMeasure, right: CalcMeasure, op: String): CalcMeasure {
        if (left.unit != null && right.unit != null) {
            throw CalcException(
                "不能把「${left.unit.symbol}」和「${right.unit.symbol}」直接相乘除：" +
                    "本工具不推导复合量纲，不猜换算。",
            )
        }
        val value = if (op == "*") left.value * right.value else left.value / right.value
        return CalcMeasure(value, left.unit ?: right.unit)
    }

    private fun describe(unit: CalcUnit?): String =
        if (unit == null) "无单位的值" else "「${unit.symbol}」（${unit.dimension.label}）"
}
