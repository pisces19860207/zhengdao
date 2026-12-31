// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百一十七批 · 「预算已用尽」卡的宿主（独立文件：BaopuScreen 被门禁钉着整文件只许 1 处 Dialog(）。
//
// 出卡时机：三类外发（图像生成 / 视觉 / 评测 V35）前 [SpendGate] 判超预算时，
// [SpendBudgetRuntime.guard] 把 [SpendExhaustedCard] 放进 StateFlow；这里监听并弹出。
// 1500：权重/账本 fail-closed 时显式展示拒绝原因，恢复 Active 后自动消失，不把坏权重当 zero。
// 1528：FAIL_CLOSED 提示允许用户关闭（手势/返回/知道了），但关闭只是 UI 可见性：
// 不解除 FAIL_CLOSED、不清账本、不改回 Active、不恢复外发；同一段失败保持隐藏，
// 重新进入页面（host 重建）/离开后重进/失败原因变化时重新可见。耗尽卡仍优先。
// 卡上逐字给出本周用量与本轮预计（同 [SpendExhaustedCard.text]：工具回执也是同一份文字）。
package com.example.zhengdao.ui.baopu

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.zhengdao.baopu.spend.SpendBudgetRuntime
import com.example.zhengdao.baopu.spend.SpendBudgetStatus
import com.example.zhengdao.baopu.spend.SpendExhaustedCard

/**
 * 1528 · FAIL_CLOSED 提示的 UI 可见性状态（与预算运行态 [SpendBudgetRuntime.status] 分离）。
 *
 * - [segment]：当前这段 FAIL_CLOSED 提示的标识（null = 不在 FAIL_CLOSED；值为失败原因）。
 * - [dismissed]：当前段是否已被用户关闭。
 *
 * 关闭只把当前段记为已读；离开 FAIL_CLOSED 再回来、失败原因变化或 host 重建都会换新段/归零。
 */
internal data class FailClosedPromptState(
    val segment: String? = null,
    val dismissed: Boolean = false,
) {
    val visible: Boolean get() = segment != null && !dismissed
}

internal object SpendBudgetFailClosedUi {

    /** FAIL_CLOSED 与 1534 的 PENDING_RECOVERY 都要给出可见提示；同一原因视为同一段。 */
    fun segmentOf(status: SpendBudgetStatus): String? =
        if (status.state == SpendBudgetStatus.State.FAIL_CLOSED ||
            status.state == SpendBudgetStatus.State.PENDING_RECOVERY
        ) {
            status.reason.orEmpty()
        } else {
            null
        }

    /** 跟随运行态推进 UI 状态：同段保留已关闭；换段/原因变化/离开后重进一律重新可显示。 */
    fun observe(prev: FailClosedPromptState, status: SpendBudgetStatus): FailClosedPromptState {
        val segment = segmentOf(status) ?: return FailClosedPromptState()
        if (prev.segment == segment) return prev
        return FailClosedPromptState(segment = segment, dismissed = false)
    }

    /** 用户关闭/知道了：只改 UI 可见性（记当前段已读），不触碰 [SpendBudgetRuntime]。 */
    fun dismiss(state: FailClosedPromptState): FailClosedPromptState =
        if (state.segment == null) state else state.copy(dismissed = true)

    /** 是否显示 FAIL_CLOSED 提示：耗尽卡优先；必须是当前那个 FAIL_CLOSED 段且未被关闭。 */
    fun shouldShow(
        card: SpendExhaustedCard?,
        status: SpendBudgetStatus,
        state: FailClosedPromptState,
    ): Boolean {
        val segment = segmentOf(status) ?: return false
        return card == null && state.segment == segment && !state.dismissed
    }
}

@Composable
internal fun SpendBudgetCardHost() {
    val card by SpendBudgetRuntime.card.collectAsState()
    val status by SpendBudgetRuntime.status.collectAsState()
    var prompt by remember { mutableStateOf(SpendBudgetFailClosedUi.observe(FailClosedPromptState(), status)) }
    LaunchedEffect(status) {
        prompt = SpendBudgetFailClosedUi.observe(prompt, status)
    }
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
    } else if (SpendBudgetFailClosedUi.shouldShow(current, status, prompt)) {
        val dismissPrompt: () -> Unit = { prompt = SpendBudgetFailClosedUi.dismiss(prompt) }
        AlertDialog(
            onDismissRequest = dismissPrompt,
            title = { Text("外发预算不可用") },
            text = { Text(status.line()) },
            confirmButton = { TextButton(onClick = dismissPrompt) { Text("知道了") } },
        )
    }
}
