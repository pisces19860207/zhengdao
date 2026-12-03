// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 依据：派工单第一千零七十六批 ①（专用写入口）＋ 1064 设计 §二·器 5（`novel_chapter_write`）。
//
// 这个文件解的是 1064 如实登记的**红线①**：
//   `ToolRegistry.kt:1599` 当时自己写着「正文写作仍走 write_file/edit_file」
//   ⇒ 模型直接 `write_file` 把正文塞进 `正文/`，579 的「无章纲不动笔」与八查**一次都没被调用**。
//   现在正文只有这一个入口：它**第一件做的事**是过门禁（`NovelChapterGate.canWrite`），
//   门禁不过 ⇒ 拒写并记账（走 `ToolOutcome.Rejected` ⇒ `工具失败审计.jsonl`，与 609 同一通道）。
//
// 顺序（变异 V1 专抓）
//   门禁 → 读 body → 抢独占占位 → 查目标是否存在 → 写实源 → 投影镜像。
//   把门禁挪到「写完之后」表面上仍有调用点，实际等于没门禁 —— 所以门禁必须是第一行代码，
//   而不是「写失败时顺带报一句」。
//
// 1094 独占（变异 V1 另一专抓）：`exists` 查完再写有窗口，两路同一章会互相覆盖。
//   现在先 `createNewFile()` 抢 claim（OS 当裁判），抢不到 ⇒ Rejected(concurrent)，
//   一个字节都不碰；查 exists 只在抢到之后做，用来区分「旧章」与「并发」。
//   落目标本体同样 `createNewFile()`（仅当不存在才创建），tmp 名由 NovelPaths.uniqueTmp 给三件套。
//
// 1092 写后段（与上面相反的方向）：真源落盘 **且** 镜像投影成功之后才跑一遍体检；
//   只报不改、默认不阻塞（gateMode=on 且结论 RED 才判失败，且**不回滚**文件）；
//   查不了的项目固定 ABSENT，绝不当作通过。
package com.example.zhengdao.baopu.agent

import org.json.JSONObject
import java.io.File
import java.time.Instant

internal object NovelChapterWriteTool {

    const val ARG_BOOK = "book"
    const val ARG_NO = "no"
    const val ARG_BODY = "body"
    const val ARG_GC_MAX_AGE_MS = "max_age_ms"
    const val GC_PREFIX = "claim-gc: "

    /** 写后段开关：缺省 false（体检不拦人）；true 且写后段 RED 时才把回执判成失败。 */
    const val ARG_GATE_MODE = "gateMode"

    fun spec(workspaceRoot: () -> File): ToolSpec = ToolSpec(
        name = "novel_chapter_write",
        description = "写小说的一章正文（**这是唯一能写正文的入口**，正文别再走 write_file）。" +
            "写前先过 579 门禁：真源 ${NovelPaths.sourceLabel()}/章纲/NNN.md 必须存在且七字段" +
            "（地点/在场/道具/时间锚/目标/冲突/结果）都非空，否则拒写并说明缺哪块 —— 无章纲不动笔。" +
            "一次只写一章一个文件，目标已存在则拒（不覆盖、不续写旧章，续写请开新章）。" +
            "同一章两路并发只有一路写成，另一路回 concurrent（独占创建，不许互相覆盖）。" +
            "落盘走真源 ${NovelPaths.sourceLabel()}/正文/NNN.md，随后投影到只读镜像 " +
            "${NovelPaths.mirrorLabel()}/正文/NNN.md。" +
            "写前只核章纲；写完（真源＋镜像都成功）之后跑写后段体检：章内人称／章纲对齐／" +
            "与上一章衔接／字数区间／禁词（只 1057 三类）／标点，只报不改。" +
            "默认不阻塞（体检）；gateMode=true 时写后段 RED 会把回执判成失败（文件不回滚）。" +
            "**no 必填**（章号，1–999，落成三位文件名如 007.md）；book 省略＝唯一项目。" +
            "每次写入都要用户点确认卡。",
        inputSchema = jsonObjectOf(
            "type" to "object",
            "properties" to jsonObjectOf(
                ARG_BOOK to jsonObjectOf(
                    "type" to "string",
                    "description" to "书名（小说/<书名>/ 的目录名）；省略＝工作区里只有一个项目时用它",
                ),
                ARG_NO to jsonObjectOf(
                    "type" to "integer",
                    "description" to "章号（1–999；写成三位文件名，如 7 ⇒ 正文/007.md）",
                ),
                ARG_BODY to jsonObjectOf(
                    "type" to "string",
                    "description" to "这一章的正文（整章一次给；不追加到旧章）",
                ),
                ARG_GATE_MODE to jsonObjectOf(
                    "type" to "boolean",
                    "description" to "写后段是否拦截：缺省 false（体检只报不改）；true 时写后段 RED 判成失败",
                ),
            ),
            "required" to jsonArrayOf(ARG_NO, ARG_BODY),
            "additionalProperties" to false,
        ),
        permission = ToolPermission.CONFIRM,
        timeoutMs = ToolTimeout.FILE_MS,
    ) { args -> write(workspaceRoot(), args) }

