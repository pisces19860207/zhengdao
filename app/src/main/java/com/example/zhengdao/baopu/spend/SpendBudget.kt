// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百一十七批 · 外发花费预算（日/周两档，抽象「单位」记账；零 Android、JVM 直测）。
// 第一千五百批 · 原子预占与 fail-closed：预占（检查＋预留＋先落盘）与提交/释放同锁、按 requestId 幂等。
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
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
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
        fun fromJson(o: JSONObject): SpendUsageRow? {
            val action = SpendAction.entries.firstOrNull { it.key == o.optString("action") } ?: return null
            val units = o.optInt("units", 0)
            if (units <= 0) return null
            return SpendUsageRow(
                ts = o.optLong("ts", 0L),
                action = action,
                units = units,
                note = o.optString("note"),
            )
        }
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
        fun fromJson(o: JSONObject): SpendReservation? {
            val id = o.optString("requestId")
            val action = SpendAction.entries.firstOrNull { it.key == o.optString("action") } ?: return null
            val units = o.optInt("units", 0)
            if (id.isBlank() || units <= 0) return null
            return SpendReservation(id, action, units, o.optString("note"), o.optLong("ts", 0L))
        }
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

        fun fromJson(o: JSONObject): SpendSettlement? {
            val id = o.optString("requestId")
            val action = SpendAction.entries.firstOrNull { it.key == o.optString("action") } ?: return null
            val outcome = o.optString("outcome")
            if (id.isBlank() || (outcome != COMMITTED && outcome != RELEASED)) return null
            return SpendSettlement(id, action, o.optInt("units", 0), o.optLong("ts", 0L), outcome)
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
    data class AlreadySettled(val settlement: SpendSettlement) : SpendReserveResult
    data class Blocked(val card: SpendExhaustedCard, val estimate: Int) : SpendReserveResult
    data class FailClosed(val reason: String) : SpendReserveResult
}

/** [SpendBudgetStore.commit] / [release] 的结果（幂等）。 */
internal sealed interface SpendSettleResult {
    data class Settled(val units: Int) : SpendSettleResult
    data class AlreadySettled(val settlement: SpendSettlement) : SpendSettleResult
    data class Unknown(val requestId: String) : SpendSettleResult
    data class Failed(val reason: String) : SpendSettleResult
}

