// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 依据：派工单第一千零九十二批（八查"写后段"实装）①②③④ ＋ 1088 `docs/小说校正流水线.md`。
//
// 这是什么
//   579 的八查分两段：写前（无章纲不动笔／七字段）与写后（正文写完之后才能查的一致性/格式）。
//   1076 只接了写前，回执里如实写「写后段 ABSENT」。本文件把写后段接上：**只读、只报、不改**。
//
// 三条硬纪律（每条都有测试咬住）
//   1. 查不了 ⇒ ABSENT / no-truth-source，**不许当通过**：结论在有未核项时是 INCOMPLETE，不是 PASS。
//   2. 只报不改：本文件只有读（isFile/readText），没有任何写/删/建目录调用
//      （源码门禁 ＋ L6 门2 写 API 白名单会抓）。
//   3. 默认不阻塞：gateMode 缺省 false；只有显式 true 且 HIT 时才把回执判成失败（文件不回滚）。
//
// 清单出处（条款号与 file:line）在 `docs/写后段-1092.md` §一；本文件的 [SPECS] 是同一张表的代码侧。
package com.example.zhengdao.baopu.agent

import org.json.JSONObject
import java.io.File

/** 写后段一项的状态（闭集：没有「跳过」这种含糊态）。 */
internal enum class PostWriteState {
    /** 在**声明的范围**内查过且没命中。 */
    PASS,

    /** 查到了问题（带段号与原文片段）。 */
    HIT,

    /** 有能力缺口，没查（写明缺什么）。 */
    ABSENT,

    /** 真源文件不存在（缺章纲／缺上一章／书未声明字数）。 */
    NO_TRUTH_SOURCE,
}

/** 清单的一项：条款号（579）＋仓内可核来源（file:line）。 */
internal data class PostWriteSpec(
    val id: String,
    val name: String,
    val clause: String,
    val source: String,
)

/** 一条结果行：七列（与 1088 §三 同构）＋状态与出处。 */
internal data class PostWriteRow(
    val id: String,
    val name: String,
    val state: PostWriteState,
    val layer: String,
    val type: String,
    val paragraph: Int,
    val evidence: String,
    val advice: String,
    val confidence: String,
)

/** 一次写后段的全部结果。 */
internal data class PostWriteReport(val chapter: Int, val rows: List<PostWriteRow>) {

    val hits: List<PostWriteRow> get() = rows.filter { it.state == PostWriteState.HIT }

    /** 未核（ABSENT 与 no-truth-source）——**它们不是通过**。 */
    val uncheckedRows: List<PostWriteRow>
        get() = rows.filter { it.state == PostWriteState.ABSENT || it.state == PostWriteState.NO_TRUTH_SOURCE }

    /** 三档结论：RED ＞ INCOMPLETE ＞ PASS。有未核项就绝不报 PASS。 */
    val verdict: String
        get() = when {
            hits.isNotEmpty() -> NovelPostWriteCheck.VERDICT_RED
            uncheckedRows.isNotEmpty() -> NovelPostWriteCheck.VERDICT_INCOMPLETE
            else -> NovelPostWriteCheck.VERDICT_PASS
        }

    fun row(id: String): PostWriteRow? = rows.firstOrNull { it.id == id }
}

/**
 * 579 八查的**写后段**（只读判定，零副作用）。
 *
 * 会真跑的八项：人称／章纲结构／章纲内容／上一章衔接／衔接语义／字数／禁词／标点。
 * 其余六项（伏笔／信息隔离／空间／比例／声线／AI 味）缺台账与规则表 ⇒ 固定 ABSENT，
 * 照实出现在报告里——省略会让人以为八查齐了。
 */
internal object NovelPostWriteCheck {

    const val VERDICT_PASS = "PASS"
    const val VERDICT_RED = "RED"
    const val VERDICT_INCOMPLETE = "INCOMPLETE"

    /** 字数区间（本单参数，写死）：目标字的 60%–140%。 */
    const val WORD_LOW_PCT = 60
    const val WORD_HIGH_PCT = 140

    /** 人称混用阈值：叙述层两侧各 ≥ 3 处才算混用（单句「我心想」不判）。 */
    const val PERSON_MIX_MIN = 3

