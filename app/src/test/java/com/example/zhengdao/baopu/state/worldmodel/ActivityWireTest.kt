// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百一十一批 · 接 WorldModel 门面与推演引擎：源码闸（带负例自检）＋
// 行为同表 ＋ 八阶段不回退。用户 2026-12-17 定：门面可读 + SimStep 可达（至少一条 file:行）。
package com.example.zhengdao.baopu.state.worldmodel

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.activity.ACTIVITY_READ
import com.example.zhengdao.baopu.state.simulate.SceneState
import com.example.zhengdao.baopu.state.simulate.SimBeat
import com.example.zhengdao.baopu.state.simulate.SimRun
import com.example.zhengdao.baopu.state.simulate.SimStep
import com.example.zhengdao.baopu.worldmodel.WorldModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

internal class ActivityWireTest {

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun stripped(text: String): String {
        val noBlock = text.replace(Regex("/\\*[\\s\\S]*?\\*/"), " ")
        return noBlock.lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }
    }

    /** 门面 activityFrequency() 函数体：只准转 SimStep，不准自己造表。 */
    private fun body(code: String, sig: String): String {
        val start = code.indexOf(sig)
        if (start < 0) return ""
        val end = code.indexOf("\n    }", start).let { if (it < 0) code.length else it }
        return code.substring(start, minOf(code.length, end + 6))
    }

    @Test
    fun `R2_门面activityFrequency口只转发SimStep_不自己造表`() {
        val raw = source("src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt")
        val b = body(stripped(raw), "fun activityFrequency()")
        assertTrue("门面须有 activityFrequency() 口", b.contains("fun activityFrequency()"))
        assertTrue("须转 SimStep.activityFrequency()", b.contains("SimStep.activityFrequency()"))
        assertFalse("门面不许自己拼 ActivityView", b.contains("ActivityView("))
        assertTrue("门面登记须写 file:行", raw.contains("state/simulate/SimStep.kt:activityFrequency"))
    }

    @Test
    fun `夹具F_门面绕过SimStep自造表必须红`() {
        val bad = "internal object WorldModel { fun activityFrequency() = ActivityView(emptyList(),\"\",emptyList(),emptyList(),\"\") }"
        val b = body(stripped(bad), "fun activityFrequency()")
        assertFalse("绕过门面转发必须被咬住", b.contains("SimStep.activityFrequency()"))
        assertTrue("自造表也必须被咬住", b.contains("ActivityView("))
    }

    @Test
    fun `R2_SimStep只读出口真读冻结表`() {
        val code = stripped(source("src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt"))
        val start = code.indexOf("fun activityFrequency()")
        assertTrue("SimStep 须有只读出口", start >= 0)
        val b = code.substring(start, minOf(code.length, start + 200))
        assertTrue("出口须真读 ACTIVITY_READ", b.contains("ACTIVITY_READ"))
        assertFalse("出口不许自己拼表", b.contains("ActivityView("))
        val raw = source("src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt")
        assertTrue("出口须注明不进八阶段", raw.contains("不进八阶段"))
    }

    @Test
    fun `R2_三处同一张表_`() {
        val fromStep = SimStep.activityFrequency()
        val fromFacade = WorldModel.activityFrequency()
        assertSame(ACTIVITY_READ, fromStep)
        assertSame(fromStep, fromFacade)
        assertEquals(5, fromFacade.grades.size)
        assertEquals(8, fromFacade.derivations.size)
        assertEquals(14, fromFacade.subzones.size)
    }

    @Test
    fun `R3_接线不回退八阶段_一拍仍落九条stage`() {
        val run = WorldModel.simulate(SceneState.start(), listOf(SimBeat()))
        assertTrue(run is SimRun.Done)
        assertEquals("八阶段 + 收口 = 9 条 stage，接线不许多落一条", 9, (run as SimRun.Done).trace.steps.single().stages.size)
    }

    @Test
    fun `R4_只读出口无道德化医学次数成词`() {
        val raw = source("src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt") +
            source("src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt")
        val bad = listOf("越多越强", "越少越冷淡", "前列腺炎", "每周三次", "滥交", "因频率而垂度")
        bad.forEach { tok -> assertFalse("门面与引擎出口不得写红线词：$tok", stripped(raw).contains(tok)) }
    }
}
