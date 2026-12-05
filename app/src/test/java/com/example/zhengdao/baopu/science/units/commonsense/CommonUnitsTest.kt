// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千一百六十批 · 常识量值接线单测：R2 六类各一例 · R3 口语/旧制两组 · R4 未知单位 absent ·
// 边界（0/负/极大）· 981 委托路径（m→cm / kg→g）。
package com.example.zhengdao.baopu.science.units.commonsense

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CommonUnitsTest {

    private fun ok(r: MeasureResult): Double {
        assertTrue("期望 Ok，实得 $r", r is MeasureResult.Ok)
        return (r as MeasureResult.Ok).value
    }

    private fun absentReason(r: MeasureResult): String {
        assertTrue("期望 Absent，实得 $r", r is MeasureResult.Absent)
        return (r as MeasureResult.Absent).reason
    }

    private fun assertClose(msg: String, expected: Double, actual: Double, eps: Double = 1e-9) {
        assertTrue("$msg（expected=$expected, actual=$actual）", abs(expected - actual) <= eps)
    }

    // ── R2：六类量值各一个换算用例 ────────────────────────────────

    @Test
    fun `R2长度_三尺等于一米`() {
        // 法定市制：1 m = 3 尺 ⇒ 3 尺 = 1 m
        assertClose("3 尺 → 米", 1.0, ok(CommonMeasure.convert(3.0, CommonUnit.CHI, CommonUnit.METER)))
    }

    @Test
    fun `R2面积_一亩等于666点67平方米`() {
        // 1 亩 = 2000/3 ㎡ = 666.666…；表里 666.67 是四舍五入展示
        assertClose("1 亩 → ㎡", 666.67, ok(CommonMeasure.convert(1.0, CommonUnit.MU, CommonUnit.SQUARE_METER)), 0.01)
    }

    @Test
    fun `R2重量_一担等于五十千克`() {
        assertClose("1 担 → kg", 50.0, ok(CommonMeasure.convert(1.0, CommonUnit.DAN, CommonUnit.KILOGRAM)))
    }

    @Test
    fun `R2距离_三里等于一千五百米`() {
        assertClose("3 里 → m", 1500.0, ok(CommonMeasure.convert(3.0, CommonUnit.LI, CommonUnit.METER)))
    }

    @Test
    fun `R2钱票_一分钱等于零点零一元`() {
        assertClose("1 分钱 → 元", 0.01, ok(CommonMeasure.convert(1.0, CommonUnit.FEN_MONEY, CommonUnit.YUAN)))
    }

    @Test
    fun `R2时间_一个时辰等于两小时`() {
        assertClose("1 时辰 → h", 2.0, ok(CommonMeasure.convert(1.0, CommonUnit.SHICHEN, CommonUnit.HOUR)))
    }

    @Test
    fun `R2工分_一个工等于十分`() {
        // 「1 工 = ? 分」——工分口径，10 分；与钱票「分钱」两义，标签分开
        assertClose("1 工 → 工分", 10.0, ok(CommonMeasure.convert(1.0, CommonUnit.GONG, CommonUnit.GONG_FEN)))
    }

    // ── R3：口语 / 旧制分栏（两组用例，互不替代） ─────────────────

    @Test
    fun `R3口语_一步等于零点七米`() {
        assertClose("1 步（口语） → m", 0.7, ok(CommonMeasure.convert(1.0, CommonUnit.STEP_COLLOQUIAL, CommonUnit.METER)))
    }

    @Test
    fun `R3旧制_一步等于一点四米`() {
        assertClose("1 步（旧制） → m", 1.4, ok(CommonMeasure.convert(1.0, CommonUnit.STEP_OLD, CommonUnit.METER)))
    }

    @Test
    fun `R3口语旧制是两套_差两倍且无默认步`() {
        val col = ok(CommonMeasure.convert(1.0, CommonUnit.STEP_COLLOQUIAL, CommonUnit.METER))
        val old = ok(CommonMeasure.convert(1.0, CommonUnit.STEP_OLD, CommonUnit.METER))
        assertTrue("口语与旧制不许合并成一个值（col=$col, old=$old）", col != old)
        assertClose("旧制 = 2 × 口语", old, col * 2.0)
        // 没有「默认步」这一项：裸「步」必须查不到，逼调用方显式选口语或旧制
        assertNull("不许存在默认「步」", CommonMeasure.resolve("步"))
    }

    // ── R4：未知单位 ⇒ absent(unknown-unit)；异量纲 ⇒ absent ────────

    @Test
    fun `R4未知单位返回absent_不近似`() {
        assertEquals("unknown-unit", absentReason(CommonMeasure.convert(1.0, "亩", "公顷")))
        assertEquals("unknown-unit", absentReason(CommonMeasure.convert(1.0, "光年", "米")))
        assertEquals("unknown-unit", absentReason(CommonMeasure.convert(1.0, "里", "丈八")))
    }

    @Test
    fun `R4异量纲返回absent_不猜换算`() {
        assertEquals("dimension-mismatch", absentReason(CommonMeasure.convert(1.0, "尺", "亩")))
        assertEquals("dimension-mismatch", absentReason(CommonMeasure.convert(1.0, CommonUnit.DAN, CommonUnit.METER)))
    }

    // ── 981 委托路径：长度/质量的公制端点真走 UnitSystem ────────────

    @Test
    fun `走981_里到厘米经mToCm`() {
        // 1 里 = 500 m；500 m → cm 应等于 UnitSystem.mToCm(500.0)
        val expected = com.example.zhengdao.baopu.science.units.UnitSystem.mToCm(500.0)
        assertClose("1 里 → cm", expected, ok(CommonMeasure.convert(1.0, CommonUnit.LI, CommonUnit.CENTIMETER)))
        assertClose("1 里 → cm 数值", 50000.0, ok(CommonMeasure.convert(1.0, CommonUnit.LI, CommonUnit.CENTIMETER)))
    }

    @Test
    fun `走981_担到克经kgToG`() {
        val expected = com.example.zhengdao.baopu.science.units.UnitSystem.kgToG(50.0)
        assertClose("1 担 → g", expected, ok(CommonMeasure.convert(1.0, CommonUnit.DAN, CommonUnit.GRAM)))
        assertClose("1 担 → g 数值", 50000.0, ok(CommonMeasure.convert(1.0, CommonUnit.DAN, CommonUnit.GRAM)))
    }

    @Test
    fun `走981_亩到平方厘米因子由长度换算平方派生`() {
        // 1 亩 = 666.666… ㎡；1 ㎡ = (mToCm(1))² cm² ⇒ 666.666… × 10000
        val muInM2 = 2000.0 / 3.0
        val cm2PerM2 = com.example.zhengdao.baopu.science.units.UnitSystem.mToCm(1.0).let { it * it }
        assertClose(
            "1 亩 → cm²",
            muInM2 * cm2PerM2,
            ok(CommonMeasure.convert(1.0, CommonUnit.MU, CommonUnit.SQUARE_CENTIMETER)),
            1e-3,
        )
    }

    // ── 边界：0 / 负 / 极大 ──────────────────────────────────────

    @Test
    fun `边界_零值换算为零`() {
        assertClose("0 里 → m", 0.0, ok(CommonMeasure.convert(0.0, CommonUnit.LI, CommonUnit.METER)))
        assertClose("0 亩 → ㎡", 0.0, ok(CommonMeasure.convert(0.0, CommonUnit.MU, CommonUnit.SQUARE_METER)))
    }

    @Test
    fun `边界_负值与极大值线性`() {
        assertClose("-2 里 → m", -1000.0, ok(CommonMeasure.convert(-2.0, CommonUnit.LI, CommonUnit.METER)))
        assertClose("1e6 担 → kg", 5e7, ok(CommonMeasure.convert(1e6, CommonUnit.DAN, CommonUnit.KILOGRAM)))
    }

    @Test
    fun `边界_同单位原样返回`() {
        for (u in CommonUnit.values()) {
            assertClose("同单位 ${u.label}", 3.25, ok(CommonMeasure.convert(3.25, u, u)))
        }
    }
}
