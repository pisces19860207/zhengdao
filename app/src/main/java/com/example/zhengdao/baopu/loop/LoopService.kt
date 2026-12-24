// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段A · 收工入账编排（后台旁路，不参与 ran 计数，零新增入口）。
//
// 输入只有三样：工作区根、本轮时刻、会话号；世界状态默认经 [LoopWorldState] 只读。
// 输出全部落 <工作区>/记忆/智能闭环/ 的账本与两队列；世界状态/判定/冲突/候选投影进
// 769 三张表（world_entity / world_fact / world_evidence）；另有段B 回放账一行。
// 未消解冲突 ≥1 时经 537 既有通道把冲突送进决策中心「御案·冲突组」。
// 本文件不做推演、不写正式确认、不改判据/拓扑；段C 的提案/双审/人批在 loop.evo 子包。
package com.example.zhengdao.baopu.loop

import com.example.zhengdao.baopu.MemoryLayout
import com.example.zhengdao.baopu.agent.OpinionWiring
import com.example.zhengdao.baopu.agent.RoyalDecisionLedger
import com.example.zhengdao.baopu.inspect.OpinionConflict
import com.example.zhengdao.baopu.loop.evo.EvoApprovalTxn
import com.example.zhengdao.baopu.loop.evo.EvoAutoProposal
import com.example.zhengdao.baopu.loop.evo.EvoLedger
import com.example.zhengdao.baopu.loop.evo.EvoParamKey
import com.example.zhengdao.baopu.loop.reflect.ReplayOutcome
import com.example.zhengdao.baopu.loop.reflect.ReflectHistoryService
import com.example.zhengdao.baopu.loop.reflect.RuleVersionSource
import com.example.zhengdao.baopu.worldmodel.WorldSimRuntime
import com.example.zhengdao.core.RunLog
import java.io.File

/** 一次收工入账的结局（测试与日志用；不参与注入/拓扑）。 */
internal data class SettleOutcome(
    val verdict: ConflictVerdict,
    val eventsAdded: Int,
    val conflictsAdded: Int,
    val wrongAdded: Int,
    val gapAdded: Int,
    val surfaced: Int,
    val escalation: List<EscalationThreshold>,
    val replaysAdded: Int = 0,
    val queueResolved: Int = 0,
    val queueRejected: Int = 0,
    val queueRequeued: Int = 0,
)

/** 智能闭环段A 的全部生产动作都从这两个函数进出（收工入账 / 候选提议）。 */
internal object LoopService {

    /** 每轮收工：事件入账 → 世界状态只读入账 → 推演 trace 冲突判定 → 两队列 → 上浮。 */
    fun settle(
        wsRoot: File,
        nowMs: Long,
        sessionId: Long?,
        world: () -> WorldStateRead = { LoopWorldState.read() },
        productsDir: File = MemoryLayout.productsDir(wsRoot),
        surface: (List<OpinionConflict>, Long) -> Int = { list, at -> OpinionWiring.recordConflicts(list, at) },
        settleReplay: (File, Long, ConflictCheck, BItemp) -> ReplayOutcome = { root, at, check, bt ->
            ReflectHistoryService.settleReplay(root, at, check, bt)
        },
    ): SettleOutcome {
        val ledger = LoopLedger(wsRoot)
        val queues = LoopQueues(wsRoot)
        val time = BItemp(nowMs, nowMs)
        // 1446：收工旁路顺带把上次半途中断的审批事务补写齐（幂等、只按已落盘批准记录补）
        runCatching { EvoApprovalTxn.recover(wsRoot, nowMs) }.getOrNull()?.let { report ->
            if (report.recovered.isNotEmpty()) {
                RunLog.log("智能闭环：段C 审批未完成事务已恢复 " + report.recovered.joinToString(","))
            }
        }
        var events = recordRound(ledger, nowMs, sessionId, time)
        val read = runCatching(world).getOrNull()
        if (read != null) events += appendWorldEvent(ledger, read, time, nowMs)
        val sim = recordSim(ledger, queues, read?.sim, time, nowMs)
        events += sim.eventsAdded
        // 1464：规则首次生效/真变更时落 规则版本.jsonl；空账不再静默回落基线，缺路 ⇒ Absent。
        val ruleRecorded = runCatching { RuleVersionSource.ensureRecorded(wsRoot, nowMs) }.getOrDefault(false)
        // 1466：只有回放真返回 Reported 才计 1；Absent 或抛异常都不计（旧 .isSuccess 把「没抛异常」误当「已回放」）。
        val replay = ruleRecorded && runCatching {
            settleReplay(wsRoot, nowMs, sim.check, time)
        }.getOrNull() is ReplayOutcome.Reported

        val conflicts = ledger.conflicts()
        val decisions = RoyalDecisionLedger.replay()
        val unresolved = LoopEscalation.unresolved(conflicts, decisions)
        val tally = LoopEscalation.tallyOf(ledger, decisions)
        val reasonLimit = runCatching { EvoLedger(wsRoot).effectiveValue(EvoParamKey.UNKNOWN_RATIO_LIMIT) }
            .getOrDefault(LoopEscalation.UNKNOWN_RATIO_LIMIT)
        val conflictMin = LoopEscalation.conflictMinOf(wsRoot)
        val reasons = LoopEscalation.evaluate(tally, reasonLimit, conflictMin)
        // 1447：上浮动作与门槛同一份生效值——档 2/3 时 1 条冲突既不记上浮事件，也不进决策中心。
        val surfaced = if (reasons.contains(EscalationThreshold.CONFLICT_UNRESOLVED)) {
            runCatching {
                LoopEscalation.surfaceUnresolved(unresolved, productsDir, nowMs, surface)
            }.getOrDefault(0)
        } else 0
        events += recordEscalation(ledger, reasons, unresolved.size, time)
        // 1469：真实触发（UNKNOWN 占比越生效阈值＋786 改前/改后判分报告）→ 自动生成待批提案；
        // 只产 PENDING_HUMAN，绝不自动批准，缺报告或缺真实反例时零写盘。
        runCatching { EvoAutoProposal.consider(wsRoot, tally, reasons, nowMs) }
            .onFailure { RunLog.log("智能闭环：自动提案生成失败（" + it.javaClass.simpleName + ": " + it.message + "）") }
        // 1451：收工旁路消费两队列——已可收束的（补证/裁定）claim→出队，失败回待处理重入；不改主判定
        val queueReport = runCatching { LoopQueueClose.consume(wsRoot, nowMs, decisions) }
            .onFailure { runCatching { RunLog.log("智能队列：消费闭环失败（" + it.javaClass.simpleName + ": " + it.message + "）") } }
            .getOrDefault(QueueConsumeReport())
        return SettleOutcome(
            sim.verdict, events, sim.conflictsAdded, sim.wrongAdded, sim.gapAdded, surfaced, reasons,
            if (replay) 1 else 0,
            queueResolved = queueReport.resolved,
            queueRejected = queueReport.rejected,
            queueRequeued = queueReport.requeued,
        )
    }

