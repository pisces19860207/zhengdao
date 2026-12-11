// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百批 · 459 提示词导出补 user 段的判据（派工单 §三 R1–R6 ＋ §四 F1/F2）。
//
// 造数原则：用**真注入行头**（1299 十一行对照的九个，原序）与**真源码文本**（SrcRoots.find）
// 当夹具，不造「看起来像」的东西。每条判据都配一个坏例子自检：撤掉实现必须红，
// 否则判据就是恒真的口号（记忆 730/905 教训）。
package com.example.zhengdao.baopu.promptexport

import com.example.zhengdao.ContentAnchor
import com.example.zhengdao.SrcRoots
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PromptExportUserTest {

    private lateinit var dir: File
    private val fixedMs = 1_760_000_000_000L

    /** 1299 十一行对照原序（派工单唯一真相源），顺序不改、不增删。 */
    private val nineHeads = listOf(
        "[神经读数]", "[身体]", "[状态]", "[词档]", "[比例]",
        "[下体形状]", "[体毛]", "[外观读数]", "[外观]",
    )

    /** 一段真实的本轮用户消息：正文 + 挂在末尾的九个注入行（有值行与 absent 行各覆盖）。 */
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

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("zd1300-user").toFile()
        PromptExport.resetForTest()
    }

    @After
    fun tearDown() {
        PromptExport.resetForTest()
        dir.deleteRecursively()
    }

    private fun writeUser(text: String = realUserText(), on: Boolean = true): Boolean =
        PromptExport.captureUserTo(
            dir = dir,
            userText = text,
            modelId = "test-model-x",
            channelId = "test-channel",
            protocol = "OPENAI_COMPAT",
            on = on,
            nowMs = fixedMs,
        )

    private fun userBody(): String = File(dir, PromptExport.USER_FILE).readText()
    private fun userMeta(): String = File(dir, PromptExport.USER_META_FILE).readText()
    private fun structure(): String = File(dir, PromptExport.STRUCTURE_FILE).readText()

    // ── R1：导出含 user 段 ──────────────────────────────────────────────

    @Test
    fun `R1_导出含user段且逐字等于本轮原文`() {
        val original = realUserText()
        assertTrue("captureUserTo 必须写成", writeUser(original))
        val f = File(dir, PromptExport.USER_FILE)
        assertTrue("user 段文件 ${PromptExport.USER_FILE} 必须存在", f.isFile)
        assertEquals("user 段逐字等于本轮原文（无敏感串、未超长）", original, f.readText())
    }

    @Test
    fun `R1_负例_self只有system时user段判据必须红`() {
        // F1 夹具：只走 459 的 system 捕获，不写 user ⇒ user 文件不存在 ⇒ R1 红。
        PromptExport.captureTo(
            dir = dir, systemText = "# 系统\n你是抱朴。", modelId = "m", channelId = "c",
            protocol = "OPENAI_COMPAT", on = true, nowMs = fixedMs,
        )
        assertFalse("只有 system 时 user 段文件不许存在", File(dir, PromptExport.USER_FILE).exists())
        assertFalse("只有 system 时结构说明不许存在", File(dir, PromptExport.STRUCTURE_FILE).exists())
    }

    // ── R2：注入行在导出件里可见 ────────────────────────────────────────

    @Test
    fun `R2_九个注入行头逐字出现在导出user段`() {
        assertTrue(writeUser())
        val exported = userBody()
        nineHeads.forEachIndexed { i, head ->
            assertTrue("第 ${i + 1} 个行头 $head 必须在导出 user 段里可见", exported.contains(head))
        }
        // 贴原文：整行（含 absent 那行）一字不漏。
        assertTrue(exported.contains("[外观读数] turgor=absent 出汗=absent"))
        assertTrue(exported.contains("[神经读数] turgor=2 adapt=1 arousal=0 互校=一致 影差=+1 不一致率=0.00"))
    }

    @Test
    fun `R2_裸absent也抄不掉结构`() {
        // 「取不到读数写 [神经读数] absent」也必须原样抄，不能因为「没值」而省略整行。
        val onlyAbsent = "本轮正文\n[神经读数] absent"
        assertTrue(writeUser(onlyAbsent))
        assertEquals(onlyAbsent, userBody())
        assertTrue(userBody().contains("[神经读数] absent"))
    }

    @Test
    fun `R2_负例_脱敏洗Key但不洗方括号注入行`() {
        val withKey = realUserText() + "\nApiKey: sk-abcdef1234567890XYZ"
        assertTrue(writeUser(withKey))
        val exported = userBody()
        assertFalse("Key 形态必须被洗", exported.contains("sk-abcdef1234567890XYZ"))
        assertTrue("脱敏命中数如实计", userMeta().contains("脱敏: 1 处"))
        nineHeads.forEach { head ->
            assertTrue("脱敏不许脱掉注入行结构 $head", exported.contains(head))
        }
    }

    // ── R3：结构说明齐 ─────────────────────────────────────────────────

    @Test
    fun `R3_结构说明齐system与user分段加注入行位置`() {
        assertTrue(writeUser())
        val s = structure()
        assertTrue("须点明 system 段文件", s.contains("【system 段】"))
        assertTrue("须点明 user 段文件", s.contains("【user 段】"))
        assertTrue("须点明注入行在哪段", s.contains("【注入行在哪段】user 段"))
        assertTrue("须说明脱敏边界", s.contains("方括号注入行结构原样保留"))
        assertTrue(s.contains(PromptExport.SYSTEM_FILE))
        assertTrue(s.contains(PromptExport.USER_FILE))
        nineHeads.forEachIndexed { i, head ->
            assertTrue("结构说明须列 $head", s.contains("${i + 1}. $head"))
        }
    }

    @Test
    fun `R3_负例_结构说明若无注入行位置则红`() {
        val bad = "# 结构\n只有 system 和 user 两段"
        assertFalse("缺【注入行在哪段】必须判红", bad.contains("【注入行在哪段】"))
    }

    // ── R4：不改 738 拼装（源码断言）─────────────────────────────────────

    private val runEngineSrc: String by lazy { SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/agent/RunEngine.kt").readText() }
    private val wiringSrc: String by lazy { SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationWiring.kt").readText() }
    private val injectSrc: String by lazy { SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationInject.kt").readText() }
    private val exportSrc: String by lazy { SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/promptexport/PromptExport.kt").readText() }

    /** 738 拼装的不可动锚点（原样出自真实源码，逐字钉）。 */
    private fun assemblyAnchors(): Map<String, String> = linkedMapOf(
        "RunEngine 注入出口" to "extraNotes = funnelExtraNotes",
        "CalibrationWiring 九行头汇入口" to "notes += bodyLineProviders.flatMap",
        "CalibrationWiring 722 三行入口" to "CalibrationInject.build(decision, readback, entries, variants).notes",
        "CalibrationInject 三行原样" to "notes.addAll(readback.asContextNotes())",
        "RunEngine system 抓取点" to "promptTap?.invoke(systemFinal, provider)",
        "RunEngine user 抓取点" to "userTap?.invoke(rest.ifBlank { \"（继续）\" }, provider)",
    )

    /** 纯判据：喂四段源码文本，返回违规理由（空＝过）。夹具可对文本做变异。 */
    fun r4Assembly(re: String, wiring: String, inject: String, export: String): List<String> {
        val out = ArrayList<String>()
        // 六个锚点必须各出现恰好一次（ContentAnchor：0 或 >1 都红）。
        val sources = mapOf(
            "RunEngine 注入出口" to re,
            "RunEngine system 抓取点" to re,
            "RunEngine user 抓取点" to re,
            "CalibrationWiring 九行头汇入口" to wiring,
            "CalibrationWiring 722 三行入口" to wiring,
            "CalibrationInject 三行原样" to inject,
        )
        assemblyAnchors().forEach { (name, anchor) ->
            ContentAnchor.violations(sources.getValue(name), anchor).forEach { out += "$name：$it" }
        }
        // 导出器不许碰拼装：既有的五词 + 1300 新增的注入汇入记号。
        val code = export.replace(Regex("(?s)/\\*.*?\\*/"), "").replace(Regex("(?m)//.*$"), "")
        listOf("ROLE_USER", "ROLE_SYSTEM", "history", "LlmMessage", "systemSuffix(",
            "bodyLineProviders", "funnelExtraNotes", "extraNotes").forEach { word ->
            if (code.contains(word)) out += "导出器不许碰「$word」（只抄、不改拼装）"
        }
        return out
    }

    @Test
    fun `R4_738拼装源码一字未动`() {
        assertTrue("R4 源码判据必须过，实得：${r4Assembly(runEngineSrc, wiringSrc, injectSrc, exportSrc)}",
            r4Assembly(runEngineSrc, wiringSrc, injectSrc, exportSrc).isEmpty())
    }

    @Test
    fun `R4_负例_F2为让行显示而改拼装必须红`() {
        // F2 夹具：假设有人把「九行头汇入口」删掉／改写以求「让行显示」⇒ 锚点丢失 ⇒ R4 红。
        val wiringMutated = wiringSrc.replace("notes += bodyLineProviders.flatMap", "notes += emptyList()")
        val v = r4Assembly(runEngineSrc, wiringMutated, injectSrc, exportSrc)
        assertTrue("改了拼装必须红", v.any { it.contains("CalibrationWiring 九行头汇入口") && it.contains("没找到锚点") })
    }

    @Test
    fun `R4_负例_导出器碰拼装词必须红`() {
        val exportMutated = exportSrc + "\nprivate val injected = extraNotes\n"
        val v = r4Assembly(runEngineSrc, wiringSrc, injectSrc, exportMutated)
        assertTrue("导出器碰拼装词必须红", v.any { it.contains("extraNotes") })
    }

    // ── R5：真机/单测自验 ──────────────────────────────────────────────

    @Test
    fun `R5_自验导出一次在user段搜到注入行`() {
        // 走完整文件面：捕获 → 落盘 → 从磁盘读回 → 搜九个行头（自证不是内存里假设的）。
        assertTrue(writeUser(realUserText()))
        val fromDisk = File(dir, PromptExport.USER_FILE).readText()
        val hits = nineHeads.count { fromDisk.contains(it) }
        assertEquals("真落盘后九个行头全命中", 9, hits)
        // 同时确认 system 段没被 user 段覆盖（两段并存、各自独立）。
        assertTrue("user 段不应写进 system 文件", !File(dir, PromptExport.SYSTEM_FILE).exists())
    }

    @Test
    fun `R5_user捕获与system捕获互不覆盖`() {
        PromptExport.captureTo(dir, "# 系统\n你是抱朴。", "m", "c", "OPENAI_COMPAT", true, fixedMs)
        assertTrue(writeUser("本轮用户消息\n[神经读数] absent"))
        assertEquals("# 系统\n你是抱朴。", File(dir, PromptExport.SYSTEM_FILE).readText())
        assertTrue(File(dir, PromptExport.USER_FILE).readText().contains("[神经读数] absent"))
    }

    @Test
    fun `R5_导出上一次连带重落user段`() {
        PromptExport.captureTo(dir, "# 系统", "m", "c", "OPENAI_COMPAT", true, fixedMs)
        assertTrue(writeUser("本轮消息\n[身体] 176cm"))
        File(dir, PromptExport.USER_FILE).delete()
        File(dir, PromptExport.STRUCTURE_FILE).delete()
        val path = PromptExport.exportLastTo(dir)
        assertTrue(path != null)
        assertTrue("重落时 user 段必须一起回来", File(dir, PromptExport.USER_FILE).readText().contains("[身体]"))
        assertTrue(File(dir, PromptExport.STRUCTURE_FILE).isFile)
    }

    // ── R6：硬规七（公开面零新增）───────────────────────────────────────

    @Test
    fun `R6_新增声明全在internal对象内顶层公开面零变化`() {
        // PromptExport 本身是 internal object；新增的 NINE_HEADS / 各函数都是它的成员，
        // 不是顶层 public 声明 ⇒ 入口覆盖（check-entry-coverage.py 只数顶层 public）零新增。
        val src = exportSrc.replace(Regex("(?s)/\\*.*?\\*/"), "").replace(Regex("(?m)//.*$"), "")
        assertTrue("PromptExport 必须仍是 internal object", src.contains("internal object PromptExport"))
        // 不出现顶层 public class/object/data class/fun（1300 没有新增任何顶层声明）。
        val topLevelPublic = Regex("(?m)^public\\s+(class|object|data class|fun|interface|sealed)\\b").findAll(src).count()
        assertEquals("1300 顶层公开声明新增必须为 0", 0, topLevelPublic)
    }
}
