// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百一十九批 · 748 受伤事件总装接线行为测试：
// 正例（775 子区 / 727 部位 → 748 真源 → 世界模型只读口 → 推演一步真消费）、
// 负例（负压吸吮不映机制、冲击零档、未知子区码、判红档案）、
// 缺省（null / 无输入 ⇒ 明确 absent，不补轻档、不留 pending:748）。
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.baopu.state.impact.ForceKind
import com.example.zhengdao.baopu.state.injury.DepthTier
import com.example.zhengdao.baopu.state.injury.InjuryLink
import com.example.zhengdao.baopu.state.injury.InjuryMechanism
import com.example.zhengdao.baopu.state.injury.InjurySheet
import com.example.zhengdao.baopu.state.injury.InjuryZone
import com.example.zhengdao.baopu.worldmodel.WorldModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

internal class InjurySourceTest {

    private val penileStage = "810/926/731/734/1009 阴茎状态"

    /** 测试夹具显式给全场景因素（不靠输入契约默认值；不代表生产真源）。 */
    private fun scene(
        force: ForceKind = ForceKind.BLUNT,
        tier: Int = 3,
        subzoneCode: String? = "shaftMid",
        siteId: String? = null,
        depth: DepthTier? = DepthTier.SHALLOW,
        elapsedRounds: Int? = 0,
    ): InjurySceneInput = InjurySceneInput(
        force = force,
        impactTier = tier,
        subzoneCode = subzoneCode,
        siteId = siteId,
        depth = depth,
        elapsedRounds = elapsedRounds,
    )

    @Test
    fun `正例_775子区经有损口径真进748判据与唯一渲染行`() {
        val input = requireNotNull(InjurySource.inputFrom(scene()))
        assertEquals(InjuryMechanism.BLUNT, input.mechanism)
        assertEquals(InjuryZone.SHAFT, input.zone)
        val line = WorldModel.injuryLine(input)
        assertEquals(InjurySource.line(input), line)
        assertTrue(line.startsWith("受击后果=机制=钝击|部位=柱身"))
        assertTrue("748 唯一渲染行带非医疗判断", line.contains("非医疗判断"))
        val outcome = WorldModel.injuryOutcome(input)
        assertEquals(input.mechanism, outcome?.mechanism)
        assertEquals(input.zone, outcome?.zone)
    }

    @Test
    fun `正例_775子区与727粗桶同口径且冠状沟有损明示`() {
        for (code in InjuryLink.subzoneCodes()) {
            val viaSubzone = InjuryLink.fromSubzoneCode(code)
            val site = com.example.zhengdao.baopu.state.impact.ImpactMatrix.siteOf(
                com.example.zhengdao.baopu.state.subzone.SubzoneId.entries.first { it.code == code },
            )
            assertEquals("code=$code 必须与 727 粗 site 同口径", InjuryLink.fromImpactSiteId(site.zoneId), viaSubzone)
        }
        assertEquals(InjuryZone.CORONA, InjuryLink.fromSubzoneCode("corona"))
        assertEquals(InjuryZone.CORONA, InjuryLink.fromSubzoneCode("sulcus"))
        assertEquals(InjuryZone.CORONA, InjuryLink.fromImpactSiteId("corona"))
    }

    @Test
    fun `正例_推演一步真消费748场景输入而非占位`() {
        val beat = SimBeat(penile = SimScenarios.penileTick(), injury = scene(subzoneCode = "shaftMid"))
        val done = SimEngine.advance(SceneState.start(), listOf(beat)) as SimRun.Done
        val stage = done.trace.steps.single().stages.first { it.part == penileStage }
        val expected = WorldModel.injuryLine(requireNotNull(InjurySource.inputFrom(beat.injury)))
        assertTrue("推演读数必须真含 748 结论：${stage.read}", stage.read.contains(expected))
        assertFalse("不得残留 pending:748", stage.read.contains("pending:748"))
        assertFalse("本步不许写伤情维", stage.wrote.any { it.dim == SimDim.INJURY })
    }

    @Test
    fun `负例_负压吸吮不映748七机制_明确absent`() {
        val input = InjurySource.inputFrom(scene(force = ForceKind.SUCTION))
        assertNull(input)
        assertEquals("受击后果=absent(该力不映748七机制)", InjurySource.lineFrom(scene(force = ForceKind.SUCTION)))
    }

    @Test
    fun `负例_冲击零档无受击_不补轻档`() {
        assertNull(InjurySource.inputFrom(scene(tier = 0)))
        assertEquals("受击后果=absent(冲击零档无受击)", InjurySource.lineFrom(scene(tier = 0)))
    }

