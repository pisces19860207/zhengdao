// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千二百二十五批 · A#2「装配层无插入点」的判据落点（R1–R6）＋ F1／F2 夹具。
//
// 三条纪律：
// ① 判据带负例——每个 gate 都喂一个坏例子证明它会红（只写正例＝恒真）。
// ② R1 是**源码**闸：盯的是 src/main 的装配缝有没有真的调用 NeedReading，
//    不是盯测试自己；否则「只有测试在调」的病根会原样复现。
// ③ R4／R5 是「未改」闸：1187 两态语义与 1218 越界处理只许原样，不许顺手放宽。
package com.example.zhengdao.baopu.calibration

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.need.HungerTier
import com.example.zhengdao.baopu.state.need.NeedGuard
import com.example.zhengdao.baopu.state.need.NeedInject
import com.example.zhengdao.baopu.state.need.NeedReading
import com.example.zhengdao.baopu.state.need.NeedSnapshot
import com.example.zhengdao.baopu.state.need.RecoverySpanTier
import com.example.zhengdao.baopu.state.need.ThermalResponse
import com.example.zhengdao.baopu.state.need.NeedVerdict
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NeedWiringAssertTest {

    private val physioPath = "app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationPhysiology.kt"
    private val needDir = "app/src/main/java/com/example/zhengdao/baopu/state/need/"

    @After
    fun tearDown() {
        CalibrationPhysiology.needProvider = null
        CalibrationPhysiology.sceneProvider = null
    }

    // ── R1：生产缝真有 NeedReading 消费者（file:行）────────────────────────

    /** 源码闸：装配缝必须同时出现 NeedInject.lines 与 NeedReading.Measured（剥注释后判）。 */
    private fun consumerProblems(code: String): List<String> {
        val out = ArrayList<String>(2)
        if (!code.contains("NeedInject" + ".lines")) out += "NEEDW-NO-CONSUMER"
        if (!code.contains("NeedReading" + ".Measured")) out += "NEEDW-NO-MEASURED"
        return out
    }

    @Test
    fun `R1_装配缝有NeedReading生产调用_带file行`() {
        val text = SrcRoots.find(physioPath).readText()
        val stripped = stripComments(text)
        val problems = consumerProblems(stripped)
        assertTrue("生产缝缺消费者：$problems", problems.isEmpty())
        // 在剥注释后的文本上数行，避免 KDoc 里提到 NeedInject.lines 把行号带偏。
        val lines = stripped.lines()
        val callLine = lines.indexOfFirst { it.contains("NeedInject" + ".lines(") } + 1
        val typeLine = lines.indexOfFirst { it.contains("NeedReading" + ".Measured") } + 1
        assertTrue("NeedInject.lines 的 file:行 定位失败", callLine > 0)
        assertTrue("NeedReading.Measured 的 file:行 定位失败", typeLine > 0)
        println("R1-FILELINE CalibrationPhysiology.kt:$callLine NeedInject.lines / :$typeLine NeedReading.Measured")
    }

    /** F1：装配层仍拿不到读数（缝里没有消费者）⇒ 必须红。 */
    @Test
    fun `F1_装配层仍拿不到读数则红`() {
        val noConsumer = """
            internal object CalibrationPhysiology {
                fun statusLine(): String = BodyReadback.statusLine()
            }
        """.trimIndent()
        val problems = consumerProblems(stripComments(noConsumer))
        assertEquals("F1 必须红：缺消费者却判过", listOf("NEEDW-NO-CONSUMER", "NEEDW-NO-MEASURED"), problems)
    }

    // ── R2：有读数才出行；Absent 不出行、不写「正常」─────────────────────────

    /** 注入槽闸：缺读数时槽里不许出现「正常」二字，也不许出现那一组看起来正常的档名。 */
    private fun slotProblems(slot: String): List<String> {
        val hits = ArrayList<String>(4)
        if (slot.contains("正常")) hits += "NEEDW-LITERAL-NORMAL"
        NeedGuard.normalLookingHits(slot).forEach { hits += "NEEDW-ABSENT-FILLED:$it" }
        return hits
    }

    @Test
    fun `R2_Measured三维有读数才出具体档`() {
        CalibrationPhysiology.needProvider = {
            NeedReading.Measured(HungerTier.HUNGRY, RecoverySpanTier.HALF_DAY, ThermalResponse.TREMBLE)
        }
        val slot = CalibrationPhysiology.needStatusSlot()
        assertEquals("饥歇寒:饿/半天/发抖", slot)
        assertTrue("具体档要能出行：$slot", slot.contains("饿/半天/发抖"))
        assertTrue("有读数时注入行恰好一条", NeedInject.lines(CalibrationPhysiology.needProvider!!()).size == 1)
    }

    @Test
    fun `R2_Absent不出行且只留位`() {
        CalibrationPhysiology.needProvider = { NeedReading.Absent("夹具：本轮无读数") }
        val reading = CalibrationPhysiology.needProvider!!()
        assertTrue("Absent 的注入行必须是空表", NeedInject.lines(reading).isEmpty())
        val slot = CalibrationPhysiology.needStatusSlot()
        assertEquals("饥歇寒:${com.example.zhengdao.baopu.state.readback.ReadbackLines.UNWIRED}", slot)
        assertTrue("缺读数槽不许带档名：$slot", slotProblems(slot).isEmpty())
    }

    @Test
    fun `R2_无provider也不出行`() {
        CalibrationPhysiology.needProvider = null
        assertEquals(
            "饥歇寒:${com.example.zhengdao.baopu.state.readback.ReadbackLines.UNWIRED}",
            CalibrationPhysiology.needStatusSlot(),
        )
    }

    /** F2：缺读数时 [状态] 写「正常」⇒ 必须红。 */
    @Test
    fun `F2_缺读数写正常则红`() {
        val bad = "饥歇寒:饱/一刻钟/打寒战"
        val problems = slotProblems(bad)
        assertTrue("F2 必须红：写了正常却判过", problems.isNotEmpty())
        assertTrue("F2 要点名三组正常档名", problems.count { it.startsWith("NEEDW-ABSENT-FILLED:") } == 3)
        assertTrue("F2 字面「正常」也要咬", slotProblems("饥歇寒:正常").contains("NEEDW-LITERAL-NORMAL"))
    }

    // ── R3：接前／接后注入原文（同一场景）──────────────────────────────────

    @Test
    fun `R3_接前接后原文对比`() {
        CalibrationPhysiology.needProvider = null
        val before = CalibrationPhysiology.statusLine()
        CalibrationPhysiology.needProvider = {
            NeedReading.Measured(HungerTier.VERY_HUNGRY, RecoverySpanTier.HALF_DAY, ThermalResponse.TREMBLE)
        }
        val after = CalibrationPhysiology.statusLine()
        assertNotEquals("接后必须逐字变", before, after)
        assertTrue("接前槽是未接入：$before", before.contains("饥歇寒:未接入"))
        assertTrue("接后槽是具体档：$after", after.contains("饥歇寒:很饿/半天/发抖"))
        assertTrue(
            "同一场景：其余四项一字未动",
            before.replace("饥歇寒:未接入", "§") == after.replace("饥歇寒:很饿/半天/发抖", "§"),
        )
        println("R3-BEFORE $before")
        println("R3-AFTER  $after")
    }

    // ── R4：1187 两态语义未改 ──────────────────────────────────────────────

    @Test
    fun `R4_1187两态语义未改`() {
        val text = stripComments(SrcRoots.find(needDir + "NeedSheet.kt").readText())
        listOf(
            "sealed interface NeedReading",
            "data class Absent",
            "data class Measured",
            "fun of(reading: NeedReading): NeedSnapshot?",
            "is NeedReading.Absent -> null",
        ).forEach { assertTrue("1187 语义丢了：$it", text.contains(it)) }
        assertNull("Absent 转换仍是 null", NeedSnapshot.of(NeedReading.Absent("夹具")))
        assertTrue("缺读数注入行仍空表", NeedInject.lines(NeedReading.Absent("夹具")).isEmpty())
        // 1187 R1：默认组合没回生产
        val prod = listOf("NeedGrades.kt", "NeedCatalog.kt", "NeedGuard.kt", "NeedSheet.kt")
            .joinToString("\n") { stripComments(SrcRoots.find(needDir + it).readText()) }
        assertTrue("CALM 默认组合不许回生产", NeedGuard.defaultComboProblems(prod).isEmpty())
    }

    // ── R5：1218 越界处理未改 ──────────────────────────────────────────────

    @Test
    fun `R5_1218越界处理未改`() {
        val grades = stripComments(SrcRoots.find(needDir + "NeedGrades.kt").readText())
        // clampProblems 干净时回一条 PASS(OK_NO_CLAMP)，不是空表——判「零红」而不是判「零条」。
        assertEquals(
            "三处 of() 仍精确匹配、零夹取",
            0,
            NeedGuard.clampProblems(grades).count { it.verdict == NeedVerdict.RED },
        )
        assertEquals("档序入参仍是 Number", 3, Regex("fun of\\(level: Number\\)").findAll(grades).count())
        val bad = NeedReading.fromLevels(150, 1, 2)
        assertTrue("150 越界仍走 Absent：$bad", bad is NeedReading.Absent)
        val ok = NeedReading.fromLevels(2, 1, 4)
        assertTrue("合法档序仍 Measured：$ok", ok is NeedReading.Measured)
    }

    // ── R6：硬规七（公开面零变化）─────────────────────────────────────────

    @Test
    fun `R6_新增声明全internal_公开面零变化`() {
        val text = SrcRoots.find(physioPath).readText()
        val decls = text.lines()
            .filter { it.isNotBlank() && !it.first().isWhitespace() }
            .filter { TOP_DECL.containsMatchIn(it) }
        assertTrue("本文件没有顶层声明？", decls.isNotEmpty())
        decls.forEach { assertTrue("新增了非 internal 顶层声明：$it", it.startsWith("internal ")) }
        // 消费者本身也是 internal 成员，不是公开面。
        assertTrue(
            "needStatusSlot 必须是 internal 成员",
            stripComments(text).contains("internal fun needStatusSlot()"),
        )
    }

    // ── 边界：注入协议与预算没抬 ───────────────────────────────────────────

    @Test
    fun `边界_三行协议与90字预算未抬`() {
        val rb = stripComments(SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/state/readback/ReadbackLines.kt").readText())
        assertTrue("每行上限仍是 90", rb.contains("MAX_LINE_CHARS = 90"))
        assertTrue("token 上限仍是 200", rb.contains("MAX_TOTAL_TOKENS = 200"))
        assertTrue("asContextNotes 仍是三行", rb.contains("listOf(invariant, status, vocab)"))
        CalibrationPhysiology.needProvider = {
            NeedReading.Measured(HungerTier.HUNGRY, RecoverySpanTier.HALF_DAY, ThermalResponse.TREMBLE)
        }
        assertTrue(
            "接后状态行仍 ≤90 字",
            CalibrationPhysiology.statusLine().length <= com.example.zhengdao.baopu.state.readback.ReadbackLines.MAX_LINE_CHARS,
        )
    }

    // ── helpers ────────────────────────────────────────────────────────────

    private fun stripComments(src: String): String {
        val out = StringBuilder(src.length)
        var i = 0
        while (i < src.length) {
            val two = if (i + 1 < src.length) src.substring(i, i + 2) else ""
            when {
                two == "//" -> i = skipLine(src, i, out)
                two == "/*" -> i = skipBlock(src, i, out)
                src[i] == '"' -> i = copyString(src, i, out)
                else -> { out.append(src[i]); i++ }
            }
        }
        return out.toString()
    }

    private fun skipLine(src: String, start: Int, out: StringBuilder): Int {
        var i = start + 2
        out.append("  ")
        while (i < src.length && src[i] != '\n') { out.append(' '); i++ }
        return i
    }

    private fun skipBlock(src: String, start: Int, out: StringBuilder): Int {
        var i = start + 2
        var depth = 1
        out.append("  ")
        while (i < src.length && depth > 0) {
            val two = if (i + 1 < src.length) src.substring(i, i + 2) else ""
            if (two == "/*") { depth++; out.append("  "); i += 2 }
            else if (two == "*/") { depth--; out.append("  "); i += 2 }
            else { if (src[i] != '\n') out.append(' ') else out.append('\n'); i++ }
        }
        return i
    }

    private fun copyString(src: String, start: Int, out: StringBuilder): Int {
        var i = start
        out.append(src[i]); i++
        while (i < src.length) {
            out.append(src[i])
            if (src[i] == '\\' && i + 1 < src.length) { out.append(src[i + 1]); i += 2; continue }
            if (src[i] == '"') { i++; break }
            i++
        }
        return i
    }

    companion object {
        private val TOP_DECL = Regex(
            "^(public |internal |private |protected )?(sealed )?" +
                "(enum class|object|data class|class|interface|fun|const val|val|var|typealias)\\b",
        )
    }
}
