// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百一十七批 · 「预算已用尽」卡的宿主（独立文件：BaopuScreen 被门禁钉着整文件只许 1 处 Dialog(）。
//
// 出卡时机：三类外发（图像生成 / 视觉 / 评测 V35）前 [SpendGate] 判超预算时，
// [SpendBudgetRuntime.guard] 把 [SpendExhaustedCard] 放进 StateFlow；这里监听并弹出。
// 1500：权重/账本 fail-closed 时显式展示拒绝原因，恢复 Active 后自动消失，不把坏权重当 zero。
// 卡上逐字给出本周用量与本轮预计（同 [SpendExhaustedCard.text]：工具回执也是同一份文字）。
package com.example.zhengdao.ui.baopu

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.example.zhengdao.baopu.spend.SpendBudgetRuntime
import com.example.zhengdao.baopu.spend.SpendBudgetStatus

@Composable
internal fun SpendBudgetCardHost() {
    val card by SpendBudgetRuntime.card.collectAsState()
    val status by SpendBudgetRuntime.status.collectAsState()
    val current = card
    if (current != null) {
        AlertDialog(
            onDismissRequest = { SpendBudgetRuntime.dismissCard() },
            title = { Text(current.title()) },
            text = { Text(current.text()) },
            confirmButton = {
                TextButton(onClick = { SpendBudgetRuntime.dismissCard() }) {
                    Text("知道了")
                }
            },
        )
    } else if (status.state == SpendBudgetStatus.State.FAIL_CLOSED) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("外发预算不可用") },
            text = { Text(status.line()) },
            confirmButton = { TextButton(onClick = {}) { Text("知道了") } },
        )
    }
}