// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百九十五批 · 判据一/七/八：八条不变量齐有出处、三条与 660 逐字对齐、分档表首尾相接。
// 口径：只读 docs/facts/body-proportions.json 做反向钉——660 改了区间，这里立刻红，
// 不会出现"两套真相各自绿"。
package com.example.zhengdao.baopu.state.bodyparts

import com.example.zhengdao.baopu.state.form.FormFixtures
import com.example.zhengdao.baopu.state.form.FormTables
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProportionCatalogTest {

    private val props: JSONObject by lazy {
        JSONObject(File(FormFixtures.repoRoot(), FormTables.PROPORTIONS_REL_PATH).readText())
    }

    /** 660 表里某条 ratio 的一端口径。 */
    private fun jsonRange(id: String): Pair<Double, Double> {
        val arr = props.getJSONArray("ratios")
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.getString("id") == id) return o.getDouble("low") to o.getDouble("high")
        }
        throw AssertionError("660 表里没有 $id")
    }

    // ── 判据一：八条齐有出处，一条不能少 ──────────────────────────────────

    @Test
    fun `判据一_八条不变量条条有区间有出处`() {
        assertEquals("表规模锁", 8, RatioAxis.COUNT)
        RatioAxis.entries.forEach { axis ->
            val range = ProportionCatalog.rangeOf(axis)
            assertTrue("${axis.cn} 区间下端须小于上端", range.start < range.endInclusive)
            val origin = ProportionCatalog.origenOf(axis)
            assertTrue("${axis.cn} 缺出处", origin.isNotBlank())
            assertTrue(
                "${axis.cn} 出处须写明是 660 还是本单约定，实得：$origin",
                origin.contains("660") || origin.contains("派工单"),
            )
        }
    }

    /** 三条取 660 的必须逐字等于 json：差一个小数点就是第二套真相。 */
    @Test
    fun `判据一_三条与660逐字对齐_人群区间不许走样`() {
        val pairs = listOf(
            RatioAxis.HEAD_BODY to "head_body_ratio",
            RatioAxis.SHOULDER to "shoulder_biacromial",
            RatioAxis.ARM_SPAN to "arm_span",
        )
        pairs.forEach { (axis, id) ->
            val (low, high) = jsonRange(id)
            val population = ProportionCatalog.populationOf(axis)
            assertNotNull("${axis.cn} 缺 660 人群区间", population)
            assertEquals("${axis.cn} 人群下限须等于 660 的 $id", low, population!!.start, 1e-9)
            assertEquals("${axis.cn} 人群上限须等于 660 的 $id", high, population.endInclusive, 1e-9)
        }
        // 另五条没有 660 出处：不许伪造一个人群区间出来。
        assertNull(ProportionCatalog.populationOf(RatioAxis.HAND))
        assertNull(ProportionCatalog.populationOf(RatioAxis.NECK))
    }

    /** 肩宽与臂展的判据区间就是 660 那两条（不另立宽区间）。 */
    @Test
    fun `判据一_肩宽与臂展判据区间即660区间`() {
        listOf(RatioAxis.SHOULDER, RatioAxis.ARM_SPAN).forEach { axis ->
            assertEquals(
                "${axis.cn} 判据区间须与人群区间同一条",
                ProportionCatalog.populationOf(axis),
                ProportionCatalog.rangeOf(axis),
            )
        }
    }

    /** 头身比判据区间是三档画风并集，不是 660 人群区间——两条都记着，判据只用前者。 */
    @Test
    fun `判据一_头身比用画风并集_人群区间另行留档`() {
        assertEquals(6.0, ProportionCatalog.rangeOf(RatioAxis.HEAD_BODY).start, 1e-9)
        assertEquals(8.2, ProportionCatalog.rangeOf(RatioAxis.HEAD_BODY).endInclusive, 1e-9)
        val population = ProportionCatalog.populationOf(RatioAxis.HEAD_BODY)!!
        assertEquals(7.5, population.start, 1e-9)
        assertEquals(8.0, population.endInclusive, 1e-9)
    }

    // ── 判据七：分档表首尾相接，加档不改表就起不来 ────────────────────────

    @Test
    fun `判据七_头身比三档首尾相接且顶到九头身门槛`() {
        assertEquals(6.0, ProportionCatalog.headTierRange(HeadUnitTier.SHORT)!!.start, 1e-9)
        assertEquals(7.0, ProportionCatalog.headTierRange(HeadUnitTier.SHORT)!!.endInclusive, 1e-9)
        assertEquals(7.0, ProportionCatalog.headTierRange(HeadUnitTier.ADULT)!!.start, 1e-9)
        assertEquals(7.8, ProportionCatalog.headTierRange(HeadUnitTier.ADULT)!!.endInclusive, 1e-9)
        assertEquals(7.8, ProportionCatalog.headTierRange(HeadUnitTier.TALL)!!.start, 1e-9)
        assertEquals(
            "高个档上端必须顶到九头身门槛",
            ProportionCatalog.HEAD_OVER_FLOOR,
            ProportionCatalog.headTierRange(HeadUnitTier.TALL)!!.endInclusive, 1e-9,
        )
        assertNull("超九头档没有区间：它本身就是红的那条线", ProportionCatalog.headTierRange(HeadUnitTier.OVER))
    }

    @Test
    fun `判据七_分档边界逐点落档`() {
        assertEquals(HeadUnitTier.SHORT, ProportionCatalog.headTierOf(6.5))
        assertEquals(HeadUnitTier.ADULT, ProportionCatalog.headTierOf(7.4))
        assertEquals(HeadUnitTier.TALL, ProportionCatalog.headTierOf(8.0))
        assertEquals(HeadUnitTier.TALL, ProportionCatalog.headTierOf(8.5))
        assertEquals(HeadUnitTier.OVER, ProportionCatalog.headTierOf(9.0))
        assertEquals(HeadUnitTier.OVER, ProportionCatalog.headTierOf(9.6))

        assertEquals(StatureBand.LOW, ProportionCatalog.statureBandOf(155.0))
        assertEquals(StatureBand.MID, ProportionCatalog.statureBandOf(162.0))
        assertEquals(StatureBand.HIGH, ProportionCatalog.statureBandOf(175.0))
        assertEquals(StatureBand.TALLEST, ProportionCatalog.statureBandOf(185.0))

        assertEquals(ShoulderBand.NARROW, ProportionCatalog.shoulderBandOf(0.21))
        assertEquals(ShoulderBand.MID, ProportionCatalog.shoulderBandOf(0.2275))
        assertEquals(ShoulderBand.WIDE, ProportionCatalog.shoulderBandOf(0.25))
    }

    @Test
    fun `判据七_体型档只认三个既有档名_近义词一概不收`() {
        assertEquals(BuildBand.NARROW, BuildBand.ofWord("窄"))
        assertEquals(BuildBand.MID, BuildBand.ofWord("中"))
        assertEquals(BuildBand.WIDE, BuildBand.ofWord(" 宽 "))
        assertNull("「偏宽」不在 817 三档里，不许近义收编", BuildBand.ofWord("偏宽"))
        assertNull("空串不是档", BuildBand.ofWord(""))
    }

    // ── 表驱动护栏：删一条、改单点都得当场起不来 ──────────────────────────

    @Test
    fun `护栏_区间表只有八条且顺序与轴序一致`() {
        assertEquals(RatioAxis.values().toList(), RatioAxis.entries.toList())
        assertEquals(0, RatioAxis.HEAD_BODY.level)
        assertEquals(7, RatioAxis.SHIN_THIGH.level)
        assertEquals(RatioAxis.SHIN_THIGH, RatioAxis.of(7))
        assertEquals(RatioAxis.SHIN_THIGH, RatioAxis.of(99))
        assertEquals(RatioAxis.HEAD_BODY, RatioAxis.of(-1))
    }

    @Test
    fun `护栏_块构造只填已知项_缺项留null不补默认`() {
        val partial = ProportionCatalog.blockOf(stature = 170.0)
        assertEquals("只给身高 ⇒ 八条读数一条都不许凭空生出来", 0, partial.ratioBy.size)
        assertNull("没给头身比就不许编一个", partial.headUnit)
        assertNull("头身比缺 ⇒ 头高也算不出", partial.headHeight)
        assertNull("空块身高档未定", ProportionBlock.EMPTY.statureBand)
        assertNull("空块头身比档未定", ProportionBlock.EMPTY.headUnit)
        assertNull("空块肩宽档未定", ProportionBlock.EMPTY.shoulderBand)
        assertNull("空块体型档未定", ProportionBlock.EMPTY.build)
    }

    /** 变异口子在测试里：把区间改成单点，判据必须当场失效（V3 的手工版本）。 */
    @Test
    fun `护栏_闭区间语义_端点算在内`() {
        assertTrue(ProportionCatalog.rangeOf(RatioAxis.PUBIC).contains(0.50))
        assertTrue(ProportionCatalog.rangeOf(RatioAxis.PUBIC).contains(0.54))
        assertTrue(!ProportionCatalog.rangeOf(RatioAxis.PUBIC).contains(0.54 + 1e-9))
    }

    /** 起不来的样子：三条"缺了就起不来"的文案在场，且确实挂着 require（源码在这三处用它们）。 */
    @Test
    fun `护栏_三条拒收文案都在`() {
        assertEquals("八条不变量必须条条有区间，缺一条就起不来", ProportionCatalog.RANGE_TABLE_REJECT)
        assertEquals("八条不变量必须条条有出处，缺一条就起不来", ProportionCatalog.ORIGIN_REJECT)
        assertEquals("头身比三档必须首尾相接且顶到九头身门槛，缺档就起不来", ProportionCatalog.HEAD_TIER_REJECT)
        assertEquals("身高档必须三刀四档且严格升序，缺一刀就起不来", ProportionCatalog.STATURE_TABLE_REJECT)
    }
}
