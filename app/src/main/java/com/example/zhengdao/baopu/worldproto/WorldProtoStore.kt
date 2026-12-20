// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百六十九批 · 世界状态只读原型 · 三张表存储与查询（纯数据层，零 Android）。
// 落盘目录 <工作区>/记忆/世界原型/，只有 world_entity.jsonl / world_fact.jsonl / world_evidence.jsonl
// 三个文件；append-only、坏行跳过、写失败不抛只记日志。
package com.example.zhengdao.baopu.worldproto

import com.example.zhengdao.baopu.MemoryLayout
import com.example.zhengdao.core.RunLog
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

internal object WorldProtoFiles {
    const val DIR = "世界原型"

    fun dirOf(wsRoot: File): File = File(MemoryLayout.memoryDir(wsRoot), DIR)

    fun fileOf(wsRoot: File, table: WorldTable): File = File(dirOf(wsRoot), table.file)
}

internal class WorldProtoStore(private val wsRoot: File) {

    fun tableFile(table: WorldTable): File = WorldProtoFiles.fileOf(wsRoot, table)

    /** 三张表的落盘文件（固定三张，顺序＝枚举顺序）。 */
    fun allTables(): List<File> = WorldTable.entries.map { tableFile(it) }

    fun entities(): List<WorldEntity> = readLines(WorldTable.ENTITY).mapNotNull(::parseEntity)

    fun facts(): List<WorldFact> = readLines(WorldTable.FACT).mapNotNull(::parseFact)

    fun evidence(): List<WorldEvidence> = readLines(WorldTable.EVIDENCE).mapNotNull(::parseEvidence)

    /** 导入实体（按 id 去重：已存在不重写）。 */
    @Synchronized
    fun importEntity(entity: WorldEntity): Boolean {
        if (entities().any { it.id == entity.id }) return true
        return append(WorldTable.ENTITY, entityToJson(entity).toString())
    }

    @Synchronized
    fun importEntities(items: List<WorldEntity>): Int = items.count { importEntity(it) }

    /** 导入证据（按 id 去重）。 */
    @Synchronized
    fun importEvidence(item: WorldEvidence): Boolean {
        if (evidence().any { it.id == item.id }) return true
        return append(WorldTable.EVIDENCE, evidenceToJson(item).toString())
    }

    @Synchronized
    fun importEvidenceList(items: List<WorldEvidence>): Int = items.count { importEvidence(it) }

    /**
     * 导入事实（append-only；不提交确认）：候选默认 UNKNOWN；未人批却 CONFIRMED 一律拒写；
     * CONFIRMED 必须带证据。写失败返回 false（不抛）。
     */
    @Synchronized
    fun importFact(fact: WorldFact): Boolean {
        if (fact.status == ProtoStatus.CONFIRMED) {
            if (!fact.approvedByUser || fact.evidenceIds.isEmpty()) return false
        }
        return append(WorldTable.FACT, factToJson(fact).toString())
    }

    /** 按 id 找最新一条（同 id 后写覆盖前写）。 */
    fun findFact(id: String): WorldFact? = facts().lastOrNull { it.id == id }

    fun findEvidence(id: String): WorldEvidence? = evidence().lastOrNull { it.id == id }

    /** 有效时间轴：valid_from ≤ validMs < valid_to（valid_to 空＝仍有效）。 */
    fun factsByValid(validMs: Long): List<WorldFact> = facts().filter { it.validAt(validMs) }

    /** 事务时间轴：系统在 txMs 时已经知道的事实（recorded_at ≤ txMs）。 */
    fun factsByTransaction(txMs: Long): List<WorldFact> = facts().filter { it.recordedAtMs <= txMs }

    /** 双时间同时限：两条轴一起限。 */
    fun factsAsOf(validMs: Long, txMs: Long): List<WorldFact> =
        facts().filter { it.recordedAtMs <= txMs && it.validAt(validMs) }

    /**
     * 现行事实：在 (validMs, txMs) 看到的每个 subject+predicate 取最新一条；
     * 若该条已被 txMs 前已知的新值取代（supersededById 指向已知 id），旧条不再当现行。
     */
    fun currentFacts(validMs: Long, txMs: Long): List<WorldFact> {
        val seen = factsAsOf(validMs, txMs)
        val knownIds = seen.map { it.id }.toSet()
        val superseded = seen.filter { it.supersededById != null && it.supersededById in knownIds }.map { it.id }.toSet()
        return seen.filter { it.id !in superseded }
            .groupBy { it.subject to it.predicate }
            .values
            .mapNotNull { g -> g.maxByOrNull { it.recordedAtMs } }
            .sortedBy { it.id }
    }

    /** 只读快照：实体表全量＋双时间筛选后的现行事实＋这些事实的证据。 */
    fun queryAt(validMs: Long, txMs: Long): WorldProtoSnapshot {
        val current = currentFacts(validMs, txMs)
        val ids = current.flatMap { it.evidenceIds }.toSet()
        return WorldProtoSnapshot(
            validMs = validMs,
            txMs = txMs,
            entities = entities(),
            facts = current,
            evidence = evidence().filter { it.id in ids || it.factId in current.map { f -> f.id } },
        )
    }

