// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百六十九批 · 776 审批事务的启动恢复入口：
// 1446 的 EvoApprovalTxn.recover 原先只在 LoopService.settle（下一次收工）触发；
// app 启动时也补一次幂等恢复，不必等下一轮收工。只按已落盘批准记录补写，不代人行批。
package com.example.zhengdao.baopu.loop.evo

import android.content.Context
import com.example.zhengdao.baopu.BaopuRuntime
import com.example.zhengdao.baopu.science.time.RealClock
import com.example.zhengdao.core.RunLog
import java.io.File

internal object EvoStartupRecovery {

    /** 幂等恢复单次入口（JVM 可直测）：失败只记一行日志，不抛、不阻断启动。 */
    fun recoverAt(wsRoot: File, nowMs: Long): EvoRecoveryReport? =
        runCatching { EvoApprovalTxn.recover(wsRoot, nowMs) }
            .onFailure {
                RunLog.log("智能闭环：启动审批事务恢复失败（${it.javaClass.simpleName}: ${it.message}）")
            }
            .onSuccess { report ->
                if (report.recovered.isNotEmpty()) {
                    RunLog.log("智能闭环：启动审批事务已恢复 " + report.recovered.joinToString(","))
                }
            }
            .getOrNull()

    /** 冷启装配：后台线程跑（264 主线程零读盘），可注入工作区根与时钟供测试。 */
    fun install(
        context: Context,
        wsRootOf: (Context) -> File = { BaopuRuntime.workspaceRoot(it) },
        nowMsOf: () -> Long = { RealClock.nowMillis() },
    ) {
        val appCtx = context.applicationContext
        start(wsRootOf(appCtx), nowMsOf())
    }

    /** 冷启后台恢复线程本体（JVM 可直测）：立刻返回线程，recoverAt 在守护线程里跑，调用方不阻塞。 */
    internal fun start(wsRoot: File, nowMs: Long): Thread =
        Thread { runCatching { recoverAt(wsRoot, nowMs) } }
            .apply { isDaemon = true; name = "zhengdao-evo-startup-recover" }
            .also { it.start() }
}
