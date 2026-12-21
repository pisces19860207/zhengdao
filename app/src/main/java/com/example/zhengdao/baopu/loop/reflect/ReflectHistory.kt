// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十五批 · 776 反思回放「真实历史快照」：把回放两端拆成三路独立真源——
//   ① 实际决策时保存的输入快照（决策快照.jsonl，append-only）
//   ② 真源当时可见版本（world_fact 双时间 currentFacts(validMs, txMs)）
//   ③ 实际生效规则版本（规则版本.jsonl，append-only；无账用声明基线 v1）
// 旧 simVerdictTrace 把两端设成同一个值 ⇒ 三类差量必然无差量（自证），本件取而代之。
// 任一路读不到 ⇒ absent/unknown，不记「无差量」。既有 ReflectionGate / Reconciler / Schema 一字未改。
package com.example.zhengdao.baopu.loop.reflect

import com.example.zhengdao.baopu.loop.BItemp
import com.example.zhengdao.baopu.loop.ConflictCheck
import com.example.zhengdao.baopu.loop.LedgerFiles
import com.example.zhengdao.baopu.worldproto.WorldProtoStore
import com.example.zhengdao.core.RunLog
import java.io.File
import org.json.JSONObject

/** 决策时保存的输入快照（真历史一端）。recordedAtTxMs＝实际落账时刻，与决策自报的 decisionTxMs 分开。 */
internal data class DecisionSnapshot(
    val decisionId: String,
    val stepId: String,
    val ruleUsed: RuleVersion,
    val valueUsed: String,
    val decisionValidMs: Long,
    val decisionTxMs: Long,
    val recordedAtTxMs: Long,
    val sourceRef: String,
)

/** 决策快照账：append-only，落 <工作区>/记忆/智能闭环/决策快照.jsonl。 */
internal class DecisionSnapshotLedger(private val wsRoot: File) {

    val dir: File = LedgerFiles.dirOf(wsRoot)

    fun file(): File = File(dir, SNAPSHOT)

    @Synchronized
    fun record(s: DecisionSnapshot): Boolean = runCatching {
        val f = file()
        f.parentFile?.mkdirs()
        f.appendText(toJson(s).toString() + "\n", Charsets.UTF_8)
    }.onFailure {
        RunLog.log("智能闭环：决策快照没落上——${it.javaClass.simpleName}: ${it.message}")
    }.isSuccess

    fun read(decisionId: String): DecisionSnapshot? = all().lastOrNull { it.decisionId == decisionId }

    fun all(): List<DecisionSnapshot> {
        val f = file()
        if (!f.isFile) return emptyList()
        return runCatching { f.readLines(Charsets.UTF_8).mapNotNull(::parse) }.getOrDefault(emptyList())
    }

    private fun parse(raw: String): DecisionSnapshot? {
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val id = o.optString("decisionId")
        if (id.isBlank()) return null
        return DecisionSnapshot(
            decisionId = id,
            stepId = o.optString("stepId"),
            ruleUsed = RuleVersion(o.optString("ruleId"), o.optString("ruleVer")),
            valueUsed = o.optString("valueUsed"),
            decisionValidMs = o.optLong("valid", 0L),
            decisionTxMs = o.optLong("tx", 0L),
            recordedAtTxMs = o.optLong("at", 0L),
            sourceRef = o.optString("ref"),
        )
    }

    companion object {
        const val SNAPSHOT = "决策快照.jsonl"

        fun toJson(s: DecisionSnapshot): JSONObject = JSONObject()
            .put("v", 1)
            .put("decisionId", s.decisionId)
            .put("stepId", s.stepId)
            .put("ruleId", s.ruleUsed.ruleId)
            .put("ruleVer", s.ruleUsed.version)
            .put("valueUsed", s.valueUsed)
            .put("valid", s.decisionValidMs)
            .put("tx", s.decisionTxMs)
            .put("at", s.recordedAtTxMs)
            .put("ref", s.sourceRef)
    }
}

/** 实际生效规则版本：append-only 的 规则版本.jsonl；空账用声明基线，未知规则 ⇒ null（unknown）。 */
internal object RuleVersionSource {

    const val FILE = "规则版本.jsonl"
    const val DEFAULT_RULE_ID = "loop.conflict.sim"
    val BASELINE: RuleVersion = RuleVersion(DEFAULT_RULE_ID, "v1")

