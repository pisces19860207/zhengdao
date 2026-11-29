// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百八十八批 · 精确数层：有理数（BigInteger 分子/分母）＋ 二次根式 a + b√d。
// 全程无 double / float；输出分 exact（精确式）与 approx（十进制近似）两栏。
package com.example.zhengdao.baopu.calc

import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.math.RoundingMode

internal class CalcException(message: String) : IllegalArgumentException(message)

/** 精确有理数：分子/分母均为 BigInteger，恒约分、分母恒正。 */
internal data class Rat private constructor(val num: BigInteger, val den: BigInteger) {

    val isZero: Boolean get() = num.signum() == 0

    operator fun plus(other: Rat): Rat = of(num * other.den + other.num * den, den * other.den)

    operator fun minus(other: Rat): Rat = of(num * other.den - other.num * den, den * other.den)

    operator fun times(other: Rat): Rat = of(num * other.num, den * other.den)

    operator fun div(other: Rat): Rat {
        if (other.isZero) throw CalcException("除数不能为 0")
        return of(num * other.den, den * other.num)
    }

    fun negate(): Rat = of(num.negate(), den)

    fun compare(other: Rat): Int = (num * other.den).compareTo(other.num * den)

    /** 整数幂；指数为负取倒数。指数上限由 [Exact.pow] 统一闸住。 */
    fun pow(exp: Int): Rat {
        if (exp == 0) return ONE
        val n = if (exp < 0) -exp else exp
        var base = this
        var result = ONE
        var e = n
        while (e > 0) {
            if (e and 1 == 1) result = result * base
            base = base * base
            e = e shr 1
        }
        return if (exp < 0) ONE / result else result
    }

    fun exactText(): String = if (den == BIG_ONE) num.toString() else "$num/$den"

    /** 有限小数给全值；除不尽给 12 位四舍五入（循环小数由 exact 栏承载精确值）。 */
    fun decimalText(scale: Int = DECIMAL_SCALE): String {
        val value = BigDecimal(num).divide(BigDecimal(den), scale, RoundingMode.HALF_UP)
        return plain(value)
    }

    companion object {
        const val DECIMAL_SCALE = 12
        val BIG_ONE: BigInteger = BigInteger.ONE
        val ZERO: Rat = Rat(BigInteger.ZERO, BIG_ONE)
        val ONE: Rat = Rat(BIG_ONE, BIG_ONE)

        fun of(n: BigInteger, d: BigInteger): Rat {
            if (d.signum() == 0) throw CalcException("分母不能为 0")
            var nn = n
            var dd = d
            if (dd.signum() < 0) {
                nn = nn.negate()
                dd = dd.negate()
            }
            val g = nn.abs().gcd(dd)
            return if (g == BIG_ONE) Rat(nn, dd) else Rat(nn / g, dd / g)
        }

        fun of(value: Long): Rat = of(BigInteger.valueOf(value), BIG_ONE)

        /** 小整数分数（单位换算因子表用；先转 Long 再转 BigInteger，全程无浮点）。 */
        fun of(n: Int, d: Int): Rat =
            of(BigInteger.valueOf(n.toLong()), BigInteger.valueOf(d.toLong()))

        /** 十进制字面量转分数："3.5" → 7/2；不经过浮点。 */
        fun parse(text: String): Rat {
            if (text.isEmpty()) throw CalcException("不是合法的数字：$text")
            val negative = text.startsWith("-")
            val body = if (negative || text.startsWith("+")) text.drop(1) else text
            val parts = body.split('.')
            if (parts.size > 2 || body.isEmpty() || parts[0].isEmpty() && parts.size == 2 && parts[1].isEmpty()) {
                throw CalcException("不是合法的数字：$text")
            }
            if (parts.any { it.isNotEmpty() && !it.all(Char::isDigit) }) {
                throw CalcException("不是合法的数字：$text")
            }
            val frac = if (parts.size == 2) parts[1] else ""
            val digits = (parts[0] + frac).trimStart('0').ifEmpty { "0" }
            val n = BigInteger(digits)
            val result = of(n, BigInteger.TEN.pow(frac.length))
            return if (negative) result.negate() else result
        }

        fun sqrtOf(value: Rat): Exact {
            if (value.num.signum() < 0) throw CalcException("负数不能开平方：${value.exactText()}")
            if (value.isZero) return Exact(ZERO, ZERO, ONE)
            val nRoot = squareRoot(value.num)
            val dRoot = squareRoot(value.den)
            if (nRoot * nRoot == value.num && dRoot * dRoot == value.den) {
                return Exact(of(nRoot, dRoot), ZERO, ONE)
            }
            // 把根号里的完全平方因子提到系数：√8 → 2√2
            var coeff = ONE
            var n = value.num
            var d = value.den
            var p = BigInteger.valueOf(2)
            while (p * p <= n || p * p <= d) {
                val p2 = p * p
                while (n % p2 == BigInteger.ZERO) {
                    n /= p2
                    coeff = coeff * of(p, BIG_ONE)
                }
                while (d % p2 == BigInteger.ZERO) {
                    d /= p2
                    coeff = coeff / of(p, BIG_ONE)
                }
                p = p + BIG_ONE
            }
            return Exact(ZERO, coeff, of(n, d))
        }

        private fun squareRoot(value: BigInteger): BigInteger {
            if (value.signum() == 0) return BigInteger.ZERO
            var x = BigInteger.ONE shl ((value.bitLength() + 1) / 2)
            while (true) {
                val next = (x + value / x) shr 1
                if (next >= x) return x
                x = next
            }
        }
    }
}

