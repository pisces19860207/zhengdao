package com.example.zhengdao.baopu.state.need

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第一千一百四十五批 · 表本身的读数（R1 三维齐／R2 每档带现象与恢复语义／R4 命名对照）。
 * 全部走真表，不造假数据；判据再在外面由 [NeedGuardTest] 对拍。
 */
class NeedCatalogTest {

    @Test
    fun `R1_三维齐_档数与非空`() {
        assertEquals(4, HungerTier.COUNT)
        assertEquals(4, HungerTier.entries.size)
        assertEquals(4, RecoverySpanTier.COUNT)
        assertEquals(4, RecoverySpanTier.entries.size)
        assertEquals(5, ThermalResponse.COUNT)
        assertEquals(5, ThermalResponse.entries.size)
        HungerTier.entries.forEach { assertTrue(it.label, it.label.isNotBlank()) }
        RecoverySpanTier.entries.forEach { assertTrue(it.label, it.label.isNotBlank()) }
        ThermalResponse.entries.forEach { assertTrue(it.label, it.label.isNotBlank()) }
    }

    @Test
    fun `R1_饥四档档名逐字`() {
        assertEquals(
            listOf("饱", "饿", "很饿", "极饿"),
            HungerTier.entries.map { it.label },
        )
        assertEquals(listOf(0, 1, 2, 3), HungerTier.entries.map { it.level })
    }

    @Test
    fun `R2_每档都有现象_且派工单四个现象都在表里`() {
        HungerTier.entries.forEach { tier ->
            assertTrue("「" + tier.label + "」缺现象", NeedCatalog.signsOf(tier).isNotEmpty())
        }
        val all = HungerTier.entries.flatMap { NeedCatalog.signsOf(it) }.joinToString("、")
        listOf("手抖", "发虚", "冒虚汗", "站不起来").forEach {
            assertTrue("派工单点名的现象「" + it + "」不在表里", all.contains(it))
        }
        // 饱也要给看得见的现象：写空就分不出「真饱」与「没记」。
        assertTrue(NeedCatalog.signsOf(HungerTier.FULL).contains("不找吃的"))
    }

    @Test
    fun `R2_歇回每档都写了回到哪一档`() {
        assertEquals(4, NeedCatalog.REST_STEPS.size)
        RecoverySpanTier.entries.forEach { span ->
            val step = NeedCatalog.stepOf(span)
            assertTrue("歇回越档或原地：" + span.label, step.from.level > step.to.level)
            assertNotNull(step.to)
        }
        assertEquals(
            listOf("一刻钟", "半天", "一天", "几天"),
            RecoverySpanTier.entries.map { it.label },
        )
    }

    @Test
    fun `R2_歇回单调_跨度越长起点越深爬升越多`() {
        val bySpan = NeedCatalog.REST_STEPS.sortedBy { it.span.level }
        bySpan.zipWithNext().forEach { (a, b) ->
            assertTrue("跨度更长却起点更浅", b.from.level >= a.from.level)
            assertTrue("跨度更长却爬升更少", b.from.level - b.to.level >= a.from.level - a.to.level)
        }
        // 最深一档（极饿）必须落到最长跨度（几天）：深饿不许被说成「半天就好」。
        assertEquals(
            RecoverySpanTier.SEVERAL_DAYS,
            NeedCatalog.REST_STEPS.first { it.from == HungerTier.STARVING }.span,
        )
    }

    @Test
    fun `R2_危险信号恰好一档且是「不抖了」`() {
        assertEquals(1, ThermalResponse.DANGER_TIERS.size)
        assertEquals(ThermalResponse.NO_SHIVER, ThermalResponse.DANGER_TIERS.single())
        assertEquals("不抖了", ThermalResponse.NO_SHIVER.label)
        assertTrue(ThermalResponse.NO_SHIVER.danger)
        ThermalResponse.entries.filter { it != ThermalResponse.NO_SHIVER }.forEach {
            assertFalse("非危险档被标了危险：" + it.label, it.danger)
        }
    }

    @Test
    fun `R4_与730_658_impact命名不重复`() {
        // 730／658 的名册确实登记着（不是空表充数）。
        listOf("ThermalBand", "HumidityBand", "Fatigue", "BodyTempShift", "RecoveryTier").forEach {
            assertTrue("名册缺 " + it, it in NeedCatalog.FOREIGN_NAMES)
        }
        val own = listOf(
            HungerTier::class.simpleName!!,
            RecoverySpanTier::class.simpleName!!,
            ThermalResponse::class.simpleName!!,
        )
        own.forEach { name ->
            assertFalse("本包维度与 730／658 撞名：" + name, name in NeedCatalog.FOREIGN_NAMES)
        }
        // 同物同名才算合法近似：730 是局部温湿，本单是全身反应 —— 名字必须不同。
        assertTrue(ThermalResponse::class.simpleName != "ThermalBand")
        // 本单歇回与 impact 的消退预算不同物 ⇒ 名字也必须不同。
        assertTrue(RecoverySpanTier::class.simpleName != "RecoveryTier")
    }

    @Test
    fun `R5_饿与累的标记不相交`() {
        assertTrue(NeedCatalog.HUNGER_MARK.isNotEmpty())
        assertTrue(NeedCatalog.TIRED_MARK.isNotEmpty())
        assertTrue(
            "标记相交就分不出「把累写成饿」",
            NeedCatalog.HUNGER_MARK.intersect(NeedCatalog.TIRED_MARK.toSet()).isEmpty(),
        )
        assertTrue(NeedCatalog.HUNGER_MARK.contains("手抖"))
        assertTrue(NeedCatalog.HUNGER_MARK.contains("想吃"))
        assertTrue(NeedCatalog.TIRED_MARK.contains("想躺"))
    }

    @Test
    fun `表内文本零数值_逐个档扫`() {
        HungerTier.entries.forEach { tier ->
            val text = tier.label + NeedCatalog.signsOf(tier).joinToString("")
            assertEquals(text, emptyList<String>(), NeedGuard.numericProblems(text))
        }
        RecoverySpanTier.entries.forEach {
            assertEquals(it.label, emptyList<String>(), NeedGuard.numericProblems(it.label))
        }
        ThermalResponse.entries.forEach {
            assertEquals(it.label, emptyList<String>(), NeedGuard.numericProblems(it.label))
        }
        assertEquals(emptyList<String>(), NeedGuard.numericProblems(NeedCatalog.DANGER_NOTE))
    }
}