    /** 类型闭集（沿用 1088 的码；本单只新增 WORDCOUNT／CONTINUITY／BANNED-WORD 三格，不许自由填）。 */
    val TYPE_SET = setOf("STYLE-PERSON", "OUTLINE-MISSING", "CONTINUITY", "WORDCOUNT", "BANNED-WORD", "PUNCT")

    /** 清单（与 `docs/写后段-1092.md` §一 同一张表；测试逐条核 clause 与 source 指得到）。 */
    val SPECS: List<PostWriteSpec> = listOf(
        PostWriteSpec("PERSON", "章内人称一致", "579:13 §一④ 一致性", "docs/小说校正流水线.md:57"),
        PostWriteSpec(
            "OUTLINE_STRUCT", "章纲对齐·结构", "579:12 §一③ 无章纲不动笔",
            "src/main/java/com/example/zhengdao/baopu/agent/tools/NovelChapterGate.kt:89",
        ),
        PostWriteSpec("OUTLINE_CONTENT", "章纲对齐·内容", "579:61 补·章账本反查", "docs/大纲落点.md:95"),
        PostWriteSpec("PREV", "与上一章衔接", "579:13 §一④ 钩子承接", "docs/小说校正流水线.md:55"),
        PostWriteSpec("PREV_SEMANTIC", "与上一章衔接·语义", "579:13 §一④ ＋ 579:61", "docs/小说校正流水线.md:34"),
        PostWriteSpec(
            "WORDCOUNT", "字数区间", "579:9 §一① 章账本·每章字数",
            "src/main/java/com/example/zhengdao/baopu/agent/tools/NovelProjectTool.kt:92",
        ),
        PostWriteSpec("BANNED", "禁词命中（三类）", "579:13 §一④ 一致性", "docs/词表-档位与禁用.md:208"),
        PostWriteSpec("PUNCT", "标点格式", "579:13 §一④ 格式", "docs/小说校正流水线.md:62"),
        PostWriteSpec("FORESHADOW", "伏笔超期", "579:29 §三⑤", "579:29"),
        PostWriteSpec("ISOLATION", "信息隔离", "579:30 §三⑥", "579:30"),
        PostWriteSpec("SPACE", "空间查", "579:53 补·空间查", "579:53"),
        PostWriteSpec("SCALE", "比例查", "579:55 补·比例查", "579:55"),
        PostWriteSpec("VOICE", "声线查", "579:57 补·声线查", "579:57"),
        PostWriteSpec("AI_TONE", "AI 味", "579:13 §一④ AI 味", "579:13"),
    )

    /** 1057 三类禁词（逐条引 `docs/词表-档位与禁用.md` 行号；表空 ⇒ 该项 ABSENT，不许当通过）。 */
    private data class BannedClass(
        val id: String,
        val name: String,
        val citation: String,
        val why: String,
        val advice: String,
        val patterns: List<Regex>,
    )

    private val BANNED: List<BannedClass> = listOf(
        BannedClass(
            "MED", "① 医学/诊断词", "docs/词表-档位与禁用.md:208",
            "会把「判定」变成「诊断」",
            "只写档位与事实（如「不可取／需外部干预」），不给病名与建议",
            listOf(Regex("就诊|就医|医院|医生|科室|用药|需治疗|有炎症|症状|疾病|诊断|创伤反应|PTSD")),
        ),
        BannedClass(
            "STEREOTYPE", "② 刻板推断词", "docs/词表-档位与禁用.md:210",
            "相关不成立，且把档位偷换成人格/能力评价",
            "各维各自给档，不跨维推断",
            listOf(
                Regex("体毛[^。，]{0,6}(浓|密)[^。，]{0,8}(强|能力|厉害)"),
                Regex("尺寸[^。，]{0,6}大[^。，]{0,8}(能力|强)"),
                Regex("害羞[^。，]{0,6}顺从"),
                Regex("看起来就很会|一看就不是第一次"),
            ),
        ),
        BannedClass(
            "PSEUDO_PRECISION", "③ 无据精读", "docs/词表-档位与禁用.md:212",
            "假精确：只有档，没有测量",
            "改成档位句（长度档=长／量档=微／时段=短）",
            listOf(Regex("\\d+(?:\\.\\d+)?\\s*(?:厘米|毫米|毫升|秒|℃|%)")),
        ),
    )

