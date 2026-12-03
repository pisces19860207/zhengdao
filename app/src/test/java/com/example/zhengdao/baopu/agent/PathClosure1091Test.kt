// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千零九十一批判据测试（三件 ①②③ ＋ 变异 V1–V3）：
//   R1 delete_path 删 小说|作品/<书名>/正文/** ⇒ 拒（话术指「设置页/显式确认」）
//   R2 move_path 搬正文——源或目标任一命中 ⇒ 拒（搬走毁章节序，搬进＝绕门禁写）
//   R3 copy_path **只拦复制进正文**；复制出正文（导出备份）放行（V2 专抓）
//   记账：真跑管线，工具自己的拒 ⇒ 工具失败审计（判据用 copy_path——删/搬碰已有文件
//         会在管线出卡那格就被停（NeedsConfirm），到不了工具，那一层闸不归本批管）
//   R4 老文件名 第001章-*.md：读侧只读兼容照收；写只用新名 NNN.md；不自动迁移（V3 专抓）
//   R5 迁移清单只列出、不执行（novel_project 总览可见，跑完旧文件原名原字节还在）
// 判据一律「跑出来的结果」；拒 ⇒ ToolOutcome.Rejected ⇒ 工具失败审计（与 1076 同通道）。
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

class PathClosure1091Test {

    @After
    fun zdCleanSandboxes() = TempSandboxPool.clean()

    private fun tmp(): File = TempSandboxPool.create("novel-1091")

    /** 建一个小说项目骨架（book.json ＋ 正文/），返回项目目录。 */
    private fun project(root: File, title: String = "测试书"): File {
        val dir = File(File(root, NOVEL_ROOT_DIR), title)
        File(dir, NOVEL_BODY_DIR).mkdirs()
        File(dir, NOVEL_META_FILE).writeText("""{"format":"zhengdao-novel/1","title":"$title"}""")
        return dir
    }

    /** 落一个文件（含父目录），返回它。 */
    private fun mk(root: File, rel: String, content: String): File {
        val f = File(root, rel)
        f.parentFile?.mkdirs()
        f.writeText(content)
        return f
    }

