// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百二十六批 · 档位闭集：性欲档 0–4／波动／驱动／compulsivity 0–3＋代价／
// 梦遗 0–3＋触发／四型／渗漏 0–1＋触发／证据强度／想做能做 5 态。
package com.example.zhengdao.baopu.state.drive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveGradesTest {

    @Test
    fun `一_性欲档五档0到4_档名与档说明`() {
        assertEquals(5, DriveTier.entries.size)
        assertEquals(listOf(0, 1, 2, 3, 4), DriveTier.entries.map { it.level })
        assertEquals(
            listOf("很低", "偏低", "中", "高", "极高"),
            DriveTier.entries.map { it.label },
        )
        assertTrue(DriveTier.VERY_LOW.hint.contains("一月几次或更少"))
        assertTrue(DriveTier.LOW.hint.contains("周 2–3 次"))
        assertTrue(DriveTier.MEDIUM.hint.contains("约日 1 次"))
        assertTrue(DriveTier.HIGH.hint.contains("日多次"))
        assertTrue(DriveTier.VERY_HIGH.hint.contains("难以自控"))
    }

    @Test
    fun `一_性欲档序号查表与越界`() {
        DriveTier.entries.forEach { assertEquals(it, DriveTier.of(it.level)) }
        assertTrue(runCatching { DriveTier.of(5) }.isFailure)
        assertTrue(runCatching { DriveTier.of(-1) }.isFailure)
    }

    @Test
    fun `一_波动三档与驱动七项`() {
        assertEquals(listOf("稳定", "周期性", "突发"), DriveVar.entries.map { it.label })
        assertEquals(7, DriveFactor.entries.size)
        assertEquals(
            listOf("年龄档", "激素档", "情绪", "关系态", "疲劳", "酒药", "季节"),
            DriveFactor.entries.map { it.label },
        )
        assertEquals(7, DRIVERS.size)
        assertEquals(DriveFactor.entries.toSet(), DRIVERS.map { it.factor }.toSet())
        DRIVERS.forEach { assertTrue(it.basis.isNotBlank()) }
    }

    @Test
    fun `二_compulsivity四档_geq2须代价`() {
        assertEquals(4, CompulsivityTier.entries.size)
        assertEquals(listOf(0, 1, 2, 3), CompulsivityTier.entries.map { it.level })
        assertEquals(
            listOf("无", "偶有失控感", "明显反复且影响其它事", "严重失控"),
            CompulsivityTier.entries.map { it.label },
        )
        assertFalse(CompulsivityTier.NONE.requiresCost)
        assertFalse(CompulsivityTier.OCCASIONAL.requiresCost)
        assertTrue(CompulsivityTier.REPEATED.requiresCost)
        assertTrue(CompulsivityTier.SEVERE.requiresCost)
        assertEquals(listOf("睡眠被占", "工作受影响", "关系紧张"), CompulsivityCost.entries.map { it.label })
        assertEquals(4, COMPULSIVITY_ROWS.size)
        assertTrue(COMPULSIVITY_ROWS.first { it.tier == CompulsivityTier.REPEATED }.requirement.contains("须给代价"))
    }

    @Test
    fun `三_梦遗频率四档与触发七项`() {
        assertEquals(4, NocturnalFreq.entries.size)
        assertEquals(listOf(0, 1, 2, 3), NocturnalFreq.entries.map { it.level })
        assertEquals(
            listOf("无", "月 1–2 次", "周 1–2 次", "更频繁（少见）"),
            NocturnalFreq.entries.map { it.label },
        )
        assertEquals(7, NocturnalTrigger.entries.size)
        assertEquals(
            listOf("蓄积", "睡眠质量", "梦境内容", "睡姿（趴睡）", "环境温", "酒精", "疲劳"),
            NOCTURNAL_TRIGGER_SPECS.map { it.trigger.label },
        )
        NOCTURNAL_TRIGGER_SPECS.forEach { assertTrue(it.basis.isNotBlank()) }
        assertEquals(NocturnalTrigger.entries.toSet(), NOCTURNAL_TRIGGER_SPECS.map { it.trigger }.toSet())
    }

    @Test
    fun `四_非自愿排出四型分开_渗漏量档只0到1`() {
        assertEquals(4, InvoluntaryKind.entries.size)
        assertEquals(
            listOf("梦遗", "无意识渗漏", "射精后尿中带精", "逆行射精"),
            InvoluntaryKind.entries.map { it.label },
        )
        assertEquals(2, SeepageAmount.entries.size)
        assertEquals(listOf(0, 1), SeepageAmount.entries.map { it.level })
        assertEquals(listOf("点状", "微量"), SeepageAmount.entries.map { it.label })
        assertTrue(runCatching { SeepageAmount.of(2) }.isFailure)
        assertEquals(4, SeepageTrigger.entries.size)
        assertEquals(
            listOf("长时间无排出", "性刺激累积（未射）", "排便用力", "尿末"),
            SEEP_TRIGGER_SPECS.map { it.trigger.label },
        )
    }

    @Test
    fun `四型规格_证据渗漏为圈_逆行只给可观察事实`() {
        assertEquals(4, INVOLUNTARY_SPECS.size)
        assertEquals(InvoluntaryKind.entries.toSet(), INVOLUNTARY_SPECS.map { it.kind }.toSet())
        val seep = INVOLUNTARY_SPECS.first { it.kind == InvoluntaryKind.UNCONSCIOUS_SEEP }
        assertEquals("○", seep.evidence.symbol)
        assertTrue(seep.mechanism.contains("前液"))
        assertTrue(seep.mechanism.contains("含精子极少或不含"))
        assertTrue(seep.amountRule.contains("0–1"))
        assertTrue(seep.note.contains("个体差异大"))
        val retro = INVOLUNTARY_SPECS.first { it.kind == InvoluntaryKind.RETROGRADE }
        assertTrue(retro.observable.contains("这次射出的少"))
        assertTrue(retro.observable.contains("尿混浊"))
        val post = INVOLUNTARY_SPECS.first { it.kind == InvoluntaryKind.POST_EJAC_URINE }
        assertTrue(post.mechanism.contains("不必是病"))
        val noct = INVOLUNTARY_SPECS.first { it.kind == InvoluntaryKind.NOCTURNAL }
        assertTrue(noct.setting.contains("睡眠中"))
        assertTrue(noct.setting.contains("有射精动作"))
    }

    @Test
    fun `二_想做能做五态与合法态可达`() {
        assertEquals(5, DesireAbilityBand.entries.size)
        assertTrue(DriveChecks.legalTensionReachable())
        assertEquals("想做但做不了（焦躁）", DesireAbilityBand.WANT_BUT_CANT.label)
        assertEquals("能做但不想", DesireAbilityBand.CAN_BUT_NOT_WANT.label)
    }
}