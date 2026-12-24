// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第六百九十三批 · LOCAL 真通道的行为级判据（不是「源码里有某字面量」）。
 *
 * 正面：合法模型 ⇒ 选中的端口是本地实现，[VoiceSession] 真跑一轮时系统端口 **startCalls == 0**；
 * 负面：模型缺/空/坏 ⇒ 拒绝起步（返回 null），系统端口依然 0 次调用 ⇒ 绝不自动切回系统 ASR；
 * 两档共用同一个 [SpeechSessionPort] 接口与同一个 [VoiceSession]，状态机一行没重写。
 */
class SpeechPortSelectorTest {

    private class Rig(val system: FakeAudioRecord, val local: FakeAudioRecord, val selector: SpeechPortSelector)

    private fun rig(state: AsrModelState): Rig {
        val system = FakeAudioRecord(AudioRingBuffer(1024), listOf("系统", "档"))
        val local = FakeAudioRecord(AudioRingBuffer(1024), listOf("本地", "识别"))
        return Rig(system, local, SpeechPortSelector(system, local) { state })
    }

    /** 用选择器给出的端口，真跑一轮 VoiceSession（与 633/680/700 同一状态机）。 */
    private fun runSession(selector: SpeechPortSelector, source: VoiceSource): SessionReadout {
        val port = selector.portFor(source) ?: return SessionReadout(false, "", null)
        val scheduler = ManualScheduler()
        val texts = mutableListOf<String>()
        val failures = mutableListOf<VoiceFailure?>()
        val session = VoiceSession(
            draft = VoiceDraft("原有"),
            port = port,
            source = source,
            ledger = null,
            clock = { 1_000L },
            scheduler = scheduler,
            onText = { texts += it },
            onPhase = {},
            onSettled = { failures += it },
        )
        val started = session.start(selector.blockedFor(source, granted = true, systemAvailable = true))
        if (started && port is FakeAudioRecord) {
            port.feedPcm()
            session.finish()
        }
        return SessionReadout(started, texts.lastOrNull().orEmpty(), failures.lastOrNull())
    }

    @Test
    fun `合法模型_LOCAL选本地实现_系统ASR一次都没被调用`() {
        val r = rig(AsrModelState.READY)
        val picked = r.selector.portFor(VoiceSource.LOCAL)
        assertSame("必须选中本地端口", r.local, picked)
        assertEquals(0, r.system.startCalls)

        val out = runSession(r.selector, VoiceSource.LOCAL)
        assertTrue("合法模型必须能起识别", out.started)
        assertEquals("原有 本地", out.text)
        assertNull(out.failure)
        assertEquals("LOCAL 真跑时系统 ASR 的 start 必须是 0", 0, r.system.startCalls)
        assertEquals("本地端口起了 1 轮", 1, r.local.startCalls)
    }

    @Test
    fun `模型缺空坏不兼容_拒绝起步_系统ASR仍是零调用`() {
        for (bad in listOf(
            AsrModelState.ABSENT, AsrModelState.EMPTY, AsrModelState.CORRUPT, AsrModelState.INCOMPATIBLE,
        )) {
            val r = rig(bad)
            assertNull("坏模型不许给出任何端口：$bad", r.selector.portFor(VoiceSource.LOCAL))
            assertEquals(
                "坏模型必须给一档失败（不许静默）：$bad",
                VoiceFailure.NO_RESPONSE,
                r.selector.blockedFor(VoiceSource.LOCAL, granted = true, systemAvailable = true),
            )
            val out = runSession(r.selector, VoiceSource.LOCAL)
            assertFalse("坏模型不许起识别：$bad", out.started)
            assertEquals("绝不自动切回系统 ASR：$bad", 0, r.system.startCalls)
            assertEquals(0, r.local.startCalls)
        }
    }

    @Test
    fun `系统档显式可选_本地装好也不顶掉它_本地坏了也不改档`() {
        for (state in AsrModelState.values()) {
            val r = rig(state)
            assertSame(r.system, r.selector.portFor(VoiceSource.SYSTEM))
            val out = runSession(r.selector, VoiceSource.SYSTEM)
            assertTrue("系统档必须能起：$state", out.started)
            assertEquals("原有 系统", out.text)
            assertEquals(1, r.system.startCalls)
            assertEquals("本地端口不该被系统档碰到", 0, r.local.startCalls)
        }
    }

    @Test
    fun `前置判据_权限先于能力_本地档不查系统ASR可用性`() {
        val r = rig(AsrModelState.READY)
        assertEquals(
            VoiceFailure.PERMISSION,
            r.selector.blockedFor(VoiceSource.LOCAL, granted = false, systemAvailable = false),
        )
        // 本地档：系统服务不可用也不该挡住本地实现（真通道不依赖系统服务）。
        assertNull(r.selector.blockedFor(VoiceSource.LOCAL, granted = true, systemAvailable = false))
        // 系统档：服务不可用要按 NO_RESPONSE 挡住，不许「假装可用」。
        assertEquals(
            VoiceFailure.NO_RESPONSE,
            r.selector.blockedFor(VoiceSource.SYSTEM, granted = true, systemAvailable = false),
        )
    }

    @Test
    fun `两档共用接口与交互_同一VoiceSession不另造状态机`() {
        val r = rig(AsrModelState.READY)
        for (source in listOf(VoiceSource.SYSTEM, VoiceSource.LOCAL)) {
            val port = r.selector.portFor(source)
            assertTrue("$source 选出的必须是 SpeechSessionPort", port is SpeechSessionPort)
            assertTrue("$source 选出的必须是 FakeAudioRecord 假件", port is FakeAudioRecord)
        }
        // 两档都过同一个 VoiceGate 判据（不加第三档、不改档位语义）。
        assertEquals(2, VoiceSource.values().size)
        assertEquals(
            VoiceGuide.LOCAL_NOT_INSTALLED,
            VoiceGate.decide(VoiceSource.LOCAL, true, true, false).guide,
        )
        assertTrue(VoiceGate.decide(VoiceSource.LOCAL, true, true, true).enabled)
    }

    private data class SessionReadout(
        val started: Boolean,
        val text: String,
        val failure: VoiceFailure?,
    )
}
