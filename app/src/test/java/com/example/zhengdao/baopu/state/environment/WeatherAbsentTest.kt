// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu.state.environment

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 测试夹具：**只在 src/test**（1203 规则④，同 1187）。
 *
 * 这就是原来那个默认组合的真身——常温／无雨／灾种空。它在 src/main 里被注释成
 * 「装配层拿不到读数时给这个」，是把未知伪装成已测；搬到这里只当坏例子喂判据。
 * 它在 main 里一出现，WeatherSourceAssertTest 就红。
 */
// 1223：构造器私有后，测试夹具也只能走唯一工厂；这个「常温／无雨」仍只坏在 src/test。
internal val FIXTURE_CALM: WeatherSnapshot = WeatherSnapshot.of(
    WeatherReading.Measured(Temperature.MILD, Precipitation.NONE, null),
)!!

/**
 * 第一千二百零三批 · 缺读数一律 absent（R2／R3／R4）＋ F1／F2 两夹具。
 *
 * 三条纪律沿用 1187：
 * ① 每个判据都喂坏例子并断言红在**哪条码、哪句前缀**上；
 * ② 每条红都配负例（好例子不许红）——只写正例＝判据恒真；
 * ③ 断言取消息前缀的具体文句，不写「有红就算过」。
 */
class WeatherAbsentTest {

    private val absent = WeatherReading.Absent("装配层拿不到读数")

    // ── 夹具 F1：缺读数却出「常温·无雨」⇒ 红 ────────────────────────────────

    @Test
    fun `F1_缺读数却出常温无雨即红`() {
        val findings = WeatherGuard.absentProblems(listOf(FIXTURE_CALM.line()))
        val red = findings.filter { it.code == WeatherCodes.ABSENT_FILLED }
        assertEquals("必须恰好报一条", 1, red.size)
        assertEquals(WeatherVerdict.RED, red.single().verdict)
        assertTrue(
            "红要挂在「缺读数却出了档位」这条码上，前缀逐字",
            red.single().why.startsWith("缺读数却出了「常温·无雨」这类档位"),
        )
        // 两个维度都要点名：只报一个，另一个还能混过去。
        assertTrue(red.single().why, red.single().why.contains("常温"))
        assertTrue(red.single().why, red.single().why.contains("降水=无"))
    }

    @Test
    fun `F1_只出常温无雨四个字也算红`() {
        val hits = WeatherGuard.normalLookingHits("常温无雨")
        assertEquals(listOf("常温", "无雨"), hits)
        val red = WeatherGuard.absentProblems(listOf("常温无雨"))
            .filter { it.code == WeatherCodes.ABSENT_FILLED }
        assertEquals(1, red.size)
        assertTrue(red.single().why.contains("无雨"))
    }

    @Test
    fun `F1_只出一个档位标记也算红`() {
        val red = WeatherGuard.absentProblems(listOf("[天候]气温=常温：不冷不热"))
            .filter { it.code == WeatherCodes.ABSENT_FILLED }
        assertEquals(1, red.size)
        assertTrue(red.single().why.contains("气温=常温"))
        assertTrue("没出现的降水不许被点名", !red.single().why.contains("降水="))
    }

    @Test
    fun `F1_负例_不出行即过`() {
        assertEquals(emptyList<String>(), WeatherInject.lines(absent))
        val findings = WeatherGuard.absentProblems(WeatherInject.lines(absent))
        assertEquals(1, findings.size)
        assertEquals(WeatherCodes.OK_ABSENT, findings.single().code)
        assertEquals(WeatherVerdict.PASS, findings.single().verdict)
    }

    @Test
    fun `F1_负例_显式absent行即过`() {
        val note = WeatherInject.absentLine(absent)
        assertNotNull("缺读数必须能给出一行显式 absent", note)
        val findings = WeatherGuard.absentProblems(listOf(note!!))
        assertEquals(WeatherCodes.OK_ABSENT, findings.single().code)
        assertEquals(WeatherVerdict.PASS, findings.single().verdict)
    }

    // ── R2：缺读数 ⇒ Absent，绝不返回默认组合 ──────────────────────────────

    @Test
    fun `R2_缺读数_转换给null而不是常温无雨`() {
        assertNull("缺读数还敢给快照，就是把未知伪装成已测", WeatherSnapshot.of(absent))
        assertEquals(emptyList<String>(), WeatherInject.lines(absent))
    }

    @Test
    fun `R2_有读数_恰好一行档位`() {
        val reading = WeatherReading.Measured(Temperature.HOT, Precipitation.LIGHT, Disaster.DROUGHT)
        val lines = WeatherInject.lines(reading)
        assertEquals(1, lines.size)
        assertTrue(lines.single().startsWith(WeatherSnapshot.LINE_HEAD))
        assertTrue(lines.single().contains("热"))
        assertTrue(lines.single().contains("小雨"))
        assertNull("有读数时不许再挂 absent", WeatherInject.absentLine(reading))
        assertEquals(lines.single(), WeatherInject.receipt(reading))
    }

