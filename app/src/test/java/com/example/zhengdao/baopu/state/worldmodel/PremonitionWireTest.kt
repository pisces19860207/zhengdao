// 独立开发声明：本文件为本项目原创，不含对对方源码的拷贝。
//
// 第一千零二十二批 · 1022 接入：WorldModel 门面可读 ＋ SimStep 只读可达（至少一条 file:行）＋ 八阶段不回退。
package com.example.zhengdao.baopu.state.worldmodel

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.erect.PremonitionChecks
import com.example.zhengdao.baopu.state.erect.PremonitionFixtures
import com.example.zhengdao.baopu.state.simulate.SceneState
import com.example.zhengdao.baopu.state.simulate.SimBeat
import com.example.zhengdao.baopu.state.simulate.SimRun
import com.example.zhengdao.baopu.state.simulate.SimStep
import com.example.zhengdao.baopu.worldmodel.WorldModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal class PremonitionWireTest {

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun stripped(text: String): String {
        val noBlock = text.replace(Regex("/\\*[\\s\\S]*?\\*/"), " ")
        return noBlock.lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }
    }

    private fun bodyOf(code: String, signature: String): String {
        val start = code.indexOf(signature)
        if (start < 0) return ""
        val end = code.indexOf("\n    }", start).let { if (it < 0) code.length else it }
        return code.substring(start, minOf(code.length, end + 6))
    }

    @Test
    fun R1_门面semenePremonition口只转发SimStep_不自造() {
        val raw = source("app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt")
        val code = stripped(raw)
        val body = bodyOf(code, "fun semenPremonition(")
        assertTrue("门面须有 semenPremonition 口", body.contains("fun semenPremonition("))
        assertTrue("门面须转 SimStep.semenPremonition(c)", body.contains("SimStep.semenPremonition(c)"))
        assertFalse("门面不许自己调 PremonitionChecks", body.contains("PremonitionChecks"))
        assertTrue("门面登记须写 file:行", raw.contains("state/simulate/SimStep.kt:semenPremonition"))
    }

    @Test
    fun R1_SimStep只读出口真调判据且不进八阶段() {
        val raw = source("app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt")
        val code = stripped(raw)
        val body = bodyOf(code, "fun semenPremonition(")
        assertTrue("SimStep 须有只读出口", body.contains("fun semenPremonition(c: PremonitionCase): String"))
        assertTrue("出口须真调 PremonitionChecks.sceneLine(c)", body.contains("PremonitionChecks.sceneLine(c)"))
        assertTrue("出口须注明不进八阶段", raw.contains("不进八阶段"))
        assertTrue("出口须注明只读不写 SimLevel", raw.contains("不写任何 SimLevel"))
    }

    @Test
    fun R2_门面与SimStep与判据同一结果() {
        val c = PremonitionFixtures.f5()
        val direct = PremonitionChecks.sceneLine(c)
        val fromStep = SimStep.semenPremonition(c)
        val fromFacade = WorldModel.semenPremonition(c)
        assertEquals(direct, fromStep)
        assertEquals(fromStep, fromFacade)
        assertTrue(fromFacade.startsWith("前兆三征判据：通过 13／提示 0／红 0"))
        assertTrue("两栏输出由 PremonitionCase.render 出", c.render().contains("signs｜") && c.render().contains("inference｜"))
    }

    @Test
    fun R2_坏单经门面仍报红_不静默放行() {
        val f1 = PremonitionFixtures.f1()
        val out = WorldModel.semenPremonition(f1)
        assertTrue("F1 必须报红：$out", out.contains("红 1") || out.contains("红 2"))
        assertTrue(out.contains("DENY"))
    }

    @Test
    fun R3_接线不回退八阶段_一拍仍落九条stage() {
        val run = WorldModel.simulate(SceneState.start(), listOf(SimBeat()))
        assertTrue(run is SimRun.Done)
        val done = run as SimRun.Done
        assertEquals("八阶段 + 收口 = 9 条 stage，接线不许多落一条", 9, done.trace.steps.single().stages.size)
    }

    @Test
    fun R4_坏例_门面绕过SimStep自造必须被咬住() {
        val bad = "internal object WorldModel { fun semenPremonition(c: PremonitionCase): String = PremonitionChecks.sceneLine(c) }"
        val body = bodyOf(stripped(bad), "fun semenPremonition(")
        assertFalse("绕过 SimStep 必须被咬住", body.contains("SimStep.semenPremonition("))
        assertTrue("自造调用也必须被咬住", body.contains("PremonitionChecks"))
    }
}