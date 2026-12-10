// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千二百三十批 · need 真源接线判据（R1–R6）＋ F1／F2 夹具。
// 纪律：R1 是生产源码闸（不测测试自己）；每个判据都配坏例子；红要逐条点名。
package com.example.zhengdao.baopu.calibration

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.BaopuRuntime
import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.need.HungerTier
import com.example.zhengdao.baopu.state.need.NeedCardSource
import com.example.zhengdao.baopu.state.need.NeedGuard
import com.example.zhengdao.baopu.state.need.NeedInject
import com.example.zhengdao.baopu.state.need.NeedReading
import com.example.zhengdao.baopu.state.need.NeedSnapshot
import com.example.zhengdao.baopu.state.need.NeedVerdict
import com.example.zhengdao.baopu.state.need.RecoverySpanTier
import com.example.zhengdao.baopu.state.need.ThermalResponse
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class NeedSourceWiring1230Test {

    private val assemblyPath = "app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationAssembly.kt"
    private val physioPath = "app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationPhysiology.kt"
    private val sourcePath = "app/src/main/java/com/example/zhengdao/baopu/state/need/NeedCardSource.kt"
    private val sheetPath = "app/src/main/java/com/example/zhengdao/baopu/state/need/NeedSheet.kt"
    private val gradesPath = "app/src/main/java/com/example/zhengdao/baopu/state/need/NeedGrades.kt"

    private val work = "测试作品"
    private val role = "男主甲"
    private lateinit var ws: File
    private lateinit var ledger: File

    @Before
    fun setUp() {
        CalibrationAssembly.resetForTest()
        BaopuRuntime.currentRoleId = null
        ws = File(System.getProperty("java.io.tmpdir"), "zd1230-" + UUID.randomUUID().toString().replace("-", ""))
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

    /** 1255：作品与角色两根缝都接运行时变量（与生产 install 同形），不再靠角色索引兜底。 */
    private fun wireScope(slug: String?) {
        CalibrationAssembly.wire({ ws }, { ledger }, { slug }, { BaopuRuntime.currentRoleId })
    }

    /** 目录与索引名都取 1167 的路径层，测试不另造一套字符串。 */
    private fun roleDir(rid: String = role): File = File(ws, WorkScopePaths.roleDir(work, rid))

    private fun writeCard(rid: String = role) {
        val dir = roleDir(rid)
        dir.mkdirs()
        File(dir, CardSheetTemplate.CARD_NAME).writeText(CardSheetTemplate.emptyCardJson(work, rid))
    }

    private fun writeIndex(vararg roles: String) {
        val dir = File(ws, WorkScopePaths.workDir(work) + "/" + WorkScopePaths.ROLE_DIR)
        dir.mkdirs()
        val entries = roles.map { IndexEntry(it, WorkScopeIndex.sha256(it)) }
        File(dir, WorkScopePaths.INDEX_NAME).writeText(WorkScopeIndex.render(work, entries))
    }

    private fun writeReading(
        text: String = """{"work":"$work","roleId":"$role","hunger":2,"rest":1,"thermal":4,"source":"作者本轮设定","asOf":"2026-12-07"}""",
        rid: String = role,
    ) {
        val dir = roleDir(rid)
        dir.mkdirs()
        File(dir, NeedCardSource.READING_NAME).writeText(text)
    }

    // ── R1：install 路径真把 needProvider 赋成真源 ─────────────────────────

    /** 生产源码闸：install 必须经 wire，wire 必须把 needProvider 接到 NeedCardSource。 */
    private fun providerProblems(text: String): List<String> {
        val code = stripComments(text)
        val out = ArrayList<String>(2)
        if (!Regex("fun\\s+install\\s*\\(").containsMatchIn(code) ||
            !installBody(code).contains("wire(")
        ) out += "NEED1230-NO-INSTALL-WIRING"
        val assignment = Regex("CalibrationPhysiology\\.needProvider\\s*=\\s*\\{([^}]*)\\}").find(code)
        if (assignment == null) out += "NEED1230-PROVIDER-NULL"
        else if (!assignment.groupValues[1].contains("needReading")) out += "NEED1230-NO-REAL-SOURCE"
        return out
    }

    /** 只取 install 的花括号体，避免把别处的 wire 误认成 install 里的。 */
    private fun installBody(code: String): String {
        val at = code.indexOf("fun install(")
        if (at < 0) return ""
        val open = code.indexOf('{', at)
        var depth = 0
        for (i in open until code.length) {
            when (code[i]) {
                '{' -> depth++
                '}' -> if (--depth == 0) return code.substring(open, i)
            }
        }
        return ""
    }

    @Test
    fun `R1_install装的是真源闭包_带file行`() {
        val text = SrcRoots.find(assemblyPath).readText()
        assertTrue("生产装配路径没接真源：${providerProblems(text)}", providerProblems(text).isEmpty())
        val code = stripComments(text).lines()
        val installLine = code.indexOfFirst { it.contains("fun install(") } + 1
        val assignLine = code.indexOfFirst { it.contains("CalibrationPhysiology.needProvider =") } + 1
        val wireLine = if (installLine > 0) {
            code.drop(installLine).indexOfFirst { it.contains("wire(") } + installLine + 1
        } else 0
        assertTrue("file:行定位失败", installLine > 0 && wireLine > installLine && assignLine > 0)
        println("R1-FILELINE CalibrationAssembly.kt:$installLine install / :$wireLine wire / :$assignLine needProvider")
        assertNotNull("wire 之后 provider 不许仍为 null", CalibrationPhysiology.needProvider)
    }

    @Test
    fun `F1_provider仍是null则红_逐条点名`() {
        val bad = """
            internal object CalibrationAssembly {
                fun install(context: Context) { wire({ null }, { null }) }
                fun wire(a: () -> File?, b: () -> File?) {
                    CalibrationWiring.readbackProvider = { lines() }
                }
            }
        """.trimIndent()
        assertEquals(
            "F1 必须红且逐条点名",
            listOf("NEED1230-PROVIDER-NULL"),
            providerProblems(stripComments(bad)),
        )
        // 负例对照：真源码同一把尺必须绿，判据不是恒红。
        assertTrue(providerProblems(SrcRoots.find(assemblyPath).readText()).isEmpty())
    }

    // ── R2：缺读数仍 absent，不补默认 ──────────────────────────────────────

    /** 槽闸：缺读数时槽里不许出现「正常」，也不许出现那一组看起来正常的档名。 */
    private fun absentFillProblems(slot: String): List<String> {
        val out = ArrayList<String>(4)
        if (slot.contains("正常")) out += "NEED1230-LITERAL-NORMAL"
        NeedGuard.normalLookingHits(slot).forEach { out += "NEED1230-ABSENT-FILLED:$it" }
        return out
    }

    @Test
    fun `R2_缺读数仍Absent_状态行只留未接入`() {
        writeCard()
        writeIndex(role)
        val reading = CalibrationPhysiology.needProvider!!.invoke()
        assertTrue("无读数文件必须是 Absent：$reading", reading is NeedReading.Absent)
        assertTrue("Absent 注入行必须空表", NeedInject.lines(reading).isEmpty())
        val slot = CalibrationPhysiology.needStatusSlot()
        assertEquals("饥歇寒:${ReadbackLines.UNWIRED}", slot)
        assertTrue("缺读数槽不许带档名：$slot", absentFillProblems(slot).isEmpty())
        assertTrue("缺读数整行也不许带档名", NeedGuard.absentProblems(NeedInject.lines(reading)).none { it.verdict == NeedVerdict.RED })
    }

    @Test
    fun `F2_缺读数补饱则红_逐条点名`() {
        val bad = NeedReading.Measured(
            HungerTier.FULL, RecoverySpanTier.QUARTER, ThermalResponse.SHIVER,
        )
        val filled = NeedInject.lines(bad).single()
        val problems = absentFillProblems(filled)
        assertEquals(
            "F2 必须点名三个看起来正常的档名",
            listOf(
                "NEED1230-ABSENT-FILLED:饱",
                "NEED1230-ABSENT-FILLED:一刻钟",
                "NEED1230-ABSENT-FILLED:打寒战",
            ),
            problems,
        )
        assertTrue("字面「正常」也要咬", absentFillProblems(filled + "（正常）").contains("NEED1230-LITERAL-NORMAL"))
        // 负例对照：真的 Absent 不许被误咬。
        assertTrue(absentFillProblems("饥歇寒:${ReadbackLines.UNWIRED}").isEmpty())
    }

    @Test
    fun `R2_坏读数全走Absent_零夹取`() {
        writeCard()
        listOf(
            "not json" to NeedCardSource.CODE_BAD_JSON,
            """{"work":"别的作品","roleId":"$role","hunger":2,"rest":1,"thermal":4,"source":"s","asOf":"a"}""" to NeedCardSource.CODE_CROSS_SCOPE,
            """{"work":"$work","roleId":"$role","hunger":2,"rest":1,"thermal":4,"source":"","asOf":"a"}""" to NeedCardSource.CODE_NO_PROVENANCE,
            """{"work":"$work","roleId":"$role","hunger":150,"rest":1,"thermal":4,"source":"s","asOf":"a"}""" to OUT_OF_RANGE_WHY,
            """{"work":"$work","roleId":"$role","hunger":2.0,"rest":1,"thermal":4,"source":"s","asOf":"a"}""" to OUT_OF_RANGE_WHY,
            """{"work":"$work","roleId":"$role","hunger":2,"rest":1,"source":"s","asOf":"a"}""" to OUT_OF_RANGE_WHY,
        ).forEach { (text, code) ->
            val reading = NeedCardSource.parse(text, work, role)
            assertTrue("坏读数必须 Absent：$text ⇒ $reading", reading is NeedReading.Absent)
            assertTrue("红要挂在 $code 上：${(reading as NeedReading.Absent).why}", reading.why.startsWith(code))
        }
    }

    private val OUT_OF_RANGE_WHY: String = "档位对不上档序"

    @Test
    fun `R2_三维齐才Measured_出口仍是一行档位`() {
        writeCard()
        writeIndex(role)
        writeReading()
        // 1255：取数只认显式当前角色；本单仍验三维解析，不再借索引单角色兜底。
        WorkScopeSelection.applyRole(role, null)
        val reading = CalibrationPhysiology.needProvider!!.invoke()
        assertTrue("三维齐必须是 Measured：$reading", reading is NeedReading.Measured)
        val measured = reading as NeedReading.Measured
        assertEquals("很饿", measured.hunger.label)
        assertEquals("半天", measured.rest.label)
        assertEquals("不抖了", measured.thermal.label)
        val lines = NeedInject.lines(reading)
        assertEquals(1, lines.size)
        assertTrue("出口走 1187 唯一出口：$lines", lines.single().contains("饿档=很饿"))
        assertTrue("危险档仍带标注", lines.single().contains("不抖了"))
        assertNotNull("探针：出口能转成 NeedSnapshot", NeedSnapshot.of(reading))
    }

    @Test
    fun `R2_无作用域或多角色都不替别人认领`() {
        writeCard()
        writeIndex(role, "男主乙")
        assertTrue("多角色不许挑一个", CalibrationPhysiology.needProvider!!.invoke() is NeedReading.Absent)
        wireScope(null)
        writeCard()
        assertTrue("无作用域不许跨书取", CalibrationPhysiology.needProvider!!.invoke() is NeedReading.Absent)
    }

    @Test
    fun `R2_卡缺失或缺出处都Absent`() {
        writeIndex(role)
        writeReading()
        // 1255：显式选中角色后，才验「缺卡 / 缺出处」的 Absent 理由。
        WorkScopeSelection.applyRole(role, null)
        val noCard = CalibrationPhysiology.needProvider!!.invoke() as NeedReading.Absent
        assertTrue(noCard.why.startsWith(NeedCardSource.CODE_CARD_MISSING))
        writeCard()
        writeReading("""{"work":"$work","roleId":"$role","hunger":2,"rest":1,"thermal":4,"asOf":"2026-12-07"}""")
        val noSource = CalibrationPhysiology.needProvider!!.invoke() as NeedReading.Absent
        assertTrue(noSource.why.startsWith(NeedCardSource.CODE_NO_PROVENANCE))
    }

    // ── R3：接前／接后注入原文 ─────────────────────────────────────────────

    @Test
    fun `R3_接前接后只有饥歇寒槽逐字变化`() {
        writeCard()
        writeIndex(role)
        // 1255：显式选中角色；接前（无读数）与接后（有读数）的差仍只应在饥歇寒槽。
        WorkScopeSelection.applyRole(role, null)
        val before = CalibrationPhysiology.statusLine()
        writeReading()
        val after = CalibrationPhysiology.statusLine()
        assertNotEquals("接后必须逐字变", before, after)
        assertTrue("接前未接入：$before", before.contains("饥歇寒:${ReadbackLines.UNWIRED}"))
        assertTrue("接后具体三维：$after", after.contains("饥歇寒:很饿/半天/不抖了"))
        assertEquals(
            "同一场景：除槽以外逐字节相同",
            before.replace("饥歇寒:${ReadbackLines.UNWIRED}", "§"),
            after.replace("饥歇寒:很饿/半天/不抖了", "§"),
        )
        assertTrue("接后仍守 90 字", after.length <= ReadbackLines.MAX_LINE_CHARS)
        println("R3-BEFORE $before")
        println("R3-AFTER  $after")
    }

    // ── R4／R5／R6：语义未改、机制未加、公开面未变 ─────────────────────────

    @Test
    fun `R4_1187两态与1218越界处理未改`() {
        val sheet = stripComments(SrcRoots.find(sheetPath).readText())
        val grades = stripComments(SrcRoots.find(gradesPath).readText())
        listOf(
            "sealed interface NeedReading", "data class Absent", "data class Measured",
            "fun of(reading: NeedReading): NeedSnapshot?", "is NeedReading.Absent -> null",
        ).forEach { assertTrue("1187 语义丢了：$it", sheet.contains(it)) }
        assertEquals(3, Regex("fun of\\(level: Number\\)").findAll(grades).count())
        assertTrue("越界仍 Absent", NeedReading.fromLevels(150, 1, 2) is NeedReading.Absent)
        assertTrue("合法档序仍 Measured", NeedReading.fromLevels(2, 1, 4) is NeedReading.Measured)
        assertFalse("档位层零夹取", NeedGuard.clampProblems(grades).any { it.verdict == NeedVerdict.RED })
    }

    @Test
    fun `R5_只复用现有缝_没新增provider机制`() {
        val physio = stripComments(SrcRoots.find(physioPath).readText())
        val assembly = stripComments(SrcRoots.find(assemblyPath).readText())
        assertTrue("插口仍在 CalibrationPhysiology", physio.contains("var needProvider: (() -> NeedReading)? = null"))
        assertEquals("只有原有那一个 needProvider 字段", 1, Regex("var\\s+\\w*[Nn]eed\\w*Provider\\s*:").findAll(physio).count())
        assertFalse("装配层不许另建 provider 字段", Regex("var\\s+\\w*[Nn]eed\\w*Provider\\s*:").containsMatchIn(assembly))
        assertTrue("装配层只赋值既有缝", assembly.contains("CalibrationPhysiology.needProvider ="))
    }

    @Test
    fun `R6_新声明全internal_公开面零变化`() {
        listOf(assemblyPath, sourcePath).forEach { path ->
            val tops = SrcRoots.find(path).readText().lines()
                .filter { it.isNotBlank() && !it.first().isWhitespace() }
                .filter { TOP_DECL.containsMatchIn(it) }
            assertTrue("$path 没有顶层声明？", tops.isNotEmpty())
            // 硬规七只管公开面：internal 与 private 都不进公开 API，裸声明才是新增 public。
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
