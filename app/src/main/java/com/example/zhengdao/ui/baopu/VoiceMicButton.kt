// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.ui.baopu

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.zhengdao.R
import com.example.zhengdao.baopu.voice.VoiceHoldLimits
import com.example.zhengdao.baopu.voice.VoiceHoldZone
import com.example.zhengdao.baopu.voice.VoiceMode
import com.example.zhengdao.baopu.voice.VoicePhase
import com.example.zhengdao.ui.theme.zhengdaoReady

/**
 * 第六百三十三批 · 输入框旁的麦克风按钮；第六百八十批改「结束」这一半；
 * 第六百七十九批把 HOLD 做成微信式按住说话。
 *
 * 两模式（设置里选）：
 * - HOLD 按住说：按下开录，手指上滑超过阈值进入取消区（录音条高亮变色），
 *   松手按当前位置收尾——取消区里松手整段丢弃，否则交给会话转写。
 *   **手势被外层抢走也照样按松手收尾**（finally 里调 onHoldRelease，不直接 cancel），
 *   取消只认取消区与状态行上的显式「取消」。
 * - TAP 点按：按 [VoicePhase] 判定，第一下开始，第二下收尾；收尾途中再点不重复下发。
 * 不可用（权限被拒 / 系统 ASR 不可用 / 本地模型未装）⇒ 按钮灰掉，引导由状态行给出，
 * 绝不在静默里假装录上了。
 */
@Composable
internal fun VoiceMicButton(ui: VoiceUi, modifier: Modifier = Modifier) {
    val current by rememberUpdatedState(ui)
    val desc = stringResource(R.string.voice_mic_desc)
    val cancelThresholdPx = with(LocalDensity.current) {
        VoiceHoldLimits.CANCEL_SLIDE_DP.dp.toPx()
    }
    val gesture = Modifier.pointerInput(ui.mode) {
        if (ui.mode == VoiceMode.HOLD) {
            trackHoldGesture({ current }, cancelThresholdPx)
        } else {
            detectTapGestures(onTap = { toggleTap(current) })
        }
    }
    val tint = when {
        !ui.decision.enabled -> MaterialTheme.colorScheme.onSurfaceVariant
        ui.hold.inCancelZone -> MaterialTheme.colorScheme.error
        else -> zhengdaoReady()
    }
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .then(gesture)
            .semantics { contentDescription = desc },
        contentAlignment = Alignment.Center,
    ) {
        MicGlyph(tint = tint, side = 20.dp)
    }
}

/** HOLD 手势：按下开录，上滑进取消区高亮，松手或手势被抢都走 onHoldRelease 收尾。 */
private suspend fun PointerInputScope.trackHoldGesture(
    current: () -> VoiceUi,
    cancelThresholdPx: Float,
) {
    awaitEachGesture {
        val s = current()
        val down = awaitFirstDown(requireUnconsumed = false)
        if (!s.decision.enabled) return@awaitEachGesture
        s.onHoldStart()
        var finished = false
        try {
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                val inZone = VoiceHoldZone.inCancelZone(
                    startY = down.position.y,
                    currentY = change.position.y,
                    thresholdPx = cancelThresholdPx,
                )
                s.onHoldMove(inZone)
                if (!change.pressed) {
                    s.onHoldRelease()
                    finished = true
                    break
                }
                change.consume()
            }
        } finally {
            // 手势被外层抢走：按当前取消区走松手收尾，绝不在这里直接取消。
            if (!finished) s.onHoldRelease()
        }
    }
}

/** TAP 手势：按 VoicePhase 开始/收尾；已在收尾时等 3 秒兜底，不再叠一次 stop。 */
private fun toggleTap(s: VoiceUi) {
    if (s.mode == VoiceMode.TAP && s.decision.enabled) {
        when (s.phase) {
            VoicePhase.IDLE -> s.onStart()
            VoicePhase.LISTENING -> s.onStop()
            VoicePhase.STOPPING -> Unit
        }
    }
}