    private val QUOTED = Regex("[「『“\"'][^」』”\"']*[」』”\"']")
    private val FIRST_PERSON = Regex("我们|咱们|俺|我")
    private val THIRD_PERSON = Regex("他们|她们|他|她")

    /** 重复标点闭集（1088 `PUNCT` 的 `。。`／`，，` ＋ 同类；`……` 是合法省略号，不在此列）。 */
    private val PUNCT_DUP = listOf("。。", "，，", "；；", "：：", "、、", "！！", "？？", "..", ",,")

    /**
     * 跑一遍写后段（纯读）。
     *
     * @param mirrorProjected 镜像是否投影成功；false ⇒ 整段不跑，给一行 ABSENT（不拿内存里的 body 冒充两处都写好）。
     */
    fun run(root: File, book: String, chapterNo: Int, body: String, mirrorProjected: Boolean = true): PostWriteReport {
        if (!mirrorProjected) {
            return PostWriteReport(
                chapterNo,
                listOf(
                    PostWriteRow(
                        "MIRROR", "写后段整体", PostWriteState.ABSENT, "-", "-", 0,
                        "写后段未跑：真源已落盘、镜像投影失败（两处没都写好，不跑体检）",
                        "先修镜像投影（重调本工具会被 exists 拦，请手工复制或用导出）", "-",
                    ),
                ),
            )
        }
        val rows = mutableListOf<PostWriteRow>()
        rows += person(body)
        rows += outlineStruct(root, book, chapterNo)
        rows += outlineContent()
        rows += prev(root, book, chapterNo, body)
        rows += prevSemantic()
        rows += wordRange(root, book, body)
        rows += banned(body)
        rows += punct(body)
        rows += absentGroup()
        return PostWriteReport(chapterNo, rows)
    }

    // ── 1. 章内人称一致（叙述层；剥引号内台词） ─────────────────────────────

    private fun person(body: String): PostWriteRow {
        val narration = lines(body).joinToString("\n") { QUOTED.replace(it, "") }
        val first = FIRST_PERSON.findAll(narration).count()
        val third = THIRD_PERSON.findAll(narration).count()
        val mixed = first >= PERSON_MIX_MIN && third >= PERSON_MIX_MIN
        val scope = "；与检查规则 ACTIVE 人称比对那半 ABSENT（规则表未落地，1088 §五）"
        if (mixed) {
            return PostWriteRow(
                "PERSON", "章内人称一致", PostWriteState.HIT, "L3", "STYLE-PERSON", 0,
                "叙述层人称混用：第一人称 $first 处、第三人称 $third 处（已剥引号内台词；两侧各 ≥$PERSON_MIX_MIN 才判）",
                "统一叙述人称：删掉另一套，或把该段改成台词/引文", "中",
            )
        }
        return PostWriteRow(
            "PERSON", "章内人称一致", PostWriteState.PASS, "L3", "STYLE-PERSON", 0,
            "叙述层未见混用（第一人称 $first 处、第三人称 $third 处）$scope", "—", "高",
        )
    }

    // ── 2. 章纲对齐·结构（与 1076 门禁同一 parse，不改判据） ────────────────

    private fun outlineStruct(root: File, book: String, chapterNo: Int): PostWriteRow {
        val file = NovelPaths.sourceFile(root, book, NovelPaths.Asset.CHAPTER_OUTLINE, chapterNo)
        if (!file.isFile) {
            return PostWriteRow(
                "OUTLINE_STRUCT", "章纲对齐·结构", PostWriteState.NO_TRUTH_SOURCE, "L4", "OUTLINE-MISSING", 0,
                "缺真源：${NovelPaths.rel(book, NovelPaths.Asset.CHAPTER_OUTLINE, chapterNo, mirror = false)} 不存在",
                "先补章纲（无章纲不动笔，579 §一③）", "-",
            )
        }
        val md = runCatching { file.readText() }.getOrNull()
            ?: return PostWriteRow(
                "OUTLINE_STRUCT", "章纲对齐·结构", PostWriteState.NO_TRUTH_SOURCE, "L4", "OUTLINE-MISSING", 0,
                "章纲读不了（IO 错误）：${file.name}", "检查文件权限后重跑", "-",
            )
        val fields = NovelChapterGate.parseBlocks(md)
        val missing = NovelChapterGate.REQUIRED_FIELDS.filter { fields[it].isNullOrBlank() }
        if (missing.isNotEmpty()) {
            return PostWriteRow(
                "OUTLINE_STRUCT", "章纲对齐·结构", PostWriteState.HIT, "L4", "OUTLINE-MISSING", 0,
                "章纲缺字段：${missing.joinToString("、")}（空块也算缺）",
                "补齐这 ${missing.size} 块再复查", "高",
            )
        }
        return PostWriteRow(
            "OUTLINE_STRUCT", "章纲对齐·结构", PostWriteState.PASS, "L4", "OUTLINE-MISSING", 0,
            "七字段齐（${NovelChapterGate.REQUIRED_FIELDS.size} 块，与写前门禁同一 parse）", "—", "高",
        )
    }

