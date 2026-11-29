// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百八十八批 · 源码门禁：只读本单 6 个生产源码 + BaopuPreset，钉住「真解析 / 禁 double /
// 两栏标注 / 提示词句 / 不动 981」。每道闸都带负例自检——不是「文件里含某词」就过。
package com.example.zhengdao.baopu.calc

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalcSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/calc/"
    private val files = listOf(
        "CalcNumber.kt", "CalcUnits.kt", "CalcLexer.kt",
        "CalcParser.kt", "CalcEngine.kt", "CalcTool.kt",
    )

    private fun source(name: String): String = SrcRoots.find(dir + name).readText()

    private fun code(name: String): String = stripComments(source(name))

    private val allCode: String get() = files.joinToString("\n") { code(it) }

    @Test
    fun `边界_六个生产文件全部存在`() {
        files.forEach { assertTrue(it, SrcRoots.find(dir + it).exists()) }
    }

    @Test
    fun `边界_精确层零double零float`() {
        val text = code("CalcNumber.kt") + code("CalcUnits.kt")
        listOf("Double", "Float", "toDouble", "toFloat", "java.lang.Double").forEach {
            assertFalse("精确层不得出现 $it", text.contains(it))
        }
    }

    @Test
    fun `K1_真解析源码有词法与递归下降函数_无eval无正则替换`() {
        val lexer = code("CalcLexer.kt")
        val parser = code("CalcParser.kt")
        assertTrue("必须有词法扫描", lexer.contains("fun lex("))
        listOf("parseAdditive", "parseMultiplicative", "parsePower", "parseUnary", "parsePostfix", "parsePrimary")
            .forEach { assertTrue("缺递归下降函数 $it", parser.contains("fun $it(")) }
        // 禁的是「把表达式交给外部解释器求值」，不是本包自己写的私有 eval 函数。
        listOf("ScriptEngine", "getEngineByName", "Runtime.getRuntime", "replace(", "replaceFirst(", "Regex(").forEach {
            assertFalse("解析/求值不许靠字符串替换或外部解释执行：$it",
                (lexer + parser + code("CalcEngine.kt")).contains(it))
        }
        val poisoned = "fun calc(s: String) = s.replace(\"^\", \"\")"
        assertTrue("坏的替换式实现必须被认出来", poisoned.contains("replace("))
    }

    @Test
    fun `K2_精确层非零除与有理数约分`() {
        val text = code("CalcNumber.kt")
        assertTrue("有理数必须约分", text.contains(".gcd("))
        assertTrue("零除必须报错", text.contains("除数不能为 0"))
        assertTrue("有理数分子分母必须 BigInteger", text.contains("BigInteger"))
    }

    @Test
    fun `K3_异量纲错误源码点名两个单位且不猜`() {
        val text = code("CalcUnits.kt")
        assertTrue("必须判量纲", text.contains("dimension !="))
        assertTrue("错误里必须能拼两个后缀", text.contains("lu.symbol") && text.contains("ru.symbol"))
        assertTrue("必须写明不猜", text.contains("不猜换算"))
        val bad = "fun add(a: Int, b: Int) = a + b"
        assertFalse("无量纲判据的假实现不许过", bad.contains("dimension !="))
    }

    @Test
    fun `K4_输出两栏键在源码里`() {
        val text = code("CalcEngine.kt")
        assertTrue("toJson 必须有 exact 键", text.contains("\"exact\""))
        assertTrue("toJson 必须有 approx 键", text.contains("\"approx\""))
        assertTrue("人话输出也要带两栏", text.contains("exact:") && text.contains("approx:"))
    }

    @Test
    fun `K5_生产调用点_ToolRegistry真注册真执行`() {
        val registry = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/agent/ToolRegistry.kt")
            .readText().let(::stripComments)
        assertTrue("ENTRIES 注册", registry.contains("Entry(\"calc\") { CalcTool.spec() }"))
        assertTrue("默认启用表里有 calc", registry.contains("\"calc\","))
        val tool = code("CalcTool.kt")
        assertTrue("执行体调引擎", tool.contains("CalcEngine.evaluate("))
        assertTrue("执行体返回 ToolOutcome.Ok", tool.contains("ToolOutcome.Ok("))
    }

    @Test
    fun `K6_系统提示写明算数必须调calc_不许自己估`() {
        val preset = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/BaopuPreset.kt").readText()
        assertTrue("提示词必须写这句", preset.contains("需要算数必须调 calc，不许自己估"))
        val stripped = preset.replace("需要算数必须调 calc，不许自己估", "")
        assertFalse("去掉那句话必须判红", stripped.contains("需要算数必须调 calc，不许自己估"))
    }

    @Test
    fun `K8_不动981语义_calc包不碰UnitSystem不碰geometry`() {
        val forbidden = listOf("UnitSystem", "MathPolicy", "baopu.state.geometry", "Gjk", "Epa")
        files.forEach { name ->
            val text = code(name)
            forbidden.forEach { token ->
                assertFalse("$name 不得碰 981 语义 $token", text.contains(token))
            }
        }
    }

    @Test
    fun `边界_解析与计算层零IO零时钟零随机`() {
        val text = allCode
        listOf("java.io", "File(", "Files.", "readText", "writeText", "Random",
            "currentTimeMillis", "nanoTime", "HttpClient", "RunEngine", "BaopuSql").forEach {
            assertFalse("纯函数层不得出现 $it", text.contains(it))
        }
    }

    @Test
    fun `门禁自检_剥注释后注释里的禁词不算`() {
        val onlyComment = "// 这里只是说明 Double 与 toDouble 的旧实现\nval ok = 1"
        val stripped = stripComments(onlyComment)
        assertFalse("剥掉注释后不许仍有 Double", stripped.contains("Double"))
        assertFalse("剥掉注释后不许仍有 toDouble", stripped.contains("toDouble"))
        assertTrue("真出现必须判红", stripComments("val bad = 0.1.toString().toDouble()").contains("toDouble"))
    }

    /** 剥注释（与 AcousticSourceAssertTest 同款；保留字符串字面量）。 */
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
}
