// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百五十批 · 三源证据（S1）：任何「用户大概会喜欢/会挑」的判断必须能指到三源之一。
//   ① 显式表达：用户说过的原话 + 时间
//   ② 行为证据：diff 位置 + 动作类型（改/删/保留/重写）
//   ③ 历史裁定：我们建议—用户拍板的对照
// 指不到 ⇒ 必须 absent（不许说）；判定见 [SimulatedUserChecks.judgment]。
//
// 零 Android / 零 IO / 零时钟：时间由调用方传入，只做纯换算。
package com.example.zhengdao.baopu.state.profile

import java.time.Instant
import java.time.ZoneOffset

/** 三源类别；每条判断必须指到其中一类（S1）。 */
internal enum class EvidenceKind(val label: String) {
    EXPLICIT("显式表达"),
    BEHAVIOR("行为证据"),
    RULING("历史裁定"),
}

/** ① 显式表达：用户说过的原句 + 时间。 */
internal data class ExplicitExpression(
    val quote: String,
    val atMs: Long,
) {
    init {
        require(quote.isNotBlank()) { "显式表达必须存原句" }
        require(atMs > 0L) { "显式表达时间不合法：$atMs" }
    }
}

/** ② 行为动作类型：改 / 删 / 保留 / 重写。 */
internal enum class BehaviorAction(val label: String) {
    MODIFIED("改"),
    DELETED("删"),
    KEPT("保留"),
    REWROTE("重写"),
}

/** ② 行为证据：diff 位置 + 动作类型。 */
internal data class BehaviorDiff(
    val location: String,
    val action: BehaviorAction,
) {
    init { require(location.isNotBlank()) { "行为证据必须给 diff 位置" } }
}

/** ③ 历史裁定：我们建议 vs 用户拍板。 */
internal data class RulingContrast(
    val suggestion: String,
    val userDecision: String,
    val atMs: Long,
) {
    init {
        require(suggestion.isNotBlank()) { "历史裁定必须存建议" }
        require(userDecision.isNotBlank()) { "历史裁定必须存用户拍板" }
        require(atMs > 0L) { "历史裁定时间不合法：$atMs" }
    }
}

/** 一条证据（三源之一）；可核对的一行由 [cite] 给出。 */
internal sealed interface UserEvidence {
    val kind: EvidenceKind
    val atMs: Long
    fun cite(): String
}

/** ① 显式表达证据：原句 + 时间。 */
internal data class ExplicitEvidence(val expression: ExplicitExpression) : UserEvidence {
    override val kind: EvidenceKind get() = EvidenceKind.EXPLICIT
    override val atMs: Long get() = expression.atMs
    override fun cite(): String = "你 ${monthDayLabel(atMs)} 说过「${expression.quote}」"
}

/** ② 行为证据：diff 位置 + 动作（+ 时间）。 */
internal data class BehaviorEvidence(
    val diff: BehaviorDiff,
    override val atMs: Long,
) : UserEvidence {
    init { require(atMs > 0L) { "行为证据时间不合法：$atMs" } }
    override val kind: EvidenceKind get() = EvidenceKind.BEHAVIOR
    override fun cite(): String = "你在 ${diff.location} ${diff.action.label}过（${monthDayLabel(atMs)}）"
}

/** ③ 历史裁定证据：建议—用户对照。 */
internal data class RulingEvidence(val ruling: RulingContrast) : UserEvidence {
    override val kind: EvidenceKind get() = EvidenceKind.RULING
    override val atMs: Long get() = ruling.atMs
    override fun cite(): String =
        "你裁定过：建议「${ruling.suggestion}」→ 你选「${ruling.userDecision}」（${monthDayLabel(atMs)}）"
}

/** 一条拟真判断：有证据才许说；指不到 ⇒ 必须写 [ABSENT]（缺席，不许猜）。 */
internal data class SimulatedJudgment(
    val claim: String,
    val evidence: UserEvidence? = null,
) {
    val isAbsent: Boolean get() = evidence == null && claim == ABSENT

    /** 回显：有源写源（F8），老实缺席写 absent。 */
    fun citeLine(): String = when {
        evidence != null -> evidence.cite()
        isAbsent -> ABSENT
        else -> "拟真依据不足"
    }

    companion object {
        const val ABSENT = "absent"
        fun abstain(): SimulatedJudgment = SimulatedJudgment(ABSENT, null)
    }
}

/** 毫秒 → UTC+8 的「M-d」（例：11-27）；纯换算，不读时钟。 */
internal fun monthDayLabel(atMs: Long): String {
    val d = Instant.ofEpochMilli(atMs).atOffset(ZoneOffset.ofHours(8))
    return "${d.monthValue}-${d.dayOfMonth}"
}

/** UTC+8 自然日序号：状态层「当天」TTL 用（S3）。 */
internal fun civilDayIndex(atMs: Long): Long =
    Math.floorDiv(atMs + 8L * 60L * 60L * 1000L, 24L * 60L * 60L * 1000L)