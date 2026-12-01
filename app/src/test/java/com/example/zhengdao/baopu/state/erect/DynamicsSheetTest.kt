// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第八百六十八批 · 四维表与整张单：四维齐是结构锁（缺维/重复/表外都构造不出来），
// 档序不进表，半硬态包皮位只取 804/831 六档。
package com.example.zhengdao.baopu.state.erect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DynamicsSheetTest {

    private fun full(): DynamicsSheet =
        DynamicsSheet.of(RiseRate.MEDIUM, HoldMode.STEADY, FallType.SLOW_FALL, MidState.AT)

    @Test
    fun `四维齐_顺序冻结_与冻结表逐字一致`() {
        val sheet = full()
        assertEquals(4, sheet.size)
        assertEquals(DynamicsSheet.EXPECTED_SIZE, sheet.size)
        assertEquals(listOf("起速", "维持", "消退", "半硬态"), sheet.ordered().map { it.key })
    }

    @Test
    fun `缺一维即抛_点名缺哪一维`() {
        val rows = listOf(
            DimensionRow(DynamicsSheet.RISE, RiseRate.MEDIUM.label, RiseRate.MEDIUM.basis),
            DimensionRow(DynamicsSheet.HOLD, HoldMode.STEADY.label, HoldMode.STEADY.basis),
            DimensionRow(DynamicsSheet.MID, MidState.AT.label, MidState.AT.basis),
        )
        val e = assertThrows(IllegalArgumentException::class.java) { DynamicsSheet.fromRows(rows) }
        assertTrue(e.message!!.startsWith(DynamicsSheet.MISSING_PREFIX))
        assertTrue(e.message!!.contains(DynamicsSheet.FALL))
    }

    @Test
    fun `同一维记两次即抛_两个真相`() {
        val rows = listOf(
            DimensionRow(DynamicsSheet.RISE, RiseRate.MEDIUM.label, RiseRate.MEDIUM.basis),
            DimensionRow(DynamicsSheet.RISE, RiseRate.SLOW.label, RiseRate.SLOW.basis),
            DimensionRow(DynamicsSheet.FALL, FallType.SLOW_FALL.label, FallType.SLOW_FALL.basis),
            DimensionRow(DynamicsSheet.MID, MidState.AT.label, MidState.AT.basis),
        )
        val e = assertThrows(IllegalArgumentException::class.java) { DynamicsSheet.fromRows(rows) }
        assertTrue(e.message!!.startsWith(DynamicsSheet.DUPLICATE_REJECT))
    }

    @Test
    fun `表外维度进不来`() {
        val rows = listOf(
            DimensionRow(DynamicsSheet.RISE, RiseRate.MEDIUM.label, RiseRate.MEDIUM.basis),
            DimensionRow(DynamicsSheet.HOLD, HoldMode.STEADY.label, HoldMode.STEADY.basis),
            DimensionRow(DynamicsSheet.FALL, FallType.SLOW_FALL.label, FallType.SLOW_FALL.basis),
            DimensionRow(DynamicsSheet.MID, MidState.AT.label, MidState.AT.basis),
            DimensionRow("第五维", "随便", "随便"),
        )
        val e = assertThrows(IllegalArgumentException::class.java) { DynamicsSheet.fromRows(rows) }
        assertTrue(e.message!!.startsWith(DynamicsSheet.UNKNOWN_PREFIX))
    }

    @Test
    fun `档序不进表_行里只有档名与依据`() {
        val row = full().row(DynamicsSheet.RISE)
        assertEquals("中", row.gradeLabel)
        assertTrue(row.line().contains("中"))
        // 行文本里没有档序数字（912：对外只给档）
        assertTrue(row.line().none { it.isDigit() })
    }

    @Test
    fun `消退档名可反查回三型_写错即null`() {
        assertEquals(FallType.SLOW_FALL, full().fallTypeOrNull())
        val handMade = DynamicsSheet.fromRows(
            listOf(
                DimensionRow(DynamicsSheet.RISE, RiseRate.MEDIUM.label, RiseRate.MEDIUM.basis),
                DimensionRow(DynamicsSheet.HOLD, HoldMode.STEADY.label, HoldMode.STEADY.basis),
                DimensionRow(DynamicsSheet.FALL, "第三种落法", "自造档名"),
                DimensionRow(DynamicsSheet.MID, MidState.AT.label, MidState.AT.basis),
            ),
        )
        assertNull(handMade.fallTypeOrNull())
    }

    @Test
    fun `整张单输出_三源三行_形状占位在册`() {
        val text = DynamicsFixtures.green().render()
        assertTrue(text.contains("性刺激｜"))
        assertTrue(text.contains("反射｜"))
        assertTrue(text.contains("时间｜"))
        assertTrue(text.contains(DYN_PENDING_SHAPE))
        assertTrue(text.contains("半硬包皮位｜过半"))
    }

    @Test
    fun `半硬态包皮位只取804六档_表外即抛`() {
        assertEquals(
            PrepuceState.PREPUCE_LEVELS,
            listOf("完全覆盖", "几乎全部", "过半", "仅冠", "退至冠后", "完全露出"),
        )
        val e = assertThrows(IllegalArgumentException::class.java) {
            DynamicsFixtures.green().copy(midPrepuce = "半退")
        }
        assertTrue(e.message!!.contains("804/831"))
    }

    @Test
    fun `整张单缺角色标识即抛`() {
        assertThrows(IllegalArgumentException::class.java) {
            DynamicsFixtures.green().copy(roleId = " ")
        }
    }
}
