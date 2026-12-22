// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段A · 事件账本（append-only JSONL，落 <工作区>/记忆/智能闭环/）。
//
// 只做三件：① 每轮关键事件入账（可读、可追溯）；② 候选记录过 766 七条检查（未人批的
// CONFIRMED 直接拒写、默认 UNKNOWN）；③ 双时间查询（validTime / transactionTime 两轴分开可查）。
// 纪律与既有账本同房型：append-only、写失败不抛只记日志、坏行跳过不堵整本账。
package com.example.zhengdao.baopu.loop

import com.example.zhengdao.baopu.MemoryLayout
import com.example.zhengdao.baopu.worldproto.ProtoStatus
import com.example.zhengdao.baopu.worldproto.WorldEvidence
import com.example.zhengdao.baopu.worldproto.WorldFact
import com.example.zhengdao.baopu.worldproto.WorldProtoStore
import com.example.zhengdao.baopu.worldproto.WorldTable
import com.example.zhengdao.core.RunLog
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** 智能闭环账本目录与文件名（一处定义；队列两本分开是硬约束，不共文件）。 */
internal object LedgerFiles {
    const val DIR = "智能闭环"
    const val EVENTS = "事件账.jsonl"
    const val RECORDS = "world_fact.jsonl"
    const val BELIEFS = "信念账.jsonl"
    const val CONFLICTS = "冲突账.jsonl"
    const val WRONG = "错题队列.jsonl"
    const val GAP = "缺口队列.jsonl"
    const val REPLAY = "回放账.jsonl"

    fun dirOf(wsRoot: File): File = File(MemoryLayout.memoryDir(wsRoot), DIR)
}

/** 每轮关键事件种类（闭集）。 */
internal enum class LoopEventKind(val wire: String) {
    ROUND_SETTLED("round_settled"),
    WORLD_STATE("world_state"),
    CONFLICT("conflict"),
    ESCALATION("escalation"),
}

/** 事件账一行：可读、可追溯（带双时间与证据定位）。 */
internal data class LoopEvent(
    val id: String,
    val kind: LoopEventKind,
    val term: SchemaTerm = SchemaTerm.EVENT,
    val subject: String,
    val summary: String,
    val time: BItemp,
    val status: LoopStatus = LoopStatus.UNKNOWN,
    val evidence: List<Evidence> = emptyList(),
    val fields: Map<String, String> = emptyMap(),
) {
    init {
        require(id.isNotBlank() && subject.isNotBlank() && summary.isNotBlank()) { "事件四键不得为空" }
    }
}

/** 候选写入结果：未人批的 CONFIRMED 一律拒写（766 七条检查项）；写盘失败另报。 */
internal sealed class RecordWrite {
    data class Admitted(val id: String) : RecordWrite()
    data class Rejected(val reasons: List<UnknownRule>) : RecordWrite()
    data class WriteFailed(val file: String) : RecordWrite()
}

/** 智能闭环账本：候选/事实、信念、冲突、事件四本都在这一处读写。 */
internal class LoopLedger(private val wsRoot: File) {

    val dir: File = LedgerFiles.dirOf(wsRoot)

    /** 769 只读原型：候选事实/证据/实体落三张表（world_entity / world_fact / world_evidence）。 */
    val proto: WorldProtoStore = WorldProtoStore(wsRoot)

    fun fileOf(name: String): File =
        if (name == LedgerFiles.RECORDS) proto.tableFile(WorldTable.FACT) else File(dir, name)

    fun events(): List<LoopEvent> = readLines(LedgerFiles.EVENTS).mapNotNull(::parseEvent)

    fun records(): List<LoopRecord> {
        val evs = proto.evidence().associateBy { it.id }
        return latestById(proto.facts().filter { it.origin == "ledger" }).map { toLoopRecord(it, evs) }
    }

