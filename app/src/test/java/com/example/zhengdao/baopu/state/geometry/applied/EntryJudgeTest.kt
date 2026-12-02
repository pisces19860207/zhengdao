// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十九批 · 行为夹具：176 格 / 三态 / 六补丁 / 补七 弯曲半径 / 进出两栏。
// F1–F6 是「变异必须红」的敏感点：只按刚体判、把可扩张当无限、缺 harmRef、
// 只按截面判、直角不可弯却判能过——都会让这里的断言变红。
package com.example.zhengdao.baopu.state.geometry.applied

import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EntryJudgeTest {

    private fun sc(
        media: MediaKind = MediaKind.SOFT,
        form: MaterialForm = MaterialForm.ELASTIC_FORM,
        behavior: BehaviorKind = BehaviorKind.ENTER,
        compress: CompressibilityTier = CompressibilityTier.COMPRESSIBLE,
        elastic: ElasticLimitTier? = ElasticLimitTier.LOW,
        fold: FoldabilityTier? = FoldabilityTier.FOLDABLE,
        rebound: ReboundTier = ReboundTier.PARTIAL,
        viscosity: ViscosityTier? = ViscosityTier.THIN,
        particle: ParticleTier? = ParticleTier.NONE,
        expansion: ExpansionTier = ExpansionTier.NONE,
        bend: BendRadiusTier = BendRadiusTier.SMALL_BEND,
        path: ChannelPath = ChannelPath.STRAIGHT,
        erect: ErectStateTier = ErectStateTier.FLACCID,
        thickness: Int = 1,
        connected: Boolean = true,
    ): EntryScenario = EntryScenario(
        media = media, form = form, behavior = behavior, compressibility = compress,
        elasticLimit = elastic, foldability = fold, rebound = rebound, viscosity = viscosity,
        particle = particle, expansion = expansion, bendRadius = bend, channelPath = path,
        erectState = erect, thicknessTier = thickness, containerConnected = connected,
    )

    private fun judge(seg: EntrySegment, tgt: EntryTarget, depth: EntryDepth, s: EntryScenario = sc()): EntryVerdict =
        EntryJudge.judge(EntryParams(s, EntryCell(seg, tgt, depth)))

    /** R1/R2：11×4×4=176 格，每格有结论，三态分布如定稿。 */
    @Test
    fun `R1_网格176每格有结论`() {
        val all = EntryJudge.survey(sc())
        assertEquals(176, all.size)
        assertEquals("每格唯一", 176, all.map { it.params.line() }.toSet().size)
        assertTrue("不许整格缺结论", all.all { it.state != EntryState.ABSENT })
        val dist = all.groupingBy { it.state }.eachCount()
        assertEquals("能过 96", 96, dist[EntryState.PASS] ?: 0)
        assertEquals("超预算 30", 30, dist[EntryState.OVER_BUDGET] ?: 0)
        assertEquals("硬限不可 50", 50, dist[EntryState.NOFIT] ?: 0)
        assertEquals("三态都出现", 3, all.map { it.state.fitTier }.toSet().size)
    }

    /** F1：只按刚体一刀切（无视软预算）⇒ 这条会红。软超预算必须判 OVER_BUDGET，不是 PASS／NOFIT。 */
    @Test
    fun `F1_软预算判不可不许退回刚体一刀切`() {
        val v = judge(EntrySegment.GLANS_BODY, EntryTarget.APERTURE, EntryDepth.PARTIAL, sc(expansion = ExpansionTier.NONE))
        assertEquals(EntryState.OVER_BUDGET, v.state)
        assertEquals(LimitBy.SOFT_BUDGET, v.limitBy)
        assertFalse("超预算是判不可", v.state.judgedPass)
        assertNotNull(v.harmRef)
    }

    /** F2：把可扩张当无限 ⇒ 这条会红。折叠 4 层 D_eff=4 超最小截面，就算可大幅扩也装不下。 */
    @Test
    fun `F2_可扩张不许当无限`() {
        val s = sc(form = MaterialForm.FOLD_FORM, fold = FoldabilityTier.REPEAT, thickness = 1, expansion = ExpansionTier.MUCH)
        val v = judge(EntrySegment.GLANS_BODY, EntryTarget.APERTURE, EntryDepth.PARTIAL, s)
        assertEquals(4, v.dEff.tier)
        assertEquals("4 档需求 > 3 档预算必判不可", EntryState.OVER_BUDGET, v.state)
        assertEquals(LimitBy.SOFT_BUDGET, v.limitBy)
    }

    /** F3：判不可缺 harmRef ⇒ 这条与构造自证都会红。必须引 899。 */
    @Test
    fun `F3_判不可必须带harmRef引899`() {
        val over = judge(EntrySegment.GLANS_BODY, EntryTarget.APERTURE, EntryDepth.PARTIAL, sc(expansion = ExpansionTier.NONE))
        val hard = judge(EntrySegment.ROOT, EntryTarget.APERTURE, EntryDepth.PARTIAL, sc(expansion = ExpansionTier.NONE))
        val bend = judge(EntrySegment.APEX, EntryTarget.ORAL, EntryDepth.PARTIAL, sc(erect = ErectStateTier.ERECT, path = ChannelPath.RIGHT_ANGLE, bend = BendRadiusTier.UNBENDABLE))
        listOf(over, hard, bend).forEach { v ->
            assertNotNull("判不可必须有 harmRef：${v.state}", v.harmRef)
            assertEquals("899", v.harmRef!!.source)
        }
    }

    /** F5：通道需直角转弯、勃起态不可弯，却判能过 ⇒ 这条会红。 */
    @Test
    fun `F5_直角转弯不可弯判不可`() {
        val v = judge(
            EntrySegment.APEX, EntryTarget.ORAL, EntryDepth.PARTIAL,
            sc(erect = ErectStateTier.ERECT, path = ChannelPath.RIGHT_ANGLE, bend = BendRadiusTier.UNBENDABLE),
        )
        assertEquals("能过截面但不可弯", EntryState.UNBENDABLE, v.state)
        assertEquals(LimitBy.CHANNEL_PATH, v.limitBy)
        assertFalse(v.state.judgedPass)
    }

    /** F6：只按截面判、通道走向不入判据 ⇒ 这条会红。同输入直道能过，转弯不可弯就判不可。 */
    @Test
    fun `F6_通道走向必须入判据`() {
        fun run(path: ChannelPath): EntryVerdict = judge(
            EntrySegment.APEX, EntryTarget.ORAL, EntryDepth.PARTIAL,
            sc(erect = ErectStateTier.ERECT, path = path, bend = BendRadiusTier.UNBENDABLE),
        )
        assertEquals("直道：不必弯，能过", EntryState.PASS, run(ChannelPath.STRAIGHT).state)
        assertEquals("单弯：要弯，不可", EntryState.UNBENDABLE, run(ChannelPath.SINGLE_BEND).state)
        assertEquals("多弯：要弯，不可", EntryState.UNBENDABLE, run(ChannelPath.MULTI_BEND).state)
        assertEquals("直角：要弯，不可", EntryState.UNBENDABLE, run(ChannelPath.RIGHT_ANGLE).state)
    }

    /** 补七：可小弯能跟转角走，弯曲半径档真参与（R8）。 */
    @Test
    fun `R8_可小弯能过直角`() {
        val v = judge(
            EntrySegment.APEX, EntryTarget.ORAL, EntryDepth.PARTIAL,
            sc(erect = ErectStateTier.ERECT, path = ChannelPath.RIGHT_ANGLE, bend = BendRadiusTier.SMALL_BEND),
        )
        assertEquals(EntryState.PASS, v.state)
        assertNull(v.limitBy)
    }

    /** 补五：刚性小口给 enterVerdict / exitVerdict 两栏；进入可行 ≠ 取出可行。 */
    @Test
    fun `R5_进出两栏刚性小口`() {
        val v = judge(EntrySegment.APEX, EntryTarget.APERTURE, EntryDepth.PARTIAL, sc(rebound = ReboundTier.PARTIAL))
        assertEquals("进入能过", EntryState.PASS, v.state)
        assertEquals(EntryState.PASS, v.enterVerdict)
        assertEquals("零间隙 + 部分回弹 ⇒ 取出判不可", EntryState.NOFIT, v.exitVerdict)
        assertEquals(ExitPlan.WAIT_STATE, v.exitPlan)
        // 非刚性小口不出两栏
        val oral = judge(EntrySegment.APEX, EntryTarget.ORAL, EntryDepth.PARTIAL)
        assertNull(oral.enterVerdict)
        assertNull(oral.exitVerdict)
    }

    /** 补四：D_eff 三算法各一例，且都写清怎么算的。 */
    @Test
    fun `R4_Deff三算法各一例`() {
        val rigid = computeDEff(sc(media = MediaKind.RIGID, form = MaterialForm.RIGID_FORM), EntrySegment.GLANS_BODY)
        assertEquals(2, rigid.tier)
        assertTrue(rigid.how.contains("刚体"))

        val elastic = computeDEff(sc(media = MediaKind.SOFT, form = MaterialForm.ELASTIC_FORM, elastic = ElasticLimitTier.HIGH), EntrySegment.GLANS_BODY)
        assertEquals(0, elastic.tier)
        assertTrue(elastic.how.contains("拉伸比"))

        val fold = computeDEff(sc(media = MediaKind.SOFT, form = MaterialForm.FOLD_FORM, fold = FoldabilityTier.REPEAT, thickness = 2), EntrySegment.GLANS_BODY)
        assertEquals(8, fold.tier)
        assertTrue(fold.how.contains("层数"))

        val fluid = computeDEff(sc(media = MediaKind.FLUID, form = MaterialForm.FLUID_FORM), EntrySegment.GLANS_BODY)
        assertNull(fluid.tier)
        assertTrue(fluid.how.contains("容器"))
    }

    /** 补五：勃起近刚体，D_eff 不再按拉伸比缩小。 */
    @Test
    fun `勃起态Deff近D`() {
        val v = computeDEff(sc(erect = ErectStateTier.ERECT, form = MaterialForm.ELASTIC_FORM, elastic = ElasticLimitTier.HIGH), EntrySegment.GLANS_BODY)
        assertEquals(2, v.tier)
        assertTrue(v.how.contains("刚体"))
    }

    /** 补二：流质只看容器，四种不可各一例 + 一例能过。 */
    @Test
    fun `补二_流质四种不可`() {
        fun fluid(target: EntryTarget, depth: EntryDepth, connected: Boolean = true, viscosity: ViscosityTier = ViscosityTier.THIN, particle: ParticleTier = ParticleTier.NONE): EntryVerdict =
            judge(EntrySegment.APEX, target, depth, sc(media = MediaKind.FLUID, form = MaterialForm.FLUID_FORM, viscosity = viscosity, particle = particle, connected = connected))

        assertEquals(LimitBy.CONTINUITY, fluid(EntryTarget.CAVITY, EntryDepth.PARTIAL, connected = false).limitBy)
        assertEquals(LimitBy.CAPACITY, fluid(EntryTarget.APERTURE, EntryDepth.PARTIAL).limitBy)
        assertEquals(LimitBy.PARTICLE, fluid(EntryTarget.CAVITY, EntryDepth.FULL, particle = ParticleTier.COARSE).limitBy)
        assertEquals(LimitBy.VISCOSITY, fluid(EntryTarget.APERTURE, EntryDepth.CONTACT, viscosity = ViscosityTier.GLUTINOUS).limitBy)
        assertEquals(EntryState.PASS, fluid(EntryTarget.CAVITY, EntryDepth.FULL).state)
    }

    /** 补三：行为四分，各自判据不同，输出带行为名。 */
    @Test
    fun `补三_行为四分`() {
        fun beh(b: BehaviorKind, target: EntryTarget = EntryTarget.ORAL, depth: EntryDepth = EntryDepth.PARTIAL, elastic: ElasticLimitTier = ElasticLimitTier.LOW, fold: FoldabilityTier = FoldabilityTier.FOLDABLE, compress: CompressibilityTier = CompressibilityTier.COMPRESSIBLE): EntryVerdict =
            judge(EntrySegment.APEX, target, depth, sc(behavior = b, elastic = elastic, fold = fold, compress = compress))

        assertEquals(EntryState.PASS, beh(BehaviorKind.ENTER).state)
        // 包裹：周长不够套不上
        assertEquals(LimitBy.PERIMETER, beh(BehaviorKind.WRAP, elastic = ElasticLimitTier.NONE, fold = FoldabilityTier.UNFOLDABLE).limitBy)
        assertEquals(EntryState.PASS, beh(BehaviorKind.WRAP, elastic = ElasticLimitTier.HIGH, fold = FoldabilityTier.EASY).state)
        // 覆盖：面积不够盖不住
        assertEquals(LimitBy.AREA, beh(BehaviorKind.COVER, fold = FoldabilityTier.UNFOLDABLE, compress = CompressibilityTier.MINOR).limitBy)
        assertEquals(EntryState.PASS, beh(BehaviorKind.COVER, fold = FoldabilityTier.REPEAT).state)
        // 贴合：无体积交换，超接触面不可
        assertEquals(LimitBy.DEPTH, beh(BehaviorKind.ADHERE, depth = EntryDepth.BEYOND).limitBy)
        assertEquals(EntryState.PASS, beh(BehaviorKind.ADHERE, depth = EntryDepth.CONTACT).state)
        assertEquals(BehaviorKind.WRAP, beh(BehaviorKind.WRAP).behavior)
    }

    /** 补六：平方立方——站立／行走通常不可能，躺卧可行须标「非人类设定」。 */
    @Test
    fun `补六_平方立方`() {
        assertTrue(ScaleLaw.judge(BodyPose.STANDING, BodyScale.NORMAL).feasible)
        val stand = ScaleLaw.judge(BodyPose.STANDING, BodyScale.GIANT)
        assertFalse(stand.feasible)
        assertEquals(LimitBy.SQUARE_CUBE, stand.limitBy)
        assertFalse(ScaleLaw.judge(BodyPose.WALKING, BodyScale.GIANT).feasible)
        val lie = ScaleLaw.judge(BodyPose.LYING, BodyScale.GIANT)
        assertTrue(lie.feasible)
        assertTrue("躺卧可行须标非人类设定", lie.note.contains("非人类设定"))
    }

    /** R6：缺参 absent，且不许整表略（176 格全在，只是每格条件不足）。 */
    @Test
    fun `R6_缺参absent不整表略`() {
        val s = sc(elastic = null)
        assertFalse(s.complete)
        assertTrue(s.missing.contains("弹性极限"))
        val v = judge(EntrySegment.APEX, EntryTarget.ORAL, EntryDepth.PARTIAL, s)
        assertEquals(EntryState.ABSENT, v.state)
        assertNull(v.limitBy)
        assertNull(v.harmRef)
        assertTrue("缺项要列出", v.reason.contains("缺"))
        val all = EntryJudge.survey(s)
        assertEquals("整表不略", 176, all.size)
        assertTrue(all.all { it.state == EntryState.ABSENT })
    }

    /** R3：limitBy 必须指到具体一条，不写「综合」；关键格子各对一条。 */
    @Test
    fun `R3_limitBy具体不写综合`() {
        val all = EntryJudge.survey(sc(expansion = ExpansionTier.NONE))
        val labels = all.mapNotNull { it.limitBy }.map { it.label }.toSet()
        assertTrue(labels.isNotEmpty())
        assertFalse("不许写综合", labels.contains("综合"))
        assertTrue(labels.all { label -> LimitBy.entries.any { it.label == label } })

        assertEquals(LimitBy.SOFT_BUDGET, judge(EntrySegment.GLANS_BODY, EntryTarget.APERTURE, EntryDepth.PARTIAL).limitBy)
        assertEquals(LimitBy.HARD_LIMIT, judge(EntrySegment.ROOT, EntryTarget.APERTURE, EntryDepth.PARTIAL).limitBy)
        assertEquals(LimitBy.CAPACITY, judge(EntrySegment.APEX, EntryTarget.ORAL, EntryDepth.BEYOND).limitBy)
    }

    /** 方向性：meatus 是出口（§三）；行里写清谁进谁受。 */
    @Test
    fun `方向性_meatus是出口`() {
        assertTrue(EntrySegment.MEATUS.isExit)
        assertFalse(EntrySegment.APEX.isExit)
        val v = judge(EntrySegment.MEATUS, EntryTarget.ORAL, EntryDepth.PARTIAL)
        assertTrue(v.line().contains("谁进=尿道口"))
        assertTrue(v.line().contains("谁受=口"))
    }

    /** 出口过 805：不出长度／面积／百分比，不做诊断。 */
    @Test
    fun `出口过805不出量不做诊断`() {
        val v = judge(EntrySegment.GLANS_BODY, EntryTarget.ORAL, EntryDepth.PARTIAL)
        val line = EntryGuard.line(v, ScaleLaw.judge(BodyPose.LYING, BodyScale.GIANT))
        assertNull("不许带长度／面积单位", BodyPartGuard.measureHit(line))
        assertTrue("不许带诊断词", BodyPartGuard.diagnosisHits(line).isEmpty())
        // 负例：注入长度单位必须被咬住
        assertNotNull(BodyPartGuard.measureHit(line + " 3" + "c" + "m"))
    }

    /** 唯一出口：同输入两跑逐字一致。 */
    @Test
    fun `出口唯一_同输入两跑一致`() {
        val s = sc()
        fun snap(): String = EntryJudge.survey(s).joinToString("\n") { EntryGuard.line(it) }
        val first = snap()
        assertEquals(first, snap())
        assertFalse(first.isBlank())
    }

    /** 表格自检：档表在类加载时已断言 176；这里再钉一次关键档数。 */
    @Test
    fun `表格_11段4目标4深度`() {
        assertEquals(176, EntryTables.GRID_CELLS)
        assertEquals(11, EntrySegment.COUNT)
        assertEquals(4, EntryTarget.COUNT)
        assertEquals(4, EntryDepth.entries.size)
        assertTrue("通道走向至少四种", ChannelPath.entries.size >= 4)
        assertTrue("走向真有两种方向", ChannelPath.entries.any { it.turning } && ChannelPath.entries.any { !it.turning })
    }
}
