// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 依据：第一百四十九十六批派工单《RunQueue 读写线程安全》§要做什么／§判据。
package com.example.zhengdao.baopu.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * 1496 批：生产 [DefaultSessionRunQueue] 的**真实多线程**压力测试。
 *
 * 与 [SessionRunQueueRaceTest] 不是同一件事：后者钉的是 [QueueStopGate] 的
 * 「poll 后 stop 到达」协议；本文件直接驱动生产队列的 enqueue／size／hasItems／
 * snapshot／poll／clear 等全部读写入口，检查共享 `LinkedHashMap` 的并发不变量：
 * exactly-once、FIFO、无丢失无重复、最终清空、快照隔离与无半状态。
 */
class RunQueueConcurrencyTest {

    private companion object {
        const val SESSION = 1496L
        const val TIMEOUT_MS = 30_000L
    }

    private fun turn(seq: Int): QueuedTurn = QueuedTurn(sessionId = SESSION, text = "t$seq")

    private fun seqOf(turn: QueuedTurn): Int = turn.text.removePrefix("t").toInt()

    private fun start(
        name: String,
        error: AtomicReference<Throwable?>,
        block: () -> Unit,
    ): Thread = Thread {
        try {
            block()
        } catch (t: Throwable) {
            error.compareAndSet(null, t)
        }
    }.apply {
        this.name = name
        isDaemon = true
        start()
    }

    /** 交出去的快照必须不可变：若底层是可变 list，改它必须被拒绝。 */
    private fun assertImmutableSnapshot(snap: List<QueuedTurn>) {
        if (snap is MutableList<*>) {
            try {
                @Suppress("UNCHECKED_CAST")
                (snap as MutableList<QueuedTurn>).clear()
                fail("snapshot 必须是不可变副本")
            } catch (_: UnsupportedOperationException) {
                // 期望：不可变
            }
        }
    }

    private fun joinOrFail(vararg threads: Thread, error: AtomicReference<Throwable?>) {
        threads.forEach { it.join(TIMEOUT_MS) }
        threads.forEach { assertFalse("${it.name} 线程未在 ${TIMEOUT_MS}ms 内结束", it.isAlive) }
        error.get()?.let { throw AssertionError("并发压力线程抛出异常", it) }
    }

    // ── T1：真实双线程持续 enqueue / poll ────────────────────────────────

    @Test
    fun `T1_真实双线程生产消费_exactlyOnce与FIFO不丢不重终清空`() {
        repeat(3) { round ->
            val q = DefaultSessionRunQueue()
            val count = 3_000
            val start = CountDownLatch(1)
            val error = AtomicReference<Throwable?>()
            val consumed = Collections.synchronizedList(mutableListOf<Int>())

            val producer = start("zd-1496-producer-$round", error) {
                start.await()
                for (i in 0 until count) q.enqueue(turn(i))
            }
            val consumer = start("zd-1496-consumer-$round", error) {
                start.await()
                val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(TIMEOUT_MS)
                while (consumed.size < count && System.nanoTime() < deadline) {
                    val t = q.poll(SESSION)
                    if (t != null) consumed.add(seqOf(t)) else Thread.yield()
                }
            }
            start.countDown()
            joinOrFail(producer, consumer, error = error)

            assertEquals("第 $round 轮：每条恰好消费一次且 FIFO 顺序不变", (0 until count).toList(), consumed)
            assertEquals("第 $round 轮：队列必须清空", 0, q.size(SESSION))
            assertFalse(q.hasItems(SESSION))
            assertTrue("第 $round 轮：会话项必须移除", q.sessions().isEmpty())
        }
    }

    // ── T2：并发 size／hasItems／snapshot／sessions 读数 ───────────────────

    @Test
    fun `T2_并发快照与读数_无半状态且快照不可变`() {
        repeat(3) { round ->
            val q = DefaultSessionRunQueue()
            val count = 3_000
            val start = CountDownLatch(1)
            /** 观察线程首次采样前不让生产开跑，避免忙机器上观察线程完全没被调度到。 */
            val observerFirstSnapshot = CountDownLatch(1)
            val observersDone = AtomicBoolean(false)
            val error = AtomicReference<Throwable?>()
            val snapshots = AtomicInteger(0)

            val producer = start("zd-1496-snap-producer-$round", error) {
                start.await()
                assertTrue(
                    "观察线程未进入快照循环",
                    observerFirstSnapshot.await(TIMEOUT_MS, TimeUnit.MILLISECONDS),
                )
                for (i in 0 until count) q.enqueue(turn(i))
            }
            val consumer = start("zd-1496-snap-consumer-$round", error) {
                start.await()
                val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(TIMEOUT_MS)
                var taken = 0
                while (taken < count && System.nanoTime() < deadline) {
                    if (q.poll(SESSION) != null) taken++ else Thread.yield()
                }
                assertEquals("消费侧必须取满 $count 条", count, taken)
            }
            val observer = start("zd-1496-snap-observer-$round", error) {
                start.await()
                val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(TIMEOUT_MS)
                while (!observersDone.get() && System.nanoTime() < deadline) {
                    val snap = q.snapshot(SESSION)
                    // 队列只从队首出、队尾进：任一快照必是连续递增无空洞的 FIFO 段。
                    var prev = -1
                    for (t in snap) {
                        val seq = seqOf(t)
                        if (prev >= 0) assertEquals("快照出现非 FIFO 或半状态空洞", prev + 1, seq)
                        prev = seq
                    }
                    // size 与 hasItems 是两次独立加锁调用，中间允许消费线程 poll ⇒ 各自读数合法即可；
                    // 静态一致性（两者对同一状态）在线程全部收口后再核对。
                    val size = q.size(SESSION)
                    assertTrue("读数不得超出已入队总数", size in 0..count)
                    q.hasItems(SESSION)
                    assertTrue("会话集合读数稳定", q.sessions().size <= 1)
                    // 交出去的必须是不可变副本，不能把内部可变集合暴露给调用方。
                    assertImmutableSnapshot(snap)
                    snapshots.incrementAndGet()
                    observerFirstSnapshot.countDown()
                    Thread.yield()
                }
            }
            start.countDown()
            // 等生产/消费结束后再收观察线程，避免观察线程提前退出。
            producer.join(TIMEOUT_MS)
            consumer.join(TIMEOUT_MS)
            observersDone.set(true)
            joinOrFail(producer, consumer, observer, error = error)

            assertTrue("观察线程必须真实采到快照", snapshots.get() > 0)
            assertEquals(0, q.size(SESSION))
            assertTrue(q.snapshot(SESSION).isEmpty())
            assertFalse(q.hasItems(SESSION))
        }
    }

