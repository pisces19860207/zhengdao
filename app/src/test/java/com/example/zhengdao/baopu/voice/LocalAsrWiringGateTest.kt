// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu.voice

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第六百九十三批 · 接线与隐私/许可门禁（源码形状 + 真文件读数）。
 *
 * 一律读**剥掉注释**的真代码：KDoc 里为了说明「不上传、不落盘」必然出现反例词，
 * 不剥就会自咬（PermissionEntryGateTest 记着同一个坑）。每个判别器都带负例自证。
 */
class LocalAsrWiringGateTest {

    private fun repoFile(rel: String): File = File(rel).let { if (it.isFile) it else File("app/$rel") }

    private fun code(rel: String): String = repoFile(rel).readText(Charsets.UTF_8)

    private fun mainSrc(name: String): String =
        code("src/main/java/com/example/zhengdao/ui/baopu/$name.kt")

    private fun voiceSrc(name: String): String =
        code("src/main/java/com/example/zhengdao/baopu/voice/$name.kt")

    /** 剥掉行注释与块注释（KDoc 也算），只留真代码。 */
    private fun strip(src: String): String {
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

    private fun localSources(): Map<String, String> = listOf(
        "AsrModelCatalog" to voiceSrc("AsrModelCatalog"),
        "AsrModelStateCache" to voiceSrc("AsrModelStateCache"),
        "AsrModelLoadGate" to voiceSrc("AsrModelLoadGate"),
        "SpeechPortSelector" to voiceSrc("SpeechPortSelector"),
        "AsrModelInstaller" to mainSrc("AsrModelInstaller"),
        "LocalSpeechEngine" to mainSrc("LocalSpeechEngine"),
        "VoiceLocalModelLoad" to mainSrc("VoiceLocalModelLoad"),
        "VoiceBridge" to mainSrc("VoiceBridge"),
        "VoiceSettingsCard" to mainSrc("VoiceSettingsCard"),
        "VoiceStatusRow" to mainSrc("VoiceStatusRow"),
        "AndroidSpeechEngine" to mainSrc("AndroidSpeechEngine"),
    ).associate { (name, text) -> name to strip(text) }

    @Test
    fun `零网络_本地通道源码里没有联网或下载形状`() {
        val bad = hits(localSources(), NETWORK_SHAPES)
        assertEquals("本地通道源码出现联网形状：$bad", 0, bad.size)
        assertTrue("判别器自证：塞一条 URL 必须被抓到", hits(mapOf("X" to "val u = \"https://x/y\""), NETWORK_SHAPES).isNotEmpty())
        assertTrue("干净源码不该被误伤", hits(mapOf("X" to "val x = 1"), NETWORK_SHAPES).isEmpty())
    }

    @Test
    fun `音频只走内存环_转写完成清零_绝不落盘`() {
        val engine = localSources()["LocalSpeechEngine"]!!
        for (tok in listOf("AudioRingBuffer(", "audio.write(", "audio.clear()", "AudioRecord.Builder()")) {
            assertTrue("本地引擎缺 $tok", engine.contains(tok))
        }
        val bad = hits(localSources(), AUDIO_DISK_SHAPES)
        assertEquals("本地通道源码出现音频落盘形状：$bad", 0, bad.size)
        assertTrue("判别器自证：塞一个音频文件必须被抓到", hits(mapOf("X" to "File(dir, \"a.wav\")"), AUDIO_DISK_SHAPES).isNotEmpty())
        assertTrue("判别器自证：塞一个录音到文件必须被抓到", hits(mapOf("X" to "MediaRecorder().setOutputFile(\"a.wav\")"), AUDIO_DISK_SHAPES).isNotEmpty())
        assertTrue("判据精化：只引用 AudioSource 常量不该被误伤", hits(mapOf("X" to "import android.media.MediaRecorder.AudioSource"), AUDIO_DISK_SHAPES).isEmpty())
    }

    @Test
    fun `通道闸已接上_装配层按source选端口_首启解压并校验`() {
        val channels = strip(voiceSrc("VoiceChannels"))
        assertTrue("693 的通道闸必须亮", channels.contains("LOCAL_CHANNEL_WIRED = true"))
        val bridge = localSources()["VoiceBridge"]!!
        for (tok in listOf(
            "SpeechPortSelector(", "LocalSpeechEngine(", "rememberLocalModelLoad(", "portFor(source)",
            "ports.blockedFor(", "localStatus.installed",
        )) {
            assertTrue("VoiceBridge 缺接线 $tok", bridge.contains(tok))
        }
        val engine = localSources()["AndroidSpeechEngine"]!!
        assertTrue(engine.contains("AsrModelCatalog.installed(modelInstaller.state())"))
        assertTrue(engine.contains("fun ensureLocalModel()"))
        assertTrue(engine.contains("fun localPaths()"))
    }

    @Test
    fun `1493_首启加载走唯一受管入口_组合期不直调重IO`() {
        val bridge = localSources()["VoiceBridge"]!!
        val card = localSources()["VoiceSettingsCard"]!!
        for ((name, src) in listOf("VoiceBridge" to bridge, "VoiceSettingsCard" to card)) {
            for (bad in COMPOSE_HEAVY_SHAPES) {
                assertFalse("$name 仍有组合期重 IO 形状：$bad", src.contains(bad))
            }
            assertEquals(
                "$name 只能有一个受管加载入口",
                1,
                Regex("rememberLocalModelLoad\\(").findAll(src).count(),
            )
        }
        assertFalse("设置卡不该再自建系统引擎", card.contains("AndroidSpeechEngine("))
        val binding = localSources()["VoiceLocalModelLoad"]!!
        for (tok in listOf(
            "LaunchedEffect(binding) { binding.requestLoad() }",
            "installer.probe()",
            "installer.installMissing()",
            "VoiceLocalModelGate.gate",
        )) {
            assertTrue("受管加载文件缺 $tok", binding.contains(tok))
        }
        val gate = localSources()["AsrModelLoadGate"]!!
        for (tok in listOf(
            "Dispatchers.IO",
            "CoroutineScope(SupervisorJob() + io)",
            "synchronized(lock)",
            "runCatching",
            "LocalModelStatus.of(",
        )) {
            assertTrue("加载闸缺 $tok", gate.contains(tok))
        }
        // 判别器自证：旧双调形状必须被抓到，干净受管入口不误伤。
        assertTrue(
            "旧双调必须被抓到",
            hasComposeHeavyShape(
                "var localState by remember { mutableStateOf(engine.ensureLocalModel()) }\n" +
                    "LaunchedEffect(Unit) { localState = engine.ensureLocalModel() }",
            ),
        )
        assertFalse("干净受管入口不该误伤", hasComposeHeavyShape("val localLoad = rememberLocalModelLoad(ctx)"))
    }

    @Test
    fun `1494_状态缓存受控失效_组合只读内存态_失效走显式或元数据复核`() {
        val cache = localSources()["AsrModelStateCache"]!!
        // 缓存只在内存：不落盘、不跨进程持久信任。
        for (bad in listOf("SharedPreferences", "FileOutputStream", "writeText(", "writeBytes(", "ObjectOutputStream", "DataStore", "openFileOutput")) {
            assertFalse("状态缓存不许落盘持久化：$bad", cache.contains(bad))
        }
        val installer = localSources()["AsrModelInstaller"]!!
        assertTrue("状态读取要过进程锁，防止读到写一半的模型", installer.contains("fun state(schema: Int = manifestSchema()): AsrModelState = synchronized(INSTALL_LOCK)"))
        val gate = localSources()["AsrModelLoadGate"]!!
        for (tok in listOf("fun invalidate()", "fun refreshIfStale(", "runCatching { stale() }")) {
            assertTrue("加载闸缺失效/复核入口 $tok", gate.contains(tok))
        }
        val binding = localSources()["VoiceLocalModelLoad"]!!
        for (tok in listOf("fun refreshIfStale()", "fun forceRefresh()", "installer.isStateStale()", "gate.invalidate()", "installer.invalidateState()")) {
            assertTrue("受管加载缺失效接线 $tok", binding.contains(tok))
        }
        val bridge = localSources()["VoiceBridge"]!!
        assertTrue("回到前台要做一次元数据复核", bridge.contains("localLoad.refreshIfStale()"))
        val card = localSources()["VoiceSettingsCard"]!!
        assertTrue("重试按钮是显式刷新入口", card.contains("localLoad.forceRefresh()"))
        // 组合期仍只能读内存态：组合文件不许出现任何直读文件/哈希/同步 state 的形状。
        for ((name, src) in listOf("VoiceBridge" to bridge, "VoiceSettingsCard" to card)) {
            for (bad in listOf("modelInstaller", "AsrModelInstaller(", "readBytes", "MessageDigest", "AsrModelStateCache")) {
                assertFalse("$name 组合期不许直碰模型状态缓存/文件：$bad", src.contains(bad))
            }
        }
    }

    @Test
    fun `首启落位不崩_解压复制与校验都有异常兜底`() {
        val installer = localSources()["AsrModelInstaller"]!!
        for (tok in listOf(
            "runCatching", "getOrNull()", "getOrDefault(", "GZIPInputStream", "MessageDigest",
            "AsrModelCatalog.ENTRIES", "fun probe()", "fun installMissing()", "synchronized(INSTALL_LOCK)",
            "stateCache().state(schema)", "stateCache().invalidate()", "invalidateState()", "isStateStale()",
        )) {
            assertTrue("安装器缺 $tok", installer.contains(tok))
        }
        // 1494：逐文件 readBytes + SHA-256 与 stateOf 判据收进受控缓存；安装完成前的 invalidate 必须还在安装函数里。
        val cache = localSources()["AsrModelStateCache"]!!
        for (tok in listOf("readBytes()", "MessageDigest", "AsrModelCatalog.stateOf(", "fun invalidate()", "fun isStale()")) {
            assertTrue("状态缓存缺 $tok", cache.contains(tok))
        }
        val installBody = installer.substringAfter("private fun install(").substringBefore("private fun writeOne(")
        assertTrue(
            "安装完成必须作废旧缓存后再 state() 全量校验",
            installBody.indexOf("stateCache().invalidate()") in 0 until installBody.indexOf("state(schema)"),
        )
        // 本地引擎构造失败也不许崩：构造与解码都在兜底里。
        val engine = localSources()["LocalSpeechEngine"]!!
        assertTrue(engine.contains("buildRecognizer(): OnlineRecognizer? = runCatching"))
        assertTrue(engine.contains("failStart()"))
    }

    @Test
    fun `模型内置assets_asr不进ABI目录_AAR与四个资产都在`() {
        val gradle = code("build.gradle.kts")
        assertTrue(gradle.contains("implementation(files(\"libs/sherpa-onnx-2.0.4.aar\"))"))
        assertTrue(repoFile("libs/sherpa-onnx-2.0.4.aar").isFile)
        for (name in listOf("manifest.json", "model.int8.onnx.gz.bin", "tokens.txt", "bbpe.model")) {
            assertTrue("缺随包资产 $name", repoFile("src/main/assets/asr/$name").isFile)
        }
        val jni = repoFile("src/main/jniLibs")
        if (jni.isDirectory) {
            val models = jni.walkTopDown().filter { it.isFile && (it.name.endsWith(".onnx") || it.name.endsWith(".gz")) }.toList()
            assertTrue("模型不许进 ABI/jniLibs 目录：$models", models.isEmpty())
        }
    }

    @Test
    fun `许可登记四处齐_引擎与声学模型各自许可都写明`() {
        val assets = rootFile("licenses/ASSETS.md").readText(Charsets.UTF_8)
        for (name in listOf("asr/model.int8.onnx.gz.bin", "asr/tokens.txt", "asr/bbpe.model")) {
            assertTrue("ASSETS.md 没登记 $name", assets.contains(name))
        }
        assertTrue(assets.contains("Apache-2.0"))
        val first = rootFile("licenses/FIRST-PARTY.md").readText(Charsets.UTF_8)
        assertTrue("第一方清单没登记 manifest.json", first.contains("asr/manifest.json"))
        val notices = rootFile("THIRD-PARTY-LICENSES.md").readText(Charsets.UTF_8)
        for (tok in listOf("§10", "sherpa-onnx 2.0.4", "license: apache-2.0", "16KB", "25 MiB")) {
            assertTrue("THIRD-PARTY-LICENSES.md 缺 $tok", notices.contains(tok))
        }
        val page = code("src/main/java/com/example/zhengdao/ui/OpenSourceLicensesActivity.kt")
        for (tok in listOf("sherpa-onnx 与内置中文声学模型（693）", "licenses/Apache-2.0.txt", "licenses/ASSETS.md")) {
            assertTrue("开源许可页缺 $tok", page.contains(tok))
        }
    }

    @Test
    fun `灰掉并提示_设置卡与状态行都按真实状态说话`() {
        val card = localSources()["VoiceSettingsCard"]!!
        for (tok in listOf(
            "localStateLabel(", "localStateNote(", "R.string.voice_local_unavailable",
            "rememberLocalModelLoad(", "enabled = localUsable",
            "R.string.voice_local_checking", "R.string.voice_local_installing",
            "R.string.voice_local_ready", "R.string.voice_local_retry",
            "LocalModelPhase.CHECKING", "LocalModelPhase.INSTALLING", "LocalModelPhase.UNAVAILABLE",
        )) {
            assertTrue("设置卡缺 $tok", card.contains(tok))
        }
        val row = localSources()["VoiceStatusRow"]!!
        assertTrue(row.contains("R.string.voice_local_unavailable"))
        assertTrue(row.contains("ui.localStatus"))
        assertTrue(row.contains("LocalModelPhase.CHECKING"))
        assertTrue(row.contains("R.string.voice_local_installing"))
        val zh = code("src/main/res/values/strings_voice.xml")
        val en = code("src/main/res/values-en/strings_voice.xml")
        assertTrue(zh.contains("本地识别不可用"))
        assertTrue(zh.contains("不会自动改走系统识别"))
        assertTrue(zh.contains("检查中"))
        assertTrue(zh.contains("安装中"))
        assertTrue(en.contains("Local recognition is unavailable"))
        assertTrue(en.contains("Checking"))
        assertTrue(en.contains("Installing"))
    }

    @Test
    fun `守679硬线_同一VoiceSession与VoiceBridge_零自动发送`() {
        val session = strip(voiceSrc("VoiceSession"))
        val bridge = localSources()["VoiceBridge"]!!
        for (src in listOf(session, bridge)) {
            assertFalse("语音链路不许出现自动发送", src.contains("onSend("))
        }
        assertTrue("停止后 3 秒兜底仍是唯一来源", session.contains("STOP_TIMEOUT_MS = 3_000L"))
        assertTrue("12 秒探测仍在", session.contains("VoiceProbe.TIMEOUT_MS"))
        assertTrue("四档闭集仍在", listOf("NOT_HEARD", "NO_RESPONSE", "TIMEOUT", "PERMISSION").all { strip(voiceSrc("VoiceContract")).contains(it) })
        assertTrue("系统档仍显式可选", bridge.contains("VoiceChannels.switchFrom("))
    }

    @Test
    fun `1495_LOCAL启动不提前求值系统可用性_惰性判据只在SYSTEM分支探测`() {
        val bridge = localSources()["VoiceBridge"]!!
        val startBody = bridge.substringAfter("fun start(source: VoiceSource, baseline: String): Boolean {")
            .substringBefore("\n    fun finish()")
        assertTrue("读不到 VoiceController.start 方法体", startBody.contains("ports.blockedFor("))
        assertFalse(
            "start 里不许提前求值系统可用性探针：$startBody",
            hasEagerSystemAvailable(startBody),
        )
        // 装配处必须以 lambda 传入探测，不能把 engine.available() 当 Boolean 实参提前求值。
        assertTrue("生产装配必须传入惰性可用性探针", bridge.contains("systemAvailable = { engine.available() }"))
        assertTrue("生产装配必须传入权限探针", bridge.contains("granted = { engine.granted() }"))
        assertTrue("生产装配必须传入账探针", bridge.contains("ledger = { engine.ledger() }"))
        // 负例自证：旧 Boolean 提前求值形状与「先算再传」形状都必须被抓到；惰性写法不误伤。
        assertTrue(
            "旧提前求值形状必须被抓到",
            hasEagerSystemAvailable("val blocked = ports.blockedFor(source, engine.granted(), engine.available())"),
        )
        assertTrue(
            "先求值再传也必须被抓到",
            hasEagerSystemAvailable("val ok = systemAvailable()\nports.blockedFor(source, granted(), ok)"),
        )
        assertFalse(
            "惰性写法不该误伤",
            hasEagerSystemAvailable("val blocked = ports.blockedFor(source, granted(), systemAvailable)"),
        )

        val selector = localSources()["SpeechPortSelector"]!!
        val lazyBody = selector.substringAfter("systemAvailable: () -> Boolean,")
            .substringBefore("fun blockedFor(\n        preferred: VoiceSource,\n        granted: Boolean,\n        systemAvailable: Boolean,")
        assertTrue("读不到惰性重载方法体", lazyBody.contains("preferred == VoiceSource.SYSTEM"))
        assertTrue(
            "权限必须先于能力",
            lazyBody.indexOf("!granted -> VoiceFailure.PERMISSION") in
                0 until lazyBody.indexOf("preferred == VoiceSource.SYSTEM"),
        )
        assertTrue(
            "探针只在 SYSTEM 分支内调用",
            lazyBody.indexOf("!systemAvailable()") > lazyBody.indexOf("preferred == VoiceSource.SYSTEM"),
        )
        assertEquals("惰性重载里探针只该出现一次", 1, Regex("systemAvailable\\(\\)").findAll(lazyBody).count())
        assertTrue("Boolean 重载必须保留并委托惰性重载", selector.contains("blockedFor(preferred, granted) { systemAvailable }"))
    }

    /** 提前求值判据：start 方法体里既不许直接出现 engine.available()，也不许先扫探针或放弃惰性传参。 */
    private fun hasEagerSystemAvailable(startBody: String): Boolean =
        startBody.contains("engine.available()") ||
            startBody.contains("systemAvailable()") ||
            !Regex("ports\\.blockedFor\\(\\s*source\\s*,\\s*granted\\(\\)\\s*,\\s*systemAvailable\\s*\\)")
                .containsMatchIn(startBody)

    private fun rootFile(rel: String): File = listOf(
        File(rel), File("app/$rel"), File("../$rel"), File("../../$rel"),
    ).firstOrNull { it.isFile } ?: throw AssertionError("读不到仓库根文件 $rel")

    private fun hits(sources: Map<String, String>, shapes: List<String>): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        sources.forEach { (name, src) ->
            shapes.forEach { tok -> if (src.contains(tok)) out += name to tok }
        }
        return out
    }

