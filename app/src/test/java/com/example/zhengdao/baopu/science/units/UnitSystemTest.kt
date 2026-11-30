// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百八十一批 · UnitSystem 单测：直连换算逐位对拍＋表完整性＋值类型。
// 口径：每条直连公式与迁移前生产散装式逐位一致（rawBits）；
// 负例证明「因子链」路线（×0.1 / ×0.01）与直连（÷10.0 / ÷100.0）不等位。
package com.example.zhengdao.baopu.science.units

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UnitSystemTest {

    private fun bitEq(a: Double, b: Double): Boolean = a.toRawBits() == b.toRawBits()

    private fun assertBitEq(msg: String, expected: Double, actual: Double) {
        assertTrue("$msg（expected=$expected raw=${expected.toRawBits()}, actual=$actual raw=${actual.toRawBits()}）", bitEq(expected, actual))
    }

    // ── 直连公式：与原散装式逐位一致 ────────────────────────────────

    @Test
    fun `mmCm直连与原MM_PER_CM乘除向逐位一致`() {
        val vs = listOf(0.0, 1.0, 2.5, 13.12, 25.4, 170.0, -7.25, 1e-7, 1e9)
        for (v in vs) {
            assertBitEq("mmToCm($v)", v / 10.0, UnitSystem.mmToCm(v))
            assertBitEq("cmToMm($v)", v * 10.0, UnitSystem.cmToMm(v))
        }
    }

    @Test
    fun `cmM直连与原CM_PER_M除向逐位一致`() {
        val vs = listOf(0.0, 1.0, 100.0, 170.0, 175.5, -3.0, 1e-9, 1e8)
        for (v in vs) {
            assertBitEq("cmToM($v)", v / 100.0, UnitSystem.cmToM(v))
            assertBitEq("mToCm($v)", v * 100.0, UnitSystem.mToCm(v))
        }
    }

    @Test
    fun `degRad直连与原PI180乘除式逐位一致`() {
        val vs = listOf(0.0, 1.0, 23.45, 45.0, 90.0, 180.0, 359.999, -27.5)
        for (v in vs) {
            assertBitEq("degToRad($v)", v * kotlin.math.PI / 180.0, UnitSystem.degToRad(v))
            assertBitEq("radToDeg($v)", v * 180.0 / kotlin.math.PI, UnitSystem.radToDeg(v))
        }
    }

    @Test
    fun `kgG直连逐位一致`() {
        val vs = listOf(0.0, 1.0, 65.0, 0.005, 120.5)
        for (v in vs) {
            assertBitEq("kgToG($v)", v * 1000.0, UnitSystem.kgToG(v))
            assertBitEq("gToKg($v)", v / 1000.0, UnitSystem.gToKg(v))
        }
    }

    @Test
    fun `负例_因子链路线与直连路线不等位_直连是唯一逐位路线`() {
        // ÷10.0 与 ×0.1 在 IEEE754 下对部分值不等位；换算表必须直连，不许走因子链
        val vs = listOf(13.12, 2.5e-7, 46.0, 159.0)
        val someDiffer = vs.any { !bitEq(it / 10.0, it * 0.1) } || vs.any { !bitEq(it / 100.0, it * 0.01) }
        assertTrue("至少应找到一组除乘不等位的值（否则本负例选值失败）", someDiffer)
    }

    // ── convert 通用口：表完整性＋跨维拒答 ─────────────────────────

    /** 镜像：只复刻「原式」，与 UnitSystem 无依赖——闸与被闸不共用实现。 */
    private object Mirror {
        fun mmToCm(v: Double) = v / 10.0
        fun cmToMm(v: Double) = v * 10.0
        fun cmToM(v: Double) = v / 100.0
        fun mToCm(v: Double) = v * 100.0
        fun mmToM(v: Double) = v / 1000.0
        fun mToMm(v: Double) = v * 1000.0
        fun kgToG(v: Double) = v * 1000.0
        fun gToKg(v: Double) = v / 1000.0
        fun degToRad(v: Double) = v * kotlin.math.PI / 180.0
        fun radToDeg(v: Double) = v * 180.0 / kotlin.math.PI
    }

    @Test
    fun `convert同维直连与镜像原式逐位一致`() {
        val v = 3.25
        assertBitEq("mm→cm", Mirror.mmToCm(v), UnitSystem.convert(v, Unit.MILLIMETER, Unit.CENTIMETER)!!)
        assertBitEq("cm→mm", Mirror.cmToMm(v), UnitSystem.convert(v, Unit.CENTIMETER, Unit.MILLIMETER)!!)
        assertBitEq("cm→m", Mirror.cmToM(v), UnitSystem.convert(v, Unit.CENTIMETER, Unit.METER)!!)
        assertBitEq("m→cm", Mirror.mToCm(v), UnitSystem.convert(v, Unit.METER, Unit.CENTIMETER)!!)
        assertBitEq("mm→m", Mirror.mmToM(v), UnitSystem.convert(v, Unit.MILLIMETER, Unit.METER)!!)
        assertBitEq("m→mm", Mirror.mToMm(v), UnitSystem.convert(v, Unit.METER, Unit.MILLIMETER)!!)
        assertBitEq("kg→g", Mirror.kgToG(v), UnitSystem.convert(v, Unit.KILOGRAM, Unit.GRAM)!!)
        assertBitEq("g→kg", Mirror.gToKg(v), UnitSystem.convert(v, Unit.GRAM, Unit.KILOGRAM)!!)
        assertBitEq("deg→rad", Mirror.degToRad(v), UnitSystem.convert(v, Unit.DEGREE, Unit.RADIAN)!!)
        assertBitEq("rad→deg", Mirror.radToDeg(v), UnitSystem.convert(v, Unit.RADIAN, Unit.DEGREE)!!)
        // 直连 fun 与镜像原式也逐位一致（单一实现双入口，都钉住）
        assertBitEq("fun mmToCm", Mirror.mmToCm(v), UnitSystem.mmToCm(v))
        assertBitEq("fun kgToG", Mirror.kgToG(v), UnitSystem.kgToG(v))
    }

    @Test
    fun `convert同单位原样返回_含零与负值`() {
        for (u in Unit.values()) {
            assertTrue(bitEq(3.25, UnitSystem.convert(3.25, u, u)!!))
            assertTrue(bitEq(0.0, UnitSystem.convert(0.0, u, u)!!))
            assertTrue(bitEq(-2.0, UnitSystem.convert(-2.0, u, u)!!))
        }
    }

    @Test
    fun `convert跨维返回null_不猜因子`() {
        assertNull(UnitSystem.convert(1.0, Unit.METER, Unit.KILOGRAM))
        assertNull(UnitSystem.convert(1.0, Unit.DEGREE, Unit.CENTIMETER))
        assertNull(UnitSystem.convert(1.0, Unit.GRAM, Unit.RADIAN))
    }

    // ── 值类型：薄包装与直连公式一致 ───────────────────────────────

    @Test
    fun `值类型换算与直连公式逐位一致`() {
        assertTrue(bitEq(UnitSystem.mmToCm(25.0), Millimeters(25.0).toCm().value))
        assertTrue(bitEq(UnitSystem.cmToMm(2.5), Centimeters(2.5).toMm().value))
        assertTrue(bitEq(UnitSystem.cmToM(170.0), Centimeters(170.0).toM().value))
        assertTrue(bitEq(UnitSystem.mToCm(1.7), Meters(1.7).toCm().value))
        assertTrue(bitEq(UnitSystem.kgToG(65.0), Kilograms(65.0).toG().value))
        assertTrue(bitEq(UnitSystem.gToKg(6500.0), Grams(6500.0).toKg().value))
        assertTrue(bitEq(UnitSystem.degToRad(37.5), Degrees(37.5).toRad().value))
        assertTrue(bitEq(UnitSystem.radToDeg(0.65), Radians(0.65).toDeg().value))
    }

    @Test
    fun `单位枚举带量纲与词干`() {
        assertEquals("mm", Unit.MILLIMETER.symbol)
        assertEquals("cm", Unit.CENTIMETER.symbol)
        assertEquals("kg", Unit.KILOGRAM.symbol)
        assertEquals("deg", Unit.DEGREE.symbol)
        assertEquals(Unit.MILLIMETER.dimension, Unit.METER.dimension)
    }
}
