// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段C · 人批一屏三行（改什么 / 影响谁 / 反例几条）。
// 零新增入口：只做只读卡面，不接抽屉/页签/按钮；不合规（多行/带结论）一律不画。
package com.example.zhengdao.ui.baopu

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.zhengdao.baopu.loop.evo.EvoApprovalCard

@Composable
internal fun EvoApprovalCardView(lines: List<String>) {
    val safe = if (EvoApprovalCard.compliant(lines)) lines else emptyList()
    Column(modifier = Modifier.fillMaxWidth()) {
        safe.forEach { line ->
            Text(text = line, style = MaterialTheme.typography.bodyMedium)
        }
    }
}