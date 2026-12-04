// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 依据：派工单第一千一百零九批 ①②（镜像批量补投影：只读体检＋单向分批补投影）。
//
// 这个文件解的是 1094 如实登记的缺口：
//   `novel_chapter_reproject(no)` 只能一章一章补 ⇒ 批量写入中断、迁移之后镜像大面积缺章时，
//   恢复要靠人逐章点。这里给两件：
//   1. `novel_mirror_audit`：**只读**体检，出「缺章／残章清单」（章号＋真源 mtime＋镜像状态）；
//   2. `novel_mirror_sync`：批量补投影——chapters 不给＝全量，给了＝只补这些；
//      幂等、分批（给批大小）、**只真源→镜像**。
//
// 三条边界是死规矩（变异 V1／V2／V3 专抓，判据在 NovelMirrorSyncTest）
//   · audit 不许改任何文件：不抢占位、不建目录、更不「顺手修」；
//   · 永不反向：真源缺章就跳过并点名，绝不拿镜像回写真源；
//   · 分批：一批读、比、写全做完才碰下一批，任何时刻在飞的章不超过一批 ⇒ 大目录不 OOM。
//
// 与 1094 的关系：单章补投影一件没改。这里每章做的事与它同口径（抢同一把占位、
// 正文＋该章章纲同向补一次），只是把「一章」换成「一批」。
package com.example.zhengdao.baopu.agent

import com.example.zhengdao.core.scan.ScanTolerance
import org.json.JSONObject
import java.io.File
import java.time.Instant

internal object NovelMirrorTool {

    const val ARG_BOOK = "book"
    const val ARG_CHAPTERS = "chapters"
    const val ARG_BATCH = "batch"

    /** 回执固定前缀（判据按前缀比对）。 */
    const val AUDIT_PREFIX = "mirror-audit: "
    const val SYNC_PREFIX = "mirror-sync: "

    /** 章号上限（三位章号 1..999，与写入口／单章补投影同口径）。 */
    const val MAX_CHAPTER = 999

    /** 缺省批大小；上限＝章号上限（一批最多也就是全书）。 */
    const val DEFAULT_BATCH = 50
    const val MAX_BATCH = MAX_CHAPTER

    /** 回执里清单最多列多少章：回执整段进模型上下文，999 行不许全倒出去。 */
    const val MAX_ROWS = 50

    /** 一件资产在镜像侧的状态（只读判定）。 */
    enum class MirrorState(val label: String) {
        /** 镜像与真源逐字节一致。 */
        SAME("一致"),

        /** 镜像没有这一件（缺章）。 */
        MISSING("缺失"),

        /** 镜像在，但与真源不一致（落后或残缺）。 */
        DIFFER("不一致"),
    }

    /**
     * 单件 IO 缝（分批判据的量尺）。
     *
     * 生产只用 [REAL_IO]：比对＝`NovelPaths.sameBytes`（单件对单件，不跨章留字节），
     * 投影＝`NovelPaths.project`（唯一投影实现，流式拷贝）。测试注入记账实现，
     * 记下「读了哪章、写了哪章」的事件序 ⇒ 「一批没做完就碰下一批」在事件序上直接可见。
     */
    interface Io {
        /** 真源与镜像是否逐字节一致（镜像缺件 ⇒ false）。 */
        fun same(source: File, mirror: File): Boolean

        /** 真源 → 镜像投影。**参数名就是方向**：调用处一律 (source, mirror)，不许换位。 */
        fun project(source: File, mirror: File): Boolean
    }

    /** 生产实现：两件都委托给 NovelPaths，本文件不另写第二套比对／拷贝。 */
    val REAL_IO: Io = object : Io {
        override fun same(source: File, mirror: File): Boolean = NovelPaths.sameBytes(source, mirror)

        override fun project(source: File, mirror: File): Boolean = NovelPaths.project(source, mirror)
    }

    // ── 规格两件 ───────────────────────────────────────────────────────────

