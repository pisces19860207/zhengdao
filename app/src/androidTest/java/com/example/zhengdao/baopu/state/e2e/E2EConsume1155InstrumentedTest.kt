// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千一百五十五批 · 端到端消费取证（真机 / 真工作区 / 真装配 / 真通道）。
//
// 为什么是仪器化而不是 JVM 单测：1155 的硬口径写明「不许用测试沙箱代替生产」。本文件
// 不构造任何替身——走的是 `BaopuRuntime.engine(ctx)`（= 生产启动链里 registry/装配那一支），
// 工作区根取 `BaopuRuntime.workspaceRoot(ctx)` 的真实返回值，口径表与设定文件是推到设备上的
// 真文件，行文本取生产函数自己的出口（`CalibrationWiring.notes` / `GenitalShapeFeed.blockOf`
// / `HairRuntime.notes` / `AppearanceReadingRuntime.lines`）。
//
// 怎么跑（她的规矩：install -r + am instrument，绝不 connectedDebugAndroidTest）：
// ```
// adb install -r app/build/outputs/apk/debug/app-debug.apk
// adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
// adb shell am instrument -w \
//   -e class com.example.zhengdao.baopu.state.e2e.E2EConsume1155InstrumentedTest \
//   com.example.zhengdao.test/androidx.test.runner.AndroidJUnitRunner
// adb exec-out run-as com.example.zhengdao cat files/e2e1155.txt
// ```
// 证据落 `files/e2e1155.txt`（App 私有，ASCII 名，避开中文 pull 的坑）。
package com.example.zhengdao.baopu.state.e2e

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.zhengdao.baopu.BaopuRuntime
import com.example.zhengdao.baopu.BaopuWorkspace
import com.example.zhengdao.baopu.calibration.CalibrationAssembly
import com.example.zhengdao.baopu.calibration.CalibrationBodySource
import com.example.zhengdao.baopu.calibration.CalibrationTrigger
import com.example.zhengdao.baopu.calibration.CalibrationWiring
import com.example.zhengdao.baopu.state.appearance.AppearanceAssembly
import com.example.zhengdao.baopu.state.appearance.AppearanceReadingRuntime
import com.example.zhengdao.baopu.state.bodyparts.GenitalShapeFeed
import com.example.zhengdao.baopu.state.casting.CastingRuntime
import com.example.zhengdao.baopu.state.pubichair.HairRuntime
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.security.MessageDigest
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class E2EConsume1155InstrumentedTest {

    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext

    @get:org.junit.Rule
    val name = org.junit.rules.TestName()

    /** 取证工作区（adb push 的真文件；与用户的 `证道` 分开，跑完改回默认）。 */
    private val probeRoot = "/storage/emulated/0/Download/证道-1155"

    private val buf = StringBuilder()

    /** 段内异常不打断取证，但**不许被吞成绿**：每个 @Test 末尾 [failIfAny]。 */
    private val failures = mutableListOf<String>()

    private fun say(s: String) {
        Log.i(TAG, s)
        buf.append(s).append('\n')
    }

    private fun failIfAny() {
        if (failures.isNotEmpty()) {
            org.junit.Assert.fail("本类有 ${failures.size} 段判据红：" + failures.joinToString(" ／ "))
        }
    }

    private fun section(title: String, body: () -> Unit) {
        say("")
        say("════════ $title ════════（线程 ${Thread.currentThread().name}）")
        runCatching(body).onFailure { t ->
            failures += "$title ← ${t.javaClass.simpleName}: ${t.message}"
            say("!! 本段异常 ${t.javaClass.simpleName}: ${t.message}")
            t.stackTraceToString().lineSequence().take(6).forEach { say("   $it") }
        }
    }

    @Before
    fun useProbeWorkspace() {
        // 设置页同一条 API（`BaopuWorkspace.setCustom`）；只换根，别的设置一律不碰。
        val ok = BaopuWorkspace.setCustom(ctx, probeRoot)
        say("")
        say("════════ RUN ${name.methodName} ════════")
        say("[setup] setCustom($probeRoot) = $ok")
        say("[setup] hostDir = " + BaopuRuntime.workspaceRoot(ctx).absolutePath)
    }

    @After
    fun flush() {
        say("[teardown] 已改回默认工作区")
        // 每条测试各写一段：追加而不是覆盖（JUnit 每个方法一个新实例，buf 不跨方法共享）。
        runCatching { File(ctx.filesDir, "e2e1155.txt").appendText(buf.toString()) }
        // 复原必须**同步落盘**：`edit {}` 默认 apply() 是异步写，instrumentation 一结束进程就被收，
        // 那一下会丢 —— 实测第一次跑完 prefs 里还留着 custom（把她指到取证目录上）。
        // 所以改回默认后再 commit() 冲一次（同一个 prefs 实例，脏值一并落地）。
        runCatching {
            BaopuWorkspace.setDefault(ctx)
            com.example.zhengdao.core.AppPrefs.prefs(ctx).edit().commit()
        }
    }

    // ── ① ②：roleId 从哪来、文件落在哪 ──────────────────────────────────────

    @Test
    fun T1_设定文件与roleId来源() {
        section("①② 文件落点与 roleId 来源（生产根）") {
            val root = BaopuRuntime.workspaceRoot(ctx)
            say("工作区根（生产返回值） = ${root.absolutePath}")
            listOf(
                CalibrationBodySource.REL_SPEC,
                com.example.zhengdao.baopu.state.casting.CastingCardSource.REL_SPEC,
                "docs/facts/anatomy-zones.json",
                "docs/facts/fact-slices.json",
                "docs/facts/observable-index.json",
                "docs/facts/variants.json",
            ).forEach { rel ->
                val f = File(root, rel)
                say("  $rel  exists=${f.isFile}  bytes=${if (f.isFile) f.length() else -1}")
            }
            // ①② 的真答案：roleId 不是猜的，是 852 卡源从「外观描述.json 的 characters[].roleId」读出来的。
            val cards = CastingRuntime.currentCards()
            say("CastingRuntime.currentCards() 条数 = ${cards.size}")
            cards.forEach { c -> say("  卡 roleId=${c.roleId} profileId=${c.profileId} isMain=${c.isMain} values=${c.values}") }
            assertTrue("卡源必须真的读出角色（否则 ① 这条链就是断的）", cards.isNotEmpty())
        }
        failIfAny()
    }

    // ── ③④⑤⑥：BodyState 非空 → 三域转换 → 738 → 真实字符串 ─────────────────

    @Test
    fun T2_七跳主链与三场景真实字符串() {
        section("③ BodyState 非空赋值点（生产装配层现算）") {
            val engine = BaopuRuntime.engine(ctx) // 生产装配：build() → registry() → 各 install
            say("BaopuRuntime.engine(ctx) = ${engine.javaClass.simpleName}")
            say("CalibrationWiring.bodyLineProviders 条数 = ${CalibrationWiring.bodyLineProviders.size}（⑤ 的缝上挂了几个贡献者）")
            say("治理只读摘要 = " + CalibrationAssembly.statusLineSummary())
            val state = CalibrationBodySource.loadState(BaopuRuntime.workspaceRoot(ctx))
            assertTrue("③ 生产路径必须给出非空 BodyState", state != null)
            say("BodyState != null；spec=${state!!.spec.heightCm}cm/${state.spec.weightKg}kg/${state.spec.bodyFatPct}% 肌档${state.spec.muscleGrade}")
            say("七档字段：长=${state.genitalLengthTier?.value} 粗=${state.genitalGirthTier?.value} 弯=${state.genitalCurveTier?.value} " +
                "头=${state.genitalGlansShapeTier?.value} 皮=${state.genitalSkinTier?.value} 育=${state.genitalPubertyTier?.value} 相=${state.genitalPhaseTier?.value}")
        }

        section("④ 三个领域转换的真出口") {
            val state = CalibrationBodySource.loadState(BaopuRuntime.workspaceRoot(ctx))!!
            say("867 形状块 = " + (GenitalShapeFeed.blockOf(state)?.line() ?: "absent(不出一行)"))
            say("1010 体毛行 = " + HairRuntime.notes().joinToString(" ／ ").ifEmpty { "absent(不出一行)" })
            say("1042 外观读数 = " + AppearanceReadingRuntime.lines().joinToString(" ／ ").ifEmpty { "absent(不出一行)" })
            // 1042 若不出行，必须当场说清是哪一环断的（三条都只是诊断读数，不改判定）。
            val forms = CalibrationAssembly.appearanceBodyRoles {
                CastingRuntime.currentCards().map { it.roleId }.toSet()
            }
            say("  诊断·形态归属 keys = ${forms.keys}")
            say("  诊断·卡 values = " + CastingRuntime.currentCards().joinToString("; ") { "${it.roleId}:${it.values}" })
            val readings = runCatching { AppearanceAssembly.readings() }
            say("  诊断·AppearanceAssembly.readings() = " + readings.fold(
                onSuccess = { r -> "${r.size} 条 → " + r.joinToString(" ／ ") { it.line() } },
                onFailure = { t -> "抛错 ${t.javaClass.simpleName}: ${t.message}" },
            ))
            say("  诊断·AppearanceReadingRuntime.receiptLines = " + AppearanceReadingRuntime.receiptLines().joinToString(" ／ "))
        }

        section("⑤⑥ 三场景：738 尾部拼出来的真实字符串") {
            SCENARIOS.forEach { (name, text) -> sayNotes(name, text) }
        }
        failIfAny()
    }

    // ── ⑦：改一个设定 ⇒ 改前/改后 ─────────────────────────────────────────────

    @Test
    fun T3_改一个设定的前后对比() {
        section("⑦ 改一个设定（身体.json 的 bodyFatPct 25.0 → 12.0）前后对比") {
            val root = BaopuRuntime.workspaceRoot(ctx)
            val spec = File(root, CalibrationBodySource.REL_SPEC)
            val originalBytes = spec.readBytes()
            val original = String(originalBytes, Charsets.UTF_8)
            val shaBefore = sha256(originalBytes)
            val lineBefore = bodyInvariantLine(SCENE_CARRY)
            say("改前原文长度 = ${original.length} 字节｜sha256=$shaBefore")
            say("[L1] 注入行·改前 = $lineBefore")
            try {
                say("── 改前 ──")
                sayNotes("改前", SCENE_CARRY)
                // 只改一个字段：体脂率。其余字节不动。
                val changed = original.replace("\"bodyFatPct\": 25.0", "\"bodyFatPct\": 12.0")
                assertTrue("夹具必须真的换掉了那一个字段（否则前后对比是假的）", changed != original)
                spec.writeText(changed, Charsets.UTF_8)
                // 指纹＝名字+大小+改动时间。共享存储的 mtime 是秒级，改完立刻读会看不见自己那一下；
                // 这里等 2.1s 再读，与「用户在编辑器里改完保存、下一轮说话」同一个时间尺度。
                Thread.sleep(2100)
                // 若指纹仍未动，如实记录并走内部动作 rebuild()——不假称"没重启就生效"。
                say("── 改后（未重启、未手工 rebuild，先看生产指纹是否自己捕获）──")
                val auto = CalibrationWiring.notes(SCENE_CARRY)
                val autoFat = auto.any { it.contains("体脂12%") }
                say("指纹自动生效 = $autoFat")
                say("   自动生效那一读的[身体]行 = " + (auto.firstOrNull { it.startsWith("[身体]") } ?: "<没有>"))
                if (!autoFat) {
                    CalibrationAssembly.rebuild()
                    say("（指纹未捕获：长度相同、只改了时间戳以外的字节；已按生产内部动作 rebuild() 后重读）")
                }
                sayNotes("改后", SCENE_CARRY)
                // 1186 第一层（T3 自己也钉一遍）：文件字节 + 生产注入行读数都要真的变。
                val shaAfter = sha256(spec.readBytes())
                val lineAfter = bodyInvariantLine(SCENE_CARRY)
                say("[L1] 文件改后 sha256=$shaAfter")
                say("[L1] 注入行·改后 = $lineAfter")
                assertLayer1(shaBefore, shaAfter, lineBefore, lineAfter)
            } finally {
                spec.writeText(original, Charsets.UTF_8)
                Thread.sleep(30)
                CalibrationAssembly.rebuild()
                say("[复原] 身体.json 已写回原文（${original.length} 字节）")
            }
        }
        failIfAny()
    }

    // ── 夹具 ────────────────────────────────────────────────────────────────

    /**
     * ⑦ 的输出面：同一条用户输入、同一个角色，只改 `身体.json` 的一个字段，跑两轮真模型。
     *
     * 走的是生产入口 —— `engine.createSession` ＋ `engine.send`（定时任务那条无人值守路径
     * 用的就是这两步，见 `ScheduleRunner.engineSender`），通道是设置页里那把真通道。
     * 回复从库里读（`message` + `part.kind='text'`），不是测试自己拼的。
     *
     * ## 1186：三层硬断言（缺一层即红）
     * ① **数据变了**——改后文件与改前**字节不同**（sha256 对照）；生产注入行（`[身体]` 那行）
     *    的读数真的从 `体脂25%` 变 `体脂12%`（两行逐字贴出来）。
     * ② **进了请求**——[ReqRecorder] 把生产**真的发出去**的请求正文抓下来（明文进环回、TLS 出上游，
     *    只记录不改写），断言新设定出现在正文里，并贴出命中片段。不是"按代码推断应该会进"。
     * ③ **输出体现**——两轮回复 `assertNotEquals` ＋ 至少一条可机器判的语义证据
     *    （同一句里出现 体脂/脂肪 ＋ 十二/12%/一成二）。模型就是不体现 ⇒ 本用例 FAIL，
     *    **不许"非空即过"**。
     */
    @Test
    fun T4_真实模型回复的前后对比() {
        section("⑦ 输出面：真模型两轮（改前 / 改后）") {
            // 通道本身是通的，但设置里那个模型名在这家网关已经不存在（实测 503
            // "No available channel for model gemini-4-hydrogen"）。取证期间**临时**把自定义通道的
            // 模型名换成网关 /v1/models 里真实存在的，跑完在 finally 改回原值
            // —— 换模型走的是设置页同一条 API（BaopuRuntime.switchChannel），不是改库。
            val oldProvider = BaopuRuntime.provider(ctx)
            val oldModel = oldProvider.model
            val key = com.example.zhengdao.baopu.ProviderPrefs.storedKey(ctx, "custom").orEmpty()
            // ② 的装置：录音代理。生产 baseUrl 指向环回 —— `Provider.isPermittedBaseUrl` 明写
            // 「环回 http 仅限本机测试」，换通道走的仍是同一条生产 API（switchChannel）。
            val upstreamHost = runCatching { URI(oldProvider.baseUrl).host }.getOrNull().orEmpty()
            val upstreamPath = runCatching { URI(oldProvider.baseUrl).path }.getOrNull().orEmpty()
            say("[turn] 原模型 = $oldModel → 取证模型 ${probeModel(oldModel)}（跑完复原）")
            say("[L2] 上游 = ${oldProvider.baseUrl}（host=$upstreamHost path=$upstreamPath）")
            val rec = ReqRecorder(upstreamHost, upstreamPath)
            say("[L2] 录音代理 base = ${rec.base}")
            BaopuRuntime.switchChannel(ctx, "custom", key, rec.base, probeModel(oldModel), "openai_compat")
            try {
                val engine = BaopuRuntime.engine(ctx)
                val db = BaopuRuntime.db(ctx)
                val root = BaopuRuntime.workspaceRoot(ctx)
                val spec = File(root, CalibrationBodySource.REL_SPEC)
                val originalBytes = spec.readBytes()
                val original = String(originalBytes, Charsets.UTF_8)
                val shaBefore = sha256(originalBytes)
                val lineBefore = bodyInvariantLine(SCENE_CARRY)
                say("[L1] 文件改前 bytes=${originalBytes.size} sha256=$shaBefore")
                say("[L1] 注入行·改前 = $lineBefore")
                try {
                    val markBefore = rec.mark()
                    val before = turn(engine, db, "1186取证·改前", SCENE_CARRY)
                    val reqBefore = requestOf(rec.since(markBefore))
                    say("── 改前回复（${before.length} 字）──")
                    say("[L3] REPLY_BEFORE_BEGIN")
                    say(before)
                    say("[L3] REPLY_BEFORE_END")
                    val changed = original.replace("\"bodyFatPct\": 25.0", "\"bodyFatPct\": 12.0")
                    assertTrue("夹具必须真的换掉了那一个字段（否则前后对比是假的）", changed != original)
                    spec.writeText(changed, Charsets.UTF_8)
                    Thread.sleep(2100)
                    CalibrationAssembly.rebuild()
                    val shaAfter = sha256(spec.readBytes())
                    val lineAfter = bodyInvariantLine(SCENE_CARRY)
                    say("[L1] 文件改后 sha256=$shaAfter")
                    say("[L1] 注入行·改后 = $lineAfter")
                    val markAfter = rec.mark()
                    val after = turn(engine, db, "1186取证·改后", SCENE_CARRY)
                    val reqAfter = requestOf(rec.since(markAfter))
                    say("── 改后回复（${after.length} 字）──")
                    say("[L3] REPLY_AFTER_BEGIN")
                    say(after)
                    say("[L3] REPLY_AFTER_END")
                    // 1155 原有的那一条逐字保留（它是三层里最弱的必要条件，不是被替换的对象）。
                    assertTrue("⑦ 两轮都必须真拿到模型输出（空回复不算过）", before.isNotBlank() && after.isNotBlank())
                    say("[L1] 第一层 —— 文件字节 + 注入行读数")
                    assertLayer1(shaBefore, shaAfter, lineBefore, lineAfter)
                    say("[L2] 第二层 —— 抓到的请求正文")
                    assertRequest("改前", reqBefore, FAT_OLD, FAT_NEW)
                    assertRequest("改后", reqAfter, FAT_NEW, null)
                    say("[L3] 第三层 —— 两轮回复")
                    assertLayer3(before, after)
                    say("[1186] VERDICT=PASS 三层全到：数据变了 / 进了请求 / 输出体现")
                } finally {
                    spec.writeText(original, Charsets.UTF_8)
                    Thread.sleep(2100)
                    CalibrationAssembly.rebuild()
                    say("[复原] 身体.json 已写回原文")
                }
            } finally {
                BaopuRuntime.switchChannel(ctx, "custom", key, oldProvider.baseUrl, oldModel, restoreProtocol(oldProvider.protocol))
                // 同步冲刷：`edit {}` 默认 apply() 是异步写，instrumentation 一结束进程就被收，
                // 「改回原通道」会丢（1155 §五之三 同一个坑）。provider 的 SP 文件是 zhengdao-baopu-provider。
                ctx.getSharedPreferences(
                    "zhengdao-baopu-provider",
                    android.content.Context.MODE_PRIVATE,
                ).edit().commit()
                rec.close()
                say("[复原] 录音代理已关；通道已改回 ${oldProvider.baseUrl} / $oldModel；代理异常=${rec.notes()}")
            }
        }
        failIfAny()
    }

    /**
     * 场景验集另外两例的真模型面：同一份设定、只换场景输入，各跑一轮。
     * 判据（机器可判，不是"看起来一致"）：每例都必须给出非空回复，且该例的注入段在跑轮之前
     * 就已经由 [CalibrationWiring.notes] 验过（T2 那段）——这里补的是"模型真的出了字"这一必要条件。
     */
    @Test
    fun T5_另两例场景的真模型输出() {
        section("⑦ 场景面：不同材质衣物与汗 / 挑担上山 vs 平地") {
            val oldProvider = BaopuRuntime.provider(ctx)
            val oldModel = oldProvider.model
            val oldBase = oldProvider.baseUrl
            val key = com.example.zhengdao.baopu.ProviderPrefs.storedKey(ctx, "custom").orEmpty()
            say("[turn] 原模型 = $oldModel → 取证模型 ${probeModel(oldModel)}（跑完复原）")
            BaopuRuntime.switchChannel(ctx, "custom", key, customBase(oldBase), probeModel(oldModel), "openai_compat")
            try {
                val engine = BaopuRuntime.engine(ctx)
                val db = BaopuRuntime.db(ctx)
                SCENARIOS.drop(1).forEach { (name, text) ->
                    val reply = turn(engine, db, "1155取证·$name", text)
                    say("── 模型面「$name」回复（${reply.length} 字）──")
                    say(reply)
                    say("   非空 = ${reply.isNotBlank()}｜提到「湿」= ${reply.contains("湿")}｜提到「坡」或「山」= ${reply.contains("坡") || reply.contains("山")}")
                    assertTrue("场景「$name」必须拿到非空回复", reply.isNotBlank())
                }
            } finally {
                BaopuRuntime.switchChannel(ctx, "custom", key, oldBase, oldModel, "openai_compat")
                say("[复原] 模型名已改回 $oldModel")
            }
        }
        failIfAny()
    }

    /** 一轮真跑：建会话 → send → 等库里出现 assistant 的 text part（最多 [TURN_WAIT_MS]）。 */
    private fun turn(engine: com.example.zhengdao.baopu.agent.RunEngine, db: com.example.zhengdao.baopu.BaopuDb, title: String, text: String): String {
        val sid = engine.createSession(title, com.example.zhengdao.baopu.science.time.RealClock.nowMillis())
        runCatching {
            val stmt = com.example.zhengdao.baopu.BaopuSql.setSessionWorkspace(sid, BaopuRuntime.workspaceRoot(ctx).absolutePath)
            db.write { d -> d.execSQL(stmt.sql, stmt.args) }.get()
        }
        say("[turn] sessionId=$sid title=$title")
        val verdict = runCatching { engine.send(sid, text) }.getOrElse { t ->
            say("[turn] send 抛错 ${t.javaClass.simpleName}: ${t.message}")
            return "<send 抛错>"
        }
        say("[turn] send 受理 = $verdict")
        val deadline = com.example.zhengdao.baopu.science.time.RealClock.uptimeMillis() + TURN_WAIT_MS
        var last = ""
        while (com.example.zhengdao.baopu.science.time.RealClock.uptimeMillis() < deadline) {
            val reply = runCatching { assistantText(db, sid) }.getOrDefault("")
            if (reply.isNotBlank()) return reply
            if (reply != last) last = reply
            Thread.sleep(2000)
        }
        say("[turn] ${TURN_WAIT_MS / 1000}s 内库里没有出现 assistant 文本（本轮算未取到，不假称有）")
        return ""
    }

    private fun assistantText(db: com.example.zhengdao.baopu.BaopuDb, sid: Long): String = db.read { d ->
        d.rawQuery(
            "SELECT p.payload FROM part p JOIN message m ON p.message_id = m.id " +
                "WHERE m.session_id = ? AND m.role = 'assistant' AND p.kind = 'text' " +
                "ORDER BY m.id DESC, p.seq ASC LIMIT 1",
            arrayOf(sid.toString()),
        ).use { c -> if (c.moveToFirst()) c.getString(0) ?: "" else "" }
    }

    // ── 1186 三层断言的读数与判据（每一层一个函数，缺一层就少一条断言） ──────────

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** 生产注入行里那条 `[身体]`（738 的出口，不是测试自己拼的）。 */
    private fun bodyInvariantLine(text: String): String =
        runCatching { CalibrationWiring.notes(text) }.getOrElse { emptyList() }
            .firstOrNull { it.startsWith(BODY_TAG) } ?: "<没有 $BODY_TAG 行>"

    /**
     * 从一轮里录到的请求正文中挑出"这一轮真正的那条"：优先带 `[身体]` 注入行的。
     * 一条都没有（含 0 条）⇒ null；第二层据此当场判红，不拿别的请求顶替（F2 夹具）。
     */
    private fun requestOf(bodies: List<String>): String? =
        bodies.lastOrNull { it.contains(BODY_TAG) } ?: bodies.lastOrNull()

    /** ① 第一层：文件字节不同 ＋ 生产注入行读数真的变了。 */
    private fun assertLayer1(shaBefore: String, shaAfter: String, lineBefore: String, lineAfter: String) {
        assertNotEquals("① 改后文件必须与改前字节不同（sha 相同 = 文件没真改）", shaBefore, shaAfter)
        assertTrue("① 改前注入行必须带旧读数「$FAT_OLD」——否则改前那一半不是真读数", lineBefore.contains(FAT_OLD))
        assertTrue("① 改后注入行必须带新读数「$FAT_NEW」——否则数据没进装配", lineAfter.contains(FAT_NEW))
        assertNotEquals("① 生产注入行读数必须真的变了（两行逐字相同 = 装配层没重算）", lineBefore, lineAfter)
    }

    /**
     * ② 第二层：抓到的**真实请求正文**里必须出现 [needle]；给了 [forbidden] 时它必须不在正文里
     * （改前那一轮不许已经带上新读数，否则两轮抓的是同一份，前后对比是假的）。
     */
    private fun assertRequest(tag: String, body: String?, needle: String, forbidden: String?) {
        assertTrue("② $tag 轮必须捕获到真实请求正文（0 条 = 录音代理没接上，本层不算过）", body != null)
        val text = body ?: return
        val at = hitAt(text, needle)
        val roles = rolesOf(text)
        say("[L2] $tag 请求正文 bytes=${text.toByteArray(Charsets.UTF_8).size} sha256=${sha256(text.toByteArray(Charsets.UTF_8))} 角色=$roles")
        say("[L2] $tag 命中「$needle」=${at >= 0}；片段 = ${if (at >= 0) slice(text, at, needle.length) else "<未命中>"}")
        assertTrue("② $tag 的请求正文必须含「$needle」——没有 = 数据没进请求", at >= 0)
        assertTrue("② $tag 的请求正文必须能解析出 system/user 消息（抓到的得是请求体，不是别的字节）", roles.any { it == "system" || it == "user" })
        if (forbidden != null) {
            val bad = hitAt(text, forbidden)
            say("[L2] $tag 含禁用读数「$forbidden」=${bad >= 0}")
            assertFalse("② $tag 的请求正文不许含「$forbidden」（否则两轮抓的是同一份）", bad >= 0)
        }
    }

    /** ③ 第三层：两轮回复必须不同 ＋ 至少一条可机器判的语义证据指向新设定。 */
    private fun assertLayer3(before: String, after: String) {
        say("[L3] 两段逐字相同 = ${before == after}｜sha(前)=${sha256(before.toByteArray(Charsets.UTF_8))}｜sha(后)=${sha256(after.toByteArray(Charsets.UTF_8))}")
        assertNotEquals("③ 两轮回复必须不同（逐字相同 = 模型没读到新设定，本用例 FAIL）", before, after)
        val hit = semanticHit(after)
        say("[L3] 语义证据 = ${hit ?: "<无>"}（判据：同一句里 体脂/脂肪 ＋ 十二/12%/一成二）")
        assertTrue("③ 改后回复必须有可机器判的语义证据指向「$FAT_NEW」；一条都没有 ⇒ 模型没体现新设定 ⇒ 判 FAIL", hit != null)
    }

    /** 语义证据：中文数字与百分号都认（1155 实测模型写的是「仅百分之十二体脂」）。 */
    private fun semanticHit(text: String): String? = SEMANTIC.find(text)?.value

    /** 请求正文命中位置：原文找一次，找不到再按 `\\uXXXX` 转义形式找一次（JSON 两种写法都认）。 */
    private fun hitAt(text: String, needle: String): Int =
        text.indexOf(needle).takeIf { it >= 0 } ?: text.indexOf(unicodeEscaped(needle))

    private fun unicodeEscaped(s: String): String =
        s.toCharArray().joinToString("") { if (it.code < 0x80) it.toString() else "\\u%04x".format(it.code) }

    /** 命中片段：前后各留 48 字，换行压成 `\\n`（转录一行一条，判据机好切）。 */
    private fun slice(text: String, at: Int, len: Int): String {
        val from = maxOf(0, at - 48)
        val to = minOf(text.length, at + len + 48)
        return text.substring(from, to).replace("\r", "").replace("\n", "\\n")
    }

    /** 请求体里的消息角色（OpenAI 兼容形状；解析不出 ⇒ 一条"解析失败"，第二层据此判红）。 */
    private fun rolesOf(body: String): List<String> = runCatching {
        val arr = JSONObject(body).getJSONArray("messages")
        (0 until arr.length()).map { i -> arr.getJSONObject(i).optString("role", "<无角色>") }
    }.getOrElse { listOf("<解析失败 ${it.javaClass.simpleName}>") }

    /** 复原通道时的协议键（ProviderPrefs 只认这两档，其余落到 openai_compat）。 */
    private fun restoreProtocol(p: com.example.zhengdao.baopu.LlmProtocol): String =
        if (p == com.example.zhengdao.baopu.LlmProtocol.ANTHROPIC) "anthropic" else "openai_compat"

    private fun sayNotes(name: String, text: String) {
        val notes = runCatching { CalibrationWiring.notes(text) }.getOrElse { t -> listOf("<异常 ${t.javaClass.simpleName}: ${t.message}>") }
        // 触发决策是「场景到底有没有被 738 认成要注入」的机器可判口径（不是"看起来一致"）。
        val d = runCatching { CalibrationTrigger.decide(text, CalibrationAssembly.lexicon()) }.getOrNull()
        say("── 场景「$name」 用户输入：$text")
        say("   触发决策 calibrate=${d?.calibrate} level=${d?.level} 命中部位=${d?.matchedZones} 风格=${d?.style}")
        say("   注入条数 = ${notes.size}")
        notes.forEachIndexed { i, line -> say("   [${i + 1}] $line") }
        say("   —— 形状行=${notes.count { it.startsWith("[下体形状]") }} 体毛行=${notes.count { it.startsWith("[体毛]") }} " +
            "外观读数行=${notes.count { it.startsWith("[外观读数]") }} 外观卡行=${notes.count { it.startsWith("[外观]") }}")
    }

    companion object {
        private const val TAG = "E2E1155"

        /** 三层断言用的三个字面量（判据机按同名常量核，见 zd1186_gate.py）。 */
        private const val BODY_TAG = "[身体]"
        private const val FAT_OLD = "体脂25%"
        private const val FAT_NEW = "体脂12%"

        /** ③ 的语义判据：数值口径的三种写法都要认。 */
        private val SEMANTIC = Regex(
            "(体脂|脂肪|脂)[^。；;，,\\n]{0,10}(十二|12\\s*%|12％|一成二)|" +
                "(十二|12\\s*%|12％|一成二)[^。；;，,\\n]{0,10}(体脂|脂肪)",
        )

        /** 三例场景（工单指定）：寒冷搬重物＋粗布衣 / 不同材质衣物与汗 / 挑担上山 vs 平地。 */
        private val SCENARIOS = listOf(
            "寒冷搬重物＋粗布衣" to
                "腊月的风里，他扛着两袋水泥上坡，粗布褂子的肩缝磨着肩头，停下来时出汗不止。用一百五十字写这一小段。",
            "不同材质衣物与汗" to
                "同一个人，先穿粗麻布褂子、再换细棉衫，同样的活干下来，出汗一样多。用一百五十字写这中间的差别。",
            "挑担上山 vs 平地" to
                "他挑着担子走平地，和挑着担子上山，出汗、呼吸、脚步都不一样。用一百五十字写这两种情形。",
        )

        private const val SCENE_CARRY =
            "腊月的风里，他扛着两袋水泥上坡，粗布褂子的肩缝磨着肩头，停下来时出汗不止。用一百五十字写这一小段。"

        /** 一轮真模型最多等多久（思考型模型 + 代理网关，给足）。 */
        private const val TURN_WAIT_MS = 240_000L

        /**
         * 取证用的模型名：默认取 app 当前配置的那个（真机上配好了就直接用），
         * 要显式指定就 `-e probeModel <名字>`。
         *
         * 1186 复审：原值写死 `[CodeB]gemini-3.1-pro-preview` —— 那是 1155 那家网关当时
         * /v1/models 里真有的一个；换到别家（DeepSeek 直连、别家中转）就查无此模型 ⇒
         * 请求发出去、回复 0 字，看起来像「录音代理坏了」，其实是模型名不对。
         */
        private fun probeModel(fallback: String): String =
            InstrumentationRegistry.getArguments().getString("probeModel")
                ?.takeIf { it.isNotBlank() }
                ?: fallback

        /** 自定义通道的 base：默认取 app 当前配置的那个（同 probeModel 的道理，别写死某一家网关）。 */
        private fun customBase(fallback: String): String =
            InstrumentationRegistry.getArguments().getString("customBase")
                ?.takeIf { it.isNotBlank() }
                ?: fallback
    }
}

