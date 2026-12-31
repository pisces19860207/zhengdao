// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十六批 · 776 审批写入可恢复事务协议：
// 审批账里 approved=true 的那一行＝已落盘的批准提交点（redo log）；
// 提案状态 APPROVED 与生效参数必须补齐到与该行一致——缺哪笔补哪笔，已齐的不重写；
// 生效参数只认「有落盘批准记录＋提案已批＋改动逐项相符」的行；同一 proposal 只生效一次。
package com.example.zhengdao.baopu.loop.evo

import java.io.File

/**
 * 1446/1469 统一事务锁：`EvoService.submit` / `approveByUser` / `rejectByUser` /
 * `EvoApprovalTxn.recover` / `EvoAutoProposal.consider` 共用这一把（JVM 可重入）。
 * 防连点、防「批准 vs 恢复」各写一笔生效造成 DUPLICATE_EFFECTIVE 永久卡死。
 */
internal object EvoApprovalMutex {
    val lock: Any = Any()
}

/** 审批事务盘点发现的缺口类型（闭集）。 */
internal enum class EvoTxnDefect(val cn: String) {
    UNSETTLED_APPROVAL("审批未落完"),
    UNSETTLED_REJECT("人驳未落完"),
    EFFECTIVE_WITHOUT_APPROVAL("无批准生效"),
    EFFECTIVE_MISMATCH("改动不符"),
    DUPLICATE_EFFECTIVE("重复生效"),
}

internal data class EvoTxnFinding(val proposalId: String, val defect: EvoTxnDefect, val detail: String)

internal data class EvoTxnAudit(val findings: List<EvoTxnFinding>) {
    fun count(defect: EvoTxnDefect): Int = findings.count { it.defect == defect }

    fun unfinished(): List<EvoTxnFinding> = findings.filter {
        it.defect == EvoTxnDefect.UNSETTLED_APPROVAL || it.defect == EvoTxnDefect.UNSETTLED_REJECT
    }

    val clean: Boolean get() = findings.isEmpty()
}

internal data class EvoRecoveryReport(
    val recovered: List<String>,
    val failed: List<String>,
    val unrecoverable: List<String>,
    val audit: EvoTxnAudit,
)

/** 审批写入可恢复事务：只读盘点 [audit] ＋ 幂等补写恢复 [recover] ＋ 门面只读行 [statusLine]。 */
internal object EvoApprovalTxn {

    /** 只读盘点：不改任何账。 */
    fun audit(ledger: EvoLedger): EvoTxnAudit {
        val out = ArrayList<EvoTxnFinding>()
        val proposals = ledger.proposals().associateBy { it.id }
        val decisions = LinkedHashMap<String, EvoApprovalRecord>()
        ledger.approvals().forEach { decisions[it.proposalId] = it }
        val rowsByProposal = ledger.effectiveRows().groupBy { it.proposalId }
        decisions.forEach { (id, decision) ->
            if (decision.approved) {
                auditApproved(id, proposals[id], rowsByProposal[id].orEmpty(), out)
            } else {
                val stored = proposals[id]
                if (stored != null && stored.status == EvoProposalStatus.PENDING_HUMAN) {
                    out += EvoTxnFinding(id, EvoTxnDefect.UNSETTLED_REJECT, "已落人驳记录，提案状态仍待批")
                }
            }
        }
        ledger.effectiveRows().forEach { e ->
            if (decisions[e.proposalId]?.approved != true) {
                out += EvoTxnFinding(e.proposalId, EvoTxnDefect.EFFECTIVE_WITHOUT_APPROVAL, "无已落盘批准记录")
            }
        }
        return EvoTxnAudit(out)
    }

    /**
     * 幂等恢复：只按已落盘的审批记录补写缺失的提案状态/生效参数；缺提案或前提不满足的记不可恢复。
     * 返回本次实际补写的提案 + 恢复后的最新盘点。
     */
    fun recover(wsRoot: File, nowMs: Long, ledger: EvoLedger = EvoLedger(wsRoot)): EvoRecoveryReport {
        return synchronized(EvoApprovalMutex.lock) {
            val before = audit(ledger)
            val recovered = ArrayList<String>()
            val failed = ArrayList<String>()
            val unrecoverable = ArrayList<String>()
            val proposals = ledger.proposals().associateBy { it.id }
            val decisions = LinkedHashMap<String, EvoApprovalRecord>()
            ledger.approvals().forEach { decisions[it.proposalId] = it }
            before.unfinished().map { it.proposalId }.distinct().forEach { id ->
                val stored = proposals[id]
                val decision = decisions[id]
                if (stored == null || decision == null) {
                    unrecoverable += id
                } else if (decision.approved) {
                    recoverApproval(ledger, stored, decision, nowMs, EvoRecoveryTally(recovered, failed, unrecoverable))
                } else {
                    recoverReject(ledger, stored, nowMs, recovered, failed)
                }
            }
            EvoRecoveryReport(recovered, failed, unrecoverable, audit(ledger))
        }
    }

