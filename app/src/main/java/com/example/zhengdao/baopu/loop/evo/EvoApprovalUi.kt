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

    /** 只读现读提案账：只收 PENDING_HUMAN 且三行卡合规的提案；不写任何账。 */
    fun pending(wsRoot: File): List<EvoPendingCard> {
        val out = ArrayList<EvoPendingCard>()
        runCatching {
            EvoLedger(wsRoot).proposals()
                .filter { it.status == EvoProposalStatus.PENDING_HUMAN && it.changes.size == 1 }
                .forEach { p ->
                    val lines = EvoApprovalCard.lines(p.changes, p.counterexamples)
                    if (EvoApprovalCard.compliant(lines)) out += EvoPendingCard(p.id, lines)
                }
        }
        return out
    }

    /** 门面只读行：路径空 ⇒ absent 行；否则只盘点待批数与每张卡的三行摘要，不写盘。 */
    fun pendingLine(rootPath: String?): String {
        if (rootPath.isNullOrBlank()) return "[审批入口] absent｜无工作区"
        val cards = runCatching { pending(File(rootPath)) }
            .getOrElse { return "[审批入口] absent｜读不出（${it.javaClass.simpleName}）" }
        val head = "[审批入口] 待批 ${cards.size}"
        if (cards.isEmpty()) return "$head｜无待批"
        return "$head｜" + cards.joinToString("；") { c -> c.id + "：" + c.lines.joinToString(" / ") }
    }
}
