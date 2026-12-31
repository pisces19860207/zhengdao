// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百六十三批 · 776 提案 ID 唯一性的只读出口（中性口，仿 1446 EvoApprovalReadPort）：
// 只把「该提案 ID 是否已入提案账」回显给推演引擎门面；不进八阶段、不改 SimLevel、不落账、不写任何行。
// 本口不直接碰文件类型（SimSourceAssert 禁字），只传 String 路径转发给 EvoGovernance 的三态/兼容查重口。
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.baopu.loop.evo.EvoGovernance
import com.example.zhengdao.baopu.loop.evo.EvoProposalIdCheck

/** 提案 ID 唯一性只读中性口：三态口 [check] + 1463 兼容 Boolean 口 [taken]；不写盘、不改状态。 */
internal object EvoProposalReadPort {

    /** 1484 三态查重中性口：无法确认不得当「确认不存在」，只传 String 路径（守 Sim 禁字闸）。 */
    fun check(rootPath: String?, proposalId: String): EvoProposalIdCheck =
        EvoGovernance.proposalIdCheck(rootPath, proposalId)

    /**
     * 1463 兼容口，供 SimStep / WorldModel 只读转发；1484 fail-closed：
     * 账本读失败/坏行 ⇒ true（不可当未占用），路径/ID 空仍为 false。
     */
    fun taken(rootPath: String?, proposalId: String): Boolean =
        EvoGovernance.proposalIdTaken(rootPath, proposalId)
}
