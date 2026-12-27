// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百六十九批 · 776 自进化人工审批入口的只读读数层：
// 只把提案账里 PENDING_HUMAN 的行按 776 人批一屏三行（EvoApprovalCard）拼成可渲染卡片；
// 不写盘、不审、不批、不驳——批准/驳回只由界面上的人点按钮调 EvoService 完成。
package com.example.zhengdao.baopu.loop.evo

import java.io.File

/** 一张待批卡：id 供人点按钮定位，lines 恒为合规三行（改什么/影响谁/反例几条）。 */
internal data class EvoPendingCard(val id: String, val lines: List<String>)

internal object EvoApprovalUi {

    /** 1511：只读现读提案账，返回可区分结果；I/O 失败与坏行绝不伪装空账或 0 条。 */
    fun pending(wsRoot: File): EvoReadResult<List<EvoPendingCard>> =
        EvoLedger(wsRoot).proposalsResult().map { rows ->
            val out = ArrayList<EvoPendingCard>()
            rows.filter { it.status == EvoProposalStatus.PENDING_HUMAN && it.changes.size == 1 }
                .forEach { p ->
                    val lines = EvoApprovalCard.lines(p.changes, p.counterexamples)
                    if (EvoApprovalCard.compliant(lines)) out += EvoPendingCard(p.id, lines)
                }
            out
        }

    /** 门面只读行：路径空 ⇒ absent 行；读失败/账本损坏 ⇒ 明确可重试错误，绝不显示「无待批」。 */
    fun pendingLine(rootPath: String?): String {
        if (rootPath.isNullOrBlank()) return "[审批入口] absent｜无工作区"
        return when (val result = pending(File(rootPath))) {
            is EvoReadResult.Success -> {
                val cards = result.data
                val head = "[审批入口] 待批 ${cards.size}"
                if (cards.isEmpty()) "$head｜无待批"
                else "$head｜" + cards.joinToString("；") { c -> c.id + "：" + c.lines.joinToString(" / ") }
            }
            is EvoReadResult.Failure -> "[审批入口] ${result.uiText}"
        }
    }
}
