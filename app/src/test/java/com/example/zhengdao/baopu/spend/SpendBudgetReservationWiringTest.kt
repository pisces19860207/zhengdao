// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百批 · 真调用点故障注入与真实并发（MockWebServer / FakePort，不 mock 预算闸）。
package com.example.zhengdao.baopu.spend

import com.example.zhengdao.baopu.LlmProtocol
import com.example.zhengdao.baopu.KeySaveSpFake
import com.example.zhengdao.baopu.Provider
import com.example.zhengdao.baopu.agent.GenerateImage
import com.example.zhengdao.baopu.agent.GenerateImageTool
import com.example.zhengdao.baopu.agent.PortraitAppearanceTool
import com.example.zhengdao.baopu.agent.ToolOutcome
import com.example.zhengdao.baopu.eval.EvalCase
import com.example.zhengdao.baopu.eval.EvalConfig
import com.example.zhengdao.baopu.eval.EvalHarness
import com.example.zhengdao.baopu.portrait.PortraitFixtures
import com.example.zhengdao.baopu.state.summary.StateSummaryWiring
import com.example.zhengdao.testkit.TempSandbox
import java.io.File
import java.time.ZoneOffset
import java.util.Base64
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SpendBudgetReservationWiringTest {

    private class FaultyStorage(var raw: String? = null) : SpendBudgetStorage {
        var writes = 0
        var failFromWrite: Int = Int.MAX_VALUE
        override fun read(): String? = raw
        override fun write(json: String) {
            writes++
            if (writes >= failFromWrite) throw IllegalStateException("注入：第 $writes 次写盘失败")
            raw = json
        }
    }

    private class FakePort(var shouldThrow: Boolean = false) : com.example.zhengdao.baopu.agent.VisionPort {
        var calls = 0
        override fun describe(imageDataUrl: String, prompt: String): String {
            calls++
            if (shouldThrow) throw IllegalStateException("注入：视觉模型发送失败")
            return "银发蓝瞳，白裙。"
        }
    }

    private val fixedNow = 1_767_000_000_000L
    private val zone = ZoneOffset.UTC
    private var oldImageEnv: GenerateImageTool.Env? = null
    private lateinit var server: MockWebServer

    private val png: ByteArray = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==",
    )

    private fun repoFile(rel: String): File = File(rel).let { if (it.exists()) it else File("app/$rel") }

    private fun weights(): SpendWeights =
        SpendWeights.parse(repoFile("src/main/assets/baopu/spend/weights.json").readText())

    private fun install(store: SpendBudgetStore) {
        SpendBudgetRuntime.install(store, weights(), now = { fixedNow }, zone = zone)
    }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start(java.net.InetAddress.getByName("127.0.0.1"), 0)
        oldImageEnv = GenerateImageTool.env
        SpendBudgetRuntime.resetForTest()
    }

    @After
    fun tearDown() {
        GenerateImageTool.env = oldImageEnv
        PortraitAppearanceTool.env = null
        SpendBudgetRuntime.resetForTest()
        StateSummaryWiring.resetForTest()
        server.close()
    }

    private fun imageEnv(root: File) = GenerateImageTool.Env(
        provider = Provider(
            id = "gemini", label = "Gemini", protocol = LlmProtocol.GEMINI_NATIVE,
            baseUrl = "http://127.0.0.1:${server.port}/v1beta",
            model = GenerateImage.PREFERRED_PRO, apiKey = "k",
        ),
        artifactDir = { File(it, "产物") },
        now = { fixedNow },
    ).also { GenerateImageTool.env = it }

    private fun modelsResponse(): MockResponse {
        val id = GenerateImage.PREFERRED_PRO
        val body = """{"models":[{"name":"models/$id","displayName":"$id","supportedGenerationMethods":["generateContent"]}]}"""
        return MockResponse.Builder().code(200).setHeader("Content-Type", "application/json").body(body).build()
    }

    private fun imageResponse(): MockResponse {
        val b64 = Base64.getEncoder().encodeToString(png)
        val body = """{"candidates":[{"content":{"parts":[{"text":"好了"},{"inlineData":{"mimeType":"image/png","data":"$b64"}}]},"finishReason":"STOP"}]}"""
        return MockResponse.Builder().code(200).setHeader("Content-Type", "application/json").body(body).build()
    }

    private fun writePortrait(ws: File): String {
        val rel = "立绘/half.png"
        val f = File(ws, rel)
        f.parentFile?.mkdirs()
        PortraitFixtures.writePng(PortraitFixtures.HALF, f)
        return rel
    }

    private fun visionEnv(port: FakePort) = PortraitAppearanceTool.Env(
        visionSupported = true, modelId = "test-vision-model", port = port,
        decoder = PortraitFixtures.IMAGE_IO_DECODER, now = { fixedNow },
    ).also { PortraitAppearanceTool.env = it }

    private fun evalCase() = EvalCase(
        id = "1500-case", note = "1500 预算夹具", prompt = "只回一个字：好",
        maxSteps = 1, files = emptyList(), asserts = emptyList(),
    )

    private fun evalConfig() = EvalConfig(
        baseUrl = "http://127.0.0.1:${server.port}", model = "m", apiKey = "k", timeoutSeconds = 5,
    )

    // ── send 失败释放预占；重试成功只记一次 ──────────────────────────────────

    @Test
    fun `Prefs写盘_commit返回false即使内存已更新也必须拒收`() {
        val payload = """{"dailyLimit":4,"gateEnabled":true}"""
        val failed = KeySaveSpFake(
            failKeys = setOf("budget"),
            updateMemoryWhenCommitFails = true,
        )
        val failedStorage = PrefsSpendBudgetStorage(failed)
        val error = assertThrows(IllegalStateException::class.java) { failedStorage.write(payload) }
        assertTrue("必须命中写盘失败：${error.message}", error.message.orEmpty().contains("写盘失败"))
        assertEquals("复刻真 SP 语义：失败时内存已更新，不能靠读回发现", payload, failed.getDirect("budget"))

        val ok = KeySaveSpFake()
        val okStorage = PrefsSpendBudgetStorage(ok)
        okStorage.write(payload)
        assertEquals(payload, okStorage.read())
        assertTrue("生产路径必须真的调用 commit", ok.commitLog.any { it.first == "budget" && it.second })
    }

    @Test
    fun `生图_发送失败释放未决预占_重试成功只扣一次`() = TempSandbox.use("zd1500-image-release") { dir ->
        val storage = FaultyStorage()
        val store = SpendBudgetStore(storage)
        install(store)
        imageEnv(dir)
        server.enqueue(modelsResponse())
        server.enqueue(MockResponse.Builder().code(500).body("err").build())
        val failed = GenerateImageTool.run(dir, "画一只猫", "1:1", 1, null)
        assertTrue("500 必须失败", failed is ToolOutcome.Failed)
        assertEquals("0 未决预占（已释放）", 0, store.pendingRows().size)
        assertEquals("失败不记账", 0, store.rows().size)

        server.enqueue(modelsResponse())
        server.enqueue(imageResponse())
        val ok = GenerateImageTool.run(dir, "画一只猫", "1:1", 1, null)
        assertTrue("重试成功：$ok", ok is ToolOutcome.Ok)
        assertEquals("两次运行共 4 个请求", 4, server.requestCount)
        assertEquals("只记一行 usage", 1, store.rows().size)
        assertEquals(weights().weightOf(SpendAction.IMAGE_GENERATION), store.rows()[0].units)
    }

    @Test
    fun `视觉_发送异常释放预占_下一轮成功`() = TempSandbox.use("zd1500-vision-release") { dir ->
        val ws = File(dir, "ws").apply { mkdirs() }
        val rel = writePortrait(ws)
        val storage = FaultyStorage()
        val store = SpendBudgetStore(storage)
        install(store)
        val port = FakePort(shouldThrow = true)
        visionEnv(port)
        val args = JSONObject().put("action", "describe").put("path", rel)
        val failed = PortraitAppearanceTool.appearanceSpec { ws }.executor(args)
        assertTrue(failed is ToolOutcome.Failed)
        assertEquals("0 未决预占", 0, store.pendingRows().size)
        assertEquals("失败不记账", 0, store.rows().size)
        port.shouldThrow = false
        val ok = PortraitAppearanceTool.appearanceSpec { ws }.executor(args)
        assertTrue("重试成功：$ok", ok is ToolOutcome.Ok)
        assertEquals(2, port.calls)
        assertEquals("成功只记一行", 1, store.rows().size)
    }

    // ── 权重坏 fail-closed：三路外发 0 请求 ──────────────────────────────────

    @Test
    fun `权重坏_failClosed_三路外发0请求且状态明确`() = TempSandbox.use("zd1500-fail-closed") { dir ->
        val ws = File(dir, "ws").apply { mkdirs() }
        val rel = writePortrait(ws)
        SpendBudgetRuntime.installFailClosed("权重表 schema 不支持")
        imageEnv(dir)
        val out = GenerateImageTool.run(dir, "画一只猫", "1:1", 1, null)
        assertTrue(out is ToolOutcome.Failed)
        assertTrue((out as ToolOutcome.Failed).error.contains("schema"))
        assertEquals("生图 0 请求", 0, server.requestCount)

        val port = FakePort()
        visionEnv(port)
        val vOut = PortraitAppearanceTool.appearanceSpec { ws }.executor(
            JSONObject().put("action", "describe").put("path", rel),
        )
        assertTrue(vOut is ToolOutcome.Failed)
        assertEquals("视觉 0 请求", 0, port.calls)

        val res = EvalHarness.runCase(evalCase(), evalConfig())
        assertFalse("评测不得通过", res.ok)
        assertNull("评测不建临时目录", res.dir)
        assertTrue(res.failures.joinToString("\n").contains("schema"))
        assertEquals("评测 0 请求", 0, server.requestCount)
        assertEquals(SpendBudgetStatus.State.FAIL_CLOSED, SpendBudgetRuntime.status.value.state)
    }

    // ── commit 失败：拒绝外发、未决预占留盘、重启重放 ──────────────────────────

    @Test
    fun `评测_commit写盘失败_拒绝外发_未决预占留盘可重放`() {
        val storage = FaultyStorage()
        val store = SpendBudgetStore(storage)
        install(store) // 第 1 次写 = 初始化上限
        storage.failFromWrite = storage.writes + 2 // 第 2 次写(reserve)成功，第 3 次写(commit)失败
        val res = EvalHarness.runCase(evalCase(), evalConfig())
        assertFalse("commit 失败必须拒绝外发", res.ok)
        assertTrue(res.failures.joinToString("\n").contains("提交失败"))
        assertNull("未建临时目录", res.dir)
        assertEquals("评测 0 请求", 0, server.requestCount)
        assertEquals("重启后未决预占仍恢复", 1, SpendBudgetStore(storage).pendingRows().size)
        // 恢复写盘后重放 commit 恰好记一行
        storage.failFromWrite = Int.MAX_VALUE
        val replay = SpendBudgetStore(storage)
        val pendingId = replay.pendingRows().single().requestId
        assertEquals(SpendSettleResult.Settled(weights().weightOf(SpendAction.EVAL_V35)), replay.commit(pendingId))
        assertTrue(replay.commit(pendingId) is SpendSettleResult.AlreadySettled)
        assertEquals(1, replay.rows().size)
    }

    // ── 真并发：8 线程同时生图，额度 8 ⇒ 恰好 2 成功 ──────────────────────────

    @Test
    fun `真并发生图_8线程抢8单位额度_最多2次成功不超额`() = TempSandbox.use("zd1500-image-conc") { dir ->
        val storage = FaultyStorage()
        val store = SpendBudgetStore(storage)
        store.setDailyLimit(8)
        store.setWeeklyLimit(8)
        install(store)
        imageEnv(dir)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.url.encodedPath.endsWith("/models")) modelsResponse() else imageResponse()
        }
        val threads = 8
        val start = CountDownLatch(1)
        val done = CountDownLatch(threads)
        val pool = Executors.newFixedThreadPool(threads)
        val okCount = AtomicInteger(0)
        val blockedCount = AtomicInteger(0)
        val other = Collections.synchronizedList(mutableListOf<String>())
        try {
            repeat(threads) { i ->
                pool.submit {
                    try {
                        start.await()
                        when (val out = GenerateImageTool.run(dir, "并发画第 $i 只猫", "1:1", 1, null)) {
                            is ToolOutcome.Ok -> okCount.incrementAndGet()
                            is ToolOutcome.Failed -> {
                                if (out.error.contains("预算已用尽")) blockedCount.incrementAndGet()
                                else other += out.error
                            }
                            is ToolOutcome.Rejected -> other += out.reason
                        }
                    } finally {
                        done.countDown()
                    }
                }
            }
            start.countDown()
            assertTrue("所有线程跑完", done.await(60, TimeUnit.SECONDS))
        } finally {
            pool.shutdownNow()
        }
        assertEquals("日上限 8 / 每图 4 ⇒ 恰好 2 次成功（blocked=${blockedCount.get()}, other=$other, reqs=${server.requestCount}）", 2, okCount.get())
        assertEquals("其余 6 次被预算闸拦下", 6, blockedCount.get())
        assertTrue("不能有非预算失败：$other", other.isEmpty())
        assertEquals("2 次成功 × 2 请求 = 4 个 HTTP 请求", 4, server.requestCount)
        assertEquals("账本 2 行", 2, store.rows().size)
        assertEquals("总扣 8 单位", 8L, store.usedDaily(fixedNow, zone))
        assertTrue(store.summaryLine(fixedNow, zone, "单位").contains("本周 8/8 单位"))
        assertEquals(0, store.pendingRows().size)
    }

    // ── 1523：账本损坏 fail-closed，真实生图路径 0 请求且不覆盖原盘 ──────────────

    @Test
    fun `损坏账本_生图零请求不覆盖原盘不清账`() = TempSandbox.use("zd1523-corrupt-outbound") { dir ->
        val storage = FaultyStorage()
        val good = SpendBudgetStore(storage)
        good.record(SpendAction.IMAGE_GENERATION, 4, "原账不能丢", fixedNow)
        val saved = storage.raw!!
        val writesBefore = storage.writes
        val dirty = """{"dailyLimit":20,"weeklyLimit":80,"gateEnabled":true}"""
        storage.raw = dirty
        val broken = SpendBudgetStore(storage)
        assertTrue("缺必需数组判 CORRUPT", broken.isCorrupt())
        install(broken)
        imageEnv(dir)
        val out = GenerateImageTool.run(dir, "画一只猫", "1:1", 1, null)
        assertTrue("损坏账本必须拒绝外发：$out", out is ToolOutcome.Failed)
        assertTrue("回执写明损坏", (out as ToolOutcome.Failed).error.contains("损坏"))
        assertEquals("模型清单与生图一个请求都不许发", 0, server.requestCount)
        assertEquals("损坏期间 0 次写盘", writesBefore, storage.writes)
        assertEquals("原坏盘一字未改", dirty, storage.raw)
        assertTrue("历史原账未清账", saved.contains("原账不能丢"))
    }
}
