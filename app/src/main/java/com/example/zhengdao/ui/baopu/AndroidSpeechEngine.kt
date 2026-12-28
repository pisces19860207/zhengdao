// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.ui.baopu

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.example.zhengdao.baopu.voice.AsrModelCatalog
import com.example.zhengdao.baopu.voice.AsrModelState
import com.example.zhengdao.baopu.voice.AudioRingBuffer
import com.example.zhengdao.baopu.voice.LocalModelAvailability
import com.example.zhengdao.baopu.voice.MicPermissionState
import com.example.zhengdao.baopu.voice.SpeechCallback
import com.example.zhengdao.baopu.voice.SpeechSessionPort
import com.example.zhengdao.baopu.voice.SystemSpeechAvailability
import com.example.zhengdao.baopu.voice.VoiceErrorMap
import com.example.zhengdao.baopu.voice.VoiceFailure
import com.example.zhengdao.baopu.voice.VoiceLedger
import com.example.zhengdao.baopu.voice.VoiceLevels
import java.io.File

/**
 * 第六百三十三批 · 系统自带 ASR 的唯一生产实现（装配层）。
 *
 * 口径（1492 纠正）：
 * - 启动前先 `SpeechRecognizer.isRecognitionAvailable`（本机实测有 MagicVoice 服务）；
 * - `EXTRA_PREFER_OFFLINE = true` 只是偏好提示，不保证系统识别器一定只离线、绝不联网；
 * - App 侧不发起网络调用、不主动上传；音频只进 [AudioRingBuffer] 内存缓冲，[release] 时覆写清零；
 *   系统识别服务自身是否联网/外传不在本应用控制内，不作承诺；
 * - 系统回调 [RecognitionListener.onBufferReceived] 的 PCM 只进 [AudioRingBuffer] 内存，
 *   [release] 时覆写清零；没有 File / 缓存目录 / 上传 / 设备租约；
 * - 本地模型未装（默认）⇒ [installed] 返回 false，设置项灰掉，不假装可用。
 *
 * 只持有 applicationContext，不进任何静态字段（lint StaticFieldLeak）。
 */
internal class AndroidSpeechEngine(private val ctx: Context) :
    SpeechSessionPort,
    SystemSpeechAvailability,
    LocalModelAvailability,
    MicPermissionState {

    private val audio = AudioRingBuffer(CAPACITY_BYTES)
    private val modelInstaller = AsrModelInstaller(ctx.applicationContext)
    private var recognizer: SpeechRecognizer? = null
    private var callback: SpeechCallback? = null

    /** 派工单①：启动前的硬检查。 */
    override fun available(): Boolean =
        runCatching { SpeechRecognizer.isRecognitionAvailable(ctx) }.getOrDefault(false)

    /**
     * 派工单②／693：没装好就是没装好，绝不造一个假目录。
     * 693 起「装好」＝随包模型已解压到私有目录且三份文件 sha256 全对（[AsrModelState.READY]）；
     * 空文件 / 损坏 / 校验不过一律 false ⇒ 本地档灰掉并提示，不静默回退系统档。
     */
    override fun installed(): Boolean = AsrModelCatalog.installed(modelInstaller.state())

    /** 首启落位（装配层只在这里调一次）；返回真实状态供界面提示。 */
    fun ensureLocalModel(): AsrModelState = modelInstaller.ensureInstalled()

    /** 当前状态与私有目录路径（只有 READY 时才拿去构造 [LocalSpeechEngine]）。 */
    fun localState(): AsrModelState = modelInstaller.state()

    fun localPaths(): Map<String, String> = modelInstaller.paths()

    override fun granted(): Boolean = micGranted(ctx)

    override fun start(callback: SpeechCallback): Boolean {
        if (!available()) return false
        if (!granted()) return false
        val created = runCatching { SpeechRecognizer.createSpeechRecognizer(ctx) }.getOrNull() ?: return false
        this.callback = callback
        recognizer = created
        created.setRecognitionListener(listener)
        // 第六百八十批：startListening 自己也会抛（服务被禁、识别器正忙）⇒ 必须当场收手，
        // 否则会话停在「正在听…」，只能靠看门狗救。
        val started = runCatching { created.startListening(offlineIntent()) }.isSuccess
        if (!started) {
            runCatching { created.destroy() }
            recognizer = null
            this.callback = null
        }
        return started
    }

    override fun stop() {
        recognizer?.stopListening()
    }

    override fun cancel() {
        recognizer?.cancel()
    }

    override fun release() {
        audio.clear()
        recognizer?.destroy()
        recognizer = null
        callback = null
    }

    /** 账落 App 私有 filesDir（不是产物目录、不是工作区、不是日志）。 */
    fun ledger(): VoiceLedger = VoiceLedger(
        File(File(ctx.filesDir, VoiceLedger.DIR_NAME), VoiceLedger.FILE_NAME),
    )

    /** 只设离线偏好（EXTRA_PREFER_OFFLINE 仅偏好提示，不保证系统识别器不联网）；App 侧不声明任何联网参数。 */
    private fun offlineIntent(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)

    private val listener = object : RecognitionListener {
        /** 第六百八十批：服务真的起来了才算「在听」，会话据此撤掉启动看门狗。 */
        override fun onReadyForSpeech(params: Bundle?) {
            callback?.onReady()
        }

        override fun onBeginningOfSpeech() = Unit

        /** 第六百七十九批：只把音量归一成 0..1 数字给波形，原始音频不在这里落地。 */
        override fun onRmsChanged(rmsdB: Float) {
            callback?.onAmplitude(VoiceLevels.fromRms(rmsdB))
        }

        /** App 侧音频只在这里过一趟内存缓冲，不落盘 / 不进账 / 不进日志；系统识别服务自身处理不在本应用控制内。 */
        override fun onBufferReceived(buffer: ByteArray?) {
            if (buffer != null) audio.write(buffer)
        }

        override fun onEndOfSpeech() = Unit

        override fun onPartialResults(partialResults: Bundle?) {
            val text = firstText(partialResults)
            if (text.isNotEmpty()) callback?.onPartial(text)
        }

        override fun onResults(results: Bundle?) {
            val text = firstText(results)
            if (text.isEmpty()) {
                callback?.onError(VoiceFailure.NOT_HEARD)
            } else {
                callback?.onFinal(text)
            }
        }

        override fun onError(error: Int) {
            callback?.onErrorDetail(VoiceErrorMap.failureOf(error), VoiceErrorMap.causeOf(error))
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun firstText(bundle: Bundle?): String = runCatching {
        bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
    }.getOrDefault("")

    companion object {
        /** 32 KiB 定长内存环：够接住系统回调的 PCM，且不会无限增长。 */
        const val CAPACITY_BYTES = 32 * 1024

        /** 只判状态，不发起申请（申请点在输入框的引导行）。 */
        fun micGranted(ctx: Context): Boolean = runCatching {
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO)
        }.getOrDefault(PackageManager.PERMISSION_DENIED) == PackageManager.PERMISSION_GRANTED
    }
}
