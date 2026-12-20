// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百六十九批 · 世界状态只读原型（只三张表）：world_entity / world_fact / world_evidence。
// 候选默认 UNKNOWN；双时间（valid_from/to ＋ recorded_at）两轴正交可查；证据落文件＋行号＋引文可跳。
// 本包只导入、只查询、不做推演；Belief 不建表（仍走 766 旁挂 JSON 信念账）。
package com.example.zhengdao.baopu.worldproto

/** 原型的全部表（闭集，只三张；第四张一律拒）。 */
internal enum class WorldTable(val file: String) {
    ENTITY("world_entity.jsonl"),
    FACT("world_fact.jsonl"),
    EVIDENCE("world_evidence.jsonl"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 候选默认 UNKNOWN；只有人批且证据齐才可 CONFIRMED。 */
internal enum class ProtoStatus(val wire: String, val cn: String) {
    UNKNOWN("unknown", "未知"),
    CONFIRMED("confirmed", "已确认"),
    CONFLICT("conflict", "冲突"),
}

/** 实体（表 world_entity）：人物、器物、地点等可指称对象。 */
internal data class WorldEntity(
    val id: String,
    val name: String,
    val kind: String = "entity",
    val recordedAtMs: Long = 0L,
) {
    init {
        require(id.isNotBlank() && name.isNotBlank()) { "实体 id/name 不得为空" }
        require(recordedAtMs >= 0L) { "recordedAt 不得为负" }
    }
}

/** 事实（表 world_fact）：一条候选/事实，带双时间与状态；默认 UNKNOWN。 */
internal data class WorldFact(
    val id: String,
    val term: String,
    val subject: String,
    val predicate: String,
    val value: String,
    val validFromMs: Long,
    val validToMs: Long?,
    val recordedAtMs: Long,
    val status: ProtoStatus = ProtoStatus.UNKNOWN,
    val provenance: String = "llm",
    val approvedByUser: Boolean = false,
    val requiresHumanApproval: Boolean = false,
    val conflictsWithId: String? = null,
    val supersededById: String? = null,
    val note: String = "",
    val evidenceIds: List<String> = emptyList(),
    /** 写入来源（ledger 候选 / world-state / verdict / conflict / candidate）；用于只读查询分账。 */
    val origin: String = "candidate",
) {
    init {
        require(id.isNotBlank() && subject.isNotBlank() && predicate.isNotBlank()) { "事实三键不得为空" }
        require(validFromMs >= 0L && recordedAtMs >= 0L) { "双时间不得为负" }
        require(validToMs == null || validToMs >= validFromMs) { "validTo 不得早于 validFrom" }
    }

    /** 有效时间轴是否覆盖 [atMs]（半开区间 [validFrom, validTo)）。 */
    fun validAt(atMs: Long): Boolean = validFromMs <= atMs && (validToMs == null || atMs < validToMs)
}

/** 证据（表 world_evidence）：文件＋行号＋引文，可回原文核内容一致。 */
internal data class WorldEvidence(
    val id: String,
    val factId: String,
    val doc: String,
    val line: Int,
    val quote: String,
    val recordedAtMs: Long = 0L,
) {
    init {
        require(id.isNotBlank() && factId.isNotBlank() && doc.isNotBlank()) { "证据三键不得为空" }
        require(line >= 0) { "行号不得为负" }
        require(recordedAtMs >= 0L) { "recordedAt 不得为负" }
    }

    /** 可跳定位串。 */
    fun ref(): String = "file:$doc:$line"
}

/** 某一 (validMs, txMs) 的只读快照。 */
internal data class WorldProtoSnapshot(
    val validMs: Long,
    val txMs: Long,
    val entities: List<WorldEntity>,
    val facts: List<WorldFact>,
    val evidence: List<WorldEvidence>,
)

/** 证据回跳结果：ok 表示文件存在、行号在界内且引文与原文一致（无引文时只验行号）。 */
internal data class EvidenceJump(
    val ok: Boolean,
    val ref: String,
    val text: String,
    val reason: String = "",
)