// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百二十三批 · 账本损坏 fail-closed 行为测试（非源码正则；真实解析、预占、外发链路）。
package com.example.zhengdao.baopu.spend

import java.io.File
import java.math.BigInteger
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SpendBudgetCorruptLedgerTest {

    private class MemStorage(var raw: String? = null) : SpendBudgetStorage {
        var writes = 0
        override fun read(): String? = raw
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

    /** 结构合法、三数组齐备、含一行 ledger / 一条未决预占 / 一条已结算的基线账本。 */
    private fun baseRaw(): String = JSONObject()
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
        .toString()

    private fun variant(edit: JSONObject.() -> Unit): String = JSONObject(baseRaw()).apply(edit).toString()

    private fun ledgerRow(edit: JSONObject.() -> Unit): String = variant {
        put("ledger", JSONArray().put(JSONObject().apply(edit)))
    }

    /** 脏数据矩阵：每一项都必须判 CORRUPT、不写盘、不覆盖、闸保持开且判据/预占 FailClosed。 */
    private fun dirtyMatrix(): List<Pair<String, String>> = listOf(
        "空串" to "",
        "纯空白" to "   \t\r\n  ",
        "非JSON" to "{坏掉的 JSON",
        "非对象JSON_数组" to "[]",
        "非对象JSON_数字" to "123",
        "非对象JSON_null" to "null",
        "非对象JSON_字符串" to "\"text\"",
        "缺全部三数组" to """{"dailyLimit":20,"weeklyLimit":80,"gateEnabled":true}""",
        "缺ledger数组" to variant { remove("ledger") },
        "缺reservations数组" to variant { remove("reservations") },
        "缺settled数组" to variant { remove("settled") },
        "旧717缺两数组" to """{"dailyLimit":4,"weeklyLimit":8,"ledger":[]}""",
        "ledger非数组_对象" to variant { put("ledger", JSONObject()) },
        "ledger非数组_字符串" to variant { put("ledger", "[]") },
        "reservations非数组" to variant { put("reservations", JSONObject()) },
        "settled非数组_null" to variant { put("settled", JSONObject.NULL) },
        "缺dailyLimit" to variant { remove("dailyLimit") },
        "缺weeklyLimit" to variant { remove("weeklyLimit") },
        "dailyLimit字符串" to variant { put("dailyLimit", "20") },
        "dailyLimit小数" to variant { put("dailyLimit", 20.5) },
        "dailyLimit非步进档位" to variant { put("dailyLimit", 5) },
        "dailyLimit超界" to variant { put("dailyLimit", 2147483647) },
        "gateEnabled非布尔" to variant { put("gateEnabled", "false") },
        "ledger行null" to variant { put("ledger", JSONArray().put(JSONObject.NULL)) },
        "ledger行数字" to variant { put("ledger", JSONArray().put(123)) },
        "ledger行空对象" to ledgerRow { },
        "ledger行缺ts" to ledgerRow { put("action", "image_generation").put("units", 4) },
        "ledger行缺units" to ledgerRow { put("ts", now).put("action", "image_generation") },
        "ledger行缺action" to ledgerRow { put("ts", now).put("units", 4) },
        "ledger行ts字符串" to ledgerRow { put("ts", "$now").put("action", "image_generation").put("units", 4) },
        "ledger行ts零" to ledgerRow { put("ts", 0).put("action", "image_generation").put("units", 4) },
        "ledger行ts负数" to ledgerRow { put("ts", -1).put("action", "image_generation").put("units", 4) },
        "ledger行ts超界" to ledgerRow { put("ts", BigInteger("999999999999999999999")).put("action", "image_generation").put("units", 4) },
        "ledger行units字符串" to ledgerRow { put("ts", now).put("action", "image_generation").put("units", "4") },
        "ledger行units零" to ledgerRow { put("ts", now).put("action", "image_generation").put("units", 0) },
        "ledger行units负数" to ledgerRow { put("ts", now).put("action", "image_generation").put("units", -4) },
        "ledger行units小数" to ledgerRow { put("ts", now).put("action", "image_generation").put("units", 4.5) },
        "ledger行units等于Int最大值" to ledgerRow { put("ts", now).put("action", "image_generation").put("units", Int.MAX_VALUE) },
        "ledger行units超单行上界" to ledgerRow { put("ts", now).put("action", "image_generation").put("units", 1_000_001) },
        "ledger行units天文数字字符串" to ledgerRow { put("ts", now).put("action", "image_generation").put("units", "99999999999999999999999999") },
        "ledger行units天文数字数值" to ledgerRow { put("ts", now).put("action", "image_generation").put("units", BigInteger("99999999999999999999999999")) },
        "ledger行action未知" to ledgerRow { put("ts", now).put("action", "unknown_action").put("units", 4) },
        "ledger行action数字" to ledgerRow { put("ts", now).put("action", 4).put("units", 4) },
        "ledger行action空白" to ledgerRow { put("ts", now).put("action", "  ").put("units", 4) },
        "ledger行note数字" to ledgerRow { put("ts", now).put("action", "image_generation").put("units", 4).put("note", 123) },
        "reservations行非对象" to variant { put("reservations", JSONArray().put("bad")) },
        "reservations行缺requestId" to variant {
            put("reservations", JSONArray().put(JSONObject().put("action", "image_generation").put("units", 4).put("ts", now)))
        },
        "reservations行requestId空白" to variant {
            put("reservations", JSONArray().put(JSONObject().put("requestId", "  ").put("action", "image_generation").put("units", 4).put("ts", now)))
        },
        "reservations行缺ts" to variant {
            put("reservations", JSONArray().put(JSONObject().put("requestId", "r").put("action", "image_generation").put("units", 4)))
        },
        "reservations行单位超界" to variant {
            put("reservations", JSONArray().put(JSONObject().put("requestId", "r").put("action", "image_generation").put("units", Int.MAX_VALUE).put("ts", now)))
        },
        "reservations重复requestId" to variant {
            put(
                "reservations",
                JSONArray()
                    .put(JSONObject().put("requestId", "dup").put("action", "image_generation").put("units", 4).put("ts", now))
                    .put(JSONObject().put("requestId", "dup").put("action", "image_generation").put("units", 4).put("ts", now)),
            )
        },
        "settled行非对象" to variant { put("settled", JSONArray().put(7)) },
        "settled行缺outcome" to variant {
            put("settled", JSONArray().put(JSONObject().put("requestId", "s").put("action", "vision_describe").put("units", 1).put("ts", now)))
        },
        "settled行outcome非法" to variant {
            put("settled", JSONArray().put(JSONObject().put("requestId", "s").put("action", "vision_describe").put("units", 1).put("ts", now).put("outcome", "unknown")))
        },
        "settled行requestId空白" to variant {
            put("settled", JSONArray().put(JSONObject().put("requestId", "").put("action", "vision_describe").put("units", 1).put("ts", now).put("outcome", "committed")))
        },
        "settled行units零" to variant {
            put("settled", JSONArray().put(JSONObject().put("requestId", "s").put("action", "vision_describe").put("units", 0).put("ts", now).put("outcome", "committed")))
        },
        "settled重复requestId" to variant {
            put(
                "settled",
                JSONArray()
                    .put(JSONObject().put("requestId", "dup").put("action", "vision_describe").put("units", 1).put("ts", now).put("outcome", "committed"))
                    .put(JSONObject().put("requestId", "dup").put("action", "vision_describe").put("units", 1).put("ts", now).put("outcome", "released")),
            )
        },
        "同id既未决又已结算" to variant {
            put("reservations", JSONArray().put(JSONObject().put("requestId", "set-1").put("action", "image_generation").put("units", 4).put("ts", now)))
        },
    )

    @Test
    fun `脏数据矩阵_全部CORRUPT_不写盘不覆盖不清账且外发被拒`() {
        val w = weights()
        val matrix = dirtyMatrix()
        assertTrue("脏数据矩阵须覆盖多类", matrix.size >= 40)
        matrix.forEach { (name, dirty) ->
            val storage = MemStorage(dirty)
            val writesBefore = storage.writes
            val store = SpendBudgetStore(storage)
            assertTrue("[$name] 必须判 CORRUPT", store.isCorrupt())
            assertTrue("[$name] 损坏时闸仍保持开（绝不自动关）", store.gateEnabled())
            assertEquals("[$name] 损坏时行/预占/结算表全空（不留半截解析结果）", 0, store.rows().size + store.pendingRows().size + store.settledRows().size)
            assertEquals("[$name] 不得覆盖原文件", dirty, storage.raw)
            assertEquals("[$name] 读盘阶段 0 次写盘", writesBefore, storage.writes)
            assertTrue("[$name] 判据必须 FailClosed", SpendGate.check(store, w, SpendAction.EVAL_V35, 1, now, zone) is SpendVerdict.FailClosed)
            assertTrue("[$name] reserve 必须 FailClosed",
                store.reserve("probe-$name", SpendAction.EVAL_V35, 1, "", now, zone, w) is SpendReserveResult.FailClosed)
            assertThrows("[$name] 改上限也必须拒收（不得覆盖）", IllegalStateException::class.java) {
                store.setDailyLimit(12)
            }
            assertEquals("[$name] 全程 0 次写盘", writesBefore, storage.writes)
            assertEquals("[$name] 原盘一字未改", dirty, storage.raw)
        }
    }

    @Test
    fun `首次安装_仅存储null才算_空串空白皆损坏`() {
        val w = weights()
        val missing = MemStorage(null)
        val fresh = SpendBudgetStore(missing)
        assertFalse("键/文件不存在才算首次安装", fresh.isCorrupt())
        assertTrue("首次安装可正常预占",
            fresh.reserve("first-1", SpendAction.VISION_DESCRIBE, 1, "首次", now, zone, w) is SpendReserveResult.Reserved)
        val saved = missing.raw!!

        for (dirty in listOf("", "   \n\t ", "{}")) {
            val storage = MemStorage(dirty)
            val store = SpendBudgetStore(storage)
            assertTrue("读到 [$dirty] 必须 CORRUPT", store.isCorrupt())
            assertEquals("不自动写回覆盖", dirty, storage.raw)
            assertEquals("0 次写盘", 0, storage.writes)
        }

        val back = MemStorage(null)
        val reset = SpendBudgetStore(back)
        assertFalse("显式清掉存储值后允许重新安装", reset.isCorrupt())
        assertTrue("安装的账本不是上次那份", reset.rows().isEmpty())
        assertTrue("原账本不因损坏而清零（仍在 saved 中）", saved.contains("first-1"))
    }

    @Test
    fun `合法旧账本_三数组齐备无新字段_读取与reserve_commit_release正常`() {
        val w = weights()
        val legacy = JSONObject(baseRaw()).apply { remove("gateEnabled") }.toString()
        val storage = MemStorage(legacy)
        val store = SpendBudgetStore(storage)
        assertFalse("合法旧账本不判损坏", store.isCorrupt())
        assertTrue("旧账本缺 gateEnabled 仍默认开", store.gateEnabled())
        assertEquals("旧账本一行 usage 保留", 1, store.rows().size)
        assertEquals("旧账本未决预占保留", 1, store.pendingRows().size)
        assertEquals("旧账本已结算保留", 1, store.settledRows().size)
        assertEquals("用法 Long 累计 ledger 4 + pending 4", 8L, store.usedDaily(now, zone))
        assertEquals("提交旧未决预占", SpendSettleResult.Settled(4), store.commit("res-1"))
        assertEquals("提交后仍 8（预占转为账本行，不重复计）", 8L, store.usedDaily(now, zone))
        assertEquals("账本 2 行", 2, store.rows().size)
        assertTrue("旧预占已结算", store.pendingRows().isEmpty())

        val next = store.reserve("new-1", SpendAction.VISION_DESCRIBE, 1, "新预占", now, zone, w)
        assertTrue("新预占正常", next is SpendReserveResult.Reserved)
        assertEquals("未决预占计入今日 8+1", 9L, store.usedDaily(now, zone))
        assertEquals("release 成功", SpendSettleResult.Settled(w.weightOf(SpendAction.VISION_DESCRIBE)), store.release("new-1"))
        assertEquals("释放后回到 8", 8L, store.usedDaily(now, zone))
        assertFalse("重读合法落盘仍不损坏", SpendBudgetStore(storage).isCorrupt())
    }

    @Test
    fun `损坏后_自动清零或覆盖原文件_运行时guard拒绝外发`() {
        val w = weights()
        val storage = MemStorage()
        val good = SpendBudgetStore(storage)
        good.record(SpendAction.IMAGE_GENERATION, 4, "原账不能丢", now)
        val saved = storage.raw!!
        val writesBefore = storage.writes

        // 结构合法但缺必需数组：旧实现会当首次安装把历史用量归零。
        storage.raw = """{"dailyLimit":20,"weeklyLimit":80,"gateEnabled":true}"""
        val broken = SpendBudgetStore(storage)
        assertTrue(broken.isCorrupt())
        SpendBudgetRuntime.resetForTest()
        try {
            SpendBudgetRuntime.install(broken, w, now = { now }, zone = zone)
            val verdict = SpendBudgetRuntime.guard(SpendAction.IMAGE_GENERATION, 1)
            assertTrue("guard 拒绝外发，绝非 Allow(0)", verdict is SpendVerdict.FailClosed)
            assertTrue("拒绝理由写明账本损坏", (verdict as SpendVerdict.FailClosed).reason.contains("损坏"))
            assertEquals("运行时状态切到 FAIL_CLOSED",
                SpendBudgetStatus.State.FAIL_CLOSED, SpendBudgetRuntime.status.value.state)
        } finally {
            SpendBudgetRuntime.resetForTest()
        }
        assertEquals("损坏期间 0 次写盘", writesBefore, storage.writes)
        assertEquals("原坏盘一字未改", """{"dailyLimit":20,"weeklyLimit":80,"gateEnabled":true}""", storage.raw)
        assertTrue("历史原账本快照仍含原账（未清账）", saved.contains("原账不能丢"))
    }

    @Test
    fun `Int溢出场景_2147483647加4不得放行_Long累计超界仍被拦`() {
        val w = weights()
        // ① 2147483647 单行直接判损坏，绝不能当合法用量读入后与估算做 Int 加法。
        val hugeRow = ledgerRow { put("ts", now).put("action", "image_generation").put("units", Int.MAX_VALUE) }
        val corruptStore = SpendBudgetStore(MemStorage(hugeRow))
        assertTrue("units=2147483647 判 CORRUPT", corruptStore.isCorrupt())
        assertTrue("损坏账本判据 FailClosed（不是溢出变负后 Allow）",
            SpendGate.check(corruptStore, w, SpendAction.IMAGE_GENERATION, 1, now, zone) is SpendVerdict.FailClosed)

        // ② 3000 行 × 1_000_000 = 3_000_000_000 > Int.MAX_VALUE：Long 累计仍为正数并拦下。
        val rows = JSONArray()
        repeat(3_000) {
            rows.put(JSONObject().put("ts", now).put("action", "image_generation").put("units", 1_000_000).put("note", "合法大批"))
        }
        val bigRaw = JSONObject(baseRaw()).put("reservations", JSONArray()).put("ledger", rows).toString()
        val bigStorage = MemStorage(bigRaw)
        val big = SpendBudgetStore(bigStorage)
        assertFalse("每行都在上界内 ⇒ 结构合法", big.isCorrupt())
        val expected = 3_000_000_000L
        assertTrue("Long 累计不回绕为负", big.usedDaily(now, zone) == expected)
        assertEquals("重复读仍是 Long 正数", expected, big.usedWeekly(now, zone))
        val blocked = SpendGate.check(big, w, SpendAction.IMAGE_GENERATION, 1, now, zone)
        assertTrue("超过日/周上限必须 Blocked，绝不放行", blocked is SpendVerdict.Blocked)
        assertEquals("卡上今日已用是 Long 真值", expected, (blocked as SpendVerdict.Blocked).card.dailyUsed)
        assertEquals("卡上本周已用是 Long 真值", expected, blocked.card.weeklyUsed)
        assertEquals("大账本不被改写", 0, bigStorage.writes)

        // ③ 调用方传入超大 count：估算乘法/上界检查拒绝，0 写盘、0 预占。
        val fresh = MemStorage()
        val guard = SpendBudgetStore(fresh)
        val overflowCount = guard.reserve("overflow-1", SpendAction.IMAGE_GENERATION, Int.MAX_VALUE, "", now, zone, w)
        assertTrue("count=Int.MAX_VALUE 必须 FailClosed", overflowCount is SpendReserveResult.FailClosed)
        val overBound = guard.reserve("overbound-1", SpendAction.IMAGE_GENERATION, 1_000_000, "", now, zone, w)
        assertTrue("估算超单行上界必须 FailClosed", overBound is SpendReserveResult.FailClosed)
        assertEquals("被拒的预占 0 写盘", 0, fresh.writes)
        assertTrue("被拒的预占不留在内存", guard.pendingRows().isEmpty())
    }
}
