// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu.voice

import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第 1494 批 · 受管加载闸的失效与元数据复核判据（纯 JVM，确定性手摇调度）。
 *
 * 保留 1493 的「READY 后 request 直接复用」语义；新增两条受控路径：
 * - 显式 `invalidate()`：丢掉 READY 复用，下一次 request 重新完整探测；
 * - `refreshIfStale()`：READY 后做一次轻量元数据复核（在 IO 上跑），没变零探测，变了才重新完整校验。
 */
class AsrModelStaleRefreshTest {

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

    private fun threadLabel(): String = Thread.currentThread().name.substringBefore(" @")

    private fun readyGate(io: ManualDispatcher, probes: AtomicInteger, installs: AtomicInteger): AsrModelLoadGate {
        val gate = AsrModelLoadGate(io)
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
        io.runAllOnWorker("1494-initial")
        assertEquals(LocalModelStatus.READY, gate.snapshot())
        assertEquals(1, probes.get())
        assertEquals(0, installs.get())
        return gate
    }

    @Test
    fun `显式invalidate_READY缓存失效_下次请求重新完整探测`() {
        val io = ManualDispatcher()
        val probes = AtomicInteger()
        val installs = AtomicInteger()
        val gate = readyGate(io, probes, installs)

        gate.invalidate()
        assertEquals("显式失效后回到检查中", LocalModelPhase.CHECKING, gate.snapshot().phase)
        assertNull("失效后不再沿用旧终态读数", gate.snapshot().state)
        assertFalse(gate.snapshot().installed)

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
        io.runAllOnWorker("1494-reprobe")
        assertEquals(LocalModelStatus.READY, gate.snapshot())
        assertEquals("失效后必须重新完整探测一次", 2, probes.get())
        assertEquals("已就绪不需重装", 0, installs.get())
    }

    @Test
    fun `元数据复核未变_零探测零读取_变了才重新完整校验`() {
        val io = ManualDispatcher()
        val probes = AtomicInteger()
        val installs = AtomicInteger()
        val gate = readyGate(io, probes, installs)
        val staleCalls = AtomicInteger()
        val staleThreads = Collections.synchronizedList(mutableListOf<String>())
        val caller = threadLabel()

        fun refresh(staleFlag: Boolean): Boolean = gate.refreshIfStale(
            stale = {
                staleCalls.incrementAndGet()
                staleThreads += threadLabel()
                staleFlag
            },
            probe = {
                probes.incrementAndGet()
                AsrModelState.READY
            },
            install = {
                installs.incrementAndGet()
                AsrModelState.READY
            },
        )

        // 指纹没变：复核只查元数据；probe 不跑（不读字节、不算 SHA）。
        assertTrue(refresh(false))
        io.runAllOnWorker("1494-refresh-same")
        assertEquals("指纹未变不得重新探测/哈希", 1, probes.get())
        assertEquals(1, staleCalls.get())
        assertEquals(LocalModelStatus.READY, gate.snapshot())

        // 指纹变了：重新完整探测，回到 READY。
        assertTrue(refresh(true))
        io.runAllOnWorker("1494-refresh-changed")
        assertEquals("指纹变化必须重新完整探测", 2, probes.get())
        assertEquals(2, staleCalls.get())
        assertEquals(LocalModelStatus.READY, gate.snapshot())
        assertEquals(0, installs.get())

        assertFalse("复核必须在 IO 工作线程上跑，不能在调用/组合线程", staleThreads.contains(caller))
        assertTrue(staleThreads.all { it == "1494-refresh-same" || it == "1494-refresh-changed" })
    }

