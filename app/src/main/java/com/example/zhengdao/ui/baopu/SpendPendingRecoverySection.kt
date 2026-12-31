// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百三十四批 · 设置 → 抱朴 →「外发花费预算」里的未决预占恢复区。
// 展示未决预占的 requestId / 动作 / 单位 / 时间 / 状态与 pendingAuditLine；
// 每条提供 RETRY_COMMIT（外部已成功补记）与 RELEASE_UNFULFILLED（确认未发生费用才释放，缺原因拒绝），
// 结果与失败原因原样回显，不假报成功；真正落账只经 [SpendPendingRecoveryUi.submit] → 运行时 recoverPending。
package com.example.zhengdao.ui.baopu

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.zhengdao.baopu.spend.SpendBudgetRuntime
import com.example.zhengdao.baopu.spend.SpendPendingRecovery
import com.example.zhengdao.ui.theme.zhengdaoErrorText

@Composable
internal fun SpendPendingRecoverySection() {
    val status by SpendBudgetRuntime.status.collectAsState()
    var refresh by remember { mutableIntStateOf(0) }
    var feedback by remember { mutableStateOf<RecoveryFeedback?>(null) }
    val snapshot = remember(refresh, status) { SpendPendingRecoveryUi.snapshot() }
    if (!snapshot.hasPending && snapshot.lastRecoveryLine == null && feedback == null) return
    Column(modifier = Modifier.fillMaxWidth()) {
        Spacer(Modifier.height(12.dp))
        Text(
            text = SpendPendingRecoveryUi.SECTION_TITLE,
            style = MaterialTheme.typography.titleSmall,
            color = zhengdaoErrorText(),
        )
        Text(
            text = snapshot.auditLine,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (snapshot.hasPending) {
            Text(
                text = SpendPendingRecoveryUi.GUIDE,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        snapshot.items.forEach { item ->
            PendingRecoveryRow(
                item = item,
                onResult = { result ->
                    feedback = result
                    refresh++
                },
            )
        }
        snapshot.lastRecoveryLine?.let { line ->
            Spacer(Modifier.height(6.dp))
            Text(
                text = line,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        feedback?.let { result ->
            Spacer(Modifier.height(4.dp))
            Text(
                text = result.message,
                style = MaterialTheme.typography.bodySmall,
                color = if (result.ok) MaterialTheme.colorScheme.primary else zhengdaoErrorText(),
            )
        }
    }
}

@Composable
private fun PendingRecoveryRow(item: PendingRecoveryItem, onResult: (RecoveryFeedback) -> Unit) {
    var reason by remember(item.requestId) { mutableStateOf("") }
    Column(modifier = Modifier.fillMaxWidth()) {
        Spacer(Modifier.height(8.dp))
        Text(
            text = item.displayLine(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        OutlinedTextField(
            value = reason,
            onValueChange = { reason = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(SpendPendingRecoveryUi.REASON_LABEL) },
            singleLine = false,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = {
                    onResult(
                        SpendPendingRecoveryUi.submit(
                            item.requestId, SpendPendingRecovery.RETRY_COMMIT, reason,
                        ),
                    )
                },
            ) {
                Text(SpendPendingRecoveryUi.RETRY_LABEL)
            }
            OutlinedButton(
                onClick = {
                    onResult(
                        SpendPendingRecoveryUi.submit(
                            item.requestId, SpendPendingRecovery.RELEASE_UNFULFILLED, reason,
                        ),
                    )
                },
            ) {
                Text(SpendPendingRecoveryUi.RELEASE_LABEL)
            }
        }
    }
}
