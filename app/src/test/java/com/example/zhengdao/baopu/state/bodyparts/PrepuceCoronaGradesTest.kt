// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千零八批 · 档位测试：七维＋三维的档名与档源（S1／S6）。
// 这里每一条都断言「逐字」，不许用「含某个字」——档名一个字都不能差。
package com.example.zhengdao.baopu.state.bodyparts

import com.example.zhengdao.baopu.state.prepuce.AreaLevel
import com.example.zhengdao.baopu.state.prepuce.RetractState
import com.example.zhengdao.baopu.state.surfaceflow.PrepuceLength
import com.example.zhengdao.baopu.state.surfaceflow.PrepuceTissue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PrepuceCoronaGradesTest {

    @Test
    fun `七维档数合计二十一_三维合计九`() {
        assertEquals(7, PrepuceAxis.entries.size)
        assertEquals(3, CoronaAxis.entries.size)
        assertEquals(21, PrepuceAxis.entries.sumOf { it.tierCount })
        assertEquals(9, CoronaAxis.entries.sumOf { it.tierCount })
        assertEquals(21, PrepuceCoronaCatalog.tierTotal())
        assertEquals(9, PrepuceCoronaCatalog.coronaTierTotal())
    }

    @Test
    fun `覆盖四档档名逐字照763`() {
        assertEquals(
            listOf("完全覆盖", "半覆盖", "部分回卷", "退至冠后"),
            CoverageTier.entries.map { it.label },
        )
        assertEquals(
            listOf(0, 1, 2, 3),
            CoverageTier.entries.map { it.order },
        )
    }

    @Test
    fun `长度直接用806的三档_不另立视图`() {
        assertEquals(
            PrepuceCoronaFixtures.expectedLengthLabels(),
            PrepuceLength.entries.map { it.label },
        )
        assertEquals(
            PrepuceLength.entries.map { it.label },
            PrepuceCoronaCatalog.tiersOf(PrepuceAxis.LENGTH),
        )
        assertEquals("默认长度就是 806 的中档", "中", PrepuceDefaults.LENGTH.label)
    }

    @Test
    fun `包皮口三档与806组织档一一对应`() {
        assertEquals(listOf("紧", "适中", "宽松"), OrificeTier.entries.map { it.label })
        assertEquals(
            PrepuceTissue.entries.toSet(),
            OrificeTier.entries.map { it.tissue }.toSet(),
        )
        assertEquals("三对三，不许两档指同一档", 3, OrificeTier.entries.map { it.tissue }.size)
        assertEquals(PrepuceTissue.TIGHT, OrificeTier.TIGHT.tissue)
        assertEquals(PrepuceTissue.MIDDLE, OrificeTier.MODERATE.tissue)
        assertEquals(PrepuceTissue.LOOSE, OrificeTier.LOOSE.tissue)
    }

    @Test
    fun `回缩三档与804一一对应_只到冠就是部分回缩`() {
        assertEquals(
            listOf("可完全回缩", "只到冠", "不可回缩"),
            RetractTier.entries.map { it.label },
        )
        assertEquals(
            RetractState.entries.toSet(),
            RetractTier.entries.map { it.state }.toSet(),
        )
        assertEquals("763 的「只到冠」＝804 的「部分回缩」", RetractState.PARTIAL, RetractTier.TO_CORONA.state)
        assertEquals(RetractState.FULL, RetractTier.FULL.state)
        assertEquals(RetractState.NONE, RetractTier.NONE.state)
    }

    @Test
    fun `系带与内板各三档_环切两档`() {
        assertEquals(listOf("正常", "偏短", "明显"), FrenulumTier.entries.map { it.label })
        assertEquals(listOf("少露", "半露", "全露"), InnerSkinTier.entries.map { it.label })
        assertEquals(
            listOf("未环切", "环切后"),
            listOf(CircState.Intact.label, PrepuceCoronaCatalog.CIRCUMCISED_LABEL),
        )
        val cut = CircState.Circumcised(ScarSite.AT_FRENULUM, frenulumKept = false, tightMargin = true)
        assertEquals("环切后档名与档表逐字对齐", PrepuceCoronaCatalog.CIRCUMCISED_LABEL, cut.label)
    }

    @Test
    fun `冠沟三维档名逐字`() {
        assertEquals(listOf("台阶明显", "中等", "平缓"), CoronaShapeTier.entries.map { it.label })
        assertEquals(listOf("深", "中", "浅"), SulcusDepthTier.entries.map { it.label })
        assertEquals(listOf("被覆盖", "半露", "全露"), SulcusCoverageTier.entries.map { it.label })
    }

    @Test
    fun `默认三件就是763原文_多一件少一件都不行`() {
        assertEquals(listOf("退至冠后", "中", "可完全回缩"), PrepuceDefaults.SEVEN_SIXTY_THREE)
        assertEquals(PrepuceDefaults.SEVEN_SIXTY_THREE, PrepuceDefaults.TRIPLE)
        assertEquals(CoverageTier.BEHIND_CORONA, PrepuceDefaults.COVERAGE)
        assertEquals(PrepuceLength.MIDDLE, PrepuceDefaults.LENGTH)
        assertEquals(RetractTier.FULL, PrepuceDefaults.RETRACT)
        assertEquals(3, PrepuceDefaults.TRIPLE.size)
    }

    @Test
    fun `站序钉死六站_冠在沟前`() {
        assertEquals(
            listOf("尖端", "龟头体", "冠", "沟", "颈", "柱身"),
            StructStation.PINNED.map { it.label },
        )
        assertEquals(StructStation.entries.toList(), StructStation.PINNED)
        val corona = StructStation.PINNED.indexOf(StructStation.CORONA)
        val sulcus = StructStation.PINNED.indexOf(StructStation.SULCUS)
        assertTrue("冠必须在沟前面：冠=$corona 沟=$sulcus", corona < sulcus)
        assertEquals("冠引 669 的 corona", "corona", StructStation.CORONA.zoneRef)
        assertEquals("沟引 669 的 sulcus", "sulcus", StructStation.SULCUS.zoneRef)
        assertTrue(
            "颈在 669 十三区里没有单列，必须如实引 804 子区",
            StructStation.NECK.refSource.contains("804"),
        )
        assertEquals("glans.neck", StructStation.NECK.zoneRef)
    }

    @Test
    fun `覆盖四档投影回804六档_每档都有归处`() {
        AreaLevel.entries.forEach { area ->
            val tier = PrepuceCoronaCatalog.coverageOf(area)
            assertTrue("804 的「" + area.label + "」必须落进覆盖四档之一", tier != null)
            assertTrue(
                "反查要能回到原档",
                PrepuceCoronaCatalog.areasOf(tier!!).contains(area),
            )
        }
        assertEquals(
            "仅冠＝皮回卷一段只剩冠，归「部分回卷」",
            CoverageTier.PARTIAL_ROLL,
            PrepuceCoronaCatalog.coverageOf(AreaLevel.CORONA_ONLY),
        )
        assertEquals(
            "完全露出也归「退至冠后」：皮都在冠后了",
            CoverageTier.BEHIND_CORONA,
            PrepuceCoronaCatalog.coverageOf(AreaLevel.FULLY_EXPOSED),
        )
        assertEquals(CoverageTier.FULL_COVER, PrepuceCoronaCatalog.coverageOf(AreaLevel.FULL_COVER))
        assertEquals(CoverageTier.HALF_COVER, PrepuceCoronaCatalog.coverageOf(AreaLevel.OVER_HALF))
        assertEquals(
            "投影必须是六个原档、不多不少",
            AreaLevel.entries.size,
            PrepuceCoronaCatalog.COVERAGE_VIEW.values.flatten().size,
        )
    }
}
