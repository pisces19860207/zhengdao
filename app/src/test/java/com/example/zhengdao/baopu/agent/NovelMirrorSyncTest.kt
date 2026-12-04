// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千一百零九批判据测试（镜像批量补投影）：
//   R1 audit 只读（不改任何文件）· R2 清单含章号与真源 mtime · R3 sync 幂等
//   R4 只正向（反向 ⇒ 红）· R5 分批（给批大小；一批没做完不碰下一批）
//   V1 audit 顺手修 / V2 sync 反向回写 / V3 一次全载入内存 —— 三条都必须各自红。
// 判据一律「跑出来的结果」；源码门禁带负例自检，杜绝恒真。
//
// 分批怎么量：生产代码的单章 IO 全走一条缝（NovelMirrorTool.Io）。这里注入 TraceIo，
// 真干活照旧委托生产实现，只多记一笔「读了哪章／从哪边投影出去」的事件序。于是：
//   · 一批没做完就碰下一批 ⇒ 事件序的批号不再单调不减（batchRuns）；
//   · 一次全载入再统一写 ⇒ 任一次投影之前「已读未写」的章数被顶上去（maxReadAhead）；
//   · 反向回写 ⇒ 投影事件的源头落在镜像侧（assertForward）。
// 三件都是跑出来的形状，不是读源码猜的；源码门禁另算一层，抓绕开缝的写法。
package com.example.zhengdao.baopu.agent

