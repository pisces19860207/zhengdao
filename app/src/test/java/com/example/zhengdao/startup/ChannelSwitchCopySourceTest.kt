// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.startup

import com.example.zhengdao.CodeText
import com.example.zhengdao.GateBodies
import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1259 · 源码门禁（R2 保存顺序 / R3 guard 零改动 / R4 无自动重试 / R1 消费端接线）。
 *
 * 为什么是源码门禁：行为用例只能证明「文案函数返回对」，证明不了「生产真的用它」、
 * 「save 还在判定之前」、「guard 文件一个字没动」。读真源码、按括号配平切函数体
 * （[GateBodies] 已配平参数表），token 一律在 [CodeText.codeOnly] 空间定位，
 * 免得注释里的 token 抢先命中（1245 报告踩过这个坑）。
 *
 * 工作树 CRLF、库存 LF ⇒ 变异正则换行一律 \\r?\\n，否则变异根本没发生、假红。
 */
class ChannelSwitchCopySourceTest {

    private val runtimeSrc: String by lazy {
        SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/BaopuRuntime.kt").readText()
    }
    private val gateSrc: String by lazy {
        SrcRoots.find("app/src/main/java/com/example/zhengdao/startup/StartupGate.kt").readText()
    }
    private val guardSrc: String by lazy {
        SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/SafeModeSwitchGuard.kt").readText()
    }
    private val copySrc: String by lazy {
        SrcRoots.find("app/src/main/java/com/example/zhengdao/startup/ChannelSwitchCopy.kt").readText()
    }
    private val uiSrc: String by lazy {
        SrcRoots.find("app/src/main/java/com/example/zhengdao/ui/startup/StartupRoot.kt").readText()
    }

    private fun switchBody(src: String): String? =
        GateBodies.functionBody(src, "fun switchChannel(")?.let { CodeText.codeOnly(it) }

    private fun reportBody(src: String): String? =
        GateBodies.functionBody(src, "fun reportSwitchBlocked(")?.let { CodeText.codeOnly(it) }

    /** R2 本体：save 调用的下标 < 前置判定的下标（两行都在函数体里）。 */
    private fun savePrecedesGuard(src: String): Boolean {
        val b = switchBody(src) ?: return false
        val save = b.indexOf("ProviderPrefs.save(")
        val guard = b.indexOf("SafeModeSwitchGuard.skipEngine(")
        return save >= 0 && guard >= 0 && save < guard
    }

    /** R4 本体：reportSwitchBlocked 体里没有任何自动装配（retry/ensure/engine 调用）。 */
    private fun noAutoAssembly(src: String): Boolean {
        val b = reportBody(src) ?: return false
        return !b.contains("retry(") && !b.contains("ensure(") &&
            !b.contains("engine(") && !b.contains("runOnce(")
    }

    /** R1 接线本体：消费端用 ChannelSwitchCopy.message 包 reason，且没把裸 reason 塞给异常。 */
    private fun noticeWired(src: String): Boolean {
        val b = reportBody(src) ?: return false
        return b.contains("ChannelSwitchCopy.message(") &&
            !b.contains("ChannelSwitchBlocked(reason)")
    }

    // ── R2：保存顺序未变 ────────────────────────────────────────────────

    @Test
    fun `R2_switchChannel里save仍在判定之前`() {
        assertNotNull("switchChannel 定位不到", switchBody(runtimeSrc))
        assertTrue(
            "1259 只改文案：ProviderPrefs.save() 必须仍在 SafeModeSwitchGuard.skipEngine() 之前",
            savePrecedesGuard(runtimeSrc),
        )
    }

    @Test
    fun `F2夹具_把save挪到判定之后必红`() {
        // F2：把 save 那一行从判定前挪到判定后（等价于「配置没落盘就先判」）。
        // 纯字符串变异（不依赖正则转义）：把 save 行整体移到 if{...return} 块之后。
        val saveLine = "        ProviderPrefs.save(appCtx, channelId, apiKey, baseUrl, model, protocol)"
        val anchor = "            return" + System.lineSeparator() + "        }"
        val bad = runtimeSrc.replace(saveLine + System.lineSeparator(), "")
            .replace(anchor, anchor + System.lineSeparator() + saveLine)
        assertFalse("F2：save 挪到判定后必须被 R2 判红", savePrecedesGuard(bad))
        assertTrue("正常源码必须过 R2", savePrecedesGuard(runtimeSrc))
    }

