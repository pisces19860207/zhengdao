// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百五十七批 · 957 判据接 WorldModel 门面与推演引擎：源码闸（带负例自检）＋
// 三处同一结果 ＋ 坏例不静默 ＋ 八阶段不回退。
// 用户 2026-12-17 定：门面可读 + SimStep 可达（至少一条 file:行）。
package com.example.zhengdao.baopu.state.worldmodel

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.erect.AfterglowCase
import com.example.zhengdao.baopu.state.erect.AfterglowChecks
import com.example.zhengdao.baopu.state.erect.AfterglowFixtures
import com.example.zhengdao.baopu.state.erect.AfterglowSheet
import com.example.zhengdao.baopu.state.simulate.SceneState
import com.example.zhengdao.baopu.state.simulate.SimBeat
import com.example.zhengdao.baopu.state.simulate.SimRun
import com.example.zhengdao.baopu.state.simulate.SimStep
import com.example.zhengdao.baopu.worldmodel.WorldModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal class AfterglowWireTest {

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
    fun R1_门面afterglow口只转发SimStep_不自造() {
        val raw = source("src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt")
        val body = bodyOf(stripped(raw), "fun afterglow(")
        assertTrue("门面须有 afterglow 口", body.contains("fun afterglow("))
        assertTrue("门面须转 SimStep.afterglow(c)", body.contains("SimStep.afterglow(c)"))
        assertFalse("门面不许自己调 AfterglowChecks", body.contains("AfterglowChecks"))
        assertTrue("门面登记须写 file:行", raw.contains("state/simulate/SimStep.kt:afterglow"))
    }

    @Test
    fun R1_SimStep只读出口真调判据且不进八阶段() {
        val raw = source("src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt")
        val body = bodyOf(stripped(raw), "fun afterglow(")
        assertTrue("SimStep 须有只读出口", body.contains("fun afterglow(c: AfterglowCase): String"))
        assertTrue("出口须真调 AfterglowChecks.sceneLine", body.contains("AfterglowChecks.sceneLine"))
        assertTrue("出口须注明不进八阶段", raw.contains("不进八阶段"))
        assertTrue("出口须注明不写 SimLevel", raw.contains("不写任何 SimLevel"))
    }

    @Test
    fun R2_门面与SimStep与判据同一结果() {
        val c: AfterglowCase = AfterglowFixtures.green()
        val sheet: AfterglowSheet = AfterglowFixtures.sheet(c)
        val direct = AfterglowChecks.sceneLine(sheet, c)
        val fromStep = SimStep.afterglow(c)
        val fromFacade = WorldModel.afterglow(c)
        assertEquals(direct, fromStep)
        assertEquals(fromStep, fromFacade)
        assertTrue(fromFacade.startsWith("不应期="))
        assertTrue(fromFacade.contains("通过 12／红 0"))
    }

    @Test
    fun R2_坏单经门面仍报红_不静默放行() {
        val out = WorldModel.afterglow(AfterglowFixtures.f1())
        assertTrue("F1 必须报红：$out", out.contains("红 1"))
        assertTrue(out.contains("ONE-SHOT-LEAK"))
    }

    @Test
    fun R2_未合依赖走absent_pending() {
        val pending = WorldModel.afterglowPending()
        assertTrue("784 缺席", pending.contains("absent(pending:784)"))
        assertTrue("911 缺席", pending.contains("absent(pending:911)"))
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
        val bad = "internal object WorldModel { fun afterglow(c: AfterglowCase): String = AfterglowChecks.sceneLine(sheet, c) }"
        val body = bodyOf(stripped(bad), "fun afterglow(")
        assertFalse("绕过 SimStep 必须被咬住", body.contains("SimStep.afterglow("))
        assertTrue("自造调用也必须被咬住", body.contains("AfterglowChecks"))
    }

    @Test
    fun R4_只读出口无病因与处置成词() {
        val raw = source("src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt") +
            source("src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt")
        val bad = listOf("性腺功能减退", "要养三天", "马上停下来休息", "越战越勇", "第三次必废")
        bad.forEach { tok -> assertFalse("门面与引擎出口不得写这些词：$tok", stripped(raw).contains(tok)) }
    }
}
