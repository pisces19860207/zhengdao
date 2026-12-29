// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百二十八批 · FAIL_CLOSED 提示可关闭但不解除闸 的判据（纯 JVM，零临时目录 ⇒ 607 水位不涨）。
//
// 逐条对应派工单判据：
//   R1 关闭弹窗不解除预算 FAIL_CLOSED（状态机测试 ＋ 真运行时行为测试）
//   R2 关闭后 SpendBudgetRuntime.guard 仍拒绝外发、账本/状态一字不动
//   R3 耗尽卡分支与 dismissCard 不回归；既有预算测试不改弱
//   R4 重新显示：同一段保持隐藏；host 重建 / 离开后重进 / 原因变化重新可见
//   源码门禁：onDismissRequest 与确认按钮只走 SpendBudgetFailClosedUi.dismiss，不碰运行时解除接口
package com.example.zhengdao.ui.baopu

import com.example.zhengdao.baopu.spend.SpendAction
import com.example.zhengdao.baopu.spend.SpendBudgetRuntime
import com.example.zhengdao.baopu.spend.SpendBudgetStatus
import com.example.zhengdao.baopu.spend.SpendBudgetStorage
import com.example.zhengdao.baopu.spend.SpendBudgetStore
import com.example.zhengdao.baopu.spend.SpendExhaustedCard
import com.example.zhengdao.baopu.spend.SpendLimitTier
import com.example.zhengdao.baopu.spend.SpendVerdict
import com.example.zhengdao.baopu.spend.SpendWeights
import java.io.File
import java.time.ZoneOffset
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpendBudgetFailClosedUiTest {

    private class MemoryStorage(var raw: String? = null) : SpendBudgetStorage {
        var writes = 0
        override fun read(): String? = raw
        override fun write(json: String) {
            writes++
            raw = json
        }
    }

    private val fixedNow = 1_767_000_000_000L

    private fun repoFile(rel: String): File = File(rel).let { if (it.exists()) it else File("app/$rel") }

    private fun weights(): SpendWeights =
        SpendWeights.parse(repoFile("src/main/assets/baopu/spend/weights.json").readText())

    private fun failClosed(reason: String): SpendBudgetStatus =
        SpendBudgetStatus(SpendBudgetStatus.State.FAIL_CLOSED, reason = reason)

    private fun sampleCard(): SpendExhaustedCard = SpendExhaustedCard(
        action = SpendAction.IMAGE_GENERATION,
        tier = SpendLimitTier.DAY,
        dailyUsed = 4,
        dailyLimit = 4,
        weeklyUsed = 4,
        weeklyLimit = 80,
        roundEstimate = 4,
        unitLabel = "单位",
        source = "夹具",
        asOf = "2026-12-29",
    )

    @After
    fun tearDown() {
        SpendBudgetRuntime.resetForTest()
    }

    // ── R1 / R2：关闭只是 UI 可见性，运行态与闸门一个字不动 ────────────────────

    @Test
    fun `关闭提示_只隐藏_仍FAIL_CLOSED_guard仍拒绝_账本与状态不动`() {
        val storage = MemoryStorage()
        val store = SpendBudgetStore(storage)
        store.record(SpendAction.VISION_DESCRIBE, 1, "已发", fixedNow)
        val rowsBefore = store.rows()
        val rawBefore = storage.raw
        val writesBefore = storage.writes

        SpendBudgetRuntime.installFailClosed("权重表 schema 不支持", store)
        val reason = "权重表 schema 不支持"
        var state = SpendBudgetFailClosedUi.observe(
            FailClosedPromptState(),
            SpendBudgetRuntime.status.value,
        )
        val status = SpendBudgetRuntime.status.value
        assertTrue("初始应显示 FAIL_CLOSED 原因", SpendBudgetFailClosedUi.shouldShow(null, status, state))
        assertTrue("提示文案带失败原因", status.line().contains(reason))

        state = SpendBudgetFailClosedUi.dismiss(state)
        assertFalse("关闭后提示隐藏", SpendBudgetFailClosedUi.shouldShow(null, status, state))
        assertFalse("UI 状态可见性为假", state.visible)

        assertEquals("运行态仍是 FAIL_CLOSED", SpendBudgetStatus.State.FAIL_CLOSED, SpendBudgetRuntime.status.value.state)
        assertEquals("失败原因不变", reason, SpendBudgetRuntime.status.value.reason)
        assertTrue("摘要仍明确拒绝", SpendBudgetRuntime.summaryLine()!!.contains("已拒绝外发"))
        val verdict = SpendBudgetRuntime.guard(SpendAction.IMAGE_GENERATION, 1)
        assertTrue("关闭后外发闸仍拒绝", verdict is SpendVerdict.FailClosed)
        assertEquals(reason, (verdict as SpendVerdict.FailClosed).reason)
        assertNull("FAIL_CLOSED 不产生预占/耗尽卡", SpendBudgetRuntime.card.value)
        assertEquals("账本一行不多", rowsBefore, store.rows())
        assertEquals("账本落盘内容不变", rawBefore, storage.raw)
        assertEquals("关闭/guard 都不写盘", writesBefore, storage.writes)
        assertEquals("运行态仍 FAIL_CLOSED（guard 后复核）", SpendBudgetStatus.State.FAIL_CLOSED, SpendBudgetRuntime.status.value.state)

        // 关闭后同一段再次推进（如再次 guard 触发状态刷新）仍保持隐藏
        state = SpendBudgetFailClosedUi.observe(state, SpendBudgetRuntime.status.value)
        assertFalse("同一 FAIL_CLOSED 段关闭后保持隐藏", SpendBudgetFailClosedUi.shouldShow(null, SpendBudgetRuntime.status.value, state))
    }

    // ── R4：重新显示条件 ──────────────────────────────────────────────────────

    @Test
    fun `同一段关闭后保持隐藏_重复观察不重弹`() {
        val status = failClosed("权重表 schema 不支持")
        var state = SpendBudgetFailClosedUi.observe(FailClosedPromptState(), status)
        state = SpendBudgetFailClosedUi.dismiss(state)
        assertEquals("同一段：已读", state, SpendBudgetFailClosedUi.observe(state, status))
        assertEquals("等值新实例仍同段", state, SpendBudgetFailClosedUi.observe(state, failClosed("权重表 schema 不支持")))
        assertFalse(SpendBudgetFailClosedUi.shouldShow(null, status, state))
    }

    @Test
    fun `离开FAIL_CLOSED再回到同原因_重新可见`() {
        val storage = MemoryStorage()
        val store = SpendBudgetStore(storage)
        SpendBudgetRuntime.installFailClosed("权重表 schema 不支持", store)
        var state = SpendBudgetFailClosedUi.observe(FailClosedPromptState(), SpendBudgetRuntime.status.value)
        state = SpendBudgetFailClosedUi.dismiss(state)
        assertFalse(SpendBudgetFailClosedUi.shouldShow(null, SpendBudgetRuntime.status.value, state))

        // 离开 FAIL_CLOSED：恢复安装 ⇒ ACTIVE（状态迁移本身来自运行时，而非关闭动作）
        SpendBudgetRuntime.install(store, weights(), now = { fixedNow }, zone = ZoneOffset.UTC)
        val activeStatus = SpendBudgetRuntime.status.value
        assertEquals(SpendBudgetStatus.State.ACTIVE, activeStatus.state)
        val afterLeave = SpendBudgetFailClosedUi.observe(state, activeStatus)
        assertEquals("离开态 UI 状态归零", FailClosedPromptState(), afterLeave)
        assertFalse(SpendBudgetFailClosedUi.shouldShow(null, activeStatus, afterLeave))

        // 又回到 FAIL_CLOSED（同原因）⇒ 必须重新看到原因
        SpendBudgetRuntime.installFailClosed("权重表 schema 不支持", store)
        val back = SpendBudgetFailClosedUi.observe(afterLeave, SpendBudgetRuntime.status.value)
        assertTrue("离开后重进必须重新可见", SpendBudgetFailClosedUi.shouldShow(null, SpendBudgetRuntime.status.value, back))
        assertTrue(back.visible)
    }

    @Test
    fun `失败原因变化_重新可见且显示新原因`() {
        SpendBudgetRuntime.installFailClosed("权重表 schema 不支持")
        var state = SpendBudgetFailClosedUi.observe(FailClosedPromptState(), SpendBudgetRuntime.status.value)
        state = SpendBudgetFailClosedUi.dismiss(state)
        assertFalse(SpendBudgetFailClosedUi.shouldShow(null, SpendBudgetRuntime.status.value, state))

        SpendBudgetRuntime.installFailClosed("权重表已过期")
        val status = SpendBudgetRuntime.status.value
        state = SpendBudgetFailClosedUi.observe(state, status)
        assertTrue("原因变化必须重新可见", SpendBudgetFailClosedUi.shouldShow(null, status, state))
        assertTrue("显示的是新原因", status.line().contains("权重表已过期"))
        assertEquals(SpendBudgetStatus.State.FAIL_CLOSED, SpendBudgetRuntime.status.value.state)
    }

    @Test
    fun `host重建_状态归零_重新可见`() {
        SpendBudgetRuntime.installFailClosed("权重表 schema 不支持")
        val status = SpendBudgetRuntime.status.value
        val dismissed = SpendBudgetFailClosedUi.dismiss(SpendBudgetFailClosedUi.observe(FailClosedPromptState(), status))
        assertFalse(SpendBudgetFailClosedUi.shouldShow(null, status, dismissed))

        // host 重建 ⇒ remember 状态丢失，按当前状态重新初始化
        val rebuilt = SpendBudgetFailClosedUi.observe(FailClosedPromptState(), status)
        assertTrue("重建后必须重新看到原因", SpendBudgetFailClosedUi.shouldShow(null, status, rebuilt))
        assertTrue(rebuilt.visible)
    }

    // ── R3：耗尽卡优先；dismissCard 行为不变 ──────────────────────────────────

    @Test
    fun `耗尽卡优先于FAIL_CLOSED提示_且dismissCard行为不变`() {
        val status = failClosed("权重表 schema 不支持")
        val visiblePrompt = SpendBudgetFailClosedUi.observe(FailClosedPromptState(), status)
        assertFalse(
            "card != null 时耗尽卡优先，不再弹 FAIL_CLOSED 提示",
            SpendBudgetFailClosedUi.shouldShow(sampleCard(), status, visiblePrompt),
        )

        val storage = MemoryStorage()
        val store = SpendBudgetStore(storage)
        val w = weights()
        store.setDailyLimit(4)
        store.setWeeklyLimit(80)
        store.record(SpendAction.IMAGE_GENERATION, w.weightOf(SpendAction.IMAGE_GENERATION), "已画一张", fixedNow)
        SpendBudgetRuntime.install(store, w, now = { fixedNow }, zone = ZoneOffset.UTC)
        val blocked = SpendBudgetRuntime.guard(SpendAction.IMAGE_GENERATION, 1)
        assertTrue("超预算 ⇒ Blocked", blocked is SpendVerdict.Blocked)
        assertNotNull("耗尽卡已出", SpendBudgetRuntime.card.value)
        assertEquals("预算已用尽", SpendBudgetRuntime.card.value?.title())

        SpendBudgetRuntime.dismissCard()
        assertNull("dismissCard 仍清掉耗尽卡", SpendBudgetRuntime.card.value)
        assertEquals("dismissCard 不动运行态", SpendBudgetStatus.State.ACTIVE, SpendBudgetRuntime.status.value.state)
    }

    // ── 源码门禁：两个回调只走 UI 关闭，不碰运行时解除接口 ─────────────────────

    private fun codeOnly(src: String): String =
        src.split("\n").joinToString("\n") { it.substringBefore("//") }
            .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")

    private fun failClosedBranch(src: String): String {
        val code = codeOnly(src)
        val marker = "else if (SpendBudgetFailClosedUi.shouldShow("
        val at = code.indexOf(marker)
        return if (at >= 0) code.substring(at) else ""
    }

    private fun cardBranch(src: String): String {
        val code = codeOnly(src)
        val marker = "if (current != null)"
        val end = code.indexOf("else if (SpendBudgetFailClosedUi.shouldShow(")
        return if (marker.isNotEmpty() && end > 0) code.substring(0, end) else ""
    }

    /** 返回违规清单；空清单 = 门禁通过。 */
    private fun failClosedGate(branch: String): List<String> {
        val problems = mutableListOf<String>()
        if (branch.isBlank()) return listOf("找不到 FAIL_CLOSED 分支")
        if (!branch.contains("onDismissRequest = dismissPrompt")) problems += "onDismissRequest 未走安全关闭 helper"
        if (!branch.contains("onClick = dismissPrompt")) problems += "确认按钮未走安全关闭 helper"
        if (!branch.contains("SpendBudgetFailClosedUi.dismiss(prompt)")) problems += "未调用 UI 关闭函数"
        if (!branch.contains("SpendBudgetFailClosedUi.shouldShow(")) problems += "缺少可见性判定"
        if (!branch.contains("外发预算不可用") || !branch.contains("知道了")) problems += "标题/确认文案被改"
        if (!branch.contains("status.line()")) problems += "未展示失败原因"
        listOf(
            "SpendBudgetRuntime",
            "installFailClosed",
            "resetForTest",
            "dismissCard",
            "setGateEnabled",
            "setDailyLimit",
            "setWeeklyLimit",
            ".record(",
            ".reserve(",
            ".release(",
            "State.ACTIVE",
            "恢复预算",
            "重置账本",
            "重试授权",
            "重试",
            "恢复外发",
        ).forEach { token ->
            if (branch.contains(token)) problems += "FAIL_CLOSED 分支出现禁止入口：$token"
        }
        return problems
    }

    @Test
    fun `源码门禁_FAIL_CLOSED两个回调只走UI关闭_不解除运行时闸`() {
        val src = repoFile("src/main/java/com/example/zhengdao/ui/baopu/SpendBudgetCard.kt").readText()
        val branch = failClosedBranch(src)
        assertTrue("应能定位 FAIL_CLOSED 分支", branch.isNotBlank())
        assertEquals("FAIL_CLOSED 分支禁止解除运行时闸", emptyList<String>(), failClosedGate(branch))

        // 耗尽卡分支原有两次 dismissCard 调用必须保留
        val card = cardBranch(src)
        assertEquals(
            "耗尽卡分支 onDismissRequest/确认都调 dismissCard",
            2,
            Regex("SpendBudgetRuntime\\.dismissCard\\(\\)").findAll(card).count(),
        )
        assertTrue("耗尽卡分支保留标题/正文", card.contains("current.title()") && card.contains("current.text()"))

        // 负例自检：门禁函数真能咬住空回调、重置运行时、安装回 Active、新增恢复按钮
        val emptyCallbacks = """
            else if (SpendBudgetFailClosedUi.shouldShow(current, status, prompt)) {
                AlertDialog(
                    onDismissRequest = {},
                    title = { Text("外发预算不可用") },
                    text = { Text(status.line()) },
                    confirmButton = { TextButton(onClick = {}) { Text("知道了") } },
                )
            }
        """.trimIndent()
        val emptyProblems = failClosedGate(emptyCallbacks)
        assertTrue("空回调必须被咬住", emptyProblems.any { it.contains("onDismissRequest") })
        assertTrue("空确认必须被咬住", emptyProblems.any { it.contains("确认按钮") })

        val resetOnClose = emptyCallbacks.replace("onDismissRequest = {}", "onDismissRequest = { SpendBudgetRuntime.resetForTest() }")
        assertTrue(
            "关闭回调调用 resetForTest 必须被咬住",
            failClosedGate(resetOnClose).any { it.contains("SpendBudgetRuntime") || it.contains("resetForTest") },
        )

        val installBack = emptyCallbacks.replace(
            "onDismissRequest = {}",
            """onDismissRequest = { SpendBudgetRuntime.installFailClosed("x") }""",
        )
        assertTrue(
            "关闭回调调用 installFailClosed 必须被咬住",
            failClosedGate(installBack).any { it.contains("SpendBudgetRuntime") || it.contains("installFailClosed") },
        )

        val retryButton = branch.replace("知道了", "重试授权")
        assertTrue(
            "新增恢复/重试按钮必须被咬住",
            failClosedGate(retryButton).any { it.contains("重试授权") },
        )
    }
}
