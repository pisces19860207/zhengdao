// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu.voice

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第 1492 批 · 系统 ASR 离线口径门禁（读原始文本，含注释与用户文案）。
 *
 * EXTRA_PREFER_OFFLINE 只是偏好提示，不能保证系统识别器只离线、不联网；
 * App 侧不主动上传 ≠ 系统识别服务不外传。本门禁钉住：
 * - SYSTEM 语境（源码注释/契约/用户文案/清单/README/发布说明）不得出现无条件绝对离线承诺；
 * - LOCAL（sherpa-onnx）的已核离线承诺必须保留，且只许在明确标注 LOCAL/sherpa 的语境出现；
 * - 负例/正例自证：塞进 SYSTEM 绝对句必红，LOCAL 合法句不误伤。
 */
class VoiceOfflineClaimGateTest {

    private fun repoFile(rel: String): File = listOf(File(rel), File("app/$rel"), File("../$rel"))
        .firstOrNull { it.isFile } ?: throw AssertionError("读不到文件 $rel（门禁不许空转）")

    private fun read(rel: String): String = repoFile(rel).readText(Charsets.UTF_8)

    private fun srcRoot(): File = listOf(File("src/main/java"), File("app/src/main/java"))
        .firstOrNull { it.isDirectory }
        ?: throw AssertionError("找不到主源码树（门禁不许空转）")

    /** 语音生产源码（含 LOCAL 档，用来验证合法承诺不被误伤）。 */
    private fun voiceSources(): Map<String, String> {
        val base = File(srcRoot(), "com/example/zhengdao")
        val core = File(base, "baopu/voice").walkTopDown()
            .filter { it.isFile && it.name.endsWith(".kt") }.toList()
        val ui = File(base, "ui/baopu").listFiles().orEmpty().filter {
            it.isFile && it.name.endsWith(".kt") &&
                (it.name.startsWith("Voice") ||
                    it.name == "AndroidSpeechEngine.kt" ||
                    it.name == "LocalSpeechEngine.kt" ||
                    it.name == "AsrModelInstaller.kt" ||
                    it.name == "BaopuSpeaker.kt" ||
                    it.name == "OpenSourceLicensesActivity.kt")
        }
        val files = core + ui
        assertTrue("语音源码一个都没读到（门禁会空转）", files.isNotEmpty())
        return files.associate { it.name to it.readText(Charsets.UTF_8) }
    }

    private data class Hit(val file: String, val line: Int, val token: String)

    /** 读原始行（不剥注释）：绝对离线承诺正是先出现在 KDoc/注释里。 */
    private fun scanRaw(file: String, text: String, allowLocalLine: Boolean): List<Hit> {
        val out = mutableListOf<Hit>()
        text.lines().forEachIndexed { idx, line ->
            if (allowLocalLine && isLocalLine(line)) return@forEachIndexed
            for (token in ABSOLUTE_CLAIMS) {
                if (line.contains(token, ignoreCase = true)) out += Hit(file, idx + 1, token)
            }
        }
        return out
    }

    /** 只有明确指向 LOCAL（sherpa-onnx）的行才允许说已核离线承诺。 */
    private fun isLocalLine(line: String): Boolean =
        line.contains("LOCAL", ignoreCase = true) || line.contains("sherpa", ignoreCase = true)

    /** 源码：LOCAL 专属文件与混写契约只按行放行 LOCAL 行；其余 SYSTEM 文件零放行。 */
    private fun scanSources(sources: Map<String, String>): List<Hit> {
        val out = mutableListOf<Hit>()
        sources.forEach { (name, text) ->
            val allowLocal = name in LOCAL_ONLY_FILES || name == "VoiceContract.kt" ||
                name == "OpenSourceLicensesActivity.kt"
            out += scanRaw(name, text, allowLocalLine = allowLocal)
        }
        return out
    }

