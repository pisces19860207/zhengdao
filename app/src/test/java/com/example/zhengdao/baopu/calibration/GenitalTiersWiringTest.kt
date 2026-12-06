// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千一百二十一批 · 判据 R5 的真跑轮：`身体.json` 里写下的七档，真能走到 738 尾部的
// `[下体形状]` 行上；改一档，行跟着变；不写或缺一档，一条都不出。
//
// 口径照 774／1103：真沙箱（真 身体.json ＋ 真 docs/facts）、真 722 三行、真 738 管道，
// 唯一被替换的是工作区路径。这样「接上了」这句话是跑出来的，不是读代码读出来的。
package com.example.zhengdao.baopu.calibration

import com.example.zhengdao.baopu.state.bodyparts.GenitalShapeBlock
import com.example.zhengdao.baopu.state.bodyparts.GenitalShapeFeed
import com.example.zhengdao.baopu.state.form.FormFixtures
import com.example.zhengdao.baopu.state.workscope.WorkScopePaths
import com.example.zhengdao.baopu.state.workscope.WorkScopeStore
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test

class GenitalTiersWiringTest {

    companion object {
        private val ws = File(System.getProperty("java.io.tmpdir"), "zd1121-ws")
        private val facts = File(ws, "docs/facts")
        private val ledger = File(ws, "ledger.jsonl")
        private const val BASE_MS = 1_700_000_100_000L
        private const val TRIGGER = "写一下龟头的形态"

        /** 867 的合法一条：中／中等／直／半球／适中／定型／勃起（与 867 夹具 legal() 同档）。 */
        private const val SEVEN =
            """"genitalTiers":{"length":"中","girth":"中等","curve":"直","glans":"半球",""" +
                """"skin":"适中","puberty":"定型","phase":"勃起","source":"作者设定","asOf":"2026-12-04"}"""

        @JvmStatic
        @BeforeClass
        fun sandbox() {
            facts.mkdirs()
            val real = File(FormFixtures.repoRoot(), "docs/facts")
            real.listFiles()?.filter { it.extension == "json" }?.forEach { src ->
                val dst = File(facts, src.name)
                if (!dst.isFile || dst.length() != src.length()) src.copyTo(dst, overwrite = true)
            }
            assertTrue("沙箱必须拿到 660 口径表", facts.listFiles()!!.isNotEmpty())
        }
    }

    private var counter = 0L

    @Before
    fun setUp() {
        CalibrationAssembly.resetForTest()
        CalibrationAssembly.wire({ ws }, { ledger })
        ledger.delete()
        specFile().delete()
        File(ws, WorkScopePaths.WORK_ROOT).deleteRecursively()
    }

    @After
    fun tearDown() = CalibrationAssembly.resetForTest()

    // ── T1：L-2 满档——七档写进设定，738 尾部真出一行 ──────────────────────

    @Test
    fun `T1_七档写进身体设定_738尾部出一行形状`() {
        writeSpec(spec(SEVEN))
        val notes = CalibrationWiring.notes(TRIGGER)
        println("── 1121 T1 本轮注入口 ──\n" + notes.joinToString("\n"))
        val shape = shapeLines()
        assertEquals("恰好一行形状", 1, shape.size)
        assertEquals(
            "[下体形状] 长=中；粗=中等；弯=直；头型=半球；皮量=适中；发育档=定型；时相=勃起；层级=复合代理（○本项目约定）",
            shape.single(),
        )
        assertTrue("722 三行仍在最前", notes.take(3).all { it.isNotBlank() })
        assertTrue("形状行排在 722 三行之后", notes.indexOf(shape.single()) >= 3)
        assertEquals("注入行逐字等于块的唯一出口", block().line(), shape.single())
    }