    /**
     * 候选事实入账（默认 UNKNOWN；要 CONFIRMED 必须过 766 七条检查，否则拒写）。
     * 待审（UNKNOWN）进缺口队列，冲突（CONFLICT）进错题队列；两队列物理分本。
     */
    fun propose(wsRoot: File, record: LoopRecord, resolvedConflictIds: Set<String> = emptySet()): RecordWrite {
        val ledger = LoopLedger(wsRoot)
        val queues = LoopQueues(wsRoot)
        val write = ledger.admit(record, resolvedConflictIds)
        if (write !is RecordWrite.Admitted) return write
        val ref = "ledger:" + LedgerFiles.RECORDS + "#" + record.id
        val ev = record.evidence.ifEmpty { listOf(Evidence("ledger", ref)) }
        val target = record.subject + "." + record.predicate
        when (record.status) {
            LoopStatus.UNKNOWN -> queues.addGap("cand:" + record.id, target, "候选待审：" + record.value, ref, ev, record.time)
            LoopStatus.CONFLICT -> queues.addWrong("cand:" + record.id, target, "候选冲突：" + record.value, ref, ev, record.time)
            LoopStatus.CONFIRMED -> Unit
        }
        return write
    }

    private data class SimOutcome(
        val check: ConflictCheck,
        val verdict: ConflictVerdict,
        val conflictsAdded: Int,
        val wrongAdded: Int,
        val gapAdded: Int,
        val eventsAdded: Int,
    )

    private fun recordRound(ledger: LoopLedger, nowMs: Long, sessionId: Long?, time: BItemp): Int {
        val id = "ev:round:" + (sessionId ?: "-") + ":" + nowMs
        if (ledger.events().any { it.id == id }) return 0
        val ev = LoopEvent(
            id = id,
            kind = LoopEventKind.ROUND_SETTLED,
            subject = "session",
            summary = "收工落账（session=" + (sessionId ?: "-") + "）",
            time = time,
            evidence = listOf(Evidence("run", "run:session=" + (sessionId ?: "-") + "@" + nowMs)),
            fields = mapOf("sessionId" to (sessionId?.toString() ?: "")),
        )
        return if (ledger.appendEvent(ev)) 1 else 0
    }

