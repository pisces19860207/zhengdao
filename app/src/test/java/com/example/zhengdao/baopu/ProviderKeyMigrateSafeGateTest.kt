// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百二十九批 · Key 迁移安全改造的**源码闸**（R1–R5 在薄壳的落点）。
// 沿用仓内源码闸惯例：每个判别器先喂**故意违规样本**自证咬得住，再对真源码断言干净；
// 剥注释避免 KDoc 里的说明文字算成命中（「判据不许咬自己」）。
package com.example.zhengdao.baopu

import com.example.zhengdao.ContentAnchor
import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderKeyMigrateSafeGateTest {

    private fun stripComments(src: String): String = src
        .replace(Regex("(?s)/\\*.*?\\*/"), "")
        .lines()
        .filterNot { it.trimStart().startsWith("//") || it.trimStart().startsWith("*") }
        .joinToString("\n")

    private val prefs by lazy { stripComments(SrcRoots.find("src/main/java/com/example/zhengdao/baopu/ProviderPrefs.kt").readText()) }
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

    // ── R1 持久化确认（commit 而非 apply） ────────────────────────────────────

    private fun applyPattern(src: String): List<String> = src.lines().filter {
        it.contains("edit {") && it.contains("putString(") && it.contains("legacyKey")
    }

    @Test
    fun R1_判别器咬得住apply写密文() {
        assertTrue("apply 写密文变异必须被咬住", applyPattern("secure.edit { putString(legacyKey, enc) }").isNotEmpty())
        assertFalse("真源码里不许有 apply 写密文", applyPattern(prefs).isNotEmpty())
    }

    @Test
    fun R1_写口用commit拿布尔确认() {
        assertTrue("必须有 commit 确认 helper", prefs.contains("return editor.commit()") and prefs.contains("private fun commitOn("))
        assertTrue("commit helper 必须写值", prefs.contains("editor.putString(key, value)"))
        assertFalse("不许退回 KTX edit{}（apply 异步）", prefs.contains("sp.edit().putString(key, value).commit()"))
        assertTrue("迁移写密文必须走 commitPut", bodyOf(prefs, "private fun readKeySlot(").contains("commitPut(context, SECURE_FILE, legacyKey, enc)"))
        assertTrue("日常保存写密文必须走 commitPut", bodyOf(prefs, "fun saveKeyPool(").contains("commitPut(context, SECURE_FILE, keysOf(id), blob)"))
    }

    @Test
    fun R1_内核判据要求确认且逐字一致才抹() {
        assertTrue("内核必须有持久化确认判据", safe.contains("persist == KeyPersist.CONFIRMED && roundTripSame"))
        assertTrue("抹明文必须检查确认", prefs.contains("if (!committed) return@synchronized plain"))
    }

    // ── R2 顺序：确认之后才删明文 ────────────────────────────────────────────

    @Test
    fun R2_删明文在commit确认之后() {
        val body = bodyOf(prefs, "internal fun migrateAllPlaintextKeys(")
        val migrate = bodyOf(prefs, "private fun readKeySlot(")
        val commitAt = migrate.indexOf("commitPut(context, SECURE_FILE, legacyKey, enc)")
        // 两处 commitRemove：USE_CIPHER 与 MIGRATE。R2 只核 MIGRATE 分支（mayErase 之后那处）。
        val eraseAt = migrate.indexOf("commitRemove(context, FILE, legacyKey)", migrate.indexOf("mayErasePlaintext"))
        assertTrue("MIGRATE 分支必须既有 commit 又有抹明文", commitAt >= 0 && eraseAt >= 0)
        assertFalse("顺序判据：抹明文不许写在 commit 确认之前", eraseAt < commitAt)
        // 内核顺序判据在场（先喂坏例子）。
        assertTrue("坏序列必须先删后写被咬住", safe.contains("erase >= 0 && (confirm < 0 || erase < confirm)"))
    }

    // ── R3 迁移账本 ──────────────────────────────────────────────────────────

    @Test
    fun R3_账本读写在场且坏值不当完成() {
        assertTrue("账本键常量在场", safe.contains("const val KEY = \"zhengdao_key_migrate_ledger_v1\""))
        assertTrue("坏账本不标完成", safe.contains("if (parts.size != 4 || parts[0] != PREFIX) return null"))
        val body = bodyOf(prefs, "internal fun migrateAllPlaintextKeys(")
        assertTrue("开跑写 INCOMPLETE 账本", body.contains("ledgerStart(keyNames.size)") && body.contains("ledger.encode()"))
        assertTrue("收尾写 COMPLETE 账本", body.contains("ledgerFinish(ledger).encode()"))
        assertTrue("重启识别未完成", body.contains("ProviderKeyMigrateSafe.isIncomplete(ledgerRaw)"))
    }

    // ── R4 串行化 ────────────────────────────────────────────────────────────

    @Test
    fun R4_三条关键路径共用同一把锁() {
        assertTrue("必须定义唯一共用锁", prefs.contains("private val KEY_LOCK = Any()"))
        assertTrue("readKeySlot 进锁", bodyOf(prefs, "private fun readKeySlot(").let { it.contains("synchronized(KEY_LOCK)") || prefs.contains("readKeySlot(context: Context, legacyKey: String): String? = synchronized(KEY_LOCK)") })
        // 1348 返修：原断言钉死 `: Unit`——saveKeyPool 现按 1348① 返回 KeySaveOutcome 三态，
        // 改到现状，并补反向一条（不许退回 Unit），否则"标记丢了"与"真的返回三态"会同为绿。
        // 1348 返修：context 参数放宽为 Context?（R5 真 SP 故障注入在 JVM 可达；生产调用方仍传非空）。
        // 核心判据不变：返回三态 KeySaveOutcome、整段进 KEY_LOCK、不许退回 Unit。
        assertTrue("saveKeyPool 进锁且返回三态",
            Regex("""fun saveKeyPool\(context: Context\?, id: String, entries: List<KeyPool.Entry>, cursor: Int = 0\): KeySaveOutcome = synchronized\(KEY_LOCK\)""").containsMatchIn(prefs))
        assertFalse("1348①：saveKeyPool 不许退回 Unit",
            Regex("""fun saveKeyPool\([^)]*\): Unit = synchronized\(KEY_LOCK\)""").containsMatchIn(prefs))
        assertTrue("migrateAll 进锁", prefs.contains("internal fun migrateAllPlaintextKeys(context: Context): KeyMigrationReport = synchronized(KEY_LOCK)"))
        // 只有一把锁：不许出现第二把。
        assertFalse("不许有第二把锁", prefs.contains("KEY_LOCK2"))
    }

    // ── R5 返回计数且不记原文 ────────────────────────────────────────────────

    @Test
    fun R5_返回计数且失败不记原文() {
        assertTrue("migrateAll 返回报告", prefs.contains("): KeyMigrationReport = synchronized(KEY_LOCK)"))
        assertTrue("计数三档在场", safe.contains("var migrated: Int = 0, var skipped: Int = 0, var failed: Int = 0"))
        assertTrue("启动日志记计数", app.contains("report.tally.migrated") && app.contains("report.tally.failed"))
        assertTrue("失败明细只记 slot + 类型", app.contains("f.slot") && app.contains("f.kind"))
        // 日志里不许出现把 Key 原文拼进去的写法（KeyFail 只有 slot 名 + 枚举，绝无原文）。
        assertTrue("失败项结构只有两字段", safe.contains("data class KeyFail(val slot: String, val kind: KeyFailKind)"))
        // 启动调用形态锚点（既有 R1_启动时后台线程… 也钉它，保持一致）。
        assertTrue(app.contains("ProviderPrefs.migrateAllPlaintextKeys("))
    }

    // ── 硬规七相关：新内核全 internal，公开面零变化 ──────────────────────────

    @Test
    fun R9_内核顶层声明全internal() {
        val decl = Regex("""^(?:(internal|public|private) )?(object|class|data class|enum class|interface|sealed interface) \w+""")
        val topDecls = safe.lines().mapNotNull { decl.find(it)?.let { m -> m.groupValues[1] to it } }
        assertTrue("新内核有顶层声明", topDecls.isNotEmpty())
        assertTrue("顶层声明必须全 internal（公开面零变化）", topDecls.all { (vis, _) -> vis == "internal" })
    }

    @Test
    fun R9_不动加密实现的锚点仍唯一() {
        val anchor = "private const val ALIAS = \"zhengdao_provider_key_v1\""
        assertTrue("加密别名分工一字未动", ContentAnchor.violations(SrcRoots.find("src/main/java/com/example/zhengdao/baopu/ProviderKeyCipher.kt").readText(), anchor).isEmpty())
    }
}
