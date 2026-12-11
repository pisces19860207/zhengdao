// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百零四批 · 模型 Key 加密存储的**源码门禁**（R1 新存法加密／R3 日志导出零 Key／
// R4 通道语义不变）。沿用仓内源码闸惯例：每个判别器先喂**故意违规样本**自证咬得住，
// 再对真源码断言干净（防恒真绿灯）。剥注释避免 KDoc 里的说明文字算成命中。
package com.example.zhengdao.baopu

import com.example.zhengdao.ContentAnchor
import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderKeySourceGateTest {

    private val prefs by lazy { SrcRoots.find("src/main/java/com/example/zhengdao/baopu/ProviderPrefs.kt").readText() }
    private val cipher by lazy { SrcRoots.find("src/main/java/com/example/zhengdao/baopu/ProviderKeyCipher.kt").readText() }
    private val migration by lazy { SrcRoots.find("src/main/java/com/example/zhengdao/baopu/ProviderKeyMigration.kt").readText() }
    private val backupShell by lazy { SrcRoots.find("src/main/java/com/example/zhengdao/backup/BackupShell.kt").readText() }
    private val backupRulesXml by lazy { SrcRoots.find("src/main/res/xml/backup_rules.xml").readText() }
    private val extractionXml by lazy { SrcRoots.find("src/main/res/xml/data_extraction_rules.xml").readText() }

    /** 剥注释（KDoc 里写「明文」「putString」是说明，不是代码）。Kotlin 块注释不嵌套时够用。 */
    private fun stripComments(src: String): String = src
        .replace(Regex("(?s)/\\*.*?\\*/"), "")
        .lines()
        .filterNot { it.trimStart().startsWith("//") || it.trimStart().startsWith("*") }
        .joinToString("\n")

    private val codePrefs by lazy { stripComments(prefs) }
    private val codeShell by lazy { stripComments(backupShell) }

    // 违规样本片段用拼接构造，免得本测试文件自身被别的全仓扫描器数进去（「判据不许咬自己」）。
    private val PLAIN_PUT = "put" + "String(keysOf(id), KeyPool.encode(kept))"

    // ── R1-a 明文写口判别器：原文池子被直接 putString 进明文文件 ──────────────

    private fun plainWrite(src: String): List<String> = src.lines().filter {
        it.contains("putString(") && (it.contains("keysOf(id)") || it.contains("keyOf(id)")) &&
            !it.contains("securePrefs") && it.contains("KeyPool.encode")
    }

    @Test
    fun R1_判别器咬得住明文写口() {
        assertTrue("明文写池变异必须被咬住", plainWrite("p.edit { $PLAIN_PUT }").isNotEmpty())
        assertTrue("真实源码里不许有明文写口", plainWrite(codePrefs).isEmpty())
    }

    // ── R1-b 密文文件存在且 Key 读写都经加密出口 ─────────────────────────────

    @Test
    fun R1_密文文件与安全出口都在场() {
        assertTrue("必须有独立密文文件名常量", codePrefs.contains("SECURE_FILE = \"zhengdao-baopu-key\""))
        assertTrue("必须有密文 prefs 出口", codePrefs.contains("securePrefs(context)"))
        // 两格 Key 的读取都必须经 readKeySlot（原文直读已被 R1-a 单独判掉）。
        assertEquals("storedKey + keyPoolRead + rotate 三处读取点都要走 readKeySlot", 3, readSlotLineCount(codePrefs))
        assertTrue("池子写口必须写密文 blob", codePrefs.contains("securePrefs(context).edit { putString(keysOf(id), blob) }"))
        assertTrue("写池子必须先加密", codePrefs.contains("cipher.encrypt(KeyPool.encode(kept))"))
    }

    /** 含 readKeySlot 调用的行数（每行两格调用，按行计才对应三个读取点）。 */
    private fun readSlotLineCount(src: String): Int = src.lines().count {
        it.contains("readKeySlot(context,") && !it.trimStart().startsWith("private fun")
    }

    @Test
    fun R1_加密实现是AndroidKeyStore的AES_GCM() {
        val c = stripComments(cipher)
        assertTrue("必须用 AndroidKeyStore", c.contains("KeyStore.getInstance(ANDROID_KEYSTORE)"))
        assertTrue("必须 AES-256", c.contains("setKeySize(256)"))
        assertTrue("必须 GCM", c.contains("AES/GCM/NoPadding"))
        assertTrue("必须随机 IV", c.contains("setRandomizedEncryptionRequired(true)"))
        assertTrue("必须与 MCP token 用不同别名（密钥隔离）", c.contains("zhengdao_provider_key_v1"))
        assertFalse("不许写死 IV", c.contains("GCMParameterSpec(TAG_BITS, ByteArray"))
    }

    @Test
    fun R1_迁移读回逐字一致才抹旧明文() {
        val m = stripComments(migration)
        assertTrue("抹旧明文必须过 mayErasePlaintext", codePrefs.contains("ProviderKeyMigration.mayErasePlaintext(true, back == plain)"))
        assertTrue("判据必须两个条件都真", m.contains("encryptOk && roundTripSame"))
        // 负例：判据不许被改成「或」（抹明文更松）。
        assertFalse("不许把两个条件放宽成或", m.contains("encryptOk || roundTripSame"))
    }

    // ── R1-c 两份备份规则都排除密文文件（云备份 + 近场迁移） ──────────────────

    @Test
    fun R1_备份规则三处都排除密文文件() {
        val name = "zhengdao-baopu-key.xml"
        assertEquals("backup_rules.xml 云备份排除", 1, countOf(backupRulesXml, name))
        // data_extraction_rules.xml：cloud-backup 与 device-transfer 各一处。
        assertEquals("data_extraction_rules.xml 云备份+近场各一处", 2, countOf(extractionXml, name))
    }

    private fun countOf(s: String, token: String): Int {
        var from = 0
        var n = 0
        while (true) {
            val at = s.indexOf(token, from)
            if (at < 0) break
            n++
            from = at + token.length
        }
        return n
    }

    // ── R3 日志/导出零 Key ──────────────────────────────────────────────────

    /** 判别器：设置导出的白名单里是否混进了存 Key 的 SP 文件。 */
    private fun exportWhitelistLeak(src: String): List<String> = listOf("zhengdao-baopu-provider", "zhengdao-baopu-key")
        .filter { src.contains(it) }

    @Test
    fun R3_判别器咬得住导出白名单混进Key文件() {
        val fake = "SETTING_FILES = listOf(\"zhengdao-baopu-provider\")"
        assertTrue("导出白名单混进 Key 文件必须被咬住", exportWhitelistLeak(fake).isNotEmpty())
        assertTrue("真实现白名单不含任何 Key 文件", exportWhitelistLeak(codeShell).isEmpty())
        // 白名单仍只含两个设置文件（没有偷偷加项）。
        assertTrue(codeShell.contains("AppPrefs.FILE_NAME"))
        assertTrue(codeShell.contains("zhengdao-appearance"))
    }

    @Test
    fun R3_加密与迁移层不碰日志设施() {
        for ((name, src) in listOf("ProviderKeyCipher" to stripComments(cipher), "ProviderKeyMigration" to stripComments(migration))) {
            assertFalse("$name 不许 import 日志", src.contains("RunLog") || src.contains("android.util.Log"))
            assertFalse("$name 不许 println", src.contains("println(") || src.contains("print("))
        }
        // ProviderPrefs 的 Key 路径也不许把 Key 内插进字符串（既有 401/1300 纪律）。
        val keyRegion = codePrefs
        assertFalse("Key 池层不许打日志", keyRegion.contains("RunLog.log") && keyRegion.contains("keyOf"))
    }

    // ── R4 通道配置语义不变 ─────────────────────────────────────────────────

    @Test
    fun R4_通道配置仍在原明文文件读写() {
        // 这些键是「通道配置」不是凭据，必须留在 zhengdao-baopu-provider（语义不变）。
        for (anchor in listOf(
            "private const val KEY_CHANNEL = \"channel_id\"",
            "private const val KEY_CUSTOM_BASE = \"custom_base_url\"",
            "private const val KEY_CUSTOM_MODEL = \"custom_model\"",
            "private const val KEY_CUSTOM_PROTOCOL = \"custom_protocol\"",
            "putInt(cursorOf(id), if (kept.isEmpty()) 0 else cursor.mod(kept.size))",
        )) {
            assertTrue("通道配置语义锚点丢失：$anchor", ContentAnchor.violations(codePrefs, anchor).isEmpty())
        }
        // resolve 的纯判据本体一字未动（通道解析语义）。
        assertTrue("resolve 仍在", codePrefs.contains("internal fun resolve("))
        assertTrue("protocolOf 仍在", codePrefs.contains("internal fun protocolOf("))
        assertTrue("routeCandidates 仍在", codePrefs.contains("internal fun routeCandidates("))
    }
}
