package com.example.zhengdao.baopu.state.need

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第一千一百四十五批 · 源码形状闸（R1／R4 的机器落点）＋ 730／658 未动 canary。
 *
 * 三条纪律：
 * ① 判据带**负例**：解析器对坏例子必须喊，对好例子不喊（只写正例＝恒真）。
 * ② 撞名判在**声明**上，不判在注释上（本包注释里正常会提到 ThermalBand 作对照）。
 * ③ 730／658／impact 的档位行留一条 canary：谁动了，这里就红，逼着回头复核。
 */
class NeedSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/need/"
    private val files = listOf("NeedGrades.kt", "NeedCatalog.kt", "NeedGuard.kt", "NeedSheet.kt").map { dir + it }

    private fun code(): String = files.joinToString("\n") { stripComments(SrcRoots.find(it).readText()) }

    @Test
    fun `边界_四个生产文件全部存在`() {
        files.forEach { assertTrue(it, SrcRoots.find(it).exists()) }
    }

    @Test
    fun `边界_零IO零随机零时钟零装配零落库`() {
        val text = code()
        listOf(
            "Random", "currentTimeMillis", "nanoTime", "java.io", "readText", "getenv", "File(", "URL",
            "RunEngine", "Wiring", "Assembler", "ZhengdaoApp", "BaopuSql", "Context",
        ).forEach { assertFalse("纯函数层不得出现 $it", text.contains(it)) }
    }

    @Test
    fun `边界_顶层声明全internal_公开面零变化`() {
        files.forEach { path ->
            val text = SrcRoots.find(path).readText()
            val decls = text.lines()
                .filter { it.isNotBlank() && !it.first().isWhitespace() }
                .filter { DECL_LINE.containsMatchIn(it) }
            assertTrue(path + " 没有顶层声明？", decls.isNotEmpty())
            decls.forEach { assertTrue("$path 有非 internal 顶层声明：$it", it.startsWith("internal ")) }
        }
    }

    @Test
    fun `边界_不引730_658_impact_只许引805那把尺子`() {
        val imports = code().lineSequence().map { it.trim() }
            .filter { it.startsWith("import com.example.") }.toList()
        assertEquals(listOf("import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard"), imports)
        // 只借 805 的判词尺子，不引它们的类型、不复制它们的表。
        assertFalse(code().contains("state.thermo"))
        assertFalse(code().contains("state.physiology"))
        assertFalse(code().contains("state.impact"))
    }

    @Test
    fun `R4_真源码里没有与730_658同名的声明`() {
        val text = code()
        val declared = NeedGuard.declaredNames(text)
        assertEquals(emptyList<String>(), declared.filter { it in NeedCatalog.FOREIGN_NAMES })
        // 三个维度确实被声明出来了（不是只写在注释里）。
        NeedGuard.REQUIRED_DIMS.forEach { assertTrue("缺声明 " + it, it in declared) }
        // 名册本身是字符串字面量，允许出现名字；但「声明它」不许。
        assertFalse(text.contains("enum class ThermalBand"))
        assertFalse(text.contains("enum class Fatigue"))
    }

    @Test
    fun `R4_撞名只在声明上判_注释与字符串不算但声明算`() {
        // 负例：注释里提到 730 的 ThermalBand，剥完注释后不该算撞名。
        val commented = stripComments("// 730 的 ThermalBand 是局部温湿，与本单不同物\ninternal enum class HungerTier(val level: Int)")
        assertFalse("ThermalBand" in NeedGuard.declaredNames(commented))
        // 正例对照：同一个名字写成声明，必须被认出来（解析器不是恒空）。
        val declared = stripComments("internal enum class ThermalBand(val level: Int, val label: String)")
        assertTrue("ThermalBand" in NeedGuard.declaredNames(declared))
        // 字符串里出现名字也不算撞名（名册正是这么写的）。
        val inString = stripComments("val n = \"ThermalBand\"")
        assertEquals(emptyList<String>(), NeedGuard.declaredNames(inString).filter { it in NeedCatalog.FOREIGN_NAMES })
    }

    // ── 1187 · R1：生产源码零默认组合（夹具 F2）──────────────────────────────

    @Test
    fun `R1_真生产源码零默认组合`() {
        val findings = NeedGuard.defaultComboProblems(code())
        assertEquals(
            "生产源码里出现了默认组合：缺读数要走 absent",
            emptyList<String>(),
            findings.filter { it.verdict == NeedVerdict.RED }.map { it.code },
        )
    }

    @Test
    fun `R1_生产包里每个文件逐一零默认组合`() {
        // 逐个文件扫，不靠 code() 那四行清单：以后有人在本包加第五个文件，这条照样盯得住。
        val sources = productionSources()
        assertTrue("生产包一个文件都没扫到？", sources.size >= 4)
        sources.forEach { (name, text) ->
            val red = NeedGuard.defaultComboProblems(stripComments(text)).filter { it.verdict == NeedVerdict.RED }
            assertEquals(name + " 里有默认组合：" + red.map { it.why }, emptyList<String>(), red.map { it.code })
        }
    }

    @Test
    fun `F2_生产源码出现CALM即红`() {
        // 坏例子：把那个兜底值写回生产（哪怕只是留个名字）。
        val bad = "internal val CALM: NeedSnapshot? = NeedSnapshot(reading.hunger, reading.rest, reading.thermal)\n"
        val red = NeedGuard.defaultComboProblems(bad).filter { it.verdict == NeedVerdict.RED }
        assertEquals(1, red.size)
        assertEquals(NeedCodes.FIXTURE_IN_PROD, red.single().code)
        assertTrue(
            "红要挂在「生产源码里出现默认组合」这条码上，前缀逐字",
            red.single().why.startsWith("生产源码里出现默认组合「CALM」"),
        )
    }

    @Test
    fun `F2_改了名的兜底值也不许进生产`() {
        // FIXTURE_CALM 只许活在 src/test：同名标识符出现在生产源码里，一样是默认组合。
        val bad = "internal val FIXTURE_CALM: NeedSnapshot? = null\n"
        val red = NeedGuard.defaultComboProblems(bad).filter { it.verdict == NeedVerdict.RED }
        assertEquals(1, red.size)
        assertTrue(red.single().why.contains("FIXTURE_CALM"))
        // 引用点也算：装配层里写一句 NeedSnapshot.CALM 就够红。
        val ref = "val s = NeedSnapshot." + "CALM\n"
        assertEquals(1, NeedGuard.defaultComboProblems(ref).count { it.verdict == NeedVerdict.RED })
    }

    @Test
    fun `F2_按默认三值构造即红_多行也咬`() {
        val oneLine = "val s = NeedSnapshot(HungerTier.FULL, RecoverySpanTier.QUARTER, ThermalResponse.SHIVER)\n"
        val multi = """
            val s = NeedSnapshot(
                hunger = HungerTier.FULL,
                rest = RecoverySpanTier.QUARTER,
                thermal = ThermalResponse.SHIVER,
            )
        """.trimIndent()
        listOf(oneLine, multi).forEach { bad ->
            val red = NeedGuard.defaultComboProblems(bad).filter { it.verdict == NeedVerdict.RED }
            assertEquals("写法：" + bad.take(40), 1, red.size)
            assertTrue(red.single().why.startsWith("生产源码里按「饱＋一刻钟＋打寒战」构造了档位"))
        }
    }

    @Test
    fun `F2_负例_别的三值与单值构造都不红`() {
        val other = "val s = NeedSnapshot(HungerTier.STARVING, RecoverySpanTier.SEVERAL_DAYS, ThermalResponse.TREMBLE)\n"
        assertEquals(emptyList<NeedFinding>(), NeedGuard.defaultComboProblems(other))
        // 只给一维（另外两维来自读数）也必须放过：那正是 of() 的写法。
        val partial = "val s = NeedSnapshot(reading.hunger, reading.rest, reading.thermal)\n"
        assertEquals(emptyList<NeedFinding>(), NeedGuard.defaultComboProblems(partial))
        // 表里那几行 HungerTier.FULL / RecoverySpanTier.QUARTER 不在同一处构造里，不许误咬。
        assertEquals(emptyList<NeedFinding>(), NeedGuard.defaultComboProblems(NeedGuard.catalogText()))
    }

    @Test
    fun `1187_本包顶层声明全internal`() {
        // 「sealed interface」在旧 DECL_LINE 里匹配不上（那是个洞），这里按新正则重扫一遍。
        productionSources().forEach { (name, text) ->
            val tops = text.lines()
                .filter { it.isNotBlank() && !it.first().isWhitespace() }
                .filter { TOP_DECL.containsMatchIn(it) }
            assertTrue(name + " 没有顶层声明？", tops.isNotEmpty())
            tops.forEach { assertTrue("$name 有非 internal 顶层声明：$it", it.startsWith("internal ")) }
        }
    }

    /** 生产包（main 侧 need 目录）逐文件取正文；目录走查，新增文件自动纳入。 */
    private fun productionSources(): List<Pair<String, String>> = SrcRoots.find(dir).listFiles().orEmpty()
        .filter { it.isFile && it.name.endsWith(".kt") }
        .sortedBy { it.name }
        .map { it.name to it.readText() }

    // ── 1218 · R3：档位映射零夹取（源码断言）─────────────────────────────────

    @Test
    fun `R3_真生产源码零夹取`() {
        val red = NeedGuard.clampProblems(code()).filter { it.verdict == NeedVerdict.RED }
        assertEquals("档位映射里还有夹取：" + red.map { it.why }, emptyList<String>(), red.map { it.code })
    }

    @Test
    fun `R3_夹取判据喂坏例子必红`() {
        // 坏例子一：1145 的老写法（把入参拉回档序）。
        val clamped = "fun of(level: Int): HungerTier = " +
            "entries.first { it.level == level.coerceIn(0, COUNT - 1) }"
        val red = NeedGuard.clampProblems(clamped)
        assertEquals(1, red.size)
        assertEquals(NeedCodes.CLAMP_IN_GRADE, red.single().code)
        assertEquals(NeedVerdict.RED, red.single().verdict)
        assertTrue(
            "红要挂在「夹取或整数化」这条码上，前缀逐字",
            red.single().why.startsWith("档位映射出现夹取或整数化"),
        )
        assertTrue(red.single().why.contains("coerceIn"))
        // 坏例子二：把 NaN 洗成档序的整数化（同一族病，换了个写法）。
        val red2 = NeedGuard.clampProblems("fun of(level: Number): Int = level.toInt()")
        assertEquals(1, red2.size)
        assertTrue(red2.single().why.contains("toInt("))
        // 负例：本包现在的写法不许被误咬。
        val good = "fun of(level: Number): HungerTier? { val exact = level as? Int ?: return null }"
        assertEquals(NeedCodes.OK_NO_CLAMP, NeedGuard.clampProblems(good).single().code)
        assertEquals(NeedVerdict.PASS, NeedGuard.clampProblems(good).single().verdict)
    }

    @Test
    fun `canary_730与658与impact的档位行一字未动`() {
        val thermo = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/state/thermo/ThermoGrades.kt").readText()
        assertTrue(
            "730 的 ThermalBand 声明被改了：本单不许动 730",
            thermo.contains("internal enum class ThermalBand(val level: Int, val label: String) {"),
        )
        val physio = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/state/physiology/PhysioGrades.kt").readText()
        assertTrue(
            "658 的 Fatigue 档被改了：本单不许动 658",
            physio.contains("internal enum class Fatigue("),
        )
        val impact = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/state/impact/ImpactGrades.kt").readText()
        assertTrue(
            "impact 的 RecoveryTier 被改了：本单不许动它",
            impact.contains("internal enum class RecoveryTier(val level: Int, val label: String, val budgetRounds: Int) {"),
        )
    }

    @Test
    fun `边界_档位层没有浮点也没有字节级类型`() {
        val text = code()
        listOf("Double", "Float", "BigDecimal").forEach { assertFalse("档位层不得出现 " + it, text.contains(it)) }
    }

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
        /** 顶层声明首行：允许带可见性修饰符，断言时再逐行要求是 internal。 */
        private val DECL_LINE = Regex(
            "^(public |internal |private |protected )?" +
                "(enum class|object|data class|class|interface|fun|const val|val|var|typealias)\\b",
        )

        /** 1187 用：连 `sealed` 一起认（旧的 DECL_LINE 认不出 sealed interface／sealed class）。 */
        private val TOP_DECL = Regex(
            "^(public |internal |private |protected )?(sealed )?" +
                "(enum class|object|data class|class|interface|fun|const val|val|var|typealias)\\b",
        )
    }
}
