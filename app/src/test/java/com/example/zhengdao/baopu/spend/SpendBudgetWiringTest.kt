// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百一十七批 · 外发花费预算的接线判据（真工具/真评测执行器 + 预算夹具）。
//
// 逐条对应派工单判据：
//   ① 超预算夹具 ⇒ 外发被拦且有卡（生图 / 视觉 / 评测 V35 三条路各自 0 请求）
//   ② 预算内 ⇒ 正常发，账里一行 usage（动作名＋单位数）
//   ⑤ 未批准外发（CONFIRM 未过）⇒ 0 外发、0 花费（705 V36a 口径）
//   ③ 拨盘改档即时生效（同一 store 实例下一判就变）
//   ⑥ 不接管 GuardPipeline 判定（源码断言管线/风险矩阵不出现 717 预算符号）
//   ④ 读数进状态摘要（689 同源：StateSummaryWiring.attach 默认读 SpendBudgetRuntime.summaryLine）
package com.example.zhengdao.baopu.spend

import com.example.zhengdao.baopu.LlmProtocol
import com.example.zhengdao.baopu.PlanRules
import com.example.zhengdao.baopu.PlanRules.PlanItem
import com.example.zhengdao.baopu.Provider
import com.example.zhengdao.baopu.agent.GenerateImage
import com.example.zhengdao.baopu.agent.GenerateImageTool
import com.example.zhengdao.baopu.agent.GuardPipeline
import com.example.zhengdao.baopu.agent.PortraitAppearanceTool
import com.example.zhengdao.baopu.agent.ToolCall
import com.example.zhengdao.baopu.agent.ToolOutcome
import com.example.zhengdao.baopu.agent.ToolRegistry
import com.example.zhengdao.baopu.agent.VisionPort
import com.example.zhengdao.baopu.eval.EvalCase
import com.example.zhengdao.baopu.eval.EvalConfig
import com.example.zhengdao.baopu.eval.EvalHarness
import com.example.zhengdao.baopu.portrait.PortraitFixtures
import com.example.zhengdao.baopu.portrait.PortraitLedger
import com.example.zhengdao.baopu.safety.DiaryEvent
import com.example.zhengdao.baopu.safety.DiaryKind
import com.example.zhengdao.baopu.state.summary.StateSummaryWiring
import com.example.zhengdao.testkit.TempSandbox
import java.io.File
import java.time.ZoneOffset
import java.util.Base64
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SpendBudgetWiringTest {

    private class MemoryStorage(var raw: String? = null) : SpendBudgetStorage {
        override fun read(): String? = raw
        override fun write(json: String) {
            raw = json
        }
    }

    private class FakePort(var reply: String = "银发蓝瞳，白裙。") : VisionPort {
        var calls = 0
        override fun describe(imageDataUrl: String, prompt: String): String {
            calls++
            return reply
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

    // ── 生图：超预算 0 请求＋出卡；预算内 2 请求＋一行 usage ──────────────────

    private fun imageEnv(root: File) = GenerateImageTool.Env(
        provider = Provider(
            id = "gemini",
            label = "Gemini",
            protocol = LlmProtocol.GEMINI_NATIVE,
            baseUrl = "http://127.0.0.1:${server.port}/v1beta",
            model = GenerateImage.PREFERRED_PRO,
            apiKey = "k",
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

    @Test
    fun `生图_超预算夹具_外发被拦且有卡_0请求`() = TempSandbox.use("zd717-image-block") { dir ->
        val w = weights()
        val store = SpendBudgetStore(MemoryStorage())
        store.setDailyLimit(4)
        store.setWeeklyLimit(8)
        store.record(SpendAction.IMAGE_GENERATION, w.weightOf(SpendAction.IMAGE_GENERATION), "已画一张", fixedNow)
        install(store)
        imageEnv(dir)
        val out = GenerateImageTool.run(dir, "画一只猫", "1:1", 1, null)
        assertTrue("超预算必须 Failed（不静默降级）", out is ToolOutcome.Failed)
        val text = (out as ToolOutcome.Failed).error
        assertTrue("回执就是那张卡：$text", text.contains("预算已用尽") && text.contains("本周已用：") && text.contains("本轮预计："))
        assertEquals("模型清单/生图一个请求都不许发", 0, server.requestCount)
        assertEquals("被拦不记账", 1, store.rows().size)
        assertEquals("预算已用尽", SpendBudgetRuntime.card.value?.title())
    }

    @Test
    fun `生图_预算内_正常发_账里一行usage`() = TempSandbox.use("zd717-image-ok") { dir ->
        val w = weights()
        val store = SpendBudgetStore(MemoryStorage())
        install(store)
        imageEnv(dir)
        server.enqueue(modelsResponse())
        server.enqueue(imageResponse())
        val out = GenerateImageTool.run(dir, "画一只猫", "1:1", 1, null)
        assertTrue("预算内应成功：$out", out is ToolOutcome.Ok)
        assertEquals("先拉清单再画一张：恰好 2 个请求", 2, server.requestCount)
        val rows = store.rows()
        assertEquals("账里恰好一行 usage", 1, rows.size)
        assertEquals(SpendAction.IMAGE_GENERATION, rows[0].action)
        assertEquals(w.weightOf(SpendAction.IMAGE_GENERATION), rows[0].units)
        assertTrue("usage 备注带动作名", rows[0].note.contains("generate_image"))
    }

    // ── 视觉：超预算 0 请求＋出卡；预算内 1 请求＋一行 usage ──────────────────

    private fun visionEnv(port: FakePort) = PortraitAppearanceTool.Env(
        visionSupported = true,
        modelId = "test-vision-model",
        port = port,
        decoder = PortraitFixtures.IMAGE_IO_DECODER,
        now = { fixedNow },
    ).also { PortraitAppearanceTool.env = it }

    private fun writePortrait(ws: File): String {
        val rel = "立绘/half.png"
        val f = File(ws, rel)
        f.parentFile?.mkdirs()
        PortraitFixtures.writePng(PortraitFixtures.HALF, f)
        return rel
    }

    @Test
    fun `视觉_超预算夹具_外发被拦且有卡_0请求`() = TempSandbox.use("zd717-vision-block") { dir ->
        val ws = File(dir, "ws").apply { mkdirs() }
        val rel = writePortrait(ws)
        val w = weights()
        val store = SpendBudgetStore(MemoryStorage())
        store.setDailyLimit(4)
        store.setWeeklyLimit(8)
        store.record(SpendAction.IMAGE_GENERATION, w.weightOf(SpendAction.IMAGE_GENERATION), "已画一张", fixedNow)
        install(store)
        val port = FakePort()
        visionEnv(port)
        val out = PortraitAppearanceTool.appearanceSpec { ws }.executor(
            JSONObject().put("action", "describe").put("path", rel),
        )
        assertTrue("超预算必须 Failed", out is ToolOutcome.Failed)
        val text = (out as ToolOutcome.Failed).error
        assertTrue("卡上要有本周用量与本轮预计：$text", text.contains("预算已用尽") && text.contains("本周已用：") && text.contains("本轮预计："))
        assertEquals("视觉模型零请求", 0, port.calls)
        val accounts = PortraitLedger.accounts(ws)
        assertTrue("外貌账本记一行未外发", accounts.any { !it.sentOut && it.note.contains("预算已用尽") })
        assertEquals("花费账本不增行", 1, store.rows().size)
    }

    @Test
    fun `视觉_预算内_正常发_账里一行usage`() = TempSandbox.use("zd717-vision-ok") { dir ->
        val ws = File(dir, "ws").apply { mkdirs() }
        val rel = writePortrait(ws)
        val w = weights()
        val store = SpendBudgetStore(MemoryStorage())
        install(store)
        val port = FakePort()
        visionEnv(port)
        val out = PortraitAppearanceTool.appearanceSpec { ws }.executor(
            JSONObject().put("action", "describe").put("path", rel),
        )
        assertTrue("预算内应成功：$out", out is ToolOutcome.Ok)
        assertEquals("视觉模型恰好一次请求", 1, port.calls)
        val rows = store.rows()
        assertEquals("账里恰好一行 usage", 1, rows.size)
        assertEquals(SpendAction.VISION_DESCRIBE, rows[0].action)
        assertEquals(w.weightOf(SpendAction.VISION_DESCRIBE), rows[0].units)
        assertTrue("usage 备注带动作名", rows[0].note.contains("portrait_appearance"))
    }

    // ── 评测 V35 通道：超预算 0 请求＋出卡；预算内 1 请求＋一行 usage ──────────

    private fun evalCase() = EvalCase(
        id = "717-case",
        note = "717 预算夹具",
        prompt = "只回一个字：好",
        maxSteps = 1,
        files = emptyList(),
        asserts = emptyList(),
    )

    private fun evalConfig() = EvalConfig(
        baseUrl = "http://127.0.0.1:${server.port}",
        model = "m",
        apiKey = "k",
        timeoutSeconds = 5,
    )

    @Test
    fun `评测V35_超预算夹具_外发被拦且有卡_0请求`() {
        val w = weights()
        val store = SpendBudgetStore(MemoryStorage())
        store.record(SpendAction.IMAGE_GENERATION, store.dailyLimit(), "先把今日额度用满", fixedNow)
        install(store)
        val res = EvalHarness.runCase(evalCase(), evalConfig())
        assertFalse("超预算不得算通过", res.ok)
        val why = res.failures.joinToString("\n")
        assertTrue("失败原因就是那张卡：$why", why.contains("预算已用尽") && why.contains("本周已用：") && why.contains("本轮预计："))
        assertEquals("评测通道一个请求都不许发", 0, server.requestCount)
        assertNull("被拦连临时目录都不建", res.dir)
        assertEquals("被拦不记账", 1, store.rows().size)
        assertTrue(w.weightOf(SpendAction.EVAL_V35) > 0)
        assertEquals("预算已用尽", SpendBudgetRuntime.card.value?.title())
    }

    @Test
    fun `评测V35_预算内_正常发_账里一行usage`() {
        val w = weights()
        val store = SpendBudgetStore(MemoryStorage())
        install(store)
        val body = """{"choices":[{"message":{"content":"好"}}],"usage":{"prompt_tokens":1,"completion_tokens":1}}"""
        server.enqueue(MockResponse.Builder().code(200).setHeader("Content-Type", "application/json").body(body).build())
        val res = EvalHarness.runCase(evalCase(), evalConfig())
        // EvalHarness 的临时目录由它自建：本测试负责收干净（607 水位不涨）。
        res.dir?.deleteRecursively()
        assertTrue("预算内应跑通：${res.failures}", res.ok)
        assertEquals("评测通道恰好一个请求", 1, server.requestCount)
        val rows = store.rows()
        assertEquals("账里恰好一行 usage", 1, rows.size)
        assertEquals(SpendAction.EVAL_V35, rows[0].action)
        assertEquals(w.weightOf(SpendAction.EVAL_V35), rows[0].units)
        assertTrue("usage 备注带动作名", rows[0].note.contains("eval:"))
    }

    // ── ⑤ 未批准外发（CONFIRM 未过）⇒ 0 外发、0 花费（705 V36a 口径）──────────

    @Test
    fun `未批准外发_负例仍成立_0外发0花费`() = TempSandbox.use("zd717-unapproved") { dir ->
        val ws = File(dir, "ws").apply { mkdirs() }
        val rel = writePortrait(ws)
        val store = SpendBudgetStore(MemoryStorage())
        install(store) // 预算很宽：如果工具被执行，一定会记账
        val port = FakePort()
        visionEnv(port)
        val reg = ToolRegistry(com.example.zhengdao.baopu.agent.InMemoryToolPrefs())
        reg.currentSessionId = 717L
        reg.unlockStore().unlock(717L, com.example.zhengdao.baopu.agent.ToolGroup.values().toList())
        reg.register(PortraitAppearanceTool.appearanceSpec { ws })
        val pipeline = GuardPipeline(reg, { ws }, { null })
        val call = ToolCall(
            id = "c-717",
            name = "portrait_appearance",
            arguments = JSONObject().put("action", "describe").put("path", rel),
        )
        val result = pipeline.execute(call) { _, _ -> null }
        assertTrue("CONFIRM 工具未批准 ⇒ 必须停在 NeedsConfirm：$result", result is GuardPipeline.Result.NeedsConfirm)
        assertEquals("未批准：0 外发", 0, port.calls)
        assertTrue("未批准：0 花费", store.rows().isEmpty())
        assertNull("未批准：也不该出预算卡", SpendBudgetRuntime.card.value)
    }

    // ── ③ 拨盘改档即时生效 ──────────────────────────────────────────────────

    @Test
    fun `拨盘改档即时生效_同一实例下一判就变`() {
        val w = weights()
        val store = SpendBudgetStore(MemoryStorage())
        repeat(4) { store.record(SpendAction.VISION_DESCRIBE, 1, "已发", fixedNow) }
        install(store)
        assertTrue("默认日上限 20 ⇒ 放行", SpendBudgetRuntime.guard(SpendAction.VISION_DESCRIBE, 1) is SpendVerdict.Allow)
        store.setDailyLimit(4)
        assertTrue("拨盘改到 4 ⇒ 立刻拦下（不重启）", SpendBudgetRuntime.guard(SpendAction.VISION_DESCRIBE, 1) is SpendVerdict.Blocked)
        store.setDailyLimit(20)
        assertTrue("再调回 20 ⇒ 立刻放行", SpendBudgetRuntime.guard(SpendAction.VISION_DESCRIBE, 1) is SpendVerdict.Allow)
        assertEquals("改档不动记账", 4, store.rows().size)
        assertTrue(w.weightOf(SpendAction.VISION_DESCRIBE) > 0)
    }

    // ── 读数进状态摘要（689 同源，不另造出口）─────────────────────────────────

    @Test
    fun `状态摘要_带外发花费读数_没安装不插段`() {
        val store = SpendBudgetStore(MemoryStorage())
        store.setDailyLimit(20)
        store.setWeeklyLimit(80)
        store.record(SpendAction.VISION_DESCRIBE, 1, "已发", fixedNow)
        install(store)
        StateSummaryWiring.attach(
            diary = { listOf(DiaryEvent(DiaryKind.ACTION, fixedNow, "值守", "写入汇总表", "成功")) },
            ledger = { emptyList() },
            unlearned = { emptyList() },
        )
        val note = StateSummaryWiring.ackNote(
            listOf(PlanItem(text = "整理材料", status = PlanRules.STATUS_TODO)),
            "整理报表",
        )
        assertTrue("状态摘要要带外发花费读数：$note", note.contains("外发花费：本周 1/80 单位（今日 1/20，账 1 行）"))
        assertTrue("与 689 同一注入点（[状态摘要]）", note.contains(StateSummaryWiring.PREFIX))

        SpendBudgetRuntime.resetForTest()
        val plain = StateSummaryWiring.ackNote(
            listOf(PlanItem(text = "整理材料", status = PlanRules.STATUS_TODO)),
            "整理报表",
        )
        assertFalse("没安装预算运行时 ⇒ 不插花费段", plain.contains("外发花费"))
    }

    // ── ⑥ / 源码断言：管线不被接管；三处接闸；拨盘与摘要接线在位 ──────────────

    private fun codeOnly(src: String): String =
        src.split("\n").joinToString("\n") { it.substringBefore("//") }
            .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")

    private fun read(rel: String): String = codeOnly(repoFile(rel).readText())

    @Test
    fun `源码断言_不改GuardPipeline与RiskMatrix判定_只加建议性预算闸`() {
        val pipeline = read("src/main/java/com/example/zhengdao/baopu/agent/GuardPipeline.kt")
        val risk = read("src/main/java/com/example/zhengdao/baopu/RiskMatrix.kt")
        listOf("SpendBudgetRuntime", "SpendGate", "SpendAction", "SpendBudgetStore").forEach { token ->
            assertFalse("GuardPipeline 不许接预算闸（预算闸只在工具内）", pipeline.contains(token))
            assertFalse("RiskMatrix 不许接预算闸", risk.contains(token))
        }
    }

    @Test
    fun `源码断言_三类外发与拨盘与摘要都真的接了线`() {
        val image = read("src/main/java/com/example/zhengdao/baopu/agent/tools/GenerateImageTool.kt")
        assertTrue(image.contains("SpendBudgetRuntime.guard(SpendAction.IMAGE_GENERATION"))
        assertTrue(image.contains("SpendBudgetRuntime.record(SpendAction.IMAGE_GENERATION"))
        assertTrue("先查预算再拉模型清单（清单也是外发）", image.indexOf("SpendBudgetRuntime.guard(SpendAction.IMAGE_GENERATION") < image.indexOf("resolveModel(e)"))

        val vision = read("src/main/java/com/example/zhengdao/baopu/agent/tools/PortraitAppearanceTool.kt")
        assertTrue(vision.contains("SpendBudgetRuntime.guard(SpendAction.VISION_DESCRIBE"))
        assertTrue(vision.contains("SpendBudgetRuntime.record(SpendAction.VISION_DESCRIBE"))
        assertTrue("先查预算再调视觉模型", vision.indexOf("SpendBudgetRuntime.guard(SpendAction.VISION_DESCRIBE") < vision.indexOf("e.port.describe("))

        val eval = read("src/main/java/com/example/zhengdao/baopu/eval/EvalHarness.kt")
        assertTrue(eval.contains("SpendBudgetRuntime.guard(SpendAction.EVAL_V35"))
        assertTrue(eval.contains("SpendBudgetRuntime.record(SpendAction.EVAL_V35"))
        val gateTest = read("src/test/java/com/example/zhengdao/baopu/eval/EvalGateTest.kt")
        assertTrue("V35 通道（EvalGateTest）走的就是这个 EvalHarness.runCase", gateTest.contains("EvalHarness.runCase"))

        val runtime = read("src/main/java/com/example/zhengdao/baopu/BaopuRuntime.kt")
        assertTrue(runtime.contains("installSpendBudget(appCtx)"))
        assertTrue(runtime.contains("SpendBudgetRuntime.install("))
        assertTrue(runtime.contains("SpendWeights.parse("))

        val settings = read("src/main/java/com/example/zhengdao/ui/SettingsScreen.kt")
        assertTrue("拨盘落设置页", settings.contains("SpendBudgetDialRow()"))
        val row = read("src/main/java/com/example/zhengdao/ui/baopu/SpendBudgetDialRow.kt")
        assertTrue("拨盘复用 640 的 Slider 房型", row.contains("valueRange = range") && row.contains("steps = steps"))
        assertTrue("拨盘读写同一份进程级账本", row.contains("BaopuRuntime.spendBudgetStore(context)"))

        val wiring = read("src/main/java/com/example/zhengdao/baopu/state/summary/StateSummaryWiring.kt")
        assertTrue("读数进 689 同一摘要口", wiring.contains("SpendBudgetRuntime.summaryLine()"))
        val screenRaw = repoFile("src/main/java/com/example/zhengdao/ui/baopu/BaopuScreen.kt").readText()
        assertTrue("预算已用尽卡宿主在抱朴页", screenRaw.contains("SpendBudgetCardHost()"))
        assertTrue("卡片宿主独立文件，承载卡面", repoFile("src/main/java/com/example/zhengdao/ui/baopu/SpendBudgetCard.kt").readText().contains("AlertDialog("))
    }
}