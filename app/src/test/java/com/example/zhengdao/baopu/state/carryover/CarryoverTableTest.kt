// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第八百二十五批 · R2：四档跳跃表十项乘四档、每格两列；「不变」的三列钉死。
package com.example.zhengdao.baopu.state.carryover

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CarryoverTableTest {

    /** 逐格对照表：这一份就是尺子，改生产表一格这里就红。 */
    private val expected: Map<ResidueItem, List<String>> = mapOf(
        ResidueItem.STAMINA to listOf("NONE/KEEP", "PARTIAL/KEEP", "FULL/DROP", "FULL/DROP"),
        ResidueItem.SWEAT to listOf("NONE/KEEP", "PARTIAL/FADE", "FULL/DROP", "FULL/DROP"),
        ResidueItem.CLOTHING to listOf("NONE/KEEP", "NONE/KEEP", "FULL/DROP", "FULL/DROP"),
        ResidueItem.CLEANLINESS to listOf("NONE/KEEP", "NONE/KEEP", "PARTIAL/KEEP", "FULL/KEEP"),
        ResidueItem.INJURY to listOf("NONE/KEEP", "NONE/KEEP", "NONE/KEEP", "PARTIAL/FADE"),
        ResidueItem.TURGOR to listOf("NONE/KEEP", "PARTIAL/FADE", "FULL/FADE", "FULL/DROP"),
        ResidueItem.WARMTH to listOf("NONE/KEEP", "PARTIAL/FADE", "PARTIAL/FADE", "FULL/DROP"),
        ResidueItem.POSTURE to listOf("NONE/KEEP", "NONE/FADE", "NONE/DROP", "NONE/DROP"),
        ResidueItem.STAMP to listOf("NONE/KEEP", "NONE/KEEP", "NONE/KEEP", "NONE/KEEP"),
        ResidueItem.UNFINISHED to listOf("NONE/KEEP", "NONE/KEEP", "NONE/KEEP", "NONE/KEEP"),
    )

    private fun cell(item: ResidueItem, tier: JumpTier): String {
        val rule = CarryoverCatalog.rule(item, tier)
        return rule.recovery.name + "/" + rule.retention.name
    }

    @Test
    fun R2_十项乘四档四十格一格不落() {
        assertEquals(40, CarryoverCatalog.CELL_COUNT)
        assertEquals(40, CarryoverCatalog.rules().size)
        assertEquals(40, CarryoverCatalog.rules().map { it.item to it.tier }.distinct().size)
        assertTrue("真表不该有缺口", CarryoverChecks.tableGaps().isEmpty())
    }

    @Test
    fun R2_每格两列都有_且都给了为什么() {
        CarryoverCatalog.rules().forEach { rule ->
            assertTrue(rule.item.label + "@" + rule.tier.label + " 缺恢复列", rule.recovery in Recovery.entries)
            assertTrue(rule.item.label + "@" + rule.tier.label + " 缺留存列", rule.retention in Retention.entries)
            assertTrue(rule.item.label + "@" + rule.tier.label + " 没写为什么", rule.note.isNotBlank())
        }
        assertEquals(Recovery.COUNT, Recovery.entries.size)
        assertEquals(Retention.COUNT, Retention.entries.size)
    }

    @Test
    fun R2_逐格对照_改一格就红() {
        expected.forEach { (item, cells) ->
            JumpTier.entries.forEachIndexed { index, tier ->
                assertEquals(item.label + "@" + tier.label, cells[index], cell(item, tier))
            }
        }
    }

    @Test
    fun R2_表缺一格就红() {
        val half = CarryoverCatalog.rules().drop(1)
        val findings = CarryoverChecks.gapsOf(half)
        assertEquals(1, findings.size)
        assertEquals(CarryoverChecks.C2_TABLE_GAP, findings[0].code)
        assertEquals(CarryVerdict.DENY, findings[0].verdict)
    }

    @Test
    fun 不变_时间戳四档都只前进() {
        JumpTier.entries.forEach { tier ->
            assertEquals(tier.label, Retention.KEEP, CarryoverCatalog.rule(ResidueItem.STAMP, tier).retention)
            assertEquals(tier.label, Recovery.NONE, CarryoverCatalog.rule(ResidueItem.STAMP, tier).recovery)
        }
    }

    @Test
    fun 不变_未完成动作四档都不许自动了结() {
        JumpTier.entries.forEach { tier ->
            assertEquals(tier.label, Retention.KEEP, CarryoverCatalog.rule(ResidueItem.UNFINISHED, tier).retention)
            assertEquals(tier.label, Recovery.NONE, CarryoverCatalog.rule(ResidueItem.UNFINISHED, tier).recovery)
        }
    }

    @Test
    fun 不变_痕迹四档都不许归零() {
        JumpTier.entries.forEach { tier ->
            assertFalse(tier.label, CarryoverCatalog.rule(ResidueItem.INJURY, tier).retention == Retention.DROP)
        }
    }

    @Test
    fun 主判据_睡一夜体力回来_汗干_伤口还在() {
        assertEquals(Recovery.FULL, CarryoverCatalog.rule(ResidueItem.STAMINA, JumpTier.OVERNIGHT).recovery)
        assertEquals(Retention.DROP, CarryoverCatalog.rule(ResidueItem.SWEAT, JumpTier.OVERNIGHT).retention)
        assertEquals(Retention.KEEP, CarryoverCatalog.rule(ResidueItem.INJURY, JumpTier.OVERNIGHT).retention)
        assertEquals(Recovery.NONE, CarryoverCatalog.rule(ResidueItem.INJURY, JumpTier.OVERNIGHT).recovery)
    }

    @Test
    fun 不变_只有痕迹型需要愈合依据() {
        assertTrue(CarryoverCatalog.requiresBasis(ResidueItem.INJURY))
        assertFalse(CarryoverCatalog.requiresBasis(ResidueItem.SWEAT))
        assertFalse(CarryoverCatalog.requiresBasis(ResidueItem.UNFINISHED))
        assertEquals(1, ResidueItem.ordered().count { CarryoverCatalog.requiresBasis(it) })
    }

    @Test
    fun 十项各归一类_耐久类型分得开() {
        val byDurability = ResidueItem.ordered().groupBy { it.durability }
        assertEquals(3, byDurability.getValue(Durability.CONSUMABLE).size)
        listOf(
            Durability.TRACE, Durability.PROPERTY, Durability.VITAL,
            Durability.SOFT, Durability.SPATIAL, Durability.MARKER, Durability.PENDING,
        ).forEach { assertEquals(it.label, 1, byDurability.getValue(it).size) }
        assertEquals(Durability.COUNT, Durability.entries.size)
    }

    @Test
    fun 十项都指回了各自的档表() {
        assertEquals("748", ResidueItem.INJURY.linked)
        assertEquals("731", ResidueItem.TURGOR.linked)
        assertEquals("670/747", ResidueItem.WARMTH.linked)
        assertEquals("657/730/783", ResidueItem.STAMP.linked)
        assertEquals("897", ResidueItem.SWEAT.linked)
        assertEquals("881", ResidueItem.CLOTHING.linked)
        assertEquals("—", ResidueItem.STAMINA.linked)
        assertEquals(4, ResidueItem.ordered().count { it.linked == "—" })
    }

    @Test
    fun 参考行_四十格都印得出来() {
        val line = CarryoverCatalog.referenceLine()
        assertEquals(40, line.split("；").size)
        ResidueItem.ordered().forEach { assertTrue(it.label, line.contains(it.label)) }
    }
}
