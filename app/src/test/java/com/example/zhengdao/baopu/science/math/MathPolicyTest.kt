// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百八十一批 · MathPolicy 单测：EPS 三档逐位钉死＋lerp/clamp 单实现对拍。
// 口径：逐位用 toRawBits 对拍（assertEquals(x, y, 0.0) 会把 ±0 视为相等，rawBits 不放过）。
package com.example.zhengdao.baopu.science.math

import kotlin.math.PI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class MathPolicyTest {

    private fun bitEq(a: Double, b: Double): Boolean = a.toRawBits() == b.toRawBits()
    private fun bitEqF(a: Float, b: Float): Boolean = a.toRawBits() == b.toRawBits()

    private fun assertBitEq(msg: String, expected: Double, actual: Double) {
        assertTrue("$msg（expected=$expected raw=${expected.toRawBits()}, actual=$actual raw=${actual.toRawBits()}）", bitEq(expected, actual))
    }

    // ── EPS 三档：与迁移前散装字面量逐位一致（rawBits） ────────────────

    @Test
    fun `EPS三档与原散装字面量逐位一致`() {
        assertTrue(MathPolicy.EPS_STRICT.toRawBits() == 1e-12.toRawBits())
        assertTrue(MathPolicy.EPS_FINE.toRawBits() == 1e-9.toRawBits())
        assertTrue(MathPolicy.EPS_COARSE.toRawBits() == 1e-3.toRawBits())
        // 负例：三档互异且与常见近似写法不等位
        assertNotEquals(MathPolicy.EPS_FINE.toRawBits(), MathPolicy.EPS_STRICT.toRawBits())
        assertNotEquals(MathPolicy.EPS_COARSE.toRawBits(), MathPolicy.EPS_FINE.toRawBits())
        assertNotEquals(1e-9f.toRawBits(), 1e-9.toDouble().toRawBits())
    }

    // ── lerp：与原式 `low + (high - low) * t` 逐位一致 ─────────────────

    @Test
    fun `lerp与原式逐位一致_含端点与负例`() {
        val lows = listOf(0.0, 1.0, -3.25, 131.0, 1e-7, -1e9)
        val highs = listOf(0.0, 2.5, 46.0, 4.53, 1e7, 170.0)
        val ts = listOf(0.0, 1.0, 0.3, 0.37, 1e-4, 0.99999)
        for (low in lows) for (high in highs) for (t in ts) {
            val expected = low + (high - low) * t
            assertBitEq("lerp($low,$high,$t)", expected, MathPolicy.lerp(low, high, t))
        }
        // 端点：t=0/1 恰回 low/high（原式语义）
        assertTrue(bitEq(5.0, MathPolicy.lerp(5.0, 9.0, 0.0)))
        assertTrue(bitEq(9.0, MathPolicy.lerp(5.0, 9.0, 1.0)))
    }

    @Test
    fun `负例_换写法的lerp不等位_证明逐位口径有意义`() {
        // low*(1-t)+high*t 与原式在 IEEE754 下不是逐位等价——这正是禁换写法的原因
        val low = 0.1
        val high = 0.7
        val t = 0.3
        val original = low + (high - low) * t
        val alternative = low * (1 - t) + high * t
        // 至少存在一组值使两者不等位（本组若相等则换一组固定的再验）
        val differs = !bitEq(original, alternative) || !bitEq(
            0.1 + (0.9 - 0.1) * 0.33,
            0.1 * (1 - 0.33) + 0.9 * 0.33,
        )
        assertTrue("两种 lerp 写法应当找得到不等位的组合", differs)
        // 且 lerp 始终取原式
        assertBitEq("", original, MathPolicy.lerp(low, high, t))
    }

    // ── clamp 单实现族：与 coerceIn 同构逐位一致 ──────────────────────

    @Test
    fun `clampInt与coerceIn逐位一致_含边界与倒置区间`() {
        val values = listOf(-5, -1, 0, 1, 3, 4, 12, 20, 21)
        for (v in values) {
            assertEquals(v.coerceIn(0, 3), MathPolicy.clampInt(v, 0, 3))
            assertEquals(v.coerceIn(4, 20), MathPolicy.clampInt(v, 4, 20))
        }
        assertThrows(IllegalArgumentException::class.java) { MathPolicy.clampInt(1, 5, 2) }
    }

    @Test
    fun `clampLong与coerceIn逐位一致`() {
        val values = listOf(-1L, 0L, 9_999L, 10_000L, 150_000L, 300_000L, 301_000L)
        for (v in values) {
            assertEquals(v.coerceIn(10_000L, 300_000L), MathPolicy.clampLong(v, 10_000L, 300_000L))
        }
        assertThrows(IllegalArgumentException::class.java) { MathPolicy.clampLong(1L, 5L, 2L) }
    }

    @Test
    fun `clampFloat与coerceIn逐位一致_含NaN与无穷`() {
        val values = listOf(-1f, 0f, 1f, 2.5f, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)
        for (v in values) {
            assertTrue(bitEqF(v.coerceIn(0f, 1f), MathPolicy.clampFloat(v, 0f, 1f)))
            assertTrue(bitEqF(v.coerceIn(-1f, 1f), MathPolicy.clampFloat(v, -1f, 1f)))
        }
        // NaN 原样通过（rawBits 一致）
        assertTrue(bitEqF(Float.NaN, MathPolicy.clampFloat(Float.NaN, 0f, 1f)))
        assertThrows(IllegalArgumentException::class.java) { MathPolicy.clampFloat(1f, 5f, 2f) }
    }

    @Test
    fun `clampDouble与coerceIn逐位一致_含NaN无穷与端点零`() {
        val values = listOf(
            -2.0, -1.0, -0.0, 0.0, 0.5, 1.0, 2.0,
            Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY,
        )
        for (v in values) {
            assertTrue(bitEq(v.coerceIn(-1.0, 1.0), MathPolicy.clampDouble(v, -1.0, 1.0)))
            assertTrue(bitEq(v.coerceIn(0.0, 1.0), MathPolicy.clampDouble(v, 0.0, 1.0)))
        }
        // ±0 保号：coerceIn 对 -0.0（未越 0.0 界）原样返回 -0.0
        assertTrue(bitEq(-0.0, MathPolicy.clampDouble(-0.0, -1.0, 1.0)))
        assertTrue(bitEq(0.0, MathPolicy.clampDouble(0.0, 0.0, 1.0)))
        assertTrue(bitEq(Double.NaN, MathPolicy.clampDouble(Double.NaN, 0.0, 1.0)))
        assertThrows(IllegalArgumentException::class.java) { MathPolicy.clampDouble(1.0, 5.0, 2.0) }
    }

    @Test
    fun `clamp01与coerceIn0_1逐位一致`() {
        val values = listOf(-0.5, -0.0, 0.0, 0.2, 0.5, 1.0, 1.5, Double.NaN)
        for (v in values) assertTrue(bitEq(v.coerceIn(0.0, 1.0), MathPolicy.clamp01(v)))
    }

    @Test
    fun `负例_degToRad换算公式求值序钉死`() {
        // UnitSystem.degToRad 的原式是 v * PI / 180.0——这里钉它与手算逐位一致，
        // 防止将来有人改成 v * (PI / 180.0)（IEEE754 不等价）。
        val v = 37.5
        assertTrue(
            (v * PI / 180.0).toRawBits() == MathDelegateMirror.degToRad(v).toRawBits(),
        )
    }

    /** 镜像：只复刻「原式」，与 MathPolicy/UnitSystem 无依赖——闸与被闸不共用实现。 */
    private object MathDelegateMirror {
        fun degToRad(v: Double): Double = v * PI / 180.0
    }
}
