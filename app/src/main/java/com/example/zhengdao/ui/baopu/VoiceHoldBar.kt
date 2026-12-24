// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.ui.baopu

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.zhengdao.R
import com.example.zhengdao.baopu.voice.VoiceHoldClock
import com.example.zhengdao.baopu.voice.VoiceHoldLimits
import com.example.zhengdao.ui.theme.rCard

/**
 * 第六百七十九批 · 微信式按住说话的录音条：波形 ＋ 计时 ＋「上滑取消」提示。
 *
 * 只在 [VoiceUi.hold] 的 active 为 true 时出现；手指进入取消区时整条底色切成
 * errorContainer 并把提示换成「松开取消」。波形只是把内存里的 0..1 振幅数字画成柱子，
 * 不读音频、不写文件。
 */
@Composable
internal fun VoiceHoldBar(ui: VoiceUi) {
    if (!ui.hold.active) return
    val cancel = ui.hold.inCancelZone
    val container = if (cancel) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val content = if (cancel) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(
        shape = RoundedCornerShape(rCard),
        color = container,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            WaveformBars(
                samples = ui.hold.samples,
                tint = content,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = VoiceHoldClock.format(ui.hold.elapsedMs),
                style = MaterialTheme.typography.labelLarge,
                color = content,
            )
            Text(
                text = stringResource(
                    if (cancel) R.string.voice_hold_release_cancel else R.string.voice_hold_slide_cancel,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = content,
            )
        }
    }
}

@Composable
private fun WaveformBars(samples: List<Float>, tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.height(28.dp)) {
        val count = VoiceHoldLimits.WAVEFORM_BARS
        val recent = samples.takeLast(count)
        val first = count - recent.size
        val slot = size.width / count
        val barWidth = (slot * 0.5f).coerceAtLeast(1f)
        for (index in 0 until count) {
            val level = if (index >= first) recent[index - first].coerceIn(0f, 1f) else 0.08f
            val minHeight = size.height * 0.12f
            val barHeight = minHeight + (size.height - minHeight) * level
            drawRoundRect(
                color = tint,
                topLeft = Offset(
                    x = index * slot + (slot - barWidth) / 2f,
                    y = (size.height - barHeight) / 2f,
                ),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
        }
    }
}