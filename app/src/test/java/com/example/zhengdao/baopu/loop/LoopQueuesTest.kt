// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段A · 错题 / 缺口两队列测试：
// 两本物理分开、混装拒读、同 key 不重复堆、每条 ref 必须可跳。
package com.example.zhengdao.baopu.loop

import java.io.File
import java.nio.file.Files
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal class LoopQueuesTest {

    private val dirs = mutableListOf<File>()

    private fun ws(): File = Files.createTempDirectory("loop-queues-").toFile().also { dirs += it }

    @After
    fun cleanup() {
        dirs.forEach { runCatching { it.deleteRecursively() } }
    }

    private fun ev() = listOf(Evidence("file", "file:doc/a.md", 3))

    @Test
    fun `错题与缺口物理分本写入`() {
        val queues = LoopQueues(ws())
        assertTrue(queues.addGap("g1", "身.体力", "待补：体力未知", "ledger:缺口队列.jsonl#g1", ev(), BItemp(1L, 2L)))
        assertTrue(queues.addWrong("w1", "形状.垂度", "730 写 2 ↔ 727 写 0", "ledger:冲突账.jsonl#sim:1", ev(), BItemp(1L, 2L)))
        assertEquals(1, queues.gap().size)
        assertEquals(1, queues.wrong().size)
        assertEquals(QueueKind.GAP, queues.gap().single().kind)
        assertEquals(QueueKind.WRONG, queues.wrong().single().kind)
        assertTrue(File(queues.fileOf(QueueKind.WRONG).parentFile, LedgerFiles.WRONG).isFile)
        assertTrue(File(queues.fileOf(QueueKind.GAP).parentFile, LedgerFiles.GAP).isFile)
        assertFalse(LedgerFiles.WRONG == LedgerFiles.GAP)
    }

    @Test
    fun `混装进错题本的缺口行被拒读`() {
        val root = ws()
        val queues = LoopQueues(root)
        assertTrue(queues.addGap("g1", "身.体力", "待补", "ledger:缺口队列.jsonl#g1", ev(), BItemp(1L, 2L)))
        val gapLine = File(queues.fileOf(QueueKind.GAP).parentFile, LedgerFiles.GAP).readText().trim()
        File(queues.fileOf(QueueKind.WRONG).parentFile, LedgerFiles.WRONG).appendText(gapLine + "\n")
        assertTrue("错题本不认 gap 行", queues.wrong().isEmpty())
        assertEquals("缺口本自己那条还在", 1, queues.gap().size)
    }

    @Test
    fun `同key不重复堆且ref必须可跳`() {
        val queues = LoopQueues(ws())
        assertTrue(queues.addWrong("w1", "目标", "摘要", "ledger:冲突账.jsonl#c1", ev(), BItemp(1L, 2L)))
        assertFalse("同 key 第二次不再堆", queues.addWrong("w1", "目标", "摘要", "ledger:冲突账.jsonl#c1", ev(), BItemp(3L, 4L)))
        assertEquals(1, queues.wrong().size)
        assertTrue("不可跳 ref 必须被拒", runCatching {
            queues.addGap("g-bad", "目标", "摘要", "no-scheme", ev(), BItemp(1L, 2L))
        }.isFailure)
        assertEquals(0, queues.gap().size)
    }

    @Test
    fun `队列每行落盘带kind和可跳ref`() {
        val root = ws()
        val queues = LoopQueues(root)
        assertTrue(queues.addWrong("w1", "形状", "两边对不上", "ledger:冲突账.jsonl#c1", ev(), BItemp(1L, 2L)))
        val raw = File(queues.fileOf(QueueKind.WRONG).parentFile, LedgerFiles.WRONG).readLines().single()
        val o = JSONObject(raw)
        assertEquals("wrong", o.getString("kind"))
        assertTrue(LoopRefs.jumpable(o.getString("ref")))
        val item = queues.wrong().single()
        val jump = LoopRefs.parse(item.ref)!!
        assertEquals("c1", jump.anchor)
        assertEquals(item.id, "wrong:w1")
    }

    @Test
    fun `租约_claim落盘owner与起止时间且可回读`() {
        val root = ws()
        val q = LoopQueues(root)
        assertTrue(q.addGap("g1", "身.体力", "待补", "ledger:缺口队列.jsonl#g1", ev(), BItemp(1L, 2L)))
        val lease = q.claimLease(QueueKind.GAP, "g1", 1_000L, 5_000L) ?: error("认领应成功")
        assertTrue(lease.owner.startsWith(QueueLeasePolicy.OWNER_PREFIX))
        assertEquals(1_000L, lease.startedAtMs)
        assertEquals(6_000L, lease.expiresAtMs)
        val rows = q.fileOf(QueueKind.GAP).readLines().map { JSONObject(it) }
        assertEquals(2, rows.size)
        val row = rows.last()
        assertEquals("state", row.getString("op"))
        assertEquals("processing", row.getString("state"))
        assertEquals(lease.owner, row.getString("leaseOwner"))
        assertEquals(1_000L, row.getLong("leaseStartedAtMs"))
        assertEquals(6_000L, row.getLong("leaseExpiresAtMs"))
        assertEquals(0, row.getInt("attempts"))
        val back = LoopQueues(root).find(QueueKind.GAP, "g1") ?: error("回读不到")
        assertEquals(QueueState.PROCESSING, back.state)
        assertEquals(lease.owner, back.leaseOwner)
        assertEquals(lease.startedAtMs, back.leaseStartedAtMs)
        assertEquals(lease.expiresAtMs, back.leaseExpiresAtMs)
        assertEquals(0, back.attempts)
    }

    @Test
    fun `租约_边界未到期不回收_到期点回收且重复回收幂等`() {
        val root = ws()
        val q = LoopQueues(root)
        assertTrue(q.addGap("g1", "身.体力", "待补", "ledger:缺口队列.jsonl#g1", ev(), BItemp(1L, 2L)))
        val first = q.claimLease(QueueKind.GAP, "g1", 1_000L, 100L) ?: error("首次认领应成功")
        val file = q.fileOf(QueueKind.GAP)
        val afterClaim = file.readLines().size
        assertEquals("TTL-1 不回收", 0, q.recoverExpired(1_099L))
        assertEquals(afterClaim, file.readLines().size)
        assertEquals(QueueState.PROCESSING, q.find(QueueKind.GAP, "g1")!!.state)
        assertTrue("未过期不能被第二个 claim 抢走", q.claimLease(QueueKind.GAP, "g1", 1_099L, 100L) == null)
        assertEquals(afterClaim, file.readLines().size)

        assertEquals("到期点回收", 1, q.recoverExpired(1_100L))
        val back = q.find(QueueKind.GAP, "g1")!!
        assertEquals(QueueState.PENDING, back.state)
        assertEquals(0, back.attempts)
        assertEquals("", back.note)
        assertEquals("", back.leaseOwner)
        assertEquals(0L, back.leaseStartedAtMs)
        assertEquals(0L, back.leaseExpiresAtMs)
        val afterRecover = file.readLines().size
        assertEquals("重复回收幂等", 0, q.recoverExpired(1_100L))
        assertEquals(0, q.recoverExpired(9_999L))
        assertEquals(afterRecover, file.readLines().size)

        val second = q.claimLease(QueueKind.GAP, "g1", 1_100L, 100L) ?: error("再次认领应成功")
        assertTrue("每次 claim 新令牌", second.owner != first.owner)
        val afterReclaim = file.readLines().size
        assertFalse(q.resolve(QueueKind.GAP, "g1", "ledger:缺口队列.jsonl#g1", 1_101L, first.owner))
        assertFalse(q.reject(QueueKind.GAP, "g1", "旧令牌驳回", 1_101L, leaseOwner = first.owner))
        assertFalse(q.fail(QueueKind.GAP, "g1", "旧令牌失败", 1_101L, first.owner))
        assertEquals("旧 owner 拒绝时不写行", afterReclaim, file.readLines().size)
        assertTrue(q.resolve(QueueKind.GAP, "g1", "ledger:缺口队列.jsonl#g1", 1_102L, second.owner))
        val done = q.all(QueueKind.GAP).single()
        assertEquals(QueueState.RESOLVED, done.state)
        assertEquals("终态清租约", "", done.leaseOwner)
    }

    @Test
    fun `租约_失败后再次claim崩溃回收保留attempts与lastFailure且note语义不变`() {
        val root = ws()
        val q = LoopQueues(root)
        assertTrue(q.addGap("g1", "身.体力", "待补", "ledger:缺口队列.jsonl#g1", ev(), BItemp(1L, 2L)))
        val first = q.claimLease(QueueKind.GAP, "g1", 1_000L, 100L) ?: error("首次认领应成功")
        assertTrue(q.fail(QueueKind.GAP, "g1", "第一轮失败", 1_001L, first.owner))
        val failed = q.find(QueueKind.GAP, "g1")!!
        assertEquals(QueueState.PENDING, failed.state)
        assertEquals(1, failed.attempts)
        assertEquals("第一轮失败", failed.note)
        assertEquals("第一轮失败", failed.lastFailure)

        val crash = q.claimLease(QueueKind.GAP, "g1", 1_010L, 100L) ?: error("再次认领应成功")
        val processing = q.find(QueueKind.GAP, "g1")!!
        assertEquals(QueueState.PROCESSING, processing.state)
        assertEquals("claim 不清 attempts", 1, processing.attempts)
        assertEquals("claim 清当前 note", "", processing.note)
        assertEquals("claim 保留 lastFailure", "第一轮失败", processing.lastFailure)
        assertEquals(crash.owner, processing.leaseOwner)

        val beforeExpire = q.fileOf(QueueKind.GAP).readLines().size
        assertEquals("未到期不回收", 0, q.recoverExpired(1_109L))
        assertEquals(beforeExpire, q.fileOf(QueueKind.GAP).readLines().size)
        assertEquals("崩溃后到期回收", 1, q.recoverExpired(1_110L))
        val back = q.find(QueueKind.GAP, "g1")!!
        assertEquals(QueueState.PENDING, back.state)
        assertEquals(1, back.attempts)
        assertEquals("", back.note)
        assertEquals("第一轮失败", back.lastFailure)
        assertEquals("", back.leaseOwner)

        val third = q.claimLease(QueueKind.GAP, "g1", 1_111L, 100L) ?: error("回收后应可再认领")
        assertTrue(q.resolve(QueueKind.GAP, "g1", "ledger:缺口队列.jsonl#g1", 1_112L, third.owner))
        val done = q.all(QueueKind.GAP).single()
        assertEquals(QueueState.RESOLVED, done.state)
        assertEquals(1, done.attempts)
        assertEquals("第一轮失败", done.lastFailure)
    }

    @Test
    fun `租约_旧格式无租约字段用at算过期_缺at即过期且不编造owner`() {
        val root = ws()
        val q = LoopQueues(root)
        assertTrue(q.addGap("leg", "身.体力", "待补", "ledger:缺口队列.jsonl#leg", ev(), BItemp(1L, 2L)))
        q.fileOf(QueueKind.GAP).appendText(
            """{"v":1,"op":"state","kind":"gap","id":"gap:leg","key":"leg","state":"processing","attempts":2,"resRef":"","note":"旧备注","at":1000}""" + "\n",
        )
        val old = q.find(QueueKind.GAP, "leg")!!
        assertEquals(QueueState.PROCESSING, old.state)
        assertEquals("不编造 owner", "", old.leaseOwner)
        assertEquals(1_000L, old.leaseStartedAtMs)
        assertEquals(1_000L + QueueLeasePolicy.TTL_MS, old.leaseExpiresAtMs)
        assertEquals(2, old.attempts)
        assertEquals("旧备注", old.note)
        assertEquals(0, q.recoverExpired(1_000L + QueueLeasePolicy.TTL_MS - 1L))
        assertEquals(QueueState.PROCESSING, q.find(QueueKind.GAP, "leg")!!.state)
        assertEquals(1, q.recoverExpired(1_000L + QueueLeasePolicy.TTL_MS))
        val back = q.find(QueueKind.GAP, "leg")!!
        assertEquals(QueueState.PENDING, back.state)
        assertEquals(2, back.attempts)
        assertEquals("旧备注", back.note)
        assertEquals("", back.leaseOwner)

        val root2 = ws()
        val q2 = LoopQueues(root2)
        assertTrue(q2.addGap("leg2", "身.体力", "待补", "ledger:缺口队列.jsonl#leg2", ev(), BItemp(1L, 2L)))
        q2.fileOf(QueueKind.GAP).appendText(
            """{"v":1,"op":"state","kind":"gap","id":"gap:leg2","key":"leg2","state":"processing","attempts":1,"resRef":"","note":"缺时间"}""" + "\n",
        )
        val noTime = q2.find(QueueKind.GAP, "leg2")!!
        assertEquals("", noTime.leaseOwner)
        assertEquals(0L, noTime.leaseStartedAtMs)
        assertEquals(0L, noTime.leaseExpiresAtMs)
        assertEquals(1, q2.recoverExpired(1L))
        val back2 = q2.find(QueueKind.GAP, "leg2")!!
        assertEquals(QueueState.PENDING, back2.state)
        assertEquals(1, back2.attempts)
        assertEquals("缺时间", back2.note)
    }

    @Test
    fun `租约_写闸拒绝时不落盘返回失败_恢复后可回收`() {
        val root = ws()
        val q = LoopQueues(root)
        assertTrue(q.addGap("g1", "身.体力", "待补", "ledger:缺口队列.jsonl#g1", ev(), BItemp(1L, 2L)))
        val denied = LoopQueues(root) { _, _ -> false }
        val file = q.fileOf(QueueKind.GAP)
        assertTrue(denied.claimLease(QueueKind.GAP, "g1", 1_000L, 100L) == null)
        assertEquals(1, file.readLines().size)
        assertEquals(QueueState.PENDING, LoopQueues(root).find(QueueKind.GAP, "g1")!!.state)

        assertTrue(q.claimLease(QueueKind.GAP, "g1", 1_000L, 100L) != null)
        val before = file.readLines().size
        assertEquals(0, denied.recoverExpired(1_100L))
        assertEquals(before, file.readLines().size)
        assertEquals(QueueState.PROCESSING, LoopQueues(root).find(QueueKind.GAP, "g1")!!.state)
        assertEquals(1, q.recoverExpired(1_100L))
        assertEquals(QueueState.PENDING, LoopQueues(root).find(QueueKind.GAP, "g1")!!.state)
    }

    @Test
    fun `租约_终态多次恢复claim失败调用均无副作用不重入队`() {
        val root = ws()
        val q = LoopQueues(root)
        assertTrue(q.addGap("g1", "身.体力", "待补", "ledger:缺口队列.jsonl#g1", ev(), BItemp(1L, 2L)))
        assertTrue(q.addGap("g2", "身.体力", "待补", "ledger:缺口队列.jsonl#g2", ev(), BItemp(1L, 2L)))
        val l1 = q.claimLease(QueueKind.GAP, "g1", 1_000L, 100L) ?: error("认领应成功")
        assertTrue(q.resolve(QueueKind.GAP, "g1", "ledger:缺口队列.jsonl#g1", 1_001L, l1.owner))
        val l2 = q.claimLease(QueueKind.GAP, "g2", 1_000L, 100L) ?: error("认领应成功")
        assertTrue(q.reject(QueueKind.GAP, "g2", "不成立", 1_001L, "ledger:缺口队列.jsonl#g2", l2.owner))
        val file = q.fileOf(QueueKind.GAP)
        val before = file.readLines().size
        repeat(3) { assertEquals(0, q.recoverExpired(9_999_999L)) }
        listOf("g1", "g2").forEach { key ->
            assertTrue(q.claimLease(QueueKind.GAP, key, 2_000L) == null)
            assertFalse(q.fail(QueueKind.GAP, key, "x", 2_000L, l1.owner))
            assertFalse(q.reject(QueueKind.GAP, key, "x", 2_000L, leaseOwner = l2.owner))
            assertFalse(q.resolve(QueueKind.GAP, key, "ledger:缺口队列.jsonl#$key", 2_000L, l1.owner))
        }
        assertEquals(before, file.readLines().size)
        assertEquals(QueueState.RESOLVED, q.find(QueueKind.GAP, "g1")!!.state)
        assertEquals(QueueState.REJECTED, q.find(QueueKind.GAP, "g2")!!.state)
        assertTrue(q.gap().isEmpty())
    }
}