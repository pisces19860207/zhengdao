// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百六十九批返修 · 776 人批栏的 UI store（与 Compose 解耦，JVM 可直测）：
// · poll 周期重读待批账 ⇒ 后台 settle 新写的提案 / 启动恢复补写的单无需按钮 tick 也能出现；
// · approveClick / rejectClick 同卡在途再点直接吞掉（按钮同时 disabled），写盘只在注入的 IO 线程；
// · 写盘仍只调 EvoService.approveByUser / rejectByUser（人点才写，不自动批）；
// · 1510：UI 提示一律取 EvoApproveResult.uiNote（与账态同源），中间态在恢复补齐后翻成终态；
// · 1522：中间态翻终态必须按 proposalId 核对全部审计缺陷，只有审计全干净才算「已批准并生效」。
package com.example.zhengdao.baopu.loop.evo

import com.example.zhengdao.baopu.science.time.RealClock
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 审批栏一块状态：待批卡、正在写盘的卡 id、最近一次人点结果、等待恢复的提案 id、读取失败态。 */
internal data class EvoApprovalUiState(
    val cards: List<EvoPendingCard> = emptyList(),
    val busy: Set<String> = emptySet(),
    val note: String? = null,
    /** 1510：决定已落账但后续写未齐、等待恢复/生效的提案 id。 */
    val pendingRecovery: Set<String> = emptySet(),
    /** 1511：读取失败/账本损坏的明确错误；非 null 时严禁显示「无待批/0 条」。 */
    val readFailure: EvoReadResult.Failure<*>? = null,
)

internal class EvoApprovalStore(
    private val wsRoot: File,
    private val read: (File) -> EvoReadResult<List<EvoPendingCard>> = { EvoApprovalUi.pending(it) },
    private val approveFn: (File, String, Long) -> EvoApproveResult =
        { root, id, at -> EvoService.approveByUser(root, id, at) },
    private val rejectFn: (File, String, Long) -> Boolean =
        { root, id, at -> EvoService.rejectByUser(root, id, at) },
    private val nowMs: () -> Long = { RealClock.nowMillis() },
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val _state = MutableStateFlow(EvoApprovalUiState())
    val state: StateFlow<EvoApprovalUiState> = _state
    private val inFlight = ConcurrentHashMap.newKeySet<String>()

    /** 1511：把一次读取结果落到 UI 状态；只有 Success 才允许清空错误并显示空账。 */
    private fun applyRead(s: EvoApprovalUiState, result: EvoReadResult<List<EvoPendingCard>>): EvoApprovalUiState =
        when (result) {
            is EvoReadResult.Success -> reconcile(s).copy(cards = result.data, readFailure = null)
            is EvoReadResult.Failure -> s.copy(cards = emptyList(), readFailure = result)
        }

    /** 重读待批卡，并核对中间态是否已由启动/收工恢复补齐（不碰 busy）。 */
    fun refresh() {
        _state.update { applyRead(it, read(wsRoot)) }
    }

    /** 1511：UI 点「重试」时立刻在 IO 线程重读；成功清错误态，失败维持可重试错误。 */
    fun retryRead(scope: CoroutineScope) {
        scope.launch { withContext(io) { refresh() } }
    }

    /**
     * 1510＋1522：此前报「等待恢复/生效」的单只有该 proposalId 在审计里**没有任何缺陷**才翻终态；
     * 全部五类 [EvoTxnDefect] 都算不干净（含生效参数不符/重复生效/无批准生效），
     * 任一缺陷或审计读异常都保留 pendingRecovery 中间态，绝不静默终态化。
     */
    private fun reconcile(s: EvoApprovalUiState): EvoApprovalUiState {
        if (s.pendingRecovery.isEmpty()) return s
        val audit = runCatching { EvoApprovalTxn.audit(EvoLedger(wsRoot)) }
            .getOrNull() ?: return s
        val defective = s.pendingRecovery.filter { id ->
            audit.findings.any { it.proposalId == id }
        }.toSet()
        val settled = s.pendingRecovery - defective
        if (settled.isEmpty()) return s
        return s.copy(
            pendingRecovery = defective,
            note = "已批准并生效：${settled.first()}（恢复完成）",
        )
    }

    /** 首读＋周期重读：每轮读盘在注入的 [io] 上，主线程不读盘；新单无需任何点击就能出现。 */
    suspend fun poll(intervalMs: Long = POLL_MS, delayNext: suspend (Long) -> Unit = { delay(it) }) {
        while (currentCoroutineContext().isActive) {
            withContext(io) { refresh() }
            delayNext(intervalMs)
        }
    }

    /** 真人点「批准」；同卡已有请求在途 ⇒ false（第二次点击被吞）。 */
    fun approveClick(proposalId: String, scope: CoroutineScope): Boolean = click(proposalId, scope, true)

    /** 真人点「驳回」；同样防重入。 */
    fun rejectClick(proposalId: String, scope: CoroutineScope): Boolean = click(proposalId, scope, false)

    private fun click(proposalId: String, scope: CoroutineScope, approving: Boolean): Boolean {
        if (!inFlight.add(proposalId)) return false
        _state.update { it.copy(busy = it.busy + proposalId) }
        scope.launch {
            var outcome = ClickOutcome("")
            var fresh: EvoReadResult<List<EvoPendingCard>>? = null
            try {
                outcome = withContext(io) { perform(proposalId, approving) }
                fresh = withContext(io) { read(wsRoot) }
            } finally {
                inFlight.remove(proposalId)
                _state.update { s ->
                    val merged = if (outcome.pendingRecovery) s.pendingRecovery + proposalId else s.pendingRecovery
                    val base = s.copy(
                        busy = s.busy - proposalId,
                        note = outcome.note.ifEmpty { s.note },
                        pendingRecovery = merged,
                    )
                    val r = fresh
                    if (r == null) reconcile(base) else applyRead(base, r)
                }
            }
        }
        return true
    }

    private data class ClickOutcome(val note: String, val pendingRecovery: Boolean = false)

    private fun perform(proposalId: String, approving: Boolean): ClickOutcome {
        val at = nowMs()
        if (approving) {
            val result = approveFn(wsRoot, proposalId, at)
            return ClickOutcome(
                note = result.uiNote(proposalId),
                pendingRecovery = result.state == EvoApproveState.DECISION_RECORDED_PENDING_RECOVERY,
            )
        }
        val ok = rejectFn(wsRoot, proposalId, at)
        return ClickOutcome(if (ok) "已驳回：$proposalId" else "未驳回：$proposalId")
    }

    companion object {
        const val POLL_MS: Long = 2_000L
    }
}
