// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百一十七批 · 外发花费预算的进程级接线口（零 Android 依赖，JVM 直测）。
// 第一千五百批 · guard 即原子预占（检查＋预留＋先落盘），record 即提交，release 即释放；
// installFailClosed 表达「权重坏／缺失」的明确拒绝状态，恢复后切回 Active。
// 第一千五百三十批 · 账本 READ_FAILED/CORRUPT 时 install 即落明确 fail-closed 状态，恢复后重新 install 切回 Active。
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
        // 1530：账本读取失败/损坏时装配即落明确 fail-closed 状态，不让读取异常裸逃到 UI/装配层。
        val blocked = store.blockedReason()
        statusFlow.value = if (blocked != null) {
            SpendBudgetStatus(SpendBudgetStatus.State.FAIL_CLOSED, reason = blocked)
        } else {
            SpendBudgetStatus(SpendBudgetStatus.State.ACTIVE, source = weights.source, asOf = weights.asOf)
        }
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
     * 权重/账本不可用或提交失败未恢复 ⇒ [SpendVerdict.FailClosed]（绝不回 Allow(0)）。
     * 同一 requestId 重复预占/已结算 ⇒ [SpendVerdict.AlreadyReserved] / [SpendVerdict.AlreadySettled]，
     * 都不放行第二次外发（1526）。
     */
    fun guard(action: SpendAction, count: Int = 1, requestId: String? = null): SpendVerdict {
        val cur = installed ?: return SpendVerdict.Allow(0)
        val stuck = statusFlow.value
        if (stuck.state == SpendBudgetStatus.State.FAIL_CLOSED) {
            return SpendVerdict.FailClosed(stuck.reason ?: "外发花费预算已拒绝外发，待对账恢复")
        }
        if (cur.weights == null) {
            val reason = cur.failureReason ?: "外发花费权重表不可用"
            statusFlow.value = SpendBudgetStatus(SpendBudgetStatus.State.FAIL_CLOSED, reason = reason)
            return SpendVerdict.FailClosed(reason)
        }
        val store = cur.store
        if (store == null) return SpendVerdict.FailClosed("外发花费账本未装配")
        val nowMs = cur.now()
        val rid = requestId ?: nextRequestId(action, nowMs)
        val result = store.reserveStrict(rid, action, count, "", nowMs, cur.zoneProvider(), cur.weights)
        return when (result) {
            is SpendReserveResult.Reserved -> SpendVerdict.Allow(result.reservation.units.toLong(), result.reservation)
            is SpendReserveResult.AlreadyReserved -> SpendVerdict.AlreadyReserved(
                result.reservation,
                "重复 requestId 已预占，禁止第二次外发：${result.reservation.requestId}（请用原预占提交/释放或对账）",
            )
            is SpendReserveResult.AlreadySettled -> SpendVerdict.AlreadySettled(
                result.settlement,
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

    /**
     * 外发成功：提交预占（传 [reservation] 时按 requestId 幂等提交，可 [units] 部分提交）。
     * 传 [stepKey] 时走稳定子操作键去重；提交失败或抛异常一律回 [SpendSettleResult.Failed]
     * 并把预算钉在 FAIL_CLOSED（1526），绝不静默吞掉。
     */
    fun record(
        action: SpendAction,
        note: String,
        count: Int = 1,
        reservation: SpendReservation? = null,
        units: Int? = null,
        stepKey: String? = null,
    ): SpendSettleResult? {
        val cur = installed ?: return null
        val store = cur.store ?: return null
        if (reservation != null) {
            val result = try {
                if (stepKey != null) {
                    store.commitStep(reservation.requestId, stepKey, units ?: reservation.units, note)
                } else {
                    store.commit(reservation.requestId, units, note)
                }
            } catch (t: Throwable) {
                SpendSettleResult.Failed("预算提交异常：${t.javaClass.simpleName}")
            }
            if (result is SpendSettleResult.Failed) {
                statusFlow.value = SpendBudgetStatus(
                    SpendBudgetStatus.State.FAIL_CLOSED,
                    reason = "$SETTLE_FAILURE_HEAD：${result.reason}；未决预占待对账恢复，禁止新外发",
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

    /** 未决预占的审计入口（进程重启后仍从盘读出；不静默丢弃）。 */
    fun pendingReservations(): List<SpendReservation> =
        installed?.store?.pendingRows() ?: emptyList()

    fun pendingAuditLine(): String =
        installed?.store?.pendingAuditLine() ?: "外发花费预算未装配"

    fun consumedStepKeys(requestId: String): List<String> =
        installed?.store?.consumedStepKeys(requestId) ?: emptyList()

    /**
     * 未决预占恢复：对外部已发生的费用用 [SpendPendingRecovery.RETRY_COMMIT] 补记；
     * 仅当确认外部未发生费用时才用 [SpendPendingRecovery.RELEASE_UNFULFILLED]（必须写明对账依据）。
     * 所有未决预占清零后才把 FAIL_CLOSED 切回 ACTIVE，不允许「直接放行一次新外发」当恢复。
     */
    fun recoverPending(
        requestId: String,
        recovery: SpendPendingRecovery,
        note: String? = null,
    ): SpendSettleResult {
        val cur = installed
        val store = cur?.store ?: return SpendSettleResult.Failed("外发花费预算未装配")
        if (recovery == SpendPendingRecovery.RELEASE_UNFULFILLED && note.isNullOrBlank()) {
            return SpendSettleResult.Failed("释放未决预占必须写明对账依据，禁止无声释放")
        }
        val result = try {
            when (recovery) {
                SpendPendingRecovery.RETRY_COMMIT -> {
                    val remain = store.pendingRows().firstOrNull { it.requestId == requestId }?.units
                    if (remain == null) store.commit(requestId, null, note)
                    else store.commitStep(requestId, "recovery:$requestId", remain, note)
                }
                SpendPendingRecovery.RELEASE_UNFULFILLED -> store.release(requestId)
            }
        } catch (t: Throwable) {
            SpendSettleResult.Failed("预算恢复异常：${t.javaClass.simpleName}")
        }
        if (result is SpendSettleResult.Failed) {
            statusFlow.value = SpendBudgetStatus(
                SpendBudgetStatus.State.FAIL_CLOSED,
                reason = "$SETTLE_FAILURE_HEAD：${result.reason}；未决预占待对账恢复",
            )
        } else if (store.pendingRows().isEmpty() && cur.weights != null) {
            statusFlow.value = SpendBudgetStatus(
                SpendBudgetStatus.State.ACTIVE, source = cur.weights.source, asOf = cur.weights.asOf,
            )
        }
        return result
    }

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

    const val SETTLE_FAILURE_HEAD = "外部请求已成功，但预算记账失败"

    /** 工具/调用方可见的统一失败语义：不释放已发生费用、不允许当作可重试的新外发。 */
    fun settleFailureText(reason: String): String =
        "$SETTLE_FAILURE_HEAD：$reason。已发生的外部费用不会释放；本次不视为可重试的新外发，" +
            "请先对账/恢复未决预占（预算已拒绝外发）。"

    const val DEFAULT_UNIT_LABEL = "单位"
}

/** 未决预占的恢复决策（RETRY_COMMIT=外部已成功补记；RELEASE_UNFULFILLED=确认外部未发生费用才释放）。 */
internal enum class SpendPendingRecovery { RETRY_COMMIT, RELEASE_UNFULFILLED }
