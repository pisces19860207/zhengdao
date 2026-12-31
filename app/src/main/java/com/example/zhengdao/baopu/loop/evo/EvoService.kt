// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段C · 提案编排（后台、零新增入口）：
// 闸门（仅参数/一档/反例/786）→ 左右相双审（任一否即停）→ 人批（显式用户动作）→ 生效参数；
// 上浮只走既有两个边界：治理中心只读详情＋决策中心（.conflicts.jsonl 既有通道）。
package com.example.zhengdao.baopu.loop.evo

import com.example.zhengdao.baopu.MemoryLayout
import com.example.zhengdao.baopu.agent.OpinionConflicts
import com.example.zhengdao.baopu.agent.OpinionWiring
import com.example.zhengdao.baopu.inspect.OpinionConflict
import com.example.zhengdao.baopu.inspect.OpinionConflictSide
import com.example.zhengdao.baopu.inspect.Severity
import com.example.zhengdao.baopu.inspect.Source
import com.example.zhengdao.baopu.loop.BItemp
import com.example.zhengdao.baopu.loop.EscalationThreshold
import com.example.zhengdao.baopu.loop.LedgerFiles
import com.example.zhengdao.baopu.loop.LoopEscalation
import com.example.zhengdao.baopu.loop.LoopEvent
import com.example.zhengdao.baopu.loop.LoopEventKind
import com.example.zhengdao.baopu.loop.LoopLedger
import com.example.zhengdao.baopu.loop.LoopTally
import java.io.File

internal data class EvoSubmitResult(
    val status: EvoProposalStatus,
    /** 双审结论；1463 重复 ID 与 1484 无法确认在双审之前即被拒收，此时为 null。 */
    val review: ReviewOutcome?,
    val violations: List<EvoViolation>,
    val escalations: List<EscalationThreshold>,
    val surfaced: Int,
    val fail: EvoSubmitFail? = null,
    /** 1484：仅 [EvoSubmitFail.LEDGER_UNREADABLE] 时非空，透出 1511 读失败定位信息。 */
    val failDetail: String? = null,
)

/** 提交写盘/拒收失败原因（任一失败不得报告已落盘/待批）。 */
internal enum class EvoSubmitFail(val cn: String) {
    /** 1463：proposalId 已存在（任何状态），拒收且不写任何新行；重提须换新 ID。 */
    DUPLICATE_ID("提案 ID 已存在，重提须用新 ID"),
    /** 1484：提案账读失败/坏行，三态为「无法确认」，fail-closed 拒收且不写任何新行。 */
    LEDGER_UNREADABLE("提案账读取失败或格式异常，无法确认提案 ID 唯一性，已拒绝提交（可重试）"),
    REVIEW_NOT_PERSISTED("双审记录未落盘"),
    PROPOSAL_NOT_PERSISTED("提案未落盘"),
}

/** 人批失败原因（任一写失败不得报告终态 approved=true；重复批准不重复生效）。 */
internal enum class EvoApproveFail(val cn: String) {
    DUPLICATE("该提案已批准或已生效，不重复生效"),
    NOT_PENDING("没有待批提案"),
    PREMISE("批准前提不满足"),
    APPROVAL_NOT_PERSISTED("审批记录未落盘"),
    STATUS_NOT_PERSISTED("提案状态未落盘"),
    EFFECTIVE_NOT_PERSISTED("生效参数未落盘"),
}

/**
 * 1510 · 人批账态真相：审批账里 approved=true 那一行是事务提交点（redo log），
 * 过了提交点就绝不许再报「未批准」。UI 与 API 共用此状态，不各说各话。
 */
internal enum class EvoApproveState(val cn: String) {
    /** 终态：决定落账，提案状态与生效参数齐全。 */
    APPROVED("已批准"),
    /** 中间态：决定已落账（提交点成功），后续提案状态/生效参数写入失败，等待恢复/生效。 */
    DECISION_RECORDED_PENDING_RECOVERY("决定已落账，等待恢复/生效"),
    /** 幂等反馈：该提案此前已有落账批准决定，重复点击不重复生效。 */
    ALREADY_DECIDED("决定已落账，不重复生效"),
    /** 未批准：提交点之前即失败，账上没有批准决定。 */
    NOT_APPROVED("未批准"),
}