    /** R5：**块内容随字段变化**——改一个档，行必须跟着变（不是把一行常量抄进去）。 */
    @Test
    fun `T2_改一档_行跟着变`() {
        writeSpec(spec(SEVEN))
        val before = shapeLines().single()
        writeSpec(spec(SEVEN.replace("\"length\":\"中\"", "\"length\":\"长\"")))
        val after = shapeLines().single()
        assertFalse("换了长短档，行必须不同", before == after)
        assertTrue("行里真的换了档名：$after", after.contains("长=长") && before.contains("长=中"))
    }

    @Test
    fun `T3_改皮量与发育档_行跟着变`() {
        writeSpec(spec(SEVEN))
        val before = shapeLines().single()
        writeSpec(
            spec(
                SEVEN.replace("\"skin\":\"适中\"", "\"skin\":\"富余\"")
                    .replace("\"puberty\":\"定型\"", "\"puberty\":\"渐显\""),
            ),
        )
        val after = shapeLines().single()
        assertTrue("皮量换档：$after", after.contains("皮量=富余"))
        assertTrue("发育档换档：$after", after.contains("发育档=渐显"))
        assertFalse(before == after)
    }

    // ── 不写／缺一档／写错名／缺出处 ⇒ 一条都不出（与没有本单逐字节一致）────────

    @Test
    fun `T4_没写七档_一条都不出`() {
        writeSpec(spec(null))
        val notes = CalibrationWiring.notes(TRIGGER)
        assertTrue("夹具轮本身要有内容，否则这条断言是空的", notes.isNotEmpty())
        assertEquals("没写七档 ⇒ 零注入", 0, shapeLines().size)
    }

    @Test
    fun `T5_七轴逐轴缺一档_整块不出`() {
        listOf("length", "girth", "curve", "glans", "skin", "puberty", "phase").forEach { axis ->
            writeSpec(spec(SEVEN.replace(Regex("\"$axis\":\"[^\"]*\"\\s*,\\s*"), "")))
            assertEquals("缺「$axis」⇒ 零注入", 0, shapeLines().size)
        }
    }

    @Test
    fun `T6_档名不在867的表里_整块不出`() {
        // 「中等」是粗细的档名，写进长短轴就是错轴；本层不许猜成最近那一档。
        writeSpec(spec(SEVEN.replace("\"length\":\"中\"", "\"length\":\"中等\"")))
        assertEquals("错轴的档名 ⇒ 零注入", 0, shapeLines().size)
    }

    @Test
    fun `T7_档名写成数字_整块不出`() {
        writeSpec(spec(SEVEN.replace("\"length\":\"中\"", "\"length\":2")))
        assertEquals("数字不是档名 ⇒ 零注入", 0, shapeLines().size)
    }

    @Test
    fun `T8_这一组缺出处_整块不出`() {
        writeSpec(spec(SEVEN.replace(",\"source\":\"作者设定\",\"asOf\":\"2026-12-04\"", "")))
        assertEquals("七档没说自己是谁写的 ⇒ 零注入", 0, shapeLines().size)
    }

    // ── ② roleId → 该字段的来源：与 1095 同一份索引 ──────────────────────────

    @Test
    fun `T9_索引显式指认两个男主各取各的七档_不再靠单例`() {
        writeSpec(spec(SEVEN))
        scopedBody("书A", "hero", spec(SEVEN))
        scopedBody("书A", "heroine", spec(SEVEN).replace("176.0", "181.0"))
        assertTrue("索引须生成", WorkScopeStore.regenerateIndex(ws, "书A") != null)
        CalibrationAssembly.wire({ ws }, { ledger }, { "书A" })
        CalibrationAssembly.rebuild()

        val two = CalibrationAssembly.genitalBodyRoles { setOf("hero", "heroine") }
        assertEquals("两个男主都在索引里 ⇒ 两条各自成立", setOf("hero", "heroine"), two.keys)
        val hero = requireNotNull(two["hero"])
        val heroine = requireNotNull(two["heroine"])
        assertNotNull("七档真的在 BodyState 上", hero.genitalLengthTier)
        assertEquals("hero 取自己的身高", 176.0, hero.spec.heightCm, 0.0001)
        assertEquals("heroine 取自己的身高（不串 hero 的值）", 181.0, heroine.spec.heightCm, 0.0001)
        assertEquals("块与注入位是同一份", block().line(), GenitalShapeFeed.blockOf(hero)!!.line())
        assertEquals(
            "只点名一个也只给那一个",
            setOf("heroine"),
            CalibrationAssembly.genitalBodyRoles { setOf("heroine") }.keys,
        )
        assertTrue("零角色不猜", CalibrationAssembly.genitalBodyRoles { emptySet() }.isEmpty())
    }

