// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千零八批 · 出口测试：一行十档、只给档（912）、四道闸都有牙。
// 断言用「含整段档名」而不是「含某个字」：档名差一个字就是另一档。
package com.example.zhengdao.baopu.state.bodyparts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PrepuceCoronaSheetTest {

    private fun line(read: PrepuceCoronaReading = PrepuceCoronaFixtures.defaultTriple()): String = read.line()

    @Test
    fun `出口一行十档_七维三维都在`() {
        val text = line()
        println("── 1008 出口默认 ── " + text)
        println("── 1008 出口环切后 ── " + PrepuceCoronaFixtures.circumcisedNotRetractable().line())
        PrepuceAxis.entries.forEach { axis ->
            assertTrue("缺「" + axis.label + "」这一维：" + text, text.contains(axis.label + "="))
        }
        CoronaAxis.entries.forEach { axis ->
            assertTrue("缺「" + axis.label + "」这一维：" + text, text.contains(axis.label + "="))
        }
        assertTrue("行头只能有一个", text.startsWith(PrepuceCoronaReading.LINE_HEAD))
        assertTrue("包皮段与冠沟段要分开", text.contains("包皮：") && text.contains("｜冠沟："))
    }

    @Test
    fun `出口里每维都是自己那一档的档名`() {
        val read = PrepuceCoronaFixtures.defaultTriple()
        val text = read.line()
        PrepuceAxis.entries.forEach { axis ->
            assertTrue(
                "「" + axis.label + "」的档名没出来：" + read.labelOf(axis),
                text.contains(read.labelOf(axis)),
            )
        }
        CoronaAxis.entries.forEach { axis ->
            assertTrue(text.contains(read.coronaLabelOf(axis)))
        }
        assertTrue("内板色要跟在档名后面", text.contains("内板=半露（色=同）"))
    }

    @Test
    fun `环切后三项细目必须进这一行`() {
        val read = PrepuceCoronaFixtures.circumcisedNotRetractable()
        val text = read.line()
        assertTrue("瘢痕位置要写：" + text, text.contains("瘢痕=沟内"))
        assertTrue("系带保留要写", text.contains("系带保留=否"))
        assertTrue("余量少要写", text.contains("余量少=是"))
        assertTrue("环切后档名要在", text.contains("环切=环切后"))
    }

    @Test
    fun `只给档_一行里没有任何阿拉伯数字`() {
        val texts = listOf(
            PrepuceCoronaFixtures.defaultTriple().line(),
            PrepuceCoronaFixtures.fullCoverFullRetract().line(),
            PrepuceCoronaFixtures.circumcisedNotRetractable().line(),
        )
        texts.forEach { text ->
            assertEquals("对外行里不许有数字：" + text, -1, PrepuceCoronaGuard.digitAt(text))
        }
    }

    @Test
    fun `触发不进对外行`() {
        val text = PrepuceCoronaFixtures.fullCoverFullRetractWithProfile().line()
        assertFalse("触发是判据侧的事：" + text, text.contains("个体设定"))
        assertFalse(text.contains("手法"))
        assertFalse(text.contains("勃起"))
    }

    @Test
    fun `四道闸都有牙_数字与长度与色号与判词逐个咬`() {
        assertThrows(IllegalArgumentException::class.java) {
            PrepuceCoronaGuard.rejectAll("覆盖=完全覆盖3")
        }
        assertThrows(IllegalArgumentException::class.java) {
            PrepuceCoronaGuard.rejectAll("长度=三厘米")
        }
        assertThrows(IllegalArgumentException::class.java) {
            PrepuceCoronaGuard.rejectAll("内板色=#abc")
        }
        assertThrows(IllegalArgumentException::class.java) {
            PrepuceCoronaGuard.rejectAll("形态异常")
        }
        PrepuceCoronaGuard.rejectAll("覆盖=完全覆盖；长度=中")
    }

    @Test
    fun `闸的判定口不回显禁词_只给类别`() {
        assertEquals("档外数字", PrepuceCoronaGuard.noteHit("覆盖=完全覆盖3"))
        assertEquals("长度或百分比", PrepuceCoronaGuard.noteHit("长度=三厘米"))
        assertEquals("色号", PrepuceCoronaGuard.noteHit("内板色=#abc"))
        assertEquals("判词", PrepuceCoronaGuard.noteHit("形态异常"))
        assertEquals(null, PrepuceCoronaGuard.noteHit("覆盖=完全覆盖"))
    }

    @Test
    fun `读数自带的描述也要过闸_带长度直接构造不起来`() {
        assertThrows(IllegalArgumentException::class.java) {
            PrepuceCoronaFixtures.defaultTriple().copy(note = "完全外翻，长三厘米")
        }
        assertThrows(IllegalArgumentException::class.java) {
            PrepuceCoronaFixtures.defaultTriple().copy(note = "色号 #abc 的内板")
        }
    }

    @Test
    fun `七维三维全是必填_没有替人预设的默认档`() {
        val read = PrepuceCoronaFixtures.defaultTriple()
        assertEquals(7, read.labels().size)
        assertEquals(3, read.coronaLabels().size)
        assertEquals(7, read.labels().toSet().size)
        assertEquals(3, read.coronaLabels().toSet().size)
        // 真默认只许三件；其余七维必须与本单档表逐一对上（不许有「表外默认」）
        assertTrue(read.labels().all { it.isNotBlank() })
    }
}