/** 精确值 = a + b√d（b=0 即纯有理数；d 已尽量提尽完全平方因子）。 */
internal data class Exact(val a: Rat, val b: Rat = Rat.ZERO, val d: Rat = Rat.ONE) {

    val isPure: Boolean get() = b.isZero

    val isZero: Boolean get() = a.isZero && b.isZero

    operator fun plus(other: Exact): Exact {
        if (b.isZero && other.b.isZero) return Exact(a + other.a)
        if (d == other.d) return Exact(a + other.a, b + other.b, d)
        if (b.isZero) return Exact(a + other.a, other.b, other.d)
        if (other.b.isZero) return Exact(a + other.a, b, d)
        throw CalcException("两个不同的根式无法合成精确值：${exactText()} 与 ${other.exactText()}；请先用 round")
    }

    operator fun minus(other: Exact): Exact = plus(other.negate())

    operator fun times(other: Exact): Exact {
        if (b.isZero && other.b.isZero) return Exact(a * other.a)
        val same = d == other.d
        if (b.isZero) return Exact(a * other.a, a * other.b, other.d)
        if (other.b.isZero) return Exact(a * other.a, b * other.a, d)
        if (!same) throw CalcException("两个不同的根式无法相乘得精确值：${exactText()} 与 ${other.exactText()}")
        // (a + b√d)(c + e√d) = (ac + be·d) + (ae + bc)√d
        return Exact(
            a * other.a + b * other.b * d,
            a * other.b + b * other.a,
            d,
        )
    }

    operator fun div(other: Exact): Exact {
        if (other.isZero) throw CalcException("除数不能为 0")
        if (other.b.isZero) return Exact(a / other.a, b / other.a, d)
        if (d != other.d && !b.isZero) {
            throw CalcException("两个不同的根式无法相除得精确值：${exactText()} 与 ${other.exactText()}")
        }
        // 分母有理化：(a+b√d)(c-e√d) / (c²-e²d)
        val den = other.a * other.a - other.b * other.b * other.d
        if (den.isZero) throw CalcException("除数不能为 0")
        val numerator = this * Exact(other.a, other.b.negate(), other.d)
        return Exact(numerator.a / den, numerator.b / den, numerator.d)
    }

    fun negate(): Exact = Exact(a.negate(), b.negate(), d)

    fun pow(exp: Int): Exact {
        if (exp > MAX_POWER || exp < -MAX_POWER) {
            throw CalcException("指数绝对值不能超过 $MAX_POWER；开方请用 sqrt")
        }
        if (exp == 0) return Exact(Rat.ONE)
        val n = kotlin.math.abs(exp)
        var base = this
        var result = Exact(Rat.ONE)
        var e = n
        while (e > 0) {
            if (e and 1 == 1) result = result * base
            base = base * base
            e = e shr 1
        }
        return if (exp < 0) Exact(Rat.ONE) / result else result
    }

    fun sqrt(): Exact {
        if (!b.isZero) throw CalcException("嵌套根号不做：请先用 round 取近似再开方")
        return Rat.sqrtOf(a)
    }

    fun round(places: Int): Exact {
        if (places < 0 || places > ROUND_LIMIT) {
            throw CalcException("round 的小数位须在 0..$ROUND_LIMIT 之间")
        }
        return Exact(Rat.parse(decimalText(places)), Rat.ZERO, Rat.ONE)
    }

    fun exactText(): String {
        if (b.isZero) return a.exactText()
        val sign = if (b.num.signum() < 0) "-" else ""
        val magnitude = if (b == Rat.ONE || b == Rat.ONE.negate()) {
            ""
        } else {
            Rat.of(b.num.abs(), b.den).exactText() + "×"
        }
        return sign + magnitude + "√" + d.exactText()
    }

    /** 十进制近似：有理数用 BigDecimal 除法；根式用 BigDecimal.sqrt，均无 double。 */
    fun decimalText(scale: Int = Rat.DECIMAL_SCALE): String {
        val value = if (b.isZero) {
            BigDecimal(a.num).divide(BigDecimal(a.den), scale, RoundingMode.HALF_UP)
        } else {
            val root = BigDecimal(d.num).divide(BigDecimal(d.den), MathContext.DECIMAL128).sqrt(MathContext.DECIMAL128)
            val coefficient = BigDecimal(b.num).divide(BigDecimal(b.den), MathContext.DECIMAL128)
            (BigDecimal(a.num).divide(BigDecimal(a.den), MathContext.DECIMAL128) + coefficient * root)
                .setScale(scale, RoundingMode.HALF_UP)
        }
        return plain(value)
    }

    companion object {
        const val MAX_POWER = 64
        const val ROUND_LIMIT = 12
        fun of(value: Long): Exact = Exact(Rat.of(value))
    }
}

private fun plain(value: BigDecimal): String {
    val stripped = value.stripTrailingZeros().toPlainString()
    return if (stripped == "-0" || stripped == "-0.0") "0" else stripped
}
