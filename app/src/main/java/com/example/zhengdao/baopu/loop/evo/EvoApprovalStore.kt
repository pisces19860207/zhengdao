// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百六十九批返修 · 776 人批栏的 UI store（与 Compose 解耦，JVM 可直测）：
// · poll 周期重读待批账 ⇒ 后台 settle 新写的提案 / 启动恢复补写的单无需按钮 tick 也能出现；
// · approveClick / rejectClick 同卡在途再点直接吞掉（按钮同时 disabled），写盘只在注入的 IO 线程；
// · 写盘仍只调 EvoService.approveByUser / rejectByUser（人点才写，不自动批）。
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

/** 审批栏一块状态：待批卡、正在写盘的卡 id、最近一次人点结果。 */
internal data class EvoApprovalUiState(
    val cards: List<EvoPendingCard> = emptyList(),
    val busy: Set<String> = emptySet(),
    val note: String? = null,
)

internal class EvoApprovalStore(
    private val wsRoot: File,
    private val read: (File) -> List<EvoPendingCard> = { EvoApprovalUi.pending(it) },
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

    /** 重读待批卡（不碰 busy/note）。 */
    fun refresh() {
        val fresh = runCatching { read(wsRoot) }.getOrNull() ?: return
        _state.update { it.copy(cards = fresh) }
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
            var note = ""
            try {
                note = withContext(io) { perform(proposalId, approving) }
                val fresh = withContext(io) { runCatching { read(wsRoot) }.getOrNull() }
                _state.update { it.copy(cards = fresh ?: it.cards) }
            } finally {
                inFlight.remove(proposalId)
                _state.update { s -> s.copy(busy = s.busy - proposalId, note = note.ifEmpty { s.note }) }
            }
        }
        return true
    }

    private fun perform(proposalId: String, approving: Boolean): String {
        val at = nowMs()
        if (approving) {
            val result = approveFn(wsRoot, proposalId, at)
            return if (result.approved) "已批准：$proposalId" else "未批准：${result.fail?.cn ?: "不满足条件"}"
        }
        val ok = rejectFn(wsRoot, proposalId, at)
        return if (ok) "已驳回：$proposalId" else "未驳回：$proposalId"
    }

    companion object {
        const val POLL_MS: Long = 2_000L
    }
}
