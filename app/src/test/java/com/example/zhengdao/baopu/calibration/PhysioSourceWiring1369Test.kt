// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百六十九批 · 生理真源接线判据（R1–R6）＋ F1／F2 负例夹具。
// 纪律：R1 是生产源码闸（不测测试自己）；每个判据都配坏例子；红要逐条点名。
package com.example.zhengdao.baopu.calibration

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.BaopuRuntime
import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.physiology.LightPhysiologySolver
import com.example.zhengdao.baopu.state.physiology.PhysioInputs
import com.example.zhengdao.baopu.state.readback.ReadbackLines
import com.example.zhengdao.baopu.state.workscope.IndexEntry
import com.example.zhengdao.baopu.state.workscope.WorkScopeIndex
import com.example.zhengdao.baopu.state.workscope.WorkScopePaths
import java.io.File
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PhysioSourceWiring1369Test {

    private val assemblyPath = "app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationAssembly.kt"
    private val physioPath = "app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationPhysiology.kt"
    private val sourcePath = "app/src/main/java/com/example/zhengdao/baopu/calibration/PhysioCardSource.kt"
    private val solverPath = "app/src/main/java/com/example/zhengdao/baopu/state/physiology/LightPhysiologySolver.kt"

    private val work = "测试作品"
    private val role = "男主甲"
    private lateinit var ws: File
    private lateinit var ledger: File

    @Before
    fun setUp() {
        CalibrationAssembly.resetForTest()
        BaopuRuntime.currentRoleId = null
        ws = File(System.getProperty("java.io.tmpdir"), "zd1369-${UUID.randomUUID()}")
        ws.mkdirs()
        ledger = File(ws, "ledger.jsonl")
        wireScope(work)
    }

    @After
    fun tearDown() {
        CalibrationAssembly.resetForTest()
        BaopuRuntime.currentRoleId = null
        ws.deleteRecursively()
    }

    private fun wireScope(slug: String?) {
        CalibrationAssembly.wire({ ws }, { ledger }, { slug }, { BaopuRuntime.currentRoleId })
    }

    private fun roleDir(rid: String = role): File = File(ws, WorkScopePaths.roleDir(work, rid))

    private fun writeCard(rid: String = role) {
        roleDir(rid).mkdirs()
        File(roleDir(rid), CardSheetTemplate.CARD_NAME).writeText(CardSheetTemplate.emptyCardJson(work, rid))
    }

    private fun writeIndex(vararg roles: String) {
        val dir = File(ws, WorkScopePaths.workDir(work) + "/" + WorkScopePaths.ROLE_DIR)
        dir.mkdirs()
        val entries = roles.map { IndexEntry(it, WorkScopeIndex.sha256(it)) }
        File(dir, WorkScopePaths.INDEX_NAME).writeText(WorkScopeIndex.render(work, entries))
    }

    private fun goodJson(): String = """
        {"work":"$work","roleId":"$role",
         "ambientTemp":1,"humidity":1,"activity":2,
         "duration":1,"emotion":0,"individual":1,
         "source":"作者本轮设定","asOf":"2026-12-17"}
    """.trimIndent()

    private fun writeReading(text: String = goodJson(), rid: String = role) {
        roleDir(rid).mkdirs()
        File(roleDir(rid), PhysioCardSource.READING_NAME).writeText(text)
    }

    // ── R1：生产源码闸（wire 必须接真源，不许仍留 null）──────────────────

    /** 源码闸：只认装配层 wire() 内的赋值，resetForTest 里的清空不算接上。 */
    private fun providerProblems(code: String): List<String> {
        val out = ArrayList<String>(3)
        val wire = functionBody(code, "fun wire")
        if (wire.isEmpty()) out += "PHYSIO1369-NO-WIRE"
        if (!Regex("CalibrationPhysiology\\.sceneProvider\\s*=\\s*\\{[^}]*\\}").containsMatchIn(wire)) {
            out += "PHYSIO1369-PROVIDER-NULL"
        }
        val fn = functionBody(code, "fun physioScene")
        if (!fn.contains("PhysioCardSource" + ".scene(")) out += "PHYSIO1369-NOT-REAL-SOURCE"
        return out
    }

    /**
     * 取函数体：先配平 `(`…`)`（跳字符串）越过参数表，再取 `{...}` 块或 `= ...` 表达式体。
     * head 不含 `(`——开括号必须计入配平，否则闭括号会把计数减到 -1，函数体永远取不到。
     * 不先越过参数表，`scope: () -> String? = { null }` 这类默认值 lambda 会被误当函数体。
     */
    private fun functionBody(code: String, head: String): String {
        val at = code.indexOf(head)
        if (at < 0) return ""
        var i = at + head.length
        while (i < code.length && code[i] != '(') i++
        if (i >= code.length) return ""
        var paren = 0
        var inStr = false
        // ① 越过参数表（从 '(' 起配平）
        while (i < code.length) {
            val ch = code[i]
            if (inStr) {
                if (ch == '\\') { i += 2; continue }
                if (ch == '"') inStr = false
            } else {
                when (ch) {
                    '"' -> inStr = true
                    '(' -> paren++
                    ')' -> { paren--; if (paren == 0) break }
                }
            }
            i++
        }
        if (i >= code.length || paren != 0) return ""
        // ② 块体 '{...}' 或表达式体 '= ...'
        val bodyAt = code.indexOfAny(charArrayOf('{', '='), i + 1)
        if (bodyAt < 0) return ""
        if (code[bodyAt] == '=') {
            val end = code.indexOf("\n\n", bodyAt)
            return code.substring(at, if (end < 0) minOf(code.length, bodyAt + 400) else end)
        }
        var depth = 0
        inStr = false
        i = bodyAt
        while (i < code.length) {
            val ch = code[i]
            if (inStr) {
                if (ch == '\\') { i += 2; continue }
                if (ch == '"') inStr = false
            } else {
                when (ch) {
                    '"' -> inStr = true
                    '{' -> depth++
                    '}' -> { depth--; if (depth == 0) return code.substring(at, i + 1) }
                }
            }
            i++
        }
        return ""
    }

    @Test
    fun `R1_wire接的是真源闭包_带file行`() {
        val text = SrcRoots.find(assemblyPath).readText()
        assertTrue("生产装配路径没接真源：${providerProblems(text)}", providerProblems(text).isEmpty())
        val code = stripComments(text).lines()
        val wireLine = code.indexOfFirst { it.contains("fun wire(") } + 1
        val assignLine = code.indexOfFirst { it.contains("CalibrationPhysiology.sceneProvider = {") } + 1
        val fnLine = code.indexOfFirst { it.contains("fun physioScene(") } + 1
        val callLine = code.indexOfFirst { it.contains("PhysioCardSource.scene(") } + 1
        assertTrue("file:行定位失败", wireLine > 0 && assignLine > wireLine && fnLine > 0 && callLine > 0)
        println("R1-FILELINE CalibrationAssembly.kt:$wireLine wire / :$assignLine 赋值 / :$fnLine 取数口 / :$callLine 真源调用")
        assertNotNull("wire 之后 provider 不许仍为 null", CalibrationPhysiology.sceneProvider)
    }

    @Test
    fun `F1_provider仍null则红_逐条点名`() {
        val bad = """
            internal object CalibrationAssembly {
                fun wire() { CalibrationWiring.readbackProvider = { lines() } }
            }
        """.trimIndent()
        assertEquals(
            "F1 必须红且逐条点名",
            listOf("PHYSIO1369-PROVIDER-NULL", "PHYSIO1369-NOT-REAL-SOURCE"),
            providerProblems(bad),
        )
        assertTrue("负例对照：真源码同一把尺必须绿", providerProblems(SrcRoots.find(assemblyPath).readText()).isEmpty())
    }

    // ── R2：缺/坏读数保持 absent，不补合成基线 ───────────────────────────

    /** 合成基线解出的三条档名：仅用于负例，生产端永不引用。 */
    private fun baselineLabels(): List<String> {
        val s = LightPhysiologySolver.solve(PhysioInputs.BASELINE)
        return listOf(s.sweatLevel.grade.label, s.heartRateBand.grade.label, s.fatigue.grade.label)
    }

    /** 槽闸：absent 时状态行里不许冒出合成基线的那一组档名。 */
    private fun absentFillProblems(line: String): List<String> =
        baselineLabels().filter { line.contains(it) }.map { "PHYSIO1369-ABSENT-FILLED:$it" }

    @Test
    fun `R2_缺读数时三项仍留未接入_不补基线`() {
        writeCard()
        writeIndex(role)
        WorkScopeSelection.applyRole(role, null)
        assertNull("无读数文件必须是 null：${CalibrationPhysiology.sceneProvider?.invoke()}",
            CalibrationPhysiology.sceneProvider?.invoke())
        val line = CalibrationPhysiology.statusLine()
        listOf("出汗", "心率档", "疲劳").forEach { k ->
            assertTrue("$k 仍留位：$line", line.contains("$k:${ReadbackLines.UNWIRED}"))
        }
        assertTrue("缺读数不许带合成基线档名：$line", absentFillProblems(line).isEmpty())
        println("R2-ABSENT $line")
    }

    @Test
    fun `F2_拿合成基线填则红_逐条点名`() {
        CalibrationPhysiology.sceneProvider = { PhysioScene(PhysioInputs.BASELINE, "合成基线", "2026-12-17") }
        val filled = CalibrationPhysiology.statusLine()
        val caught = absentFillProblems(filled)
        assertEquals("F2 必须逐条咬住三条合成档名", 3, caught.size)
        assertTrue("咬的正是基线解出的档：$caught", caught.all { it.startsWith("PHYSIO1369-ABSENT-FILLED:") })
        // 负例对照：真的 absent 不许被误咬。
        CalibrationPhysiology.sceneProvider = null
        assertTrue("真的未接入不许被误咬", absentFillProblems(CalibrationPhysiology.statusLine()).isEmpty())
    }

    @Test
    fun `R2_坏读数全走null_零夹取`() {
        listOf(
            "not json" to PhysioCardSource.CODE_BAD_JSON,
            """{"work":"别的作品","roleId":"$role","ambientTemp":1,"humidity":1,"activity":2,"duration":1,"emotion":0,"individual":1,"source":"s","asOf":"a"}"""
                to PhysioCardSource.CODE_CROSS_SCOPE,
            goodJson().replace("\"source\":\"作者本轮设定\",", "\"source\":\"\",") to PhysioCardSource.CODE_NO_PROVENANCE,
            goodJson().replace("\"asOf\":\"2026-12-17\"", "\"asOf\":\"\"") to PhysioCardSource.CODE_NO_PROVENANCE,
            goodJson().replace("\"ambientTemp\":1", "\"ambientTemp\":150") to PhysioCardSource.CODE_BAD_GRADE,
            goodJson().replace("\"ambientTemp\":1", "\"ambientTemp\":1.0") to PhysioCardSource.CODE_BAD_GRADE,
            goodJson().replace("\"activity\":2,", "\"activity\":\"2\",") to PhysioCardSource.CODE_BAD_GRADE,
            goodJson().replace(",\"individual\":1", "") to PhysioCardSource.CODE_BAD_GRADE,
        ).forEach { (text, code) ->
            assertNull("坏读数必须 null：$text", PhysioCardSource.parse(text, work, role))
            assertEquals("红要挂在 $code 上：$text", code, PhysioCardSource.code(text, work, role))
        }
        // 负例对照：好读数同一把尺必须绿，判据不是恒红。
        assertNotNull(PhysioCardSource.parse(goodJson(), work, role))
        assertEquals("", PhysioCardSource.code(goodJson(), work, role))
    }

    @Test
    fun `R2_缺卡缺档无作用域都不出档`() {
        writeIndex(role)
        writeReading() // 有读数但没卡
        WorkScopeSelection.applyRole(role, null)
        assertNull("无卡不许替人出档", CalibrationPhysiology.sceneProvider!!.invoke())
        writeCard()
        assertNotNull("有卡有读数才出档", CalibrationPhysiology.sceneProvider!!.invoke())
        wireScope(null)
        assertNull("无作用域不许出档", CalibrationPhysiology.sceneProvider!!.invoke())
    }

    @Test
    fun `R2_六档齐才出场景_档名取658自己`() {
        writeCard()
        writeIndex(role)
        writeReading()
        WorkScopeSelection.applyRole(role, null)
        val scene = CalibrationPhysiology.sceneProvider!!.invoke()
        assertNotNull("六档齐必须出场景：$scene", scene)
        assertEquals("作者本轮设定", scene!!.source)
        assertEquals("2026-12-17", scene.asOf)
        val solved = LightPhysiologySolver.solve(scene.inputs)
        val line = CalibrationPhysiology.statusLine()
        assertTrue("出汗档来自 658：$line", line.contains("出汗:${solved.sweatLevel.grade.label}"))
        assertTrue("心率档来自 658：$line", line.contains("心率档:${solved.heartRateBand.grade.label}"))
        assertTrue("疲劳档来自 658：$line", line.contains("疲劳:${solved.fatigue.grade.label}"))
    }

    // ── R3：接前／接后状态行逐字对照 ──────────────────────────────────────

    @Test
    fun `R3_接前接后只有三项档位逐字变化`() {
        writeCard()
        writeIndex(role)
        WorkScopeSelection.applyRole(role, null)
        val before = CalibrationPhysiology.statusLine()
        writeReading()
        val after = CalibrationPhysiology.statusLine()
        assertNotEquals("接后必须逐字变", before, after)
        listOf("出汗", "心率档", "疲劳").forEach { k ->
            assertTrue("接前未接入：$before", before.contains("$k:${ReadbackLines.UNWIRED}"))
            assertFalse("接后不许仍留位：$after", after.contains("$k:${ReadbackLines.UNWIRED}"))
        }
        val solved = LightPhysiologySolver.solve(PhysioCardSource.parse(goodJson(), work, role)!!.inputs)
        // 归一必须保留「标签:」——只把值换回未接入，否则标签也被抹掉，差异被放大。
        val triples = listOf("出汗" to solved.sweatLevel.grade.label,
            "心率档" to solved.heartRateBand.grade.label, "疲劳" to solved.fatigue.grade.label)
        var afterNorm = after
        triples.forEach { (k, v) -> afterNorm = afterNorm.replace("$k:$v", "$k:${ReadbackLines.UNWIRED}") }
        assertEquals("同一场景：除三项档位外逐字节相同", before, afterNorm)
        assertTrue("接后仍守 90 字", after.length <= ReadbackLines.MAX_LINE_CHARS)
        println("R3-BEFORE $before")
        println("R3-AFTER  $after")
    }

    // ── R4／R5／R6：658 语义未改、机制未加、公开面未变 ─────────────────────

    @Test
    fun `R4_658求解器与状态行逻辑一字未改`() {
        val solver = stripComments(SrcRoots.find(solverPath).readText())
        val physio = stripComments(SrcRoots.find(physioPath).readText())
        val assembly = stripComments(SrcRoots.find(assemblyPath).readText())
        val source = stripComments(SrcRoots.find(sourcePath).readText())
        listOf(
            "internal object LightPhysiologySolver", "fun solve(i: PhysioInputs)",
            "data class PhysioInputs(", "val BASELINE = PhysioInputs(",
            "enum class AmbientTempBand", "enum class HumidityBand", "enum class ActivityBand",
            "enum class DurationBand", "enum class EmotionBand", "enum class IndividualBand",
        ).forEach { assertTrue("658 语义丢了：$it", solver.contains(it)) }
        listOf(
            "LightPhysiologySolver.solve(scene.inputs)",
            "scene.source.isBlank()", "scene.asOf.isBlank()",
            "PhysiologyKey.SWEAT to PhysiologyReading(",
            "state.sweatLevel.grade.label",
        ).forEach { assertTrue("状态行取数逻辑丢了：$it", physio.contains(it)) }
        assertFalse("装配层不许引用合成基线", assembly.contains("BASELINE"))
        assertFalse("真源不许引用合成基线", source.contains("BASELINE"))
    }

    @Test
    fun `R5_只复用既有缝_没新增provider机制`() {
        val physio = stripComments(SrcRoots.find(physioPath).readText())
        val assembly = stripComments(SrcRoots.find(assemblyPath).readText())
        assertTrue("插口仍在 CalibrationPhysiology", physio.contains("var sceneProvider: (() -> PhysioScene?)? = null"))
        assertEquals("只有原有那一个 sceneProvider 字段", 1,
            Regex("var\\s+[Ss]cene\\w*Provider\\s*:").findAll(physio).count())
        assertFalse("装配层不许另建 sceneProvider 字段",
            Regex("var\\s+[Ss]cene\\w*Provider\\s*:").containsMatchIn(assembly))
        assertTrue("装配层只赋值既有缝", assembly.contains("CalibrationPhysiology.sceneProvider = { physioScene() }"))
        assertTrue("PhysioScene 数据类未改", physio.contains("data class PhysioScene("))
    }

    @Test
    fun `R6_新声明全internal_公开面零变化`() {
        listOf(assemblyPath, sourcePath).forEach { path ->
            val tops = SrcRoots.find(path).readText().lines()
                .filter { it.isNotBlank() && !it.first().isWhitespace() }
                .filter { TOP_DECL.containsMatchIn(it) }
            assertTrue("$path 没有顶层声明？", tops.isNotEmpty())
            tops.forEach {
                assertTrue(
                    "$path 新增 public 顶层声明：$it",
                    it.startsWith("internal ") || it.startsWith("private "),
                )
            }
        }
    }

    private fun stripComments(src: String): String {
        val out = StringBuilder(src.length)
        var i = 0
        while (i < src.length) {
            val two = if (i + 1 < src.length) src.substring(i, i + 2) else ""
            when {
                two == "//" -> { while (i < src.length && src[i] != '\n') { out.append(' '); i++ } }
                two == "/*" -> {
                    out.append("  "); i += 2
                    var depth = 1
                    while (i < src.length && depth > 0) {
                        val pair = if (i + 1 < src.length) src.substring(i, i + 2) else ""
                        if (pair == "/*") { depth++; out.append("  "); i += 2 }
                        else if (pair == "*/") { depth--; out.append("  "); i += 2 }
                        else { if (src[i] != '\n') out.append(' ') else out.append('\n'); i++ }
                    }
                }
                src[i] == '"' -> {
                    out.append(src[i]); i++
                    while (i < src.length) {
                        out.append(src[i])
                        if (src[i] == '\\' && i + 1 < src.length) { out.append(src[i + 1]); i += 2; continue }
                        val done = src[i] == '"'; i++
                        if (done) break
                    }
                }
                else -> { out.append(src[i]); i++ }
            }
        }
        return out.toString()
    }

    companion object {
        private val TOP_DECL = Regex(
            "^(public |internal |private |protected )?(sealed )?" +
                "(enum class|object|data class|class|interface|fun|const val|val|var|typealias)\\b",
        )
    }
}
