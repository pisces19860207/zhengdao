// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千零七十二批 · 779 补八 行为夹具：嵌顿翻转 / 四体征联动 / 变异敏感点。
// F1–F5 是「变异必须红」的敏感点：嵌顿不翻、青筋不随受阻、两侧对称无依据、
// 显著水肿颜色如常、嵌顿无时序——都会让这里变红。
package com.example.zhengdao.baopu.state.geometry.applied

import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IncarcerationJudgeTest {

    /** 779 基线：软体·弹性·疲软，顶端×孔位×全入，回弹完全 ⇒ 基线「能过且可取」。 */
    private fun baseParams(): EntryParams {
        val scenario = EntryScenario(
            media = MediaKind.SOFT,
            form = MaterialForm.ELASTIC_FORM,
            behavior = BehaviorKind.ENTER,
            compressibility = CompressibilityTier.COMPRESSIBLE,
            elasticLimit = ElasticLimitTier.LOW,
            foldability = FoldabilityTier.FOLDABLE,
            rebound = ReboundTier.FULL,
            viscosity = ViscosityTier.THIN,
            particle = ParticleTier.NONE,
            expansion = ExpansionTier.NONE,
            bendRadius = BendRadiusTier.SMALL_BEND,
            channelPath = ChannelPath.STRAIGHT,
            erectState = ErectStateTier.FLACCID,
            thicknessTier = 1,
        )
        return EntryParams(scenario, EntryCell(EntrySegment.APEX, EntryTarget.APERTURE, EntryDepth.FULL))
    }

    private fun vein(prom: VeinProminenceTier): VeinState = VeinState(
        dims = mapOf(
            VeinDim.VISIBLE to if (prom == VeinProminenceTier.HIDDEN) 0 else 1,
            VeinDim.PROMINENCE to prom.level.coerceAtMost(2),
            VeinDim.MOBILE to 0,
            VeinDim.PULSE to 0,
        ),
        prominence = prom,
    )

    private fun signs(
        prom: VeinProminenceTier = VeinProminenceTier.OBVIOUS,
        proximal: SwellTier = SwellTier.OBVIOUS,
        distal: SwellTier = SwellTier.MARKED,
        basis: String? = null,
        tension: TensionTier = TensionTier.HIGH,
        gloss: GlossTier = GlossTier.SHEEN,
        color: ColorTier = ColorTier.CYANOTIC,
        timing: TimingTier? = TimingTier.TEENS,
    ): IncarcSigns = IncarcSigns(
        vein = vein(prom), proximalSwell = proximal, distalSwell = distal, balanceBasis = basis,
        skinTension = tension, gloss = gloss, color = color, timing = timing,
    )

    private fun input(
        inserted: Boolean = true,
        transition: Transition = Transition.FLACCID_TO_ERECT,
        venous: VenousReturn = VenousReturn.OBSTRUCTED,
        signs: IncarcSigns = signs(),
    ): IncarcerationInput = IncarcerationInput(baseParams(), inserted, transition, venous, signs)

    /** R1：五条各有档表，档数与 1009/1066 对齐。 */
    @Test
    fun `R1_五条各有档表`() {
        assertEquals(4, VeinDim.entries.size)
        assertEquals(4, VeinProminenceTier.entries.size)
        assertEquals(4, SwellTier.entries.size)
        assertEquals(4, ColorTier.entries.size)
        assertEquals(5, GlossTier.entries.size)
        assertEquals(3, TimingTier.entries.size)
        assertEquals("状态转变", IncarcLimit.STATE_TRANSITION.label)
        assertTrue(Transition.FLACCID_TO_ERECT.label.contains("勃起"))
    }

    /** R2 / F1：疲软插入 + 疲软→勃起 ⇒ 取出从「可取」翻成「不可取（嵌顿）」，limitBy=状态转变。 */
    @Test
    fun `F1_嵌顿必须翻转`() {
        val v = IncarcerationJudge.judge(input())
        assertEquals("779 基线是能过（软时可到底）", EntryState.PASS, v.base.state)
        assertEquals(EntryState.PASS, v.base.exitVerdict)
        assertTrue(v.incarcerated)
        assertEquals(ExitOutcome.INCARCERATED, v.exitOutcome)
        assertEquals(IncarcLimit.STATE_TRANSITION, v.incarcLimit)
        // 负例：没插入 / 无转变 ⇒ 不翻
        val notInserted = IncarcerationJudge.judge(input(inserted = false))
        assertFalse(notInserted.incarcerated)
        assertEquals(ExitOutcome.RECOVERABLE, notInserted.exitOutcome)
        assertNull(notInserted.incarcLimit)
        val noTransition = IncarcerationJudge.judge(input(transition = Transition.NONE))
        assertFalse(noTransition.incarcerated)
        assertEquals(ExitOutcome.RECOVERABLE, noTransition.exitOutcome)
    }

    /** F2：回流受阻却青筋不显 ⇒ 红。 */
    @Test
    fun `F2_回流受阻青筋不显必须红`() {
        val v = IncarcerationJudge.judge(input(signs = signs(prom = VeinProminenceTier.HIDDEN)))
        assertTrue(v.redFindings().any { it.code == "青筋不显" })
        // 负例：青筋随受阻升到「明显」⇒ 不再红
        val ok = IncarcerationJudge.judge(input(signs = signs(prom = VeinProminenceTier.OBVIOUS)))
        assertFalse(ok.redFindings().any { it.code == "青筋不显" })
    }

    /** F3：两侧鼓胀判成对称且无依据 ⇒ 红；给依据则放行。 */
    @Test
    fun `F3_两侧对称无依据必须红`() {
        val sym = IncarcerationJudge.judge(
            input(signs = signs(proximal = SwellTier.OBVIOUS, distal = SwellTier.OBVIOUS, basis = null)),
        )
        assertTrue(sym.redFindings().any { it.code == "鼓胀对称无依据" })
        val based = IncarcerationJudge.judge(
            input(signs = signs(proximal = SwellTier.OBVIOUS, distal = SwellTier.OBVIOUS, basis = "卡压点位于体外环口")),
        )
        assertFalse(based.redFindings().any { it.code == "鼓胀对称无依据" })
        // 可不对称：体内/体外各一档，不必相等
        val asym = IncarcerationJudge.judge(
            input(signs = signs(proximal = SwellTier.OBVIOUS, distal = SwellTier.MARKED)),
        )
        assertFalse(asym.redFindings().any { it.code == "鼓胀对称无依据" })
    }

    /** F4：显著水肿却颜色如常 ⇒ 红。 */
    @Test
    fun `F4_显著水肿颜色如常必须红`() {
        val v = IncarcerationJudge.judge(
            input(signs = signs(proximal = SwellTier.MARKED, distal = SwellTier.OBVIOUS, color = ColorTier.NORMAL)),
        )
        assertTrue(v.redFindings().any { it.code == "颜色如常" })
    }

    /** F5：嵌顿场景无时序档 ⇒ 红。 */
    @Test
    fun `F5_嵌顿无时序必须红`() {
        val v = IncarcerationJudge.judge(input(signs = signs(timing = null)))
        assertTrue(v.redFindings().any { it.code == "无时序" })
    }

    /** R3：青筋/鼓胀/颜色/时序四体征随状态联动；正向全绿。 */
    @Test
    fun `R3_四体征随状态联动`() {
        assertEquals(VeinProminenceTier.HIDDEN, IncarcerationJudge.expectedProminence(VenousReturn.NORMAL))
        assertEquals(VeinProminenceTier.OBVIOUS, IncarcerationJudge.expectedProminence(VenousReturn.OBSTRUCTED))
        assertEquals(ColorTier.NORMAL, IncarcerationJudge.expectedColor(SwellTier.NONE))
        assertEquals(ColorTier.CYANOTIC, IncarcerationJudge.expectedColor(SwellTier.MARKED))
        assertEquals(GlossTier.NONE, IncarcerationJudge.expectedGloss(TensionTier.LOW))
        assertEquals(GlossTier.SHEEN, IncarcerationJudge.expectedGloss(TensionTier.HIGH))

        val ok = IncarcerationJudge.judge(
            input(
                signs = signs(
                    prom = VeinProminenceTier.OBVIOUS,
                    proximal = SwellTier.OBVIOUS, distal = SwellTier.MARKED,
                    tension = TensionTier.HIGH, gloss = GlossTier.SHEEN,
                    color = ColorTier.CYANOTIC, timing = TimingTier.TEENS,
                ),
            ),
        )
        assertTrue("正向应无红灯：${ok.redFindings()}", ok.redFindings().isEmpty())
        // 嵌顿必致回流受阻：受阻写「通畅」即红
        val wrong = IncarcerationJudge.judge(input(venous = VenousReturn.NORMAL, signs = signs(prom = VeinProminenceTier.HIDDEN)))
        assertTrue(wrong.redFindings().any { it.code == "回流未阻" })
    }

    /** R5：779 语义不变（网格 176、11 段、5 态；779 的 LimitBy 不掺「状态转变」）。 */
    @Test
    fun `R5_779语义不变`() {
        assertEquals(176, EntryTables.GRID_CELLS)
        assertEquals(11, EntrySegment.COUNT)
        assertEquals(4, EntryTarget.COUNT)
        assertEquals(4, EntryDepth.entries.size)
        assertEquals(5, EntryState.entries.size)
        assertTrue("状态转变是补八自己的 IncarcLimit，不改 779 的 LimitBy", LimitBy.entries.none { it.label == "状态转变" })
    }

    /** R4 / 805：出口不出量、不做诊断；不含「必须就医」。 */
    @Test
    fun `R4_出口过805且无医疗建议`() {
        val line = IncarcerationGuard.line(IncarcerationJudge.judge(input()))
        assertNull("不许带长度／面积单位", BodyPartGuard.measureHit(line))
        assertTrue("不许带诊断词", BodyPartGuard.diagnosisHits(line).isEmpty())
        assertFalse("不许出现医疗建议", line.contains("就医"))
        assertFalse(line.contains("必须就医"))
        assertFalse(line.contains("就诊"))
        assertNotNull(BodyPartGuard.measureHit(line + " 3" + "c" + "m"))
    }

    /** 出口唯一：同输入两跑逐字一致。 */
    @Test
    fun `出口唯一_同输入两跑一致`() {
        fun snap(): String = IncarcerationGuard.line(IncarcerationJudge.judge(input()))
        val first = snap()
        assertEquals(first, snap())
        assertTrue(first.contains("[嵌顿]是"))
    }
}
