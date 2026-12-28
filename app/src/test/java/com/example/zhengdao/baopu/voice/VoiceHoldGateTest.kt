// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu.voice

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第六百七十九批 · 接线闸与隐私闸（真的挂上了，而不是只写了函数）。
 *
 * 源码断言只读真代码；注释里的解释词不影响判定。隐私部分直接复用 633/680/700 的口径：
 * App 侧不主动上传、不落盘、不自动发送；系统识别器是否外传不在本应用控制内，新文件同样在射程内。
 */
class VoiceHoldGateTest {

    private fun repoFile(rel: String): File = File(rel).let { if (it.isFile) it else File("app/$rel") }

    private fun code(rel: String): String = repoFile(rel).readText(Charsets.UTF_8)

    private fun srcRoot(): File = listOf(File("src/main/java"), File("app/src/main/java"))
        .firstOrNull { it.isDirectory }
        ?: throw AssertionError("找不到主源码树（门禁不许空转）")

    private fun voiceSources(): Map<String, String> {
        val base = File(srcRoot(), "com/example/zhengdao")
        val core = File(base, "baopu/voice").walkTopDown()
            .filter { it.isFile && it.name.endsWith(".kt") }.toList()
        val ui = File(base, "ui/baopu").listFiles().orEmpty().filter {
            it.isFile && it.name.endsWith(".kt") &&
                (it.name.startsWith("Voice") || it.name == "AndroidSpeechEngine.kt")
        }
        val files = core + ui
        assertTrue("语音源码一个都没读到", files.isNotEmpty())
        return files.associate { it.name to stripComments(it.readText()) }
    }