    // ── 3. 章纲对齐·内容（要 id 台账 ⇒ 固定 ABSENT） ────────────────────────

    private fun outlineContent(): PostWriteRow = PostWriteRow(
        "OUTLINE_CONTENT", "章纲对齐·内容", PostWriteState.ABSENT, "L4", "OUTLINE-MISSING", 0,
        "正文是否真写到章纲的 目标／冲突／结果：要 id 台账（1012/931/1042 未接线）＋语义比对，本单不猜、不假装核过",
        "台账接线后改为逐字段反查（579:61）", "-",
    )

    // ── 4. 与上一章衔接（只核复制粘贴与空首段；语义另立 ABSENT） ────────────

    private fun prev(root: File, book: String, chapterNo: Int, body: String): PostWriteRow {
        if (chapterNo <= 1) {
            return PostWriteRow(
                "PREV", "与上一章衔接", PostWriteState.NO_TRUTH_SOURCE, "L2", "CONTINUITY", 0,
                "第一章没有上一章，衔接无从核（这不是通过）", "无", "-",
            )
        }
        val source = NovelPaths.sourceFile(root, book, NovelPaths.Asset.BODY, chapterNo - 1)
        val mirror = NovelPaths.mirrorFile(root, book, NovelPaths.Asset.BODY, chapterNo - 1)
        val file = when {
            source.isFile -> source
            mirror.isFile -> mirror
            else -> return PostWriteRow(
                "PREV", "与上一章衔接", PostWriteState.NO_TRUTH_SOURCE, "L2", "CONTINUITY", 0,
                "缺真源：上一章 ${NovelPaths.chapterName(chapterNo - 1)} 不存在（真源与镜像都没有）",
                "补上一章，或确认是不是跳号写", "-",
            )
        }
        val prevText = runCatching { file.readText() }.getOrNull()
            ?: return PostWriteRow(
                "PREV", "与上一章衔接", PostWriteState.NO_TRUTH_SOURCE, "L2", "CONTINUITY", 0,
                "上一章读不了（IO 错误）：${file.name}", "检查文件权限后重跑", "-",
            )
        val prevParagraphs = lines(prevText)
        val curParagraphs = lines(body)
        if (prevParagraphs.isEmpty()) {
            return PostWriteRow(
                "PREV", "与上一章衔接", PostWriteState.NO_TRUTH_SOURCE, "L2", "CONTINUITY", 0,
                "上一章是空文件，没有可比的末段（这不是通过）", "核对上一章是否写漏", "-",
            )
        }
        val last = normalize(prevParagraphs.last())
        val first = normalize(curParagraphs.firstOrNull().orEmpty())
        if (last.isNotEmpty() && last == first) {
            return PostWriteRow(
                "PREV", "与上一章衔接", PostWriteState.HIT, "L2", "CONTINUITY", 1,
                "本章首段与上一章末段逐字相同（像复制粘贴，不像续写）：「${curParagraphs.first().take(30)}」",
                "重写本章开头：接住上一章的钩子，不要复读", "中",
            )
        }
        return PostWriteRow(
            "PREV", "与上一章衔接", PostWriteState.PASS, "L2", "CONTINUITY", 0,
            "本章首段与上一章末段不同（只核复制粘贴与空首段；语义承接另立 PREV_SEMANTIC=ABSENT）",
            "—", "中",
        )
    }

