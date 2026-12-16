// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百二十一批 · Timer 唤醒行为判据（时间夹具真跑，复用既有 ScheduleStore / SchedulePass）：
//   ④ 登记 10 秒后唤醒 ⇒ 到点起 Run；重启后预约仍在；
//   ⑤ 取消后到点不起 Run（负例：仍起 ⇒ 红）；
//   改约一次生效；模型只登记时间，到点才由系统调度起 Run。
package com.example.zhengdao.alwayson

import com.example.zhengdao.schedule.ScheduleFreq
import com.example.zhengdao.schedule.ScheduleOutcome
import com.example.zhengdao.schedule.SchedulePass
import com.example.zhengdao.schedule.ScheduleStore
import com.example.zhengdao.schedule.ScheduleTask
import com.example.zhengdao.schedule.SendResult
import com.example.zhengdao.schedule.TaskSender
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AlwaysOnTimerWakeTest {

    @JvmField
    @Rule
    val tmp = TemporaryFolder()

    private val zone = "Asia/Shanghai"
    private val t0 = 1_700_000_000_000L

    private fun file(): File = File(tmp.root, ScheduleStore.FILE_NAME)

    private fun store(): ScheduleStore = ScheduleStore(file())

    private class FakePort : WakeSchedulePort {
        val changes = ArrayList<Pair<ScheduleTask?, ScheduleTask?>>()
        override fun onChanged(old: ScheduleTask?, new: ScheduleTask?) {
            changes += old to new
        }
    }

    private class RecordingSender(private val replySessionId: Long = 77L) : TaskSender {
        val sent = ArrayList<Pair<String, Long>>()
        override fun send(task: ScheduleTask, nowMs: Long): SendResult {
            sent += task.prompt to task.sessionId
            return SendResult(ScheduleOutcome.FIRED, replySessionId, "started")
        }
    }

    @Test
    fun `④登记10秒后唤醒_到点起Run_重启后预约仍在`() {
        val port = FakePort()
        assertTrue(
            TimerWake.registerAfterRun(
                store = store(),
                wakeId = "loop-1",
                delayMs = 10_000L,
                prompt = "继续下一轮",
                sessionId = 7L,
                nowMs = t0,
                port = port,
                zone = zone,
            ),
        )
        val saved = store().load().tasks
        assertEquals(1, saved.size)
        val task = saved.single()
        assertTrue("唤醒预约 id 必须带保留前缀", task.id.startsWith(TimerWake.ID_PREFIX))
        assertEquals(ScheduleFreq.ONCE, task.freq)
        assertEquals(t0 + 10_000L, task.nextRunAtMs)
        assertTrue(task.enabled)
        assertEquals("登记后由既有调度层接走", 1, port.changes.size)

        // 模拟进程重启：换一个 ScheduleStore 实例读同一个文件。
        val restartedStore = ScheduleStore(file())
        val restored = TimerWake.list(restartedStore)
        assertEquals("重启后预约仍在", 1, restored.size)
        assertEquals(t0 + 10_000L, restored.single().nextRunAtMs)

        val sender = RecordingSender()
        // 还差 1 毫秒：不起 Run。
        SchedulePass(restartedStore, sender).run(t0 + 9_999L)
        assertEquals("未到点不许起 Run", 0, sender.sent.size)
        assertEquals(1, TimerWake.list(restartedStore).size)

        // 到点：起一次 Run。
        SchedulePass(restartedStore, sender).run(t0 + 10_000L)
        assertEquals("到点必须起一次 Run", 1, sender.sent.size)
        assertEquals("继续下一轮" to 7L, sender.sent.single())
        val after = restartedStore.load().tasks.single()
        assertFalse("一次性预约跑完即关，不再重复触发", after.enabled)
        assertEquals(ScheduleOutcome.FIRED, after.lastOutcome)
    }

    @Test
    fun `改约一次生效_旧时刻不起_新时刻才起`() {
        val port = FakePort()
        assertTrue(TimerWake.registerAfterRun(store(), "w", 10_000L, "旧", 3L, t0, port, zone))
        assertTrue(TimerWake.registerAfterRun(store(), "w", 30_000L, "新", 3L, t0, port, zone))
        val tasks = TimerWake.list(store())
        assertEquals("同一 wakeId 改约只留一条", 1, tasks.size)
        assertEquals(t0 + 30_000L, tasks.single().nextRunAtMs)
        assertEquals("新内容覆盖旧内容", "新", tasks.single().prompt)
        assertEquals("改约要撤旧槽并排新槽", 2, port.changes.size)
        val (old, new) = port.changes.last()
        assertNotNull(old)
        assertNotNull(new)
        assertTrue(old!!.nextRunAtMs != new!!.nextRunAtMs)

        val sender = RecordingSender()
        SchedulePass(store(), sender).run(t0 + 10_000L)
        assertEquals("旧时刻不许再起", 0, sender.sent.size)
        SchedulePass(store(), sender).run(t0 + 30_000L)
        assertEquals("新时刻起一次", 1, sender.sent.size)
        assertEquals("新" to 3L, sender.sent.single())
    }

    @Test
    fun `⑤取消登记_到点不起Run_负例仍起即红`() {
        val port = FakePort()
        assertTrue(TimerWake.registerAfterRun(store(), "cancel-me", 10_000L, "不该起", 5L, t0, port, zone))
        assertTrue(TimerWake.cancel(store(), "cancel-me", port))
        assertTrue("取消后列表里没有这条", TimerWake.list(store()).isEmpty())
        val (old, new) = port.changes.last()
        assertNotNull("取消要撤旧槽", old)
        assertEquals(null, new)

        val sender = RecordingSender()
        SchedulePass(store(), sender).run(t0 + 10_000L)
        assertEquals("取消后到点绝不许起 Run（仍起 ⇒ 红）", 0, sender.sent.size)
        val before = port.changes.size
        assertTrue("重复取消幂等、不重复动调度", TimerWake.cancel(store(), "cancel-me", port))
        assertEquals(before, port.changes.size)
    }

    @Test
    fun `登记校验_过去时刻_零延迟_空提示一律拒绝`() {
        val port = FakePort()
        assertFalse(TimerWake.registerAfterRun(store(), "w", 0L, "x", 1L, t0, port, zone))
        assertFalse(TimerWake.registerAfterRun(store(), "w", -5L, "x", 1L, t0, port, zone))
        assertFalse(TimerWake.registerAfterRun(store(), "w", 10_000L, " ", 1L, t0, port, zone))
        assertFalse(TimerWake.registerAt(store(), "w", t0, "x", 1L, t0, port, zone))
        assertFalse(TimerWake.registerAt(store(), " ", t0 + 1_000L, "x", 1L, t0, port, zone))
        assertTrue(TimerWake.list(store()).isEmpty())
        assertTrue("非法登记不许碰调度层", port.changes.isEmpty())
    }

    @Test
    fun `模型只登记时间_登记后不自动起Run_到点由系统Pass起`() {
        val sender = RecordingSender()
        assertTrue(TimerWake.registerAfterRun(store(), "defer", 10_000L, "定时活", 9L, t0, FakePort(), zone))
        assertEquals("登记本身不执行、不 sleep 等", 0, sender.sent.size)
        SchedulePass(store(), sender).run(t0 + 5_000L)
        assertEquals(0, sender.sent.size)
        SchedulePass(store(), sender).run(t0 + 10_000L)
        assertEquals(1, sender.sent.size)
    }
}