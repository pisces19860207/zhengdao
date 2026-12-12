// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百七十二批 · 对话补卡（类型层）：捕获 → 绑定 → 三态比对 → 轻提示 → 可撤回。
//
// 病根：作者边写边说「他 178、肩膀宽、左脚有旧疤、抽烟」——这些话现在只是聊天，
// 一句也不进卡 ⇒ 卡永远缺、660 永远 absent ⇒ 同一角色上一章 178、下一章 180。
//
// 本包只做一件事：把对话里**可稳定的值**记下来，能落卡的落卡，落不进的记进
// 同目录的「对话补卡.json」；每条都带 source=chat(引用句)＋asOf，整批可一键撤回。
//
// 三条硬口径（与派工单逐条对应）：
//   ① 不许静默覆盖已定值：卡里已有且不同 ⇒ 只记「待核」，一个字节都不改卡；
//   ② 必须带出处：入口在 [ChatEntry.init] 里 require source=chat(...)，没出处连对象都造不出；
//   ③ 可整体撤回：一次对话的补卡按 batchId 成组，撤回到对话前的值（空则回到 absent）。
//
// 边界：不改 1207 的两张表（十类／63 格一字不动）；不改 1268 的设置页流程。
// 本包只给对话层供料：对话层把 [ChatCardFlow.onUtterance] 的 hint 原样显示一行即可。
package com.example.zhengdao.baopu.state.chatcard

/** 本单唯一来源口径（与邻单同格式）。 */
internal const val CHAT_SOURCE: String = "派工单-第一千二百七十二批-对话补卡"

/** 口径成形日。 */
internal const val CHAT_AS_OF: String = "2026-12-10"

/** 补卡账本的 schema 标识（本包自有文件，不进角色卡 schema）。 */
internal const val CHAT_SCHEMA: String = "zd-chat-patch-v1"

/** 补卡账本文件名：与 卡.json 同目录，一个角色一份。 */
internal const val CHAT_LEDGER_NAME: String = "对话补卡.json"

/** 引用句上限（派工单口径②：引用句 < 20 字）。 */
internal const val CHAT_QUOTE_MAX: Int = 20

/** 当前对话绑定的作品与角色。null／空＝没选，绝不拿别的卡顶上。 */
internal data class ChatContext(val work: String?, val roleId: String?)

/** 一条事实最终落在哪：卡里，还是只进对话账本。 */
internal enum class FactTier(val wire: String) {
    /** 卡里有读者、值也合规 ⇒ 可以弱签落卡。 */
    CARD("card"),

    /** 卡里没有这一格（或没有闭集／没有读者）⇒ 只记进对话账本，不伪造卡字段。 */
    LEDGER("ledger"),
}

/** 签名强度：弱签＝直接落（可撤回）；强签＝年龄／身份／涉未成年，必须作者确认。 */
internal enum class FactSign(val wire: String) {
    WEAK("weak"),
    STRONG("strong"),
}

/**
 * 一条捕获到的事实。
 *
 * [display] 是给轻提示看的那一小段（如「身高 178」「抽烟」），[label]／[value] 是账本与判据用的。
 * [fieldId] 为 null 表示卡与 1207 都没有对应格（如「胎记」「身份」），只进账本。
 */
internal data class ChatFact(
    val fieldId: String?,
    val label: String,
    val value: String,
    val display: String,
    val quote: String,
    val sign: FactSign = FactSign.WEAK,
    val detail: String = "",
    val note: String = "",
) {
    init {
        require(label.isNotBlank() && value.isNotBlank()) { "事实的 label／value 不许空" }
        require(display.isNotBlank()) { "事实缺 display（轻提示没得显示）" }
        require(quote.isNotBlank() && quote.length <= CHAT_QUOTE_MAX) {
            "事实须带引用句且不超过 $CHAT_QUOTE_MAX 字，实为「$quote」"
        }
    }
}

/** 账本条目状态。planned 写在卡之前，保证卡里出现的值先有出处。 */
internal enum class ChatEntryStatus(val wire: String) {
    PLANNED("planned"),
    APPLIED("applied"),
    PENDING("pending"),
    CONFIRMED("confirmed"),
    UNDONE("undone"),
    FAILED("failed"),
    ;

    companion object {
        fun ofWire(raw: String): ChatEntryStatus? = entries.firstOrNull { it.wire == raw }
    }
}

/**
 * 账本一条。**出处是结构要求**：没有 `chat(引用句)` 的条目在构造时就抛，
 * 所以「补卡没有出处」不是靠自觉，而是造不出对象（F3 的正面）。
 */
