// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 第一千零二十二批 · 射精前兆三征 · 档位与口径测试。
package com.example.zhengdao.baopu.state.erect

import com.example.zhengdao.baopu.state.fluid.ViscosityGrade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class PremonitionGradesTest {

    @Test
    fun P1_三征三值恰为存在未见未知() {
        assertEquals(3, SignValue.COUNT)
        assertEquals(listOf("存在", "未见", "未知"), SignValue.entries.map { it.label })
        assertEquals(SignValue.PRESENT, SignValue.ofLabel("存在"))
        assertEquals(SignValue.NOT_SEEN, SignValue.ofLabel("未见"))
        assertEquals(SignValue.UNKNOWN, SignValue.ofLabel("未知"))
    }

    @Test
    fun P1_呼吸四档名与触发齐() {
        assertEquals(listOf("匀", "略促", "乱", "断续"), BreathTier.entries.map { it.label })
        assertEquals(4, BreathTier.COUNT)
        assertTrue(BreathTier.entries.all { it.trigger.isNotBlank() })
    }

    @Test
    fun P2_呼吸档对齐730实现侧口径1_3_6() {
        assertTrue("730 ThermoClock 必须仍是 1/3/6 口径", BreathCadence730.aligned())
        assertEquals(1, BreathCadence730.DT)
        assertEquals(6, BreathCadence730.MAX_STEPS)
        assertEquals(listOf(1, 3, 6), (0..2).map { BreathCadence730.recoveryBudget(it) })
        assertEquals(1, BreathCadence730.beatBudget(BreathTier.EVEN))
        assertEquals(1, BreathCadence730.beatBudget(BreathTier.SLIGHTLY_FAST))
        assertEquals(3, BreathCadence730.beatBudget(BreathTier.CHAOTIC))
        assertEquals(6, BreathCadence730.beatBudget(BreathTier.INTERMITTENT))
        assertTrue(PREMONITION_BREATH_REF_730.contains("730"))
        assertTrue(PREMONITION_BREATH_REF_730.contains("ThermoClock"))
        assertFalse("不许再写沿用 726", PREMONITION_BREATH_REF_730.contains("726"))
        assertTrue(BreathCadence730.line().contains("730"))
    }

    @Test
    fun P3_肌肉绷四区至少三区且不设全身档() {
        assertEquals(listOf("腹", "臀", "腿", "手"), TensionZone.entries.map { it.label })
        assertEquals(4, TensionZone.COUNT)
        assertTrue(TensionZone.COUNT >= TensionZone.MIN_ZONES)
        assertEquals(3, TensionZone.MIN_ZONES)
        assertEquals(listOf("松", "微绷", "绷", "僵直"), TensionTier.entries.map { it.label })
        assertTrue(TensionTier.entries.all { it.trigger.isNotBlank() })
        // 结构上没有「全身／整体」字段：TensionSign 只按区兜底
        val fields = TensionSign::class.java.declaredFields.map { it.name }
        assertTrue(fields.contains("byZone"))
        assertFalse("不许有全身档字段", fields.any { it == "tier" || it == "overall" || it == "wholeBody" })
    }

    @Test
    fun P4_渗液档与780黏稠档分列且档名不重叠() {
        assertEquals(listOf("无", "微", "明显", "多"), SeepTier.entries.map { it.label })
        assertEquals(4, SeepTier.COUNT)
        assertTrue(SeepTier.entries.all { it.trigger.isNotBlank() })
        val viscosityLabels = ViscosityGrade.entries.map { it.label }.toSet()
        assertEquals(setOf("稀薄", "偏稀", "稠", "黏稠"), viscosityLabels)
        assertTrue("量档与黏稠档档名不得重叠", SeepTier.entries.map { it.label }.toSet().intersect(viscosityLabels).isEmpty())
        assertTrue(PREMONITION_VISCOSITY_REF_780.contains("780"))
        assertTrue(PREMONITION_VISCOSITY_REF_780.contains("量≠稠"))
    }

    @Test
    fun P5单撇_射精类型四类齐且三类型全无合法() {
        assertEquals(listOf("conscious", "flaccid", "nocturnal", "reflex"), EjaculationType.entries.map { it.id })
        assertEquals(listOf("清醒渐近", "软射", "睡眠", "反射"), EjaculationType.entries.map { it.label })
        assertEquals(EjaculationType.FLACCID, EjaculationType.ofId("flaccid"))
        assertEquals(EjaculationType.NOCTURNAL, EjaculationType.ofId("nocturnal"))
        assertEquals(EjaculationType.REFLEX, EjaculationType.ofId("reflex"))
        assertEquals(
            setOf(EjaculationType.FLACCID, EjaculationType.NOCTURNAL, EjaculationType.REFLEX),
            EjaculationType.SIGNLESS_EXPLICIT,
        )
        assertTrue(EjaculationType.entries.all { it.signlessLegal })
        assertTrue(EjaculationType.entries.all { it.trigger.isNotBlank() })
        assertTrue(PREMONITION_REFLEX_REF_926.contains("926"))
    }

    @Test
    fun P9_P10_流精独立轴场景四类() {
        assertEquals(listOf("疲软", "睡眠", "轻刺激", "压迫"), OozeScene.entries.map { it.label })
        assertEquals(4, OozeScene.COUNT)
        val e = OozeEvent.occurred(OozeScene.SLEEP)
        assertTrue(e.occurred)
        assertEquals("流精=有（睡眠）", e.cell())
        assertEquals("流精=无", OozeEvent.ABSENT.cell())
    }

    @Test
    fun P11_四类液体事件分列且各有触发() {
        assertEquals(listOf("渗液", "流精", "射精", "射后残留"), LiquidEventKind.entries.map { it.label })
        assertEquals(4, LiquidEventKind.COUNT)
        assertTrue(LiquidEventKind.entries.all {
            it.trigger.isNotBlank() && it.relationToSigns.isNotBlank() && it.note.isNotBlank()
        })
        assertEquals(LiquidEventKind.OOZE, LiquidEventKind.ofId("oozeEvent"))
        assertEquals(4, LiquidEventTable.rows().size)
        assertEquals(4, LiquidEventTable.KEYS.toSet().size)
        val oozeRow = LiquidEventTable.rows().first { it.startsWith("流精") }
        assertTrue(oozeRow.contains("独立轴"))
        assertTrue(oozeRow.contains("不并入渗液"))
        val preRow = LiquidEventTable.rows().first { it.startsWith("渗液") }
        assertTrue(preRow.contains("分列"))
    }

    @Test
    fun 口径常量齐备与日期() {
        assertEquals("2026-12-19", PREMONITION_AS_OF)
        assertTrue(PREMONITION_SOURCE.contains("第一千零二十二批"))
        assertTrue(PREMONITION_DYNAMICS_REF_868.contains("868"))
        assertTrue(PREMONITION_BOUNDARY_24E6615.contains("24e6615"))
        assertNotNull(SignValue.ofLabel("未知"))
    }
}