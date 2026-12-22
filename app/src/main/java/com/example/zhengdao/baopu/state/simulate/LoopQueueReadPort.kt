// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百五十一批 · 776 队列消费闭环的只读出口（中性口，仿 1446 审批事务只读口）：
// 只把 loop 两队列的生命周期计数回显给推演引擎门面；不进八阶段、不改 SimLevel、不落账、不消费不写盘。
// 本口不直接碰文件类型，只传路径串转发给 LoopQueueStatus.line。
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.baopu.loop.LoopQueueStatus

/** 队列闭环只读中性口：rootPath 空 ⇒ absent 行；其余转发 LoopQueueStatus.line（只读折叠计数）。 */
internal object LoopQueueReadPort {

    /** 供 SimStep / WorldModel 只读转发；不消费、不写盘、不改状态。 */
    fun line(rootPath: String?): String = LoopQueueStatus.line(rootPath)
}
