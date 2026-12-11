// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百零四批返修 · **首启全量迁移**的判据与夹具（Context-free，JVM 直测）。
//
// 1306 实测：同一条 Key 存在 user_keys_deepseek 与 user_keys_custom 两处。1304 的惰性迁移
// 只迁「被 readKeySlot 读到的那一个」⇒ 只用 deepseek 的用户，custom 的明文永远留着。
// 本文件用内存假 prefs 复刻「明文文件 / 密文文件」两文件语义 + [ProviderPrefs.migrateAllPlaintextKeys]
// 的扫描逻辑（真机薄壳不可 JVM 跑），证明：① 全部格都迁、② 通道配置不动、③ 迁移后 Key 逐字可用。
package com.example.zhengdao.baopu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class ProviderKeyMigrateAllTest {

    /** 内存假 cipher：base64 可逆、不碰 Android。 */
    private class FakeCipher : ProviderKeyCipher {
        override fun encrypt(plain: String): String =
            "enc:" + Base64.getEncoder().encodeToString(plain.toByteArray(Charsets.UTF_8))

        override fun decrypt(blob: String): String {
            require(blob.startsWith("enc:")) { "不是本假件写的密文" }
            return String(Base64.getDecoder().decode(blob.removePrefix("enc:")), Charsets.UTF_8)
        }
    }

    /** 内存假 prefs：plain＝明文文件（`zhengdao-baopu-provider`），secure＝密文文件（`zhengdao-baopu-key`）。 */
    private class FakePrefs {
        val plain = LinkedHashMap<String, String>()
        val secure = LinkedHashMap<String, String>()
    }

    /**
     * 复刻 `ProviderPrefs.migrateAllPlaintextKeys` ＋ `readKeySlot` 的迁移半段。
     * 与生产同构：plaintextSlots 扫全部键 → 逐格加密写密文 → 回读逐字一致才抹明文。
     */
    private fun migrateAll(p: FakePrefs, cipher: ProviderKeyCipher) {
        for (k in ProviderKeyMigration.plaintextSlots(p.plain.keys)) {
            val legacy = p.plain[k] ?: continue
            val enc = runCatching { cipher.encrypt(legacy) }.getOrNull() ?: continue
            p.secure[k] = enc
            val back = runCatching { cipher.decrypt(enc) }.getOrNull()
            if (ProviderKeyMigration.mayErasePlaintext(true, back == legacy)) p.plain.remove(k)
        }
    }

    private val SENTINEL = "sk-FAKE-1304-MIGRATE-ALL"

    // ── R1 迁移覆盖全部明文格（本单核心） ─────────────────────────────────────

    @Test
    fun R1_全部格迁移后明文文件零user_key键() {
        val p = FakePrefs()
        val encoded = KeyPool.encode(listOf(KeyPool.Entry(SENTINEL)))
        // 1306 现场：同一 Key 在 deepseek 与 custom 两处
        p.plain["user_keys_deepseek"] = encoded
        p.plain["user_keys_custom"] = encoded
        p.plain["user_key_cursor_deepseek"] = "0"
        p.plain["channel_id"] = "deepseek"
        migrateAll(p, FakeCipher())
        assertTrue(
            "明文文件里不许再有任何 user_key* 格（1306 的 grep -c 'sk-' 归零判据）",
            p.plain.keys.none { ProviderKeyMigration.isKeySlot(it) },
        )
        assertTrue(
            "游标与通道配置原样留着（只迁 Key，不改语义）",
            p.plain.containsKey("user_key_cursor_deepseek") && p.plain.containsKey("channel_id"),
        )
        assertEquals("两处都迁到密文文件", 2, p.secure.size)
    }

    @Test
    fun R1_老格与池子格同时存在时都迁() {
        val p = FakePrefs()
        p.plain["user_keys_deepseek"] = KeyPool.encode(listOf(KeyPool.Entry(SENTINEL)))
        p.plain["user_key_custom"] = SENTINEL // 老格式单 Key 格
        migrateAll(p, FakeCipher())
        assertTrue(p.plain.keys.none { ProviderKeyMigration.isKeySlot(it) })
        assertEquals(2, p.secure.size)
    }

    @Test
    fun R1_负例_惰性只迁被读到那个通道会漏custom() {
        val p = FakePrefs()
        val encoded = KeyPool.encode(listOf(KeyPool.Entry(SENTINEL)))
        p.plain["user_keys_deepseek"] = encoded
        p.plain["user_keys_custom"] = encoded
        // 复刻惰性迁移：只 readKeySlot(deepseek) 一次
        val cipher = FakeCipher()
        p.secure["user_keys_deepseek"] = cipher.encrypt(p.plain.remove("user_keys_deepseek")!!)
        assertTrue(
            "惰性迁移会漏 custom（这正是 1304 被打回的缺口）",
            p.plain.containsKey("user_keys_custom"),
        )
        // 全量迁移补上
        migrateAll(p, cipher)
        assertFalse("全量迁移后 custom 也不留明文", p.plain.containsKey("user_keys_custom"))
    }

    // ── R3 不丢 Key ──────────────────────────────────────────────────────────

    @Test
    fun R3_迁移后两个通道Key逐字相同且可用() {
        val p = FakePrefs()
        val encoded = KeyPool.encode(listOf(KeyPool.Entry(SENTINEL)))
        p.plain["user_keys_deepseek"] = encoded
        p.plain["user_keys_custom"] = encoded
        migrateAll(p, FakeCipher())
        val cipher = FakeCipher()
        for (id in listOf("deepseek", "custom")) {
            val raw = cipher.decrypt(p.secure["user_keys_$id"]!!)
            assertEquals(
                "$id 通道迁移后 Key 逐字不变",
                SENTINEL,
                KeyPool.read(raw).entriesOrEmpty().single().key,
            )
        }
    }

    @Test
    fun R3_加密失败保留明文不丢Key() {
        val broken = object : ProviderKeyCipher {
            override fun encrypt(plain: String): String = throw IllegalStateException("keystore 不可用")
            override fun decrypt(blob: String): String = throw IllegalStateException("nope")
        }
        val p = FakePrefs()
        val encoded = KeyPool.encode(listOf(KeyPool.Entry(SENTINEL)))
        p.plain["user_keys_deepseek"] = encoded
        p.plain["user_keys_custom"] = encoded
        migrateAll(p, broken)
        assertEquals("加密失败时两格明文都留着（不丢 Key）", 2, p.plain.size)
        assertTrue("密文文件一个字都没写", p.secure.isEmpty())
    }
}
