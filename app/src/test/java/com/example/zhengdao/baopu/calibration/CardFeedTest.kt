// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千二百批第二步 · 卡优先三态（R11）、无静默回落（R12）、无缓存（R13）。
// F5 卡坏了却回退旧文件且不报 code / F6 回落没标 source=legacy / F7 缓存放旧值——
// 三条都用真文件现读写，不用「源码里有没有某个词」代替行为。
package com.example.zhengdao.baopu.calibration

import com.example.zhengdao.baopu.state.cardsheet.CardSheetLoad
import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.form.FormFixtures
import com.example.zhengdao.baopu.state.workscope.IndexEntry
import com.example.zhengdao.baopu.state.workscope.WorkScopeIndex
import com.example.zhengdao.baopu.state.workscope.WorkScopePaths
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

class CardFeedTest {

    companion object {
        private val ws = File(System.getProperty("java.io.tmpdir"), "zd1200-card-feed")
        private val facts = File(ws, "docs/facts")

        @JvmStatic
        @BeforeClass
        fun sandbox() {
            facts.mkdirs()
            val real = File(FormFixtures.repoRoot(), "docs/facts")
            real.listFiles()?.filter { it.extension == "json" }?.forEach { src ->
                File(facts, src.name).let { dst ->
                    if (!dst.isFile || dst.length() != src.length()) src.copyTo(dst, overwrite = true)
                }
            }
            assertTrue("沙箱必须拿到 660 口径表", facts.listFiles()!!.isNotEmpty())
        }
    }

    @Before
    fun setUp() {
        CalibrationAssembly.resetForTest()
        CalibrationAssembly.wire({ ws }, { ledger() })
        File(ws, WorkScopePaths.WORK_ROOT).deleteRecursively()
        File(ws, "抱朴记忆/校准").deleteRecursively()
    }

    @After
    fun tearDown() = CalibrationAssembly.resetForTest()

    private fun ledger(): File = File(ws, "ledger-card.jsonl")

    // ── R11：三态各有处理且可测 ───────────────────────────────────────────

    @Test
    fun R11_三态各有处理() {
        // Missing + 旧文件 ⇒ LEGACY，source 必须写着 legacy，660 状态照常装得上。
        legacyBody(170.0)
        val missing = CalibrationBodySource.feed(ws, "书A", "hero")
        assertEquals("卡不存在 ⇒ 回落 legacy", CalibrationBodySource.BodyOrigin.LEGACY, missing.origin)
        assertEquals("回落必须标 source=legacy", "legacy", missing.setting!!.source)
        assertNotNull("旧文件有分区色值 ⇒ 660 装得上", missing.state)

        // Loaded ⇒ 只用卡（旧文件里 170 不许冒充卡里的 181）。
        writeCard("书A", "hero", 181.0)
        writeIndex("书A", "hero")
        val loaded = CalibrationBodySource.feed(ws, "书A", "hero")
        assertEquals("卡在 ⇒ 用卡", CalibrationBodySource.BodyOrigin.CARD, loaded.origin)
        assertEquals("读数取自卡", 181.0, loaded.setting!!.spec.heightCm, 0.0001)
        assertTrue("卡来源须可辨：${loaded.setting!!.source}", loaded.setting!!.source.startsWith("card"))

        // Invalid ⇒ 不回退，code 原样带出。
        writeCardText("书A", "hero", "{ 半个卡")
        val invalid = CalibrationBodySource.feed(ws, "书A", "hero")
        assertEquals("坏卡 ⇒ Invalid", CalibrationBodySource.BodyOrigin.CARD_INVALID, invalid.origin)
        assertTrue("坏卡 code 必须带出：${invalid.codes}", invalid.codes.contains(CardSheetLoad.CODE_BAD_JSON))
        assertNull("坏卡不许回退旧文件", invalid.setting)
    }

    // ── R12：无静默回落 ───────────────────────────────────────────────────

