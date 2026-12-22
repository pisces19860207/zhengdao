// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十五批 · 776 真历史回放的只读出口（中性口，仿 1430 ProfileReadPort / 950 SimulatedUserReadPort）：
// 只把 loop/reflect 的真历史回放回显给推演引擎门面；不进八阶段、不改 SimLevel、不落账、不重算判定。
// 回放两端由 ReflectHistoryService 从三路真源独立读取；本口只转发一行可核对的字样。
package com.example.zhengdao.baopu.loop.reflect

import com.example.zhengdao.baopu.loop.reflect.ReflectHistoryService
import java.io.File

/** 真历史回放只读中性口：rootPath 空 ⇒ absent 行；其余转发 ReflectHistoryService.replayLine。 */
internal object ReflectReplayReadPort {

    fun line(rootPath: String?, decisionId: String, nowMs: Long): String {
        if (rootPath.isNullOrBlank()) return "[反思回放] absent｜无工作区｜不记无差量"
        return ReflectHistoryService.replayLine(File(rootPath), decisionId, nowMs)
    }

    /** 1465 落盘门禁只读口：只转发 ReflectHistoryService.persistGateLine（不落账、不重放 append）。 */
    fun persistGateLine(rootPath: String?, decisionId: String, nowMs: Long): String {
        if (rootPath.isNullOrBlank()) return "[反思回放] absent｜无工作区｜不记无差量"
        return ReflectHistoryService.persistGateLine(File(rootPath), decisionId, nowMs)
    }
}
