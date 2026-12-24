// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu.voice

import com.example.zhengdao.testkit.TempSandbox
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第六百七十九批 · 微信式「按住说话」的行为判据（纯 JVM，不碰真机、不联网）。
 *
 * 每一条都成对出现：正例（该发生的必须发生）＋ 负例/边界（不该发生的绝不能发生）。
 * 夹具 [FakeAudioRecord] 只持有内存 [AudioRingBuffer]；整轮流程结束后断言
 * 「临时目录里只有三字段账本，没有任何音频文件」。
 */
class VoiceHoldTest {

    private class Rig(
        val port: FakeAudioRecord,
        val host: VoiceHostFixture,
        val scheduler: ManualScheduler,
        val states: MutableList<VoiceHoldState>,
        val notices: MutableList<VoiceHoldNotice>,
        val failures: MutableList<VoiceFailure?>,
        val outcomes: MutableList<VoiceOutcome>,
        val causes: MutableList<VoiceCause>,
        val phases: MutableList<VoicePhase>,
    ) {
        lateinit var session: VoiceSession
        lateinit var hold: VoiceHoldMachine
        var now = 0L

        val lastState: VoiceHoldState get() = states.lastOrNull() ?: VoiceHoldState()
        val lastNotice: VoiceHoldNotice? get() = notices.lastOrNull()
        val lastFailure: VoiceFailure? get() = failures.lastOrNull()
        val lastOutcome: VoiceOutcome? get() = outcomes.lastOrNull()
        val lastPhase: VoicePhase get() = phases.lastOrNull() ?: VoicePhase.IDLE

        /** 时钟与定时器一起向前走，保证 800ms / 60s 这种边界是确定性读数。 */
        fun advance(ms: Long) {
            now += ms
            scheduler.advance(ms)
        }
    }

    private fun rig(
        words: List<String> = listOf("今天", "天气"),
        baseline: String = "原有",
        ledger: VoiceLedger? = null,
        blockedBy: VoiceFailure? = null,
        blockedCause: VoiceCause = VoiceCause.NONE,
        readyOnStart: Boolean = true,
        respondToStop: Boolean = true,
    ): Rig {
        val port = FakeAudioRecord(AudioRingBuffer(1024), words).apply {
            this.readyOnStart = readyOnStart
            this.respondToStop = respondToStop
        }
        val host = VoiceHostFixture(baseline)
        val scheduler = ManualScheduler()
        val states = mutableListOf<VoiceHoldState>()
        val notices = mutableListOf<VoiceHoldNotice>()
        val failures = mutableListOf<VoiceFailure?>()
        val outcomes = mutableListOf<VoiceOutcome>()
        val causes = mutableListOf<VoiceCause>()
        val phases = mutableListOf<VoicePhase>()
        val r = Rig(port, host, scheduler, states, notices, failures, outcomes, causes, phases)
        val holdRef = arrayOfNulls<VoiceHoldMachine>(1)
        val session = VoiceSession(
            draft = VoiceDraft(baseline),
            port = port,
            source = VoiceSource.SYSTEM,
            ledger = ledger,
            clock = { r.now },
            scheduler = scheduler,
            onText = { host.onVoiceText(it) },
            onPhase = { phases += it },
            onSettled = { f ->
                failures += f
                // 会话自己收口（如 12 秒零回调）时也要把录音条收掉，不能挂着假装还在录。
                holdRef[0]?.abort()
            },
            onCause = { causes += it },
            onOutcome = { outcomes += it },
            onAmplitudeLevel = { level -> holdRef[0]?.amplitude(level) },
        )
        val hold = VoiceHoldMachine(
            clock = { r.now },
            scheduler = scheduler,
            startSession = { session.start(blockedBy, blockedCause) },
            finishSession = { session.finish() },
            cancelSession = { session.cancel() },
            onState = { states += it },
            onNotice = { notices += it },
        )
        r.session = session
        r.hold = hold
        holdRef[0] = hold
        return r
    }