    /** 同一 id 只取事务时间最新的一版（补证追加新版本事实行后不重复计数）。 */
    private fun latestById(facts: List<WorldFact>): List<WorldFact> {
        val byId = LinkedHashMap<String, WorldFact>()
        facts.forEach { f ->
            val prev = byId[f.id]
            if (prev == null || f.recordedAtMs >= prev.recordedAtMs) byId[f.id] = f
        }
        return byId.values.toList()
    }

    /**
     * 第一千四百五十一批 · 用户补证：在原候选后追加证据（同 id 追加新版本事实行，最新版生效；
     * 旧版本仍可供按事务时间回放）。状态 / 批准位 / 值一律不改（不改主判定）；证据必须可跳；
     * 写失败返回 false（不抛）。
     */
    @Synchronized
    fun amendEvidence(recordId: String, extra: List<Evidence>, nowMs: Long): Boolean {
        if (recordId.isBlank() || extra.isEmpty() || nowMs < 0L) return false
        if (extra.any { !LoopRefs.jumpable(it.locator()) }) return false
        val existing = records().firstOrNull { it.id == recordId } ?: return false
        val latestFact = proto.findFact(recordId) ?: return false
        if (latestFact.origin != "ledger") return false
        val added = ArrayList<Evidence>()
        extra.forEach { ev ->
            if (existing.evidence.none { same(it, ev) } && added.none { same(it, ev) }) added += ev
        }
        if (added.isEmpty()) return true
        val updated = existing.copy(
            evidence = existing.evidence + added,
            time = BItemp(existing.time.validTimeMs, nowMs),
        )
        val base = existing.evidence.size
        val evsOk = added.withIndex().all { (offset, ev) ->
            proto.importEvidence(protoEvidenceOf(updated, ev, base + offset))
        }
        if (!evsOk) return false
        return proto.importFact(toProtoFact(updated))
    }

    private fun same(a: Evidence, b: Evidence): Boolean =
        a.kind == b.kind && a.ref == b.ref && a.line == b.line && a.digest == b.digest

    fun beliefs(): List<BeliefRecord> = readLines(LedgerFiles.BELIEFS).mapNotNull(::parseBelief)

    fun conflicts(): List<ConflictRecord> = readLines(LedgerFiles.CONFLICTS).mapNotNull(::parseConflict)

    /** 事件入账（append-only；重复 id 由调用方判重，这里照写不静默丢）。 */
    @Synchronized
    fun appendEvent(event: LoopEvent): Boolean = appendLine(LedgerFiles.EVENTS, eventToJson(event).toString())

    /**
     * 候选/记录入账：默认 UNKNOWN；要写 CONFIRMED 必须过 766 七条检查，否则拒写（返回原因）。
     */
    @Synchronized
    fun admit(record: LoopRecord, resolvedConflictIds: Set<String> = emptySet()): RecordWrite {
        val bad = UnknownRules.check(record, resolvedConflictIds)
        if (record.status == LoopStatus.CONFIRMED && bad.isNotEmpty()) return RecordWrite.Rejected(bad)
        val fact = toProtoFact(record)
        val written = fact.evidenceIds.mapIndexedNotNull { idx, _ ->
            val ev = record.evidence.getOrNull(idx)?.let { protoEvidenceOf(record, it, idx) }
            ev?.takeIf { proto.importEvidence(it) }
        }
        if (written.size != fact.evidenceIds.size) return RecordWrite.WriteFailed(LedgerFiles.RECORDS)
        return if (proto.importFact(fact)) {
            RecordWrite.Admitted(record.id)
        } else {
            RecordWrite.WriteFailed(LedgerFiles.RECORDS)
        }
    }

    /** 观察者认知单独落账（与 world_fact 物理分开存：766 §三）。 */
    @Synchronized
    fun appendBelief(belief: BeliefRecord): Boolean = appendLine(LedgerFiles.BELIEFS, beliefToJson(belief).toString())

