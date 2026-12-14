// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百四十一批 · 三条尾巴的**源码闸**（R1–R7 在薄壳的落点）。
// 沿用仓内源码闸惯例：每个判别器先喂故意违规的坏样本自证咬得住，再对真源码断言干净；
// 剥注释避免 KDoc 里的说明文字算成命中（「判据不许咬自己」）。
package com.example.zhengdao.baopu

import com.example.zhengdao.ContentAnchor
import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderKeySaveTailGateTest {

    private fun stripComments(src: String): String = src
        .replace(Regex("(?s)/\\*.*?\\*/"), "")
        .lines()
        .filterNot { it.trimStart().startsWith("//") || it.trimStart().startsWith("*") }
        .joinToString("\n")

    private val prefs by lazy { stripComments(SrcRoots.find("src/main/java/com/example/zhengdao/baopu/ProviderPrefs.kt").readText()) }
    private val tail by lazy { stripComments(SrcRoots.find("src/main/java/com/example/zhengdao/baopu/ProviderKeySaveTail.kt").readText()) }
    private val safe by lazy { stripComments(SrcRoots.find("src/main/java/com/example/zhengdao/baopu/ProviderKeyMigrateSafe.kt").readText()) }
    private val app by lazy { stripComments(SrcRoots.find("src/main/java/com/example/zhengdao/ZhengdaoApp.kt").readText()) }

    /** 取某函数体（到下一个同缩进 fun / 文件尾）；找不到声明直接抛，不许静默放行。 */
    private fun bodyOf(src: String, decl: String): String {
        val at = src.indexOf(decl)
        require(at >= 0) { "找不到声明：$decl" }
        val tail = src.substring(at + decl.length)
        val m = Regex("""\n {4}(?:@\w+\s+)*(?:(?:private|internal|public|protected|override|suspend|inline)\s+)*fun """).find(tail)
        return if (m == null) tail else tail.substring(0, m.range.first)
    }

    // ── R1：明文删除有同步确认（commitRemove，不是 p.edit{remove}） ────────────

    /** 判别器：saveKeyPool 函数体里还有没有 p.edit{remove(明文格)} 形态。 */
    private fun applyPlainErase(body: String): List<String> = body.lines().filter {
        it.contains("remove(keyOf(id))") || it.contains("remove(keysOf(id))")
    }

    @Test
    fun R1_判别器咬得住apply抹明文() {
        val bad = "p.edit {\n putInt(cursorOf(id), 0)\n remove(keyOf(id))\n remove(keysOf(id))\n}"
        assertTrue("p.edit{remove} 抹明文变异必须被咬住", applyPlainErase(bad).isNotEmpty())
        assertTrue("真实 saveKeyPool 里不许有 p.edit{remove} 抹明文", applyPlainErase(bodyOf(prefs, "fun saveKeyPool(")).isEmpty())
    }

    @Test
    fun R1_明文两格各自commitRemove确认() {
        val body = bodyOf(prefs, "fun saveKeyPool(")
        assertTrue("密文仍走 commitPut（1329 锚点不许破）", body.contains("commitPut(context, SECURE_FILE, keysOf(id), blob)"))
        assertTrue("老格明文同步抹", body.contains("commitRemove(context, FILE, keyOf(id))"))
        assertTrue("池格明文同步抹", body.contains("commitRemove(context, FILE, keysOf(id))"))
        assertTrue("两格确认交给内核分别记", body.contains("lastKeySaveOutcome = ProviderKeySaveTail.outcome(stored, legacyClear, poolClear)"))
        // 1341：密文这一件也必须是**读回来的布尔**，不许写成字面 true——
        // 否则「密文没落盘」这一档永远出不来，上一次的全落定就成了这一次的读数。
        assertTrue("密文确认来自 commitPut 的返回值", body.contains("val stored = commitPut("))
        assertTrue("密文没存也要留回执", body.contains("lastKeySaveOutcome = ProviderKeySaveTail.outcome(stored, false, false)"))
        assertFalse("存失败不许当成功（字面 true 即假回执）", body.contains("ProviderKeySaveTail.outcome(true,"))
        assertTrue("游标 putInt 锚点保留", body.contains("putInt(cursorOf(id), if (kept.isEmpty()) 0 else cursor.mod(kept.size))"))
    }

    // ── R2：失败与成功分开记 ────────────────────────────────────────────────

    @Test
    fun R2_内核分别记三档() {
        assertTrue("内核必须有分别记判据", tail.contains("fun notes(o: KeySaveOutcome): List<SaveNote>"))
        assertTrue("密文单列", tail.contains("SaveNote.CIPHER_SAVED"))
        assertTrue("明文未确认单列", tail.contains("SaveNote.PLAINTEXT_UNCONFIRMED"))
        assertTrue("全落定单列", tail.contains("SaveNote.FULLY_SETTLED"))
        assertTrue("两格都确认才算明文已清", tail.contains("KeySaveOutcome(cipherCommitted, legacyClear && poolClear)"))
        // 坏形态：把两件事合并成一个 bool（去掉 &&）必须被这条锚点咬住。
        assertFalse("不许把两格确认合并成 legacyClear 一个", tail.contains("KeySaveOutcome(cipherCommitted, legacyClear)"))
    }

    // ── R3：四个方法读改写在锁内 ─────────────────────────────────────────────

    private val four = listOf("addKey", "removeKey", "setKeyDisabled", "rotateAfterFailure")

    @Test
    fun R3_四个方法读改写全程同一把锁() {
        assertEquals("KEY_LOCK 只定义一次", 1, prefs.split("private val KEY_LOCK = Any()").size - 1)
        assertTrue("KEY_LOCK 唯一", prefs.contains("private val KEY_LOCK = Any()") && !prefs.contains("KEY_LOCK2"))
        for (fn in four) {
            val decl = when (fn) {
                "addKey" -> "fun addKey("
                "removeKey" -> "fun removeKey("
                "setKeyDisabled" -> "fun setKeyDisabled("
                else -> "fun rotateAfterFailure("
            }
            val at = prefs.indexOf(decl)
            assertTrue("$fn 必须存在", at >= 0)
            // 方法签名行必须 = synchronized(KEY_LOCK) {，读与写都在同一把锁的块内。
            val sigLine = prefs.substring(at).lines().first()
            assertTrue("$fn 读改写必须整体进锁：$sigLine", sigLine.contains("= synchronized(KEY_LOCK) {"))
            val body = bodyOf(prefs, decl)
            assertTrue("$fn 读在锁内", body.contains("read") || body.contains("readKeySlot"))
            assertTrue("$fn 写到锁内 saveKeyPool", body.contains("saveKeyPool("))
            // 坏形态：读在锁外（方法体开头直接 keyPoolRead 而不是进锁）必须能区分——
            // 签名锚点已在上面咬住，这里再确认 return 都用 label（synchronized lambda 内 return 必须带 label）。
            assertFalse("$fn 不许有裸 return（synchronized 内须 label）", Regex("""\n\s+return (false|true|KeyRotation\.)""").containsMatchIn(body))
        }
    }

    @Test
    fun R3_判别器咬得住读在锁外的坏签名() {
        val badSig = "    fun addKey(context: Context, id: String, key: String): Boolean {"
        val goodSig = prefs.substring(prefs.indexOf("fun addKey(")).lines().first()
        assertFalse("坏签名不含进锁", badSig.contains("= synchronized(KEY_LOCK) {"))
        assertTrue("真签名含进锁", goodSig.contains("= synchronized(KEY_LOCK) {"))
    }

    @Test
    fun R3_同病的第五处save也在锁内() {
        // save() 也是「读池→算新池→写池」（设置页「启用此通道」的落点）；只锁四个写口、
        // 让 save 与 addKey 并行读同一份旧池，丢写窗口一样存在。同病同修，写进判据。
        assertTrue("save 读池到写池整段进同一把锁", prefs.contains("): Unit = synchronized(KEY_LOCK) {"))
    }

    // ── R5：账本失败入报告 ──────────────────────────────────────────────────

    @Test
    fun R5_账本两处检查并进报告() {
        val body = bodyOf(prefs, "internal fun migrateAllPlaintextKeys(")
        assertTrue("开跑账本拿确认", body.contains("val startCommitted = commitPut(context, SECURE_FILE, KeyMigrateLedger.KEY, ledger.encode())"))
        assertTrue("收尾账本拿确认", body.contains("val finishCommitted = commitPut(context, SECURE_FILE, KeyMigrateLedger.KEY, ProviderKeyMigrateSafe.ledgerFinish(ledger).encode())"))
        assertTrue("报告带出账本确认", body.contains("ProviderKeySaveTail.ledgerCommitted(startCommitted, finishCommitted)"))
        assertTrue("报告结构有账本字段", safe.contains("val ledgerCommitted: Boolean = true"))
        assertTrue("日志把账本未落成说出来", app.contains("｜账本未落成"))
        // 既有 R5 锚点不许破。
        assertTrue(app.contains("report.tally.migrated") && app.contains("report.tally.failed"))
        assertTrue(app.contains("f.slot") && app.contains("f.kind"))
    }

    // ── R6：不改 1304 加密 ──────────────────────────────────────────────────

    @Test
    fun R6_加密实现锚点唯一未动() {
        val cipher = SrcRoots.find("src/main/java/com/example/zhengdao/baopu/ProviderKeyCipher.kt").readText()
        for (anchor in listOf(
            "private const val ALIAS = \"zhengdao_provider_key_v1\"",
            "KeyStore.getInstance(ANDROID_KEYSTORE)",
            "AES/GCM/NoPadding",
            "setRandomizedEncryptionRequired(true)",
        )) {
            assertTrue("加密锚点唯一：$anchor", ContentAnchor.violations(cipher, anchor).isEmpty())
        }
    }

    // ── R7：硬规七——新内核顶层声明全 internal，公开面零变化 ──────────────────

    @Test
    fun R7_新内核顶层声明全internal() {
        val decl = Regex("""^(?:(internal|public|private) )?(object|class|data class|enum class|interface|sealed interface|value class) \w+""")
        val top = tail.lines().mapNotNull { decl.find(it)?.let { m -> m.groupValues[1] to it } }
        assertTrue("新内核有顶层声明", top.isNotEmpty())
        assertTrue("顶层声明必须全 internal", top.all { (vis, _) -> vis == "internal" })
        // @Volatile internal var 不算公开面；确认它是 internal。
        assertTrue(prefs.contains("internal var lastKeySaveOutcome"))
    }
}
