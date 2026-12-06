// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu.state.environment

import com.example.zhengdao.baopu.state.wording.WordingGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第一千一百四十四批 · R1–R5 判据定向单测＋ F1/F2/F3 三夹具。
 *
 * 纪律：每条判据都喂**负例**（好例子不红），不是只写「坏例子红」——
 * 只写正例的判据把红分支整段删掉照样全绿，等于没判。
 */
class WeatherGuardTest {

    /** 一份最小可过 R1／R5 的假源码（只含声明形状，不含真表）。 */
    private val goodShape = listOf(
        "internal enum class Temperature(",
        "internal enum class Precipitation(",
        "internal enum class Disaster(",
        "val level: Int",
        "val label: String",
        "const val COUNT: Int",
        "fun of(level: Int)",
        "WEATHER_SOURCE",
        "第一千一百四十四批",
    ).joinToString("\n")

    // ── R1 三维齐 ────────────────────────────────────────────────────────────

    @Test
    fun `R1_三维齐即过码`() {
        val f = WeatherGuard.nameProblems(goodShape)
        assertEquals(listOf(WeatherCodes.OK_DIMS, WeatherCodes.OK_657), f.map { it.code })
        assertTrue(f.all { it.verdict == WeatherVerdict.PASS })
    }

    @Test
    fun `R1_缺一维即红点名`() {
        val bad = goodShape.replace("internal enum class Disaster(", "internal enum class DisasterExtra(")
        val f = WeatherGuard.nameProblems(bad)
        assertEquals(WeatherCodes.DIM_MISSING, f.first { it.verdict == WeatherVerdict.RED }.code)
        assertTrue(f.first { it.verdict == WeatherVerdict.RED }.why.contains("Disaster"))
        assertEquals(emptyList<Any>(), f.filter { it.verdict == WeatherVerdict.RED }
            .filterNot { it.code == WeatherCodes.DIM_MISSING })
    }

    // ── R2 每档一句 ──────────────────────────────────────────────────────────

    @Test
    fun `R2_气温与降水每档两句_过码齐`() {
        assertEquals(listOf(WeatherCodes.OK_TEMP), WeatherGuard.tempProblems().map { it.code })
        assertEquals(listOf(WeatherCodes.OK_RAIN), WeatherGuard.rainProblems().map { it.code })
    }

    @Test
    fun `R2_灾种七标签过闸_不误伤光标签`() {
        listOf("旱", "涝", "霜冻", "冰雹", "大风", "蝗", "地震").forEach { tag ->
            val f = WeatherGuard.disasterProblems(tag)
            assertEquals(tag, listOf(WeatherCodes.OK_TAG), f.map { it.code })
            assertEquals(tag, emptyList<Any>(), f.filter { it.verdict == WeatherVerdict.RED })
        }
        assertEquals(listOf(WeatherCodes.OK_TAG), WeatherGuard.disasterTableProblems().map { it.code })
    }

    // ── F1 气温写「35℃」 ⇒ R3 红 ──────────────────────────────────────────────

    @Test
    fun `F1_气温写35摄氏度即红`() {
        val bad = "酷热：35℃，午后不能下地"
        val hits = WeatherGuard.numericProblems(bad)
        assertTrue(hits.toString(), hits.contains("数字:3"))
        assertTrue(hits.toString(), hits.contains("数字:5"))
        assertTrue(hits.toString(), hits.contains("\u2103"))
        assertTrue(hits.toString(), hits.size >= 3)
        // 红在哪条判据：不能只报「有红」，必须咬气温档位行的 NUMERIC_LEAK。
        val red = WeatherGuard.tempLineProblems(bad).filter { it.verdict == WeatherVerdict.RED }
        assertEquals(WeatherCodes.NUMERIC_LEAK, red.single().code)
        assertTrue(red.single().why, red.single().why.contains("只写体感与后果"))
        // 降水侧镜像也咬同一条码。
        val rain = WeatherGuard.rainLineProblems("大雨：土路成泥，板车走不了")
        assertEquals(WeatherCodes.OK_RAIN, rain.single().code)
    }

