package com.example.zhengdao.baopu.state.need

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第一千二百一十八批 · 越界即 absent，不夹（R1／R2／R5）。
 *
 * 三条纪律沿用本包老规矩：
 * ① 每个判据都喂**坏例子**，并断言断在哪一维上；
 * ② 每条红都配**负例**（合法值照常出档）——只写「越界为 null」＝判据可能恒 null；
 * ③ 断言取具体文句与具体档名，不写「有红就算过」。
 *
 * 三条负例：>档顶（150）／<0（-5）／NaN。NaN 是 1145 写法下最难看见的一条——
 * `Double.NaN.toInt()` 在 JVM 上给 0，正好是「饱」；1218 从入参类型上就把它挡住。
 */
class NeedNoClampTest {

    /** R2 的三条负例，一条都不许变成 Measured。 */
    private val outOfRange: List<Number> = listOf(150, -5, Double.NaN)

    // ── R1：三处 of() 不夹 ───────────────────────────────────────────────────

    @Test
    fun `R1_三处映射越界都给null`() {
        listOf(150, -5, Double.NaN).forEach { bad ->
            assertNull("饿档 " + bad + " 不该给档", HungerTier.of(bad))
            assertNull("歇回档 " + bad + " 不该给档", RecoverySpanTier.of(bad))
            assertNull("寒反应档 " + bad + " 不该给档", ThermalResponse.of(bad))
        }
        // 恰好越界一行：每维的 COUNT 是第一处「不在档序上」的整数。
        assertNull(HungerTier.of(HungerTier.COUNT))
        assertNull(RecoverySpanTier.of(RecoverySpanTier.COUNT))
        assertNull(ThermalResponse.of(ThermalResponse.COUNT))
    }

    @Test
    fun `R1_越界给null而不是端点档`() {
        // 1145 的老写法会把它拉回端点：负数 ⇒ 0 ⇒「饱」，150 ⇒ 顶档。
        assertNull(HungerTier.of(-5))
        assertNull(HungerTier.of(150))
        // 负例对照：端点本身是合法档，不许被顺手判死（否则判据恒 null 也全绿）。
        assertEquals(HungerTier.FULL, HungerTier.of(0))
        assertEquals(HungerTier.STARVING, HungerTier.of(HungerTier.COUNT - 1))
        assertEquals(RecoverySpanTier.SEVERAL_DAYS, RecoverySpanTier.of(RecoverySpanTier.COUNT - 1))
        assertEquals(ThermalResponse.NO_SHIVER, ThermalResponse.of(ThermalResponse.COUNT - 1))
    }

    @Test
    fun `R1_浮点不认_只要整数档序`() {
        // 3.0 是浮点读数，不是档序；「差不多等于 3」不行。
        assertNull(HungerTier.of(3.0))
        assertEquals(HungerTier.STARVING, HungerTier.of(3))
    }

    // ── R2：三条负例都不得产出 Measured ─────────────────────────────────────

    @Test
    fun `R2_三条负例均非Measured`() {
        outOfRange.forEach { bad ->
            val r = NeedReading.fromLevels(bad, 0, 0)
            assertFalse("饿档传 " + bad + " 仍产出了 Measured", r is NeedReading.Measured)
            assertTrue("越界要显式 absent", r is NeedReading.Absent)
            val why = (r as NeedReading.Absent).why
            assertTrue("理由要点名是哪一维：" + why, why.startsWith("档位对不上档序："))
            assertTrue("理由里要有饿档：" + why, why.contains("饿档"))
        }
    }

    @Test
    fun `R2_三维各自越界都不出Measured`() {
        outOfRange.forEach { bad ->
            listOf(
                NeedReading.fromLevels(bad, 0, 0),
                NeedReading.fromLevels(0, bad, 0),
                NeedReading.fromLevels(0, 0, bad),
            ).forEach { r -> assertTrue("有一维越界还给了 Measured：" + bad, r is NeedReading.Absent) }
        }
    }

    @Test
    fun `R2_负例_合法三整数照常Measured`() {
        // 若判据恒 absent，这条就红：它证明「不是一律不出档」，而是只对越界出手。
        val r = NeedReading.fromLevels(2, 1, 4)
        assertTrue(r is NeedReading.Measured)
        val m = r as NeedReading.Measured
        assertEquals(HungerTier.VERY_HUNGRY, m.hunger)
        assertEquals(RecoverySpanTier.HALF_DAY, m.rest)
        assertEquals(ThermalResponse.NO_SHIVER, m.thermal)
    }

    @Test
    fun `R2_缺测也走absent_与越界分得开`() {
        val missing = NeedReading.fromLevels(null, 0, 0) as NeedReading.Absent
        assertTrue(missing.why.contains("饿档缺测"))
        val over = NeedReading.fromLevels(150, 0, 0) as NeedReading.Absent
        assertTrue(over.why.contains("饿档越界"))
        assertFalse("缺测与越界不许混成一句：" + over.why, over.why.contains("缺测"))
    }

    // ── R5：1187 两态语义不动 ───────────────────────────────────────────────

    @Test
    fun `R5_越界给的absent能渲染_一个档名都不带`() {
        val reading = NeedReading.fromLevels(150, 0, 0)
        assertNull("越界不许给快照", NeedSnapshot.of(reading))
        assertEquals("越界不许出行", emptyList<String>(), NeedInject.lines(reading))
        val line = NeedInject.absentLine(reading)
        assertNotNull("越界也要能给一行显式 absent", line)
        assertTrue(line!!.contains("absent"))
        // absent 行要过零数值闸：越界理由里不许出现读数本身（否则这行渲染就抛）。
        assertEquals(emptyList<String>(), NeedGuard.normalLookingHits(line))
        assertEquals(emptyList<String>(), NeedGuard.numericProblems(line))
    }

    @Test
    fun `R5_1187两态原样_缺读数仍是null`() {
        val absent = NeedReading.Absent("装配层拿不到读数")
        assertNull(NeedSnapshot.of(absent))
        assertEquals(emptyList<String>(), NeedInject.lines(absent))
        assertEquals(NeedCodes.OK_ABSENT, NeedGuard.absentProblems(NeedInject.lines(absent)).single().code)
    }
}
