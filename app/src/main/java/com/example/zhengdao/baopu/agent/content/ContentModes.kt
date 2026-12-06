// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千一百六十四批 · 模式分档到内容侧（判定层）：
// 990 的 WorkMode 只有两档且只管 AnswerGate 松紧；本文件在**不改 990 判定**的前提下，
// 把「这一轮按哪档内容说话」单独判一次：三档 CREATE／WORK／TOOL。
//
// 优先级（派工单）：990 三档照旧最高（会话设置 > 卡片声明 > 默认 WORK），
// 990 没数时才轮到 harness 侧补充信号：工具命名空间 > 文本特征 > 工作区路径；
// 四档全没数 ⇒ WORK（从严，不许猜创作）。会话设置 WORK 时哪怕满屏 novel_* 也不翻 CREATE。
//
// 本文件零 Android/IO/时钟：纯函数，JVM 直测。顶层声明全 internal（硬规七）。
package com.example.zhengdao.baopu.agent.content

import com.example.zhengdao.baopu.agent.ModeSource
import com.example.zhengdao.baopu.agent.ModeVerdict
import com.example.zhengdao.baopu.agent.WorkMode

/** 内容侧三档（与 990 的两档**不是同一个枚举**：990 只决定答案闸松紧，这里决定给模型看什么）。 */
internal enum class ContentMode(val wire: String, val cn: String) {
    CREATE("create", "创作档"),
    WORK("work", "工作档"),
    TOOL("tool", "工具档"),
    ;

    companion object {
        fun ofWire(wire: String): ContentMode? = entries.firstOrNull { it.wire == wire }
    }
}

/** 模式来源（枚举序＝优先级；名字直接进 [ModeLine] 那一行）。 */
internal enum class ContentSource(val cn: String) {
    SESSION_SETTING("会话设置"),
    CARD_DECLARATION("卡片声明"),
    TOOL_NAMESPACE("工具命名空间"),
    TEXT_FEATURE("文本特征"),

    /** 1188 ②：一句里 CREATE 与 TOOL 同时出现 ⇒ 不猜，回退 WORK，回执点名「文本多意图」。 */
    TEXT_MIXED("文本多意图"),
    WORKSPACE_PATH("工作区路径"),
    DEFAULT_WORK("默认 WORK"),
    ;
}

/** harness 侧能拿到的三路补充信号（都不读盘、不读时钟）。 */
internal data class ContentSignals(
    val toolNames: List<String> = emptyList(),
    val text: String? = null,
    val workspacePath: String? = null,
)

/** 一次内容档判定：档位 + 来源（来源必须给人看，缺判时一眼能分）。 */
internal data class ContentDecision(val mode: ContentMode, val source: ContentSource)

/**
 * 判定本体。990 的 [ModeVerdict] 只读不写——Present 时把 WorkMode 映射成内容档，
 * Absent 时才依次看工具命名空间、文本、工作区路径，全缺落 WORK。
 */
internal object ContentModeResolver {

    private val CREATE_TOOL_PREFIX = "novel_"
    private val READ_TOOL_PREFIXES = listOf("sheet_", "query_")
    private val CREATE_TEXT = listOf("写小说", "续写", "角色卡", "微头条")
    private val TOOL_TEXT = listOf("查表", "列清单", "看表格")
    private val ON_DEMAND_MARKS = listOf("按设定", "带设定", "注入设定", "校准注入")
    private val CREATE_PATH = listOf("novel", "小说")
    private val TOOL_PATH = listOf("sheet", "表格", "query")

    /** 1188 ① 否定前缀：紧贴关键词左侧出现 ⇒ 该词不计分（只在现有规则上加，不扩关键词表）。 */
    private val NEGATION_PREFIXES = listOf("不用", "先不", "暂不", "不", "别")

    fun resolve(verdict: ModeVerdict, signals: ContentSignals): ContentDecision {
        if (verdict is ModeVerdict.Present) return from990(verdict)
        val byTool = fromTools(signals.toolNames)
        if (byTool != null) return byTool
        val byText = fromText(signals.text)
        if (byText != null) return byText
        val byPath = fromPath(signals.workspacePath)
        if (byPath != null) return byPath
        return ContentDecision(ContentMode.WORK, ContentSource.DEFAULT_WORK)
    }

