// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.ui.baopu

import com.example.zhengdao.baopu.voice.SpeechCallback
import com.example.zhengdao.baopu.voice.VoiceFailure

/**
 * 第 1497 批 · 本地 ASR 采集线程的唯一生命周期归属（纯 JVM，可注入替身做并发测试）。
 *
 * 修复的竞态（`LocalSpeechEngine` 693 原实现）：
 * - `stop()` / `cancel()` / `release()` 原先在调用线程直接碰 `AudioRecord` /
 *   `OnlineStream` / `OnlineRecognizer`，与采集线程并发使用 native 对象；
 * - `inputFinished()` + 最终 `decodeAll()` 原先在调用线程执行，采集线程可能还在 `read()`；
 * - `release()` 未等采集线程退出就释放 native 对象；
 * - `read()` 返回负错误码时 `if (n <= 0) continue` 空转。
 *
 * 新契约（唯一归属）：
 * 1. `stop()` / `cancel()` / `release()` **只改请求状态**，绝不碰任何 native 对象，也不
 *    在调用线程阻塞等采集线程；三者与采集循环共用同一把锁内的退出协议，
 *    包括 RUN 中直接 `release()`（第 1497 批三轮复审 P1：release-only 必须停读并退出）；
 * 2. 采集线程独占 `read()` / `stopRecorder()` / `acceptWaveform()` / `inputFinished()` /
 *    最终解码；`inputFinished()` 与最终回调最多一次；
 * 3. native 释放只发生在采集循环已返回后的采集线程 `finally`（`releaseRequested` 为真时）
 *    或 `threadDone` 已真之后（`release()` 就地执行），两者由同一把锁判重，
 *    保证采集线程使用 native 期间绝不释放、三个对象各释放一次；
 * 4. `read()` 返回负值（AudioRecord 错误码）立即退出并上报 [VoiceFailure.NO_RESPONSE]，
 *    不空转；返回 0 按 READ_NON_BLOCKING 语义等待一小段再读，随后复核请求状态。
 * 5. 每次发回调都带当时 generation；`release()` / `cancel()` 会递增 generation，
 *    已排进主线程队列但尚未投递的回调一律丢弃，杜绝「销毁后误发」。
 */
internal interface AsrRecorderPort {
    fun startRecording(): Boolean

    /** 与 AudioRecord.read 同签名；mode 见 [LocalAsrCapture.READ_NON_BLOCKING]。 */
    fun read(buffer: ShortArray, offset: Int, size: Int, mode: Int): Int

    fun stop()

    fun release()
}

/** 采集线程独占的流式输入端口。 */
internal interface AsrStreamPort {
    fun acceptWaveform(samples: FloatArray, n: Int)

    fun inputFinished()

    fun release()
}

/** 采集线程独占的解码端口。 */
internal interface AsrDecoderPort {
    fun isReady(stream: AsrStreamPort): Boolean

    fun decode(stream: AsrStreamPort)

    fun resultText(stream: AsrStreamPort): String

    fun release()
}