    @Test
    fun `尚未READY不排复核_复核单飞不重入`() {
        val io = ManualDispatcher()
        val gate = AsrModelLoadGate(io)
        val probes = AtomicInteger()
        fun probe(): AsrModelState {
            probes.incrementAndGet()
            return AsrModelState.ABSENT
        }
        fun install(): AsrModelState {
            probes.incrementAndGet()
            return AsrModelState.READY
        }

        assertFalse(
            "还没 READY 时 refreshIfStale 不排任务",
            gate.refreshIfStale(stale = { true }, probe = { probe() }, install = { install() }),
        )
        assertEquals(0, io.pending)

        assertTrue(gate.request(probe = { probe() }, install = { install() }))
        assertFalse(
            "加载进行中复核不得重入",
            gate.refreshIfStale(stale = { true }, probe = { probe() }, install = { install() }),
        )
        io.runAllOnWorker("1494-single-flight")
        assertEquals(LocalModelStatus.READY, gate.snapshot())

        assertTrue(gate.refreshIfStale(stale = { false }, probe = { probe() }, install = { install() }))
        assertFalse(
            "复核进行中不得再排第二个",
            gate.refreshIfStale(stale = { false }, probe = { probe() }, install = { install() }),
        )
        io.runAllOnWorker("1494-refresh-once")
        assertEquals("复核未变不增加探测", 2, probes.get())
    }

    @Test
    fun `元数据变化后重查为损坏_回落UNAVAILABLE且绝不静默系统ASR`() {
        val io = ManualDispatcher()
        val probes = AtomicInteger()
        val installs = AtomicInteger()
        val gate = readyGate(io, probes, installs)

        assertTrue(
            gate.refreshIfStale(
                stale = { true },
                probe = {
                    probes.incrementAndGet()
                    AsrModelState.CORRUPT
                },
                install = {
                    installs.incrementAndGet()
                    AsrModelState.CORRUPT
                },
            ),
        )
        io.runAllOnWorker("1494-refresh-corrupt")

        val snapshot = gate.snapshot()
        assertEquals(LocalModelPhase.UNAVAILABLE, snapshot.phase)
        assertEquals(AsrModelState.CORRUPT, snapshot.state)
        assertFalse("损坏模型不算 installed", snapshot.installed)
        assertNull(
            "损坏模型本地档必须解析为 null",
            AsrModelCatalog.resolveSource(VoiceSource.LOCAL, snapshot.stateOrAbsent()),
        )

        val system = FakeAudioRecord(AudioRingBuffer(1024), listOf("系统"))
        val local = FakeAudioRecord(AudioRingBuffer(1024), listOf("本地"))
        val selector = SpeechPortSelector(system, local, localState = { gate.snapshot().stateOrAbsent() })
        assertNull("损坏模型不给出任何端口", selector.portFor(VoiceSource.LOCAL))
        assertEquals(
            "损坏模型本地档明确失败",
            VoiceFailure.NO_RESPONSE,
            selector.blockedFor(VoiceSource.LOCAL, granted = true, systemAvailable = true),
        )
        assertEquals("绝不偷偷起系统 ASR", 0, system.startCalls)
        assertEquals("也不起本地引擎", 0, local.startCalls)
    }

    @Test
    fun `元数据变化后重查为缺失_走安装重校验_安装失败仍不可用`() {
        val io = ManualDispatcher()
        val probes = AtomicInteger()
        val installs = AtomicInteger()
        val gate = readyGate(io, probes, installs)

        // 缺失 → install 成功 → READY（安装完成必须重新校验）。
        assertTrue(
            gate.refreshIfStale(
                stale = { true },
                probe = {
                    probes.incrementAndGet()
                    AsrModelState.ABSENT
                },
                install = {
                    installs.incrementAndGet()
                    AsrModelState.READY
                },
            ),
        )
        io.runAllOnWorker("1494-refresh-heal")
        assertEquals(LocalModelStatus.READY, gate.snapshot())
        assertEquals(2, probes.get())
        assertEquals(1, installs.get())

        // 再变化 → install 校验不过 → UNAVAILABLE(CORRUPT)，不会沿用旧 READY。
        assertTrue(
            gate.refreshIfStale(
                stale = { true },
                probe = {
                    probes.incrementAndGet()
                    AsrModelState.ABSENT
                },
                install = {
                    installs.incrementAndGet()
                    AsrModelState.CORRUPT
                },
            ),
        )
        io.runAllOnWorker("1494-refresh-fail-install")
        assertEquals(LocalModelPhase.UNAVAILABLE, gate.snapshot().phase)
        assertEquals(AsrModelState.CORRUPT, gate.snapshot().state)
        assertFalse(gate.snapshot().installed)
        assertEquals(3, probes.get())
        assertEquals(2, installs.get())
    }
}
