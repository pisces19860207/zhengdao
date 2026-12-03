// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千一百二十批 · 判据：R1 密度闭集不变／R2 形状轴正交／R3 四词进别名表／
// R4 倒三角不进密度／R5 输出只用正名（R6 硬规七在 HairSourceAssertTest，R7 首行 DONE 在交付报告）。
//
// 每条判据都带负例：判据函数只写正例＝撤掉红分支照样全绿（730/905 教训），
// 这里的负例是「往表里塞一个形状词」「拿一个表外词当密度」这种真会发生的错。
package com.example.zhengdao.baopu.state.pubichair

import com.example.zhengdao.baopu.state.anchor.AnchorSpecTable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HairShapeAxisTest {

    private fun codes(f: List<HairFinding>): List<String> = f.map { it.code }

    // ── R1 1010 闭集不变 ──────────────────────────────────────────────────

    @Test
    fun R1_密度轴仍四档正名一个字没改() {
        assertEquals("分布只许 无／稀／中／密", listOf("无", "稀", "中", "密"), DensityGrade.entries.map { it.label })
        assertEquals(4, DensityGrade.COUNT)
        assertEquals("边界四档也不许动", listOf("自然", "整齐", "剃过", "留茬"), EdgeGrade.entries.map { it.label })
        assertEquals(4, EdgeGrade.COUNT)
        assertFalse("倒三角不许成为密度档", DensityGrade.entries.any { it.label == "倒三角" })
        assertFalse("刮净不许成为密度档", DensityGrade.entries.any { it.label == "刮净" })
    }

    @Test
    fun R1_形状轴另立五档且与密度不共名() {
        assertEquals(
            "形状轴＝倒三角／自然／菱形／刮净／其他",
            listOf("倒三角", "自然", "菱形", "刮净", "其他"),
            HairShape.entries.map { it.label },
        )
        assertEquals(5, HairShape.COUNT)
        assertEquals(2, HairAxis.COUNT)
        val overlap = HairShape.entries.map { it.label }
            .filter { label -> DensityGrade.entries.any { it.label == label } }
        assertTrue("两轴档名不许重叠：$overlap", overlap.isEmpty())
    }

    // ── R2 形状轴正交（组合用例）──────────────────────────────────────────

    @Test
    fun R2_密加倒三角_全绿且两轴各自留档() {
        val claim = HairFixtures.denseTriangle
        assertEquals("密度档要留着", DensityGrade.DENSE, claim.density.value)
        assertEquals("形状档要留着", HairShape.INVERTED_TRIANGLE, claim.shape.value)
        val findings = HairChecks.review(claim)
        assertTrue("密＋倒三角必须一条不红：${findings.map { it.line() }}", findings.isEmpty())
    }

    @Test
    fun R2_稀加自然_全绿() {
        val claim = HairFixtures.sparseNatural
        assertEquals(DensityGrade.SPARSE, claim.density.value)
        assertEquals(HairShape.NATURAL, claim.shape.value)
        val findings = HairChecks.review(claim)
        assertTrue("稀＋自然必须一条不红：${findings.map { it.line() }}", findings.isEmpty())
    }

    @Test
    fun R2_二十种组合全部成立_两轴互不约束() {
        DensityGrade.entries.forEach { density ->
            HairShape.entries.forEach { shape ->
                val claim = HairFixtures.claim(density = Decl.of(density), shape = Decl.of(shape))
                assertEquals("有密度不许把形状顶掉：$density", density, claim.density.value)
                assertEquals("有形状不许把密度顶掉：$shape", shape, claim.shape.value)
                val findings = HairChecks.review(claim)
                assertTrue(
                    "$density＋$shape 是合法组合，不该红：${findings.map { it.line() }}",
                    findings.isEmpty(),
                )
            }
        }
    }

    @Test
    fun R2_负例_缺形状轴要报缺_不许拿自然顶上() {
        val claim = HairFixtures.claim(shape = Decl.undeclared())
        assertNull("缺就是缺，构造口不许补档", claim.shape.value)
        assertTrue("缺形状要红在 S10", HairChecks.S10_ABSENT in codes(HairChecks.review(claim)))
    }

    // ── R3 747 四个密度词全进别名表 ───────────────────────────────────────

    @Test
    fun R3_四个密度词全在别名表且归一正确() {
        val expect = linkedMapOf(
            "浓密" to DensityGrade.DENSE,
            "适中" to DensityGrade.MEDIUM,
            "稀疏" to DensityGrade.SPARSE,
            "无" to DensityGrade.NONE,
        )
        assertEquals("别名表恰好这四个词", expect.keys, HairAxisAlias.DENSITY_ALIASES.keys)
        expect.forEach { (word, grade) ->
            assertEquals("「$word」要认成 ${grade.label}", grade, HairAxisAlias.densityOf(word))
            assertEquals("「$word」的口径入口要给档", Decl.of(grade), HairAxisAlias.declareDensity(word))
            assertEquals("「$word」落密度轴", HairAxis.DENSITY, HairAxisAlias.axisOf(word))
        }
    }

    @Test
    fun R3_747分布行只改口径引用_取值格一字未改() {
        val row = AnchorSpecTable.ROWS.first { it.id == "g.pubicHairSpread" }
        assertEquals(
            "747 的取值格是规格原文的转写，本单一个字不许改",
            listOf("浓密", "适中", "稀疏", "无", "倒三角"),
            row.words,
        )
        assertTrue("note 要引用 1010 的别名表：${row.note}", row.note.contains("1010") && row.note.contains("别名表"))
        assertTrue("note 要点明倒三角属形状轴：${row.note}", row.note.contains("形状轴"))
        row.words.forEach { word ->
            assertNotNull("747 的每个词都要在两轴之一落位：$word", HairAxisAlias.axisOf(word))
        }
        row.words.forEach { word ->
            val axis = HairAxisAlias.axisOf(word)
            if (word == HairShape.INVERTED_TRIANGLE.label) {
                assertEquals("倒三角落形状轴", HairAxis.SHAPE, axis)
            } else {
                assertEquals("$word 落密度轴", HairAxis.DENSITY, axis)
            }
        }
    }

    @Test
    fun R3_负例_表外词不许兜底补档() {
        listOf("半密", "绒状", "偏多").forEach { word ->
            assertNull("「$word」不在别名表里", HairAxisAlias.densityOf(word))
            assertEquals("「$word」一律 absent(表外)", Decl.offTable<DensityGrade>(), HairAxisAlias.declareDensity(word))
            assertNull("「$word」也不该被猜成形状", HairAxisAlias.shapeOf(word))
        }
    }

    // ── R4 倒三角不进密度轴 ───────────────────────────────────────────────

    @Test
    fun R4_倒三角只认形状_判成密度即红() {
        val word = HairShape.INVERTED_TRIANGLE.label
        assertNull("倒三角不是密度词", HairAxisAlias.densityOf(word))
        assertEquals("倒三角是形状档", HairShape.INVERTED_TRIANGLE, HairAxisAlias.shapeOf(word))
        assertEquals("倒三角落形状轴", HairAxis.SHAPE, HairAxisAlias.axisOf(word))
        assertEquals("给它密度就是表外", Decl.offTable<DensityGrade>(), HairAxisAlias.declareDensity(word))

        val bad = HairFixtures.claim(density = HairAxisAlias.declareDensity(word))
        val findings = HairChecks.review(bad)
        assertTrue("判成密度必须红在 S11：${codes(findings)}", HairChecks.S11_OFF_TABLE in codes(findings))
        val hit = findings.first { it.code == HairChecks.S11_OFF_TABLE }
        assertTrue("要点名红在分布形态上：${hit.line()}", hit.line().contains("分布形态"))
        assertTrue("要逐字写 absent(表外)：${hit.line()}", hit.line().contains("absent(表外)"))
    }

    @Test
    fun R4_负例_往密度表里塞形状词必须被咬住() {
        val poisoned = linkedMapOf(
            "浓密" to DensityGrade.DENSE,
            HairShape.INVERTED_TRIANGLE.label to DensityGrade.DENSE,
        )
        val shapeWords = HairShape.entries.map { it.label }
        val caught = poisoned.keys.filter { it in shapeWords }
        assertEquals("假表里的形状词必须被认出来", listOf(HairShape.INVERTED_TRIANGLE.label), caught)
        assertTrue(
            "真表里不许有形状词",
            HairAxisAlias.DENSITY_ALIASES.keys.none { key -> key in shapeWords },
        )
    }

    // ── R5 输出只用正名 ───────────────────────────────────────────────────

    @Test
    fun R5_别名进正名出_输出里没有旧词() {
        val claim = HairFixtures.claim(
            density = HairAxisAlias.declareDensity("浓密"),
            shape = Decl.of(HairShape.INVERTED_TRIANGLE),
        )
        val line = HairSheet.line(claim)
        assertTrue("要写正名 分布=密：$line", line.contains("分布=密"))
        assertTrue("形状要单列：$line", line.contains("形状=倒三角"))
        assertFalse("旧词 浓密 不许进输出：$line", line.contains("浓密"))
        HairAxisAlias.DENSITY_ALIASES.keys
            .filter { HairAxisAlias.isAliasWord(it) }
            .forEach { word -> assertFalse("别名词「$word」不许进输出：$line", line.contains(word)) }
        assertEquals("对外不许阿拉伯数字：$line", -1, HairGuard.digitAt(line))
    }

    @Test
    fun R5_四种密度都归一成正名() {
        listOf("浓密", "适中", "稀疏", "无").forEach { word ->
            val claim = HairFixtures.claim(density = HairAxisAlias.declareDensity(word))
            val line = HairSheet.line(claim)
            val canonical = HairAxisAlias.densityOf(word)!!.label
            assertTrue("「$word」要归一成 分布=$canonical：$line", line.contains("分布=$canonical"))
            if (HairAxisAlias.isAliasWord(word)) {
                assertFalse("「$word」不许出现在输出里：$line", line.contains(word))
            }
        }
    }

    @Test
    fun R5_表自检摘要逐字对账() {
        assertEquals("形状=5｜别名=4｜轴=2｜倒三角轴=形状", HairAxisAlias.digest())
    }
}
