// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十五批 · 776 反思回放「真实历史快照」：把回放两端拆成三路独立真源——
//   ① 实际决策时保存的输入快照（决策快照.jsonl，append-only，含判断时刻原始输入）
//   ② 真源当时可见版本（world_fact 双时间 currentFacts(validMs, txMs)）
//   ③ 实际生效规则版本（规则版本.jsonl，append-only；生产在规则首次生效/变更时真写）
// 旧 simVerdictTrace 把两端设成同一个值 ⇒ 三类差量必然无差量（自证），本件取而代之。
// 第一千四百六十四批返修：1445 的 truthAt 读到的正是本轮 recordVerdict() 刚写的 verdict 事实
// （world_fact 里 origin="verdict"），两端仍是同一次判定。现按 WorldFact.origin 分账：
// 真源只认既有独立事实（candidate/ledger/world-state 等），明确排除 origin="verdict"；
// 空账不再静默回落基线，缺一路 ⇒ absent/unknown，不记「无差量」。
// 任一路读不到 ⇒ absent/unknown，不记「无差量」。既有 ReflectionGate / Reconciler / Schema 一字未改。
package com.example.zhengdao.baopu.loop.reflect

import com.example.zhengdao.baopu.loop.BItemp
import com.example.zhengdao.baopu.loop.ConflictCheck
import com.example.zhengdao.baopu.loop.LedgerFiles
import com.example.zhengdao.baopu.worldproto.WorldProtoStore
import com.example.zhengdao.core.RunLog
import java.io.File
import org.json.JSONObject

/**
 * 决策时保存的输入快照（真历史一端）。recordedAtTxMs＝实际落账时刻，与决策自报的 decisionTxMs 分开。
 * rawInput＝判断时刻的原始输入（verdict + reason + 冲突明细），不是只留一个结论 verdict。
 */
internal data class DecisionSnapshot(
    val decisionId: String,
    val stepId: String,
    val ruleUsed: RuleVersion,
    val valueUsed: String,
    val decisionValidMs: Long,
    val decisionTxMs: Long,
    val recordedAtTxMs: Long,
    val sourceRef: String,
    val rawInput: String = "",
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
            rawInput = o.optString("raw"),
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
            .put("raw", s.rawInput)
    }
}

/**
 * 实际生效规则版本：append-only 的 规则版本.jsonl。
 * 1445 的空账静默回落 BASELINE 已被拆掉：账里没有就是 null（unknown），回放必须 absent。
 * 生产在规则首次生效 / 版本变更时由 [ensureRecorded] 真写一条，无变化则不重复记。
 */
internal object RuleVersionSource {

