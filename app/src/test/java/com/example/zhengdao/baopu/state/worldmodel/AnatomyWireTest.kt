// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百七十六批 · 918 拓扑接门面与推演引擎：源码闸（带负例自检）＋ 行为同表 ＋ 八阶段不回退。
package com.example.zhengdao.baopu.state.worldmodel

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.anatomy.DeclaredTopologyGraph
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

internal class AnatomyWireTest {

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun stripped(text: String): String {
        val noBlock = text.replace(Regex("/\\*[\\s\\S]*?\\*/"), " ")
        return noBlock.lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }
    }

    /** 门面 anatomy() 的函数体：只准转 SimStep，不准自己造表。 */
    private fun anatomyBody(code: String): String {
        val start = code.indexOf("fun anatomy()")
        if (start < 0) return ""
        val end = code.indexOf("\n    }", start).let { if (it < 0) code.length else it }
        return code.substring(start, minOf(code.length, end + 6))
    }

    @Test
    fun `R2_门面anatomy口只转发SimStep_不自己造表`() {
        val code = stripped(source("src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt"))
        val body = anatomyBody(code)
        assertTrue("门面须有 anatomy() 口", body.contains("fun anatomy()"))
        assertTrue("anatomy 口须转 SimStep.anatomyTopology()", body.contains("SimStep.anatomyTopology()"))
        assertFalse("门面不许自己拼 TopologyRelations", body.contains("TopologyRelations("))
        assertTrue("门面登记须写 file:行", source("src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt")
            .contains("state/simulate/SimStep.kt:anatomyTopology"))
    }

    @Test
    fun `夹具F_门面绕过SimStep自造拓扑表必须红`() {
        val bad = "internal object WorldModel { fun anatomy(): TopologyRelations = TopologyRelations(emptyList(), emptyList(), emptyList()) }"
        val body = anatomyBody(stripped(bad))
        assertFalse("绕过门面转发必须被咬住", body.contains("SimStep.anatomyTopology()"))
        assertTrue("自造表也必须被咬住", body.contains("TopologyRelations("))
    }

    @Test
    fun `R2_SimStep只读出口真读声明图`() {
        val code = stripped(source("src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt"))
        val start = code.indexOf("fun anatomyTopology()")
        assertTrue("SimStep 须有只读出口", start >= 0)
        val body = code.substring(start, minOf(code.length, start + 200))
        assertTrue("出口须真读 DeclaredTopologyGraph.relations", body.contains("DeclaredTopologyGraph.relations"))
        assertFalse("出口不许自己拼表", body.contains("TopologyRelations("))
        val raw = source("src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt")
        assertTrue("出口须注明不进八阶段", raw.contains("不进八阶段"))
    }

    @Test
    fun `R2_门面推演实现三处同一张表`() {
        val impl = DeclaredTopologyGraph.relations
        val fromStep = SimStep.anatomyTopology()
        val fromFacade = WorldModel.anatomy()
        assertSame(impl, fromStep)
        assertSame(fromStep, fromFacade)
        assertEquals(13, fromFacade.attachments.size)
    }

    @Test
    fun `R3_接线不回退八阶段_一拍仍落九条stage`() {
        val run = WorldModel.simulate(SceneState.start(), listOf(SimBeat()))
        assertTrue(run is SimRun.Done)
        val done = run as SimRun.Done
        assertEquals("八阶段 + 收口 = 9 条 stage，接线不许多落一条", 9, done.trace.steps.single().stages.size)
    }
}
