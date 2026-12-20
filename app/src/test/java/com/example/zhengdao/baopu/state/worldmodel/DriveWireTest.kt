// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百二十六批 · 接 WorldModel 门面与推演引擎：源码闸（带负例自检）＋
// 行为同表 ＋ 八阶段不回退。用户 2026-12-17 定：门面可读 + SimStep 可达（至少一条 file:行）。
package com.example.zhengdao.baopu.state.worldmodel

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.drive.DRIVE_READ
import com.example.zhengdao.baopu.state.drive.DriveCase
import com.example.zhengdao.baopu.state.drive.DriveChecks
import com.example.zhengdao.baopu.state.drive.DriveTier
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

internal class DriveWireTest {

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun stripped(text: String): String {
        val noBlock = text.replace(Regex("/\\*[\\s\\S]*?\\*/"), " ")
        return noBlock.lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }
    }

    /** 函数体片段：从签名起到下一个「    }」为止（门面与引擎里的成员函数）。 */
    private fun body(code: String, sig: String): String {
        val start = code.indexOf(sig)
        if (start < 0) return ""
        val end = code.indexOf("\n    }", start).let { if (it < 0) code.length else it }
        return code.substring(start, minOf(code.length, end + 6))
    }

    @Test
    fun `R2_门面drive口只转发SimStep_不自己造表`() {
        val raw = source("src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt")
        val b = body(stripped(raw), "fun drive()")
        assertTrue("门面须有 drive() 口", b.contains("fun drive()"))
        assertTrue("须转 SimStep.driveView()", b.contains("SimStep.driveView()"))
        assertFalse("门面不许自己拼 DriveView", b.contains("DriveView("))
        assertFalse("门面不许自己拼表", b.contains("listOf("))
        assertTrue("门面登记须写 file:行", raw.contains("state/simulate/SimStep.kt:driveView"))
    }

    @Test
    fun `R2_门面driveLine口只转发SimStep_不自己算`() {
        val raw = source("src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt")
        val b = body(stripped(raw), "fun driveLine(")
        assertTrue("门面须有 driveLine 口", b.contains("fun driveLine("))
        assertTrue("须转 SimStep.driveCase", b.contains("SimStep.driveCase("))
        assertFalse("门面不许自己调判据", b.contains("DriveChecks."))
        assertFalse("门面不许自己渲染", b.contains("DriveSheet."))
        assertTrue("门面登记须写 file:行", raw.contains("state/simulate/SimStep.kt:driveCase"))
    }

    @Test
    fun `夹具F_门面绕过SimStep自造表必须红`() {
        val bad = "internal object WorldModel { fun drive() = DriveView(emptyList(), emptyList(), emptyList(), " +
            "emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), \"\", \"\") }"
        val b = body(stripped(bad), "fun drive()")
        assertFalse("绕过门面转发必须被咬住", b.contains("SimStep.driveView()"))
        assertTrue("自造表也必须被咬住", b.contains("DriveView("))
    }

    @Test
    fun `R2_SimStep只读出口真读冻结表`() {
        val raw = source("src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt")
        val code = stripped(raw)
        val start = code.indexOf("fun driveView()")
        assertTrue("SimStep 须有只读出口 driveView", start >= 0)
        val b = code.substring(start, minOf(code.length, start + 200))
        assertTrue("出口须真读 DRIVE_READ", b.contains("DRIVE_READ"))
        assertFalse("出口不许自己拼表", b.contains("DriveView("))
        assertTrue("出口须注明不进八阶段", raw.contains("不进八阶段"))
        val cStart = code.indexOf("fun driveCase(")
        assertTrue("SimStep 须有 driveCase 出口", cStart >= 0)
        val cb = code.substring(cStart, minOf(code.length, cStart + 200))
        assertTrue("出口须转 DriveChecks.sceneLine", cb.contains("DriveChecks.sceneLine(c)"))
        assertFalse("出口不许自己渲染", cb.contains("DriveSheet.render"))
    }

    @Test
    fun `R2_三处同一张表`() {
        val fromStep = SimStep.driveView()
        val fromFacade = WorldModel.drive()
        assertSame(DRIVE_READ, fromStep)
        assertSame(fromStep, fromFacade)
        assertEquals(5, fromFacade.tiers.size)
        assertEquals(7, fromFacade.drivers.size)
        assertEquals(7, fromFacade.triggers.size)
        assertEquals(4, fromFacade.involuntary.size)
    }

    @Test
    fun `R2_门面driveLine与SimStep同源`() {
        val c = DriveCase(libidoTier = DriveTier.MEDIUM)
        val fromFacade = WorldModel.driveLine(c)
        val fromStep = SimStep.driveCase(c)
        assertEquals(fromStep, fromFacade)
        assertEquals(DriveChecks.sceneLine(c), fromFacade)
        assertTrue(fromFacade.contains("结论：通过"))
        assertTrue(fromFacade.contains("非自愿排出=梦遗"))
    }

    @Test
    fun `R3_接线不回退八阶段_一拍仍落九条stage`() {
        val run = WorldModel.simulate(SceneState.start(), listOf(SimBeat()))
        assertTrue(run is SimRun.Done)
        assertEquals("八阶段 + 收口 = 9 条 stage，接线不许多落一条", 9, (run as SimRun.Done).trace.steps.single().stages.size)
    }

    @Test
    fun `R4_只读出口无红线词`() {
        val raw = source("src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt") +
            source("src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt")
        val bad = listOf("性欲档就是次数", "禁欲越久越容易遗精", "漏精", "每小时", "性瘾", "障碍")
        bad.forEach { tok -> assertFalse("门面与引擎出口不得写红线词：$tok", stripped(raw).contains(tok)) }
    }
}