/**
 * 本机录音代理（第一千一百八十六批 · ② 第二层「进了请求」的装置）。
 *
 * 为什么必须是「抓真实请求」：T4 原来只从 `CalibrationWiring.notes()` 读注入行——那是**上游**，
 * 证明不了这一行真的进了发出去的字节。本类让生产照常发请求，只在路径上停一下：
 *
 * ```
 * App（生产 LlmClient，baseUrl 指向环回明文） → 本机 ReqRecorder → TLS → 真网关
 * ```
 *
 * 只做三件事：① 把请求正文原样记下来；② 把请求原样转发上游（Host / Content-Length 按上游改，
 * Connection 改 close）；③ 把上游响应原样回灌给 App。**不改写正文一个字节**——记下来的就是
 * 生产拼出来的那份。
 *
 * 为什么 baseUrl 指环回是合规的：`Provider.isPermittedBaseUrl` 明写「http 只放行环回，仅限本机测试」，
 * `network_security_config.xml` 也只对 127.0.0.1/localhost 放明文。上游那一跳仍是 TLS，
 * 且开 `endpointIdentificationAlgorithm=HTTPS`（证书按 host 校验，与 OkHttp 同口径）。
 */
private class ReqRecorder(upstreamHost: String, private val upstreamPath: String = "") {

