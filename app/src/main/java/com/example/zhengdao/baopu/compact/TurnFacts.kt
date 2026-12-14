// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百三十五批 · 摘要压缩的「三类硬事实」抽取（R3）。
//
// 病根：压缩最怕的不是「压得不够短」，是**压掉了不该忘的东西**——人物状态改到哪一步、
// 哪些事实已经拍板、哪些动作还悬着。这三类一旦丢，模型下一章就会写回旧状态，
// 用户看到的是「它把刚才说好的事全忘了」。
//
// 所以摘要不是「让模型自由发挥」，而是：**先把三类硬事实按规则抽出来钉住**，
// 再让其余轮次折叠成一行首句。抽取是纯函数（零 IO、零时钟），可 JVM 直测，
// 也是判据机复核「摘要到底丢没丢」的唯一真相源（[CompactionAudit] 复用同一份抽取）。
package com.example.zhengdao.baopu.compact

import com.example.zhengdao.baopu.HistoryMessage

/** 一条被抽出来的硬事实（带角色归属，读摘要的人要知道是谁说的）。 */
internal data class TurnFact(val role: String, val text: String) {
    /** 判据复核用的键：前 8 字（摘要里原样保留，不截断到 8 字以下）。 */
    val key: String get() = text.take(minOf(KEY_CHARS, text.length))

    companion object {
        const val KEY_CHARS = 8
    }
}

/** 三类硬事实（空表＝这一类在源里确实没有，不是丢了）。 */
internal data class MandatoryFacts(
    val stateChanges: List<TurnFact> = emptyList(),
    val settled: List<TurnFact> = emptyList(),
    val pending: List<TurnFact> = emptyList(),
) {
    val total: Int get() = stateChanges.size + settled.size + pending.size
    val isEmpty: Boolean get() = total == 0
}

/**
 * 三类硬事实的抽取规则（**规则就是判据**，改这里等于改 R3 的口径）。
 *
 * 抽取单位是「句」：一轮消息按换行与中文句号/分号切开逐句判——一条 200 字的消息里
 * 往往只有一句是「已定」，整轮都塞进摘要会把摘要撑回原文大小。
 *
 * 分类优先级：**未完成 > 状态变更 > 已定事实**。为什么「未完成」排最前：
 * 「下一步把外套改成灰色」既有「改成」又有「下一步」，它是一条**待办**，
 * 不是已经发生的状态变更；判成状态变更会让下一章直接写成「已经换了」。
 */
internal object TurnFacts {

    /** 一句话最多留多少字（超出截断加省略号；不截会把摘要撑回原文大小）。 */
    const val MAX_ITEM_CHARS = 60

    /** 每类最多几条（超出只留最早的几条，余量在摘要里记「另有 N 条」）。 */
    const val MAX_ITEMS = 6

    // ── 标记词（顺序无关；显式标签优先于动词） ──

    /** 未完成动作：还没发生 / 接下来要做 / 悬着。 */
    private val PENDING = Regex(
        "未完成|待办|还没|尚未|下一步|接下来|后续|继续|剩下|待补|待确认|待处理|" +
            "回头|稍后|明天|下周|TODO|没收尾|没写完|【未完成】|【待办】",
    )

    /** 人物状态变更：已经发生的改变（穿着/外观/身体/关系/位置/情绪）。 */
    private val STATE = Regex(
        "改为|改成|变成|变成了|换成|换了|换回|升到|降到|提高到|下降到|增加到|减少到|" +
            "剪短|染成|穿上|脱下|受伤|包扎|搬到|转到|调到|" +
            "【状态变更】|状态变更：|外观变更：|身体变更：",
    )

    /** 已定事实：拍板的口径/设定/规则（下一章必须照这个写）。 */
    private val SETTLED = Regex(
        "已定|定了|说定|约定|口径|规则|确定|决定|就这么|以后都|统一为|统一按|设定为|" +
            "要求是|记为|记住|【已定】|【口径】",
    )

    private val TAG_PENDING = Regex("【(?:未完成|待办)】")
    private val TAG_STATE = Regex("【状态变更】")
    private val TAG_SETTLED = Regex("【(?:已定|口径)】")

