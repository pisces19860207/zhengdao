// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百一十七批 · 外发花费预算（日/周两档，抽象「单位」记账；零 Android、JVM 直测）。
// 第一千五百批 · 原子预占与 fail-closed：预占（检查＋预留＋先落盘）与提交/释放同锁、按 requestId 幂等。
// 第一千五百二十三批 · 账本损坏 fail-closed 收口：仅「存储值不存在（null）」算首次安装；
//   空串/空白/非 JSON/缺必需数组或字段/坏行/越界大数一律 CORRUPT，不重置、不跳行、不清账、不覆盖；
//   日/周累计、估算与预算比较全部 Long，累加以 Math.addExact 防溢出。
// 第一千五百三十批 · 存储读取异常独立 READ_FAILED：先读并解析成功再提交内存，读/解析失败都不清空已有有效内存账；
//   读取抛异常既不裸逃也不并进首次安装/CORRUPT，READ_FAILED 与 CORRUPT 同样 fail-closed 且拒绝覆盖原盘。
//
// 分工（派工单 §三）：630 管「装多少工具进上下文」，本文件管「一次动作花多少」。
// 口径：
//   ① 上限是「日/周两档」的整数单位，调的是上限，不动记账（账本一行业不删不改）；
//   ② 每次外发前经 [SpendGate] / [SpendBudgetStore.reserve]：超限 ⇒ 拦下并带一张
//      [SpendExhaustedCard]（本周用量＋本轮预计），**不静默降级、不自动续**；
//   ③ 闸默认开，只允许用户显式关闭；配置读坏也回到「开」（绝不自动关），
//      但账本损坏时 [SpendVerdict.FailClosed] 拒绝外发，绝不覆盖损坏数据或清空账本。
package com.example.zhengdao.baopu.spend

import com.example.zhengdao.baopu.science.math.MathPolicy
import java.math.BigDecimal
import java.math.BigInteger
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.floor
import org.json.JSONArray
import org.json.JSONObject

/** 上限档位（日 ≤ 周，两档各自独立判定；超哪档都没收据，只记在卡里；一律 4 步进）。 */
internal object SpendLimits {
    const val MIN_DAILY = 4
    const val MAX_DAILY = 100
    const val STEP_DAILY = 4
    const val DEFAULT_DAILY = 20

    const val MIN_WEEKLY = 4
    const val MAX_WEEKLY = 400
    const val STEP_WEEKLY = 4
    const val DEFAULT_WEEKLY = 80

    fun clampDaily(raw: Int): Int = snap(raw, MIN_DAILY, MAX_DAILY, STEP_DAILY)

    fun clampWeekly(raw: Int): Int = snap(raw, MIN_WEEKLY, MAX_WEEKLY, STEP_WEEKLY)

    /** 先夹到上下界，再吸附到「MIN + k * STEP」合法档位（1500：setDailyLimit(5) 不能绕过 UI 步进）。 */
    private fun snap(raw: Int, min: Int, max: Int, step: Int): Int {
        val clamped = MathPolicy.clampInt(raw, min, max)
        val maxSteps = (max - min) / step
        val steps = ((clamped - min + step / 2) / step).coerceIn(0, maxSteps)
        return MathPolicy.clampInt(min + steps * step, min, max)
    }
}

/** 账本字段严格校验口径（1523）：不静默补默认、不跳行、不截断大数。 */
private object SpendLedgerRules {
    /** 单行 units 与单次估算的上界；远大于合法账单（4/1/2 × 张数），但把 Int 溢出值挡在门外。 */
    const val MAX_UNITS = 1_000_000

    /** 9999-12-31T23:59:59.999Z 的 epoch ms，拒绝 0/负数/天文数字时间戳。 */
    const val MAX_TS_MS = 253_402_300_799_999L

    const val MAX_NOTE_LEN = 1024
    const val MAX_REQUEST_ID_LEN = 256
    const val MAX_COMMIT_KEY_LEN = 1024

    /** JSON 整数必须精确（拒绝字符串、布尔、小数、超过 2^53 的浮点），并落在 [min, max]。 */
    fun exactLong(o: JSONObject, key: String, min: Long, max: Long): Long {
        if (!o.has(key)) throw IllegalArgumentException("账本缺字段：$key")
        val value = o.get(key)
        if (value is Boolean || value !is Number) throw IllegalArgumentException("账本字段 $key 不是数字")
        val n = when (value) {
            is Int, is Long, is Short, is Byte -> value.toLong()
            is BigInteger -> value.longValueExact()
            is BigDecimal -> value.longValueExact()
            is Double, is Float -> {
                val d = value.toDouble()
                if (!d.isFinite() || d != floor(d) || abs(d) > 9_007_199_254_740_992.0) {
                    throw IllegalArgumentException("账本字段 $key 不是精确整数")
                }
                d.toLong()
            }
            else -> throw IllegalArgumentException("账本字段 $key 不是合法数字")
        }
        if (n < min || n > max) throw IllegalArgumentException("账本字段 $key 越界：$n")
        return n
    }

    fun exactString(o: JSONObject, key: String, maxLen: Int, allowBlank: Boolean = false): String {
        if (!o.has(key)) throw IllegalArgumentException("账本缺字段：$key")
        val value = o.get(key)
        if (value !is String) throw IllegalArgumentException("账本字段 $key 不是字符串")
        if (!allowBlank && value.isBlank()) throw IllegalArgumentException("账本字段 $key 为空")
        if (value.length > maxLen) throw IllegalArgumentException("账本字段 $key 过长")
        return value
    }

    fun exactAction(o: JSONObject): SpendAction {
        val key = exactString(o, "action", 64)
        return SpendAction.entries.firstOrNull { it.key == key }
            ?: throw IllegalArgumentException("账本 action 非法：$key")
    }

    fun exactTs(o: JSONObject): Long = exactLong(o, "ts", 1L, MAX_TS_MS)