    private fun stripComments(src: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < src.length) {
            val c = src[i]
            if (c == '/' && i + 1 < src.length && src[i + 1] == '/') {
                while (i < src.length && src[i] != '\n') i++
            } else if (c == '/' && i + 1 < src.length && src[i + 1] == '*') {
                i += 2
                while (i + 1 < src.length && !(src[i] == '*' && src[i + 1] == '/')) i++
                i = (i + 2).coerceAtMost(src.length)
            } else {
                out.append(c)
                i++
            }
        }
        return out.toString()
    }

    private fun strings(rel: String): Map<String, String> {
        val text = code(rel)
        return Regex("<string\\s+name=\"([^\"]+)\"[^>]*>(.*?)</string>", RegexOption.DOT_MATCHES_ALL)
            .findAll(text)
            .associate { it.groupValues[1] to it.groupValues[2] }
    }

    @Test
    fun `判据1_录音条有波形计时和上滑取消提示_进入取消区变色`() {
        val bar = code("src/main/java/com/example/zhengdao/ui/baopu/VoiceHoldBar.kt")
        for (tok in listOf(
            "ui.hold.samples",
            "VoiceHoldClock.format(",
            "R.string.voice_hold_slide_cancel",
            "R.string.voice_hold_release_cancel",
            "ui.hold.inCancelZone",
            "errorContainer",
        )) {
            assertTrue("录音条缺 $tok", bar.contains(tok))
        }
        val composer = code("src/main/java/com/example/zhengdao/ui/baopu/BaopuComposer.kt")
        assertTrue("Composer 没挂录音条", composer.contains("VoiceHoldBar(voice)"))
        assertTrue(
            "录音条要在输入区状态行之前（贴着输入框）",
            composer.indexOf("VoiceHoldBar(voice)") < composer.indexOf("VoiceStatusRow(voice)"),
        )
        val zh = strings("src/main/res/values/strings_voice.xml")
        assertEquals("上滑取消", zh["voice_hold_slide_cancel"])
        assertEquals("松开取消", zh["voice_hold_release_cancel"])
        assertTrue("太短提示要明说", zh["voice_hold_too_short"]!!.contains("太短"))
    }

    @Test
    fun `判据2_手势层上滑进取消区_松手或手势被抢都收尾`() {
        val src = code("src/main/java/com/example/zhengdao/ui/baopu/VoiceMicButton.kt")
        for (tok in listOf(
            "awaitEachGesture",
            "VoiceHoldZone.inCancelZone(",
            "onHoldStart()",
            "onHoldMove(",
            "onHoldRelease()",
            "finally",
        )) {
            assertTrue("HOLD 手势缺 $tok", src.contains(tok))
        }
        assertFalse("手势层不许直接 onCancel（取消只认取消区/显式按钮）", src.contains("onCancel"))
    }

    @Test
    fun `判据3_松手即发送默认关_开启须二次确认_自动发送仅走确认后的策略`() {
        val prefs = code("src/main/java/com/example/zhengdao/baopu/voice/VoicePrefs.kt")
        assertTrue(prefs.contains("KEY_SEND_ON_RELEASE"))
        assertTrue("默认必须是默认关常量", prefs.contains("getBoolean(KEY_SEND_ON_RELEASE, VoiceSendPolicy.DEFAULT_ENABLED)"))
        assertTrue(prefs.contains("setSendOnRelease("))

        val card = code("src/main/java/com/example/zhengdao/ui/baopu/VoiceSettingsCard.kt")
        for (tok in listOf(
            "R.string.voice_send_on_release_title",
            "R.string.voice_send_confirm_title",
            "R.string.voice_send_confirm_body",
            "R.string.voice_send_confirm_enable",
            "VoiceSendPolicy.needsConfirm(",
            "AlertDialog(",
            "VoicePrefs.setSendOnRelease(ctx, true)",
            "VoicePrefs.setSendOnRelease(ctx, false)",
        )) {
            assertTrue("设置卡缺 $tok", card.contains(tok))
        }
        assertEquals(
            "开启只能经确认弹窗写一次 true",
            1,
            Regex("setSendOnRelease\\(ctx,\\s*true\\)").findAll(card).count(),
        )

        val bridge = code("src/main/java/com/example/zhengdao/ui/baopu/VoiceBridge.kt")
        assertTrue("运行期必须过默认关策略", bridge.contains("VoiceSendPolicy.shouldAutoSend("))
        assertTrue("读同一个偏好键", bridge.contains("VoicePrefs.getSendOnRelease(ctx)"))
        assertTrue("开关经 rememberUpdatedState 包一层", bridge.contains("rememberUpdatedState(onAutoSend)"))
        assertTrue("开关只经自动发送出口", bridge.contains("autoSend.value(outcome.text)"))

        val composer = code("src/main/java/com/example/zhengdao/ui/baopu/BaopuComposer.kt")
        val autoIdx = composer.indexOf("val autoSendText")
        val voiceIdx = composer.indexOf("rememberVoiceBridge(")
        assertTrue("Composer 要定义自动发送回调", autoIdx >= 0)
        assertTrue("自动发送回调要定义在接线之前，语音接线区不直接碰 onSend", autoIdx < voiceIdx)
        assertTrue(composer.contains("onAutoSend = autoSendText"))
        val zone = composer.substringAfter("rememberVoiceBridge(").substringBefore("VoiceStatusRow(voice)")
        assertFalse("语音接线区不许直接调用 onSend（旧路径保持零自动发送）", zone.contains("onSend("))
    }

    @Test
    fun `判据4_0点8秒与60秒上限常量在唯一实现里`() {
        val hold = code("src/main/java/com/example/zhengdao/baopu/voice/VoiceHold.kt")
        assertTrue(hold.contains("MIN_MS = 800L"))
        assertTrue(hold.contains("MAX_MS = 60_000L"))
        assertTrue(hold.contains("VoiceHoldNotice.TOO_SHORT"))
        assertTrue(hold.contains("VoiceHoldInterrupt.CALL"))
        assertTrue(hold.contains("VoiceHoldInterrupt.BACKGROUND"))
    }

    @Test
    fun `判据5_识别失败给具体原因与改用键盘入口_权限引导不丢`() {
        val row = code("src/main/java/com/example/zhengdao/ui/baopu/VoiceStatusRow.kt")
        for (tok in listOf(
            "R.string.voice_use_keyboard",
            "ui.onUseKeyboard",
            "R.string.voice_cause_network_unavailable",
            "R.string.voice_cause_no_chinese_pack",
            "R.string.voice_cause_system_unavailable",
            "ui.cause",
            "R.string.voice_guide_action",
            "R.string.voice_fail_permission",
        )) {
            assertTrue("状态行缺 $tok", row.contains(tok))
        }
        val bridge = code("src/main/java/com/example/zhengdao/ui/baopu/VoiceBridge.kt")
        assertTrue("改用键盘要清障碍并交还输入框", bridge.contains("focusInputState.value()"))
        assertTrue("权限引导仍可发请求", bridge.contains("requestMic.launch(Manifest.permission.RECORD_AUDIO)"))

        val composer = code("src/main/java/com/example/zhengdao/ui/baopu/BaopuComposer.kt")
        for (tok in listOf(
            "LocalSoftwareKeyboardController.current",
            "focusRequester",
            ".focusRequester(focusRequester)",
            "keyboard?.show()",
        )) {
            assertTrue("Composer 缺「改用键盘」接线 $tok", composer.contains(tok))
        }

        val engine = code("src/main/java/com/example/zhengdao/ui/baopu/AndroidSpeechEngine.kt")
        for (tok in listOf(
            "override fun onRmsChanged",
            "onAmplitude(",
            "VoiceLevels.fromRms(",
            "VoiceErrorMap.failureOf(",
            "VoiceErrorMap.causeOf(",
            "onErrorDetail(",
        )) {
            assertTrue("生产装配缺 $tok", engine.contains(tok))
        }
    }

    @Test
    fun `判据6_来电与切后台在桥接层自动取消并提示`() {
        val bridge = code("src/main/java/com/example/zhengdao/ui/baopu/VoiceBridge.kt")
        for (tok in listOf(
            "Lifecycle.Event.ON_STOP",
            "VoiceHoldInterrupt.BACKGROUND",
            "AudioManager",
            "addOnModeChangedListener",
            "removeOnModeChangedListener",
            "MODE_RINGTONE",
            "MODE_IN_CALL",
            "MODE_IN_COMMUNICATION",
            "VoiceHoldInterrupt.CALL",
        )) {
            assertTrue("桥接层缺中断接线 $tok", bridge.contains(tok))
        }
        val zh = strings("src/main/res/values/strings_voice.xml")
        assertTrue(zh["voice_hold_interrupted_call"]!!.contains("来电"))
        assertTrue(zh["voice_hold_interrupted_background"]!!.contains("后台"))
    }

    @Test
    fun `中英文案镜像_679新增17键且四档失败键不扩`() {
        val zh = strings("src/main/res/values/strings_voice.xml")
        val en = strings("src/main/res/values-en/strings_voice.xml")
        assertEquals("中英键集合必须一致", zh.keys, en.keys)
        val newKeys = setOf(
            "voice_hold_slide_cancel", "voice_hold_release_cancel", "voice_hold_too_short",
            "voice_hold_interrupted_call", "voice_hold_interrupted_background", "voice_hold_cancelled",
            "voice_use_keyboard", "voice_cause_system_unavailable", "voice_cause_network_unavailable",
            "voice_cause_no_chinese_pack", "voice_send_on_release_title", "voice_send_on_release_off",
            "voice_send_on_release_on", "voice_send_confirm_title", "voice_send_confirm_body",
            "voice_send_confirm_enable", "voice_send_confirm_cancel",
        )
        assertEquals(17, newKeys.size)
        for (key in newKeys) {
            assertTrue("中文缺 $key", zh[key]?.isNotBlank() == true)
            assertTrue("英文缺 $key", en[key]?.isNotBlank() == true)
        }
        assertEquals("失败四档文案仍是四条闭集", 4, zh.keys.count { it.startsWith("voice_fail_") })
        assertTrue(zh["voice_cause_network_unavailable"]!!.contains("网络不可用"))
        assertTrue(zh["voice_cause_no_chinese_pack"]!!.contains("中文"))
        assertTrue(zh["voice_cause_system_unavailable"]!!.contains("识别不可用"))
    }

    @Test
    fun `隐私硬线_679新文件在门禁内_零网络请求零落盘零上传`() {
        val srcs = voiceSources()
        assertTrue("VoiceHold.kt 必须在扫描范围", srcs.containsKey("VoiceHold.kt"))
        assertTrue("VoiceHoldBar.kt 必须在扫描范围", srcs.containsKey("VoiceHoldBar.kt"))

        val netTokens = listOf(
            "java.net.", "Socket(", "URL(", "HttpClient", "OkHttp", "HttpURLConnection",
            "Retrofit", "WebSocket", "http://", "https://", "upload",
        )
        for ((name, src) in srcs) {
            for (tok in netTokens) {
                assertFalse("$name 出现网络/上传形状 $tok", src.contains(tok))
            }
        }

        // 679 新增或改动的语音 UI/状态机文件不许碰文件系统/录音器/发送口。
        val holdFiles = listOf(
            "VoiceHold.kt", "VoiceHoldBar.kt", "VoiceBridge.kt",
            "VoiceMicButton.kt", "VoiceStatusRow.kt", "VoiceSettingsCard.kt",
        )
        val diskTokens = listOf(
            "File(", "FileOutputStream", "OutputStream", "InputStream", "openFileOutput",
            "filesDir", "cacheDir", "MediaRecorder", "AudioRecord(", "writeText(", "appendText(",
            "onSend(", "requestPermissions(",
        )
        for (name in holdFiles) {
            val src = srcs[name] ?: throw AssertionError("缺文件 $name")
            for (tok in diskTokens) {
                assertFalse("$name 出现落盘/直接发送形状 $tok", src.contains(tok))
            }
        }
    }
}