    @Test
    fun `R2_absent必须写清为什么`() {
        val thrown = runCatching { WeatherReading.Absent("  ") }.exceptionOrNull()
        assertTrue(thrown is IllegalArgumentException)
        assertTrue(thrown!!.message!!.startsWith("absent 必须写清为什么没有读数"))
    }

    // ── R3：缺一维不算 Measured ────────────────────────────────────────────

    @Test
    fun `F2_只有温度无降水即红`() {
        val red = WeatherGuard.partialProblems(Temperature.MILD, null)
            .filter { it.verdict == WeatherVerdict.RED }
        assertEquals(1, red.size)
        assertEquals(WeatherCodes.PARTIAL_MEASURED, red.single().code)
        assertTrue(red.single().why.startsWith("缺维度不算 Measured"))
        assertTrue(red.single().why.contains("降水"))
        assertTrue("温度是有的，不许被点成缺", !red.single().why.contains("缺气温"))

        // 可空入参走唯一收口：缺降水 ⇒ Absent，不产生档位行。
        val reading = WeatherReading.fromParts(Temperature.MILD, null)
        assertTrue(reading is WeatherReading.Absent)
        assertNull(WeatherSnapshot.of(reading))
        assertEquals(emptyList<String>(), WeatherInject.lines(reading))
    }

    @Test
    fun `F2_只有降水无温度即红`() {
        val red = WeatherGuard.partialProblems(null, Precipitation.NONE)
            .filter { it.verdict == WeatherVerdict.RED }
        assertEquals(WeatherCodes.PARTIAL_MEASURED, red.single().code)
        assertTrue(red.single().why.contains("缺「气温」"))
        val reading = WeatherReading.fromParts(null, Precipitation.NONE)
        assertTrue(reading is WeatherReading.Absent)
        assertEquals(emptyList<String>(), WeatherInject.lines(reading))
    }

    @Test
    fun `F2_两维全缺也只能是Absent`() {
        val red = WeatherGuard.partialProblems(null, null)
            .filter { it.verdict == WeatherVerdict.RED }
        assertEquals(1, red.size)
        assertTrue(red.single().why.contains("气温") && red.single().why.contains("降水"))
        val reading = WeatherReading.fromParts(null, null)
        assertTrue(reading is WeatherReading.Absent)
        assertTrue((reading as WeatherReading.Absent).why.contains("缺气温、降水读数"))
    }

    @Test
    fun `F2_负例_两维齐才算Measured`() {
        assertEquals(
            listOf(WeatherCodes.OK_READING),
            WeatherGuard.partialProblems(Temperature.MILD, Precipitation.NONE).map { it.code },
        )
        val reading = WeatherReading.fromParts(Temperature.MILD, Precipitation.NONE)
        assertTrue(reading is WeatherReading.Measured)
        assertEquals(1, WeatherInject.lines(reading).size)
        assertNull(WeatherInject.absentLine(reading))
        // 灾种空是「没有灾种」，不是「没测到」：测量态仍成立。
        assertEquals(null, (reading as WeatherReading.Measured).disaster)
    }

    @Test
    fun `R3_缺读数的回执是显式absent_一个档名都不带`() {
        val text = WeatherInject.receipt(absent)
        assertTrue("缺读数要显式写 absent：" + text, text.contains("absent"))
        assertTrue(text.startsWith(WeatherSnapshot.LINE_HEAD))
        assertEquals("缺读数的回执不许带档名", emptyList<String>(), WeatherGuard.gradeHits(text))
        assertEquals("缺读数的回执也不许带读数", emptyList<String>(), WeatherGuard.numericProblems(text))
    }

    @Test
    fun `R3_absent行也要过805与零数值两道闸`() {
        val thrown = runCatching { WeatherInject.absentLine(WeatherReading.Absent("等 45 分钟")) }
            .exceptionOrNull()
        assertTrue("absent 行里出现读数必须抛", thrown is IllegalArgumentException)
        assertTrue(thrown!!.message!!.startsWith("档位与影响只写档、不写读数"))
    }

    @Test
    fun `R3_看起来正常的那一对取自真相表`() {
        assertEquals(listOf("常温", "无雨"), WeatherGuard.NORMAL_LOOKING)
        assertEquals(listOf("常温"), WeatherGuard.normalLookingHits("气温=常温"))
        assertEquals(emptyList<String>(), WeatherGuard.normalLookingHits("本轮无读数"))
    }

    // ── R4：注入行无默认式 ─────────────────────────────────────────────────

    @Test
    fun `R4_缺读数的两条路都不带常温无雨`() {
        assertEquals(emptyList<String>(), WeatherInject.lines(absent))
        val note = WeatherInject.absentLine(absent)!!
        assertEquals(emptyList<String>(), WeatherGuard.normalLookingHits(note))
        assertEquals(emptyList<String>(), WeatherGuard.gradeHits(note))
        val findings = WeatherGuard.absentProblems(listOf(note))
        assertEquals(WeatherCodes.OK_ABSENT, findings.single().code)
        assertEquals(WeatherVerdict.PASS, findings.single().verdict)
    }
}
