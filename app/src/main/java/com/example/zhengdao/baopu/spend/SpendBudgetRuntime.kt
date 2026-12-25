// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百一十七批 · 外发花费预算的进程级接线口（零 Android 依赖，JVM 直测）。
//
// 为什么要有这一层：三类外发路径（GenerateImageTool / PortraitAppearanceTool / EvalHarness）
// 都在工具/评测线程里执行，各自不该再造一份账本与权重表。装配层（BaopuRuntime）启动时装一次
// [install]；三处外发前统一调 [guard]，真发出时统一调 [record]。
//
// 没安装（单测/未装配进程）⇒ [guard] 放行、[record] 不记、[summaryLine] 返回 null，
// 旧路径逐字不变（与 689 StateSummaryWiring「没接线一个字不加」同口径）。
package com.example.zhengdao.baopu.spend

import com.example.zhengdao.baopu.science.time.RealClock
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

internal object SpendBudgetRuntime {

    data class SpendRuntimeState(
        val store: SpendBudgetStore,
        val weights: SpendWeights,
        val now: () -> Long,
        val zone: ZoneId,
    )

    @Volatile
    private var installed: SpendRuntimeState? = null

    /** 最近一张「预算已用尽」卡（UI 监听它出卡；不自动消失，等用户关或下一次出卡覆盖）。 */
    private val exhaustedCard = MutableStateFlow<SpendExhaustedCard?>(null)
    val card: StateFlow<SpendExhaustedCard?> get() = exhaustedCard

    fun install(
        store: SpendBudgetStore,
        weights: SpendWeights,
        now: () -> Long = { RealClock.nowMillis() },
        zone: ZoneId = ZoneId.systemDefault(),
    ) {
        installed = SpendRuntimeState(store, weights, now, zone)
    }

    /** 单测隔离用：拔掉接线并清掉卡（拔掉后三处外发闸回到「不拦」的老行为）。 */
    fun resetForTest() {
        installed = null
        exhaustedCard.value = null
    }

    fun isInstalled(): Boolean = installed != null

    /** 每次外发前查预算；超预算 ⇒ 记一张卡并回 [SpendVerdict.Blocked]（调用方必须停手、不许外发）。 */
    fun guard(action: SpendAction, count: Int = 1): SpendVerdict {
        val cur = installed ?: return SpendVerdict.Allow(0)
        val verdict = SpendGate.check(cur.store, cur.weights, action, count, cur.now(), cur.zone)
        if (verdict is SpendVerdict.Blocked) exhaustedCard.value = verdict.card
        return verdict
    }

    /** 外发真发生（请求即将发出/已发出）时记一行 usage：单位数来自权重表，动作名来自 [action]。 */
    fun record(action: SpendAction, note: String, count: Int = 1) {
        val cur = installed ?: return
        val n = if (count < 1) 1 else count
        cur.store.record(action, cur.weights.weightOf(action) * n, note, cur.now())
    }

    /** 状态摘要读数（689 那份摘要的同一根：读的是这一份账本；没安装⇒null⇒摘要不插这一段）。 */
    fun summaryLine(): String? {
        val cur = installed ?: return null
        return runCatching { cur.store.summaryLine(cur.now(), cur.zone, cur.weights.unitLabel) }.getOrNull()
    }

    fun unitLabel(): String = installed?.weights?.unitLabel ?: DEFAULT_UNIT_LABEL

    fun dismissCard() {
        exhaustedCard.value = null
    }

    const val DEFAULT_UNIT_LABEL = "单位"
}