/**
 * 外发花费账本（进程级一份；上限、账本、未决预占与幂等结算表同一份 JSON）。
 *
 * 单测与 UI 都拿同一实例：拨盘改了上限，下一次判据立刻按新上限判，不用重启。
 * 1500：预占/提交/释放都在同一把 @Synchronized 锁内，先落盘再返回；写盘失败整体回滚。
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
    private var corruptRaw: String? = null

    init {
        load()
    }

    /** 读盘；读坏/缺字段一律回到默认值且「闸开着」（fail closed，不自动关），并标记损坏拒绝覆盖。 */
    @Synchronized
    fun load() {
        dailyLimit = SpendLimits.DEFAULT_DAILY
        weeklyLimit = SpendLimits.DEFAULT_WEEKLY
        gateEnabled = true
        ledger.clear()
        pending.clear()
        settled.clear()
        corruptRaw = null
        val raw = storage.read()
        if (raw.isNullOrBlank()) return
        runCatching { parse(raw) }.onFailure {
            corruptRaw = raw
            log("外发花费账本读坏，按默认值（闸开着，拒绝外发与覆盖）：${it.javaClass.simpleName}")
        }
    }

    private fun parse(raw: String) {
        val root = JSONObject(raw)
        dailyLimit = SpendLimits.clampDaily(root.optInt("dailyLimit", dailyLimit))
        weeklyLimit = SpendLimits.clampWeekly(root.optInt("weeklyLimit", weeklyLimit))
        gateEnabled = if (root.has("gateEnabled")) root.optBoolean("gateEnabled", true) else true
        val rows = root.optJSONArray("ledger") ?: JSONArray()
        for (i in 0 until rows.length()) {
            rows.optJSONObject(i)?.let { SpendUsageRow.fromJson(it) }?.let { ledger.add(it) }
        }
        val pendingRows = root.optJSONArray("reservations") ?: JSONArray()
        for (i in 0 until pendingRows.length()) {
            pendingRows.optJSONObject(i)?.let { SpendReservation.fromJson(it) }?.let { pending[it.requestId] = it }
        }
        val settledRows = root.optJSONArray("settled") ?: JSONArray()
        for (i in 0 until settledRows.length()) {
            settledRows.optJSONObject(i)?.let { SpendSettlement.fromJson(it) }?.let { settled[it.requestId] = it }
        }
        trimSettledLocked()
    }

    /** 幂等缓存有界，防止长期运行 JSON 无限增长。 */
    private fun trimSettledLocked() {
        while (settled.size > MAX_SETTLED) {
            val oldest = settled.keys.first()
            settled.remove(oldest)
        }
    }

    private fun persist() {
        if (corruptRaw != null) {
            throw IllegalStateException("外发花费账本损坏，拒绝覆盖旧账本")
        }
        val rows = JSONArray()
        ledger.forEach { rows.put(it.toJson()) }
        val res = JSONArray()
        pending.values.forEach { res.put(it.toJson()) }
        val done = JSONArray()
        settled.values.forEach { done.put(it.toJson()) }
        val root = JSONObject()
            .put("dailyLimit", dailyLimit)
            .put("weeklyLimit", weeklyLimit)
            .put("gateEnabled", gateEnabled)
            .put("ledger", rows)
            .put("reservations", res)
            .put("settled", done)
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
    )

    private fun snapshot(): Snapshot = Snapshot(
        dailyLimit, weeklyLimit, gateEnabled,
        ledger.toList(), LinkedHashMap(pending), LinkedHashMap(settled),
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

    @Synchronized fun isCorrupt(): Boolean = corruptRaw != null

    @Synchronized fun corruptReason(): String? =
        if (corruptRaw != null) "外发花费账本损坏，已拒绝外发且不覆盖旧账" else null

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
        if (units <= 0) return
        applyAndPersist { ledger.add(SpendUsageRow(nowMs, action, units, note)) }
    }

    @Synchronized fun rows(): List<SpendUsageRow> = ledger.toList()

    @Synchronized fun pendingRows(): List<SpendReservation> = pending.values.toList()

    @Synchronized fun settledRows(): List<SpendSettlement> = settled.values.toList()

    @Synchronized fun usedDaily(nowMs: Long, zone: ZoneId): Int {
        val start = SpendWindows.dayStartMs(nowMs, zone)
        return ledger.filter { SpendWindows.inRange(it.ts, start, nowMs) }.sumOf { it.units } +
            pending.values.filter { SpendWindows.inRange(it.ts, start, nowMs) }.sumOf { it.units }
    }

    @Synchronized fun usedWeekly(nowMs: Long, zone: ZoneId): Int {
        val start = SpendWindows.weekStartMs(nowMs, zone)
        return ledger.filter { SpendWindows.inRange(it.ts, start, nowMs) }.sumOf { it.units } +
            pending.values.filter { SpendWindows.inRange(it.ts, start, nowMs) }.sumOf { it.units }
    }

    /** 在锁内一次算完日/周/上限，避免多次读之间状态漂移。 */
    @Synchronized fun evaluate(
        action: SpendAction,
        units: Int,
        nowMs: Long,
        zone: ZoneId,
        weights: SpendWeights,
    ): SpendVerdict {
        if (corruptRaw != null) return SpendVerdict.FailClosed(corruptReason()!!)
        val estimate = weights.weightOf(action) * units
        if (!gateEnabled) return SpendVerdict.Allow(estimate)
        val dayUsed = usedDaily(nowMs, zone)
        val weekUsed = usedWeekly(nowMs, zone)
        val dayLimit = dailyLimit
        val weekLimit = weeklyLimit
        val overDay = dayUsed + estimate > dayLimit
        val overWeek = weekUsed + estimate > weekLimit
        if (!overDay && !overWeek) return SpendVerdict.Allow(estimate)
        return SpendVerdict.Blocked(
            SpendExhaustedCard(
                action = action,
                tier = if (overWeek) SpendLimitTier.WEEK else SpendLimitTier.DAY,
                dailyUsed = dayUsed,
                dailyLimit = dayLimit,
                weeklyUsed = weekUsed,
                weeklyLimit = weekLimit,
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
    @Synchronized
    fun reserve(
        requestId: String,
        action: SpendAction,
        units: Int,
        note: String,
        nowMs: Long,
        zone: ZoneId,
        weights: SpendWeights,
    ): SpendReserveResult {
        require(requestId.isNotBlank()) { "预占 requestId 不能为空" }
        require(units > 0) { "预占单位数必须为正" }
        if (corruptRaw != null) return SpendReserveResult.FailClosed(corruptReason()!!)
        settled[requestId]?.let { return SpendReserveResult.AlreadySettled(it) }
        pending[requestId]?.let { return SpendReserveResult.Reserved(it) }
        val verdict = evaluate(action, units, nowMs, zone, weights)
        when (verdict) {
            is SpendVerdict.Blocked -> return SpendReserveResult.Blocked(verdict.card, verdict.estimate)
            is SpendVerdict.FailClosed -> return SpendReserveResult.FailClosed(verdict.reason)
            is SpendVerdict.Allow -> Unit
        }
        val reservation = SpendReservation(requestId, action, verdict.estimate, note, nowMs)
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
        settled[requestId]?.let { return SpendSettleResult.AlreadySettled(it) }
        val r = pending[requestId] ?: return SpendSettleResult.Unknown(requestId)
        val take = units ?: r.units
        if (take <= 0 || take > r.units) return SpendSettleResult.Failed("提交单位数越界")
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

    /** 释放未决预占（发送失败/取消）；幂等。 */
    @Synchronized
    fun release(requestId: String, units: Int? = null): SpendSettleResult {
        settled[requestId]?.let { return SpendSettleResult.AlreadySettled(it) }
        val r = pending[requestId] ?: return SpendSettleResult.Unknown(requestId)
        val give = units ?: r.units
        if (give <= 0 || give > r.units) return SpendSettleResult.Failed("释放单位数越界")
        return try {
            applyAndPersist {
                if (give == r.units) {
                    pending.remove(requestId)
                    settled[requestId] = SpendSettlement(requestId, r.action, give, r.ts, SpendSettlement.RELEASED)
                    trimSettledLocked()
                } else {
                    pending[requestId] = r.copy(units = r.units - give)
                }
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
    }
}

/** 日/周哪一档不够（卡上写明，不糊成一句「超预算」）。 */
internal enum class SpendLimitTier(val label: String) { DAY("今日上限"), WEEK("本周上限") }

/** 「预算已用尽」卡（纯数据：标题＋逐行正文；UI 与工具回执共用同一份文字）。 */
internal data class SpendExhaustedCard(
    val action: SpendAction,
    val tier: SpendLimitTier,
    val dailyUsed: Int,
    val dailyLimit: Int,
    val weeklyUsed: Int,
    val weeklyLimit: Int,
    val roundEstimate: Int,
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
    val estimate: Int

    data class Allow(override val estimate: Int, val reservation: SpendReservation? = null) : SpendVerdict

    data class Blocked(val card: SpendExhaustedCard, override val estimate: Int) : SpendVerdict

    /** 权重/账本不可用或落盘失败 ⇒ 拒绝外发，绝不当 Allow(0) 放行。 */
    data class FailClosed(val reason: String, override val estimate: Int = 0) : SpendVerdict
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
