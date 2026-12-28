// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu.voice

/**
 * 第六百九十三批 · 两档共用的端口选择器（纯 JVM，可被单测注入假件）。
 *
 * 633 定的两档闭集不变；700 的「通道闸」接上之后，[VoiceSource.LOCAL] 才第一次有真端口。
 * 这里是把「选哪个端口、什么情况下不许起步」从 Compose 装配层拎出来的唯一判据：
 *
 * - LOCAL ＋ READY ⇒ 返回**本地端口**，系统端口与系统可用性探针一次都不碰（判据「断言不走系统 ASR」）；
 * - LOCAL ＋ 空/损坏/不兼容 ⇒ 返回 null（拒绝起步，界面灰掉并提示），**绝不返回系统端口**；
 * - SYSTEM ⇒ 返回系统端口（显式可选；本地装没装都不影响这一档）。
 *
 * [SpeechSessionPort] 是两档共用接口：[VoiceSession] 从头到尾不认识具体引擎。
 */
internal class SpeechPortSelector(
    private val systemPort: SpeechSessionPort,
    private val localPort: SpeechSessionPort?,
    private val localState: () -> AsrModelState,
) {

    /** 选中的端口；null = 本轮不许起识别（不是「改用系统」）。 */
    fun portFor(preferred: VoiceSource): SpeechSessionPort? {
        val picked = AsrModelCatalog.resolveSource(preferred, localState()) ?: return null
        return if (AsrModelCatalog.usesLocalPort(picked)) localPort else systemPort
    }

    /**
     * 第 1495 批：启动前的前置失败（按需探测版）。权限永远先判；系统档才查系统 ASR 可用性，
     * 本地档**不查**（查了就等于本地档还依赖系统服务，不是真通道）。
     *
     * Kotlin 实参提前求值，若把系统可用性结果当 Boolean 传进来，LOCAL 档也会先查询一次
     * 系统 SpeechRecognizer，违反 693 的本地档隔离口径；探针只在 SYSTEM 分支内调用。
     */
    fun blockedFor(
        preferred: VoiceSource,
        granted: Boolean,
        systemAvailable: () -> Boolean,
    ): VoiceFailure? = when {
        !granted -> VoiceFailure.PERMISSION
        preferred == VoiceSource.SYSTEM && !systemAvailable() -> VoiceFailure.NO_RESPONSE
        portFor(preferred) == null -> VoiceFailure.NO_RESPONSE
        else -> null
    }

    /** 旧 Boolean 重载保留，兼容既有调用点与测试；生产启动路径走上面的按需探测重载。 */
    fun blockedFor(
        preferred: VoiceSource,
        granted: Boolean,
        systemAvailable: Boolean,
    ): VoiceFailure? = blockedFor(preferred, granted) { systemAvailable }
}
