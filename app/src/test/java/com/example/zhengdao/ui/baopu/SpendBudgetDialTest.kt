// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百一十七批 · 「外发花费预算」拨盘的判据（纯 JVM，零临时目录 ⇒ 607 水位不涨）。
// 复用 640 McpBudgetDialTest 的房型：档位夹取 / Slider 吸附 / 一次改动只拨一次 / 文案读数。
package com.example.zhengdao.ui.baopu

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpendBudgetDialTest {

    private fun repoFile(rel: String): File = File(rel).let { if (it.exists()) it else File("app/$rel") }

    @Test
    fun `档位越界一律夹回合法范围`() {
        assertEquals(SpendBudgetDial.MIN_DAILY, SpendBudgetDial.clampDaily(-1))
        assertEquals(SpendBudgetDial.MAX_DAILY, SpendBudgetDial.clampDaily(999))
        assertEquals(SpendBudgetDial.MIN_WEEKLY, SpendBudgetDial.clampWeekly(0))
        assertEquals(SpendBudgetDial.MAX_WEEKLY, SpendBudgetDial.clampWeekly(99999))
    }

    @Test
    fun `滑块浮点吸附到步进档位`() {
        assertEquals(SpendBudgetDial.DEFAULT_DAILY, SpendBudgetDial.dailyOfSlider(20.4f))
        assertEquals(SpendBudgetDial.DEFAULT_WEEKLY, SpendBudgetDial.weeklyOfSlider(80.2f))
        assertEquals(SpendBudgetDial.MIN_DAILY, SpendBudgetDial.dailyOfSlider(0f))
        assertEquals(SpendBudgetDial.MAX_DAILY, SpendBudgetDial.dailyOfSlider(1000f))
        assertEquals(0, (SpendBudgetDial.dailyOfSlider(37f) - SpendBudgetDial.MIN_DAILY) % SpendBudgetDial.STEP_DAILY)
    }

    @Test
    fun `一次改动只拨一次_重复回调不刷盘`() {
        val writes = mutableListOf<Int>()
        val current = SpendBudgetDial.DEFAULT_DAILY
        assertEquals(current, SpendBudgetDial.commitDailyIfChanged(current, current) { writes += it })
        assertTrue("档位没变不写", writes.isEmpty())
        assertEquals(current + SpendBudgetDial.STEP_DAILY, SpendBudgetDial.commitDailyIfChanged(current, current + SpendBudgetDial.STEP_DAILY) { writes += it })
        assertEquals(listOf(current + SpendBudgetDial.STEP_DAILY), writes)
    }

    @Test
    fun `读数文案带本周今日与单位`() {
        val text = SpendBudgetDial.usageText(dayUsed = 4, dayLimit = 20, weekUsed = 8, weekLimit = 80, unitLabel = "单位")
        assertEquals("本周已用 8/80 单位 · 今日 4/20 单位", text)
        assertTrue(SpendBudgetDial.dailyText(20, "单位").endsWith(" 单位"))
    }

    @Test
    fun `源码断言_拨盘复用640房型且落设置页`() {
        val row = repoFile("src/main/java/com/example/zhengdao/ui/baopu/SpendBudgetDialRow.kt").readText()
        assertTrue(row.contains("valueRange = range") && row.contains("steps = steps"))
        assertTrue(row.contains("Slider("))
        assertTrue(row.contains("BaopuRuntime.spendBudgetStore(context)"))
        assertTrue(row.contains("store.setDailyLimit(") && row.contains("store.setWeeklyLimit("))
        val settings = repoFile("src/main/java/com/example/zhengdao/ui/SettingsScreen.kt").readText()
        assertTrue(settings.contains("SpendBudgetDialRow()"))
    }
}