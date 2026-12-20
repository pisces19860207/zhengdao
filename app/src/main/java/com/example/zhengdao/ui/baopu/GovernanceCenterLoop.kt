// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批（2026-12-20）· 治理中心「智能闭环」只读块（段A）。
//
// 为什么单独一个文件：沿用 561/774 的取舍——块本体放这里，治理中心屏里只留一行编排。
//
// 口径（用户 2026-11-21 入口纪律）：
//   · **零新增入口**：本块不占抽屉，不加按钮，没有开关；后台由收工旁路跑；
//   · **只读**：这一行来自 LoopGovernance.snapshot(wsRoot)，只有计数、占比、队列条数与
//     上浮门槛状态，没有写口，也不在这里拍板（要拍板去决策中心）；
//   · **不碰读数/判据/拓扑**：527 那条取数路与既有判据一个字不动。
package com.example.zhengdao.ui.baopu

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.zhengdao.R
import com.example.zhengdao.ui.SectionCard

/**
 * 「智能闭环」只读一行：事件入账 · 待审候选 · 未消解冲突 · 错题与缺口 · 上浮门槛状态。
 *
 * @param summary 数据层只读快照（[com.example.zhengdao.baopu.loop.LoopGovernance.snapshot]）；
 *   null＝首读未回，先占位，不猜内容。
 */
@Composable
internal fun LoopSection(summary: String?) {
    SectionCard(
        title = stringResource(R.string.gc_loop_title),
        // 1315：只读块（本块零写口、无开关）——右上明说「只读」，点标题没有任何动作。
        tag = stringResource(R.string.gc_tag_readonly),
    ) {
        Text(
            text = stringResource(R.string.gc_loop_hint),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        Text(
            text = summary ?: stringResource(R.string.common_loading),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}