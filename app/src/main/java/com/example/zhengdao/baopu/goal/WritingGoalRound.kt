// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百三十七批（2026-12-14）· **生产挂点**（两处，都是只读或只写目标账）：
//
// 1. 轮末（`evolution/EvolutionWiring.onRunSettled` 收工家族一行）：每轮收工判一次三态。
//    盘上没有目标 ⇒ `endRound` 返 null，**一个字节不写、一句不说**（空跑不动既有路径）。
// 2. 续跑（`agent/RunEngine.seedPledge` 接回军令状/目标的同一格）：把「做到第几步 /
//    下一步」写成一行提示。**只出字**：不调任何写作工具、不碰正文。
//
// 边界（派工单 §边界「只做目标与提示；不自动续写正文；不改写作流程」）：
// 本文件不含任何写作逻辑，也不改任何写作工具的入参/出参；它只读目标账、只写目标账。
package com.example.zhengdao.baopu.goal

import com.example.zhengdao.baopu.plan.GoalBoard
import com.example.zhengdao.core.RunLog
import com.example.zhengdao.core.TimeFormats
import java.io.File

internal object WritingGoalRound {

    /**
     * 轮末判一次三态（生产调用点：`EvolutionWiring.onRunSettled` 末尾一行）。
     *
     * 判读失败只 log 不带崩本轮（与「账写失败只 log」同一条纪律）。
     *
     * @return null ＝没挂工作区／盘上没有目标（什么都没发生）
     */
    fun onSettle(nowMs: Long): GoalRoundDriver.RoundResult? {
        val ws = GoalBoard.workspace() ?: return null
        return runCatching {
            GoalRoundDriver.endRound(ws, GoalRoundDriver.Evidence(), TimeFormats.logStamp(nowMs))
        }.getOrElse {
            RunLog.log("写作目标本轮判读失败：${it.javaClass.simpleName}")
            null
        }
    }

    /**
     * 重启后要说给用户的那一段（生产调用点：`RunEngine.seedPledge` 末尾）。
     *
     * @return null ＝盘上没有目标（重启后不冒出一段假进度）
     */
    fun onResume(workspace: File): String? =
        GoalResume.readBack(workspace).takeIf { it.found }?.let { GoalResume.render(it) }
}