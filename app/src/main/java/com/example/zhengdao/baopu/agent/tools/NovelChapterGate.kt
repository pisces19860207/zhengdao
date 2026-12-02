// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 依据：派工单第一千零七十六批 ①「写前强制过 579 门禁」＋ 1063 `docs/大纲落点.md` §三伪代码。
//
// 这是什么
//   579 的「无章纲不动笔」在仓里**没有实装**（`app/src/main` 全量 grep `无章纲`＝0 命中，
//   1064 交付也这么登记）。1076 把这条落成一个**只读判定**：`NovelChapterGate.canWrite`
//   —— 不改 579 的判据、不改 1063 的字段闭集，只把它们的接口实现出来给写正文那一处调用。
//
// 判据（照 1063 §三 一字不改，只把 `作品/` 补成 `作品/<书名>/`，见 NovelPaths 头注）
//   缺章纲                  ⇒ BLOCK（文案含「无章纲不动笔」原句）
//   七字段缺／空块          ⇒ BLOCK
//   全过                    ⇒ PASS
//
// 两处**不装**（这是本文件最要紧的两句）
//   1. `id 解析不到 ⇒ ABSENT`（1063 第 108–110 行）依赖 id 台账（1012/931/1042），
//      这些台账未落地 ⇒ 本文件**逐条报「未核」**，既不假装核过、也不假装拒过。
//   2. 579 的八查里，「一致性／AI 味／空间／比例／声线」要读**正文**，写前根本跑不了；
//      「伏笔超期／钩子承接／信息隔离」要台账与上一章正文，现在也没真源。
//      ⇒ [PREFLIGHT] 把三条**逐条列出来并写清为什么没跑**，回执原样带出；
//      本工具不声称「写前跑完八查」——把跑不了的写成能跑，就是给门禁装一个假绿灯。
package com.example.zhengdao.baopu.agent

import java.io.File

/** 写前一查的状态（回执里原样给人看；只有 PASS／ABSENT 两种，没有第三种）。 */
internal data class GateCheck(val name: String, val state: String)

internal object NovelChapterGate {

    /** 七字段闭集（逐字，1063 §1.1）。 */
    val REQUIRED_FIELDS = listOf("地点", "在场", "道具", "时间锚", "目标", "冲突", "结果")

    /** 判定结果：只有「过」与「拦」两种（1063 的 ABSENT 归到「未核」里如实报，不另造一种放行）。 */
    sealed class Verdict {
        /** @param warnings 过了但没核的项（例如 id 台账未接线）——必须原样带进回执。 */
        data class Pass(val warnings: List<String>) : Verdict()

        /** 拦下：文案直接当 `ToolOutcome.Rejected` 的理由（含「无章纲不动笔」原句或字段缺清单）。 */
        data class Block(val reason: String) : Verdict()
    }

    /**
     * 579 八查里**写前**本该跑、但现在没有真源的三条（逐条写明原因，不许合并成一句「略」）。
     *
     * 万一哪天 1012 落地，就把对应那一条换成真查——换的时候必须同时改这张表与报告，
     * 不许让它长期停在「ABSENT」却对外说门禁齐。
     */
    fun preflight(): List<GateCheck> = listOf(
        GateCheck("伏笔超期", "ABSENT（台账未接线：1012 场景台账／章账本未落地，写前查不了）"),
        GateCheck("钩子承接", "ABSENT（要读上一章正文，属 579 §一④ 写后段；写前只核章纲七字段）"),
        GateCheck("信息隔离", "ABSENT（要人物画廊 id 表：1064 未落地，写前查不了）"),
    )

    /**
     * 章纲 md ⇒ 七字段块。块头是 `## 名称`（逐字闭集），块体到下一个 `## ` 行或文末。
     *
     * 为什么不用 1063 §1.1 那条正则原样：它写成 `^## 名称$ \n`，对 CRLF 文件（本仓工作树
     * 就是 CRLF）匹配不上 ⇒ 章纲明明齐却判缺。这里改成按行扫，两种换行都认。
     * `## 卷`／`## 章`／`## 场` 是层级块，不是字段块 ⇒ 遇到就把「当前块」关掉（其内容不进字段）。
     */
    fun parseBlocks(md: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        var current: String? = null
        val body = StringBuilder()
        fun flush() {
            val name = current
            if (name != null) out[name] = body.toString().trim()
            body.setLength(0)
        }
        for (raw in md.lineSequence()) {
            val line = raw.trimEnd('\r')
            if (line.startsWith("## ")) {
                flush()
                val name = line.removePrefix("## ").trim()
                current = if (name in REQUIRED_FIELDS) name else null
            } else if (current != null) {
                body.append(line).append('\n')
            }
        }
        flush()
        return out
    }

    /**
     * 579 门禁本体（只读、零副作用）。**必须在任何写盘动作之前调用**——
     * 顺序错等于没门禁：写在之后那叫「事后总结」（1076 裁定记录原话，变异 V1 专抓这条）。
     */
    fun canWrite(root: File, book: String, chapterNo: Int): Verdict {
        if (chapterNo !in 1..999) return Verdict.Block("章号必须在 1..999（三位章号）：收到 $chapterNo")
        val source = NovelPaths.sourceFile(root, book, NovelPaths.Asset.CHAPTER_OUTLINE, chapterNo)
        if (!source.isFile) {
            val mirror = NovelPaths.mirrorFile(root, book, NovelPaths.Asset.CHAPTER_OUTLINE, chapterNo)
            val drift = if (mirror.isFile) {
                "；镜像 ${NovelPaths.rel(book, NovelPaths.Asset.CHAPTER_OUTLINE, chapterNo, mirror = true)} 里有一份，" +
                    "但镜像是投影、不算章纲 —— 先把章纲写到真源"
            } else {
                ""
            }
            return Verdict.Block(
                "无章纲不动笔：缺 ${NovelPaths.rel(book, NovelPaths.Asset.CHAPTER_OUTLINE, chapterNo, mirror = false)}$drift",
            )
        }
        val md = runCatching { source.readText() }
            .getOrElse { return Verdict.Block("章纲读不了（${it.javaClass.simpleName}）：${source.name}") }
        val fields = parseBlocks(md)
        val missing = REQUIRED_FIELDS.filter { fields[it].isNullOrBlank() }
        if (missing.isNotEmpty()) {
            return Verdict.Block(
                "章纲字段缺：${missing.joinToString("、")}（七字段里有 ${missing.size} 个没写；空块也算缺）",
            )
        }
        // 1063 §三 的 id 解析：台账未接线 ⇒ 只能如实报「未核」，不能报「解析过」。
        val refs = listOf("地点", "在场", "道具", "时间锚").sumOf { countRefs(fields[it].orEmpty()) }
        val warnings = if (refs == 0) {
            listOf("id 解析：这四个引用块里一个 id 都没有（$refs 条）——章纲是指针，请只写 id")
        } else {
            listOf("id 解析：$refs 条引用**未核**（1012/931/1042 id 台账未接线；不猜 id，也不假装核过）")
        }
        return Verdict.Pass(warnings)
    }

    /** 引用块里的 `xxxId:` 条数（只数形如 `charId: char-0931-01` 的指针，不解析语义）。 */
    private fun countRefs(block: String): Int =
        Regex("(?m)^\\s*[A-Za-z]*[Ii]ds?\\s*[:：]").findAll(block).count()
}
