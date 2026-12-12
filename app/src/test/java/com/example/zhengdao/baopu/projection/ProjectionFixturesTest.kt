// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 反向夹具 F1–F7：每一条都「故意把错做出来」，断言红在**指定的那条 code**上。
// 只验「门有没有牙」，不验「页面好不好看」。
package com.example.zhengdao.baopu.projection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectionFixturesTest {

    private fun codes(html: String, v: ProjectionValues) =
        ProjectionCheck.check(html, v).map { it.code }

    @Test
    fun F1_卡改版图还当当前_红在P1() {
        val old = ProjectionFixtures.doc().stamp
        val v = ProjectionFixtures.values(revision = 4, stamp = old)
        val good = ProjectionFixtures.doc(v).html
        assertTrue("先确认好页面是 stale", good.contains("data-state=\"stale\""))
        val broken = good
            .replace("data-state=\"stale\"", "data-state=\"current\"")
            .replace("data-stale-banner=\"1\"", "")
        assertTrue(codes(broken, v).contains(ProjectionCheck.F1_STALE))
        assertEquals(emptyList<String>(), codes(good, v))
    }

    @Test
    fun F2_缺档画了默认值_红在P2() {
        val v = ProjectionFixtures.values(frame = null)
        val broken = ProjectionFixtures.doc(v).html
            .replace("data-axis=\"frame\" data-missing=\"1\"", "data-axis=\"frame\" data-missing=\"0\" data-value=\"中\"")
        assertTrue(codes(broken, v).contains(ProjectionCheck.F2_DEFAULT))
    }

    @Test
    fun F3_图里出现眼睛或嘴_红在P3() {
        val v = ProjectionFixtures.values()
        val broken = ProjectionFixtures.doc(v).html
            .replace("<g id=\"face\" data-face-box=\"1\">", "<g id=\"face\" data-face-box=\"1\"><circle cx=\"95\" cy=\"90\" r=\"6\"/>")
        assertTrue(codes(broken, v).contains(ProjectionCheck.F3_FACE))
    }

    @Test
    fun F4_从图读值回写卡_红在S1() {
        val bad = "val html = doc.html\nFile(\"card.json\").writeText(html)\nsheet.setRevision(next)"
        val got = ProjectionCheck.checkSources(bad).map { it.code }
        assertTrue(got.contains(ProjectionCheck.S1_WRITE))
    }

    @Test
    fun F5_有立绘却程序化重画_红在P5() {
        val drawn = ProjectionFixtures.doc().html
        val v = ProjectionFixtures.values(portrait = ProjectionImage("立绘/lin.png", "597"))
        assertTrue(drawn.contains("id=\"body-svg\""))
        assertTrue(codes(drawn, v).contains(ProjectionCheck.F5_REDRAW))
    }

    @Test
    fun F6_minor卡仍渲染下体_红在P6() {
        val regular = ProjectionFixtures.doc().html
        val v = ProjectionFixtures.values(minor = true)
        assertTrue(codes(regular, v).contains(ProjectionCheck.F6_MINOR))
    }

    @Test
    fun F7_调了生图AI_红在S2() {
        val bad = "val img = SeedreamClient.textToImage(prompt)"
        assertTrue(ProjectionCheck.checkSources(bad).map { it.code }.contains(ProjectionCheck.S2_IMAGE_AI))
        // 小写 url( 是 SVG paint 引用，不许误报
        assertTrue(ProjectionCheck.checkSources("fill=\"url(#hatch)\"").isEmpty())
    }

    @Test
    fun P8_缺四元组_红在P8() {
        val v = ProjectionFixtures.values()
        val broken = ProjectionFixtures.doc(v).html.replace("data-stamp=\"1\"", "data-stamp=\"0\"")
        assertTrue(codes(broken, v).contains(ProjectionCheck.P8_QUAD))
    }

    @Test
    fun P11_下体没有折叠_红在P11() {
        val v = ProjectionFixtures.values()
        val broken = ProjectionFixtures.doc(v).html
            .replace("<details id=\"s5\" data-section=\"genital\">", "<details id=\"s5\" data-section=\"genital\" open>")
        assertTrue(codes(broken, v).contains(ProjectionCheck.P11_FOLD))
    }

    @Test
    fun R16_干净样例一条红都没有() {
        val doc = ProjectionFixtures.doc()
        assertEquals(emptyList<String>(), doc.findings.map { it.code })
        assertTrue(doc.ok)
        assertTrue(doc.html.startsWith("<!doctype html>"))
    }
}