    private fun appendWorldEvent(ledger: LoopLedger, read: WorldStateRead, time: BItemp, nowMs: Long): Int {
        val id = "ev:world:" + nowMs
        if (ledger.events().any { it.id == id }) return 0
        val sim = read.sim
        val fields = LinkedHashMap<String, String>()
        fields["activityGrades"] = read.activityGrades.joinToString(",")
        fields["activityWindow"] = read.activityWindow
        fields["activitySource"] = read.activitySource
        fields["weightSource"] = read.weightMassSource
        fields["weightVolume"] = read.weightVolume.joinToString(",")
        fields["rankDirection"] = read.rankDirection
        fields["simCode"] = sim?.code.orEmpty()
        fields["simBeats"] = (sim?.beats ?: 0).toString()
        fields["simCalled"] = (sim?.called ?: 0).toString()
        fields["simConflicts"] = (sim?.conflicts?.size ?: 0).toString()
        fields["simAbsent"] = (sim?.absent ?: 0).toString()
        fields["simPending"] = (sim?.pending ?: 0).toString()
        fields["protoFacts"] = LoopWorldProto.recordWorldState(ledger, read, time).joinToString(",")
        val summary = "世界状态只读：活动=" + read.activityGrades.joinToString("/").ifBlank { "无" } +
            "｜重量=" + read.weightMassSource.ifBlank { "无" } +
            "｜方向=" + read.rankDirection.ifBlank { "无" } +
            "｜最近推演=" + (sim?.code ?: "无")
        val ev = LoopEvent(
            id = id,
            kind = LoopEventKind.WORLD_STATE,
            term = SchemaTerm.STATE,
            subject = "world-state",
            summary = summary,
            time = time,
            evidence = listOf(
                Evidence("file", "file:app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt", 238),
                Evidence("file", "file:app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt", 189),
                Evidence("file", "file:app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt", 196),
            ),
            fields = fields,
        )
        return if (ledger.appendEvent(ev)) 1 else 0
    }

    private fun recordSim(
        ledger: LoopLedger,
        queues: LoopQueues,
        sim: WorldSimRuntime.SimReading?,
        time: BItemp,
        nowMs: Long,
    ): SimOutcome {
        val check = LoopConflictGate.fromSimTrace(sim, time)
        var conflictsAdded = 0
        var wrongAdded = 0
        val known = ledger.conflicts().map { it.id }.toSet()
        check.conflicts.forEach { c ->
            if (c.id !in known && ledger.appendConflict(c)) conflictsAdded++
            val factId = LoopWorldProto.recordConflict(ledger, c, time)
            val added = queues.addWrong(
                key = "conflict:" + c.id,
                target = c.target,
                summary = c.line(),
                ref = "ledger:" + LedgerFiles.RECORDS + "#" + factId,
                evidence = c.beforeEvidence + c.nowEvidence,
                time = time,
            )
            if (added) wrongAdded++
        }
        val verdictFact = LoopWorldProto.recordVerdict(ledger, nowMs, check, time)
        val verdictId = "ev:verdict:" + nowMs
        var eventsAdded = 0
        if (ledger.events().none { it.id == verdictId }) {
            val ev = LoopEvent(
                id = verdictId,
                kind = LoopEventKind.CONFLICT,
                subject = "world-sim",
                summary = check.verdict.cn + "｜" + check.reason,
                time = time,
                evidence = listOf(Evidence("sim", "sim:verdict@" + nowMs)),
            )
            if (ledger.appendEvent(ev)) eventsAdded++
        }
        var gapAdded = 0
        if (check.verdict == ConflictVerdict.UNKNOWN) {
            val added = queues.addGap(
                key = "sim:" + (sim?.code ?: "absent"),
                target = "world-sim",
                summary = check.reason,
                ref = "ledger:" + LedgerFiles.RECORDS + "#" + verdictFact,
                evidence = listOf(Evidence("sim", "sim:absent@" + nowMs)),
                time = time,
            )
            if (added) gapAdded++
        }
        return SimOutcome(check, check.verdict, conflictsAdded, wrongAdded, gapAdded, eventsAdded)
    }

    private fun recordEscalation(
        ledger: LoopLedger,
        reasons: List<EscalationThreshold>,
        unresolved: Int,
        time: BItemp,
    ): Int {
        val last = ledger.events().lastOrNull { it.kind == LoopEventKind.ESCALATION }?.fields?.get("thresholds").orEmpty()
        val nowKey = reasons.joinToString(",") { it.name }
        if (nowKey == last) return 0
        if (nowKey.isEmpty() && last.isEmpty()) return 0
        val summary = if (nowKey.isEmpty()) "上浮解除" else "上浮：" + reasons.joinToString("、") { it.cn }
        val ev = LoopEvent(
            id = "ev:esc:" + time.transactionTimeMs + ":" + nowKey.hashCode(),
            kind = LoopEventKind.ESCALATION,
            subject = "escalation",
            summary = summary,
            time = time,
            evidence = listOf(Evidence("ledger", "ledger:" + LedgerFiles.CONFLICTS + "#unresolved=" + unresolved)),
            fields = mapOf("thresholds" to nowKey, "unresolved" to unresolved.toString()),
        )
        return if (ledger.appendEvent(ev)) 1 else 0
    }
}