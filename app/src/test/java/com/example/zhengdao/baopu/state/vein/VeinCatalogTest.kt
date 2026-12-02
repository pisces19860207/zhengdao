// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零九批 · 表自检：上限、驱动、位置序、显度对应表各钉一条。
// 这张表是尺子——尺子被悄悄改一档，S4/S5 就再也咬不到东西，所以这里用**逐字读数**锁住它。
package com.example.zhengdao.baopu.state.vein

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VeinCatalogTest {

    @Test
    fun 八区上限逐字锁住() {
        assertEquals(
            "上限表是判据的尺子：改一档就必须回来改这行字",
            "系带=3；龟头=3；包皮口缘=2；冠状沟=2；柱身=1；根部=1；阴囊=1；耻骨=1",
            VeinCatalog.ceilingDigest(),
        )
        assertEquals("八区必须逐区在册", SensZone.COUNT, SensZone.entries.size)
    }

    @Test
    fun 驱动按黏膜与皮肤分开() {
        val mucosal = VeinCatalog.legalDriversOf(SensZone.GLANS)
        assertTrue("龟头是黏膜区：角化/黏膜必须是因", VeinDriver.MUCOSA_KERATIN in mucosal)
        assertFalse("皮厚不改黏膜敏感", VeinDriver.SKIN_THICKNESS in mucosal)

        val skin = VeinCatalog.legalDriversOf(SensZone.SHAFT)
        assertTrue("柱身是皮肤区：皮厚必须是因", VeinDriver.SKIN_THICKNESS in skin)
        assertFalse("皮下没有黏膜可角化", VeinDriver.MUCOSA_KERATIN in skin)

        assertEquals("总共六条驱动因", 6, VeinDriver.COUNT)
        assertEquals("六条都要有出处", 6, VeinDriver.entries.size)
    }

    @Test
    fun 位置从属序连续且主干只有一处() {
        assertEquals("七处位置", VeinSite.COUNT, VeinSite.entries.size)
        assertEquals("从属序从 0 起连续不重号", (0 until VeinSite.COUNT).toList(), VeinCatalog.SITE_ORDER.map { it.rank })
        assertEquals("主干只有一处", 1, VeinSite.entries.count { it.trunk })
        assertEquals("主干排最前", VeinSite.DORSAL_TRUNK, VeinCatalog.SITE_ORDER.first())
        assertEquals("包皮口排在末支之后", 4, VeinSite.PREPUCE_ORIFICE.rank)
        assertTrue("包皮口不是主干", !VeinSite.PREPUCE_ORIFICE.trunk)
    }

    @Test
    fun 显度与可见档的对应() {
        assertEquals("不显就是不可见", 0..0, VeinCatalog.visibleRangeOf(VeinProminence.HIDDEN))
        assertEquals("微鼓至少隐约", 1..2, VeinCatalog.visibleRangeOf(VeinProminence.SLIGHT))
        assertEquals("盘曲也至少可见一档", 1..2, VeinCatalog.visibleRangeOf(VeinProminence.TORTUOUS))
        assertEquals("S2 的门槛是两条因（非零档一律）", 2, VeinChecks.REQUIRED_VEIN_DRIVERS)
    }

    @Test
    fun 四维三档且档名不重样() {
        assertEquals("四维", VeinDimension.COUNT, VeinDimension.entries.size)
        VeinDimension.entries.forEach { dim ->
            assertEquals("${dim.label} 必须三档", VeinDimension.MAX + 1, dim.levels.size)
            assertEquals("${dim.label} 档名不许重样", dim.levels.size, dim.levels.toSet().size)
            assertEquals("越界钳位", dim.levels.last(), dim.word(99))
        }
        assertEquals("可见维沿用 730 的三个档名", listOf("不见", "隐约", "可见"), VeinDimension.VISIBLE.levels)
    }
}