    // ── T3：并发 clear 与入队／poll 并行 ─────────────────────────────────

    @Test
    fun `T3_并发clear_并集恰好一次且最终清空`() {
        val q = DefaultSessionRunQueue()
        val count = 3_000
        val start = CountDownLatch(1)
        val producerDone = AtomicBoolean(false)
        val error = AtomicReference<Throwable?>()
        val seen = ConcurrentHashMap.newKeySet<Int>()

        val producer = start("zd-1496-clear-producer", error) {
            start.await()
            for (i in 0 until count) q.enqueue(turn(i))
            producerDone.set(true)
        }
        val consumer = start("zd-1496-clear-consumer", error) {
            start.await()
            val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(TIMEOUT_MS)
            while (!producerDone.get() || q.hasItems(SESSION)) {
                if (System.nanoTime() > deadline) fail("消费侧超时")
                val t = q.poll(SESSION)
                if (t != null) assertTrue("poll 不得重复交付", seen.add(seqOf(t))) else Thread.yield()
            }
        }
        val clearer = start("zd-1496-clear-clearer", error) {
            start.await()
            val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(TIMEOUT_MS)
            while (!producerDone.get() || q.hasItems(SESSION)) {
                if (System.nanoTime() > deadline) fail("清队侧超时")
                val removed = q.clear(SESSION)
                removed.forEach { assertTrue("clear 不得重复交付", seen.add(seqOf(it))) }
                if (removed.isEmpty()) Thread.yield()
            }
        }
        start.countDown()
        joinOrFail(producer, consumer, clearer, error = error)
        q.clear(SESSION).forEach { assertTrue("收尾清队不得重复交付", seen.add(seqOf(it))) }

        assertEquals("poll 与 clear 的并集必须恰好覆盖全部入队任务", (0 until count).toSet(), seen)
        assertEquals(0, q.size(SESSION))
        assertTrue(q.sessions().isEmpty())
    }

    // ── T4：快照副本与内部状态隔离（确定性） ──────────────────────────────

    @Test
    fun `T4_快照返回不可变副本_不泄露内部集合`() {
        val q = DefaultSessionRunQueue()
        q.enqueue(turn(0))
        q.enqueue(turn(1))
        val s1 = q.snapshot(SESSION)
        val s2 = q.snapshot(SESSION)
        assertNotSame("两次快照必须是各自独立的副本", s1, s2)
        assertImmutableSnapshot(s1)
        assertEquals(listOf("t0", "t1"), q.snapshot(SESSION).map { it.text })
        assertEquals(2, q.size(SESSION))
    }

    // ── T5：九方法锁覆盖源码门禁（含负例） ────────────────────────────────

    private val lockedMethods = listOf(
        "enqueue", "size", "hasItems", "snapshot", "poll", "clear", "restore", "remove", "sessions",
    )

    /** 逐个方法取声明到下一声明的源码段，检查是否共用同一把锁 [lock]。 */
    private fun lockCoverage(source: String): Map<String, Boolean> {
        val body = source.substringAfter("internal class DefaultSessionRunQueue")
        return lockedMethods.associateWith { name ->
            val at = body.indexOf("override fun $name(")
            if (at < 0) return@associateWith false
            val next = body.indexOf("override fun ", at + 1)
            val end = if (next < 0) body.length else next
            body.substring(at, end).contains("synchronized(lock)")
        }
    }

    @Test
    fun `T5_九方法共用同一内部锁_源码门禁`() {
        val file = listOf(
            File("app/src/main/java/com/example/zhengdao/baopu/agent/RunQueue.kt"),
            File("src/main/java/com/example/zhengdao/baopu/agent/RunQueue.kt"),
        ).firstOrNull { it.isFile } ?: error("找不到 RunQueue.kt")
        val src = file.readText()
        val coverage = lockCoverage(src)
        assertEquals("全部九个方法都必须上锁", lockedMethods.toSet(), coverage.filterValues { it }.keys)
        assertTrue("九方法共用的必须是 private 内部锁", src.contains("private val lock = Any()"))
        assertFalse("不许残留只给部分方法的 @Synchronized", src.contains("@Synchronized"))
        // 负例：去掉任一方法的锁 ⇒ 门禁必须变红（避免恒真判据）
        val broken = src.replaceFirst(
            "override fun enqueue(turn: QueuedTurn): Int = synchronized(lock)",
            "override fun enqueue(turn: QueuedTurn): Int = run {",
        )
        assertFalse("判别器：去掉 enqueue 的锁，门禁必须变红", lockCoverage(broken)["enqueue"]!!)
    }
}
