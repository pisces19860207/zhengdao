// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 阶段一判据：R1 13 区色卡齐（区顺序＝body-zones）、R2 三轴标尺齐且缺档斜纹。
package com.example.zhengdao.baopu.projection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectionSwatchTest {

    @Test
    fun R1_十三区按body_zones顺序_每块有hex与区名() {
        val doc = ProjectionFixtures.doc()
        val zones = ProjectionFixtures.zones
        assertEquals(13, zones.size)
        val order = Regex("data-zone=\"([a-z]+)\"").findAll(doc.html).map { it.groupValues[1] }.toList()
        assertEquals(zones.map { it.id }, order.take(13))
        for (z in zones) assertTrue("缺区：${z.name}", doc.html.contains(">${z.name}</text>"))
        assertEquals(13, ProjectionFixtures.countOf(doc.html, "class=\"swatch\""))
        assertTrue(doc.html.contains("data-swatch-count=\"13\""))
        assertTrue(doc.html.contains("data-swatch-filled=\"13\""))
        assertTrue(doc.html.contains("#c89a7a"))
        assertTrue(doc.html.contains("#a86a5a"))
    }

    @Test
    fun R1_卡里没色的区画斜纹与破折号_不补默认色() {
        val missing = setOf("glans", "scrotum", "mons")
        val v = ProjectionFixtures.values(zoneHex = ProjectionFixtures.colors(missing))
        val html = ProjectionFixtures.doc(v).html
        assertTrue(html.contains("data-swatch-filled=\"10\""))
        for (id in missing) {
            val block = ProjectionFixtures.slice(html, "data-zone=\"$id\"", "</g>")
            assertTrue("$id 没画斜纹", block.contains("url(#hatch)"))
            assertTrue("$id 没写破折号", block.contains(">—</text>"))
        }
        val shaft = ProjectionFixtures.slice(html, "data-zone=\"shaft\"", "</g>")
        assertFalse(shaft.contains("url(#hatch)"))
    }

    @Test
    fun R2_三轴标尺齐_档名与卡逐字相等() {
        val doc = ProjectionFixtures.doc()
        for (key in listOf("frame", "muscle", "fat")) {
            assertTrue("缺轴 $key", doc.html.contains("data-axis=\"$key\""))
            assertTrue(doc.html.contains("data-axis=\"$key\" data-missing=\"0\""))
        }
        assertTrue(doc.html.contains("data-value=\"中\""))
        assertTrue(doc.html.contains("骨架"))
        assertTrue(doc.html.contains("肌肉"))
        assertTrue(doc.html.contains("体脂"))
    }

    @Test
    fun R2_缺档画斜纹_条上不落任何默认位置() {
        val v = ProjectionFixtures.values(frame = null, muscle = null, fat = null)
        val html = ProjectionFixtures.doc(v).html
        for (key in listOf("frame", "muscle", "fat")) {
            val block = ProjectionFixtures.slice(html, "<g class=\"axis\" data-axis=\"$key\"", "</g>")
            assertTrue("$key 应是缺", block.contains("data-missing=\"1\""))
            assertTrue("$key 没画斜纹", block.contains("url(#hatch)"))
            assertTrue("$key 没写破折号", block.contains("—（卡里没填）"))
            assertFalse("$key 不许画档位条", block.contains("#9ca3af"))
        }
    }

    @Test
    fun R1_色值不合法也按缺画_不硬塞字符串() {
        val bad = ProjectionFixtures.colors() + ("shaft" to "#12345")
        val html = ProjectionFixtures.doc(ProjectionFixtures.values(zoneHex = bad)).html
        val block = ProjectionFixtures.slice(html, "data-zone=\"shaft\"", "</g>")
        assertTrue(block.contains("url(#hatch)"))
        assertTrue(block.contains(">—</text>"))
    }
}
