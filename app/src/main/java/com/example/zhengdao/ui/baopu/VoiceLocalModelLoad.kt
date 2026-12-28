// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.ui.baopu

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.example.zhengdao.baopu.voice.AsrModelLoadGate
import com.example.zhengdao.baopu.voice.LocalModelStatus
import kotlinx.coroutines.flow.StateFlow

/**
 * 第 1493 批 · 进程级唯一模型加载闸：Composer 与设置卡共用同一份状态与同一次安装。
 * 只持有纯 JVM 闸门，不持有 Context；生命周期不绑页面，切页不会把进行中的安装掐断。
 */
internal object VoiceLocalModelGate {
    val gate: AsrModelLoadGate by lazy { AsrModelLoadGate() }
}

/**
 * 单个页面绑定的受管加载句柄：复用进程闸门，只带上本页的安装器。
 * `requestLoad()` 非阻塞，真正的 probe / 解压 / SHA-256 在闸门的 IO 调度器上执行。
 */
internal class LocalModelLoadBinding(
    private val installer: AsrModelInstaller,
    private val gate: AsrModelLoadGate,
) {
    val status: StateFlow<LocalModelStatus> get() = gate.status

    /** 内存快照（不读盘）；语音启动判据与界面都读它，避免每次组合/每次 start 重新 SHA。 */
    fun snapshot(): LocalModelStatus = gate.snapshot()

    /** 受管加载唯一入口：同一次首启单飞；READY 后直接返回；失败后再次调用即重试。 */
    fun requestLoad() {
        gate.request(
            probe = { installer.probe() },
            install = { installer.installMissing() },
        )
    }

    /**
     * 第 1494 批 · 文件元数据复核（IO 上跑，不占组合/主线程）：READY 后文件被删 / 尺寸或修改时间变了，
     * 才失效并重新完整 SHA-256 校验；没变则连字节都不读、不重算哈希。
     */
    fun refreshIfStale() {
        gate.refreshIfStale(
            stale = { installer.isStateStale() },
            probe = { installer.probe() },
            install = { installer.installMissing() },
        )
    }

    /** 第 1494 批 · 显式刷新（用户重试 / 重新安装后）：作废状态缓存与 READY 复用，下一次重新完整校验。 */
    fun forceRefresh() {
        installer.invalidateState()
        gate.invalidate()
        requestLoad()
    }
}

/**
 * 第 1493 批 · 语音页（输入框 / 设置卡）唯一受管入口。
 * 组合期只做内存态订阅与一次非阻塞触发，不在主线程解压、复制或算 SHA-256。
 */
@Composable
internal fun rememberLocalModelLoad(ctx: Context): LocalModelLoadBinding {
    val app = ctx.applicationContext
    val binding = remember(app) {
        LocalModelLoadBinding(AsrModelInstaller(app), VoiceLocalModelGate.gate)
    }
    // 1494：进入页面时先做一次元数据复核（IO 上跑；指纹没变不读字节），再走常规受管请求。
    LaunchedEffect(binding) { binding.refreshIfStale() }
    LaunchedEffect(binding) { binding.requestLoad() }
    return binding
}