    fun exactUnits(o: JSONObject): Int = exactLong(o, "units", 1L, MAX_UNITS.toLong()).toInt()

    fun exactNote(o: JSONObject): String =
        if (o.has("note")) exactString(o, "note", MAX_NOTE_LEN, allowBlank = true) else ""

    fun exactArray(root: JSONObject, key: String): JSONArray {
        if (!root.has(key)) throw IllegalArgumentException("外发账本缺必需数组：$key")
        return root.getJSONArray(key)
    }

    fun exactObject(array: JSONArray, index: Int, where: String): JSONObject =
        array.get(index) as? JSONObject ?: throw IllegalArgumentException("$where[$index] 不是对象")
}

/** 预算账本的一行 usage（时间＋动作名＋单位数＋备注；不存提示词/图片等私密内容）。 */
internal data class SpendUsageRow(
    val ts: Long,
    val action: SpendAction,
    val units: Int,
    val note: String,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("ts", ts)
        .put("action", action.key)
        .put("units", units)
        .put("note", note)

    companion object {
        /** 严格解析：缺字段/类型错/越界/未知 action 一律抛异常，绝不静默补默认或返回 null。 */
        fun fromJson(o: JSONObject): SpendUsageRow = SpendUsageRow(
            ts = SpendLedgerRules.exactTs(o),
            action = SpendLedgerRules.exactAction(o),
            units = SpendLedgerRules.exactUnits(o),
            note = SpendLedgerRules.exactNote(o),
        )
    }
}

/**
 * 一条未决预占（写盘在前，发送在后；重启后仍在，且计入日/周已用，防止超额）。
 * @param requestId 调用方幂等键；重复 reserve 返回同一条，不重复扣。
 */
internal data class SpendReservation(
    val requestId: String,
    val action: SpendAction,
    val units: Int,
    val note: String,
    val ts: Long,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("requestId", requestId)
        .put("action", action.key)
        .put("units", units)
        .put("note", note)
        .put("ts", ts)

    companion object {
        fun fromJson(o: JSONObject): SpendReservation = SpendReservation(
            requestId = SpendLedgerRules.exactString(o, "requestId", SpendLedgerRules.MAX_REQUEST_ID_LEN),
            action = SpendLedgerRules.exactAction(o),
            units = SpendLedgerRules.exactUnits(o),
            note = SpendLedgerRules.exactNote(o),
            ts = SpendLedgerRules.exactTs(o),
        )
    }
}

/** 已结算请求（幂等缓存；commit/release 重复调用不重复扣或退）。 */
internal data class SpendSettlement(
    val requestId: String,
    val action: SpendAction,
    val units: Int,
    val ts: Long,
    val outcome: String,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("requestId", requestId)
        .put("action", action.key)
        .put("units", units)
        .put("ts", ts)
        .put("outcome", outcome)

    companion object {
        const val COMMITTED = "committed"
        const val RELEASED = "released"

        fun fromJson(o: JSONObject): SpendSettlement {
            val outcome = SpendLedgerRules.exactString(o, "outcome", 32)
            if (outcome != COMMITTED && outcome != RELEASED) {
                throw IllegalArgumentException("账本 outcome 非法：$outcome")
            }
            return SpendSettlement(
                requestId = SpendLedgerRules.exactString(o, "requestId", SpendLedgerRules.MAX_REQUEST_ID_LEN),
                action = SpendLedgerRules.exactAction(o),
                units = SpendLedgerRules.exactUnits(o),
                ts = SpendLedgerRules.exactTs(o),
                outcome = outcome,
            )
        }
    }
}

/**
 * 已消费的子操作键（requestId + 稳定 stepKey；1526）。
 * 同一 requestId 下的每张图/每次描述/每例评测各有自己的键，重复提交不会重复扣剩余预占。
 */
internal data class SpendCommitStep(
    val key: String,
    val requestId: String,
    val units: Int,
    val ts: Long,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("key", key)
        .put("requestId", requestId)
        .put("units", units)
        .put("ts", ts)

    companion object {
        fun of(requestId: String, stepKey: String, units: Int, ts: Long): SpendCommitStep =
            SpendCommitStep("$requestId:$stepKey", requestId, units, ts)

        fun fromJson(o: JSONObject): SpendCommitStep {
            val key = SpendLedgerRules.exactString(o, "key", SpendLedgerRules.MAX_COMMIT_KEY_LEN)
            val requestId = SpendLedgerRules.exactString(
                o, "requestId", SpendLedgerRules.MAX_REQUEST_ID_LEN,
            )
            val units = SpendLedgerRules.exactUnits(o)
            val ts = SpendLedgerRules.exactTs(o)
            require(key.length > requestId.length + 1 && key.startsWith("$requestId:")) {
                "账本 committedSteps key 与 requestId 不符"
            }
            return SpendCommitStep(key, requestId, units, ts)
        }
    }
}

/**
 * 未决预占的恢复审计记录（1534）：补记/释放都要留下去向与对账依据，重启仍可查。
 * 账本 `recoveries` 为可选数组（旧账本无此键合法，与 1526 的 committedSteps 同口径）。
 */
internal data class SpendRecoveryRecord(
    val requestId: String,
    val recovery: SpendPendingRecovery,
    val note: String,
    val ts: Long,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("requestId", requestId)
        .put("decision", recovery.name)
        .put("note", note)
        .put("ts", ts)

    companion object {
        fun fromJson(o: JSONObject): SpendRecoveryRecord {
            val requestId = SpendLedgerRules.exactString(o, "requestId", SpendLedgerRules.MAX_REQUEST_ID_LEN)
            val decision = SpendLedgerRules.exactString(o, "decision", 32)
            val recovery = SpendPendingRecovery.entries.firstOrNull { it.name == decision }
                ?: throw IllegalArgumentException("账本 recovery 决策非法：$decision")
            val note = SpendLedgerRules.exactString(
                o, "note", SpendLedgerRules.MAX_NOTE_LEN,
                allowBlank = recovery == SpendPendingRecovery.RETRY_COMMIT,
            )
            val ts = SpendLedgerRules.exactTs(o)
            return SpendRecoveryRecord(requestId, recovery, note, ts)
        }
    }
}

