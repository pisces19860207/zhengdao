// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.ui.baopu

import android.Manifest
import android.content.Context
import android.media.AudioManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.zhengdao.baopu.voice.ChannelSwitch
import com.example.zhengdao.baopu.voice.LocalModelStatus
import com.example.zhengdao.baopu.voice.SpeechPortSelector
import com.example.zhengdao.baopu.voice.SpeechSessionPort
import com.example.zhengdao.baopu.voice.VoiceChannels
import com.example.zhengdao.baopu.voice.VoiceCause
import com.example.zhengdao.baopu.voice.VoiceDecision
import com.example.zhengdao.baopu.voice.VoiceDraft
import com.example.zhengdao.baopu.voice.VoiceFailure
import com.example.zhengdao.baopu.voice.VoiceGate
import com.example.zhengdao.baopu.voice.VoiceHoldInterrupt
import com.example.zhengdao.baopu.voice.VoiceHoldMachine
import com.example.zhengdao.baopu.voice.VoiceHoldNotice
import com.example.zhengdao.baopu.voice.VoiceHoldState
import com.example.zhengdao.baopu.voice.VoiceLedger
import com.example.zhengdao.baopu.voice.VoiceMode
import com.example.zhengdao.baopu.voice.VoiceOutcome
import com.example.zhengdao.baopu.voice.VoicePhase
import com.example.zhengdao.baopu.voice.VoicePrefs
import com.example.zhengdao.baopu.voice.VoiceProbe
import com.example.zhengdao.baopu.voice.VoiceRetryPolicy
import com.example.zhengdao.baopu.voice.VoiceSendPolicy
import com.example.zhengdao.baopu.voice.VoiceSession
import com.example.zhengdao.baopu.voice.VoiceSource
import kotlinx.coroutines.delay

/** 语音输入在 Composer 里的唯一接线面（状态 + 动作，不含发送）。 */
internal data class VoiceUi(
    val granted: Boolean,
    val deniedBefore: Boolean,
    /** 「正在听 / 正在收尾」只认这一个相位，不再另存一个布尔量。 */
    val phase: VoicePhase,
    val mode: VoiceMode,
    val source: VoiceSource,
    val decision: VoiceDecision,
    val systemInstalled: Boolean,
    /** 最近一次失败（四档闭集）；null = 这一轮没有失败。 */
    val failure: VoiceFailure?,
    /** 最近一次探测读数（12 秒零回调才有）；界面据此选「12 秒内无回调」那句文案。 */
    val probe: VoiceProbe?,
    /** 连续失败次数；到了 [VoiceRetryPolicy.LIMIT] 就只留手动入口（[VoiceRetryPolicy.gaveUp]）。 */
    val streak: Int,
    /** 「切换识别通道」入口；693 接上后按 [localStatus] 与模型是否就绪决定能不能点。 */
    val channelSwitch: ChannelSwitch,
    /** 第六百七十九批：按住说话的录音条状态（波形 / 计时 / 取消区）。 */
    val hold: VoiceHoldState,
    /** 679：太短 / 已取消 / 来电或切后台中断的提示（不是失败档）。 */
    val holdNotice: VoiceHoldNotice?,
    /** 679：失败细分原因（识别不可用 / 网络不可用 / 无中文包）。 */
    val cause: VoiceCause?,
    /** 1493：内置离线模型的受管异步状态（检查中／安装中／READY／不可用）；READY 才允许本地档起步。 */
    val localStatus: LocalModelStatus,
    val onStart: () -> Unit,
    val onStop: () -> Unit,
    val onCancel: () -> Unit,
    val onHoldStart: () -> Unit,
    val onHoldMove: (Boolean) -> Unit,
    val onHoldRelease: () -> Unit,
    val onInterrupt: (VoiceHoldInterrupt) -> Unit,
    val onUseKeyboard: () -> Unit,
    val onRequestPermission: () -> Unit,
    val onSwitchChannel: () -> Unit,
    val noteUserEdit: (String) -> Unit,
)

/**
 * 一轮会话的持有者；[VoiceSession] 只管文本、账与相位，不认识 Compose。
 *
 * 第六百八十批：相位与失败都由会话回调**推**过来，本类不自己维护「在听」的副本——
 * 副本一多，就会出现「会话已经死了、界面还在正在听」的 G-673-2 式错位。
 * 第七百批：探测读数也由会话推过来，本类不自己数回调（数两遍必有一遍是错的）。
 * 第六百七十九批：按住说话的计时/取消区/中断交给纯 JVM [VoiceHoldMachine]，
 * 它只调用本类的 start/finish/cancel——不另造一套会话状态。
 */
