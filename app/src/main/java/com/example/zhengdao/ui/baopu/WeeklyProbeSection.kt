// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百七十八批 · 950 周求证的**用户可见入口**（决策中心 · 御案页签）。
// 只画当前周真实 ProbeRound 里的问题（最多 3 条），+/− 回答经控制器落 950 求证账；
// 无轮次/无问题 ⇒ 调用方不渲染（如实空态，不造假题）；已答过的行禁点（幂等，不重复记账）。
package com.example.zhengdao.ui.baopu

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.zhengdao.R
import com.example.zhengdao.baopu.userprofile.WeeklyProbePanel
import com.example.zhengdao.baopu.userprofile.WeeklyProbeRow

/** 本周求证组（御案页签内）：panel 无行时由调用方跳过，不占位。 */
@Composable
internal fun WeeklyProbeGroup(
    panel: WeeklyProbePanel,
    onAnswer: (predictionId: String, plus: Boolean) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Text(
            text = stringResource(R.string.probe_group_title),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = stringResource(R.string.probe_group_hint),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp, bottom = 6.dp),
        )
        panel.rows.forEach { row -> WeeklyProbeItemRow(row, onAnswer) }
    }
}

@Composable
private fun WeeklyProbeItemRow(
    row: WeeklyProbeRow,
    onAnswer: (predictionId: String, plus: Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = row.question,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
        )
        if (row.answered) {
            Text(
                text = stringResource(R.string.probe_already_answered, row.answerLabel),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            TextButton(onClick = { onAnswer(row.predictionId, true) }) { Text("+") }
            TextButton(onClick = { onAnswer(row.predictionId, false) }) { Text("−") }
        }
    }
}
