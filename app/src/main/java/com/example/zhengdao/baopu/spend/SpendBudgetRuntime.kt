// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百一十七批 · 外发花费预算的进程级接线口（零 Android 依赖，JVM 直测）。
// 第一千五百批 · guard 即原子预占（检查＋预留＋先落盘），record 即提交，release 即释放；
// installFailClosed 表达「权重坏／缺失」的明确拒绝状态，恢复后切回 Active。
//
// 为什么要有这一层：三类外发路径（GenerateImageTool / PortraitAppearanceTool / EvalHarness）
// 都在工具/评测线程里执行，各自不该再造一份账本与权重表。装配层（BaopuRuntime）启动时装一次
// [install]（或权重坏时 [installFailClosed]）；三处外发统一经 [guard] 预占再外发。
//
// 没安装（单测/未装配进程）⇒ [guard] 放行、[record] 不记、[summaryLine] 返回 null，
// 旧路径逐字不变（与 689 StateSummaryWiring「没接线一个字不加」同口径；生产装配必定安装二态之一）。
package com.example.zhengdao.baopu.spend

import com.example.zhengdao.baopu.science.time.RealClock
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** 预算运行时对外可见状态（「权重坏」与「正常」必须可区分，绝不把坏权重当 zero）。 */
internal data class SpendBudgetStatus(
    val state: State,
    val reason: String? = null,
    val source: String? = null,
    val asOf: String? = null,
) {
    enum class State { NOT_INSTALLED, ACTIVE, FAIL_CLOSED }

    fun line(): String = when (state) {
        State.NOT_INSTALLED -> "外发花费预算：未装配"
        State.ACTIVE -> "外发花费预算：正常（$source @ $asOf）"
        State.FAIL_CLOSED -> "外发花费预算：已拒绝外发（$reason）"
    }
}

internal object SpendBudgetRuntime {

    data class SpendRuntimeState(
        val store: SpendBudgetStore?,
        val weights: SpendWeights?,
        val now: () -> Long,
        val zoneProvider: () -> ZoneId,
        val failureReason: String? = null,
    )

    @Volatile
    private var installed: SpendRuntimeState? = null

    private val seq = AtomicLong(0)

    /** 最近一张「预算已用尽」卡（UI 监听它出卡；不自动消失，等用户关或下一次出卡覆盖）。 */
    private val exhaustedCard = MutableStateFlow<SpendExhaustedCard?>(null)
    val card: StateFlow<SpendExhaustedCard?> get() = exhaustedCard

    private val statusFlow = MutableStateFlow(SpendBudgetStatus(SpendBudgetStatus.State.NOT_INSTALLED))
    val status: StateFlow<SpendBudgetStatus> get() = statusFlow

    fun install(
        store: SpendBudgetStore,
        weights: SpendWeights,
        now: () -> Long = { RealClock.nowMillis() },
        zone: ZoneId? = null,
    ) {
        val zoneProvider: () -> ZoneId = if (zone != null) ({ zone }) else ({ ZoneId.systemDefault() })
        install(store, weights, now, zoneProvider)
    }

    /** 动态时区入口（1500）：安装时不锁死 ZoneId，与拨盘每轮取 ZoneId.systemDefault() 同日界。 */
    fun install(
        store: SpendBudgetStore,
        weights: SpendWeights,
        now: () -> Long,
        zoneProvider: () -> ZoneId,
    ) {
        installed = SpendRuntimeState(store, weights, now, zoneProvider)
        statusFlow.value = SpendBudgetStatus(
            SpendBudgetStatus.State.ACTIVE, source = weights.source, asOf = weights.asOf,
        )
    }

    /** 权重表读不到/损坏/校验不过时的明确 fail-closed 状态；恢复后再次调用 [install] 即切回 Active。 */
    fun installFailClosed(reason: String, store: SpendBudgetStore? = null) {
        installed = SpendRuntimeState(
            store = store,
            weights = null,
            now = { RealClock.nowMillis() },
            zoneProvider = { ZoneId.systemDefault() },
            failureReason = reason,
        )
        statusFlow.value = SpendBudgetStatus(SpendBudgetStatus.State.FAIL_CLOSED, reason = reason)
    }

    /** 单测隔离用：拔掉接线并清掉卡。 */
    fun resetForTest() {
        installed = null
        exhaustedCard.value = null
        statusFlow.value = SpendBudgetStatus(SpendBudgetStatus.State.NOT_INSTALLED)
    }