    /**
     * 写一章（纯函数：root/args 已定、无 Android 依赖，JVM 直测）。
     *
     * 六种结局：
     * - 门禁不过：[Rejected]（拒并记账；**一个字节都不写**，真源与镜像都不建目录）；
     * - 正文为空：[Failed]（可重试——模型改完再调）；
     * - 抢不到独占：[Rejected]（concurrent——另一路在写同一章，本路不覆盖、不排队）；
     * - 目标已存在：[Rejected]（exists——不覆盖旧章，续写另开章）；
     * - 写真源失败：[Failed]（IO 错误，镜像不投影，如实说）；
     * - 成功：[Ok]（回执带字数、门禁结论、写后段体检的**实际状态**）。
     * - 写后段 RED 且 `gateMode=true`：[Failed]（正文已落盘、不回滚；拦的是成功信号）
     */
    fun write(root: File, args: JSONObject): ToolOutcome {
        val chapterNo = args.optInt(ARG_NO, -1)
        val book = args.optString(ARG_BOOK).trim()
        // 先定位项目（只读）：门禁要知道「哪本书」，路径一律由书名拼出，不收任意路径参数。
        val picked = NovelProjectStore.pick(root, if (book.isEmpty()) "" else "$NOVEL_ROOT_DIR/$book")
        val dir = picked.dir ?: return ToolOutcome.Failed(picked.error ?: "项目目录无效")
        val title = dir.name

        // ① 门禁第一：读 body 之前、建目录之前、落盘之前。
        when (val verdict = NovelChapterGate.canWrite(root, title, chapterNo)) {
            is NovelChapterGate.Verdict.Block -> return ToolOutcome.Rejected(verdict.reason)
            is NovelChapterGate.Verdict.Pass -> Unit
        }

        val body = args.optString(ARG_BODY)
        if (body.isBlank()) {
            return ToolOutcome.Failed("参数「$ARG_BODY」为空（没有正文可写；不想写就别调本工具）")
        }
        val source = NovelPaths.sourceFile(root, title, NovelPaths.Asset.BODY, chapterNo)
        val mirror = NovelPaths.mirrorFile(root, title, NovelPaths.Asset.BODY, chapterNo)
        // 1094 ①：独占先于检查。createNewFile 由 OS 当裁判，抢不到立即拒 —— 绝不「查完再写」。
        // 1094b：抢独占＋查旧章整段抽成 claimSource（`write` 的分支太多，撞 detekt 圈复杂度硬墙）。
        val claim = claimSource(source, mirror, chapterNo)
        claim.outcome?.let { return it }
        try {
            when (atomicWrite(source, body)) {
                Created.OK -> Unit
                // 目标本体也没抢到（极端竞态）：第二条锁，仍不覆盖。
                Created.EXISTS -> return ToolOutcome.Rejected(
                    "concurrent: 第 ${NovelPaths.chapterName(chapterNo)} 在落盘瞬间被别人建走；本路没有覆盖任何字节。" +
                        NovelPaths.CLAIM_GC_HINT,
                )
                Created.IO_ERROR -> return ToolOutcome.Failed(
                    "写正文失败（IO 错误）：${NovelPaths.rel(title, NovelPaths.Asset.BODY, chapterNo, false)}",
                )
            }
            // 投影：真源落盘成功之后才复制到镜像（镜像读者是既有的 novel_project / novel_continue）。
            // 1094b：投影两件（正文镜像＋该章章纲镜像）抽成 projectAll，write 只留一行调用 —— 守 detekt 15 的墙。
            val projected = projectAll(root, title, chapterNo, source, mirror)
            // 1092：写后段（只报不改、默认不阻塞）收进 finish，`write` 不多一个分支。
            return finish(
                root, title, chapterNo, body, projected,
                gateMode = args.optBoolean(ARG_GATE_MODE, false),
            )
        } finally {
            claim.release()
        }
    }

