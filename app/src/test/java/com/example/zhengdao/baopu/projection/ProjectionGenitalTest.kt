// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 阶段三判据（下体）：R7 四层齐、R8 默认折叠、R9 #minor 整图不渲染。
package com.example.zhengdao.baopu.projection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectionGenitalTest {

    @Test
    fun R7_四层齐_十三区着色带编号_图下有对照表() {
        val doc = ProjectionFixtures.doc()
        val svg = ProjectionFixtures.slice(doc.html, "<svg id=\"genital-svg\"", "</svg>")
        assertTrue(svg.isNotEmpty())
        assertTrue(svg.contains("data-layers=\"4\""))
        for (layer in 1..4) assertTrue("缺第 $layer 层", svg.contains("data-layer=\"$layer\""))
        assertTrue(svg.contains("id=\"gen-profile\""))
        assertTrue(svg.contains("id=\"gen-zones\""))
        assertTrue(svg.contains("id=\"gen-axes\""))
        assertTrue(svg.contains("id=\"gen-hair\""))
        val zones = ProjectionFixtures.slice(svg, "<g id=\"gen-zones\"", "</g>")
        assertEquals(13, ProjectionFixtures.countOf(zones, "data-zone=\""))
        assertEquals(13, ProjectionFixtures.countOf(zones, "<circle"))
        assertEquals(7, ProjectionFixtures.countOf(svg, "class=\"gaxis\""))
        assertTrue(svg.contains("data-axis=\"length\""))
        assertTrue(svg.contains("data-axis=\"phase\""))
        val table = ProjectionFixtures.slice(doc.html, "data-zone-table=\"1\"", "</table>")
        assertEquals(13, ProjectionFixtures.countOf(table, "data-zone-row=\""))
        for (z in ProjectionFixtures.zones) assertTrue("表里缺 ${z.name}", table.contains(z.name))
        assertTrue(table.contains("#a86a5a"))
    }

    @Test
    fun R8_默认折叠_details没有open() {
        val html = ProjectionFixtures.doc().html
        assertTrue(html.contains("<details id=\"s5\" data-section=\"genital\">"))
        val head = ProjectionFixtures.slice(html, "<details id=\"s5\"", ">")
        assertFalse("下体图默认展开了", head.contains(" open"))
        assertTrue(html.contains("<summary>"))
    }

    @Test
    fun R9_minor整图不渲染_连节点都没有() {
        val html = ProjectionFixtures.doc(ProjectionFixtures.values(minor = true)).html
        assertFalse(html.contains("id=\"s5\""))
        assertFalse(html.contains("id=\"genital-svg\""))
        assertFalse(html.contains("data-section=\"genital\""))
        assertTrue(html.contains("data-minor=\"1\""))
        assertTrue(html.contains("data-section=\"swatches\""))
        assertTrue(html.contains("data-body=\"1\""))
    }

    @Test
    fun R7_七轴不齐就整张不画_只留缺的说明() {
        val html = ProjectionFixtures.doc(ProjectionFixtures.values(genital = false)).html
        assertFalse(html.contains("id=\"genital-svg\""))
        assertTrue(html.contains("七轴不齐"))
        assertTrue(html.contains("stroke-dasharray"))
    }

    @Test
    fun R7_体毛只画纹样_不画一根根的毛() {
        val html = ProjectionFixtures.doc().html
        val hair = ProjectionFixtures.slice(html, "<g id=\"gen-hair\"", "</g>")
        assertTrue(hair.contains("data-item-count=\"0\""))
        assertFalse("体毛层出现了单根线", hair.contains("<line"))
        assertTrue(hair.contains("url(#hair-"))
        assertTrue(hair.contains("体毛示意"))
        assertTrue(hair.contains("data-shape="))
        assertTrue(hair.contains("data-density="))
        assertTrue(hair.contains("data-edge="))
    }
}
