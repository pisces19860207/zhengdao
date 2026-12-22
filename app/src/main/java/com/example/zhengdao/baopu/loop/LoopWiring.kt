// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段A · 生产落点（挂 TriggerWiring.onRunSettled 的后台旁路）。
//
// 零新增入口：不改抽屉、不加按钮、不弹窗、不参与 ran 计数；失败只记一行日志，
// 不让闭环账本拖垮收工链路（TriggerWiring 外层仍有 safe 兜底）。
package com.example.zhengdao.baopu.loop

import com.example.zhengdao.baopu.science.time.RealClock
import android.content.Context
import com.example.zhengdao.baopu.BaopuRuntime
import com.example.zhengdao.core.RunLog

/** 收工结算落点：每轮收工把关键事件入账一次（世界状态 / 推演冲突 / 两队列 / 上浮）。 */
internal object LoopWiring {

    fun onRunSettled(ctx: Context, nowMs: Long = RealClock.nowMillis(), sessionId: Long? = null): SettleOutcome? =
        runCatching {
            val wsRoot = BaopuRuntime.workspaceRoot(ctx)
            val outcome = LoopService.settle(wsRoot, nowMs, sessionId)
            RunLog.log(
                "智能闭环：收工入账 事件+" + outcome.eventsAdded + " 冲突+" + outcome.conflictsAdded +
                    " 错题+" + outcome.wrongAdded + " 缺口+" + outcome.gapAdded +
                    " 出队+" + (outcome.queueResolved + outcome.queueRejected) + " 重入+" + outcome.queueRequeued +
                    " 判态=" + outcome.verdict.cn + " 上浮=" + outcome.escalation.size,
            )
            outcome
        }.onFailure {
            RunLog.log("智能闭环：收工入账失败（" + it.javaClass.simpleName + ": " + it.message + "）")
        }.getOrNull()
}