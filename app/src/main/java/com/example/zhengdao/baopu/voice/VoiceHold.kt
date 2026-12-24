// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu.voice

/**
 * 第六百七十九批 · 微信式「按住说话」的纯 JVM 状态机。
 *
 * 它只做手势/计时/上限/取消区/中断这几件**确定性**的事，把真正的识别与文本落框
 * 继续交给 633/680/700 的 [VoiceSession]：按下 = start，松手 = finish，取消区/太短/
 * 中断 = cancel。会话相位、settle 幂等、12 秒探测、3 秒兜底、失败四档都原样不动。
 *
 * 硬线：本文件没有网络、没有文件、没有音频缓冲——样本只是 0..1 的振幅数字。
 */
internal object VoiceHoldLimits {
    /** < 0.8 秒算「太短了，按住说」；0.8 秒整是有效录音。 */
    const val MIN_MS = 800L

    /** 60 秒上限：到点自动收尾并转写，不再等手指。 */
    const val MAX_MS = 60_000L

    /** 计时条刷新步长。 */
    const val TICK_MS = 100L

    /** 波形只保留最近 N 根。 */
    const val WAVEFORM_BARS = 16

    /** 手指上滑多少 dp 进入取消区（UI 用 density 换成 px）。 */
    const val CANCEL_SLIDE_DP = 72
}

/** 录音条计时：mm:ss；负数归一为 00:00，不依赖 Locale。 */
internal object VoiceHoldClock {
    fun format(elapsedMs: Long): String {
        val totalSec = elapsedMs.coerceAtLeast(0L) / 1_000L
        val min = totalSec / 60L
        val sec = totalSec % 60L
        return two(min) + ":" + two(sec)
    }

    private fun two(value: Long): String = if (value < 10L) "0$value" else value.toString()
}

/**
 * 振幅归一：系统 RecognitionListener.onRmsChanged 的 rmsdB 常见 0..10，
 * 映射到 0..1 给波形用（超界钳住，不写任何音频数据）。
 */
internal object VoiceLevels {
    fun fromRms(rmsdB: Float): Float = (rmsdB / RMS_FULL_SCALE_DB).coerceIn(0f, 1f)

    private const val RMS_FULL_SCALE_DB = 10f
}

/** 取消区几何：屏幕 y 向下增大，所以当前 y 比起点小够阈值 = 上滑进入取消区。 */
internal object VoiceHoldZone {
    fun inCancelZone(startY: Float, currentY: Float, thresholdPx: Float): Boolean =
        thresholdPx > 0f && currentY <= startY - thresholdPx
}

/** 录音中断来源闭集。 */
internal enum class VoiceHoldInterrupt(val wire: String) {
    CALL("call"),
    BACKGROUND("background"),
}

/** 录音提示（不是四档识别失败，不占 [VoiceFailure] 闭集）。 */
internal enum class VoiceHoldNotice(val wire: String) {
    TOO_SHORT("too_short"),
    CANCELLED("cancelled"),
    INTERRUPTED_CALL("interrupted_call"),
    INTERRUPTED_BACKGROUND("interrupted_background"),
}

/** 录音条状态：波形样本与计时都从状态机推出来，界面不另存一份。 */
internal data class VoiceHoldState(
    val active: Boolean = false,
    val inCancelZone: Boolean = false,
    val elapsedMs: Long = 0L,
    val samples: List<Float> = emptyList(),
) {
    val timerText: String get() = VoiceHoldClock.format(elapsedMs)
}

/**
 * 「松手即发送」政策：默认关；从关到开必须二次确认；只有开启且本轮成功、无失败档、
 * 文本非空才允许发送。纯 JVM，可被 679 行为测试直接钉住。
 */
internal object VoiceSendPolicy {
    const val DEFAULT_ENABLED = false

    fun normalize(raw: Boolean?): Boolean = raw == true

    /** 只在「关 → 开」时需要弹窗二次确认；关闭永远直接生效。 */
    fun needsConfirm(current: Boolean, target: Boolean): Boolean = !current && target

    fun shouldAutoSend(enabled: Boolean, success: Boolean, failure: VoiceFailure?, text: String): Boolean =
        enabled && success && failure == null && text.isNotBlank()
}

/**
 * 按住说话状态机。回调全部注入，方便单测手摇时钟与假定时器：
 * - 按下：先问 [startSession] 成不成（权限/能力/已有会话时返回 false ⇒ 录音条不出现）；
 * - 上滑：[move] 只改取消区标记，界面据此高亮；
 * - 松手：取消区 ⇒ cancel 整段丢弃；< 0.8s ⇒ cancel ＋ TOO_SHORT；否则 finish 交给会话；
 * - 60 秒：到点自动 finish 并转写；
 * - 来电/切后台：[interrupt] 自动 cancel 并给提示；
 * - 会话被看门狗收口 ⇒ 装配层调用 [abort] 把录音条收起，避免假「还在录」。
 */
