// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百五十一批 · 776 队列消费闭环（错题 / 缺口两队列的消费端，收工后台旁路）。
//
// 四件事：
//   ① 生命周期消费：待处理 → 处理中 → 已解 / 驳回；终态退出在队清单（见 LoopQueues）；
//   ② 用户补证据：候选（缺口队列）补证 → 候选证据更新（状态/值/批准位不动）；
//   ③ 冲突消解：御批账有最终裁定（批/驳）→ 错题出队并带可跳裁定落点；
//   ④ 处理失败：处理中写盘失败 → 回待处理重新入队（重入次数 +1）。
//   ⑤ 崩溃恢复（1476）：PROCESSING 带持久化租约；收工消费前把过期 PROCESSING 回收为 PENDING。
// 全在收工后台跑；不改主判定、不改段C 约束、不改候选状态。
package com.example.zhengdao.baopu.loop

import com.example.zhengdao.baopu.agent.RoyalDecision
import com.example.zhengdao.baopu.agent.RoyalDecisionLedger
import com.example.zhengdao.baopu.agent.RoyalVerdict
import com.example.zhengdao.core.RunLog
import java.io.File

/** 一轮队列消费的读数（测试/日志用）。 */
internal data class QueueConsumeReport(
    val resolved: Int = 0,
    val rejected: Int = 0,
    val requeued: Int = 0,
    val recovered: Int = 0,
)

/** 候选补证结局（闭集）。 */
internal enum class EvidenceSupplyResult(val cn: String) {
    UPDATED("候选已补证并出队"),
    NO_ITEM("没有待处理的对应缺口条目"),
    INVALID("证据不可跳或候选不存在"),
    WRITE_FAILED("写入失败已重新入队"),
}

/** 某条在队条目本轮应收束到的终态与可跳落点。 */
private data class QueueDisposition(val terminal: QueueState, val ref: String, val note: String)

/** 队列消费闭环：补证更新候选、裁定后出队、失败重入；只动队列与候选证据，不改主判定。 */
internal object LoopQueueClose {

    /** 找这条冲突在御批账里的最终裁定（只认批/驳；搁置不算消解）。 */
    fun adjudicationOf(conflict: ConflictRecord, decisions: List<RoyalDecision>): RoyalDecision? {
        val key = LoopEscalation.opinionConflictOf(conflict).id
        return decisions.filter {
            (it.cardKey == key || it.opinionId == key) &&
                (it.verdict == RoyalVerdict.APPROVE || it.verdict == RoyalVerdict.REJECT)
        }.maxByOrNull { it.atMs }
    }

    /** 裁定落点（可跳账行）：ledger:御批.jsonl#<卡键>。 */
    fun adjudicationRef(decision: RoyalDecision): String =
        "ledger:" + RoyalDecisionLedger.FILE_NAME + "#" + decision.cardKey

    /**
     * 收工扫一轮：把在队「待处理」条目里已能收束的逐条 claim → resolve/reject；
     * 写盘失败则 fail 回待处理重入。条件未满足的条目留在待处理，不空转。
     */
    fun consume(
        wsRoot: File,
        nowMs: Long,
        decisions: List<RoyalDecision> = RoyalDecisionLedger.replay(),
        queues: LoopQueues = LoopQueues(wsRoot),
    ): QueueConsumeReport {
        val ledger = LoopLedger(wsRoot)
        // 1476：消费前先回收已过期的 PROCESSING（幂等，不加 attempts，不覆盖失败原因/备注）。
        val recovered = queues.recoverExpired(nowMs)
        val pending = (queues.wrong() + queues.gap()).filter { it.state == QueueState.PENDING }
        var resolved = 0
        var rejected = 0
        var requeued = 0
        pending.forEach { item ->
            val disp = runCatching { dispositionOf(item, ledger, decisions) }.getOrNull() ?: return@forEach
            when (applyDisposition(queues, item, disp, nowMs)) {
                QueueState.RESOLVED -> resolved++
                QueueState.REJECTED -> rejected++
                QueueState.PENDING -> requeued++
                else -> Unit
            }
        }
        return QueueConsumeReport(resolved, rejected, requeued, recovered)
    }

    /**
     * 用户补证据：缺口队列里 key=cand:<candidateId> 的条目 claim → 候选追加证据 →
     * resolve 出队并指向候选账行。补证落账失败 ⇒ fail 回待处理重入；状态/值/批准位不动。
     */
    fun supplyEvidence(
        wsRoot: File,
        candidateId: String,
        extra: List<Evidence>,
        nowMs: Long,
        queues: LoopQueues = LoopQueues(wsRoot),
        writeEvidence: ((LoopLedger, String, List<Evidence>, Long) -> Boolean)? = null,
    ): EvidenceSupplyResult {
        val ledger = LoopLedger(wsRoot)
        val key = "cand:$candidateId"
        val item = queues.gap().firstOrNull { it.key == key } ?: return EvidenceSupplyResult.NO_ITEM
        if (item.state != QueueState.PENDING) return EvidenceSupplyResult.NO_ITEM
        if (extra.isEmpty() || extra.any { !LoopRefs.jumpable(it.locator()) }) return EvidenceSupplyResult.INVALID
        if (ledger.records().none { it.id == candidateId }) return EvidenceSupplyResult.INVALID
        val lease = queues.claimLease(item.kind, item.key, nowMs) ?: return EvidenceSupplyResult.WRITE_FAILED
        val owner = lease.owner
        val written = runCatching {
            writeEvidence?.invoke(ledger, candidateId, extra, nowMs)
                ?: ledger.amendEvidence(candidateId, extra, nowMs)
        }.getOrDefault(false)
        if (!written) return requeueEvidence(queues, item, nowMs, "补证落账失败", owner)
        val ref = "ledger:" + LedgerFiles.RECORDS + "#" + candidateId
        val done = runCatching { queues.resolve(item.kind, item.key, ref, nowMs, owner) }.getOrDefault(false)
        if (!done) return requeueEvidence(queues, item, nowMs, "出队落账失败", owner)
        return EvidenceSupplyResult.UPDATED
    }

