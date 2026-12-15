// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百二十七批 · 提示词诊断件的**隐私边界**判据（派工单 §判据 R1–R7 ＋ §夹具 F1/F2）。
//
// 病根：1300 的 user 段捕获有价值，但写入口只有调试手段（adb 改 SP）——
// 日常用 Debug 包时用户的原话会被复制进本机诊断缓存，用户既看不见也关不掉。
//
// 造数原则（与 1300 同款）：用真源码文本（SrcRoots.find）与真 Key 形态当夹具；
// 每条判据都配一个坏例子自检：撤掉实现必须红，否则判据就是恒真的口号。
package com.example.zhengdao.baopu.promptexport

import com.example.zhengdao.SrcRoots
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PromptExportPrivacyTest {

    private lateinit var dir: File
    private val fixedMs = 1_760_000_000_000L

    /** 1299 十一行对照原序（与 1300 测试同源），顺序不改、不增删。 */
    private val nineHeads = listOf(
        "[神经读数]", "[身体]", "[状态]", "[词档]", "[比例]",
        "[下体形状]", "[体毛]", "[外观读数]", "[外观]",
    )

    private fun realUserText(): String = buildString {
        appendLine("把这段写作任务完成：写 40 词，挑夫上山。")
        appendLine(nineHeads[0] + " turgor=2 adapt=1 arousal=0 互校=一致 影差=+1 不一致率=0.00")
        appendLine(nineHeads[1] + " 176cm · 体脂25% · 肌肉档3 · 肩峰宽41cm · 胸/腰:88/74cm")
        appendLine(nineHeads[2] + " turgor:未接入 · 出汗:未接入（658未合）")
        appendLine(nineHeads[3] + " 会阴/阴茎/阴囊/腹股沟")
        appendLine(nineHeads[4] + " 身高档=中 · 头身比档=7.5")
        appendLine(nineHeads[5] + " 冠沟:可观察 · 系带:可观察")
        appendLine(nineHeads[6] + " 分布:未接入 · 季节:未接入")
        appendLine(nineHeads[7] + " turgor=absent 出汗=absent")
        append(nineHeads[8] + " 体型=匀称 · 皮肤=中性｜来源:card｜asOf:2026-12-11")
    }

    private val settingsSrc: String by lazy {
        SrcRoots.find("app/src/main/java/com/example/zhengdao/ui/baopu/BaopuSettingsScreen.kt").readText()
    }
    private val stringsZh: String by lazy {
        SrcRoots.find("src/main/res/values/strings.xml").readText()
    }
    private val stringsEn: String by lazy {
        SrcRoots.find("src/main/res/values-en/strings.xml").readText()
    }
    private val exportSrc: String by lazy {
        SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/promptexport/PromptExport.kt").readText()
    }

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("zd1327-privacy").toFile()
        PromptExport.resetForTest()
    }

    @After
    fun tearDown() {
        PromptExport.resetForTest()
        dir.deleteRecursively()
    }

    private fun writeAllFive() {
        dir.mkdirs()
        PromptExport.FILES.forEachIndexed { i, name ->
            File(dir, name).apply {
                writeText("第 $i 份诊断件", Charsets.UTF_8)
                setLastModified(fixedMs + i * 1_000L)
            }
        }
    }

    private fun userBody(): String = File(dir, PromptExport.USER_FILE).readText()

    // ── R1：设置页有开关与状态（源码面判据；file:行见报告 §二）──────────────

    /**
     * 纯判据：喂页面源码与中英文案，返回违规理由（空＝过）。夹具可对文本做变异。
     */
    fun wiringViolations(src: String, zh: String, en: String): List<String> {
        val out = ArrayList<String>()
        listOf(
            "PromptExport.setEnabled(ctx, want)" to "开关写入口",
            "PromptExport.statusNow(ctx)" to "状态读数",
            "PromptExport.clear(ctx)" to "清除入口",
            "R.string.baopu_prompt_export_state" to "当前状态行",
            "R.string.baopu_prompt_export_last" to "上次捕获行",
            "R.string.baopu_prompt_export_clear" to "清除按钮",
        ).forEach { (needle, name) ->
            if (!src.contains(needle)) out += "缺$name（$needle）"
        }
        if (!src.contains("checked = status.enabled")) out += "开关没有绑定当前状态（checked = status.enabled）"
        listOf(
            "baopu_prompt_export_card", "baopu_prompt_export_title", "baopu_prompt_export_desc",
            "baopu_prompt_export_policy", "baopu_prompt_export_state", "baopu_prompt_export_on",
            "baopu_prompt_export_off", "baopu_prompt_export_last", "baopu_prompt_export_never",
            "baopu_prompt_export_clear", "baopu_prompt_export_cleared", "baopu_prompt_export_none",
        ).forEach { key ->
            if (!zh.contains("name=\"$key\"")) out += "zh 缺文案 $key"
            if (!en.contains("name=\"$key\"")) out += "en 缺文案 $key"
        }
        return out
    }

    @Test
    fun `R1_设置页有开关与当前状态`() {
        val v = wiringViolations(settingsSrc, stringsZh, stringsEn)
        assertTrue("R1 设置页接线必须齐，实得：$v", v.isEmpty())
        // 状态三件之外，默认策略必须写在可见文案里（R4 的界面侧）。
        assertTrue("界面须写明默认策略", stringsZh.contains("调试版开、正式版关"))
    }

    @Test
    fun `R1_负例_F1无开关只能靠调试手段必须红`() {
        // F1 夹具：假设页面没有开关写入口（1300 之后的原状）⇒ R1 必须红。
        val noSwitch = settingsSrc.replace("PromptExport.setEnabled(ctx, want)", "")
        val v = wiringViolations(noSwitch, stringsZh, stringsEn)
        assertTrue("没有可见开关必须被咬住", v.any { it.contains("缺开关写入口") })
    }

    @Test
    fun `R1_状态读数区分开与关且带上次捕获时间`() {
        writeAllFive()
        val on = PromptExport.statusOf(dir, devMode = true, pref = null)
        assertTrue("debug 缺省＝开", on.enabled)
        assertEquals("五份诊断件都要数进去", 5, on.files)
        assertNotNull("有诊断件就必须有上次捕获时间", on.lastCaptureMs)
        assertTrue("上次捕获取最后修改时间", on.lastCaptureMs!! >= fixedMs + 3_000L)
        val off = PromptExport.statusOf(dir, devMode = false, pref = false)
        assertFalse("关着时状态必须显示关", off.enabled)
        val empty = Files.createTempDirectory("zd1327-empty").toFile()
        try {
            assertNull("空目录不编假时间", PromptExport.statusOf(empty, true, null).lastCaptureMs)
        } finally {
            empty.deleteRecursively()
        }
    }

    // ── R2：能清除诊断件（用例）────────────────────────────────────────

    @Test
    fun `R2_清除上一轮五份诊断件并清空状态`() {
        writeAllFive()
        assertEquals("五份都在", 5, PromptExport.statusOf(dir, true, null).files)
        assertEquals("清除必须删掉五份", 5, PromptExport.clearTo(dir))
        PromptExport.FILES.forEach { name ->
            assertFalse("$name 必须已被删除", File(dir, name).exists())
        }
        assertEquals("清完状态归零", 0, PromptExport.statusOf(dir, true, null).files)
        assertNull("清完没有「上一次」可导", PromptExport.exportLastTo(dir))
    }

    @Test
    fun `R2_负例_只删文件不清内存则导出会复活上一轮`() {
        // 反证「清内存」这一半是承重的：只删盘、不清缓存 ⇒ exportLast 把原话写回来。
        PromptExport.captureTo(dir, "# 系统\n你是抱朴。", "m", "c", "OPENAI_COMPAT", on = true, nowMs = fixedMs)
        assertTrue(
            PromptExport.captureUserTo(
                dir, "本轮原话：这是不该被复活的内容", "m", "c", "OPENAI_COMPAT", on = true,
            ),
        )
        PromptExport.FILES.forEach { File(dir, it).delete() }
        assertNotNull("只删盘时缓存还能复活（证明清缓存必要）", PromptExport.exportLastTo(dir))
        assertTrue(File(dir, PromptExport.USER_FILE).readText().contains("不该被复活"))
        // 真正的清除键：盘＋缓存一起清 ⇒ 复活不了。
        assertEquals("清掉刚复活的五份", 5, PromptExport.clearTo(dir))
        assertNull("清缓存后不再复活", PromptExport.exportLastTo(dir))
    }

    // ── R3：四家 Key 形态各一条脱敏用例（贴读数进报告）────────────────────

    /** 假 DeepSeek key（源码分片、运行期拼）：GitHub push protection 会拦「sk-＋32hex」字面量。 */
    private val FAKE_DEEPSEEK = listOf("sk-", "9f86d081", "884c7d65", "9a2feaa0c55ad015").joinToString("")

    private fun assertScrubbed(label: String, secret: String, raw: String, mustKeep: String? = null) {
        val out = PromptExport.scrub(raw)
        assertFalse("$label 的 Key 形态不许出现在导出件里", out.text.contains(secret))
        assertTrue("$label 必须留下脱敏痕迹 ***", out.text.contains("***"))
        assertTrue("$label 命中数必须 ≥1（实得 ${out.hits}）", out.hits >= 1)
        mustKeep?.let { assertTrue("$label 不许洗掉正常文本「$it」", out.text.contains(it)) }
    }

    @Test
    fun `R3_四家Key形态各一条脱敏用例`() {
        // ① deepseek：sk- ＋ 32 位十六进制
        // ⚠️ 假 key 分片拼装：源码里不出现完整字面量 —— GitHub push protection 把「sk- ＋ 32 位 hex」
        // 当成真密钥拦过（GH013）。测试要的形状仍在，只是不在源码里成串。
        assertScrubbed(
            "deepseek", FAKE_DEEPSEEK,
            "deepseek key=$FAKE_DEEPSEEK 后面还有正文",
            mustKeep = "后面还有正文",
        )
        // ② openai 兼容：sk-proj- 长串（含 - 与 _）
        assertScrubbed(
            "openai", "sk-proj-AbCdEf123456_gh-JKL789mnopQR",
            "Authorization: Bearer sk-proj-AbCdEf123456_gh-JKL789mnopQR",
        )
        // ③ anthropic：sk-ant-api03- 长串（x-api-key 头）
        assertScrubbed(
            "anthropic", "sk-ant-api03-abcDEF123456_ghiJKL789-mnoPQR012",
            "x-api-key: sk-ant-api03-abcDEF123456_ghiJKL789-mnoPQR012",
        )
        // ④ custom：不带 sk- 前缀的网关 Key（头名保留，只洗值）
        val custom = "7f3c9a1b2d4e6f8091a2b3c4d5e6f708"
        val out = PromptExport.scrub("x-api-key: $custom")
        assertFalse("custom 的裸 Key 必须被洗", out.text.contains(custom))
        assertEquals("头名保留、只洗值", "x-api-key: ***", out.text)
        assertTrue("custom 命中数 ≥1", out.hits >= 1)
    }

    @Test
    fun `R3_custom的URL参数与JWT也洗`() {
        val url = "https://gw.example.com/v1?key=abcdEFGH12345678&model=x"
        val urlOut = PromptExport.scrub(url)
        assertFalse("URL 里的 key 必须被洗", urlOut.text.contains("abcdEFGH12345678"))
        assertTrue("查询参数保留参数名", urlOut.text.contains("?key=***"))

        val jwt = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.dozjgNryP4J3jVmNHl0w5N_XgL0n3I9PlFUP0THsR8U"
        val jwtOut = PromptExport.scrub("token=$jwt")
        assertFalse("JWT 必须被洗", jwtOut.text.contains("dozjgNryP4J3jVmNHl0w5N"))
    }

    @Test
    fun `R3_负例_F2某家Key形态漏洗必须红`() {
        // F2 夹具：撤掉「带头名的 Key」这条规则 ⇒ custom 的裸 Key 原样留在导出件里。
        // 造数用非 32 位 hex 的网关 Key，避免被通用 hex 规则兜住（否则证明不了这条规则承重）。
        val customSecret = "gw_LIVE_9a8b7c6d5e4f3a2b"
        val withoutHeader = PromptExport.RULES.filterNot { it.first.pattern.contains("x-api-key") }
        val leaked = PromptExport.scrubWith(withoutHeader, "x-api-key: $customSecret")
        assertTrue("撤掉该规则后必须能看见泄漏（否则判据没牙）", leaked.text.contains(customSecret))
        // 撤掉 sk- 规则 ⇒ deepseek 形态泄漏（用非 32 位 hex 的串，避免被通用 hex 规则兜住，
        // 这样才能证明「sk- 家族」这条规则本身是承重的）。
        val withoutSk = PromptExport.RULES.filterNot { it.first.pattern.contains("sk-") }
        val skSecret = "sk-abcDEF123456_ghiJKL789"
        val leakedSk = PromptExport.scrubWith(withoutSk, "key=$skSecret")
        assertTrue("撤掉 sk- 规则后 deepseek 必漏", leakedSk.text.contains(skSecret))
    }

    // ── R4：Release 默认关（断言）──────────────────────────────────────

    @Test
    fun `R4_Release默认关且Debug默认开可一键关`() {
        assertFalse("release 的缺省必须是关", PromptExport.defaultOn(devMode = false))
        assertFalse("release 未写过 SP ⇒ 关", PromptExport.enabled(devMode = false, pref = null))
        assertTrue("debug 的缺省保留为开", PromptExport.defaultOn(devMode = true))
        assertTrue("debug 未写过 SP ⇒ 开", PromptExport.enabled(devMode = true, pref = null))
        assertFalse("debug 下一键关必须生效", PromptExport.enabled(devMode = true, pref = false))
        assertTrue("release 下也能显式开（SP 优先）", PromptExport.enabled(devMode = false, pref = true))
        // 生产口径确实用 BuildConfig.DEBUG 当缺省。
        assertTrue(
            "enabledNow 的缺省必须取 BuildConfig.DEBUG",
            exportSrc.contains("fun enabledNow(ctx: Context, devMode: Boolean = BuildConfig.DEBUG)"),
        )
    }

    // ── R5：不改 1300 的捕获内容结构 ────────────────────────────────────

    @Test
    fun `R5_捕获内容结构未变_user段逐字等于原文且九行头齐`() {
        val original = realUserText()
        assertTrue(
            PromptExport.captureTo(
                dir, "# 系统\n你是抱朴。", "m", "c", "OPENAI_COMPAT", on = true, nowMs = fixedMs,
            ),
        )
        assertTrue(
            PromptExport.captureUserTo(dir, original, "m", "c", "OPENAI_COMPAT", on = true),
        )
        assertEquals("user 段逐字等于本轮原文（无敏感串时）", original, userBody())
        nineHeads.forEach { head -> assertTrue("九个行头必须原样：$head", userBody().contains(head)) }
        assertEquals("五份文件一张表", 5, PromptExport.FILES.size)
        assertEquals("落盘后正好五份，不许多出状态文件", 5, dir.listFiles()!!.count { it.isFile })
        val structure = File(dir, PromptExport.STRUCTURE_FILE).readText()
        assertTrue("1300 的结构说明仍是「五个文件」", structure.contains("本目录五个文件"))
        assertTrue("注入行位置说明未变", structure.contains("【注入行在哪段】user 段"))
        assertTrue("脱敏边界说明未变", structure.contains("方括号注入行结构原样保留"))
        // 捕获函数的结构锚点（1300 的骨架一字未动，只在脱敏规则里加形态）。
        assertTrue("user 段仍是 scrub→clip→meta→落盘", exportSrc.contains("val scrubbed = scrub(userText)"))
        assertTrue("user 段仍写 writeUserTo", exportSrc.contains("return writeUserTo(dir, clipped.body, meta)"))
        assertTrue("system 段仍写 writeTo", exportSrc.contains("return writeTo(dir, body, meta)"))
    }

    @Test
    fun `R5_负例_脱敏不许破坏九行头结构`() {
        val withKeys = realUserText() + "\nApiKey: sk-abcdef1234567890XYZ"
        assertTrue(PromptExport.captureUserTo(dir, withKeys, "m", "c", "OPENAI_COMPAT", on = true))
        nineHeads.forEach { head -> assertTrue("脱敏后注入行结构必须还在：$head", userBody().contains(head)) }
        assertFalse("Key 必须洗掉", userBody().contains("sk-abcdef1234567890XYZ"))
        assertTrue("脱敏命中数如实计", File(dir, PromptExport.USER_META_FILE).readText().contains("脱敏: 1 处"))
    }

    // ── R6：硬规七（公开面零新增）───────────────────────────────────────

    @Test
    fun `R6_新增声明全在internal对象内顶层公开面零变化`() {
        val code = exportSrc.replace(Regex("(?s)/\\*.*?\\*/"), "").replace(Regex("(?m)//.*$"), "")
        assertTrue("PromptExport 必须仍是 internal object", code.contains("internal object PromptExport"))
        val topLevelPublic =
            Regex("(?m)^public\\s+(class|object|data class|fun|interface|sealed)\\b").findAll(code).count()
        assertEquals("1327 顶层公开声明新增必须为 0", 0, topLevelPublic)
        assertTrue("ExportStatus 必须是 internal", code.contains("internal data class ExportStatus"))
    }
}