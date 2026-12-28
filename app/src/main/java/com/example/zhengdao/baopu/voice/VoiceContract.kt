// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu.voice

/**
 * 第六百三十三批 · 语音输入的闭集契约。
 *
 * 口径（派工单 §一，不许加档）：识别来源只有两档——系统自带 ASR（默认）与本地模型
 * （可选、未装则灰掉）；不引入第三档、不引入云端通道、不申请设备租约。
 * 隐私口径（1492 纠正）：
 * - SYSTEM（系统自带 ASR）：只承诺 App 侧不主动上传、音频只在内存缓冲、用完清零；
 *   `EXTRA_PREFER_OFFLINE` 只是偏好提示，不承诺系统识别器一定离线或绝不外传；
 * - LOCAL（sherpa-onnx）：内置离线、零网络，音频不离开设备（已核口径）；
 * - 两档共同：App 侧不落盘、不写进账或日志。
 */

/** 识别来源闭集。 */
internal enum class VoiceSource(val wire: String) {
    SYSTEM("system"),
    LOCAL("local"),
}

/** 交互两模式（设置里选）。 */
internal enum class VoiceMode(val wire: String) {
    HOLD("hold"),
    TAP("tap"),
}

/** 不可用原因闭集：按钮灰掉时必须有话说，不许静默失败。 */
internal enum class VoiceGuide {
    NONE,
    PERMISSION_DENIED,
    SYSTEM_UNAVAILABLE,
    LOCAL_NOT_INSTALLED,
}

internal data class VoiceDecision(val enabled: Boolean, val guide: VoiceGuide)

/**
 * 第六百八十批 · 失败四档（闭集，不许加第五档）。
 *
 * 派工单要求「四档失败文案」：每一档都必须有一句人话，且**都不许静默**——
 * 老代码 onError 只把输入框回滚、界面一声不响，用户以为「说了但没反应」。
 *
 * - [NOT_HEARD]：一个字都没收到（ERROR_NO_MATCH / 收尾超时且无 partial）；
 * - [NO_RESPONSE]：识别端根本没起来（未 ready、客户端/服务端/音频错）；
 * - [TIMEOUT]：停止后 3 秒没等到最终结果——**有 partial 就落地**，只是明说「没等到最终结果」；
 * - [PERMISSION]：麦克风权限被撤（含启动前置检查不通过）。
 */
internal enum class VoiceFailure(val wire: String) {
    NOT_HEARD("not_heard"),
    NO_RESPONSE("no_response"),
    TIMEOUT("timeout"),
    PERMISSION("permission"),
}

/**
 * 第六百七十九批 · 失败细分原因（**不是第五档失败**）。
 *
 * 四档闭集仍是 [VoiceFailure]；这里只给「未响应」这一档补一句具体原因：
 * 识别不可用 / 网络不可用 / 没有中文识别包。界面主文案仍按四档出，不扩档。
 */
internal enum class VoiceCause(val wire: String) {
    NONE("none"),
    SYSTEM_UNAVAILABLE("system_unavailable"),
    NETWORK_UNAVAILABLE("network_unavailable"),
    NO_CHINESE_PACK("no_chinese_pack"),
}

/**
 * 系统 SpeechRecognizer 错误码 → 四档失败闭集 ＋ 细分原因。
 *
 * 错误码数值来自 Android SDK（API 8 起为 1..11，API 31 加 12/13）：
 * 1 NETWORK_TIMEOUT、2 NETWORK、3 AUDIO、4 SERVER、5 CLIENT、6 SPEECH_TIMEOUT、7 NO_MATCH、
 * 8 RECOGNIZER_BUSY、9 INSUFFICIENT_PERMISSIONS、10 TOO_MANY_REQUESTS、11 SERVER_DISCONNECTED、
 * 12 LANGUAGE_NOT_SUPPORTED、13 LANGUAGE_UNAVAILABLE。
 * 放进纯 JVM 合同是为了让单测能直接钉住映射，不必把 Android 类拖进测试 JVM。
 */