    /**
     * 1092：写后段收尾——跑体检、按 gateMode 决定回报，最后拼回执。
     *
     * 为什么单独成函数：`write` 的判定分支本来就顶到 detekt 圈复杂度硬墙（1094 已为此拆过
     * `claimSource`／`projectAll`），再把这几行塞回去就又红。抽出来**只搬代码**。
     *
     * 语义（沿用 1092 的原文）：
     * - 体检**只报不改**：有 HIT 也不动正文一个字节；
     * - `gateMode` 缺省 false ⇒ 永不阻塞；显式 true **且** 结论 RED 才判失败；
     * - 即便 gateMode 判失败，**文件也不回滚** —— 写后段在写之后，要「不写」只能删文件，
     *   那就违反「只报不改」；
     * - 镜像没投影成功时 `mirrorProjected=false`，报告里给一行 ABSENT，不拿内存里的 body
     *   冒充「两处都写好了」。
     */
    private fun finish(
        root: File,
        title: String,
        chapterNo: Int,
        body: String,
        projected: Boolean,
        gateMode: Boolean,
    ): ToolOutcome {
        val report = NovelPostWriteCheck.run(root, title, chapterNo, body, mirrorProjected = projected)
        if (gateMode && report.verdict == NovelPostWriteCheck.VERDICT_RED) {
            // gateMode 拦的是「别把它当写完了」这个成功信号，不是磁盘：写后段在写之后，
            // 要说「不写」只能删文件，那就违反「只报不改」。
            return ToolOutcome.Failed(
                "gateMode=on：写后段未通过（结论 RED）。正文已落盘、未回滚——写后段只报不改；" +
                    "要改请人工处理或换章号重写。\n" + NovelPostWriteCheck.render(report),
            )
        }
        return ToolOutcome.Ok(
            receipt(title, chapterNo, body, projected) + "\n" + NovelPostWriteCheck.render(report),
        )
    }

    /**
     * 1094b：抢独占占位 + 查旧章。
     *
     * 三种结局都在这里分完：建不了目录／建不了占位 ⇒ [ToolOutcome.Failed]；抢不到独占 ⇒
     * [ToolOutcome.Rejected]（concurrent，一个字节不碰）；抢到了但旧章在 ⇒ [ToolOutcome.Rejected]
     * （exists，**并把占位释放掉**）。只有「抢到且无旧章」才返回 `outcome = null` 和一个 release。
     *
     * 为什么显式删占位而不是靠外面的 finally：exists 这条早退本来在 write 的 try 里、由 finally
     * 删；搬出来以后如果忘了删，残留的 `.novel-claim` 会让这一章**再也写不进去**（进程崩溃残留
     * 同类问题已在报告里如实记过）。所以这里逐条路径都清理干净。
     */
    private fun claimSource(source: File, mirror: File, chapterNo: Int): Claim {
        val claim = NovelPaths.claimFile(source)
        claim.parentFile?.mkdirs()
        if (claim.parentFile?.isDirectory != true) {
            return Claim(ToolOutcome.Failed("建不了正文目录（IO 错误）：${claim.parentFile?.path}"))
        }
        val claimed = try {
            claim.createNewFile()
        } catch (t: Throwable) {
            return Claim(ToolOutcome.Failed("建不了独占占位（IO 错误）：${claim.name}"))
        }
        if (!claimed) {
            return Claim(
                ToolOutcome.Rejected(
                    "concurrent: 第 ${NovelPaths.chapterName(chapterNo)} 正被另一路写入（独占占位已被占）；" +
                        // 1108：拒因尾巴带 GC 提示 —— 残留占位可以显式清，但**本路不自动删**。
                        "本路一个字节都不碰，等它结束再调。" + NovelPaths.CLAIM_GC_HINT,
                ),
            )
        }
        // 1108：抢到占位后立刻落 owner（pid／进程启动时刻／主机名）。
        // 写失败也**保留占位**（gc 用 mtime 兜底）—— 不因为写 owner 失败就自动删，删不删是 gc 的事。
        runCatching { NovelPaths.writeClaimOwner(claim) }
        // 查 exists 只在抢到独占之后做：此时不会再有第二路插进来，它只用来区分「旧章」。
        if (source.isFile || mirror.isFile) {
            runCatching { claim.delete() }
            return Claim(
                ToolOutcome.Rejected(
                    "exists: 第 ${NovelPaths.chapterName(chapterNo)} 已经有正文，本工具不覆盖" +
                        "（续写请新开一章：换 no 再调）",
                ),
            )
        }
        return Claim(null) { runCatching { claim.delete() } }
    }