    /**
     * 只读体检（FREE，不设确认卡）。只读所以可以与别的读并行。
     * 超时沿用 288 批量复制的 COPY_MS：整本书要读一遍，文件类 5 秒在慢盘上不够。
     */
    fun auditSpec(workspaceRoot: () -> File): ToolSpec = ToolSpec(
        name = "novel_mirror_audit",
        description = "只读体检：对比真源 ${NovelPaths.sourceLabel()} 与只读镜像 ${NovelPaths.mirrorLabel()}，" +
            "列出缺章／残章清单（章号＋真源 mtime＋镜像状态）。**不改任何文件**（不抢占位、不建目录、不补投影）；" +
            "镜像独有、真源缺的章单列，不补也不反向。清单最多列 $MAX_ROWS 章。book 省略＝唯一项目。",
        inputSchema = jsonObjectOf(
            "type" to "object",
            "properties" to jsonObjectOf(
                ARG_BOOK to jsonObjectOf(
                    "type" to "string",
                    "description" to "书名（小说/<书名>/ 的目录名）；省略＝工作区里只有一个项目时用它",
                ),
            ),
            "required" to jsonArrayOf(),
            "additionalProperties" to false,
        ),
        permission = ToolPermission.FREE,
        timeoutMs = ToolTimeout.COPY_MS,
        readOnly = true,
        parallelSafe = true,
    ) { args -> audit(workspaceRoot(), args) }

    /**
     * 批量补投影（CONFIRM，默认关在注册表里登记）。写类 ⇒ 不并行。
     * 超时同 [auditSpec]：整本书要读一遍、缺的再写一遍，且每章都要抢一次占位。
     */
    fun syncSpec(workspaceRoot: () -> File): ToolSpec = ToolSpec(
        name = "novel_mirror_sync",
        description = "批量补投影（只 ${NovelPaths.sourceLabel()} → 镜像 ${NovelPaths.mirrorLabel()}，" +
            "**绝不反向**）：镜像缺章或落后就按真源补，已一致零改动（幂等，可重调）。" +
            "chapters 省略＝真源有的章全量补；给了＝只补这些章号。" +
            "真源缺章 ⇒ 跳过并点名，不拿镜像回写；同一章正在写 ⇒ 跳过（concurrent）。" +
            "分批处理（batch 缺省 $DEFAULT_BATCH）。每次调用都要用户点确认卡；book 省略＝唯一项目。",
        inputSchema = jsonObjectOf(
            "type" to "object",
            "properties" to jsonObjectOf(
                ARG_BOOK to jsonObjectOf(
                    "type" to "string",
                    "description" to "书名（小说/<书名>/ 的目录名）；省略＝工作区里只有一个项目时用它",
                ),
                ARG_CHAPTERS to jsonObjectOf(
                    "type" to "array",
                    "description" to "只补这些章号（如 [1,2,7]）；省略＝全量。给了就只碰清单里的章",
                    "items" to jsonObjectOf("type" to "integer"),
                ),
                ARG_BATCH to jsonObjectOf(
                    "type" to "integer",
                    "description" to "批大小（1–$MAX_BATCH，缺省 $DEFAULT_BATCH）：一批做完才取下一批",
                ),
            ),
            "required" to jsonArrayOf(),
            "additionalProperties" to false,
        ),
        permission = ToolPermission.CONFIRM,
        timeoutMs = ToolTimeout.COPY_MS,
    ) { args -> sync(workspaceRoot(), args) }

    // ── ① audit：只读体检 ──────────────────────────────────────────────────

    /**
     * 体检（纯函数：root/args 已定，无 Android 依赖，JVM 直测）。
     *
     * 逐章看真源正文与该章章纲在镜像侧的状态；都在一致 ⇒ 不进清单。
     * **全程只读**：不抢占位、不建目录、不写任何文件（判据拿整棵树的快照前后对比）。
     * 清单行只含章号、状态、时间、字节数——不存正文字节，章再多也只是一张小表。
     */
    fun audit(root: File, args: JSONObject, io: Io = REAL_IO): ToolOutcome {
        val picked = pickBook(root, args.optString(ARG_BOOK).trim())
        val book = picked.dir?.name ?: return ToolOutcome.Failed(picked.error ?: "项目目录无效")
        val source = sourceChapters(root, book)
        val rows = mutableListOf<Row>()
        var inSync = 0
        for (no in source) {
            val row = inspect(root, book, no, io)
            if (row == null) inSync++ else rows += row
        }
        val known = source.toHashSet()
        val orphans = mirrorChapters(root, book).filter { it !in known }
        return ToolOutcome.Ok(renderAudit(book, source.size, inSync, rows, orphans))
    }

    /** 清单一行（纯数据，**不含任何正文字节**）。 */
    private data class Row(
        val no: Int,
        val body: MirrorState,
        val bodyMtimeMs: Long,
        val mirrorBodyBytes: Long,
        val outline: MirrorState?,
        val outlineMtimeMs: Long?,
    )