internal object VoiceErrorMap {
    const val ERROR_NETWORK_TIMEOUT = 1
    const val ERROR_NETWORK = 2
    const val ERROR_AUDIO = 3
    const val ERROR_SERVER = 4
    const val ERROR_CLIENT = 5
    const val ERROR_SPEECH_TIMEOUT = 6
    const val ERROR_NO_MATCH = 7
    const val ERROR_RECOGNIZER_BUSY = 8
    const val ERROR_INSUFFICIENT_PERMISSIONS = 9
    const val ERROR_TOO_MANY_REQUESTS = 10
    const val ERROR_SERVER_DISCONNECTED = 11
    const val ERROR_LANGUAGE_NOT_SUPPORTED = 12
    const val ERROR_LANGUAGE_UNAVAILABLE = 13

    /** 四档闭集映射：不新造档，认不出的都算「服务没响应」。 */
    fun failureOf(error: Int): VoiceFailure = when (error) {
        ERROR_INSUFFICIENT_PERMISSIONS -> VoiceFailure.PERMISSION
        ERROR_NO_MATCH, ERROR_SPEECH_TIMEOUT -> VoiceFailure.NOT_HEARD
        else -> VoiceFailure.NO_RESPONSE
    }

    /** 细分原因：只细化「为什么未响应」，不改失败档。 */
    fun causeOf(error: Int): VoiceCause = when (error) {
        ERROR_NETWORK, ERROR_NETWORK_TIMEOUT -> VoiceCause.NETWORK_UNAVAILABLE
        ERROR_LANGUAGE_NOT_SUPPORTED, ERROR_LANGUAGE_UNAVAILABLE -> VoiceCause.NO_CHINESE_PACK
        else -> VoiceCause.NONE
    }
}

/**
 * 一次会话收口时的结果快照（第六百七十九批）。
 *
 * 只给装配层判断「松手即发送」策略用；默认关时装配层什么都不做，旧路径保持零自动发送。
 */
internal data class VoiceOutcome(
    val text: String,
    val success: Boolean,
    val failure: VoiceFailure?,
)

/**
 * 会话相位：界面的「正在听」只能由它驱动，不许另起一个布尔量各说各话。
 *
 * [STOPPING] 是「已请识别端收尾、等最终结果」——最长等 3 秒，到点必归 [IDLE]。
 */
internal enum class VoicePhase { IDLE, LISTENING, STOPPING }

internal object VoiceGate {

    /**
     * 启动前的唯一判据：权限先过，再按来源查能力。
     * 系统档必须先过 SpeechRecognizer.isRecognitionAvailable（生产实现负责传入真读数）。
     */
    fun decide(
        source: VoiceSource,
        permissionGranted: Boolean,
        systemAvailable: Boolean,
        localInstalled: Boolean,
    ): VoiceDecision {
        if (!permissionGranted) return VoiceDecision(false, VoiceGuide.PERMISSION_DENIED)
        return decideBySource(source, systemAvailable, localInstalled)
    }

    private fun decideBySource(
        source: VoiceSource,
        systemAvailable: Boolean,
        localInstalled: Boolean,
    ): VoiceDecision = when (source) {
        VoiceSource.SYSTEM -> decideReady(systemAvailable, VoiceGuide.SYSTEM_UNAVAILABLE)
        VoiceSource.LOCAL -> decideReady(localInstalled, VoiceGuide.LOCAL_NOT_INSTALLED)
    }

    private fun decideReady(ready: Boolean, guide: VoiceGuide): VoiceDecision =
        if (ready) VoiceDecision(true, VoiceGuide.NONE) else VoiceDecision(false, guide)

    /** 本地模型未装 ⇒ 设置项灰掉；不是隐藏，也不是静默回退到系统档。 */
    fun localOptionEnabled(localInstalled: Boolean): Boolean = localInstalled

    /** 判据②的判别器：取消后输入框必须严格等于开始前内容（留半截即 false）。 */
    fun cancelRestores(before: String, after: String): Boolean = before == after
}
