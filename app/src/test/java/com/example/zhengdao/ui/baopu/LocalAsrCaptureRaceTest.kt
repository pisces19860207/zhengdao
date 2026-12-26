// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.ui.baopu

import com.example.zhengdao.baopu.voice.SpeechCallback
import com.example.zhengdao.baopu.voice.VoiceFailure
import java.util.Collections
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第 1497 批 · 采集线程竞态与负错误码的行为级判据（可重复、确定性，不靠 sleep 赌时序）。
 *
 * 用可注入的 native 替身 [AsrRecorderPort] / [AsrStreamPort] / [AsrDecoderPort] 与手摇主线程队列
 * [ManualPost]，把「阻塞 read 期间 stop/cancel/release」「负错误码」「n == 0」「尾部数据」
 * 「重复调用 / 快速再 start / 销毁后回调」全部做成确定性夹具。替身在已 release 后再被调用会
 * 立刻抛错，因此「use-after-release」不是靠源码 grep，而是被运行时抓出来。
 */
class LocalAsrCaptureRaceTest {

    private companion object {
        const val THREAD = "test-local-asr"
        const val WAIT_MS = 5_000L

        fun waitUntil(label: String, cond: () -> Boolean) {
            val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(WAIT_MS)
            while (!cond() && System.nanoTime() < deadline) Thread.sleep(1)
            assertTrue(label, cond())
        }
    }

    private class ManualPost {
        val queue = CopyOnWriteArrayList<() -> Unit>()

        fun post(task: () -> Unit) {
            queue.add(task)
        }

        fun drain() {
            while (queue.isNotEmpty()) {
                val task = queue.removeAt(0)
                task()
            }
        }

        fun waitFor(size: Int): Boolean {
            val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(WAIT_MS)
            while (queue.size < size && System.nanoTime() < deadline) {
                Thread.sleep(1)
            }
            return queue.size >= size
        }
    }

    private class CallbackLog : SpeechCallback {
        val events = Collections.synchronizedList(mutableListOf<String>())
        val finals = Collections.synchronizedList(mutableListOf<String>())
        val errors = Collections.synchronizedList(mutableListOf<VoiceFailure>())

        override fun onReady() {
            events += "ready"
        }

        override fun onPartial(text: String) {
            events += "partial:$text"
        }

        override fun onFinal(text: String) {
            events += "final:$text"
            finals += text
        }

        override fun onError(reason: VoiceFailure) {
            events += "error:${reason.wire}"
            errors += reason
        }
    }

    private class FakeRecorder : AsrRecorderPort {
        val calls = Collections.synchronizedList(mutableListOf<String>())
        @Volatile var released = false
        @Volatile var releaseThread: String? = null
        @Volatile var startOk = true
        val releaseCount = AtomicInteger()
        var readScript: (Int, ShortArray) -> Int = { _, _ -> 0 }
        val readCalls = AtomicInteger()

        override fun startRecording(): Boolean {
            calls += "startRecording@${Thread.currentThread().name}"
            return startOk
        }

        override fun read(buffer: ShortArray, offset: Int, size: Int, mode: Int): Int {
            val n = readCalls.incrementAndGet()
            calls += "read#$n@${Thread.currentThread().name}"
            check(!released) { "use-after-release: AudioRecord.read 在释放后被调用" }
            return readScript(n, buffer)
        }

        override fun stop() {
            calls += "stop@${Thread.currentThread().name}"
            check(!released) { "use-after-release: AudioRecord.stop 在释放后被调用" }
        }

        override fun release() {
            calls += "release@${Thread.currentThread().name}"
            releaseThread = Thread.currentThread().name
            releaseCount.incrementAndGet()
            released = true
        }
    }

    private class FakeStream : AsrStreamPort {
        val calls = Collections.synchronizedList(mutableListOf<String>())
        val frames = Collections.synchronizedList(mutableListOf<Int>())
        @Volatile var released = false
        @Volatile var releaseThread: String? = null
        val releaseCount = AtomicInteger()
        @Volatile var inputFinishedCount = 0
        @Volatile var inputFinishedThread: String? = null
        @Volatile var failOnFrame: Int = -1

        override fun acceptWaveform(samples: FloatArray, n: Int) {
            check(!released) { "use-after-release: OnlineStream.acceptWaveform 在释放后被调用" }
            calls += "accept@${Thread.currentThread().name}"
            frames += n
            if (frames.size == failOnFrame) throw IllegalStateException("native decode fail")
        }

