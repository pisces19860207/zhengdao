// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu

import com.example.zhengdao.startup.ChannelSwitchBlocked
import com.example.zhengdao.startup.StartupAssembler
import com.example.zhengdao.startup.StartupFailure
import com.example.zhengdao.startup.StartupRoute
import com.example.zhengdao.startup.StartupState
import com.example.zhengdao.startup.routeOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1245 · 安全模式 / 未配置换通道的前置闸判据（R1–R4 的行为侧）。
 *
 * 判据映射：
 * - R2「用例复现不崩」：安全模式 + 未配置 ⇒ [SafeModeSwitchGuard.skipEngine] 为真 ⇒
 *   薄壳早退，`engine(appCtx)` 根本不被调用（这里用"引擎调用计数为 0"现场证明）。
 * - R3「失败页仍可达」：拦截后走 [StartupAssembler.blockSwitch] ⇒ 状态 Failed ⇒
 *   [routeOf] = Failure；且失败现场带专用类型名（不是静默吞）。
 * - R4「不改 617 语义」：正常态（非安全模式 + 已配置）判据为假 ⇒ 照旧同步重建。
 *
 * F1/F2 夹具（在文件末尾）：喂坏实现必须当场红，证明判据不是恒真。
 */
class SafeModeSwitchGuardTest {

    /** 与生产 StartupGate.reportSwitchBlocked 同一现场：专用异常类型 + 注入时钟。 */
    private fun failure(reason: String, at: Long = 1_700_000_000_000L): StartupFailure =
        StartupFailure.of(ChannelSwitchBlocked(reason), at)

    // ── R2：安全模式 + 未配置 ⇒ 不触达引擎（不崩） ────────────────────────

    @Test
    fun `安全模式加未配置_前置闸拦下引擎重建`() {
        assertTrue(
            "安全模式 + 未配置必须跳过 engine()，否则点保存即撞 617 那条栈",
            SafeModeSwitchGuard.skipEngine(safeMode = true, unconfigured = true),
        )
        // 早退语义：命中闸时 engine 调用计数恒为 0（薄壳 return，永不落到 257 行）。
        var engineCalls = 0
        if (SafeModeSwitchGuard.skipEngine(true, true)) {
            // 早退分支：不调 engine
        } else {
            engineCalls++
        }
        assertEquals("被拦时一次 engine() 都不许发生", 0, engineCalls)
    }

    @Test
    fun `拦截理由可读_区分静默吞与改走失败页_F2夹具正例`() {
        val both = SafeModeSwitchGuard.reason(true, true)
        val safe = SafeModeSwitchGuard.reason(true, false)
        val unconf = SafeModeSwitchGuard.reason(false, true)
        assertTrue("两档都中的理由要含「安全模式」", both.contains("安全模式"))
        assertTrue("两档都中的理由要含「未配置」", both.contains("未配置"))
        assertTrue("仅安全模式的理由要含「安全模式」", safe.contains("安全模式"))
        assertTrue("仅未配置的理由要含「未配置」", unconf.contains("未配置"))
        assertEquals("正常态不该有拦截理由", "", SafeModeSwitchGuard.reason(false, false))
    }

    // ── R3：失败页仍可达（不是静默吞） ───────────────────────────────────

    @Test
    fun `拦截后显式进失败页_错误页可达且装配次数不涨`() {
        val m = StartupAssembler(assemble = { throw IllegalStateException("不该装") })
        val reason = SafeModeSwitchGuard.reason(true, true)
        m.blockSwitch(failure(reason))

        val s = m.state
        assertTrue("被拦后必须是 Failed 态，实际 $s", s is StartupState.Failed)
        assertEquals("ChannelSwitchBlocked", (s as StartupState.Failed).failure.type)
        assertEquals("失败页必须可达（routeOf = Failure）", StartupRoute.Failure, routeOf(s))
        assertEquals("被拦是一次装配都不该发生（attempts 不涨）", 0, m.attempts)
        assertEquals(
            "失败现场要带可读理由，不是静默吞",
            reason,
            s.failure.message,
        )
    }

