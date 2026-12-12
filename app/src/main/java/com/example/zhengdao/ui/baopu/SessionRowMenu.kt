// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 1315（2026-12-11 · 真机走查三期③）：会话行的两个手势收口到这里。
//
// 病根（走查原文）：
//   ① **长按直接弹「删除这个会话？」**——唯一动作就是移入回收站，长按＝删除；
//   ② **右滑没有任何反应**（400→1150 滑完抽屉还在，像"滑了没滑"）。
//
// 三条口径：
//   ① **破坏性动作不许放长按第一位**：长按先出菜单，「重命名」在第一、「移到回收站」在最后且红字；
//   ② **右滑有动作**：右滑同样出这个菜单（右向本来就是抽屉没用的方向，不会跟"左滑关抽屉"抢）；
//   ③ **只改交互不改数据模型**：重命名写的是库里已有的 `session.title` 一列，不加字段、不加表。
package com.example.zhengdao.ui.baopu

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.zhengdao.R
import kotlin.math.abs

/** 右滑多远算"要出菜单"（dp）：48dp 与本仓触摸目标同口径，短于此仍视为误触。 */
internal const val SESSION_SWIPE_MENU_DP = 48

/** 会话标题上限（重命名用）。**按字符数**截断，不按字节：中文一字算一，别把标题截成半个字。 */
internal const val SESSION_TITLE_MAX_CHARS = 40

/**
 * 重命名输入的归一：去首尾空白、连续空白压成一个、超过 [SESSION_TITLE_MAX_CHARS] 截断。
 * 归一后为空 ⇒ `null`（**不许存空标题**：空标题在列表里会退回"取首条消息"，等于改名没生效）。
 * 纯函数，单测直接喂字符串。
 */
internal fun normalizedSessionTitle(raw: String): String? {
    val squeezed = raw.trim().replace(Regex("\\s+"), " ")
    if (squeezed.isEmpty()) return null
    return if (squeezed.length <= SESSION_TITLE_MAX_CHARS) {
        squeezed
    } else {
        squeezed.substring(0, SESSION_TITLE_MAX_CHARS)
    }
}

/**
 * 只认**向右**横移的手势（右滑出菜单）。
 *
 * 为什么不用 `detectHorizontalDragGestures`：它一旦过 slop 就 consume，
 * 向左的横移也会被吃掉 ⇒ 抽屉"左滑关掉"这条既有手势在会话行上就没了。
 * 这里先看方向：竖着走 ⇒ 直接退出、一个事件都不吃（让列表滚动）；
 * 向左走 ⇒ 不 consume（让抽屉自己收）；只有明确向右且过了阈值才 consume 并回调一次。
 */
@Composable
internal fun Modifier.rightSwipeToMenu(key: Any?, onSwipe: () -> Unit): Modifier {
    val latest = rememberUpdatedState(onSwipe)
    val thresholdPx = with(LocalDensity.current) {
        SESSION_SWIPE_MENU_DP.dp.toPx()
    }
    return this.pointerInput(key, thresholdPx) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var dxTotal = 0f
            var dyTotal = 0f
            var fired = false
            while (!fired) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                // 位移直接取两点之差，不走 positionChange()：那个 API 在"已被别人 consume"时返回 0，
                // 而会话行里还有一个 combinedClickable 在同一个手势上——用它会出现"滑了没反应"（正是 F3）。
                val delta = change.position - change.previousPosition
                dxTotal += delta.x
                dyTotal += abs(delta.y)
                // 竖着走 ⇒ 这是滚动，让出去（不 consume，父层照常滚）。
                if (dyTotal > abs(dxTotal)) break
                // 向左 ⇒ 抽屉的"左滑关上"要用，一并不吃。
                if (dxTotal <= 0f) continue
                change.consume()
                if (dxTotal >= thresholdPx) {
                    fired = true
                    latest.value()
                }
            }
        }
    }
}

/**
 * 会话行菜单（长按／右滑共用）。
 *
 * 排布是判据本身（R4「长按不再是直接删除」）：
 *   第一行 **重命名…**（非破坏性，先把人能做的事给他）；
 *   第二行 **移到回收站…**（红字、在最后，点下去还要过一道确认卡）。
 * 没有把删除放第一位，也没有把删除做成"长按即执行"。
 */
@Composable
internal fun SessionRowMenuDialog(
    title: String,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.baopu_session_menu_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                MenuActionLine(
                    text = stringResource(R.string.baopu_session_menu_rename),
                    color = MaterialTheme.colorScheme.onSurface,
                    onClick = onRename,
                )
                MenuActionLine(
                    text = stringResource(R.string.baopu_session_menu_delete),
                    color = MaterialTheme.colorScheme.error,
                    onClick = onDelete,
                )
            }
        },
        // 取消只放 dismissButton：菜单里两行本身就是动作，底下不再多一个"主按钮"
        // （把「取消」做成主色按钮＝反过来催人按它）。
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}

/** 菜单里的一行：整行可点、左对齐、48dp 高（与本仓触摸目标同口径）。 */
@Composable
private fun MenuActionLine(
    text: String,
    color: Color,
    onClick: () -> Unit,
) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) {
        Text(
            text = text,
            color = color,
            textAlign = TextAlign.Start,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * 重命名对话框：输入框初值＝现标题；空白时**保存键不可按**（不是按了再报错）。
 *
 * @param initial 现标题（空串＝还没取到标题，也允许改）
 * @param onSave 收到的是**已归一**的标题（非空、≤40 字）
 */
@Composable
internal fun SessionRenameDialog(
    initial: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember(initial) { mutableStateOf(initial) }
    val normalized = normalizedSessionTitle(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.baopu_session_rename_title)) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                )
                Text(
                    text = stringResource(R.string.baopu_session_rename_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { normalized?.let(onSave) },
                enabled = normalized != null,
            ) {
                Text(stringResource(R.string.baopu_session_rename_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}