internal class LocalAsrCapture(
    private val recorder: AsrRecorderPort,
    private val decoder: AsrDecoderPort,
    private val stream: AsrStreamPort,
    private val callback: SpeechCallback,
    private val post: (() -> Unit) -> Unit,
    private val onPcm: (ByteArray) -> Unit,
    private val onReadError: (Int) -> Unit = {},
    private val frameSamples: Int = FRAME_SAMPLES,
    /** 0 = READ_NON_BLOCKING，1 = READ_BLOCKING；与 AudioRecord 常量同值。 */
    private val readMode: Int = READ_NON_BLOCKING,
    private val pollSleepMs: Long = POLL_SLEEP_MS,
    private val tailDrainMs: Long = TAIL_DRAIN_MS,
    /** 毫秒单调时钟，与 [tailDrainMs] 同单位。 */
    private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
    private val sleeper: (Long) -> Unit = { Thread.sleep(it) },
    private val threadName: String = THREAD_NAME,
) {
    /**
     * 统一请求态：RUN 为采集；STOP 为收尾尾部并做唯一一次最终解码；
     * CANCEL / RELEASE 都走「丢弃尾部、停录、不回调、退出」的同一终态协议。
     * RELEASE 与 CANCEL 分开命名，便于区分「12 秒超时直接 release」与显式取消，
     * 且 `stop()` 不得把任一终态改写回 STOP。
     */
    private enum class Request { RUN, STOP, CANCEL, RELEASE }

    private val lock = Any()
    private var request = Request.RUN
    private var releaseRequested = false
    private var generation = 0
    private var captureThread: Thread? = null
    private var threadDone = false
    private var nativeReleased = false
    private var finalEmitted = false
    private var started = false
    private var lastText = ""

    /** 起采集线程；返回 false 时 native 对象已就地释放，不留半初始化会话。 */
    fun start(): Boolean {
        synchronized(lock) {
            if (started) return false
            started = true
        }
        if (!runCatching { recorder.startRecording() }.getOrDefault(false)) {
            releaseNative()
            return false
        }
        val thread = Thread({ run() }, threadName).apply { isDaemon = true }
        synchronized(lock) { captureThread = thread }
        thread.start()
        return true
    }

    /** 只发收尾请求：收尾尾部音频、inputFinished 与最终解码全部由采集线程完成。 */
    fun stop() {
        synchronized(lock) {
            if (request == Request.RUN) request = Request.STOP
        }
    }

    /** 只发取消请求：丢弃尾部，不发最终回调；cancel 优先于先前的 stop，但不降级 RELEASE。 */
    fun cancel() {
        synchronized(lock) {
            if (request != Request.RELEASE) request = Request.CANCEL
            generation++
        }
    }

    /**
     * 只发释放请求：**同一把锁内**把 `request` 从 RUN / STOP 推进到 RELEASE 终态并递增
     * generation，与 CANCEL 共用同一退出协议，因此 RUN 中直接 release（如 VoiceSession
     * 12 秒零回调超时 settle → port.release，未先 cancel）也会停读、退出、不发 final。
     * 采集线程仍在跑时由它的 `finally` 做 native 释放，调用线程不 join；
     * 采集线程已退出时释放请求直接就地执行。两条路径互斥且只执行一次。
     */
    fun release() {
        val done = synchronized(lock) {
            releaseRequested = true
            generation++
            request = Request.RELEASE
            threadDone
        }
        if (done) releaseNative()
    }

    /** 仅用于新会话起步前的有界等待；主线程永不无界阻塞。 */
    fun awaitFinished(timeoutMs: Long): Boolean {
        val thread = synchronized(lock) { captureThread } ?: return true
        thread.join(timeoutMs)
        return !thread.isAlive
    }

    private fun run() {
        try {
            loop()
        } finally {
            val doRelease = synchronized(lock) {
                threadDone = true
                releaseRequested
            }
            if (doRelease) releaseNative()
        }
    }

    private fun loop() {
        val pcm = ShortArray(frameSamples)
        val samples = FloatArray(frameSamples)
        while (true) {
            when (synchronized(lock) { request }) {
                Request.CANCEL, Request.RELEASE -> {
                    runCatching { recorder.stop() }
                    return
                }
                Request.STOP -> {
                    drainTailAndFinish(pcm, samples)
                    return
                }
                Request.RUN -> Unit
            }
            val n = readFrame(pcm)
            if (n == null) {
                reportError(VoiceFailure.NO_RESPONSE)
                return
            }
            if (n < 0) {
                onReadError(n)
                reportError(VoiceFailure.NO_RESPONSE)
                return
            }
            if (n == 0) {
                // READ_NON_BLOCKING 的 0 = 暂无样本；短等后复核请求，绝不空转。
                sleeper(pollSleepMs)
                continue
            }
            if (!processFrame(pcm, samples, n)) return
        }
    }

    /** 收到停止请求后，有界收完尾部已到达的 PCM，再停录音器并做唯一一次最终解码。 */
    private fun drainTailAndFinish(pcm: ShortArray, samples: FloatArray) {
        val deadline = clock() + tailDrainMs
        while (clock() < deadline && synchronized(lock) { request } == Request.STOP) {
            val n = readFrame(pcm)
            if (n == null) {
                reportError(VoiceFailure.NO_RESPONSE)
                return
            }
            if (n < 0) {
                onReadError(n)
                reportError(VoiceFailure.NO_RESPONSE)
                return
            }
            if (n == 0) {
                sleeper(pollSleepMs)
                continue
            }
            if (!processFrame(pcm, samples, n)) return
        }
        runCatching { recorder.stop() }
        if (synchronized(lock) { request } != Request.STOP) return
        finishOnce()
    }

    private fun readFrame(pcm: ShortArray): Int? =
        runCatching { recorder.read(pcm, 0, pcm.size, readMode) }.getOrNull()

    private fun processFrame(pcm: ShortArray, samples: FloatArray, n: Int): Boolean {
        onPcm(toBytes(pcm, n))
        toFloats(pcm, samples, n)
        val ok = runCatching {
            stream.acceptWaveform(samples, n)
            emitPartial(decodeAll())
        }
        if (ok.isFailure) reportError(VoiceFailure.NO_RESPONSE)
        return ok.isSuccess
    }

    private fun finishOnce() {
        val gen = synchronized(lock) {
            if (finalEmitted || releaseRequested || request != Request.STOP) return
            finalEmitted = true
            generation
        }
        val text = runCatching {
            stream.inputFinished()
            decodeAll()
        }.getOrNull()
        when {
            text == null -> dispatch(gen) { callback.onError(VoiceFailure.NO_RESPONSE) }
            text.isEmpty() -> dispatch(gen) { callback.onError(VoiceFailure.NOT_HEARD) }
            else -> dispatch(gen) { callback.onFinal(text) }
        }
    }

    private fun decodeAll(): String {
        while (decoder.isReady(stream)) decoder.decode(stream)
        return decoder.resultText(stream)
    }

    private fun emitPartial(text: String) {
        if (text.isEmpty() || text == lastText) return
        lastText = text
        val gen = synchronized(lock) { generation }
        dispatch(gen) { callback.onPartial(text) }
    }

    private fun reportError(reason: VoiceFailure) {
        val gen = synchronized(lock) { generation }
        dispatch(gen) { callback.onError(reason) }
    }

    /** 投递时复核 generation：release/cancel 之后排队的回调一律作废。 */
    private fun dispatch(gen: Int, task: () -> Unit) {
        post {
            val alive = synchronized(lock) { !releaseRequested && generation == gen }
            if (alive) task()
        }
    }

    private fun releaseNative() {
        val first = synchronized(lock) {
            if (nativeReleased) false else {
                nativeReleased = true
                true
            }
        }
        if (!first) return
        runCatching { recorder.release() }
        runCatching { stream.release() }
        runCatching { decoder.release() }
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
        const val READ_NON_BLOCKING = 0
        const val READ_BLOCKING = 1
        const val FRAME_SAMPLES = 1600
        private const val POLL_SLEEP_MS = 5L
        private const val TAIL_DRAIN_MS = 120L
        private const val THREAD_NAME = "zhengdao-local-asr"
    }
}
