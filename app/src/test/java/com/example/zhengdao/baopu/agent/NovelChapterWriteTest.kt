// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千零七十六批判据测试（派工单 §三 判据 R1–R5 ＋ 夹具 F1–F4 ＋ 变异 V1–V3）：
//   R1 写前调 579 门禁（**顺序**：门禁拒 ⇒ 一个字节都不写；源码门禁核调用点在落盘之前）
//   R2 write_file 写 小说/*/正文/** ⇒ 拒写＋记一笔（真跑管线，账行可查）
//   R3 写镜像 ⇒ 拒（小说/<书名>/章纲、大纲）；写真源章纲 ⇒ 放行（负例，证明不是一刀切）
//   R4 映射只有一处（剥注释后 `"作品"` 只出现在 NovelPaths.kt；带负例自检）
//   R5 不改 579／1063 判据（本文件只跑行为，不改别人代码）
// 判据一律「跑出来的结果」，不看「代码长得像」。
package com.example.zhengdao.baopu.agent

import com.example.zhengdao.baopu.DecisionLedger
import com.example.zhengdao.testkit.TempSandboxPool
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.Executors

class NovelChapterWriteTest {

    @After
    fun zdCleanSandboxes() = TempSandboxPool.clean()

    private fun tmp(): File = TempSandboxPool.create("novel-1076")

    /** 建一个小说项目骨架（book.json ＋ 正文/），返回项目目录。 */
    private fun project(root: File, title: String = "测试书"): File {
        val dir = File(File(root, NOVEL_ROOT_DIR), title)
        File(dir, NOVEL_BODY_DIR).mkdirs()
        File(dir, NOVEL_META_FILE).writeText("""{"format":"zhengdao-novel/1","title":"$title"}""")
        return dir
    }