        override fun inputFinished() {
            check(!released) { "use-after-release: OnlineStream.inputFinished 在释放后被调用" }
            calls += "inputFinished@${Thread.currentThread().name}"
            inputFinishedCount++
            inputFinishedThread = Thread.currentThread().name
        }

        override fun release() {
            calls += "release@${Thread.currentThread().name}"
            releaseThread = Thread.currentThread().name
            releaseCount.incrementAndGet()
            released = true
        }
    }

    private class FakeDecoder : AsrDecoderPort {
        val calls = Collections.synchronizedList(mutableListOf<String>())
        @Volatile var released = false
        @Volatile var releaseThread: String? = null
        val releaseCount = AtomicInteger()
        @Volatile var text = ""
        @Volatile var decodeCount = 0

        override fun isReady(stream: AsrStreamPort): Boolean {
            check(!released) { "use-after-release: OnlineRecognizer.isReady 在释放后被调用" }
            return decodeCount == 0 && text.isNotEmpty()
        }

        override fun decode(stream: AsrStreamPort) {
            check(!released) { "use-after-release: OnlineRecognizer.decode 在释放后被调用" }
            calls += "decode@${Thread.currentThread().name}"
            decodeCount++
        }

        override fun resultText(stream: AsrStreamPort): String {
            check(!released) { "use-after-release: OnlineRecognizer.getResult 在释放后被调用" }
            calls += "resultText@${Thread.currentThread().name}"
            return text
        }

        override fun release() {
            calls += "release@${Thread.currentThread().name}"
            releaseThread = Thread.currentThread().name
            releaseCount.incrementAndGet()
            released = true
        }
    }

    private class Rig(
        val recorder: FakeRecorder = FakeRecorder(),
        val stream: FakeStream = FakeStream(),
        val decoder: FakeDecoder = FakeDecoder(),
        val post: ManualPost = ManualPost(),
        val callback: CallbackLog = CallbackLog(),
        val sleepCalls: AtomicInteger = AtomicInteger(),
        val errorCodes: MutableList<Int> = Collections.synchronizedList(mutableListOf()),
        tailDrainMs: Long = 120L,
    ) {
        val capture = LocalAsrCapture(
            recorder = recorder,
            decoder = decoder,
            stream = stream,
            callback = callback,
            post = { post.post(it) },
            onPcm = {},
            onReadError = { errorCodes += it },
            frameSamples = 16,
            pollSleepMs = 1L,
            tailDrainMs = tailDrainMs,
            sleeper = { sleepCalls.incrementAndGet(); Thread.sleep(it) },
            threadName = THREAD,
        )

        fun start(): Boolean = capture.start()

        fun stop(): Boolean = capture.awaitFinished(WAIT_MS)
    }

    @Test
    fun `阻塞read期间stop与release_调用线程不碰native_释放发生在采集线程退出之后`() {
        val rig = Rig()
        val entered = CountDownLatch(1)
        val unblock = CountDownLatch(1)
        rig.recorder.readScript = { n, _ ->
            if (n == 1) {
                entered.countDown()
                assertTrue("read 夹具超时", unblock.await(WAIT_MS, TimeUnit.MILLISECONDS))
            }
            16
        }
        rig.decoder.text = "尾音"
        assertTrue(rig.start())
        assertTrue("采集线程未进入 read", entered.await(WAIT_MS, TimeUnit.MILLISECONDS))

        // 在 read 仍被阻塞时连续请求 stop / cancel / release：三者都不许碰 native、不许阻塞。
        val callerThread = Thread.currentThread().name
        rig.capture.stop()
        rig.capture.cancel()
        rig.capture.release()
        assertFalse("read 未返回前不许释放 AudioRecord", rig.recorder.released)
        assertFalse("read 未返回前不许释放 OnlineStream", rig.stream.released)
        assertFalse("read 未返回前不许释放 OnlineRecognizer", rig.decoder.released)
        assertEquals(0, rig.stream.inputFinishedCount)
        assertEquals(0, rig.callback.events.size)

        unblock.countDown()
        assertTrue("采集线程未退出", rig.stop())
        rig.post.drain()

        assertEquals("cancel 后不许发最终回调", 0, rig.callback.finals.size)
        assertEquals("cancel 后不许发错误回调", 0, rig.callback.errors.size)
        assertEquals("native 释放必须在采集线程", THREAD, rig.recorder.releaseThread)
        assertEquals("native 释放必须在采集线程", THREAD, rig.stream.releaseThread)
        assertEquals("native 释放必须在采集线程", THREAD, rig.decoder.releaseThread)
        assertTrue("调用线程不能做 native 释放或停录", rig.recorder.calls.none {
            it.startsWith("release@$callerThread") || it.startsWith("stop@$callerThread")
        })
        assertTrue("stream 不能在调用线程被碰", rig.stream.calls.none { it.endsWith("@$callerThread") })
        assertTrue("decoder 不能在调用线程被碰", rig.decoder.calls.none { it.endsWith("@$callerThread") })
    }