    @Test
    fun `F1_负例_体感句无温度数字即不红`() {
        val good = Temperature.entries.map { WeatherGuard.tempLine(it) }
        good.forEach { line ->
            assertEquals(line, emptyList<Any>(), WeatherGuard.numericProblems(line))
        }
    }

    // ── F2 改了 657 风级档 ⇒ R4 红 ───────────────────────────────────────────

    @Test
    fun `F2_改了657风级档即红`() {
        val windPath = WeatherCatalog.W657_CANARY.keys.first { it.endsWith("WindTable.kt") }
        val goodAll = WeatherCatalog.W657_CANARY.mapValues { (_, anchors) -> anchors.joinToString("\n") }
        val before = WeatherGuard.canary657(goodAll)
        assertEquals(listOf(WeatherCodes.OK_657), before.map { it.code })

        val after = WeatherGuard.canary657(
            goodAll + (windPath to goodAll[windPath]!!.replace("b <= 3 -> \"微风\"", "b <= 4 -> \"微风\"")),
        )
        val red = after.filter { it.verdict == WeatherVerdict.RED }
        assertEquals("F2 必须咬 OVERRIDE_657", WeatherCodes.OVERRIDE_657, red.single().code)
        assertTrue(red.single().why, red.single().why.contains("风级") || red.single().why.contains("657"))
    }

    @Test
    fun `F2_负例_657三处档位行原样即不红`() {
        val all = WeatherCatalog.W657_CANARY.mapValues { (_, anchors) -> anchors.joinToString("\n") }
        val f = WeatherGuard.canary657(all)
        assertEquals(listOf(WeatherCodes.OK_657), f.map { it.code })
        assertEquals(emptyList<Any>(), f.filter { it.verdict == WeatherVerdict.RED })
    }

    // ── F3 灾种带概率/成因 ⇒ R2 口径红 ────────────────────────────────────────

    @Test
    fun `F3_灾种带概率即红`() {
        val bad = WeatherGuard.disasterProblems("旱：概率三成，因副高偏强")
        val red = bad.filter { it.verdict == WeatherVerdict.RED }
        assertEquals(WeatherCodes.DISASTER_HAS_CAUSE, red.single().code)
        assertTrue(red.single().why, red.single().why.contains("只作标签"))
    }

    @Test
    fun `F3_灾种带成因即红`() {
        val bad = WeatherGuard.disasterProblems("蝗：成因是干旱")
        assertEquals(WeatherCodes.DISASTER_HAS_CAUSE, bad.first { it.verdict == WeatherVerdict.RED }.code)
    }

    @Test
    fun `F3_负例_七标签全过不误伤`() {
        Disaster.entries.forEach { d ->
            assertEquals(d.label, emptyList<Any>(), WeatherGuard.disasterProblems(d.label)
                .filter { it.verdict == WeatherVerdict.RED })
        }
    }

    // ── R5 与 1142 同批风格 ──────────────────────────────────────────────────

    @Test
    fun `R5_同批风格过码`() {
        assertEquals(listOf(WeatherCodes.OK_STYLE), WeatherGuard.styleProblems(goodShape).map { it.code })
    }

    @Test
    fun `R5_缺COUNT规模锁即红`() {
        val bad = goodShape.replace("const val COUNT: Int", "const val COUNTX: Int")
        val red = WeatherGuard.styleProblems(bad).filter { it.verdict == WeatherVerdict.RED }
        assertEquals(WeatherCodes.STYLE_MISMATCH, red.single().code)
        assertTrue(red.single().why, red.single().why.contains("COUNT"))
    }

    // ── 汇总 ──────────────────────────────────────────────────────────────────

