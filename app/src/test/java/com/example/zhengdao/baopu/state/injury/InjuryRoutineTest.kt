// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百四十八批 · 2026-11-23 追加（日常动作豁免）＋ 2026-11-24 追加（玩闹类不豁免）。
package com.example.zhengdao.baopu.state.injury

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class InjuryRoutineTest {

    private val heavyWords = listOf("卡住", "撕裂", "流血", "破口", "渗血", "撕裂伤")

    @Test
    fun `追加_routine八动作默认顺利无痛无伤_不写伤不写险`() {
        assertEquals(8, RoutineAct.COUNT)
        assertEquals(
            listOf("掏口袋", "拉拉链", "解裤", "扶一把", "起身", "坐下", "换衣", "排尿"),
            RoutineAct.entries.map { it.label },
        )
        for (act in RoutineAct.entries) {
            val decision = RoutineExemption.decide(act)
            assertEquals(act, decision.act)
            assertFalse("routine 不得写成受伤：$act", decision.mayInjure)
            assertFalse("routine 不得带 rare 标记：$act", decision.rare)
            assertTrue("routine 不写现象词：$act", decision.words.isEmpty())
            assertEquals(ObservationTier.NONE, decision.observation)
            assertEquals(LongTermTrace.NO, decision.trace)
            assertEquals(RecoveryGrade.SAME_TURN, decision.recovery)
            assertTrue(RoutineExemption.isRoutineExempt(act))
        }
        val urinate = RoutineExemption.decide(RoutineAct.URINATE)
        assertFalse("排尿常规无伤", urinate.mayInjure)
        assertTrue("排尿不写不适", urinate.words.isEmpty())
    }

    @Test
    fun `追加_拉链唯一边界是夹到包皮且必须有触发_只写夹了一下顿了一下`() {
        assertThrows(IllegalArgumentException::class.java) { RoutineExemption.zipPinch(null) }
        for (trigger in ZipTrigger.entries) {
            val decision = RoutineExemption.zipPinch(trigger)
            assertEquals(RoutineAct.ZIP, decision.act)
            assertFalse("夹到包皮不得写成受伤", decision.mayInjure)
            assertTrue("应标 rare 边界", decision.rare)
            assertEquals(listOf("夹了一下", "顿了一下"), decision.words)
            assertEquals(ObservationTier.NONE, decision.observation)
            assertEquals(LongTermTrace.NO, decision.trace)
            assertEquals(RecoveryGrade.SAME_TURN, decision.recovery)
            for (bad in heavyWords) {
                assertFalse("rare 边界不得写 $bad：${decision.words}", decision.words.any { it.contains(bad) })
                assertFalse("依据不得写 $bad：${decision.basis}", decision.basis.contains(bad))
            }
            assertTrue("rare 依据须有触发名：${decision.basis}", decision.basis.contains(trigger.label))
        }
        assertEquals(listOf("手忙", "急", "衣物变形"), ZipTrigger.entries.map { it.label })
    }

    @Test
    fun `追加_裤子形态是习惯差异不是风险源`() {
        assertEquals(4, PantsStyle.entries.size)
        assertEquals(listOf("松紧", "系带", "拉链", "无门襟"), PantsStyle.entries.map { it.label })
        assertTrue(RoutineExemption.pantsStylesAreHabits())
        for (style in PantsStyle.entries) {
            assertTrue("$style 须是习惯", style.habitOnly)
            assertEquals("裤子形态不得生成风险词", "无", RoutineExemption.pantsRiskWords(style))
        }
    }

    @Test
    fun `追加_玩闹类不属routine豁免_不得扩张豁免清单`() {
        val routineLabels = RoutineAct.entries.map { it.label }.toSet()
        assertEquals(5, PlayfulKind.entries.size)
        for (kind in PlayfulKind.entries) {
            assertFalse("玩闹类不得进入 routine 清单：$kind", kind.label in routineLabels)
        }
        assertTrue(RoutineAct.entries.none { it.label.contains("孩子") || it.label.contains("跳") || it.label.contains("扑") })
    }

    @Test
    fun `追加_玩闹有能量必须表达受伤可能性_写毫无影响是失真`() {
        for (kind in PlayfulKind.entries) {
            val assess = PlayfulBoundary.assess(kind, energyTier = 1)
            assertFalse("玩闹不豁免：$kind", assess.exempt)
            assertTrue("能量大于 0 必须表达可能性：$kind", assess.mustExpressInjury)
            assertTrue("提示必须说按落点与能量", assess.note.contains("落点") && assess.note.contains("能量"))
            assertFalse("能量为 0 时不要求硬写后果", PlayfulBoundary.assess(kind, 0).mustExpressInjury)
        }
        assertTrue("把玩闹写成毫无影响须触发失真提示", PlayfulBoundary.noImpactDistortion(true, 1))
        assertFalse("能量 0 写无影响不算失真", PlayfulBoundary.noImpactDistortion(true, 0))
        assertFalse("没有写毫无影响不触发", PlayfulBoundary.noImpactDistortion(false, 2))
        assertThrows(IllegalArgumentException::class.java) { PlayfulBoundary.assess(PlayfulKind.CHILD_POUNCE, 4) }
    }

    @Test
    fun `追加_玩闹后果按能量封顶_非顶档不得越到重伤级后果`() {
        assertEquals(ObservationTier.NONE, PlayfulBoundary.assess(PlayfulKind.CHILD_POUNCE, 0).ceiling)
        assertEquals(ObservationTier.VISIBLE_TRACE, PlayfulBoundary.assess(PlayfulKind.CHILD_POUNCE, 1).ceiling)
        assertEquals(ObservationTier.MARKED, PlayfulBoundary.assess(PlayfulKind.CHILD_POUNCE, 2).ceiling)
        assertEquals(ObservationTier.MARKED, PlayfulBoundary.assess(PlayfulKind.CHILD_POUNCE, 3).ceiling)
        assertEquals(
            "能量到顶且有依据才允许活动受限",
            ObservationTier.MOTION_LIMITED,
            PlayfulBoundary.assess(PlayfulKind.CHILD_POUNCE, 3, topEnergyBasis = true).ceiling,
        )
        assertFalse(PlayfulBoundary.overclaim(ObservationTier.VISIBLE_TRACE, 1))
        assertTrue("低能量写明显肿起或破口须越界", PlayfulBoundary.overclaim(ObservationTier.MARKED, 1))
        assertTrue("中能量写活动受限须越界", PlayfulBoundary.overclaim(ObservationTier.MOTION_LIMITED, 2))
        assertTrue("顶能量无依据写活动受限须越界", PlayfulBoundary.overclaim(ObservationTier.MOTION_LIMITED, 3))
        assertFalse(PlayfulBoundary.overclaim(ObservationTier.MOTION_LIMITED, 3, topEnergyBasis = true))
        for (tier in 0..3) {
            val text = PlayfulBoundary.assess(PlayfulKind.JUMP_FROM_BED, tier).note
            assertFalse(text.contains("度") || text.contains("骨折") || text.contains("就医"))
        }
    }
}