    /** CREATE 按需注入的「需」：用户明说才给，否则不给（R3）。 */
    fun wantsInjection(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        return ON_DEMAND_MARKS.any { text.contains(it) }
    }

    private fun from990(verdict: ModeVerdict.Present): ContentDecision {
        val mode = when (verdict.mode) {
            WorkMode.WORK -> ContentMode.WORK
            WorkMode.CREATE -> ContentMode.CREATE
        }
        val source = when (verdict.source) {
            ModeSource.SESSION_SETTING -> ContentSource.SESSION_SETTING
            ModeSource.CARD_DECLARATION -> ContentSource.CARD_DECLARATION
        }
        return ContentDecision(mode, source)
    }

    /** 只读优先：sheet_/query_ 与 novel_ 同时出现时取 TOOL，不猜创作。 */
    private fun fromTools(names: List<String>): ContentDecision? {
        if (names.isEmpty()) return null
        val lower = names.map { it.lowercase() }
        if (lower.any { name -> READ_TOOL_PREFIXES.any { prefix -> name.startsWith(prefix) } }) {
            return ContentDecision(ContentMode.TOOL, ContentSource.TOOL_NAMESPACE)
        }
        if (lower.any { it.startsWith(CREATE_TOOL_PREFIX) }) {
            return ContentDecision(ContentMode.CREATE, ContentSource.TOOL_NAMESPACE)
        }
        return null
    }

    /**
     * 文本里命中的每个词 + 是否被否定前缀压住（1188 ①）。
     *
     * 词还是 [CREATE_TEXT] / [TOOL_TEXT] 那些，不新增关键词表；这里只回答「这次命中算不算数」。
     */
    fun textHits(text: String?): List<TextHit> {
        if (text.isNullOrBlank()) return emptyList()
        return (CREATE_TEXT + TOOL_TEXT).flatMap { word ->
            occurrences(text, word).map { at -> TextHit(word, negated = isNegated(text, at)) }
        }
    }

    /** 一次文本命中：被否定的词不计分（negated 标记只给回执与判据看）。 */
    data class TextHit(val word: String, val negated: Boolean)

    private fun occurrences(text: String, word: String): List<Int> {
        val out = mutableListOf<Int>()
        var from = 0
        while (true) {
            val at = text.indexOf(word, from)
            if (at < 0) break
            out += at
            from = at + word.length
        }
        return out
    }

    private fun isNegated(text: String, at: Int): Boolean {
        val left = text.substring(maxOf(0, at - 2), at)
        return NEGATION_PREFIXES.any { left.endsWith(it) }
    }

    /**
     * 文本只作辅助（1188 三条）：
     * ① 被否定前缀压住的词不计分；② CREATE 与 TOOL 同时出现 ⇒ 不猜，回退 WORK；
     * ③ 会话设置／卡片声明／工具命名空间已在 [resolve] 前两级返回，文本排在它们之后。
     */
    private fun fromText(text: String?): ContentDecision? {
        if (text.isNullOrBlank()) return null
        val hits = textHits(text).filterNot { it.negated }
        if (hits.isEmpty()) return null
        val create = hits.any { it.word in CREATE_TEXT }
        val tool = hits.any { it.word in TOOL_TEXT }
        return when {
            create && tool -> ContentDecision(ContentMode.WORK, ContentSource.TEXT_MIXED)
            create -> ContentDecision(ContentMode.CREATE, ContentSource.TEXT_FEATURE)
            tool -> ContentDecision(ContentMode.TOOL, ContentSource.TEXT_FEATURE)
            else -> null
        }
    }

    private fun fromPath(path: String?): ContentDecision? {
        if (path.isNullOrBlank()) return null
        val lower = path.lowercase()
        if (TOOL_PATH.any { lower.contains(it) }) {
            return ContentDecision(ContentMode.TOOL, ContentSource.WORKSPACE_PATH)
        }
        if (CREATE_PATH.any { lower.contains(it) }) {
            return ContentDecision(ContentMode.CREATE, ContentSource.WORKSPACE_PATH)
        }
        return null
    }
}

/** 每轮那一行；没有这一行就等于没判（R6）。形状逐字固定，便于源码门禁与人眼核对。 */
internal object ModeLine {
    const val PREFIX = "[模式] "

    fun render(decision: ContentDecision): String =
        PREFIX + decision.mode.cn + "（来源：" + decision.source.cn + "）"
}
