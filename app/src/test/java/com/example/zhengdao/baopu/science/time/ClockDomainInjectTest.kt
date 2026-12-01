// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 依据：1032 派工单《域内时钟收编》C1/C2/C3/C4——把 WetClock/ThermoClock 收进统一 Clock。
// 基线：origin/main@90ead4a93（含 982）。本文件不碰 780 三液 / 730 温湿判据，不做时间推进器（等 923）。
package com.example.zhengdao.baopu.science.time

import com.example.zhengdao.baopu.state.thermo.ThermoClock
import com.example.zhengdao.baopu.state.wet.WetClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1032 行为闸：六个"之前之后"对比例，全部取基线 origin/main@90ead4a93 的原值。
 * 注入只换"现在从哪来"，不换"拍是什么"——所以下面每一例都必须与收编前逐字相同。
 */
class ClockDomainInjectTest {

    // ── C2：六例行为对比（基线值来自 90ead4a93 的 WetClock.kt/ThermoClock.kt） ──

    /** 例 1：快档预算，两域都是 1 拍。 */
    @Test
    fun `C2例1_快档预算不变`() {
        assertEquals(1, WetClock.recoveryBeats(0))
        assertEquals(1, ThermoClock.recoveryBeats(0))
    }

    /** 例 2：中档预算，两域都是 3 拍。 */
    @Test
    fun `C2例2_中档预算不变`() {
        assertEquals(3, WetClock.recoveryBeats(1))
        assertEquals(3, ThermoClock.recoveryBeats(1))
    }

    /** 例 3：慢档预算，两域都是 6 拍。 */
    @Test
    fun `C2例3_慢档预算不变`() {
        assertEquals(6, WetClock.recoveryBeats(2))
        assertEquals(6, ThermoClock.recoveryBeats(2))
    }

    /** 例 4：越界钳制仍落在 1/6 两端（Wet 用 lastIndex、Thermo 用 2，行为都未变）。 */
    @Test
    fun `C2例4_越界钳制不变`() {
        assertEquals(1, WetClock.recoveryBeats(-9))
        assertEquals(6, WetClock.recoveryBeats(9))
        assertEquals(1, ThermoClock.recoveryBeats(-9))
        assertEquals(6, ThermoClock.recoveryBeats(9))
    }

    /** 例 5：Wet 的步长/上限/三拍夹具/毫档刻度全未变。 */
    @Test
    fun `C2例5_Wet常量组不变`() {
        assertEquals(1, WetClock.DT)
        assertEquals(6, WetClock.MAX_STEPS)
        assertEquals(3, WetClock.DRY_CHECK_BEATS)
        assertEquals(1_000, WetClock.PER_GRADE)
        assertEquals(3_000, WetClock.WET_MAX)
        assertEquals(2_000, WetClock.WARM_MAX)
        assertEquals(500, WetClock.MIN_DECAY)
    }

    /** 例 6：Thermo 的步长/上限/毫档刻度/两个上限全未变。 */
    @Test
    fun `C2例6_Thermo常量组不变`() {
        assertEquals(1, ThermoClock.DT)
        assertEquals(6, ThermoClock.MAX_STEPS)
        assertEquals(1_000, ThermoClock.PER_GRADE)
        assertEquals(3_000, ThermoClock.FILM_MAX)
        assertEquals(1_000, ThermoClock.TEMP_MAX)
    }

    // ── C1：注入形状（编译期就要能拿到实例；object 做不到） ────────────────

    /** 两处都能起件并喂替身——这就是"不再自持钟"的本体。 */
    @Test
    fun `C1_两处均可构造注入替身`() {
        val fixed = FixedClock(42L)
        val wet = WetClock(fixed)
        val thermo = ThermoClock(fixed)
        assertEquals(42L, wet.nowMillis())
        assertEquals(42L, thermo.nowMillis())
        assertTrue("默认构造也必须可用（生产走 RealClock）", WetClock().nowMillis() > 0L)
    }

    // ── C4：FixedClock 把"现在"钉死 ⇒ 拍数可断言、可回放 ────────────────────

    /** 一个替身同时驱动两处： advance 三毫秒 ⇒ 两处都读出三拍，完全确定。 */
    @Test
    fun `C4_FixedClock同时驱动两域拍数`() {
        val fixed = FixedClock(10_000L)
        val origin = fixed.uptimeMillis()
        fixed.advance(3L)
        assertEquals(3, WetClock(fixed).beatsSince(origin))
        assertEquals(3, ThermoClock(fixed).beatsSince(origin))

        // 墙钟被改时跳变不影响单调钟驱动的拍数（982 分叉语义在这里也成立）。
        fixed.now -= 3_600_000L
        assertEquals("墙钟倒退不许把拍数变负", 3, WetClock(fixed).beatsSince(origin))
        assertEquals("墙钟倒退不许把拍数变负", 3, ThermoClock(fixed).beatsSince(origin))
        assertEquals(10_003L - 3_600_000L, WetClock(fixed).nowMillis())
    }

    /** 上限 6 拍不被注入钟放大：advance 到 9 毫秒仍只读出 9 拍刻度（钳制由 advance 负责，钟不加新阈值）。 */
    @Test
    fun `C4_注入钟不引入新阈值`() {
        val fixed = FixedClock(0L)
        fixed.advance(9L)
        assertEquals(9, WetClock(fixed).beatsSince(0L))
        assertEquals(9, ThermoClock(fixed).beatsSince(0L))
        assertEquals("Wet 的 MAX_STEPS 仍是原值", 6, WetClock.MAX_STEPS)
        assertEquals("Thermo 的 MAX_STEPS 仍是原值", 6, ThermoClock.MAX_STEPS)
        assertTrue("回放刻度不许变成浮点", WetClock(fixed).beatsSince(0L) is Int)
    }
}