    /** 七字段章纲（`drop` 整块删掉；`blank` 留块头但块体为空）。 */
    private fun outline(
        root: File,
        title: String = "测试书",
        chapterNo: Int = 1,
        drop: String? = null,
        blank: String? = null,
    ): File {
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
                append("## ").append(k).append('\n')
                if (k != blank) append(v)
                append('\n')
            }
        }
        val f = NovelPaths.sourceFile(root, title, NovelPaths.Asset.CHAPTER_OUTLINE, chapterNo)
        f.parentFile?.mkdirs()
        f.writeText(text)
        return f
    }

    private fun write(root: File, no: Int, body: String, book: String = ""): ToolOutcome =
        NovelChapterWriteTool.write(root, JSONObject().put("no", no).put("body", body).put("book", book))

    private fun bodyFile(root: File, chapterNo: Int = 1, mirror: Boolean = false): File =
        NovelPaths.sourceFile(root, "测试书", NovelPaths.Asset.BODY, chapterNo).let {
            if (mirror) NovelPaths.mirrorFile(root, "测试书", NovelPaths.Asset.BODY, chapterNo) else it
        }

    // ── R1：门禁在前（F2／V1 的主判据） ────────────────────────────────────

    @Test
    fun `无章纲_拒写_真源与镜像一个字节都没有`() {
        val root = tmp()
        project(root)
        val r = write(root, 1, "第一行\n第二行")
        assertTrue("无章纲必须拒（Rejected）：$r", r is ToolOutcome.Rejected)
        assertTrue(
            "拒的话术里要有 579 的原句：${(r as ToolOutcome.Rejected).reason}",
            r.reason.startsWith("无章纲不动笔："),
        )
        // 顺序判据：门禁在最前面 ⇒ 连目录都不该建（V1 把门禁挪到写完之后，这两条会红）
        assertFalse("真源正文不许存在（门禁拒了）", bodyFile(root).exists())
        assertFalse("镜像正文不许存在（门禁拒了）", bodyFile(root, mirror = true).exists())
        assertFalse(
            "连真源目录都不该建：${NovelPaths.sourceDir(root, "测试书")}",
            NovelPaths.sourceDir(root, "测试书").exists(),
        )
    }

    @Test
    fun `章纲字段缺_拒写并点名缺哪块`() {
        val root = tmp()
        project(root)
        outline(root, drop = "结果")
        val r = write(root, 1, "正文")
        assertTrue("字段缺必须拒：$r", r is ToolOutcome.Rejected)
        val reason = (r as ToolOutcome.Rejected).reason
        assertTrue("话术要点名缺 结果：$reason", reason.contains("章纲字段缺：结果"))
        assertFalse("拒了就不许写", bodyFile(root).exists())
    }

    @Test
    fun `章纲空块也当缺_拒写`() {
        val root = tmp()
        project(root)
        outline(root, blank = "冲突")
        val r = write(root, 1, "正文")
        assertTrue("空块等于没写，必须拒：$r", r is ToolOutcome.Rejected)
        assertTrue(
            "缺的正是空块那一块：${(r as ToolOutcome.Rejected).reason}",
            (r as ToolOutcome.Rejected).reason.contains("冲突"),
        )
    }

    @Test
    fun `镜像有章纲_真源没有_拒写且指出镜像是投影`() {
        val root = tmp()
        project(root)
        // 有人按 1064 的旧接口把章纲写进了镜像那一侧
        val mirror = NovelPaths.mirrorFile(root, "测试书", NovelPaths.Asset.CHAPTER_OUTLINE, 1)
        mirror.parentFile?.mkdirs()
        mirror.writeText("## 地点\nroomId: r1\n")
        val r = write(root, 1, "正文")
        assertTrue("镜像不算章纲，必须拒：$r", r is ToolOutcome.Rejected)
        val reason = (r as ToolOutcome.Rejected).reason
        assertTrue("要指出镜像不是真源：$reason", reason.contains("镜像") && reason.contains("真源"))
        assertFalse("拒了就不许写", bodyFile(root).exists())
    }

    @Test
    fun `门禁调用点必须在落盘之前_源码序`() {
        val src = File("src/main/java/com/example/zhengdao/baopu/agent/tools/NovelChapterWriteTool.kt")
        assertTrue("找不到工具源文件：${src.absolutePath}", src.exists())
        val code = stripComments(src.readText())
        val gate = code.indexOf("NovelChapterGate.canWrite")
        val body = code.indexOf("args.optString(ARG_BODY)")
        val write = code.indexOf("atomicWrite(source")
        assertTrue("工具里必须调门禁", gate >= 0)
        assertTrue("门禁必须在读 body 之前（$gate / $body）", gate in 0 until body)
        assertTrue("门禁必须在落盘之前（$gate / $write）", gate in 0 until write)
    }

    // ── R1 正路：门禁过 ⇒ 真源落盘 ＋ 镜像投影 ─────────────────────────────

    @Test
    fun `章纲齐_写进真源并投影镜像`() {
        val root = tmp()
        project(root)
        outline(root, chapterNo = 1)
        val r = write(root, 1, "第一行\n第二行")
        assertTrue("门禁过就该写成：$r", r is ToolOutcome.Ok)
        val text = (r as ToolOutcome.Ok).text
        assertTrue("回执要给字数（非空白字符 6）：$text", text.contains("字数：6"))
        assertTrue("回执要报门禁结论：$text", text.contains("canWrite=PASS"))
        assertTrue("没跑的查要如实说 ABSENT：$text", text.contains("ABSENT"))
        assertEquals("真源内容", "第一行\n第二行", bodyFile(root).readText())
        assertTrue("镜像必须投影出来（既有 novel_project 读这里）", bodyFile(root, mirror = true).isFile)
        assertEquals("镜像与真源同字节", bodyFile(root).readText(), bodyFile(root, mirror = true).readText())
        assertTrue(
            "这一章的章纲也要镜像一次",
            NovelPaths.mirrorFile(root, "测试书", NovelPaths.Asset.CHAPTER_OUTLINE, 1).isFile,
        )
    }

    @Test
    fun `目标章已存在_拒且不覆盖`() {
        val root = tmp()
        project(root)
        outline(root, chapterNo = 1)
        assertTrue(write(root, 1, "第一版") is ToolOutcome.Ok)
        val r = write(root, 1, "第二版")
        assertTrue("已有正文必须拒（exists）：$r", r is ToolOutcome.Rejected)
        assertTrue((r as ToolOutcome.Rejected).reason.startsWith("exists:"))
        assertEquals("旧章一个字不动", "第一版", bodyFile(root).readText())
    }

    @Test
    fun `章号越界_拒`() {
        val root = tmp()
        project(root)
        val r = write(root, 0, "正文")
        assertTrue("三位章号才成立：$r", r is ToolOutcome.Rejected)
    }

    // ── R2 / R3：通用写工具收口 ───────────────────────────────────────────

    @Test
    fun `write_file_写小说正文_拒`() {
        val root = tmp()
        project(root)
        val r = WriteFileTool.write(root, "小说/测试书/正文/001.md", "偷偷写", overwrite = false)
        assertTrue("正文只许专用入口：$r", r is ToolOutcome.Rejected)
        assertTrue(
            "话术前缀一字不差：${(r as ToolOutcome.Rejected).reason}",
            r.reason.startsWith(NovelPaths.BODY_REJECT_PREFIX),
        )
        assertFalse("拒了就不许落盘", File(root, "小说/测试书/正文/001.md").exists())
    }

    @Test
    fun `write_file_写真源正文也拒_绕不过门禁`() {
        val root = tmp()
        project(root)
        val rel = "作品/测试书/正文/001.md"
        val r = WriteFileTool.write(root, rel, "偷偷写", overwrite = false)
        assertTrue("真源那一侧同样拒（否则是更近的后门）：$r", r is ToolOutcome.Rejected)
        assertTrue((r as ToolOutcome.Rejected).reason.startsWith(NovelPaths.BODY_REJECT_PREFIX))
        assertFalse(File(root, rel).exists())
    }

    @Test
    fun `edit_file_写小说正文_拒`() {
        val root = tmp()
        project(root)
        val f = File(root, "小说/测试书/正文/001.md")
        f.parentFile?.mkdirs()
        f.writeText("旧章\n")
        val r = EditFileTool.edit(root, "小说/测试书/正文/001.md", EditFileTool.OP_APPEND, null, null, "续写")
        assertTrue("正文连 append 都不许走通用入口：$r", r is ToolOutcome.Rejected)
        assertTrue((r as ToolOutcome.Rejected).reason.startsWith(NovelPaths.BODY_REJECT_PREFIX))
        assertEquals("旧章一个字不动", "旧章\n", f.readText())
    }

    @Test
    fun `镜像只读_写小说章纲拒_写真源章纲放行`() {
        val root = tmp()
        project(root)
        val mirror = WriteFileTool.write(root, "小说/测试书/章纲/001.md", "# 章纲", overwrite = false)
        assertTrue("镜像只读：$mirror", mirror is ToolOutcome.Rejected)
        assertTrue((mirror as ToolOutcome.Rejected).reason.startsWith(NovelPaths.MIRROR_REJECT_PREFIX))
        // 负例：真源那一侧必须放行（不然「章纲只能由人写/以后由 outline_patch 写」就成了死路）
        val source = WriteFileTool.write(root, "作品/测试书/章纲/001.md", "# 章纲 001", overwrite = false)
        assertTrue("真源章纲要能写：$source", source is ToolOutcome.Ok)
    }

    @Test
    fun `小说其余子目录不受影响_角色文件照写`() {
        val root = tmp()
        project(root)
        val r = WriteFileTool.write(root, "小说/测试书/角色/林某.md", "# 林某", overwrite = false)
        assertTrue("角色/ 不在映射表里，不该被误伤：$r", r is ToolOutcome.Ok)
        assertTrue(File(root, "小说/测试书/角色/林某.md").isFile)
    }

    @Test
    fun `路径变体一个都绕不过去`() {
        val root = tmp()
        project(root)
        val variants = listOf(
            "./小说/测试书/正文/001.md",
            "小说//测试书//正文/001.md",
            "小说\\测试书\\正文\\001.md",
            "产物/../小说/测试书/正文/001.md",
            File(root, "小说/测试书/正文/001.md").absolutePath,
        )
        for (v in variants) {
            val r = WriteFileTool.write(root, v, "x", overwrite = false)
            assertTrue("变体必须一样拒：$v ⇒ $r", r is ToolOutcome.Rejected)
        }
        // 负例：越出根被 PersonaGuard.normalize 拦下的那种，不归本闸管（交既有越界判据）
        assertTrue(NovelPaths.writeBlocked(root, "../小说/测试书/正文/001.md") == null)
    }

    // ── R2：拒并记账（真跑管线，账行可查） ───────────────────────────────

    @Test
    fun `拒写_记进工具失败审计`() {
        val root = tmp()
        project(root)
        DecisionLedger.install(root)
        try {
            val reg = ToolRegistry(InMemoryToolPrefs()).apply { BaopuToolCatalog.loadInto(this) { root } }
            val pipeline = GuardPipeline(reg, { root }, { null }, ToolRunner(Executors.newSingleThreadExecutor()), {})
            val result = pipeline.execute(
                ToolCall("c1076", "write_file", JSONObject().put("path", "小说/测试书/正文/001.md").put("content", "x")),
                { _, _ -> null },
            )
            assertTrue("管线必须把它判成拒：$result", result is GuardPipeline.Result.Rejected)
            val rows = FailureAuditLog.readAll().filter { it.tool == "write_file" }
            assertTrue("拒并记账：工具失败审计里要有 write_file 这一行", rows.isNotEmpty())
            assertTrue(
                "账行要能查到路径（哪个工具、哪个路径、何时）：${rows.map { it.evidence }}",
                // 管线会把 path 解析成绝对路径，Windows 下是反斜杠 ⇒ 归一后再比
                rows.any { it.evidence.replace('\\', '/').contains("小说/测试书/正文/001.md") },
            )
            assertTrue("账行要有时刻：${rows.map { it.atMs }}", rows.all { it.atMs > 0L })
        } finally {
            DecisionLedger.resetForTest()
        }
    }

    // ── R4：映射只有一处 ─────────────────────────────────────────────────

    @Test
    fun `映射表只有一处`() {
        val files = File("src/main/java").walkTopDown()
            .filter { it.isFile && it.name.endsWith(".kt") }
            .associate { it.name to it.readText() }
        val hits = mentionsSourceRoot(files)
        assertEquals("真源根的字面量只许出现在 NovelPaths.kt（出现第二个就是两套映射）：$hits", listOf("NovelPaths.kt"), hits)
        assertEquals("本仓必须有这张表", 1, hits.size)
        // 负例自检：判定函数必须真的能抓到「第二个根」（否则上面那条恒真）
        assertEquals(
            "判定函数抓不到第二处 ⇒ 判据是空的",
            listOf("X.kt"),
            mentionsSourceRoot(mapOf("X.kt" to "internal val p = \"作品\"")),
        )
        assertEquals(
            "注释里提到不算（剥注释后不该命中）",
            emptyList<String>(),
            mentionsSourceRoot(mapOf("Y.kt" to "// 这里说的是 作品/ 目录，不是路径规则\nval a = 1")),
        )
    }

    /** 剥注释后仍含 `"作品"` 字面量的文件（映射表唯一性的判定函数；纯函数，可喂假数据自检）。 */
    private fun mentionsSourceRoot(files: Map<String, String>): List<String> =
        files.filterValues { stripComments(it).contains("\"作品\"") }.keys.sorted()

    /** 去块注释与行注释（够用即止：本判据只看「有没有第二个路径字面量」）。 */
    private fun stripComments(text: String): String =
        text.replace(Regex("(?s)/\\*.*?\\*/"), "").replace(Regex("(?m)//.*$"), "")
}
