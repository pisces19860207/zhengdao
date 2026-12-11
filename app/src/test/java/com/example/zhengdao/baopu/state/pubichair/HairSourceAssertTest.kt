// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零一十批 · 源码门禁：只读本单 6 个生产源码 ＋ 1106 的输出缝 1 件 ＋ 1120 的形状轴 1 件，合计 8 件；六道闸各有负例自检。
// · 硬规七：顶层声明一律 internal（公开面零变化，不必登记）；
// · 边界：跨包引用只有四条白名单（Verdict／SensZone／VeinCatalog 三条＋1106 的 738 输出缝）——1009 的 sens 表只引用不改；
// · 零 IO／零时钟／零随机／零 android.*；
// · 计数锁：加一个文件／枚举／数据类／对象不改这里就红。
//
// 1120 追加：HairShapeAxis.kt（形状轴＋别名表）进名册；枚举 10→12（HairShape／HairAxis），对象 4→5。
// 1142：Season 提到共享包 state/season（全仓唯一定义），本包两文件改为 import 引用——
// 跨包白名单 4→5（多一条 state.season.Season），枚举 12→11（少一个本地 Season 定义）。
// 判定逻辑（三十二格／矛盾表／档位闭集）一字未动。
package com.example.zhengdao.baopu.state.pubichair

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HairSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/pubichair/"
    private val files = listOf(
        "HairGrades.kt", "HairCatalog.kt", "HairGuard.kt",
        "HairClaim.kt", "HairChecks.kt", "HairSheet.kt",
        // 1106 接线件：输出缝（挂 738 尾部）。只扩不松——加一件必须同时改下面的计数锁。
        "HairRuntime.kt",
        // 1120：形状轴＋别名表。同样只扩不松。
        "HairShapeAxis.kt",
    ).map { dir + it }

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun code(): String = files.joinToString("\n") { stripComments(source(it)) }

    /** 硬规七：顶层声明只许 internal／private。 */
    private val topDecl = Regex(
        "^(?:public\\s+|internal\\s+|private\\s+|protected\\s+)?" +
            "(?:(?:sealed|abstract|open|data|annotation|enum|value|inline|suspend|const|external|" +
            "operator|infix|tailrec|lateinit)\\s+)*(class|object|interface|fun|val|var)\\b",
    )

    /** 跨包引用白名单：多一条就是新依赖方向，少一条就是白名单过期。 */
    private val allowedImports = setOf(
        "com.example.zhengdao.baopu.state.bodyparts.Verdict",
        "com.example.zhengdao.baopu.state.vein.SensZone",
        "com.example.zhengdao.baopu.state.vein.VeinCatalog",
        // 1106：体毛块挂 738 尾部（`[外观]` 同族块位）——只有这一条对外依赖，不许再多。
        "com.example.zhengdao.baopu.calibration.CalibrationWiring",
        // 1142：共用季节维，全仓唯一定义；体毛轴只读引用，不改 Season 本体。
        "com.example.zhengdao.baopu.state.season.Season",
        // 1238：`[体毛]` 行改走全树唯一渲染入口；三条只给字段，档位口径一字未动。
        "com.example.zhengdao.baopu.injection.InjectionLine",
        "com.example.zhengdao.baopu.injection.InjectionLineIds",
        "com.example.zhengdao.baopu.injection.InjectionLines",
    )

    private fun topLevelDecls(text: String): List<String> = text.lines()
        .filter { it.isNotEmpty() && !it[0].isWhitespace() && topDecl.containsMatchIn(it) }

    @Test
    fun 硬规七_顶层声明一律internal() {
        val decls = topLevelDecls(code())
        assertTrue("一个顶层声明都没扫到：门禁自己瞎了", decls.size >= 25)
        decls.forEach { line ->
            assertTrue(
                "硬规七：顶层声明必须 internal 或 private，否则公开面会悄悄变：$line",
                line.startsWith("internal ") || line.startsWith("private "),
            )
        }
        assertFalse("不许出现 public 关键字", code().contains("public "))
    }

    @Test
    fun 边界_跨包引用只有四条白名单() {
        val imports = files.flatMap { source(it).lines() }
            .map { it.trim() }
            .filter { it.startsWith("import com.example.") }
            .map { it.removePrefix("import ") }
            .toSet()
        assertEquals("白名单就是这八条（1142 加 season.Season；1238 加三条 injection）：多一条＝新依赖，少一条＝过期", allowedImports, imports)
    }

    @Test
    fun 边界_1009的sens表只引用不改() {
        val text = code()
        assertTrue("必须真读 1009 的降档／上限口径，而不是抄第二张表", text.contains("VeinCatalog.ceilingOf"))
        listOf("state.zone", "ZoneState", "state.prepuce", "PrepuceCoverage", "SensitivityCurve").forEach { tok ->
            assertFalse("本包不读 731 区态、不改 731 prepuce 组、不抄敏感度曲线：$tok", text.contains(tok))
        }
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
    fun 计数锁_八文件十二枚举八数据类六对象() {
        val text = code()
        assertEquals("八个生产文件（1010 六件＋1106 输出缝＋1120 形状轴）", 8, files.size)
        assertEquals("十一个枚举（1010 原十＋HairShape／HairAxis 共十二，1142 移走 Season 后为十一）", 11, countIn(text, "enum class"))
        assertEquals("八个数据类（三表项＋五断言件）", 8, countIn(text, "data class"))
        assertEquals("六个对象（目录／文字闸／判据／出口＋1106 输出缝＋1120 别名表）", 6, countIn(text, "object Hair"))
    }

    @Test
    fun 形态档锁_正负例都在门禁里() {
        val text = code()
        assertTrue("4＋4 的计数锁必须写在生产侧", text.contains("DensityGrade.COUNT == 4 && EdgeGrade.COUNT == 4"))
        assertTrue("闭集外词表必须在文字闸里", text.contains("OFF_TABLE_TOKENS"))
        assertTrue("形状轴五档锁必须写在生产侧", text.contains("HairShape.entries.size == HairShape.COUNT"))
        assertTrue("「倒三角」只属形状轴的类加载锁必须在", text.contains("HairAxisAlias.densityOf"))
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
        val onlyComment = stripComments("// 这里提到 state.zone.ZoneState 不算\ninternal object X")
        assertFalse("注释里的词不许算数", onlyComment.contains("ZoneState"))
        val poisoned = stripComments("internal val leak = \"VeinCatalog.ceilingOf\"")
        assertTrue("字符串里的词照算", poisoned.contains("VeinCatalog.ceilingOf"))
    }

    @Test
    fun 闸自检_计数锁能发现多一个枚举和一个对象() {
        val poisoned = stripComments("internal enum class Extra { A, B }\ninternal object HairExtra")
        assertEquals("多一个枚举要能被数出来", 1, countIn(poisoned, "enum class"))
        assertEquals("多一个对象要能被数出来", 1, countIn(poisoned, "object Hair"))
    }

    @Test
    fun 闸自检_白名单集合相等能发现多一条和少一条() {
        val extra = allowedImports + "com.example.zhengdao.baopu.state.zone.ZoneState"
        assertFalse("多一条依赖必须被集合相等咬住", extra == allowedImports)
        val missing = allowedImports - "com.example.zhengdao.baopu.state.vein.VeinCatalog"
        assertFalse("少一条白名单也必须被咬住", missing == allowedImports)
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
