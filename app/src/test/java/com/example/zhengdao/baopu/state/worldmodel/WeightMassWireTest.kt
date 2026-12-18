// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百二十四批 · 924 三档表接 WorldModel 门面与推演引擎：源码闸（带负例自检）＋
// 行为同表 ＋ 八阶段不回退。用户 2026-12-17 定：门面可读 + SimStep 可达（至少一条 file:行）。
package com.example.zhengdao.baopu.state.worldmodel

import com.example.zhengdao.ContentAnchor
import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.bodyparts.WEIGHT_MASS_READ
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

internal class WeightMassWireTest {

    private val facadeRel = "src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt"
    private val stepRel = "src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt"
    private val anchor = "state/simulate/SimStep.kt:weightMassVolume"

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun stripped(text: String): String {
        val noBlock = text.replace(Regex("/\\*[\\s\\S]*?\\*/"), " ")
        return noBlock.lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }
    }

    /**
     * 取表达式体那一行：门面/SimStep 的两个口都是 `fun xxx(): T = 单一表达式`，
     * 从签名起截到行尾即可。若有人改成多行块体，首行不含转发同样被咬住——不会漏。
     */
    private fun wireBody(code: String, signature: String): String {
        val start = code.indexOf(signature)
        if (start < 0) return ""
        val end = code.indexOf('\n', start)
        return code.substring(start, if (end < 0) code.length else end)
    }

    @Test
    fun `R2_门面口只转发SimStep_不自己造表`() {
        val body = wireBody(stripped(source(facadeRel)), "fun weightMassVolume()")
        assertTrue("门面须有 weightMassVolume() 口", body.contains("fun weightMassVolume()"))
        assertTrue("门面口须转 SimStep.weightMassVolume()", body.contains("SimStep.weightMassVolume()"))
        assertFalse("门面不许自己拼 WeightMassView", body.contains("WeightMassView("))
    }

    @Test
    fun `夹具F_门面绕过SimStep自造表必须红`() {
        val bad = "internal object WorldModel { fun weightMassVolume() = WeightMassView(emptyList()) }"
        val body = wireBody(stripped(bad), "fun weightMassVolume()")
        assertFalse("绕过门面转发必须被咬住", body.contains("SimStep.weightMassVolume()"))
        assertTrue("自造表也必须被咬住", body.contains("WeightMassView("))
    }

    @Test
    fun `R2_SimStep只读出口真读表`() {
        val body = wireBody(stripped(source(stepRel)), "fun weightMassVolume()")
        assertTrue("SimStep 须有只读出口", body.contains("fun weightMassVolume()"))
        assertTrue("出口须真读 WEIGHT_MASS_READ", body.contains("WEIGHT_MASS_READ"))
        assertFalse("出口不许自己拼表", body.contains("WeightMassView("))
        assertTrue("出口须注明不进八阶段", source(stepRel).contains("不进八阶段"))
    }

    @Test
    fun `R2_门面推演实现三处同一张表`() {
        val fromStep = SimStep.weightMassVolume()
        val fromFacade = WorldModel.weightMassVolume()
        assertSame(WEIGHT_MASS_READ, fromStep)
        assertSame(fromStep, fromFacade)
        assertEquals(4, fromFacade.volume.size)
        assertEquals(4, fromFacade.mass.size)
        assertEquals(4, fromFacade.load.size)
        assertEquals(3, fromFacade.density.size)
    }

    @Test
    fun `R2_门面file行登记用唯一内容锚`() {
        assertTrue("门面须登记 file:行，且锚点恰一次", ContentAnchor.violationsOf(facadeRel, anchor).isEmpty())
    }

    @Test
    fun `闸自检_内容锚缺失或重复必红`() {
        val once = "fun a() = 1 // $anchor"
        assertTrue(ContentAnchor.violations(once, anchor).isEmpty())
        assertTrue("缺锚须红", ContentAnchor.violations("", anchor).isNotEmpty())
        assertTrue("重复锚须红", ContentAnchor.violations(once + "\n" + once, anchor).isNotEmpty())
    }

    @Test
    fun `R3_接线不回退八阶段_一拍仍落九条stage`() {
        val run = WorldModel.simulate(SceneState.start(), listOf(SimBeat()))
        assertTrue(run is SimRun.Done)
        val done = run as SimRun.Done
        assertEquals("八阶段 + 收口 = 9 条 stage，接线不许多落一条", 9, done.trace.steps.single().stages.size)
    }

    @Test
    fun `R4_只读出口无计量与医学成词`() {
        val raw = source(facadeRel) + source(stepRel)
        val bad = listOf("三十克", "二十毫升", "五牛顿", "睾丸重量异常", "法医式结论")
        bad.forEach { tok -> assertFalse("门面与引擎出口不得写：$tok", stripped(raw).contains(tok)) }
    }
}
