// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 978 批 · 批 B（Context 预算）行为测试：#9 环境基线 + #13 追加面仲裁。
package com.example.zhengdao.baopu.harness

import com.example.zhengdao.baopu.kernel.BaopuKernel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class HarnessContextTest {

    // ── #9 环境基线 ───────────────────────────────────────────────────

    @Test
    fun `环境基线上限来自kernel`() {
        assertEquals(BaopuKernel.Harness.ENV_BASELINE_MAX_CHARS, EnvBaseline.MAX_CHARS)
        assertEquals(80, EnvBaseline.MAX_CHARS)
    }

    @Test
    fun `环境基线含时间工作区模型_且不超过N字`() {
        val now = java.time.LocalDateTime.of(2026, 11, 30, 22, 30)
            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val line = EnvBaseline.render(
            EnvBaselineInput(now, workspacePath = "/ws/证道", model = "gemini", providerId = "goog"),
        )
        assertTrue("应含时间", line!!.contains("时间 2026-11-30 22:30"))
        assertTrue("应含工作区", line.contains("工作区 /ws/证道"))
        assertTrue("应含模型", line.contains("模型 gemini"))
        assertTrue("应含通道", line.contains("通道 goog"))
        assertTrue("≤N 字", line.length <= EnvBaseline.MAX_CHARS)
    }

    @Test
    fun `环境基线缺时间不编_开关关返回null`() {
        val line = EnvBaseline.render(EnvBaselineInput(0L, workspacePath = "/ws"))
        assertTrue("缺时间不该编时间", line!!.contains("工作区") && !line.contains("时间"))
        assertNull("开关关 ⇒ 不拼这一行", EnvBaseline.render(EnvBaselineInput(1L), enabled = false))
        assertNull("四项全缺 ⇒ null", EnvBaseline.render(EnvBaselineInput(0L)))
    }

    // ── #13 追加面仲裁 ─────────────────────────────────────────────────

    @Test
    fun `追加预算来自kernel`() {
        assertEquals(BaopuKernel.Harness.APPEND_TOKEN_BUDGET, AppendArbiter.BUDGET)
        assertEquals(1_500, AppendArbiter.BUDGET)
    }

    @Test
    fun `预算内全留_超了谁多谁让`() {
        val notes = listOf(
            AppendNote("影响", "改了一个文件", priority = 5),
            AppendNote("经验", "上次同类：删目录", priority = 1),
            AppendNote("调解", "按保事实改写", priority = 3),
        )
        val small = { _: String -> 2 }
        val within = AppendArbiter.arbitrate(notes, small, budget = 100)
        assertEquals("WITHIN_BUDGET", within.verdict)
        assertEquals(3, within.kept.size)
        val tight = AppendArbiter.arbitrate(notes, small, budget = 4)
        assertEquals("ARBITRATED", tight.verdict)
        assertTrue("超预算要让掉至少一路", tight.yielded.isNotEmpty())
        // 注顺序在 kept 里保持原序
        assertEquals(notes.filter { it.text in tight.kept }.map { it.text }, tight.kept)
    }

    @Test
    fun `缺token尺子absent_不按0放行_F4红例`() {
        val notes = listOf(AppendNote("影响", "x"), AppendNote("经验", "y"))
        val absent = AppendArbiter.arbitrate(notes, null)
        assertEquals("缺尺子 ⇒ ABSENT 标签", true, absent.verdict.startsWith("ABSENT"))
        assertEquals("缺尺子 ⇒ 全留（不丢注）", 2, absent.kept.size)
        assertTrue("缺尺子 ⇒ 用量 -1（不是 0）", absent.usedTokens < 0)
    }

    @Test
    fun `仲裁开关可关`() {
        val notes = listOf(AppendNote("a", "x"), AppendNote("b", "y"))
        val off = AppendArbiter.arbitrate(notes, { 9999 }, enabled = false, budget = 1)
        assertEquals("DISABLED", off.verdict)
        assertEquals(2, off.kept.size)
    }
}
