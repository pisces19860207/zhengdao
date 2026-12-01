// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百六十七批 · 表本身的判据（S1／S2／S4／S5 的"表在不在"这一半）。
// 判据测试证明"咬得住"，这里证明"表是满的"：五组齐、二十组、互斥够、过渡态齐、只有前两级。
package com.example.zhengdao.baopu.state.bodyparts

import com.example.zhengdao.baopu.state.prepuce.SkinAmount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GenitalShapeCatalogTest {

    /** 依据要引的上位出处：920（三轴）／848（躯干）／866（骨点）／810（皮量）／939（发育档）。 */
    private val originMarks = listOf("920", "848", "866", "810", "939")

    // ── S1：五组档齐，每档有依据 ───────────────────────────────────────

    @Test
    fun `S1_五组形态档齐且各四档`() {
        assertEquals("五组就是五组", 5, ShapeAxis.FIVE.size)
        ShapeAxis.FIVE.forEach { axis ->
            assertEquals("「" + axis.label + "」必须四档", 4, axis.tierCount)
            assertEquals("档序要连续", 4, axis.tierCount)
        }
        assertEquals("七轴＝五组＋发育档＋时相", 7, ShapeAxis.COUNT)
        println("── 867 S1 五组 ── " + ShapeAxis.FIVE.joinToString("／") { it.label })
    }

    @Test
    fun `S1b_依据二十行一格不缺且每行引上位出处`() {
        val basis = GenitalShapeCatalog.BASIS
        assertEquals("五组乘四档＝二十行", 20, basis.size)
        ShapeAxis.FIVE.forEach { axis ->
            (0 until axis.tierCount).forEach { level ->
                val claim = GenitalShapeCatalog.basisOf(axis, level)
                assertNotNull("「" + axis.label + "」第 " + level + " 档必须给依据", claim)
                val text = claim.orEmpty()
                assertTrue("依据不许空白", text.isNotBlank())
                assertTrue(
                    "「" + axis.label + "」第 " + level + " 档的依据要引出处：" + text,
                    originMarks.any { text.contains(it) },
                )
            }
        }
    }

    @Test
    fun `S1c_五组里既有920三轴也有848与866`() {
        val all = GenitalShapeCatalog.BASIS.values.joinToString("\n")
        assertTrue("长／粗要引 920", all.contains("920"))
        assertTrue("长档要引 848 躯干", all.contains("848"))
        assertTrue("弯档要引 866 骨点", all.contains("866"))
        assertTrue("皮量要引 810", all.contains("810"))
    }

    @Test
    fun `S1d_没依据的档就是没有_不许现编`() {
        assertNull("越界档不返回依据", GenitalShapeCatalog.basisOf(ShapeAxis.CURVE, 4))
        assertTrue("有依据的那档要认", GenitalShapeCatalog.hasBasis(ShapeAxis.CURVE, 2))
        assertFalse("没这档就不认（越界也不许抛）", GenitalShapeCatalog.hasBasis(ShapeAxis.GLANS, 9))
    }

    // ── S2／S3：组合表二十组、互斥至少三组 ────────────────────────────

    @Test
    fun `S2_组合表二十组且编号不重`() {
        val combos = GenitalShapeCatalog.COMBOS
        assertEquals("二十组", 20, combos.size)
        assertEquals("编号不许重", combos.size, combos.map { it.id }.toSet().size)
        println("── 867 S2 组合表 ── " + combos.joinToString("、") { it.id })
    }

    @Test
    fun `S3_互斥四组且都在表里`() {
        val deny = GenitalShapeCatalog.COMBOS.filter { it.verdict == Verdict.DENY }
        assertEquals("互斥四组：X01–X04", 4, deny.size)
        assertEquals(listOf("X01", "X02", "X03", "X04"), deny.map { it.id })
        assertTrue("下限是三组", deny.size >= GenitalShapeCatalog.MIN_DENY)
        assertEquals("表的下限锁也是二十组", 20, GenitalShapeCatalog.MIN_COMBOS)
    }

    @Test
    fun `S3b_互斥的命中是子集判定不是全表比对`() {
        val x01 = GenitalShapeCatalog.COMBOS.first { it.id == "X01" }
        val read = GenitalShapeFixtures.shortThickUndeveloped()::levelOf
        assertTrue("极短极粗未发育要命中 X01", x01.matches(read))
        val read2 = GenitalShapeFixtures.shortThickDeveloping()::levelOf
        assertFalse("只抬一档发育就不该命中", x01.matches(read2))
    }

    @Test
    fun `S3c_合法组合一条都判不出红`() {
        val passCombos = GenitalShapeCatalog.COMBOS.filter { it.verdict == Verdict.PASS }
        assertEquals("十六组合法", 16, passCombos.size)
        passCombos.forEach { combo ->
            assertTrue("合法组合不该判红：" + combo.id, GenitalShapeCatalog.isLegal(combo))
        }
    }

    // ── S4：过渡态三档齐、疲软与勃起之间必须隔着半勃 ──────────────────

    @Test
    fun `S4_三态齐且跨档必经半勃`() {
        assertEquals("时相三档", 3, PhaseTier.entries.size)
        assertEquals(
            "疲软到勃起只许经过半勃",
            listOf(PhaseTier.SEMI),
            GenitalShapeCatalog.middleOf(PhaseTier.FLACCID, PhaseTier.ERECT),
        )
        assertEquals(
            "勃起到疲软同样只许经过半勃",
            listOf(PhaseTier.SEMI),
            GenitalShapeCatalog.middleOf(PhaseTier.ERECT, PhaseTier.FLACCID),
        )
        assertEquals("一次最多三帧", 3, GenitalShapeCatalog.MAX_FRAMES)
    }

    @Test
    fun `S4b_相邻两态之间不塞半档`() {
        listOf(
            PhaseTier.FLACCID to PhaseTier.SEMI,
            PhaseTier.SEMI to PhaseTier.ERECT,
            PhaseTier.ERECT to PhaseTier.SEMI,
            PhaseTier.SEMI to PhaseTier.FLACCID,
        ).forEach { (from, to) ->
            assertEquals(
                from.label + "→" + to.label + "之间没有中间态",
                emptyList<PhaseTier>(),
                GenitalShapeCatalog.middleOf(from, to),
            )
        }
        assertNull("自己到自己不查表", GenitalShapeCatalog.middleOf(PhaseTier.SEMI, PhaseTier.SEMI))
    }

    // ── S5：只到 L2 ───────────────────────────────────────────────────

    @Test
    fun `S5_上限是复合代理_三级几何不合法`() {
        assertEquals(AssemblyLevel.L2_COMPOSITE, AssemblyLevel.CEILING)
        assertTrue("复合代理合法", AssemblyLevel.L2_COMPOSITE.allowed)
        assertTrue("单代理也合法", AssemblyLevel.L1_PROXY.allowed)
        assertFalse("三级几何本层永不合法", AssemblyLevel.L3_SURFACE.allowed)
        assertEquals("层级三档", 3, AssemblyLevel.entries.size)
    }

    // ── S6：不改 920／848／866 既有字段（只扩不松的钉）────────────────

    @Test
    fun `S6_上位档位数一个没动`() {
        assertEquals("920 长短四档", 4, LengthTier.entries.size)
        assertEquals("920 粗细四档", 4, Girth.entries.size)
        assertEquals("920 龟头相对大小四档", 4, GlansTier.entries.size)
        assertEquals("939 发育四档", 4, PubertyTier.entries.size)
        assertEquals("810 皮量三档", 3, SkinAmount.entries.size)
    }

    @Test
    fun `S6b_皮量四档是三档的细分_三档一档不落空`() {
        assertEquals("皮量本层四档", 4, SkinTier.entries.size)
        SkinAmount.entries.forEach { amount ->
            assertTrue(
                "810 的「" + amount.label + "」必须有细分档指回来",
                SkinTier.entries.any { it.skin == amount },
            )
        }
        assertEquals("紧与偏紧同属不足", SkinAmount.SPARSE, SkinTier.TIGHT.skin)
        assertEquals("紧与偏紧同属不足", SkinAmount.SPARSE, SkinTier.LEAN.skin)
        assertEquals("富余原档", SkinAmount.AMPLE, SkinTier.AMPLE.skin)
    }

    // ── 表坏了起不来：构造期就抛 ───────────────────────────────────────

    @Test
    fun `表坏了起不来_档位越界当场抛`() {
        val bad = runCatching { ShapeSlot(ShapeAxis.PHASE, 5) }
        assertTrue("时相只有三档，第五档构造就该抛，实得 $bad", bad.isFailure)
        assertTrue(
            "抛的理由要有档数",
            bad.exceptionOrNull()?.message?.contains("只有 3 档") == true,
        )
    }

    @Test
    fun `表坏了起不来_同轴写两档当场抛`() {
        val bad = runCatching {
            ShapeCombo(
                "T01",
                listOf(ShapeSlot(ShapeAxis.LENGTH, 0), ShapeSlot(ShapeAxis.LENGTH, 3)),
                Verdict.DENY,
                "同一轴写了两档",
            )
        }
        assertTrue("同一轴不许写两档，实得 $bad", bad.isFailure)
    }
}
