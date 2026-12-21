// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十一批 · 上行器测试：只把高惊异写一行给反思链；低惊异不刷屏；只报不裁决。
package com.example.zhengdao.baopu.predictive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PredictiveReporterTest {

    private fun lvl(dim: String, level: Int) = PredictiveLevel(dim, level)

    @Test
    fun `observe_高惊异只上行一行且留只读快照`() {
        val r = PredictiveReporter()
        val got = ArrayList<String>()
        val reading = r.observe(2, listOf(lvl("A", 0)), listOf(lvl("A", 3)), sink = got::add)
        assertEquals(SurpriseTier.HIGH, reading.tier)
        assertEquals(1, got.size)
        assertEquals(1L, r.reportCount())
        assertTrue("快照须等于上行那一行", r.snapshotLine() == got[0])
        assertTrue(r.snapshotLine().startsWith(PredictivePolicy.LINE_HEAD))
    }

    @Test
    fun `observe_低惊异不调sink不刷屏`() {
        val r = PredictiveReporter()
        val got = ArrayList<String>()
        listOf(0, 1, 2).forEach { act ->
            r.observe(act, listOf(lvl("A", 0)), listOf(lvl("A", act)), sink = got::add)
        }
        assertTrue("低惊异不得上行", got.isEmpty())
        assertEquals(0L, r.reportCount())
        assertEquals(3L, r.suppressedCount())
        assertEquals(PredictivePolicy.ABSENT_LINE, r.snapshotLine())
    }

    @Test
    fun `observe_冲突缺数据标UNKNOWN不调sink`() {
        val r = PredictiveReporter()
        val got = ArrayList<String>()
        r.observe(1, listOf(lvl("A", 0)), listOf(lvl("A", 1), lvl("A", 3)), sink = got::add)
        r.observe(2, emptyList(), listOf(lvl("A", 3)), sink = got::add)
        assertTrue("UNKNOWN 不得上行", got.isEmpty())
        assertEquals(2L, r.unknownCount())
        assertEquals(0L, r.reportCount())
        assertEquals(PredictivePolicy.ABSENT_LINE, r.snapshotLine())
    }

    @Test
    fun `observe_默认sink为no-op不装配外部链也能跑`() {
        val r = PredictiveReporter()
        val high = r.observe(1, listOf(lvl("A", 0)), listOf(lvl("A", 4)))
        assertEquals(SurpriseTier.HIGH, high.tier)
        assertEquals(1L, r.reportCount())
        assertTrue(r.snapshotLine().contains("差=4档"))
    }

    @Test
    fun `只报不裁决_上行行不含裁决处置词`() {
        val r = PredictiveReporter()
        val got = ArrayList<String>()
        r.observe(1, listOf(lvl("A", 0)), listOf(lvl("A", 3)), sink = got::add)
        val line = got[0]
        listOf("裁决", "判定", "处置", "通过", "否决", "VERDICT", "veto", "apply").forEach { tok ->
            assertTrue("上行行不得含裁决词：$tok", !line.contains(tok))
        }
        assertTrue("上行行须可解释（含依据维度与档差）", line.contains("A") && line.contains("档"))
    }

    @Test
    fun `resetForTest_清计数与快照`() {
        val r = PredictiveReporter()
        r.observe(1, listOf(lvl("A", 0)), listOf(lvl("A", 3)))
        r.observe(2, listOf(lvl("A", 0)), listOf(lvl("A", 1)))
        r.observe(3, emptyList(), listOf(lvl("A", 3)))
        assertEquals(1L, r.reportCount())
        assertEquals(1L, r.suppressedCount())
        assertEquals(1L, r.unknownCount())
        r.resetForTest()
        assertEquals(0L, r.reportCount())
        assertEquals(0L, r.suppressedCount())
        assertEquals(0L, r.unknownCount())
        assertEquals(PredictivePolicy.ABSENT_LINE, r.snapshotLine())
    }
}
