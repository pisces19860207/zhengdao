// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百批 · 原子预占 / fail-closed / 幂等 / 重启恢复 / 真实并发 / 故障注入判据（零临时目录）。
package com.example.zhengdao.baopu.spend

import java.io.File
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SpendBudgetReservationTest {

    /** 同步写内存夹具；可注入写盘失败，用于故障注入（先落盘再发送）。 */
    private class FaultyStorage(var raw: String? = null) : SpendBudgetStorage {
        var writes = 0
        var failWrites = false
        override fun read(): String? = raw
        override fun write(json: String) {
            writes++
            if (failWrites) throw IllegalStateException("注入：写盘失败")
            raw = json
        }
    }

    private fun repoFile(rel: String): File = File(rel).let { if (it.exists()) it else File("app/$rel") }

    private fun repoWeightsText(): String = repoFile("src/main/assets/baopu/spend/weights.json").readText()

    private fun weights(): SpendWeights = SpendWeights.parse(repoWeightsText())

    private val zone: ZoneId = ZoneOffset.ofHours(8)
    private val now: Long = ZonedDateTime.of(2026, 12, 24, 10, 0, 0, 0, zone).toInstant().toEpochMilli()

    private fun storeWithLimit(daily: Int = 20, weekly: Int = 80, storage: FaultyStorage = FaultyStorage()): Pair<SpendBudgetStore, FaultyStorage> {
        val store = SpendBudgetStore(storage)
        store.setDailyLimit(daily)
        store.setWeeklyLimit(weekly)
        return store to storage
    }

    // ── R2 真实并发：N 线程同时预占，绝不超额 ────────────────────────────────

    @Test
    fun `原子预占_32线程真并发_恰好5个额度不超额`() {
        val w = weights()
        val unit = w.weightOf(SpendAction.IMAGE_GENERATION)
        val (store, _) = storeWithLimit(daily = 20, weekly = 80)
        val threads = 32
        val start = CountDownLatch(1)
        val done = CountDownLatch(threads)
        val pool = Executors.newFixedThreadPool(threads)
        val results = java.util.Collections.synchronizedList(mutableListOf<SpendReserveResult>())
        try {
            repeat(threads) { i ->
                pool.submit {
                    try {
                        start.await()
                        results += store.reserve("conc-$i", SpendAction.IMAGE_GENERATION, 1, "并发 $i", now, zone, w)
                    } finally {
                        done.countDown()
                    }
                }
            }
            start.countDown()
            assertTrue("所有线程跑完", done.await(30, java.util.concurrent.TimeUnit.SECONDS))
        } finally {
            pool.shutdownNow()
        }
        assertEquals(threads, results.size)
        val reserved = results.filterIsInstance<SpendReserveResult.Reserved>()
        val blocked = results.filterIsInstance<SpendReserveResult.Blocked>()
        assertEquals("日上限 20 / 每图 $unit ⇒ 只许 5 个预占", 5, reserved.size)
        assertEquals("其余 27 个必须 Blocked", 27, blocked.size)
        assertEquals("未决预占计入已用 = 20", 20L, store.usedDaily(now, zone))
        assertEquals("未决预占 5 条", 5, store.pendingRows().size)
        reserved.forEach { assertEquals(SpendSettleResult.Settled(unit), store.commit(it.reservation.requestId)) }
        assertEquals("全部提交后账本仍恰好 20 单位", 20L, store.usedDaily(now, zone))
        assertEquals("账本 5 行", 5, store.rows().size)
    }

    // ── 幂等 requestId ─────────────────────────────────────────────────────

    @Test
    fun `幂等_重复reserve_commit_release不重复扣`() {
        val w = weights()
        val unit = w.weightOf(SpendAction.VISION_DESCRIBE)
        val (store, _) = storeWithLimit(daily = 4, weekly = 4)
        val r1 = store.reserve("req-1", SpendAction.VISION_DESCRIBE, 1, "n", now, zone, w)
        assertTrue(r1 is SpendReserveResult.Reserved)
        val r1b = store.reserve("req-1", SpendAction.VISION_DESCRIBE, 1, "n", now, zone, w)
        assertEquals("重复 reserve 返回同一条预占", r1, r1b)
        assertEquals(unit.toLong(), store.usedDaily(now, zone))

        assertEquals(SpendSettleResult.Settled(unit), store.commit("req-1"))
        val again = store.commit("req-1")
        assertTrue(again is SpendSettleResult.AlreadySettled)
        assertEquals("重复 commit 不重复扣", 1, store.rows().size)
        assertTrue(store.release("req-1") is SpendSettleResult.AlreadySettled)
        assertEquals("已提交后 release 无效", 1, store.rows().size)
        assertTrue("已结算 requestId 再 reserve 返回 AlreadySettled",
            store.reserve("req-1", SpendAction.VISION_DESCRIBE, 1, "n", now, zone, w) is SpendReserveResult.AlreadySettled)

        val r2 = store.reserve("req-2", SpendAction.VISION_DESCRIBE, 1, "n", now, zone, w)
        assertTrue(r2 is SpendReserveResult.Reserved)
        // 额度已满（4/4），但释放同一 requestId 仍幂等成功
        assertTrue(store.release("req-2") is SpendSettleResult.Settled)
        assertTrue(store.release("req-2") is SpendSettleResult.AlreadySettled)
        assertEquals("释放未决预占不记账", 1, store.rows().size)
        assertTrue("释放后额度已退回",
            store.reserve("req-3", SpendAction.VISION_DESCRIBE, 1, "n", now, zone, w) is SpendReserveResult.Reserved)
        assertEquals(SpendSettleResult.Settled(unit), store.commit("req-3"))
    }

    // ── 先落盘再发送：写盘失败不留内存预占 ───────────────────────────────────

    @Test
    fun `先落盘再发送_写盘失败立即拒绝不留内存预占`() {
        val w = weights()
        val (store, storage) = storeWithLimit()
        storage.failWrites = true
        val blocked = store.reserve("fail-1", SpendAction.IMAGE_GENERATION, 1, "n", now, zone, w)
        assertTrue("写盘失败必须 FailClosed，绝不放行外发", blocked is SpendReserveResult.FailClosed)
        assertTrue("内存里不能留未落盘预占", store.pendingRows().isEmpty())
        assertEquals(0L, store.usedDaily(now, zone))
        storage.failWrites = false
        val ok = store.reserve("ok-1", SpendAction.IMAGE_GENERATION, 1, "n", now, zone, w)
        assertTrue(ok is SpendReserveResult.Reserved)
        assertTrue(storage.raw!!.contains("ok-1"))
    }

    // ── 坏 JSON 不开闸、不清账、不覆盖 ──────────────────────────────────────

    @Test
    fun `坏JSON_不开闸不清账不覆盖旧盘`() {
        val w = weights()
        val storage = FaultyStorage()
        val good = SpendBudgetStore(storage)
        good.setDailyLimit(8)
        good.record(SpendAction.EVAL_V35, 2, "原账", now)
        val saved = storage.raw!!
        storage.raw = "{坏掉的 JSON"
        val writesBefore = storage.writes
        val broken = SpendBudgetStore(storage)
        assertTrue("损坏标记为真", broken.isCorrupt())
        assertTrue("闸仍然开着（不是自动关）", broken.gateEnabled())
        val verdict = SpendGate.check(broken, w, SpendAction.EVAL_V35, 1, now, zone)
        assertTrue("坏账本判据必须 FailClosed", verdict is SpendVerdict.FailClosed)
        assertTrue("reserve 必须 FailClosed",
            broken.reserve("bad-1", SpendAction.EVAL_V35, 1, "n", now, zone, w) is SpendReserveResult.FailClosed)
        assertThrows(IllegalStateException::class.java) { broken.setDailyLimit(12) }
        assertEquals("绝不覆盖损坏数据（不清账）", "{坏掉的 JSON", storage.raw)
        assertEquals("损坏期间 0 次写盘", writesBefore, storage.writes)
        assertTrue(saved.contains("原账"))
    }

    // ── fail-closed：权重坏有明确状态，恢复后切回 Active ──────────────────────

    @Test
    fun `权重坏_failClosed明确状态_恢复后Active`() {
        val w = weights()
        val (store, _) = storeWithLimit()
        SpendBudgetRuntime.resetForTest()
        try {
            SpendBudgetRuntime.installFailClosed("权重表 schema 不支持")
            assertEquals(SpendBudgetStatus.State.FAIL_CLOSED, SpendBudgetRuntime.status.value.state)
            val bad = SpendBudgetRuntime.guard(SpendAction.IMAGE_GENERATION, 1)
            assertTrue("绝不能回 Allow(0)", bad is SpendVerdict.FailClosed)
            assertTrue("拒绝理由要写明", (bad as SpendVerdict.FailClosed).reason.contains("schema"))
            assertTrue("摘要给出明确 fail-closed 状态", SpendBudgetRuntime.summaryLine()!!.contains("已拒绝外发"))
            assertNull("fail-closed 不产生预占", SpendBudgetRuntime.card.value)

            SpendBudgetRuntime.install(store, w, now = { now }, zone = zone)
            assertEquals(SpendBudgetStatus.State.ACTIVE, SpendBudgetRuntime.status.value.state)
            val ok = SpendBudgetRuntime.guard(SpendAction.IMAGE_GENERATION, 1)
            assertTrue("权重恢复后放行", ok is SpendVerdict.Allow)
            assertNotNull((ok as SpendVerdict.Allow).reservation)
            SpendBudgetRuntime.release(ok.reservation!!)
        } finally {
            SpendBudgetRuntime.resetForTest()
        }
    }

    // ── schema / 日期校验 ──────────────────────────────────────────────────

    @Test
    fun `权重表_缺schema或日期非法或过期_拒收`() {
        val ok = repoWeightsText()
        val noSchema = JSONObject(ok).also { it.remove("schema") }.toString()
        val badDate = JSONObject(ok).put("asOf", "2026-13-40").toString()
        val textDate = JSONObject(ok).put("asOf", "昨天").toString()
        listOf(noSchema, badDate, textDate).forEach { bad ->
            assertThrows(IllegalArgumentException::class.java) { SpendWeights.parse(bad) }
        }
        val wrongSchema = weights().copy(schema = "unknown/v9")
        assertTrue("安装期拒绝未知 schema", wrongSchema.validForInstall(now, zone)!!.contains("schema"))
        val future = weights().copy(asOf = "2026-12-29")
        assertTrue("安装期拒绝未来日期", future.validForInstall(now, zone)!!.contains("未来"))
        val stale = weights().copy(asOf = "2026-01-01")
        assertTrue("安装期拒绝过期日期", stale.validForInstall(now, zone)!!.contains("过期"))
        assertNull("随包权重表本身有效", weights().validForInstall(now, zone))
    }

    // ── 4 步进吸附：setDailyLimit 不能绕过 UI ───────────────────────────────

    @Test
    fun `步进_直接调setDailyLimit5吸附到4_周上限同步吸附`() {
        val (store, storage) = storeWithLimit()
        assertEquals("5 吸附到 4", 4, store.setDailyLimit(5))
        assertEquals("6 吸附到 8", 8, store.setDailyLimit(6))
        assertEquals("98 吸附到 100", 100, store.setDailyLimit(98))
        assertEquals("6 吸附到 8", 8, store.setWeeklyLimit(6))
        val reload = SpendBudgetStore(storage)
        assertEquals("落盘读回仍是吸附后的档位", 100, reload.dailyLimit())
        assertEquals(8, reload.weeklyLimit())
    }

    // ── 时区：动态 provider 与拨盘同日界 ───────────────────────────────────

    @Test
    fun `时区_运行时跟随动态时区_不锁死安装时区`() {
        val w = weights()
        val (store, _) = storeWithLimit(daily = 4, weekly = 80)
        var currentZone: ZoneId = ZoneOffset.UTC
        val nearMidnight = ZonedDateTime.of(2026, 12, 24, 9, 0, 0, 0, zone).toInstant().toEpochMilli()
        // 该时刻 = UTC 12-24 01:00 / +08 12-24 09:00；在 +08 当日 06:00（UTC 12-23 22:00）记 4 单位
        store.record(SpendAction.VISION_DESCRIBE, 4, "清晨", ZonedDateTime.of(2026, 12, 24, 6, 0, 0, 0, zone).toInstant().toEpochMilli())
        SpendBudgetRuntime.resetForTest()
        try {
            SpendBudgetRuntime.install(store, w, now = { nearMidnight }, zoneProvider = { currentZone })
            val allow = SpendBudgetRuntime.guard(SpendAction.VISION_DESCRIBE, 1)
            assertTrue("UTC 日界下今日已用 0 ⇒ 放行", allow is SpendVerdict.Allow)
            SpendBudgetRuntime.release((allow as SpendVerdict.Allow).reservation!!)
            SpendBudgetRuntime.dismissCard()
            currentZone = zone
            val blocked = SpendBudgetRuntime.guard(SpendAction.VISION_DESCRIBE, 1)
            assertTrue("切到 +08 后今日已用 4 ⇒ 拦下（同一进程不重启）", blocked is SpendVerdict.Blocked)
            assertEquals(4L, (blocked as SpendVerdict.Blocked).card.dailyUsed)
        } finally {
            SpendBudgetRuntime.resetForTest()
        }
    }

    // ── 故障矩阵：send 前崩溃 / send 失败 / commit 失败 / 重启重放 ─────────────

    @Test
    fun `故障矩阵_send前崩溃_send失败_commit失败_重启恢复与重放`() {
        val w = weights()
        val unit = w.weightOf(SpendAction.IMAGE_GENERATION)
        val (store, storage) = storeWithLimit(daily = 12, weekly = 80)

        // F1 send 前崩溃：reserve 已写盘，进程重启后未决预占仍在，计入已用
        val r1 = store.reserve("f1", SpendAction.IMAGE_GENERATION, 1, "send前", now, zone, w)
        assertTrue(r1 is SpendReserveResult.Reserved)
        val restarted = SpendBudgetStore(storage)
        assertEquals("重启后未决预占 1 条", 1, restarted.pendingRows().size)
        assertEquals("重启后仍占额度", unit.toLong(), restarted.usedDaily(now, zone))
        assertEquals("重放 reserve 返回同一预占", r1, restarted.reserve("f1", SpendAction.IMAGE_GENERATION, 1, "send前", now, zone, w))
        assertEquals(SpendSettleResult.Settled(unit), restarted.commit("f1"))
        assertTrue("重放 commit 幂等", restarted.commit("f1") is SpendSettleResult.AlreadySettled)
        assertEquals("只记一行", 1, restarted.rows().size)

        // F2 send 失败：release 后重启不占额度，重放 commit/release 幂等
        val r2 = restarted.reserve("f2", SpendAction.IMAGE_GENERATION, 1, "send失败", now, zone, w)
        assertTrue(r2 is SpendReserveResult.Reserved)
        assertEquals(SpendSettleResult.Settled(unit), restarted.release("f2"))
        val restarted2 = SpendBudgetStore(storage)
        assertTrue("重启后没有未决预占", restarted2.pendingRows().isEmpty())
        assertTrue("重放 release 幂等", restarted2.release("f2") is SpendSettleResult.AlreadySettled)
        assertTrue("重放 commit 幂等", restarted2.commit("f2") is SpendSettleResult.AlreadySettled)
        assertEquals("失败外发不记账", 1, restarted2.rows().size)

        // F3 commit 失败：写盘失败回滚内存，未决预占留盘；重启后重放 commit 恰好成功一次
        val r3 = restarted2.reserve("f3", SpendAction.IMAGE_GENERATION, 1, "commit失败", now, zone, w)
        assertTrue(r3 is SpendReserveResult.Reserved)
        val diskAfterReserve = storage.raw
        storage.failWrites = true
        assertEquals("commit 写盘失败", SpendSettleResult.Failed("预算账本落盘失败：IllegalStateException"), restarted2.commit("f3"))
        assertEquals("内存回滚，未决预占仍在", 1, restarted2.pendingRows().size)
        assertEquals("磁盘保持 reserve 后的快照", diskAfterReserve, storage.raw)
        storage.failWrites = false
        val restarted3 = SpendBudgetStore(storage)
        assertEquals("重启后未决预占恢复", 1, restarted3.pendingRows().size)
        assertEquals(SpendSettleResult.Settled(unit), restarted3.commit("f3"))
        assertTrue("再次重放幂等", restarted3.commit("f3") is SpendSettleResult.AlreadySettled)
        assertEquals("总账恰好 2 行（f1 + f3）", 2, restarted3.rows().size)
        assertEquals(8L, restarted3.usedDaily(now, zone))
    }

    // ── 源码断言：三处调用点走预占事务，无三段裸跑 ────────────────────────────

    private fun codeOnly(src: String): String =
        src.split("\n").joinToString("\n") { it.substringBefore("//") }
            .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")

    @Test
    fun `源码断言_三处调用点一致走预占与释放_无check三段裸跑`() {
        val paths = listOf(
            "src/main/java/com/example/zhengdao/baopu/agent/tools/GenerateImageTool.kt",
            "src/main/java/com/example/zhengdao/baopu/agent/tools/PortraitAppearanceTool.kt",
            "src/main/java/com/example/zhengdao/baopu/eval/EvalHarness.kt",
        )
        paths.forEach { rel ->
            val code = codeOnly(repoFile(rel).readText())
            assertTrue("$rel 必须经 SpendBudgetRuntime.guard 预占", code.contains("SpendBudgetRuntime.guard("))
            assertTrue("$rel 必须处理 FailClosed", code.contains("SpendVerdict.FailClosed"))
            assertTrue("$rel 必须提交预占", code.contains("reservation = reservation"))
            assertFalse("$rel 不许再裸调 SpendGate.check", code.contains("SpendGate.check("))
            assertTrue("$rel 失败路径必须释放预占", code.contains("SpendBudgetRuntime.release("))
            assertTrue("$rel guard 必须早于 record",
                code.indexOf("SpendBudgetRuntime.guard(") < code.indexOf("SpendBudgetRuntime.record("))
        }
        assertTrue("负例自检：裸 check 会被咬住", codeOnly("SpendGate.check(store, w, a, 1, now)").contains("SpendGate.check("))
    }
}