    @Test
    fun `判据1_长按弹出录音条_计时递增且波形跟着振幅走`() {
        val r = rig()
        assertFalse("没按下时不显示录音条", r.lastState.active)

        assertTrue("按下必须进入录音", r.hold.press())
        assertEquals(VoicePhase.LISTENING, r.session.phase)
        assertTrue(r.lastState.active)
        assertEquals("00:00", r.lastState.timerText)

        r.port.emitAmplitude(0.4f)
        assertEquals(listOf(0.4f), r.lastState.samples)
        r.advance(1_500)
        assertEquals(1_500L, r.lastState.elapsedMs)
        assertEquals("00:01", r.lastState.timerText)

        r.advance(1_500)
        assertEquals(3_000L, r.lastState.elapsedMs)
        assertEquals("00:03", r.lastState.timerText)
        assertTrue("录音条必须带波形样本", r.lastState.samples.isNotEmpty())
    }

    @Test
    fun `判据1_计时格式与波形窗口_钳到0到1且只留最近N根`() {
        assertEquals("00:00", VoiceHoldClock.format(-1L))
        assertEquals("00:00", VoiceHoldClock.format(999L))
        assertEquals("00:03", VoiceHoldClock.format(3_999L))
        assertEquals("01:00", VoiceHoldClock.format(60_000L))
        assertEquals(0f, VoiceLevels.fromRms(-5f))
        assertEquals(0.5f, VoiceLevels.fromRms(5f))
        assertEquals(1f, VoiceLevels.fromRms(20f))

        val r = rig()
        r.hold.press()
        r.port.emitAmplitude(1.5f)
        repeat(VoiceHoldLimits.WAVEFORM_BARS) { r.port.emitAmplitude(-0.5f) }
        val samples = r.lastState.samples
        assertEquals(VoiceHoldLimits.WAVEFORM_BARS, samples.size)
        assertEquals("只留最近窗口，最老的高峰已被挤出", 0f, samples.first())
        assertTrue("所有样本都在 0..1", samples.all { it in 0f..1f })
    }

    @Test
    fun `判据2_上滑进入取消区高亮_松手整段丢弃且不发送`() {
        val r = rig(words = listOf("今天", "天气"))
        assertTrue(r.hold.press())
        r.advance(1_200)
        r.port.feedPcm()
        assertEquals("录音中 partial 照常进框", "原有 今天", r.host.text)

        r.hold.move(true)
        assertTrue("手指进入取消区必须高亮", r.lastState.inCancelZone)
        r.hold.release()

        assertFalse(r.lastState.active)
        assertFalse("松手后取消区复位", r.lastState.inCancelZone)
        assertEquals("取消区松手 ⇒ 整段丢弃，不留半截", "原有", r.host.text)
        assertNull("取消不是识别失败档", r.lastFailure)
        assertEquals(VoiceHoldNotice.CANCELLED, r.lastNotice)
        assertEquals(VoicePhase.IDLE, r.lastPhase)
        assertEquals(0, r.host.sendCalls)
        assertEquals("定时器必须全撤干净", 0, r.scheduler.pending())
        assertTrue("内存音频缓冲要释放", r.port.released)
    }

    @Test
    fun `判据2_负例_滑出取消区再松手仍保留转写`() {
        val r = rig(words = listOf("今天"))
        r.hold.press()
        r.advance(1_000)
        r.port.feedPcm()
        r.hold.move(true)
        assertTrue(r.lastState.inCancelZone)
        r.hold.move(false)
        assertFalse("滑回原区要取消高亮", r.lastState.inCancelZone)
        r.hold.release()

        assertEquals("原有 今天", r.host.text)
        assertNull("没留在取消区就不该有取消提示", r.lastNotice)
        assertEquals(0, r.host.sendCalls)
        assertEquals(VoicePhase.IDLE, r.lastPhase)
    }

    @Test
    fun `判据2_取消区几何_上滑够阈值才算`() {
        assertTrue(VoiceHoldZone.inCancelZone(800f, 800f - 72f, 72f))
        assertFalse("差 0.1px 不算进区", VoiceHoldZone.inCancelZone(800f, 800f - 71.9f, 72f))
        assertFalse("下滑不算取消", VoiceHoldZone.inCancelZone(800f, 820f, 72f))
        assertFalse("阈值为 0 不当取消区", VoiceHoldZone.inCancelZone(800f, 0f, 0f))
    }