    @Test
    fun `汇总_三态计数与红码清单自洽`() {
        val findings = WeatherGuard.checkAll(
            source = goodShape,
            w657Sources = WeatherCatalog.W657_CANARY.mapValues { (_, a) -> a.joinToString("\n") },
        )
        assertTrue("每条判据的码都须在在册清单里", findings.all { it.code in WeatherCodes.ALL })
        assertTrue(findings.isNotEmpty())
        assertEquals("过=" + findings.count { it.verdict == WeatherVerdict.PASS } +
            " 须核=" + findings.count { it.verdict == WeatherVerdict.WARN } +
            " 红=" + findings.count { it.verdict == WeatherVerdict.RED }, WeatherGuard.summary(findings))
        assertEquals(0, findings.count { it.verdict == WeatherVerdict.RED })
    }

    @Test
    fun `剥注释_正例反例都在_声明算注释不算`() {
        val comment = "// internal enum class Temperature(val level: Int)\ninternal enum class Precipitation("
        val stripped = TestStrip.strip(comment)
        assertEquals(listOf("Precipitation"), WeatherGuard.declaredNames(stripped))
        assertTrue("解析器不是恒空", "Temperature" !in WeatherGuard.declaredNames(stripped))
        // 正例对照：同一个名字写成声明必须被认出来。
        assertTrue("Temperature" in WeatherGuard.declaredNames("internal enum class Temperature("))
        // 嵌套块注释也要剥干净。
        assertEquals(emptyList<Any>(), WeatherGuard.declaredNames(TestStrip.strip("/* 外 /* 内 */ internal enum class Disaster( */")))
    }

    // ── 805 文字口径闸（真源 WordingGate）在天候出口上仍有牙 ────────────────────

    @Test
    fun `805_出口带长度单位或判定词即抛_干净出口不抛`() {
        val ok = WeatherFinding(WeatherVerdict.PASS, WeatherCodes.OK_TEMP, "气温档只写体感与后果")
        assertTrue("干净出口不该抛", ok.line().contains(WeatherCodes.OK_TEMP))

        val measure = runCatching {
            WeatherFinding(WeatherVerdict.PASS, WeatherCodes.OK_TEMP, "约三厘米")
        }.exceptionOrNull()
        assertTrue("带长度单位必须抛", measure is IllegalArgumentException)
        assertTrue(
            "消息须来自度量闸：${measure?.message}",
            measure!!.message!!.startsWith(WordingGate.MEASURE_REJECT),
        )

        val diag = runCatching {
            WeatherFinding(WeatherVerdict.PASS, WeatherCodes.OK_TEMP, "疑似异常")
        }.exceptionOrNull()
        assertTrue("带判定词必须抛", diag is IllegalArgumentException)
        assertTrue(
            "消息须来自判定词闸：${diag?.message}",
            diag!!.message!!.startsWith(WordingGate.DIAGNOSIS_REJECT),
        )
    }
}

/** 测试侧的剥注释器（与生产侧隔离：生产不放这份状态机，避免 detekt 圈复杂度顶墙）。 */
private object TestStrip {
    fun strip(src: String): String {
        var out = ""
        var i = 0
        var depth = 0
        var quote = '\u0000'
        var esc = false
        while (i < src.length) {
            val c = src[i]
            val n = if (i + 1 < src.length) src[i + 1] else '\u0000'
            if (esc) { if (quote != '\u0000') out += c; esc = false; i++; continue }
            if (quote != '\u0000' && c == '\\') { out += c; esc = true; i++; continue }
            if (quote != '\u0000') { out += c; if (c == quote) quote = '\u0000'; i++; continue }
            if (depth > 0) {
                if (c == '/' && n == '*') { depth++; i += 2; continue }
                if (c == '*' && n == '/') { depth--; i += 2; continue }
                i++
                continue
            }
            if (c == '/' && n == '/') { while (i < src.length && src[i] != '\n') i++; continue }
            if (c == '/' && n == '*') { depth = 1; i += 2; continue }
            if (c == '"' || c == '\'') { quote = c; out += c; i++; continue }
            out += c
            i++
        }
        return out
    }
}
