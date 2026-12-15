// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百四十八批 · Key 保存结果贯通到 UI 的**故障注入测试**（R2/R3/R5）。
// 与 ProviderKeySaveTailTest（纯 Context-free 计算器）的根本区别：这里把真 SP 接口实现
// （KeySaveSpFake，commit 返回值可控）塞进 ProviderPrefs 的注入缝，走**真链路**：
//   addKey/removeKey/setKeyDisabled/rotateAfterFailure → keyPoolRead → saveKeyPool
//   → commitPut → commitOn → editor.commit()
// 让"密文格 commit=false"在真链路上发生，断言写口返回 false / 不交出新 Key（F1/F3）。
// cipher 用可逆内存假件（不碰 AndroidKeyStore），真实现一字未动（边界）。
package com.example.zhengdao.baopu

import android.content.Context
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Base64

class ProviderKeySaveFlowTest {

    private val id = "deepseek"
    private val keysSlot = "user_keys_$id"
    private val legacySlot = "user_key_$id"
    private val cursorSlot = "user_key_cursor_$id"

    /** 可逆假 cipher：只搬字节，不碰加密实现；格式带前缀供 decrypt 识别。 */
    private val fakeCipher = object : ProviderKeyCipher {
        override fun encrypt(plain: String): String =
            "fake:" + Base64.getEncoder().encodeToString(plain.toByteArray(Charsets.UTF_8))
        override fun decrypt(blob: String): String {
            require(blob.startsWith("fake:")) { "不是本假件写的密文" }
            return String(Base64.getDecoder().decode(blob.removePrefix("fake:")), Charsets.UTF_8)
        }
    }

    /** 明文配置文件（非敏感格），永不注入失败；游标也在这里。 */
    private lateinit var plainSp: KeySaveSpFake
    /** 密文文件：密文格写在它里面，写入失败就注入到它。 */
    private lateinit var secureSp: KeySaveSpFake

    @Before
    fun setUp() {
        plainSp = KeySaveSpFake()
        secureSp = KeySaveSpFake()
        ProviderPrefs.sharedPrefsFactoryForTest = { _, file ->
            if (file == "zhengdao-baopu-key") secureSp else plainSp
        }
        ProviderPrefs.cipherForTest = fakeCipher
        ProviderPrefs.lastKeySaveOutcome = null
    }

    @After
    fun tearDown() {
        ProviderPrefs.sharedPrefsFactoryForTest = null
        ProviderPrefs.cipherForTest = null
        ProviderPrefs.lastKeySaveOutcome = null
    }

    // 注入缝按 file 名分发、完全不碰 Context 自身；写口的 context 已放宽为可空（生产调用方
    // 一律传非空，语义不变），故障注入即可在 JVM 上直接跑真链路，不实例化任何 android stub。
    private fun ctx(): Context? = null

    /** 预置一个两把 Key 的池（密文格写好，明文格留空），返回这两把原文。 */
    private fun seedPool(): Pair<String, String> {
        val a = "sk-flow-A"
        val b = "sk-flow-B"
        secureSp.putDirect(keysSlot, fakeCipher.encrypt(KeyPool.encode(listOf(KeyPool.Entry(a), KeyPool.Entry(b)))))
        return a to b
    }

    // ── R2 + F1：密文写失败 ⇒ 三个写口都返回 false ───────────────────────────

    @Test
    fun F1_密文写失败_addKey返回false且回执是密文未存() {
        // 预置一把，再加第二把；让密文格的 commit 失败。
        val (a, _) = seedPool()
        secureSp.commitLog.clear()
        // 用反射式替换：failKeys 是构造参数，这里换一个注入失败的新 secureSp 保留已写内容。
        val failing = KeySaveSpFake(failKeys = setOf(keysSlot))
        failing.putDirect(keysSlot, secureSp.getDirect(keysSlot)!!)
        secureSp = failing
        ProviderPrefs.sharedPrefsFactoryForTest = { _, file -> if (file == "zhengdao-baopu-key") secureSp else plainSp }

        val ok = ProviderPrefs.addKey(ctx(), id, "sk-flow-new")
        assertFalse("F1：密文 commit 失败，addKey 必须 false（旧实现无条件 true 会在此红）", ok)
        // R5：真的走到了 editor.commit()，而且这一格是失败确认。
        assertTrue("真链路走到了 commit 且密文格失败", secureSp.commitLog.any { it.first == keysSlot && !it.second })
        val outcome = ProviderPrefs.lastKeySaveOutcome
        assertEquals("回执必须是密文未存态", KeySaveTier.CIPHER_MISSING, ProviderKeySaveTail.tierOf(outcome!!))
        // 池子不许被改动：失败的密文格还在原来的池（只有两把）。
        val after = KeyPool.read(fakeCipher.decrypt(secureSp.getDirect(keysSlot)!!), null)
        assertEquals("写失败不许把新 Key 混进池", 2, after.entriesOrEmpty().size)
        assertFalse(after.entriesOrEmpty().any { it.key == "sk-flow-new" })
    }

