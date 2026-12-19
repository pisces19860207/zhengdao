// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百一十八批 · 方向判据的**行为**验收（不只钉固定序——1404 证明固定序稳定
// ≠ 方向对）。用真实业务文案做对照样本：短＝都行/算了，长＝那条仔细斟酌的长文案。
// 判据：R2 没空时短选项被提前；R3 原始下标不主导；R4 同集合/确定性/只排序不判定。
package com.example.zhengdao.baopu.brain

import com.example.zhengdao.baopu.state.profile.LeftPhaseBridge
import com.example.zhengdao.baopu.state.profile.UserState
import com.example.zhengdao.baopu.state.profile.UserTimeBudget
import com.example.zhengdao.baopu.worldmodel.RankDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RankDirectionBehaviorTest {

    /** 时间预算＝没有：正是 1401 §七.2 立此存照的那一档。 */
    private val noBudget = UserState().copy(timeBudget = UserTimeBudget.NONE)

    private val shortA = "都行"
    private val shortB = "算了"
    private val long = "换个方案再仔细斟酌一下要不要现在就动手"

    @Test
    fun `R2_时间预算没有档下短选项被提前`() {
        val options = listOf(shortA, long, shortB)
        val out = LeftPhaseBridge.orderOptions(options, noBudget)
        assertEquals("同集合（只换先后）", options.sorted(), out.sorted())
        assertEquals("短选项在前、长选项退后", listOf(shortA, shortB, long), out)
        assertTrue("被提前的必须是短选项，长文案不得排第一：${out}", out.first() != long)
        assertTrue("长文案必须退到最后：${out}", out.last() == long)
    }

    @Test
    fun `R3_原始下标不主导_同一长文案换原序位置仍被排后`() {
        // 同一组业务文案，只把长文案的原始下标从「中间」换到「第一」。
        // 旧判据（relevanceTier=if(index<2)、ruleTier=3-index）会把 index0 的长文案顶到前；
        // 新判据去掉下标干扰后，长文案无论原序在哪都因档低而退后。
        val longFirst = listOf(long, shortA, shortB)
        val longMiddle = listOf(shortA, long, shortB)
        val outFirst = LeftPhaseBridge.orderOptions(longFirst, noBudget)
        val outMiddle = LeftPhaseBridge.orderOptions(longMiddle, noBudget)
        assertEquals("长文案原序第一也应退到最后：${outFirst}", long, outFirst.last())
        assertEquals("长文案原序中间也应退到最后：${outMiddle}", long, outMiddle.last())
        assertEquals("两条短文案稳定保持原序", shortA, outFirst.first())
        assertEquals("同集合", longFirst.sorted(), outFirst.sorted())
    }

    @Test
    fun `R4_只排序不判定_同集合且确定性`() {
        val options = listOf(shortA, long, shortB)
        val one = LeftPhaseBridge.orderOptions(options, noBudget)
        val two = LeftPhaseBridge.orderOptions(options, noBudget)
        assertEquals("同输入同输出", one, two)
        assertEquals("候选集合不变", options.sorted(), one.sorted())
        assertEquals("候选数不变", options.size, one.size)
    }

    @Test
    fun `R2_反驳旧极性_若把长文案记高档则此序不成立`() {
        // 负例：旧实现 effortTier(长)=3 会把 long 顶到第一，与本判据相反。
        // 这里直接证明「按新极性算出的档」短>长，判据不是恒真的。
        val shortTier = RankDirection.effortTier(shortA)
        val longTier = RankDirection.effortTier(long)
        assertTrue("短文案档必须高于长文案档（短=$shortTier, 长=$longTier）", shortTier > longTier)
        assertTrue("短文案档须是最高档 3", shortTier == 3)
        assertTrue("长文案档须是最低档 0", longTier == 0)
    }
}