    private fun parseStrings(rel: String): Map<String, String> {
        val text = read(rel)
        val map = Regex("<string\\s+name=\"([^\"]+)\"[^>]*>(.*?)</string>", RegexOption.DOT_MATCHES_ALL)
            .findAll(text)
            .associate { it.groupValues[1] to it.groupValues[2] }
        assertTrue("文案一个都没读到：$rel", map.isNotEmpty())
        return map
    }

    /** 用户文案：只有 voice_local_* 键属于 LOCAL 语境，其余一律按 SYSTEM 口径禁绝对句。 */
    private fun scanStrings(rel: String, strings: Map<String, String>): List<Hit> {
        val out = mutableListOf<Hit>()
        strings.forEach { (key, value) ->
            if (key.startsWith("voice_local_")) return@forEach
            for (token in ABSOLUTE_CLAIMS) {
                if (value.contains(token, ignoreCase = true)) out += Hit("$rel#$key", 0, token)
            }
        }
        return out
    }

    private fun scanDoc(rel: String): List<Hit> = scanRaw(rel, read(rel), allowLocalLine = true)

    /** 系统 TTS 语境里仍把「不联网/不走网络」当承诺的行（只查与 TTS 同行的表达）。 */
    private fun ttsOfflineHits(file: String, text: String): List<String> =
        text.lines().filter { line ->
            val tts = line.contains("TTS", ignoreCase = true) || line.contains("朗读") ||
                line.contains("Read aloud", ignoreCase = true) || line.contains("Speak and listen", ignoreCase = true)
            val offline = line.contains("不联网") || line.contains("不走网络") ||
                line.contains("no network", ignoreCase = true)
            tts && offline
        }.map { "$file: $it" }

    @Test
    fun `SYSTEM语境不得出现无条件绝对离线承诺`() {
        val hits = buildList {
            addAll(scanSources(voiceSources()))
            addAll(scanStrings("strings_voice.xml", parseStrings("src/main/res/values/strings_voice.xml")))
            addAll(scanStrings("strings_voice_en.xml", parseStrings("src/main/res/values-en/strings_voice.xml")))
            addAll(scanRaw("AndroidManifest.xml", read("src/main/AndroidManifest.xml"), allowLocalLine = true))
            addAll(scanDoc("README.md"))
            addAll(scanDoc("README.en.md"))
            addAll(scanDoc(".github/release-notes/v2.3.0.md"))
            addAll(
                scanRaw(
                    "OpenSourceLicensesActivity.kt",
                    read("src/main/java/com/example/zhengdao/ui/OpenSourceLicensesActivity.kt"),
                    allowLocalLine = true,
                ),
            )
        }
        assertEquals("SYSTEM 语境出现无条件绝对离线承诺（file:line token）：$hits", 0, hits.size)
    }

    @Test
    fun `LOCAL已核离线承诺必须保留且SYSTEM明确只设偏好`() {
        val local = read("src/main/java/com/example/zhengdao/ui/baopu/LocalSpeechEngine.kt")
        assertTrue("LOCAL 档必须保留已核离线承诺", local.contains("内置离线") && local.contains("音频不离开设备"))
        assertTrue("LOCAL 档必须保留零网络口径", local.contains("零网络"))
        val contract = read("src/main/java/com/example/zhengdao/baopu/voice/VoiceContract.kt")
        assertTrue(
            "契约须区分 LOCAL 已核承诺",
            contract.contains("LOCAL（sherpa-onnx）") && contract.contains("音频不离开设备"),
        )
        assertTrue("契约须写明 SYSTEM 不承诺识别器不外传", contract.contains("不承诺系统识别器"))
        val engine = read("src/main/java/com/example/zhengdao/ui/baopu/AndroidSpeechEngine.kt")
        assertTrue(
            "系统 ASR 注释须写明 EXTRA_PREFER_OFFLINE 只是偏好提示",
            engine.contains("EXTRA_PREFER_OFFLINE") && engine.contains("偏好提示") && engine.contains("不保证"),
        )
        assertFalse("系统 ASR 注释不得再写绝对句", engine.contains("音频永不离开设备"))
    }

