// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段A · 766 World Schema v0 落地（纯数据层，零 Android）。
//
// 只落段A要用的三件：九术语词表、双时间、Belief 与 world_fact 分开存；外加 766 §四
// 七条「不得升级为确定」检查项与 UNKNOWN 默认。不建表、不改判据、不改拓扑、不碰段B/C。
package com.example.zhengdao.baopu.loop

/** 766 九术语（闭集，逐条对应 World Schema v0 第一节）。 */
internal enum class SchemaTerm(val cn: String) {
    ENTITY("实体"),
    ATTRIBUTE("属性"),
    RELATION("关系"),
    EVENT("事件"),
    STATE("状态"),
    RULE("规则"),
    EVIDENCE("证据"),
    BELIEF("主体认知"),
    TIME("时间"),
    ;

    companion object {
        const val COUNT: Int = 9
    }
}

/** 记录状态（766 §四）：候选默认 UNKNOWN；只有人批且过七条检查才可 CONFIRMED。 */
internal enum class LoopStatus(val wire: String, val cn: String) {
    UNKNOWN("unknown", "未知"),
    CONFIRMED("confirmed", "已确认"),
    CONFLICT("conflict", "冲突"),
}

/** 来源（判 766 检查项 2/3/5 用）：调用方给什么就是什么，本层不猜。 */
internal enum class Provenance(val wire: String) {
    USER("user"),
    SOURCE("source"),
    LLM("llm"),
    SANDBOX("sandbox"),
    REPEAT("repeat"),
    SYSTEM("system"),
}

/** Belief 三态（766 §三）。 */
internal enum class BeliefState(val wire: String) {
    KNOWS("knows"),
    DOES_NOT_KNOW("does_not_know"),
    MISBELIEVED("misbelieved"),
}

/** 双时间（766 §二）：validTime＝世界内成立时；transactionTime＝系统获知/登记时。两轴正交。 */
internal data class BItemp(val validTimeMs: Long, val transactionTimeMs: Long) {
    init {
        require(validTimeMs >= 0L) { "validTime 不得为负" }
        require(transactionTimeMs >= 0L) { "transactionTime 不得为负" }
    }
}

/** 证据：来源定位，不是模型总结（766 第七类）。ref 一律走可跳格式（见 [LoopRefs]）。 */
internal data class Evidence(
    val kind: String,
    val ref: String,
    val line: Int = 0,
    val digest: String = "",
) {
    init {
        require(ref.isNotBlank()) { "证据必须带来源定位 ref（空＝没有落点的总结）" }
    }

    /** 人话定位串：`file:path:行` 或原样 ref。 */
    fun locator(): String = if (line > 0) "$ref:$line" else ref
}

/** world_fact 候选/记录（766 Attribute/Event/State 等共用一条记录形态）；默认 UNKNOWN。 */
internal data class LoopRecord(
    val id: String,
    val term: SchemaTerm,
    val subject: String,
    val predicate: String,
    val value: String,
    val time: BItemp,
    val status: LoopStatus = LoopStatus.UNKNOWN,
    val provenance: Provenance = Provenance.LLM,
    val evidence: List<Evidence> = emptyList(),
    val approvedByUser: Boolean = false,
    val requiresHumanApproval: Boolean = false,
    val conflictsWithId: String? = null,
    val supersededById: String? = null,
    val note: String = "",
) {
    init {
        require(id.isNotBlank() && subject.isNotBlank() && predicate.isNotBlank()) { "记录三键不得为空" }
    }
}

/** 观察者认知（766 §三）：与 world_fact 分开存（[LoopLedger] 另落一本 [LedgerFiles.BELIEFS]）。 */
internal data class BeliefRecord(
    val id: String,
    val observer: String,
    val proposition: String,
    val beliefState: BeliefState,
    val time: BItemp,
    val learnedFrom: String = "",
    val conflictWithId: String? = null,
    val evidence: List<Evidence> = emptyList(),
) {
    init {
        require(id.isNotBlank() && observer.isNotBlank() && proposition.isNotBlank()) { "认知记录三键不得为空" }
    }
}

