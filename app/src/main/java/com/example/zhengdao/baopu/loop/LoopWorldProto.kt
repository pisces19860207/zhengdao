// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 × 第七百六十九批：段A 的世界状态/判定/冲突入账投影到 769 三张表。
// 只写候选（默认 UNKNOWN / CONFLICT），不确认、不推演；证据带文件行或 sim 定位。
package com.example.zhengdao.baopu.loop

import com.example.zhengdao.baopu.worldproto.ProtoStatus
import com.example.zhengdao.baopu.worldproto.WorldEntity
import com.example.zhengdao.baopu.worldproto.WorldEvidence
import com.example.zhengdao.baopu.worldproto.WorldFact

internal object LoopWorldProto {

    private const val WORLD_MODEL_DOC = "app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt"
    private const val SUBJECT_WORLD = "world-state"
    private const val SUBJECT_SIM = "world-sim"

    /** 一轮世界状态只读入 769：实体 world-state＋活动/重量/方向三条事实＋WorldModel 文件行证据。 */
    fun recordWorldState(ledger: LoopLedger, read: WorldStateRead, time: BItemp): List<String> {
        val store = ledger.proto
        store.importEntity(WorldEntity("ent:" + SUBJECT_WORLD, SUBJECT_WORLD, "state", time.transactionTimeMs))
        val rows = listOf(
            Triple("activity", read.activityGrades.joinToString("/").ifBlank { "无" }, 238),
            Triple("weight", read.weightMassSource.ifBlank { "无" } + "｜" + read.weightVolume.joinToString("/"), 189),
            Triple("rank", read.rankDirection.ifBlank { "无" }, 196),
        )
        val out = ArrayList<String>()
        rows.forEach { (predicate, value, line) ->
            val factId = "ws:${time.transactionTimeMs}:$predicate"
            val evId = "ev:$factId"
            val ev = WorldEvidence(evId, factId, WORLD_MODEL_DOC, line, "", time.transactionTimeMs)
            val fact = WorldFact(
                id = factId, term = SchemaTerm.STATE.name, subject = SUBJECT_WORLD, predicate = predicate,
                value = value, validFromMs = time.validTimeMs, validToMs = null,
                recordedAtMs = time.transactionTimeMs, status = ProtoStatus.UNKNOWN,
                provenance = Provenance.SYSTEM.wire, evidenceIds = listOf(evId), origin = "world-state",
            )
            store.importEvidence(ev)
            if (store.importFact(fact)) out += factId
        }
        return out
    }

    /** 本轮推演判定入 769：一条 verdict 事实（PASS/UNKNOWN 记 UNKNOWN，CONFLICT 记 CONFLICT）。 */
    fun recordVerdict(ledger: LoopLedger, nowMs: Long, check: ConflictCheck, time: BItemp): String {
        val factId = "vfact:$nowMs"
        val evId = "ev:$factId"
        val store = ledger.proto
        val status = if (check.verdict == ConflictVerdict.CONFLICT) ProtoStatus.CONFLICT else ProtoStatus.UNKNOWN
        store.importEvidence(WorldEvidence(evId, factId, "sim:verdict@$nowMs", 0, "", time.transactionTimeMs))
        val fact = WorldFact(
            id = factId, term = SchemaTerm.EVENT.name, subject = SUBJECT_SIM, predicate = "verdict",
            value = check.verdict.cn, validFromMs = time.validTimeMs, validToMs = null,
            recordedAtMs = time.transactionTimeMs, status = status, provenance = Provenance.SYSTEM.wire,
            note = check.reason, evidenceIds = listOf(evId), origin = "verdict",
        )
        store.importFact(fact)
        return factId
    }

    /** 一条冲突入 769：id 已存在不重写；带两边证据（非文件定位原样存 doc，行号 0）。 */
    fun recordConflict(ledger: LoopLedger, c: ConflictRecord, time: BItemp): String {
        val factId = "cfact:" + c.id
        val store = ledger.proto
        if (store.findFact(factId) != null) return factId
        val evs = (c.beforeEvidence + c.nowEvidence).mapIndexed { idx, e ->
            WorldEvidence("ev:$factId:$idx", factId, docOf(e), e.line, "", time.transactionTimeMs)
        }
        store.importEvidenceList(evs)
        val fact = WorldFact(
            id = factId, term = SchemaTerm.EVENT.name, subject = SUBJECT_SIM, predicate = c.code,
            value = c.line(), validFromMs = time.validTimeMs, validToMs = null,
            recordedAtMs = time.transactionTimeMs, status = ProtoStatus.CONFLICT,
            provenance = Provenance.SYSTEM.wire, conflictsWithId = c.id,
            evidenceIds = evs.map { it.id }, origin = "conflict",
        )
        store.importFact(fact)
        return factId
    }

    private fun docOf(e: Evidence): String {
        val ref = e.ref
        if (ref.startsWith("file:")) return ref.removePrefix("file:")
        return ref
    }
}