    @Test
    fun `判据3_松手后partial进输入框_默认不发送_点发送才有对照`() {
        val r = rig()
        r.hold.press()
        r.advance(1_200)
        r.port.feedPcm()
        r.port.feedPcm()
        r.hold.release()

        assertEquals("原有 今天天气", r.host.text)
        assertEquals("默认松手绝不自动发送", 0, r.host.sendCalls)
        assertNull(r.lastNotice)
        assertEquals(VoicePhase.IDLE, r.lastPhase)
        val outcome = r.lastOutcome
        assertNotNull(outcome)
        assertTrue("成功收口", outcome!!.success)
        assertNull(outcome.failure)
        assertEquals("原有 今天天气", outcome.text)

        r.host.clickSend()
        assertEquals("正例对照：发送按钮确实能发", 1, r.host.sendCalls)
        assertEquals(0, r.scheduler.pending())
    }

    @Test
    fun `判据3_松手即发送默认关_开启须二次确认_失败与空白不触发`() {
        assertFalse("默认关", VoiceSendPolicy.DEFAULT_ENABLED)
        assertFalse(VoiceSendPolicy.normalize(null))
        assertFalse(VoiceSendPolicy.normalize(false))
        assertTrue(VoiceSendPolicy.normalize(true))

        assertFalse(
            "默认关 ⇒ 成功也不自动发",
            VoiceSendPolicy.shouldAutoSend(false, success = true, failure = null, text = "你好"),
        )
        assertTrue(
            "开启且成功才允许自动发",
            VoiceSendPolicy.shouldAutoSend(true, success = true, failure = null, text = "你好"),
        )
        assertFalse("空白不发送", VoiceSendPolicy.shouldAutoSend(true, success = true, failure = null, text = "  "))
        assertFalse("失败不发送", VoiceSendPolicy.shouldAutoSend(true, success = false, failure = null, text = "半句"))
        assertFalse(
            "带失败档（如 3 秒兜底）不发送",
            VoiceSendPolicy.shouldAutoSend(true, success = true, failure = VoiceFailure.TIMEOUT, text = "半句"),
        )

        assertTrue("默认关 → 开启必须二次确认", VoiceSendPolicy.needsConfirm(current = false, target = true))
        assertFalse("关闭不需确认", VoiceSendPolicy.needsConfirm(current = true, target = false))
        assertFalse("已开启再点开启不需重复确认", VoiceSendPolicy.needsConfirm(current = true, target = true))
    }

    @Test
    fun `判据4_不足0点8秒提示太短且整段丢弃`() {
        val r = rig(words = listOf("今天"))
        r.hold.press()
        r.advance(799)
        r.port.feedPcm()
        assertEquals("原有 今天", r.host.text)
        r.hold.release()

        assertFalse(r.lastState.active)
        assertEquals("不足 0.8 秒整段丢弃", "原有", r.host.text)
        assertEquals(VoiceHoldNotice.TOO_SHORT, r.lastNotice)
        assertEquals(VoicePhase.IDLE, r.lastPhase)
        assertEquals(0, r.host.sendCalls)
        assertEquals(0, r.scheduler.pending())
        assertFalse("太短不算成功", r.lastOutcome!!.success)
    }

    @Test
    fun `判据4_正好0点8秒是有效录音_边界正例`() {
        val r = rig(words = listOf("今天"))
        r.hold.press()
        r.advance(800)
        r.port.feedPcm()
        r.hold.release()

        assertEquals("原有 今天", r.host.text)
        assertNull("0.8 秒整不该报太短", r.lastNotice)
        assertTrue(r.lastOutcome!!.success)
        assertEquals(0, r.host.sendCalls)
    }

