// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 阶段三判据（面部）：R6 只「框＋档名文字」，断言无眼鼻口图形。
package com.example.zhengdao.baopu.projection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectionFaceTest {

    @Test
    fun R6_面部只有框与档名_没有一个图形元素() {
        val doc = ProjectionFixtures.doc()
        val face = ProjectionFixtures.slice(doc.html, "<g id=\"face\"", "</g>")
        assertTrue(face.isNotEmpty())
        assertTrue(face.contains("<rect"))
        assertTrue(face.contains("<text"))
        for (shape in listOf("<circle", "<ellipse", "<path", "<line", "<polygon", "<image")) {
            assertFalse("面部框里出现 $shape：卡只有档名，没有五官位置", face.contains(shape))
        }
        for (cn in listOf("脸型：", "眉：", "眼：", "鼻：", "口：", "瞳：")) assertTrue(face.contains(cn))
    }

    @Test
    fun R6_没填的面部档一律破折号_不画一个默认脸() {
        val blank = listOf("脸型", "眉", "眼", "鼻", "口", "瞳").map { it to "—" }
        val html = ProjectionFixtures.doc(ProjectionFixtures.values(face = blank)).html
        val face = ProjectionFixtures.slice(html, "<g id=\"face\"", "</g>")
        assertEquals(6, ProjectionFixtures.countOf(face, "：—</text>"))
        assertTrue(face.contains("脸型：—"))
    }

    @Test
    fun R6_档名逐字照抄_不改写成形容词() {
        val v = ProjectionFixtures.values()
        val html = ProjectionFixtures.doc(v).html
        val expect = v.face.first { it.first == "脸型" }.second
        assertTrue(html.contains("脸型：$expect"))
    }
}
