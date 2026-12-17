// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百七十八批 · 接入判据（用户 12-17 定）：
//   R-W1 经 WorldModel 门面可读（只转发，不重写公式）
//   R-W2 SimStep 可达（至少一条 file:行，读数进 ⑤ 段 trace）
//   R-W3 只做机制输入，不改 810 判定（机制硬度档与 810 EHS 各自独立）
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.science.bio.circulation.ArterialInflowTier
import com.example.zhengdao.baopu.science.bio.circulation.ErectHemodynamics
import com.example.zhengdao.baopu.science.bio.circulation.HemodynamicInput
import com.example.zhengdao.baopu.science.bio.circulation.MechanismHardnessTier
import com.example.zhengdao.baopu.state.erect.HardnessTier
import com.example.zhengdao.baopu.state.stimulus.SensitivityGrade
import com.example.zhengdao.baopu.worldmodel.WorldModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class CirculationWiring1378Test {

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    // ── R-W1 WorldModel 门面可读 ─────────────────────────────────

    @Test
    fun `R_W1_WorldModel门面转发血流机制_结果与直调一致`() {
        ArterialInflowTier.entries.forEach { tier ->
            val input = HemodynamicInput(tier)
            val viaFacade = WorldModel.hemodynamics(input)
            val direct = ErectHemodynamics.evaluate(input)
            assertEquals(direct, viaFacade)
            assertEquals(direct.line(), viaFacade.line())
        }
        assertEquals(ErectHemodynamics.PROVENANCE, WorldModel.hemodynamicProvenance())
        val code = source("app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt")
        assertTrue("门面必须真转发 evaluate", code.contains("ErectHemodynamics.evaluate(input)"))
        assertTrue("门面必须真转发 PROVENANCE", code.contains("ErectHemodynamics.PROVENANCE"))
        assertTrue("门面不重写压力公式", !code.contains("PA_MMHG") && !code.contains("RV_MAX"))
    }

    // ── R-W2 SimStep 可达 ───────────────────────────────────────

    @Test
    fun `R_W2_SimStep可达_机制读数进第5段trace`() {
        val done = WorldModel.simulate(
            SceneState.start(),
            listOf(SimBeat(hemodynamics = HemodynamicInput(ArterialInflowTier.CLEAR))),
        ) as SimRun.Done
        val stage = done.trace.steps.single().stages.first { it.part == "810/926/731/734/1009 阴茎状态" }
        assertEquals(StageStatus.RAN, stage.status)
        assertTrue("⑤ 段 read 必须带机制档：${stage.read}", stage.read.contains(
            "血流机制(1378)｜流入=明显增｜回流受阻=中度受阻｜内压=高｜硬度=可插入",
        ))
        assertTrue("⑤ 段 note 要写清不改 810", stage.note.contains("不改 810 判定"))
        assertTrue("机制步必须算一次调用", done.trace.calledTotal() > 0)
        assertNull("机制输入不得写 810 的 EHS 维", done.state.level(SimDim.PENILE_EHS))

        val simCode = source("app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt")
        assertTrue("SimStep 必须直调 ErectHemodynamics.evaluate", simCode.contains("ErectHemodynamics.evaluate(it)"))
        val beatCode = source("app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimBeat.kt")
        assertTrue("SimBeat 必须有 hemodynamics 输入口", beatCode.contains("val hemodynamics: HemodynamicInput? = null"))
    }

    @Test
    fun `R_W2_阴茎输入与机制同时给_机制读数并存不覆盖`() {
        val done = WorldModel.simulate(
            SceneState.start(),
            listOf(
                SimBeat(
                    penile = SimScenarios.penileTick(
                        erect = SimScenarios.erectSheet(ehs = HardnessTier.EHS1),
                        sensitivity = SensitivityGrade.NORMAL,
                    ),
                    hemodynamics = HemodynamicInput(ArterialInflowTier.STRONG),
                ),
            ),
        ) as SimRun.Done
        val stage = done.trace.steps.single().stages.first { it.part == "810/926/731/734/1009 阴茎状态" }
        assertTrue("原 810 读数照在", stage.read.contains("EHS=1（稍硬）"))
        assertTrue("机制读数并存", stage.note.contains("血流机制(1378)｜流入=显著增"))
        assertEquals("810 判 EHS1 原样保留", 1, done.state.level(SimDim.PENILE_EHS))
    }

    // ── R-W3 只做机制输入，不改 810 判定 ────────────────────────

    @Test
    fun `R_W3_机制档与810判定独立_强机制不顶掉810的EHS`() {
        val strong = ErectHemodynamics.evaluate(HemodynamicInput(ArterialInflowTier.STRONG))
        assertEquals(MechanismHardnessTier.FIRM, strong.hardness)

        val done = WorldModel.simulate(
            SceneState.start(),
            listOf(
                SimBeat(
                    penile = SimScenarios.penileTick(erect = SimScenarios.erectSheet(ehs = HardnessTier.EHS2)),
                    hemodynamics = HemodynamicInput(ArterialInflowTier.STRONG),
                ),
            ),
        ) as SimRun.Done
        assertEquals("810 给 EHS2 就还是 2", 2, done.state.level(SimDim.PENILE_EHS))
        val stage = done.trace.steps.single().stages.first { it.part == "810/926/731/734/1009 阴茎状态" }
        assertNotNull("机制读数仍在", stage.note)
        assertTrue(stage.note.contains("硬度=坚挺"))
        assertTrue("EHS2 读数也仍在", stage.read.contains("EHS=2（可插入）"))
    }

    @Test
    fun `R_W3_机制包不依赖810_868_SimStep只调用不写判定`() {
        val root = "app/src/main/java/com/example/zhengdao/baopu/science/bio/circulation/"
        listOf(root + "CirculationGrades.kt", root + "ErectHemodynamics.kt").forEach { rel ->
            val code = source(rel)
            assertTrue("$rel 不许 import 810/868", !code.contains("baopu.state.erect") && !code.contains("baopu.state.simulate"))
        }
        val simCode = source("app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt")
        assertTrue("SimStep 调机制只在 ⑤ 段", simCode.contains("val hemo = beat.hemodynamics?.let"))
    }
}