// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百八十八批 · 词法层：逐字符扫描成 token；不做正则替换、不做 eval。
package com.example.zhengdao.baopu.calc

/** 词法记号。NUMBER 的 text 是十进制字面量；IDENT 是函数名或单位后缀。 */
internal enum class CalcTokenKind { NUMBER, IDENT, OP, LPAREN, RPAREN, COMMA, EOF }

internal data class CalcToken(val kind: CalcTokenKind, val text: String, val pos: Int)

internal object CalcLexer {

    private val OPERATORS = setOf('+', '-', '*', '/', '^')

    /** 一次扫描成 token 列表；非法字符当场报错并点名位置。 */
    fun lex(input: String): List<CalcToken> {
        val out = mutableListOf<CalcToken>()
        var i = 0
        while (i < input.length) {
            val c = input[i]
            when {
                c.isWhitespace() -> i++
                c in OPERATORS -> {
                    out += CalcToken(CalcTokenKind.OP, c.toString(), i)
                    i++
                }
                c == '(' -> {
                    out += CalcToken(CalcTokenKind.LPAREN, "(", i)
                    i++
                }
                c == ')' -> {
                    out += CalcToken(CalcTokenKind.RPAREN, ")", i)
                    i++
                }
                c == ',' -> {
                    out += CalcToken(CalcTokenKind.COMMA, ",", i)
                    i++
                }
                c == '%' -> {
                    out += CalcToken(CalcTokenKind.OP, "%", i)
                    i++
                }
                c.isDigit() || c == '.' -> {
                    val start = i
                    while (i < input.length && (input[i].isDigit() || input[i] == '.')) i++
                    out += CalcToken(CalcTokenKind.NUMBER, input.substring(start, i), start)
                }
                isIdentStart(c) -> {
                    val start = i
                    while (i < input.length && isIdentPart(input[i])) i++
                    out += CalcToken(CalcTokenKind.IDENT, input.substring(start, i), start)
                }
                else -> throw CalcException("不认识的字符「$c」（位置 $i）")
            }
        }
        out += CalcToken(CalcTokenKind.EOF, "", input.length)
        return out
    }

    private fun isIdentStart(c: Char): Boolean = c.isLetter() || c == '_'

    private fun isIdentPart(c: Char): Boolean = c.isLetterOrDigit() || c == '_'
}