    @Synchronized
    fun appendConflict(conflict: ConflictRecord): Boolean =
        appendLine(LedgerFiles.CONFLICTS, conflictToJson(conflict).toString())

    // ── 769 三张表映射（LoopRecord ↔ world_fact / world_evidence）─────────────────

    private fun toProtoFact(r: LoopRecord): WorldFact = WorldFact(
        id = r.id,
        term = r.term.name,
        subject = r.subject,
        predicate = r.predicate,
        value = r.value,
        validFromMs = r.time.validTimeMs,
        validToMs = null,
        recordedAtMs = r.time.transactionTimeMs,
        status = when (r.status) {
            LoopStatus.UNKNOWN -> ProtoStatus.UNKNOWN
            LoopStatus.CONFIRMED -> ProtoStatus.CONFIRMED
            LoopStatus.CONFLICT -> ProtoStatus.CONFLICT
        },
        provenance = r.provenance.wire,
        approvedByUser = r.approvedByUser,
        requiresHumanApproval = r.requiresHumanApproval,
        conflictsWithId = r.conflictsWithId,
        supersededById = r.supersededById,
        note = r.note,
        evidenceIds = r.evidence.indices.map { "ev:${r.id}:$it" },
        origin = "ledger",
    )

    private fun protoEvidenceOf(r: LoopRecord, ev: Evidence, idx: Int): WorldEvidence {
        val parsed = LoopRefs.parse(ev.ref)
        val doc: String
        val line: Int
        if (parsed != null && parsed.kind == RefKind.FILE) {
            doc = parsed.target
            line = if (ev.line > 0) ev.line else parsed.line
        } else if (ev.kind == "file" && ev.ref.startsWith("file:")) {
            val body = ev.ref.removePrefix("file:")
            val cut = body.lastIndexOf(':')
            val tail = if (cut > 0) body.substring(cut + 1).toIntOrNull() else null
            doc = if (tail != null) body.substring(0, cut) else body
            line = if (ev.line > 0) ev.line else (tail ?: 0)
        } else {
            doc = ev.ref
            line = 0
        }
        return WorldEvidence("ev:${r.id}:$idx", r.id, doc, line, "", r.time.transactionTimeMs)
    }

    private fun toLoopRecord(f: WorldFact, evs: Map<String, WorldEvidence>): LoopRecord {
        val term = SchemaTerm.entries.firstOrNull { it.name == f.term } ?: SchemaTerm.EVENT
        val status = LoopStatus.entries.firstOrNull { it.wire == f.status.wire } ?: LoopStatus.UNKNOWN
        val prov = Provenance.entries.firstOrNull { it.wire == f.provenance } ?: Provenance.LLM
        val evidence = f.evidenceIds.mapNotNull { evs[it] }.map { e ->
            val scheme = if (e.doc.substringBefore(':').contains('/')) null else LoopRefs.parse(e.doc)?.kind
            if (scheme != null && scheme != RefKind.FILE) Evidence(scheme.wire, e.doc, 0, e.quote)
            else Evidence("file", "file:" + e.doc, e.line, e.quote)
        }
        return LoopRecord(
            id = f.id,
            term = term,
            subject = f.subject,
            predicate = f.predicate,
            value = f.value,
            time = BItemp(f.validFromMs, f.recordedAtMs),
            status = status,
            provenance = prov,
            evidence = evidence,
            approvedByUser = f.approvedByUser,
            requiresHumanApproval = f.requiresHumanApproval,
            conflictsWithId = f.conflictsWithId,
            supersededById = f.supersededById,
            note = f.note,
        )
    }

    // ── 双时间查询（766 §二：两轴正交，分开可查）────────────────────────────────

    /** 按有效时间问「那时世界里是不是这样」（晚录入但 validTime 早的也看得见）。 */
    fun eventsByValid(validTimeMs: Long): List<LoopEvent> =
        events().filter { it.time.validTimeMs <= validTimeMs }

