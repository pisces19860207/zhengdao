// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu.voice

import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第 1493 批 · 首启模型加载受管闸门的行为级判据（纯 JVM，确定性手摇调度，不靠 sleep 赌）。
 *
 * 用 [ManualDispatcher] 把后台任务扣在队列里：request 返回后 probe/install 必须一次都还没跑，
 * 证明组合/调用线程只登记任务、不执行解压/复制/SHA-256；再由工作线程 drain 证明真活只在 IO 侧跑。
 */
class AsrModelLoadGateTest {

    private class ManualDispatcher : CoroutineDispatcher() {
        private val queue = ArrayDeque<Runnable>()

        val pending: Int
            get() = synchronized(queue) { queue.size }

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            synchronized(queue) { queue.addLast(block) }
        }

        fun runAllOnWorker(name: String) {
            val failure = Collections.synchronizedList(mutableListOf<Throwable>())
            val thread = Thread({
                runCatching {
                    while (true) {
                        val task = synchronized(queue) {
                            if (queue.isEmpty()) null else queue.removeFirst()
                        } ?: break
                        task.run()
                    }
                }.onFailure { failure += it }
            }, name)
            thread.start()
            thread.join(WAIT_MS)
            assertTrue("后台任务未在 ${WAIT_MS}ms 内跑完", !thread.isAlive)
            assertTrue("后台任务异常：$failure", failure.isEmpty())
        }

