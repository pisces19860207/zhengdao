// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百八十八批 · 求值 + 输出：把语法树算成精确值，输出必带 exact | approx 两栏。
// 除不尽（1/3）时 exact 给精确分数、approx 给十进制近似，两栏同时出现。
package com.example.zhengdao.baopu.calc

import org.json.JSONObject

/** 计算成功：两栏缺一不可。 */
internal data class CalcAnswer(
    val expression: String,
    val exact: String,
    val approx: String,
)

internal object CalcEngine {

    const val MAX_EXPRESSION_LENGTH = 512

    /** 完整入口：输入原话 → 两栏答案；任何失败都以人话报错，不返回半截结果。 */
    fun evaluate(expression: String): CalcAnswer {
        if (expression.isEmpty()) throw CalcException("表达式是空的")
        if (expression.length > MAX_EXPRESSION_LENGTH) {
            throw CalcException("表达式太长（上限 $MAX_EXPRESSION_LENGTH 字），请拆开算")
        }
        val tree = CalcParser(CalcLexer.lex(expression)).parse()
        val measure = eval(tree)
        // value 恒为基准单位（kg/m/s/L），回显前必须换回用户的单位，否则 1km+250m
        // 会被写成 1250km。scaledIn 是唯一出口。
        val shown = measure.scaledIn(measure.unit)
        val suffix = measure.unit?.symbol.orEmpty()
        return CalcAnswer(
            expression = expression,
            exact = shown.exactText() + suffix,
            approx = shown.decimalText() + suffix,
        )
    }

    /** 工具回灌形状：两栏键名固定，缺一键即视为工具坏（由门禁钉住）。 */
    fun toJson(answer: CalcAnswer): JSONObject = JSONObject()
        .put("ok", true)
        .put("expression", answer.expression)
        .put("exact", answer.exact)
        .put("approx", answer.approx)

    fun toText(answer: CalcAnswer): String = "exact: ${answer.exact} | approx: ${answer.approx}"

    private fun eval(node: CalcExpr): CalcMeasure = when (node) {
        is CalcExpr.Number -> CalcMeasure.scalar(node.value)
        is CalcExpr.Unary -> {
            val inner = eval(node.operand)
            CalcMeasure(inner.value.negate(), inner.unit)
        }
        is CalcExpr.Binary -> evalBinary(node)
        is CalcExpr.Percent -> {
            val inner = eval(node.operand)
            if (inner.unit != null) {
                throw CalcException("带单位的值不能取百分数（「${inner.unit.symbol}」）；请先算成无量纲比值")
            }
            CalcMeasure.scalar(inner.value / Exact(Rat.of(100, 1)))
        }
        is CalcExpr.UnitSuffix -> {
            val inner = eval(node.operand)
            if (inner.unit != null) {
                throw CalcException("重复的单位后缀：「${inner.unit.symbol}」后面又写了「${node.raw}」")
            }
            CalcUnits.normalize(inner.value, node.raw)
        }
        is CalcExpr.Call -> evalCall(node)
    }

    private fun evalBinary(node: CalcExpr.Binary): CalcMeasure = when (node.op) {
        "+", "-" -> {
            val left = eval(node.left)
            val right = eval(node.right)
            CalcUnits.add(left, right, node.op)
        }
        "*", "/" -> {
            val left = eval(node.left)
            val right = eval(node.right)
            CalcUnits.multiply(left, right, node.op)
        }
        "^" -> evalPower(node)
        else -> throw CalcException("不认识的运算符「${node.op}」")
    }

    private fun evalPower(node: CalcExpr.Binary): CalcMeasure {
        val base = eval(node.left)
        val exponent = eval(node.right)
        if (exponent.unit != null) throw CalcException("指数不能带单位（「${exponent.unit.symbol}」）")
        if (!exponent.value.isPure) throw CalcException("指数必须是整数；根号请用 sqrt")
        val rat = exponent.value.a
        if (rat.den != Rat.BIG_ONE) throw CalcException("指数必须是整数；小数次幂本工具不做估算")
        val exp = rat.num.intValueExact()
        if (base.unit != null && exp != 1) {
            throw CalcException("带单位的值不能做幂运算（「${base.unit.symbol}」）；本工具不推导复合量纲")
        }
        return CalcMeasure.scalar(base.value.pow(exp))
    }

    private fun evalCall(node: CalcExpr.Call): CalcMeasure = when (node.name) {
        "sqrt" -> {
            requireArity(node, 1)
            val inner = eval(node.args[0])
            if (inner.unit != null) throw CalcException("带单位的值不能开平方（「${inner.unit.symbol}」）")
            CalcMeasure.scalar(inner.value.sqrt())
        }
        "round" -> {
            requireArity(node, 2)
            val inner = eval(node.args[0])
            val placesNode = eval(node.args[1])
            if (placesNode.unit != null || !placesNode.value.isPure ||
                placesNode.value.a.den != Rat.BIG_ONE
            ) {
                throw CalcException("round 的第二参数必须是整数（小数位数 0..${Exact.ROUND_LIMIT}）")
            }
            CalcMeasure(inner.value.round(placesNode.value.a.num.intValueExact()), inner.unit)
        }
        else -> throw CalcException("不认识的函数「${node.name}」；只支持 sqrt 与 round")
    }

    private fun requireArity(node: CalcExpr.Call, expected: Int) {
        if (node.args.size != expected) throw CalcException("${node.name} 需要 $expected 个参数，收到 ${node.args.size} 个")
    }
}
