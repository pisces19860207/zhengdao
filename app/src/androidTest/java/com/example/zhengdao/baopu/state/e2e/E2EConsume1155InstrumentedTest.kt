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
import org.junit.After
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
            val original = spec.readText(Charsets.UTF_8)
            say("改前原文长度 = ${original.length} 字节")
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
     */
    @Test
    fun T4_真实模型回复的前后对比() {
        section("⑦ 输出面：真模型两轮（改前 / 改后）") {
            // 通道本身是通的，但设置里那个模型名在这家网关已经不存在（实测 503
            // "No available channel for model gemini-4-hydrogen"）。取证期间**临时**把自定义通道的
            // 模型名换成网关 /v1/models 里真实存在的 [premium]gemini-2.5-flash，跑完在 finally 改回原值
            // —— 换模型走的是设置页同一条 API（BaopuRuntime.switchChannel），不是改库。
            val oldModel = BaopuRuntime.provider(ctx).model
            val key = com.example.zhengdao.baopu.ProviderPrefs.storedKey(ctx, "custom").orEmpty()
            say("[turn] 原模型 = $oldModel → 临时换成 $PROBE_MODEL（跑完复原）")
            BaopuRuntime.switchChannel(ctx, "custom", key, CUSTOM_BASE, PROBE_MODEL, "openai_compat")
            try {
                val engine = BaopuRuntime.engine(ctx)
                val db = BaopuRuntime.db(ctx)
                val root = BaopuRuntime.workspaceRoot(ctx)
                val spec = File(root, CalibrationBodySource.REL_SPEC)
                val original = spec.readText(Charsets.UTF_8)
                try {
                    val before = turn(engine, db, "1155取证·改前", SCENE_CARRY)
                    say("── 改前回复（${before.length} 字）──")
                    say(before)
                    val changed = original.replace("\"bodyFatPct\": 25.0", "\"bodyFatPct\": 12.0")
                    spec.writeText(changed, Charsets.UTF_8)
                    Thread.sleep(2100)
                    CalibrationAssembly.rebuild()
                    val after = turn(engine, db, "1155取证·改后", SCENE_CARRY)
                    say("── 改后回复（${after.length} 字）──")
                    say(after)
                    say("两段逐字相同 = ${before == after}")
                    say("改前回复里出现「体脂」或「25」= ${before.contains("体脂") || before.contains("25")}")
                    say("改后回复里出现「体脂」或「12」= ${after.contains("体脂") || after.contains("12")}")
                    assertTrue("⑦ 两轮都必须真拿到模型输出（空回复不算过）", before.isNotBlank() && after.isNotBlank())
                } finally {
                    spec.writeText(original, Charsets.UTF_8)
                    Thread.sleep(2100)
                    CalibrationAssembly.rebuild()
                    say("[复原] 身体.json 已写回原文")
                }
            } finally {
                BaopuRuntime.switchChannel(ctx, "custom", key, CUSTOM_BASE, oldModel, "openai_compat")
                say("[复原] 模型名已改回 $oldModel")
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
            val oldModel = BaopuRuntime.provider(ctx).model
            val key = com.example.zhengdao.baopu.ProviderPrefs.storedKey(ctx, "custom").orEmpty()
            say("[turn] 原模型 = $oldModel → 临时换成 $PROBE_MODEL（跑完复原）")
            BaopuRuntime.switchChannel(ctx, "custom", key, CUSTOM_BASE, PROBE_MODEL, "openai_compat")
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
                BaopuRuntime.switchChannel(ctx, "custom", key, CUSTOM_BASE, oldModel, "openai_compat")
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

        /** 取证用的模型名：取自网关 /v1/models 现列（设置里那个已 503）。 */
        private const val PROBE_MODEL = "[CodeB]gemini-3.1-pro-preview"

        /** 自定义通道的 base（与设置里那一格同值）。 */
        private const val CUSTOM_BASE = "https://gemai.huchan.cn/v1"
    }
}