    @Test
    fun `stop后收完尾部数据_inputFinished与最终解码只由采集线程执行一次`() {
        val rig = Rig()
        val entered = CountDownLatch(1)
        val unblock = CountDownLatch(1)
        rig.recorder.readScript = { n, _ ->
            when (n) {
                1 -> {
                    entered.countDown()
                    assertTrue(unblock.await(WAIT_MS, TimeUnit.MILLISECONDS))
                    16
                }
                2 -> 8 // 停止请求之后到达的尾部 PCM
                else -> 0
            }
        }
        rig.decoder.text = "完整尾音"
        assertTrue(rig.start())
        assertTrue(entered.await(WAIT_MS, TimeUnit.MILLISECONDS))

        rig.capture.stop()
        rig.capture.stop() // 重复 stop 幂等
        unblock.countDown()
        assertTrue(rig.stop())
        rig.post.drain()

        assertEquals("尾部帧不能丢", listOf(16, 8), rig.stream.frames)
        assertEquals("inputFinished 只许一次", 1, rig.stream.inputFinishedCount)
        assertEquals("inputFinished 归采集线程", THREAD, rig.stream.inputFinishedThread)
        assertEquals("最终回调只许一次", listOf("完整尾音"), rig.callback.finals)
        assertEquals("不得误报失败", 0, rig.callback.errors.size)
        assertTrue("recorder.stop 必须在采集线程", rig.recorder.calls.contains("stop@$THREAD"))
        assertTrue("stream 所有调用都在采集线程", rig.stream.calls.all { it.endsWith("@$THREAD") })
        assertTrue("decoder 所有调用都在采集线程", rig.decoder.calls.all { it.endsWith("@$THREAD") })

        rig.capture.release()
        assertTrue(rig.recorder.released)
        assertTrue(rig.stream.released)
        assertTrue(rig.decoder.released)
        // release 后再次投递队列里已排队的回调也不许把 final 重复发出。
        rig.post.drain()
        assertEquals(listOf("完整尾音"), rig.callback.finals)
    }

    @Test
    fun `负错误码退出并上报_不空转_不做最终解码`() {
        val rig = Rig()
        rig.recorder.readScript = { n, _ -> if (n == 1) -3 else 16 }
        assertTrue(rig.start())
        assertTrue(rig.stop())
        rig.post.drain()

        assertEquals("负错误码必须立刻退出，不得继续 read", 1, rig.recorder.readCalls.get())
        assertEquals(listOf(-3), rig.errorCodes)
        assertEquals(listOf(VoiceFailure.NO_RESPONSE), rig.callback.errors)
        assertEquals(0, rig.callback.finals.size)
        assertEquals(0, rig.stream.inputFinishedCount)
        assertTrue(rig.stream.frames.isEmpty())
    }

    @Test
    fun `n等于0按非阻塞语义短等后继续_不空转也不误判错误`() {
        val rig = Rig()
        val entered = CountDownLatch(1)
        rig.recorder.readScript = { n, _ ->
            if (n <= 3) 0 else {
                if (n == 4) entered.countDown()
                16
            }
        }
        rig.decoder.text = "等到了"
        assertTrue(rig.start())
        assertTrue("连续 0 后应继续采到数据", entered.await(WAIT_MS, TimeUnit.MILLISECONDS))
        rig.capture.stop()
        assertTrue(rig.stop())
        rig.post.drain()

        assertTrue("n == 0 必须短等而不是空转", rig.sleepCalls.get() >= 3)
        assertTrue("连续 0 之后必须采到数据", rig.stream.frames.isNotEmpty())
        assertTrue("尾部帧不得丢失或变形", rig.stream.frames.all { it == 16 })
        assertEquals(listOf("等到了"), rig.callback.finals)
        assertEquals(0, rig.callback.errors.size)
    }

