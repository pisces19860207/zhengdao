// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu.state.environment

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 第一千一百四十四批 · 三维档表（6/6/7）与出口行的定向单测。 */
class WeatherCatalogTest {

    @Test
    fun `R1_三维档数齐且档名按派工单序`() {
        assertEquals(listOf("严寒", "冷", "凉", "常温", "热", "酷热"), Temperature.entries.map { it.label })
        assertEquals(listOf("无", "小雨", "中雨", "大雨", "暴雨", "雪"), Precipitation.entries.map { it.label })
        assertEquals(listOf("旱", "涝", "霜冻", "冰雹", "大风", "蝗", "地震"), Disaster.entries.map { it.label })
        assertEquals(6, Temperature.COUNT)
        assertEquals(6, Precipitation.COUNT)
        assertEquals(7, Disaster.COUNT)
    }

    @Test
    fun `R1_三档序号连续且of可回读`() {
        Temperature.entries.forEach { assertEquals(it, Temperature.of(it.level)) }
        Precipitation.entries.forEach { assertEquals(it, Precipitation.of(it.level)) }
        Disaster.entries.forEach { assertEquals(it, Disaster.of(it.level)) }
        assertEquals((0 until Temperature.COUNT).toList(), Temperature.entries.map { it.level })
        assertEquals((0 until Precipitation.COUNT).toList(), Precipitation.entries.map { it.level })
        assertEquals((0 until Disaster.COUNT).toList(), Disaster.entries.map { it.level })
    }

    @Test
    fun `R2_气温六档每档体感与后果各一句`() {
        Temperature.entries.forEach { t ->
            assertTrue("气温「" + t.label + "」缺体感", t.feels.isNotBlank())
            assertTrue("气温「" + t.label + "」缺后果", t.after.isNotBlank())
            assertTrue("档位行须含体感＋后果", WeatherCatalog.tempLine(t).contains(t.feels))
            assertTrue("档位行须含体感＋后果", WeatherCatalog.tempLine(t).contains(t.after))
        }
    }

    @Test
    fun `R2_降水六档每档通行与劳作各一句`() {
        Precipitation.entries.forEach { p ->
            assertTrue("降水「" + p.label + "」缺通行", p.travel.isNotBlank())
            assertTrue("降水「" + p.label + "」缺劳作", p.labor.isNotBlank())
            assertTrue("档位行须含通行＋劳作", WeatherCatalog.rainLine(p).contains(p.travel))
            assertTrue("档位行须含通行＋劳作", WeatherCatalog.rainLine(p).contains(p.labor))
        }
    }

    @Test
    fun `R2_灾种七枚只作标签_无概率无成因`() {
        Disaster.entries.forEach { d ->
            assertEquals(d.label, WeatherCatalog.disasterLine(d))
            assertEquals("灾种标签不得带概率或成因", emptyList<Any>(),WeatherGuard.disasterProblems(d.label)
                .filter { it.verdict == WeatherVerdict.RED })
        }
    }

    @Test
    fun `R3_整张档位表逐档零数值`() {
        val text = WeatherGuard.catalogText()
        assertEquals(emptyList<Any>(),WeatherGuard.digitHits(text))
        assertEquals(emptyList<Any>(),WeatherGuard.unitHits(text))
        assertEquals(emptyList<Any>(),WeatherGuard.numericProblems(WeatherGuard.catalogText()))
    }

    @Test
    fun `R3_零数值闸真的会抛`() {
        val bad = "酷热：" + "35" + "\u2103" + "，午后不能下地"
        try {
            WeatherGuard.rejectNumeric(bad)
            org.junit.Assert.fail("零数值闸没抛")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty(), e.message!!.contains("只写档、不写读数"))
        }
    }

    @Test
    fun `出口_气温降水灾种全组合过闸且逐档可回读`() {
        var n = 0
        Temperature.entries.forEach { t ->
            Precipitation.entries.forEach { p ->
                (listOf(null) + Disaster.entries).forEach { d ->
                    val snap = WeatherSnapshot.of(WeatherReading.Measured(t, p, d))!!
                    val line = snap.line()
                    assertTrue(line, line.contains(t.label))
                    assertTrue(line, line.contains(p.label))
                    assertTrue(line, line.contains(d?.label ?: "无"))
                    n++
                }
            }
        }
        assertEquals(6 * 6 * 8, n)
    }

    @Test
    fun `出口_常温无降水无灾种只在测试夹具里`() {
        // 1203：这组值不再是生产默认快照（WeatherSnapshot.CALM 已删除），
        // 只作为坏例子活在 src/test 的 FIXTURE_CALM 里。
        assertEquals(Temperature.MILD, FIXTURE_CALM.temperature)
        assertEquals(Precipitation.NONE, FIXTURE_CALM.precipitation)
        assertEquals(null, FIXTURE_CALM.disaster)
        assertEquals("无", FIXTURE_CALM.disasterLabel())
        assertEquals("[天候]", WeatherSnapshot.LINE_HEAD)
    }
}