internal data class ChatEntry(
    val batchId: String,
    val turnId: String,
    val fieldId: String?,
    val label: String,
    val value: String,
    val display: String,
    val tier: FactTier,
    val status: ChatEntryStatus,
    val source: String,
    val quote: String,
    val asOf: String,
    val beforeValue: String? = null,
    val otherValue: String? = null,
    val     requiresConfirm: Boolean = false,
    val note: String = "",
    /**
     * 第一千三百二十五批 · 幂等指纹：hash(原话)+roleId+asOf。
     * 同一句重复发送，账本里已经有同指纹的条目 ⇒ 整轮短路，一条都不补。
     * 旧账本没有这个键 ⇒ 默认空串兼容（空串永不参与去重）。
     */
    val dedupeKey: String = "",
) {
    init {
        require(batchId.isNotBlank() && turnId.isNotBlank()) { "条目缺批次／轮次" }
        require(label.isNotBlank() && value.isNotBlank() && display.isNotBlank()) { "条目缺值或显示名" }
        require(source.startsWith("chat(") && source.endsWith(")") && source.length > 6) {
            "条目必须带出处 chat(引用句)，实为「$source」"
        }
        require(quote.isNotBlank() && quote.length <= CHAT_QUOTE_MAX) { "条目引用句不合上限" }
        require(asOf.isNotBlank()) { "条目缺 asOf" }
        require(tier == FactTier.LEDGER || fieldId != null) { "落卡的条目必须有字段 id" }
    }

    /** 稳定键：确认／丢弃时按它定位一条待核。 */
    val key: String get() = "$batchId|${fieldId ?: "-"}|$label|$value"

    fun line(): String = "$display｜${status.wire}｜$source｜asOf=$asOf"
        .let { if (otherValue != null) "$it｜卡里=$otherValue" else it }
}

/** 一个角色的对话补卡账本。 */
internal data class ChatLedger(
    val work: String,
    val roleId: String,
    val entries: List<ChatEntry> = emptyList(),
) {
    fun live(): List<ChatEntry> =
        entries.filter { it.status != ChatEntryStatus.UNDONE && it.status != ChatEntryStatus.FAILED }

    fun ofBatch(batchId: String): List<ChatEntry> = live().filter { it.batchId == batchId }

    fun pending(): List<ChatEntry> = live().filter { it.status == ChatEntryStatus.PENDING }

    /** 同一事实最近一次「已记下」的值（含待核之外的已确认条目）。 */
    fun latest(fieldId: String?, label: String): ChatEntry? = entries.asReversed().firstOrNull {
        it.status != ChatEntryStatus.UNDONE && it.status != ChatEntryStatus.FAILED &&
            (if (fieldId != null) it.fieldId == fieldId else it.fieldId == null && it.label == label)
    }
}

/**
 * 第一千三百二十五批 · 未完成批次：账本里仍有 planned 条目。
 *
 * 这是「先记计划 → 写卡 → 记最终回执」三步走到第二步之后被杀的磁盘形态：
 * 卡里可能已经有值，但账本没追认。**不许静默当成功**，必须交给作者二选一。
 */
internal data class UnfinishedBatch(
    val batchId: String,
    val planned: Int,
    val fields: List<String>,
)

/** 恢复二选一：按卡为准（追认账本）／按账本回滚（清卡并标 undone）。 */
internal enum class RecoveryChoice(val wire: String) {
    ADOPT_CARD("adopt-card"),
    ROLLBACK_LEDGER("rollback-ledger"),
    ;

    companion object {
        fun ofWire(raw: String): RecoveryChoice? = entries.firstOrNull { it.wire == raw }
    }
}

/** 一次恢复的回执。 */
internal sealed interface ChatRecovery {
    val hint: String?

    data class Refused(val code: String, override val hint: String?) : ChatRecovery

    data class Done(
        override val hint: String,
        val batchId: String,
        val choice: RecoveryChoice,
        val changed: Int,
    ) : ChatRecovery
}

/** 一轮对话的处理结果。hint 非空时对话层原样显示**一行**，不问、不弹卡。 */
internal sealed interface ChatTurn {
    val hint: String?

    /** 不打断：本模块永远不产生提问／确认框，强签也只是留一条待确认。 */
    val interrupt: Boolean get() = false

    data class Refused(val code: String, override val hint: String?) : ChatTurn

    /** 没有可落卡的值：对话照常，不留痕。 */
    data class Nothing(override val hint: String? = null) : ChatTurn

    data class Done(
        val batchId: String,
        override val hint: String?,
        val applied: List<ChatEntry>,
        val pending: List<ChatEntry>,
        val cardRel: String?,
        val revision: Int?,
        val ledgerRel: String,
    ) : ChatTurn
}

/** 撤回结果。 */
internal sealed interface ChatUndo {
    val hint: String?

    data class Refused(val code: String, override val hint: String?) : ChatUndo

    data class Done(override val hint: String, val cleared: List<String>, val undone: Int) : ChatUndo
}

/** 确认／丢弃一条待核的结果。 */
internal sealed interface ChatConfirm {
    val hint: String?

    data class Refused(val code: String, override val hint: String?) : ChatConfirm

    data class Done(override val hint: String, val confirmed: Boolean, val entry: ChatEntry) : ChatConfirm
}

/** 值比较：数值按数比（178 与 178.0 算一致），其余按字面。 */
internal object ChatCardValues {
    fun same(a: String?, b: String?): Boolean {
        if (a == null || b == null) return false
        val x = a.trim()
        val y = b.trim()
        if (x == y) return true
        val dx = x.toDoubleOrNull()
        val dy = y.toDoubleOrNull()
        return dx != null && dy != null && dx == dy
    }
}