    @Test
    fun `负例_未知775子区码与未给部位_明确报错或absent`() {
        assertThrows(IllegalArgumentException::class.java) { InjuryLink.fromSubzoneCode("not-a-subzone") }
        assertEquals("受击后果=absent(未给775子区或727部位)", InjurySource.lineFrom(scene(subzoneCode = null)))
        assertEquals("受击后果=absent(部位映射越界)", InjurySource.lineFrom(scene(subzoneCode = null, siteId = "perineum.x1")))
    }

    @Test
    fun `负例_未知775子区码走生产总装_不崩不回落粗桶且明确absent`() {
        val bad = scene(subzoneCode = "not-a-subzone", siteId = "perineum.x1")
        assertNull("未知 775 code 不得回落粗桶", InjurySource.inputFrom(bad))
        assertEquals("受击后果=absent(部位映射越界)", InjurySource.lineFrom(bad))
        val beat = SimBeat(penile = SimScenarios.penileTick(), injury = bad)
        val done = SimEngine.advance(SceneState.start(), listOf(beat)) as SimRun.Done
        val stage = done.trace.steps.single().stages.first { it.part == penileStage }
        assertTrue("推演读数须落明确 absent", stage.read.contains(InjurySource.ABSENT_TAG))
        assertFalse("不得残留 pending:748", stage.read.contains("pending:748"))
    }

    @Test
    fun `负例_缺深浅档或经过轮次不补SHALLOW_0`() {
        val noDepth = scene(depth = null)
        assertNull("缺深浅不得补 SHALLOW 出完整判定", InjurySource.inputFrom(noDepth))
        assertEquals("受击后果=absent(未给748深浅档)", InjurySource.lineFrom(noDepth))
        assertEquals(listOf("depth"), InjurySource.missingFactors(noDepth))

        val noElapsed = scene(elapsedRounds = null)
        assertNull("缺经过轮次不得补 0 出完整判定", InjurySource.inputFrom(noElapsed))
        assertEquals("受击后果=absent(未给748经过轮次)", InjurySource.lineFrom(noElapsed))
        assertEquals(listOf("elapsedRounds"), InjurySource.missingFactors(noElapsed))

        val bothMissing = scene(depth = null, elapsedRounds = null)
        assertEquals(listOf("depth", "elapsedRounds"), InjurySource.missingFactors(bothMissing))
        val beat = SimBeat(penile = SimScenarios.penileTick(), injury = noElapsed)
        val done = SimEngine.advance(SceneState.start(), listOf(beat)) as SimRun.Done
        val stage = done.trace.steps.single().stages.first { it.part == penileStage }
        // SimStep ⑤ 段只接 InjuryInput?，任何缺席统一落 ABSENT_TAG（1519 消费位置不改）；
        // 细分缺席原因由 InjurySource.lineFrom 给出，见上方断言。
        assertTrue("推演读数须落明确 absent", stage.read.contains(InjurySource.ABSENT_TAG))
        assertFalse("缺项不得伪装成机制行", stage.read.contains("受击后果=机制="))
    }

    @Test
    fun `正例_显式深浅与轮次与748既有档不回归`() {
        val full = scene(depth = DepthTier.DEEP, elapsedRounds = 2)
        val input = requireNotNull(InjurySource.inputFrom(full))
        assertEquals(DepthTier.DEEP, input.depth)
        assertEquals(2, input.elapsedRounds)
        val line = InjurySource.lineFrom(full)
        assertEquals(InjurySheet.render(input), line.removePrefix("受击后果="))
        assertTrue("深档须进渲染行", line.contains("深浅=深"))
        assertEquals(listOf<String>(), InjurySource.missingFactors(full))
    }

    @Test
    fun `缺省_无受击输入_世界模型与推演都走明确absent`() {
        assertNull(WorldModel.injuryOutcome(null))
        assertEquals(InjurySource.ABSENT_TAG, WorldModel.injuryLine(null))
        assertEquals(InjurySource.ABSENT_TAG, InjurySource.lineFrom(null))
        assertEquals(listOf("InjurySceneInput"), InjurySource.missingFactors(null))
        val noSite = scene(subzoneCode = null, siteId = null)
        assertEquals(listOf("subzoneCode/siteId"), InjurySource.missingFactors(noSite))
        val done = SimEngine.advance(SceneState.start(), listOf(SimScenarios.penileAlignedBeat())) as SimRun.Done
        val stage = done.trace.steps.single().stages.first { it.part == penileStage }
        assertTrue(stage.read.contains(InjurySource.ABSENT_TAG))
        assertFalse(stage.read.contains("pending:748"))
        assertTrue("缺省不伪装成正常机制行", stage.read.contains("受击后果=absent("))
    }
}