    fun effectiveAt(wsRoot: File, ruleId: String, txMs: Long): RuleVersion? {
        val f = File(LedgerFiles.dirOf(wsRoot), FILE)
        var found: RuleVersion? = null
        if (f.isFile) {
            runCatching { f.readLines(Charsets.UTF_8) }.getOrDefault(emptyList()).forEach { raw ->
                val o = runCatching { JSONObject(raw) }.getOrNull() ?: return@forEach
                val id = o.optString("ruleId")
                val version = o.optString("version")
                val at = o.optLong("at", -1L)
                if (id == ruleId && version.isNotBlank() && at in 0..txMs) found = RuleVersion(id, version)
            }
        }
        return found ?: if (ruleId == DEFAULT_RULE_ID) BASELINE else null
    }

    @Synchronized
    fun record(wsRoot: File, ruleId: String, version: String, atTxMs: Long): Boolean = runCatching {
        val f = File(LedgerFiles.dirOf(wsRoot), FILE)
        f.parentFile?.mkdirs()
        f.appendText(
            JSONObject().put("v", 1).put("ruleId", ruleId).put("version", version).put("at", atTxMs).toString() + "\n",
            Charsets.UTF_8,
        )
    }.onFailure {
        RunLog.log("智能闭环：规则版本没落上——${it.javaClass.simpleName}: ${it.message}")
    }.isSuccess
}

/** 真源当时可见版本（从 world_fact 双时间读出，不是拿同一值构造）。 */
internal data class TruthReading(
    val value: String,
    val validFromMs: Long,
    val validToMs: Long?,
    val factId: String,
)

/** 回放输入：Ready＝三路真源齐；Absent＝任一路缺，不记无差量。 */
internal sealed class ReplayInput {
    data class Ready(
        val trace: DecisionTrace,
        val snapshot: DecisionSnapshot,
        val truth: TruthReading,
        val ruleInForce: RuleVersion,
    ) : ReplayInput()

    data class Absent(val reason: String) : ReplayInput()
}

/** 回放结局：Reported＝落了回放账；Absent＝无快照/真源不可见，未落账。 */
internal sealed class ReplayOutcome {
    data class Reported(val report: ReflectionReport) : ReplayOutcome()
    data class Absent(val reason: String) : ReplayOutcome()
}

/** 三路真源读口：所有 file:行 在 [SNAPSHOT_SOURCE] / [TRUTH_SOURCE] / [RULE_SOURCE]。 */
internal object ReflectReplaySource {

    const val SNAPSHOT_SOURCE = "app/src/main/java/com/example/zhengdao/baopu/loop/reflect/ReflectHistory.kt:DecisionSnapshotLedger"
    const val TRUTH_SOURCE = "app/src/main/java/com/example/zhengdao/baopu/loop/LoopWorldProto.kt:45"
    const val RULE_SOURCE = "app/src/main/java/com/example/zhengdao/baopu/loop/reflect/ReflectHistory.kt:RuleVersionSource"

    /** 真源当时可见版本：world_fact 的 currentFacts(validMs, txMs)，缺 / 不可见 ⇒ null。 */
    fun truthAt(wsRoot: File, subject: String, predicate: String, validMs: Long, txMs: Long): TruthReading? {
        val fact = WorldProtoStore(wsRoot).currentFacts(validMs, txMs)
            .filter { it.subject == subject && it.predicate == predicate }
            .maxByOrNull { it.recordedAtMs }
            ?: return null
        return TruthReading(fact.value, fact.validFromMs, fact.validToMs, fact.id)
    }