    @Test
    fun `cancel优先于stop_销毁后排队的最终回调被丢弃`() {
        val rig = Rig()
        val entered = CountDownLatch(1)
        val unblock = CountDownLatch(1)
        rig.recorder.readScript = { n, _ ->
            if (n == 1) {
                entered.countDown()
                assertTrue(unblock.await(WAIT_MS, TimeUnit.MILLISECONDS))
            }
            16
        }
        rig.decoder.text = "不该出现"
        assertTrue(rig.start())
        assertTrue(entered.await(WAIT_MS, TimeUnit.MILLISECONDS))

        rig.capture.stop()
        unblock.countDown()
        // 采集线程做完 inputFinished 并把回调排进主线程队列后、还没投递时，页面销毁 / release 发生。
        waitUntil("inputFinished 未发生") { rig.stream.inputFinishedCount == 1 }
        assertTrue("最终回调应已排进队列", rig.post.waitFor(1))
        rig.capture.cancel()
        rig.capture.release()
        assertTrue(rig.stop())
        rig.post.drain()

        assertEquals("销毁后不得误发 final", 0, rig.callback.finals.size)
        assertEquals("销毁后不得误发 error", 0, rig.callback.errors.size)
        assertEquals(1, rig.stream.inputFinishedCount)
        assertTrue("native 释放只能在采集线程或采集线程退出后",
            rig.recorder.releaseThread == THREAD ||
                rig.recorder.releaseThread == Thread.currentThread().name)
        assertTrue("release 必须在采集线程退出后", rig.capture.awaitFinished(0))
        assertEquals(rig.recorder.releaseThread, rig.stream.releaseThread)
        assertEquals(rig.recorder.releaseThread, rig.decoder.releaseThread)
    }

    @Test
    fun `启动失败立即释放且不起线程_无回调`() {
        val rig = Rig()
        rig.recorder.startOk = false
        assertFalse(rig.start())
        rig.post.drain()

        assertTrue(rig.recorder.released)
        assertTrue(rig.stream.released)
        assertTrue(rig.decoder.released)
        assertEquals(0, rig.recorder.readCalls.get())
        assertEquals(0, rig.callback.events.size)
        assertTrue("启动失败不应创建采集线程", rig.capture.awaitFinished(10L))
    }

    @Test
    fun `解码异常退出并上报_不重复发final`() {
        val rig = Rig()
        rig.recorder.readScript = { n, _ -> if (n == 1) 16 else 0 }
        rig.stream.failOnFrame = 1
        rig.decoder.text = "半句"
        assertTrue(rig.start())
        assertTrue(rig.stop())
        rig.post.drain()

        assertEquals(listOf(VoiceFailure.NO_RESPONSE), rig.callback.errors)
        assertEquals(0, rig.callback.finals.size)
        assertEquals(0, rig.stream.inputFinishedCount)
    }

    @Test
    fun `连续stop_cancel_destroy压测_无use-after-release_无重复final_无native崩溃`() {
        for (round in 0 until 24) {
            val rig = Rig(tailDrainMs = 10L)
            rig.recorder.readScript = { n, _ -> if (n <= 2) 16 else 0 }
            rig.decoder.text = "第${round}轮"
            assertTrue("第 $round 轮 start 失败", rig.start())
            repeat(3) { rig.capture.stop() }
            when (round % 3) {
                0 -> rig.capture.release()
                1 -> {
                    rig.capture.cancel()
                    rig.capture.release()
                }
                else -> {
                    rig.capture.release()
                    rig.capture.cancel()
                    rig.capture.stop()
                }
            }
            assertTrue("第 $round 轮采集线程未退", rig.stop())
            rig.post.drain()
            assertTrue("第 $round 轮 final 重复", rig.callback.finals.size <= 1)
            assertTrue("第 $round 轮 error 重复", rig.callback.errors.size <= 1)
            assertEquals("第 $round 轮 AudioRecord 释放次数", 1, rig.recorder.releaseCount.get())
            assertEquals("第 $round 轮 OnlineStream 释放次数", 1, rig.stream.releaseCount.get())
            assertEquals("第 $round 轮 OnlineRecognizer 释放次数", 1, rig.decoder.releaseCount.get())
            assertTrue("第 $round 轮 stream 调用不在采集线程", rig.stream.calls.all { it.endsWith("@$THREAD") })
            assertTrue("第 $round 轮 decoder 调用不在采集线程", rig.decoder.calls.all { it.endsWith("@$THREAD") })
        }
    }
}