internal class VoiceController(
    private val ports: SpeechPortSelector,
    private val scheduler: MainHandlerScheduler,
    private val onText: (String) -> Unit,
    private val onPhase: (VoicePhase) -> Unit,
    private val onFailure: (VoiceFailure?) -> Unit,
    private val onProbe: (VoiceProbe) -> Unit = {},
    private val onCause: (VoiceCause?) -> Unit = {},
    private val onOutcome: (VoiceOutcome) -> Unit = {},
    private val onHoldState: (VoiceHoldState) -> Unit = {},
    private val onHoldNotice: (VoiceHoldNotice) -> Unit = {},
    private val clock: () -> Long = { System.currentTimeMillis() },
    /** 1495：启动前置读数全部按需注入；生产由 [rememberVoiceBridge] 指向真实引擎，单测可挂计数探针。 */
    private val granted: () -> Boolean,
    private val systemAvailable: () -> Boolean,
    private val ledger: () -> VoiceLedger?,
) {
    private var session: VoiceSession? = null
    private var holdSource: VoiceSource = VoiceSource.SYSTEM
    private var holdBaseline: String = ""

    private val hold = VoiceHoldMachine(
        clock = clock,
        scheduler = scheduler,
        startSession = { start(holdSource, holdBaseline) },
        finishSession = { finish() },
        cancelSession = { cancel() },
        onState = onHoldState,
        onNotice = onHoldNotice,
    )

    /** 按住说话：按下开录；前置失败（权限/能力/已有会话）时返回 false，录音条不出现。 */
    fun holdPress(source: VoiceSource, baseline: String): Boolean {
        holdSource = source
        holdBaseline = baseline
        return hold.press()
    }

    fun holdMove(inZone: Boolean) = hold.move(inZone)

    fun holdRelease() = hold.release()

    /** 来电/切后台：只有正在录时才取消并提示。 */
    fun interrupt(reason: VoiceHoldInterrupt) = hold.interrupt(reason)

    fun start(source: VoiceSource, baseline: String): Boolean {
        if (session?.active == true) return false
        // 693：本地档坏/缺 ⇒ portFor 返回 null，本轮直接拒绝起步，绝不改走系统 ASR。
        val port = ports.portFor(source) ?: return false
        // 1495：把可用性探针按引用传给惰性判据，LOCAL 档一次都不求值（systemAvailable 不 solo 调用）。
        val blocked = ports.blockedFor(source, granted(), systemAvailable)
        val blockedCause = if (source == VoiceSource.SYSTEM && blocked == VoiceFailure.NO_RESPONSE) {
            VoiceCause.SYSTEM_UNAVAILABLE
        } else {
            VoiceCause.NONE
        }
        val next = VoiceSession(
            draft = VoiceDraft(baseline),
            port = port,
            source = source,
            ledger = ledger(),
            clock = clock,
            scheduler = scheduler,
            onText = onText,
            onPhase = onPhase,
            onSettled = { failure ->
                // 会话自己收口（12 秒探测 / 识别端报错）时也收掉录音条，不许假装还在录。
                hold.abort()
                onFailure(failure)
            },
            onProbe = onProbe,
            onCause = { cause -> onCause(cause) },
            onOutcome = onOutcome,
            onAmplitudeLevel = { level -> hold.amplitude(level) },
        )
        session = next
        return next.start(blocked, blockedCause)
    }

    fun finish() {
        session?.finish()
    }

    fun cancel() {
        session?.cancel()
    }

    fun noteUserEdit(newText: String) {
        session?.noteUserEdit(newText)
    }

    /** 页面销毁时兜底：正在听就整段丢弃，别把半截文字留在输入框；定时器全撤。 */
    fun dispose() {
        hold.dispose()
        if (session?.active == true) session?.cancel()
    }
}