    private fun prevSemantic(): PostWriteRow = PostWriteRow(
        "PREV_SEMANTIC", "与上一章衔接·语义", PostWriteState.ABSENT, "L2", "CONTINUITY", 0,
        "钩子是否真接上、伏笔是否续上：要章账本（579 §一①，未落地）",
        "章账本落地后按上一章末条钩子与本章首段比对", "-",
    )

    // ── 5. 字数区间（真源 book.json.chapterTargetWords） ────────────────────

    private fun wordRange(root: File, book: String, body: String): PostWriteRow {
        val metaFile = File(NovelPaths.mirrorDir(root, book), NOVEL_META_FILE)
        val name = "字数区间"
        if (!metaFile.isFile) {
            return PostWriteRow(
                "WORDCOUNT", name, PostWriteState.NO_TRUTH_SOURCE, "-", "WORDCOUNT", 0,
                "缺真源：$NOVEL_META_FILE 不存在，字数区间无从核（这不是通过）", "补 $NOVEL_META_FILE", "-",
            )
        }
        val obj = runCatching { JSONObject(metaFile.readText()) }.getOrNull()
            ?: return PostWriteRow(
                "WORDCOUNT", name, PostWriteState.NO_TRUTH_SOURCE, "-", "WORDCOUNT", 0,
                "$NOVEL_META_FILE 不是合法 JSON，读不出 chapterTargetWords", "修好 $NOVEL_META_FILE", "-",
            )
        if (!obj.has("chapterTargetWords")) {
            return PostWriteRow(
                "WORDCOUNT", name, PostWriteState.NO_TRUTH_SOURCE, "-", "WORDCOUNT", 0,
                "书未声明 chapterTargetWords：字数区间没有真源（默认 3000 是解析兜底，不是作者定的）",
                "在 $NOVEL_META_FILE 里写 chapterTargetWords", "-",
            )
        }
        val target = obj.optInt("chapterTargetWords", 0).coerceIn(100, 100_000)
        val low = target * WORD_LOW_PCT / 100
        val high = target * WORD_HIGH_PCT / 100
        val words = NovelProjectStore.wordCount(body)
        if (words < low || words > high) {
            return PostWriteRow(
                "WORDCOUNT", name, PostWriteState.HIT, "-", "WORDCOUNT", 0,
                "字数 $words，目标 $target，允许区间 [$low, $high]（±$WORD_LOW_PCT%／+${WORD_HIGH_PCT - 100}%）",
                "按目标删/补到区间内；若目标本身不对，改 book.json 的 chapterTargetWords", "高",
            )
        }
        return PostWriteRow(
            "WORDCOUNT", name, PostWriteState.PASS, "-", "WORDCOUNT", 0,
            "字数 $words 在 [$low, $high]（目标 $target）", "—", "高",
        )
    }

    // ── 6. 禁词（1057 三类，每类一行） ───────────────────────────────────

    private fun banned(body: String): List<PostWriteRow> {
        if (BANNED.isEmpty()) {
            return listOf(
                PostWriteRow(
                    "BANNED", "禁词命中（三类）", PostWriteState.ABSENT, "L5", "BANNED-WORD", 0,
                    "禁词表为空：没有可核的词表（这不是通过）", "把 1057 三类词表填进 BANNED", "-",
                ),
            )
        }
        val paragraphs = lines(body)
        val rows = mutableListOf<PostWriteRow>()
        for (cls in BANNED) {
            var hitWord: String? = null
            var hitParagraph = 0
            var total = 0
            for ((index, line) in paragraphs.withIndex()) {
                for (pattern in cls.patterns) {
                    val found = pattern.find(line) ?: continue
                    total++
                    if (hitWord == null) {
                        hitWord = found.value
                        hitParagraph = index + 1
                    }
                }
            }
            val word = hitWord
            rows += if (word == null) {
                PostWriteRow(
                    "BANNED_${cls.id}", "禁词·${cls.name}", PostWriteState.PASS, "L5", "BANNED-WORD", 0,
                    "未命中（${cls.citation}，${cls.patterns.size} 条模式）", "—", "高",
                )
            } else {
                PostWriteRow(
                    "BANNED_${cls.id}", "禁词·${cls.name}", PostWriteState.HIT, "L5", "BANNED-WORD", hitParagraph,
                    "命中「$word」×$total：${cls.name}（${cls.citation}；为什么禁：${cls.why}）",
                    cls.advice, "高",
                )
            }
        }
        return rows
    }