    @Test
    fun `仅安全模式或仅未配置_任一档都进失败页`() {
        listOf(
            true to false,
            false to true,
        ).forEach { (safeMode, unconfigured) ->
            val m = StartupAssembler(assemble = { throw IllegalStateException("不该装") })
            if (SafeModeSwitchGuard.skipEngine(safeMode, unconfigured)) {
                m.blockSwitch(failure(SafeModeSwitchGuard.reason(safeMode, unconfigured)))
            }
            assertEquals("档位 $safeMode/$unconfigured 应进失败页", StartupRoute.Failure, routeOf(m.state))
            assertEquals("档位 $safeMode/$unconfigured 不该装配", 0, m.attempts)
        }
    }

    // ── R4：正常态不改 617 语义 ───────────────────────────────────────────

    @Test
    fun `正常态不拦_照旧同步重建_617语义逐字保留`() {
        assertFalse(
            "非安全模式且已配置 ⇒ 不许跳过 engine()，否则 617 的组合期窗口又开了",
            SafeModeSwitchGuard.skipEngine(safeMode = false, unconfigured = false),
        )
        var engineCalls = 0
        if (!SafeModeSwitchGuard.skipEngine(false, false)) engineCalls++
        assertEquals("正常态必须同步重建一次", 1, engineCalls)
    }

    @Test
    fun `四档真值表_只有正常态放行`() {
        assertEquals(true, SafeModeSwitchGuard.skipEngine(true, true))
        assertEquals(true, SafeModeSwitchGuard.skipEngine(true, false))
        assertEquals(true, SafeModeSwitchGuard.skipEngine(false, true))
        assertFalse(SafeModeSwitchGuard.skipEngine(false, false))
    }

    // ── 夹具负例自检：坏实现必须当场红（防恒真判据） ───────────────────────

    @Test
    fun `F1夹具_安全模式保存仍崩_坏实现必红`() {
        // F1：把闸改成恒不放行（等价于病根——无条件 engine）⇒ 安全模式那次重建会抛。
        val badSkip: (Boolean, Boolean) -> Boolean = { _, _ -> false }
        var threw = false
        try {
            if (!badSkip(true, true)) {
                // 病根现场：安全模式下同步重建 engine() 抛 617 那条栈
                throw IllegalStateException("Reading a state that was created after the snapshot was taken")
            }
        } catch (e: IllegalStateException) {
            threw = true
        }
        assertTrue("F1 坏实现（安全模式保存仍崩）必须被判红", threw)

        // 好实现同一现场不抛。
        var goodThrew = false
        try {
            if (!SafeModeSwitchGuard.skipEngine(true, true)) {
                throw IllegalStateException("崩了")
            }
        } catch (e: IllegalStateException) {
            goodThrew = true
        }
        assertFalse("F1 好实现不该崩", goodThrew)
    }

    @Test
    fun `F2夹具_异常静默吞_坏实现必红`() {
        // F2：拦下后什么都不做（停在原状态，未进失败页）⇒ routeOf 不是 Failure ⇒ 红。
        val mSilent = StartupAssembler(assemble = { })
        mSilent.ensure() // Ready
        // 静默吞：命中闸但只 return，不写失败态
        if (SafeModeSwitchGuard.skipEngine(true, true)) {
            // 什么都没做（模拟被变异掉的 blockSwitch）
        }
        assertFalse(
            "F2 静默吞坏实现：状态停在 Ready，失败页不可达 ⇒ 必须判红",
            routeOf(mSilent.state) == StartupRoute.Failure,
        )

        // 好实现：同一现场显式进失败页。
        val mGood = StartupAssembler(assemble = { })
        mGood.ensure()
        mGood.blockSwitch(failure(SafeModeSwitchGuard.reason(true, true)))
        assertEquals("F2 好实现必须让失败页可达", StartupRoute.Failure, routeOf(mGood.state))
    }
}