    // ── R3：SafeModeSwitchGuard 零改动 ──────────────────────────────────

    @Test
    fun `R3_guard三分支原文逐字在`() {
        assertTrue("安全模式且通道未配置那一支原文不许动", guardSrc.contains("安全模式且通道未配置：换通道未生效"))
        assertTrue("仅安全模式那一支原文不许动", guardSrc.contains("安全模式下不允许换通道"))
        assertTrue("仅未配置那一支原文不许动", guardSrc.contains("通道未配置：换通道未生效"))
        // guard 里不许出现 1259 新文案（证明改动全在消费端，没回流到 guard）。
        assertFalse("SafeModeSwitchGuard 不许出现三句新文案", guardSrc.contains("配置已保存"))
    }

    @Test
    fun `R3负例_改一句guard原文必红`() {
        val bad = guardSrc.replace("安全模式且通道未配置：换通道未生效", "安全模式且通道未配置：已改")
        assertFalse("改 guard 原文必须被 R3 判红", bad.contains("安全模式且通道未配置：换通道未生效"))
        assertTrue("正常 guard 必须含原文", guardSrc.contains("安全模式且通道未配置：换通道未生效"))
    }

    // ── R4：无自动重试 ──────────────────────────────────────────────────

    @Test
    fun `R4_被拦时不自动装配不自动重试`() {
        assertNotNull("reportSwitchBlocked 定位不到", reportBody(gateSrc))
        assertTrue(
            "R4：reportSwitchBlocked 只展示三句，不许调 retry/ensure/engine/runOnce",
            noAutoAssembly(gateSrc),
        )
    }

    @Test
    fun `R4负例_塞一个自动重试必红`() {
        val bad = gateSrc.replace(
            "        machine.blockSwitch(failure)",
            "        machine.blockSwitch(failure)\n        machine.retry()",
        )
        assertFalse("塞了 machine.retry() 必须被 R4 判红", noAutoAssembly(bad))
        assertTrue("正常源码必须过 R4", noAutoAssembly(gateSrc))
    }

    // ── R1 接线：生产真的用三句 ─────────────────────────────────────────

    @Test
    fun `R1_消费端已接三句且没把裸reason塞进异常`() {
        assertTrue("reportSwitchBlocked 必须用 ChannelSwitchCopy.message 包文案", noticeWired(gateSrc))
    }

    @Test
    fun `R1负例_把三句换回裸reason必红`() {
        val bad = gateSrc.replace(
            "ChannelSwitchBlocked(notice)",
            "ChannelSwitchBlocked(reason)",
        )
        assertFalse("退回裸 reason 必须被 R1 接线判红", noticeWired(bad))
        assertTrue("正常源码必须过 R1 接线", noticeWired(gateSrc))
    }

    @Test
    fun `R1_文案函数三句锚点逐字在`() {
        assertTrue(copySrc.contains("ANCHOR_SAVED"))
        assertTrue(copySrc.contains("ANCHOR_REASON"))
        assertTrue(copySrc.contains("ANCHOR_NEXT"))
    }

    @Test
    fun `R1_失败页放宽maxLines以保三句不被截断`() {
        // 5 行会截掉换行后的第三句 ⇒ 三句缺一句。放宽到 ≥ 8 才保得住。
        val body = CodeText.codeOnly(uiSrc)
        val m = Regex("maxLines\\s*=\\s*(\\d+)").find(body)
        assertNotNull("FailureReasonCard 的 maxLines 找不到", m)
        val n = m!!.groupValues[1].toInt()
        assertTrue("maxLines=$n 太小，三句会被截断（至少要 ≥8）", n >= 8)
    }

    @Test
    fun `自证_假marker定位不到_防恒真`() {
        assertTrue(
            "假 marker 必须定位不到（返回 null），否则 functionBody 恒真",
            switchBody(runtimeSrc.replace("fun switchChannel(", "fun switchChannelX(")) == null,
        )
    }
}
