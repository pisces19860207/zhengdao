// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百二十一批 · 常驻二原语之二：Timer 唤醒。
//
// 不新造第二个调度器：一次性预约直接复用既有定时任务层——
//   - 存：ScheduleStore（files/schedule_tasks.json，和 schedule_* 同一份持久化）；
//   - 排：ScheduleScheduler / ScheduleRunner（同一个 WorkManager + 精确闹钟入口）；
//   - 到点：SchedulePass 照旧把 prompt 经 RunEngine.send 发进会话起新 Run。
// 本文件只把「下次唤醒时间」写成一条 ONCE 的 ScheduleTask（id 带 [ID_PREFIX] 前缀），
// 不碰 AlarmManager / WorkManager / 线程休眠：模型只登记时间，调度归系统。
package com.example.zhengdao.alwayson

import com.example.zhengdao.schedule.ScheduleFreq
import com.example.zhengdao.schedule.ScheduleOutcome
import com.example.zhengdao.schedule.ScheduleStore
import com.example.zhengdao.schedule.ScheduleTask
import java.time.Instant
import java.time.ZoneId

/** 改约/取消后把变更交给系统调度层的端口（生产＝ScheduleWakePort，走既有 ScheduleScheduler）。 */
internal interface WakeSchedulePort {
    /** 旧预约取消/改约要撤旧槽；新预约要重排（两者都在既有调度器里完成）。 */
    fun onChanged(old: ScheduleTask?, new: ScheduleTask?)
}

internal object TimerWake {

    /** 唤醒预约在 ScheduleStore 里的保留 id 前缀（与用户手建任务区分）。 */
    const val ID_PREFIX = "zdwake:"

    /** 列表里的标题（用户若打开定时任务页，一眼知道这是常驻唤醒预约）。 */
    const val TITLE = "常驻唤醒"

    /** 单次预约最长一年（防坏值把调度排到很远的将来）。 */
    const val MAX_DELAY_MS = 365L * 24 * 60 * 60 * 1000

    fun isWake(task: ScheduleTask): Boolean = task.id.startsWith(ID_PREFIX)

    fun taskId(wakeId: String): String = ID_PREFIX + wakeId

    fun wakeOf(task: ScheduleTask): String? =
        if (isWake(task)) task.id.removePrefix(ID_PREFIX) else null

    /** 列出全部唤醒预约（从既有 ScheduleStore 里筛，不另存一份）。 */
    fun list(store: ScheduleStore): List<ScheduleTask> = store.load().tasks.filter(::isWake)

    /**
     * Run 结束时登记「下次唤醒时间」：一次性预约，返回 true = 已落盘并交给既有调度层。
     * 只写库与排程，不 sleep、不等；到点由 SchedulePass 起新 Run。
     */
    fun registerAfterRun(
        store: ScheduleStore,
        wakeId: String,
        delayMs: Long,
        prompt: String,
        sessionId: Long,
        nowMs: Long,
        port: WakeSchedulePort,
        zone: String = ZoneId.systemDefault().id,
    ): Boolean {
        if (wakeId.isBlank() || prompt.isBlank()) return false
        if (delayMs <= 0L || delayMs > MAX_DELAY_MS) return false
        return registerAt(store, wakeId, nowMs + delayMs, prompt, sessionId, nowMs, port, zone)
    }

    /** 预约一个绝对时刻（一次性）；改约用同一个 wakeId 再调一次即一次生效。 */
    fun registerAt(
        store: ScheduleStore,
        wakeId: String,
        atMs: Long,
        prompt: String,
        sessionId: Long,
        nowMs: Long,
        port: WakeSchedulePort,
        zone: String = ZoneId.systemDefault().id,
    ): Boolean {
        if (wakeId.isBlank() || prompt.isBlank()) return false
        if (atMs <= nowMs) return false
        val task = buildTask(wakeId, atMs, prompt, sessionId, zone, nowMs)
        val current = store.load().tasks
        val old = current.firstOrNull { it.id == task.id }
        val next = if (old == null) current + task else current.map { if (it.id == task.id) task else it }
        if (!store.save(next)) return false
        port.onChanged(old, task)
        return true
    }

    /** 取消预约：从同一份 ScheduleStore 删掉并撤旧槽；一次生效，到点不会起 Run。 */
    fun cancel(store: ScheduleStore, wakeId: String, port: WakeSchedulePort): Boolean {
        val id = taskId(wakeId)
        val current = store.load().tasks
        val old = current.firstOrNull { it.id == id } ?: return true
        if (!store.save(current.filterNot { it.id == id })) return false
        port.onChanged(old, null)
        return true
    }

    private fun buildTask(
        wakeId: String,
        atMs: Long,
        prompt: String,
        sessionId: Long,
        zone: String,
        nowMs: Long,
    ): ScheduleTask {
        val z = runCatching { ZoneId.of(zone) }.getOrDefault(ZoneId.systemDefault())
        val local = Instant.ofEpochMilli(atMs).atZone(z).toLocalDateTime()
        return ScheduleTask(
            id = taskId(wakeId),
            title = TITLE,
            prompt = prompt,
            freq = ScheduleFreq.ONCE,
            minuteOfDay = local.hour * 60 + local.minute,
            dayOfWeek = 0,
            onceDate = local.toLocalDate().toString(),
            zone = z.id,
            enabled = true,
            nextRunAtMs = atMs,
            firedSlot = "",
            lastRunAtMs = 0L,
            lastOutcome = ScheduleOutcome.NONE,
            lastDetail = "",
            sessionId = sessionId,
            runCount = 0,
            attempts = 0,
            createdAtMs = nowMs,
        )
    }
}