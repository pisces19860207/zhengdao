// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百六十三批 · 776 提案 ID 唯一性的只读出口（中性口，仿 1446 EvoApprovalReadPort）：
// 只把「该提案 ID 是否已入提案账」回显给推演引擎门面；不进八阶段、不改 SimLevel、不落账、不写任何行。
// 本口不直接碰文件类型（SimSourceAssert 禁字），只传 String 路径转发给 EvoGovernance.proposalIdTaken。
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.baopu.loop.evo.EvoGovernance

/** 提案 ID 唯一性只读中性口：rootPath 空 ⇒ false（不造默认占用）；其余转发只读查重。 */
internal object EvoProposalReadPort {

    /** 供 SimStep / WorldModel 只读转发；不写盘、不改状态。 */
    fun taken(rootPath: String?, proposalId: String): Boolean =
        EvoGovernance.proposalIdTaken(rootPath, proposalId)
}
