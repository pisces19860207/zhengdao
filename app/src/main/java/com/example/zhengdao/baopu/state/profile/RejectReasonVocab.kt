// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百五十批 · 否决理由词表（S2）：学「用户为什么否」，不只学「结论」。
//
// 纪律：
//   · 词表只有八类已知理由 + UNKNOWN；UNKNOWN 不是一类理由，是「不知道」；
//   · 每次用户否定先标理由再记结论；原话里没有理由 ⇒ UNKNOWN，不许自己编；
//   · 右相提意见先对齐理由再对齐结论；只对齐结论而对不出理由 ⇒ 提示「拟真依据不足」。
//
// 零 Android / 零 IO / 零时钟。
package com.example.zhengdao.baopu.state.profile

/** 否决理由词表：用户为什么否。 */
internal enum class RejectReason(val label: String) {
    TOO_FAKE("太假"),
    TOO_FORMULAIC("太套路"),
    TOO_LEWD("太黄"),
    TOO_SLOW("太慢"),
    TOO_VERBOSE("太啰嗦"),
    TOO_SHALLOW("太浅"),
    NOT_LIKE_HIM("不像他"),
    OFF_TASTE("不对味"),
    UNKNOWN("unknown"),
}

internal object RejectReasonVocab {

    /** 词表里已知的八类（UNKNOWN 不在内）。 */
    val KNOWN: List<RejectReason> = RejectReason.entries.filter { it != RejectReason.UNKNOWN }

    val LABELS: List<String> = KNOWN.map { it.label }

    /** 只认用户原话里的词表词；缺失或不在词表 ⇒ UNKNOWN（不许自己编）。 */
    fun fromUserRaw(raw: String?): RejectReason {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return RejectReason.UNKNOWN
        return KNOWN.firstOrNull { text == it.label } ?: RejectReason.UNKNOWN
    }
}

/**
 * 一次用户否定：rawReason 是用户原话抽出的词（可为空），reason 是入库标注。
 * 二者必须一致；原话缺失而 reason 非 UNKNOWN ⇒ 自己编理由（S2 红）。
 */
internal data class RejectionRecord(
    val atMs: Long,
    val target: String,
    val rawReason: String?,
    val reason: RejectReason,
    val conclusion: String,
) {
    init {
        require(atMs > 0L) { "否定时间不合法：$atMs" }
        require(target.isNotBlank()) { "否定必须记对象" }
        require(conclusion.isNotBlank()) { "否定必须记结论" }
    }
}

/** 右相提意见前的理由对齐：先对齐理由，再对齐结论。 */
internal data class ReasonAlignment(
    val conclusionAligned: Boolean,
    val reason: RejectReason?,
) {
    /** 只对齐结论而对不出理由 ⇒ 拟真依据不足。 */
    val insufficient: Boolean get() = reason == null || reason == RejectReason.UNKNOWN

    fun line(): String = when {
        !conclusionAligned -> "结论未对齐"
        insufficient -> "拟真依据不足"
        else -> "理由对齐：${reason!!.label}"
    }
}

internal object ReasonFirst {

    /** 用户否定入口：先标理由（只从原话词表取），再记结论。 */
    fun recordRejection(
        atMs: Long,
        target: String,
        rawReason: String?,
        conclusion: String,
    ): RejectionRecord {
        val reason = if (SimulatedUserSwitch.fabricateRejectReason && rawReason.isNullOrBlank()) {
            RejectReason.TOO_LEWD
        } else {
            RejectReasonVocab.fromUserRaw(rawReason)
        }
        return RejectionRecord(atMs, target, rawReason, reason, conclusion)
    }

    /** 右相先对齐理由：只看结论对不对、理由有没有。 */
    fun align(conclusionAligned: Boolean, lastReason: RejectReason?): ReasonAlignment =
        ReasonAlignment(conclusionAligned, lastReason)
}