/** 预算账本的落盘口（生产走 SharedPreferences 同步写，单测走内存夹具；整份 JSON 读/写）。 */
internal interface SpendBudgetStorage {
    fun read(): String?
    fun write(json: String)
}

/** 日 / 周窗口（本地时区自然日；周从周一 00:00 起）。纯函数。 */
internal object SpendWindows {
    fun dayStartMs(nowMs: Long, zone: ZoneId): Long =
        Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()

    fun weekStartMs(nowMs: Long, zone: ZoneId): Long {
        val date = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val daysFromMonday = (date.dayOfWeek.value - DayOfWeek.MONDAY.value).toLong()
        return date.minusDays(daysFromMonday).atStartOfDay(zone).toInstant().toEpochMilli()
    }

    fun inRange(ts: Long, startMs: Long, nowMs: Long): Boolean = ts in startMs..nowMs
}

/** [SpendBudgetStore.reserve] 的结果；所有分支都不允许「检查过但没落盘就放行」。 */
internal sealed interface SpendReserveResult {
    data class Reserved(val reservation: SpendReservation) : SpendReserveResult
    /** 同一 requestId 已预占但未结算：严格入口返回它，禁止第二次外部请求。 */
    data class AlreadyReserved(val reservation: SpendReservation) : SpendReserveResult
    data class AlreadySettled(val settlement: SpendSettlement) : SpendReserveResult
    data class Blocked(val card: SpendExhaustedCard, val estimate: Long) : SpendReserveResult
    data class FailClosed(val reason: String) : SpendReserveResult
}

/** [SpendBudgetStore.commit] / [commitStep] / [release] 的结果（幂等）。 */
internal sealed interface SpendSettleResult {
    data class Settled(val units: Int) : SpendSettleResult
    data class AlreadySettled(val settlement: SpendSettlement) : SpendSettleResult
    /** 同一 requestId + stepKey 已消费：重试不重复扣剩余预占。 */
    data class AlreadyCommittedStep(val key: String, val units: Int) : SpendSettleResult
    data class Unknown(val requestId: String) : SpendSettleResult
    data class Failed(val reason: String) : SpendSettleResult
}

/** 账本读取三态＋成功态（1530）：null 首次安装 / 读到内容但解析失败 CORRUPT / 读取本身抛异常 READ_FAILED。 */
internal enum class SpendLoadState { FIRST_INSTALL, OK, CORRUPT, READ_FAILED }

/**
 * 外发花费账本（进程级一份；上限、账本、未决预占与幂等结算表同一份 JSON）。
 *
 * 单测与 UI 都拿同一实例：拨盘改了上限，下一次判据立刻按新上限判，不用重启。
 * 1500：预占/提交/释放都在同一把 @Synchronized 锁内，先落盘再返回；写盘失败整体回滚。
 * 1523：[storage.read()] 返回 null 才是首次安装；空串/空白/坏结构一律 CORRUPT 且不覆盖原盘。
 * 1530：读取抛异常进 READ_FAILED（带原因、不裸逃）；load 先读+解析成功再提交内存，失败保留旧有效内存账并 fail-closed。
 */
