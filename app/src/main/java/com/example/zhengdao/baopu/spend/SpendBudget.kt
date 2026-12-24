// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百一十七批 · 外发花费预算（日/周两档，抽象「单位」记账；零 Android、JVM 直测）。
//
// 分工（派工单 §三）：630 管「装多少工具进上下文」，本文件管「一次动作花多少」。
// 口径：
//   ① 上限是「日/周两档」的整数单位，调的是上限，不动记账（账本一行业不删不改）；
//   ② 每次外发前过 [SpendGate]：超限 ⇒ 返回 [SpendVerdict.Blocked] 并带一张
//      [SpendExhaustedCard]（本周用量＋本轮预计），**不静默降级、不自动续**；
//   ③ 闸默认开，只允许用户显式关闭；配置读坏也回到「开」（绝不自动关）。
package com.example.zhengdao.baopu.spend

import com.example.zhengdao.baopu.science.math.MathPolicy
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import org.json.JSONArray
import org.json.JSONObject

/** 上限档位（日 ≤ 周，两档各自独立判定；超哪档都没收据，只记在卡里）。 */
internal object SpendLimits {
    const val MIN_DAILY = 4
    const val MAX_DAILY = 100
    const val STEP_DAILY = 4
    const val DEFAULT_DAILY = 20

    const val MIN_WEEKLY = 4
    const val MAX_WEEKLY = 400
    const val STEP_WEEKLY = 4
    const val DEFAULT_WEEKLY = 80

    fun clampDaily(raw: Int): Int = MathPolicy.clampInt(raw, MIN_DAILY, MAX_DAILY)

    fun clampWeekly(raw: Int): Int = MathPolicy.clampInt(raw, MIN_WEEKLY, MAX_WEEKLY)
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

/** 预算账本的落盘口（生产走 SharedPreferences，单测走内存夹具；整份 JSON 读/写）。 */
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

/**
 * 外发花费账本（进程级一份；上限与账本同一份 JSON，改上限时账本原样带走）。
 *
 * 单测与 UI 都拿同一实例：拨盘改了上限，下一次 [SpendGate.check] 立刻按新上限判，不用重启。
 */
internal class SpendBudgetStore(
    private val storage: SpendBudgetStorage,
    private val log: (String) -> Unit = {},
) {
    private var dailyLimit: Int = SpendLimits.DEFAULT_DAILY
    private var weeklyLimit: Int = SpendLimits.DEFAULT_WEEKLY
    private var gateEnabled: Boolean = true
    private val ledger = ArrayList<SpendUsageRow>()

    init {
        load()
    }

    /** 读盘；读坏/缺字段一律回到默认值且「闸开着」（fail closed，不自动关）。 */
    @Synchronized
    fun load() {
        dailyLimit = SpendLimits.DEFAULT_DAILY
        weeklyLimit = SpendLimits.DEFAULT_WEEKLY
        gateEnabled = true
        ledger.clear()
        val raw = storage.read()
        if (raw.isNullOrBlank()) return
        runCatching { parse(raw) }.onFailure {
            log("外发花费账本读坏，按默认值（闸开着）：${it.javaClass.simpleName}")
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
    }

    private fun persist() {
        val rows = JSONArray()
        ledger.forEach { rows.put(it.toJson()) }
        val root = JSONObject()
            .put("dailyLimit", dailyLimit)
            .put("weeklyLimit", weeklyLimit)
            .put("gateEnabled", gateEnabled)
            .put("ledger", rows)
        runCatching { storage.write(root.toString()) }.onFailure {
            log("外发花费账本写盘失败：${it.javaClass.simpleName}")
        }
    }

    @Synchronized fun dailyLimit(): Int = dailyLimit

    @Synchronized fun weeklyLimit(): Int = weeklyLimit

    @Synchronized fun gateEnabled(): Boolean = gateEnabled

    /** 改日上限（夹到合法档位）；只动上限，账本一行业不改。返回夹取后的值。 */
    @Synchronized fun setDailyLimit(value: Int): Int {
        val v = SpendLimits.clampDaily(value)
        if (v != dailyLimit) {
            dailyLimit = v
            persist()
        }
        return v
    }

    /** 改周上限（夹到合法档位）；只动上限，账本一行业不改。返回夹取后的值。 */
    @Synchronized fun setWeeklyLimit(value: Int): Int {
        val v = SpendLimits.clampWeekly(value)
        if (v != weeklyLimit) {
            weeklyLimit = v
            persist()
        }
        return v
    }

    /** 用户显式开关预算闸（唯一关闭入口；默认开，配置读坏仍是开）。 */
    @Synchronized fun setGateEnabled(on: Boolean) {
        if (on != gateEnabled) {
            gateEnabled = on
            persist()
        }
    }

    /** 外发真发生时记一行 usage；失败/被拦的外发不记（0 外发＝0 花费）。 */
    @Synchronized fun record(action: SpendAction, units: Int, note: String, nowMs: Long) {
        if (units <= 0) return
        ledger.add(SpendUsageRow(nowMs, action, units, note))
        persist()
    }

    @Synchronized fun rows(): List<SpendUsageRow> = ledger.toList()

    @Synchronized fun usedDaily(nowMs: Long, zone: ZoneId): Int {
        val start = SpendWindows.dayStartMs(nowMs, zone)
        return ledger.filter { SpendWindows.inRange(it.ts, start, nowMs) }.sumOf { it.units }
    }

    @Synchronized fun usedWeekly(nowMs: Long, zone: ZoneId): Int {
        val start = SpendWindows.weekStartMs(nowMs, zone)
        return ledger.filter { SpendWindows.inRange(it.ts, start, nowMs) }.sumOf { it.units }
    }

    /** 状态摘要那一行（689 同源：数从这一份账本现算，不另造出口）。 */
    @Synchronized fun summaryLine(nowMs: Long, zone: ZoneId, unitLabel: String): String {
        val day = usedDaily(nowMs, zone)
        val week = usedWeekly(nowMs, zone)
        return "外发花费：本周 $week/$weeklyLimit $unitLabel（今日 $day/$dailyLimit，账 ${ledger.size} 行）"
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

/** 预算闸的判定（纯函数：同一入参两次结果相同）。 */
internal sealed interface SpendVerdict {
    val estimate: Int

    data class Allow(override val estimate: Int) : SpendVerdict

    data class Blocked(val card: SpendExhaustedCard, override val estimate: Int) : SpendVerdict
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
        val estimate = weights.weightOf(action) * n
        if (!store.gateEnabled()) return SpendVerdict.Allow(estimate)
        val dayUsed = store.usedDaily(nowMs, zone)
        val weekUsed = store.usedWeekly(nowMs, zone)
        val dayLimit = store.dailyLimit()
        val weekLimit = store.weeklyLimit()
        val overDay = dayUsed + estimate > dayLimit
        val overWeek = weekUsed + estimate > weekLimit
        if (!overDay && !overWeek) return SpendVerdict.Allow(estimate)
        val card = SpendExhaustedCard(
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
        )
        return SpendVerdict.Blocked(card, estimate)
    }
}