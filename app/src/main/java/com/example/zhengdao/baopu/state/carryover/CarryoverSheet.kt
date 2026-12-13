// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百二十五批 · 唯一机读出口：清单十行、四档四行、未完成动作一行。
// 上层不许自己拼这几行——拼出来的格式一散，判据与夹具就对不上了。
package com.example.zhengdao.baopu.state.carryover

internal object CarryoverSheet {

    /** 清单一区：十行，逐项一档一态。 */
    fun ledgerLine(ledger: CarryoverLedger): String = ledger.line()

    /** 未完成动作单列：它是下一场开场必须接住的东西，不能混在十行里被带过去。 */
    fun openLine(ledger: CarryoverLedger): String {
        val open = ledger.openActions()
        return "未完成动作：" + if (open.isEmpty()) "无" else open.joinToString("；")
    }

    /** 四档跳跃一档一行：每行十项，每项「恢复/留存」两列。 */
    fun tableLine(): String = JumpTier.entries.joinToString("\n") { tier ->
        tier.label + "｜" + ResidueItem.ordered().joinToString("；") { item ->
            val rule = CarryoverCatalog.rule(item, tier)
            item.label + "=" + rule.recovery.label + "/" + rule.retention.label
        }
    }

    /** 一场结束时的完整回执：清单 + 未完成动作 + 四档表。 */
    fun block(ledger: CarryoverLedger): String =
        ledgerLine(ledger) + "\n" + openLine(ledger) + "\n四档跳跃：\n" + tableLine()

    /** 一跳的回执：新清单 + 这一跳冒出来的结论。 */
    fun jumpLine(result: CarryoverChecks.JumpResult): String =
        ledgerLine(result.ledger) + "\n" + openLine(result.ledger) + "\n" +
            CarryoverChecks.summary(result.findings) + "\n" +
            result.findings.joinToString("\n") { it.line() }
}
