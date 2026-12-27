// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百六十九批 · 776 自进化人工审批入口（决策中心「提案」页签内）：
// 按 776 人批一屏三行（EvoApprovalCard）渲染待批提案；每卡两颗按钮，只有真人点击才经
// EvoApprovalStore 调 EvoService.approveByUser / rejectByUser（写盘在 IO 线程、不自动批准）。
// 返修：同卡请求在途 → 两颗按钮 disabled；state 来自 store 的周期重读（不依赖 tick）。
package com.example.zhengdao.ui.baopu

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.zhengdao.baopu.loop.evo.EvoApprovalStore
import com.example.zhengdao.baopu.loop.evo.EvoApprovalUiState
import com.example.zhengdao.keepalive.CoroutineCrashHandler

/** 自进化待批提案栏：只读卡片＋人工批准/驳回两颗按钮，绝不自动批准；在途时按钮禁用。 */
@Composable
internal fun EvoApprovalPanel(store: EvoApprovalStore, state: EvoApprovalUiState) {
    val scope = rememberCoroutineScope { CoroutineCrashHandler }
    val failure = state.readFailure
    if (failure == null && state.cards.isEmpty() && state.note == null) return
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        if (failure != null) {
            // 1511：账本读失败/损坏时必须显示可重试错误，绝不画成空态或 0 条。
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                tonalElevation = 1.dp,
            ) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(
                        text = failure.uiText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { store.retryRead(scope) }) { Text("重试读取") }
                }
            }
        } else {
            if (state.cards.isNotEmpty()) {
                Text(
                    text = "自进化待批提案（需人工拍板）",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(8.dp))
            }
            state.cards.forEach { card ->
                val busy = card.id in state.busy
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    shape = MaterialTheme.shapes.medium,
                    tonalElevation = 1.dp,
                ) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        Text(
                            text = card.id,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        card.lines.forEach { line ->
                            Text(text = line, style = MaterialTheme.typography.bodySmall)
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Button(
                                enabled = !busy,
                                onClick = { store.approveClick(card.id, scope) },
                            ) { Text("批准") }
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton(
                                enabled = !busy,
                                onClick = { store.rejectClick(card.id, scope) },
                            ) { Text("驳回") }
                        }
                    }
                }
            }
            state.note?.let {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
