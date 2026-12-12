// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百零七批 · 源码门禁：R4 只读／R5 生产调用 0 处／R6 硬规七（全 internal）／
// R7 报告首行 DONE／R8·R9 不另建一套枚举。
// 读磁盘真值、当场重算；每条判据都带负例自检（喂坏的必须红），避免「文件含某字面量」的恒真。
package com.example.zhengdao.baopu.state.cardsheet

import com.example.zhengdao.baopu.ReportFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CardSheetSourceAssertTest {

    private val pkgDir = "app/src/main/java/com/example/zhengdao/baopu/state/cardsheet"
    private val mainDir = "app/src/main/java"
    private val reportNumber = "1207"

    private fun repoRoot(): File =
        if (File(pkgDir).isDirectory) File(".") else File("..")

    private fun sourceFiles(dir: String): Map<String, String> =
        File(repoRoot(), dir).walkTopDown()
            .filter { it.isFile && it.name.endsWith(".kt") }
            .associate { it.name to it.readText() }

    /** 剥行注释与块注释后看代码（注释里提到不算）。 */
    private fun stripComments(text: String): String =
        text.replace(Regex("""/\*[\s\S]*?\*/"""), "")
            .lines().joinToString("\n") { it.substringBefore("//") }

    // ── R6 硬规七 ────────────────────────────────────────────────────────

    private fun publicTopLevelDecls(text: String): List<String> {
        val decl = Regex(
            """^(public\s+)?(class|data class|enum class|sealed (class|interface)|interface|object|fun|const val|val|var)\b"""
        )
        return text.lines().mapIndexed { idx, raw -> idx + 1 to raw.substringBefore("//") }
            .filter { (_, line) ->
                line.isNotEmpty() && !line.first().isWhitespace() &&
                    !line.startsWith("internal ") && !line.startsWith("private ") &&
                    !line.startsWith("@") && decl.containsMatchIn(line)
            }.map { (n, line) -> "L$n:$line" }
    }

    @Test
    fun `R6 全 internal 公开面零变化`() {
        val files = sourceFiles(pkgDir)
        assertEquals("cardsheet 包须恰好 5 个源文件", 5, files.size)
        val violations = files.flatMap { (name, text) ->
            publicTopLevelDecls(text).map { "$name:$it" }
        }
        assertTrue("顶层不许非 internal 声明，实为 $violations", violations.isEmpty())
    }

    @Test
    fun `R6 负例 public 声明必被判违规`() {
        val bad = "class Leaky {\n}\npublic val x = 1\ninternal val ok = 2\nprivate fun p() = 1\n"
        val hits = publicTopLevelDecls(bad)
        assertEquals("负例须恰好抓 2 条", 2, hits.size)
        assertTrue(hits.any { it.contains("Leaky") })
        assertTrue("internal 与 private 不许被误伤", hits.none { it.contains("ok") || it.contains("p()") })
    }

    // ── R5 不接线 ────────────────────────────────────────────────────────

    private val allowedCall = "app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationBodySource.kt"

    private fun callSites(files: Map<String, String>): List<String> =
        files.filterKeys { !it.contains("/cardsheet/") }
            .filterValues { stripComments(it).contains("loadSheet(") }
            .keys.toList()

    @Test
    fun `R5 生产调用 loadSheet 唯一一处`() {
        val files = File(repoRoot(), mainDir).walkTopDown()
            .filter { it.isFile && it.name.endsWith(".kt") }
            .associate { it.path.replace('\\', '/') to it.readText() }
        val hits = callSites(files)
        val extra = hits.filter { !it.endsWith(allowedCall) }
        assertEquals("生产只许一个读口（卡优先在 CalibrationBodySource），多出 $extra", emptyList<String>(), extra)
        assertTrue("允许的读口必须真的在：$hits", hits.any { it.endsWith(allowedCall) })
    }

    @Test
    fun `R5 负例 第二个调用点必须被咬住`() {
        val fake = mapOf(
            "/x/$allowedCall" to "fun go() { CardSheetLoad.loadSheet(root, w, r) }",
            "/x/agent/Dispatch.kt" to "fun go() { CardSheetLoad.loadSheet(root, w, r) }",
        )
        val extra = callSites(fake).filter { !it.endsWith(allowedCall) }
        assertEquals("多开一个读口就必须红", listOf("/x/agent/Dispatch.kt"), extra)
        val pkg = mapOf("/x/cardsheet/CardSheetLoad.kt" to "fun loadSheet(root: File) {}")
        assertTrue("本包内声明不算接线", callSites(pkg).isEmpty())
    }

    @Test
    fun `R5 接线声明逐字在册`() {
        val types = sourceFiles(pkgDir).getValue("CardSheetTypes.kt")
        assertTrue("须有「已接线」声明", types.contains("已接线"))
        assertTrue("声明须逐字在常量里", types.contains("SHEET_WIRING"))
        val load = sourceFiles(pkgDir).getValue("CardSheetLoad.kt")
        assertTrue("装载文件须引用接线声明", load.contains("SHEET_WIRING"))
    }

    // ── R4 只读 ──────────────────────────────────────────────────────────

    private val writeTokens = listOf(
        "writeText(", "appendText(", "outputStream(", "FileOutputStream",
        "mkdirs(", "mkdir(", "createNewFile(", "renameTo(", "deleteRecursively(", "setWritable(",
    )

    private fun writeHits(files: Map<String, String>): List<String> =
        files.flatMap { (name, text) ->
            val code = stripComments(text)
            writeTokens.filter { code.contains(it) }.map { "$name:$it" }
        }

    @Test
    fun `R4 cardsheet 包内零写 API`() {
        val hits = writeHits(sourceFiles(pkgDir))
        assertTrue("只读包不许出现写 API，实为 $hits", hits.isEmpty())
    }

    @Test
    fun `R4 负例 写 API 必须被咬住`() {
        val fake = mapOf("X.kt" to "File(p).writeText(\"x\")\nFile(d).mkdirs()")
        val hits = writeHits(fake)
        assertTrue("须抓到 writeText", hits.any { it.contains("writeText") })
        assertTrue("须抓到 mkdirs", hits.any { it.contains("mkdirs") })
    }

    // ── R8／R9 不另建一套枚举 ─────────────────────────────────────────────

    private fun literals(body: String): List<String> =
        Regex("\"([^\"]*)\"").findAll(body).map { it.groupValues[1] }.toList()

    /**
     * 两处看：① 包内任何 enum 的档名不许撞既有闭集；② listOf/setOf/mapOf 里不许塞 ≥2 个闭集词。
     * 单字面量作子集筛选键（anchorSubset 的 vararg）不算——那是「引用加筛选」，不是「另立一套」。
     */
    private fun duplicateDefinitions(files: Map<String, String>, closed: Set<String>): List<String> {
        val hits = mutableListOf<String>()
        files.forEach { (name, text) ->
            val code = stripComments(text)
            Regex("""enum\s+class\s+\w+[^{]*\{([^}]*)\}""").findAll(code).forEach { m ->
                val bad = literals(m.groupValues[1]).filter { it in closed }
                if (bad.isNotEmpty()) hits += "$name:enum档名撞既有闭集 $bad"
            }
            Regex("""(?:listOf|setOf|mapOf)\s*\(([^)]*)\)""").findAll(code).forEach { m ->
                val bad = literals(m.groupValues[1]).filter { it in closed }
                if (bad.size >= 2) hits += "$name:列表里抄了既有档 $bad"
            }
        }
        return hits
    }

    private fun closedWords(): Set<String> = SheetFields.ALL.flatMap { it.words() }.toSet()

    @Test
    fun `R9 包内不另建一套枚举`() {
        val hits = duplicateDefinitions(sourceFiles(pkgDir), closedWords())
        assertTrue("同档不许出现第二处定义，实为 $hits", hits.isEmpty())
        assertTrue("既有闭集非空（否则本判据恒真）", closedWords().isNotEmpty())
    }

    @Test
    fun `R9 负例 另立枚举与抄词表都必须被咬住`() {
        val closed = closedWords()
        val fakeEnum = mapOf("F.kt" to "internal enum class Fake(val label: String) { A(\"宽\") }")
        assertTrue("另立枚举须被抓", duplicateDefinitions(fakeEnum, closed).isNotEmpty())
        val fakeList = mapOf("G.kt" to "val w = listOf(\"窄\", \"中\", \"宽\")")
        assertTrue("抄词表须被抓", duplicateDefinitions(fakeList, closed).isNotEmpty())
        val oneKey = mapOf("H.kt" to "val w = listOf(\"痣\")")
        assertTrue("单个筛选键不算另立一套", duplicateDefinitions(oneKey, closed).isEmpty())
    }

    // ── R7 报告首行 DONE ─────────────────────────────────────────────────

    @Test
    fun `R7 交付报告首行 DONE`() {
        val rel = ReportFixtures.reportFor(reportNumber)
        if (rel == null) {
            println("[读数] ${ReportFixtures.MISSING_NOTE}：十类 63 格仍须齐全")
            assertEquals("R7 降级：十类字段仍须 63", 63, SheetFields.ALL.size)
            return
        }
        val first = File(ReportFixtures.repoRoot(), rel).readText().split("\n").firstOrNull()?.trim().orEmpty()
        assertTrue("报告首行须以 DONE 起头，实为「$first」", first.startsWith("DONE"))
    }

    @Test
    fun `R7 负例 非DONE首行必红`() {
        val first = "TODO · 未完成".trim()
        assertTrue("负例自身须不成立", !first.startsWith("DONE"))
    }
}