    /** 看一章（只读）：正文与该章章纲各判一次镜像状态；都一致 ⇒ null（不进清单）。 */
    private fun inspect(root: File, book: String, no: Int, io: Io): Row? {
        val body = NovelPaths.sourceFile(root, book, NovelPaths.Asset.BODY, no)
        val bodyMirror = NovelPaths.mirrorFile(root, book, NovelPaths.Asset.BODY, no)
        val bodyState = stateOf(body, bodyMirror, io)
        val outline = NovelPaths.sourceFile(root, book, NovelPaths.Asset.CHAPTER_OUTLINE, no)
        val outlineState = if (outline.isFile) {
            stateOf(outline, NovelPaths.mirrorFile(root, book, NovelPaths.Asset.CHAPTER_OUTLINE, no), io)
        } else {
            null
        }
        if (bodyState == MirrorState.SAME && (outlineState == null || outlineState == MirrorState.SAME)) return null
        return Row(no, bodyState, body.lastModified(), bodyMirror.length(), outlineState, outlineState?.let { outline.lastModified() })
    }

    /** 一件资产的镜像状态（只读）：镜像没有＝缺失；有则逐字节比。 */
    private fun stateOf(source: File, mirror: File, io: Io): MirrorState = when {
        !mirror.isFile -> MirrorState.MISSING
        io.same(source, mirror) -> MirrorState.SAME
        else -> MirrorState.DIFFER
    }

    private fun renderAudit(
        book: String,
        total: Int,
        inSync: Int,
        rows: List<Row>,
        orphans: List<Int>,
    ): String = buildString {
        val missing = rows.count { it.body == MirrorState.MISSING }
        val differ = rows.count { it.body == MirrorState.DIFFER }
        append(AUDIT_PREFIX).append("《").append(book).append("》真源 ").append(total).append(" 章：")
        append("正文缺章 ").append(missing)
        append("、落后/残缺 ").append(differ)
        append("、仅章纲未同步 ").append(rows.size - missing - differ)
        append("、一致 ").append(inSync).append("；只读扫描，零改动。\n")
        if (rows.isEmpty()) {
            append("镜像与真源一致，不需要补投影。\n")
        } else {
            append("清单（章号｜镜像状态｜真源 mtime）：\n")
            rows.take(MAX_ROWS).forEach { append(rowLine(it)).append('\n') }
            if (rows.size > MAX_ROWS) {
                append("（其余 ").append(rows.size - MAX_ROWS).append(" 章未列出；全量补请调 novel_mirror_sync() 不传 chapters）\n")
            }
            append("补投影：novel_mirror_sync(chapters=[")
            append(rows.take(MAX_ROWS).joinToString(",") { it.no.toString() }).append("])\n")
        }
        if (orphans.isNotEmpty()) {
            append("镜像独有（真源缺章：不补、不反向）：").append(joinTags(orphans))
            if (orphans.size > MAX_ROWS) append("（共 ").append(orphans.size).append(" 章）")
            append('\n')
        }
    }

    /** 一行：`#007 正文=缺失 章纲=不一致｜真源mtime=1700000000000（2023-11-14T22:13:20Z） 章纲mtime=…`。 */
    private fun rowLine(row: Row): String {
        val head = tag(row.no) + " 正文=" + row.body.label + (row.outline?.let { " 章纲=" + it.label } ?: "")
        val time = "｜真源mtime=" + row.bodyMtimeMs + "（" + Instant.ofEpochMilli(row.bodyMtimeMs) + "）"
        val outlineTime = row.outlineMtimeMs?.let { " 章纲mtime=$it" } ?: ""
        val size = if (row.body == MirrorState.DIFFER) "｜镜像现有 ${row.mirrorBodyBytes} 字节" else ""
        return head + time + outlineTime + size
    }

    // ── ② sync：单向分批补投影 ────────────────────────────────────────────

    /** chapters 的解析结局：`nos == null` 且 `error == null`＝没给（全量）；`error != null`＝写坏了（拒）。 */
    private class Chapters(val nos: List<Int>?, val error: String?)

    fun sync(root: File, args: JSONObject, io: Io = REAL_IO): ToolOutcome {
        val batch = args.optInt(ARG_BATCH, DEFAULT_BATCH)
        if (batch !in 1..MAX_BATCH) {
            return ToolOutcome.Rejected("batch 必须是 1..$MAX_BATCH 的整数（收到 $batch）")
        }
        // 先验参数、后找项目：写坏的参数在任何项目上都一样拒，不因项目存在与否而变。
        val chapters = chaptersOf(args)
        chapters.error?.let { return ToolOutcome.Rejected(it) }
        val picked = pickBook(root, args.optString(ARG_BOOK).trim())
        val book = picked.dir?.name ?: return ToolOutcome.Failed(picked.error ?: "项目目录无效")

        // 章号队列一批取一批：全量＝真源正文目录里有的章；点名＝只补这些。
        // 目录清单只是文件名，不是正文；正文永远只在 [repair] 里单章读、比、写，做完即弃。
        val queue: Sequence<Int> = chapters.nos?.asSequence() ?: sourceChapters(root, book).asSequence()
        val tally = Tally(batch)
        for (group in queue.chunked(batch)) {
            tally.batches++
            for (no in group) repair(root, book, no, io, tally)
        }
        val receipt = tally.receipt(book)
        return if (tally.failed.isEmpty()) ToolOutcome.Ok(receipt) else ToolOutcome.Failed(receipt)
    }

