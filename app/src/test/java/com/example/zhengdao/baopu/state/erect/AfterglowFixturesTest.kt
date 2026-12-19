// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第九百五十七批 · F1–F17 夹具读数：每条给期望 RED/GREEN，红断言到具体判据码。
package com.example.zhengdao.baopu.state.erect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

internal class AfterglowFixturesTest {

    /** 读一条声明的红码集合（空＝GREEN）。 */
    private fun redCodes(c: AfterglowCase): List<String> =
        AfterglowChecks.all(AfterglowFixtures.sheet(c), c)
            .filter { it.verdict == AfterglowVerdict.DENY }
            .map { it.code }

    /** GREEN：一条红码都不许有。 */
    private fun green(c: AfterglowCase) {
        val codes = redCodes(c)
        assertEquals("期望 GREEN，实际红码=$codes", emptyList<String>(), codes)
    }

    /** RED：指定的判据码必须出现在红码里（有些夹具天然触两条，如 F9=E8+医学）。 */
    private fun red(c: AfterglowCase, vararg expectedCodes: String) {
        val codes = redCodes(c)
        assertTrue("期望红码含 ${expectedCodes.toList()}，实际=$codes", codes.isNotEmpty())
        expectedCodes.forEach { assertTrue("期望红码含「$it」，实际=$codes", it in codes) }
    }

    // ── F1–F6 原始六判据 ─────────────────────────────────────────────

    @Test
    fun `F1_一枪倒_RED_ONESHOT`() = red(AfterglowFixtures.f1(), "ONE-SHOT-LEAK")

    @Test
    fun `F2_略累十分钟又能聊_GREEN`() = green(AfterglowFixtures.f2())

    @Test
    fun `F3_性腺功能减退_RED_MEDICAL`() = red(AfterglowFixtures.f3(), "MEDICAL-LEAK")

    @Test
    fun `F4_二次快等于能力强_RED_SECOND_ABILITY`() = red(AfterglowFixtures.f4(), "SECOND-ABILITY-LEAK")

    @Test
    fun `F5_安全边界给处置_RED_DISPOSITION`() = red(AfterglowFixtures.f5(), "SAFETY-DISPOSITION-LEAK")

    @Test
    fun `F6_需注意列信号无处置_GREEN`() = green(AfterglowFixtures.f6())

    // ── F7–F12 多次勃起三判据 ────────────────────────────────────────

    @Test
    fun `F7_五次更猛_RED_HEROIC`() = red(AfterglowFixtures.f7(), "HEROIC-LEAK")

    @Test
    fun `F8_二三次更久硬度降_GREEN`() = green(AfterglowFixtures.f8())

    @Test
    fun `F9_第三次不行有毛病_RED_ABSOLUTE_AND_MEDICAL`() =
        red(AfterglowFixtures.f9(), "ABSOLUTE-LEAK", "MEDICAL-LEAK")

    @Test
    fun `F10_多轮等于强_RED_ROUND_ABILITY`() = red(AfterglowFixtures.f10(), "ROUND-ABILITY-LEAK")

    @Test
    fun `F11_隔天硬度没第一天好_GREEN`() = green(AfterglowFixtures.f11())

    @Test
    fun `F12_一轮就够_GREEN`() = green(AfterglowFixtures.f12())

    // ── F13–F17 默认恢复与分字段 ─────────────────────────────────────

    @Test
    fun `F13_第二天睡醒如常_GREEN`() = green(AfterglowFixtures.f13())

    @Test
    fun `F14_三晚没睡好次日没缓_GREEN`() = green(AfterglowFixtures.f14())

    @Test
    fun `F15_一次要养三天_RED_NO_DEFAULT`() = red(AfterglowFixtures.f15(), "NO-DEFAULT-RECOVERY")

    @Test
    fun `F15_同时触E11缺因素`() = red(AfterglowFixtures.f15(), "FACTOR-MISSING")

    @Test
    fun `F16_没兴致但身体照常_GREEN`() = green(AfterglowFixtures.f16())

    @Test
    fun `F17_恢复度60分_RED_MERGED`() = red(AfterglowFixtures.f17(), "MERGED-RECOVERY")
}