    /**
     * 证据回跳：定位到文件＋行号并读出原文；有引文时必须与原文一致才算 ok。
     * 返回 null 表示证据 id 不存在。
     */
    fun jump(evidenceId: String): EvidenceJump? {
        val e = findEvidence(evidenceId) ?: return null
        return jumpEvidence(e)
    }

    fun jumpEvidence(e: WorldEvidence): EvidenceJump {
        val ref = e.ref()
        val f = File(e.doc).let { if (it.isAbsolute) it else File(wsRoot, e.doc) }
        if (!f.isFile) return EvidenceJump(false, ref, "", "文件不存在")
        val lines = runCatching { f.readLines(Charsets.UTF_8) }.getOrDefault(emptyList())
        if (e.line <= 0 || e.line > lines.size) return EvidenceJump(false, ref, "", "行号越界")
        val text = lines[e.line - 1]
        if (e.quote.isNotBlank() && !text.contains(e.quote)) {
            return EvidenceJump(false, ref, text, "引文与原文不一致")
        }
        return EvidenceJump(true, ref, text)
    }

    private fun readLines(table: WorldTable): List<String> {
        val f = tableFile(table)
        if (!f.isFile) return emptyList()
        return runCatching { f.readLines(Charsets.UTF_8) }.getOrDefault(emptyList())
    }

    private fun append(table: WorldTable, line: String): Boolean = runCatching {
        val f = tableFile(table)
        f.parentFile?.mkdirs()
        f.appendText(line + "\n", Charsets.UTF_8)
    }.onFailure {
        RunLog.log("世界原型：表没落上（${table.file}）——${it.javaClass.simpleName}: ${it.message}")
    }.isSuccess

    private fun parseEntity(raw: String): WorldEntity? {
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val id = o.optString("id")
        val name = o.optString("name")
        if (id.isBlank() || name.isBlank()) return null
        return WorldEntity(id, name, o.optString("kind").ifBlank { "entity" }, o.optLong("tx", 0L))
    }

    private fun parseFact(raw: String): WorldFact? {
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val id = o.optString("id")
        val subject = o.optString("subject")
        val predicate = o.optString("predicate")
        if (id.isBlank() || subject.isBlank() || predicate.isBlank()) return null
        val status = ProtoStatus.entries.firstOrNull { it.wire == o.optString("status") } ?: ProtoStatus.UNKNOWN
        val validTo = if (o.has("validTo") && !o.isNull("validTo")) o.optLong("validTo") else null
        return WorldFact(
            id = id,
            term = o.optString("term").ifBlank { "EVENT" },
            subject = subject,
            predicate = predicate,
            value = o.optString("value"),
            validFromMs = o.optLong("validFrom", 0L),
            validToMs = validTo,
            recordedAtMs = o.optLong("tx", 0L),
            status = status,
            provenance = o.optString("prov").ifBlank { "llm" },
            approvedByUser = o.optBoolean("user", false),
            requiresHumanApproval = o.optBoolean("needUser", false),
            conflictsWithId = o.optString("cw").ifBlank { null },
            supersededById = o.optString("sup").ifBlank { null },
            note = o.optString("note"),
            evidenceIds = stringList(o.optJSONArray("ev")),
            origin = o.optString("origin").ifBlank { "candidate" },
        )
    }

    private fun parseEvidence(raw: String): WorldEvidence? {
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val id = o.optString("id")
        val factId = o.optString("fact")
        val doc = o.optString("doc")
        if (id.isBlank() || factId.isBlank() || doc.isBlank()) return null
        return WorldEvidence(
            id = id,
            factId = factId,
            doc = doc,
            line = o.optInt("line", 0),
            quote = o.optString("quote"),
            recordedAtMs = o.optLong("tx", 0L),
        )
    }

    private fun stringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = ArrayList<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i)
            if (s.isNotBlank()) out += s
        }
        return out
    }

    companion object {
        fun entityToJson(e: WorldEntity): JSONObject = JSONObject()
            .put("v", 1).put("id", e.id).put("name", e.name).put("kind", e.kind).put("tx", e.recordedAtMs)

        fun factToJson(f: WorldFact): JSONObject {
            val ev = JSONArray()
            f.evidenceIds.forEach { ev.put(it) }
            val o = JSONObject()
                .put("v", 1).put("id", f.id).put("term", f.term).put("subject", f.subject)
                .put("predicate", f.predicate).put("value", f.value)
                .put("validFrom", f.validFromMs).put("tx", f.recordedAtMs)
                .put("status", f.status.wire).put("prov", f.provenance)
                .put("user", f.approvedByUser).put("needUser", f.requiresHumanApproval)
                .put("cw", f.conflictsWithId.orEmpty()).put("sup", f.supersededById.orEmpty())
                .put("note", f.note).put("ev", ev).put("origin", f.origin)
            if (f.validToMs == null) o.put("validTo", JSONObject.NULL) else o.put("validTo", f.validToMs)
            return o
        }

        fun evidenceToJson(e: WorldEvidence): JSONObject = JSONObject()
            .put("v", 1).put("id", e.id).put("fact", e.factId).put("doc", e.doc)
            .put("line", e.line).put("quote", e.quote).put("tx", e.recordedAtMs)
    }
}