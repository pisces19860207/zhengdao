// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百八十八批 · 真解析层：手写词法 + 递归下降语法树。
// 不做任何「正则替换成 Kotlin 表达式再 eval」——那是把用户输入当代码执行。
package com.example.zhengdao.baopu.calc

/** 语法树节点。求值在 [CalcEngine] 里，本层只管结构与优先级。 */
internal sealed interface CalcExpr {
    data class Number(val value: Exact) : CalcExpr
    data class Unary(val op: String, val operand: CalcExpr) : CalcExpr
    data class Binary(val op: String, val left: CalcExpr, val right: CalcExpr) : CalcExpr
    data class Percent(val operand: CalcExpr) : CalcExpr
    data class UnitSuffix(val operand: CalcExpr, val raw: String) : CalcExpr
    data class Call(val name: String, val args: List<CalcExpr>) : CalcExpr
}

/**
 * 递归下降解析器。优先级（高 → 低）：
 * 后缀（单位/百分号）→ 一元正负 → 幂（右结合）→ 乘除 → 加减。
 */
internal class CalcParser(private val tokens: List<CalcToken>) {

    private var at = 0

    fun parse(): CalcExpr {
        if (peek().kind == CalcTokenKind.EOF) throw CalcException("表达式是空的")
        val tree = parseAdditive()
        if (peek().kind != CalcTokenKind.EOF) {
            throw CalcException("多余的内容「${peek().text}」（位置 ${peek().pos}）")
        }
        return tree
    }

    private fun parseAdditive(): CalcExpr {
        var left = parseMultiplicative()
        while (peek().text == "+" || peek().text == "-") {
            val op = take().text
            left = CalcExpr.Binary(op, left, parseMultiplicative())
        }
        return left
    }

    private fun parseMultiplicative(): CalcExpr {
        var left = parsePower()
        while (peek().text == "*" || peek().text == "/") {
            val op = take().text
            left = CalcExpr.Binary(op, left, parsePower())
        }
        return left
    }

    private fun parsePower(): CalcExpr {
        val base = parseUnary()
        return if (peek().text == "^") {
            take()
            CalcExpr.Binary("^", base, parsePower())
        } else {
            base
        }
    }

    private fun parseUnary(): CalcExpr = when (peek().text) {
        "+" -> {
            take()
            parseUnary()
        }
        "-" -> {
            take()
            CalcExpr.Unary("-", parseUnary())
        }
        else -> parsePostfix()
    }

    private fun parsePostfix(): CalcExpr {
        var node = parsePrimary()
        while (true) {
            val token = peek()
            when {
                token.text == "%" -> {
                    take()
                    node = CalcExpr.Percent(node)
                }
                token.kind == CalcTokenKind.IDENT && CalcUnits.find(token.text) != null -> {
                    take()
                    node = CalcExpr.UnitSuffix(node, token.text)
                }
                else -> return node
            }
        }
    }

    private fun parsePrimary(): CalcExpr {
        val token = take()
        return when (token.kind) {
            CalcTokenKind.NUMBER -> CalcExpr.Number(Exact(Rat.parse(token.text)))
            CalcTokenKind.LPAREN -> {
                val inner = parseAdditive()
                if (peek().kind != CalcTokenKind.RPAREN) {
                    throw CalcException("括号没闭合（位置 ${token.pos} 开始）")
                }
                take()
                inner
            }
            CalcTokenKind.IDENT -> parseCall(token)
            else -> throw CalcException("这里需要一个数字或左括号，却见到「${token.text}」（位置 ${token.pos}）")
        }
    }

    private fun parseCall(nameToken: CalcToken): CalcExpr {
        if (peek().kind != CalcTokenKind.LPAREN) {
            throw CalcException("不认识的名字「${nameToken.text}」（位置 ${nameToken.pos}）")
        }
        take()
        val args = mutableListOf<CalcExpr>()
        if (peek().kind != CalcTokenKind.RPAREN) {
            args += parseAdditive()
            while (peek().kind == CalcTokenKind.COMMA) {
                take()
                args += parseAdditive()
            }
        }
        if (peek().kind != CalcTokenKind.RPAREN) throw CalcException("函数调用「${nameToken.text}」缺右括号")
        take()
        return CalcExpr.Call(nameToken.text, args)
    }

    private fun peek(): CalcToken = tokens.getOrNull(at) ?: tokens.last()

    private fun take(): CalcToken = tokens.getOrNull(at++) ?: tokens.last()
}