internal data class EvoApproveResult(
    /** 仅「决定落账＋提案状态＋生效参数」齐全的终态为 true；中间态恒 false，不伪装终态。 */
    val approved: Boolean,
    val reminder: String?,
    val surfaced: Int = 0,
    val fail: EvoApproveFail? = null,
    /** 账态真相：调用方与 UI 据此判读，不只看 [approved]。 */
    val state: EvoApproveState,
) {
    /** 与账实一致的一句话（不含提案 id）。 */
    val uiText: String
        get() = when (state) {
            EvoApproveState.APPROVED -> state.cn
            EvoApproveState.DECISION_RECORDED_PENDING_RECOVERY ->
                "${state.cn}（${fail?.cn ?: "后续写入未完成"}）"
            EvoApproveState.ALREADY_DECIDED -> state.cn
            EvoApproveState.NOT_APPROVED -> "${state.cn}：${fail?.cn ?: "不满足条件"}"
        }

    /** UI 一行提示：与 [uiText] 同源，杜绝界面把已落账的决定说成未发生。 */
    fun uiNote(proposalId: String): String = when (state) {
        EvoApproveState.APPROVED -> "${state.cn}：$proposalId"
        EvoApproveState.DECISION_RECORDED_PENDING_RECOVERY ->
            "${state.cn}：$proposalId（${fail?.cn ?: "后续写入未完成"}）"
        EvoApproveState.ALREADY_DECIDED -> "${state.cn}：$proposalId"
        EvoApproveState.NOT_APPROVED -> uiText
    }

    companion object {
        fun approved(reminder: String?, surfaced: Int): EvoApproveResult =
            EvoApproveResult(true, reminder, surfaced, null, EvoApproveState.APPROVED)

        fun pendingRecovery(fail: EvoApproveFail?): EvoApproveResult =
            EvoApproveResult(false, null, 0, fail, EvoApproveState.DECISION_RECORDED_PENDING_RECOVERY)

        fun alreadyDecided(): EvoApproveResult =
            EvoApproveResult(false, null, 0, EvoApproveFail.DUPLICATE, EvoApproveState.ALREADY_DECIDED)

        fun notApproved(fail: EvoApproveFail): EvoApproveResult =
            EvoApproveResult(false, null, 0, fail, EvoApproveState.NOT_APPROVED)
    }
}

/** 治理中心只读摘要（不含任何可点击入口）。 */
internal object EvoGovernance {
    fun summary(wsRoot: File): String {
        val ledger = EvoLedger(wsRoot)
        val pending = ledger.proposals().count { it.status == EvoProposalStatus.PENDING_HUMAN }
        val flags = ledger.approvals().map { it.approved }
        val limit = ledger.effectiveValue(EvoParamKey.FIVE_APPROVALS_N).toInt()
        val tail = flags.reversed().takeWhile { it }.size
        val warn = if (LeniencyReminder.of(flags, limit) != null) "需提醒" else "正常"
        return "待批 $pending · 连续全批 $tail/$limit（$warn）"
    }

    /**
     * 1484 三态只读口：确认存在／确认不存在／无法确认；读盘失败、坏行、路径或 ID 空 ⇒ [EvoProposalIdVerdict.UNKNOWN]，
     * 绝不静默降级为「确认不存在」，不写盘。
     */
    fun proposalIdCheck(rootPath: String?, proposalId: String): EvoProposalIdCheck {
        if (rootPath.isNullOrBlank() || proposalId.isBlank()) {
            return EvoProposalIdCheck(EvoProposalIdVerdict.UNKNOWN, "无工作区路径或提案 ID 为空，无法查账")
        }
        return runCatching { EvoLedger(File(rootPath)).proposalIdCheck(proposalId) }.getOrElse {
            EvoProposalIdCheck(EvoProposalIdVerdict.UNKNOWN, "${it.javaClass.simpleName}: ${it.message}")
        }
    }

    /**
     * 1463 兼容 Boolean 只读口；1484 fail-closed：只有确认不存在才返回 false，
     * 读盘失败/坏行归类「无法确认」并按占用侧 true 处理（不得当「未占用」放行）；路径/ID 空保持 false。
     */
    fun proposalIdTaken(rootPath: String?, proposalId: String): Boolean {
        if (rootPath.isNullOrBlank() || proposalId.isBlank()) return false
        return proposalIdCheck(rootPath, proposalId).verdict != EvoProposalIdVerdict.ABSENT
    }
}

internal object EvoService {

