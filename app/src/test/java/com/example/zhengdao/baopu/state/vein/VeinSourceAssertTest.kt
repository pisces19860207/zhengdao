// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零九批 · 源码门禁：只读本单 6 个生产源码，六道闸各有负例自检。
// · 硬规七：顶层声明一律 internal（公开面零变化，不必登记）；
// · 边界：跨包引用只有三条白名单（Verdict／Circumcision／LongTermAdaptation）——**只引用不改**；
// · 零 IO／零时钟／零随机／零 android.*；
// · 不读 731 的区态、不读 734 的敏感曲线（它们的口径在各自包里，本包不抄第二份）；
// · 计数锁：加一个文件／枚举／数据类／对象不改这里就红。
package com.example.zhengdao.baopu.state.vein

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VeinSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/vein/"
    private val files = listOf(
        "VeinGrades.kt", "VeinCatalog.kt", "VeinGuard.kt",
        "VeinClaim.kt", "VeinChecks.kt", "VeinSheet.kt",
    ).map { dir + it }

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun code(): String = files.joinToString("\n") { stripComments(source(it)) }

    /** 硬规七：顶层声明只许 internal／private。 */
    private val topDecl = Regex(
        "^(?:public\\s+|internal\\s+|private\\s+|protected\\s+)?" +
            "(?:(?:sealed|abstract|open|data|annotation|enum|value|inline|suspend|const|external|" +
            "operator|infix|tailrec|lateinit)\\s+)*(class|object|interface|fun|val|var)\\b",
    )

    /** 跨包引用白名单：多一条就是新的依赖方向，少一条就是白名单过期。 */
    private val allowedImports = setOf(
        "com.example.zhengdao.baopu.state.bodyparts.Verdict",
        "com.example.zhengdao.baopu.state.prepuce.Circumcision",
        "com.example.zhengdao.baopu.state.stimulus.LongTermAdaptation",
    )

    private fun topLevelDecls(text: String): List<String> = text.lines()
        .filter { it.isNotEmpty() && !it[0].isWhitespace() && topDecl.containsMatchIn(it) }

    @Test
    fun 硬规七_顶层声明一律internal() {
        val decls = topLevelDecls(code())
        assertTrue("一个顶层声明都没扫到：门禁自己瞎了", decls.size >= 20)
        decls.forEach { line ->
            assertTrue(
                "硬规七：顶层声明必须 internal 或 private，否则公开面会悄悄变：$line",
                line.startsWith("internal ") || line.startsWith("private "),
            )
        }
        assertFalse("不许出现 public 关键字", code().contains("public "))
    }

    @Test
    fun 边界_跨包引用只有三条白名单() {
        val imports = files.flatMap { source(it).lines() }
            .map { it.trim() }
            .filter { it.startsWith("import com.example.") }
            .map { it.removePrefix("import ") }
            .toSet()
        assertEquals("白名单就是这三条：多一条＝新依赖方向，少一条＝白名单过期", allowedImports, imports)
    }

    @Test
    fun 边界_不读731区态也不读734曲线() {
        val text = code()
        listOf(
            "state.zone", "ZoneState", "SensitivityGrade", "SensitivityCurve", "TimeAxes", "Sensation",
        ).forEach { tok ->
            assertFalse("731/734 的口径在各自包里，本包不抄第二份、也不读它们的实现：$tok", text.contains(tok))
        }
        assertTrue("734 的降档口径要真被用上（引用，不是抄写）", text.contains("LongTermAdaptation.baselineAfter"))
    }

    @Test
    fun 零IO零时钟零随机零android() {
        val text = code()
        listOf(
            "java.io", "java.nio", "kotlin.random", "Random", "currentTimeMillis", "nanoTime",
            "android.", "BaopuSql", "Context", "Editor", "SharedPreferences",
        ).forEach { tok ->
            assertFalse("本包是纯函数层，不许有副作用：$tok", text.contains(tok))
        }
    }

    @Test
    fun 计数锁_六文件九枚举五数据类四对象() {
        val text = code()
        assertEquals("六个生产文件", 6, files.size)
        assertEquals("九个枚举（四维／形数三组／两套档表／位置／驱动／来源）", 9, countIn(text, "enum class"))
        assertEquals("五个数据类（发现／青筋断言／敏感断言／包皮事实／敏感口径）", 5, countIn(text, "data class"))
        assertEquals("四个对象（目录／文字闸／判据／出口）", 4, countIn(text, "object Vein"))
    }

    // ── 闸有牙：负例注入自检 ────────────────────────────────────────────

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
    fun 闸自检_注释里的词不算数_字符串里的照算() {
        val onlyComment = stripComments("// 这里提到 state.zone.ZoneState 与 SensitivityCurve 都不算\ninternal object X")
        assertFalse("注释里的词不许算数", onlyComment.contains("state.zone"))
        assertFalse("注释里的词不许算数", onlyComment.contains("SensitivityCurve"))

        val poisoned = stripComments("internal val leak = \"LongTermAdaptation 曲线\"")
        assertTrue("字符串里的词照算", poisoned.contains("LongTermAdaptation"))
    }

    @Test
    fun 闸自检_计数锁能发现多一个枚举() {
        val poisoned = stripComments("internal enum class Extra { A, B }\ninternal object VeinExtra")
        assertEquals("多一个枚举要能被数出来", 1, countIn(poisoned, "enum class"))
        assertEquals("多一个对象要能被数出来", 1, countIn(poisoned, "object Vein"))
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
