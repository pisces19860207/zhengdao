// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十八批 · 按会话隔离的有界 carry 表（1444 的跨轮状态在真实多会话下的容器）。
//
// 三条纪律：
//   · 每个会话独立持有一份 [ReservoirCarry]，绝不串用；
//   · 会话数上限 [DEFAULT_MAX_SESSIONS]，超出按最近访问淘汰最冷会话，内存有界；
//   · 全部方法同步，供 [ReservoirShadow] 在并发收工下原子推进 carry。
package com.example.zhengdao.baopu.reservoir

import java.util.LinkedHashMap

internal class ReservoirCarryTable(
    private val maxSessions: Int = DEFAULT_MAX_SESSIONS,
) {
    private val table = LinkedHashMap<String, ReservoirCarry>(maxSessions, 0.75f, true)

    /** 取该会话的 carry；未跑过或已重置 ⇒ null（新会话从空状态起跑）。 */
    @Synchronized
    fun get(session: String): ReservoirCarry? = table[session]

    /** 推进该会话的 carry；超出会话上限时淘汰最久未访问的会话。 */
    @Synchronized
    fun put(session: String, carry: ReservoirCarry) {
        table[session] = carry
        while (table.size > maxSessions) {
            val eldest = table.keys.firstOrNull() ?: break
            table.remove(eldest)
        }
    }

    /** 会话边界重置：只清该会话，不影响其他会话的跨轮状态。 */
    @Synchronized
    fun remove(session: String): Boolean = table.remove(session) != null

    @Synchronized
    fun clear() {
        table.clear()
    }

    @Synchronized
    fun size(): Int = table.size

    @Synchronized
    fun totalBytes(): Int = table.values.sumOf { it.bytes }

    @Synchronized
    fun sessions(): List<String> = table.keys.toList()

    /** 持久化读出：当前全部会话 carry 只读快照（不改访问序）。 */
    @Synchronized
    fun snapshot(): Map<String, ReservoirCarry> = LinkedHashMap(table)

    companion object {
        const val DEFAULT_MAX_SESSIONS = 32
    }
}