    @Test
    fun R12_无静默回落() {
        // 卡没有、旧文件也没有 ⇒ NONE，不许凭空造。
        val none = CalibrationBodySource.feed(ws, "书B", "hero")
        assertEquals(CalibrationBodySource.BodyOrigin.NONE, none.origin)
        assertNull(none.setting)

        // 卡没有、旧文件在 ⇒ 回落要显式标 legacy（不是默默读）。
        legacyBody(170.0)
        val fallback = CalibrationBodySource.feed(ws, "书A", "hero")
        assertEquals("legacy", fallback.setting!!.source)

        // 卡存在但身材没填 ⇒ CARD_INCOMPLETE，不许拿旧文件补。
        writeCardText("书A", "hero", CardSheetTemplate.emptyCardJson("书A", "hero"))
        val incomplete = CalibrationBodySource.feed(ws, "书A", "hero")
        assertEquals(CalibrationBodySource.BodyOrigin.CARD_INCOMPLETE, incomplete.origin)
        assertNull("卡在但没填 ⇒ 不许回退", incomplete.setting)

        // 卡坏了 ⇒ 报 code，不回落。
        writeCardText("书A", "hero", "{ 半个卡")
        val invalid = CalibrationBodySource.feed(ws, "书A", "hero")
        assertFalse("坏卡不许变成 legacy", invalid.origin == CalibrationBodySource.BodyOrigin.LEGACY)
        assertTrue("坏卡必须有 code", invalid.codes.isNotEmpty())
    }

    // ── R13：不缓存（改文件后第二次读到新值）─────────────────────────────

    @Test
    fun R13_改卡后第二次读到新值() {
        writeCard("书A", "hero", 176.0)
        val first = CalibrationBodySource.feed(ws, "书A", "hero")
        assertEquals(176.0, first.setting!!.spec.heightCm, 0.0001)

        writeCard("书A", "hero", 181.0)
        val second = CalibrationBodySource.feed(ws, "书A", "hero")
        assertEquals("第二次必须读到新值，不许缓存放旧值", 181.0, second.setting!!.spec.heightCm, 0.0001)
    }

    // ── 夹具与工具 ────────────────────────────────────────────────────────

    private fun writeCard(work: String, roleId: String, height: Double) {
        val json = CardSheetTemplate.emptyCardJson(work, roleId)
            .replace(
                "\"body\": {\"state\": \"absent\"}",
                "\"body\": {\"state\": \"set\", \"heightCm\": \"$height\", \"weightKg\": \"70.5\", \"bodyFatPct\": \"25\"}",
            )
        writeCardText(work, roleId, json)
    }

    private fun writeCardText(work: String, roleId: String, text: String) {
        val file = File(ws, CardSheetTemplate.cardRelPath(work, roleId))
        file.parentFile.mkdirs()
        file.writeText(text)
    }

    private fun writeIndex(work: String, vararg roles: String) {
        val dir = File(ws, WorkScopePaths.workDir(work) + "/" + WorkScopePaths.ROLE_DIR)
        dir.mkdirs()
        val entries = roles.map { IndexEntry(it, WorkScopeIndex.sha256("card:$it")) }
        File(dir, WorkScopePaths.INDEX_NAME).writeText(WorkScopeIndex.render(work, entries))
    }

    private fun legacyBody(height: Double) {
        val dir = File(ws, "抱朴记忆/校准").also { it.mkdirs() }
        File(dir, "身体.json").writeText(body(height))
    }

    private fun body(height: Double): String = buildString {
        append("{\"heightCm\":$height,\"weightKg\":70.5,\"bodyFatPct\":25.0,\"muscleGrade\":3,")
        append("\"skin\":{\"zoneColors\":{")
        append(listOf(
            "radix", "shaft", "raphe", "glans", "corona", "sulcus", "frenulum",
            "meatus", "prepuce", "scrotum", "testis", "cord", "mons",
        ).joinToString(",") { "\"$it\":{\"hex\":\"#c89a7a\",\"source\":\"单测夹具\",\"asOf\":\"2026-12-07\"}" })
        append("}},\"source\":\"单测夹具\",\"asOf\":\"2026-12-07\"}")
    }
}
