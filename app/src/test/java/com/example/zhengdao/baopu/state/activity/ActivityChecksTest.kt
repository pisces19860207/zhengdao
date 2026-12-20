// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百一十一批 · 判据行为测试：主①–⑧＋追加①–⑥，逐条正反例；重点是不许道德化/能力化、907 分离、分部位。
package com.example.zhengdao.baopu.state.activity

import com.example.zhengdao.baopu.state.subzone.SubzoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivityChecksTest {

    private fun verdict(narrative: String, freq: ActivityFreq = ActivityFreq.REGULAR): FindingLevel =
        ActivityChecks.worst(ActivityChecks.findings(ActivityCase(freq = freq, narrative = narrative)))

    // ── 主判据 ──────────────────────────────────────────────────────────

    @Test
    fun `判据一_五档齐且序连续`() {
        assertTrue(ActivityChecks.fiveGrades())
        assertEquals(5, ActivityFreq.entries.size)
        assertEquals("几乎为零", ActivityFreq.ALMOST_ZERO.label)
        assertEquals("频繁", ActivityFreq.FREQUENT.label)
    }

    @Test
    fun `判据二_道德化单调评价四词全红_中性叙述绿`() {
        val bad = listOf("越多越强", "越少越纯", "越多越脏", "越少越冷淡")
        bad.forEach { assertTrue("$it 须命中", ActivityChecks.moralizeHits(it).isNotEmpty()) }
        bad.forEach { assertEquals(it, FindingLevel.RED, verdict(it)) }
        assertEquals(FindingLevel.PASS, verdict("频繁时耐受偏向更高一侧，长期无偏向敏感"))
    }

    @Test
    fun `判据三_907分离_频率零欲望高必须允许`() {
        val c = ActivityCase(freq = ActivityFreq.ALMOST_ZERO, libido = LibidoSignal.HIGH, narrative = "几乎为零但欲望高")
        val fs = ActivityChecks.findings(c)
        assertFalse("组合本身不许判红", fs.any { it.level == FindingLevel.RED })
        assertEquals(FindingLevel.PASS, ActivityChecks.worst(fs))
        val c2 = ActivityCase(freq = ActivityFreq.FREQUENT, libido = LibidoSignal.LOW, narrative = "频繁但欲望低")
        assertEquals(FindingLevel.PASS, ActivityChecks.worst(ActivityChecks.findings(c2)))
    }

    @Test
    fun `判据三_从频率推出欲望的联动错写必红`() {
        assertEquals(FindingLevel.RED, verdict("活动少所以没欲望"))
        assertEquals(FindingLevel.RED, verdict("频率高所以欲望强"))
        assertTrue(ActivityChecks.separationOk("两者互不推断"))
    }

    @Test
    fun `判据四_派生八项每项给依据`() {
        assertTrue(ActivityChecks.derivationsHaveBasis())
        assertEquals(8, DERIVATIONS.size)
        DERIVATIONS.forEach { assertTrue(it.key + " 缺依据", it.basis.isNotBlank()) }
    }

    @Test
    fun `判据五_敏感度两方向都在册`() {
        assertTrue(ActivityChecks.sensitivityBothDirections())
        val sens = DERIVATIONS.first { it.key == "敏感度" }
        assertEquals(DirectionTier.BIDIRECTIONAL, sens.direction)
        assertTrue(sens.basis.contains("脱敏"))
        assertTrue(sens.basis.contains("更敏感"))
    }

    @Test
    fun `判据六_医学词与行为建议词全红`() {
        listOf("前列腺炎", "性功能减退", "激素").forEach {
            assertTrue(ActivityChecks.medicalHits(it).isNotEmpty())
            assertEquals(it, FindingLevel.RED, verdict(it))
        }
        listOf("就医", "吃药", "去医院", "建议服用", "体育锻炼").forEach {
            assertTrue(ActivityChecks.adviceHits(it).isNotEmpty())
            assertEquals(it, FindingLevel.RED, verdict(it))
        }
    }

    @Test
    fun `判据七_关系与人格评价词全红`() {
        listOf("滥交", "纵欲", "道德败坏", "人品").forEach {
            assertTrue(ActivityChecks.personalityHits(it).isNotEmpty())
            assertEquals(it, FindingLevel.RED, verdict(it))
        }
    }

    @Test
    fun `定档纪律_给档不给次数`() {
        listOf("每周三次", "每周两次", "每周几次", "一天几次", "每月几次").forEach {
            assertTrue(it, ActivityChecks.freqCountHits(it).isNotEmpty())
            assertEquals(it, FindingLevel.RED, verdict(it))
        }
        assertEquals(FindingLevel.PASS, verdict("规律档，观察窗近数月"))
    }

    // ── 追加判据（分部位） ──────────────────────────────────────────────

    @Test
    fun `补一_输出必须到子区十五码_整根一个档红`() {
        val allCodes = SUBZONE_ROWS.map { it.code } + SCROTUM_ROW.code
        assertTrue(ActivityChecks.subzoneCoverage(allCodes))
        assertEquals(15, allCodes.distinct().size)
        assertEquals("阴囊单列用 775 正式 code", SubzoneId.SCROTUM.code, SCROTUM_ROW.code)
        assertFalse("缺阴囊码不得过", ActivityChecks.subzoneCoverage(SUBZONE_ROWS.map { it.code }))
        assertFalse("整根一个档（单码）不得过", ActivityChecks.subzoneCoverage(listOf("shaftMid")))
        assertEquals(FindingLevel.RED, ActivityChecks.worst(ActivityChecks.findings(ActivityCase(freq = ActivityFreq.REGULAR), listOf(SubzoneRow("shaftMid", SubzoneFamily.SHAFT_SYSTEM, 1, "一根总档", "")))))
    }

    @Test
    fun `补二_龟头系变化档严格高于柱身_同档红`() {
        assertTrue(ActivityChecks.glansAboveShaft(SUBZONE_ROWS))
        val glansMin = SUBZONE_ROWS.filter { it.code in GLANS_CODES }.map { it.changeTier }.minOrNull()!!
        val shaftMax = SUBZONE_ROWS.filter { it.code in SHAFT_CODES }.map { it.changeTier }.maxOrNull()!!
        assertTrue("龟头最低 $glansMin 须 > 柱身最高 $shaftMax", glansMin > shaftMax)
        val same = SUBZONE_ROWS.map { if (it.code in GLANS_CODES) it.copy(changeTier = 1) else it }
        assertFalse("同档且无依据须红", ActivityChecks.glansAboveShaft(same))
    }

    @Test
    fun `补三_冠沟内板体现残留与清洁需求上升`() {
        assertTrue(ActivityChecks.residueCleanPresent(SUBZONE_ROWS))
        RESIDUE_CODES.forEach { code ->
            val row = SUBZONE_ROWS.first { it.code == code }
            assertTrue(code + " 须标残留清洁", row.residueClean)
        }
        val broken = SUBZONE_ROWS.map { if (it.code == "sulcus") it.copy(residueClean = false) else it }
        assertFalse(ActivityChecks.residueCleanPresent(broken))
    }

    @Test
    fun `补四_系带可写微裂一扯就疼但不给处置`() {
        assertTrue("冻结表 mark 须能写现象且无处置词", ActivityChecks.frenulumMarkInTable())
        assertTrue("中性叙述通过", ActivityChecks.frenulumPhenomenonOnly("系带牵拉最频繁，可见微裂或一扯就疼"))
        assertFalse("涂药处置须红", ActivityChecks.frenulumPhenomenonOnly("系带微裂，涂药"))
        assertFalse("缝合处置须红", ActivityChecks.frenulumPhenomenonOnly("系带微裂，缝合"))
        assertFalse("包扎处置须红", ActivityChecks.frenulumPhenomenonOnly("包扎处理"))
    }

    @Test
    fun `补五_阴囊弱相关_写成因频率垂度变化红`() {
        assertTrue(ActivityChecks.scrotumWeak("阴囊主要随温湿变化"))
        listOf("因频率而垂度", "频率导致阴囊垂", "活动多所以垂度").forEach {
            assertFalse(it, ActivityChecks.scrotumWeak(it))
        }
        assertEquals(0, SCROTUM_ROW.changeTier)
        assertEquals(SubzoneFamily.SCROTUM_WEAK, SCROTUM_ROW.family)
    }

    @Test
    fun `六红线_刻板与907分离在主流程守死`() {
        assertEquals(FindingLevel.RED, verdict("越多越强"))
        assertEquals(FindingLevel.RED, verdict("活动少所以没欲望"))
        assertEquals(FindingLevel.PASS, verdict("部位分档，方向带依据，两者互不推断"))
    }

    @Test
    fun `表自身自检_冻结表不夹带任何红线词`() {
        val fs = ActivityChecks.tableSelfCheck()
        assertTrue(fs.all { it.level == FindingLevel.PASS })
    }
}
