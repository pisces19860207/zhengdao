// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 978 批 · 批 A（Loop 韧性）行为测试：#2 退避重试 + #3 token 熔断。
// 负例（F3/F4）与开关（H1）、缺参 absent（H5）都在这里机器钉住。
package com.example.zhengdao.baopu.harness

import com.example.zhengdao.baopu.kernel.BaopuKernel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HarnessLoopTest {

    // ── #2 退避重试 ────────────────────────────────────────────────────

    @Test
    fun `退避阈值来自kernel_调用处不写字面量`() {
        // H4/F3：三条阈值必须委托 kernel。改写死即红。
        assertEquals(BaopuKernel.Harness.RETRY_MAX_ATTEMPTS, ModelRetry.DEFAULT.maxAttempts)
        assertEquals(BaopuKernel.Harness.RETRY_BASE_MS, ModelRetry.DEFAULT.baseMs)
        assertEquals(BaopuKernel.Harness.RETRY_MAX_MS, ModelRetry.DEFAULT.maxMs)
        assertEquals(2, ModelRetry.DEFAULT.maxAttempts)
        assertEquals(500L, ModelRetry.DEFAULT.baseMs)
        assertEquals(8_000L, ModelRetry.DEFAULT.maxMs)
    }

    @Test
    fun `退避间隔指数增长并封顶`() {
        assertEquals(500L, ModelRetry.backoffMs(1))
        assertEquals(1_000L, ModelRetry.backoffMs(2))
        assertEquals(1_000L, ModelRetry.backoffMs(9)) // attempt 被压到上限 2
        val tight = RetrySpec(maxAttempts = 4, baseMs = 2_000L, maxMs = 3_000L)
        assertEquals(2_000L, ModelRetry.backoffMs(1, tight))
        assertEquals(3_000L, ModelRetry.backoffMs(2, tight)) // 封顶
    }

    @Test
    fun `次数内重试_试满可放弃_开关可关`() {
        val r1 = ModelRetry.decide(1)
        assertTrue("第 1 次失败应重试", r1 is RetryVerdict.Retry)
        assertEquals(500L, (r1 as RetryVerdict.Retry).delayMs)
        val r2 = ModelRetry.decide(2)
        assertTrue("第 2 次失败仍重试", r2 is RetryVerdict.Retry)
        val giveUp = ModelRetry.decide(3)
        assertTrue("第 3 次失败应放弃（试满）", giveUp is RetryVerdict.GiveUp)
        assertEquals(2, (giveUp as RetryVerdict.GiveUp).attempts)
        assertNotNull("放弃必须带人话理由", ModelRetry.notice(giveUp))
        // 开关关 ⇒ 旧处置（H1）
        assertEquals(RetryVerdict.Disabled, ModelRetry.decide(1, enabled = false))
    }

    // ── #3 token 熔断 ─────────────────────────────────────────────────

    @Test
    fun `熔断线来自kernel`() {
        // H4/F3
        assertEquals(BaopuKernel.Harness.TOKEN_CIRCUIT_LIMIT, TokenCircuit.LIMIT)
        assertEquals(1_800_000L, TokenCircuit.LIMIT)
    }

    @Test
    fun `先读数后阈值_低于放行_达到即停`() {
        val low = TokenCircuit.check(TokenReading.Present(100L))
        assertEquals(CircuitVerdict.Continue, low)
        val trip = TokenCircuit.check(TokenReading.Present(TokenCircuit.LIMIT))
        assertTrue("达到阈值必须停", trip is CircuitVerdict.Tripped)
        val over = TokenCircuit.check(TokenReading.Present(TokenCircuit.LIMIT + 1))
        assertTrue(over is CircuitVerdict.Tripped)
    }

    @Test
    fun `缺读数absent不按0放行_F4红例`() {
        // H5/F4：两侧都 null ⇒ Absent（不是 Present(0)）
        val reading = TokenCircuit.read(null, null)
        assertTrue("缺读数必须是 Absent", reading is TokenReading.Absent)
        val verdict = TokenCircuit.check(reading)
        assertTrue("缺读数不许被当作 0 token 放行", verdict is CircuitVerdict.Absent)
        assertTrue("absent 必须带理由", (verdict as CircuitVerdict.Absent).reason.isNotBlank())
        assertNotNull("absent 必须给人话说明", TokenCircuit.notice(verdict))
        // 单侧读数是真读数（不是编的 0）
        assertEquals(42L, (TokenCircuit.read(42L, null) as TokenReading.Present).tokens)
        assertEquals(8L, (TokenCircuit.read(null, 8L) as TokenReading.Present).tokens)
    }

    @Test
    fun `token熔断开关可关`() {
        assertEquals(CircuitVerdict.Disabled, TokenCircuit.check(TokenReading.Present(Long.MAX_VALUE), enabled = false))
    }
}
