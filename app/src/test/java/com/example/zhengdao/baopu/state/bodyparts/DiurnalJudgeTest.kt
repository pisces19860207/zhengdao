// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百二十五批 · 判据测试：三档齐、日内双向、可回落、部位限定、文字三禁。
// 每个判定函数都喂坏例子——只测正例的门禁等于没有门禁。
package com.example.zhengdao.baopu.state.bodyparts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiurnalJudgeTest {

    private fun codes(findings: List<DiurnalFinding>): List<String> = findings.map { it.code }

    // ── P1 三档齐 ───────────────────────────────────────────────────────

    @Test
    fun `P1_三档各三档且闭集连续`() {
        assertEquals(3, StatureShift.entries.size)
        assertEquals(3, WeightShift.entries.size)
        assertEquals(3, SwellingTier.entries.size)
        assertEquals(listOf(0, 1, 2), StatureShift.entries.map { it.level })
        assertEquals(listOf(0, 1, 2), WeightShift.entries.map { it.level })
        assertEquals(listOf(0, 1, 2), SwellingTier.entries.map { it.level })
        assertEquals(StatureShift.MARKED, StatureShift.of(99))
        assertEquals(SwellingTier.NONE, SwellingTier.of(-3))
    }

    @Test
    fun `P1_表驱动行覆盖三档且方向单调`() {
        val rows = listOf(
            DiurnalCatalog.statureOf(StandingBand.BRIEF, LoadBand.NONE),
            DiurnalCatalog.statureOf(StandingBand.LONG, LoadBand.LIGHT),
            DiurnalCatalog.statureOf(StandingBand.EXTENDED, LoadBand.HEAVY),
        )
        assertEquals(listOf(0, 1, 2), rows.map { it.level })
    }

    @Test
    fun `P1_浮肿部位只有三处且手指最轻`() {
        assertEquals(listOf("小腿", "踝", "手指"), SwellingSite.entries.map { it.label })
        val extended = StandingBand.EXTENDED
        assertTrue(DiurnalCatalog.swellingOf(SwellingSite.CALF, extended).level >
            DiurnalCatalog.swellingOf(SwellingSite.FINGER, extended).level)
    }

    // ── P2 日内双向 ─────────────────────────────────────────────────────

    @Test
    fun `F1_晨零晚二_GREEN`() {
        val (morning, evening) = DiurnalFixtures.f1()
        assertEquals(0, morning.stature.level)
        assertEquals(2, evening.stature.level)
        assertTrue(evening.stature.level > morning.stature.level)
        assertTrue(evening.weight.level >= morning.weight.level)
        assertTrue("F1 应绿", DiurnalJudge.checkSpan(morning, evening).isEmpty())
    }

    @Test
    fun `F2_晚比晨低_RED_方向反`() {
        val (morning, evening) = DiurnalFixtures.f2()
        val found = codes(DiurnalJudge.checkSpan(morning, evening))
        assertTrue("方向反必须咬住 ${DiurnalJudge.CODE_STATURE_SWING}",
            found.contains(DiurnalJudge.CODE_STATURE_SWING))
        assertFalse("体重没倒退就不许给体重红", found.contains(DiurnalJudge.CODE_WEIGHT_SWING))
    }

    @Test
    fun `P2_体重倒退也要红`() {
        val morning = DiurnalReading(
            DayMoment.MORNING, StatureShift.NONE, WeightShift.MARKED,
            DiurnalFixtures.swell(0, 0, 0),
        )
        val evening = morning.copy(moment = DayMoment.EVENING, weight = WeightShift.NONE)
        val found = codes(DiurnalJudge.checkSpan(morning, evening))
        assertTrue(found.contains(DiurnalJudge.CODE_WEIGHT_SWING))
    }

    // ── P3 可回落 ───────────────────────────────────────────────────────

    @Test
    fun `F3_睡一觉仍二_RED_不可回落`() {
        val case = DiurnalFixtures.f3()
        val found = codes(DiurnalJudge.checkSpan(case.morning, case.evening, case.after, case.events))
        assertTrue("停在原档必须咬住 ${DiurnalJudge.CODE_NO_RECOVER}",
            found.contains(DiurnalJudge.CODE_NO_RECOVER))
    }

    @Test
    fun `F7_晨零晚一睡后归零_GREEN`() {
        val (morning, evening, after) = DiurnalFixtures.f7()
        assertTrue("F7 应绿", DiurnalJudge.checkSpan(
            morning, evening, after, listOf(DiurnalEvent.SLEEP),
        ).isEmpty())
    }

    @Test
    fun `P3_恢复事件真能把三档降下来`() {
        val evening = DiurnalReading(
            DayMoment.EVENING, StatureShift.MARKED, WeightShift.MARKED,
            DiurnalFixtures.swell(2, 2, 2),
        )
        // 三类恢复事件都降浮肿档（这是「不许永远肿着」的核心）。
        listOf(DiurnalEvent.REST, DiurnalEvent.SLEEP, DiurnalEvent.URINATE).forEach { event ->
            val after = DiurnalJudge.applyRecovery(evening, listOf(event))
            assertTrue("$event 浮肿须降",
                SwellingSite.entries.all { after.swelling.getValue(it).level < evening.swelling.getValue(it).level })
        }
        // 身高档只随休息/睡眠回落；排尿不改变脊柱负荷，故不降身高档。
        listOf(DiurnalEvent.REST, DiurnalEvent.SLEEP).forEach { event ->
            val after = DiurnalJudge.applyRecovery(evening, listOf(event))
            assertTrue("$event 身高档须降", after.stature.level < evening.stature.level)
        }
        // 体重档只随睡眠/排尿回落；单纯休息不排尿，故不降体重档。
        listOf(DiurnalEvent.SLEEP, DiurnalEvent.URINATE).forEach { event ->
            val after = DiurnalJudge.applyRecovery(evening, listOf(event))
            assertTrue("$event 体重档须降", after.weight.level < evening.weight.level)
        }
        val rest = DiurnalJudge.applyRecovery(evening, listOf(DiurnalEvent.REST))
        val urine = DiurnalJudge.applyRecovery(evening, listOf(DiurnalEvent.URINATE))
        assertEquals(evening.weight.level, rest.weight.level)
        assertEquals(evening.stature.level, urine.stature.level)
    }

    @Test
    fun `P3_非恢复事件不许降档`() {
        val evening = DiurnalReading(
            DayMoment.EVENING, StatureShift.MARKED, WeightShift.MARKED,
            DiurnalFixtures.swell(2, 2, 2),
        )
        assertEquals(evening, DiurnalJudge.applyRecovery(evening, listOf(DiurnalEvent.MEAL)))
    }

    @Test
    fun `P3_回落判据负例_只降一档不够也要红`() {
        val case = DiurnalFixtures.f3()
        // 身高档降到 1，但仍高于期望的 0（期望档由 applyRecovery 算）；浮肿停在 2。
        val partial = case.evening.copy(
            stature = StatureShift.of(1),
            weight = WeightShift.of(0),
            swelling = DiurnalFixtures.swell(2, 2, 2),
        )
        val found = codes(DiurnalJudge.checkSpan(case.morning, case.evening, partial, case.events))
        assertTrue("降不到位必须红", found.contains(DiurnalJudge.CODE_NO_RECOVER))
    }

    // ── P5/P6 文字三禁 ──────────────────────────────────────────────────

    @Test
    fun `F5_医学推断_RED`() {
        val found = codes(DiurnalJudge.checkText(DiurnalFixtures.F5_MEDICAL))
        assertTrue("脏器推断必须咬住 ${DiurnalJudge.CODE_MEDICAL}",
            found.contains(DiurnalJudge.CODE_MEDICAL))
        assertTrue("命中一条即可", found.size == 1)
    }

    @Test
    fun `F6_浮肿上脸_RED_部位超限`() {
        val found = codes(DiurnalJudge.checkText(DiurnalFixtures.F6_FACE))
        assertTrue("部位超限必须咬住 ${DiurnalJudge.CODE_SITE}",
            found.contains(DiurnalJudge.CODE_SITE))
    }

    @Test
    fun `P6_合规描述_GREEN`() {
        assertTrue("只写外观的说法应绿",
            DiurnalJudge.checkText(DiurnalFixtures.OK_DESCRIPTION).isEmpty())
    }

    @Test
    fun `P5_数值与回写也红`() {
        assertEquals(DiurnalJudge.CODE_MEASURE,
            codes(DiurnalJudge.checkText("腿长三十厘米")).first())
        assertEquals(DiurnalJudge.CODE_FEEDBACK,
            codes(DiurnalJudge.checkText("身高档改体型")).first())
    }

    @Test
    fun `P5_判定函数的红分支都喂过坏例子`() {
        // 这一条防止有人把 checkText 改成恒返回空表——四条坏例子各出各的红。
        val bads = listOf(
            DiurnalFixtures.F5_MEDICAL to DiurnalJudge.CODE_MEDICAL,
            DiurnalFixtures.F6_FACE to DiurnalJudge.CODE_SITE,
            "腰围三十厘米" to DiurnalJudge.CODE_MEASURE,
            "体重档改尺寸" to DiurnalJudge.CODE_FEEDBACK,
        )
        bads.forEach { (text, code) ->
            assertTrue("$text 必须出 $code", codes(DiurnalJudge.checkText(text)).contains(code))
        }
    }

    // ── 出口 ────────────────────────────────────────────────────────────

    @Test
    fun `唯一出口_三档齐且带来源`() {
        val (morning, evening, after) = DiurnalFixtures.f7()
        val sheet = DiurnalSheet.of(evening)
        val line = sheet.line()
        assertTrue(line.contains("身高档="))
        assertTrue(line.contains("体重档="))
        assertTrue(line.contains("浮肿="))
        assertTrue(line.contains(DIURNAL_AS_OF))
        assertFalse(line.contains("晨0") || line.contains("晚1"))
        assertTrue(morning.moment == DayMoment.MORNING && after.moment == DayMoment.MORNING)
    }

    @Test
    fun `出口_坏记述构造即抛`() {
        var threw = false
        try {
            DiurnalSheet.of(
                DiurnalFixtures.f7().second,
                note = DiurnalFixtures.F5_MEDICAL,
            )
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("记述里的脏器推断必须在构造期就拦下", threw)
    }

    @Test
    fun `出口_漏一个部位构造即抛`() {
        var threw = false
        try {
            DiurnalReading(DayMoment.EVENING, StatureShift.NONE, WeightShift.NONE,
                mapOf(SwellingSite.CALF to SwellingTier.NONE))
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
    }
}
