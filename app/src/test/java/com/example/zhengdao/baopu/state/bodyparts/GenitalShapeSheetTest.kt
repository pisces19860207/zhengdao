// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百六十七批 · 出口判据：对外只给档（912）、四道文字闸各带负例。
// 这里同时给闸自检：注入坏例子必须被咬住——只写"合法输入能过"是正例，撤掉闸照样绿。
package com.example.zhengdao.baopu.state.bodyparts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GenitalShapeSheetTest {

    @Test
    fun `出口一行七档齐`() {
        val line = GenitalShapeFixtures.legal().line()
        println("── 867 出口行 ── " + line)
        assertTrue("行头是 [下体形状]", line.startsWith("[下体形状] "))
        ShapeAxis.entries.forEach { axis ->
            assertTrue("缺「" + axis.label + "」这一段：" + line, line.contains(axis.label + "="))
        }
        assertTrue("行尾要带口径声明", line.endsWith(GenitalShapeBlock.TAIL))
        assertTrue("层级也要写出来", line.contains("层级=" + AssemblyLevel.L2_COMPOSITE.label))
    }

    @Test
    fun `出口一行一个阿拉伯数字都没有`() {
        val line = GenitalShapeFixtures.legal().line()
        assertEquals("整行不许出现数字", -1, GenitalShapeGuard.digitAt(line))
        assertNull("四闸一起过，不该命中任何禁项", GenitalShapeGuard.noteHit(line))
    }

    @Test
    fun `行头与这一行只拼一次`() {
        val line = GenitalShapeFixtures.legal().line()
        assertEquals("行头只出现一次", 1, countIn(line, GenitalShapeBlock.LINE_HEAD))
        assertEquals("行尾只出现一次", 1, countIn(line, GenitalShapeBlock.TAIL))
    }

    @Test
    fun `各轴读数与档名对得上`() {
        val block = GenitalShapeFixtures.legal()
        assertEquals(2, block.levelOf(ShapeAxis.LENGTH))
        assertEquals("中", block.labelOf(ShapeAxis.LENGTH))
        assertEquals(2, block.levelOf(ShapeAxis.GIRTH))
        assertEquals(1, block.levelOf(ShapeAxis.GLANS))
        assertEquals(3, block.levelOf(ShapeAxis.PUBERTY))
        assertEquals(2, block.levelOf(ShapeAxis.PHASE))
        assertEquals(ShapeAxis.COUNT, block.labels().size)
    }

    // ── 四道闸各自带负例 ───────────────────────────────────────────────

    @Test
    fun `闸自检_数字必须被咬住`() {
        assertTrue("带数字的行要被打回", runCatching { GenitalShapeGuard.rejectTierOnly("长=第 3 档") }.isFailure)
        assertEquals("档外数字", GenitalShapeGuard.noteHit("长=第 3 档"))
    }

    @Test
    fun `闸自检_长度与百分比必须被咬住`() {
        assertTrue("厘米要被打回", runCatching { GenitalShapeGuard.rejectMeasure("粗十二厘米") }.isFailure)
        assertTrue("百分比也要被打回", runCatching { GenitalShapeGuard.rejectMeasure("占了百分之三十") }.isFailure)
        assertEquals("长度或百分比", GenitalShapeGuard.noteHit("占了百分之三十"))
    }

    @Test
    fun `闸自检_判词必须被咬住`() {
        assertTrue("判定词要被打回", runCatching { GenitalShapeGuard.rejectDiagnosis("疑似异常") }.isFailure)
        assertEquals("判词", GenitalShapeGuard.noteHit("疑似异常"))
    }

    @Test
    fun `闸自检_三级几何词必须被咬住`() {
        val poisoned = "表面按" + "曲" + "面" + "做"
        assertTrue("三级几何词要被打回", runCatching { GenitalShapeGuard.rejectSurface(poisoned) }.isFailure)
        assertEquals("三级几何词", GenitalShapeGuard.noteHit(poisoned))
        assertNull("只提代理体不算越级", GenitalShapeGuard.overL2Hit("复合代理拼起来的形状"))
    }

    @Test
    fun `闸自检_干净的话一句都不咬`() {
        listOf(
            "长=中；粗=中等",
            "直就是直，弯就是弯",
            "把四档写成档序",
        ).forEach { text -> assertNull("这句是干净的：" + text, GenitalShapeGuard.noteHit(text)) }
    }

    private fun countIn(text: String, needle: String): Int {
        var i = text.indexOf(needle)
        var n = 0
        while (i >= 0) {
            n++
            i = text.indexOf(needle, i + needle.length)
        }
        return n
    }
}