    /** 门面只读行：只盘点、不恢复、不写盘；rootPath 空 ⇒ absent 行。 */
    fun statusLine(rootPath: String?): String {
        if (rootPath.isNullOrBlank()) return "[审批事务] absent｜无工作区"
        val audit = runCatching { audit(EvoLedger(File(rootPath))) }
            .getOrElse { return "[审批事务] absent｜读不出（${it.javaClass.simpleName}）" }
        val pending = audit.count(EvoTxnDefect.UNSETTLED_APPROVAL) + audit.count(EvoTxnDefect.UNSETTLED_REJECT)
        val orphan = audit.count(EvoTxnDefect.EFFECTIVE_WITHOUT_APPROVAL)
        val dup = audit.count(EvoTxnDefect.DUPLICATE_EFFECTIVE)
        val mismatch = audit.count(EvoTxnDefect.EFFECTIVE_MISMATCH)
        val head = "[审批事务] 未完成 $pending｜无批准生效 $orphan｜重复生效 $dup｜改动不符 $mismatch"
        if (audit.clean) return "$head｜无缺口"
        val findings = audit.findings.joinToString("、") { "${it.proposalId}:${it.defect.cn}" }
        // 1510：门面只读行与 API/UI 同口径——已过提交点的未齐事务要能读出「决定已落账」
        val settled = if (audit.count(EvoTxnDefect.UNSETTLED_APPROVAL) > 0) "｜决定已落账，等待恢复/生效" else ""
        return "$head｜$findings$settled"
    }

    private data class EvoRecoveryTally(
        val recovered: MutableList<String>,
        val failed: MutableList<String>,
        val unrecoverable: MutableList<String>,
    )

    private fun auditApproved(id: String, stored: StoredEvoProposal?, rows: List<EffectiveParam>, out: MutableList<EvoTxnFinding>) {
        if (stored == null || !recoverable(stored)) {
            out += EvoTxnFinding(id, EvoTxnDefect.UNSETTLED_APPROVAL, "提案记录不可恢复")
            return
        }
        val change = stored.changes.single()
        if (rows.size > 1) out += EvoTxnFinding(id, EvoTxnDefect.DUPLICATE_EFFECTIVE, "生效参数 ${rows.size} 行")
        if (stored.status != EvoProposalStatus.APPROVED) {
            out += EvoTxnFinding(id, EvoTxnDefect.UNSETTLED_APPROVAL, "缺已批状态")
        } else if (rows.isEmpty()) {
            out += EvoTxnFinding(id, EvoTxnDefect.UNSETTLED_APPROVAL, "缺生效参数")
        }
        rows.forEach { e ->
            if (!matches(change, e)) out += EvoTxnFinding(id, EvoTxnDefect.EFFECTIVE_MISMATCH, "与提案改动不符")
        }
    }

    private fun recoverable(stored: StoredEvoProposal): Boolean =
        stored.changes.size == 1 && stored.counterexamples.isNotEmpty() && stored.evalPassed &&
            // 1406 批：恢复前提同样只认 786 家族闭集（叙事/排序），其余 graderWire 不可恢复。
            GraderAuthority.knows(stored.graderWire)

    private fun matches(change: ParamChange, e: EffectiveParam): Boolean =
        change.param == e.param && change.fromValue() == e.from && change.toValue() == e.to

    private fun recoverApproval(
        ledger: EvoLedger,
        stored: StoredEvoProposal,
        decision: EvoApprovalRecord,
        nowMs: Long,
        tally: EvoRecoveryTally,
    ) {
        if (!recoverable(stored)) {
            tally.unrecoverable += stored.id
            return
        }
        val at = if (decision.atMs > 0) decision.atMs else nowMs
        if (stored.status != EvoProposalStatus.APPROVED &&
            !ledger.appendProposal(stored.copy(status = EvoProposalStatus.APPROVED, atMs = at))
        ) {
            tally.failed += stored.id
            return
        }
        val change = stored.changes.single()
        if (ledger.effectiveRowsFor(stored.id).isEmpty() &&
            !ledger.appendEffective(EffectiveParam(change.param, change.fromValue(), change.toValue(), stored.id, at))
        ) {
            tally.failed += stored.id
            return
        }
        if (ledger.authorizedEffectives().any { it.proposalId == stored.id }) {
            tally.recovered += stored.id
        } else {
            tally.failed += stored.id
        }
    }

    private fun recoverReject(
        ledger: EvoLedger,
        stored: StoredEvoProposal,
        nowMs: Long,
        recovered: MutableList<String>,
        failed: MutableList<String>,
    ) {
        val ok = ledger.appendProposal(stored.copy(status = EvoProposalStatus.REJECTED, atMs = nowMs))
        if (ok) recovered += stored.id else failed += stored.id
    }
}
