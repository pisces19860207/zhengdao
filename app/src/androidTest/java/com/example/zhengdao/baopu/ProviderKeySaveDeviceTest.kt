// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百四十八批 · R5 真机故障注入（真 SharedPreferences ＋ 真 AndroidKeyStore 密文）。
// 与 JVM 的 ProviderKeySaveFlowTest 的区别：那边的 SP 是内存实现；本文件跑在真机上，
// 底层是**真** `Context.getSharedPreferences` 文件，只在 `Editor.commit()` 外层注入
// 「指定键失败、不落盘」，写口链路（addKey→keyPoolRead→saveKeyPool→commitPut→commitOn）
// 与真机逐字一致。真机跑法（别用 connectedDebugAndroidTest，AGP 跑完会卸载 App）：
//   adb install -r app/build/outputs/apk/debug/app-debug.apk
//   adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
//   adb shell am instrument -w -e class com.example.zhengdao.baopu.ProviderKeySaveDeviceTest \
//     com.example.zhengdao.test/androidx.test.runner.AndroidJUnitRunner
package com.example.zhengdao.baopu

import android.content.Context
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProviderKeySaveDeviceTest {

    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext

    /** 专用测试通道 id：不碰用户真实配的通道（生产按 id 读取，读不到这条）。 */
    private val id = "dev1348probe"
    private val secureKey = "user_keys_$id"
    private val legacyKey = "user_key_$id"
    private val cursorKey = "user_key_cursor_$id"

    private fun spOf(file: String): SharedPreferences = ctx.getSharedPreferences(file, Context.MODE_PRIVATE)

    private fun clean() {
        for (file in listOf("zhengdao-baopu-key", "zhengdao-baopu-provider")) {
            val sp = spOf(file)
            sp.edit().remove(secureKey).remove(legacyKey).remove(cursorKey).commit()
        }
    }

    @Before
    fun setUp() {
        ProviderPrefs.sharedPrefsFactoryForTest = null
        ProviderPrefs.cipherForTest = null
        ProviderPrefs.lastKeySaveOutcome = null
        clean()
    }

    @After
    fun tearDown() {
        ProviderPrefs.sharedPrefsFactoryForTest = null
        ProviderPrefs.cipherForTest = null
        ProviderPrefs.lastKeySaveOutcome = null
        clean()
    }

    /**
     * 真 SP 的包装：底层是 `Context.getSharedPreferences` 拿到的**真**对象，
     * 只在 commit() 层注入「指定键失败、不落盘」，其余键照常走真机落盘。
     */
    private class FaultySp(
        private val real: SharedPreferences,
        private val shouldFail: (key: String) -> Boolean,
    ) : SharedPreferences by real {
        override fun edit(): SharedPreferences.Editor {
            val base = real.edit()
            return object : SharedPreferences.Editor by base {
                private val touched = mutableSetOf<String>()
                override fun putString(key: String, value: String?): SharedPreferences.Editor {
                    touched += key
                    base.putString(key, value)
                    return this
                }
                override fun putInt(key: String, value: Int): SharedPreferences.Editor {
                    touched += key
                    base.putInt(key, value)
                    return this
                }
                override fun remove(key: String): SharedPreferences.Editor {
                    touched += key
                    base.remove(key)
                    return this
                }
                override fun commit(): Boolean =
                    if (touched.any(shouldFail)) false else base.commit()
                override fun apply() { commit() }
            }
        }
    }

    /** 在指定文件里让指定键的 commit 失败（不落盘）；其余走真机真 SP。 */
    private fun installFault(failFile: String, failKey: String) {
        ProviderPrefs.sharedPrefsFactoryForTest = { _, file ->
            val real = ctx.getSharedPreferences(file, Context.MODE_PRIVATE)
            if (file == failFile) FaultySp(real) { it == failKey } else real
        }
    }

    @Test
    fun R2_addKey_密文commit失败_真SP没写进去且返回false() {
        installFault("zhengdao-baopu-key", secureKey)
        val ok = ProviderPrefs.addKey(ctx, id, "sk-dev-1348-A")
        assertFalse("真机真 SP commit 失败 ⇒ addKey 必须 false", ok)
        val o = ProviderPrefs.lastKeySaveOutcome!!
        assertFalse("密文未存", o.cipherCommitted)
        assertEquals(KeySaveTier.CIPHER_MISSING, ProviderKeySaveTail.tierOf(o))
        // 真 SP 文件里真的没那格（不是内存假件自己说的）。
        assertFalse("失败的写入不许落盘", spOf("zhengdao-baopu-key").contains(secureKey))
        assertTrue("池子仍为空", ProviderPrefs.keyPool(ctx, id).isEmpty())
    }

    @Test
    fun R2_removeKey与setKeyDisabled_密文commit失败_都返回false() {
        // 先用真机真 SP 正常存一把（真 AndroidKeyStore 加密）。
        assertTrue("正常路径先存进去", ProviderPrefs.addKey(ctx, id, "sk-dev-1348-A"))
        assertEquals("正常存完应是全部落定", KeySaveTier.FULLY_SETTLED, ProviderKeySaveTail.tierOf(ProviderPrefs.lastKeySaveOutcome!!))
        installFault("zhengdao-baopu-key", secureKey)
        assertFalse("删除写失败必须 false", ProviderPrefs.removeKey(ctx, id, "sk-dev-1348-A"))
        ProviderPrefs.lastKeySaveOutcome = null
        assertFalse("禁用写失败必须 false", ProviderPrefs.setKeyDisabled(ctx, id, 0, true))
        // 池子原样在（真 SP 没被改）。
        assertEquals(1, ProviderPrefs.keyPool(ctx, id).size)
        assertEquals("sk-dev-1348-A", ProviderPrefs.keyPool(ctx, id).first().key)
    }

    @Test
    fun R3_rotateAfterFailure_新池写失败_不返回新Key() {
        assertTrue(ProviderPrefs.addKey(ctx, id, "sk-dev-1348-A"))
        assertTrue(ProviderPrefs.addKey(ctx, id, "sk-dev-1348-B"))
        installFault("zhengdao-baopu-key", secureKey)
        val rotation = ProviderPrefs.rotateAfterFailure(ctx, id, "sk-dev-1348-A", "HTTP 429 Too Many Requests")
        assertFalse("写失败绝不许返回新 Key", rotation is ProviderPrefs.KeyRotation.Rotated)
        assertTrue("应是 SaveFailed", rotation is ProviderPrefs.KeyRotation.SaveFailed)
        val notice = (rotation as ProviderPrefs.KeyRotation.SaveFailed).notice
        assertFalse("提示不许带 Key 原文", notice.contains("sk-dev-1348"))
        assertTrue("提示要说没保存成功", notice.contains("没有保存成功"))
    }

    @Test
    fun R6_successPath_真SP真密文_全部落定且密文不含原文() {
        val ok = ProviderPrefs.addKey(ctx, id, "sk-dev-1348-OK")
        assertTrue("正常写入应成功", ok)
        assertEquals(KeySaveTier.FULLY_SETTLED, ProviderKeySaveTail.tierOf(ProviderPrefs.lastKeySaveOutcome!!))
        val blob = spOf("zhengdao-baopu-key").getString(secureKey, null)
        assertNotNull("真 SP 里应有密文", blob)
        assertFalse("密文里不许出现 Key 原文", blob!!.contains("sk-dev-1348-OK"))
        // 真读回路径能解出那把。
        assertTrue(ProviderPrefs.keyPool(ctx, id).any { it.key == "sk-dev-1348-OK" })
        // 明文文件里不许留 key 原文（1341 的清理锚点）。
        assertEquals(null, spOf("zhengdao-baopu-provider").getString(legacyKey, null))
    }
}
