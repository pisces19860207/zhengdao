// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第一千一百四十二批 · 源码门禁（扫全仓生产源码，剥注释后扫 token；每道闸带负例自检）。
// R1 分名：terrain 包不许叫 topography，也不许引用体表 topography 包；
// R3 单一定义：全仓只有一处 `enum class Season`，体毛轴只读引用；
// R5 零数值：地形／季节源码不许出现坡度／海拔／度数等具体数值；
// R6 硬规七：新包顶层声明一律 internal（公开面零变化）。
package com.example.zhengdao.baopu.state.season

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SeasonTerrainSourceAssertTest {

    private val seasonDir = "app/src/main/java/com/example/zhengdao/baopu/state/season/"
    private val terrainDir = "app/src/main/java/com/example/zhengdao/baopu/state/terrain/"
    private val seasonFiles = listOf("SeasonGrades.kt", "PhenologyCatalog.kt").map { seasonDir + it }
    private val terrainFiles = listOf("TerrainGrades.kt", "TerrainCatalog.kt").map { terrainDir + it }

    private fun source(rel: String): String = SrcRoots.find(rel).readText()
    private fun codeOf(rels: List<String>): String = rels.joinToString("\n") { stripComments(source(it)) }

    /** 全仓生产源码（main 根）的 .kt，用于「只有一处 Season 定义」的全仓断言。 */
    private fun allMainKt(): List<File> {
        val root = SrcRoots.javaRoots().firstOrNull { it.isDirectory }
            ?: error("找不到 Java 源码根：${SrcRoots.javaRoots()}")
        return root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }

    // ── R3：全仓唯一 Season 定义 ───────────────────────────────────────

    /** 剥注释后，精确匹配 `enum class Season` 定义（词边界，不误伤 SeasonGrades）。 */
    private val seasonDef = Regex("""\benum\s+class\s+Season\b""")

    @Test
    fun `R3_全仓只有一处Season定义`() {
        val hits = allMainKt().flatMap { f ->
            seasonDef.findAll(stripComments(f.readText())).map { f.path to it.value }.toList()
        }
        assertEquals("全仓 production 只许一处 enum class Season，实为：${hits}", 1, hits.size)
        assertTrue("唯一定义必须在 state/season/SeasonGrades.kt", hits[0].first.replace('\\', '/').contains("state/season/SeasonGrades.kt"))
    }

    /** F2 夹具：复制出第二份 Season 定义 ⇒ 全仓断言必红。 */
    @Test
    fun `F2_复制第二份Season定义即红`() {
        val single = listOf(stripComments(source(seasonDir + "SeasonGrades.kt")))
        assertEquals("基线只有一处", 1, single.count { seasonDef.containsMatchIn(it) })
        val poisoned = single + stripComments("internal enum class Season(val label: String) { SPRING(\"春\") }")
        assertEquals("复制出第二份必须被数成两处", 2, poisoned.count { seasonDef.containsMatchIn(it) })
    }

    /** F2 负例：只 import、不定义，不算第二处。 */
    @Test
    fun `F2_负例_import引用不算第二处定义`() {
        val refer = stripComments("import com.example.zhengdao.baopu.state.season.Season\nenum class Other")
        assertFalse("import 不是 enum class Season 定义", seasonDef.containsMatchIn(refer))
    }

    /** 体毛轴只读引用：两文件都 import 共享 Season，且不再自带定义。 */
    @Test
    fun `R3_体毛轴只读引用不自带定义`() {
        val hairDir = "app/src/main/java/com/example/zhengdao/baopu/state/pubichair/"
        listOf("HairGrades.kt", "HairCatalog.kt").forEach { f ->
            val code = stripComments(source(hairDir + f))
            assertTrue("$f 必须 import 共享 Season", code.contains("import com.example.zhengdao.baopu.state.season.Season"))
            assertFalse("$f 不得再定义 Season", seasonDef.containsMatchIn(code))
        }
    }

    // ── R1：terrain 与 topography 分名 ──────────────────────────────────

    @Test
    fun `R1_terrain包不叫topography也不引用体表包`() {
        val code = codeOf(terrainFiles)
        assertFalse("terrain 源码不得出现 enum class topography", Regex("""\benum\s+class\s+[Tt]opography\b""").containsMatchIn(code))
        assertFalse("terrain 不得 import 体表 topography 包", code.contains("state.topography"))
        assertTrue("terrain 包名必须是 state.terrain", code.contains("package com.example.zhengdao.baopu.state.terrain"))
    }

    /** F1 夹具：新枚举也叫 topography（Topography）⇒ 分名断言必红。 */
    @Test
    fun `F1_新枚举叫Topography即红`() {
        val poisoned = stripComments("internal enum class Topography { A }")
        assertTrue("改名 Topography 必须被分名闸咬住", Regex("""\benum\s+class\s+[Tt]opography\b""").containsMatchIn(poisoned))
    }

    /** F1 负例：Terrain 不撞名。 */
    @Test
    fun `F1_负例_Terrain不撞名`() {
        val ok = stripComments("internal enum class Terrain { PLAIN }")
        assertFalse("Terrain 不该被分名闸咬住", Regex("""\benum\s+class\s+[Tt]opography\b""").containsMatchIn(ok))
    }

    // ── R5：只给档，零数值 ──────────────────────────────────────────────

    /** 数值词（拼接构造，免得门禁自责）。地形/季节只给档，不写坡度/海拔/日期。 */
    private val numericTokens = listOf(
        "坡" + "度", "海" + "拔", "倾" + "角", "标" + "高",
        "摄" + "氏", "日期", "节气日", "公" + "里", "米" + "／秒",
        "°", "％", "%",
    )

    @Test
    fun `R5_地形与季节源码零数值词`() {
        val code = codeOf(seasonFiles + terrainFiles)
        numericTokens.forEach { tok ->
            assertFalse("只给档，源码不得出现数值词「$tok」", code.contains(tok))
        }
    }

    /** F3 夹具：地形给「坡度 15°」⇒ 零数值断言必红。 */
    @Test
    fun `F3_地形给坡度十五度即红`() {
        val poisoned = stripComments("internal enum class Terrain(val label: String, val slope: Int) // 坡度 15°")
        // 注释里的词被剥掉；把数值写进档名/字段值才算真注入
        val inCode = stripComments("internal enum class Terrain { MOUNTAIN(\"坡度 15°\") }")
        assertTrue("「坡度」写进代码必须被零数值闸咬住", numericTokens.any { inCode.contains(it) })
        assertFalse("仅注释出现不算数（剥注释后）", numericTokens.any { poisoned.contains(it) })
    }

    /** F3 负例：干净的档位值不咬。 */
    @Test
    fun `F3_负例_纯档名不咬`() {
        val ok = stripComments("internal enum class Terrain { MOUNTAIN(\"山地\") }")
        assertFalse("纯档名不该被零数值闸咬住", numericTokens.any { ok.contains(it) })
    }

    // ── R6：硬规七，全 internal ────────────────────────────────────────

    private val topDecl = Regex(
        "^(?:public\\s+|internal\\s+|private\\s+|protected\\s+)?" +
            "(?:(?:sealed|abstract|open|data|annotation|enum|value|inline|suspend|const|external|" +
            "operator|infix|tailrec|lateinit)\\s+)*(class|object|interface|fun|val|var)\\b",
    )

    @Test
    fun `R6_新包顶层声明一律internal`() {
        val code = codeOf(seasonFiles + terrainFiles)
        val decls = code.lines().filter { it.isNotEmpty() && !it[0].isWhitespace() && topDecl.containsMatchIn(it) }
        assertTrue("必须扫到顶层声明，门禁不许瞎", decls.size >= 5)
        decls.forEach { line ->
            assertTrue("硬规七：顶层声明必须 internal/private：$line",
                line.startsWith("internal ") || line.startsWith("private "))
        }
        assertFalse("不许出现 public", code.contains("public "))
    }

    @Test
    fun `R6_负例_没写internal的声明必被咬`() {
        val decls = stripComments("class Open\nenum class OpenE { A }\ninternal object Closed")
            .lines().filter { it.isNotEmpty() && !it[0].isWhitespace() && topDecl.containsMatchIn(it) }
        assertEquals("三条都要认出来", 3, decls.size)
        assertEquals("只有一条合规", 1, decls.count { it.startsWith("internal ") || it.startsWith("private ") })
    }

    // ── stripComments：行/块注释整段换空格（字符串保留），Kotlin 块注释可嵌套 ──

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
            else { out.append(if (src[i] == '\n') '\n' else ' '); i++ }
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
}
