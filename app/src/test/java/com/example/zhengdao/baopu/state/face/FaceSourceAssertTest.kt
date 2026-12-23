// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 第八百一十六批 · 源码门禁：只读本单 6 个生产源码；六道闸各有负例自检。
// · 硬规七：顶层声明一律 internal（公开面零变化，不必登记 entry-coverage）；
// · 边界：跨包引用只有六条白名单（Verdict／PubertyMilestone／PubertyTier／AgeTier／DensityGrade／EdgeGrade）；
// · 零 IO／零时钟／零随机／零 android.*；
// · 数值／颜值／归因三类禁词在源码里不出现（禁词表拼接写，负例注入仍能咬住）；
// · 计数锁：六文件／六十四枚举／二十二数据类／四对象，加一个不改这里就红。
package com.example.zhengdao.baopu.state.face

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FaceSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/face/"
    private val files = listOf(
        "FaceGrades.kt", "FaceCatalog.kt", "FaceProfile.kt",
        "FaceGuard.kt", "FaceChecks.kt", "FaceSheet.kt",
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
        "com.example.zhengdao.baopu.state.bodyparts.PubertyMilestone",
        "com.example.zhengdao.baopu.state.bodyparts.PubertyTier",
        "com.example.zhengdao.baopu.state.bodytype.AgeTier",
        "com.example.zhengdao.baopu.state.pubichair.DensityGrade",
        "com.example.zhengdao.baopu.state.pubichair.EdgeGrade",
    )

    private val numericTokens = listOf("厘" + "米", "毫" + "米", "角" + "度", "英" + "寸", "℃", "％")
    private val asciiUnitRe = Regex("(?<![A-Za-z])(?:mm|cm)(?![A-Za-z])")
    private val percentRe = Regex("[0-9０-９]\\s*[%％℃]")

    /** 数值单位命中：中文单位直查，英文缩写按词边界查（不误咬 Symmetry 里的 mm），百分号紧跟数字才查。 */
    private fun numericHits(text: String): List<String> =
        numericTokens.filter { text.contains(it) } +
            asciiUnitRe.findAll(text).map { it.value }.toList() +
            percentRe.findAll(text).map { it.value }.toList()

    private val evalTokens = listOf(
        "帅" + "气", "好" + "看", "颜" + "值", "医" + "美", "整" + "容",
        "整" + "形", "完" + "美", "理" + "想" + "型", "男" + "神", "女" + "神", "漂" + "亮",
    )

    private val attributionTokens = listOf(
        "北" + "方人", "南" + "方人", "东" + "方人", "西" + "方人", "人" + "种",
        "血" + "统", "地" + "域", "民" + "族", "种" + "族", "混" + "血",
    )

    private fun topLevelDecls(text: String): List<String> = text.lines()
        .filter { it.isNotEmpty() && !it[0].isWhitespace() && topDecl.containsMatchIn(it) }

    @Test
    fun 硬规七_顶层声明一律internal() {
        val decls = topLevelDecls(code())
        assertTrue("一个顶层声明都没扫到：门禁自己瞎了", decls.size >= 80)
        decls.forEach { line ->
            assertTrue(
                "硬规七：顶层声明必须 internal 或 private，否则公开面会悄悄变：$line",
                line.startsWith("internal ") || line.startsWith("private "),
            )
        }
        assertFalse("不许出现 public 关键字", code().contains("public "))
    }

    @Test
    fun 边界_跨包引用只有六条白名单() {
        val imports = files.flatMap { source(it).lines() }
            .map { it.trim() }
            .filter { it.startsWith("import com.example.") }
            .map { it.removePrefix("import ") }
            .toSet()
        assertEquals("白名单就是这六条：多一条＝新依赖，少一条＝过期", allowedImports, imports)
    }

    @Test
    fun 边界_只引用一零一零的腋毛枚举与年龄档不改本体() {
        val text = code()
        assertTrue("腋毛分布必须引用 1010 的 DensityGrade", text.contains("DensityGrade"))
        assertTrue("腋毛边界必须引用 1010 的 EdgeGrade", text.contains("EdgeGrade"))
        assertTrue("年龄档必须引用 815 的 AgeTier", text.contains("AgeTier"))
        assertTrue("要证明里程碑词不是分布档", text.contains("PubertyMilestone.BODY_HAIR.label"))
        listOf("state.zone", "ZoneState", "state.prepuce", "PrepuceCoverage", "SensitivityCurve").forEach { tok ->
            assertFalse("本包不读 731 区态、不改 731 prepuce 组、不抄敏感度曲线：$tok", text.contains(tok))
        }
    }

    @Test
    fun 零IO零时钟零随机零android() {
        val text = code()
        listOf(
            "java.io", "java.nio", "kotlin.random", "Random", "currentTimeMillis", "nanoTime",
            "android.", "BaopuSql", "android.content.Context", "Editor", "SharedPreferences",
        ).forEach { tok ->
            assertFalse("本包是纯函数层，不许有副作用：$tok", text.contains(tok))
        }
    }

    @Test
    fun 禁数值禁颜值禁归因三类禁词在源码里零命中() {
        val text = code()
        assertEquals("数值单位禁词：${numericHits(text)}", 0, numericHits(text).size)
        assertEquals("颜值评价禁词：${evalTokens.filter { text.contains(it) }}", 0, evalTokens.count { text.contains(it) })
        assertEquals("归因禁词：${attributionTokens.filter { text.contains(it) }}", 0, attributionTokens.count { text.contains(it) })
    }

    @Test
    fun 计数锁_六文件六十四枚举二十二数据类四对象() {
        val text = code()
        assertEquals("六个生产文件", 6, files.size)
        assertEquals("六十四个枚举", 64, countIn(text, "enum class"))
        assertEquals("二十二个数据类（二十断言件＋两表项）", 22, countIn(text, "data class"))
        assertEquals("四个对象（目录／文字闸／判据／出口）", 4, countIn(text, "object Face"))
    }

    @Test
    fun 表锁写在生产侧() {
        val text = code()
        assertTrue("4＋4 的腋毛计数锁必须写在生产侧", text.contains("DensityGrade.COUNT == 4"))
        assertTrue("边界 4 档计数锁必须写在生产侧", text.contains("EdgeGrade.COUNT == 4"))
        assertTrue("六组形状计数锁必须写在生产侧", text.contains("SHAPE_GROUPS.size == ShapeGroup.COUNT"))
        assertTrue("嘴型四态计数锁必须写在生产侧", text.contains("MouthState.entries.size == MouthState.COUNT"))
        assertTrue("标签无阿拉伯数字锁必须写在生产侧", text.contains("allLabels().none"))
        assertTrue("矛盾表条数锁必须写在生产侧", text.contains("CONTRADICTIONS.size >= 12"))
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
    fun 闸自检_注释里的词不算数字符串里的照算() {
        val onlyComment = stripComments("// 这里提到 厘米 与 帅气 不算\ninternal object X")
        assertFalse("注释里的词不许算数", onlyComment.contains("厘" + "米"))
        assertFalse("注释里的评价词不许算数", onlyComment.contains("帅" + "气"))
        val poisoned = stripComments("internal val leak = \"发长 3 厘米\"")
        assertTrue("字符串里的词照算", poisoned.contains("厘" + "米"))
    }

    @Test
    fun 闸自检_禁词扫描能咬住注入的数值颜值归因() {
        assertTrue("注入数值要能被咬住", numericHits("发长 3 厘米").isNotEmpty())
        assertTrue("注入英文缩写要能被咬住", numericHits("发长 30mm").isNotEmpty())
        assertTrue("注入百分比要能被咬住", numericHits("覆盖 50%").isNotEmpty())
        assertEquals("Symmetry 里的 mm 不是单位，不许误咬", 0, numericHits("Symmetry").size)
        assertEquals("注入评价词要能被咬住", 1, evalTokens.count { "他真帅气".contains(it) })
        assertEquals("注入归因词要能被咬住", 1, attributionTokens.count { "北方人都这样".contains(it) })
    }

    @Test
    fun 闸自检_计数锁能发现多一个枚举和一个对象() {
        val poisoned = stripComments("internal enum class Extra { A, B }\ninternal object FaceExtra")
        assertEquals("多一个枚举要能被数出来", 1, countIn(poisoned, "enum class"))
        assertEquals("多一个对象要能被数出来", 1, countIn(poisoned, "object Face"))
    }

    @Test
    fun 闸自检_白名单集合相等能发现多一条和少一条() {
        val extra = allowedImports + "com.example.zhengdao.baopu.state.zone.ZoneState"
        assertFalse("多一条依赖必须被集合相等咬住", extra == allowedImports)
        val missing = allowedImports - "com.example.zhengdao.baopu.state.pubichair.DensityGrade"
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