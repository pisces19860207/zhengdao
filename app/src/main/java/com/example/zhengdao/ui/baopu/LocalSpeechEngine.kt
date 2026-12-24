// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.ui.baopu

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder.AudioSource
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.example.zhengdao.baopu.voice.AsrModelCatalog
import com.example.zhengdao.baopu.voice.AudioRingBuffer
import com.example.zhengdao.baopu.voice.SpeechCallback
import com.example.zhengdao.baopu.voice.SpeechSessionPort
import com.example.zhengdao.baopu.voice.VoiceFailure
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineZipformer2CtcModelConfig

/**
 * 第六百九十三批 · LOCAL 档的唯一生产实现（sherpa-onnx 流式中文，离线）。
 *
 * 与 [AndroidSpeechEngine] 平级：两者都实现 [SpeechSessionPort]，共用 [VoiceSession] 的
 * 相位、3 秒兜底、12 秒探测、四档失败与「转完只进输入框」。差别只有音频从哪来：
 * 系统档收 RecognitionListener 的 PCM 回调；本地档自己用 [AudioRecord] 采 16 kHz PCM，
 * 边采边喂 `OnlineStream`，边解码边出 partial。
 *
 * 隐私硬线（633 / 11-19）：**零网络**（本类没有任何网络 API，模型来自私有目录）、
 * 音频只进 [AudioRingBuffer] 定长内存环、转写结束 [AudioRingBuffer.clear] 覆写清零，
 * 绝不落盘；没有调试录音、没有崩溃录音、没有临时音频文件。
 *
 * 失败不静默回退：模型没就绪时装配层根本不会构造本类；构造/解码失败只按 [VoiceFailure]
 * 回报，绝不改走系统 ASR。
 */