    const val FILE = "规则版本.jsonl"
    const val DEFAULT_RULE_ID = "loop.conflict.sim"
    /** 代码里当前规则口径的版本；改判据结构/口径必须抬这一格，生产下次生效即落账。 */
    const val CURRENT_VERSION = "v1"
    val BASELINE: RuleVersion = RuleVersion(DEFAULT_RULE_ID, CURRENT_VERSION)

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
        return found
    }

    /**
     * 生产写入口：规则首次生效（空账）写基线，声明版本与账里现行版本不同（真实变更）写新版本；
     * 无变化不写、不伪造差量。返回 true 表示账里在 txMs 时已有声明版本。
     */
    fun ensureRecorded(
        wsRoot: File,
        nowMs: Long,
        declaredVersion: String = CURRENT_VERSION,
        ruleId: String = DEFAULT_RULE_ID,
    ): Boolean {
        if (effectiveAt(wsRoot, ruleId, nowMs)?.version == declaredVersion) return true
        return record(wsRoot, ruleId, declaredVersion, nowMs)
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

/**
 * 真源当时可见版本（从 world_fact 既有独立事实双时间读出，不是拿同一值构造）。
 * subject/predicate/value/factId 四件齐全，truth 记录可追到事实 ID，不再指源码文件位置。
 */
internal data class TruthReading(
    val value: String,
    val validFromMs: Long,
    val validToMs: Long?,
    val factId: String,
    val subject: String,
    val predicate: String,
    val origin: String,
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

/**
 * 回放结局：Reported＝计算成功且落盘成功；PersistFailed＝计算成功但落盘失败（不算成功，不混成 Reported）；
 * Absent＝无快照/真源不可见，未落账。
 */
internal sealed class ReplayOutcome {
    data class Reported(val report: ReflectionReport) : ReplayOutcome()
    data class PersistFailed(val report: ReflectionReport, val reason: String) : ReplayOutcome()
    data class Absent(val reason: String) : ReplayOutcome()
}

/** 三路真源读口：定位用账本/事实 ID，不再拿源码文件位置冒充真源。 */
internal object ReflectReplaySource {

    const val SNAPSHOT_SOURCE = "决策快照.jsonl"
    const val TRUTH_SOURCE = "world_fact"
    const val RULE_SOURCE = RuleVersionSource.FILE
    /** 本轮判定自己写进 world_fact 的 origin；真源必须排除这一路，否则又是同一次判定。 */
    const val OWN_VERDICT_ORIGIN = "verdict"

    /**
     * 真源当时可见版本：world_fact 既有独立事实的 currentFacts(validMs, txMs)。
     * 明确排除 origin="verdict"（本轮 recordVerdict 写的事实），缺 / 不可见 ⇒ null。
     */
    fun truthAt(wsRoot: File, subject: String, predicate: String, validMs: Long, txMs: Long): TruthReading? {
        // 先在双时间轴上排除本轮判定，再取现行：不能等 currentFacts 合并完再过滤，
        // 否则同 tx 的本轮判定会在分组里顶掉独立事实，真源又变回同一次判定。
        val seen = WorldProtoStore(wsRoot).factsAsOf(validMs, txMs)
            .filter { it.subject == subject && it.predicate == predicate && it.origin != OWN_VERDICT_ORIGIN }
        val knownIds = seen.map { it.id }.toSet()
        val superseded = seen.filter { it.supersededById != null && it.supersededById in knownIds }.map { it.id }.toSet()
        val fact = seen.filter { it.id !in superseded }.maxByOrNull { it.recordedAtMs }
            ?: return null
        return TruthReading(
            fact.value, fact.validFromMs, fact.validToMs, fact.id,
            fact.subject, fact.predicate, fact.origin,
        )
    }

    /** 三路独立读：快照 / 真源 / 规则，任何一路缺就 Absent。 */
    fun traceOf(wsRoot: File, decisionId: String, nowMs: Long): ReplayInput {
        val snap = DecisionSnapshotLedger(wsRoot).read(decisionId)
            ?: return ReplayInput.Absent("无历史快照（$decisionId）")
        if (snap.rawInput.isBlank()) return ReplayInput.Absent("快照缺判断时刻原始输入（$decisionId）")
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
        rawInput: String,
    ): Boolean = DecisionSnapshotLedger(wsRoot).record(
        DecisionSnapshot(
            decisionId, stepId, ruleUsed, valueUsed, decisionValidMs, decisionTxMs, recordedAtTxMs, sourceRef, rawInput,
        ),
    )

    /**
     * 收工判定：先按真实输入录一份决策快照（含判断时刻原始输入），再回放读三路真源。
     * 规则版本账缺 ⇒ Absent，不静默落基线；真源只认独立事实，不取本轮 recordVerdict() 的判定。
     */
    fun settleReplay(wsRoot: File, nowMs: Long, check: ConflictCheck, time: BItemp): ReplayOutcome {
        val decisionId = "verdict:$nowMs"
        val ruleUsed = RuleVersionSource.effectiveAt(wsRoot, RuleVersionSource.DEFAULT_RULE_ID, nowMs)
            ?: return ReplayOutcome.Absent("规则版本不可知（${RuleVersionSource.DEFAULT_RULE_ID}）")
        val rawInput = buildString {
            append("verdict=").append(check.verdict.cn)
            append("｜reason=").append(check.reason)
            append("｜conflicts=").append(check.conflicts.joinToString(",") { it.id + "@" + it.code })
        }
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
            rawInput = rawInput,
        )
        return replayFromHistory(wsRoot, decisionId, nowMs)
    }

    /** 1465：把落账结局原样映射，落盘失败单列 PersistFailed，绝不包成 Reported。 */
    private fun outcomeOf(recorded: ReplayRecordOutcome): ReplayOutcome = when (recorded) {
        is ReplayRecordOutcome.Recorded -> ReplayOutcome.Reported(recorded.report)
        is ReplayRecordOutcome.PersistFailed -> ReplayOutcome.PersistFailed(recorded.report, recorded.reason)
    }

    /** 回放：Ready 才 reconcile→Gate→落账；Absent 不记无差量；落盘失败显式失败。 */
    fun replayFromHistory(wsRoot: File, decisionId: String, nowMs: Long): ReplayOutcome = when (
        val input = ReflectReplaySource.traceOf(wsRoot, decisionId, nowMs)
    ) {
        is ReplayInput.Absent -> ReplayOutcome.Absent(input.reason)
        is ReplayInput.Ready -> outcomeOf(ReflectionService.replayAndRecord(wsRoot, input.trace, nowMs))
    }

    /** 只读一行回显（WorldModel/SimStep 门面可达）：不落账、不改判，缺则 absent 行。 */
    fun replayLine(wsRoot: File, decisionId: String, nowMs: Long): String = when (
        val input = ReflectReplaySource.traceOf(wsRoot, decisionId, nowMs)
    ) {
        is ReplayInput.Absent -> "[反思回放] absent｜${input.reason}｜不记无差量"
        is ReplayInput.Ready -> {
            val report = ReflectReconciler.reconcile(input.trace)
            val truth = input.truth
            "[反思回放] step=${input.snapshot.stepId}｜规则 ${input.snapshot.ruleUsed.label()}→${input.ruleInForce.label()}" +
                "｜取值 ${input.snapshot.valueUsed}→${truth.value}｜差量 ${report.diffCount()}" +
                "｜快照 ${ReflectReplaySource.SNAPSHOT_SOURCE}#${input.snapshot.decisionId}" +
                "｜真源 ${truth.subject}/${truth.predicate}#${truth.factId}=${truth.value}（${truth.origin}）" +
                "｜规则账 ${ReflectReplaySource.RULE_SOURCE}#${input.ruleInForce.label()}"
        }
    }

    /**
     * 1465 落盘门禁的只读取证行（WorldModel/SimStep 门面可达）：不落账、不改判、不重放 append。
     * 三路齐 + 三行过门禁 + 回放账有本次 decisionId/at 行 ⇒ 已落盘；
     * 三路齐 + 过门禁但账上无行 ⇒ 落盘失败（计算成功但回放账没落上）；三路缺 ⇒ absent。
     * 当口的真结局由 [ReplayOutcome] 给出；本行只是事后从已落盘文件取证。
     */
    fun persistGateLine(wsRoot: File, decisionId: String, nowMs: Long): String = when (
        val input = ReflectReplaySource.traceOf(wsRoot, decisionId, nowMs)
    ) {
        is ReplayInput.Absent -> "[反思回放] absent｜${input.reason}｜不记无差量"
        is ReplayInput.Ready -> {
            val bad = ReflectionGate.violations(ReflectReconciler.reconcile(input.trace))
            when {
                bad.isNotEmpty() -> "[反思回放] 门禁未过｜${bad.map { it.code }}"
                ReflectLedger(wsRoot).records().any { it.decisionId == decisionId && it.replayedAtMs == nowMs } ->
                    "[反思回放] 已落盘｜计算成功且落盘成功｜账=${LedgerFiles.REPLAY}｜快照 ${ReflectReplaySource.SNAPSHOT_SOURCE}"
                else -> "[反思回放] 落盘失败｜计算成功但回放账无行｜账=${LedgerFiles.REPLAY}｜快照 ${ReflectReplaySource.SNAPSHOT_SOURCE}"
            }
        }
    }
}