    /** 三路独立读：快照 / 真源 / 规则，任何一路缺就 Absent。 */
    fun traceOf(wsRoot: File, decisionId: String, nowMs: Long): ReplayInput {
        val snap = DecisionSnapshotLedger(wsRoot).read(decisionId)
            ?: return ReplayInput.Absent("无历史快照（$decisionId）")
        val truth = truthAt(wsRoot, "world-sim", "verdict", snap.decisionValidMs, snap.decisionTxMs)
            ?: return ReplayInput.Absent("真源当时不可见（valid=${snap.decisionValidMs} tx=${snap.decisionTxMs}）")
        val rule = RuleVersionSource.effectiveAt(wsRoot, snap.ruleUsed.ruleId, snap.decisionTxMs)
            ?: return ReplayInput.Absent("规则版本不可知（${snap.ruleUsed.ruleId}）")
        val step = DecisionStep(
            stepId = snap.stepId,
            ruleUsed = snap.ruleUsed,
            ruleInForce = rule,
            valueUsed = snap.valueUsed,
            valueAtSource = truth.value,
            validFromMs = truth.validFromMs,
            validToMs = truth.validToMs,
            recordedAtTxMs = snap.recordedAtTxMs,
            decisionValidMs = snap.decisionValidMs,
            decisionTxMs = snap.decisionTxMs,
        )
        return ReplayInput.Ready(
            DecisionTrace(decisionId, snap.valueUsed, listOf(step)),
            snap, truth, rule,
        )
    }
}

/** 真历史回放服务：决策当口录快照；回放时读三路真源，缺则 Absent 不落账。 */
internal object ReflectHistoryService {

    /** 决策当口：把真实输入落进 决策快照.jsonl；两端不在此处同值构造。 */
    fun snapshotAtDecision(
        wsRoot: File,
        decisionId: String,
        stepId: String,
        ruleUsed: RuleVersion,
        valueUsed: String,
        decisionValidMs: Long,
        decisionTxMs: Long,
        recordedAtTxMs: Long,
        sourceRef: String,
    ): Boolean = DecisionSnapshotLedger(wsRoot).record(
        DecisionSnapshot(
            decisionId, stepId, ruleUsed, valueUsed, decisionValidMs, decisionTxMs, recordedAtTxMs, sourceRef,
        ),
    )

    /**
     * 收工判定：先按真实输入录一份决策快照，再回放读三路真源。
     * 值/规则/时点各自独立落盘；回放端不拿同一值构造双端。缺快照/真源 ⇒ Absent 不记无差量。
     */
    fun settleReplay(wsRoot: File, nowMs: Long, check: ConflictCheck, time: BItemp): ReplayOutcome {
        val decisionId = "verdict:$nowMs"
        val ruleUsed = RuleVersionSource.effectiveAt(wsRoot, RuleVersionSource.DEFAULT_RULE_ID, nowMs)
            ?: RuleVersionSource.BASELINE
        snapshotAtDecision(
            wsRoot = wsRoot,
            decisionId = decisionId,
            stepId = "step:sim-verdict@$nowMs",
            ruleUsed = ruleUsed,
            valueUsed = check.verdict.cn,
            decisionValidMs = time.validTimeMs,
            decisionTxMs = time.transactionTimeMs,
            recordedAtTxMs = nowMs,
            sourceRef = ReflectReplaySource.TRUTH_SOURCE,
        )
        return replayFromHistory(wsRoot, decisionId, nowMs)
    }

    /** 回放：Ready 才 reconcile→Gate→落账；Absent 不记无差量。 */
    fun replayFromHistory(wsRoot: File, decisionId: String, nowMs: Long): ReplayOutcome = when (
        val input = ReflectReplaySource.traceOf(wsRoot, decisionId, nowMs)
    ) {
        is ReplayInput.Absent -> ReplayOutcome.Absent(input.reason)
        is ReplayInput.Ready -> ReplayOutcome.Reported(ReflectionService.replayAndRecord(wsRoot, input.trace, nowMs))
    }

    /** 只读一行回显（WorldModel/SimStep 门面可达）：不落账、不改判，缺则 absent 行。 */
    fun replayLine(wsRoot: File, decisionId: String, nowMs: Long): String = when (
        val input = ReflectReplaySource.traceOf(wsRoot, decisionId, nowMs)
    ) {
        is ReplayInput.Absent -> "[反思回放] absent｜${input.reason}｜不记无差量"
        is ReplayInput.Ready -> {
            val report = ReflectReconciler.reconcile(input.trace)
            "[反思回放] step=${input.snapshot.stepId}｜规则 ${input.snapshot.ruleUsed.label()}→${input.ruleInForce.label()}" +
                "｜取值 ${input.snapshot.valueUsed}→${input.truth.value}｜差量 ${report.diffCount()}" +
                "｜快照 ${ReflectReplaySource.SNAPSHOT_SOURCE}｜真源 ${ReflectReplaySource.TRUTH_SOURCE}"
        }
    }
}