    /**
     * chapters 解析：没给＝全量；给了＝只补这些章号（去重、升序）。
     * 写坏了 ⇒ 拒：**绝不把写坏的窄清单放大成全量**（非数组、空数组、越界、非整数都算写坏）。
     */
    private fun chaptersOf(args: JSONObject): Chapters {
        if (!args.has(ARG_CHAPTERS)) return Chapters(null, null)
        val arr = args.optJSONArray(ARG_CHAPTERS)
            ?: return Chapters(null, "chapters 必须是章号数组（如 [1,2,7]）；全量补请省略这个参数")
        if (arr.length() == 0) {
            return Chapters(null, "chapters 是空数组：要补哪几章就写章号；全量补请省略这个参数")
        }
        val nos = mutableListOf<Int>()
        for (i in 0 until arr.length()) {
            val raw = arr.opt(i)
            val no = (raw as? Int)?.takeIf { it in 1..MAX_CHAPTER }
                ?: return Chapters(null, "chapters[$i] 不是合法章号（1..$MAX_CHAPTER 的整数）：$raw")
            nos += no
        }
        return Chapters(nos.distinct().sorted(), null)
    }

    /** 一次调用的账：纯计数＋被跳过／失败的章号，**不存任何正文字节**。 */
    private class Tally(val batch: Int) {
        var checked = 0
        var batches = 0
        var repaired = 0
        var bodyItems = 0
        var outlineItems = 0
        var fresh = 0
        val noSource = mutableListOf<Int>()
        val concurrent = mutableListOf<Int>()
        val failed = mutableListOf<Int>()

        fun receipt(book: String): String = buildString {
            append(SYNC_PREFIX).append("《").append(book).append("》检查 ").append(checked).append(" 章")
            append("（分 ").append(batches).append(" 批，批大小 ").append(batch).append("）：")
            append("补投影 ").append(repaired).append(" 章 ").append(bodyItems + outlineItems).append(" 项")
            append("（正文 ").append(bodyItems).append("、章纲 ").append(outlineItems).append("）；")
            append("已是最新 ").append(fresh).append(" 章；")
            append("缺真源跳过 ").append(noSource.size).append(" 章（不反向、镜像未动）").append(named(noSource))
            append("；并发跳过 ").append(concurrent.size).append(" 章（占位被占，本路不自动删）").append(named(concurrent))
            append("；失败 ").append(failed.size).append(" 章").append(named(failed)).append("。")
            append("真源一个字节未改，只写镜像")
            append(if (repaired == 0) "；幂等：重复调用零改动。" else "。")
        }

        /** 被点名的章号（最多 [MAX_ROWS] 个）；没有就什么都不加。 */
        private fun named(nos: List<Int>): String =
            if (nos.isEmpty()) "" else "：" + joinTags(nos) + (if (nos.size > MAX_ROWS) "（共 ${nos.size} 章）" else "")
    }

    /**
     * 补一章（sync 唯一干活的地方，只被批循环调）。
     *
     * 顺序：缺真源先判（不抢位、不建目录、**不反向**）→ 抢与写入口／1094 同一把占位 →
     * 占位之下再判一次真源 → 正文、章纲各「比一次、不一致才投影」→ finally 释放占位。
     * 抢不到＝另一路正在写这一章：跳过并点名，占位一个字节不碰（不自动删是 1108 的口径）。
     */
    private fun repair(root: File, book: String, no: Int, io: Io, tally: Tally) {
        tally.checked++
        val body = NovelPaths.sourceFile(root, book, NovelPaths.Asset.BODY, no)
        if (!body.isFile) {
            tally.noSource += no
            return
        }
        val claim = NovelPaths.claimFile(body)
        val claimed = try {
            claim.createNewFile()
        } catch (t: Throwable) {
            tally.failed += no
            return
        }
        if (!claimed) {
            tally.concurrent += no
            return
        }
        // 1108：抢到占位后立刻落 owner；写失败保留占位（删不删是 gc 的事）。
        runCatching { NovelPaths.writeClaimOwner(claim) }
        try {
            // 占位之下再判一次：抢位前真源还在、抢到位已经没了 ⇒ 按缺真源跳过，不让它走到投影那一步。
            if (!body.isFile) {
                tally.noSource += no
                return
            }
            val bodyMirror = NovelPaths.mirrorFile(root, book, NovelPaths.Asset.BODY, no)
            tally.record(no, push(body, bodyMirror, io), outlinePush(root, book, no, io))
        } finally {
            runCatching { claim.delete() }
        }
    }

