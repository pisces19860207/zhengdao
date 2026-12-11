// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百零四批 · 模型 Key 加密存储的**判据与夹具**（Context-free，JVM 直测）。
// 判据分两层：① [ProviderKeyMigration] 的档位纯函数；② 用内存假 cipher 跑「预置旧明文
// → 迁移 → 密文里无原文 / Key 仍可用」的 F1/F2 夹具。真 Keystore 实现见
// [ProviderKeyCipher]，在 JVM 上是 stub，本文件不 instantiate 它。
package com.example.zhengdao.baopu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class ProviderKeyMigrationTest {

    /** 内存假 cipher：base64 可逆、不碰 Android，只用来跑判据与往返。 */
    private class FakeCipher : ProviderKeyCipher {
        override fun encrypt(plain: String): String =
            "enc:" + Base64.getEncoder().encodeToString(plain.toByteArray(Charsets.UTF_8))

        override fun decrypt(blob: String): String {
            require(blob.startsWith("enc:")) { "不是本假件写的密文" }
            return String(Base64.getDecoder().decode(blob.removePrefix("enc:")), Charsets.UTF_8)
        }
    }

    /** 退化 cipher：原文直出——模拟「存法退回明文」的变异，F1 判据必须咬住它。 */
    private class IdentityCipher : ProviderKeyCipher {
        override fun encrypt(plain: String) = plain
        override fun decrypt(blob: String) = blob
    }

    /** 回读故意返回空——模拟「 migrate 后 Key 失效」的变异，F2 判据必须咬住它。 */
    private class AmnesiaCipher : ProviderKeyCipher {
        override fun encrypt(plain: String) = "enc:" + Base64.getEncoder().encodeToString(plain.toByteArray(Charsets.UTF_8))
        override fun decrypt(blob: String): String = ""
    }

    private val SENTINEL = "sk-FAKE-1304-NEVER-REAL"

    // ── 档位判据（喂坏例子，防恒真） ─────────────────────────────────────────

    @Test
    fun plan_密文解得开就用密文且抹残留() {
        val p = ProviderKeyMigration.plan("blob", "池子原文", "旧明文")
        assertEquals(ProviderKeyMigration.Step.USE_CIPHER, p.step)
        assertEquals("池子原文", p.plaintext)
    }

    @Test
    fun plan_无密文有旧明文走迁移() {
        val p = ProviderKeyMigration.plan(null, null, "旧明文")
        assertEquals(ProviderKeyMigration.Step.MIGRATE, p.step)
        assertEquals("旧明文", p.plaintext)
    }

    @Test
    fun plan_密文解不开且旧明文已无标UNRECOVERABLE() {
        // 正向：不能压成 ABSENT（那会把「Key 失效」伪装成「没存过」）。
        val p = ProviderKeyMigration.plan("坏blob", null, null)
        assertEquals(ProviderKeyMigration.Step.UNRECOVERABLE, p.step)
        assertNull(p.plaintext)
        // 负向：旧明文还在就仍可迁移（换机前的最后一根救命稻草）。
        assertEquals(
            ProviderKeyMigration.Step.MIGRATE,
            ProviderKeyMigration.plan("坏blob", null, "旧明文").step,
        )
    }

    @Test
    fun plan_两边都空才是ABSENT() {
        assertEquals(ProviderKeyMigration.Step.ABSENT, ProviderKeyMigration.plan(null, null, null).step)
        assertEquals(ProviderKeyMigration.Step.ABSENT, ProviderKeyMigration.plan(null, null, "").step)
    }

    @Test
    fun needsMigration_只有无密文且有旧明文为真() {
        assertTrue(ProviderKeyMigration.needsMigration(null, "旧明文"))
        assertFalse("密文已在场就不该重迁", ProviderKeyMigration.needsMigration("blob", "旧明文"))
        assertFalse("没旧明文就不该迁", ProviderKeyMigration.needsMigration(null, null))
        assertFalse(ProviderKeyMigration.needsMigration(null, ""))
    }

    @Test
    fun 抹明文判据_回读不一致必须拒绝() {
        assertTrue(ProviderKeyMigration.mayErasePlaintext(true, true))
        assertFalse("加密成功但回读不一致 ⇒ 旧明文必须留着", ProviderKeyMigration.mayErasePlaintext(true, false))
        assertFalse("没加密成功 ⇒ 旧明文必须留着", ProviderKeyMigration.mayErasePlaintext(false, true))
        assertFalse(ProviderKeyMigration.mayErasePlaintext(false, false))
    }

    // ── 迁移流程模拟（与 ProviderPrefs.readKeySlot 同构，真机薄壳不可 JVM 跑） ──

    private data class Migrated(val blob: String?, val legacyLeft: String?)

    /** 复刻 readKeySlot 的三步：加密→写→回读比对→按判据抹旧。 */
    private fun migrate(legacy: String?, cipher: ProviderKeyCipher): Migrated {
        if (legacy == null) return Migrated(null, null)
        val enc = runCatching { cipher.encrypt(legacy) }.getOrNull() ?: return Migrated(null, legacy)
        val back = runCatching { cipher.decrypt(enc) }.getOrNull()
        val erase = ProviderKeyMigration.mayErasePlaintext(true, back == legacy)
        return Migrated(enc, if (erase) null else legacy)
    }

    /** F1 判据：密文字串里搜不到 Key 原文（含 base64 解码前的整段）。 */
    private fun leakInCipher(blob: String?, plain: String): Boolean = blob?.contains(plain) == true

    /** F2 判据：迁移后那把 Key 仍能从密文里读出来（读不出原文／解出空串都算失效）。 */
    private fun keyStillReadable(m: Migrated, cipher: ProviderKeyCipher): String? =
        m.blob?.let { runCatching { cipher.decrypt(it) }.getOrNull() }?.takeIf { it.isNotEmpty() }

    @Test
    fun F1_迁移后密文里搜不到Key原文() {
        val encoded = KeyPool.encode(listOf(KeyPool.Entry(SENTINEL)))
        val m = migrate(encoded, FakeCipher())
        assertNotNull("密文必须落盘", m.blob)
        assertFalse("shared_prefs 里不许搜到 Key 原文", leakInCipher(m.blob, SENTINEL))
        assertNull("迁移成功后旧明文必须抹掉", m.legacyLeft)
    }

    @Test
    fun F1_退化成明文时判据必须咬住() {
        // 夹具：用 IdentityCipher 模拟「没加密、直接写原文」的坏实现 ⇒ 判据必红。
        val encoded = KeyPool.encode(listOf(KeyPool.Entry(SENTINEL)))
        val m = migrate(encoded, IdentityCipher())
        assertTrue("退化成明文的变异必须被 F1 判据咬住", leakInCipher(m.blob, SENTINEL))
    }

    @Test
    fun F2_迁移后Key仍可用() {
        val encoded = KeyPool.encode(listOf(KeyPool.Entry(SENTINEL)))
        val cipher = FakeCipher()
        val m = migrate(encoded, cipher)
        val raw = keyStillReadable(m, cipher)
        assertNotNull("迁移后 Key 必须读得出来", raw)
        val entries = KeyPool.read(raw).entriesOrEmpty()
        assertEquals("迁移不能丢 Key", SENTINEL, entries.single().key)
    }

    @Test
    fun F2_迁移后Key失效时判据必须咬住() {
        // 夹具：AmnesiaCipher 回读永远空 ⇒ mayErase 拒绝抹旧 ⇒ 旧明文还在，Key 仍可用；
        // 但如果有人把 mayErase 判据撤掉（写死 true），旧明文被抹、密文又解不开 ⇒ Key 真丢。
        val encoded = KeyPool.encode(listOf(KeyPool.Entry(SENTINEL)))
        val cipher = AmnesiaCipher()
        val enc = cipher.encrypt(encoded)
        val badErase = true // 变异：撤掉回读一致性判据
        val legacyLeft = if (badErase) null else encoded
        assertNull("变异形态下旧明文被抹", legacyLeft)
        assertNull("此时密文也读不出 ⇒ F2 判据必红", keyStillReadable(Migrated(enc, legacyLeft), cipher))
        // 反向钉住真实现：同样的 cipher，真判据不会抹旧。
        val good = migrate(encoded, cipher)
        assertNotNull("真判据下旧明文必须留着", good.legacyLeft)
        assertEquals("旧明文就是原池子，Key 没丢", encoded, good.legacyLeft)
    }

    // ── R1（返修核心）：扫全部 Key 格，不只「被读到的那个通道」 ──────────────────

    @Test
    fun R1_plaintextSlots扫全部Key格_不只看deepseek() {
        // 1306 实测：同一条 Key 存 user_keys_deepseek 与 user_keys_custom 两处。
        val keys = setOf(
            "user_keys_deepseek", "user_keys_custom",
            "user_key_cursor_deepseek", "user_key_cursor_custom",
            "user_model_deepseek", "channel_id", "custom_base_url", "custom_model",
        )
        assertEquals(
            "池子格 deepseek+custom 两处都必须选中；游标/模型/通道配置都不算",
            listOf("user_keys_custom", "user_keys_deepseek"),
            ProviderKeyMigration.plaintextSlots(keys),
        )
    }

    @Test
    fun R1_老格也选中_池子格与老格都在列() {
        val keys = setOf("user_keys_a", "user_key_a", "user_keys_b")
        assertEquals(
            "老格 user_key_* 与池子格 user_keys_* 都要迁",
            listOf("user_key_a", "user_keys_a", "user_keys_b"),
            ProviderKeyMigration.plaintextSlots(keys),
        )
    }

    @Test
    fun R1_负例_只迁deepseek的实现必须被咬住() {
        // 模拟 1304 被打回的那种「只看被读到的那个」的坏实现。
        fun badSlots(all: Set<String>) = all.filter { it.startsWith("user_keys_") && it.contains("deepseek") }
        val keys = setOf("user_keys_deepseek", "user_keys_custom")
        assertFalse("坏实现必须漏掉 custom（这正是 1304 的缺口）", "user_keys_custom" in badSlots(keys))
        assertTrue("真判据必须选中 custom", "user_keys_custom" in ProviderKeyMigration.plaintextSlots(keys))
    }

    @Test
    fun R1_游标与模型与通道配置不是Key格() {
        assertFalse("游标不是 Key", ProviderKeyMigration.isKeySlot("user_key_cursor_deepseek"))
        assertFalse("模型选择不是 Key", ProviderKeyMigration.isKeySlot("user_model_deepseek"))
        assertFalse("通道 id 不是 Key", ProviderKeyMigration.isKeySlot("channel_id"))
        assertFalse("自定义 base 不是 Key", ProviderKeyMigration.isKeySlot("custom_base_url"))
        assertTrue("池子格是 Key", ProviderKeyMigration.isKeySlot("user_keys_deepseek"))
        assertTrue("老格是 Key", ProviderKeyMigration.isKeySlot("user_key_deepseek"))
    }

    @Test
    fun 迁移幂等_密文在场时不动旧格也不重加密() {
        // plan 给 USE_CIPHER ⇒ readKeySlot 只清残留明文、不重写密文。
        val p = ProviderKeyMigration.plan("已有密文", "解出的池子", null)
        assertEquals(ProviderKeyMigration.Step.USE_CIPHER, p.step)
        assertFalse(ProviderKeyMigration.needsMigration("已有密文", "残留明文"))
    }
}
