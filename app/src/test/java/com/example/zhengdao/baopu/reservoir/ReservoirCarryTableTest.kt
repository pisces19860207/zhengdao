// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十八批 · 会话 carry 隔离／边界重置／并发访问／有界淘汰（R3）。
package com.example.zhengdao.baopu.reservoir

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class ReservoirCarryTableTest {

    private fun active(tier: Int, session: String, timeMs: Long): TemporalEvent = TemporalEvent(
        session = session,
        zone = "world_state",
        timeMs = timeMs,
        worldEventTier = tier,
        anomaly = tier,
    )

    @Test
    fun R3_多会话carry隔离_交错推进不串状态() {
        ReservoirShadow.resetForTest()
        ReservoirShadow.install()
        try {
            val a1 = ReservoirShadow.onSessionRoundEnd("A", 1, listOf(active(3, "A", 100L)))
            val b1 = ReservoirShadow.onSessionRoundEnd("B", 2, listOf(active(1, "B", 200L)))
            assertNotNull(a1)
            assertNotNull(b1)
            val cA1 = ReservoirShadow.carryOf("A")
            val cB1 = ReservoirShadow.carryOf("B")
            assertNotNull(cA1)
            assertNotNull(cB1)
            assertFalse("不同会话起点不同 carry 不可相同", cA1!!.sameState(cB1))
            assertEquals(4L, cA1.totalSteps)
            assertEquals(4L, cB1!!.totalSteps)
            assertEquals(2, ReservoirShadow.sessionCount())

            // 交错推进：A 的第二轮只在 A 的 carry 上累加，B 不受影响
            val a2 = ReservoirShadow.onSessionRoundEnd("A", 3, listOf(active(3, "A", 300L)))
            assertNotNull(a2)
            assertEquals(8L, ReservoirShadow.carryOf("A")!!.totalSteps)
            assertTrue("B 的 carry 不被 A 推进", cB1.sameState(ReservoirShadow.carryOf("B")))
        } finally {
            ReservoirShadow.resetForTest()
        }
    }

    @Test
    fun R3_同会话跨轮保留_边界切换重置不继承旧态() {
        ReservoirShadow.resetForTest()
        ReservoirShadow.install()
        try {
            val r1 = ReservoirShadow.onSessionRoundEnd("S1", 1, listOf(active(2, "S1", 10L)))
            val r2 = ReservoirShadow.onSessionRoundEnd("S1", 2, listOf(active(2, "S1", 20L)))
            assertNotNull(r1)
            assertNotNull(r2)
            assertEquals("两轮各 1 活跃事件 × 4 步", 8L, ReservoirShadow.carryOf("S1")!!.totalSteps)
            assertEquals("同会话边界不切换", 0L, ReservoirShadow.boundarySwitches())
            // 切到 S2：必须从空状态起跑（totalSteps=4），且与全新单会话首轮逐项一致
            assertNotNull(ReservoirShadow.onSessionRoundEnd("S2", 3, listOf(active(2, "S2", 30L))))
            assertEquals(1L, ReservoirShadow.boundarySwitches())
            assertEquals(4L, ReservoirShadow.carryOf("S2")!!.totalSteps)
            assertFalse("S2 不继承 S1 状态", ReservoirShadow.carryOf("S1")!!.sameState(ReservoirShadow.carryOf("S2")))
            // 显式重置 S1：只清 S1，S2 保留
            assertTrue(ReservoirShadow.resetSession("S1"))
            assertNull(ReservoirShadow.carryOf("S1"))
            assertNotNull(ReservoirShadow.carryOf("S2"))
            // 切回 S1：跨边界重置后从空起跑，不复用旧 S1 carry
            assertNotNull(ReservoirShadow.onSessionRoundEnd("S1", 4, listOf(active(2, "S1", 40L))))
            assertEquals(4L, ReservoirShadow.carryOf("S1")!!.totalSteps)
            assertEquals(2L, ReservoirShadow.boundarySwitches())
        } finally {
            ReservoirShadow.resetForTest()
        }
    }

    @Test
    fun R3_并发访问_同会话serialize_多会话不串() {
        ReservoirShadow.resetForTest()
        ReservoirShadow.install()
        val threads = 8
        val perThread = 10
        val pool = Executors.newFixedThreadPool(threads)
        val start = CountDownLatch(1)
        val done = CountDownLatch(threads)
        val errors = java.util.Collections.synchronizedList(mutableListOf<Throwable>())
        try {
            repeat(threads) { t ->
                pool.submit {
                    try {
                        start.await(5L, TimeUnit.SECONDS)
                        val session = "C${t % 2}"
                        repeat(perThread) { k ->
                            ReservoirShadow.onSessionRoundEnd(
                                session,
                                (k + 1).toLong(),
                                listOf(active(1 + (t % 3), session, (t * 100 + k).toLong())),
                            )
                        }
                    } catch (e: Throwable) {
                        errors.add(e)
                    } finally {
                        done.countDown()
                    }
                }
            }
            start.countDown()
            assertTrue("并发线程须在 30s 内结束", done.await(30L, TimeUnit.SECONDS))
            assertTrue("并发不得抛错：$errors", errors.isEmpty())
            // 两会话各被 4 个线程 × 10 轮 = 40 活跃事件，每事件 4 步 ⇒ 160 步
            for (session in listOf("C0", "C1")) {
                val carry = ReservoirShadow.carryOf(session)
                assertNotNull("会话 $session carry 不得丢失", carry)
                assertEquals("会话 $session 步数须与活跃轮数严格一致", 160L, carry!!.totalSteps)
                assertTrue(carry.windowSteps in 0..ReservoirParams.MAX_STEPS_PER_WINDOW)
                assertEquals(ReservoirParams.CARRY_HEADER_BYTES + 2 * ReservoirParams.N_DEFAULT, carry.bytes)
            }
            assertEquals(2, ReservoirShadow.sessionCount())
        } finally {
            pool.shutdownNow()
            ReservoirShadow.resetForTest()
        }
    }

    @Test
    fun R3_carry表按会话数有界_最冷淘汰() {
        val table = ReservoirCarryTable(maxSessions = 3)
        val c = ReservoirCarry.zero(ReservoirParams.N_DEFAULT)
        table.put("A", c)
        table.put("B", c)
        table.put("C", c)
        assertEquals(3, table.size())
        assertEquals(3 * c.bytes, table.totalBytes())
        table.get("A") // A 变为最近访问
        table.put("D", c)
        assertEquals(3, table.size())
        assertFalse("最冷的 B 应被淘汰", table.sessions().contains("B"))
        assertTrue(table.sessions().containsAll(listOf("A", "C", "D")))
        assertTrue(table.remove("A"))
        assertEquals(2, table.size())
        table.clear()
        assertEquals(0, table.size())
        assertEquals(0, table.totalBytes())
    }
}