import com.example.zhengdao.baopu.RiskClass
import com.example.zhengdao.baopu.RiskTable
import com.example.zhengdao.testkit.TempSandboxPool
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NovelMirrorSyncTest {

    @After
    fun zdCleanSandboxes() = TempSandboxPool.clean()

    private fun tmp(): File = TempSandboxPool.create("novel-1109")

    private val book = "测试书"

    // ── 夹具 ───────────────────────────────────────────────────────────────

    /** 建项目（镜像侧 `小说/<书名>/正文/` ＋ book.json），与 1094/1108 夹具同形。 */
    private fun project(root: File, title: String = book): File {
        val dir = File(File(root, NOVEL_ROOT_DIR), title)
        File(dir, NOVEL_BODY_DIR).mkdirs()
        File(dir, NOVEL_META_FILE).writeText("""{"format":"zhengdao-novel/1","title":"$title"}""")
        return dir
    }

    private fun asset(outline: Boolean) =
        if (outline) NovelPaths.Asset.CHAPTER_OUTLINE else NovelPaths.Asset.BODY

    private fun src(root: File, no: Int, outline: Boolean = false): File =
        NovelPaths.sourceFile(root, book, asset(outline), no)

    private fun mir(root: File, no: Int, outline: Boolean = false): File =
        NovelPaths.mirrorFile(root, book, asset(outline), no)

    /** 真源放一章：正文（可定 mtime）＋可选章纲。 */
    private fun source(root: File, no: Int, text: String = "第${no}章正文", outline: String? = null, mtimeMs: Long? = null) {
        src(root, no).apply {
            parentFile?.mkdirs()
            writeText(text)
            if (mtimeMs != null) assertTrue("夹具：mtime 要设得上", setLastModified(mtimeMs))
        }
        if (outline != null) src(root, no, outline = true).apply {
            parentFile?.mkdirs()
            writeText(outline)
        }
    }

    /** 镜像放一件（造缺章／落后／镜像独有）。 */
    private fun mirror(root: File, no: Int, text: String, outline: Boolean = false, mtimeMs: Long? = null) {
        mir(root, no, outline).apply {
            parentFile?.mkdirs()
            writeText(text)
            if (mtimeMs != null) assertTrue("夹具：mtime 要设得上", setLastModified(mtimeMs))
        }
    }

    private fun sourceTree(root: File): File = NovelPaths.sourceDir(root, book)

    private fun audit(root: File, vararg pairs: Pair<String, Any>, io: NovelMirrorTool.Io? = null): ToolOutcome {
        val args = JSONObject()
        pairs.forEach { (k, v) -> args.put(k, v) }
        return NovelMirrorTool.audit(root, args, io ?: NovelMirrorTool.REAL_IO)
    }

    private fun sync(root: File, vararg pairs: Pair<String, Any>, io: NovelMirrorTool.Io? = null): ToolOutcome {
        val args = JSONObject()
        pairs.forEach { (k, v) -> args.put(k, v) }
        return NovelMirrorTool.sync(root, args, io ?: NovelMirrorTool.REAL_IO)
    }

    private fun chapters(vararg nos: Int): JSONArray = JSONArray().also { a -> nos.forEach { a.put(it) } }

    private fun okText(r: ToolOutcome): String {
        assertTrue("必须成功：$r", r is ToolOutcome.Ok)
        return (r as ToolOutcome.Ok).text
    }

    /** 回执里「<标签> N」的那个 N（避免整句 contains 被别的数字顶替）。 */
    private fun num(text: String, label: String): Int =
        Regex(Regex.escape(label) + " (\\d+)").find(text)?.groupValues?.get(1)?.toInt() ?: -1

    private fun tag(no: Int): String = "#" + NovelPaths.chapterName(no).removeSuffix(".md")

    /** 清单里某一章的那一行（按 `#NNN ` 起头找）。 */
    private fun line(text: String, no: Int): String = text.lines().first { it.startsWith(tag(no) + " ") }

    /**
     * 整棵树的快照：每个路径的类型、文件内容、mtime。
     * audit 前后必须逐项相等——**含目录 mtime**：建了又删（比如抢个占位再放掉）会在目录上留痕。
     * sync 那边只比文件：它按章抢占位，真源正文目录的 mtime 必然会动（占位建了又删），这是 1094 的既有口径。
     */
    private data class Snap(val dir: Boolean, val text: String, val mtimeMs: Long)

    private fun snapshot(root: File, dirs: Boolean = true): Map<String, Snap> =
        root.walkTopDown()
            .filter { dirs || it.isFile }
            .associate { f ->
                Snap(f.isDirectory, if (f.isFile) f.readText() else "", f.lastModified()).let { s ->
                    f.relativeTo(root).path.replace(File.separatorChar, '/') to s
                }
            }

    /** 记账 IO：真干活委托生产实现，只多记一笔事件序。 */
    private class TraceIo(private val root: File) : NovelMirrorTool.Io {
        private val real = NovelMirrorTool.REAL_IO

        /** kind：'R' 比对／'W' 投影；side：事件源头在哪一侧（S＝真源、M＝镜像）。 */
        data class Event(val kind: Char, val side: Char, val no: Int)

        val events = mutableListOf<Event>()

        override fun same(source: File, mirror: File): Boolean {
            events += event('R', source)
            return real.same(source, mirror)
        }

        override fun project(source: File, mirror: File): Boolean {
            events += event('W', source)
            return real.project(source, mirror)
        }

        private fun event(kind: Char, origin: File): Event {
            val top = origin.relativeTo(root).path.split(File.separatorChar).first()
            val side = if (top == NovelPaths.SOURCE_ROOT) 'S' else 'M'
            return Event(kind, side, origin.name.removeSuffix(".md").toInt())
        }
    }

    /** 每一次投影的源头都必须在真源侧。 */
    private fun assertForward(io: TraceIo) {
        val writes = io.events.filter { it.kind == 'W' }
        assertTrue("夹具：这轮必须有投影事件，否则下面的方向断言是空转", writes.isNotEmpty())
        writes.forEach {
            assertEquals("投影只能从真源出发（第 ${it.no} 章的源头落在镜像侧＝反向回写）", 'S', it.side)
        }
    }

    /**
     * 事件序压成「第几批」的序列：批号必须单调不减——一批的事件全部落完，才轮到下一批。
     * 例：7 章批大小 2 ⇒ [0,1,2,3]；先把整本读完再写 ⇒ [0,1,2,3,0,1,2,3]，一眼红。
     * [pos] 把章号换成它在队列里的位置（缺省＝章号减一；点名的章要换成在升序清单里的下标）。
     */
    private fun batchRuns(events: List<TraceIo.Event>, batch: Int, pos: (Int) -> Int = { it - 1 }): List<Int> {
        val out = mutableListOf<Int>()
        for (e in events) {
            val k = pos(e.no) / batch
            if (out.lastOrNull() != k) out += k
        }
        return out
    }

    /** 任一次投影之前「已读未写」的不同章数峰值——先把整本读完再写，会把它顶到全书。 */
    private fun maxReadAhead(events: List<TraceIo.Event>): Int {
        val open = mutableSetOf<Int>()
        var peak = 0
        for (e in events) {
            if (e.kind == 'R') {
                open += e.no
            } else {
                peak = maxOf(peak, open.size)
                open -= e.no
            }
        }
        return peak
    }

    private fun stripComments(text: String): String =
        text.replace(Regex("(?s)/\\*.*?\\*/"), "").replace(Regex("(?m)//.*$"), "")

    private fun slice(code: String, from: String, to: String): String {
        val i = code.indexOf(from)
        if (i < 0) return ""
        val j = code.indexOf(to, i)
        return if (j < 0) code.substring(i) else code.substring(i, j)
    }

    private fun toolSource(): String =
        stripComments(File("src/main/java/com/example/zhengdao/baopu/agent/tools/NovelMirrorTool.kt").readText())

    // ── R1：audit 只读 ──────────────────────────────────────────────────────

    @Test
    fun `R1_audit只读_整棵树前后逐项相等_零投影事件`() {
        val root = tmp()
        project(root)
        source(root, 1, outline = "章纲一") // 镜像全缺（连镜像章纲目录都还不存在）
        source(root, 2, outline = "章纲二") // 正文落后、章纲缺
        mirror(root, 2, "旧文二")
        source(root, 3) // 一致
        mirror(root, 3, "第3章正文")
        mirror(root, 9, "镜像独有") // 真源缺
        val before = snapshot(root)

        val io = TraceIo(root)
        val text = okText(audit(root, io = io))

        assertEquals("audit 不许改任何文件（含建了又删、目录 mtime）", before, snapshot(root))
        assertEquals("audit 全程零投影事件", 0, io.events.count { it.kind == 'W' })
        assertTrue("回执前缀：$text", text.startsWith(NovelMirrorTool.AUDIT_PREFIX))
        // 清单非空：证明上面那条「零改动」不是空转——有东西可「顺手修」而没修。
        assertTrue(text.contains(tag(1)) && text.contains(tag(2)) && text.contains(tag(9)))
        assertTrue("只读要说清楚：$text", text.contains("只读扫描，零改动"))
    }

    @Test
    fun `R1_audit镜像目录不存在也不建_规格是只读免确认可并行`() {
        val root = tmp()
        project(root)
        assertTrue("夹具：连镜像正文目录都没有", File(File(root, NOVEL_ROOT_DIR), "$book/$NOVEL_BODY_DIR").delete())
        source(root, 1)
        val before = snapshot(root)

        okText(audit(root))

        assertEquals(before, snapshot(root))
        val spec = NovelMirrorTool.auditSpec { root }
        assertEquals("只读体检不设确认卡", ToolPermission.FREE, spec.permission)
        assertTrue("规格必须如实标只读", spec.readOnly)
        assertTrue("纯文件读，可与别的读并行", spec.parallelSafe)
        assertFalse("只读件不进默认关", "novel_mirror_audit" in BaopuToolCatalog.DEFAULT_DISABLED)
        assertEquals(RiskClass.R0, RiskTable.DEFAULT.tools.getValue("novel_mirror_audit").base)
    }

    // ── R2：清单含章号与真源 mtime ──────────────────────────────────────────

    @Test
    fun `R2_清单每行带章号与真源mtime_不是镜像的`() {
        val root = tmp()
        project(root)
        val t = 1_700_000_000_000L
        source(root, 7, mtimeMs = t) // 缺章
        source(root, 8, text = "新八") // 落后；镜像的 mtime 故意更新
        mirror(root, 8, "旧八", mtimeMs = t + 86_400_000L)
        source(root, 5, outline = "章纲五新") // 正文一致、仅章纲落后
        mirror(root, 5, "第5章正文")
        mirror(root, 5, "章纲五旧", outline = true)

        val text = okText(audit(root))

        assertEquals(
            "#007 正文=缺失｜真源mtime=1700000000000（2023-11-14T22:13:20Z）",
            line(text, 7),
        )
        val l8 = line(text, 8)
        assertTrue("行内容：$l8", l8.startsWith("#008 正文=不一致｜真源mtime=${src(root, 8).lastModified()}（"))
        assertTrue(
            "要给镜像现有大小，认得出残章：$l8",
            l8.endsWith("｜镜像现有 ${"旧八".toByteArray(Charsets.UTF_8).size} 字节"),
        )
        assertFalse("mtime 是真源的，不是镜像的：$l8", l8.contains((t + 86_400_000L).toString()))
        val l5 = line(text, 5)
        assertTrue(
            "仅章纲落后的行要带章纲自己的 mtime：$l5",
            l5.startsWith("#005 正文=一致 章纲=不一致｜真源mtime=") &&
                l5.contains(" 章纲mtime=${src(root, 5, outline = true).lastModified()}"),
        )
        assertTrue(
            "汇总行：$text",
            text.contains("真源 3 章：正文缺章 1、落后/残缺 1、仅章纲未同步 1、一致 0"),
        )
    }

    @Test
    fun `R2_镜像独有的章只点名_清单封顶五十行`() {
        val root = tmp()
        project(root)
        (1..60).forEach { source(root, it) } // 60 章全缺
        mirror(root, 130, "镜像独有甲")
        mirror(root, 131, "镜像独有乙")

        val text = okText(audit(root))

        val rows = text.lines().filter { it.startsWith("#") && it.contains("真源mtime") }
        assertEquals("清单封顶", NovelMirrorTool.MAX_ROWS, rows.size)
        assertTrue("截断要说：$text", text.contains("其余 10 章未列出"))
        assertTrue("镜像独有要点名、且声明不反向：$text", text.contains("镜像独有（真源缺章：不补、不反向）：#130、#131"))
        assertTrue("给得出可直接调用的章号清单：$text", text.contains("novel_mirror_sync(chapters=[1,2,3,"))
    }

    @Test
    fun `章号只认规范名_占位临时件旧命名子目录都不算章`() {
        assertEquals(7, NovelMirrorTool.chapterNoOf("007.md"))
        listOf("7.md", "000.md", "1000.md", "007.txt", ".007.md", "007.md.md", "novel-claim").forEach {
            assertNull("「$it」不是规范章名", NovelMirrorTool.chapterNoOf(it))
        }
        val root = tmp()
        project(root)
        source(root, 7)
        val dir = src(root, 7).parentFile
        listOf(
            "1.md", "第001章-标题.md", "000.md", ".007.md.novel-claim",
            ".007.md.novel-tmp-1-abc-0.tmp", "007.md.novel-tmp",
        ).forEach { File(dir, it).writeText("x") }
        File(dir, "008.md").mkdirs()
        assertEquals(listOf(7), NovelMirrorTool.sourceChapters(root, book))
        assertTrue("镜像侧没章就是空", NovelMirrorTool.mirrorChapters(root, book).isEmpty())
    }

    @Test
    fun `多个项目不猜_提示点名book_显式book才动`() {
        val root = tmp()
        project(root, "甲书")
        project(root, "乙书")
        val vague = audit(root)
        assertTrue("多项目必须拒：$vague", vague is ToolOutcome.Failed)
        assertTrue(
            "提示要点名本工具的参数名 book：$vague",
            (vague as ToolOutcome.Failed).error.let { it.contains("book") && it.contains("甲书") },
        )
        assertTrue(sync(root) is ToolOutcome.Failed)
        assertTrue("越界的 book 一律拒", audit(root, "book" to "../..") is ToolOutcome.Failed)

        NovelPaths.sourceFile(root, "乙书", NovelPaths.Asset.BODY, 1).apply {
            parentFile?.mkdirs()
            writeText("乙书第一章")
        }
        val named = okText(audit(root, "book" to "乙书"))
        assertTrue("只看点名的那本：$named", named.contains("《乙书》真源 1 章：正文缺章 1"))
    }

    // ── R3：sync 幂等 ───────────────────────────────────────────────────────

    @Test
    fun `R3_sync幂等_第二次零投影_镜像字节与mtime都不变`() {
        val root = tmp()
        project(root)
        source(root, 1, outline = "章纲一") // 缺章
        source(root, 2, outline = "章纲二") // 落后
        mirror(root, 2, "旧文二")
        source(root, 3, outline = "章纲三") // 一致
        mirror(root, 3, "第3章正文")
        mirror(root, 3, "章纲三", outline = true)

        val io1 = TraceIo(root)
        val first = okText(sync(root, io = io1))
        assertTrue("回执前缀：$first", first.startsWith(NovelMirrorTool.SYNC_PREFIX))
        assertTrue("第一次要说补了什么：$first", first.contains("补投影 2 章 4 项（正文 2、章纲 2）；已是最新 1 章"))
        assertEquals("第1章正文", mir(root, 1).readText())
        assertEquals("章纲二", mir(root, 2, outline = true).readText())
        assertForward(io1)

        // 第二次逐章仍要抢放占位（确认这一章没人在写），真源正文目录的 mtime 会动；
        // 所以只比文件：不许有任何文件被新建、删除、改写（含 mtime）。
        val before = snapshot(root, dirs = false)
        val io2 = TraceIo(root)
        val second = okText(sync(root, io = io2))
        assertTrue("幂等要说零改动：$second", second.contains("补投影 0 章 0 项") && second.contains("已是最新 3 章"))
        assertEquals("第二次一个字节不写（文件内容与 mtime 逐项相等）", before, snapshot(root, dirs = false))
        assertEquals("第二次零投影事件", 0, io2.events.count { it.kind == 'W' })

        // audit 与 sync 说的是同一件事：补完之后清单为空。
        assertTrue(okText(audit(root)).contains("镜像与真源一致，不需要补投影"))
    }

    @Test
    fun `R3_点名只补这些_清单外一个字节不碰_去重升序`() {
        val root = tmp()
        project(root)
        (1..3).forEach { source(root, it) }
        mirror(root, 2, "旧文二")

        val io = TraceIo(root)
        val text = okText(sync(root, "chapters" to chapters(3, 1, 3), io = io))

        assertTrue("只检查点名的两章：$text", text.contains("检查 2 章") && text.contains("补投影 2 章 2 项"))
        assertEquals("第1章正文", mir(root, 1).readText())
        assertEquals("第3章正文", mir(root, 3).readText())
        assertEquals("清单外的章不许碰", "旧文二", mir(root, 2).readText())
        assertEquals("去重、升序、每章读完即写", listOf(1, 1, 3, 3), io.events.map { it.no })
    }

    @Test
    fun `R3_chapters写坏一律拒_绝不把窄清单放大成全量`() {
        val root = tmp()
        project(root)
        (1..2).forEach { source(root, it) }
        val bad = listOf("\"abc\"", "7", "[]", "[0]", "[1000]", """["x"]""", "[1.5]", "null", "{}")
        for (raw in bad) {
            val r = NovelMirrorTool.sync(root, JSONObject("""{"chapters":$raw}"""))
            assertTrue("chapters=$raw 必须拒：$r", r is ToolOutcome.Rejected)
        }
        assertFalse("拒了就一个字节不写", mir(root, 1).exists() || mir(root, 2).exists())

        assertTrue(NovelMirrorTool.sync(root, JSONObject().put("batch", 0)) is ToolOutcome.Rejected)
        assertTrue(NovelMirrorTool.sync(root, JSONObject().put("batch", 1000)) is ToolOutcome.Rejected)
        assertFalse(mir(root, 1).exists())
    }

    @Test
    fun `sync单章投影失败如实记失败并继续_占位照常释放_可重调续补`() {
        val root = tmp()
        project(root)
        source(root, 1, outline = "章纲一") // 第 1 章带章纲
        source(root, 2)
        // 夹具：镜像章纲目录的位置被一个同名**文件**占着 ⇒ 第 1 章的章纲投影必败（建不了目录、落不了盘）。
        // 走的是真 NovelPaths.project。不能拿「镜像位置是个目录」造失败：Windows 上 rename
        // 会把临时件挪进那个目录，照样「成功」（实测）。
        val blocker = mir(root, 1, outline = true).parentFile
        assertTrue("夹具：占位文件要落在镜像章纲目录的位置上", blocker!!.createNewFile())

        val r = sync(root)
        assertTrue("有失败必须如实回 Failed：$r", r is ToolOutcome.Failed)
        val text = (r as ToolOutcome.Failed).error
        assertTrue("失败与成功都要说清：$text", text.contains("失败 1 章：#001") && text.contains("补投影 1 章 1 项"))
        assertEquals("失败的是章纲，正文照补", "第1章正文", mir(root, 1).readText())
        assertEquals("失败的章不挡别章", "第2章正文", mir(root, 2).readText())
        assertFalse("失败的章占位也要释放", NovelPaths.claimFile(src(root, 1)).exists())
        assertTrue(
            "失败不留临时残片",
            mir(root, 1).parentFile?.listFiles().orEmpty().none { it.name.contains("novel-tmp") },
        )

        assertTrue(blocker.delete())
        assertTrue("障碍清掉后重调即续补（幂等）：$r", num(okText(sync(root)), "补投影") == 1)
        assertEquals("章纲一", mir(root, 1, outline = true).readText())
        assertEquals("正文不被重写", "第1章正文", mir(root, 1).readText())
    }

    @Test
    fun `sync规格_确认卡_写类不并行_默认关_R1必问`() {
        val spec = NovelMirrorTool.syncSpec { File(".") }
        assertEquals("写镜像要确认卡", ToolPermission.CONFIRM, spec.permission)
        assertFalse("会改盘，不许标只读", spec.readOnly)
        assertFalse("写工具不并行", spec.parallelSafe)
        assertTrue("写类默认关（设置里显式开）", "novel_mirror_sync" in BaopuToolCatalog.DEFAULT_DISABLED)
        val rule = RiskTable.DEFAULT.tools.getValue("novel_mirror_sync")
        assertEquals(RiskClass.R1, rule.base)
        assertTrue("每次都要问", rule.alwaysAsk)
    }

    // ── R4：只正向 ──────────────────────────────────────────────────────────

    @Test
    fun `R4_只正向_镜像更新也按真源覆盖_真源字节与mtime不变`() {
        val root = tmp()
        project(root)
        val old = 1_600_000_000_000L
        source(root, 1, text = "真源一", outline = "真源章纲", mtimeMs = old)
        // 镜像内容不同、mtime 还更新——方向由「谁是真源」定，不由 mtime 定。
        mirror(root, 1, "镜像更新", mtimeMs = old + 86_400_000L)
        mirror(root, 1, "镜像章纲", outline = true, mtimeMs = old + 86_400_000L)
        val before = snapshot(sourceTree(root), dirs = false)

        val io = TraceIo(root)
        okText(sync(root, "chapters" to chapters(1), io = io))

        assertEquals("镜像按真源覆盖", "真源一", mir(root, 1).readText())
        assertEquals("章纲同向", "真源章纲", mir(root, 1, outline = true).readText())
        assertEquals("真源树逐文件字节与 mtime 不变", before, snapshot(sourceTree(root), dirs = false))
        assertForward(io)
    }

    @Test
    fun `R4_真源缺章_跳过且不反向_镜像原样`() {
        val root = tmp()
        project(root)
        mirror(root, 9, "镜像独有")
        mirror(root, 9, "镜像独有章纲", outline = true)
        source(root, 1)
        val before = snapshot(sourceTree(root), dirs = false)

        val io = TraceIo(root)
        val named = okText(sync(root, "chapters" to chapters(9), io = io))
        assertTrue("跳过要点名、要说清不反向：$named", named.contains("缺真源跳过 1 章（不反向、镜像未动）：#009"))
        assertFalse("不许拿镜像造真源正文", src(root, 9).exists())
        assertFalse("章纲也不许反向造", src(root, 9, outline = true).exists())
        assertEquals("镜像独有", mir(root, 9).readText())
        assertEquals("镜像独有章纲", mir(root, 9, outline = true).readText())
        assertEquals("没有真源就没有投影", 0, io.events.count { it.kind == 'W' })

        // 全量同样不碰它：全量只扫真源有的章，镜像独有的连队都排不进。
        val full = okText(sync(root))
        assertTrue("全量里它不在队列：$full", full.contains("检查 1 章") && full.contains("补投影 1 章 1 项"))
        assertFalse(src(root, 9).exists())
        assertEquals(before, snapshot(sourceTree(root), dirs = false))
    }

    @Test
    fun `R4_别人的占位不抢不删_该章跳过_别章照补`() {
        val root = tmp()
        project(root)
        (1..2).forEach { source(root, it) }
        val held = NovelPaths.claimFile(src(root, 2))
        assertTrue("夹具：第 2 章被别人占着", held.createNewFile())

        val text = okText(sync(root))

        assertTrue("并发要点名、要说清不自动删：$text", text.contains("并发跳过 1 章（占位被占，本路不自动删）：#002"))
        assertTrue("别章照补：$text", text.contains("补投影 1 章 1 项"))
        assertTrue("别人的占位一个字节不碰", held.exists())
        assertFalse("被占的章不补", mir(root, 2).exists())
        assertEquals("第1章正文", mir(root, 1).readText())
        assertFalse("自己抢到的占位用完即删", NovelPaths.claimFile(src(root, 1)).exists())
    }

    @Test
    fun `源码门禁_sync只许正向投影`() {
        val code = toolSource()
        assertTrue(
            "夹具：工具里必须有投影调用点（缝的生产实现＋唯一干活处），否则下面的门禁是空转",
            projectCalls(code).size >= 2,
        )
        assertTrue("只许真源→镜像：${reverseHits(code)}", reverseHits(code).isEmpty())

        // 负例自检：判定函数必须真能抓到反向的几种写法，否则上面那条是恒真。
        assertTrue(reverseHits("io.project(mirror, source)").isNotEmpty())
        assertTrue(reverseHits("io.project(bodyMirror, body)").isNotEmpty())
        assertTrue(reverseHits("mirror.copyTo(body, overwrite = true)").isNotEmpty())
        assertTrue(reverseHits("body.writeText(mirror.readText())").isNotEmpty())
        assertTrue(reverseHits("tmp.renameTo(body)").isNotEmpty())
        assertTrue(reverseHits("io.project(source, mirror)").isEmpty())
        assertTrue(reverseHits("NovelPaths.project(source, mirror)").isEmpty())
    }

    /** 工具里每一处 `project(…)` 调用的实参原文。 */
    private fun projectCalls(code: String): List<String> =
        Regex("""project\(([^)]*)\)""").findAll(code).map { it.groupValues[1] }.toList()

    /**
     * 朝真源写的形态：镜像在前、真源在后的拷贝／投影实参换位／对真源的直写。
     * 投影调用只认「source 在前、mirror 在后」——参数名就是方向。
     */
    private fun reverseHits(code: String): List<String> {
        val direct = listOf(
            "copyTo(source", "copyTo(body", "copyTo(outline", "source.writeText(", "source.writeBytes(",
            "source.appendText(", "body.writeText(", "body.writeBytes(", "body.appendText(",
            "outline.writeText(", "outline.writeBytes(", "renameTo(source", "renameTo(body", "renameTo(outline",
        ).filter { code.contains(it) }
        val swapped = projectCalls(code).filterNot(::forwardArgs)
        return direct + swapped
    }

    private fun forwardArgs(call: String): Boolean {
        val args = call.split(',').map { it.trim() }
        return args.size == 2 && args[0].startsWith("source") && args[1].startsWith("mirror")
    }

    // ── R5：分批 ────────────────────────────────────────────────────────────

    @Test
    fun `R5_分批_一批做完才碰下一批_读前瞻不超过批大小`() {
        val root = tmp()
        project(root)
        (1..7).forEach { source(root, it) }

        val io = TraceIo(root)
        val text = okText(sync(root, "batch" to 2, io = io))

        assertTrue("回执给批数与批大小：$text", text.contains("检查 7 章（分 4 批，批大小 2）"))
        assertEquals("批的形状：四批依序落完，一批的事件不跨批", listOf(0, 1, 2, 3), batchRuns(io.events, 2))
        assertEquals("读前瞻峰值：一章读完立刻写，从不攒着（上界＝批大小 2）", 1, maxReadAhead(io.events))
        assertForward(io)

        // 缺省批大小 50：7 章进同一批；第二轮全是一致态，只剩读事件。
        val io2 = TraceIo(root)
        val again = okText(sync(root, io = io2))
        assertTrue("缺省批大小：$again", again.contains("分 1 批，批大小 ${NovelMirrorTool.DEFAULT_BATCH}"))
        assertEquals(listOf(0), batchRuns(io2.events, NovelMirrorTool.DEFAULT_BATCH))

        // 点名的章也分批：三章两批（新树，三章都缺镜像，读、写成对才看得出批界）。
        val fresh = tmp()
        project(fresh)
        listOf(1, 3, 5).forEach { source(fresh, it) }
        val io3 = TraceIo(fresh)
        val named = okText(sync(fresh, "chapters" to chapters(5, 1, 3), "batch" to 2, io = io3))
        assertTrue("点名三章程两批：$named", named.contains("检查 3 章（分 2 批，批大小 2）"))
        assertEquals(listOf(0, 1), batchRuns(io3.events, 2) { listOf(1, 3, 5).indexOf(it) })
    }

    @Test
    fun `R5_大目录_240章分5批补齐_末批不满_读前瞻压在批内`() {
        // 规模取 240（约十秒量级）：逐章要抢放占位，文件操作多；999 全书上限另实测过一次（见交付报告）。
        val root = tmp()
        project(root)
        val body = "字".repeat(400)
        src(root, 1).parentFile?.mkdirs()
        (1..240).forEach { src(root, it).writeText(body) }

        val io = TraceIo(root)
        val text = okText(sync(root, "batch" to 50, io = io))

        assertEquals(5, num(text, "分"))
        assertEquals(240, num(text, "检查"))
        assertEquals(240, num(text, "补投影"))
        assertEquals("读前瞻峰值必须压在批大小内", 1, maxReadAhead(io.events))
        assertEquals(
            "批的形状：5 批依序落完（50×4＋40），一批的事件不跨批",
            listOf(0, 1, 2, 3, 4),
            batchRuns(io.events, 50),
        )
        assertEquals(240, mir(root, 1).parentFile?.listFiles().orEmpty().count { it.isFile && it.name.endsWith(".md") })
        assertEquals(body, mir(root, 240).readText())
        assertTrue(
            "补完 audit 报全书一致：",
            okText(audit(root)).contains("真源 240 章：正文缺章 0、落后/残缺 0、仅章纲未同步 0、一致 240"),
        )
    }

    @Test
    fun `源码门禁_不许整读章节文件_分批靠批循环`() {
        val code = toolSource()
        assertTrue("分批结构必须在：批循环按批大小切块", code.contains("chunked(batch)"))
        assertFalse(
            "一次全载入：工具里不许整读章节文件（比对与拷贝只许走 NovelPaths 的单件实现）：${bulkReads(code)}",
            bulkReads(code).isNotEmpty(),
        )

        // 负例自检：几种「先整本读进内存」的写法都必须被抓到，单件委托不算。
        assertTrue(bulkReads("val all = nos.map { it.readBytes() }").isNotEmpty())
        assertTrue(bulkReads("val texts = nos.associate { it to src.readText() }").isNotEmpty())
        assertTrue(bulkReads("val lines = src.readLines()").isNotEmpty())
        assertTrue(bulkReads("Files.readAllBytes(p)").isNotEmpty())
        assertTrue(bulkReads("NovelPaths.sameBytes(source, mirror)").isEmpty())
        assertTrue(bulkReads("val names = entries.map { it.name }").isEmpty())
    }

    /** 整读文件的写 API（读完整个文件才返回）在这个工具里出现过的那些。 */
    private fun bulkReads(code: String): List<String> =
        listOf("readBytes(", "readText(", "readLines(", "readAllBytes(").filter { code.contains(it) }

    @Test
    fun `源码门禁_audit段不许出现任何写动作`() {
        val body = slice(toolSource(), "fun audit(", "private data class Row(")
        assertTrue("夹具：audit 段必须有头有尾", body.contains("renderAudit("))
        assertFalse("audit 不许顺手修：${writeForms(body)}", writeForms(body).isNotEmpty())

        // 负例自检：几种「顺手修」的写法都必须被抓到，纯判定不算。
        assertTrue(writeForms("io.project(source, mirror)").isNotEmpty())
        assertTrue(writeForms("sync(root, args)").isNotEmpty())
        assertTrue(writeForms("claim.createNewFile()").isNotEmpty())
        assertTrue(writeForms("NovelPaths.writeClaimOwner(claim)").isNotEmpty())
        assertTrue(writeForms("dir.mkdirs()").isNotEmpty())
        assertTrue(writeForms("if (!mirror.isFile) return MirrorState.MISSING").isEmpty())
    }

    /** 写动作在这个工具里可能出现的那些（投影／抢位／落 owner／建目录／删／直写）。 */
    private fun writeForms(code: String): List<String> = listOf(
        "project(", "sync(", "createNewFile(", "writeClaimOwner(", ".mkdirs(", ".delete(",
        ".writeText(", ".writeBytes(", ".copyTo(", ".renameTo(",
    ).filter { code.contains(it) }
}
