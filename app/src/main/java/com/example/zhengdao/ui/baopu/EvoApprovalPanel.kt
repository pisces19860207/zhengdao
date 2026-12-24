// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百六十九批 · 776 自进化人工审批入口（决策中心「提案」页签内）：
// 按 776 人批一屏三行（EvoApprovalCard）渲染待批提案；每卡两颗按钮，只有真人点击才调
// EvoService.approveByUser / rejectByUser。写盘在 IO 线程（264 主线程零读盘）；无自动批准。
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.zhengdao.baopu.loop.evo.EvoPendingCard
import com.example.zhengdao.baopu.loop.evo.EvoService
import com.example.zhengdao.baopu.science.time.RealClock
import com.example.zhengdao.keepalive.CoroutineCrashHandler
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 自进化待批提案栏：只读卡片＋人工批准/驳回两颗按钮，绝不自动批准。 */
@Composable
internal fun EvoApprovalPanel(
    wsRoot: File,
    cards: List<EvoPendingCard>,
    onActionDone: () -> Unit,
) {
    if (cards.isEmpty()) return
    var note by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope { CoroutineCrashHandler }

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(
            text = "自进化待批提案（需人工拍板）",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(8.dp))
        cards.forEach { card ->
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
                            onClick = {
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) {
                                        EvoService.approveByUser(wsRoot, card.id, RealClock.nowMillis())
                                    }
                                    note = if (result.approved) "已批准：${card.id}" else "未批准：${result.fail?.cn ?: "不满足条件"}"
                                    onActionDone()
                                }
                            },
                        ) { Text("批准") }
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    val ok = withContext(Dispatchers.IO) {
                                        EvoService.rejectByUser(wsRoot, card.id, RealClock.nowMillis())
                                    }
                                    note = if (ok) "已驳回：${card.id}" else "未驳回：${card.id}"
                                    onActionDone()
                                }
                            },
                        ) { Text("驳回") }
                    }
                }
            }
        }
        note?.let {
            Spacer(Modifier.height(4.dp))
            Text(
                text = it,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