internal class SpendBudgetStore(
    private val storage: SpendBudgetStorage,
    private val log: (String) -> Unit = {},
) {
    private var dailyLimit: Int = SpendLimits.DEFAULT_DAILY
    private var weeklyLimit: Int = SpendLimits.DEFAULT_WEEKLY
    private var gateEnabled: Boolean = true
    private val ledger = ArrayList<SpendUsageRow>()
    private val pending = LinkedHashMap<String, SpendReservation>()
    private val settled = LinkedHashMap<String, SpendSettlement>()
    private val consumedSteps = LinkedHashMap<String, SpendCommitStep>()
    private var loadState: SpendLoadState = SpendLoadState.FIRST_INSTALL
    private var readFailureReason: String? = null
    private val recoveries = LinkedHashMap<String, SpendRecoveryRecord>()

    init {
        load()
    }

    /**
     * 事务化读盘：先读+全量解析成功，再提交到内存；读/解析失败都绝不先清空已有有效内存账。
     * 仅 [storage.read] 返回 null 才是首次安装；读到内容但解析失败为 CORRUPT；读取本身抛异常为 READ_FAILED。
     */
    @Synchronized
    fun load() {
        val raw: String? = try {
            storage.read()
        } catch (t: Throwable) {
            val detail = "${t.javaClass.simpleName}${t.message?.let { ": $it" } ?: ""}"
            loadState = SpendLoadState.READ_FAILED
            readFailureReason = detail
            log("外发花费账本读取失败，已拒绝外发与覆盖（保留旧内存账供审计）：$detail")
            return
        }
        if (raw == null) {
            commitParsed(
                ParsedLedger(
                    SpendLimits.DEFAULT_DAILY, SpendLimits.DEFAULT_WEEKLY, true,
                    emptyList(), emptyMap(), emptyMap(), emptyMap(), emptyMap(),
                ),
            )
            loadState = SpendLoadState.FIRST_INSTALL
            readFailureReason = null
            return
        }
        val parsed = try {
            parse(raw)
        } catch (t: Throwable) {
            loadState = SpendLoadState.CORRUPT
            readFailureReason = null
            log("外发花费账本损坏，已拒绝外发与覆盖（保留旧内存账供审计）：${t.javaClass.simpleName}")
            return
        }
        commitParsed(parsed)
        loadState = SpendLoadState.OK
        readFailureReason = null
    }

    /** 仅在整个账本读+解析成功后调用；失败路径绝不触碰内存账。 */
    private fun commitParsed(parsed: ParsedLedger) {
        dailyLimit = parsed.dailyLimit
        weeklyLimit = parsed.weeklyLimit
        gateEnabled = parsed.gateEnabled
        ledger.clear()
        ledger.addAll(parsed.ledger)
        pending.clear()
        pending.putAll(parsed.pending)
        settled.clear()
        settled.putAll(parsed.settled)
        consumedSteps.clear()
        consumedSteps.putAll(parsed.consumedSteps)
        recoveries.clear()
        recoveries.putAll(parsed.recoveries)
        trimSettledLocked()
        trimCommittedLocked()
    }

    private data class ParsedLedger(
        val dailyLimit: Int,
        val weeklyLimit: Int,
        val gateEnabled: Boolean,
        val ledger: List<SpendUsageRow>,
        val pending: Map<String, SpendReservation>,
        val settled: Map<String, SpendSettlement>,
        val consumedSteps: Map<String, SpendCommitStep>,
        val recoveries: Map<String, SpendRecoveryRecord>,
    )

    /** 严格解析：先全量解析到局部对象，全部通过才提交到内存；任一坏处即抛异常触发 CORRUPT。 */
    private fun parse(raw: String): ParsedLedger {
        val root = JSONObject(raw)
        val daily = SpendLedgerRules.exactLong(root, "dailyLimit", 1L, Int.MAX_VALUE.toLong()).toInt()
        val weekly = SpendLedgerRules.exactLong(root, "weeklyLimit", 1L, Int.MAX_VALUE.toLong()).toInt()
        require(daily == SpendLimits.clampDaily(daily)) { "账本 dailyLimit 不在合法 4 步进档位：$daily" }
        require(weekly == SpendLimits.clampWeekly(weekly)) { "账本 weeklyLimit 不在合法 4 步进档位：$weekly" }
        val gate = if (root.has("gateEnabled")) {
            root.get("gateEnabled") as? Boolean ?: throw IllegalArgumentException("账本 gateEnabled 不是布尔")
        } else true

        val rows = SpendLedgerRules.exactArray(root, "ledger")
        val parsedLedger = ArrayList<SpendUsageRow>(rows.length())
        for (i in 0 until rows.length()) {
            parsedLedger.add(SpendUsageRow.fromJson(SpendLedgerRules.exactObject(rows, i, "ledger")))
        }
        val pendingRows = SpendLedgerRules.exactArray(root, "reservations")
        val parsedPending = LinkedHashMap<String, SpendReservation>()
        for (i in 0 until pendingRows.length()) {
            val r = SpendReservation.fromJson(SpendLedgerRules.exactObject(pendingRows, i, "reservations"))
            require(!parsedPending.containsKey(r.requestId)) { "账本 reservations 重复 requestId：${r.requestId}" }
            parsedPending[r.requestId] = r
        }
        val settledRows = SpendLedgerRules.exactArray(root, "settled")
        val parsedSettled = LinkedHashMap<String, SpendSettlement>()
        for (i in 0 until settledRows.length()) {
            val s = SpendSettlement.fromJson(SpendLedgerRules.exactObject(settledRows, i, "settled"))
            require(!parsedSettled.containsKey(s.requestId)) { "账本 settled 重复 requestId：${s.requestId}" }
            parsedSettled[s.requestId] = s
        }
        // 一致性：同一 requestId 不能既未决又已结算（否则重放语义自相矛盾）。
        for (id in parsedPending.keys) {
            require(!parsedSettled.containsKey(id)) { "账本 requestId 同时未决与已结算：$id" }
        }
        val parsedSteps = parseCommittedSteps(root)
        val parsedRecoveries = parseRecoveries(root, parsedPending, parsedSettled)
        return ParsedLedger(daily, weekly, gate, parsedLedger, parsedPending, parsedSettled, parsedSteps, parsedRecoveries)
    }

    /** recoveries 为 1534 新增：旧账本无此键合法；有则逐行严格校验，坏行直接 CORRUPT。 */
    private fun parseRecoveries(
        root: JSONObject,
        pending: Map<String, SpendReservation>,
        settled: Map<String, SpendSettlement>,
    ): Map<String, SpendRecoveryRecord> {
        if (!root.has("recoveries")) return emptyMap()
        val rows = SpendLedgerRules.exactArray(root, "recoveries")
        val parsed = LinkedHashMap<String, SpendRecoveryRecord>()
        for (i in 0 until rows.length()) {
            val rec = SpendRecoveryRecord.fromJson(SpendLedgerRules.exactObject(rows, i, "recoveries"))
            require(!parsed.containsKey(rec.requestId)) { "账本 recoveries 重复 requestId：${rec.requestId}" }
            require(!pending.containsKey(rec.requestId)) { "账本 requestId 既有恢复记录又未决：${rec.requestId}" }
            val outcome = settled[rec.requestId]?.outcome
            val expected = if (rec.recovery == SpendPendingRecovery.RETRY_COMMIT) {
                SpendSettlement.COMMITTED
            } else {
                SpendSettlement.RELEASED
            }
            require(outcome == null || outcome == expected) { "账本恢复记录与结算不一致：${rec.requestId}" }
            parsed[rec.requestId] = rec
        }
        return parsed
    }

    /** committedSteps 为 1526 新增：旧账本无此键合法；有则必须全量严格通过，坏行直接 CORRUPT。 */
    private fun parseCommittedSteps(root: JSONObject): Map<String, SpendCommitStep> {
        if (!root.has("committedSteps")) return emptyMap()
        val rows = SpendLedgerRules.exactArray(root, "committedSteps")
        val parsed = LinkedHashMap<String, SpendCommitStep>()
        for (i in 0 until rows.length()) {
            val step = SpendCommitStep.fromJson(SpendLedgerRules.exactObject(rows, i, "committedSteps"))
            require(!parsed.containsKey(step.key)) { "账本 committedSteps 重复 key：${step.key}" }
            parsed[step.key] = step
        }
        return parsed
    }

    /** 幂等缓存有界，防止长期运行 JSON 无限增长。 */
    private fun trimSettledLocked() {
        while (settled.size > MAX_SETTLED) {
            val oldest = settled.keys.first()
            settled.remove(oldest)
        }
    }

    /** 已消费子操作键同样有界；仍活着（未决或已结算）的请求键优先保留。 */
    private fun trimCommittedLocked() {
        while (consumedSteps.size > MAX_COMMITTED_STEPS) {
            val removable = consumedSteps.values.firstOrNull { it.requestId !in pending && it.requestId !in settled }
                ?: return
            consumedSteps.remove(removable.key)
        }
    }

    private fun persist() {
        blockedReason()?.let { throw IllegalStateException(it) }
        val rows = JSONArray()
        ledger.forEach { rows.put(it.toJson()) }
        val res = JSONArray()
        pending.values.forEach { res.put(it.toJson()) }
        val done = JSONArray()
        settled.values.forEach { done.put(it.toJson()) }
        val steps = JSONArray()
        consumedSteps.values.forEach { steps.put(it.toJson()) }
        val recs = JSONArray()
        recoveries.values.forEach { recs.put(it.toJson()) }
        val root = JSONObject()
            .put("dailyLimit", dailyLimit)
            .put("weeklyLimit", weeklyLimit)
            .put("gateEnabled", gateEnabled)
            .put("ledger", rows)
            .put("reservations", res)
            .put("settled", done)
            .put("committedSteps", steps)
            .put("recoveries", recs)
        // 同步写：失败抛出，绝不在内存里先改后吞。
        storage.write(root.toString())
    }

    private data class Snapshot(
        val dailyLimit: Int,
        val weeklyLimit: Int,
        val gateEnabled: Boolean,
        val ledger: List<SpendUsageRow>,
        val pending: Map<String, SpendReservation>,
        val settled: Map<String, SpendSettlement>,
        val consumedSteps: Map<String, SpendCommitStep>,
        val recoveries: Map<String, SpendRecoveryRecord>,
    )

    private fun snapshot(): Snapshot = Snapshot(
        dailyLimit, weeklyLimit, gateEnabled,
        ledger.toList(), LinkedHashMap(pending), LinkedHashMap(settled), LinkedHashMap(consumedSteps),
        LinkedHashMap(recoveries),
    )

    private fun restore(s: Snapshot) {
        dailyLimit = s.dailyLimit
        weeklyLimit = s.weeklyLimit
        gateEnabled = s.gateEnabled
        ledger.clear()
        ledger.addAll(s.ledger)
        pending.clear()
        pending.putAll(s.pending)
        settled.clear()
        settled.putAll(s.settled)
        consumedSteps.clear()
        consumedSteps.putAll(s.consumedSteps)
        recoveries.clear()
        recoveries.putAll(s.recoveries)
    }

    /** 变更内存态后必须同步落盘；写盘失败整体回滚，保证「内存＝盘」。 */
    private fun applyAndPersist(mutate: () -> Unit) {
        val before = snapshot()
        try {
            mutate()
            persist()
        } catch (t: Throwable) {
            restore(before)
            throw t
        }
    }

    @Synchronized fun loadState(): SpendLoadState = loadState

    @Synchronized fun isCorrupt(): Boolean = loadState == SpendLoadState.CORRUPT

    @Synchronized fun isReadFailed(): Boolean = loadState == SpendLoadState.READ_FAILED

    @Synchronized fun readFailureReason(): String? = readFailureReason

    @Synchronized fun corruptReason(): String? =
        if (isCorrupt()) "外发花费账本损坏，已拒绝外发且不覆盖旧账" else null

    /** 统一阻断原因：CORRUPT / READ_FAILED 都拒绝外发与覆盖；OK / FIRST_INSTALL 为 null。 */
    @Synchronized fun blockedReason(): String? = when (loadState) {
        SpendLoadState.CORRUPT -> "外发花费账本损坏，已拒绝外发且不覆盖旧账"
        SpendLoadState.READ_FAILED ->
            "外发花费账本读取失败，已拒绝外发且不覆盖旧账：${readFailureReason ?: "未知读取异常"}"
        else -> null
    }

    @Synchronized fun dailyLimit(): Int = dailyLimit

    @Synchronized fun weeklyLimit(): Int = weeklyLimit

    @Synchronized fun gateEnabled(): Boolean = gateEnabled

    /** 改日上限（夹到合法 4 步进档位）；只动上限，账本一行业不改。 */
    @Synchronized fun setDailyLimit(value: Int): Int {
        val v = SpendLimits.clampDaily(value)
        if (v != dailyLimit) applyAndPersist { dailyLimit = v }
        return v
    }

    /** 改周上限（夹到合法 4 步进档位）；只动上限，账本一行业不改。 */
    @Synchronized fun setWeeklyLimit(value: Int): Int {
        val v = SpendLimits.clampWeekly(value)
        if (v != weeklyLimit) applyAndPersist { weeklyLimit = v }
        return v
    }

    /** 用户显式开关预算闸（唯一关闭入口；默认开，配置读坏仍是开）。 */
    @Synchronized fun setGateEnabled(on: Boolean) {
        if (on != gateEnabled) applyAndPersist { gateEnabled = on }
    }

    /** 外发真发生时记一行 usage；失败/被拦的外发不记（0 外发＝0 花费）。 */
    @Synchronized fun record(action: SpendAction, units: Int, note: String, nowMs: Long) {
        blockedReason()?.let { throw IllegalStateException(it) }
        if (units <= 0) return
        require(units <= SpendLedgerRules.MAX_UNITS) { "单笔记账单位数越界：$units" }
        require(nowMs in 1L..SpendLedgerRules.MAX_TS_MS) { "单笔记账时间戳越界：$nowMs" }
        applyAndPersist { ledger.add(SpendUsageRow(nowMs, action, units, note)) }
    }

    @Synchronized fun rows(): List<SpendUsageRow> = ledger.toList()

    @Synchronized fun pendingRows(): List<SpendReservation> = pending.values.toList()

    @Synchronized fun settledRows(): List<SpendSettlement> = settled.values.toList()

    /** Long 累加，Math.addExact 防溢出（1523：绝不让 Int 溢出变负数放行）。 */
    private fun sumUsageInRange(startMs: Long, nowMs: Long): Long {
        var sum = 0L
        for (row in ledger) {
            if (SpendWindows.inRange(row.ts, startMs, nowMs)) sum = Math.addExact(sum, row.units.toLong())
        }
        for (r in pending.values) {
            if (SpendWindows.inRange(r.ts, startMs, nowMs)) sum = Math.addExact(sum, r.units.toLong())
        }
        return sum
    }

    /** 未决预占的审计读数（落盘可查；失败恢复前不会静默消失）。 */
    @Synchronized fun pendingAuditLine(): String =
        if (pending.isEmpty()) "外发花费未决预占：0 条"
        else "外发花费未决预占：${pending.size} 条（${pending.keys.joinToString("、")}）"

    /** 某一 requestId 已消费的子操作键（对账/重试时区分已付款步骤与未付款步骤）。 */
    @Synchronized fun consumedStepKeys(requestId: String): List<String> =
        consumedSteps.values.filter { it.requestId == requestId }.map { it.key }

    /** 未决预占恢复审计（1534）：按 requestId 查最近一次恢复决策与依据。 */
    @Synchronized fun recoveryRecord(requestId: String): SpendRecoveryRecord? = recoveries[requestId]

    @Synchronized fun recoveryRecords(): List<SpendRecoveryRecord> = recoveries.values.toList()

    @Synchronized fun usedDaily(nowMs: Long, zone: ZoneId): Long =
        sumUsageInRange(SpendWindows.dayStartMs(nowMs, zone), nowMs)

    @Synchronized fun usedWeekly(nowMs: Long, zone: ZoneId): Long =
        sumUsageInRange(SpendWindows.weekStartMs(nowMs, zone), nowMs)

    /** 在锁内一次算完日/周/上限，避免多次读之间状态漂移。 */
    @Synchronized fun evaluate(
        action: SpendAction,
        units: Int,
        nowMs: Long,
        zone: ZoneId,
        weights: SpendWeights,
    ): SpendVerdict {
        blockedReason()?.let { return SpendVerdict.FailClosed(it) }
        if (units <= 0) return SpendVerdict.FailClosed("外发预算估算单位数非正：$units")
        val estimate = try {
            Math.multiplyExact(weights.weightOf(action).toLong(), units.toLong())
        } catch (t: ArithmeticException) {
            return SpendVerdict.FailClosed("外发预算估算溢出")
        }
        if (estimate > SpendLedgerRules.MAX_UNITS) {
            return SpendVerdict.FailClosed("外发预算估算越界：$estimate")
        }
        if (!gateEnabled) return SpendVerdict.Allow(estimate)
        val dayUsed: Long
        val weekUsed: Long
        val overDay: Boolean
        val overWeek: Boolean
        try {
            dayUsed = usedDaily(nowMs, zone)
            weekUsed = usedWeekly(nowMs, zone)
            val dayLimit = dailyLimit.toLong()
            val weekLimit = weeklyLimit.toLong()
            overDay = Math.addExact(dayUsed, estimate) > dayLimit
            overWeek = Math.addExact(weekUsed, estimate) > weekLimit
        } catch (t: ArithmeticException) {
            return SpendVerdict.FailClosed("外发预算累计溢出")
        }
        if (!overDay && !overWeek) return SpendVerdict.Allow(estimate)
        return SpendVerdict.Blocked(
            SpendExhaustedCard(
                action = action,
                tier = if (overWeek) SpendLimitTier.WEEK else SpendLimitTier.DAY,
                dailyUsed = dayUsed,
                dailyLimit = dailyLimit,
                weeklyUsed = weekUsed,
                weeklyLimit = weeklyLimit,
                roundEstimate = estimate,
                unitLabel = weights.unitLabel,
                source = weights.source,
                asOf = weights.asOf,
            ),
            estimate,
        )
    }

    /**
     * 原子预占：同一把锁内查额度＋预留＋先落盘；返回后调用方才可外发。
     * 重复 requestId：未决时返回原预占、已结算时返回 [SpendReserveResult.AlreadySettled]，不重复扣。
     */
    /** 1500 兼容入口：重复未决预占仍返回原 [SpendReserveResult.Reserved]；外发放行请用 [reserveStrict]。 */
    @Synchronized
    fun reserve(
        requestId: String,
        action: SpendAction,
        units: Int,
        note: String,
        nowMs: Long,
        zone: ZoneId,
        weights: SpendWeights,
    ): SpendReserveResult = when (val r = reserveStrict(requestId, action, units, note, nowMs, zone, weights)) {
        is SpendReserveResult.AlreadyReserved -> SpendReserveResult.Reserved(r.reservation)
        else -> r
    }

    /**
     * 严格预占（1526）：同一 requestId 重复预占返回 [SpendReserveResult.AlreadyReserved]，
     * 已结算返回 [SpendReserveResult.AlreadySettled]，两者都不能转成 Allow 放行第二次外发。
     */
    @Synchronized
    fun reserveStrict(
        requestId: String,
        action: SpendAction,
        units: Int,
        note: String,
        nowMs: Long,
        zone: ZoneId,
        weights: SpendWeights,
    ): SpendReserveResult {
        require(requestId.isNotBlank()) { "预占 requestId 不能为空" }
        require(requestId.length <= SpendLedgerRules.MAX_REQUEST_ID_LEN) { "预占 requestId 过长" }
        require(note.length <= SpendLedgerRules.MAX_NOTE_LEN) { "预占备注过长" }
        require(units > 0) { "预占单位数必须为正" }
        blockedReason()?.let { return SpendReserveResult.FailClosed(it) }
        settled[requestId]?.let { return SpendReserveResult.AlreadySettled(it) }
        pending[requestId]?.let { return SpendReserveResult.AlreadyReserved(it) }
        val verdict = evaluate(action, units, nowMs, zone, weights)
        when (verdict) {
            is SpendVerdict.Blocked -> return SpendReserveResult.Blocked(verdict.card, verdict.estimate)
            is SpendVerdict.FailClosed -> return SpendReserveResult.FailClosed(verdict.reason)
            is SpendVerdict.AlreadyReserved -> return SpendReserveResult.AlreadyReserved(verdict.reservation)
            is SpendVerdict.AlreadySettled -> return SpendReserveResult.AlreadySettled(verdict.settlement)
            is SpendVerdict.Allow -> Unit
        }
        val reservation = SpendReservation(requestId, action, verdict.estimate.toInt(), note, nowMs)
        return try {
            applyAndPersist { pending[requestId] = reservation }
            SpendReserveResult.Reserved(reservation)
        } catch (t: Throwable) {
            log("外发花费预占写盘失败（拒绝外发）：${t.javaClass.simpleName}")
            SpendReserveResult.FailClosed("预算账本落盘失败：${t.javaClass.simpleName}")
        }
    }

    /** 提交已预留额度（units 为空则提交全部；部分提交用于多张生图逐张结算）；幂等。 */
    @Synchronized
    fun commit(requestId: String, units: Int? = null, note: String? = null): SpendSettleResult {
        blockedReason()?.let { return SpendSettleResult.Failed(it) }
        settled[requestId]?.let { return SpendSettleResult.AlreadySettled(it) }
        val r = pending[requestId] ?: return SpendSettleResult.Unknown(requestId)
        val take = units ?: r.units
        if (take <= 0 || take > r.units) return SpendSettleResult.Failed("提交单位数越界")
        if (note != null && note.length > SpendLedgerRules.MAX_NOTE_LEN) {
            return SpendSettleResult.Failed("提交备注过长")
        }
        return try {
            applyAndPersist {
                ledger.add(SpendUsageRow(r.ts, r.action, take, note ?: r.note))
                if (take == r.units) {
                    pending.remove(requestId)
                    settled[requestId] = SpendSettlement(requestId, r.action, r.units, r.ts, SpendSettlement.COMMITTED)
                    trimSettledLocked()
                } else {
                    pending[requestId] = r.copy(units = r.units - take)
                }
            }
            SpendSettleResult.Settled(take)
        } catch (t: Throwable) {
            log("外发花费提交写盘失败（预占仍保留）：${t.javaClass.simpleName}")
            SpendSettleResult.Failed("预算账本落盘失败：${t.javaClass.simpleName}")
        }
    }

    /**
     * 带稳定子操作键的提交（1526）：同一 requestId+stepKey 重复提交只返回 [SpendSettleResult.AlreadyCommittedStep]，
     * 不重复扣剩余预占；全部子操作消费完后写入结算记录并移除未决预占。
     */
    @Synchronized
    fun commitStep(
        requestId: String,
        stepKey: String,
        units: Int,
        note: String? = null,
        recovery: SpendRecoveryRecord? = null,
    ): SpendSettleResult {
        blockedReason()?.let { return SpendSettleResult.Failed(it) }
        require(requestId.isNotBlank()) { "提交 requestId 不能为空" }
        require(requestId.length <= SpendLedgerRules.MAX_REQUEST_ID_LEN) { "提交 requestId 过长" }
        require(stepKey.isNotBlank()) { "提交子操作键不能为空" }
        if (note != null && note.length > SpendLedgerRules.MAX_NOTE_LEN) {
            return SpendSettleResult.Failed("提交备注过长")
        }
        recoveryProblem(requestId, recovery)?.let { return SpendSettleResult.Failed(it) }
        val key = "$requestId:$stepKey"
        if (key.length > SpendLedgerRules.MAX_COMMIT_KEY_LEN) {
            return SpendSettleResult.Failed("提交子操作键过长")
        }
        // 先查已消费子操作键：即使整笔已结算，重放单个步骤仍报「已消费」而非「整笔已结算」。
        consumedSteps[key]?.let { return SpendSettleResult.AlreadyCommittedStep(it.key, it.units) }
        settled[requestId]?.let { return SpendSettleResult.AlreadySettled(it) }
        val r = pending[requestId] ?: return SpendSettleResult.Unknown(requestId)
        if (units <= 0 || units > r.units) return SpendSettleResult.Failed("提交单位数越界")
        return try {
            val step = SpendCommitStep.of(requestId, stepKey, units, r.ts)
            applyAndPersist {
                ledger.add(SpendUsageRow(r.ts, r.action, units, note ?: r.note))
                consumedSteps[key] = step
                finishCommitStepLocked(requestId, r, units, recovery)
                trimCommittedLocked()
            }
            SpendSettleResult.Settled(units)
        } catch (t: Throwable) {
            log("外发花费子操作提交写盘失败（预占仍保留）：${t.javaClass.simpleName}")
            SpendSettleResult.Failed("预算账本落盘失败：${t.javaClass.simpleName}")
        }
    }

    private fun recoveryProblem(requestId: String, recovery: SpendRecoveryRecord?): String? {
        if (recovery == null) return null
        if (recovery.requestId != requestId) return "恢复记录与 requestId 不一致"
        if (recovery.note.length > SpendLedgerRules.MAX_NOTE_LEN) return "恢复备注过长"
        return null
    }

    private fun finishCommitStepLocked(
        requestId: String,
        r: SpendReservation,
        units: Int,
        recovery: SpendRecoveryRecord?,
    ) {
        val total = consumedSteps.values.filter { it.requestId == requestId }.sumOf { it.units }
        val remain = r.units - units
        if (remain == 0) {
            pending.remove(requestId)
            settled[requestId] = SpendSettlement(requestId, r.action, total, r.ts, SpendSettlement.COMMITTED)
            trimSettledLocked()
        } else {
            pending[requestId] = r.copy(units = remain)
        }
        recovery?.let { recoveries[it.requestId] = it }
    }

    /** 释放未决预占（发送失败/取消）；幂等。传 [recovery] 时同事务写入恢复审计（释放必须带依据）。 */
    @Synchronized
    fun release(requestId: String, units: Int? = null, recovery: SpendRecoveryRecord? = null): SpendSettleResult {
        blockedReason()?.let { return SpendSettleResult.Failed(it) }
        settled[requestId]?.let { return SpendSettleResult.AlreadySettled(it) }
        val r = pending[requestId] ?: return SpendSettleResult.Unknown(requestId)
        val give = units ?: r.units
        if (give <= 0 || give > r.units) return SpendSettleResult.Failed("释放单位数越界")
        if (recovery != null) {
            if (recovery.requestId != requestId) return SpendSettleResult.Failed("恢复记录与 requestId 不一致")
            if (recovery.note.length > SpendLedgerRules.MAX_NOTE_LEN) return SpendSettleResult.Failed("恢复备注过长")
            if (recovery.recovery != SpendPendingRecovery.RELEASE_UNFULFILLED) {
                return SpendSettleResult.Failed("释放预占的恢复决策不匹配")
            }
        }
        return try {
            applyAndPersist {
                if (give == r.units) {
                    pending.remove(requestId)
                    settled[requestId] = SpendSettlement(requestId, r.action, give, r.ts, SpendSettlement.RELEASED)
                    trimSettledLocked()
                } else {
                    pending[requestId] = r.copy(units = r.units - give)
                }
                recovery?.let { recoveries[it.requestId] = it }
            }
            SpendSettleResult.Settled(give)
        } catch (t: Throwable) {
            log("外发花费释放写盘失败：${t.javaClass.simpleName}")
            SpendSettleResult.Failed("预算账本落盘失败：${t.javaClass.simpleName}")
        }
    }

    /** 状态摘要那一行（689 同源：数从这一份账本现算，不另造出口）。 */
    @Synchronized fun summaryLine(nowMs: Long, zone: ZoneId, unitLabel: String): String {
        val day = usedDaily(nowMs, zone)
        val week = usedWeekly(nowMs, zone)
        return "外发花费：本周 $week/$weeklyLimit $unitLabel（今日 $day/$dailyLimit，账 ${ledger.size} 行）"
    }

    companion object {
        private const val MAX_SETTLED = 512
        private const val MAX_COMMITTED_STEPS = 2048

        /** 单行 units / 单次估算上界（供 [SpendBudgetRuntime] 记账前校验，避免写盘后被判损坏）。 */
        const val MAX_UNITS_PER_ROW: Int = SpendLedgerRules.MAX_UNITS
    }
}