    /** 按事务时间回放「系统当时知道什么」。 */
    fun eventsByTransaction(txMs: Long): List<LoopEvent> =
        events().filter { it.time.transactionTimeMs <= txMs }

    /** 双轴同时限：validTime ≤ validMs 且 transactionTime ≤ txMs。 */
    fun eventsAsOf(validMs: Long, txMs: Long): List<LoopEvent> =
        events().filter { it.time.validTimeMs <= validMs && it.time.transactionTimeMs <= txMs }

    fun recordsAsOf(validMs: Long, txMs: Long): List<LoopRecord> {
        val evs = proto.evidence().associateBy { it.id }
        val known = proto.facts().filter {
            it.origin == "ledger" && it.validFromMs <= validMs && it.recordedAtMs <= txMs
        }
        return latestById(known).map { toLoopRecord(it, evs) }
    }

    /**
     * 某 subject+predicate 在 (validMs, txMs) 这一刻的现行记录：
     * 纠错/撤销后的旧值（supersededById 指向的新记录已在 txMs 前被系统知道）不再当现行值。
     */
    fun currentRecord(subject: String, predicate: String, validMs: Long, txMs: Long): LoopRecord? {
        val all = records().filter { it.time.transactionTimeMs <= txMs }
        val knownIds = all.filter { it.subject == subject && it.predicate == predicate && it.time.validTimeMs <= validMs }
            .map { it.id }.toSet()
        val superseded = all.filter { it.supersededById != null && it.supersededById in knownIds }.map { it.id }.toSet()
        return all.filter {
            it.subject == subject && it.predicate == predicate && it.time.validTimeMs <= validMs && it.id !in superseded
        }.maxByOrNull { it.time.transactionTimeMs }
    }

    private fun readLines(name: String): List<String> {
        val f = fileOf(name)
        if (!f.isFile) return emptyList()
        return runCatching { f.readLines(Charsets.UTF_8) }.getOrDefault(emptyList())
    }

    private fun appendLine(name: String, line: String): Boolean = runCatching {
        val f = fileOf(name)
        f.parentFile?.mkdirs()
        f.appendText(line + "\n", Charsets.UTF_8)
    }.onFailure {
        RunLog.log("智能闭环：账没落上（$name）——${it.javaClass.simpleName}: ${it.message}")
    }.isSuccess

    private fun parseEvent(raw: String): LoopEvent? {
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val id = o.optString("id")
        val kind = LoopEventKind.entries.firstOrNull { it.wire == o.optString("kind") } ?: return null
        val term = SchemaTerm.entries.firstOrNull { it.name == o.optString("term") } ?: SchemaTerm.EVENT
        val subject = o.optString("subject")
        val summary = o.optString("summary")
        if (id.isBlank() || subject.isBlank() || summary.isBlank()) return null
        return LoopEvent(
            id = id,
            kind = kind,
            term = term,
            subject = subject,
            summary = summary,
            time = BItemp(o.optLong("valid", 0L), o.optLong("tx", 0L)),
            status = statusOf(o.optString("status")),
            evidence = evidenceFrom(o.optJSONArray("ev")),
            fields = fieldsFrom(o.optJSONObject("fields")),
        )
    }

    private fun parseBelief(raw: String): BeliefRecord? {
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val id = o.optString("id")
        val observer = o.optString("observer")
        val proposition = o.optString("proposition")
        val state = BeliefState.entries.firstOrNull { it.wire == o.optString("state") } ?: return null
        if (id.isBlank() || observer.isBlank() || proposition.isBlank()) return null
        return BeliefRecord(
            id = id,
            observer = observer,
            proposition = proposition,
            beliefState = state,
            time = BItemp(o.optLong("valid", 0L), o.optLong("tx", 0L)),
            learnedFrom = o.optString("from"),
            conflictWithId = o.optString("cw").ifBlank { null },
            evidence = evidenceFrom(o.optJSONArray("ev")),
        )
    }

