// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百四十八批 · R4 生产 UI 消费方的**源码闸**（F2：没有 UI 读结果 ⇒ 红）。
// 逐条核：UI 真读 lastKeySaveOutcome、write 口返回值由持久化决定、三态文案都接到界面、rotate 不交出未落盘的 Key。
// 沿用仓内源码闸惯例：剥注释避免 KDoc 里的说明算成命中。
package com.example.zhengdao.ui.baopu

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeySaveUiConsumerGateTest {

    private fun stripComments(src: String): String = src
        .replace(Regex("(?s)/\\*.*?\\*/"), "")
        .lines()
        .filterNot { it.trimStart().startsWith("//") || it.trimStart().startsWith("*") }
        .joinToString("\n")

    private val sheet by lazy {
        stripComments(SrcRoots.find("src/main/java/com/example/zhengdao/ui/baopu/BaopuChannelSheet.kt").readText())
    }
    private val prefs by lazy {
        stripComments(SrcRoots.find("src/main/java/com/example/zhengdao/baopu/ProviderPrefs.kt").readText())
    }
    private val runtime by lazy {
        stripComments(SrcRoots.find("src/main/java/com/example/zhengdao/baopu/BaopuRuntime.kt").readText())
    }
    private val tail by lazy {
        stripComments(SrcRoots.find("src/main/java/com/example/zhengdao/baopu/ProviderKeySaveTail.kt").readText())
    }

    /** 取某函数体（到下一个同缩进 fun / 文件尾）；找不到声明直接抛。 */
    private fun bodyOf(src: String, decl: String): String {
        val at = src.indexOf(decl)
        require(at >= 0) { "找不到声明：$decl" }
        val rest = src.substring(at + decl.length)
        val m = Regex("""\n {4}(?:@\w+\s+)*(?:(?:private|internal|public|protected|override|suspend|inline)\s+)*fun """).find(rest)
        return if (m == null) rest else rest.substring(0, m.range.first)
    }

    @Test
    fun R4_生产UI真读持久化回执() {
        // F2：把 UI 里那句 lastKeySaveOutcome 删掉 ⇒ 这条红。
        assertTrue("生产 UI 必须读 ProviderPrefs.lastKeySaveOutcome",
            sheet.contains("ProviderPrefs.lastKeySaveOutcome"))
        assertTrue("UI 必须把回执交给内核翻文案",
            sheet.contains("ProviderKeySaveTail.noticeOf(") || sheet.contains("ProviderKeySaveTail.tierOf("))
        assertTrue("三态枚举在 UI 被消费", sheet.contains("KeySaveTier."))
        // UI 真消费——不是测试文件在读：生产者那侧也确实写了回执。
        assertTrue("写回处确实落回执", prefs.contains("lastKeySaveOutcome = ProviderKeySaveTail.outcome("))
    }

    @Test
    fun R4_三态文案都接到界面() {
        for (tier in listOf("CIPHER_MISSING", "CIPHER_ONLY", "FULLY_SETTLED")) {
            assertTrue("UI 必须能显示 $tier 档文案", sheet.contains("KeySaveTier.$tier"))
        }
        assertTrue("UI 有专门显示回执的 Text", sheet.contains("keyStateMsg?.let"))
        // 失败态用报警色，另两态用次墨——肉眼可分（R6）。
        assertTrue("失败态用报警字色", sheet.contains("if (failed) zhengdaoErrorText()"))
        assertTrue("另两态用次墨", sheet.contains("MaterialTheme.colorScheme.onSurfaceVariant"))
    }

    @Test
    fun R2_三个写口返回值由持久化决定() {
        for (fn in listOf("fun addKey(", "fun removeKey(", "fun setKeyDisabled(")) {
            val body = bodyOf(prefs, fn)
            assertTrue("$fn 必须拿 saveKeyPool 的回执", body.contains("val outcome = saveKeyPool("))
            assertTrue("$fn 必须按 persisted 判返回",
                body.contains("if (!ProviderKeySaveTail.persisted(outcome)) return@synchronized false"))
        }
    }

    @Test
    fun R1_saveKeyPool返回三态且不再Unit() {
        assertTrue("签名返回 KeySaveOutcome 且进锁",
            Regex("""fun saveKeyPool\(context: Context\?, id: String, entries: List<KeyPool.Entry>, cursor: Int = 0\): KeySaveOutcome = synchronized\(KEY_LOCK\)""").containsMatchIn(prefs))
        assertFalse("不许退回 Unit",
            Regex("""fun saveKeyPool\([^)]*\): Unit = synchronized\(KEY_LOCK\)""").containsMatchIn(prefs))
        assertTrue("失败档也返回回执", bodyOf(prefs, "fun saveKeyPool(").contains("return@synchronized checkNotNull(lastKeySaveOutcome)"))
    }

    @Test
    fun R3_轮换失败态在运行时被消费() {
        assertTrue("runTime 必须识别 SaveFailed", runtime.contains("is ProviderPrefs.KeyRotation.SaveFailed -> rotation.notice"))
        assertTrue("saveKeyPool 写失败时给 SaveFailed",
            bodyOf(prefs, "fun rotateAfterFailure(").contains("KeyRotation.SaveFailed("))
        // 不许再有"无条件返回新 Key"的旧形态：Rotated 之前必须有 persisted 守卫。
        val body = bodyOf(prefs, "fun rotateAfterFailure(")
        val rotatedAt = body.indexOf("return@synchronized KeyRotation.Rotated")
        val guardAt = body.lastIndexOf("if (!ProviderKeySaveTail.persisted(saved))")
        assertTrue("Rotated 前必须有落盘守卫", rotatedAt > 0 && guardAt in 0 until rotatedAt)
    }

    @Test
    fun R7_内核三态顶层声明全internal() {
        // 剥注释后按顶层声明正则扫，全 internal（硬规七：公开面零变化）。
        val decl = Regex("""^(?:(internal|public|private) )?(object|class|data class|enum class|interface|sealed interface|value class) \w+""")
        val top = tail.lines().mapNotNull { decl.find(it)?.let { m -> m.groupValues[1] to it } }
        assertTrue("有新声明", top.isNotEmpty())
        assertTrue("顶层全 internal", top.all { (vis, _) -> vis == "internal" })
    }
}