    /** 抢独占的结局：`outcome != null` ⇒ 直接回给调用方；`null` ⇒ 已持占位，用完调 [release]。 */
    private class Claim(val outcome: ToolOutcome?, val release: () -> Unit = {})

    /**
     * 1094b：把「正文镜像 + 该章章纲镜像」两件投影收在一处。
     *
     * 为什么抽出来：`write` 的判定分支本来就多（六种结局），再带这两件投影就顶到 detekt 的
     * 圈复杂度硬墙（15）。抽出来只搬代码、不改语义——调用点仍在 `try { … } finally { claim.delete() }`
     * 之内，所以独占占位依旧持有到投影结束；返回值仍是「正文镜像是否投影成功」。
     */
    private fun projectAll(root: File, title: String, chapterNo: Int, source: File, mirror: File): Boolean {
        val projected = NovelPaths.project(source, mirror)
        // 章纲也镜像一次：这一章刚被门禁读过，让镜像与真源在这一章上保持一致。
        val outline = NovelPaths.sourceFile(root, title, NovelPaths.Asset.CHAPTER_OUTLINE, chapterNo)
        if (outline.isFile) {
            NovelPaths.project(
                outline,
                NovelPaths.mirrorFile(root, title, NovelPaths.Asset.CHAPTER_OUTLINE, chapterNo),
            )
        }
        return projected
    }

    /**
     * 1108：`novel_claim_gc` 的工具描述。CONFIRM、默认关（写类同 1076/1094 口径）。
     * 只扫正文目录下的点号占位；真源／镜像两侧都扫，绝不碰正文与章纲。
     */
    fun claimGcSpec(workspaceRoot: () -> File): ToolSpec = ToolSpec(
        name = "novel_claim_gc",
        description = "清理确认过期的 .novel-claim 残留占位（1108）：owner 进程已退出（或 pid 被复用）才删；" +
            "读不出 owner 时，按最后改动时间超过阈值算过期（默认 ${NovelPaths.DEFAULT_CLAIM_GC_MAX_AGE_MS} 毫秒" +
            "＝10 分钟；可用 max_age_ms 或系统属性 ${NovelPaths.CLAIM_GC_PROPERTY} 覆盖）。" +
            "owner 仍存活一律保留；不自动删，只在显式调用本工具时清理；幂等，重复调用零改动。" +
            "只扫正文目录下的占位，不碰正文和章纲；省略 book/no 即扫全部作品与全部章。",
        inputSchema = jsonObjectOf(
            "type" to "object",
            "properties" to jsonObjectOf(
                ARG_BOOK to jsonObjectOf(
                    "type" to "string",
                    "description" to "书名；省略＝扫全部作品的正文目录",
                ),
                ARG_NO to jsonObjectOf(
                    "type" to "integer",
                    "description" to "只清这一章（1–999）；省略＝全部章",
                ),
                ARG_GC_MAX_AGE_MS to jsonObjectOf(
                    "type" to "integer",
                    "description" to "无 owner 的占位超过多少毫秒算过期（默认 600000＝10 分钟）",
                ),
            ),
            "required" to jsonArrayOf(),
            "additionalProperties" to false,
        ),
        permission = ToolPermission.CONFIRM,
        timeoutMs = ToolTimeout.FILE_MS,
    ) { args -> gc(workspaceRoot(), args) }

    /**
     * 1108：显式 GC（幂等，只删确认过期）。
     *
     * - owner 存活 ⇒ 保留，哪怕 mtime 已经很旧（R4）；
     * - owner 已退出／pid 复用 ⇒ 删；
     * - 读不出 owner（跨主机／旧版空占位）⇒ 仅当 mtime 超过可配阈值才删；
     * - 第二次调用找不到已删占位 ⇒ 零改动；正文一个字节都不碰。
     */
    fun gc(root: File, args: JSONObject, nowMs: Long = Instant.now().toEpochMilli()): ToolOutcome {
        val explicit = if (args.has(ARG_GC_MAX_AGE_MS)) args.optLong(ARG_GC_MAX_AGE_MS, -1L) else null
        val maxAge = NovelPaths.claimGcMaxAgeMs(explicit)
        if (maxAge <= 0) return ToolOutcome.Rejected("max_age_ms 必须是正数毫秒（收到 $maxAge）")
        val book = args.optString(ARG_BOOK).trim()
        val no = if (args.has(ARG_NO)) args.optInt(ARG_NO, -1) else null
        if (no != null && no !in 1..999) return ToolOutcome.Rejected("章号必须在 1..999（收到 $no）")
        val claims = claimCandidates(root, book, no)
        val removed = mutableListOf<String>()
        var kept = 0
        for (claim in claims) {
            // 判、删两道都在显式 gc 内；写入口与补投影都不调本函数。
            val expired = NovelPaths.claimExpired(claim, maxAge, nowMs)
            if (expired && runCatching { claim.delete() }.getOrDefault(false)) {
                removed += claim.name
            } else {
                kept++
            }
        }
        val detail = if (removed.isEmpty()) "重复调用零改动。" else "已清理：${removed.joinToString("、")}；幂等可重调。"
        return ToolOutcome.Ok(
            "$GC_PREFIX 扫描 ${claims.size} 把占位，清理 ${removed.size} 把（只删确认过期：owner 进程已退出，" +
                "或无 owner 且超过 $maxAge 毫秒）；保留 $kept 把（owner 存活／时间未到）。" + detail,
        )
    }

