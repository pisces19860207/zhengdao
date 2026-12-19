// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百八十四批 · 接线：WorldModel 门面可读 ＋ SimStep 只读可达（至少一条 file:行）＋ 八阶段不回退。
package com.example.zhengdao.baopu.state.worldmodel

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.climax.ClimaxChecks
import com.example.zhengdao.baopu.state.climax.ClimaxFixtures
import com.example.zhengdao.baopu.state.simulate.SceneState
import com.example.zhengdao.baopu.state.simulate.SimBeat
import com.example.zhengdao.baopu.state.simulate.SimRun
import com.example.zhengdao.baopu.state.simulate.SimStep
import com.example.zhengdao.baopu.worldmodel.WorldModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal class ClimaxWireTest {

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
    fun R1_门面climaxVerdict口只转发SimStep_不自造() {
        val raw = source("app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt")
        val code = stripped(raw)
        val body = bodyOf(code, "fun climaxVerdict(")
        assertTrue("门面须有 climaxVerdict 口", body.contains("fun climaxVerdict("))
        assertTrue("门面须转 SimStep.climaxVerdict(c)", body.contains("SimStep.climaxVerdict(c)"))
        assertFalse("门面不许自己调 ClimaxChecks", body.contains("ClimaxChecks"))
        assertTrue("门面登记须写 file:行", raw.contains("state/simulate/SimStep.kt:climaxVerdict"))
    }

    @Test
    fun R1_SimStep只读出口真调判据且不进八阶段() {
        val raw = source("app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt")
        val code = stripped(raw)
        val body = bodyOf(code, "fun climaxVerdict(")
        assertTrue("SimStep 须有只读出口", body.contains("fun climaxVerdict(c: ClimaxCase): String"))
        assertTrue("出口须真调 ClimaxChecks.sceneLine(c)", body.contains("ClimaxChecks.sceneLine(c)"))
        assertTrue("出口须注明不进八阶段", raw.contains("不进八阶段"))
        assertTrue("出口须注明不写 SimLevel", raw.contains("不写任何 SimLevel"))
    }

    @Test
    fun R2_门面与SimStep与判据同一结果() {
        val c = ClimaxFixtures.likely()
        val direct = ClimaxChecks.sceneLine(c)
        val fromStep = SimStep.climaxVerdict(c)
        val fromFacade = WorldModel.climaxVerdict(c)
        assertEquals(direct, fromStep)
        assertEquals(fromStep, fromFacade)
        assertTrue(fromFacade.startsWith("高潮与射出判定（测试角色）：likely（较可能）｜个体差异优先于规则"))
        assertTrue(fromFacade.contains("依据链（3 条）"))
        assertTrue(fromFacade.contains("781=absent(pending:781)"))
    }

    @Test
    fun R2_坏单经门面仍拒绝出结论_不静默放行() {
        val missingOut = WorldModel.climaxVerdict(ClimaxFixtures.missingPreference())
        assertTrue("缺因子必须拒绝：$missingOut", missingOut.contains("拒绝") && missingOut.contains("三因子不齐"))
        assertFalse(missingOut.contains("：likely") || missingOut.contains("：possible") || missingOut.contains("：unlikely"))

        val probOut = WorldModel.climaxVerdict(ClimaxFixtures.probabilityClaim())
        assertTrue("概率式表述必须拒绝：$probOut", probOut.contains("拒绝") && probOut.contains("禁概率"))
        assertFalse(probOut.contains("%"))
        assertTrue("拒绝行仍带固定标注", probOut.contains("个体差异优先于规则"))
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
        val bad = "internal object WorldModel { fun climaxVerdict(c: ClimaxCase): String = ClimaxChecks.sceneLine(c) }"
        val body = bodyOf(stripped(bad), "fun climaxVerdict(")
        assertFalse("绕过 SimStep 必须被咬住", body.contains("SimStep.climaxVerdict("))
        assertTrue("自造调用也必须被咬住", body.contains("ClimaxChecks"))
    }

    @Test
    fun R5_file行号可核() {
        val sim = source("app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt")
        val wm = source("app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt")
        val simLine = sim.lines().indexOfFirst { it.contains("fun climaxVerdict(") } + 1
        val wmLine = wm.lines().indexOfFirst { it.contains("fun climaxVerdict(") } + 1
        assertTrue("SimStep.climaxVerdict 行号应 > 0，实得 $simLine", simLine > 0)
        assertTrue("WorldModel.climaxVerdict 行号应 > 0，实得 $wmLine", wmLine > 0)
        assertEquals(1, sim.lines().count { it.contains("fun climaxVerdict(") })
        assertEquals(1, wm.lines().count { it.contains("fun climaxVerdict(") })
    }
}