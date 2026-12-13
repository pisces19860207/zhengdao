// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百四十三批 · 把 1325 已识别、却点不到的「未完成批次二选一」挂上界面。
// 病根：chatCardAdopt()／chatCardRollback() 两个函数都在，启动扫描也在，
// chatCardUnfinishedHint 会出一行提示——用户「知道」有未完成批次，却点不到任何一个恢复动作。
//
// 三条：① 知道必须配能做；② 两件事两个按钮（各走各的函数，不许互换）；
//       ③ 先说后果再问确认——AlertDialog 正文第一行是后果，第二行才是「确定吗」。
// 1325 的识别（ChatCardFlow.unfinished）与幂等（dedupeKeyOf）一行不碰；这里只渲染、只转发。
// 顶层声明全 internal ⇒ 硬规七：公开面零变化。
package com.example.zhengdao.ui.baopu

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.zhengdao.R
import com.example.zhengdao.baopu.state.chatcard.RecoveryChoice

/**
 * 两件事＝两个动作，动作种类钉在这个枚举上（**不另造第二套** [RecoveryChoice] 的镜像判定）。
 * [wire] 只是给判据用的稳定字串，界面不拿它做分支。
 */
internal enum class ChatCardRecoveryAction(val choice: RecoveryChoice, val wire: String) {
    ADOPT(RecoveryChoice.ADOPT_CARD, "adopt"),
    ROLLBACK(RecoveryChoice.ROLLBACK_LEDGER, "rollback"),
}

/** 纯映射：一个 choice 恰好一个动作——喂反例（两条都映到 ADOPT）判据必红。 */
internal fun chatCardActionOf(choice: RecoveryChoice): ChatCardRecoveryAction =
    ChatCardRecoveryAction.entries.first { it.choice == choice }

/** 后果文案：ADOPT 说「丢弃账本计划」，ROLLBACK 说「回滚卡值」，两句不可互换。 */
internal fun chatCardConsequenceOf(action: ChatCardRecoveryAction): Int = when (action) {
    ChatCardRecoveryAction.ADOPT -> R.string.baopu_chatcard_adopt_consequence
    ChatCardRecoveryAction.ROLLBACK -> R.string.baopu_chatcard_rollback_consequence
}

/** 待确认的那一次点击：批次 + 动作 + 计划条数（条数只用于后果句里的 %1$d）。 */
private data class PendingRecovery(val batchId: String, val action: ChatCardRecoveryAction, val planned: Int)

/**
 * 恢复卡：**只渲染、只转发**，零判定。
 *
 * - 提示（知道）与两个按钮（能做）长在同一张卡上——没有「看得见点不到」；
 * - 点按钮先把 [PendingRecovery] 记下来，不立刻执行；确认后才调 [onAdopt]／[onRollback]；
 * - 确认框正文 @Composable 里**后果在前、问句在后**（判据按 `indexOf` 顺序核）；
 * - 操作后的回执原文 [receipt] 显示在卡底（控制器同时送一行 engine notice，两条路同源）。
 */
@Composable
internal fun BaopuChatCardRecoveryCard(
    batches: List<BaopuChatController.ChatCardRecoveryBatch>,
    receipt: String?,
    onAdopt: (String) -> Unit,
    onRollback: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (batches.isEmpty()) return
    var pending by remember { mutableStateOf<PendingRecovery?>(null) }

    BaopuActionContainer(
        title = stringResource(R.string.baopu_chatcard_recovery_title),
        badge = stringResource(R.string.baopu_chatcard_recovery_badge),
        modifier = modifier,
    ) {
        Text(
            text = stringResource(R.string.baopu_chatcard_recovery_hint),
            style = MaterialTheme.typography.bodySmall,
        )
        batches.forEach { batch ->
            RecoveryBatchRow(
                batch = batch,
                onAdopt = { pending = PendingRecovery(batch.batchId, ChatCardRecoveryAction.ADOPT, batch.planned) },
                onRollback = { pending = PendingRecovery(batch.batchId, ChatCardRecoveryAction.ROLLBACK, batch.planned) },
            )
        }
        val shownReceipt = receipt
        Text(
            text = if (shownReceipt.isNullOrBlank()) {
                stringResource(R.string.baopu_chatcard_receipt_none)
            } else {
                stringResource(R.string.baopu_chatcard_receipt_label) + shownReceipt
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }

    val asking = pending
    if (asking != null) {
        RecoveryConfirmDialog(
            pending = asking,
            onConfirm = {
                // 两件事两个回调：ADOPT 只走 onAdopt，ROLLBACK 只走 onRollback——不共用、不互换。
                when (asking.action) {
                    ChatCardRecoveryAction.ADOPT -> onAdopt(asking.batchId)
                    ChatCardRecoveryAction.ROLLBACK -> onRollback(asking.batchId)
                }
                pending = null
            },
            onCancel = { pending = null },
        )
    }
}

/** 一批一行：批次号＋条数是「知道」，右边两颗按钮是「能做」。 */
@Composable
private fun RecoveryBatchRow(
    batch: BaopuChatController.ChatCardRecoveryBatch,
    onAdopt: () -> Unit,
    onRollback: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = stringResource(R.string.baopu_chatcard_batch_line, batch.batchId, batch.planned),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onAdopt) { Text(stringResource(R.string.baopu_chatcard_adopt)) }
        TextButton(onClick = onRollback) { Text(stringResource(R.string.baopu_chatcard_rollback)) }
    }
}

/** 二次确认：正文第一行后果、第二行问句；取消一颗、确认一颗。 */
@Composable
private fun RecoveryConfirmDialog(
    pending: PendingRecovery,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.baopu_chatcard_confirm_title, pending.batchId)) },
        text = {
            Column {
                Text(
                    text = stringResource(chatCardConsequenceOf(pending.action), pending.planned),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(R.string.baopu_chatcard_confirm_ask),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.baopu_chatcard_confirm_yes)) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.baopu_chatcard_confirm_no)) } },
    )
}