    private fun hasComposeHeavyShape(src: String): Boolean = COMPOSE_HEAVY_SHAPES.any { src.contains(it) }

    companion object {
        /** 第 1493 批：组合期直调同步安装/重复调用的旧形状。 */
        private val COMPOSE_HEAVY_SHAPES = listOf(
            "ensureLocalModel()",
            "engine.localState()",
            "engine.installed()",
            "LaunchedEffect(Unit)",
            "mutableStateOf(engine.ensureLocalModel())",
        )
        private val NETWORK_SHAPES = listOf(
            "java.net.", "HttpURLConnection", "OkHttp", "Retrofit", "Volley", "DownloadManager",
            "http://", "https://", "upload", "Socket(", "WebView(",
        )
        private val AUDIO_DISK_SHAPES = listOf(
            ".wav", ".pcm", ".mp3", ".m4a", ".aac", ".ogg", ".amr", ".3gp",
            // 693 判据精化：只引用 MediaRecorder.AudioSource.MIC 这个 @IntDef 常量并不录音，
            // 用整词 "MediaRecorder" 扫会把常量引用误判成落盘（假红拦好改动）。
            // 改成拦真正的「构造录音器 + 设输出文件」形状，比原来更严。
            "MediaRecorder(", "setOutputFile(", "setOutputFormat(", "setAudioEncoder(",
            "FileOutputStream", "openFileOutput", "cacheDir",
            "externalCacheDir", "writeBytes(", "createTempFile",
        )
    }
}