    private fun requeueEvidence(
        queues: LoopQueues,
        item: QueueItem,
        nowMs: Long,
        reason: String,
        leaseOwner: String,
    ): EvidenceSupplyResult {
        runCatching { queues.fail(item.kind, item.key, reason, nowMs, leaseOwner) }
        safeLog("智能队列：补证处理失败已重新入队 " + item.kind.cn + "｜" + item.key)
        return EvidenceSupplyResult.WRITE_FAILED
    }

    private fun safeLog(line: String) {
        runCatching { RunLog.log(line) }
    }

    private fun dispositionOf(item: QueueItem, ledger: LoopLedger, decisions: List<RoyalDecision>): QueueDisposition? {
        if (item.key.startsWith("conflict:")) {
            return conflictDisposition(item.key.removePrefix("conflict:"), ledger, decisions)
        }
        if (item.key.startsWith("cand:")) {
            return candidateDisposition(item.key.removePrefix("cand:"), ledger)
        }
        return null
    }

    private fun conflictDisposition(
        conflictId: String,
        ledger: LoopLedger,
        decisions: List<RoyalDecision>,
    ): QueueDisposition? {
        val conflict = ledger.conflicts().firstOrNull { it.id == conflictId } ?: return null
        val decision = adjudicationOf(conflict, decisions)
        if (decision != null) {
            val ref = adjudicationRef(decision)
            return if (decision.verdict == RoyalVerdict.APPROVE) {
                QueueDisposition(QueueState.RESOLVED, ref, "")
            } else {
                QueueDisposition(QueueState.REJECTED, ref, "裁定：" + decision.verdict.cn)
            }
        }
        if (conflict.resolved && LoopRefs.jumpable(conflict.resolutionRef)) {
            return QueueDisposition(QueueState.RESOLVED, conflict.resolutionRef, "")
        }
        return null
    }

    private fun candidateDisposition(candidateId: String, ledger: LoopLedger): QueueDisposition? {
        val rec = ledger.records().firstOrNull { it.id == candidateId } ?: return null
        if (rec.status != LoopStatus.CONFIRMED) return null
        return QueueDisposition(QueueState.RESOLVED, "ledger:" + LedgerFiles.RECORDS + "#" + candidateId, "")
    }

    private fun applyDisposition(
        queues: LoopQueues,
        item: QueueItem,
        disp: QueueDisposition,
        nowMs: Long,
    ): QueueState? {
        val lease = queues.claimLease(item.kind, item.key, nowMs) ?: return null
        val owner = lease.owner
        val ok = runCatching {
            when (disp.terminal) {
                QueueState.RESOLVED -> queues.resolve(item.kind, item.key, disp.ref, nowMs, owner)
                QueueState.REJECTED -> queues.reject(item.kind, item.key, disp.note, nowMs, disp.ref, owner)
                else -> false
            }
        }.getOrDefault(false)
        if (ok) return disp.terminal
        val back = runCatching { queues.fail(item.kind, item.key, "解决落账失败", nowMs, owner) }.getOrDefault(false)
        if (!back) return null
        safeLog("智能队列：处理失败已重新入队 " + item.kind.cn + "｜" + item.key)
        return QueueState.PENDING
    }
}

/** 队列闭环只读回显（门面 WorldModel.loopQueue 经中性口转发本行；只读不写盘）。 */
internal object LoopQueueStatus {

    fun line(rootPath: String?): String {
        if (rootPath.isNullOrBlank()) return "[队列闭环] absent｜无工作区"
        return runCatching { summary(LoopQueues(File(rootPath))) }
            .getOrElse { "[队列闭环] 读不出（" + it.javaClass.simpleName + "）" }
    }

    private fun summary(q: LoopQueues): String =
        "[队列闭环] " + part("错题", q.all(QueueKind.WRONG)) + "｜" + part("缺口", q.all(QueueKind.GAP))

    private fun part(label: String, items: List<QueueItem>): String =
        label + " 待" + items.count { it.state == QueueState.PENDING } +
            "/处" + items.count { it.state == QueueState.PROCESSING } +
            "/解" + items.count { it.state == QueueState.RESOLVED } +
            "/驳" + items.count { it.state == QueueState.REJECTED }
}