    /**
     * 提交一条提案：开头先三态查重（1463：proposalId 已存在任何状态一律 DUPLICATE_ID；
     * 1484：读盘失败/坏行「无法确认」⇒ UNSAVED + LEDGER_UNREADABLE，两种均不写任何新行、
     * 不裸抛异常、不进硬闸/双审）→ 硬闸不过 → BLOCKED；双审任一否 → VETOED 并上浮；
     * 都过 → PENDING_HUMAN。写盘失败 → UNSAVED。
     */
    fun submit(
        wsRoot: File,
        proposal: EvoProposal,
        left: ChancellorVote,
        right: ChancellorVote,
        checkedCounterexampleIds: List<String>,
        nowMs: Long,
        ledger: EvoLedger = EvoLedger(wsRoot),
    ): EvoSubmitResult = synchronized(EvoApprovalMutex.lock) {
        submitLocked(wsRoot, proposal, left, right, checkedCounterexampleIds, nowMs, ledger)
    }

    private fun submitLocked(
        wsRoot: File,
        proposal: EvoProposal,
        left: ChancellorVote,
        right: ChancellorVote,
        checkedCounterexampleIds: List<String>,
        nowMs: Long,
        ledger: EvoLedger,
    ): EvoSubmitResult {
        val (dedupe, dedupeReason) = ledger.proposalIdCheck(proposal.id)
        if (dedupe == EvoProposalIdVerdict.EXISTS) {
            return EvoSubmitResult(
                EvoProposalStatus.DUPLICATE, null, emptyList(), emptyList(), 0, EvoSubmitFail.DUPLICATE_ID,
            )
        }
        if (dedupe == EvoProposalIdVerdict.UNKNOWN) {
            return EvoSubmitResult(
                EvoProposalStatus.UNSAVED, null, emptyList(), emptyList(), 0,
                EvoSubmitFail.LEDGER_UNREADABLE, dedupeReason,
            )
        }
        val bad = EvoGuard.violations(proposal)
        if (bad.isNotEmpty()) {
            if (!save(ledger, proposal, EvoProposalStatus.BLOCKED, false, nowMs)) {
                return unsaved(ReviewOutcome.INVALID_COUNTEREXAMPLE, bad, EvoSubmitFail.PROPOSAL_NOT_PERSISTED)
            }
            return EvoSubmitResult(EvoProposalStatus.BLOCKED, ReviewOutcome.INVALID_COUNTEREXAMPLE, bad, emptyList(), 0)
        }
        val outcome = EvoDualReview.decide(proposal, left, right, checkedCounterexampleIds)
        if (!ledger.appendReview(EvoReviewRecord(proposal.id, left, right, checkedCounterexampleIds, outcome, nowMs))) {
            return unsaved(outcome, emptyList(), EvoSubmitFail.REVIEW_NOT_PERSISTED)
        }
        return when (outcome) {
            ReviewOutcome.PASS_TO_HUMAN -> passToHuman(ledger, proposal, nowMs)
            ReviewOutcome.STOPPED_VETO -> vetoed(ledger, wsRoot, proposal, left, right, nowMs)
            ReviewOutcome.INVALID_COUNTEREXAMPLE -> {
                if (!save(ledger, proposal, EvoProposalStatus.BLOCKED, true, nowMs)) {
                    return unsaved(outcome, listOf(EvoViolation.NO_COUNTEREXAMPLE), EvoSubmitFail.PROPOSAL_NOT_PERSISTED)
                }
                EvoSubmitResult(EvoProposalStatus.BLOCKED, outcome, listOf(EvoViolation.NO_COUNTEREXAMPLE), emptyList(), 0)
            }
        }
    }

    /**
     * 人批（只允许对 PENDING_HUMAN 生效）：审批记录→提案状态→生效参数三笔逐笔查返回值。
     * 1510：审批账 approved=true 即提交点；提交点之后写失败返回 [EvoApproveState.DECISION_RECORDED_PENDING_RECOVERY]，
     * 不再把已落账的决定报成「未批准」；重复点击按账态给幂等反馈。
     */
    fun approveByUser(
        wsRoot: File,
        proposalId: String,
        nowMs: Long,
        ledger: EvoLedger = EvoLedger(wsRoot),
    ): EvoApproveResult = synchronized(EvoApprovalMutex.lock) {
        approveByUserLocked(wsRoot, proposalId, nowMs, ledger)
    }

