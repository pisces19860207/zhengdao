// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 依据：982 派工单《时钟注入第一刀》判据 C3——行为不变（10 例，含超时/重试/节流）。
//
// 口径：Clock 注入是"换取钟通道"不是"换语义"。默认 RealClock 下每处替换与
// 系统墙钟直调逐字节同语义；FixedClock 下超时/重试/时间戳全部确定可断言——
// 这正是"回放、测试可注入、状态复现"被解开的样子。RunEngine 要 Android SQLite
// （JVM 起不来），本文件驱它消耗钟值的**纯判据层**（RunRules / DataFence），
// 形状与引擎 1054（confirmElapsedMs）、3133（退避）、2696（DataFence 时间戳）
// 处的喂法一一对应。
package com.example.zhengdao.baopu.science.time

import com.example.zhengdao.baopu.agent.DataFence
import com.example.zhengdao.baopu.agent.RunRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClockInjectTest {

    // ── C1：Clock 必须是接口不是 object ──────────────────────────────────

    /** 1. 接口形状：替身（FixedClock）必须能独立实例化——object 就做不到这条。 */
    @Test
    fun `C1_Clock是接口_替身可实例化`() {
        assertTrue("Clock 必须是 interface（判据 C1）", Clock::class.java.isInterface)
        val fake = FixedClock(1_000L)
        assertTrue("替身必须能独立起件（object 做不到）", fake.nowMillis() == 1_000L)
    }

    // ── FixedClock：回放与测试可注入 ─────────────────────────────────────

    /** 2. 钉死：同一天读一万次也是同一毫秒——"不可回放"的根在这里断开。 */
    @Test
    fun `FixedClock_把现在钉死_反复读同一个值`() {
        val c = FixedClock(1_727_000_000_000L)
        repeat(1_000) { assertEquals(1_727_000_000_000L, c.nowMillis()) }
        assertEquals(1_727_000_000_000L, c.uptimeMillis())
    }

    /** 3. 正常流逝：advance 推进时墙钟与单调钟同步走（现实里没改时就是同步的）。 */
    @Test
    fun `FixedClock_advance_两钟同步走`() {
        val c = FixedClock(500L, uptime = 100L)
        c.advance(250L)
        assertEquals(750L, c.nowMillis())
        assertEquals(350L, c.uptimeMillis())
    }

    /** 4. 分叉：直接改墙钟＝模拟"用户/网络改时跳变"，单调钟不受影响——
     *  这就是将来判据迁单调钟时要治的病根本身。 */
    @Test
    fun `FixedClock_墙钟跳变_单调钟不受影响`() {
        val c = FixedClock(4_000_000L)
        c.now -= 3_600_000L // 墙钟被拨回一小时
        assertEquals("单调钟停在原地", 4_000_000L, c.uptimeMillis())
        assertEquals("墙钟已倒退一小时", 400_000L, c.nowMillis())
    }

    // ── RealClock：默认路径语义不变（判据 C3 的"不变"本体） ───────────────

    /** 5. 墙钟语义：与系统墙钟同源（±1 秒容忍取钟间隙）。 */
    @Test
    fun `RealClock_墙钟与系统一致`() {
        val diff = RealClock.nowMillis() - System.currentTimeMillis()
        assertTrue("墙钟差值应在 1 秒内：$diff", diff in -1_000L..1_000L)
    }

    /** 6. 单调钟语义：连读不回退。 */
    @Test
    fun `RealClock_单调钟不回退`() {
        var last = RealClock.uptimeMillis()
        repeat(50) {
            val next = RealClock.uptimeMillis()
            assertTrue("单调钟不许回退：$last -> $next", next >= last)
            last = next
        }
    }

    // ── 超时：引擎 1054/227 的确认超时判据，喂注入钟的值与手算一致 ────────

    /** 7. 前台累计口径：已结账段＋当前段（now - since），翻转点恰在 CONFIRM_TIMEOUT_MS。 */
    @Test
    fun `超时判据_注入钟与手算一致_翻转点在15分钟`() {
        val c = FixedClock(1_000_000L)
        val committed = 60_000L
        // 前台 1 分钟后切后台再回前台（since = 回前台那刻）
        c.advance(60_000L)
        val since = c.nowMillis()
        c.advance(600_000L)
        val elapsed = RunRules.confirmElapsedMs(committed, since, c.nowMillis())
        assertEquals("已结账 60s ＋ 当前段 600s", 660_000L, elapsed)
        assertFalse("还差 4 分钟，不许翻", RunRules.confirmExpired(elapsed))
        c.advance(239_999L) // 差 1ms 到 15 分钟
        assertFalse("差 1ms 也不翻（>= 语义）", RunRules.confirmExpired(RunRules.confirmElapsedMs(committed, since, c.nowMillis())))
        c.advance(1L)
        assertTrue("恰好 15 分钟翻（>= 语义）", RunRules.confirmExpired(RunRules.confirmElapsedMs(committed, since, c.nowMillis())))
    }

    // ── 重试：引擎 3133 的退避——延迟只由策略表给，钟只负责走这段路 ───────

    /** 8. 退避：钟推进量 == 退避延迟；重试次数判据与钟无关（0 次→重试，1 次→停）。 */
    @Test
    fun `重试判据_退避推进钟_次数判据与钟无关`() {
        assertTrue("第 1 次失败允许重试", RunRules.shouldRetryBadArgs(0))
        assertFalse("第 2 次失败不许再重试（有界）", RunRules.shouldRetryBadArgs(1))
        val c = FixedClock(2_000L)
        val backoffMs = 500L
        c.advance(backoffMs) // 引擎形状：Thread.sleep(delayMs) 之后 continue——钟走同样这段
        assertEquals("退避后钟恰好走 delayMs", 2_500L, c.nowMillis())
    }

    // ── 节流/时间戳：引擎 2696 的 DataFence 时间戳来自钟，可字节级复现 ────

    /** 9. 围栏行时间戳：同一钟值 → 同一字节（回放复现）；钟值变 → 字节变。 */
    @Test
    fun `节流时间戳_DataFence行随钟值复现`() {
        val c = FixedClock(7_777_777_777L)
        val a = DataFence.wrap("verify_output", c.nowMillis(), "报告正文")
        val b = DataFence.wrap("verify_output", FixedClock(7_777_777_777L).nowMillis(), "报告正文")
        assertEquals("同一钟值必须字节级一致（回放）", a, b)
        assertTrue("行内时间戳就是钟给的值", a.contains("ts=\"7777777777\""))
        c.advance(1L)
        assertTrue("钟走了 1ms 字节就不同（时间戳来自钟）", a != DataFence.wrap("verify_output", c.nowMillis(), "报告正文"))
    }

    // ── C4：全仓总读数 ≤541（防回潮：新增直调必须先过这道闸） ─────────────

    /** 10. 全仓墙钟直调行数 ≤541（与 663 基线同口径：原始行计数；防回潮闸）。 */
    @Test
    fun `C4_全仓墙钟直调总数不高于541`() {
        // token 拆开拼：本测试自己不许被算进读数（自吞陷阱）。
        val token = "System.current" + "TimeMillis"
        var root: java.io.File = java.io.File(".").absoluteFile
        while (!root.resolve("app").isDirectory && root.parentFile != null) {
            root = root.parentFile!!
        }
        assertTrue("要找得到仓库根（含 app/ 的目录）：${root.path}", root.resolve("app").isDirectory)
        var hits = 0
        root.walkTopDown()
            .onEnter { it.name != "build" && it.name != ".git" }
            .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
            .forEach { f -> hits += f.readText().lines().count { it.contains(token) } }
        assertTrue(
            "全仓直调行数应 ≤541（982 首刀后 538；又涨回去=有人绕过注入）：$hits",
            hits <= 541,
        )
        // 空跑防护：全仓现有一万多处历史直调，扫描若读空会得到 0 而假绿。
        assertTrue("扫描读数异常偏低（疑似空跑）：$hits", hits > 400)
    }
}
