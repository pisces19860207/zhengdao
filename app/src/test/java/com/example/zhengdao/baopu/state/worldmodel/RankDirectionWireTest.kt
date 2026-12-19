// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百一十八批 · 排序方向裁定接入：WorldModel 门面可读 ＋ SimStep 只读可达
// （至少一条 file:行）＋ 八阶段不回退。范式同 PremonitionWireTest。
package com.example.zhengdao.baopu.state.worldmodel

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.simulate.SceneState
import com.example.zhengdao.baopu.state.simulate.SimBeat
import com.example.zhengdao.baopu.state.simulate.SimRun
import com.example.zhengdao.baopu.state.simulate.SimStep
import com.example.zhengdao.baopu.worldmodel.RankDirection
import com.example.zhengdao.baopu.worldmodel.WorldModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal class RankDirectionWireTest {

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
    fun R1_门面rankDirection口只转发SimStep_不自造() {
        val raw = source("app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt")
        val code = stripped(raw)
        val body = bodyOf(code, "fun rankDirection(")
        assertTrue("门面须有 rankDirection 口", body.contains("fun rankDirection("))
        assertTrue("门面须转 SimStep.rankDirection()", body.contains("SimStep.rankDirection()"))
        assertFalse("门面不许自己调 RankDirection", body.contains("RankDirection"))
        assertTrue("门面登记须写 file:行", raw.contains("state/simulate/SimStep.kt:rankDirection"))
    }

    @Test
    fun R1_SimStep只读出口真调真源且不进八阶段() {
        val raw = source("app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt")
        val code = stripped(raw)
        val body = bodyOf(code, "fun rankDirection(")
        assertTrue("SimStep 须有只读出口", body.contains("fun rankDirection(): String"))
        assertTrue("出口须真调 RankDirection.directionLine()", body.contains("RankDirection.directionLine()"))
        assertTrue("出口须注明不进八阶段", raw.contains("不进八阶段"))
        assertTrue("出口须注明不写 SimLevel", raw.contains("不写任何 SimLevel"))
    }

    @Test
    fun R2_门面与SimStep与真源同一结果() {
        val direct = RankDirection.directionLine()
        val fromStep = SimStep.rankDirection()
        val fromFacade = WorldModel.rankDirection()
        assertEquals(direct, fromStep)
        assertEquals(fromStep, fromFacade)
        assertTrue("口径须含短=高：${fromFacade}", fromFacade.contains("短高"))
        assertTrue("口径须含下标已去除：${fromFacade}", fromFacade.contains("已去除"))
    }

    @Test
    fun R3_裁定真源两桥与门面同源_极性不漂移() {
        val left = source("app/src/main/java/com/example/zhengdao/baopu/state/profile/LeftPhaseInput.kt")
        val med = source("app/src/main/java/com/example/zhengdao/baopu/state/profile/MediatorProfileBridge.kt")
        assertTrue("左相须委托单一真源", stripped(left).contains("RankDirection.effortTier(option)"))
        assertTrue("调解器须委托单一真源", stripped(med).contains("RankDirection.effortTier(option)"))
        assertFalse("左相不许残留旧的按下标 relevance", stripped(left).contains("index < 2"))
        assertFalse("两桥不许残留旧的按下标 ruleTier", stripped(left).contains("3 - index") && stripped(med).contains("3 - index"))
    }

    @Test
    fun R4_接线不回退八阶段_一拍仍落九条stage() {
        val run = WorldModel.simulate(SceneState.start(), listOf(SimBeat()))
        assertTrue(run is SimRun.Done)
        val done = run as SimRun.Done
        assertEquals("八阶段 + 收口 = 9 条 stage，接线不许多落一条", 9, done.trace.steps.single().stages.size)
    }

    @Test
    fun R5_坏例_门面绕过SimStep自造必须被咬住() {
        val bad = "internal object WorldModel { fun rankDirection(): String = RankDirection.directionLine() }"
        val body = bodyOf(stripped(bad), "fun rankDirection(")
        assertFalse("绕过 SimStep 必须被咬住", body.contains("SimStep.rankDirection()"))
        assertTrue("自造调用也必须被咬住", body.contains("RankDirection"))
    }
}