    /** 七字段章纲（判据口径与 1076 相同：缺任一块 ⇒ novel_chapter_write 拒）。 */
    private fun outline(root: File, title: String = "测试书", chapterNo: Int = 1): File {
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
                append("## ").append(k).append('\n').append(v).append('\n')
            }
        }
        val f = NovelPaths.sourceFile(root, title, NovelPaths.Asset.CHAPTER_OUTLINE, chapterNo)
        f.parentFile?.mkdirs()
        f.writeText(text)
        return f
    }

    // ── R1：delete_path 封口（V1 专抓：只拦 move 不拦 delete ⇒ 本段红） ────────

    @Test
    fun `delete_path_删镜像正文_拒_话术指设置页`() {
        val root = tmp()
        project(root)
        val f = mk(root, "小说/测试书/正文/001.md", "第一章")
        val r = DeletePathTool.run("小说/测试书/正文/001.md", root = root)
        assertTrue("正文删除必须拒（Rejected）：$r", r is ToolOutcome.Rejected)
        val reason = (r as ToolOutcome.Rejected).reason
        assertTrue("话术前缀一字不差：$reason", reason.startsWith(NovelPaths.BODY_DELETE_PREFIX))
        assertTrue(
            "派工单口径：拒时要提示走设置页/显式确认：$reason",
            reason.contains("设置页"),
        )
        assertEquals("拒了就不许动文件", "第一章", f.readText())
    }

    @Test
    fun `delete_path_删真源正文_拒`() {
        val root = tmp()
        project(root)
        val rel = "作品/测试书/正文/001.md"
        val f = mk(root, rel, "真源第一章")
        val r = DeletePathTool.run(rel, root = root)
        assertTrue("真源那一侧同样拒（否则是更近的后门）：$r", r is ToolOutcome.Rejected)
        assertTrue((r as ToolOutcome.Rejected).reason.startsWith(NovelPaths.BODY_DELETE_PREFIX))
        assertTrue("文件原样还在", f.isFile)
    }

    @Test
    fun `delete_path_删一批_正文项被拒_其余照做`() {
        val root = tmp()
        project(root)
        mk(root, "小说/测试书/正文/001.md", "第一章")
        mk(root, "产物/废稿.txt", "废稿")
        val out = DeletePathTool.runBatch(
            listOf("小说/测试书/正文/001.md", "产物/废稿.txt"),
            root = root,
            stamp = "S",
        )
        // 批量口径（466）：拒绝批准 ⇒ 一个都不动；批准 ⇒ 逐项做、失败不中断——
        // 正文项被拒（✘），其余照做（✔），整批回 Ok 但要写明「1 个没成」。
        assertTrue("批量回执：$out", out is ToolOutcome.Ok)
        val msg = (out as ToolOutcome.Ok).text
        assertTrue("要写明 1 个没成：$msg", msg.contains("1 个没成"))
        assertTrue("正文项的拒话术要在回执里：$msg", msg.contains("正文删除请走设置页"))
        assertTrue("正文项原样还在", File(root, "小说/测试书/正文/001.md").isFile)
        assertFalse("其余项照做（废稿该进回收站了）", File(root, "产物/废稿.txt").isFile)
    }

    // ── R2：move_path 封口（双向都拒） ─────────────────────────────────────

    @Test
    fun `move_path_搬正文_双向都拒`() {
        val root = tmp()
        project(root)
        val body = mk(root, "小说/测试书/正文/001.md", "第一章")
        val note = mk(root, "产物/笔记.md", "笔记")
        // 搬走：拒
        var r = MovePathTool.move(root, "小说/测试书/正文/001.md", "产物/挪走的.md")
        assertTrue("搬走正文必须拒：$r", r is ToolOutcome.Rejected)
        assertTrue((r as ToolOutcome.Rejected).reason.startsWith(NovelPaths.BODY_MOVE_PREFIX))
        assertEquals("正文一个字节不动", "第一章", body.readText())
        assertFalse("目标不许出现", File(root, "产物/挪走的.md").exists())
        // 搬进：拒（＝绕过 novel_chapter_write 门禁的写入）
        r = MovePathTool.move(root, "产物/笔记.md", "小说/测试书/正文/002.md")
        assertTrue("搬进正文也必须拒：$r", r is ToolOutcome.Rejected)
        assertTrue((r as ToolOutcome.Rejected).reason.startsWith(NovelPaths.BODY_MOVE_PREFIX))
        assertEquals("源文件原样未动", "笔记", note.readText())
        assertFalse("正文目录不许多出 002", File(root, "小说/测试书/正文/002.md").exists())
        // 真源侧搬走：拒
        mk(root, "作品/测试书/正文/001.md", "真源第一章")
        r = MovePathTool.move(root, "作品/测试书/正文/001.md", "产物/x.md")
        assertTrue("真源正文同样不许搬：$r", r is ToolOutcome.Rejected)
        assertTrue((r as ToolOutcome.Rejected).reason.startsWith(NovelPaths.BODY_MOVE_PREFIX))
        assertTrue(File(root, "作品/测试书/正文/001.md").isFile)
    }

    // ── R3：copy_path 只拦「进」，不拦「出」（V2 专抓：复制一律拦 ⇒ 本测红） ──

    @Test
    fun `copy_path_复制进正文_拒`() {
        val root = tmp()
        project(root)
        mk(root, "产物/新章.md", "偷渡")
        // 目标是正文里的具体文件：拒
        var r = CopyPathTool.run(root, "产物/新章.md", "小说/测试书/正文/009.md")
        assertTrue("复制进正文必须拒：$r", r is ToolOutcome.Rejected)
        assertTrue((r as ToolOutcome.Rejected).reason.startsWith(NovelPaths.BODY_COPY_IN_PREFIX))
        assertFalse("正文目录不许多出 009", File(root, "小说/测试书/正文/009.md").exists())
        // 目标是正文目录本身（批量落点形态）：拒
        r = CopyPathTool.run(root, "产物/新章.md", "小说/测试书/正文")
        assertTrue("目标是正文目录也要拒：$r", r is ToolOutcome.Rejected)
        // 真源侧：拒
        r = CopyPathTool.run(root, "产物/新章.md", "作品/测试书/正文/009.md")
        assertTrue("复制进真源正文同样拒：$r", r is ToolOutcome.Rejected)
        assertEquals("源文件原样未动", "偷渡", File(root, "产物/新章.md").readText())
    }

    @Test
    fun `copy_path_复制出正文_导出备份_放行`() {
        val root = tmp()
        project(root)
        val body = mk(root, "小说/测试书/正文/001.md", "第一章")
        // 单文件导出：放行
        var r = CopyPathTool.run(root, "小说/测试书/正文/001.md", "产物/导出备份/001.md")
        assertTrue("复制出正文＝导出备份，不许拦（V2 把这里拦了就红）：$r", r is ToolOutcome.Ok)
        assertEquals("导出件与正文同字节", "第一章", File(root, "产物/导出备份/001.md").readText())
        assertEquals("源一个字节不动", "第一章", body.readText())
        // 整个正文目录导出：放行
        r = CopyPathTool.run(root, "小说/测试书/正文", "产物/正文备份")
        assertTrue("整目录导出也放行：$r", r is ToolOutcome.Ok)
        assertEquals("备份目录里正文同字节", "第一章", File(root, "产物/正文备份/001.md").readText())
        assertTrue("正文目录还在原地", body.isFile)
    }

    // ── 路径变体：一个都绕不过 ─────────────────────────────────────────────

    @Test
    fun `路径变体一个都绕不过去`() {
        val root = tmp()
        project(root)
        mk(root, "小说/测试书/正文/001.md", "第一章")
        mk(root, "作品/测试书/正文/001.md", "真源第一章")
        val variants = listOf(
            "./小说/测试书/正文/001.md",
            "小说//测试书//正文/001.md",
            "小说\\测试书\\正文\\001.md",
            "产物/../小说/测试书/正文/001.md",
            File(root, "小说/测试书/正文/001.md").absolutePath,
            "./作品/测试书/正文/001.md",
            "作品\\测试书\\正文\\001.md",
            File(root, "作品/测试书/正文/001.md").absolutePath,
        )
        for (v in variants) {
            val d = DeletePathTool.run(v, root = root)
            assertTrue("删除变体必须一样拒：$v ⇒ $d", d is ToolOutcome.Rejected)
            val c = CopyPathTool.run(root, "产物/新章.md", v)
            assertTrue("复制进正文的变体必须一样拒：$v ⇒ $c", c is ToolOutcome.Rejected)
            val m = MovePathTool.move(root, v, "产物/挪走的.md")
            assertTrue("搬走正文的变体必须一样拒：$v ⇒ $m", m is ToolOutcome.Rejected)
        }
        assertTrue(
            "爬出工作区的不归本闸管（交既有越界判据，别一刀切）",
            NovelPaths.deleteBlocked(root, "../小说/测试书/正文/001.md") == null,
        )
    }

    // ── 负例：不是一刀切 ───────────────────────────────────────────────────

    @Test
    fun `非正文照常动手_负例`() {
        val root = tmp()
        project(root)
        mk(root, "小说/测试书/角色/林某.md", "# 林某")
        mk(root, "产物/废稿.txt", "废稿")
        mk(root, "产物/底稿.txt", "底稿")
        val m = MovePathTool.move(root, "小说/测试书/角色/林某.md", "小说/测试书/角色/林二.md")
        assertTrue("角色/ 不在正文封口里，照搬：$m", m is ToolOutcome.Ok)
        val d = DeletePathTool.run("产物/废稿.txt", root = root, stamp = "S")
        assertTrue("普通文件照删（进回收站）：$d", d is ToolOutcome.Ok)
        val c = CopyPathTool.run(root, "产物/底稿.txt", "产物/底稿副本.txt")
        assertTrue("普通文件照复制：$c", c is ToolOutcome.Ok)
    }

    // ── 拒并记账（真跑管线，账行可查） ─────────────────────────────────────

    @Test
    fun `拒复制进正文_记进工具失败审计`() {
        val root = tmp()
        project(root)
        mk(root, "产物/新章.md", "偷渡")
        DecisionLedger.install(root)
        try {
            val reg = ToolRegistry(InMemoryToolPrefs()).apply { BaopuToolCatalog.loadInto(this) { root } }
            // copy_path 属 files 组：会话没解锁时管线在更前面就拒（「工具组未解锁」），
            // 那笔账不是本判据要的——先给本会话解锁，才能真执行到工具自己的拒。
            reg.unlockStore().unlock(reg.currentSessionId, listOf(ToolGroup.FILES))
            val pipeline = GuardPipeline(reg, { root }, { null }, ToolRunner(Executors.newSingleThreadExecutor()), {})
            // 为什么用 copy_path 而不是 delete/move：删/搬碰的是**已有**文件 ⇒ 管线在出卡那格
            // 就停（NeedsConfirm，工具根本不执行——这层闸照旧有效，1088 之前就有）。
            // copy_path 目标是**新**文件 ⇒ 会真执行到工具，工具自己的拒 ⇒ 走记账通道。
            val result = pipeline.execute(
                ToolCall(
                    "c1091",
                    "copy_path",
                    JSONObject().put("from", "产物/新章.md").put("to", "小说/测试书/正文/009.md"),
                ),
                { _, _ -> null },
            )
            assertTrue("管线必须把它判成拒：$result", result is GuardPipeline.Result.Rejected)
            val rows = FailureAuditLog.readAll().filter { it.tool == "copy_path" }
            assertTrue("拒并记账：工具失败审计里要有 copy_path 这一行", rows.isNotEmpty())
            assertTrue(
                "账行要能查到哪条正文路径被拦（evidence＝拒话术，含工作区相对路径）：${rows.map { it.evidence }}",
                rows.any { it.evidence.replace('\\', '/').contains("小说/测试书/正文/009.md") },
            )
            assertTrue("账行要有时刻：${rows.map { it.atMs }}", rows.all { it.atMs > 0L })
            // 正文侧一个字节都没落
            assertFalse(
                "复制进正文被拒 ⇒ 正文目录不该多出 009",
                File(root, "小说/测试书/正文/009.md").exists(),
            )
        } finally {
            DecisionLedger.resetForTest()
        }
    }

    // ── R4：老文件名——只读兼容、写只用新名（V3 专抓：顺手迁移 ⇒ 本段红） ────

    @Test
    fun `老文件名_读侧兼容_写只用新名_不自动迁移`() {
        val root = tmp()
        val dir = project(root)
        val legacy = mk(root, "小说/测试书/正文/第001章-开头.md", "第一章的正文")
        // 读侧兼容：章节表照收（1076 之前的 write_file 时代就是这个形态落盘的）
        val chapters = NovelProjectStore.chapters(dir)
        assertTrue(
            "旧命名章节必须照收：${chapters.map { it.fileName }}",
            chapters.any { it.fileName == "第001章-开头.md" },
        )
        // 写侧：旧文件在场，novel_chapter_write 仍只落新名 002.md
        outline(root, chapterNo = 2)
        val r = NovelChapterWriteTool.write(root, JSONObject().put("no", 2).put("body", "第二章的正文"))
        assertTrue("写侧不该被旧名绊住：$r", r is ToolOutcome.Ok)
        assertTrue(
            "写只用新名：${NovelPaths.sourceFile(root, "测试书", NovelPaths.Asset.BODY, 2)}",
            NovelPaths.sourceFile(root, "测试书", NovelPaths.Asset.BODY, 2).isFile,
        )
        assertEquals("旧章一个字节不动（不自动迁移）", "第一章的正文", legacy.readText())
        assertTrue("旧文件还在原名下", legacy.isFile)
    }

    // ── R5：迁移清单只列出、不执行 ─────────────────────────────────────────

    @Test
    fun `迁移清单_只列出不执行_总览可见`() {
        val root = tmp()
        project(root)
        val legacyMirror = mk(root, "小说/测试书/正文/第001章-开头.md", "第一章的正文")
        val legacySource = mk(root, "作品/测试书/正文/第002章-夜行.md", "第二章的正文")
        val r = NovelProjectTool.overview(root, "小说/测试书")
        assertTrue("总览不该被旧名绊住：$r", r is ToolOutcome.Ok)
        val text = (r as ToolOutcome.Ok).text
        assertTrue("章节表里照收旧名（只读兼容）：$text", text.contains("第001章-开头.md"))
        assertTrue("迁移清单要列出镜像侧旧名：$text", text.contains("小说/测试书/正文/第001章-开头.md"))
        assertTrue("迁移清单要列出真源侧旧名：$text", text.contains("作品/测试书/正文/第002章-夜行.md"))
        assertTrue("清单要说清「只列出、不执行」：$text", text.contains("只列出、不执行"))
        // V3 专抓：总览跑完，旧文件原名原字节还在；规范名一个都没多出来
        assertEquals("第一章的正文", legacyMirror.readText())
        assertEquals("第二章的正文", legacySource.readText())
        assertFalse("不许顺手把镜像旧章改成规范名", File(root, "小说/测试书/正文/001.md").exists())
        assertFalse("不许顺手把真源旧章改成规范名", File(root, "作品/测试书/正文/001.md").exists())
        assertFalse("不许顺手挪出 002", File(root, "小说/测试书/正文/002.md").exists())
        // 纯扫描器口径：真源在前、顺序稳定、隐藏/临时文件不进清单
        mk(root, "小说/测试书/正文/.草稿.tmp", "临时件")
        val list = NovelPaths.legacyBodyList(root, "测试书")
        assertEquals(
            "清单内容（真源在前）：$list",
            listOf("作品/测试书/正文/第002章-夜行.md", "小说/测试书/正文/第001章-开头.md"),
            list,
        )
    }

    @Test
    fun `迁移清单_没有旧名就是空_且不碰规范名`() {
        val root = tmp()
        project(root)
        mk(root, "小说/测试书/正文/001.md", "规范名正文")
        assertTrue(
            "全是规范名 ⇒ 空清单：${NovelPaths.legacyBodyList(root, "测试书")}",
            NovelPaths.legacyBodyList(root, "测试书").isEmpty(),
        )
    }
}