    private fun approveByUserLocked(
        wsRoot: File,
        proposalId: String,
        nowMs: Long,
        ledger: EvoLedger,
    ): EvoApproveResult {
        if (ledger.hasApprovedRecord(proposalId) || ledger.hasEffectiveRow(proposalId)) {
            // 决定已在账：未补齐的给中间态（不当成错误拒绝），已补齐的给幂等终态反馈。
            if (ledger.hasApprovedRecord(proposalId) && unsettledApproval(ledger, proposalId)) {
                return EvoApproveResult.pendingRecovery(EvoApproveFail.DUPLICATE)
            }
            return if (ledger.hasApprovedRecord(proposalId)) EvoApproveResult.alreadyDecided()
            else EvoApproveResult(false, null, 0, EvoApproveFail.DUPLICATE, EvoApproveState.NOT_APPROVED)
        }
        val stored = ledger.proposals().lastOrNull { it.id == proposalId && it.status == EvoProposalStatus.PENDING_HUMAN }
            ?: return EvoApproveResult.notApproved(EvoApproveFail.NOT_PENDING)
        val failure = writeApproved(ledger, stored, nowMs)
        if (failure != null) {
            return if (ledger.hasApprovedRecord(proposalId)) EvoApproveResult.pendingRecovery(failure)
            else EvoApproveResult.notApproved(failure)
        }
        val limit = ledger.effectiveValue(EvoParamKey.FIVE_APPROVALS_N).toInt()
        val reminder = LeniencyReminder.of(ledger.approvals().map { it.approved }, limit)
        val surfaced = if (reminder != null) surfaceLeniency(wsRoot, proposalId, nowMs, reminder) else 0
        return EvoApproveResult.approved(reminder, surfaced)
    }

    /** 1510：已落账的批准决定是否仍有未补齐的提案状态/生效参数（只读盘点，不写盘）。 */
    private fun unsettledApproval(ledger: EvoLedger, proposalId: String): Boolean =
        EvoApprovalTxn.audit(ledger).unfinished().any {
            it.proposalId == proposalId && it.defect == EvoTxnDefect.UNSETTLED_APPROVAL
        }

    /** 批准三笔写（审批记录→提案已批→生效参数）逐笔查返回值；全落稳返回 null，否则返回失败原因。 */
    private fun writeApproved(ledger: EvoLedger, stored: StoredEvoProposal, nowMs: Long): EvoApproveFail? {
        if (stored.changes.size != 1 || stored.counterexamples.isEmpty() || !stored.evalPassed ||
            // 1406 批：只认 786 家族闭集（叙事/排序）；其余 graderWire 一律 PREMISE 拒批。
            !GraderAuthority.knows(stored.graderWire)
        ) {
            return EvoApproveFail.PREMISE
        }
        val proposalId = stored.id
        val change = stored.changes.single()
        if (!ledger.appendApproval(EvoApprovalRecord(proposalId, true, nowMs))) return EvoApproveFail.APPROVAL_NOT_PERSISTED
        if (!ledger.hasApprovedRecord(proposalId)) return EvoApproveFail.APPROVAL_NOT_PERSISTED
        if (!ledger.appendProposal(stored.copy(status = EvoProposalStatus.APPROVED, atMs = nowMs))) {
            return EvoApproveFail.STATUS_NOT_PERSISTED
        }
        if (!ledger.appendEffective(EffectiveParam(change.param, change.fromValue(), change.toValue(), proposalId, nowMs))) {
            return EvoApproveFail.EFFECTIVE_NOT_PERSISTED
        }
        if (!ledger.authorizedEffectives().any { it.proposalId == proposalId }) return EvoApproveFail.EFFECTIVE_NOT_PERSISTED
        return null
    }

    /** 人驳：PENDING_HUMAN → REJECTED；不写生效参数；任一笔写失败返回 false。 */
    fun rejectByUser(
        wsRoot: File,
        proposalId: String,
        nowMs: Long,
        ledger: EvoLedger = EvoLedger(wsRoot),
    ): Boolean = synchronized(EvoApprovalMutex.lock) {
        rejectByUserLocked(wsRoot, proposalId, nowMs, ledger)
    }

    private fun rejectByUserLocked(
        wsRoot: File,
        proposalId: String,
        nowMs: Long,
        ledger: EvoLedger,
    ): Boolean {
        val stored = ledger.proposals().lastOrNull { it.id == proposalId && it.status == EvoProposalStatus.PENDING_HUMAN }
            ?: return false
        if (ledger.hasApprovedRecord(proposalId) || ledger.hasEffectiveRow(proposalId)) return false
        if (!ledger.appendApproval(EvoApprovalRecord(proposalId, false, nowMs))) return false
        if (!ledger.appendProposal(stored.copy(status = EvoProposalStatus.REJECTED, atMs = nowMs))) return false
        return true
    }

    fun effectiveValue(wsRoot: File, key: EvoParamKey): Double = EvoLedger(wsRoot).effectiveValue(key)

    fun consecutiveApprovals(wsRoot: File): Int =
        EvoLedger(wsRoot).approvals().reversed().takeWhile { it.approved }.size

    private fun unsaved(outcome: ReviewOutcome, violations: List<EvoViolation>, fail: EvoSubmitFail): EvoSubmitResult =
        EvoSubmitResult(EvoProposalStatus.UNSAVED, outcome, violations, emptyList(), 0, fail)