    @Test
    fun `判据4_60秒上限自动停并转写_59秒999仍可继续录`() {
        val r = rig(respondToStop = false)
        r.hold.press()
        r.advance(1_000)
        r.port.feedPcm()
        r.port.feedPcm()
        r.advance(58_999) // 总计 59_999ms
        assertTrue("59.999 秒仍在录", r.lastState.active)
        assertEquals("00:59", r.lastState.timerText)
        assertEquals(VoicePhase.LISTENING, r.lastPhase)

        r.advance(1) // 60_000ms
        assertFalse("60 秒整必须自动停", r.lastState.active)
        assertEquals(VoicePhase.STOPPING, r.lastPhase)
        assertEquals("已听到的半句保留在输入框", "原有 今天天气", r.host.text)

        r.advance(VoiceSession.STOP_TIMEOUT_MS)
        assertEquals(VoicePhase.IDLE, r.lastPhase)
        assertEquals(VoiceFailure.TIMEOUT, r.lastFailure)
        assertEquals("原有 今天天气", r.host.text)
        assertEquals(0, r.host.sendCalls)
        assertEquals(0, r.scheduler.pending())
    }

    @Test
    fun `判据4_60秒自动停_识别端正常回结果时直接定稿`() {
        val r = rig()
        r.hold.press()
        r.advance(500)
        r.port.feedPcm()
        r.port.feedPcm()
        r.advance(59_500)

        assertFalse(r.lastState.active)
        assertEquals("01:00", r.lastState.timerText)
        assertEquals(VoicePhase.IDLE, r.lastPhase)
        assertEquals("原有 今天天气", r.host.text)
        assertNull(r.lastFailure)
        assertTrue(r.lastOutcome!!.success)
        assertEquals(0, r.host.sendCalls)
        assertEquals(0, r.scheduler.pending())
    }

    @Test
    fun `判据6_来电与切后台自动取消并提示`() {
        val cases = listOf(
            VoiceHoldInterrupt.CALL to VoiceHoldNotice.INTERRUPTED_CALL,
            VoiceHoldInterrupt.BACKGROUND to VoiceHoldNotice.INTERRUPTED_BACKGROUND,
        )
        for ((reason, notice) in cases) {
            val r = rig(words = listOf("今天"))
            r.hold.press()
            r.advance(1_200)
            r.port.feedPcm()
            r.hold.interrupt(reason)

            assertFalse("中断后录音条必须收起", r.lastState.active)
            assertEquals("中断后整段丢弃", "原有", r.host.text)
            assertEquals(notice, r.lastNotice)
            assertEquals(VoicePhase.IDLE, r.lastPhase)
            assertNull("中断不是识别失败档", r.lastFailure)
            assertEquals(0, r.host.sendCalls)
            assertEquals("中断后定时器清零", 0, r.scheduler.pending())
            assertTrue(r.port.released)

            val before = r.notices.size
            r.hold.interrupt(reason)
            assertEquals("没在录时再收到中断不重复提示", before, r.notices.size)
        }
    }

    @Test
    fun `判据5_12秒零回调探测仍生效_录音条跟着收掉`() {
        val r = rig(readyOnStart = false)
        assertTrue(r.hold.press())
        assertTrue(r.lastState.active)
        r.advance(VoiceProbe.TIMEOUT_MS - 1)
        assertEquals(VoicePhase.LISTENING, r.lastPhase)
        assertTrue(r.lastState.active)

        r.advance(1)
        assertEquals("700 的 12 秒探测不许被手势层破坏", VoicePhase.IDLE, r.lastPhase)
        assertEquals(VoiceFailure.NO_RESPONSE, r.lastFailure)
        assertFalse("会话已收口，录音条不能挂着装还在录", r.lastState.active)
        assertEquals("原有", r.host.text)
        assertEquals(0, r.scheduler.pending())
        assertEquals(0, r.host.sendCalls)
    }

    @Test
    fun `判据6_权限被拒_按住也不偷偷开录音_只给权限档`() {
        val r = rig(blockedBy = VoiceFailure.PERMISSION)
        assertFalse("前置失败 ⇒ 录音条不激活", r.hold.press())
        assertFalse(r.lastState.active)
        assertTrue("一次都不该进录音态", r.states.none { it.active })
        assertEquals(VoicePhase.IDLE, r.lastPhase)
        assertEquals(VoiceFailure.PERMISSION, r.lastFailure)
        assertEquals("识别端口一次都不许启动", 0, r.port.startCalls)
        assertEquals("原有", r.host.text)
        assertEquals(0, r.host.sendCalls)
        assertEquals(0, r.scheduler.pending())
    }

