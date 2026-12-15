// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百三十六批 · 卡格式迁移链的判据与夹具（R1–R7／F1–F4）。
// 每条判据都真跑；夹具用「改坏源码就必须红」证明判据不是恒真。
package com.example.zhengdao.baopu.state.cardsheet

import com.example.zhengdao.baopu.ReportFixtures

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class CardSheetMigrationTest {

    private val work = "作品甲"
    private val roleId = "沈砚"
    private val tempDirs = mutableListOf<File>()

    private fun newRoot(): File {
        val dir = Files.createTempDirectory("cardsheet-1336-").toFile()
        tempDirs += dir
        return dir
    }

    @After
    fun clean() {
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
    }

    private fun writeCard(root: File, text: String): File {
        val f = File(root, CardSheetTemplate.cardRelPath(work, roleId))
        f.parentFile.mkdirs()
        f.writeText(text)
        return f
    }

    /** v1 卡：1207 形状（没有 version；skinSurface 已填但还没有 zoneColors）。 */
    private fun v1Json(): String = CardSheetTemplate.emptyCardJson(work, roleId)
        .replace("  \"version\": 3,\n", "")
        .replace(
            "\"skinSurface\": {\"state\": \"absent\"}",
            "\"skinSurface\": {\"state\": \"set\", \"baseSkinTone\": \"白\"}",
        )

    private fun versioned(version: Any): String =
        CardSheetTemplate.emptyCardJson(work, roleId).replace("\"version\": 3", "\"version\": $version")

    // ── R1 版本字段＋当前版本常量 ────────────────────────────────────────

    @Test
    fun `R1 版本字段与当前版本常量在场`() {
        assertEquals("当前版本常量", 3, SHEET_FORMAT_VERSION)
        assertEquals("缺键按 v1 读", 1, SHEET_LEGACY_VERSION)
        val template = JSONObject(CardSheetTemplate.emptyCardJson(work, roleId))
        assertEquals("空模板须带 version", 3, template.getInt(SHEET_VERSION_KEY))
        assertTrue("卡头键须含 version", SHEET_VERSION_KEY in CardSheetChecks.HEADER_KEYS)
        assertEquals("1207 十类不许被本批改掉", 63, SheetFields.ALL.size)
        println("[读数] R1 version=$SHEET_FORMAT_VERSION ｜ 空模板 version=${template.getInt(SHEET_VERSION_KEY)} ｜ 字段 ${SheetFields.ALL.size}")
    }

    // ── R2 单步迁移纯函数（无 IO、不抛） ─────────────────────────────────

    @Test
    fun `R2 单步迁移不改输入且不抛`() {
        val v1 = JSONObject(v1Json())
        val before = v1.toString()
        val first = CardSheetMigration.stepV1ToV2(v1)
        val second = CardSheetMigration.stepV1ToV2(v1)
        assertTrue("第一步须成功：$first", first is SheetStepOutcome.Ok)
        assertTrue("第二步须成功：$second", second is SheetStepOutcome.Ok)
        assertEquals("输入 JSON 不许被单步改掉", before, v1.toString())
        assertEquals("同输入两次迁移逐字相同", (first as SheetStepOutcome.Ok).json.toString(), (second as SheetStepOutcome.Ok).json.toString())

        val broken = JSONObject().put("skinSurface", "不是对象").put("meta", "也不是对象")
        assertTrue("坏形状也不许抛，只留给读判据报红", CardSheetMigration.stepV1ToV2(broken) is SheetStepOutcome.Ok)
        assertTrue("空对象也可迁 v2→v3", CardSheetMigration.stepV2ToV3(JSONObject()) is SheetStepOutcome.Ok)
        println("[读数] R2 输入未变；坏形状=Ok（不抛）；两步同输入幂等")
    }

    @Test
    fun `F1 迁移步读盘必须被咬住`() {
        val source = migrationSource()
        val hits = IO_TOKENS.filter { source.contains(it) }
        assertTrue("迁移段不许出现 IO：$hits", hits.isEmpty())
        // 负例：同样的扫描器喂一段带 File(...).readText() 的代码必须抓到。
        val fake = "val x = File(\"a\").readText()"
        assertTrue("扫描器自身须能咬住读盘", IO_TOKENS.any { fake.contains(it) })
        println("[读数] F1 迁移段 IO 命中=$hits（空＝纯函数）")
    }

    // ── R3 链式驱动逐步走 ────────────────────────────────────────────────

    @Test
    fun `R3 链式驱动从 v1 跑满两步`() {
        val result = CardSheetMigration.migrate(JSONObject(v1Json()))
        assertTrue("v1 卡须迁移成功：$result", result is SheetMigration.Migrated)
        val migrated = result as SheetMigration.Migrated
        assertEquals("起点", 1, migrated.fromVersion)
        assertEquals("终点", SHEET_FORMAT_VERSION, migrated.toVersion)
        assertEquals("一步都不许少", listOf(STEP_V1_V2, STEP_V2_V3), migrated.steps.map { it.step })
        assertEquals("v1→v2 补空表（零默认色）", "{}（补空表，零默认色）", migrated.steps[0].after)
        assertEquals("v2→v3 版本从缺到 3", "缺", migrated.steps[1].before)
        assertEquals("v2→v3 版本到 3", "3", migrated.steps[1].after)
        assertEquals("最终 version", 3, migrated.json.getInt(SHEET_VERSION_KEY))
        assertEquals("线age 两步", listOf(STEP_V1_V2, STEP_V2_V3), CardSheetMigration.lineageOf(migrated.json))
        assertEquals("SET 类的 zoneColors 被补成空表", 0, migrated.json.getJSONObject("skinSurface").getJSONObject("zoneColors").length())
        migrated.steps.forEach { println("[读数] R3 " + it.line()) }
    }

    @Test
    fun `R3 当前版本不再迁移`() {
        val result = CardSheetMigration.migrate(JSONObject(CardSheetTemplate.emptyCardJson(work, roleId)))
        assertTrue("v3 卡须为 Current：$result", result is SheetMigration.Current)
        assertEquals("当前版本", 3, (result as SheetMigration.Current).version)
        println("[读数] R3 v3=Current，0 步")
    }

    // ── R4 读路径零写盘（只出预览） ──────────────────────────────────────

    @Test
    fun `R4 读旧卡只出预览不覆盖`() {
        val root = newRoot()
        val file = writeCard(root, v1Json())
        val beforeBytes = file.readBytes()
        val beforeMtime = file.lastModified()
        val beforeListing = root.walkTopDown().map { it.relativeTo(root).path }.toList().sorted()

        val result = CardSheetLoad.loadSheet(root, work, roleId)
        assertTrue("v1 卡须读到：$result", result is SheetLoadResult.Loaded)
        val loaded = result as SheetLoadResult.Loaded
        assertNotNull("必须带迁移预览", loaded.migration)
        assertEquals("预览起点", 1, loaded.migration!!.fromVersion)
        assertEquals("预览终点", 3, loaded.migration!!.toVersion)
        assertEquals("读进来的模型是当前版本", 3, loaded.sheet.version)
        assertTrue("预览文本须是 v3", loaded.migration!!.text.contains("\"version\": 3"))

        assertTrue("原文件字节一个都不许动", beforeBytes.contentEquals(file.readBytes()))
        assertEquals("mtime 不许动", beforeMtime, file.lastModified())
        assertEquals("目录项不许动", beforeListing, root.walkTopDown().map { it.relativeTo(root).path }.toList().sorted())
        println("[读数] R4 migration=${loaded.migration!!.fromVersion}→${loaded.migration!!.toVersion}｜文件字节未变｜mtime 未变")
    }

    @Test
    fun `F2 读卡时写回必须被咬住`() {
        val root = newRoot()
        val file = writeCard(root, v1Json())
        val before = file.readBytes()
        CardSheetLoad.loadSheet(root, work, roleId)
        assertTrue("读路径写回原文件必须让本条红", before.contentEquals(file.readBytes()))
        println("[读数] F2 读后字节=${if (before.contentEquals(file.readBytes())) "未变" else "已变"}")
    }

    // ── R5 未知版本明确拒绝 ──────────────────────────────────────────────

    @Test
    fun `R5 未来版本明确拒绝不硬解`() {
        val root = newRoot()
        writeCard(root, versioned(4))
        val result = CardSheetLoad.loadSheet(root, work, roleId)
        assertTrue("未来版本须 Invalid：$result", result is SheetLoadResult.Invalid)
        val invalid = result as SheetLoadResult.Invalid
        assertTrue(
            "须点名未来版本，实为 ${invalid.findings.map { it.code }}",
            invalid.findings.any { it.code == CardSheetMigration.CODE_FUTURE_VERSION },
        )
        println("[读数] R5 v4=${invalid.findings.map { it.code }}")
    }

    @Test
    fun `R5 非整数版本明确拒绝`() {
        listOf("\"3\"", "0", "true").forEach { bad ->
            val root = newRoot()
            writeCard(root, versioned(bad))
            val result = CardSheetLoad.loadSheet(root, work, roleId)
            assertTrue("版本 $bad 须 Invalid：$result", result is SheetLoadResult.Invalid)
            val invalid = result as SheetLoadResult.Invalid
            assertTrue(
                "版本 $bad 须点名未知版本，实为 ${invalid.findings.map { it.code }}",
                invalid.findings.any { it.code == CardSheetMigration.CODE_UNKNOWN_VERSION },
            )
            println("[读数] R5 version=$bad ⇒ ${invalid.findings.map { it.code }}")
        }
    }

    @Test
    fun `F3 未来版本却尽力解析必须被咬住`() {
        val root = newRoot()
        writeCard(root, versioned(4))
        val result = CardSheetLoad.loadSheet(root, work, roleId)
        assertFalse("未来版本不许被解析成 Loaded", result is SheetLoadResult.Loaded)
        println("[读数] F3 v4 结果=${result.javaClass.simpleName}")
    }

    // ── F4 跳过中间步必须被咬住 ──────────────────────────────────────────

    @Test
    fun `F4 跳过中间步必须被咬住`() {
        val result = CardSheetMigration.migrate(JSONObject(v1Json()))
        assertTrue("须迁移成功：$result", result is SheetMigration.Migrated)
        val migrated = result as SheetMigration.Migrated
        assertEquals("从 v1 起跑必须是两步", 2, migrated.steps.size)
        assertTrue(
            "第一步必须是 v1→v2，实为 ${migrated.steps.map { it.step }}",
            migrated.steps.first().step == STEP_V1_V2,
        )
        assertTrue(
            "跳过 v1→v2 会让 SET 类缺 zoneColors 空表",
            migrated.json.getJSONObject("skinSurface").has("zoneColors"),
        )
        println("[读数] F4 steps=${migrated.steps.map { it.step }}｜zoneColors=${migrated.json.getJSONObject("skinSurface").has("zoneColors")}")
    }

    // ── R6 硬规七：新文件顶层全 internal ─────────────────────────────────

    @Test
    fun `R6 迁移文件顶层全 internal`() {
        val text = migrationSource()
        val violations = publicTopLevelDecls(text)
        assertTrue("顶层不许非 internal 声明，实为 $violations", violations.isEmpty())
        assertEquals("cardsheet 源文件数（1336 仍 5：迁移并入 Types）", 5, cardsheetSourceFiles().size)
        println("[读数] R6 迁移段公开顶层=${violations.size}｜源文件=${cardsheetSourceFiles().size}")
    }

    @Test
    fun `R6 负例 public 声明必被咬住`() {
        val bad = "class Leaky {\n}\ninternal val ok = 1\n"
        assertEquals("负例须抓 1 条", 1, publicTopLevelDecls(bad).size)
    }

    // ── R7 报告首行 DONE ─────────────────────────────────────────────────

    @Test
    fun `R7 交付报告首行 DONE`() {
        // 2026-12-15（ci #2565~#2568 / emit #716~#719）：1336 报告已按归档规整移进 docs/批次报告/
        // 并改名为 `1336-卡格式迁移-交付-2026-12-13.md`；手写的旧路径候选跟不上，改用统一寻址助手。
        val report = ReportFixtures.reportFor("1336")?.let { File(repoRoot(), it) }
        assertNotNull("缺 1336 交付报告（ReportFixtures 五候选都没找着）", report)
        // 1340 收口：首行判定走同一条生产断言（只认 DONE 或 DONE 起头；DONE? 必红）。
        val first = ReportFixtures.assertDoneFirstLine(report!!)
        println("[读数] R7 报告=${report.path}｜首行=${first.take(12)}")
    }

    // ── 公共 ─────────────────────────────────────────────────────────────

    private val IO_TOKENS = listOf(
        "File(", "readText(", "readBytes(", "writeText(", "writeBytes(", "appendText(",
        "outputStream(", "inputStream(", "FileInputStream", "FileOutputStream",
        "java.io.", "java.nio.file.", "Files.", "RandomAccessFile",
    )

    private fun repoRoot(): File =
        if (File("app/src/main/java").isDirectory) File(".") else File("..")

    private fun cardsheetSourceFiles(): Map<String, String> =
        File(repoRoot(), "app/src/main/java/com/example/zhengdao/baopu/state/cardsheet")
            .walkTopDown()
            .filter { it.isFile && it.name.endsWith(".kt") }
            .associate { it.name to it.readText() }

    private fun migrationSource(): String =
        cardsheetSourceFiles().getValue("CardSheetTypes.kt")

    /** 与 1207 的源码闸同一口径：剥注释后只看顶格声明。 */
    private fun publicTopLevelDecls(text: String): List<String> {
        val decl = Regex(
            """^(public\s+)?(class|data class|enum class|sealed (class|interface)|interface|object|fun|const val|val|var)\b""",
        )
        return text.replace(Regex("""/\*[\s\S]*?\*/"""), "")
            .lines().mapIndexed { idx, raw -> idx + 1 to raw.substringBefore("//") }
            .filter { (_, line) ->
                line.isNotEmpty() && !line.first().isWhitespace() &&
                    !line.startsWith("internal ") && !line.startsWith("private ") &&
                    !line.startsWith("@") && decl.containsMatchIn(line)
            }.map { (n, line) -> "L$n:$line" }
    }
}
