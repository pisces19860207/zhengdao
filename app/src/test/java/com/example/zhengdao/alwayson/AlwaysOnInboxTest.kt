// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百二十一批 · Event Inbox 行为判据（真临时文件持久化，不 mock 存储）：
//   ① 同一 event_id 投递 3 次 ⇒ Run 只起 1 次；
//   ② 投递后进程重启（新 store 实例读同一文件）⇒ 事件仍被处理，最终 done；
//   ③ 两个 worker 同时抢同一条 ⇒ 只有一条进 done，另一个拿不到；
//   ⑧ failed 带原因，且账里可查（失败不静默）。
package com.example.zhengdao.alwayson

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class AlwaysOnInboxTest {

    @JvmField
    @Rule
    val tmp = TemporaryFolder()

    private fun storeFile(): File = File(tmp.root, "inbox.json")

    private fun ledger(): InboxLedger = InboxLedger(File(tmp.root, "alwayson/inbox_ledger.jsonl"))

    @Test
    fun `①幂等_同一event_id投递3次_Run只起1次`() {
        val store = FileInboxStore(storeFile())
        val starts = AtomicInteger(0)
        val starter = InboxRunStarter { _, _ ->
            starts.incrementAndGet()
            InboxStart.Accepted(42L)
        }
        assertEquals(InboxPostResult.ENQUEUED, InboxHandler.post(store, "evt-1", "message", "帮我看看日程", 1_000L))
        assertEquals(InboxPostResult.DUPLICATE, InboxHandler.post(store, "evt-1", "message", "帮我看看日程", 1_001L))
        assertEquals(InboxPostResult.DUPLICATE, InboxHandler.post(store, "evt-1", "message", "帮我看看日程", 1_002L))
        assertEquals("Handler 只落库，不许顺手启动 Run", 0, starts.get())
        assertEquals("重复投递不许多出第二条", 1, store.list().size)

        val worker = InboxWorker(store, starter, ledger(), "w1", clock = { 2_000L })
        val sum = worker.drain()
        assertEquals(1, sum.claimed)
        assertEquals(1, sum.done)
        assertEquals(0, sum.failed)
        assertEquals("三次投递只许起一次 Run", 1, starts.get())
        val event = store.get("evt-1")
        assertNotNull(event)
        assertEquals(InboxState.DONE, event!!.state)
        assertEquals(42L, event.sessionId)
    }

    @Test
    fun `②不丢_投递后杀进程重启_事件仍被处理并done`() {
        val file = storeFile()
        val first = FileInboxStore(file)
        assertEquals(InboxPostResult.ENQUEUED, InboxHandler.post(first, "evt-survive", "intent", "重启后继续", 10_000L))
        assertTrue("必须真的落盘", file.isFile && file.readText().contains("evt-survive"))

        // 模拟进程被杀：丢掉旧实例，重新从磁盘构造 store（新进程）。
        val restarted = FileInboxStore(file)
        val loaded = restarted.get("evt-survive")
        assertNotNull("重启后 pending 必须还在", loaded)
        assertEquals(InboxState.PENDING, loaded!!.state)

        val starts = AtomicInteger(0)
        val worker = InboxWorker(
            restarted,
            InboxRunStarter { _, _ ->
                starts.incrementAndGet()
                InboxStart.Accepted(7L)
            },
            ledger(),
            "w-restart",
            clock = { 20_000L },
        )
        val sum = worker.drain()
        assertEquals(1, sum.done)
        assertEquals(1, starts.get())
        assertEquals(InboxState.DONE, restarted.get("evt-survive")!!.state)
    }

    @Test
    fun `③并发_两个worker同时抢同一条_只有一条进done`() {
        val store = FileInboxStore(storeFile())
        assertEquals(InboxPostResult.ENQUEUED, InboxHandler.post(store, "evt-race", "message", "抢我", 1_000L))
        val starts = AtomicInteger(0)
        val starter = InboxRunStarter { _, _ ->
            starts.incrementAndGet()
            InboxStart.Accepted(99L)
        }
        val gate = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)
        try {
            val tasks = (1..2).map { idx ->
                Callable {
                    gate.await(5, TimeUnit.SECONDS)
                    InboxWorker(store, starter, ledger(), "w$idx", clock = { 3_000L }).drain()
                }
            }
            val futures = tasks.map { pool.submit(it) }
            gate.countDown()
            val sums = futures.map { it.get(10, TimeUnit.SECONDS) }
            assertEquals("两 worker 合计只许一条被认领", 1, sums.sumOf { it.claimed })
            assertEquals("只有一条进 done", 1, sums.sumOf { it.done })
            assertEquals("Run 只许起一次", 1, starts.get())
            assertEquals(InboxState.DONE, store.get("evt-race")!!.state)
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun `⑧失败可见_failed带原因且账里可查_不静默吞`() {
        val store = FileInboxStore(storeFile())
        val ledger = ledger()
        assertEquals(
            InboxPostResult.ENQUEUED,
            InboxHandler.post(store, "evt-bad", "message", "会失败的事件", 1_000L, maxAttempts = 1),
        )
        val worker = InboxWorker(
            store,
            InboxRunStarter { _, _ -> InboxStart.Failed("engine_send_refused:boom-42") },
            ledger,
            "w1",
            clock = { 5_000L },
        )
        val sum = worker.drain()
        assertEquals(1, sum.claimed)
        assertEquals(0, sum.done)
        assertEquals(1, sum.failed)

        val event = store.get("evt-bad")!!
        assertEquals(InboxState.FAILED, event.state)
        assertEquals(1, event.retryCount)
        assertTrue("failed 必须带原因", event.lastError.contains("boom-42"))
        assertTrue("终态要有完成时刻", event.finishedAtMs > 0L)

        val summary = ledger.summary()
        assertEquals(1, summary.failed)
        assertEquals("evt-bad", summary.lastFailureId)
        assertTrue("账里要能看到失败原因", summary.lastFailureReason.contains("boom-42"))
        assertTrue("账摘要一行可读", summary.line().contains("失败 1") && summary.line().contains("boom-42"))
        val raw = File(tmp.root, "alwayson/inbox_ledger.jsonl").readText()
        assertTrue("账文件含事件 id 与原因", raw.contains("evt-bad") && raw.contains("boom-42"))
    }

    @Test
    fun `失败重试_未到上限退回pending_到上限才failed`() {
        val store = FileInboxStore(storeFile())
        assertTrue(
            InboxHandler.post(store, "evt-retry", "message", "重试我", 1_000L, maxAttempts = 2) ==
                InboxPostResult.ENQUEUED,
        )
        val failWorker = InboxWorker(
            store,
            InboxRunStarter { _, _ -> InboxStart.Failed("temporary") },
            ledger(),
            "w1",
            clock = { 2_000L },
        )
        failWorker.drain()
        val first = store.get("evt-retry")!!
        assertEquals(InboxState.PENDING, first.state)
        assertEquals(1, first.retryCount)
        assertEquals("temporary", first.lastError)

        val okWorker = InboxWorker(
            store,
            InboxRunStarter { _, _ -> InboxStart.Accepted(8L) },
            ledger(),
            "w2",
            clock = { 3_000L },
        )
        val sum = okWorker.drain()
        assertEquals(1, sum.done)
        assertEquals(InboxState.DONE, store.get("evt-retry")!!.state)
    }

    @Test
    fun `租约过期_死worker认领的事件被回收并处理`() {
        val store = FileInboxStore(storeFile())
        InboxHandler.post(store, "evt-lease", "message", "被死 worker 拿着", 1_000L)
        val dead = store.claimNext("dead", 2_000L)
        assertNotNull(dead)
        assertEquals(InboxState.CLAIMED, store.get("evt-lease")!!.state)

        val worker = InboxWorker(
            store,
            InboxRunStarter { _, _ -> InboxStart.Accepted(11L) },
            ledger(),
            "w2",
            clock = { 2_000L + InboxRules.CLAIM_LEASE_MS + 1L },
        )
        val sum = worker.drain()
        assertEquals(1, sum.requeued)
        assertEquals(1, sum.done)
        assertEquals(InboxState.DONE, store.get("evt-lease")!!.state)
    }

    @Test
    fun `停机闸拦住_不认领不启动事件仍pending`() {
        val store = FileInboxStore(storeFile())
        InboxHandler.post(store, "evt-halt", "message", "停机期", 1_000L)
        val starts = AtomicInteger(0)
        val worker = InboxWorker(
            store,
            InboxRunStarter { _, _ -> starts.incrementAndGet(); InboxStart.Accepted(1L) },
            ledger(),
            "w1",
            clock = { 2_000L },
            autoStartAllowed = { false },
        )
        val sum = worker.drain()
        assertTrue(sum.blocked)
        assertEquals(0, sum.claimed)
        assertEquals(0, starts.get())
        assertEquals(InboxState.PENDING, store.get("evt-halt")!!.state)
    }

    @Test
    fun `投递校验_空id或空内容或非法上限一律拒绝`() {
        val store = FileInboxStore(storeFile())
        assertEquals(InboxPostResult.INVALID, InboxHandler.post(store, "", "message", "x", 1L))
        assertEquals(InboxPostResult.INVALID, InboxHandler.post(store, "id", "message", "   ", 1L))
        assertEquals(InboxPostResult.INVALID, InboxHandler.post(store, "id2", "message", "x", 1L, maxAttempts = 0))
        assertTrue(store.list().isEmpty())
        assertNull(store.get("id"))
    }

    @Test
    fun `状态迁移纯判据_失败到顶与done`() {
        val base = InboxRules.newPending("e", "k", "p", 100L, maxAttempts = 2)
        val once = InboxRules.afterFailure(base, "r1", 200L)
        assertEquals(InboxState.PENDING, once.state)
        assertEquals(1, once.retryCount)
        val twice = InboxRules.afterFailure(once, "r2", 300L)
        assertEquals(InboxState.FAILED, twice.state)
        assertEquals(2, twice.retryCount)
        assertEquals(300L, twice.finishedAtMs)
        assertEquals("r2", twice.lastError)
        val done = InboxRules.afterDone(base, 5L, 400L)
        assertEquals(InboxState.DONE, done.state)
        assertEquals(5L, done.sessionId)
        assertFalse(done.lastError.isNotEmpty())
    }
}

/** 测试用真文件实现：与 SQLite 实现同端口、同语义（每次变更都落盘，重启可读回）。 */
private class FileInboxStore(private val file: File) : InboxStore {

    private val rows = LinkedHashMap<String, InboxEvent>()

    init {
        loadFromDisk()
    }

    private fun loadFromDisk() {
        if (!file.isFile) return
        val arr = JSONArray(file.readText(Charsets.UTF_8))
        for (i in 0 until arr.length()) {
            InboxEvent.fromJson(arr.getJSONObject(i))?.let { rows[it.eventId] = it }
        }
    }

    private fun save() {
        file.parentFile?.mkdirs()
        val arr = JSONArray()
        sorted().forEach { arr.put(it.toJson()) }
        val text = arr.toString()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(text, Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.writeText(text, Charsets.UTF_8)
            tmp.delete()
        }
    }

    private fun sorted(): List<InboxEvent> =
        rows.values.sortedWith(compareBy({ it.createdAtMs }, { it.eventId }))

    @Synchronized
    override fun insertIfAbsent(event: InboxEvent): Boolean {
        if (rows.containsKey(event.eventId)) return false
        rows[event.eventId] = event
        save()
        return true
    }

    @Synchronized
    override fun claimNext(workerId: String, nowMs: Long): InboxEvent? {
        val next = sorted().firstOrNull { it.state == InboxState.PENDING } ?: return null
        val claimed = next.copy(
            state = InboxState.CLAIMED,
            claimedBy = workerId,
            claimedAtMs = nowMs,
            updatedAtMs = nowMs,
        )
        rows[claimed.eventId] = claimed
        save()
        return claimed
    }

    @Synchronized
    override fun complete(eventId: String, workerId: String, sessionId: Long, nowMs: Long): Boolean {
        val e = rows[eventId] ?: return false
        if (e.state != InboxState.CLAIMED || e.claimedBy != workerId) return false
        rows[eventId] = e.copy(
            state = InboxState.DONE,
            sessionId = sessionId,
            lastError = "",
            updatedAtMs = nowMs,
            finishedAtMs = nowMs,
        )
        save()
        return true
    }

    @Synchronized
    override fun recordFailure(
        eventId: String,
        workerId: String,
        nextState: InboxState,
        reason: String,
        nowMs: Long,
    ): Boolean {
        val e = rows[eventId] ?: return false
        if (e.state != InboxState.CLAIMED || e.claimedBy != workerId) return false
        rows[eventId] = e.copy(
            state = nextState,
            retryCount = e.retryCount + 1,
            lastError = reason,
            claimedBy = "",
            claimedAtMs = 0L,
            updatedAtMs = nowMs,
            finishedAtMs = if (nextState == InboxState.FAILED) nowMs else 0L,
        )
        save()
        return true
    }

    @Synchronized
    override fun release(eventId: String, workerId: String, nowMs: Long): Boolean {
        val e = rows[eventId] ?: return false
        if (e.state != InboxState.CLAIMED || e.claimedBy != workerId) return false
        rows[eventId] = e.copy(state = InboxState.PENDING, claimedBy = "", claimedAtMs = 0L, updatedAtMs = nowMs)
        save()
        return true
    }

    @Synchronized
    override fun requeueStale(cutoffMs: Long, nowMs: Long): Int {
        var n = 0
        for (e in rows.values.toList()) {
            if (e.state == InboxState.CLAIMED && e.claimedAtMs in 1 until cutoffMs) {
                rows[e.eventId] = e.copy(
                    state = InboxState.PENDING,
                    claimedBy = "",
                    claimedAtMs = 0L,
                    updatedAtMs = nowMs,
                )
                n++
            }
        }
        if (n > 0) save()
        return n
    }

    @Synchronized
    override fun get(eventId: String): InboxEvent? = rows[eventId]

    @Synchronized
    override fun list(): List<InboxEvent> = sorted()
}