    @Test
    fun `判据5_识别不可用与网络与中文包_映射具体原因且四档闭集不变`() {
        assertEquals("四档失败闭集不许加第五档", 4, VoiceFailure.values().size)
        val cases = listOf(
            VoiceErrorMap.ERROR_NETWORK to (VoiceFailure.NO_RESPONSE to VoiceCause.NETWORK_UNAVAILABLE),
            VoiceErrorMap.ERROR_NETWORK_TIMEOUT to (VoiceFailure.NO_RESPONSE to VoiceCause.NETWORK_UNAVAILABLE),
            VoiceErrorMap.ERROR_LANGUAGE_NOT_SUPPORTED to (VoiceFailure.NO_RESPONSE to VoiceCause.NO_CHINESE_PACK),
            VoiceErrorMap.ERROR_LANGUAGE_UNAVAILABLE to (VoiceFailure.NO_RESPONSE to VoiceCause.NO_CHINESE_PACK),
            VoiceErrorMap.ERROR_INSUFFICIENT_PERMISSIONS to (VoiceFailure.PERMISSION to VoiceCause.NONE),
            VoiceErrorMap.ERROR_NO_MATCH to (VoiceFailure.NOT_HEARD to VoiceCause.NONE),
            VoiceErrorMap.ERROR_SPEECH_TIMEOUT to (VoiceFailure.NOT_HEARD to VoiceCause.NONE),
            VoiceErrorMap.ERROR_AUDIO to (VoiceFailure.NO_RESPONSE to VoiceCause.NONE),
        )
        for ((code, expected) in cases) {
            assertEquals("错误码 $code 的失败档", expected.first, VoiceErrorMap.failureOf(code))
            assertEquals("错误码 $code 的细分原因", expected.second, VoiceErrorMap.causeOf(code))
        }

        val r = rig(words = listOf("甲"))
        r.session.start()
        r.port.failWith(VoiceFailure.NO_RESPONSE, VoiceCause.NETWORK_UNAVAILABLE)
        assertEquals(VoiceFailure.NO_RESPONSE, r.lastFailure)
        assertTrue(r.causes.contains(VoiceCause.NETWORK_UNAVAILABLE))
        assertEquals(VoicePhase.IDLE, r.lastPhase)

        val blocked = rig(blockedBy = VoiceFailure.NO_RESPONSE, blockedCause = VoiceCause.SYSTEM_UNAVAILABLE)
        assertFalse(blocked.hold.press())
        assertEquals(VoiceFailure.NO_RESPONSE, blocked.lastFailure)
        assertTrue("识别不可用要走独立原因", blocked.causes.contains(VoiceCause.SYSTEM_UNAVAILABLE))
        assertFalse(blocked.lastState.active)
    }

    @Test
    fun `隐私硬线_整轮按住说话只落三字段账本_没有临时音频文件`() {
        TempSandbox.use("zd679-voice-hold") { dir ->
            val ledger = VoiceLedger(File(dir, VoiceLedger.FILE_NAME))
            val r = rig(ledger = ledger)
            r.hold.press()
            r.advance(1_500)
            r.port.emitAmplitude(0.7f)
            r.port.feedPcm()
            r.port.feedPcm()
            r.hold.release()

            val files = dir.walkTopDown().filter { it.isFile }.map { it.name }.toList()
            assertEquals("临时目录里只许有账本，不许有音频/临时文件", listOf(VoiceLedger.FILE_NAME), files)
            val rows = ledger.rows()
            assertEquals(1, rows.size)
            val json = rows[0].toJson()
            assertEquals(VoiceLedger.Row.KEYS, JSONObject(json).keys().asSequence().toSet())
            for (ext in listOf(".wav", ".pcm", ".mp3", ".m4a", ".aac", ".ogg", ".amr")) {
                assertFalse("账本里不许出现音频形状 $ext", json.contains(ext))
            }
            assertEquals(0, r.host.sendCalls)
        }
    }
}