/** 766 §四 七条「不得升级为确定」检查项（逐条独立，可同时命中）。 */
internal enum class UnknownRule(val code: String, val why: String) {
    NO_EVIDENCE("766-R1", "无可定位证据不得 CONFIRMED"),
    LLM_UNVERIFIED("766-R2", "仅模型提案、无来源核验须保持 UNKNOWN"),
    SANDBOX_AS_FACT("766-R3", "反事实/模拟分支结果不写正式事实账"),
    CONFLICT_UNRESOLVED("766-R4", "处于未消解 CONFLICT 不得 CONFIRMED"),
    REPEAT_NO_UPGRADE("766-R5", "UNKNOWN 不因重复出现多轮自动升级"),
    RETRACTED_AS_CURRENT("766-R6", "纠错/撤销后的旧值不得重新当作当前确定值"),
    NO_HUMAN_APPROVAL("766-R7", "未获用户批准维持未批（776 判据①：未人批却 CONFIRMED ⇒ 红）"),
    ;

    companion object {
        const val COUNT: Int = 7
    }
}

/** 766 §四检查器：只看 CONFIRMED 记录；UNKNOWN/CONFLICT 一律不拦。 */
internal object UnknownRules {

    /** 返回全部命中的检查项；空表＝可以 CONFIRMED。 */
    fun check(record: LoopRecord, resolvedConflictIds: Set<String> = emptySet()): List<UnknownRule> {
        if (record.status != LoopStatus.CONFIRMED) return emptyList()
        val out = ArrayList<UnknownRule>()
        if (record.evidence.isEmpty()) out += UnknownRule.NO_EVIDENCE
        if (record.provenance == Provenance.LLM) out += UnknownRule.LLM_UNVERIFIED
        if (record.provenance == Provenance.SANDBOX) out += UnknownRule.SANDBOX_AS_FACT
        val cid = record.conflictsWithId
        if (cid != null && cid !in resolvedConflictIds) out += UnknownRule.CONFLICT_UNRESOLVED
        if (record.provenance == Provenance.REPEAT) out += UnknownRule.REPEAT_NO_UPGRADE
        if (record.supersededById != null) out += UnknownRule.RETRACTED_AS_CURRENT
        if (!record.approvedByUser) out += UnknownRule.NO_HUMAN_APPROVAL
        return out
    }

    fun allowed(record: LoopRecord, resolvedConflictIds: Set<String> = emptySet()): Boolean =
        check(record, resolvedConflictIds).isEmpty()
}

/** 可跳引用种类（证据/队列 ref 的闭集）。 */
internal enum class RefKind(val wire: String) {
    FILE("file"),
    LEDGER("ledger"),
    RUN("run"),
    SIM("sim"),
    SCENE("scene"),
}

/** 解析后的跳转目标：文件行 / 账本行 id / 运行与推演定位。 */
internal data class RefJump(val kind: RefKind, val target: String, val line: Int, val anchor: String)

/** 证据 ref 的可跳格式：`file:<路径>:<行>`｜`ledger:<账本文件>#<行 id>`｜`run:<…>`｜`sim:<…>`｜`scene:<…>`。 */
internal object LoopRefs {

    fun parse(ref: String): RefJump? {
        val cut = ref.indexOf(':')
        if (cut <= 0) return null
        val scheme = ref.substring(0, cut)
        val body = ref.substring(cut + 1)
        if (body.isBlank()) return null
        return when (scheme) {
            "file" -> parseFile(body)
            "ledger" -> parseLedger(body)
            "run" -> RefJump(RefKind.RUN, body, 0, "")
            "sim" -> RefJump(RefKind.SIM, body, 0, "")
            "scene" -> RefJump(RefKind.SCENE, body, 0, "")
            else -> null
        }
    }

    fun jumpable(ref: String): Boolean = parse(ref) != null

    private fun parseFile(body: String): RefJump? {
        val at = body.lastIndexOf(':')
        if (at <= 0) return null
        val line = body.substring(at + 1).toIntOrNull() ?: return null
        if (line <= 0) return null
        return RefJump(RefKind.FILE, body.substring(0, at), line, "")
    }

    private fun parseLedger(body: String): RefJump? {
        val at = body.indexOf('#')
        if (at <= 0 || at == body.length - 1) return null
        return RefJump(RefKind.LEDGER, body.substring(0, at), 0, body.substring(at + 1))
    }
}