package com.example.zhengdao.baopu.state.need

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 测试夹具：**只在 src/test**（1187 规则②）。
 *
 * 这就是原来那个 `CALM` 的真身——饱／一刻钟／打寒战。它在 src/main 里是「缺读数时给这个」的
 * 兜底值（把未知伪装成已测）；搬到这里之后，它只干一件事：**当坏例子喂判据**。
 * 它在 main 里一出现，[NeedSourceAssertTest] 就红。
 */
internal val FIXTURE_CALM: NeedSnapshot = NeedSnapshot(
    hunger = HungerTier.FULL,
    rest = RecoverySpanTier.QUARTER,
    thermal = ThermalResponse.SHIVER,
)

/**
 * 第一千一百八十七批 · 缺读数＝absent 的对拍（R2／R3）与夹具 F1。
 *
 * 三条纪律沿用本包的老规矩：
 * ① 每个判据都喂**坏例子**并断言红在**哪条码、哪句前缀**上；
 * ② 每条红都配**负例**（好例子不许红）——只写正例＝判据恒真；
 * ③ 断言取消息前缀的具体文句，不写「有红就算过」。
 */
class NeedAbsentTest {

    private val absent = NeedReading.Absent("装配层拿不到读数")

    // ── 夹具 F1：缺读数却出「饱／一刻钟／打寒战」⇒ 红 ──────────────────────

    @Test
    fun `F1_缺读数却出饱一刻钟打寒战即红`() {
        val findings = NeedGuard.absentProblems(listOf(FIXTURE_CALM.line()))
        val red = findings.filter { it.code == NeedCodes.ABSENT_FILLED }
        assertEquals("必须恰好报一条", 1, red.size)
        assertEquals(NeedVerdict.RED, red.single().verdict)
        assertTrue(
            "红要挂在「缺读数却出了看起来正常的档名」这条码上，前缀逐字",
            red.single().why.startsWith("缺读数却出了「看起来正常」的档名"),
        )
        // 三个都要点名：只报一个就停下，剩下两个还能混过去。
        listOf("饱", "一刻钟", "打寒战").forEach {
            assertTrue("理由里没点名「" + it + "」：" + red.single().why, red.single().why.contains(it))
        }
    }

    @Test
    fun `F1_只出一个看起来正常的档名也算红`() {
        // 缺读数时哪怕只写回一维真值，整行就已经在冒充读数了。
        val findings = NeedGuard.absentProblems(listOf("[饥·歇回·寒] 饿档=饱（肚子踏实）"))
        val red = findings.filter { it.code == NeedCodes.ABSENT_FILLED }
        assertEquals(1, red.size)
        assertTrue(red.single().why.contains("饱"))
        assertTrue("没出现的档名不许被点名", !red.single().why.contains("一刻钟"))
    }

    @Test
    fun `F1_负例_不出行即过`() {
        assertEquals(emptyList<String>(), NeedInject.lines(absent))
        val findings = NeedGuard.absentProblems(NeedInject.lines(absent))
        assertEquals(1, findings.size)
        assertEquals(NeedCodes.OK_ABSENT, findings.single().code)
        assertEquals(NeedVerdict.PASS, findings.single().verdict)
    }

    @Test
    fun `F1_负例_显式absent行即过`() {
        val note = NeedInject.absentLine(absent)
        assertNotNull("缺读数必须能给出一行显式 absent", note)
        val findings = NeedGuard.absentProblems(listOf(note!!))
        assertEquals(NeedCodes.OK_ABSENT, findings.single().code)
        assertEquals(NeedVerdict.PASS, findings.single().verdict)
    }

    // ── R2：缺读数 ⇒ absent，绝不返回默认组合 ──────────────────────────────

    @Test
    fun `R2_缺读数_转换给null而不是默认组合`() {
        assertNull("缺读数还敢给快照，就是把未知伪装成已测", NeedSnapshot.of(absent))
        assertEquals(emptyList<String>(), NeedInject.lines(absent))
    }

    @Test
    fun `R2_有读数_恰好一行档位`() {
        val reading = NeedReading.Measured(HungerTier.VERY_HUNGRY, RecoverySpanTier.HALF_DAY, ThermalResponse.TREMBLE)
        val lines = NeedInject.lines(reading)
        assertEquals(1, lines.size)
        assertTrue(lines.single().startsWith(NeedSnapshot.LINE_HEAD))
        assertTrue(lines.single().contains("很饿"))
        // 有读数时不许再挂 absent：两边同时出，就是又拿「没测到」糊在「测到了」上。
        assertNull(NeedInject.absentLine(reading))
        assertEquals(lines.single(), NeedInject.receipt(reading))
    }

    @Test
    fun `R2_absent必须写清为什么`() {
        val thrown = runCatching { NeedReading.Absent("  ") }.exceptionOrNull()
        assertTrue(thrown is IllegalArgumentException)
        assertTrue(thrown!!.message!!.startsWith("absent 必须写清为什么没有读数"))
    }

    // ── R3：无读数时不出现「看起来正常」的值 ────────────────────────────────

    @Test
    fun `R3_缺读数的回执是显式absent_一个档名都不带`() {
        val text = NeedInject.receipt(absent)
        assertTrue("缺读数要显式写 absent：" + text, text.contains("absent"))
        assertTrue(text.startsWith(NeedSnapshot.LINE_HEAD))
        assertEquals("缺读数的回执不许带档名", emptyList<String>(), NeedGuard.normalLookingHits(text))
        assertEquals("缺读数的回执也不许带读数", emptyList<String>(), NeedGuard.numericProblems(text))
    }

    @Test
    fun `R3_absent行也要过805与零数值两道闸`() {
        // why 里带读数（「歇 45 分钟」）必须当场被拦：absent 是「没有读数」，不是「读数换个说法」。
        val thrown = runCatching { NeedInject.absentLine(NeedReading.Absent("歇 45 分钟")) }.exceptionOrNull()
        assertTrue("absent 行里出现读数必须抛", thrown is IllegalArgumentException)
        assertTrue(thrown!!.message!!.startsWith("档位与现象只写档、不写读数"))
    }

    @Test
    fun `R3_看起来正常的档名就是表里那三个`() {
        // 尺子取自唯一真相表：改表则尺子跟着改，不会漏一格。
        assertEquals(listOf("饱", "一刻钟", "打寒战"), NeedGuard.NORMAL_LOOKING)
        assertEquals(listOf("饱"), NeedGuard.normalLookingHits("饿档=饱"))
        assertEquals(emptyList<String>(), NeedGuard.normalLookingHits("极饿"))
    }
}
