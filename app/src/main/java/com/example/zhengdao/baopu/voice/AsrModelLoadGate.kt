// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu.voice

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 第 1493 批 · 内置模型加载的异步状态闭集（纯 JVM）。
 *
 * CHECKING / INSTALLING 是未完成态，`state` 故意为 null——界面只能按阶段说话，
 * 不许把「还在检查 / 还在安装」误报成「未安装 / 不可用」。
 */
internal enum class LocalModelPhase { CHECKING, INSTALLING, READY, UNAVAILABLE }

/** 一次加载的当前读数：未完成态没有 [state]；终态带真实 [AsrModelState]。 */
internal data class LocalModelStatus(
    val phase: LocalModelPhase,
    val state: AsrModelState? = null,
) {
    val installed: Boolean get() = phase == LocalModelPhase.READY

    /** 给只认识五态枚举的旧消费方（[SpeechPortSelector] 等）；未完成态按未装处理，绝不返回 SYSTEM。 */
    fun stateOrAbsent(): AsrModelState = state ?: AsrModelState.ABSENT

    companion object {
        val CHECKING = LocalModelStatus(LocalModelPhase.CHECKING)
        val INSTALLING = LocalModelStatus(LocalModelPhase.INSTALLING)
        val READY = LocalModelStatus(LocalModelPhase.READY, AsrModelState.READY)

        fun of(state: AsrModelState): LocalModelStatus =
            if (state == AsrModelState.READY) READY else LocalModelStatus(LocalModelPhase.UNAVAILABLE, state)
    }
}

/**
 * 第 1493 批 · 首启模型加载的唯一受管闸门。
 *
 * - [request] 非阻塞：只登记一次后台任务就返回，probe / install 一律在注入的 IO 调度器上跑；
 * - single-flight：同一时刻最多一轮检查／安装，重复调用直接忽略（同一次首启只装一次）；
 * - READY 结果在本进程复用：后续 request 不再 probe（不再 readBytes / SHA-256）；
 * - 失败不缓存为 READY：状态落到 UNAVAILABLE 并带真实原因，下一次 request 可重试；
 * - 异常留在闸内收成 UNAVAILABLE(CORRUPT)，不抛回 Compose / 主线程。
 */
internal class AsrModelLoadGate(
    io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val lock = Any()
    private val scope = CoroutineScope(SupervisorJob() + io)
    private val _status = MutableStateFlow(LocalModelStatus.CHECKING)
    val status: StateFlow<LocalModelStatus> = _status.asStateFlow()

    private var running = false
    private var ready = false

    /** 当前读数的同步快照（读内存，不碰磁盘）。 */
    fun snapshot(): LocalModelStatus = _status.value

    /**
     * 触发一轮检查／安装；立即返回是否真的起了新任务。
     * READY 已缓存或已有任务在跑时返回 false，不重复 probe / install。
     */
    fun request(
        probe: () -> AsrModelState,
        install: () -> AsrModelState,
    ): Boolean {
        synchronized(lock) {
            if (running || ready) return false
            running = true
            _status.value = LocalModelStatus.CHECKING
            scope.launch { runLoad(probe, install) }
            return true
        }
    }

    /**
     * 第 1494 批 · 显式失效：丢掉 READY 复用，下一次 [request] 必须重新 probe / install。
     * 只清进程内状态，不碰文件；运行中忽略（当前那轮结束时会落真实终态，不会被旧的 READY 覆盖）。
     */
    fun invalidate() {
        synchronized(lock) {
            if (running) return
            ready = false
            _status.value = LocalModelStatus.CHECKING
        }
    }

    /**
     * 第 1494 批 · 对 READY 缓存做一次轻量元数据复核（全程在 IO 调度器上，不占调用线程）。
     *
     * [stale] 为假 ⇒ 文件指纹没变：不 probe、不读字节、不算 SHA-256，原 READY 继续有效（本次只多几次元数据 stat）；
     * [stale] 为真 ⇒ 置 CHECKING 并走常规 probe →（必要时）install 重新完整校验；
     * 返回是否真的投出了复核任务（运行中或尚未 READY 时返回 false，保持单飞）。
     */
    fun refreshIfStale(
        stale: () -> Boolean,
        probe: () -> AsrModelState,
        install: () -> AsrModelState,
    ): Boolean {
        synchronized(lock) {
            if (running || !ready) return false
            running = true
        }
        scope.launch {
            val changed = runCatching { stale() }.getOrDefault(false)
            if (!changed) {
                synchronized(lock) { running = false }
                return@launch
            }
            synchronized(lock) {
                ready = false
                _status.value = LocalModelStatus.CHECKING
            }
            runLoad(probe, install)
        }
        return true
    }

    private fun runLoad(probe: () -> AsrModelState, install: () -> AsrModelState) {
        val result = runCatching {
            val before = probe()
            when (before) {
                AsrModelState.READY -> LocalModelStatus.READY
                AsrModelState.INCOMPATIBLE -> LocalModelStatus.of(before)
                else -> {
                    synchronized(lock) { _status.value = LocalModelStatus.INSTALLING }
                    LocalModelStatus.of(install())
                }
            }
        }.getOrElse { LocalModelStatus.of(AsrModelState.CORRUPT) }
        synchronized(lock) {
            running = false
            ready = result.installed
            _status.value = result
        }
    }
}
