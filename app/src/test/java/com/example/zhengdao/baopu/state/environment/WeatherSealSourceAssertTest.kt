// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu.state.environment

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Modifier

/**
 * 第一千二百二十三批 · 构造器封口闸（R1／R2／R4）。
 *
 * 1203 只把「默认值」从生产里搬走，快照仍是可直接构造的 data class——纪律靠自觉。
 * 1223 把纪律焊死：构造器私有，全仓（含 src/test）只有 [WeatherSnapshot.of] 一处能造快照。
 *
 * 三条纪律沿用 1187／1203：
 * ① 判据带负例：坏例子必须咬、好例子必须放过，只写正例＝恒真；
 * ② 源码判定剥注释**和字符串字面量**（夹具里本来就有构造写法的字符串）；
 * ③ 红要点名到具体判据与消息前缀，不许「有红就算过」。
 */
class WeatherSealSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/environment/"
    private val sheetPath = dir + "WeatherSheet.kt"

    private fun sheet(): String = SrcRoots.find(sheetPath).readText()

    // ── R1：构造器私有，全仓只有工厂一处直构 ────────────────────────────────

    @Test
    fun `R1_构造器私有且全仓仅工厂一处直构`() {
        assertEquals("构造器封口：", emptyList<String>(), declarationProblems(sheet()))

        val calls = kotlinFiles().flatMap { file ->
            directCallLines(mask(file.readText())).map { line -> file.name + ":" + line }
        }
        assertEquals("全仓（含 src/test）直构点必须恰好一处：" + calls, 1, calls.size)
        assertTrue("唯一直构点必须在 WeatherSheet.kt：" + calls, calls.single().startsWith("WeatherSheet.kt:"))

        val masked = mask(sheet())
        val factory = masked.indexOf("fun of(reading: WeatherReading): WeatherSnapshot?")
        val call = masked.indexOf("WeatherSnapshot(")
        assertTrue("工厂函数丢了", factory >= 0)
        assertTrue("唯一直构点必须落在工厂函数里", call > factory)
    }

    @Test
    fun `R1_运行面构造器不是public`() {
        val ctors = WeatherSnapshot::class.java.declaredConstructors
        // 带默认参的 data class 会多一个合成构造器；判据只看「有没有对外可调用的」。
        assertTrue("快照构造器一个都没扫到？", ctors.isNotEmpty())
        assertTrue(
            "外部构造必须编译不过：所有构造器非 public（实得 " + ctors.size + " 个）",
            ctors.none { Modifier.isPublic(it.modifiers) },
        )
    }

    @Test
    fun `F1_别处直构即红_注释字符串与工厂调用不算`() {
        val bad = listOf(
            "val s = WeatherSnapshot(Temperature.HOT, Precipitation.LIGHT, null)",
            "val s = WeatherSnapshot(\n    temperature = Temperature.HOT,\n    precipitation = Precipitation.LIGHT,\n)",
            "val s = com.example.zhengdao.baopu.state.environment.WeatherSnapshot(Temperature.HOT, Precipitation.LIGHT)",
        )
        bad.forEach { src ->
            assertEquals("坏例子未咬：" + src.take(48), 1, directCallLines(mask(src)).size)
        }
        val good = listOf(
            "// val s = WeatherSnapshot(Temperature.HOT, Precipitation.NONE)",
            "/* WeatherSnapshot(Temperature.HOT, Precipitation.NONE) */",
            "val s = \"WeatherSnapshot(\"",
            "val s = \"\"\"\nWeatherSnapshot(\n\"\"\"",
            "val s = WeatherSnapshot.of(reading)",
        )
        good.forEach { src ->
            assertEquals("好例子被误咬：" + src.take(48), emptyList<Int>(), directCallLines(mask(src)))
        }

        val opened = declarationProblems("internal data class WeatherSnapshot(val temperature: Temperature)")
        assertEquals(
            listOf("构造器未私有：WeatherSnapshot 只能由唯一工厂产出", "仍留可直接调用的构造器"),
            opened,
        )
    }

    // ── R2：唯一入口仍是 WeatherReading 两态 ────────────────────────────────

    @Test
    fun `R2_唯一入口仍是WeatherReading两态与唯一工厂`() {
        assertEquals("读数口与工厂：", emptyList<String>(), readingProblems(sheet()))
    }

    @Test
    fun `R2_负例_拆两态或加第二工厂即红`() {
        val brokenSealed = sheet().replace("internal sealed interface WeatherReading", "internal interface WeatherReading")
        assertTrue(
            "红要点名两态",
            readingProblems(brokenSealed).contains("读数口不是两态 sealed interface"),
        )
        val renamed = sheet().replace("fun of(reading: WeatherReading): WeatherSnapshot?", "fun renamed(reading: WeatherReading): WeatherSnapshot?")
        assertTrue("红要点名唯一工厂", readingProblems(renamed).contains("唯一工厂丢了"))
        val second = sheet() + "\nfun another(reading: WeatherReading): WeatherSnapshot = WeatherSnapshot.of(reading)!!\n"
        assertTrue("红要点名多工厂", readingProblems(second).contains("返回 WeatherSnapshot 的工厂不止一处"))
        assertFalse("好例子不许红", readingProblems(sheet()).contains("唯一工厂丢了"))
    }

    // ── R4：1203 两态语义与注入行格式一字未动 ───────────────────────────────

    @Test
    fun `R4_两态语义与注入行格式未动`() {
        val missing = WeatherReading.fromParts(Temperature.MILD, null)
        assertTrue("缺一维仍是 Absent", missing is WeatherReading.Absent)
        assertNull("缺读数仍给 null", WeatherSnapshot.of(missing))

        val measured = WeatherReading.fromParts(Temperature.HOT, Precipitation.LIGHT)
        assertTrue("两维齐仍是 Measured", measured is WeatherReading.Measured)
        assertEquals(1, WeatherInject.lines(measured).size)
        val receipt = WeatherInject.receipt(measured)
        assertTrue(receipt.startsWith(WeatherSnapshot.LINE_HEAD))
        assertTrue(receipt.endsWith(WeatherSnapshot.TAIL))

        val absent = WeatherInject.absentLine(WeatherReading.Absent("这一轮还没测到读数"))!!
        assertTrue(absent.contains(WeatherSnapshot.ABSENT_NOTE))
        assertTrue(absent.contains("这一轮还没测到读数"))
        assertTrue(absent.endsWith(WeatherSnapshot.TAIL))
    }

    // ── 判据本体 ────────────────────────────────────────────────────────────

    /** 构造器封口：两条独立判据，坏例子分别咬住两条。 */
    private fun declarationProblems(source: String): List<String> {
        val s = mask(source)
        val out = ArrayList<String>(2)
        if (!Regex("data class WeatherSnapshot private constructor\\s*\\(").containsMatchIn(s)) {
            out += "构造器未私有：WeatherSnapshot 只能由唯一工厂产出"
        }
        if (Regex("data class WeatherSnapshot\\s*\\(").containsMatchIn(s)) {
            out += "仍留可直接调用的构造器"
        }
        return out
    }

    /** 唯一入口：两态 sealed + 一个 of 工厂 + 全生产面只有这一个返回快照的工厂。 */
    private fun readingProblems(source: String): List<String> {
        val s = mask(source)
        val out = ArrayList<String>(4)
        if (!s.contains("internal sealed interface WeatherReading")) out += "读数口不是两态 sealed interface"
        if (!s.contains("data class Absent(val why: String) : WeatherReading")) out += "Absent 态被改"
        if (!s.contains("data class Measured(")) out += "Measured 态被改"
        if (!s.contains("fun of(reading: WeatherReading): WeatherSnapshot?")) out += "唯一工厂丢了"
        val factories = Regex("fun\\s+\\w+\\s*\\([^)]*\\)\\s*:\\s*WeatherSnapshot\\??").findAll(s).count()
        if (factories != 1) out += "返回 WeatherSnapshot 的工厂不止一处"
        return out
    }

    /** 直构点所在行（剥掉注释与字符串后的真实代码）。 */
    private fun directCallLines(masked: String): List<Int> =
        Regex("""(?<![A-Za-z0-9_])WeatherSnapshot\s*\(""").findAll(masked).map { match ->
            masked.substring(0, match.range.first).count { it == '\n' } + 1
        }.toList()

    /** 生产根＋测试根一起扫，新增文件自动纳入；两态同包，故「本包外」按全仓零直构判。 */
    private fun kotlinFiles(): List<File> {
        val mainRoot = SrcRoots.javaRoots().first { it.isDirectory }
        val testRoot = File(mainRoot.parentFile!!.parentFile!!, "test/java")
        assertTrue("找不到测试源码根：" + testRoot.path, testRoot.isDirectory)
        return listOf(mainRoot, testRoot).flatMap { root ->
            root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        }
    }

    /**
     * 剥注释与字符串／字符字面量（保留换行以保行号）。
     * Kotlin 块注释可嵌套；三引号字符串单独处理，避免夹具里的构造写法被当成真调用。
     */
    private fun mask(src: String): String {
        val out = StringBuilder(src.length)
        var i = 0
        var block = 0
        var quote: Char = '\u0000'
        var esc = false
        while (i < src.length) {
            val c = src[i]
            val n = if (i + 1 < src.length) src[i + 1] else '\u0000'
            if (quote == 'T') {
                if (src.startsWith("\"\"\"", i)) {
                    out.append("   "); i += 3; quote = '\u0000'; continue
                }
                out.append(if (c == '\n') '\n' else ' '); i++; continue
            }
            if (quote != '\u0000') {
                out.append(' ')
                when {
                    esc -> esc = false
                    c == '\\' -> esc = true
                    c == quote -> quote = '\u0000'
                }
                i++; continue
            }
            if (block > 0) {
                if (c == '/' && n == '*') { block++; out.append("  "); i += 2; continue }
                if (c == '*' && n == '/') { block--; out.append("  "); i += 2; continue }
                out.append(if (c == '\n') '\n' else ' '); i++; continue
            }
            if (c == '/' && n == '/') {
                while (i < src.length && src[i] != '\n') { out.append(' '); i++ }
                continue
            }
            if (c == '/' && n == '*') { block = 1; out.append("  "); i += 2; continue }
            if (c == '"' && n == '"' && i + 2 < src.length && src[i + 2] == '"') {
                quote = 'T'; out.append("   "); i += 3; continue
            }
            if (c == '"' || c == '\'') { quote = c; out.append(' '); i++; continue }
            out.append(c); i++
        }
        return out.toString()
    }
}