    /** 这一章的章纲：真源没有章纲就没什么可补（也绝不拿镜像章纲反向造）。 */
    private fun outlinePush(root: File, book: String, no: Int, io: Io): Pushed {
        val outline = NovelPaths.sourceFile(root, book, NovelPaths.Asset.CHAPTER_OUTLINE, no)
        if (!outline.isFile) return Pushed.SAME
        return push(outline, NovelPaths.mirrorFile(root, book, NovelPaths.Asset.CHAPTER_OUTLINE, no), io)
    }

    /** 一件资产：一致就零改动；不一致才**真源→镜像**投影。 */
    private fun push(source: File, mirror: File, io: Io): Pushed {
        if (io.same(source, mirror)) return Pushed.SAME
        return if (io.project(source, mirror)) Pushed.PROJECTED else Pushed.FAILED
    }

    private enum class Pushed { SAME, PROJECTED, FAILED }

    /** 把一章两件的结果记进账：任一件失败 ⇒ 记失败；任一件补了 ⇒ 记补；否则记「已是最新」。 */
    private fun Tally.record(no: Int, body: Pushed, outline: Pushed) {
        when {
            body == Pushed.FAILED || outline == Pushed.FAILED -> failed += no
            body == Pushed.PROJECTED || outline == Pushed.PROJECTED -> {
                repaired++
                if (body == Pushed.PROJECTED) bodyItems++
                if (outline == Pushed.PROJECTED) outlineItems++
            }
            else -> fresh++
        }
    }

    // ── 公用小件 ───────────────────────────────────────────────────────────

    /**
     * 定位项目（只读）：显式 book ⇒ 走 [NovelProjectStore.pick]（带越界守卫，`..`／绝对路径出工作区一律拒）；
     * book 省略 ⇒ 唯一项目；0 个／多个都不猜——提示里点的是本工具的参数名 book。
     */
    private fun pickBook(root: File, book: String): NovelProjectStore.Picked {
        if (book.isNotEmpty()) return NovelProjectStore.pick(root, "$NOVEL_ROOT_DIR/$book")
        val projects = NovelProjectStore.listProjects(root)
        return when (projects.size) {
            0 -> NovelProjectStore.Picked(null, "还没有小说项目：先用 novel_create 建一个（$NOVEL_ROOT_DIR/<书名>/）")
            1 -> NovelProjectStore.Picked(projects[0], null)
            else -> NovelProjectStore.Picked(
                null,
                "工作区里有 ${projects.size} 个小说项目，请用 book 指定一个：" +
                    projects.joinToString("、") { "$NOVEL_ROOT_DIR/${it.name}" },
            )
        }
    }

    /** 文件名 ⇒ 章号：只认规范名（[NovelPaths.chapterName] 的逆，不另写第二套命名规则）；其余 ⇒ null。 */
    fun chapterNoOf(fileName: String): Int? {
        if (!fileName.endsWith(".md")) return null
        val no = fileName.removeSuffix(".md").toIntOrNull() ?: return null
        return no.takeIf { it in 1..MAX_CHAPTER && NovelPaths.chapterName(it) == fileName }
    }

    /** 真源正文目录里有的章号（升序）。点号开头的占位／临时件、旧命名、子目录都不算章。 */
    fun sourceChapters(root: File, book: String): List<Int> =
        chaptersIn(NovelPaths.sourceFile(root, book, NovelPaths.Asset.BODY))

    /** 镜像正文目录里有的章号（升序）；只用来点出「镜像独有、真源缺」的章，**不据此补任何东西**。 */
    fun mirrorChapters(root: File, book: String): List<Int> =
        chaptersIn(NovelPaths.mirrorFile(root, book, NovelPaths.Asset.BODY))

    private fun chaptersIn(dir: File): List<Int> =
        ScanTolerance.listTolerant(dir).entries.mapNotNull { f -> chapterNoOf(f.name).takeIf { f.isFile } }.sorted()

    /** 给人看的章号：`#007`。 */
    private fun tag(no: Int): String = "#" + NovelPaths.chapterName(no).removeSuffix(".md")

    private fun joinTags(nos: List<Int>): String = nos.take(MAX_ROWS).joinToString("、") { tag(it) }
}
