// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十六批 · 776 审批写入可恢复事务的只读出口（中性口，仿 1430 ProfileReadPort）：
// 只把 loop/evo 的审批事务盘点回显给推演引擎门面；不进八阶段、不改 SimLevel、不落账、不恢复写盘。
// 本口不直接碰文件类型（SimSourceAssert 禁字），只传 String 路径转发给 EvoApprovalTxn.statusLine。
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.baopu.loop.evo.EvoApprovalTxn
import com.example.zhengdao.baopu.loop.evo.EvoApprovalUi

/** 审批事务只读中性口：rootPath 空 ⇒ absent 行；其余转发 EvoApprovalTxn.statusLine（只读审计）。 */
internal object EvoApprovalReadPort {

    /** 供 SimStep / WorldModel 只读转发；不恢复、不写盘、不改状态。 */
    fun line(rootPath: String?): String = EvoApprovalTxn.statusLine(rootPath)

    /** 1469：只读回显待批提案三行卡；不批准、不驳回、不写盘。 */
    fun pendingLine(rootPath: String?): String = EvoApprovalUi.pendingLine(rootPath)
}
