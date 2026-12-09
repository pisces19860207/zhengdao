// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千二百六十二批 · 核对＋补缺：
//   ① 先核靶心（删 _index.json 后选中 ⇒ 读到角色）在 1249 现状下是否已到位；
//   ② 再核「缺卡退身体标 source=legacy」这一路是否已在 feed 层焊死；
//   ③ 逐条打印是哪一批（1167/1200/1207/1249）提供的，供报告区分「既有」与「本单补」。
// 全部真落盘现读，贴读数；不改任何生产代码。
package com.example.zhengdao.baopu.calibration

import com.example.zhengdao.baopu.BaopuRuntime
import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.form.FormFixtures
import com.example.zhengdao.baopu.state.workscope.WorkScopePaths
import com.example.zhengdao.baopu.state.workscope.WorkScopeStore
import java.io.File
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class WorkScopeReconcile1262Test {

    private lateinit var ws: File
    private lateinit var ledger: File

    @Before
    fun setUp() {
        CalibrationAssembly.resetForTest()
        BaopuRuntime.workScopeSlug = null
        ws = File(System.getProperty("java.io.tmpdir"), "zd1262-" + UUID.randomUUID().toString().replace("-", ""))
        val facts = File(ws, "docs/facts").also { it.mkdirs() }
        File(FormFixtures.repoRoot(), "docs/facts").listFiles()?.filter { it.extension == "json" }?.forEach { src ->
            src.copyTo(File(facts, src.name), overwrite = true)
        }
        ledger = File(ws, "ledger.jsonl")
        CalibrationAssembly.wire({ ws }, { ledger }, { BaopuRuntime.workScopeSlug })
    }

    @After
    fun tearDown() {
        CalibrationAssembly.resetForTest()
        BaopuRuntime.workScopeSlug = null
        ws.deleteRecursively()
    }

    /** 靶心核对：磁盘放 2 个角色 → 选中（1249 唯一写入点）→ 删索引 → 再选中 → 读名单。 */
    @Test
    fun `靶心_删索引后选中仍读到`() {
        writeBody("书A", "hero", 176.0)
        writeCard("书A", "heroine", 168.0)
        WorkScopeSelection.apply("书A", ws, null)
        val idx = File(ws, WorkScopePaths.indexRel("书A"))
        println("[1262·选中后] 索引存在=${idx.isFile}｜名单=${WorkScopeStore.roleIdsFromIndex(ws, "书A")}")
        assertTrue("1249 ensureIndex 须先建索引", idx.isFile)

        idx.delete()
        assertFalse("删索引须真的删掉", idx.isFile)
        println("[1262·删索引未选中] 名单=${WorkScopeStore.roleIdsFromIndex(ws, "书A")}")
        // 再选中：1249 apply(root≠null) → ensureIndex 重建。
        WorkScopeSelection.apply("书A", ws, null)
        val roles = WorkScopeStore.roleIdsFromIndex(ws, "书A")
        val feed = CalibrationAssembly.bodyFeedLine()
        println("[1262·删索引再选中] 索引存在=${idx.isFile}｜名单=$roles｜来源行=$feed")
        assertEquals("靶心：删索引再选中仍读到 2 个", listOf("hero", "heroine"), roles)
    }

    /** 缺卡退身体核对：只有身体文件（无卡）→ 选中 → 读数须标 source=legacy。 */
    @Test
    fun `补缺_只有身体文件标legacy`() {
        writeBody("书B", "hero", 179.0)
        WorkScopeSelection.apply("书B", ws, null)
        val roles = WorkScopeStore.roleIdsFromIndex(ws, "书B")
        val feed = CalibrationAssembly.bodyFeedLine()
        val inv = CalibrationAssembly.lines().invariant
        println("[1262·仅身体] 名单=$roles｜来源行=$feed｜不变量=$inv")
        assertEquals("只有身体文件的角色也在册", listOf("hero"), roles)
        assertTrue("缺卡须退回 legacy：$feed", feed.contains("来源=legacy"))
        assertTrue("legacy 身子仍出 179：$inv", inv.contains("179cm"))
    }

    // ── 夹具 ────────────────────────────────────────────────────────────

    private fun writeBody(slug: String, roleId: String, height: Double) {
        val dir = File(File(ws, WorkScopePaths.workDir(slug)), WorkScopePaths.ROLE_DIR + "/" + roleId).also { it.mkdirs() }
        File(dir, WorkScopePaths.BODY_NAME).writeText(body(height), Charsets.UTF_8)
    }

    private fun writeCard(slug: String, roleId: String, height: Double) {
        val rel = CardSheetTemplate.cardRelPath(slug, roleId)
        val file = File(ws, rel).also { it.parentFile.mkdirs() }
        val json = CardSheetTemplate.emptyCardJson(slug, roleId).replace(
            "\"body\": {\"state\": \"absent\"}",
            "\"body\": {\"state\": \"set\", \"heightCm\": $height, \"weightKg\": 70.5, \"bodyFatPct\": 25}",
        )
        file.writeText(json, Charsets.UTF_8)
    }

    private fun body(height: Double): String = buildString {
        append("{\"heightCm\":$height,\"weightKg\":70.5,\"bodyFatPct\":25.0,\"muscleGrade\":3,")
        append("\"skin\":{\"zoneColors\":{")
        append(listOf(
            "radix", "shaft", "raphe", "glans", "corona", "sulcus", "frenulum",
            "meatus", "prepuce", "scrotum", "testis", "cord", "mons",
        ).joinToString(",") { "\"$it\":{\"hex\":\"#c89a7a\",\"source\":\"1262 核对\",\"asOf\":\"2026-12-09\"}" })
        append("}},\"source\":\"1262 核对\",\"asOf\":\"2026-12-09\"}")
    }
}
