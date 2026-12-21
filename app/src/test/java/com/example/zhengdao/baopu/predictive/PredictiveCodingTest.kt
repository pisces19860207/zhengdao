// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十一批 · 规则版预测编码判据测试：先押一步、兑现算档差、只把高惊异上行。
package com.example.zhengdao.baopu.predictive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PredictiveCodingTest {

    private fun lvl(dim: String, level: Int) = PredictiveLevel(dim, level)

    // ── ① 预测：惯性延续上一拍已给档，缺的维不造 ──────────────────────────
    @Test
    fun `predict_惯性延续上一拍已给档且按维排序`() {
        val p = PredictiveCoding.predict(3, listOf(lvl("SENSE_FEEL", 2), lvl("ENV_SWEAT", 4)))
        assertEquals(3, p.beat)
        assertEquals(listOf("ENV_SWEAT", "SENSE_FEEL"), p.predicted.map { it.dim })
        assertEquals(mapOf("ENV_SWEAT" to 4, "SENSE_FEEL" to 2), p.byDim())
        assertTrue("可解释依据须非空", p.basis.isNotBlank())
    }

    @Test
    fun `predict_空上一拍不造默认档`() {
        val p = PredictiveCoding.predict(0, emptyList())
        assertTrue(p.predicted.isEmpty())
        assertTrue(p.byDim().isEmpty())
    }

    // ── ② 惊异分档：档差 0/1/2/3+ → 四档 ───────────────────────────────
    @Test
    fun `surprise_档差映射四档且逐维取最大`() {
        val pred = PredictiveCoding.predict(1, listOf(lvl("A", 0), lvl("B", 0)))
        val r = PredictiveCoding.surprise(pred, listOf(lvl("A", 1), lvl("B", 3)))
        assertEquals(SurpriseTier.HIGH, r.tier)
        assertEquals(3, r.delta)      // 取最大：B 差 3 压过 A 差 1
        assertEquals("B", r.dim)
        assertEquals(true, r.report)  // 高惊异才上报
    }

    @Test
    fun `surprise_零差与微差中差不刷屏`() {
        val cases = listOf(
            Triple(0, SurpriseTier.NONE, false),
            Triple(1, SurpriseTier.LOW, false),
            Triple(2, SurpriseTier.MID, false),
        )
        cases.forEach { (act, tier, report) ->
            val pred = PredictiveCoding.predict(1, listOf(lvl("A", 0)))
            val r = PredictiveCoding.surprise(pred, listOf(lvl("A", act)))
            assertEquals("实档 $act 的 tier", tier, r.tier)
            assertEquals("实档 $act 的 report", report, r.report)
        }
    }

    @Test
    fun `tierOf_负档差判UNKNOWN不硬算`() {
        assertEquals(SurpriseTier.UNKNOWN, PredictivePolicy.tierOf(-1))
        assertEquals(SurpriseTier.UNKNOWN, PredictivePolicy.tierOf(-99))
    }

    // ── ④ 冲突 / 缺数据 → unknown，不硬算 ───────────────────────────────
    @Test
    fun `surprise_空押注或空实际判UNKNOWN`() {
        val empty = PredictiveCoding.predict(1, emptyList())
        assertEquals(SurpriseTier.UNKNOWN, PredictiveCoding.surprise(empty, listOf(lvl("A", 1))).tier)
        val pred = PredictiveCoding.predict(1, listOf(lvl("A", 0)))
        assertEquals(SurpriseTier.UNKNOWN, PredictiveCoding.surprise(pred, emptyList()).tier)
    }

    @Test
    fun `surprise_同维冲突判UNKNOWN不取第一条硬算`() {
        val pred = PredictiveCoding.predict(1, listOf(lvl("A", 0)))
        val conflict = PredictiveCoding.surprise(pred, listOf(lvl("A", 1), lvl("A", 3)))
        assertEquals(SurpriseTier.UNKNOWN, conflict.tier)
        assertFalse(conflict.report)
        assertNull(conflict.actual)
    }

    @Test
    fun `surprise_无共同维判UNKNOWN`() {
        val pred = PredictiveCoding.predict(1, listOf(lvl("A", 0)))
        val r = PredictiveCoding.surprise(pred, listOf(lvl("B", 3)))
        assertEquals(SurpriseTier.UNKNOWN, r.tier)
    }

    @Test
    fun `surprise_同维同档不算冲突`() {
        val pred = PredictiveCoding.predict(1, listOf(lvl("A", 0)))
        val r = PredictiveCoding.surprise(pred, listOf(lvl("A", 0), lvl("A", 0)))
        assertEquals(SurpriseTier.NONE, r.tier)
    }

    // ── ③ 只把高惊异那一行交出去 ───────────────────────────────────────
    @Test
    fun `reportLine_仅高惊异出行低档与UNKNOWN为null`() {
        val high = SurpriseReading(1, SurpriseTier.HIGH, 3, "A", 0, 3, true)
        val line = PredictiveCoding.reportLine(high)
        assertTrue(line != null)
        assertTrue("须带固定前缀", line!!.startsWith(PredictivePolicy.LINE_HEAD))
        assertTrue("须含档差", line.contains("差=3档"))
        assertTrue("须含可解释维度", line.contains("押=A:0") && line.contains("实=A:3"))
        listOf(
            SurpriseReading(1, SurpriseTier.NONE, 0, "A", 0, 0, false),
            SurpriseReading(1, SurpriseTier.LOW, 1, "A", 0, 1, false),
            SurpriseReading(1, SurpriseTier.MID, 2, "A", 0, 2, false),
            SurpriseReading(1, SurpriseTier.UNKNOWN, -1, "", null, null, false),
        ).forEach { assertNull("不刷屏：${it.tier}", PredictiveCoding.reportLine(it)) }
    }

    @Test
    fun `report_标记与阈值档严格一致`() {
        (0..5).forEach { delta ->
            val tier = PredictivePolicy.tierOf(delta)
            val shouldReport = tier == PredictivePolicy.REPORT_TIER
            assertEquals("delta=$delta 的 report 标记", shouldReport, tier == SurpriseTier.HIGH)
        }
        assertEquals(SurpriseTier.HIGH, PredictivePolicy.REPORT_TIER)
    }

    @Test
    fun `tier解析_wire闭集认不出返回null`() {
        SurpriseTier.entries.forEach { assertEquals(it, SurpriseTier.ofWire(it.wire)) }
        assertNull(SurpriseTier.ofWire("bogus"))
    }

    @Test
    fun `维度名空白构造期拒绝`() {
        var rejected = false
        try {
            PredictiveLevel("  ", 0)
        } catch (e: IllegalArgumentException) {
            rejected = true
        }
        assertTrue(rejected)
    }
}