    /** 只列点号占位；真源＋镜像两侧，按书名与可选章号收窄。 */
    private fun claimCandidates(root: File, book: String, no: Int?): List<File> {
        val roots = listOf(File(root, NovelPaths.SOURCE_ROOT), File(root, NovelPaths.MIRROR_ROOT))
        val books = if (book.isEmpty()) {
            roots.flatMap { r -> (r.listFiles { f -> f.isDirectory } ?: emptyArray()).map { it.name } }.distinct()
        } else listOf(book)
        val wanted = no?.let { ".${NovelPaths.chapterName(it)}.novel-claim" }
        return books.flatMap { b ->
            roots.flatMap { r ->
                val dir = File(File(r, b), NOVEL_BODY_DIR)
                (dir.listFiles { f ->
                    f.isFile && f.name.endsWith(".novel-claim") && (wanted == null || f.name == wanted)
                } ?: emptyArray()).toList()
            }
        }.distinctBy { it.absolutePath }
    }

    /** 回执：字数、落点、门禁结论、三条写前查的**实际状态**（没跑就写没跑）。 */
    private fun receipt(book: String, chapterNo: Int, body: String, projected: Boolean): String {
        val words = NovelProjectStore.wordCount(body)
        val checks = NovelChapterGate.preflight().joinToString("｜") { "${it.name}=${it.state}" }
        val projectNote = if (projected) {
            "镜像已同步：${NovelPaths.rel(book, NovelPaths.Asset.BODY, chapterNo, mirror = true)}"
        } else {
            "镜像**未**同步（投影失败：真源已落盘、镜像还是旧的；重调本工具会被 exists 拦，" +
                "改调 novel_chapter_reproject(no=$chapterNo) 补投影——只真源→镜像，幂等可重试）"
        }
        return buildString {
            append("已写入第 $chapterNo 章（${NovelPaths.chapterName(chapterNo)}）：")
            append(NovelPaths.rel(book, NovelPaths.Asset.BODY, chapterNo, mirror = false)).append('\n')
            append("字数：$words（非空白字符，与 novel_project 同口径）\n")
            append("门禁：canWrite=PASS（七字段齐）｜").append(checks).append('\n')
            append(projectNote).append('\n')
            append("写后段在真源＋镜像都写成功后跑（只读、只报不改）；未核项逐条列在下面，ABSENT 不算通过。")
        }
    }

    /** 落目标本体的三种结局（concurrent 与 IO 错误必须分开回给调用方）。 */
    private enum class Created { OK, EXISTS, IO_ERROR }

    /**
     * 原子写（唯一 tmp → 独占建目标 → 拷入；半截正文比不写更坏——口径同 `write_file`）。
     * 1094 ②：tmp 名走 [NovelPaths.uniqueTmp]（时间戳＋随机＋pid），两路不撞；
     * 1094 ①：目标本体 `createNewFile()`，失败只可能是别人先建走 ⇒ 不覆盖。
     */
    private fun atomicWrite(target: File, text: String): Created {
        val tmp = NovelPaths.uniqueTmp(target)
        return try {
            tmp.writeText(text, Charsets.UTF_8)
            if (!target.createNewFile()) return Created.EXISTS
            try {
                tmp.copyTo(target, overwrite = true)
            } catch (t: Throwable) {
                // 半截目标比不写更坏：回滚到「不存在」，下一次还能重试。
                runCatching { target.delete() }
                throw t
            }
            Created.OK
        } catch (t: Throwable) {
            Created.IO_ERROR
        } finally {
            runCatching { tmp.delete() }
        }
    }
}
