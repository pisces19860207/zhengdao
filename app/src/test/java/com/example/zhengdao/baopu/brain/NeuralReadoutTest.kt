// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千一百八十五批 · 判据 R2／R4／R5／R6 的纯口径真跑轮＋ F1 夹具。
// 这里只喂夹具、只断言出行文本；不读盘、不碰 738（端到端另见 BrainReadoutRuntimeTest）。
package com.example.zhengdao.baopu.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NeuralReadoutTest {

    private fun sample(
        zone: String = "glans",
        proxy: Int?,
        turgor: Int?,
        adapt: Int? = null,
        arousal: Int? = null,
    ): NeuralSample = NeuralSample(zone, proxy, turgor, adapt, arousal)

    // ── R4：三态各有夹具 ────────────────────────────────────────────────────

    @Test
    fun R4_三态夹具_一致() {
        val line = NeuralReadout.line(listOf(sample(proxy = 2, turgor = 2, adapt = 1, arousal = 3)))
        println("── 1185 R4 一致样本 ── $line")
        assertTrue(line, "互校=一致" in line)
        assertFalse(line, "待核" in line)
        assertFalse(line, "UNVERIFIABLE" in line)
        assertTrue("同一对档 ⇒ 影差 0", "影差=+0" in line)
        assertTrue("单样本一致 ⇒ 不一致率 0.00", "不一致率=0.00" in line)
    }

    @Test
    fun R4_三态夹具_不一致只标待核() {
        val line = NeuralReadout.line(listOf(sample(proxy = 1, turgor = 3, adapt = 2, arousal = 1)))
        println("── 1185 R4 待核样本 ── $line")
        assertTrue(line, "互校=不一致(待核)" in line)
        assertTrue("差异必须带符号出行", "影差=+2" in line)
        assertTrue("单样本不一致 ⇒ 1.00", "不一致率=1.00" in line)
    }

    @Test
    fun R4_三态夹具_右相不可用() {
        val line = NeuralReadout.line(listOf(sample(proxy = 2, turgor = null)))
        println("── 1185 R4 右相不可用样本 ── $line")
        assertTrue(line, "互校=UNVERIFIABLE" in line)
        assertTrue("右相三档全缺，逐字 absent", "turgor=absent" in line)
        assertTrue("影差也缺", "影差=absent" in line)
        assertTrue("不一致率也缺", "不一致率=absent" in line)
    }

    @Test
    fun R4_裸absent_两相全空才写这一行() {
        assertEquals("[神经读数] absent", NeuralReadout.line(emptyList()))
        assertEquals(
            "样本里四个字段全空等同没有",
            "[神经读数] absent",
            NeuralReadout.line(listOf(sample(proxy = null, turgor = null))),
        )
    }

    // ── R5：不一致不判红（本层根本没有"红"这一态）───────────────────────────

    @Test
    fun R5_不一致不判红_F3夹具() {
        val line = NeuralReadout.line(listOf(sample(proxy = 0, turgor = 3)))
        assertEquals(CrossState.PENDING, NeuralReadout.cross(0, 3))
        assertEquals(3, CrossState.values().size)
        assertFalse("三态里不许有 RED/判红", CrossState.values().any { it.name == "RED" })
        for (token in listOf("RED", "判红", "判为红", "verdict")) {
            assertFalse("不一致行不许出现判红记号 $token：$line", token in line)
        }
        assertTrue("只标待核", "不一致(待核)" in line)
        // 负例自检：一致分支也确实不带待核，防止断言恒真。
        assertFalse("负例自检", "待核" in NeuralReadout.line(listOf(sample(proxy = 3, turgor = 3))))
    }

    // ── R6：影子差异与不一致率进读数 ────────────────────────────────────────

    @Test
    fun R6_两样本一不一致_差异与不一致率都进读数() {
        val samples = listOf(
            sample("a", proxy = 1, turgor = 2, adapt = 1, arousal = 0), // 差 +1，不一致
            sample("b", proxy = 2, turgor = 2, adapt = 1, arousal = 0), // 差 0，一致
        )
        val line = NeuralReadout.line(samples)
        println("── 1185 R6 两样本 ── $line")
        assertTrue("首样本（按 zone 排序）的影差", "影差=+1" in line)
        assertTrue("本轮不一致率 = 1/2", "不一致率=0.50" in line)
        assertEquals(1, NeuralReadout.shadowDiff(samples[0]))
        assertEquals(0, NeuralReadout.shadowDiff(samples[1]))
    }

    @Test
    fun R6_缺一侧的样本不进分母_不造0() {
        val samples = listOf(
            sample("a", proxy = 1, turgor = 1, adapt = 1, arousal = 0), // 有效：一致
            sample("b", proxy = null, turgor = 2),                      // 缺左相：不进分母
            sample("c", proxy = 2, turgor = null),                      // 缺右相：不进分母
        )
        assertEquals("分母只数两档齐的样本", 0.0, NeuralReadout.mismatchRate(samples)!!, 0.0)
        assertNull("全缺时不一致率是 absent 不是 0", NeuralReadout.mismatchRate(listOf(samples[1])))
        val line = NeuralReadout.line(listOf(samples[1]))
        assertTrue(line, "不一致率=absent" in line)
    }

    // ── F1：缺读数却出 0 档 ⇒ 红 ────────────────────────────────────────────

    @Test
    fun F1_缺读数出0档必被咬住() {
        // 路径 A：完全没有样本 ⇒ 早退，写裸 absent。
        val empty = NeuralReadout.line(emptyList())
        assertEquals("缺读数只有裸 absent", "[神经读数] absent", empty)
        for (fabricated in listOf("turgor=0", "adapt=0", "arousal=0")) {
            assertFalse("F1：缺读数不许补 $fabricated", fabricated in empty)
        }
        // 路径 B：**有样本但某档缺** —— 真正会"补 0"的是这条，逐档渲染才经过 tier()。
        // 只测路径 A 的夹具咬不到 tier()：2026-12-08 实测把 tier() 的 absent 改成 "0"，
        // 路径 A 仍然全绿（空表早退根本不调 tier），所以这条断言是必需的。
        val partial = NeuralReadout.line(listOf(sample(proxy = 1, turgor = null)))
        assertTrue("F1：右相缺档必须逐字 absent：$partial", "turgor=absent" in partial)
        assertFalse("F1：缺档不许补 0 档：$partial", "turgor=0" in partial)
        assertTrue("F1：adapt 缺档同样 absent：$partial", "adapt=absent" in partial)
        assertTrue("F1：arousal 缺档同样 absent：$partial", "arousal=absent" in partial)
        // 负例自检：真有 0 档时照样允许写 0，判据不是"见 0 就红"。
        assertTrue("负例自检：真 0 档可写", "turgor=0" in NeuralReadout.line(listOf(sample(proxy = 0, turgor = 0, adapt = 0, arousal = 0))))
    }

    @Test
    fun R2_三档映射有值_逐字样例() {
        val line = NeuralReadout.line(listOf(sample(proxy = 3, turgor = 2, adapt = 1, arousal = 3)))
        println("── 1185 R2 样本行 ── $line")
        assertTrue("turgor 档", "turgor=2" in line)
        assertTrue("adapt 档", "adapt=1" in line)
        assertTrue("arousal 档", "arousal=3" in line)
        assertTrue("档域上界 3", MapToTier.TIER_MAX == 3)
    }
}