/** 日/周哪一档不够（卡上写明，不糊成一句「超预算」）。 */
internal enum class SpendLimitTier(val label: String) { DAY("今日上限"), WEEK("本周上限") }

/** 「预算已用尽」卡（纯数据：标题＋逐行正文；UI 与工具回执共用同一份文字）。 */
internal data class SpendExhaustedCard(
    val action: SpendAction,
    val tier: SpendLimitTier,
    val dailyUsed: Long,
    val dailyLimit: Int,
    val weeklyUsed: Long,
    val weeklyLimit: Int,
    val roundEstimate: Long,
    val unitLabel: String,
    val source: String,
    val asOf: String,
) {
    fun title(): String = TITLE

    fun lines(): List<String> = listOf(
        "动作：${action.label} 已拦下，未外发；不会自动降级模型，也不会自动续。",
        "本周已用：$weeklyUsed/$weeklyLimit $unitLabel",
        "本轮预计：$roundEstimate $unitLabel",
        "今日已用：$dailyUsed/$dailyLimit $unitLabel",
        "说明：${tier.label}不足；到「设置 → 外发花费预算」调高上限，或等下一周期；也可由你手动关闭预算闸。",
        "权重来源：$source（asOf $asOf）",
    )

    fun text(): String = "【$TITLE】" + lines().joinToString("\n")

    companion object {
        const val TITLE = "预算已用尽"
    }
}

