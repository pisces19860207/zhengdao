// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的公开资料：Compose UI Test 官方文档、UiAutomation.takeScreenshot 官方文档。
//
// 第一千三百四十八批 · R6 真机三态文案截图（BaopuChannelSheet 真页面，真 SP + 真 Keystore）。
// 为什么必须真机：界面三态得在真界面上跑出来、截下来才算"肉眼可分"；JVM 无 Compose 渲染。
// 跑法（真机，别用 connectedDebugAndroidTest——AGP 跑完会卸载 App，截图跟着没）：
//   adb install -r app/build/outputs/apk/debug/app-debug.apk
//   adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
//   adb shell am instrument -w -e class com.example.zhengdao.ui.baopu.KeySaveUiThreeTierDeviceTest \
//     com.example.zhengdao.test/androidx.test.runner.AndroidJUnitRunner
//   adb pull /sdcard/Android/data/com.example.zhengdao/files/zd-1348-*.png
package com.example.zhengdao.ui.baopu

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToLog
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.zhengdao.baopu.ProviderKeySaveTail
import com.example.zhengdao.baopu.ProviderPrefs
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class KeySaveUiThreeTierDeviceTest {

    @get:Rule
    val compose = createComposeRule()

    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext

    /** 专用测试通道 id：不碰用户真实配的通道。 */
    private val id = "dev1348ui"
    private val secureKey = "user_keys_$id"
    private val legacyKey = "user_key_$id"
    private val cursorKey = "user_key_cursor_$id"

    private fun spOf(file: String): SharedPreferences = ctx.getSharedPreferences(file, Context.MODE_PRIVATE)

    private fun clean() {
        for (file in listOf("zhengdao-baopu-key", "zhengdao-baopu-provider")) {
            spOf(file).edit().remove(secureKey).remove(legacyKey).remove(cursorKey).commit()
        }
    }

    @Before
    fun setUp() {
        ModelSheetDraft.clear()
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
        ModelSheetDraft.clear()
        clean()
    }

    /** 真 SP 包装：只在 commit() 层让指定键失败（不落盘），其余照走真机 SP。 */
    private class FaultySp(
        private val real: SharedPreferences,
        private val shouldFail: (key: String) -> Boolean,
    ) : SharedPreferences by real {
        override fun edit(): SharedPreferences.Editor {
            val base = real.edit()
            return object : SharedPreferences.Editor by base {
                private val touched = mutableSetOf<String>()
                override fun putString(key: String, value: String?): SharedPreferences.Editor {
                    touched += key; base.putString(key, value); return this
                }
                override fun putInt(key: String, value: Int): SharedPreferences.Editor {
                    touched += key; base.putInt(key, value); return this
                }
                override fun remove(key: String): SharedPreferences.Editor {
                    touched += key; base.remove(key); return this
                }
                override fun commit(): Boolean = if (touched.any(shouldFail)) false else base.commit()
                override fun apply() { commit() }
            }
        }
    }

    private fun installFault(failFile: String, failKey: String) {
        ProviderPrefs.sharedPrefsFactoryForTest = { _, file ->
            val real = ctx.getSharedPreferences(file, Context.MODE_PRIVATE)
            if (file == failFile) FaultySp(real) { it == failKey } else real
        }
    }

    private fun saveShot(name: String) {
        val img = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val dir = InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null) ?: return
        File(dir, name).outputStream().use { out -> img.compress(Bitmap.CompressFormat.PNG, 100, out) }
    }

    private fun showSheet() {
        compose.setContent {
            MaterialTheme {
                BaopuChannelSheet(
                    currentChannelId = id,
                    customBaseUrl = null,
                    customModel = null,
                    customProtocol = null,
                    onDismiss = {},
                    onSave = { _, _, _, _, _, _ -> },
                )
            }
        }
        compose.waitForIdle()
    }

    /** 在"加一把 Key"那个输入框里填 Key，并点「加一把」。 */
    private fun addKeyViaUi(key: String) {
        compose.waitForIdle()
        // 该页文本输入框只有两处（模型名、加一把 Key），最后一个就是加 Key 栏。
        val fields = compose.onAllNodes(hasSetTextAction())
        val count = fields.fetchSemanticsNodes().size
        require(count >= 1) { "选模型抽屉里找不到输入框" }
        fields[count - 1].performTextInput(key)
        compose.waitForIdle()
        // 输入后软键盘会顶起，按钮落到折叠区外：先滚到按钮再点（否则点不到、状态不动）。
        compose.onNodeWithText("加一把").performScrollTo().performClick()
        compose.waitForIdle()
    }

    @Test
    fun tier_settled_全部落定_真机截图() {
        showSheet()
        addKeyViaUi("sk-ui-1348-settled")
        saveShot("zd-1348-debug-settled.png")
        // Key 段在抽屉长滚动区里：先滚到它再断言可见（R6：肉眼要能看到）。
        compose.onNodeWithText("Key 已安全保存到本机。").performScrollTo().assertIsDisplayed()
        saveShot("zd-1348-tier-settled.png")
    }

    @Test
    fun tier_cipher_missing_密文未存_真机截图() {
        // 让密文格 user_keys_dev1348ui 的 commit 失败（不落盘）。
        installFault("zhengdao-baopu-key", secureKey)
        showSheet()
        addKeyViaUi("sk-ui-1348-missing")
        compose.onNodeWithText("Key 没能存进本机：加密写入失败，这次没有保存成功，请重试。").performScrollTo().assertIsDisplayed()
        saveShot("zd-1348-tier-cipher-missing.png")
    }

    @Test
    fun tier_plaintext_pending_密文已存明文未清_真机截图() {
        // 密文写成功，但抹旧明文格（user_key_dev1348ui）的 commit 失败 ⇒ 中间态。
        installFault("zhengdao-baopu-provider", legacyKey)
        showSheet()
        addKeyViaUi("sk-ui-1348-pending")
        compose.onNodeWithText("Key 已加密保存，但旧明文还没清干净；下次启动会自动补清。").performScrollTo().assertIsDisplayed()
        saveShot("zd-1348-tier-plaintext-pending.png")
    }
}
