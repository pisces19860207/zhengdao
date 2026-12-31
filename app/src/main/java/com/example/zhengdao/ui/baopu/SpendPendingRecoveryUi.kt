// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百三十四批 · 未决预算预占恢复的纯判据（零 Android、零 Compose，JVM 直测）。
// 只负责把 [SpendBudgetRuntime] 的未决预占/审计读数整理成界面可展示的行，
// 并把 RETRY_COMMIT / RELEASE_UNFULFILLED 的提交与结果映射成「成功/失败可辨」的回执。
// 不提供无条件清零：释放必须带对账依据，且真正落账走 1526 的 recoverPending/commitStep/release。
package com.example.zhengdao.ui.baopu

import com.example.zhengdao.baopu.spend.SpendBudgetRuntime
import com.example.zhengdao.baopu.spend.SpendPendingRecovery
import com.example.zhengdao.baopu.spend.SpendRecoveryRecord
import com.example.zhengdao.baopu.spend.SpendReservation
import com.example.zhengdao.baopu.spend.SpendSettleResult
import com.example.zhengdao.core.TimeFormats

internal data class PendingRecoveryItem(
    val requestId: String,
    val actionLabel: String,
    val units: Int,
    val unitLabel: String,
    val timeText: String,
    val statusText: String,
) {
    fun displayLine(): String =
        "requestId：$requestId\n动作：$actionLabel · 单位：$units $unitLabel\n时间：$timeText · 状态：$statusText"
}

internal data class PendingRecoverySnapshot(
    val auditLine: String,
    val items: List<PendingRecoveryItem>,
    val lastRecoveryLine: String?,
) {
    val hasPending: Boolean get() = items.isNotEmpty()
}

internal data class RecoveryFeedback(
    val ok: Boolean,
    val message: String,
)

internal object SpendPendingRecoveryUi {

    const val SECTION_TITLE = "未决预占恢复（待对账）"
    const val GUIDE = "发现未决预占：已阻断新的外发。请先核对外部是否实际发生费用，再逐条选择「补记」或「释放」；" +
        "同一 requestId 不会二次放行。"
    const val REASON_LABEL = "对账依据（原因，释放必填）"
    const val RETRY_LABEL = "补记（外部已成功）"
    const val RELEASE_LABEL = "释放（外部未发生费用）"
    const val RELEASE_BLANK_REASON = "释放未决预占必须填写对账依据（原因），已拒绝释放"

    fun decisionLabel(recovery: SpendPendingRecovery): String = when (recovery) {
        SpendPendingRecovery.RETRY_COMMIT -> "补记（RETRY_COMMIT）"
        SpendPendingRecovery.RELEASE_UNFULFILLED -> "释放（RELEASE_UNFULFILLED）"
    }

    fun snapshot(
        pending: List<SpendReservation> = SpendBudgetRuntime.pendingReservations(),
        auditLine: String = SpendBudgetRuntime.pendingAuditLine(),
        unitLabel: String = SpendBudgetRuntime.unitLabel(),
        recoveryRecords: List<SpendRecoveryRecord> = SpendBudgetRuntime.recoveryRecords(),
    ): PendingRecoverySnapshot {
        val items = pending.map { r ->
            PendingRecoveryItem(
                requestId = r.requestId,
                actionLabel = r.action.label,
                units = r.units,
                unitLabel = unitLabel,
                timeText = TimeFormats.minuteStamp(r.ts),
                statusText = "未决（待对账）",
            )
        }
        val last = recoveryRecords.lastOrNull()?.let { "最近恢复审计：${recoveryAuditLine(it)}" }
        return PendingRecoverySnapshot(auditLine = auditLine, items = items, lastRecoveryLine = last)
    }

    fun recoveryAuditLine(rec: SpendRecoveryRecord): String =
        "${rec.requestId} ${decisionLabel(rec.recovery)} @ ${TimeFormats.minuteStamp(rec.ts)}" +
            "（依据：${rec.note.ifBlank { "未填写" }}）"

    /** 唯一 UI 提交口：缺原因本地先拒；其余一律走运行时 recoverPending（1526 幂等/子操作键不绕过）。 */
    fun submit(requestId: String, recovery: SpendPendingRecovery, reasonInput: String?): RecoveryFeedback {
        val reason = reasonInput?.trim().orEmpty()
        if (recovery == SpendPendingRecovery.RELEASE_UNFULFILLED && reason.isEmpty()) {
            return RecoveryFeedback(ok = false, message = RELEASE_BLANK_REASON)
        }
        val result = SpendBudgetRuntime.recoverPending(requestId, recovery, reason.ifEmpty { null })
        return feedbackOf(requestId, recovery, reason, result)
    }

    fun feedbackOf(
        requestId: String,
        recovery: SpendPendingRecovery,
        reason: String,
        result: SpendSettleResult,
    ): RecoveryFeedback = when (result) {
        is SpendSettleResult.Settled -> {
            val text = when (recovery) {
                SpendPendingRecovery.RETRY_COMMIT ->
                    "已补记 ${result.units} 单位（requestId=$requestId；对账依据：${reason.ifEmpty { "未填写" }}）"
                SpendPendingRecovery.RELEASE_UNFULFILLED ->
                    "已释放 ${result.units} 单位（requestId=$requestId；对账依据：$reason）"
            }
            RecoveryFeedback(ok = true, message = text)
        }
        is SpendSettleResult.AlreadySettled -> RecoveryFeedback(
            ok = true,
            message = "幂等：该预占已结算（${result.settlement.outcome}，requestId=$requestId），未重复记账",
        )
        is SpendSettleResult.AlreadyCommittedStep -> RecoveryFeedback(
            ok = true,
            message = "幂等：该恢复补记步骤已处理（${result.key}），未重复记账",
        )
        is SpendSettleResult.Unknown -> RecoveryFeedback(
            ok = false,
            message = "恢复失败：未找到该未决预占（requestId=$requestId）",
        )
        is SpendSettleResult.Failed -> RecoveryFeedback(
            ok = false,
            message = "恢复失败：${result.reason}",
        )
    }
}