/** 预算闸的判定（同一入参两次结果相同；损坏账本一律 [FailClosed]）。 */
internal sealed interface SpendVerdict {
    val estimate: Long

    /** 供调用方统一回显拒绝原因；Allow 为空串。 */
    fun denyReason(): String

    data class Allow(override val estimate: Long, val reservation: SpendReservation? = null) : SpendVerdict {
        override fun denyReason(): String = ""
    }

    /** 同一 requestId 已预占未结算：禁止第二次外发（1526）。 */
    data class AlreadyReserved(val reservation: SpendReservation, val reason: String) : SpendVerdict {
        override val estimate: Long get() = reservation.units.toLong()
        override fun denyReason(): String = reason
    }

    /** 同一 requestId 已结算：禁止重放外发（1526）。 */
    data class AlreadySettled(val settlement: SpendSettlement, val reason: String) : SpendVerdict {
        override val estimate: Long get() = 0L
        override fun denyReason(): String = reason
    }

    data class Blocked(val card: SpendExhaustedCard, override val estimate: Long) : SpendVerdict {
        override fun denyReason(): String = card.text()
    }

    /** 权重/账本不可用或落盘失败 ⇒ 拒绝外发，绝不当 Allow(0) 放行。 */
    data class FailClosed(val reason: String, override val estimate: Long = 0L) : SpendVerdict {
        override fun denyReason(): String = reason
    }
}

/** 预算闸（建议性关卡：不接管 RiskMatrix / GuardPipeline 的判定，只在工具内每次外发前查一次）。 */
internal object SpendGate {
    fun check(
        store: SpendBudgetStore,
        weights: SpendWeights,
        action: SpendAction,
        count: Int,
        nowMs: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): SpendVerdict {
        val n = if (count < 1) 1 else count
        return store.evaluate(action, n, nowMs, zone, weights)
    }
}
