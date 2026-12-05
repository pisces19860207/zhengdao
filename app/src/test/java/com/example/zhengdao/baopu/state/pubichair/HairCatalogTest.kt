// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零一十批 · 表驱动唯一真相的锁：位点／三十二格／刺激交叉／五条矛盾表与夹具逐条对账。
// 带负例自检：只写正例的门禁撤掉红分支照样全绿，等于没门。
package com.example.zhengdao.baopu.state.pubichair

import com.example.zhengdao.baopu.state.season.Season
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HairCatalogTest {

    @Test
    fun 位点八处且六个非典型位点全在() {
        assertEquals(8, HairSite.entries.size)
        assertEquals(6, HairCatalog.NON_TYPICAL_SITES.size)
        listOf("阴茎腹侧", "阴囊", "会阴", "肛周", "腿根", "下腹").forEach { label ->
            assertTrue("$label 必须在非典型位点表里", HairCatalog.NON_TYPICAL_SITES.any { it.label == label })
        }
        assertFalse("「下面」不是位点", HairSite.entries.any { it.label == "下面" })
    }

    @Test
    fun 三十二格逐格齐且四项都能上下移() {
        assertEquals(32, HairCatalog.ALL_KEYS.size)
        assertEquals(32, HairCatalog.BASE_OFFSETS.size)
        assertEquals(HairCatalog.ALL_KEYS.toSet(), HairCatalog.BASE_OFFSETS.keys)
        PhysioItem.entries.forEach { item ->
            val offsets = HairCatalog.ALL_KEYS.filter { it.item == item }.map { HairCatalog.offsetOf(it) }
            assertTrue("$item 必须能上移一档", Offset.UP in offsets)
            assertTrue("$item 必须能下移一档", Offset.DOWN in offsets)
        }
    }

    @Test
    fun 季节时段只有上下一档没有度数档() {
        assertEquals(listOf("下移一档", "常态", "上移一档"), Offset.entries.map { it.label })
        assertEquals(listOf(-1, 0, 1), Offset.entries.map { it.delta })
        assertEquals(Offset.DOWN, Offset.of(-9))
        assertEquals(Offset.UP, Offset.of(9))
    }

    @Test
    fun 刺激十处三处不在sens表且耻骨不在刺激表() {
        assertEquals(10, TriggerSite.entries.size)
        assertEquals(3, TriggerSite.entries.count { it.sensZone == null })
        assertFalse("in sens 表没有耻骨刺激位点", TriggerSite.entries.any { it.sensZone?.label == "耻骨" })
        assertEquals(10, HairCatalog.TRIGGER_ORDER.size)
    }

    @Test
    fun S4_两排序不等同且两向都有反例() {
        assertFalse("刺激序不许等于 sens 序", HairCatalog.TRIGGER_ORDER == HairCatalog.sensOrderedSites())
        val frenulum = TriggerSite.FRENULUM
        val sulcus = TriggerSite.SULCUS
        assertTrue("系带 sens 更高", HairCatalog.sensCeilingOf(frenulum) > HairCatalog.sensCeilingOf(sulcus))
        assertTrue("系带刺激反而更弱", frenulum.stim < sulcus.stim)
        assertTrue("照抄要能被认出来", HairCatalog.isSensCopy(HairCatalog.sensOrderedSites()))
        assertFalse("刺激轴原序不该被认成照抄", HairCatalog.isSensCopy(HairCatalog.TRIGGER_ORDER))
    }

    @Test
    fun S9_矛盾表五条且夹具逐条对上() {
        val table = HairCatalog.CONTRADICTIONS
        assertTrue("矛盾表至少五条：${table.size}", table.size >= 5)
        assertEquals(table.size, table.map { it.fixtureId }.distinct().size)
        assertEquals(table.size, table.map { it.code }.distinct().size)
        val fixtures = HairFixtures.contradictions
        assertEquals(table.size, fixtures.size)
        table.forEach { spec ->
            val fixture = fixtures.firstOrNull { it.id == spec.fixtureId }
            assertNotNull("矛盾表 ${spec.fixtureId} 没有夹具", fixture)
            assertEquals("夹具代码要与表逐字一致", spec.code, fixture!!.code)
            val findings = HairChecks.review(fixture.claim)
            assertTrue(
                "${fixture.id} 必须红在 ${fixture.code}：${findings.map { it.code }}",
                fixture.code in findings.map { it.code },
            )
            val hit = findings.first { it.code == fixture.code }
            assertTrue("${fixture.id} 的理由要含「${fixture.token}」：${hit.line()}", hit.line().contains(fixture.token))
        }
    }

    @Test
    fun S9_负例_夹具少一条就被认出来() {
        val table = HairCatalog.CONTRADICTIONS
        val fixtures = HairFixtures.contradictions
        fun orphanOf(list: List<HairFixtureCase>) =
            table.filter { spec -> list.none { it.id == spec.fixtureId } }
        assertTrue("夹具全齐时不许报缺", orphanOf(fixtures).isEmpty())
        assertEquals("拿掉一条夹具必须报缺一条", 1, orphanOf(fixtures.dropLast(1)).size)
        assertEquals("拿掉两条必须报缺两条", 2, orphanOf(fixtures.drop(2)).size)
    }

    @Test
    fun 表自检摘要逐字对账() {
        assertEquals("位点=8｜非典型=6｜格=32｜刺激=10｜矛盾=5", HairCatalog.digest())
    }

    @Test
    fun S10S11_缺席三态有档或恰一原因() {
        assertEquals(Absence.UNDECLARED, Decl.undeclared<Int>().absence)
        assertEquals(Absence.OFF_TABLE, Decl.offTable<Int>().absence)
        assertEquals("absent(未声明)", Decl.undeclared<Int>().word { it.toString() })
        assertEquals("absent(表外)", Decl.offTable<Int>().word { it.toString() })
        assertEquals("淡", Decl.of(OdorGrade.LIGHT).word { it.label })
        val bad = runCatching { Decl<Int>(null, null) }.exceptionOrNull()
        assertNotNull("既没档又没原因必须起不来", bad)
        val both = runCatching { Decl(1, Absence.OFF_TABLE) }.exceptionOrNull()
        assertNotNull("又有档又有原因必须起不来", both)
    }

    @Test
    fun S8_形态四档闭集负例() {
        assertFalse("不许有半剃档", DensityGrade.entries.any { it.label == "半剃" })
        assertFalse("不许有渐变档", EdgeGrade.entries.any { it.label == "渐变" })
        assertEquals(4, PhysioItem.COUNT)
        assertEquals(4, Season.COUNT)
        assertEquals(2, DayPart.COUNT)
        assertEquals(2, Absence.COUNT)
    }
}