@Composable
internal fun rememberVoiceBridge(
    onText: (String) -> Unit,
    currentText: () -> String,
    focusInput: () -> Unit = {},
    onAutoSend: (String) -> Unit = {},
): VoiceUi {
    val ctx = LocalContext.current
    val engine = remember { AndroidSpeechEngine(ctx.applicationContext) }
    val scheduler = remember { MainHandlerScheduler() }
    val sink = rememberUpdatedState(onText)
    val baseline = rememberUpdatedState(currentText)
    val focusInputState = rememberUpdatedState(focusInput)
    val autoSend = rememberUpdatedState(onAutoSend)

    var granted by remember { mutableStateOf(engine.granted()) }
    var deniedBefore by remember { mutableStateOf(false) }
    var phase by remember { mutableStateOf(VoicePhase.IDLE) }
    var failure by remember { mutableStateOf<VoiceFailure?>(null) }
    var probe by remember { mutableStateOf<VoiceProbe?>(null) }
    var cause by remember { mutableStateOf<VoiceCause?>(null) }
    var streak by remember { mutableIntStateOf(0) }
    var mode by remember { mutableStateOf(VoicePrefs.getMode(ctx)) }
    var source by remember { mutableStateOf(VoicePrefs.getSource(ctx)) }
    var hold by remember { mutableStateOf(VoiceHoldState()) }
    var holdNotice by remember { mutableStateOf<VoiceHoldNotice?>(null) }
    // 1493：首启检查／解压／SHA-256 走唯一受管异步入口；组合期只读内存态，不在主线程碰模型文件。
    val localLoad = rememberLocalModelLoad(ctx)
    val localStatus by localLoad.status.collectAsState()
    val localEngine = rememberLocalAsr(ctx, engine, localStatus)
    val ports = remember(engine, localEngine, localLoad) {
        SpeechPortSelector(
            systemPort = engine,
            localPort = localEngine,
            // 1493/1494：启动判据读受管加载的内存快照，不再每次 start 重新 readBytes + SHA-256。
            localState = { localLoad.snapshot().stateOrAbsent() },
        )
    }

    // 与相机权限同款房型：回执不信 result，重读系统状态（部分 ROM 会静默掉弹窗）。
    val requestMic = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { result ->
        granted = engine.granted()
        deniedBefore = !result && !granted
    }

    val controller = remember(engine, ports, scheduler) {
        VoiceController(
            ports = ports,
            scheduler = scheduler,
            onText = { sink.value(it) },
            onPhase = { phase = it },
            onFailure = { f ->
                // 连着两次不成 ⇒ 不再自动重试（判据⑤）；手动入口不受这条限制。
                streak = VoiceRetryPolicy.nextStreak(streak, f)
                failure = f
                if (f == null) {
                    probe = null
                    cause = null
                }
            },
            onProbe = { probe = it },
            onCause = { cause = it },
            onOutcome = { outcome ->
                // 默认关：读同一偏好键；只有用户二次确认开启且本轮成功才走 onAutoSend。
                if (VoiceSendPolicy.shouldAutoSend(
                        enabled = VoicePrefs.getSendOnRelease(ctx),
                        success = outcome.success,
                        failure = outcome.failure,
                        text = outcome.text,
                    )
                ) {
                    autoSend.value(outcome.text)
                }
            },
            onHoldState = { hold = it },
            onHoldNotice = { holdNotice = it },
            // 1495：可用性探测以 lambda 传入（非提前求值），只在 SYSTEM 分支里真正调用。
            granted = { engine.granted() },
            systemAvailable = { engine.available() },
            ledger = { engine.ledger() },
        )
    }
    val latestLocalEngine by rememberUpdatedState(localEngine)
    // 1493：本地模型异步 READY 会让 ports/controller 换代；旧 controller 换代即 dispose，别漏定时器。
    DisposableEffect(controller) {
        onDispose { controller.dispose() }
    }
    DisposableEffect(engine) {
        onDispose {
            engine.release()
            latestLocalEngine?.release()
        }
    }

    // G-673-2：`pm revoke` 之后不杀进程，进程里的旧读数会让按钮「看着还能用」。
    // 每次回到前台重读一次真实权限；被撤掉就立刻灰掉并给引导。
    // 679：切后台 / 锁屏（ON_STOP）时正在录的按住说话自动取消并提示。
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, engine) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    val now = engine.granted()
                    if (now != granted) granted = now
                    if (now) deniedBefore = false
                    // 1494：回前台时做一次轻量元数据复核（IO 上跑）；文件未变不读字节不重算 SHA，变了才重校验。
                    localLoad.refreshIfStale()
                }
                Lifecycle.Event.ON_STOP -> controller.interrupt(VoiceHoldInterrupt.BACKGROUND)
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    // 679：来电（振铃/通话模式）无权限监听：只读系统音频模式变化，不碰电话状态权限。
    CallInterruptEffect(ctx, controller)

    // 失败文案不常驻：说清楚就撤，免得盖住后面真正的引导行。
    LaunchedEffect(failure) {
        if (failure != null) {
            delay(FAILURE_NOTE_MS)
            failure = null
        }
    }
    // 679：太短 / 已取消 / 中断提示同样不常驻。
    AutoClearHoldNotice(holdNotice) { holdNotice = null }

    // 按住说话：开始前同样重读权限，不信任旧 decision；不通过就只给权限档，不偷偷开录。
    val beginVoice: (Boolean) -> Unit = { isHold ->
        granted = engine.granted()
        probe = null
        cause = null
        holdNotice = null
        if (!granted) {
            deniedBefore = true
            failure = VoiceFailure.PERMISSION
        } else {
            failure = null
            if (isHold) {
                controller.holdPress(source, baseline.value())
            } else {
                controller.start(source, baseline.value())
            }
        }
    }

    // 本地档要两条线同时成立：模型装好且 sha256 校验过（693）＋ 通道接上了（700 的闸）。
    val localInstalled = localStatus.installed
    val localUsable = localInstalled && VoiceChannels.LOCAL_CHANNEL_WIRED
    val decision = VoiceGate.decide(source, granted, engine.available(), localUsable)
    val channelSwitch = VoiceChannels.switchFrom(source, localInstalled)
    return VoiceUi(
        granted = granted,
        deniedBefore = deniedBefore,
        phase = phase,
        mode = mode,
        source = source,
        decision = decision,
        // 1493：原本这里每次都 engine.installed() → modelInstaller.state() 全量 readBytes+SHA；
        // 现在读受管加载的内存态，组合期不再有重 IO。
        systemInstalled = localInstalled,
        failure = failure,
        probe = probe,
        streak = streak,
        channelSwitch = channelSwitch,
        hold = hold,
        holdNotice = holdNotice,
        cause = cause,
        localStatus = localStatus,
        onStart = { beginVoice(false) },
        onStop = { controller.finish() },
        onCancel = { controller.cancel() },
        onHoldStart = { beginVoice(true) },
        onHoldMove = { inZone -> controller.holdMove(inZone) },
        onHoldRelease = { controller.holdRelease() },
        onInterrupt = { reason -> controller.interrupt(reason) },
        onUseKeyboard = {
            // 改用键盘：把语音失败/提示撤掉，焦点交还输入框并拉起系统键盘。
            failure = null
            probe = null
            cause = null
            holdNotice = null
            focusInputState.value()
        },
        onRequestPermission = { requestMic.launch(Manifest.permission.RECORD_AUDIO) },
        onSwitchChannel = {
            // 模块型没就绪时按钮是灰的，走不到这里；这一句就是唯一的显式切换口。
            if (channelSwitch.enabled) {
                VoicePrefs.setSource(ctx, channelSwitch.target)
                source = channelSwitch.target
                failure = null
                probe = null
            }
        },
        noteUserEdit = { controller.noteUserEdit(it) },
    )
}

