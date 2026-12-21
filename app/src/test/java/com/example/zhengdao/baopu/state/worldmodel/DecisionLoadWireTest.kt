// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百三十二批 · 决策负载度量接线：WorldModel 门面可读 ＋ SimStep 只读可达
// （至少一条 file:行）＋ 八阶段不回退。范式同 SimulatedUserWireTest / RankDirectionWireTest。
package com.example.zhengdao.baopu.state.worldmodel

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.profile.DecisionLoadMetrics
import com.example.zhengdao.baopu.state.simulate.SceneState
import com.example.zhengdao.baopu.state.simulate.SimBeat
import com.example.zhengdao.baopu.state.simulate.SimRun
import com.example.zhengdao.baopu.state.simulate.SimStep
import com.example.zhengdao.baopu.userprofile.DecisionLoadReadPort
import com.example.zhengdao.baopu.worldmodel.WorldModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal class DecisionLoadWireTest {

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

    private val facadePath = "app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt"
    private val stepPath = "app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt"
    private val portPath = "app/src/main/java/com/example/zhengdao/baopu/userprofile/DecisionLoadReadPort.kt"

    @Test
    fun `R1_门面decisionLoad口只转发SimStep_不自造`() {
        val raw = source(facadePath)
        val code = stripped(raw)
        val body = bodyOf(code, "fun decisionLoad(")
        assertTrue("门面须有 decisionLoad 口", body.contains("fun decisionLoad("))
        assertTrue("门面须转 SimStep.decisionLoadReading()", body.contains("SimStep.decisionLoadReading()"))
        assertFalse("门面不许自己调 DecisionLoadMetrics", body.contains("DecisionLoadMetrics"))
        assertTrue("门面登记须写 file:行", raw.contains("state/simulate/SimStep.kt:decisionLoadReading"))
    }

    @Test
    fun `R1_SimStep只读出口真调中性口且不进八阶段`() {
        val raw = source(stepPath)
        val code = stripped(raw)
        val body = bodyOf(code, "fun decisionLoadReading(")
        assertTrue("SimStep 须有只读出口", body.contains("fun decisionLoadReading(): String"))
        assertTrue("出口须真调中性口", body.contains("DecisionLoadReadPort.line()"))
        assertTrue("出口须注明不进八阶段", raw.contains("不进八阶段"))
        assertTrue("出口须注明不写 SimLevel", raw.contains("不写任何 SimLevel"))
        val banned = listOf("baopu.state.profile.", "UserValues", "UserState", "LeftPhaseInput", "RightChancellorBridge")
        banned.forEach { tok ->
            assertFalse("R8：推演代码不许出现 $tok", code.contains(tok))
            assertFalse("R8：门面代码不许出现 $tok", stripped(source(facadePath)).contains(tok))
        }
        val port = stripped(source(portPath))
        assertTrue("中性口须转发 DecisionLoadMetrics.line()", port.contains("DecisionLoadMetrics.line()"))
        assertTrue("中性口须零 Android/IO", !port.contains("android.") && !port.contains("java.io"))
    }

    @Test
    fun `R2_门面与SimStep与真源同一结果且口径含三读数`() {
        val direct = DecisionLoadMetrics.line()
        val fromPort = DecisionLoadReadPort.line()
        val fromStep = SimStep.decisionLoadReading()
        val fromFacade = WorldModel.decisionLoad()
        assertEquals(direct, fromPort)
        assertEquals(fromPort, fromStep)
        assertEquals(fromStep, fromFacade)
        listOf("decisionRounds", "redundantInference", "suppressedPops", "20%–60%", "<10%", ">90%", "接歪了",
            "同一批", "不设综合效率评分").forEach { tok ->
            assertTrue("口径行缺 $tok：$fromFacade", fromFacade.contains(tok))
        }
        assertFalse("口径行不许出现综合评分", fromFacade.contains("综合评分"))
    }

    @Test
    fun `R4_接线不回退八阶段_一拍仍落九条stage`() {
        val run = WorldModel.simulate(SceneState.start(), listOf(SimBeat()))
        assertTrue(run is SimRun.Done)
        val done = run as SimRun.Done
        assertEquals("八阶段 + 收口 = 9 条 stage，接线不许多落一条", 9, done.trace.steps.single().stages.size)
    }

    @Test
    fun `R5_坏例_门面绕过SimStep自造与被R8注入必须被咬住`() {
        val bad = "internal object WorldModel { fun decisionLoad(): String = DecisionLoadMetrics.line() }"
        val body = bodyOf(stripped(bad), "fun decisionLoad(")
        assertFalse("绕过 SimStep 必须被咬住", body.contains("SimStep.decisionLoadReading()"))
        assertTrue("自造调用也必须被咬住", body.contains("DecisionLoadMetrics"))
        val stuffed = "package com.example.zhengdao.baopu.state.simulate\n" +
            "import com.example.zhengdao.baopu.state.profile.UserValues"
        assertTrue(
            "硬塞画像类型必须被 R8 咬住",
            listOf("baopu.state.profile.", "UserValues").any { stripped(stuffed).contains(it) },
        )
    }
}