    @Test
    fun `负例_塞进SYSTEM绝对离线句立刻红_LOCAL合法句不误伤`() {
        val badEngine = scanSources(mapOf("AndroidSpeechEngine.kt" to " * EXTRA_PREFER_OFFLINE = true ⇒ 音频永不离开设备"))
        assertTrue("SYSTEM 源码绝对句必须被抓到", badEngine.isNotEmpty())
        val badString = scanStrings("strings_voice.xml", mapOf("voice_permission_guide" to "音频只在本机处理"))
        assertTrue("SYSTEM 用户文案绝对句必须被抓到", badString.isNotEmpty())
        val badDoc = scanRaw("README.md", "**音频不出机、不落盘。**", allowLocalLine = true)
        assertTrue("README 绝对句必须被抓到", badDoc.isNotEmpty())
        val badEnglishDoc = scanRaw(
            "README.en.md",
            "**Audio never leaves the device and is never written to disk.**",
            allowLocalLine = true,
        )
        assertTrue("README.en 绝对句必须被抓到", badEnglishDoc.isNotEmpty())
        val badLoophole = scanSources(mapOf("AndroidSpeechEngine.kt" to " * 本地模型未装，音频永不离开设备"))
        assertTrue("SYSTEM 文件借「本地」二字不能洗白绝对句", badLoophole.isNotEmpty())

        val goodSystem = scanSources(
            mapOf("AndroidSpeechEngine.kt" to " * App 侧不主动上传，音频只在内存缓冲、用完清零；不承诺系统识别器不外传"),
        )
        assertTrue("合规 SYSTEM 表述不该误伤", goodSystem.isEmpty())
        val goodLocal = scanSources(mapOf("LocalSpeechEngine.kt" to " * LOCAL（sherpa-onnx）：内置离线、音频不离开设备"))
        assertTrue("LOCAL 合法承诺不该误伤", goodLocal.isEmpty())
        val goodLocalString = scanStrings(
            "strings_voice.xml",
            mapOf("voice_local_hint" to "本地模型离线，音频不离开设备"),
        )
        assertTrue("LOCAL 用户文案合法承诺不该误伤", goodLocalString.isEmpty())
    }

    @Test
    fun `系统TTS不得再承诺不联网_联网与否取决于系统引擎`() {
        val speaker = read("src/main/java/com/example/zhengdao/ui/baopu/BaopuSpeaker.kt")
        assertTrue("系统 TTS 要说明联网取决于系统朗读引擎", speaker.contains("是否联网取决于系统朗读引擎"))
        val files = listOf(
            "README.md",
            "README.en.md",
            "src/main/res/values/strings.xml",
            "src/main/res/values-en/strings.xml",
            "src/test/java/com/example/zhengdao/ui/baopu/BaopuSpeakWiringTest.kt",
        )
        val hits = files.flatMap { ttsOfflineHits(it, read(it)) }
        assertTrue("系统 TTS 仍被写成不联网/不走网络：$hits", hits.isEmpty())
        assertTrue(
            "负例自检：旧 TTS 口径必须被抓到",
            ttsOfflineHits("probe.kt", " * 系统 TTS，不联网、不走网络").isNotEmpty(),
        )
        assertTrue(
            "正例自检：取决于系统引擎的表述不得误伤",
            ttsOfflineHits("probe.kt", " * 系统 TTS；是否联网取决于系统朗读引擎").isEmpty(),
        )
    }

    companion object {
        private val LOCAL_ONLY_FILES = setOf("LocalSpeechEngine.kt", "AsrModelInstaller.kt", "AsrModelCatalog.kt")
        private val ABSOLUTE_CLAIMS = listOf(
            "音频永不离开设备",
            "永不离开设备",
            "音频不离开设备",
            "音频绝不离开设备",
            "音频不出机",
            "音频只在本机处理",
            "音频只在本机",
            "走本机离线",
            "本机离线服务",
            "音频不上传",
            "audio stays on this device",
            "Audio is never uploaded",
            "never leaves the device",
        )
    }
}