    /** 句读切分：换行、中文句号、分号、英文句号后跟空格。 */
    private val SPLIT = Regex("[\\n。；;]|(?<=\\.)\\s+")

    /**
     * 从 [turns] 抽三类硬事实（顺序保持原文顺序，同类去重）。
     *
     * 去重按「去掉空白与标点后的整句」——同一句被两个人重复说只留一条（先说的那条），
     * 但同一件事换了说法（「外套换了」/「外套改成灰的」）会各留一条：宁可多记，
     * 不许因为判重把一次状态变更吞掉。
     */
    fun extract(turns: List<HistoryMessage>): MandatoryFacts {
        val state = LinkedHashMap<String, TurnFact>()
        val settled = LinkedHashMap<String, TurnFact>()
        val pending = LinkedHashMap<String, TurnFact>()
        for (turn in turns) {
            val role = if (turn.role == HistoryMessage.ROLE_USER) ROLE_USER else ROLE_ASSISTANT
            for (raw in turn.text.split(SPLIT)) {
                val sentence = raw.trim()
                if (sentence.length < MIN_SENTENCE_CHARS) continue
                val text = trimItem(sentence)
                if (text.isEmpty()) continue
                val dedupKey = normalize(text)
                when (classify(sentence)) {
                    Kind.PENDING -> pending.putIfAbsent(dedupKey, TurnFact(role, text))
                    Kind.STATE -> state.putIfAbsent(dedupKey, TurnFact(role, text))
                    Kind.SETTLED -> settled.putIfAbsent(dedupKey, TurnFact(role, text))
                    null -> Unit
                }
            }
        }
        return MandatoryFacts(
            stateChanges = state.values.take(MAX_ITEMS).toList(),
            settled = settled.values.take(MAX_ITEMS).toList(),
            pending = pending.values.take(MAX_ITEMS).toList(),
        )
    }

    /** 这一轮里有没有任何一句被判成硬事实（摘要的「其余轮次」按这条分流）。 */
    fun hasFact(text: String): Boolean = text.split(SPLIT).any { sentence ->
        sentence.trim().length >= MIN_SENTENCE_CHARS && classify(sentence.trim()) != null
    }

    private enum class Kind { PENDING, STATE, SETTLED }

    /**
     * 否定句不当事实：「没有新的约定」「不改外套」不是一条已定事实/状态变更。
     *
     * 为什么要这条：第一版抽取把一句铺陈「没有新的事实，也没有新的约定」收进了
     * 「已定事实」——摘要于是给模型一条反向的"事实"。显式标签除外（人贴了标签就是要留）。
     */
    private val NEGATION = Regex("没有|并无|不是|不设|无需|不必|不用")

    /** 分类（显式标签最先判：标签是人明确要求「这条必须留」）。 */
    private fun classify(sentence: String): Kind? {
        if (TAG_PENDING.containsMatchIn(sentence)) return Kind.PENDING
        if (TAG_STATE.containsMatchIn(sentence)) return Kind.STATE
        if (TAG_SETTLED.containsMatchIn(sentence)) return Kind.SETTLED
        if (NEGATION.containsMatchIn(sentence)) return null
        if (PENDING.containsMatchIn(sentence)) return Kind.PENDING
        if (STATE.containsMatchIn(sentence)) return Kind.STATE
        if (SETTLED.containsMatchIn(sentence)) return Kind.SETTLED
        return null
    }

    /** 去掉显式标签、压掉多余空白、超长截断。 */
    fun trimItem(sentence: String): String {
        val stripped = sentence
            .replace(TAG_PENDING, "")
            .replace(TAG_STATE, "")
            .replace(TAG_SETTLED, "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('，', ',', '、', '：', ':')
        if (stripped.isEmpty()) return ""
        return if (stripped.length <= MAX_ITEM_CHARS) stripped else stripped.take(MAX_ITEM_CHARS) + "…"
    }

    private fun normalize(text: String): String = text.replace(Regex("[\\s，,。；;：:、]"), "")

    /** 太短的句子不当事实（「好」「嗯」这类不承载状态）。 */
    private const val MIN_SENTENCE_CHARS = 4

    const val ROLE_USER = "用户"
    const val ROLE_ASSISTANT = "抱朴"
}