    @Test
    fun `T10_没有设定时角色索引也是空表`() {
        assertTrue(CalibrationAssembly.genitalBodyRoles { setOf("hero") }.isEmpty())
        assertNull("没有身体就没有块", GenitalShapeFeed.blockOf(null))
    }

    // ── 不改 1103 的缝：形状段仍夹在比例块与外观卡之间 ────────────────────────

    @Test
    fun `T11_形状段仍排在722三行之后`() {
        writeSpec(spec(SEVEN))
        val notes = CalibrationWiring.notes(TRIGGER)
        val at = notes.indexOfFirst { it.startsWith(GenitalShapeBlock.LINE_HEAD) }
        assertTrue("形状行不在前三行（722 的地盘）", at >= 3)
    }

    // ── 夹具与工具 ────────────────────────────────────────────────────────

    private fun shapeLines(): List<String> =
        CalibrationWiring.notes(TRIGGER).filter { it.startsWith(GenitalShapeBlock.LINE_HEAD) }

    private fun block(): GenitalShapeBlock {
        val state = CalibrationBodySource.loadState(ws)
        return requireNotNull(GenitalShapeFeed.blockOf(state)) { "沙箱里应当装得上一具带七档的身子" }
    }

    private fun specFile(): File = File(ws, CalibrationBodySource.REL_SPEC)

    private fun scopedBody(slug: String, roleId: String, text: String): File {
        val dir = File(File(File(ws, WorkScopePaths.workDir(slug)), WorkScopePaths.ROLE_DIR), roleId)
        dir.mkdirs()
        return File(dir, WorkScopePaths.BODY_NAME).also { it.writeText(text, Charsets.UTF_8) }
    }

    private fun writeSpec(json: String?) {
        if (json == null) {
            specFile().delete()
            return
        }
        val f = specFile()
        f.parentFile.mkdirs()
        f.writeText(json)
        counter++
        f.setLastModified(BASE_MS + counter)
    }

    /** 合成语料的作者设定：13 区色值必须齐（660 的 SpecGuard 缺一区就整份拒收）。 */
    private fun spec(genital: String?): String = buildString {
        append("{\"heightCm\":176.0,\"weightKg\":70.5,\"bodyFatPct\":25.0,\"muscleGrade\":3,")
        append(palette())
        append(",\"source\":\"作者设定\",\"asOf\":\"2026-12-04\"")
        if (genital != null) append(",").append(genital)
        append("}")
    }

    private fun palette(): String =
        "\"skin\":{\"zoneColors\":{" + PALETTE.entries.joinToString(",") { (zone, hex) ->
            "\"$zone\":{\"hex\":\"$hex\",\"source\":\"作者设定\",\"asOf\":\"2026-12-04\"}"
        } + "}}"

    private val PALETTE = linkedMapOf(
        "radix" to "#c89a7a", "shaft" to "#c89a7a", "raphe" to "#b98a6a",
        "glans" to "#a86a5a", "corona" to "#a86a5a", "sulcus" to "#b07a62",
        "frenulum" to "#b98a6a", "meatus" to "#9a5a4a", "prepuce" to "#c89a7a",
        "scrotum" to "#b08060", "testis" to "#b08060", "cord" to "#b08060", "mons" to "#c89a7a",
    )
}
