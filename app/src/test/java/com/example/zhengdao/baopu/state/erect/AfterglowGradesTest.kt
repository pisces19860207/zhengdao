// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第九百五十七批 · 档位枚举：档序连续、of() 往返、默认值方向、越界拒绝。
package com.example.zhengdao.baopu.state.erect

import org.junit.Assert.assertEquals
import org.junit.Test

internal class AfterglowGradesTest {

    @Test
    fun `不应期四档_of往返`() {
        RefractoryTier.entries.forEach { assertEquals(it, RefractoryTier.of(it.level)) }
        assertEquals("无", RefractoryTier.of(0).label)
        assertEquals("很长", RefractoryTier.of(3).label)
    }

    @Test
    fun `当次恢复三档_默认最短`() {
        assertEquals(RecoveryTier.SHORT, RecoveryTier.of(0))
        assertEquals("短", AfterglowRECOVERY_DEFAULT)
        assertEquals(RecoveryTier.LONG, RecoveryTier.of(2))
    }

    @Test
    fun `二次四档_of往返`() {
        SecondRoundTier.entries.forEach { assertEquals(it, SecondRoundTier.of(it.level)) }
        assertEquals("不成", SecondRoundTier.of(3).label)
    }

    @Test
    fun `次日状态三档_默认基本恢复`() {
        assertEquals(NextDayTier.RECOVERED, NextDayTier.of(0))
        assertEquals("基本恢复", AFTERGLOW_NEXT_DAY_DEFAULT_LABEL)
        assertEquals(NextDayTier.NOT_RECOVERED, NextDayTier.of(2))
    }

    @Test
    fun `次日性欲与能力分字段_各自三档`() {
        NextDayLibido.entries.forEach { assertEquals(it, NextDayLibido.of(it.level)) }
        NextDayAbility.entries.forEach { assertEquals(it, NextDayAbility.of(it.level)) }
        assertEquals("低", NextDayLibido.of(0).label)
        assertEquals("未恢复", NextDayAbility.of(0).label)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `不应期越界档序被拒`() {
        RefractoryTier.of(4)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `次日能力越界档序被拒`() {
        NextDayAbility.of(9)
    }

    @Test
    fun `背景因素闭集五个`() {
        assertEquals(5, RecoveryFactor.ALL.size)
    }

    // 当次恢复默认档名断言（与 AfterglowSource 口径一致）
    private val AfterglowRECOVERY_DEFAULT: String = AFTERGLOW_RECOVERY_DEFAULT_LABEL
}
