// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 阶段四判据：R10 来源优先级、R11 图带四元组、R12 卡变 ⇒ stale。
package com.example.zhengdao.baopu.projection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectionSourceTest {

    @Test
    fun R10_立绘优先于用户图_并压掉程序化剪影() {
        val doc = ProjectionFixtures.doc(
            ProjectionFixtures.values(
                portrait = ProjectionImage("立绘/lin.png", "597"),
                userImage = ProjectionImage("我的图/lin.jpg", "user"),
            ),
        )
        assertTrue(doc.html.contains("data-origin=\"portrait\""))
        assertTrue(doc.html.contains("data-source-image=\"1\""))
        assertTrue(doc.html.contains("src=\"立绘/lin.png\""))
        assertFalse("有立绘不许再画剪影", doc.html.contains("id=\"body-svg\""))
        assertTrue(doc.html.contains("不再程序化重画"))
    }

    @Test
    fun R10_没有立绘才用用户图_再没有才画() {
        val user = ProjectionFixtures.doc(
            ProjectionFixtures.values(userImage = ProjectionImage("我的图/lin.jpg", "user")),
        )
        assertTrue(user.html.contains("data-origin=\"user\""))
        assertTrue(user.html.contains("data-source=\"user\""))
        assertFalse(user.html.contains("id=\"body-svg\""))

        val drawn = ProjectionFixtures.doc()
        assertTrue(drawn.html.contains("data-origin=\"drawn\""))
        assertTrue(drawn.html.contains("id=\"body-svg\""))
        assertTrue(drawn.html.contains("程序化绘制"))
    }

    @Test
    fun R11_四元组齐_同输入同hash_改一版就变() {
        val a = ProjectionFixtures.doc()
        assertEquals(RENDERER_VERSION, a.stamp.rendererVersion)
        assertEquals("2026-12-11", a.stamp.asOf)
        assertEquals(3, a.stamp.cardRevision)
        assertEquals(64, a.stamp.hash.length)
        assertTrue(a.html.contains(a.stamp.quad()))
        assertTrue(a.html.contains("<meta name=\"zd-stamp\""))
        val b = ProjectionFixtures.doc()
        assertEquals(a.stamp.hash, b.stamp.hash)
        val c = ProjectionFixtures.doc(ProjectionFixtures.values(revision = 4))
        assertNotEquals(a.stamp.hash, c.stamp.hash)
    }

    @Test
    fun R12_卡revision变了_旧图标stale并给重画口() {
        val old = ProjectionFixtures.doc().stamp
        val html = ProjectionFixtures.doc(ProjectionFixtures.values(revision = 4, stamp = old)).html
        assertTrue(html.contains("data-state=\"stale\""))
        assertTrue(html.contains("data-stale-banner=\"1\""))
        assertTrue(html.contains("data-redraw=\"1\""))
        assertTrue(html.contains("图已过期"))
        assertTrue(html.contains("zdprojection://redraw/lin?rev=4"))
    }

    @Test
    fun R12_同revision就是当前_不该出现过期条() {
        val stamp = ProjectionFixtures.doc().stamp
        val html = ProjectionFixtures.doc(ProjectionFixtures.values(stamp = stamp)).html
        assertTrue(html.contains("data-state=\"current\""))
        assertFalse(html.contains("data-stale-banner=\"1\""))
    }

    @Test
    fun R11_律令槽直接拒收_一个图都不画() {
        val doc = ProjectionFixtures.doc(ProjectionFixtures.values(slot = ProjectionSlot.LULING))
        assertEquals("P9-WRONG-SLOT", doc.findings.first().code)
        assertFalse(doc.html.contains("data-section=\"swatches\""))
        assertTrue(doc.html.contains("data-projection=\"0\""))
        assertFalse(doc.ok)
    }
}