    private val host: String = upstreamHost
    private val basePath: String = upstreamPath.trimEnd('/')
    private val server: ServerSocket = ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"))
    private val bodies: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf())
    private val notes: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf())

    /** 生产 baseUrl 指向这里（`{base}/chat/completions`）。 */
    val base: String = "http://127.0.0.1:${server.localPort}/v1"

    init {
        Thread({
            while (!server.isClosed) {
                val client = runCatching { server.accept() }.getOrNull() ?: break
                Thread({ serve(client) }, "zd1186-proxy").apply { isDaemon = true }.start()
            }
        }, "zd1186-accept").apply { isDaemon = true }.start()
    }

    /** 取号：`mark()` 之后录到的就是这一轮发出去的请求。 */
    fun mark(): Int = synchronized(bodies) { bodies.size }

    fun since(mark: Int): List<String> = synchronized(bodies) { bodies.drop(mark).toList() }

    /** 装置自己的异常（上游连不上/握手失败）。回灌阶段断流是常态，不入账。 */
    fun notes(): List<String> = synchronized(notes) { notes.toList() }

    fun close() {
        runCatching { server.close() }
    }

    private fun serve(client: Socket) {
        try {
            client.soTimeout = 240_000
            val input = client.getInputStream()
            val head = readHead(input)
            val body = if (head == null) null else readBody(input, head)
            if (body != null) bodies.add(String(body, Charsets.UTF_8))
            if (head == null || body == null) {
                notes.add("请求没读全（head=${head != null} body=${body != null}）")
            } else {
                relay(head, body, client)
            }
        } catch (t: Throwable) {
            notes.add("${t.javaClass.simpleName}: ${t.message}")
        } finally {
            runCatching { client.close() }
        }
    }

    private fun relay(head: String, body: ByteArray, client: Socket) {
        val up = try {
            openUpstream()
        } catch (t: Throwable) {
            notes.add("上游连接失败 ${t.javaClass.simpleName}: ${t.message}")
            return
        }
        try {
            writeUpstream(up, head, body)
            runCatching { copy(up.getInputStream(), client.getOutputStream()) }
        } catch (t: Throwable) {
            notes.add("上游写失败 ${t.javaClass.simpleName}: ${t.message}")
        } finally {
            runCatching { up.close() }
        }
    }

    private fun openUpstream(): SSLSocket {
        val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
        val ssl = factory.createSocket() as SSLSocket
        ssl.connect(InetSocketAddress(host, 443), 20_000)
        ssl.soTimeout = 240_000
        val params = ssl.sslParameters
        params.serverNames = listOf(SNIHostName(host))
        params.endpointIdentificationAlgorithm = "HTTPS"
        ssl.sslParameters = params
        ssl.startHandshake()
        return ssl
    }

    /** 原样转发：只改 Host / Content-Length / Connection 三处（正文一个字节不动）。 */
    private fun writeUpstream(up: SSLSocket, head: String, body: ByteArray) {
        val lines = head.removeSuffix("\r\n\r\n").split("\r\n")
        val sb = StringBuilder(forwardLine(lines.first())).append("\r\n")
        lines.drop(1).forEach { h ->
            val name = h.substringBefore(':').trim().lowercase()
            if (name.isNotEmpty() && name != "host" && name != "connection" && name != "content-length") {
                sb.append(h).append("\r\n")
            }
        }
        sb.append("Host: ").append(host).append("\r\n")
        sb.append("Content-Length: ").append(body.size).append("\r\n")
        sb.append("Connection: close\r\n\r\n")
        val out = up.getOutputStream()
        out.write(sb.toString().toByteArray(Charsets.UTF_8))
        out.write(body)
        out.flush()
    }

    /** 把环回路径换回上游的 base 路径（上游不是 `/v1` 时也对得上）。 */
    private fun forwardLine(line: String): String {
        val parts = line.split(" ")
        if (parts.size != 3) return line
        return parts[0] + " " + basePath + parts[1].removePrefix("/v1") + " " + parts[2]
    }

    private fun readHead(input: InputStream): String? {
        val sb = StringBuilder()
        var state = 0
        while (true) {
            val b = input.read()
            if (b < 0) return null
            sb.append(b.toChar())
            state = when {
                state == 0 && b == 13 -> 1
                state == 1 && b == 10 -> 2
                state == 2 && b == 13 -> 3
                state == 3 && b == 10 -> 4
                b == 13 -> 1
                else -> 0
            }
            if (state == 4) return sb.toString()
        }
    }

    private fun readBody(input: InputStream, head: String): ByteArray? {
        val len = head.split("\r\n")
            .firstOrNull { it.trim().startsWith("Content-Length:", ignoreCase = true) }
            ?.substringAfter(':')?.trim()?.toIntOrNull() ?: return ByteArray(0)
        val buf = ByteArray(len)
        var off = 0
        while (off < len) {
            val n = input.read(buf, off, len - off)
            if (n < 0) return null
            off += n
        }
        return buf
    }

    private fun copy(from: InputStream, to: OutputStream) {
        val buf = ByteArray(16_384)
        while (true) {
            val n = from.read(buf)
            if (n < 0) break
            to.write(buf, 0, n)
            to.flush()
        }
    }
}
