// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百五十批 · 左右相拟真用户接线：WorldModel 门面可读 ＋ SimStep 只读可达
// （至少一条 file:行）＋ 八阶段不回退。范式同 RankDirectionWireTest。
package com.example.zhengdao.baopu.state.worldmodel

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.profile.SimulatedUserReading
import com.example.zhengdao.baopu.state.simulate.SceneState
import com.example.zhengdao.baopu.state.simulate.SimBeat
import com.example.zhengdao.baopu.state.simulate.SimRun
import com.example.zhengdao.baopu.state.simulate.SimStep
import com.example.zhengdao.baopu.worldmodel.WorldModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal class SimulatedUserWireTest {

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
    fun R1_门面simulatedUser口只转发SimStep_不自造() {
        val raw = source("app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt")
        val code = stripped(raw)
        val body = bodyOf(code, "fun simulatedUser(")
        assertTrue("门面须有 simulatedUser 口", body.contains("fun simulatedUser("))
        assertTrue("门面须转 SimStep.simulatedUserReading()", body.contains("SimStep.simulatedUserReading()"))
        assertFalse("门面不许自己调 SimulatedUserReading", body.contains("SimulatedUserReading"))
        assertTrue("门面登记须写 file:行", raw.contains("state/simulate/SimStep.kt:simulatedUserReading"))
    }

    @Test
    fun R1_SimStep只读出口真调中性口且不进八阶段() {
        val raw = source("app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt")
        val code = stripped(raw)
        val body = bodyOf(code, "fun simulatedUserReading(")
        assertTrue("SimStep 须有只读出口", body.contains("fun simulatedUserReading(): String"))
        assertTrue("出口须真调中性口", body.contains("SimulatedUserReadPort.line()"))
        assertTrue("出口须注明不进八阶段", raw.contains("不进八阶段"))
        assertTrue("出口须注明不写 SimLevel", raw.contains("不写任何 SimLevel"))
        val banned = listOf("baopu.state.profile.", "UserValues", "UserState", "LeftPhaseInput", "RightChancellorBridge")
        banned.forEach { tok ->
            assertFalse("R8：推演代码不许出现 $tok", code.contains(tok))
        }
    }

    @Test
    fun R2_门面与SimStep与真源同一结果() {
        val direct = SimulatedUserReading.line()
        val fromStep = SimStep.simulatedUserReading()
        val fromFacade = WorldModel.simulatedUser()
        assertEquals(direct, fromStep)
        assertEquals(fromStep, fromFacade)
        assertTrue("口径须含三源：$fromFacade", fromFacade.contains("三源=显式表达/行为证据/历史裁定"))
        assertTrue("口径须含三层 TTL：$fromFacade", fromFacade.contains("TTL=90天/30天/当天"))
        assertTrue("口径须含三率：$fromFacade", fromFacade.contains("回看=命中/误否/漏否"))
        assertTrue("口径须含冷启动中立：$fromFacade", fromFacade.contains("冷启动=中立只按规则"))
    }

    @Test
    fun R4_接线不回退八阶段_一拍仍落九条stage() {
        val run = WorldModel.simulate(SceneState.start(), listOf(SimBeat()))
        assertTrue(run is SimRun.Done)
        val done = run as SimRun.Done
        assertEquals("八阶段 + 收口 = 9 条 stage，接线不许多落一条", 9, done.trace.steps.single().stages.size)
    }

    @Test
    fun R5_坏例_门面绕过SimStep自造与被R8注入必须被咬住() {
        val bad = "internal object WorldModel { fun simulatedUser(): String = SimulatedUserReading.line() }"
        val body = bodyOf(stripped(bad), "fun simulatedUser(")
        assertFalse("绕过 SimStep 必须被咬住", body.contains("SimStep.simulatedUserReading()"))
        assertTrue("自造调用也必须被咬住", body.contains("SimulatedUserReading"))
        val stuffed = "package com.example.zhengdao.baopu.state.simulate\nimport com.example.zhengdao.baopu.state.profile.UserValues"
        assertTrue("硬塞画像类型必须被 R8 咬住", listOf("baopu.state.profile.", "UserValues").any { stripped(stuffed).contains(it) })
    }
}