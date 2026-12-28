// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.ui.baopu

import com.example.zhengdao.baopu.voice.AsrModelState
import com.example.zhengdao.baopu.voice.AudioRingBuffer
import com.example.zhengdao.baopu.voice.FakeAudioRecord
import com.example.zhengdao.baopu.voice.SpeechPortSelector
import com.example.zhengdao.baopu.voice.VoiceCause
import com.example.zhengdao.baopu.voice.VoiceFailure
import com.example.zhengdao.baopu.voice.VoiceSource
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第 1495 批 · [VoiceController.start] 生产路径的真实调用计数判据。
 *
 * [VoiceController] 的三个启动前置读数（权限 / 系统可用性 / 账）以 lambda 注入，
 * 生产装配 [rememberVoiceBridge] 中系统可用性为 `{ engine.available() }`；
 * 本测试把计数探针挂在该入口上，直接观察 start 期间系统可用性到底被求值几次，
 * 而不是只扫源码里有没有某个函数名。
 */
class VoiceController1495Test {

    private class Rig(
        val controller: VoiceController,
        val selector: SpeechPortSelector,
        val system: FakeAudioRecord,
        val local: FakeAudioRecord,
        val probes: AtomicInteger,
        val failures: MutableList<VoiceFailure?>,
        val causes: MutableList<VoiceCause?>,
    )

    private fun rig(
        state: AsrModelState,
        granted: () -> Boolean = { true },
        systemAvailable: () -> Boolean = { false },
    ): Rig {
        val system = FakeAudioRecord(AudioRingBuffer(1024), listOf("系统", "档"))
        val local = FakeAudioRecord(AudioRingBuffer(1024), listOf("本地", "识别"))
        val selector = SpeechPortSelector(system, local) { state }
        val probes = AtomicInteger()
        val failures = mutableListOf<VoiceFailure?>()
        val causes = mutableListOf<VoiceCause?>()
        val controller = VoiceController(
            ports = selector,
            scheduler = MainHandlerScheduler(),
            onText = {},
            onPhase = {},
            onFailure = { failures += it },
            onCause = { causes += it },
            granted = granted,
            systemAvailable = {
                probes.incrementAndGet()
                systemAvailable()
            },
            ledger = { null },
        )
        return Rig(controller, selector, system, local, probes, failures, causes)
    }

    @Test
    fun `1495_LOCAL启动_模型READY_系统可用性探针零次且真起本地端口`() {
        val r = rig(AsrModelState.READY)
        assertTrue("READY 本地档必须能起", r.controller.start(VoiceSource.LOCAL, "原有"))
        assertEquals("LOCAL 启动路径对系统可用性探针必须 0 次", 0, r.probes.get())
        assertEquals("本地端口起 1 轮", 1, r.local.startCalls)
        assertEquals("系统端口一次不碰", 0, r.system.startCalls)
        assertNull("不该前置失败", r.failures.lastOrNull())
        r.controller.finish()
    }

    @Test
    fun `1495_LOCAL启动_坏模型与缺权限_探针零次且失败枚举不变`() {
        for (state in listOf(
            AsrModelState.ABSENT, AsrModelState.EMPTY,
            AsrModelState.CORRUPT, AsrModelState.INCOMPATIBLE,
        )) {
            val r = rig(state)
            assertFalse("坏模型不许起识别：$state", r.controller.start(VoiceSource.LOCAL, "原有"))
            assertEquals("坏模型探针 0 次：$state", 0, r.probes.get())
            // start 在 portFor 返回 null 时直接拒绝起步（不回调失败）；失败枚举仍由 blockedFor 给 NO_RESPONSE。
            assertEquals(
                "坏模型判据仍给 NO_RESPONSE：$state",
                VoiceFailure.NO_RESPONSE,
                r.selector.blockedFor(VoiceSource.LOCAL, granted = true) { false },
            )
            assertEquals("绝不改走系统 ASR：$state", 0, r.system.startCalls)
            assertEquals(0, r.local.startCalls)
        }
        val denied = rig(AsrModelState.READY, granted = { false })
        assertFalse("缺权限不许起识别", denied.controller.start(VoiceSource.LOCAL, "原有"))
        assertEquals("缺权限探针 0 次", 0, denied.probes.get())
        assertEquals(VoiceFailure.PERMISSION, denied.failures.lastOrNull())
    }

    @Test
    fun `1495_SYSTEM启动_授权路径必探测_可用与不可用保持原有结果`() {
        val ok = rig(AsrModelState.READY, systemAvailable = { true })
        assertTrue("SYSTEM 可用必须能起", ok.controller.start(VoiceSource.SYSTEM, "原有"))
        assertEquals("SYSTEM 授权路径必须探测 1 次", 1, ok.probes.get())
        assertEquals(1, ok.system.startCalls)
        assertEquals(0, ok.local.startCalls)
        assertNull(ok.failures.lastOrNull())
        ok.controller.finish()

        val unavailable = rig(AsrModelState.READY, systemAvailable = { false })
        assertFalse("SYSTEM 不可用必须挡住", unavailable.controller.start(VoiceSource.SYSTEM, "原有"))
        assertEquals("SYSTEM 不可用也要探测 1 次", 1, unavailable.probes.get())
        assertEquals(VoiceFailure.NO_RESPONSE, unavailable.failures.lastOrNull())
        assertEquals(VoiceCause.SYSTEM_UNAVAILABLE, unavailable.causes.lastOrNull())
        assertEquals(0, unavailable.system.startCalls)

        val denied = rig(AsrModelState.READY, granted = { false }, systemAvailable = { true })
        assertFalse(denied.controller.start(VoiceSource.SYSTEM, "原有"))
        assertEquals("权限先于能力，不该探测", 0, denied.probes.get())
        assertEquals(VoiceFailure.PERMISSION, denied.failures.lastOrNull())
    }
}
