// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千一百二十一批 · 660 → 867 的翻译层判据（R1／R3 的源码侧＋行为侧）。
//
// 这一层不测 867 判得好不好（那是 867 自己的五件套），只测**翻译对不对**：
//   · 七档齐 ⇒ 档名逐字还原成 867 的档；缺一轴 ⇒ 整块不出（不拿中性档凑）；
//   · 越界／非整数 ⇒ 不出块（不许被 `of()` 静悄悄夹到末档）；
//   · 五处来源注入点的 file:行 与磁盘逐条对得上（行一漂就红）。
package com.example.zhengdao.baopu.state.bodyparts

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.form.BodyState
import com.example.zhengdao.baopu.state.form.FormFixtures
import com.example.zhengdao.baopu.state.form.Origin
import com.example.zhengdao.baopu.state.form.Sourced
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GenitalShapeFeedTest {

    // ── 正向：七档逐字还原 ────────────────────────────────────────────────

    @Test
    fun `F1_七档齐_逐字还原成867的档`() {
        val block = requireNotNull(GenitalShapeFeed.blockOf(withTiers(2, 2, 0, 1, 2, 3, 2)))
        assertEquals(LengthTier.MID, block.length)
        assertEquals(Girth.MEDIUM, block.girth)
        assertEquals(CurveTier.STRAIGHT, block.curve)
        assertEquals(GlansShapeTier.DOME, block.glansShape)
        assertEquals(SkinTier.ENOUGH, block.skin)
        assertEquals(PubertyTier.SETTLED, block.puberty)
        assertEquals(PhaseTier.ERECT, block.phase)
        assertEquals(
            "[下体形状] 长=中；粗=中等；弯=直；头型=半球；皮量=适中；发育档=定型；时相=勃起；层级=复合代理（○本项目约定）",
            block.line(),
        )
    }

    @Test
    fun `F2_每一轴的零档也是真档_不当成没设定`() {
        // 全零档：短／细／直／圆钝／紧／未起／疲软。零档是事实，不是空（848 同一条口径）。
        val block = requireNotNull(GenitalShapeFeed.blockOf(withTiers(0, 0, 0, 0, 0, 0, 0)))
        assertEquals("短", block.length.label)
        assertEquals("紧", block.skin.label)
        assertEquals("未起", block.puberty.label)
        assertEquals("疲软", block.phase.label)
    }

    @Test
    fun `F3_同一份输入跑两遍_行逐字相同`() {
        val state = withTiers(3, 3, 1, 2, 1, 2, 1)
        assertEquals(GenitalShapeFeed.blockOf(state)!!.line(), GenitalShapeFeed.blockOf(state)!!.line())
    }

    // ── 反向：缺一轴／越界／非整数／没设定 ⇒ 一条都不出 ──────────────────────

    @Test
    fun `F4_七轴逐轴缺失_每一轴都让整块消失`() {
        ShapeAxis.entries.forEachIndexed { index, axis ->
            val levels = arrayOf<Int?>(2, 2, 0, 1, 2, 3, 2)
            levels[index] = null
            assertNull("缺「${axis.label}」不许出块", GenitalShapeFeed.blockOf(withTiers(*levels)))
        }
    }

    @Test
    fun `F5_档序越界不夹紧_整块消失`() {
        // 长短只有 0..3：4 与 9 如果被 of() 夹紧就会静悄悄地写成「长」。
        assertNull("长短第 4 档不存在", GenitalShapeFeed.blockOf(withTiers(4, 2, 0, 1, 2, 3, 2)))
        assertNull("长短第 9 档不存在", GenitalShapeFeed.blockOf(withTiers(9, 2, 0, 1, 2, 3, 2)))
        // 时相只有 0..2：3 不许夹成「勃起」。
        assertNull("时相只有三档", GenitalShapeFeed.blockOf(withTiers(2, 2, 0, 1, 2, 3, 3)))
    }

    @Test
    fun `F6_非整数档序_整块消失`() {
        val s = FormFixtures.state().copy(
            genitalLengthTier = Sourced(1.5, "档", Origin.MEASURED, "夹具", AS_OF),
            genitalGirthTier = tier(2), genitalCurveTier = tier(0), genitalGlansShapeTier = tier(1),
            genitalSkinTier = tier(2), genitalPubertyTier = tier(3), genitalPhaseTier = tier(2),
        )
        assertNull("档序只能是整数", GenitalShapeFeed.blockOf(s))
    }

    @Test
    fun `F7_没有设定就没有块`() {
        assertNull("660 未装配 ⇒ 空表", GenitalShapeFeed.blockOf(null))
        assertNull("七轴全空 ⇒ 空表", GenitalShapeFeed.blockOf(FormFixtures.state()))
    }

    @Test
    fun `F8_七档缺出处也照出块_出处不是本层的事`() {
        // 出处（source/asOf）由 `Sourced` 在构造时就把住，本层不重复判——
        // 这一条钉住「本层不拿出处当第四道闸」，免得以后有人在这儿再判一次把真源拦掉。
        val s = FormFixtures.state().copy(
            genitalLengthTier = tier(2), genitalGirthTier = tier(2), genitalCurveTier = tier(0),
            genitalGlansShapeTier = tier(1), genitalSkinTier = tier(2), genitalPubertyTier = tier(3),
            genitalPhaseTier = tier(2),
        )
        assertNotNull(GenitalShapeFeed.blockOf(s))
    }

    // ── R3：五处注入点逐条对磁盘 ──────────────────────────────────────────

    @Test
    fun `R3_五处来源注入点与磁盘逐条对得上`() {
        assertEquals("本单的注入点恰好五处", 5, GenitalShapeFeed.ANCHORS.size)
        GenitalShapeFeed.ANCHORS.forEach { a ->
            assertTrue("第 ${a.line} 行确实含锚文：${a.file}", holds(a, a.line))
            println("── ${a.what}：${a.file}:${a.line} ──")
        }
    }

    /** 自检（负例）：行号偏一行、或锚文换成别的，判据必须当场红——否则上面那条是恒真。 */
    @Test
    fun `R3负例_行号偏一行或锚文不符就得红`() {
        val a = GenitalShapeFeed.ANCHORS.first()
        assertFalse("整体偏一行不许过", holds(a, a.line + 1))
        assertFalse("锚文不符不许过", holds(a.copy(anchor = "这句话文件里根本不存在"), a.line))
    }

    @Test
    fun `R3_七档字段与920_848既有档零重名`() {
        // 「本单的字段」不抄清单：从 BodyState 主构造里把**类型是 `Sourced?` 的那些**抠出来
        // （BodyState 除本组外没有 `Sourced?` 字段）。这样只要有人把 920 的 `length` 之类
        // 直接搬到这具身子上，交集当场非空——判据咬的是磁盘上的真字段名，不是报告里那张手抄表。
        val mine = sourcedFieldsOf(BODY_STATE)
        val existing = fieldNamesOf(SIZE_PROFILE) + fieldNamesOf(TORSO_SHAPE) +
            (fieldNamesOf(BODY_STATE) - sourcedFieldsOf(BODY_STATE))
        assertEquals("与 920／848／BodyState 既有字段零重名", emptySet<String>(), mine intersect existing.toSet())
    }

    /** R1 的源码侧：七档齐、命名唯一、一个不多一个不少（与判据尺 R1 同口径）。 */
    @Test
    fun `R1_七档齐且命名唯一`() {
        val mine = sourcedFieldsOf(BODY_STATE)
        assertEquals("本单的七档字段恰好七个", 7, mine.size)
        assertEquals("七个都在（一个不多一个不少）", TIER_FIELDS.toSet(), mine)
        assertEquals("七个名字互不相同", TIER_FIELDS.size, TIER_FIELDS.toSet().size)
    }

    @Test
    fun `R3负例_重名判据真的会红`() {
        // 把 920 的 length 冒充成本单字段：交集非空 ⇒ 上面那条判据确实在比对，而不是空转。
        val poisoned = sourcedFieldsOf(BODY_STATE) + "length"
        assertTrue("重名必须被咬住", poisoned intersect fieldNamesOf(SIZE_PROFILE).toSet() == setOf("length"))
    }

    // ── 夹具 ──────────────────────────────────────────────────────────────

    private fun tier(level: Int): Sourced = Sourced(level.toDouble(), "档", Origin.MEASURED, "夹具", AS_OF)

    private fun withTiers(vararg levels: Int?): BodyState = FormFixtures.state().copy(
        genitalLengthTier = levels.getOrNull(0)?.let { tier(it) },
        genitalGirthTier = levels.getOrNull(1)?.let { tier(it) },
        genitalCurveTier = levels.getOrNull(2)?.let { tier(it) },
        genitalGlansShapeTier = levels.getOrNull(3)?.let { tier(it) },
        genitalSkinTier = levels.getOrNull(4)?.let { tier(it) },
        genitalPubertyTier = levels.getOrNull(5)?.let { tier(it) },
        genitalPhaseTier = levels.getOrNull(6)?.let { tier(it) },
    )

    private fun holds(a: GenitalShapeFeed.Anchor, line: Int): Boolean {
        val lines = SrcRoots.find(a.file).readLines()
        return line in 1..lines.size && lines[line - 1].contains(a.anchor)
    }

    /** 从 `data class X(…)` 的主构造里抠出 `val 名字:`——用来做「零重名」的真对照，不手抄清单。 */
    private fun fieldNamesOf(rel: String): List<String> {
        val body = constructorOf(rel)
        return Regex("""\bval\s+([A-Za-z_][A-Za-z0-9_]*)\s*:""").findAll(body).map { it.groupValues[1] }.toList()
    }

    /** 主构造里类型写成 `Sourced?` 的字段（BodyState 上除本单七档外没有这种字段）。 */
    private fun sourcedFieldsOf(rel: String): Set<String> =
        Regex("""\bval\s+([A-Za-z_][A-Za-z0-9_]*)\s*:\s*Sourced\?""")
            .findAll(constructorOf(rel)).map { it.groupValues[1] }.toSet()

    private fun constructorOf(rel: String): String {
        val text = SrcRoots.find(rel).readText()
        val start = text.indexOf("data class " + rel.substringAfterLast('/').removeSuffix(".kt") + "(")
        require(start >= 0) { "找不到主构造：$rel" }
        return text.substring(start).substringBefore(") {")
    }

    private companion object {
        const val AS_OF = "2026-12-04"

        val TIER_FIELDS = listOf(
            "genitalLengthTier", "genitalGirthTier", "genitalCurveTier", "genitalGlansShapeTier",
            "genitalSkinTier", "genitalPubertyTier", "genitalPhaseTier",
        )

        const val SIZE_PROFILE = "app/src/main/java/com/example/zhengdao/baopu/state/bodyparts/SizeProfile.kt"
        const val TORSO_SHAPE = "app/src/main/java/com/example/zhengdao/baopu/state/bodyparts/TorsoShape.kt"
        const val BODY_STATE = "app/src/main/java/com/example/zhengdao/baopu/state/form/BodyState.kt"
    }
}
