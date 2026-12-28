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
import com.example.zhengdao.core.RunLog
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineZipformer2CtcModelConfig

/**
 * 第六百九十三批 · LOCAL 档的唯一生产实现（sherpa-onnx 流式中文，内置离线、音频不离开设备）。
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
 *
 * 第 1497 批 · 生命周期收归 [LocalAsrCapture]：stop / cancel / release 只发请求，
 * 采集线程独占 `inputFinished` 与最终解码，native 释放发生在采集线程退出之后。
 */
internal class LocalSpeechEngine(
    private val ctx: Context,
    private val paths: Map<String, String>,
    private val granted: () -> Boolean,
    private val main: Handler = Handler(Looper.getMainLooper()),
) : SpeechSessionPort {

    private val audio = AudioRingBuffer(CAPACITY_BYTES)
    private val audioLock = Any()
    private var audioCleared = false
    private var recognizer: OnlineRecognizer? = null
    private var stream: OnlineStream? = null
    private var recorder: AudioRecord? = null
    private var capture: LocalAsrCapture? = null
    private var callback: SpeechCallback? = null

    override fun start(callback: SpeechCallback): Boolean {
        if (!granted()) return false
        val built = buildRecognizer() ?: return failStart()
        val nextStream = runCatching { built.createStream() }.getOrNull()
        if (nextStream == null) {
            runCatching { built.release() }
            return failStart()
        }
        val rec = buildRecorder()
        if (rec == null) {
            runCatching { nextStream.release() }
            runCatching { built.release() }
            return failStart()
        }
        // 快速再 start：上一轮采集线程若还没退，绝不并发两套 native 对象；有界等待，不长等主线程。
        val previous = capture
        if (previous != null && !previous.awaitFinished(PREV_SESSION_WAIT_MS)) {
            runCatching { rec.release() }
            runCatching { nextStream.release() }
            runCatching { built.release() }
            return false
        }
        recognizer = built
        stream = nextStream
        recorder = rec
        this.callback = callback
        synchronized(audioLock) { audioCleared = false }
        val next = LocalAsrCapture(
            recorder = RealRecorder(rec),
            decoder = RealDecoder(built),
            stream = RealStream(nextStream),
            callback = callback,
            post = { task -> main.post { task() } },
            onPcm = { chunk ->
                synchronized(audioLock) { if (!audioCleared) audio.write(chunk) }
            },
            onReadError = { code ->
                RunLog.log("[本地ASR] AudioRecord.read 返回错误码 $code，退出采集线程并上报")
            },
        )
        if (!next.start()) return failStart()
        capture = next
        main.post { if (capture === next) callback.onReady() }
        return true
    }

    /** 只发收尾请求；尾部音频、inputFinished 与最终解码都在采集线程里做。 */
    override fun stop() {
        capture?.stop()
    }

    /** 只发取消请求；采集线程收手且不发最终回调。 */
    override fun cancel() {
        capture?.cancel()
    }

    /** 只发释放请求：native 释放由采集线程 finally 或已退出的线程完成，本方法不 join。 */
    override fun release() {
        capture?.release()
        capture = null
        recorder = null
        stream = null
        recognizer = null
        callback = null
        synchronized(audioLock) {
            audioCleared = true
            audio.clear()
        }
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

    private class RealRecorder(private val rec: AudioRecord) : AsrRecorderPort {
        override fun startRecording(): Boolean = runCatching { rec.startRecording() }.isSuccess

        override fun read(buffer: ShortArray, offset: Int, size: Int, mode: Int): Int =
            rec.read(
                buffer, offset, size,
                if (mode == LocalAsrCapture.READ_BLOCKING) AudioRecord.READ_BLOCKING
                else AudioRecord.READ_NON_BLOCKING,
            )

        override fun stop() {
            runCatching { rec.stop() }
        }

        override fun release() {
            runCatching { rec.release() }
        }
    }

    private class RealStream(val native: OnlineStream) : AsrStreamPort {
        override fun acceptWaveform(samples: FloatArray, n: Int) {
            native.acceptWaveform(samples, n)
        }

        override fun inputFinished() {
            native.inputFinished()
        }

        override fun release() {
            runCatching { native.release() }
        }
    }

    private class RealDecoder(private val r: OnlineRecognizer) : AsrDecoderPort {
        override fun isReady(stream: AsrStreamPort): Boolean = r.isReady((stream as RealStream).native)

        override fun decode(stream: AsrStreamPort) {
            r.decode((stream as RealStream).native)
        }

        override fun resultText(stream: AsrStreamPort): String =
            r.getResult((stream as RealStream).native).text

        override fun release() {
            runCatching { r.release() }
        }
    }

    companion object {
        const val MODEL_KEY = "model.int8.onnx"
        private const val CAPACITY_BYTES = 32 * 1024
        private const val FRAME_SAMPLES = LocalAsrCapture.FRAME_SAMPLES
        private const val NUM_THREADS = 2
        private const val PROVIDER = "cpu"
        private const val PREV_SESSION_WAIT_MS = 200L
    }
}