    fun isInstalled(): Boolean = installed != null

    /** 生成进程内唯一 requestId（不直调墙钟，走注入时钟＋原子序号）。 */
    fun nextRequestId(action: SpendAction, nowMs: Long): String =
        "spend-${action.key}-$nowMs-${seq.incrementAndGet()}"

    /**
     * 每次外发前的原子预占：同一把锁内检查＋预留＋先落盘；超预算 ⇒ 出卡并回 Blocked，
     * 权重/账本不可用 ⇒ [SpendVerdict.FailClosed]（绝不回 Allow(0)）。
     */
    fun guard(action: SpendAction, count: Int = 1, requestId: String? = null): SpendVerdict {
        val cur = installed ?: return SpendVerdict.Allow(0)
        if (cur.weights == null) {
            val reason = cur.failureReason ?: "外发花费权重表不可用"
            statusFlow.value = SpendBudgetStatus(SpendBudgetStatus.State.FAIL_CLOSED, reason = reason)
            return SpendVerdict.FailClosed(reason)
        }
        val store = cur.store
        if (store == null) return SpendVerdict.FailClosed("外发花费账本未装配")
        val nowMs = cur.now()
        val rid = requestId ?: nextRequestId(action, nowMs)
        val result = store.reserve(rid, action, count, "", nowMs, cur.zoneProvider(), cur.weights)
        return when (result) {
            is SpendReserveResult.Reserved -> SpendVerdict.Allow(result.reservation.units.toLong(), result.reservation)
            is SpendReserveResult.AlreadySettled -> SpendVerdict.FailClosed(
                "重复 requestId 已结算，禁止重复外发：${result.settlement.requestId}",
            )
            is SpendReserveResult.Blocked -> {
                exhaustedCard.value = result.card
                SpendVerdict.Blocked(result.card, result.estimate)
            }
            is SpendReserveResult.FailClosed -> {
                statusFlow.value = SpendBudgetStatus(SpendBudgetStatus.State.FAIL_CLOSED, reason = result.reason)
                SpendVerdict.FailClosed(result.reason)
            }
        }
    }

    /** 显式原子预占接口（与 [guard] 同义，调用方可传自己的幂等 requestId）。 */
    fun reserve(requestId: String, action: SpendAction, count: Int = 1): SpendVerdict =
        guard(action, count, requestId)

    /** 外发成功：提交预占（传 [reservation] 时按 requestId 幂等提交，可 [units] 部分提交）。 */
    fun record(
        action: SpendAction,
        note: String,
        count: Int = 1,
        reservation: SpendReservation? = null,
        units: Int? = null,
    ): SpendSettleResult? {
        val cur = installed ?: return null
        val store = cur.store ?: return null
        if (reservation != null) {
            val result = store.commit(reservation.requestId, units, note)
            if (result is SpendSettleResult.Failed) {
                statusFlow.value = SpendBudgetStatus(
                    SpendBudgetStatus.State.FAIL_CLOSED, reason = result.reason,
                )
            }
            return result
        }
        if (cur.weights == null) return null
        val n = if (count < 1) 1 else count
        val units = Math.multiplyExact(cur.weights.weightOf(action).toLong(), n.toLong())
        require(units <= SpendBudgetStore.MAX_UNITS_PER_ROW) { "外发预算估算越界：$units" }
        store.record(action, units.toInt(), note, cur.now())
        return null
    }

    /** 外发失败/取消：释放预占（按 requestId 幂等，未决预占不会留到重启后占额度）。 */
    fun release(reservation: SpendReservation): SpendSettleResult? =
        installed?.store?.release(reservation.requestId)

    fun release(requestId: String): SpendSettleResult? =
        installed?.store?.release(requestId)

    /** 状态摘要读数（689 那份摘要的同一根；没安装⇒null⇒摘要不插这一段）。 */
    fun summaryLine(): String? {
        val cur = installed ?: return null
        if (cur.weights == null || cur.store == null) {
            return SpendBudgetStatus(SpendBudgetStatus.State.FAIL_CLOSED, cur.failureReason).line()
        }
        return runCatching { cur.store.summaryLine(cur.now(), cur.zoneProvider(), cur.weights.unitLabel) }.getOrNull()
    }

    fun unitLabel(): String = installed?.weights?.unitLabel ?: DEFAULT_UNIT_LABEL

    fun dismissCard() {
        exhaustedCard.value = null
    }

    const val DEFAULT_UNIT_LABEL = "单位"
}
