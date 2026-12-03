// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千零九十二批判据测试（派工单 §三 判据 R1–R8 ＋ 夹具 F1–F4 ＋ 变异 V1–V3）：
//   R1 写后段清单齐且每项有出处（条款号＋仓内 file:line 逐行打开核）
//   R2 只报不改（HIT 时正文逐字节不变；源码里没有写盘调用）
//   R3 查不了 ⇒ ABSENT／no-truth-source，不许当通过（结论 INCOMPLETE ≠ PASS）
//   R4 默认不阻塞（有 HIT 也返回 Ok）
//   R5 gateMode=on 才拦（拦的是成功信号，文件不回滚）
//   R6 七列同构（表头七列；类型在闭集内）
//   R7 硬规七（本单全 internal，公开面零变化——由编译期可见性保证，测试只核行为）
//   R8 首行 DONE（报告侧）
package com.example.zhengdao.baopu.agent

import com.example.zhengdao.testkit.TempSandboxPool
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NovelPostWriteCheckTest {

    @After
    fun zdCleanSandboxes() = TempSandboxPool.clean()

    private fun tmp(): File = TempSandboxPool.create("novel-1092")

    /** 项目骨架；[targetWords] 为 null ⇒ book.json 不写 chapterTargetWords（字数区间没有真源）。 */
    private fun project(root: File, title: String = "测试书", targetWords: Int? = null): File {
        val dir = File(File(root, NOVEL_ROOT_DIR), title)
        File(dir, NOVEL_BODY_DIR).mkdirs()
        val extra = if (targetWords == null) "" else ""","chapterTargetWords":$targetWords"""
        File(dir, NOVEL_META_FILE).writeText("""{"format":"zhengdao-novel/1","title":"$title"$extra}""")
        return dir
    }

    private fun outline(root: File, chapterNo: Int = 1, drop: String? = null): File {
        val fields = listOf(
            "地点" to "roomId: room-0217",
            "在场" to "charId: char-0931-01",
            "道具" to "objectId: obj-1012-004",
            "时间锚" to "eventId: ev-1012-118",
            "目标" to "让二人进入旧屋并发现缺口",
            "冲突" to "门闩从里面卡住",
            "结果" to "门被撬开，物件留在原地",
        )
        val text = buildString {
            append("# 章纲 ").append(NovelPaths.chapterName(chapterNo)).append('\n')
            for ((k, v) in fields) {
                if (k == drop) continue
                append("## ").append(k).append('\n').append(v).append('\n')
            }
        }
        val f = NovelPaths.sourceFile(root, "测试书", NovelPaths.Asset.CHAPTER_OUTLINE, chapterNo)
        f.parentFile?.mkdirs()
        f.writeText(text)
        return f
    }

    private fun bodyFile(root: File, chapterNo: Int = 1): File =
        NovelPaths.sourceFile(root, "测试书", NovelPaths.Asset.BODY, chapterNo)

    private fun write(root: File, no: Int, body: String, gateMode: Boolean? = null): ToolOutcome {
        val args = JSONObject().put("no", no).put("body", body).put("book", "")
        if (gateMode != null) args.put(NovelChapterWriteTool.ARG_GATE_MODE, gateMode)
        return NovelChapterWriteTool.write(root, args)
    }

    /** 干净正文：第三人称、无禁词、无重复标点。 */
    private val clean = "他推开门，屋里没有人。\n桌上放着一只旧杯子。"

    // ── R1：清单齐且每项有出处 ─────────────────────────────────────────────

    @Test
    fun `清单齐_六项必覆盖_每项有条款号与可核来源`() {
        val specs = NovelPostWriteCheck.SPECS
        val ids = specs.map { it.id }.toSet()
        val required = setOf("PERSON", "PREV", "OUTLINE_STRUCT", "WORDCOUNT", "BANNED", "PUNCT")
        assertEquals("六项必须都在清单里：缺 ${required - ids}", emptySet<String>(), required - ids)
        assertTrue("清单至少 14 行（8 项真跑＋6 项 ABSENT）：${specs.size}", specs.size >= 14)
        for (spec in specs) {
            assertTrue("${spec.id} 条款号必须点 579：${spec.clause}", spec.clause.contains("579"))
            assertTrue(
                "${spec.id} 来源必须带行号（file:line 或 579:line）：${spec.source}",
                Regex("^.+:\\d+$").matches(spec.source),
            )
            val line = sourceLine(spec.source)
            assertTrue("${spec.id} 的出处行不能是空的：${spec.source}", line.isNotBlank())
        }
    }

    /** 把 `path:line` 解析成那一行原文（`579:` 是私有派工单，只核行号可解析）。 */
    private fun sourceLine(source: String): String {
        val path = source.substringBeforeLast(':')
        val no = source.substringAfterLast(':').toInt()
        assertTrue("行号必须 > 0：$source", no > 0)
        if (path == "579") return "579 派工单第 $no 行"
        val file = listOf(File(path), File("../$path")).firstOrNull { it.isFile }
            ?: error("出处文件找不到：$path（cwd=${File(".").absolutePath}）")
        val lines = file.readLines()
        assertTrue("出处行号越界：$source（文件只有 ${lines.size} 行）", no <= lines.size)
        return lines[no - 1]
    }

    // ── R3：查不了不许当通过 ──────────────────────────────────────────────

    @Test
    fun `缺真源_不许当通过`() {
        val root = tmp()
        project(root) // 不写 chapterTargetWords
        val report = NovelPostWriteCheck.run(root, "测试书", 1, clean)
        val words = report.row("WORDCOUNT")
        assertTrue("书未声明字数 ⇒ 必须是 no-truth-source：$words", words != null)
        assertEquals(PostWriteState.NO_TRUTH_SOURCE, words!!.state)
        assertEquals("第一章没有上一章 ⇒ no-truth-source", PostWriteState.NO_TRUTH_SOURCE, report.row("PREV")!!.state)
        assertEquals("有未核项时结论不许是 PASS", NovelPostWriteCheck.VERDICT_INCOMPLETE, report.verdict)
        assertNotEquals(NovelPostWriteCheck.VERDICT_PASS, report.verdict)
        // 未核项必须被列出来（不许悄悄吞掉）
        assertTrue("回执要列出未核项：\n${NovelPostWriteCheck.render(report)}",
            NovelPostWriteCheck.render(report).contains("未核"))
    }

    @Test
    fun `六项缺台账的_固定ABSENT_且出现在报告里`() {
        val root = tmp()
        project(root)
        val report = NovelPostWriteCheck.run(root, "测试书", 1, clean)
        for (id in listOf("FORESHADOW", "ISOLATION", "SPACE", "SCALE", "VOICE", "AI_TONE", "OUTLINE_CONTENT", "PREV_SEMANTIC")) {
            val row = report.row(id)
            assertTrue("$id 必须在报告里（不许省略）", row != null)
            assertEquals("$id 必须 ABSENT：$row", PostWriteState.ABSENT, row!!.state)
        }
        val text = NovelPostWriteCheck.render(report)
        for (name in listOf("伏笔超期", "信息隔离", "空间查", "比例查", "声线查", "AI 味")) {
            assertTrue("回执要写出「$name」未核：$text", text.contains(name))
        }
    }

    // ── R2：只报不改 ─────────────────────────────────────────────────────

    @Test
    fun `只报不改_有HIT时正文逐字节不变`() {
        val root = tmp()
        project(root)
        outline(root)
        val dirty = "他说自己有炎症。。"
        val r = write(root, 1, dirty)
        assertTrue("默认调用应写成（写后段只报不改）：$r", r is ToolOutcome.Ok)
        val text = (r as ToolOutcome.Ok).text
        assertTrue("报告里要有 HIT：$text", text.contains("结论 RED"))
        assertEquals("正文必须逐字节等于写入的 body", dirty, bodyFile(root).readText())
        // 不许留下任何临时/改写文件
        val leftovers = root.walkTopDown().filter { it.name.endsWith(".novel-tmp") }.toList()
        assertTrue("写后段不许产生临时文件：$leftovers", leftovers.isEmpty())
    }

    @Test
    fun `只报不改_源码里没有写盘调用`() {
        val src = File("src/main/java/com/example/zhengdao/baopu/agent/tools/NovelPostWriteCheck.kt")
        assertTrue("找不到写后段源文件：${src.absolutePath}", src.exists())
        val hits = writeApiHits(src.readText())
        assertEquals("写后段只许读：出现写盘调用 $hits", emptyList<String>(), hits)
        // 负例自检：判定函数必须真的能抓到写盘调用（否则上面那条恒真）
        assertEquals(
            "判定函数抓不到写盘调用 ⇒ 判据是空的",
            listOf("writeText("),
            writeApiHits("fun x() { f.writeText(\"x\") }"),
        )
    }

    private val WRITE_APIS = listOf(
        "writeText(", "writeBytes(", "appendText(", "mkdirs(", ".delete()", "copyTo(", "renameTo(", "FileOutputStream(",
    )

    private fun writeApiHits(source: String): List<String> {
        val code = source.replace(Regex("(?s)/\\*.*?\\*/"), "").replace(Regex("(?m)//.*$"), "")
        return WRITE_APIS.filter { code.contains(it) }
    }

    // ── R4：默认不阻塞 ───────────────────────────────────────────────────

    @Test
    fun `默认不阻塞_有HIT也返回Ok`() {
        val root = tmp()
        project(root)
        outline(root)
        val r = write(root, 1, "他说自己有炎症。。")
        assertTrue("默认（gateMode 缺省）不许阻塞：$r", r is ToolOutcome.Ok)
        assertTrue("正文照样落盘", bodyFile(root).isFile)
    }

    // ── R5：gateMode=on 才拦 ─────────────────────────────────────────────

    @Test
    fun `gateMode_on_有HIT判失败_文件不回滚`() {
        val root = tmp()
        project(root)
        outline(root)
        val dirty = "他说自己有炎症。。"
        val r = write(root, 1, dirty, gateMode = true)
        assertTrue("gateMode=on + HIT 必须判失败：$r", r is ToolOutcome.Failed)
        val reason = (r as ToolOutcome.Failed).error
        assertTrue("话术要点明 gateMode：$reason", reason.contains("gateMode=on"))
        assertTrue("话术要说明未回滚：$reason", reason.contains("未回滚"))
        assertEquals("写后段只报不改 ⇒ 文件不许被删/改", dirty, bodyFile(root).readText())
    }

    @Test
    fun `gateMode_on_只有ABSENT时不拦`() {
        val root = tmp()
        project(root)
        outline(root)
        // clean 没有 HIT（只有 ABSENT/no-truth-source）⇒ gateMode 也不该拦
        val r = write(root, 1, clean, gateMode = true)
        assertTrue("缺真源不是作者的错，gateMode 只拦 HIT：$r", r is ToolOutcome.Ok)
    }

    // ── 各查的行为（正例＋负例） ─────────────────────────────────────────

    @Test
    fun `章内人称混用判HIT_第三人称统一判PASS`() {
        val mixed = "我推开门。\n我看向桌子。\n我说了一句。\n他站在门口。\n他抬起了手。\n他笑了一下。"
        val hit = NovelPostWriteCheck.run(tmp(), "测试书", 1, mixed)
        assertEquals("第一/第三人称各 3 处 ⇒ 混用", PostWriteState.HIT, hit.row("PERSON")!!.state)
        assertEquals("STYLE-PERSON", hit.row("PERSON")!!.type)

        val thirdOnly = "他推开门。\n他看向桌子。\n他说了一句。\n他站在门口。"
        val pass = NovelPostWriteCheck.run(tmp(), "测试书", 1, thirdOnly)
        assertEquals("只第三人称 ⇒ PASS", PostWriteState.PASS, pass.row("PERSON")!!.state)
    }

    @Test
    fun `禁词只三类_医学词判HIT_内容偏好词不禁`() {
        val med = NovelPostWriteCheck.run(tmp(), "测试书", 1, "他说自己有炎症。")
        assertEquals("医学/诊断词 ⇒ HIT", PostWriteState.HIT, med.row("BANNED_MED")!!.state)

        // 负例：露骨/负面 不是禁词（1057 只三类质量词；不许扩成内容审查）
        val content = NovelPostWriteCheck.run(tmp(), "测试书", 1, "这一段写得很露骨，情绪也很负面。")
        for (id in listOf("BANNED_MED", "BANNED_STEREOTYPE", "BANNED_PSEUDO_PRECISION")) {
            assertEquals("$id 不许因内容偏好命中", PostWriteState.PASS, content.row(id)!!.state)
        }
    }

    @Test
    fun `字数区间_按book声明核`() {
        val root = tmp()
        project(root, targetWords = 100)
        val short = NovelPostWriteCheck.run(root, "测试书", 1, "字".repeat(50))
        assertEquals("50 字 < 60 下限 ⇒ HIT", PostWriteState.HIT, short.row("WORDCOUNT")!!.state)
        val ok = NovelPostWriteCheck.run(root, "测试书", 1, "字".repeat(100))
        assertEquals("100 字在区间内 ⇒ PASS", PostWriteState.PASS, ok.row("WORDCOUNT")!!.state)
    }

    @Test
    fun `衔接_复制粘贴判HIT`() {
        val root = tmp()
        project(root)
        outline(root, chapterNo = 1)
        outline(root, chapterNo = 2)
        val first = "他推开门，屋里没有人。"
        val f1 = bodyFile(root, 1)
        f1.parentFile?.mkdirs()
        f1.writeText("$first\n上一章中间。\n$first")
        val report = NovelPostWriteCheck.run(root, "测试书", 2, "$first\n下一段新的。")
        assertEquals("首段抄上一章末段 ⇒ HIT", PostWriteState.HIT, report.row("PREV")!!.state)
        assertEquals("段号要指到本章第 1 段", 1, report.row("PREV")!!.paragraph)
    }

    @Test
    fun `标点_重复标点判HIT`() {
        val hit = NovelPostWriteCheck.run(tmp(), "测试书", 1, "他愣了一下。。然后走了。")
        assertEquals(PostWriteState.HIT, hit.row("PUNCT")!!.state)
        assertEquals("PUNCT", hit.row("PUNCT")!!.type)
        val pass = NovelPostWriteCheck.run(tmp(), "测试书", 1, "他愣了一下……然后走了。")
        assertEquals("省略号不是重复标点", PostWriteState.PASS, pass.row("PUNCT")!!.state)
    }

    // ── 时机与结构 ───────────────────────────────────────────────────────

    @Test
    fun `镜像未投影_写后段不跑`() {
        val report = NovelPostWriteCheck.run(tmp(), "测试书", 1, clean, mirrorProjected = false)
        assertEquals("只许一行：写后段整体", 1, report.rows.size)
        assertEquals(PostWriteState.ABSENT, report.rows.single().state)
        assertEquals(NovelPostWriteCheck.VERDICT_INCOMPLETE, report.verdict)
    }

    @Test
    fun `七列同构_类型在闭集内`() {
        val root = tmp()
        project(root)
        val report = NovelPostWriteCheck.run(root, "测试书", 1, "他说自己有炎症。。")
        val text = NovelPostWriteCheck.render(report)
        assertTrue("七列表头：$text", text.contains("| 章节 | 段号 | 层 | 类型 | 证据 | 建议 | 置信度 |"))
        assertTrue("HIT 至少两行（禁词＋标点）", report.hits.size >= 2)
        for (row in report.rows) {
            if (row.type == "-") continue
            assertTrue("类型必须来自闭集：${row.type}", row.type in NovelPostWriteCheck.TYPE_SET)
        }
        // ABSENT 行不许混进 HIT 表（不许拿未核冒充发现）
        assertFalse("ABSENT 出现在 HIT 里：${report.hits.map { it.id }}",
            report.hits.any { it.state != PostWriteState.HIT })
    }
}
