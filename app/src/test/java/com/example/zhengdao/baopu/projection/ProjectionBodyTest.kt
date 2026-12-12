// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 阶段二判据：R3 剪影能看出高矮胖瘦、R4 头身比网格有身高标线、R5 火柴人只有站姿。
// 说明：这里喂的是「660 的输出样例」（cm），验的是**渲染会不会随尺寸变**；
// 卡→660 的换算在桥里，由 App 侧单测核（报告已写明这道分界）。
package com.example.zhengdao.baopu.projection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectionBodyTest {

    @Test
    fun R3_高矮胖瘦在剪影上分得出来() {
        val thin = ProjectionFixtures.doc(ProjectionFixtures.values(body = ProjectionFixtures.thin())).html
        val fat = ProjectionFixtures.doc(ProjectionFixtures.values(body = ProjectionFixtures.fat())).html
        val muscular = ProjectionFixtures.doc(ProjectionFixtures.values(body = ProjectionFixtures.muscular())).html
        for (html in listOf(thin, fat, muscular)) {
            assertTrue(html.contains("data-body=\"1\""))
            assertTrue(html.contains("id=\"body-front\""))
            assertTrue(html.contains("id=\"body-side\""))
        }
        val wThin = attr(thin, "data-waist-cm")
        val wFat = attr(fat, "data-waist-cm")
        val hThin = attr(thin, "data-height-cm")
        val hFat = attr(fat, "data-height-cm")
        assertTrue("胖的腰应更宽：$wFat vs $wThin", wFat > wThin)
        assertTrue("高个应更高：$hThin vs $hFat", hThin > hFat)
        assertTrue("壮实与瘦高应有不同腰宽", attr(muscular, "data-waist-cm") > wThin)
    }

    @Test
    fun R4_头身比网格有身高标线_条数与头身比一致() {
        val shape = ProjectionFixtures.shape(175.0, 28.0, 44.0)
        val html = ProjectionFixtures.doc(ProjectionFixtures.values(body = shape)).html
        val grid = ProjectionFixtures.slice(html, "<g id=\"head-grid\"", "</g>")
        assertTrue(grid.contains("肩 "))
        assertTrue(grid.contains("髋 "))
        assertTrue(grid.contains("头顶 "))
        assertTrue(grid.contains("0cm（地面）"))
        assertTrue(grid.contains("stroke-dasharray"))
        assertEquals(ProjectionBody.headCount(shape), ProjectionFixtures.countOf(grid, " 头</text>"))
        assertTrue("头身比读数应是 7.75 这一档", html.contains("头身比 7.75"))
    }

    @Test
    fun R5_火柴人只有站姿_其它姿态一个都没有() {
        val html = ProjectionFixtures.doc().html
        val stick = ProjectionFixtures.slice(html, "<g id=\"stick\"", "</g>")
        assertTrue(stick.contains("data-pose=\"stand\""))
        assertTrue(stick.contains("<line"))
        assertTrue(stick.contains("<circle"))
        for (pose in listOf("sit", "squat", "walk", "run", "lie")) {
            assertFalse("出现未授权的姿态 $pose", stick.contains("data-pose=\"$pose\""))
        }
        assertTrue(html.contains("data-pose-limit=\"1\""))
        assertTrue(html.contains("火柴人只有站姿"))
    }

    @Test
    fun R3_三件数缺一就整段不画_不拿默认值补() {
        val cases = listOf("身高" to "heightCm", "体重" to "weightKg", "体脂率" to "bodyFatPct")
        for ((cn, key) in cases) {
            val v = ProjectionFixtures.values(body = null, bodyMissing = listOf(cn))
            val html = ProjectionFixtures.doc(v).html
            assertTrue("$key 缺时应标 0", html.contains("data-body=\"0\""))
            assertFalse("$key 缺时不许有剪影", html.contains("id=\"body-front\""))
            assertTrue(html.contains("url(#hatch)"))
            assertTrue("$key 没点名", html.contains("data-body-missing=\"$cn\""))
            assertTrue("$cn 没写进缺栏", html.contains("缺：$cn"))
        }
    }

    private fun attr(html: String, name: String): Double =
        Regex("$name=\"([0-9.]+)\"").find(html)!!.groupValues[1].toDouble()
}
