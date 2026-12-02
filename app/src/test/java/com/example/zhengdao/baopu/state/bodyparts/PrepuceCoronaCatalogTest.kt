// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千零八批 · 表测试：唯一真相表的规模、投影与误写规则表。
// 关键几条：六档档档有归处（不许自造第二张包皮表）、四类误写一类一条、归一化只删空白与「的」。
package com.example.zhengdao.baopu.state.bodyparts

import com.example.zhengdao.baopu.state.prepuce.AreaLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrepuceCoronaCatalogTest {

    @Test
    fun `七维二十一道坎_逐维档数对得`() {
        assertEquals(PrepuceAxis.entries.toSet(), PrepuceCoronaCatalog.TIERS.keys)
        PrepuceAxis.entries.forEach { axis ->
            assertEquals(
                "「" + axis.label + "」档数",
                axis.tierCount,
                PrepuceCoronaCatalog.tiersOf(axis).size,
            )
        }
        assertEquals(21, PrepuceCoronaCatalog.tierTotal())
    }

    @Test
    fun `三维九道坎_逐维档数对得`() {
        assertEquals(CoronaAxis.entries.toSet(), PrepuceCoronaCatalog.CORONA_TIERS.keys)
        CoronaAxis.entries.forEach { axis ->
            assertEquals(axis.tierCount, PrepuceCoronaCatalog.coronaTiersOf(axis).size)
        }
        assertEquals(9, PrepuceCoronaCatalog.coronaTierTotal())
    }

    @Test
    fun `覆盖投影是六档的全部_不重不漏`() {
        val projected = PrepuceCoronaCatalog.COVERAGE_VIEW.values.flatten()
        assertEquals("六个原档一条都不许漏", AreaLevel.entries.size, projected.size)
        assertEquals("也不许一档落进两个覆盖档", projected.toSet().size, projected.size)
        assertEquals(AreaLevel.entries.toSet(), projected.toSet())
        assertEquals("四档都要有原档指回来", 4, PrepuceCoronaCatalog.COVERAGE_VIEW.keys.size)
        PrepuceCoronaCatalog.COVERAGE_VIEW.forEach { (tier, areas) ->
            assertTrue("「" + tier.label + "」不许空", areas.isNotEmpty())
        }
    }

    @Test
    fun `覆盖投影的对数口径_两对多对一`() {
        assertEquals(1, PrepuceCoronaCatalog.areasOf(CoverageTier.FULL_COVER).size)
        assertEquals(2, PrepuceCoronaCatalog.areasOf(CoverageTier.HALF_COVER).size)
        assertEquals(1, PrepuceCoronaCatalog.areasOf(CoverageTier.PARTIAL_ROLL).size)
        assertEquals(2, PrepuceCoronaCatalog.areasOf(CoverageTier.BEHIND_CORONA).size)
        assertEquals(4, PrepuceCoronaCatalog.COVERAGE_VIEW.size)
    }

    @Test
    fun `四类误写一类一条_码不重复`() {
        val rules = PrepuceCoronaCatalog.MISFITS
        assertEquals(MisfitKind.COUNT, rules.size)
        assertEquals(MisfitKind.COUNT, rules.map { it.kind }.toSet().size)
        assertEquals(MisfitKind.entries.toSet(), rules.map { it.kind }.toSet())
        assertEquals(rules.size, rules.map { it.kind.code }.toSet().size)
        rules.forEach { rule ->
            assertTrue(rule.kind.code.startsWith("PC-MISFIT-"))
            assertTrue(rule.kind.zoneId.isNotBlank())
            assertTrue(rule.kind.why.isNotBlank())
        }
    }

    @Test
    fun `归一化只删空白与的_不改字面`() {
        assertEquals("冠状沟在冠前面", MisfitRule.normalize("冠状沟在冠 的 前面"))
        assertEquals("冠状沟是关节", MisfitRule.normalize(" 冠状沟是关节 "))
        assertEquals("前有冠、后有沟", MisfitRule.normalize("前有冠、后有沟"))
    }

    @Test
    fun `正确说法一条规则都不咬`() {
        val text = MisfitRule.normalize(PrepuceCoronaFixtures.correctCoronaText())
        PrepuceCoronaCatalog.MISFITS.forEach { rule ->
            assertFalse(rule.kind.label + " 误咬了正确说法", rule.matches(text))
        }
    }

    @Test
    fun `辟谣句不算误写_否定词有豁免`() {
        val joint = PrepuceCoronaCatalog.MISFITS.single { it.kind == MisfitKind.JOINT }
        val papule = PrepuceCoronaCatalog.MISFITS.single { it.kind == MisfitKind.PAPULE }
        assertFalse(
            "「冠状沟不是关节」是正确说法",
            joint.matches(MisfitRule.normalize(PrepuceCoronaFixtures.denialJointText())),
        )
        assertFalse(
            "「沟不是丘疹构成的结构」是正确说法",
            papule.matches(MisfitRule.normalize(PrepuceCoronaFixtures.denialPapuleText())),
        )
    }

    @Test
    fun `默认三件都落在自己的档表里`() {
        assertTrue(
            PrepuceCoronaCatalog.tiersOf(PrepuceAxis.COVERAGE).contains(PrepuceDefaults.COVERAGE.label),
        )
        assertTrue(
            PrepuceCoronaCatalog.tiersOf(PrepuceAxis.LENGTH).contains(PrepuceDefaults.LENGTH.label),
        )
        assertTrue(
            PrepuceCoronaCatalog.tiersOf(PrepuceAxis.RETRACTABILITY).contains(PrepuceDefaults.RETRACT.label),
        )
    }
}
