// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百一十七批 · 设置 → 抱朴 →「外发花费预算」的两档拨盘（日/周）＋预算闸开关。
//
// 接线纪律：
// 1. 读写都走 [BaopuRuntime.spendBudgetStore] —— 与 [com.example.zhengdao.baopu.spend.SpendBudgetRuntime]
//    共用的**同一份**进程级账本；[com.example.zhengdao.baopu.spend.SpendGate] 每次外发前现读它，
//    所以拖完档位下一次外发就按新上限判，不用重启 App。
// 2. 改的是上限，不是记账：setDailyLimit / setWeeklyLimit 只动上限字段，账本原样落回。
// 3. 控件房型复用 640 的 [McpBudgetDialRow]：主标签＋副标题＋Material3 Slider，
//    范围/步长/默认/换算全在 [SpendBudgetDial]，这里只画控件。
package com.example.zhengdao.ui.baopu

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import com.example.zhengdao.baopu.BaopuRuntime
import com.example.zhengdao.baopu.science.time.RealClock
import com.example.zhengdao.baopu.spend.SpendBudgetRuntime
import java.time.ZoneId

@Composable
internal fun SpendBudgetDialRow() {
    val context = LocalContext.current
    // 进程级单例：与 SpendBudgetRuntime 同一实例 ⇒ 改动即时生效。
    val store = remember { BaopuRuntime.spendBudgetStore(context) }
    var daily by remember { mutableIntStateOf(SpendBudgetDial.clampDaily(store.dailyLimit())) }
    var weekly by remember { mutableIntStateOf(SpendBudgetDial.clampWeekly(store.weeklyLimit())) }
    var enabled by remember { mutableStateOf(store.gateEnabled()) }
    val unit = remember { SpendBudgetRuntime.unitLabel() }
    val now = RealClock.nowMillis()
    val zone = ZoneId.systemDefault()
    val usage = SpendBudgetDial.usageText(
        dayUsed = store.usedDaily(now, zone),
        dayLimit = store.dailyLimit(),
        weekUsed = store.usedWeekly(now, zone),
        weekLimit = store.weeklyLimit(),
        unitLabel = unit,
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = SpendBudgetDial.GATE_LABEL,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = SpendBudgetDial.GATE_SUBTITLE,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = enabled,
                onCheckedChange = { on ->
                    enabled = on
                    store.setGateEnabled(on)
                },
            )
        }
        SpendDialSlider(
            label = SpendBudgetDial.DAILY_LABEL,
            valueText = SpendBudgetDial.dailyText(daily, unit),
            value = daily.toFloat(),
            range = SpendBudgetDial.DAILY_RANGE,
            steps = SpendBudgetDial.DAILY_SLIDER_STEPS,
            subtitle = SpendBudgetDial.SUBTITLE,
            onValue = { raw ->
                daily = SpendBudgetDial.commitDailyIfChanged(
                    current = daily,
                    next = SpendBudgetDial.dailyOfSlider(raw),
                    setLimit = { store.setDailyLimit(it) },
                )
            },
        )
        SpendDialSlider(
            label = SpendBudgetDial.WEEKLY_LABEL,
            valueText = SpendBudgetDial.weeklyText(weekly, unit),
            value = weekly.toFloat(),
            range = SpendBudgetDial.WEEKLY_RANGE,
            steps = SpendBudgetDial.WEEKLY_SLIDER_STEPS,
            subtitle = usage,
            onValue = { raw ->
                weekly = SpendBudgetDial.commitWeeklyIfChanged(
                    current = weekly,
                    next = SpendBudgetDial.weeklyOfSlider(raw),
                    setLimit = { store.setWeeklyLimit(it) },
                )
            },
        )
        // 1534：重启后遗留的未决预占显示、对账依据与补记/释放入口（与同一份运行时/账本相连）。
        SpendPendingRecoverySection()
    }
}

/** 与 640 [McpBudgetDialRow] 同房型的一档滑杆：主标签 + 当前值 + Slider + 副标题。 */
@Composable
private fun SpendDialSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    subtitle: String,
    onValue: (Float) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
            value = value,
            onValueChange = onValue,
            valueRange = range,
            steps = steps,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}