        companion object {
            const val WAIT_MS = 5_000L
        }
    }

    /** Kotlin 协程调试模式会在线程名后追加 " @coroutine#N"；比较前统一剥掉。 */
    private fun threadLabel(): String = Thread.currentThread().name.substringBefore(" @")

    @Test
    fun `request非阻塞_组合线程不跑探测安装_IO在工作线程上且阶段不误报`() {
        val io = ManualDispatcher()
        val gate = AsrModelLoadGate(io)
        val caller = threadLabel()
        val probeThreads = mutableListOf<String>()
        val installThreads = mutableListOf<String>()
        val phasesInProbe = mutableListOf<LocalModelPhase>()
        val phasesInInstall = mutableListOf<LocalModelPhase>()

        val requested = gate.request(
            probe = {
                probeThreads += threadLabel()
                phasesInProbe += gate.snapshot().phase
                AsrModelState.ABSENT
            },
            install = {
                installThreads += threadLabel()
                phasesInInstall += gate.snapshot().phase
                AsrModelState.READY
            },
        )

        assertTrue("首次请求应登记后台任务", requested)
        assertTrue("request 返回前不得跑 probe", probeThreads.isEmpty())
        assertTrue("request 返回前不得跑 install", installThreads.isEmpty())
        assertEquals("只登记一个后台任务", 1, io.pending)
        assertEquals("请求一返回就是检查中", LocalModelPhase.CHECKING, gate.snapshot().phase)
        assertNull("检查中不带终态读数，不许被当成不可用", gate.snapshot().state)
        assertFalse("检查中不算 installed", gate.snapshot().installed)

        io.runAllOnWorker("1493-io-worker")

        assertEquals("probe 只在 IO 工作线程跑", listOf("1493-io-worker"), probeThreads)
        assertEquals("install 只在 IO 工作线程跑", listOf("1493-io-worker"), installThreads)
        assertFalse("绝不能在调用/组合线程上做重 IO", probeThreads.contains(caller))
        assertEquals("probe 阶段应处于 CHECKING", listOf(LocalModelPhase.CHECKING), phasesInProbe)
        assertEquals("install 阶段应处于 INSTALLING", listOf(LocalModelPhase.INSTALLING), phasesInInstall)
        assertEquals(LocalModelStatus.READY, gate.snapshot())
    }

    @Test
    fun `并发请求单飞_同次首启只装一次_READY后直接复用不再探测或安装`() {
        val io = ManualDispatcher()
        val gate = AsrModelLoadGate(io)
        val probes = AtomicInteger()
        val installs = AtomicInteger()
        val accepted = Collections.synchronizedList(mutableListOf<Boolean>())
        val ready = CountDownLatch(REQUEST_THREADS)

        val threads = (0 until REQUEST_THREADS).map { index ->
            Thread({
                accepted += gate.request(
                    probe = {
                        probes.incrementAndGet()
                        AsrModelState.ABSENT
                    },
                    install = {
                        installs.incrementAndGet()
                        AsrModelState.READY
                    },
                )
                ready.countDown()
            }, "1493-req-$index")
        }
        threads.forEach { it.start() }
        assertTrue("并发请求线程未结束", ready.await(ManualDispatcher.WAIT_MS, TimeUnit.MILLISECONDS))
        threads.forEach { it.join(ManualDispatcher.WAIT_MS) }

        assertEquals("并发 $REQUEST_THREADS 次只允许一个起任务", 1, accepted.count { it })
        assertEquals("队列里只排一个后台任务", 1, io.pending)
        assertEquals("drain 前不得跑 probe", 0, probes.get())
        assertEquals("drain 前不得跑 install", 0, installs.get())

        io.runAllOnWorker("1493-single-flight")

        assertEquals("同次首启 probe 一次", 1, probes.get())
        assertEquals("同次首启 install 一次", 1, installs.get())
        assertEquals(LocalModelPhase.READY, gate.snapshot().phase)

        // READY 之后的后续调用：不再排任务、不再 probe（不重读/SHA）、不再 install。
        repeat(REQUEST_THREADS) { index ->
            val again = gate.request(
                probe = {
                    probes.incrementAndGet()
                    AsrModelState.READY
                },
                install = {
                    installs.incrementAndGet()
                    AsrModelState.READY
                },
            )
            assertFalse("READY 后第 $index 次请求应直接复用", again)
        }
        assertEquals("READY 后不排任何后台任务", 0, io.pending)
        assertEquals("READY 后不再探测/SHA", 1, probes.get())
        assertEquals("READY 后不再安装", 1, installs.get())
        assertEquals(LocalModelStatus.READY, gate.snapshot())
    }

    @Test
    fun `首探已READY直接复用_后续不再探测或SHA`() {
        val io = ManualDispatcher()
        val gate = AsrModelLoadGate(io)
        val probes = AtomicInteger()
        val installs = AtomicInteger()

        assertTrue(
            gate.request(
                probe = {
                    probes.incrementAndGet()
                    AsrModelState.READY
                },
                install = {
                    installs.incrementAndGet()
                    AsrModelState.READY
                },
            ),
        )
        io.runAllOnWorker("1493-ready-probe")

        assertEquals("冷启必须完整检查一次", 1, probes.get())
        assertEquals("已就绪不得重复安装", 0, installs.get())
        assertEquals(LocalModelStatus.READY, gate.snapshot())

        repeat(5) {
            assertFalse(
                gate.request(
                    probe = {
                        probes.incrementAndGet()
                        AsrModelState.READY
                    },
                    install = {
                        installs.incrementAndGet()
                        AsrModelState.READY
                    },
                ),
            )
        }
        assertEquals("后续调用不得再完整探测/SHA", 1, probes.get())
        assertEquals(0, installs.get())
    }

    @Test
    fun `缺失空损坏不兼容_明确不可用且绝不回退系统ASR`() {
        for (bad in listOf(
            AsrModelState.ABSENT,
            AsrModelState.EMPTY,
            AsrModelState.CORRUPT,
            AsrModelState.INCOMPATIBLE,
        )) {
            val io = ManualDispatcher()
            val gate = AsrModelLoadGate(io)
            assertTrue(
                gate.request(
                    probe = { bad },
                    install = { bad },
                ),
            )
            io.runAllOnWorker("1493-bad-${bad.name}")

            val snapshot = gate.snapshot()
            assertEquals("失败态必须明确：$bad", LocalModelPhase.UNAVAILABLE, snapshot.phase)
            assertEquals("终态带回真实读数：$bad", bad, snapshot.state)
            assertFalse("坏模型不算 installed：$bad", snapshot.installed)
            assertNull(
                "坏模型解析结果必须是 null，不许返回 SYSTEM：$bad",
                AsrModelCatalog.resolveSource(VoiceSource.LOCAL, snapshot.stateOrAbsent()),
            )
            val system = FakeAudioRecord(AudioRingBuffer(1024), listOf("系统"))
            val local = FakeAudioRecord(AudioRingBuffer(1024), listOf("本地"))
            val selector = SpeechPortSelector(system, local, localState = { gate.snapshot().stateOrAbsent() })
            assertNull("坏模型不给出任何端口：$bad", selector.portFor(VoiceSource.LOCAL))
            assertEquals(
                "坏模型本地档必须明确失败：$bad",
                VoiceFailure.NO_RESPONSE,
                selector.blockedFor(VoiceSource.LOCAL, granted = true, systemAvailable = true),
            )
            assertEquals("绝不偷偷起系统 ASR：$bad", 0, system.startCalls)
            assertEquals("也不起本地引擎：$bad", 0, local.startCalls)
        }
    }

    @Test
    fun `probe异常不穿到调用线程_收成不可用且不继续安装`() {
        val io = ManualDispatcher()
        val gate = AsrModelLoadGate(io)
        val installs = AtomicInteger()

        val requested = gate.request(
            probe = { throw IllegalStateException("probe boom") },
            install = {
                installs.incrementAndGet()
                AsrModelState.READY
            },
        )
        assertTrue("异常路径也要有后台状态收敛", requested)
        io.runAllOnWorker("1493-throw-probe")

        assertEquals(LocalModelStatus.of(AsrModelState.CORRUPT), gate.snapshot())
        assertEquals("probe 异常后不得继续安装", 0, installs.get())
    }

    @Test
    fun `install异常不穿到调用线程_收成不可用且不挂起`() {
        val io = ManualDispatcher()
        val gate = AsrModelLoadGate(io)

        val requested = gate.request(
            probe = { AsrModelState.ABSENT },
            install = { throw SecurityException("install boom") },
        )
        assertTrue(requested)
        io.runAllOnWorker("1493-throw-install")

        assertEquals(LocalModelStatus.of(AsrModelState.CORRUPT), gate.snapshot())
        assertFalse("异常后不能停在检查中/安装中", gate.snapshot().phase in listOf(
            LocalModelPhase.CHECKING, LocalModelPhase.INSTALLING,
        ))
    }

    @Test
    fun `失败后可重试恢复_第二次请求真重跑并最终READY`() {
        val io = ManualDispatcher()
        val gate = AsrModelLoadGate(io)
        val probes = AtomicInteger()
        val attempts = AtomicInteger()

        fun attempt(): Boolean = gate.request(
            probe = {
                probes.incrementAndGet()
                AsrModelState.ABSENT
            },
            install = {
                if (attempts.incrementAndGet() == 1) AsrModelState.CORRUPT else AsrModelState.READY
            },
        )

        assertTrue(attempt())
        io.runAllOnWorker("1493-retry-1")
        assertEquals(LocalModelStatus.of(AsrModelState.CORRUPT), gate.snapshot())

        assertTrue("失败态再次请求应重试", attempt())
        io.runAllOnWorker("1493-retry-2")
        assertEquals(LocalModelStatus.READY, gate.snapshot())
        assertEquals("重试重新探测一次", 2, probes.get())
        assertEquals("两次安装尝试", 2, attempts.get())
    }

    @Test
    fun `状态闭集_未完成态不带读数_终态映射真实读数`() {
        assertNull(LocalModelStatus.CHECKING.state)
        assertNull(LocalModelStatus.INSTALLING.state)
        assertEquals(LocalModelPhase.CHECKING, LocalModelStatus.CHECKING.phase)
        assertEquals(LocalModelPhase.INSTALLING, LocalModelStatus.INSTALLING.phase)
        assertFalse(LocalModelStatus.CHECKING.installed)
        assertFalse(LocalModelStatus.INSTALLING.installed)
        assertEquals(AsrModelState.ABSENT, LocalModelStatus.CHECKING.stateOrAbsent())
        assertEquals(LocalModelStatus.READY, LocalModelStatus.of(AsrModelState.READY))
        for (bad in listOf(AsrModelState.ABSENT, AsrModelState.EMPTY, AsrModelState.CORRUPT, AsrModelState.INCOMPATIBLE)) {
            val status = LocalModelStatus.of(bad)
            assertEquals(LocalModelPhase.UNAVAILABLE, status.phase)
            assertEquals(bad, status.state)
            assertFalse(status.installed)
        }
    }

    private companion object {
        const val REQUEST_THREADS = 8
    }
}
