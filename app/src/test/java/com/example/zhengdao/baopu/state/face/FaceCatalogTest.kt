// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 第八百一十六批 · 表驱动唯一真相的锁：档数、标签、档案倾向、十二条矛盾表与夹具逐条对账。
// 带负例自检：只写正例的门禁撤掉红分支照样全绿，等于没门。
package com.example.zhengdao.baopu.state.face

import com.example.zhengdao.baopu.state.bodyparts.PubertyMilestone
import com.example.zhengdao.baopu.state.bodyparts.Verdict
import com.example.zhengdao.baopu.state.pubichair.DensityGrade
import com.example.zhengdao.baopu.state.pubichair.EdgeGrade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FaceCatalogTest {

    @Test
    fun 脸型六档且按零到五排好() {
        assertEquals(6, FaceShape.entries.size)
        assertEquals(listOf(0, 1, 2, 3, 4, 5), FaceShape.entries.map { it.order })
        assertEquals(listOf("方", "圆", "长", "菱形", "三角", "椭圆"), FaceShape.entries.map { it.label })
        assertEquals(5, FaceShape.MAX)
    }

    @Test
    fun 骨相与五官档位数对齐派工单() {
        assertEquals(4, JawGrade.entries.size)
        assertEquals(4, CheekGrade.entries.size)
        assertEquals(4, ChinShape.entries.size)
        assertEquals(6, ShapeGroup.entries.size)
        assertEquals(5, EyeShape.entries.size)
        assertEquals(5, BrowShape.entries.size)
        assertEquals(3, NoseTip.entries.size)
        assertEquals(3, EarProtrude.entries.size)
        assertEquals(5, MouthShape.entries.size)
        assertEquals(listOf(0, 1, 2, 3, 4), MouthShape.entries.map { it.order })
        assertEquals(4, MouthState.entries.size)
        assertEquals(listOf("静息", "说话", "笑", "紧抿"), MouthState.entries.map { it.label })
        assertEquals(5, HairLength.entries.size)
        assertEquals(5, PartingStyle.entries.size)
        assertEquals(5, HairTexture.entries.size)
        assertEquals(6, FrontStyle.entries.size)
        assertEquals(4, Hairline.entries.size)
        assertEquals(4, Sideburn.entries.size)
        assertEquals(4, Styling.entries.size)
        assertEquals(5, HairColor.entries.size)
        assertEquals(5, BeardShape.entries.size)
        assertEquals(5, GlassesFrame.entries.size)
        assertEquals(4, TattooKind.entries.size)
        assertEquals(6, TattooPos.entries.size)
        assertEquals(4, TattooSize.entries.size)
    }

    @Test
    fun 腋毛直接沿用一零一零的四个分布与四个边界不另抄() {
        assertEquals(4, DensityGrade.entries.size)
        assertEquals(listOf("无", "稀", "中", "密"), DensityGrade.entries.map { it.label })
        assertEquals(4, EdgeGrade.entries.size)
        assertEquals(listOf("自然", "整齐", "剃过", "留茬"), EdgeGrade.entries.map { it.label })
        assertFalse(
            "「体毛腋毛」只是里程碑词，不是分布档",
            DensityGrade.entries.any { it.label == PubertyMilestone.BODY_HAIR.label },
        )
        assertFalse(
            "「体毛腋毛」也不是边界档",
            EdgeGrade.entries.any { it.label == PubertyMilestone.BODY_HAIR.label },
        )
    }

    @Test
    fun 六组五官形状按派工单顺序排好() {
        assertEquals(
            listOf("眼", "鼻", "唇", "耳", "眉", "骨相"),
            FaceCatalog.SHAPE_GROUPS.map { it.label },
        )
        assertEquals(3, FaceCatalog.COMBO_FIELDS.size)
        assertEquals(listOf("脸型", "发长", "前额"), FaceCatalog.COMBO_FIELDS)
    }

    @Test
    fun 档案倾向四条只给方向() {
        assertEquals(4, FaceCatalog.TENDENCIES.size)
        val map = FaceCatalog.TENDENCIES.associate { it.archive to it.direction }
        assertEquals(setOf("老年", "体力劳动", "久坐", "少年"), map.keys)
        assertTrue(map.getValue("老年").contains("眼角下垂"))
        assertTrue(map.getValue("体力劳动").contains("皮肤粗糙"))
        assertTrue(map.getValue("久坐").contains("眼窝深"))
        assertTrue(map.getValue("少年").contains("下颌窄"))
    }

    @Test
    fun 十二条矛盾表与夹具逐条对上且每条都点名规则() {
        val table = FaceCatalog.CONTRADICTIONS
        assertTrue("矛盾表至少十二条", table.size >= 12)
        assertEquals("矛盾代码不重复", table.size, table.map { it.code }.toSet().size)
        assertEquals("夹具编号不重复", table.size, table.map { it.fixtureId }.toSet().size)
        val fixtures = FaceFixtures.contradictions
        assertEquals("夹具与矛盾表一一对应", table.map { it.fixtureId }.toSet(), fixtures.map { it.id }.toSet())
        table.forEach { spec ->
            val fixture = fixtures.first { it.id == spec.fixtureId }
            assertEquals("${spec.fixtureId} 矛盾代码对上", spec.code, fixture.contradictionCode)
            val findings = fixture.findings()
            val hit = findings.firstOrNull { it.code == fixture.expectCode }
            assertNotNull("${spec.fixtureId}／${spec.code} 没命中 ${fixture.expectCode}：$findings", hit)
            val line = hit!!.line()
            assertTrue("${spec.fixtureId} 结论缺关键词 ${fixture.token}：$line", line.contains(fixture.token))
            assertTrue("${spec.fixtureId} 结论未引用表内规则：$line", line.contains(spec.rule))
        }
    }

    @Test
    fun 负例自检撤掉一条矛盾夹具对账就会失败() {
        fun unmatched(table: List<ContradictionSpec>, fixtures: List<FaceFixtureCase>): List<String> {
            val ids = fixtures.map { it.id }.toSet()
            val bad = ArrayList<String>()
            table.forEach { spec ->
                val f = fixtures.firstOrNull { it.id == spec.fixtureId }
                if (f == null || f.contradictionCode != spec.code) bad += spec.fixtureId
            }
            if (ids.size != table.size) bad += "数量不一致"
            return bad
        }
        assertTrue(unmatched(FaceCatalog.CONTRADICTIONS, FaceFixtures.contradictions).isEmpty())
        val cut = FaceCatalog.CONTRADICTIONS.dropLast(1)
        assertFalse("少一条夹具必须报不一致", unmatched(cut, FaceFixtures.contradictions).isEmpty())
    }

    @Test
    fun 全部档名不含阿拉伯数字且摘要可对账() {
        val labels = FaceCatalog.allLabels()
        assertTrue("标签总量过少：${labels.size}", labels.size > 200)
        val bad = labels.filter { Regex("[0-9０-９]").containsMatchIn(it) }
        assertTrue("标签里出现阿拉伯数字：$bad", bad.isEmpty())
        assertEquals(
            "形状组=6｜倾向=4｜矛盾=12｜腋毛分布=无／稀／中／密｜腋毛边界=自然／整齐／剃过／留茬",
            FaceCatalog.digest(),
        )
        assertTrue("事实层口径要在表里", FaceCatalog.FACT_LAYER_NOTE.contains("事实层"))
    }

    @Test
    fun 对称性程度与方向必须配对() {
        assertEquals("无", FaceSymmetry(SymmetryLevel.NONE).label)
        assertEquals("轻·右", FaceSymmetry(SymmetryLevel.SLIGHT, Side.RIGHT).label)
        assertEquals("明显·左", FaceSymmetry(SymmetryLevel.OBVIOUS, Side.LEFT).label)
        assertThrowsIae { FaceSymmetry(SymmetryLevel.NONE, Side.LEFT) }
        assertThrowsIae { FaceSymmetry(SymmetryLevel.SLIGHT, Side.NONE) }
        assertThrowsIae { FaceSymmetry(SymmetryLevel.OBVIOUS, Side.NONE) }
    }

    @Test
    fun 角色缺标识构造不出来() {
        assertThrowsIae { FaceFixtures.base(" ") }
    }

    @Test
    fun 默认帅哥结构组合只在套话齐时命中() {
        assertTrue(FaceCatalog.isDefaultHandsome(FaceFixtures.defaultHandsome()))
        assertFalse(FaceCatalog.isDefaultHandsome(FaceFixtures.base()))
    }

    @Test
    fun 基础单零结论() {
        val base = FaceFixtures.base()
        assertEquals(emptyList<FaceFinding>(), FaceChecks.review(base))
        assertEquals(Verdict.PASS, FaceChecks.verdictOf(FaceChecks.review(base)))
    }

    private fun assertThrowsIae(block: () -> Unit) {
        try {
            block()
            throw AssertionError("应当抛 IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
            // 预期
        }
    }
}