    @Test
    fun R2_密文写失败_removeKey与setKeyDisabled都返回false() {
        seedPool()
        val failing = KeySaveSpFake(failKeys = setOf(keysSlot))
        failing.putDirect(keysSlot, secureSp.getDirect(keysSlot)!!)
        secureSp = failing
        ProviderPrefs.sharedPrefsFactoryForTest = { _, file -> if (file == "zhengdao-baopu-key") secureSp else plainSp }

        assertFalse("删除写失败必须 false", ProviderPrefs.removeKey(ctx(), id, "sk-flow-A"))
        ProviderPrefs.lastKeySaveOutcome = null
        assertFalse("禁用写失败必须 false", ProviderPrefs.setKeyDisabled(ctx(), id, 0, true))
        assertTrue("两处都真走到了失败的 commit", secureSp.commitLog.count { it.first == keysSlot && !it.second } >= 2)
    }

    // ── R3：rotateAfterFailure 写失败不返回新 Key ─────────────────────────────

    @Test
    fun R3_轮换写失败不交出新Key() {
        val (a, b) = seedPool()
        val failing = KeySaveSpFake(failKeys = setOf(keysSlot))
        failing.putDirect(keysSlot, secureSp.getDirect(keysSlot)!!)
        secureSp = failing
        ProviderPrefs.sharedPrefsFactoryForTest = { _, file -> if (file == "zhengdao-baopu-key") secureSp else plainSp }

        // 429 ⇒ 处罚这把、切下一把；但新池写不进去。
        val rotation = ProviderPrefs.rotateAfterFailure(ctx(), id, a, "HTTP 429 too many requests")
        assertTrue("写失败绝不能返回 Rotated（否则拿一把没落盘的 Key 去发请求）",
            rotation !is ProviderPrefs.KeyRotation.Rotated)
        assertTrue("写失败要给可见的 SaveFailed 态", rotation is ProviderPrefs.KeyRotation.SaveFailed)
        // 文案里不许有 Key 原文。
        val notice = (rotation as ProviderPrefs.KeyRotation.SaveFailed).notice
        assertFalse("提示不许泄露 Key", notice.contains(a) || notice.contains(b))
        assertTrue("真的走到了失败的 commit", secureSp.commitLog.any { it.first == keysSlot && !it.second })
    }

    @Test
    fun R3b_轮换写成功仍返回Rotated() {
        val (a, _) = seedPool()
        val rotation = ProviderPrefs.rotateAfterFailure(ctx(), id, a, "HTTP 429 too many requests")
        assertTrue("正常落盘时仍照旧返回新 Key", rotation is ProviderPrefs.KeyRotation.Rotated)
        assertEquals("sk-flow-B", (rotation as ProviderPrefs.KeyRotation.Rotated).key)
    }

    // ── R6 文案层：三态人话两两可分、不含 Key 原文 ───────────────────────────

    @Test
    fun R6_三态文案两两不同且不含Key原文() {
        val missing = ProviderKeySaveTail.notice(KeySaveTier.CIPHER_MISSING)
        val only = ProviderKeySaveTail.notice(KeySaveTier.CIPHER_ONLY)
        val settled = ProviderKeySaveTail.notice(KeySaveTier.FULLY_SETTLED)
        assertEquals(3, setOf(missing, only, settled).size)
        assertTrue("失败态必须明说没保存成功", missing.contains("没有保存成功"))
        assertTrue("中间态必须说清旧明文未清", only.contains("明文"))
        assertTrue("成功态必须明说已保存", settled.contains("已安全保存"))
        listOf(missing, only, settled).forEach {
            assertFalse(it.contains("sk-"))
        }
    }

    @Test
    fun R6_三态归纳覆盖outcome全组合() {
        assertEquals(KeySaveTier.CIPHER_MISSING,
            ProviderKeySaveTail.tierOf(ProviderKeySaveTail.outcome(false, false, false)))
        assertEquals(KeySaveTier.CIPHER_ONLY,
            ProviderKeySaveTail.tierOf(ProviderKeySaveTail.outcome(true, false, true)))
        assertEquals(KeySaveTier.FULLY_SETTLED,
            ProviderKeySaveTail.tierOf(ProviderKeySaveTail.outcome(true, true, true)))
    }
}
