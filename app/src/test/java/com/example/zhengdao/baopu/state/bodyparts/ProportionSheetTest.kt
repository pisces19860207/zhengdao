// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百九十五批 · 判据六/F5：对外只给档——一行四档，一个阿拉伯数字都不许露。
// 反面也测：块里有数（判据要用），但 line() 里一个数都不出去。
package com.example.zhengdao.baopu.state.bodyparts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ProportionSheetTest {

    @Test
    fun `判据六_一行四档且零数字`() {
        val line = ProportionFixtures.inRange().line()
        println("── 995 比例块 —— $line")
        assertEquals("[比例] 身高档=中；头身比档=成年；肩宽档=中；体型档=中（○本项目约定）", line)
        assertEquals("整行不许有阿拉伯数字", -1, ProportionGuard.digitAt(line))
        assertEquals("不许带长度单位", null, BodyPartGuard.measureHit(line))
    }

    /** 块里明明有数值（判据要算），但一行里一个都不出去：这就是「只给档」。 */
    @Test
    fun `判据六_块里有数_对外不出数`() {
        val block = ProportionFixtures.inRange()
        assertEquals("判据侧的数值在（三条 660＋一条耻骨高比）", 4, block.ratioBy.size)
        assertEquals(7.75, block.headBody!!, 1e-9)
        assertEquals(21.94, block.headHeight!!, 0.01)
        assertTrue("对外一行里不含 7.75", !block.line().contains("7.75"))
        assertTrue("对外一行里不含 170", !block.line().contains("170"))
    }

    @Test
    fun `判据六_缺项一律写未定_不写零也不写估算`() {
        val empty = ProportionBlock.EMPTY.line()
        assertEquals("[比例] 身高档=未定；头身比档=未定；肩宽档=未定；体型档=未定（○本项目约定）", empty)
        val onlyStature = ProportionCatalog.blockOf(stature = 170.0).line()
        assertEquals("[比例] 身高档=中；头身比档=未定；肩宽档=未定；体型档=未定（○本项目约定）", onlyStature)
    }

    /** F5 的反面：把厘米写进对外行，闸必须当场抛（不是"提示"）。 */
    @Test
    fun `F5_厘米写进对外必被闸住`() {
        val poisoned = "[比例] 身高档=中；身高=" + "170" + "c" + "m"
        val thrown = assertThrows(IllegalArgumentException::class.java) {
            ProportionGuard.rejectAll(poisoned)
        }
        assertTrue("闸文案要对得上", thrown.message!!.startsWith(ProportionGuard.TIER_ONLY_REJECT))
    }

    /** 判词与百分比同族：一个都不许出现在对外行。 */
    @Test
    fun `判据六_百分比与判词都拦`() {
        assertThrows(IllegalArgumentException::class.java) {
            ProportionGuard.rejectAll("[比例] 头身比档=成年" + "%")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ProportionGuard.rejectAll("[比例] 体型档=" + "畸" + "形")
        }
        assertEquals(
            "正常一行不许被咬",
            null,
            ProportionGuard.noteHit(ProportionFixtures.inRange().line()),
        )
    }

    /** 出处留在字段上，不进提示行——否则日期就是数字，与判据六直接打架。 */
    @Test
    fun `判据六_出处不进提示行`() {
        val block = ProportionFixtures.inRange()
        assertEquals(PROPORTION_AS_OF, block.asOf)
        assertTrue("出处里有 660 与日期", block.source.contains("660") && block.source.contains("2026"))
        assertTrue("提示行里不许有日期", !block.line().contains(PROPORTION_AS_OF))
    }
}