    private fun passToHuman(ledger: EvoLedger, proposal: EvoProposal, nowMs: Long): EvoSubmitResult {
        if (!save(ledger, proposal, EvoProposalStatus.PENDING_HUMAN, true, nowMs)) {
            return unsaved(ReviewOutcome.PASS_TO_HUMAN, emptyList(), EvoSubmitFail.PROPOSAL_NOT_PERSISTED)
        }
        return EvoSubmitResult(EvoProposalStatus.PENDING_HUMAN, ReviewOutcome.PASS_TO_HUMAN, emptyList(), emptyList(), 0)
    }

    private fun vetoed(
        ledger: EvoLedger,
        wsRoot: File,
        proposal: EvoProposal,
        left: ChancellorVote,
        right: ChancellorVote,
        nowMs: Long,
    ): EvoSubmitResult {
        if (!save(ledger, proposal, EvoProposalStatus.VETOED, true, nowMs)) {
            return unsaved(ReviewOutcome.STOPPED_VETO, emptyList(), EvoSubmitFail.PROPOSAL_NOT_PERSISTED)
        }
        val escalations = LoopEscalation.evaluate(LoopTally(0, 0, 0, dualVeto = true))
        val surfaced = surface(
            wsRoot, "evo:veto:${proposal.id}", "左相：${left.cn}", "右相：${right.cn}",
            listOf("ledger:${EvoFiles.REVIEWS}#${proposal.id}"), "DUAL_VETO", nowMs,
        )
        return EvoSubmitResult(EvoProposalStatus.VETOED, ReviewOutcome.STOPPED_VETO, emptyList(), escalations, surfaced)
    }

    private fun save(
        ledger: EvoLedger,
        proposal: EvoProposal,
        status: EvoProposalStatus,
        passed: Boolean,
        nowMs: Long,
    ): Boolean = ledger.appendProposal(
        StoredEvoProposal(
            id = proposal.id,
            changes = proposal.changes,
            counterexamples = proposal.counterexamples,
            status = status,
            atMs = nowMs,
            evalPassed = passed && EvoEvalGate.passed(proposal.evaluation),
            // 1406 批：账面 graderWire 按证据真身登记（叙事/排序），不再一律写叙事判分——
            // 账与证据必须对得上，生效前提才能核。
            graderWire = when (proposal.evaluation) {
                is SnnRankEvalProof -> GraderAuthority.SNN_RANK_786.wire
                else -> GraderAuthority.NARRATIVE_786.wire
            },
        ),
    )

    private fun surfaceLeniency(wsRoot: File, proposalId: String, nowMs: Long, reminder: String): Int = surface(
        wsRoot, "evo:leniency:$proposalId", reminder, "请复核反例与影响面",
        listOf("ledger:${EvoFiles.APPROVALS}#$proposalId"), "FIVE_APPROVALS", nowMs,
    )

    private fun surface(
        wsRoot: File,
        eventKey: String,
        aGist: String,
        bGist: String,
        evidence: List<String>,
        threshold: String,
        nowMs: Long,
    ): Int {
        recordEscalationEvent(wsRoot, eventKey, threshold, evidence, nowMs)
        return runCatching {
            val products = MemoryLayout.productsDir(wsRoot)
            val existing = OpinionConflicts.readAll(products).any { it.eventKey == eventKey }
            if (existing) return@runCatching 0
            val oc = OpinionConflict(
                eventKey = eventKey,
                a = OpinionConflictSide(aGist, Severity.MAJOR, Source.AUDIT),
                b = OpinionConflictSide(bGist, Severity.MAJOR, Source.PATROL),
                at = nowMs,
                evidence = evidence + "loop:$eventKey",
            )
            OpinionWiring.recordConflicts(listOf(oc), nowMs)
        }.getOrDefault(0)
    }

    private fun recordEscalationEvent(wsRoot: File, eventKey: String, threshold: String, evidence: List<String>, nowMs: Long) {
        val ledger = LoopLedger(wsRoot)
        val id = "ev:evo-esc:$eventKey"
        if (ledger.events().any { it.id == id }) return
        ledger.appendEvent(
            LoopEvent(
                id = id, kind = LoopEventKind.ESCALATION, subject = "evo",
                summary = "上浮：$threshold", time = BItemp(nowMs, nowMs),
                evidence = evidence.map { com.example.zhengdao.baopu.loop.Evidence("ledger", it) },
                fields = mapOf("thresholds" to threshold),
            ),
        )
    }
}