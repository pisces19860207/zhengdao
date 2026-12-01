// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第八百六十八批 · 八套档位枚举：闭集、档序连续、label 逐字、依据非空且过闸、反查越界即抛。
package com.example.zhengdao.baopu.state.erect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DynamicsGradesTest {

    @Test
    fun `起速三档_快中慢_没有即时档`() {
        assertEquals(3, RiseRate.COUNT)
        assertEquals(listOf("快", "中", "慢"), RiseRate.entries.map { it.label })
        assertEquals((0..2).toList(), RiseRate.entries.map { it.level })
        // 台账原文「不许一步切换」：三档里不许有即时那一格
        assertTrue(RiseRate.entries.none { it.label.contains("瞬" + "间") })
        assertThrows(IllegalArgumentException::class.java) { RiseRate.of(3) }
    }

    @Test
    fun `维持三档_维持波动渐弱`() {
        assertEquals(3, HoldMode.COUNT)
        assertEquals(listOf("维持", "波动", "渐弱"), HoldMode.entries.map { it.label })
        assertThrows(IllegalArgumentException::class.java) { HoldMode.of(-1) }
    }

    @Test
    fun `消退三型_快落缓落两段落`() {
        assertEquals(3, FallType.COUNT)
        assertEquals(listOf("快落", "缓落", "两段落"), FallType.entries.map { it.label })
        assertThrows(IllegalArgumentException::class.java) { FallType.of(3) }
    }

    @Test
    fun `半硬态三档_未到正处已过`() {
        assertEquals(3, MidState.COUNT)
        assertEquals(listOf("未到半硬", "正处半硬", "已过半硬"), MidState.entries.map { it.label })
        assertThrows(IllegalArgumentException::class.java) { MidState.of(3) }
    }

    @Test
    fun `分段凭据三档_都是看得见的事件`() {
        assertEquals(3, StageEndEvidence.COUNT)
        assertEquals(
            listOf("退一档", "停住", "驱动撤除不回升"),
            StageEndEvidence.entries.map { it.label },
        )
        // 凭据必须是事件，不许是时长：依据里没有时间单位（不抛即过）
        StageEndEvidence.entries.forEach { DynamicsGuard.rejectNumeric(it.basis) }
    }

    @Test
    fun `性刺激四档_时相三档`() {
        assertEquals(4, StimulusTier.COUNT)
        assertEquals(listOf("无直接刺激", "轻度", "明确", "持续强化"), StimulusTier.entries.map { it.label })
        assertEquals(3, TimePhase.COUNT)
        assertEquals(listOf("夜内时相", "晨间时相", "日间低谷"), TimePhase.entries.map { it.label })
    }

    @Test
    fun `回落站三站_终点站唯一且是最后一格`() {
        assertEquals(3, FallStop.COUNT)
        assertEquals(FallStop.BACK_TO_FLACCID, FallStop.TERMINAL)
        assertEquals(FallStop.LAST, FallStop.TERMINAL.level)
        assertEquals(listOf("第一段回落", "中途停驻", "回到疲软"), FallStop.entries.map { it.label })
    }

    @Test
    fun `全部档名与依据都过本包五道闸`() {
        val texts = ArrayList<String>()
        RiseRate.entries.forEach { texts.add(it.label); texts.add(it.basis) }
        HoldMode.entries.forEach { texts.add(it.label); texts.add(it.basis) }
        FallType.entries.forEach { texts.add(it.label); texts.add(it.basis) }
        MidState.entries.forEach { texts.add(it.label); texts.add(it.basis) }
        StageEndEvidence.entries.forEach { texts.add(it.label); texts.add(it.basis) }
        StimulusTier.entries.forEach { texts.add(it.label); texts.add(it.basis) }
        TimePhase.entries.forEach { texts.add(it.label); texts.add(it.basis) }
        FallStop.entries.forEach { texts.add(it.label); texts.add(it.basis) }
        assertEquals(50, texts.size)
        texts.forEach { DynamicsGuard.rejectAll(it) }
        texts.forEach { assertTrue("档名/依据不许为空", it.isNotBlank()) }
    }

    @Test
    fun `三通道闭集_恰好三条且互不相同`() {
        assertEquals(3, DriveChannel.COUNT)
        assertEquals(listOf("性刺激", "反射", "时间"), DriveChannel.ALL)
        assertEquals(3, DriveChannel.ALL.toSet().size)
        assertFalse(DriveChannel.ALL.any { it.contains("兴" + "奋") })
    }
}