internal class VoiceHoldMachine(
    private val clock: () -> Long,
    private val scheduler: VoiceScheduler,
    private val startSession: () -> Boolean,
    private val finishSession: () -> Unit,
    private val cancelSession: () -> Unit,
    private val onState: (VoiceHoldState) -> Unit,
    private val onNotice: (VoiceHoldNotice) -> Unit,
    private val minMs: Long = VoiceHoldLimits.MIN_MS,
    private val maxMs: Long = VoiceHoldLimits.MAX_MS,
    private val tickMs: Long = VoiceHoldLimits.TICK_MS,
    private val maxBars: Int = VoiceHoldLimits.WAVEFORM_BARS,
) {
    private var active = false
    private var inCancel = false
    private var startedAt = 0L
    private var elapsed = 0L
    private val samples = ArrayDeque<Float>()
    private var tickTask: Cancellable? = null
    private var maxTask: Cancellable? = null

    val isActive: Boolean get() = active

    /** 按下开始。返回 true 表示识别会话真的起来了，录音条应显示。 */
    fun press(): Boolean {
        if (active) return false
        if (!startSession()) return false
        active = true
        inCancel = false
        startedAt = clock()
        elapsed = 0L
        samples.clear()
        publish()
        maxTask = scheduler.post(maxMs) { onMaxReached() }
        scheduleTick()
        return true
    }

    /** 手指移动：只更新是否进入取消区。 */
    fun move(inZone: Boolean) {
        if (!active || inCancel == inZone) return
        inCancel = inZone
        publish()
    }

    /** 松手：收口路径由当前是否在取消区与录音时长决定。 */
    fun release() {
        if (!active) return
        val spent = elapsedNow()
        val cancelled = inCancel
        stopTimers()
        active = false
        inCancel = false
        elapsed = spent
        publish()
        when {
            cancelled -> {
                cancelSession()
                onNotice(VoiceHoldNotice.CANCELLED)
            }
            spent < minMs -> {
                cancelSession()
                onNotice(VoiceHoldNotice.TOO_SHORT)
            }
            else -> finishSession()
        }
    }

    /** 来电/切后台/锁屏：只有正在录时才取消并提示，空闲时收到不打扰用户。 */
    fun interrupt(reason: VoiceHoldInterrupt) {
        if (!active) return
        val spent = elapsedNow()
        stopTimers()
        active = false
        inCancel = false
        elapsed = spent
        publish()
        cancelSession()
        onNotice(noticeOf(reason))
    }

    /** 会话被看门狗/识别端收口时由装配层调用：收条但不重复 cancel。 */
    fun abort() {
        if (!active) return
        stopTimers()
        active = false
        inCancel = false
        elapsed = elapsedNow()
        publish()
    }

    /** 识别端振幅（0..1）：只留最近 [maxBars] 根给波形。 */
    fun amplitude(level: Float) {
        if (!active) return
        if (samples.size >= maxBars) samples.removeFirst()
        samples.addLast(level.coerceIn(0f, 1f))
        publish()
    }

    /** 页面销毁兜底：撤定时器、收条，不把 Timer 留在主线程 Looper 上。 */
    fun dispose() {
        stopTimers()
        if (active) {
            active = false
            inCancel = false
            publish()
        }
    }

    private fun elapsedNow(): Long = (clock() - startedAt).coerceAtLeast(0L)

    private fun scheduleTick() {
        tickTask = scheduler.post(tickMs) {
            if (!active) return@post
            elapsed = elapsedNow()
            publish()
            scheduleTick()
        }
    }

    private fun onMaxReached() {
        if (!active) return
        stopTimers()
        active = false
        inCancel = false
        elapsed = minOf(elapsedNow(), maxMs)
        publish()
        finishSession()
    }

    private fun stopTimers() {
        tickTask?.cancel()
        tickTask = null
        maxTask?.cancel()
        maxTask = null
    }

    private fun publish() {
        onState(VoiceHoldState(active, inCancel, elapsed, samples.toList()))
    }

    private fun noticeOf(reason: VoiceHoldInterrupt): VoiceHoldNotice = when (reason) {
        VoiceHoldInterrupt.CALL -> VoiceHoldNotice.INTERRUPTED_CALL
        VoiceHoldInterrupt.BACKGROUND -> VoiceHoldNotice.INTERRUPTED_BACKGROUND
    }
}