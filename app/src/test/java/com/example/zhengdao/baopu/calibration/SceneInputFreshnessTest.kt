// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百八十批 · 场景输入 asOf 解析/有效期规则判据：
// 有效/缺失/空串/坏格式/未来/过期/两个边界（30 天、+1 天）＋可注入时钟。
package com.example.zhengdao.baopu.calibration

import java.time.LocalDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal class SceneInputFreshnessTest {

    private val today = LocalDate.of(2026, 12, 31)

    @After
    fun tearDown() {
        SceneInputFreshness.resetClock()
    }

    @Test
    fun `R1_规则常量钉死_30天有效期_未来容忍1天`() {
        assertEquals(30L, SceneInputFreshness.MAX_AGE_DAYS)
        assertEquals(1L, SceneInputFreshness.FUTURE_TOLERANCE_DAYS)
    }

    @Test
    fun `R1_有效日期_今天与近30天都算fresh`() {
        listOf(
            "2026-12-31",
            "2026-12-30",
            "2026-12-01",
        ).forEach { asOf ->
            val v = SceneInputFreshness.verdict(asOf, today)
            assertTrue("$asOf 应 Fresh：$v", v is SceneInputFreshness.Verdict.Fresh)
            assertTrue(SceneInputFreshness.fresh(asOf, today))
            assertEquals("fresh", SceneInputFreshness.tag(asOf, today))
        }
    }

    @Test
    fun `R1_缺失与空串Blank_空白也拒`() {
        listOf("", "   ", "\t").forEach { asOf ->
            assertEquals(SceneInputFreshness.Verdict.Blank, SceneInputFreshness.verdict(asOf, today))
            assertFalse(SceneInputFreshness.fresh(asOf, today))
            assertEquals("missing", SceneInputFreshness.tag(asOf, today))
        }
    }

    @Test
    fun `R1_坏格式一律BadFormat_只认严格ISO本地日期`() {
        listOf(
            "2026/12/31",
            "2026-12-1",
            "26-12-31",
            "2026-13-01",
            "2026-02-30",
            "2026-12-31T00:00:00",
            "2026-12-31Z",
            "not-a-date",
            "20261231",
        ).forEach { asOf ->
            val v = SceneInputFreshness.verdict(asOf, today)
            assertEquals("$asOf 应 BadFormat 或 Blank（trim 后）", true,
                v is SceneInputFreshness.Verdict.BadFormat || v is SceneInputFreshness.Verdict.Blank)
            assertFalse("$asOf 不得算 fresh", SceneInputFreshness.fresh(asOf, today))
        }
        assertEquals(SceneInputFreshness.Verdict.BadFormat,
            SceneInputFreshness.verdict("2026/12/31", today))
        assertEquals(SceneInputFreshness.Verdict.BadFormat,
            SceneInputFreshness.verdict("2026-02-30", today))
        assertEquals("bad-format", SceneInputFreshness.tag("2026-12-31T00:00:00", today))
        // 前后空白 trim 后合法（与卡片解析端 trim 同口径）。
        assertEquals(SceneInputFreshness.Verdict.Fresh(LocalDate.of(2026, 12, 31)),
            SceneInputFreshness.verdict("  2026-12-31  ", today))
    }

    @Test
    fun `R1_未来边界_加1天容忍_加2天拒`() {
        val plus1 = SceneInputFreshness.verdict("2027-01-01", today)
        assertTrue("+1 天须容忍：$plus1", plus1 is SceneInputFreshness.Verdict.Fresh)
        val plus2 = SceneInputFreshness.verdict("2027-01-02", today)
        assertEquals(SceneInputFreshness.Verdict.Future(2L), plus2)
        assertEquals("future", SceneInputFreshness.tag("2027-01-02", today))
        assertFalse(SceneInputFreshness.fresh("2027-01-02", today))
    }

    @Test
    fun `R1_过期边界_30天前有效_31天前过期`() {
        // 2026-12-31 − 30 天 = 2026-12-01；−31 天 = 2026-11-30。
        assertTrue(SceneInputFreshness.verdict("2026-12-01", today) is SceneInputFreshness.Verdict.Fresh)
        assertEquals(SceneInputFreshness.Verdict.Expired(31L),
            SceneInputFreshness.verdict("2026-11-30", today))
        assertEquals("expired", SceneInputFreshness.tag("2026-11-30", today))
        assertFalse(SceneInputFreshness.fresh("2026-11-30", today))
    }

    @Test
    fun `R1_时钟可注入_改旧基准日后同一asOf变expired`() {
        val asOf = "2026-12-23"
        SceneInputFreshness.installClock { LocalDate.of(2026, 12, 23) }
        assertEquals(LocalDate.of(2026, 12, 23), SceneInputFreshness.today())
        assertTrue(SceneInputFreshness.fresh(asOf))
        // 时钟前进 31 天：同一 asOf 由 fresh 变 expired。
        SceneInputFreshness.installClock { LocalDate.of(2027, 1, 23) }
        assertEquals(SceneInputFreshness.Verdict.Expired(31L), SceneInputFreshness.verdict(asOf))
        assertFalse(SceneInputFreshness.fresh(asOf))
        // resetClock 回默认系统钟：today 应与真实今天一致（不是 pin 的 2027-01-23）。
        SceneInputFreshness.resetClock()
        assertEquals(LocalDate.now(), SceneInputFreshness.today())
    }
}
