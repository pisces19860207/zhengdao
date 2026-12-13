// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第八百二十五批 · 源码门禁：只读本单六个生产文件，剥注释后扫 token。
// · 硬规七：顶层声明一律 internal（公开面零变化，不必登记）；
// · 边界：零跨包 import——748／731／670 的档表只被「指向」，一个字都没抄、也没引类型；
// · 零 IO／零时钟／零随机／零 android.*；
// · 计数锁：加一个文件／枚举／数据类／对象不改这里就红。
// 每道闸都配负例注入自检——不是「文件里含某个词」就过。
package com.example.zhengdao.baopu.state.carryover

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CarryoverSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/carryover/"
    private val files = listOf(
        "CarryoverGrades.kt", "CarryoverCatalog.kt", "CarryoverGuard.kt",
        "CarryoverLedger.kt", "CarryoverChecks.kt", "CarryoverSheet.kt",
    )

    private fun source(name: String): String = SrcRoots.find(dir + name).readText()

    /** Guard.kt 是唯一持有违禁词表之处，进扫描清单必然自咬（与 810/896 同口径）。 */
    private val scanned: List<String> = files.filter { it != "CarryoverGuard.kt" }

    private fun code(): String = scanned.joinToString("\n") { stripComments(source(it)) }

    /** 计数锁要数 Guard 的四条对象声明，所以这一份含它。 */
    private fun allCode(): String = files.joinToString("\n") { stripComments(source(it)) }

    /** 硬规七：顶层声明只许 internal／private。 */
    private val topDecl = Regex(
        "^(?:public\\s+|internal\\s+|private\\s+|protected\\s+)?" +
            "(?:(?:sealed|abstract|open|data|annotation|enum|value|inline|suspend|const|external|" +
            "operator|infix|tailrec|lateinit)\\s+)*(class|object|interface|fun|val|var)\\b",
    )

    private val ioTokens = listOf(
        "java.io", "java.nio", "InputStream", "OutputStream", "readText", "File(", "Files.",
        "Bitmap", "ImageDecoder", "Camera", "MediaStore", "ContentResolver", "openFile",
        "SharedPreferences", "Context", "Random", "currentTimeMillis", "nanoTime", "android.",
    )

    private val measureTokens = listOf("%", "％", "百分比", "百分之", "平方", "厘" + "米", "毫" + "米")

    /** 邻单口径各自在库里：本包只指向它们，不引类型、不抄档名。 */
    private val foreignTokens = listOf(
        "state.zone", "ZoneState", "state.track", "RelationTrack", "state.injury",
        "state.environment", "EnvironmentState", "state.garment", "state.hygiene", "state.wet",
    )

    /** Guard 的词表一个都不许漏到别的文件里。 */
    private val mechanismTokens = listOf(
        "按" + "默认", "补" + "默认", "照旧" + "填", "自然" + "恢复", "时间" + "久了",
    )

    private fun violations(text: String): List<String> {
        val hits = mutableListOf<String>()
        ioTokens.filterTo(hits) { it in text }
        measureTokens.filterTo(hits) { it in text }
        foreignTokens.filterTo(hits) { it in text }
        mechanismTokens.filterTo(hits) { it in text }
        return hits
    }

    @Test
    fun 硬规七_顶层声明一律internal() {
        val decls = topLevelDecls(code())
        assertTrue("一个顶层声明都没扫到：门禁自己瞎了", decls.size >= 14)
        decls.forEach { line ->
            assertTrue(
                "硬规七：顶层声明必须 internal 或 private，否则公开面会悄悄变：$line",
                line.startsWith("internal ") || line.startsWith("private "),
            )
        }
        assertFalse("不许出现 public 关键字", code().contains("public "))
    }

    @Test
    fun 边界_零跨包import() {
        val imports = scanned.flatMap { source(it).lines() }
            .map { it.trim() }
            .filter { it.startsWith("import com.example.") }
        assertTrue("本包不该需要任何跨包 import：$imports", imports.isEmpty())
        assertTrue("连 JDK 的 import 也不该有", scanned.flatMap { source(it).lines() }.none { it.trim().startsWith("import java") })
    }

    @Test
    fun 边界_只指向748_731_670而不抄它们() {
        val text = code()
        foreignTokens.forEach { tok ->
            assertFalse("邻单的口径在各自包里，本包不引类型、不抄第二份：$tok", text.contains(tok))
        }
        listOf("748", "731", "670/747", "657/730/783").forEach { batch ->
            assertTrue("十项必须指回各自的档表：$batch", text.contains(batch))
        }
    }

    @Test
    fun 零IO零时钟零随机零android() {
        val text = code()
        val hits = violations(text)
        assertTrue(hits.toString(), hits.isEmpty())
    }

    @Test
    fun 源码内无长度与百分比() {
        val text = code()
        listOf("c" + "m", "m" + "m").forEach { tok ->
            assertFalse("源码不得写长度单位", hasUnit(text, tok))
        }
        measureTokens.forEach { tok -> assertFalse("源码不得出现 $tok", tok in text) }
    }

    @Test
    fun DENY只许在判据里_别处一处都没有() {
        assertTrue(denyViolations().toString(), denyViolations().isEmpty())
        assertEquals(6, countIn(stripComments(source("CarryoverChecks.kt")), "CarryVerdict.DENY"))
    }

    /** 返回 DENY 字面量计数异常的文件：Checks 恰 6 处（5 处产地 + 1 处计数），其余 0 处。 */
    private fun denyViolations(
        sources: Map<String, String> = files.associateWith { stripComments(source(it)) },
    ): List<String> = files.filter { name ->
        val expected = if (name == "CarryoverChecks.kt") 6 else 0
        countIn(sources.getValue(name), "CarryVerdict.DENY") != expected
    }

    @Test
    fun 计数锁_六文件九枚举六数据类四对象() {
        val text = allCode()
        assertEquals("六个生产文件", 6, files.size)
        assertEquals("九个枚举（耐久／十项／四档／恢复／留存／清因／来路／三态／结论类型）", 9, countIn(text, "enum class"))
        assertEquals("六个数据类（三态格＋结论＋一格＋一跳）", 6, countIn(text, "data class"))
        assertEquals("四个对象（目录／文字闸／判据／出口）", 4, countIn(text, "object Carryover"))
        assertEquals("一个密封类（三态格）", 1, countIn(text, "sealed class"))
        assertEquals("一份清单", 1, countIn(text, "class CarryoverLedger"))
    }

    @Test
    fun 计数锁_四档与十项别乱动() {
        assertEquals(10, ResidueItem.entries.size)
        assertEquals(4, JumpTier.entries.size)
        assertEquals(10, ResidueItem.COUNT)
        assertEquals(4, JumpTier.COUNT)
        assertEquals(40, CarryoverCatalog.CELL_COUNT)
    }

    @Test
    fun 判据码九条一条不少() {
        val checks = stripComments(source("CarryoverChecks.kt"))
        assertEquals(9, countIn(checks, "const val C"))
        listOf(
            CarryoverChecks.C1_ITEM_COUNT, CarryoverChecks.C1_ITEM_DUPLICATE, CarryoverChecks.C2_TABLE_GAP,
            CarryoverChecks.C3_FABRICATED, CarryoverChecks.C3_VANISH, CarryoverChecks.C3_NO_BASIS,
            CarryoverChecks.C3_UNFINISHED, CarryoverChecks.C4_ESTABLISHED, CarryoverChecks.CARRY_OK,
        ).forEach { expected -> assertTrue("判据码要在文件里出现：$expected", checks.contains(expected)) }
    }

    // ── 闸有牙：负例注入自检 ─────────────────────────────────────────

    @Test
    fun 闸自检_没写internal的顶层声明必须被咬住() {
        val poisoned = stripComments(
            "class OpenThing\nobject OpenObj\nfun openFun(): Int = 1\nval openVal: Int = 2\n" +
                "internal object Closed",
        )
        val decls = topLevelDecls(poisoned)
        assertEquals("五条声明都要被认出来", 5, decls.size)
        assertEquals("只有最后一条合规", 1, decls.count { it.startsWith("internal ") || it.startsWith("private ") })
        assertTrue("默认 public 的那条必须被认出来", decls.any { it.startsWith("class ") })
    }

    @Test
    fun 闸自检_注入IO与时钟必被咬住() {
        assertTrue(violations("val bad = File(\"x\").readText()").isNotEmpty())
        // C4 扫的是原文行数：夹具体的墙钟 token 拆开拼，免得把「注入坏样本」算成一次真直调。
        assertTrue(violations("val t = System.current" + "TimeMillis()").isNotEmpty())
        assertTrue(violations("val n = Random().nextInt()").isNotEmpty())
    }

    @Test
    fun 闸自检_注入邻单与机制词必被咬住() {
        assertTrue(violations("import com.example.zhengdao.baopu.state.zone.ZoneState").isNotEmpty())
        assertTrue(violations("val x = \"照旧" + "填一遍\"").isNotEmpty())
    }

    @Test
    fun 闸自检_注入长度与百分比必被咬住() {
        assertTrue(hasUnit("约7" + "c" + "m", "c" + "m"))
        assertTrue(violations("20%").isNotEmpty())
    }

    @Test
    fun 闸自检_注释里的词不算数_字符串里的照算() {
        val onlyComment = stripComments("// 这里提到 state.zone 与 SensitivityCurve 都不算\ninternal object X")
        assertFalse("注释里的词不许算数", onlyComment.contains("state.zone"))
        val poisoned = stripComments("internal val leak = \"RelationTrack 状态\"")
        assertTrue("字符串里的词照算", poisoned.contains("RelationTrack"))
    }

    @Test
    fun 闸自检_多一处DENY必被咬住() {
        val injected = files.associateWith { stripComments(source(it)) }.toMutableMap()
        injected["CarryoverSheet.kt"] = injected.getValue("CarryoverSheet.kt") + "\nval extra = CarryVerdict.DENY"
        val bad = denyViolations(injected)
        assertEquals(listOf("CarryoverSheet.kt"), bad)
    }

    @Test
    fun 闸自检_计数锁能发现多一个枚举() {
        val poisoned = stripComments("internal enum class Extra { A, B }\ninternal object CarryoverExtra")
        assertEquals("多一个枚举要能被数出来", 1, countIn(poisoned, "enum class"))
        assertEquals("多一个对象要能被数出来", 1, countIn(poisoned, "object Carryover"))
    }

    private fun topLevelDecls(text: String): List<String> = text.lines()
        .filter { it.isNotEmpty() && !it[0].isWhitespace() && topDecl.containsMatchIn(it) }

    private fun hasUnit(text: String, unit: String): Boolean {
        var i = text.indexOf(unit, ignoreCase = true)
        while (i >= 0) {
            val after = i + unit.length
            val asciiLetter = after < text.length &&
                (text[after] in 'a'..'z' || text[after] in 'A'..'Z')
            if (!asciiLetter) return true
            i = text.indexOf(unit, i + 1, ignoreCase = true)
        }
        return false
    }

    private fun countIn(text: String, needle: String): Int {
        var i = text.indexOf(needle)
        var n = 0
        while (i >= 0) {
            n++
            i = text.indexOf(needle, i + needle.length)
        }
        return n
    }

    /** 行/块注释整段换空格（保留换行）；字符串原样保留。Kotlin 块注释可嵌套。 */
    private fun stripComments(src: String): String {
        val out = StringBuilder(src.length)
        var i = 0
        while (i < src.length) {
            val two = if (i + 1 < src.length) src.substring(i, i + 2) else ""
            when {
                two == "//" -> i = skipLine(src, i, out)
                two == "/*" -> i = skipBlock(src, i, out)
                src[i] == '"' -> i = copyString(src, i, out)
                else -> {
                    out.append(src[i]); i++
                }
            }
        }
        return out.toString()
    }

    private fun skipLine(src: String, start: Int, out: StringBuilder): Int {
        var i = start + 2
        out.append("  ")
        while (i < src.length && src[i] != '\n') {
            out.append(' '); i++
        }
        return i
    }

    private fun skipBlock(src: String, start: Int, out: StringBuilder): Int {
        var i = start + 2
        var depth = 1
        out.append("  ")
        while (i < src.length && depth > 0) {
            val two = if (i + 1 < src.length) src.substring(i, i + 2) else ""
            if (two == "/*") {
                depth++; out.append("  "); i += 2
            } else if (two == "*/") {
                depth--; out.append("  "); i += 2
            } else {
                out.append(if (src[i] == '\n') '\n' else ' '); i++
            }
        }
        return i
    }

    private fun copyString(src: String, start: Int, out: StringBuilder): Int {
        var i = start
        out.append(src[i]); i++
        while (i < src.length) {
            out.append(src[i])
            if (src[i] == '\\' && i + 1 < src.length) {
                out.append(src[i + 1]); i += 2; continue
            }
            if (src[i] == '"') {
                i++; break
            }
            i++
        }
        return i
    }
}