internal class LocalSpeechEngine(
    private val ctx: Context,
    private val paths: Map<String, String>,
    private val granted: () -> Boolean,
    private val main: Handler = Handler(Looper.getMainLooper()),
) : SpeechSessionPort {

    private val audio = AudioRingBuffer(CAPACITY_BYTES)
    private var recognizer: OnlineRecognizer? = null
    private var stream: OnlineStream? = null
    private var recorder: AudioRecord? = null
    private var callback: SpeechCallback? = null

    @Volatile
    private var running = false
    private var lastText = ""

    override fun start(callback: SpeechCallback): Boolean {
        if (!granted()) return false
        val built = buildRecognizer() ?: return failStart()
        val nextStream = runCatching { built.createStream() }.getOrNull() ?: return failStart()
        val rec = buildRecorder() ?: return failStart()
        recognizer = built
        stream = nextStream
        recorder = rec
        this.callback = callback
        val started = runCatching { rec.startRecording() }.isSuccess
        if (!started) return failStart()
        running = true
        callback.onReady()
        Thread({ loop(rec, built, nextStream) }, THREAD_NAME).apply { isDaemon = true; start() }
        return true
    }

    override fun stop() {
        running = false
        runCatching { recorder?.stop() }
        val rec = recognizer
        val s = stream
        if (rec == null || s == null) {
            post { callback?.onError(VoiceFailure.NOT_HEARD) }
            return
        }
        runCatching {
            s.inputFinished()
            emitFinal(decodeAll(rec, s))
        }.onFailure { post { callback?.onError(VoiceFailure.NO_RESPONSE) } }
    }

    override fun cancel() {
        running = false
        runCatching { recorder?.stop() }
    }

    /** 转写完成（成功 / 取消 / 失败 / 页面销毁）都从这里清零内存音频。 */
    override fun release() {
        running = false
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        runCatching { stream?.release() }
        runCatching { recognizer?.release() }
        recorder = null
        stream = null
        recognizer = null
        callback = null
        lastText = ""
        audio.clear()
    }

    private fun failStart(): Boolean {
        release()
        return false
    }

    /** assetManager = null ⇒ native newFromFile ⇒ 读私有目录的绝对路径（首启已 sha256 校验）。 */
    private fun buildRecognizer(): OnlineRecognizer? = runCatching {
        val model = OnlineModelConfig().apply {
            zipformer2Ctc = OnlineZipformer2CtcModelConfig(paths[MODEL_KEY].orEmpty())
            tokens = paths["tokens.txt"].orEmpty()
            bpeVocab = paths["bbpe.model"].orEmpty()
            modelingUnit = AsrModelCatalog.MODELING_UNIT
            numThreads = NUM_THREADS
            provider = PROVIDER
            debug = false
        }
        val config = OnlineRecognizerConfig().apply {
            modelConfig = model
            decodingMethod = AsrModelCatalog.DECODING_METHOD
            enableEndpoint = true
        }
        OnlineRecognizer(config = config)
    }.getOrNull()

    /**
     * 693 · lint 正修：不用 @Suppress、不抬基线。录音权限在**本方法内**显式查一次
     * （[ContextCompat.checkSelfPermission]），不满足直接不建 [AudioRecord]；
     * 音频源用 [AudioSource.MIC] 的 @IntDef 常量而不是裸 1，避免 WrongConstant。
     * 之后仍留 [runCatching] 兜住 refusal / SecurityException 类运行时拒绝，不崩。
     */
    private fun buildRecorder(): AudioRecord? {
        val permitted = runCatching {
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        if (!permitted || !granted()) return null
        return runCatching {
            val format = AudioFormat.Builder()
                .setSampleRate(AsrModelCatalog.SAMPLE_RATE)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .build()
            val minBytes = AudioRecord.getMinBufferSize(
                AsrModelCatalog.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
            )
            val bufferBytes = maxOf(minBytes, FRAME_SAMPLES * 2 * 2)
            AudioRecord.Builder()
                .setAudioSource(AudioSource.MIC)
                .setAudioFormat(format)
                .setBufferSizeInBytes(bufferBytes)
                .build()
        }.getOrNull()?.takeIf { it.state == AudioRecord.STATE_INITIALIZED }
    }

    private fun loop(rec: AudioRecord, recognizer: OnlineRecognizer, s: OnlineStream) {
        val pcm = ShortArray(FRAME_SAMPLES)
        val samples = FloatArray(FRAME_SAMPLES)
        while (running) {
            val n = rec.read(pcm, 0, pcm.size, AudioRecord.READ_BLOCKING)
            if (n <= 0) continue
            audio.write(toBytes(pcm, n))
            toFloats(pcm, samples, n)
            val ok = runCatching {
                s.acceptWaveform(samples, n)
                emitPartial(decodeAll(recognizer, s))
            }.isSuccess
            if (!ok) {
                post { callback?.onError(VoiceFailure.NO_RESPONSE) }
                return
            }
        }
    }

    private fun decodeAll(recognizer: OnlineRecognizer, s: OnlineStream): String {
        while (recognizer.isReady(s)) recognizer.decode(s)
        return recognizer.getResult(s).text
    }

    private fun emitPartial(text: String) {
        if (text.isEmpty() || text == lastText) return
        lastText = text
        post { callback?.onPartial(text) }
    }

    private fun emitFinal(text: String) {
        if (text.isEmpty()) {
            post { callback?.onError(VoiceFailure.NOT_HEARD) }
        } else {
            post { callback?.onFinal(text) }
        }
    }

    private fun post(task: () -> Unit) {
        main.post { if (running || callback != null) task() }
    }

    private fun toBytes(pcm: ShortArray, n: Int): ByteArray {
        val out = ByteArray(n * 2)
        for (i in 0 until n) {
            val v = pcm[i].toInt()
            out[i * 2] = (v and 0xFF).toByte()
            out[i * 2 + 1] = ((v shr 8) and 0xFF).toByte()
        }
        return out
    }

    private fun toFloats(pcm: ShortArray, out: FloatArray, n: Int) {
        for (i in 0 until n) out[i] = pcm[i] / 32768.0f
    }

    companion object {
        const val MODEL_KEY = "model.int8.onnx"
        private const val CAPACITY_BYTES = 32 * 1024
        private const val FRAME_SAMPLES = 1600
        private const val NUM_THREADS = 2
        private const val PROVIDER = "cpu"
        private const val THREAD_NAME = "zhengdao-local-asr"
    }
}
