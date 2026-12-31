// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百三十批 · 外发预算账本读取异常 READ_FAILED 行为测试（真实 state/行为，非源码正则）。
package com.example.zhengdao.baopu.spend

import java.io.File
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SpendBudgetReadFailureTest {

    /** 可注入读取异常的内存夹具；写盘次数与原始内容全程可查。 */
    private class FaultyReadStorage(var raw: String? = null) : SpendBudgetStorage {
        var writes = 0
        var failReads = false
        var readError: () -> Throwable = { IllegalStateException("注入：读取失败") }
        var reads = 0

        override fun read(): String? {
            reads++
            if (failReads) throw readError()
            return raw
        }

        override fun write(json: String) {
            writes++
            raw = json
        }
    }

    private val zone: ZoneId = ZoneOffset.ofHours(8)
    private val now: Long = ZonedDateTime.of(2026, 12, 24, 10, 0, 0, 0, zone).toInstant().toEpochMilli()

    private fun repoFile(rel: String): File = File(rel).let { if (it.exists()) it else File("app/$rel") }

    private fun weights(): SpendWeights =
        SpendWeights.parse(repoFile("src/main/assets/baopu/spend/weights.json").readText())

    /** 含一行 usage、一条未决预占、一条已结算、一条已消费子操作键的合法账本。 */
    private fun validRaw(): String = JSONObject()
        .put("dailyLimit", 20)
        .put("weeklyLimit", 80)
        .put("gateEnabled", true)
        .put(
            "ledger",
            JSONArray().put(
                JSONObject().put("ts", now).put("action", "image_generation").put("units", 4).put("note", "旧账"),
            ),
        )
        .put(
            "reservations",
            JSONArray().put(
                JSONObject().put("requestId", "res-1").put("action", "image_generation")
                    .put("units", 4).put("note", "未决").put("ts", now),
            ),
        )
        .put(
            "settled",
            JSONArray().put(
                JSONObject().put("requestId", "set-1").put("action", "vision_describe")
                    .put("units", 1).put("ts", now).put("outcome", "committed"),
            ),
        )
        .put(
            "committedSteps",
            JSONArray().put(
                JSONObject().put("key", "set-1:step-0").put("requestId", "set-1")
                    .put("units", 1).put("ts", now),
            ),
        )
        .toString()

    // ── ① 构造时 storage.read 抛异常：不裸抛，安全落 READ_FAILED ──────────────────

    @Test
    fun `构造时read抛异常_不裸抛_落READ_FAILED且带理由`() {
        val w = weights()
        val raw = validRaw()
        val storage = FaultyReadStorage(raw).apply { failReads = true }
        val store = SpendBudgetStore(storage)

        assertEquals(SpendLoadState.READ_FAILED, store.loadState())
        assertTrue("读取失败是独立状态", store.isReadFailed())
        assertFalse("不得并进 CORRUPT", store.isCorrupt())
        assertNull(store.corruptReason())
        assertNotNull("必须带具体原因", store.readFailureReason())
        assertTrue(store.readFailureReason()!!.contains("IllegalStateException"))
        assertTrue(store.readFailureReason()!!.contains("注入：读取失败"))
        assertTrue("闸仍保持开（绝不自动关）", store.gateEnabled())
        assertEquals("构造失败不留半截账本", 0, store.rows().size + store.pendingRows().size + store.settledRows().size)
        assertEquals("不覆盖原盘", raw, storage.raw)
        assertEquals("构造阶段 0 次写盘", 0, storage.writes)

        val verdict = SpendGate.check(store, w, SpendAction.EVAL_V35, 1, now, zone)
        assertTrue("判据必须 FailClosed", verdict is SpendVerdict.FailClosed)
        assertTrue("理由区分读取失败与损坏", (verdict as SpendVerdict.FailClosed).reason.contains("读取失败"))
        assertTrue("reserve FailClosed",
            store.reserve("rf-1", SpendAction.EVAL_V35, 1, "", now, zone, w) is SpendReserveResult.FailClosed)
        assertTrue("reserveStrict FailClosed",
            store.reserveStrict("rf-2", SpendAction.EVAL_V35, 1, "", now, zone, w) is SpendReserveResult.FailClosed)
        assertTrue("commit Failed", store.commit("res-1") is SpendSettleResult.Failed)
        assertTrue("commitStep Failed", store.commitStep("set-1", "step-1", 1) is SpendSettleResult.Failed)
        assertTrue("release Failed", store.release("res-1") is SpendSettleResult.Failed)
        assertThrows(IllegalStateException::class.java) { store.record(SpendAction.EVAL_V35, 1, "拒绝记账", now) }
        assertThrows(IllegalStateException::class.java) { store.setDailyLimit(12) }
        assertThrows(IllegalStateException::class.java) { store.setWeeklyLimit(84) }
        assertThrows(IllegalStateException::class.java) { store.setGateEnabled(false) }
        assertEquals("全程 0 次写盘", 0, storage.writes)
        assertEquals("原盘一字未改", raw, storage.raw)
    }

    // ── ② 已有有效实例 reload 抛异常：保留旧内存态 + READ_FAILED fail-closed ─────────

    @Test
    fun `已有有效Store上reload读抛异常_旧内存态不空_READ_FAILED且外发提交释放拒收不写盘`() {
        val w = weights()
        val storage = FaultyReadStorage(validRaw())
        val store = SpendBudgetStore(storage)
        assertEquals(SpendLoadState.OK, store.loadState())
        assertEquals(8L, store.usedDaily(now, zone)) // ledger 4 + pending 4
        assertEquals(listOf("set-1:step-0"), store.consumedStepKeys("set-1"))
        val diskBefore = storage.raw!!
        val writesBefore = storage.writes

        storage.failReads = true
        store.load() // 不得抛异常、不得清空旧内存账

        assertEquals(SpendLoadState.READ_FAILED, store.loadState())
        assertTrue(store.isReadFailed())
        assertFalse(store.isCorrupt())
        assertEquals("旧账本行保留供审计", 1, store.rows().size)
        assertEquals("旧未决预占保留供审计", 1, store.pendingRows().size)
        assertEquals("旧已结算保留供审计", 1, store.settledRows().size)
        assertEquals(listOf("set-1:step-0"), store.consumedStepKeys("set-1"))
        assertEquals("旧用量读数不变", 8L, store.usedDaily(now, zone))
        assertEquals("旧上限不变", 20, store.dailyLimit())
        assertEquals("旧闸开关不变", true, store.gateEnabled())
        assertEquals("旧未决审计行不变", store.pendingAuditLine(), "外发花费未决预占：1 条（res-1）")

        assertTrue("判据 FailClosed",
            SpendGate.check(store, w, SpendAction.EVAL_V35, 1, now, zone) is SpendVerdict.FailClosed)
        assertTrue("reserve 拒绝",
            store.reserve("rf-new", SpendAction.EVAL_V35, 1, "", now, zone, w) is SpendReserveResult.FailClosed)
        assertTrue("reserveStrict 拒绝",
            store.reserveStrict("rf-new-s", SpendAction.EVAL_V35, 1, "", now, zone, w) is SpendReserveResult.FailClosed)
        assertTrue("旧预占 commit 也拒绝（不得改写旧账）",
            store.commit("res-1") is SpendSettleResult.Failed)
        assertTrue("commitStep 拒绝",
            store.commitStep("res-1", "step-1", 1) is SpendSettleResult.Failed)
        assertTrue("旧预占 release 也拒绝（不得改写旧账）",
            store.release("res-1") is SpendSettleResult.Failed)
        assertThrows(IllegalStateException::class.java) { store.record(SpendAction.EVAL_V35, 1, "", now) }
        assertThrows(IllegalStateException::class.java) { store.setDailyLimit(24) }
        assertThrows(IllegalStateException::class.java) { store.setGateEnabled(false) }
        assertEquals("READ_FAILED 期间 0 次写盘", writesBefore, storage.writes)
        assertEquals("原盘一字未改", diskBefore, storage.raw)

        SpendBudgetRuntime.resetForTest()
        try {
            SpendBudgetRuntime.install(store, w, now = { now }, zone = zone)
            assertEquals("装配即落 FAIL_CLOSED", SpendBudgetStatus.State.FAIL_CLOSED, SpendBudgetRuntime.status.value.state)
            assertTrue("理由写明读取失败", SpendBudgetRuntime.status.value.reason!!.contains("读取失败"))
            val verdict = SpendBudgetRuntime.guard(SpendAction.EVAL_V35, 1)
            assertTrue("guard 拒绝外发，绝非 Allow(0)", verdict is SpendVerdict.FailClosed)
            assertTrue("guard 理由写明读取失败", (verdict as SpendVerdict.FailClosed).reason.contains("读取失败"))
            assertNull("拒绝不产生预算已用尽卡", SpendBudgetRuntime.card.value)
            assertEquals("旧未决预占仍可审计", 1, SpendBudgetRuntime.pendingReservations().size)
            val old = store.pendingRows().single()
            assertTrue("record 带预占也失败，无假成功",
                SpendBudgetRuntime.record(SpendAction.IMAGE_GENERATION, "rf", reservation = old)
                    is SpendSettleResult.Failed)
            assertTrue("release 带预占也失败，无假成功",
                SpendBudgetRuntime.release(old) is SpendSettleResult.Failed)
        } finally {
            SpendBudgetRuntime.resetForTest()
        }
        assertEquals("运行时操作期间仍 0 次写盘", writesBefore, storage.writes)
        assertEquals("原盘仍一字未改", diskBefore, storage.raw)
        assertEquals("旧内存账仍完整", 8L, store.usedDaily(now, zone))
    }

    // ── ③ 三态可区分：null / 坏内容 / 读取异常 ──────────────────────────────────

    @Test
    fun `三态可区分_null首次安装_坏内容CORRUPT_读取异常READ_FAILED`() {
        val w = weights()

        val fresh = SpendBudgetStore(FaultyReadStorage(null))
        assertEquals(SpendLoadState.FIRST_INSTALL, fresh.loadState())
        assertFalse(fresh.isCorrupt())
        assertFalse(fresh.isReadFailed())
        assertNull(fresh.blockedReason())
        assertTrue("null 仍可首次安装并预占",
            fresh.reserve("first-1", SpendAction.VISION_DESCRIBE, 1, "", now, zone, w) is SpendReserveResult.Reserved)

        val dirties = listOf("", "   \t\r\n ", "{坏掉的 JSON", "{}", "{\"dailyLimit\":20,\"weeklyLimit\":80,\"gateEnabled\":true}")
        dirties.forEach { dirty ->
            val c = SpendBudgetStore(FaultyReadStorage(dirty))
            assertEquals("[$dirty] CORRUPT", SpendLoadState.CORRUPT, c.loadState())
            assertTrue(c.isCorrupt())
            assertFalse("不得混为读取失败", c.isReadFailed())
            assertNull(c.readFailureReason())
            assertNotNull(c.corruptReason())
            assertTrue(c.blockedReason()!!.contains("损坏"))
            assertTrue("判据 FailClosed",
                SpendGate.check(c, w, SpendAction.EVAL_V35, 1, now, zone) is SpendVerdict.FailClosed)
        }

        val r = SpendBudgetStore(FaultyReadStorage(validRaw()).apply { failReads = true })
        assertEquals(SpendLoadState.READ_FAILED, r.loadState())
        assertTrue(r.isReadFailed())
        assertFalse("不得混为 CORRUPT", r.isCorrupt())
        assertNull(r.corruptReason())
        assertTrue(r.blockedReason()!!.contains("读取失败"))
        assertTrue("判据 FailClosed",
            SpendGate.check(r, w, SpendAction.EVAL_V35, 1, now, zone) is SpendVerdict.FailClosed)
    }

    // ── ④ 恢复路径：再次 load 成功可回到正常 ────────────────────────────────────

    @Test
    fun `READ_FAILED后恢复_再次load成功可回到正常并允许外发`() {
        val w = weights()
        val storage = FaultyReadStorage(validRaw())
        val store = SpendBudgetStore(storage)
        val writesBefore = storage.writes

        storage.failReads = true
        store.load()
        assertEquals(SpendLoadState.READ_FAILED, store.loadState())
        SpendBudgetRuntime.resetForTest()
        try {
            SpendBudgetRuntime.install(store, w, now = { now }, zone = zone)
            assertTrue(SpendBudgetRuntime.guard(SpendAction.EVAL_V35, 1) is SpendVerdict.FailClosed)
            assertEquals(writesBefore, storage.writes)

            // 存储恢复：再次 load 成功 ⇒ 提交新解析态、清除 READ_FAILED 阻断。
            storage.failReads = false
            store.load()
            assertEquals(SpendLoadState.OK, store.loadState())
            assertFalse(store.isReadFailed())
            assertNull(store.blockedReason())
            assertEquals("读回合法账本", 8L, store.usedDaily(now, zone))

            // 1534：账本仍有未决 res-1，安装后不得再显示 ACTIVE；先进入待对账并阻断新外发。
            SpendBudgetRuntime.install(store, w, now = { now }, zone = zone)
            assertEquals(SpendBudgetStatus.State.PENDING_RECOVERY, SpendBudgetRuntime.status.value.state)
            assertTrue("待对账理由须写明未决", SpendBudgetRuntime.status.value.reason!!.contains("待对账"))
            val blocked = SpendBudgetRuntime.guard(SpendAction.EVAL_V35, 1)
            assertTrue("有未决预占时新外发须阻断", blocked is SpendVerdict.FailClosed)
            assertTrue(
                "阻断理由为未决待对账，而非读取失败",
                (blocked as SpendVerdict.FailClosed).reason.contains("待对账") &&
                    !blocked.reason.contains("读取失败"),
            )

            // 通过恢复入口补记旧未决后，未决清零、回 ACTIVE 并允许新外发。
            val recovered = SpendBudgetRuntime.recoverPending(
                "res-1", SpendPendingRecovery.RETRY_COMMIT, "恢复后补记",
            )
            assertTrue("补记旧未决须成功：$recovered", recovered is SpendSettleResult.Settled)
            assertEquals(SpendBudgetStatus.State.ACTIVE, SpendBudgetRuntime.status.value.state)
            assertFalse("旧未决已补记结清", store.pendingRows().any { it.requestId == "res-1" })

            val allowed = SpendBudgetRuntime.guard(SpendAction.VISION_DESCRIBE, 1)
            assertTrue("恢复后允许预占", allowed is SpendVerdict.Allow)
            val reservation = (allowed as SpendVerdict.Allow).reservation!!
            assertEquals("提交新预占成功",
                SpendSettleResult.Settled(w.weightOf(SpendAction.VISION_DESCRIBE)),
                SpendBudgetRuntime.record(SpendAction.VISION_DESCRIBE, "恢复后", reservation = reservation))
            // 补记旧未决 1 次 + 新预占 1 次 + 新提交 1 次。
            assertEquals("恢复期间写盘来自补记、新预占与提交（3 次）", writesBefore + 3, storage.writes)
        } finally {
            SpendBudgetRuntime.resetForTest()
        }
    }

    // ── ⑤ Error 级读取异常也不得裸逃 ────────────────────────────────────────────

    @Test
    fun `读取抛Error也不裸逃_落READ_FAILED`() {
        val storage = FaultyReadStorage(validRaw()).apply {
            failReads = true
            readError = { AssertionError("注入：存储层严重错误") }
        }
        val store = SpendBudgetStore(storage)
        assertEquals(SpendLoadState.READ_FAILED, store.loadState())
        assertTrue(store.readFailureReason()!!.contains("AssertionError"))
        assertTrue(store.readFailureReason()!!.contains("注入：存储层严重错误"))
        assertFalse(store.isCorrupt())
        assertEquals(0, storage.writes)
    }
}
