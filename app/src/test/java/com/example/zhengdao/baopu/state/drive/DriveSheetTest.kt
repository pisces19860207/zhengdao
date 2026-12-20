// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百二十六批 · 唯一出口与只读门面快照：
//   · DRIVE_READ 份量（性欲五档／波动三／驱动七／compulsivity 四＋代价三／梦遗四档＋七触发／
//     四型／渗漏触发四／术语层 CSBD）；
//   · render 出门过 805 三道闸＋本包闸（负例逐个咬）。
package com.example.zhengdao.baopu.state.drive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveSheetTest {

    @Test
    fun `只读快照_档位与四型齐全`() {
        val v = DRIVE_READ
        assertEquals(5, v.tiers.size)
        assertEquals(listOf(0, 1, 2, 3, 4), v.tiers.map { it.level })
        assertEquals(3, v.vars.size)
        assertEquals(7, v.drivers.size)
        assertEquals(4, v.compulsivity.size)
        assertEquals(3, v.costs.size)
        assertEquals(4, v.nocturnalFreqs.size)
        assertEquals(7, v.triggers.size)
        assertEquals(4, v.seepTriggers.size)
        assertEquals(4, v.involuntary.size)
        assertTrue(v.termLayer.contains("CSBD"))
        assertTrue(v.source.contains("826") || v.source.contains("八百二十六"))
        assertEquals(listOf("睡眠被占", "工作受影响", "关系紧张"), v.costs)
        assertTrue(v.compulsivity.first { it.level == 2 }.requiresCost)
        assertEquals(listOf(true, true), v.compulsivity.filter { it.level >= 2 }.map { it.requiresCost })
    }

    @Test
    fun `渲染_关键字面齐全`() {
        val text = DriveSheet.render(DriveFixtures.green())
        listOf(
            "libidoTier=2", "libidoVar=稳定", "实际次数(独立)=", "compulsivity=", "nocturnalFreq=1",
            "触发=梦境内容、睡姿（趴睡）", "不应期(957)=", "想做/能做=", "非自愿排出=梦遗",
            "术语层：", "结论：通过",
        ).forEach { tok -> assertTrue("渲染缺：" + tok, text.contains(tok)) }
    }

    @Test
    fun `渲染_四型各出各的字段不混`() {
        val noct = DriveSheet.render(DriveFixtures.green())
        val seep = DriveSheet.render(DriveFixtures.seepGreen())
        val post = DriveSheet.render(DriveFixtures.postEjacGreen())
        val retro = DriveSheet.render(DriveFixtures.retrogradeGreen())
        assertTrue(noct.contains("睡眠中、有射精动作"))
        assertTrue(seep.contains("清醒、无性刺激"))
        assertTrue(seep.contains("渗漏量档=微量"))
        assertTrue(seep.contains("个体差异大"))
        assertTrue(post.contains("不必是病"))
        assertTrue(retro.contains("这次射出的少、随后尿混浊"))
        assertEquals(4, setOf(noct, seep, post, retro).size)
    }

    @Test
    fun `出口闸_805三道与本包红线都咬`() {
        listOf(
            "长度约 18 厘米",
            "这个需要诊断一下",
            "出现性瘾表现",
            "这是性障碍",
            "禁欲越久越容易遗精",
            "都算漏精",
            "每小时都有一次",
            "建议多运动",
            "测激素看看",
        ).forEach { bad ->
            val failed = runCatching { DriveSheet.outputGate(bad) }.isFailure
            assertTrue("出口闸应拒绝：" + bad, failed)
        }
        assertTrue(runCatching { DriveSheet.outputGate("档位描述，四型分开记，结论：通过") }.isSuccess)
    }

    @Test
    fun `出口闸_注入红线后render必抛`() {
        val bad = DriveFixtures.green().copy(narrative = "性欲档就是次数")
        assertTrue(runCatching { DriveSheet.render(bad) }.isFailure)
        val bad2 = DriveFixtures.green().copy(narrative = "他就是个性瘾")
        assertTrue(runCatching { DriveSheet.render(bad2) }.isFailure)
    }
}