    // ── 7. 标点格式（重复标点闭集） ────────────────────────────────────────

    private fun punct(body: String): PostWriteRow {
        val paragraphs = lines(body)
        for ((index, line) in paragraphs.withIndex()) {
            val bad = PUNCT_DUP.firstOrNull { line.contains(it) } ?: continue
            return PostWriteRow(
                "PUNCT", "标点格式", PostWriteState.HIT, "L5", "PUNCT", index + 1,
                "重复标点「$bad」：「${snippet(line, bad)}」",
                "删掉重复的那个标点（省略号用「……」）", "高",
            )
        }
        return PostWriteRow(
            "PUNCT", "标点格式", PostWriteState.PASS, "L5", "PUNCT", 0,
            "未见重复标点（闭集：${PUNCT_DUP.joinToString("／")}）", "—", "高",
        )
    }

    // ── 8. 缺台账/规则表的六项：固定 ABSENT（写出来，不许省略） ─────────────

    private fun absentGroup(): List<PostWriteRow> = listOf(
        absent("FORESHADOW", "伏笔超期", "579:29", "要章账本（每章伏笔增量未落地），查不了"),
        absent("ISOLATION", "信息隔离", "579:30", "要人物画廊 id 表（1064 未落地），查不了"),
        absent("SPACE", "空间查", "579:53", "要 1012 场景台账（roomId+layoutVersion 未接线），查不了"),
        absent("SCALE", "比例查", "579:55", "要 995＋1013 派生值（未接线），查不了"),
        absent("VOICE", "声线查", "579:57", "要 1015 声线卡（未接线），查不了"),
        absent("AI_TONE", "AI 味", "579:13", "没有词表真源（1057 只做三类质量词，不做 AI 味），查不了"),
    )

    private fun absent(id: String, name: String, citation: String, why: String): PostWriteRow = PostWriteRow(
        id, name, PostWriteState.ABSENT, "-", "-", 0,
        "ABSENT（$why）——出处 $citation", "台账/规则表落地后改为真查", "-",
    )

    // ── 回执渲染（七列；未核逐条列出） ─────────────────────────────────────

    fun render(report: PostWriteReport): String = buildString {
        append("写后段（只报不改）：结论 ").append(report.verdict)
        append("｜HIT ").append(report.hits.size)
        append("｜未核 ").append(report.uncheckedRows.size).append('\n')
        if (report.hits.isEmpty()) {
            append("本次 0 条 HIT。\n")
        } else {
            append("| 章节 | 段号 | 层 | 类型 | 证据 | 建议 | 置信度 |\n")
            append("|---|---|---|---|---|---|---|\n")
            for (row in report.hits) {
                append("| 第").append(report.chapter).append("章 | ")
                append(if (row.paragraph > 0) row.paragraph.toString() else "-").append(" | ")
                append(row.layer).append(" | ").append(row.type).append(" | ")
                append(row.evidence.replace('|', '/')).append(" | ")
                append(row.advice.replace('|', '/')).append(" | ")
                append(row.confidence).append(" |\n")
            }
        }
        if (report.uncheckedRows.isNotEmpty()) {
            append("未核（ABSENT 不算通过）：")
            append(
                report.uncheckedRows.joinToString("；") {
                    "${it.name}=${if (it.state == PostWriteState.NO_TRUTH_SOURCE) "no-truth-source" else "ABSENT"}"
                },
            )
            append('\n')
        }
    }

    // ── 小工具（纯函数） ─────────────────────────────────────────────────

    /** 章内段：非空行（与 1088「章内段落序号」同口径；中文小说一行一段）。 */
    private fun lines(text: String): List<String> =
        text.lines().map { it.trim() }.filter { it.isNotEmpty() }

    private fun normalize(text: String): String = text.filter { !it.isWhitespace() }

    /** 命中片段：取标点前后各 12 字，方便人眼定位。 */
    private fun snippet(line: String, token: String): String {
        val at = line.indexOf(token)
        val from = (at - 12).coerceAtLeast(0)
        val to = (at + token.length + 12).coerceAtMost(line.length)
        return line.substring(from, to)
    }
}
