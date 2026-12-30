// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百二十六批 · 外发预算提交失败处理 / 子操作幂等 / 未决预占恢复判据（零新增墙钟）。
package com.example.zhengdao.baopu.spend

import com.example.zhengdao.baopu.LlmProtocol
import com.example.zhengdao.baopu.Provider
import com.example.zhengdao.baopu.agent.GenerateImage
import com.example.zhengdao.baopu.agent.GenerateImageTool
import com.example.zhengdao.baopu.agent.PortraitAppearanceTool
import com.example.zhengdao.baopu.agent.ToolOutcome
import com.example.zhengdao.baopu.agent.VisionPort
import com.example.zhengdao.baopu.eval.EvalCase
import com.example.zhengdao.baopu.eval.EvalConfig
import com.example.zhengdao.baopu.eval.EvalHarness
import com.example.zhengdao.baopu.portrait.PortraitFixtures
import com.example.zhengdao.baopu.portrait.PortraitLedger
import com.example.zhengdao.testkit.TempSandbox
import java.io.File
import java.time.ZoneOffset
import java.util.Base64
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SpendBudgetSettleIdempotencyTest {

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

    private class CountingPort(var reply: String = "银发蓝瞳，白裙。") : VisionPort {
        var calls = 0
        override fun describe(imageDataUrl: String, prompt: String): String {
            calls++
            return reply
        }
    }

    private val fixedNow = 1_767_000_000_000L
    private val zone = ZoneOffset.UTC
    private val png: ByteArray = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==",
    )
    private lateinit var server: MockWebServer
    private var oldImageEnv: GenerateImageTool.Env? = null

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

    private fun visionEnv(port: CountingPort, ws: File) = PortraitAppearanceTool.Env(
        visionSupported = true, modelId = "test-vision-model", port = port,
        decoder = PortraitFixtures.IMAGE_IO_DECODER, now = { fixedNow },
    ).also { PortraitAppearanceTool.env = it }

    private fun evalCase() = EvalCase(
        id = "1526-case", note = "1526 预算夹具", prompt = "只回一个字：好",
        maxSteps = 1, files = emptyList(), asserts = emptyList(),
    )

    private fun evalConfig() = EvalConfig(
        baseUrl = "http://127.0.0.1:${server.port}", model = "m", apiKey = "k", timeoutSeconds = 5,
    )

    // ── ① 外部已成功 + 提交失败：明确失败语义 + FAIL_CLOSED 阻止后续外发 ────────────

    @Test
    fun `生图_外部成功但commit失败_明确失败语义且failClosed阻止后续外发`() =
        TempSandbox.use("zd1526-image-settle") { dir ->
            val (store, storage) = freshStore()
            install(store)
            storage.failFromWrite = storage.writes + 2 // reserve 成功，commitStep 失败
            imageEnv(dir)
            server.enqueue(modelsResponse())
            server.enqueue(imageResponse())

            val out = GenerateImageTool.run(dir, "画一只猫", "1:1", 1, null)
            assertTrue("commit 失败不得返回完整成功：$out", out is ToolOutcome.Failed)
            val text = (out as ToolOutcome.Failed).error
            assertTrue("要说清外部已成功：$text", text.contains(SpendBudgetRuntime.SETTLE_FAILURE_HEAD))
            assertTrue("明确不释放已发生费用：$text", text.contains("不会释放"))
            assertTrue("明确不能当作新外发重试：$text", text.contains("不视为可重试的新外发"))
            assertEquals(2, server.requestCount)
            assertEquals(SpendBudgetStatus.State.FAIL_CLOSED, SpendBudgetRuntime.status.value.state)
            assertEquals("未决预占不静默丢弃", 1, store.pendingRows().size)
            assertEquals("提交失败不记 usage", 0, store.rows().size)
            assertTrue("审计读数含 requestId", SpendBudgetRuntime.pendingAuditLine().contains(store.pendingRows().single().requestId))

            server.enqueue(modelsResponse())
            server.enqueue(imageResponse())
            val second = GenerateImageTool.run(dir, "再画一只猫", "1:1", 1, null)
            assertTrue("后续外发被阻止", second is ToolOutcome.Failed)
            assertTrue("拒绝原因写明未决预占：$second", (second as ToolOutcome.Failed).error.contains("未决预占待对账恢复"))
            assertEquals("后续外发 0 请求", 2, server.requestCount)
            assertEquals("未决预占仍 1 条", 1, store.pendingRows().size)

            storage.failFromWrite = Int.MAX_VALUE
            val pendingId = store.pendingRows().single().requestId
            assertEquals("对账后补记成功", SpendSettleResult.Settled(weights().weightOf(SpendAction.IMAGE_GENERATION)),
                SpendBudgetRuntime.recoverPending(pendingId, SpendPendingRecovery.RETRY_COMMIT, "对账：Gemini 已返回图片"))
            assertEquals("恢复后 0 未决", 0, store.pendingRows().size)
            assertEquals("恢复后转 Active", SpendBudgetStatus.State.ACTIVE, SpendBudgetRuntime.status.value.state)
            assertEquals("账本 1 行", 1, store.rows().size)
            val keys = SpendBudgetRuntime.consumedStepKeys(pendingId)
            assertEquals("对账补记的消费键可查", 1, keys.size)
            assertTrue("补记键带 requestId 与 recovery 步骤：${keys.single()}",
                keys.single().startsWith(pendingId) && keys.single().endsWith(":recovery:$pendingId"))
        }

    @Test
    fun `视觉_外部成功但commit失败_明确失败语义且账本记外发未成功`() =
        TempSandbox.use("zd1526-vision-settle") { dir ->
            val ws = File(dir, "ws").apply { mkdirs() }
            val rel = writePortrait(ws)
            val (store, storage) = freshStore()
            install(store)
            storage.failFromWrite = storage.writes + 2
            val port = CountingPort()
            visionEnv(port, ws)
            val args = JSONObject().put("action", "describe").put("path", rel)

            val out = PortraitAppearanceTool.appearanceSpec { ws }.executor(args)
            assertTrue("不得返回完整成功：$out", out is ToolOutcome.Failed)
            assertTrue("明确失败语义", (out as ToolOutcome.Failed).error.contains(SpendBudgetRuntime.SETTLE_FAILURE_HEAD))
            assertEquals(1, port.calls)
            assertEquals(SpendBudgetStatus.State.FAIL_CLOSED, SpendBudgetRuntime.status.value.state)
            assertEquals(1, store.pendingRows().size)
            assertEquals(0, store.rows().size)
            val account = PortraitLedger.accounts(ws).last()
            assertTrue("账本如实记已外发但记账失败", account.sentOut && !account.ok &&
                account.note.contains(SpendBudgetRuntime.SETTLE_FAILURE_HEAD))

            val second = PortraitAppearanceTool.appearanceSpec { ws }.executor(args)
            assertTrue("第二次外发被 fail-closed 阻止", second is ToolOutcome.Failed)
            assertEquals("视觉端口不再被调用", 1, port.calls)

            storage.failFromWrite = Int.MAX_VALUE
            val pendingId = store.pendingRows().single().requestId
            assertEquals(SpendSettleResult.Settled(weights().weightOf(SpendAction.VISION_DESCRIBE)),
                SpendBudgetRuntime.recoverPending(pendingId, SpendPendingRecovery.RETRY_COMMIT, "对账：视觉响应已返回"))
            assertEquals(1, SpendBudgetRuntime.consumedStepKeys(pendingId).size)
            assertEquals(SpendBudgetStatus.State.ACTIVE, SpendBudgetRuntime.status.value.state)
        }

    @Test
    fun `评测_commitFailed既有拒绝语义不回归_且恢复后转Active`() {
        val (store, storage) = freshStore()
        install(store)
        storage.failFromWrite = storage.writes + 2
        val res = EvalHarness.runCase(evalCase(), evalConfig())
        assertFalse("评测 commit 失败必须拒绝", res.ok)
        assertTrue("保留 1500 既有文案", res.failures.joinToString("\n").contains("提交失败"))
        assertNull("不建临时目录", res.dir)
        assertEquals(0, server.requestCount)
        assertEquals(SpendBudgetStatus.State.FAIL_CLOSED, SpendBudgetRuntime.status.value.state)
        assertEquals(1, store.pendingRows().size)

        val again = EvalHarness.runCase(evalCase(), evalConfig())
        assertFalse("第二次评测仍被拒绝", again.ok)
        assertEquals(0, server.requestCount)

        storage.failFromWrite = Int.MAX_VALUE
        val pendingId = store.pendingRows().single().requestId
        assertEquals(SpendSettleResult.Settled(weights().weightOf(SpendAction.EVAL_V35)),
            SpendBudgetRuntime.recoverPending(pendingId, SpendPendingRecovery.RETRY_COMMIT, "对账：评测已开跑"))
        assertEquals(1, SpendBudgetRuntime.consumedStepKeys(pendingId).size)
        assertEquals(SpendBudgetStatus.State.ACTIVE, SpendBudgetRuntime.status.value.state)
    }

    // ── ② 稳定子操作键：重复部分 commit 不重复扣 ───────────────────────────────

    @Test
    fun `部分提交幂等_同requestId与stepKey重复提交不重复扣剩余预占`() {
        val w = weights()
        val (store, storage) = freshStore()
        val reserve = store.reserveStrict("multi-1", SpendAction.IMAGE_GENERATION, 4, "四张", fixedNow, zone, w)
        assertTrue(reserve is SpendReserveResult.Reserved)
        val total = (reserve as SpendReserveResult.Reserved).reservation.units
        val per = total / 4
        repeat(4) { i ->
            assertEquals(SpendSettleResult.Settled(per), store.commitStep("multi-1", "image:$i", per, "第 $i 张"))
        }
        assertEquals(4, store.rows().size)
        assertEquals(total.toLong(), store.usedDaily(fixedNow, zone))
        assertTrue(store.pendingRows().isEmpty())
        assertEquals("结算记录合计全部单位",
            total, store.settledRows().single { it.requestId == "multi-1" }.units)

        repeat(4) { i ->
            val replay = store.commitStep("multi-1", "image:$i", per, "重试第 $i 张")
            assertTrue("重复子操作返回 AlreadyCommittedStep", replay is SpendSettleResult.AlreadyCommittedStep)
            assertEquals("重试键", "multi-1:image:$i", (replay as SpendSettleResult.AlreadyCommittedStep).key)
        }
        assertEquals("重试不新增账本行", 4, store.rows().size)
        assertEquals("重试不重复扣", total.toLong(), store.usedDaily(fixedNow, zone))

        val restarted = SpendBudgetStore(storage)
        assertEquals("重启后消费键仍在", 4, restarted.consumedStepKeys("multi-1").size)
        assertTrue("重启后重放仍幂等",
            restarted.commitStep("multi-1", "image:0", per) is SpendSettleResult.AlreadyCommittedStep)
        assertTrue("新外部请求先预占",
            restarted.reserveStrict("multi-2", SpendAction.IMAGE_GENERATION, 1, "新图", fixedNow, zone, w)
                is SpendReserveResult.Reserved)
        assertEquals("新外部请求（新 requestId）不受影响",
            SpendSettleResult.Settled(per), restarted.commitStep("multi-2", "image:0", per))
    }

    // ── ③ 重复 reserve / guard 不放行第二次外发 ────────────────────────────────

    @Test
    fun `重复reserveStrict与重复guard区分已预占已结算_绝不放行第二次外发`() {
        val w = weights()
        val (store, _) = freshStore()
        val first = store.reserveStrict("dup-1", SpendAction.VISION_DESCRIBE, 1, "n", fixedNow, zone, w)
        assertTrue(first is SpendReserveResult.Reserved)
        val again = store.reserveStrict("dup-1", SpendAction.VISION_DESCRIBE, 1, "n", fixedNow, zone, w)
        assertTrue("重复预占必须是 AlreadyReserved", again is SpendReserveResult.AlreadyReserved)
        assertFalse("绝不能是 Reserved", again is SpendReserveResult.Reserved)

        install(store)
        val guardDup = SpendBudgetRuntime.guard(SpendAction.VISION_DESCRIBE, 1, "dup-1")
        assertTrue("重复 guard 不得 Allow", guardDup is SpendVerdict.AlreadyReserved)
        assertTrue("拒绝理由可区分", (guardDup as SpendVerdict.AlreadyReserved).reason.contains("已预占"))
        val guardReserve = SpendBudgetRuntime.reserve("dup-1", SpendAction.VISION_DESCRIBE, 1)
        assertTrue("runtime.reserve 同样不放行", guardReserve is SpendVerdict.AlreadyReserved)

        assertEquals(SpendSettleResult.Settled(weights().weightOf(SpendAction.VISION_DESCRIBE)),
            store.commitStep("dup-1", "describe:0", weights().weightOf(SpendAction.VISION_DESCRIBE)))
        val settledGuard = SpendBudgetRuntime.guard(SpendAction.VISION_DESCRIBE, 1, "dup-1")
        assertTrue("已结算再 guard 不得 Allow", settledGuard is SpendVerdict.AlreadySettled)
        assertTrue("已结算拒绝理由可区分", (settledGuard as SpendVerdict.AlreadySettled).reason.contains("已结算"))
        assertTrue("新 requestId 仍可放行",
            SpendBudgetRuntime.guard(SpendAction.VISION_DESCRIBE, 1, "dup-2") is SpendVerdict.Allow)
    }

    // ── ④ 未决预占审计与恢复：重启可见、释放需对账依据 ────────────────────────────

    @Test
    fun `未决预占_重启后可审计_释放需对账依据且恢复后转Active`() {
        val (store, storage) = freshStore()
        install(store)
        storage.failFromWrite = storage.writes + 2
        val res = EvalHarness.runCase(evalCase(), evalConfig())
        assertFalse(res.ok)
        val pendingId = store.pendingRows().single().requestId
        assertEquals(SpendBudgetStatus.State.FAIL_CLOSED, SpendBudgetRuntime.status.value.state)

        // 模拟进程重启：从同一份 JSON 读回未决预占，重新装配 runtime
        SpendBudgetRuntime.resetForTest()
        val restarted = SpendBudgetStore(storage)
        install(restarted)
        storage.failFromWrite = Int.MAX_VALUE
        assertEquals(listOf(pendingId), SpendBudgetRuntime.pendingReservations().map { it.requestId })
        assertTrue(SpendBudgetRuntime.pendingAuditLine().contains(pendingId))
        assertEquals("重启后未决预占仍计入已用", weights().weightOf(SpendAction.EVAL_V35).toLong(),
            restarted.usedDaily(fixedNow, zone))
        assertTrue("重启后同一 requestId 仍不得二次外发",
            SpendBudgetRuntime.guard(SpendAction.EVAL_V35, 1, pendingId) is SpendVerdict.AlreadyReserved)

        val noReason = SpendBudgetRuntime.recoverPending(pendingId, SpendPendingRecovery.RELEASE_UNFULFILLED, null)
        assertTrue("释放必须写明对账依据", noReason is SpendSettleResult.Failed)
        assertEquals(1, restarted.pendingRows().size)

        assertEquals(SpendSettleResult.Settled(weights().weightOf(SpendAction.EVAL_V35)),
            SpendBudgetRuntime.recoverPending(pendingId, SpendPendingRecovery.RELEASE_UNFULFILLED, "对账：服务端确认未发生费用"))
        assertTrue("释放后无未决", restarted.pendingRows().isEmpty())
        assertEquals("结算表记 RELEASED", SpendSettlement.RELEASED,
            restarted.settledRows().single { it.requestId == pendingId }.outcome)
        assertEquals("清零后转 Active", SpendBudgetStatus.State.ACTIVE, SpendBudgetRuntime.status.value.state)
        assertEquals("释放不记 usage", 0, restarted.rows().size)
        assertTrue("释放后新外发可放行",
            SpendBudgetRuntime.guard(SpendAction.EVAL_V35, 1, "after-recovery") is SpendVerdict.Allow)
    }

    @Test
    fun `record成功路径_按稳定stepKey记消费键且重放不重复扣`() {
        val (store, _) = freshStore()
        install(store)
        val allow = SpendBudgetRuntime.guard(SpendAction.IMAGE_GENERATION, 1)
        assertTrue(allow is SpendVerdict.Allow)
        val r = (allow as SpendVerdict.Allow).reservation!!
        assertEquals(SpendSettleResult.Settled(weights().weightOf(SpendAction.IMAGE_GENERATION)),
            SpendBudgetRuntime.record(SpendAction.IMAGE_GENERATION, "image:0 ok", reservation = r, stepKey = "image:0"))
        val replay = SpendBudgetRuntime.record(
            SpendAction.IMAGE_GENERATION, "image:0 replay", reservation = r, stepKey = "image:0",
        )
        assertTrue("重放同一步返回 AlreadyCommittedStep", replay is SpendSettleResult.AlreadyCommittedStep)
        assertEquals("只记一行", 1, store.rows().size)
        assertEquals("消费键含 requestId 与 stepKey",
            listOf("${r.requestId}:image:0"), SpendBudgetRuntime.consumedStepKeys(r.requestId))
        assertEquals("整笔已结算", SpendSettlement.COMMITTED,
             store.settledRows().single { it.requestId == r.requestId }.outcome)
    }

    // ── ④ 与 1523 严格账本合并：新增 committedSteps 同样 fail-closed ─────────────

    @Test
    fun `committedSteps脏数据_严格判CORRUPT_不覆盖且拒绝commitStep`() {
        val base = JSONObject()
            .put("dailyLimit", 20)
            .put("weeklyLimit", 80)
            .put("gateEnabled", true)
            .put("ledger", JSONArray())
            .put("reservations", JSONArray())
            .put("settled", JSONArray())
        val step = JSONObject()
            .put("key", "req-1:image:0")
            .put("requestId", "req-1")
            .put("units", 1)
            .put("ts", fixedNow)
        val variants = ArrayList<Pair<String, JSONObject>>()
        variants += "非数组" to JSONObject(base.toString()).put("committedSteps", "bad")
        variants += "重复key" to JSONObject(base.toString()).put(
            "committedSteps", JSONArray().put(step).put(JSONObject(step.toString())),
        )
        val badKey = JSONObject(step.toString()).put("key", "other:image:0")
        val badUnits = JSONObject(step.toString()).put("units", Integer.valueOf(0))
        val badTs = JSONObject(step.toString()).put("ts", 0L)
        variants += "key与requestId不符" to JSONObject(base.toString()).put("committedSteps", JSONArray().put(badKey))
        variants += "units为0" to JSONObject(base.toString()).put("committedSteps", JSONArray().put(badUnits))
        variants += "ts为0" to JSONObject(base.toString()).put("committedSteps", JSONArray().put(badTs))
        variants.forEach { (label, raw) ->
            val storage = FaultyStorage(raw.toString())
            val store = SpendBudgetStore(storage)
            assertTrue("$label 必须判 CORRUPT", store.isCorrupt())
            assertEquals("$label 不得覆盖旧账", raw.toString(), storage.raw)
            assertTrue("$label commitStep 必须拒绝",
                store.commitStep("req-1", "image:0", 1) is SpendSettleResult.Failed)
            assertEquals("$label 不得写盘", 0, storage.writes)
        }
    }

    @Test
    fun `commitStep_超长备注或子操作键拒绝_账本仍可重载`() {
        val (store, storage) = freshStore()
        val reserve = store.reserveStrict("req-1", SpendAction.IMAGE_GENERATION, 4, "四张", fixedNow, zone, weights())
        assertTrue(reserve is SpendReserveResult.Reserved)
        val reservedUnits = (reserve as SpendReserveResult.Reserved).reservation.units
        assertTrue("超长备注必须拒绝",
            store.commitStep("req-1", "image:0", 1, "x".repeat(1025)) is SpendSettleResult.Failed)
        assertTrue("超长键必须拒绝",
            store.commitStep("req-1", "s".repeat(2000), 1) is SpendSettleResult.Failed)
        assertFalse("失败不污染账本", store.isCorrupt())
        assertEquals("预占仍未扣", reservedUnits, store.pendingRows().single().units)
        assertEquals("未新增账行", 0, store.rows().size)
        assertFalse("重载后仍不是损坏账", SpendBudgetStore(storage).isCorrupt())
    }

    // ── ⑤ 源码断言：调用点检查 record 结果、使用子操作键、无新增墙钟 ────────────────

    @Test
    fun `源码断言_两工具检查提交结果且预算层无墙钟直调`() {
        val paths = listOf(
            "src/main/java/com/example/zhengdao/baopu/agent/tools/GenerateImageTool.kt",
            "src/main/java/com/example/zhengdao/baopu/agent/tools/PortraitAppearanceTool.kt",
        )
        paths.forEach { rel ->
            val code = repoFile(rel).readText()
            assertTrue("$rel 必须检查 SpendSettleResult.Failed", code.contains("SpendSettleResult.Failed"))
            assertTrue("$rel 必须使用统一失败文案", code.contains("SpendBudgetRuntime.settleFailureText("))
            assertTrue("$rel 必须传稳定 stepKey", code.contains("stepKey ="))
            assertTrue("$rel 不得吞掉 commit 异常", code.contains("getOrElse { SpendSettleResult.Failed("))
        }
        val budgetSources = listOf(
            "src/main/java/com/example/zhengdao/baopu/spend/SpendBudget.kt",
            "src/main/java/com/example/zhengdao/baopu/spend/SpendBudgetRuntime.kt",
        )
        val wallToken = "System.current" + "TimeMillis" // 拆开拼：本测试自己不许被 C4 数进去
        budgetSources.forEach { rel ->
            val code = repoFile(rel).readText()
            assertFalse("$rel 不许直调墙钟", code.contains(wallToken) ||
                code.contains("SystemClock") || code.contains("Instant.now()"))
        }
    }

    private fun freshStore(): Pair<SpendBudgetStore, FaultyStorage> {
        val storage = FaultyStorage()
        val store = SpendBudgetStore(storage)
        store.setDailyLimit(20)
        store.setWeeklyLimit(80)
        return store to storage
    }
}