    private fun parseConflict(raw: String): ConflictRecord? {
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val id = o.optString("id")
        val target = o.optString("target")
        val code = o.optString("code")
        val verdict = ConflictVerdict.entries.firstOrNull { it.name == o.optString("verdict") } ?: return null
        if (id.isBlank() || target.isBlank() || code.isBlank()) return null
        return ConflictRecord(
            id = id,
            target = target,
            code = code,
            verdict = verdict,
            beforeText = o.optString("beforeText"),
            beforeEvidence = evidenceFrom(o.optJSONArray("beforeEv")),
            nowText = o.optString("nowText"),
            nowEvidence = evidenceFrom(o.optJSONArray("nowEv")),
            time = BItemp(o.optLong("valid", 0L), o.optLong("tx", 0L)),
            resolved = o.optBoolean("resolved", false),
            resolutionRef = o.optString("resRef"),
            traceRef = o.optString("traceRef"),
        )
    }

    private fun statusOf(wire: String): LoopStatus =
        LoopStatus.entries.firstOrNull { it.wire == wire } ?: LoopStatus.UNKNOWN

    private fun fieldsFrom(o: JSONObject?): Map<String, String> {
        if (o == null) return emptyMap()
        val out = LinkedHashMap<String, String>()
        val it = o.keys()
        while (it.hasNext()) {
            val k = it.next()
            out[k] = o.optString(k)
        }
        return out
    }

    companion object {
        fun eventToJson(e: LoopEvent): JSONObject {
            val fields = JSONObject()
            e.fields.forEach { (k, v) -> fields.put(k, v) }
            return JSONObject()
                .put("v", 1)
                .put("id", e.id)
                .put("kind", e.kind.wire)
                .put("term", e.term.name)
                .put("subject", e.subject)
                .put("summary", e.summary)
                .put("valid", e.time.validTimeMs)
                .put("tx", e.time.transactionTimeMs)
                .put("status", e.status.wire)
                .put("ev", evidenceToJson(e.evidence))
                .put("fields", fields)
        }

        fun beliefToJson(b: BeliefRecord): JSONObject = JSONObject()
            .put("v", 1)
            .put("id", b.id)
            .put("observer", b.observer)
            .put("proposition", b.proposition)
            .put("state", b.beliefState.wire)
            .put("valid", b.time.validTimeMs)
            .put("tx", b.time.transactionTimeMs)
            .put("from", b.learnedFrom)
            .put("cw", b.conflictWithId.orEmpty())
            .put("ev", evidenceToJson(b.evidence))

        fun conflictToJson(c: ConflictRecord): JSONObject = JSONObject()
            .put("v", 1)
            .put("id", c.id)
            .put("target", c.target)
            .put("code", c.code)
            .put("verdict", c.verdict.name)
            .put("beforeText", c.beforeText)
            .put("beforeEv", evidenceToJson(c.beforeEvidence))
            .put("nowText", c.nowText)
            .put("nowEv", evidenceToJson(c.nowEvidence))
            .put("valid", c.time.validTimeMs)
            .put("tx", c.time.transactionTimeMs)
            .put("resolved", c.resolved)
            .put("resRef", c.resolutionRef)
            .put("traceRef", c.traceRef)

        fun evidenceToJson(list: List<Evidence>): JSONArray {
            val arr = JSONArray()
            list.forEach { e ->
                arr.put(
                    JSONObject()
                        .put("kind", e.kind)
                        .put("ref", e.ref)
                        .put("line", e.line)
                        .put("digest", e.digest),
                )
            }
            return arr
        }

        fun evidenceFrom(arr: JSONArray?): List<Evidence> {
            if (arr == null) return emptyList()
            val out = ArrayList<Evidence>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val ref = o.optString("ref")
                if (ref.isBlank()) continue
                out += Evidence(o.optString("kind"), ref, o.optInt("line", 0), o.optString("digest"))
            }
            return out
        }
    }
}