/** 1493：模型没装好（含检查／安装中）时返回 null；独立成函数，避免 rememberVoiceBridge 圈复杂度到硬墙上限。 */
@Composable
private fun rememberLocalAsr(
    ctx: Context,
    engine: AndroidSpeechEngine,
    localStatus: LocalModelStatus,
): LocalSpeechEngine? = remember(localStatus.installed) {
    if (localStatus.installed) {
        LocalSpeechEngine(
            ctx = ctx.applicationContext,
            paths = engine.localPaths(),
            granted = { engine.granted() },
        )
    } else {
        null
    }
}

/** 录音提示（太短/已取消/中断）不常驻：到点自动撤，不让旧提示盖住新状态。 */
@Composable
private fun AutoClearHoldNotice(holdNotice: VoiceHoldNotice?, onClear: () -> Unit) {
    LaunchedEffect(holdNotice) {
        val notice = holdNotice ?: return@LaunchedEffect
        delay(HOLD_NOTICE_MS)
        if (holdNotice == notice) onClear()
    }
}

/** 来电中断：只看系统音频模式（振铃/通话/VoIP），不申请电话状态权限。 */
@Composable
private fun CallInterruptEffect(ctx: Context, controller: VoiceController) {
    val audioManager = remember {
        runCatching { ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }.getOrNull()
    }
    DisposableEffect(audioManager) {
        val listener = object : AudioManager.OnModeChangedListener {
            override fun onModeChanged(mode: Int) {
                val inCall = mode == AudioManager.MODE_RINGTONE ||
                    mode == AudioManager.MODE_IN_CALL ||
                    mode == AudioManager.MODE_IN_COMMUNICATION
                if (inCall) controller.interrupt(VoiceHoldInterrupt.CALL)
            }
        }
        if (audioManager != null) {
            runCatching {
                audioManager.addOnModeChangedListener(ContextCompat.getMainExecutor(ctx), listener)
            }
        }
        onDispose {
            if (audioManager != null) {
                runCatching { audioManager.removeOnModeChangedListener(listener) }
            }
        }
    }
}

/** 失败文案停留时长：够读完一句，又不至于一直挂在那儿。 */
private const val FAILURE_NOTE_MS = 6_000L

/** 679 录音提示停留时长：太短/已取消/中断说清就撤。 */
private const val HOLD_NOTICE_MS = 4_000L
