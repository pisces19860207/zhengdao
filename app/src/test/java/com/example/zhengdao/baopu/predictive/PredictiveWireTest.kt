// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十一批 · 接线测试：WorldModel 门面可读 + SimStep 可达（至少一条 file:行）。
package com.example.zhengdao.baopu.predictive

import com.example.zhengdao.ContentAnchor
import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PredictiveWireTest {

    private val simPath = "app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt"
    private val wmPath = "app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt"

    @Test
    fun `接线_WorldModel门面可读且只转SimStep`() {
        val wm = SrcRoots.find(wmPath).readText()
        val at = wm.indexOf("fun predictiveCoding()")
        assertTrue("门面须有 predictiveCoding 只读口", at >= 0)
        val body = wm.substring(at, minOf(wm.length, at + 320))
        assertTrue("门面须转 SimStep.predictiveCoding()", body.contains("SimStep.predictiveCoding()"))
        // 取函数体（从 '=' 起），不扫上方注释；门面只转发，不得自造拼行逻辑
        val fnBody = body.substring(body.indexOf('='), minOf(body.length, body.indexOf('=') + 120))
        assertFalse("门面不得自造行", fnBody.contains("LINE_HEAD") || fnBody.contains("PredictiveCoding") || fnBody.contains("+"))
    }

    @Test
    fun `接线_SimStep可达只读口与押注兑现口`() {
        val sim = SrcRoots.find(simPath).readText()
        val ro = sim.indexOf("fun predictiveCoding()")
        assertTrue("SimStep 须有只读出口", ro >= 0)
        assertTrue("只读出口须真读 shared 快照", sim.substring(ro, minOf(sim.length, ro + 160))
            .contains("PredictiveReporter.shared.snapshotLine()"))
        val ob = sim.indexOf("fun predictiveObserve(")
        assertTrue("SimStep 须有押注兑现入口", ob >= 0)
        assertTrue("入口须真调 shared.observe", sim.substring(ob, minOf(sim.length, ob + 320))
            .contains("PredictiveReporter.shared.observe("))
    }

    @Test
    fun `接线_内容锚点唯一且真在两处`() {
        assertEquals(emptyList<String>(), ContentAnchor.violationsOf(simPath, "fun predictiveCoding(): String = PredictiveReporter.shared.snapshotLine()"))
        assertEquals(emptyList<String>(), ContentAnchor.violationsOf(wmPath, "fun predictiveCoding(): String = SimStep.predictiveCoding()"))
    }

    @Test
    fun `接线_只读出口不进八阶段八段函数名未被改`() {
        val sim = SrcRoots.find(simPath).readText()
        listOf("stageEnv", "stageThermo", "stageFluid", "stagePose", "stagePenile", "stageSurface", "stageCausal", "stageCarry").forEach { stage ->
            assertTrue("八阶段 $stage 须仍在场", sim.contains("private fun $stage("))
        }
    }

    @Test
    fun `接线_absent行与未装配一致`() {
        val r = PredictiveReporter()
        assertEquals("[预测编码] absent", r.snapshotLine())
        assertEquals(PredictivePolicy.ABSENT_LINE, "[预测编码] absent")
    }
}
