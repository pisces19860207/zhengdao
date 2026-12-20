// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百六十九批 · 导入器（候选式，只导入不提交）：一条候选＝实体＋事实（默认 UNKNOWN）＋证据。
// 715 语料本体不入 git，本层只接收抽取后的候选（[CandidateFact]），不内置推断/推演。
package com.example.zhengdao.baopu.worldproto

/** 抽取候选（调用方从语料读出；必须带文件＋行号＋原文引文）。 */
internal data class CandidateFact(
    val id: String,
    val term: String,
    val subject: String,
    val predicate: String,
    val value: String,
    val validFromMs: Long,
    val validToMs: Long?,
    val recordedAtMs: Long,
    val doc: String,
    val line: Int,
    val quote: String,
) {
    init {
        require(id.isNotBlank() && subject.isNotBlank() && predicate.isNotBlank()) { "候选三键不得为空" }
        require(doc.isNotBlank() && line > 0 && quote.isNotBlank()) { "候选证据必须是文件＋行号＋引文" }
        require(validFromMs >= 0L && recordedAtMs >= 0L) { "双时间不得为负" }
    }
}

internal object WorldProtoImporter {

    /**
     * 候选批量入 769：实体去重、证据按 id 去重、事实默认 UNKNOWN（不确认）。
     * 返回实际落盘的事实（写失败的不进结果）。
     */
    fun importCandidates(store: WorldProtoStore, candidates: List<CandidateFact>): List<WorldFact> {
        val out = ArrayList<WorldFact>()
        candidates.forEach { c ->
            val fact = toFact(c)
            store.importEntity(WorldEntity("ent:" + c.subject, c.subject, "entity", c.recordedAtMs))
            store.importEvidence(WorldEvidence("ev:" + c.id, c.id, c.doc, c.line, c.quote, c.recordedAtMs))
            if (store.importFact(fact)) out += fact
        }
        return out
    }

    private fun toFact(c: CandidateFact): WorldFact = WorldFact(
        id = c.id,
        term = c.term,
        subject = c.subject,
        predicate = c.predicate,
        value = c.value,
        validFromMs = c.validFromMs,
        validToMs = c.validToMs,
        recordedAtMs = c.recordedAtMs,
        status = ProtoStatus.UNKNOWN,
        provenance = "llm",
        evidenceIds = listOf("ev:" + c.id),
    )
}