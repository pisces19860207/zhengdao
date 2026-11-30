// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百八十一批 · 逐位对拍（硬点：≥10 例）：迁移点端到端，生产输出 vs 测试内镜像「原式」。
// 口径：每例用 rawBits 比对（±0 也不放过）；镜像原式抄自迁移前源码（981 交付报告留档），
// 与生产实现零共享——镜像若断言失败＝迁移引入行为变化，直接红。
package com.example.zhengdao.baopu.science

import com.example.zhengdao.baopu.agent.DrawText
import com.example.zhengdao.baopu.state.form.BodyFrame
import com.example.zhengdao.baopu.state.form.Evidence
import com.example.zhengdao.baopu.state.form.FactsFromMd
import com.example.zhengdao.baopu.state.form.FormFixtures
import com.example.zhengdao.baopu.state.form.GenitalInput
import com.example.zhengdao.baopu.state.form.GenitalModel
import com.example.zhengdao.baopu.state.form.HumanBodySpec
import com.example.zhengdao.baopu.state.form.PercentilePoint
import com.example.zhengdao.baopu.state.form.PercentileTable
import com.example.zhengdao.baopu.state.form.SkinSpec
import com.example.zhengdao.ui.baopu.McpBudgetDial
import kotlin.math.PI
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScienceParityTest {

    private fun assertBitEq(msg: String, expected: Double, actual: Double) {
        assertTrue(
            "$msg 逐位不一致（expected=$expected raw=${expected.toRawBits()}, actual=$actual raw=${actual.toRawBits()}）",
            expected.toRawBits() == actual.toRawBits(),
        )
    }

    /** 夹具：与 GenitalModelTest 同款（form 三件既有真源）。 */
    private fun model(genital: GenitalInput = GenitalInput(curvature = 0.3)): GenitalModel {
        val spec = FormFixtures.spec(170.0, 65.0, 18.0, genital)
            .copy(skin = SkinSpec(zoneColors = FormFixtures.colors()))
        return GenitalModel(genital, spec, BodyFrame(spec, FormFixtures.props), FactsFromMd, FormFixtures.zones, FormFixtures.anatomy)
    }

    // 例 1：FormTables.Domain.at —— lerp 单实现（原式 low + (high - low) * t）
    @Test
    fun `例1_口径表归一插值逐位`() {
        val d = FormFixtures.zones.domain("mons_pad_thickness_frac")
        for (t in listOf(0.0, 0.25, 1.0 / 3.0, 0.5, 0.6180339887498949, 1.0)) {
            assertBitEq("at($t)", d.low + (d.high - d.low) * t, d.at(t))
        }
    }

    // 例 2：PercentileTable.at —— 分位插值 lerp（原式 lo.value + (hi.value - lo.value) * t）
    @Test
    fun `例2_分位表插值逐位`() {
        val table = PercentileTable(
            id = "parity_test_table",
            unit = "mm",
            points = listOf(
                PercentilePoint(5, 46.0, Evidence.ASSUMPTION),
                PercentilePoint(50, 131.0, Evidence.ASSUMPTION),
                PercentilePoint(95, 170.0, Evidence.ASSUMPTION),
            ),
            source = "parity-fixture",
            asOf = "2026-11-30",
        )
        for (pct in listOf(20, 53, 72)) {
            val hi = table.points.first { it.pct > pct }
            val lo = table.points.last { it.pct < pct }
            val t = (pct - lo.pct).toDouble() / (hi.pct - lo.pct).toDouble()
            assertBitEq("at($pct)", lo.value + (hi.value - lo.value) * t, table.at(pct))
        }
        // 端点分位原样（exact 命中路径）
        assertBitEq("at(50)", 131.0, table.at(50))
    }

    // 例 3：GenitalZone.radiusCm —— mm→cm 直连（原式 radiusMm.mid() / MM_PER_CM）
    @Test
    fun `例3_区半径mmCm逐位`() {
        val m = model()
        for (z in m.zones) {
            assertBitEq("radiusCm(${z.zoneId}/${z.sideLabel})", z.radiusMm.mid() / 10.0, z.radiusCm)
        }
    }

    // 例 4：GenitalZone.axialSpanCm —— 同上乘除向
    @Test
    fun `例4_区轴向跨度mmCm逐位`() {
        val m = model()
        for (z in m.zones) {
            assertBitEq(
                "axialSpanCm(${z.zoneId}/${z.sideLabel})",
                kotlin.math.abs(z.axialToMm - z.axialFromMm) / 10.0,
                z.axialSpanCm,
            )
        }
    }

    // 例 5：mons 区半径 mm —— 复合（clamp01＋表插值＋cm→mm，原 monsRadius 全式）
    @Test
    fun `例5_耻骨垫半径复合式逐位`() {
        val m = model()
        val d = FormFixtures.zones.domain("mons_pad_thickness_frac")
        val fat = FormFixtures.props.constant("body_fat_range_pct")
        val bodyFatPct = 18.0
        // 原式逐段复刻：coerceIn 钳制 → heightCm * d.at(t) / 2.0 → ×10.0
        val tOld = ((bodyFatPct - fat.low) / (fat.high - fat.low)).coerceIn(0.0, 1.0)
        val halfOld = 170.0 * (d.low + (d.high - d.low) * tOld) / 2.0
        val expected = halfOld * 10.0
        val mons = m.zones.first { it.zoneId == "mons" && it.sideLabel == "mid" }
        assertBitEq("mons.radiusMm.low", expected, mons.radiusMm.low)
        assertBitEq("mons.radiusMm.high", expected, mons.radiusMm.high)
    }

    // 例 6：axisPoint —— deg→rad＋mm→cm 复合（原 axisPoint 全式）
    @Test
    fun `例6_轴线点复合式逐位`() {
        val m = model()
        val sMm = 37.0
        val d = FormFixtures.zones.domain("curvature_deg_max")
        val curvature = m.curvature
        val len = m.lengthErectMm.value
        // 原式逐段复刻（bendDirection=up → d=UNIT_Y）
        val thetaOld = curvature * d.default * PI / 180.0
        if (thetaOld <= 0.0 || len <= 0.0) {
            val p = m.axisPoint(sMm)
            assertEquals(0.0, p.x, 0.0)
            assertEquals(0.0, p.y, 0.0)
            assertBitEq("axis degenerate z", sMm / 10.0, p.z)
        } else {
            val rcOld = len / thetaOld
            val angOld = thetaOld * sMm / len
            val offOld = rcOld * (1.0 - kotlin.math.cos(angOld)) / 10.0
            val zOld = rcOld * kotlin.math.sin(angOld) / 10.0
            val p = m.axisPoint(sMm)
            assertBitEq("axis.x", 0.0 * offOld, p.x)
            assertBitEq("axis.y", 1.0 * offOld, p.y)
            assertBitEq("axis.z", zOld, p.z)
        }
    }

    // 例 7：HumanBodySpec.heightM —— cm→m 直连（原式 heightCm / CM_PER_M）
    @Test
    fun `例7_身高cmM逐位`() {
        val spec = FormFixtures.spec(170.0, 65.0, 18.0, GenitalInput())
        assertBitEq("heightM", 170.0 / 100.0, spec.heightM)
        val spec2 = FormFixtures.spec(183.5, 80.0, 22.0, GenitalInput())
        assertBitEq("heightM2", 183.5 / 100.0, spec2.heightM)
    }

    // 例 8：BodyFrame.bmi —— Kg/cm 间接通路（原式 weightKg / (heightM * heightM)，heightM 原式）
    @Test
    fun `例8_BMI复合式逐位`() {
        val spec = FormFixtures.spec(170.0, 65.0, 18.0, GenitalInput())
        val frame = BodyFrame(spec, FormFixtures.props)
        val heightMOld = 170.0 / 100.0
        assertBitEq("bmi", 65.0 / (heightMOld * heightMOld), frame.factors.bmi)
    }

    // 例 9：Draw.niceMax —— EPS_FINE 真消费点端到端（原式 `candidate + 1e-9 >= v`）
    @Test
    fun `例9_坐标轴好看数上界逐位`() {
        for (v in listOf(0.37, 1.0, 2.500000001, 3.7, 7.999999, 13.12, 46.0, 170.0, 999.0)) {
            val exp = kotlin.math.floor(kotlin.math.log10(v))
            val base = 10.0.pow(exp)
            var expected = 10.0 * base
            for (m in listOf(1.0, 2.0, 2.5, 5.0, 10.0)) {
                val candidate = m * base
                if (candidate + 1e-9 >= v) { expected = candidate; break }
            }
            assertBitEq("niceMax($v)", expected, DrawText.niceMax(v))
        }
    }

    // 例 10：McpBudgetDial.clampPercent —— Int 钳制单实现端到端（原式 raw.coerceIn(4, 20)）
    @Test
    fun `例10_预算百分比钳制逐位`() {
        val lo = McpBudgetDial.MIN_PERCENT
        val hi = McpBudgetDial.MAX_PERCENT
        for (raw in listOf(-3, 0, 3, 4, 5, 8, 12, 20, 21, 100)) {
            assertEquals(raw.coerceIn(lo, hi), McpBudgetDial.clampPercent(raw))
        }
    }

    // 例 11：FactsFromMd 真表的分位插值（事实源接口出口，原式 lo.value + (hi.value - lo.value) * t）
    @Test
    fun `例11_事实源真表分位插值逐位`() {
        val table = FactsFromMd.lengthRangePct
        // 表内相邻分位对各取内部一个采样点＋两端端点（端点走 exact 路径）
        val pcts = buildList {
            add(table.lowPct)
            for ((a, b) in table.points.zipWithNext()) add(a.pct + (b.pct - a.pct) / 2)
            add(table.highPct)
        }
        for (pct in pcts) {
            val expected = table.at(pct)
            // 镜像：exact 命中→原样；否则原插值式
            val exact = table.points.firstOrNull { it.pct == pct }
            val mirror = exact?.value ?: run {
                val hi = table.points.first { it.pct > pct }
                val lo = table.points.last { it.pct < pct }
                val t = (pct - lo.pct).toDouble() / (hi.pct - lo.pct).toDouble()
                lo.value + (hi.value - lo.value) * t
            }
            assertBitEq("lengthRangePct.at($pct)", mirror, expected)
        }
    }
}
