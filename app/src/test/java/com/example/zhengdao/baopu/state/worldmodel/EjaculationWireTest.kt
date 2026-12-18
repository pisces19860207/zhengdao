// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百一十九批 · 射精链接门面与推演引擎只读出口：源码闸（带负例）＋ 同对象 ＋ 八阶段不回退。
package com.example.zhengdao.baopu.state.worldmodel

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.ejaculation.EjaculationChain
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

internal class EjaculationWireTest {

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun stripped(text: String): String {
        val noBlock = text.replace(Regex("/\\*[\\s\\S]*?\\*/"), " ")
        return noBlock.lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }
    }

    private fun ejaculationBody(code: String): String {
        val start = code.indexOf("fun ejaculation()")
        if (start < 0) return ""
        val end = code.indexOf("\n    }", start).let { if (it < 0) code.length else it }
        return code.substring(start, minOf(code.length, end + 6))
    }

    @Test
    fun `R6门面ejaculation口只转发SimStep_不自己造规格`() {
        val raw = source("src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt")
        val body = ejaculationBody(stripped(raw))
        assertTrue("门面须有 ejaculation() 口", body.contains("fun ejaculation()"))
        assertTrue("ejaculation 口须转 SimStep.ejaculationChain()", body.contains("SimStep.ejaculationChain()"))
        assertFalse("门面不许自己拼 EjaculationChainSpec", body.contains("EjaculationChainSpec("))
        assertTrue("门面登记须写 file:行", raw.contains("state/simulate/SimStep.kt:ejaculationChain"))
    }

    @Test
    fun `夹具_门面绕过SimStep自造规格必须红`() {
        val bad = "internal object WorldModel { fun ejaculation(): EjaculationChainSpec = " +
            "EjaculationChainSpec(emptyList(), EjaculationChain.spec().recovery, emptyList(), emptyList(), emptyList(), \"\") }"
        val body = ejaculationBody(stripped(bad))
        assertFalse("绕过门面转发必须被咬住", body.contains("SimStep.ejaculationChain()"))
        assertTrue("自造规格也必须被咬住", body.contains("EjaculationChainSpec("))
    }

    @Test
    fun `R6_SimStep只读出口真转射精链且不进八阶段`() {
        val raw = source("src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt")
        val code = stripped(raw)
        val start = code.indexOf("fun ejaculationChain()")
        assertTrue("SimStep 须有只读出口", start >= 0)
        val body = code.substring(start, minOf(code.length, start + 200))
        assertTrue("出口须真读 EjaculationChain.spec()", body.contains("EjaculationChain.spec()"))
        assertFalse("出口不许自己拼规格", body.contains("EjaculationChainSpec("))
        assertTrue("出口须注明不进八阶段", raw.contains("不进八阶段"))
    }

    @Test
    fun `R6_门面推演实现三处同一规格对象`() {
        val impl = EjaculationChain.spec()
        val fromStep = SimStep.ejaculationChain()
        val fromFacade = WorldModel.ejaculation()
        assertSame(impl, fromStep)
        assertSame(fromStep, fromFacade)
        assertEquals(4, fromFacade.stages.size)
        assertEquals(5, fromFacade.variants.size)
        assertEquals(3, fromFacade.states.size)
        assertEquals("recovery", fromFacade.recovery.id)
        assertTrue("四段依据都带 file:行", fromFacade.stages.all { it.basis.contains(".txt:") })
    }

    @Test
    fun `R2_接线不回退八阶段_一拍仍落九条stage`() {
        val run = WorldModel.simulate(SceneState.start(), listOf(SimBeat()))
        assertTrue(run is SimRun.Done)
        val done = run as SimRun.Done
        assertEquals("八阶段 + 收口 = 9 条 stage，接线不许多落一条", 9, done.trace.steps.single().stages.size)
    }
}