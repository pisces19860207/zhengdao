// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十四批 · R1/R2/R3/R7 行为测试：1024 共享 reservoir、事件驱动、有界跨轮状态、
// 固定随机权、低维共享 readout、16 候选不重建网。
package com.example.zhengdao.baopu.reservoir

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReservoirCoreTest {

    private fun active(t: Int = 1): TemporalEvent = TemporalEvent(
        session = "S0",
        zone = "glans",
        timeMs = t * 5L,
        worldEventTier = 2,
        tierChange = 1,
        toolOutcome = 1,
        simAbsentDelta = 1,
        latencyBucket = 2,
        anomaly = 1,
        pendingEscalationProxy = 1,
    )

    private fun quiet(): TemporalEvent = TemporalEvent(session = "S0", zone = "glans", timeMs = 5L)

    @Test
    fun R1_默认1024共享reservoir_16k突触_固定随机拓扑() {
        val m = ReservoirMachine()
        assertEquals(1024, m.n)
        assertEquals(16384, ReservoirParams.synapses(m.n))
        assertEquals(ReservoirParams.FAN_IN, 16)
        assertEquals(819, m.topology.excCount)
        // 每个神经元 16 条入边、不自连、无重复
        for (post in 0 until 1024) {
            val seen = HashSet<Int>()
            for (k in 0 until ReservoirParams.FAN_IN) {
                val pre = m.topology.pre[post * ReservoirParams.FAN_IN + k].toInt()
                assertTrue(pre in 0 until 1024)
                assertNotEquals(post, pre)
                assertTrue("入边不许重复 post=$post pre=$pre", seen.add(pre))
            }
        }
        // 固定权：同 seed 同拓扑；换 seed 换拓扑；跑完事件拓扑摘要不变（冻结）
        val before = m.topologyDigest()
        m.runRound(listOf(active()))
        assertEquals("运行期不许改拓扑/权重", before, m.topologyDigest())
        assertEquals("同 seed 两次构造同一张图", ReservoirMachine().topologyDigest(), before)
        assertNotEquals("换 seed 必须换图", ReservoirMachine(1024, 0x5eedL).topologyDigest(), before)
        // 规模闭集：512/2048/4096 可建，非法规模当场红
        assertEquals(512, ReservoirMachine(ReservoirParams.N_NARROW).n)
        assertEquals(2048, ReservoirMachine(ReservoirParams.N_RESERVE).n)
        assertEquals(4096, ReservoirMachine(ReservoirParams.N_CEIL).n)
        var rejected = false
        try {
            ReservoirMachine(1000)
        } catch (e: IllegalArgumentException) {
            rejected = true
        }
        assertTrue("非闭集规模必须拒绝", rejected)
        // 结构内存 1024 在 96KB 量级（含工作态实测约 114KiB，不含 JVM 对象头）
        val mem = m.memoryBytes()
        assertTrue("1024 结构内存应远小于 160KiB，实测 $mem", mem in 90_000..160_000)
    }

    @Test
    fun R2_事件驱动_安静事件零步进_安静轮跳过() {
        val m = ReservoirMachine(ReservoirParams.N_NARROW)
        val base = ReservoirCarry.zero(m.n)
        val quietRound = m.runRound(listOf(quiet(), quiet()), base)
        assertTrue("全安静轮必须跳过", quietRound.skipped)
        assertEquals(0, quietRound.steps)
        assertEquals(0, quietRound.activeEvents)
        assertEquals(2, quietRound.quietEvents)
        assertTrue("安静轮不许改 carry", base.sameState(quietRound.carry))

        val mixed = m.runRound(listOf(quiet(), active(1), quiet()), base)
        assertFalse(mixed.skipped)
        assertEquals(1, mixed.activeEvents)
        assertEquals(2, mixed.quietEvents)
        assertEquals(ReservoirParams.STEPS_PER_EVENT, mixed.steps)
        assertEquals(ReservoirParams.STEPS_PER_EVENT, mixed.carry.windowSteps)
        assertFalse("活跃事件必须改状态", base.sameState(mixed.carry))
    }

    @Test
    fun R2_跨轮只留压缩有界carry_1200步每窗到顶压缩() {
        val m = ReservoirMachine()
        val start = ReservoirCarry.zero(m.n)
        assertEquals(2 * 1024 + ReservoirParams.CARRY_HEADER_BYTES, start.bytes)
        val round1 = m.runRound(listOf(active(1), active(2)), null)
        assertEquals(8, round1.carry.windowSteps)
        assertEquals(8L, round1.carry.totalSteps)
        assertEquals(start.bytes, round1.carry.bytes)
        // 第二轮从压缩 carry 接着跑：步数累计，carry 字节数恒定
        val round2 = m.runRound(listOf(active(3)), round1.carry)
        assertEquals(12, round2.carry.windowSteps)
        assertEquals(12L, round2.carry.totalSteps)
        assertEquals(start.bytes, round2.carry.bytes)
        assertEquals(3L, round2.carry.activeEvents)
        // 有界：连续 400 个活跃事件 = 1600 步 → 到 1200 步先压缩再翻窗，窗口步数回落到上限内
        var carry = round2.carry
        var rolled = 0
        repeat(399) { i ->
            val r = m.runRound(listOf(active(10 + i)), carry)
            carry = r.carry
            rolled += r.windowsRolled
            assertTrue("窗口步数恒在 0..1200", carry.windowSteps in 0..ReservoirParams.MAX_STEPS_PER_WINDOW)
            assertEquals(start.bytes, carry.bytes)
        }
        assertEquals(1608L, carry.totalSteps)
        assertEquals(1, carry.windows)
        assertEquals(1, rolled)
        assertEquals(408, carry.windowSteps)
        // 特征恒有界 0..1
        val f = m.runRound(listOf(active(999)), carry).features
        assertEquals(ReservoirParams.FEATURE_DIM, f.size)
        assertTrue("特征必须在 0..1", f.all { it in 0f..1f })
    }

    @Test
    fun R2_同序列确定性_跨轮carry可续跑() {
        val m1 = ReservoirMachine()
        val m2 = ReservoirMachine()
        val events = listOf(active(1), quiet(), active(2), active(3))
        val a = m1.runRound(events)
        val b = m2.runRound(events)
        assertArrayEquals(a.features, b.features, 0.0f)
        assertTrue(a.carry.sameState(b.carry))
        // 把 carry 写进下一轮：连续两次与拆成两轮结果一致
        val cont1 = m1.runRound(listOf(active(4)), a.carry)
        val cont2 = m2.runRound(listOf(active(4)), b.carry)
        assertArrayEquals(cont1.features, cont2.features, 0.0f)
        assertTrue(cont1.carry.sameState(cont2.carry))
        // 不同事件必须改变状态（负例守卫）
        val other = m1.runRound(listOf(TemporalEvent(worldEventTier = 3, anomaly = 3, pendingEscalationProxy = 3)))
        assertFalse("换输入不许同帧", cont1.features.contentEquals(other.features))
    }

    @Test
    fun R3_读出四出口只出读数_零权重不冒充训练() {
        val zero = ReservoirReadout.zero()
        val f = FloatArray(ReservoirParams.FEATURE_DIM) { 0.5f }
        val neutral = ReservoirReadout.score(zero, f)
        assertEquals(0.0, neutral.rankScore, 1e-9)
        assertEquals(0.5, neutral.nextSurprise, 1e-9)
        assertEquals(0.5, neutral.anomalyScore, 1e-9)
        assertEquals(0, neutral.gateHint)
        // 离线预训练权重：非零、已记录训练规模
        val w = ReservoirPretrained.weights
        assertEquals(700, w.trainedRows)
        assertEquals(7, w.trainSessions)
        assertTrue(w.rank.any { it != 0f })
        val activeRound = ReservoirMachine().runRound(listOf(active()))
        val out = ReservoirReadout.score(w, activeRound.features)
        assertTrue(out.rankScore.isFinite())
        assertTrue(out.nextSurprise in 0.0..1.0)
        assertTrue(out.anomalyScore in 0.0..1.0)
        assertTrue(out.gateHint in 0..3)
        assertTrue(ReservoirPretrained.weights !== zero)
    }

    @Test
    fun R7_16候选共享一份readout_不各开一张网() {
        ReservoirShadow.resetForTest()
        assertNull("未装时无候选读数", ReservoirShadow.rankCandidates(listOf(CandidateTiers("c0", 1, 1, 1, 1))))
        assertFalse(ReservoirShadow.isInstalled())
        ReservoirShadow.install()
        val report = ReservoirShadow.onRoundEnd(1, listOf(active(1)))
        assertNotNull(report)
        assertEquals(1L, ReservoirShadow.readoutCalls())
        val stepsBefore = report!!.windowSteps
        val carryBefore = ReservoirShadow.currentCarry()
        val candidates = (0 until 16).map { i ->
            CandidateTiers("cand-$i", relevanceTier = i % 4, urgencyTier = (i / 4) % 4, ruleTier = (i / 2) % 4, contextTier = i % 3)
        }
        val ranked = ReservoirShadow.rankCandidates(candidates)
        assertNotNull(ranked)
        assertEquals(16, ranked!!.size)
        // 排序：共享基分 + 各候选低维档位项；不重跑 reservoir、不改 carry、不多一次 readout
        assertEquals(1L, ReservoirShadow.readoutCalls())
        assertEquals(16L, ReservoirShadow.candidateReads())
        assertEquals(stepsBefore, report.windowSteps)
        assertTrue(carryBefore!!.sameState(ReservoirShadow.currentCarry()))
        val expectedBase = ReservoirReadout.linear(ReservoirShadow.activeWeights().rank, report.features)
        for (i in 0 until 16) {
            val expect = ReservoirReadout.rankWithCandidate(expectedBase, candidates[i])
            assertEquals(expect, ranked[i].score, 1e-9)
        }
        assertEquals("档位高的候选分更高", true, ranked.last().score > ranked.first().score)
        assertTrue(ranked.all { it.score.isFinite() })
        ReservoirShadow.resetForTest()
    }
}