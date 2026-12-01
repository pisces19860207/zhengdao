// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百四十二批 · 行为夹具 F1–F4 ＋ 三态/站位/穿帮/可见范围读数。
package com.example.zhengdao.baopu.state.geometry.applied

import com.example.zhengdao.baopu.state.containment.Stance
import com.example.zhengdao.baopu.state.view.FovTier
import com.example.zhengdao.baopu.state.view.NodeRef
import com.example.zhengdao.baopu.state.view.OcclusionClaim
import com.example.zhengdao.baopu.state.view.SceneLayer
import com.example.zhengdao.baopu.state.view.Visibility
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpeningJudgeTest {

    private fun params(
        h: CenterHeightTier? = CenterHeightTier.HIGH,
        d: ApertureTier? = ApertureTier.LARGE,
        t: WallTier? = WallTier.THIN,
    ): OpeningParams = OpeningParams(h, d, t)

    /** F1：壁厚收了但没进判定 ⇒ 必须红。这里钉住「薄壁能过、厚壁不能过」。 */
    @Test
    fun `F1_壁厚真参与判定`() {
        val thin = OpeningJudge.judge(params(t = WallTier.THIN), Stance.STAND_FRONT)
        val thick = OpeningJudge.judge(params(t = WallTier.THICK), Stance.STAND_FRONT)
        assertEquals(OpeningState.PASS, thin.state)
        assertEquals(OpeningState.BLOCKED, thick.state)
        assertEquals(listOf(BlockReason.APERTURE_TOO_NARROW), thick.blockers)
        assertEquals(1, effectiveDiameter(ApertureTier.MEDIUM, WallTier.THIN))
        assertEquals(0, effectiveDiameter(ApertureTier.MEDIUM, WallTier.MEDIUM))
        assertEquals(-1, effectiveDiameter(ApertureTier.MEDIUM, WallTier.THICK))
    }

    /** F2：缺参数仍给结论 ⇒ 必须红。这里钉住「缺参只报条件不足并列出缺哪几项」。 */
    @Test
    fun `F2_缺参不给结论只列缺项`() {
        val one = OpeningJudge.judge(params(d = null), Stance.KNEEL)
        assertEquals(OpeningState.ABSENT, one.state)
        assertEquals(listOf("内径"), one.missing)
        assertTrue(one.blockers.isEmpty())
        assertNull(one.effectiveDiameter)

        val none = OpeningJudge.judge(OpeningParams(null, null, null), Stance.STAND_FRONT)
        assertEquals(OpeningState.ABSENT, none.state)
        assertEquals(listOf("孔心高度", "内径", "壁厚"), none.missing)
        assertTrue("[孔位]条件不足|孔心缺／内径缺／壁厚缺|站在开口前|缺=孔心高度、内径、壁厚" == none.line())
    }

    /** F3：穿帮清单只有 1 条 ⇒ 必须红。这里钉住「五条清单、同一输入命中三条」。 */
    @Test
    fun `F3_穿帮清单至少三条且逐条可判`() {
        assertTrue("穿帮清单不足三条", OpeningSheet.TELLS.size >= 3)
        val p = params(h = CenterHeightTier.LOW, d = ApertureTier.SMALL, t = WallTier.THIN)
        val hit = OpeningSheet.tellsFor(p, Stance.STAND_FRONT)
        assertEquals(3, hit.size)
        assertEquals(
            setOf(TellCode.THIN_WALL_BREAKTHROUGH, TellCode.NARROW_JAM, TellCode.LOW_HOLE_BEND),
            hit.map { it.code }.toSet(),
        )
        // 每条规则都要能被某组输入命中——不是贴着不判的死句。
        val probes = listOf(
            p to Stance.STAND_FRONT,                                                  // 薄壁穿出／窄孔卡住／低孔弯腰
            params(h = CenterHeightTier.HIGH, d = ApertureTier.LARGE) to Stance.KNEEL, // 高孔够不着
            params(h = CenterHeightTier.LOW, d = ApertureTier.LARGE, t = WallTier.THICK) to Stance.PRONE, // 厚墙隧道
        )
        val covered = TellCode.entries.filter { code ->
            probes.any { (probe, stance) -> OpeningSheet.tellsFor(probe, stance).any { it.code == code } }
        }
        assertEquals("每条穿帮都要能被某个输入命中", TellCode.entries.toSet(), covered.toSet())
        // 换站位命中集必须不同——站位真参与穿帮。
        assertEquals(2, OpeningSheet.tellsFor(p, Stance.PRONE).size)
    }

    /** F4：三参数齐＋三态＋站位＋穿帮≥3 ⇒ GREEN（综合）。 */
    @Test
    fun `F4_三参数齐三态站位穿帮可见全绿`() {
        val p = params()
        val survey = OpeningJudge.survey(p)
        assertEquals(4, survey.size)
        assertEquals(4, survey.map { it.stance }.toSet().size)

        val claims = listOf(
            OcclusionClaim(NodeRef("wall", SceneLayer.OBJECT), NodeRef("hole", SceneLayer.OBJECT), true),
        )
        val vis = OpeningSheet.visibilityTable(p, FovTier.WIDE, claims)
        assertEquals(4, vis.size)
        assertTrue(vis.all { it.blockedBy == 1 })
        assertTrue(vis.any { it.band != Visibility.OUTSIDE })

        val verdict = OpeningJudge.judge(p, Stance.STAND_FRONT)
        val line = OpeningGuard.line(verdict, OpeningSheet.tellsFor(p, Stance.STAND_FRONT), vis)
        assertTrue(line.startsWith("[孔位]能过|"))
        assertEquals(line, OpeningGuard.line(verdict, OpeningSheet.tellsFor(p, Stance.STAND_FRONT), vis))
    }

    /** 三态样例：能过 / 不能过（带阻断）/ 条件不足（带缺项）。 */
    @Test
    fun `三态样例_能过不能不足各一条`() {
        val pass = OpeningJudge.judge(params(), Stance.STAND_FRONT)
        val block = OpeningJudge.judge(params(h = CenterHeightTier.LOW, d = ApertureTier.SMALL), Stance.STAND_FRONT)
        val absent = OpeningJudge.judge(params(d = null), Stance.KNEEL)
        assertEquals(OpeningState.PASS, pass.state)
        assertEquals(OpeningState.BLOCKED, block.state)
        assertEquals(OpeningState.ABSENT, absent.state)
        assertTrue(pass.blockers.isEmpty())
        assertTrue(block.blockers.isNotEmpty())
        assertTrue("[孔位]不能过" in block.line())
    }

    /** R3：站位档至少两种且结论可能不同。 */
    @Test
    fun `站位档至少两种且结论不同`() {
        val p = params()
        val stand = OpeningJudge.judge(p, Stance.STAND_FRONT)
        val kneel = OpeningJudge.judge(p, Stance.KNEEL)
        assertEquals(OpeningState.PASS, stand.state)
        assertEquals(OpeningState.BLOCKED, kneel.state)
        assertEquals(listOf(BlockReason.HEIGHT_UNREACHABLE), kneel.blockers)
    }

    /** R5：可见范围引 860 视锥三态，861 遮挡结论只收不算。 */
    @Test
    fun `可见范围引860视锥与861遮挡`() {
        val p = params()
        val wide = OpeningSheet.visibilityTable(p, FovTier.WIDE)
        val claims = listOf(
            OcclusionClaim(NodeRef("wall", SceneLayer.OBJECT), NodeRef("hole", SceneLayer.OBJECT), true),
            OcclusionClaim(NodeRef("curtain", SceneLayer.OBJECT), NodeRef("hole", SceneLayer.OBJECT), false),
        )
        val withClaim = OpeningSheet.visibilityTable(p, FovTier.WIDE, claims)
        assertTrue(wide.all { it.blockedBy == 0 })
        assertTrue(withClaim.all { it.blockedBy == 1 }) // 只数 blocks=true 的，不自己算几何
        assertEquals(Visibility.INSIDE, wide.first { it.stance == Stance.STAND_FRONT }.band)

        val narrow = OpeningSheet.visibilityTable(p, FovTier.NARROW)
        assertTrue(narrow.any { it.band == Visibility.OUTSIDE })
        val verdict = OpeningJudge.judge(p, Stance.STAND_FRONT)
        assertTrue(
            OpeningGuard.findings(verdict, emptyList(), narrow)
                .any { it.code == "视野外" && it.state == OpeningFindingState.HINT },
        )
    }

    /** 复用 655：模拟口径注记随结论走，不冒充实测。 */
    @Test
    fun `结论带655模拟非测量注记`() {
        assertEquals("模拟非测量", OpeningJudge.judge(params(), Stance.STAND_FRONT).note)
        assertEquals("模拟非测量", OpeningJudge.judge(params(d = null), Stance.KNEEL).note)
    }

    /** 出口唯一：同一输入两跑逐字一致。 */
    @Test
    fun `出口唯一_同输入两跑逐字一致`() {
        val p = params()
        fun snapshot(): String = buildString {
            OpeningJudge.survey(p).forEach { v ->
                append(OpeningGuard.line(v, OpeningSheet.tellsFor(p, v.stance), OpeningSheet.visibilityTable(p, FovTier.MEDIUM)))
                append('\n')
            }
        }
        val first = snapshot()
        assertEquals(first, snapshot())
        assertFalse(first.isBlank())
    }
}
