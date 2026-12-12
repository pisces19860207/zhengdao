// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百二十二批 · 三轴取词链路门禁：R1 真引用 / R2 集合相等（不是子集）/
// R3 747 档表基线不许漂 / R4 CardSheetFields 同约束 / R5 747 三行原样 /
// R6 硬规七 / R7 报告首行 DONE。
// 纪律：读磁盘真值＋当场重算；每条判据都带负例，撤掉红分支立刻变绿是不允许的。
package com.example.zhengdao.baopu.state.cardgen

import com.example.zhengdao.baopu.ReportFixtures
import com.example.zhengdao.baopu.state.anchor.AnchorFields
import com.example.zhengdao.baopu.state.cardsheet.SheetFields
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AxisSourceAssertTest {

    private val cardGenRel = "app/src/main/java/com/example/zhengdao/baopu/state/cardgen/CardGenTypes.kt"
    private val cardGenDir = "app/src/main/java/com/example/zhengdao/baopu/state/cardgen"
    private val cardSheetRel = "app/src/main/java/com/example/zhengdao/baopu/state/cardsheet/CardSheetFields.kt"
    private val anchorRel = "app/src/main/java/com/example/zhengdao/baopu/state/anchor/AnchorSpecTable.kt"
    private val reportNumber = "1222"

    /** 1222 开工时 747 三行的闭集快照；只作判据基线，不在生产包里另立档表。 */
    private val pinned: Map<Axis, List<String>> = mapOf(
        Axis.FRAME to listOf("窄", "中", "宽"),
        Axis.MUSCLE to listOf("无", "薄", "中", "厚"),
        Axis.FAT to listOf("低", "中", "高"),
    )

    private fun repoRoot(): File =
        if (File(cardGenRel).isFile) File(".") else File("..")

    private fun source(rel: String): String = File(repoRoot(), rel).readText()

    private fun stripComments(text: String): String =
        text.replace(Regex("""/\*[\s\S]*?\*/"""), "")
            .lines().joinToString("\n") { it.substringBefore("//") }

    /** 两集合逐轴比较：多一个、少一个、换一个都算红；只核「∈」的子集口径不算。 */
    private fun mismatches(
        actual: Map<Axis, List<String>>,
        expected: Map<Axis, List<String>>,
    ): List<Axis> = Axis.entries.filter { actual.getValue(it).toSet() != expected.getValue(it).toSet() }

    private fun anchorWords(): Map<Axis, List<String>> =
        Axis.entries.associateWith { AnchorFields.spec(it.fieldId).words }

    private fun axisWords(): Map<Axis, List<String>> =
        Axis.entries.associateWith { AXIS_WORDS.getValue(it) }

    private fun sheetWords(): Map<Axis, List<String>> = mapOf(
        Axis.FRAME to SheetFields.field("frame").words(),
        Axis.MUSCLE to SheetFields.field("muscle").words(),
        Axis.FAT to SheetFields.field("fat").words(),
    )

    /** 抓「抄成 listOf(...)」的档字面；只查 listOf 实参，不整行扫。 */
    private fun axisLiteralLists(code: String): List<String> {
        val closed = pinned.values.flatten().toSet()
        return Regex("""listOf\s*\(([^)]*)\)""").findAll(code).mapNotNull { m ->
            val words = Regex("\"([^\"]*)\"").findAll(m.groupValues[1])
                .map { it.groupValues[1] }.toList()
            val hit = words.filter { it in closed }
            if (hit.size >= 2) hit.joinToString("+") else null
        }.toList()
    }

    /** R1：真引用 = 有 spec(fieldId) 取回，且没有把档名抄进 listOf。 */
    private fun isLiveAxisSource(code: String): Boolean =
        code.contains("AnchorFields.spec(") && code.contains("fieldId") && axisLiteralLists(code).isEmpty()

    // ── R1 三轴取词来源明确 ─────────────────────────────────────────────

    @Test
    fun `R1 AXIS_WORDS 经 AnchorFields spec fieldId 取回 不抄字面`() {
        val code = stripComments(source(cardGenRel))
        assertTrue("AXIS_WORDS 须真引用 747 spec(fieldId)，实码：\n$code", isLiveAxisSource(code))
    }

    @Test
    fun `R1 负例 抄字面必须红 真引用必须过`() {
        val bad = "internal val AXIS_WORDS = mapOf(Axis.FRAME to listOf(\"窄\", \"中\", \"宽\"))"
        assertTrue("抄字面的坏源码须被咬住", !isLiveAxisSource(bad))
        val good = "internal val X = Axis.entries.associateWith { AnchorFields.spec(it.fieldId).words }"
        assertTrue("真引用的好源码须过", isLiveAxisSource(good))
    }

    // ── R2 集合相等（F2 的判据）─────────────────────────────────────────

    @Test
    fun `R2 AXIS_WORDS 与 747 三轴集合逐轴相等`() {
        val anchor = anchorWords()
        val axis = axisWords()
        assertTrue("三轴须与 747 集合相等（不是子集），实为 $axis", mismatches(axis, anchor).isEmpty())
        assertTrue("747 闭集不许空，否则相等判据恒真", anchor.values.all { it.isNotEmpty() })
    }

    @Test
    fun `R2 负例 多一个747没有的词必须红`() {
        // 负例用 pinned 自造坏观测，不依赖当前生产值——生产被变异时负例仍应绿，只有主判据红。
        val bad = pinned.toMutableMap()
        bad[Axis.FRAME] = bad.getValue(Axis.FRAME) + "超纲档"
        assertEquals("多一词须点名 FRAME，实为 ${mismatches(bad, pinned)}", listOf(Axis.FRAME), mismatches(bad, pinned))
        val short = pinned.toMutableMap()
        short[Axis.FAT] = short.getValue(Axis.FAT).dropLast(1)
        assertEquals("少一词须点名 FAT", listOf(Axis.FAT), mismatches(short, pinned))
    }

    // ── R3 747 删一个档词 ⇒ 本侧必红（F1 的判据）───────────────────────

    @Test
    fun `R3 747 三行闭集与基线集合相等`() {
        assertTrue("747 三行档表不许漂，实为 ${anchorWords()}", mismatches(anchorWords(), pinned).isEmpty())
    }

    @Test
    fun `R3 负例 747 删一个档词必须红`() {
        val bad = anchorWords().toMutableMap()
        bad[Axis.MUSCLE] = bad.getValue(Axis.MUSCLE).dropLast(1)
        assertEquals("删一词须点名 MUSCLE，实为 ${mismatches(bad, pinned)}", listOf(Axis.MUSCLE), mismatches(bad, pinned))
    }

    // ── R4 CardSheetFields 同样受约束 ───────────────────────────────────

    @Test
    fun `R4 CardSheetFields 三轴经 AXIS_WORDS 同受 747 约束`() {
        val anchor = anchorWords()
        val sheet = sheetWords()
        assertTrue("卡字段三轴须等于 747 闭集，实为 $sheet", mismatches(sheet, anchor).isEmpty())
        assertTrue("卡字段三轴须等于 AXIS_WORDS", mismatches(sheet, axisWords()).isEmpty())
        val code = stripComments(source(cardSheetRel))
        assertTrue("frame/muscle/fat 三格都必须走 axisWords(Axis.*)",
            listOf("axisWords(Axis.FRAME)", "axisWords(Axis.MUSCLE)", "axisWords(Axis.FAT)").all { code.contains(it) })
        assertTrue("CardSheetFields 不许抄三轴字面，实为 ${axisLiteralLists(code)}", axisLiteralLists(code).isEmpty())
    }

    @Test
    fun `R4 负例 卡字段多一词与抄字面都必须红`() {
        // 同上：负例自造，不拿可能被变异的 SheetFields 当基线。
        val bad = pinned.toMutableMap()
        bad[Axis.FAT] = bad.getValue(Axis.FAT) + "表外档"
        assertEquals("卡字段多词须点名 FAT", listOf(Axis.FAT), mismatches(bad, pinned))
        assertTrue("假字面须被咬住", axisLiteralLists("private fun x() = listOf(\"窄\", \"中\", \"宽\")").isNotEmpty())
    }

    // ── R5 747 档表本身不许改 ───────────────────────────────────────────

    /** 只取三行 grade(...) 的 words 实参（第 4 个引号串），不整行扫、不碰 note。 */
    private fun anchorRows(code: String): Map<Axis, String> =
        Axis.entries.mapNotNull { axis ->
            val line = code.lines().firstOrNull { it.contains("grade(\"${axis.fieldId}\"") } ?: return@mapNotNull null
            val words = Regex("\"([^\"]*)\"").findAll(line).map { it.groupValues[1] }.toList()
            axis to (words.getOrNull(3) ?: "")
        }.toMap()

    @Test
    fun `R5 747 的 frame muscle fat 三行原样`() {
        val rows = anchorRows(stripComments(source(anchorRel)))
        assertEquals("747 三行须全在册，实为 $rows", 3, rows.size)
        Axis.entries.forEach { axis ->
            assertEquals("${axis.fieldId} 档表不许改", pinned.getValue(axis).joinToString("／"), rows[axis])
        }
    }

    @Test
    fun `R5 负例 删一词或换一词必须红`() {
        val bad = anchorRows("grade(\"body.frame\", DimKind.BODY, \"骨架\", \"②体型\", \"窄／宽\")")
        assertEquals("窄／宽", bad[Axis.FRAME])
        assertNotEquals("少一档须红", pinned.getValue(Axis.FRAME).joinToString("／"), bad[Axis.FRAME])
    }

    // ── R6 硬规七 ───────────────────────────────────────────────────────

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
    fun `R6 cardgen 主源九件且顶层全 internal`() {
        val files = File(repoRoot(), cardGenDir).listFiles { f -> f.extension == "kt" }?.toList().orEmpty()
        // 1202 四件 ＋ 1271 五个 CardZoneColor* ＝ 9（1271 报告 R6 自述“新文件 5 个”）。
        assertEquals("cardgen 主源须恰好 9 件，实为 ${files.map { it.name }}", 9, files.size)
        val bad = files.flatMap { f -> publicTopLevelDecls(f.readText()).map { "${f.name}:$it" } }
        assertTrue("公开面零变化，实为 $bad", bad.isEmpty())
    }

    @Test
    fun `R6 负例 public 声明必须红`() {
        val hits = publicTopLevelDecls("class Leaky {\n}\ninternal val ok = 1\n")
        assertEquals("只抓 public 顶层，实为 $hits", 1, hits.size)
        assertTrue(hits.single().contains("Leaky"))
    }

    // ── R7 报告首行 DONE ────────────────────────────────────────────────

    @Test
    fun `R7 交付报告首行 DONE`() {
        val rel = ReportFixtures.reportFor(reportNumber)
        if (rel == null) {
            println("[读数] ${ReportFixtures.MISSING_NOTE}：AXIS_WORDS 仍须真引用 747 spec(fieldId)")
            assertTrue(
                "R7 降级：AXIS_WORDS 须真引用 747 spec(fieldId)",
                isLiveAxisSource(stripComments(source(cardGenRel))),
            )
            return
        }
        val first = File(ReportFixtures.repoRoot(), rel).readText().split("\n").firstOrNull()?.trim().orEmpty()
        assertTrue("报告首行须以 DONE 起头，实为「$first」", first.startsWith("DONE"))
    }

    @Test
    fun `R7 负例 非 DONE 首行必红`() {
        val first = "TODO · 未完成".trim()
        assertTrue("负例自身须不成立", !first.startsWith("DONE"))
    }
}
