// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百七十批 · SNN 跨进程状态（脑影状态.json）的极简 JSON 读器。
// brain 包禁第三方/Android 库（org.json 也不可用），这里只实现状态文件用到的 JSON 子集：
// 对象/数组/字符串/整数/小数/布尔/null；重复键、尾部垃圾、非有限数字一律拒绝（抛 IllegalArgumentException）。
package com.example.zhengdao.baopu.brain

/** 只供 [ShadowCarryFormat] 用的严格小读器（无第三方依赖、无 IO）。 */
internal object ShadowCarryJson {

    /** 顶层必须是对象；任何不符合本子集的输入都抛 IllegalArgumentException。 */
    fun parseObject(text: String): Map<String, Any?> {
        val parser = Parser(text)
        val map = parser.objectValue()
        parser.skipWhitespace()
        require(parser.eof()) { "JSON 尾部有多余字符" }
        return map
    }

    private class Parser(private val src: String) {
        private var pos = 0

        fun eof(): Boolean = pos >= src.length

        fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        fun objectValue(): Map<String, Any?> {
            skipWhitespace()
            expect('{')
            val out = LinkedHashMap<String, Any?>()
            if (peek('}')) {
                pos++
                return out
            }
            while (true) {
                skipWhitespace()
                val key = stringValue()
                require(!out.containsKey(key)) { "重复键 $key" }
                skipWhitespace()
                expect(':')
                skipWhitespace()
                out[key] = value()
                skipWhitespace()
                if (peek('}')) {
                    pos++
                    return out
                }
                expect(',')
            }
        }

        private fun arrayValue(): List<Any?> {
            skipWhitespace()
            expect('[')
            val out = ArrayList<Any?>()
            if (peek(']')) {
                pos++
                return out
            }
            while (true) {
                skipWhitespace()
                out += value()
                skipWhitespace()
                if (peek(']')) {
                    pos++
                    return out
                }
                expect(',')
            }
        }

        private fun value(): Any? {
            skipWhitespace()
            require(pos < src.length) { "JSON 提前结束" }
            return when (val c = src[pos]) {
                '{' -> objectValue()
                '[' -> arrayValue()
                '"' -> stringValue()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> if (c == '-' || c in '0'..'9') {
                    numberValue()
                } else {
                    throw IllegalArgumentException("非法字符 '$c' @$pos")
                }
            }
        }

        private fun numberValue(): Any {
            val start = pos
            if (src[pos] == '-') pos++
            val intStart = pos
            skipDigits()
            require(pos > intStart) { "数字缺整数部分 @$start" }
            var isFloat = false
            if (pos < src.length && src[pos] == '.') {
                isFloat = true
                pos++
                val fracStart = pos
                skipDigits()
                require(pos > fracStart) { "小数点后缺数字 @$start" }
            }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                isFloat = true
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                val expStart = pos
                skipDigits()
                require(pos > expStart) { "指数缺数字 @$start" }
            }
            return numberToken(start, isFloat)
        }

        private fun skipDigits() {
            while (pos < src.length && src[pos].isDigit()) pos++
        }

        private fun numberToken(start: Int, isFloat: Boolean): Any {
            val token = src.substring(start, pos)
            val longValue = if (isFloat) null else token.toLongOrNull()
            if (longValue != null) return longValue
            val d = token.toDoubleOrNull() ?: throw IllegalArgumentException("坏数字 $token")
            require(d.isFinite()) { "非有限数字 $token" }
            return d
        }

        private fun stringValue(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < src.length) {
                val c = src[pos++]
                when {
                    c == '"' -> return sb.toString()
                    c == '\\' -> appendEscape(sb)
                    c.code < 0x20 -> throw IllegalArgumentException("字符串含控制字符 @${pos - 1}")
                    else -> sb.append(c)
                }
            }
            throw IllegalArgumentException("字符串未闭合")
        }

        private fun appendEscape(sb: StringBuilder) {
            require(pos < src.length) { "转义不完整" }
            val e = src[pos++]
            when (e) {
                '"' -> sb.append('"')
                '\\' -> sb.append('\\')
                '/' -> sb.append('/')
                'b' -> sb.append('\b')
                'f' -> sb.append('\u000C')
                'n' -> sb.append('\n')
                'r' -> sb.append('\r')
                't' -> sb.append('\t')
                'u' -> sb.append(unicodeEscape())
                else -> throw IllegalArgumentException("非法转义 \\$e")
            }
        }

        private fun unicodeEscape(): Char {
            require(pos + 4 <= src.length) { "\\u 转义不完整" }
            val hex = src.substring(pos, pos + 4)
            pos += 4
            val code = hex.toIntOrNull(16) ?: throw IllegalArgumentException("坏 \\u 转义 $hex")
            return code.toChar()
        }

        private fun literal(word: String, value: Any?): Any? {
            require(src.startsWith(word, pos)) { "非法字面量 @$pos" }
            pos += word.length
            return value
        }

        private fun expect(ch: Char) {
            skipWhitespace()
            require(pos < src.length && src[pos] == ch) { "期望 '$ch' @$pos" }
            pos++
        }

        private fun peek(ch: Char): Boolean {
            skipWhitespace()
            return pos < src.length && src[pos] == ch
        }
    }
}