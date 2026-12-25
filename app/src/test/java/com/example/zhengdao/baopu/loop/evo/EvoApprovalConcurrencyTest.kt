// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百六十九批返修 · 776 审批事务并发测试：
// 人批 / 人驳 / 启动恢复 / 自动提案 全部走同一把 EvoApprovalMutex；
// 连点、并发批准、批准与恢复相撞都不得写出第二行生效（DUPLICATE_EFFECTIVE 不再出现）。
package com.example.zhengdao.baopu.loop.evo

import com.example.zhengdao.baopu.MemoryLayout
import com.example.zhengdao.baopu.agent.OpinionWiring
import java.io.File
import java.nio.file.Files
import java.util.Collections
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal class EvoApprovalConcurrencyTest {

    private val dirs = mutableListOf<File>()
    private val now = 1_700_000_000_000L

    private fun ws(): File = Files.createTempDirectory("evo-race-").toFile().also { dirs += it }

    @After
    fun cleanup() {
        dirs.forEach { runCatching { it.deleteRecursively() } }
    }

    private fun productsOf(root: File) {
        val products = MemoryLayout.productsDir(root).also { it.mkdirs() }
        OpinionWiring.installConflictProducts { products }
    }

    private fun submitOk(root: File, id: String): EvoSubmitResult = EvoService.submit(
        root, EvoFixtures.proposal(id = id), ChancellorVote.APPROVE, ChancellorVote.APPROVE, listOf("ce1"), now,
    )

    @Test
    fun `并发批准同卡_只有一个成功_只落一行生效_审计无重复`() {
        repeat(5) { round ->
            val root = ws()
            productsOf(root)
            val id = "p-race-$round"
            assertEquals(EvoProposalStatus.PENDING_HUMAN, submitOk(root, id).status)
            val threads = 8
            val start = CountDownLatch(1)
            val approved = AtomicInteger()
            val results = Collections.synchronizedList(ArrayList<EvoApproveResult>())
            val pool = Executors.newFixedThreadPool(threads)
            try {
                val futures = (1..threads).map {
                    pool.submit {
                        start.await(5, TimeUnit.SECONDS)
                        val r = EvoService.approveByUser(root, id, now + 1)
                        if (r.approved) approved.incrementAndGet()
                        results += r
                    }
                }
                start.countDown()
                futures.forEach { it.get(15, TimeUnit.SECONDS) }
            } finally {
                pool.shutdownNow()
            }
            assertEquals("第 $round 轮只许一人批准成功", 1, approved.get())
            assertEquals("只许一行生效", 1, EvoLedger(root).effectiveRowsFor(id).size)
            assertEquals("只许一条 approved=true 审批行", 1, EvoLedger(root).approvals().count { it.approved })
            assertTrue(EvoApprovalTxn.audit(EvoLedger(root)).clean)
            assertEquals(0.25, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
            assertTrue(
                "失败者只能是 DUPLICATE / NOT_PENDING",
                results.filter { !it.approved }.all {
                    it.fail == EvoApproveFail.DUPLICATE || it.fail == EvoApproveFail.NOT_PENDING
                },
            )
        }
    }

    @Test
    fun `批准写生效参数时与启动恢复并发_恢复等锁不写第二行生效`() {
        val root = ws()
        productsOf(root)
        assertEquals(EvoProposalStatus.PENDING_HUMAN, submitOk(root, "p-lock").status)
        val gateEntered = CountDownLatch(1)
        val gateRelease = CountDownLatch(1)
        val gateArmed = AtomicBoolean(true)
        val gated = EvoLedger(root, writeGate = { name ->
            if (name == EvoFiles.EFFECTIVE && gateArmed.compareAndSet(true, false)) {
                gateEntered.countDown()
                gateRelease.await(5, TimeUnit.SECONDS)
            }
            true
        })
        val pool = Executors.newFixedThreadPool(2)
        try {
            // 现场：批准已落 approval=true / APPROVED 状态，正要写生效参数时停在闸内（仍持统一锁）
            val approveFuture = pool.submit(Callable { EvoService.approveByUser(root, "p-lock", now + 1, gated) })
            assertTrue("批准应走到写生效参数前（闸内）", gateEntered.await(5, TimeUnit.SECONDS))
            // 这时启动恢复 / 收工恢复也来 recover：必须等在锁外，不许抢先补写第二行生效
            val recoverFuture = pool.submit(Callable { EvoApprovalTxn.recover(root, now + 2, gated) })
            Thread.sleep(200)
            assertFalse("恢复必须等同锁（批准未收尾不得抢写）", recoverFuture.isDone)
            gateRelease.countDown()
            assertTrue(approveFuture.get(10, TimeUnit.SECONDS).approved)
            val report = recoverFuture.get(10, TimeUnit.SECONDS)
            assertTrue("批准已收尾 ⇒ 恢复无事可做", report.recovered.isEmpty())
            assertEquals("并发下只许一行生效", 1, EvoLedger(root).effectiveRowsFor("p-lock").size)
            assertTrue(EvoApprovalTxn.audit(EvoLedger(root)).clean)
            assertEquals(0.25, EvoService.effectiveValue(root, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)
        } finally {
            gateRelease.countDown()
            pool.shutdownNow()
        }
    }

    @Test
    fun `批准与驳回并发_只许一个结果_账不错乱`() {
        repeat(5) { round ->
            val root = ws()
            productsOf(root)
            val id = "p-race-rj-$round"
            assertEquals(EvoProposalStatus.PENDING_HUMAN, submitOk(root, id).status)
            val start = CountDownLatch(1)
            val approved = AtomicBoolean(false)
            val rejected = AtomicBoolean(false)
            val pool = Executors.newFixedThreadPool(2)
            try {
                val f1 = pool.submit {
                    start.await(5, TimeUnit.SECONDS)
                    if (EvoService.approveByUser(root, id, now + 1).approved) approved.set(true)
                }
                val f2 = pool.submit {
                    start.await(5, TimeUnit.SECONDS)
                    if (EvoService.rejectByUser(root, id, now + 1)) rejected.set(true)
                }
                start.countDown()
                f1.get(15, TimeUnit.SECONDS)
                f2.get(15, TimeUnit.SECONDS)
            } finally {
                pool.shutdownNow()
            }
            assertTrue("批/驳只能成一个", approved.get() xor rejected.get())
            val ledger = EvoLedger(root)
            assertTrue(EvoApprovalTxn.audit(ledger).clean)
            if (approved.get()) {
                assertEquals(1, ledger.effectiveRowsFor(id).size)
                assertEquals(EvoProposalStatus.APPROVED, ledger.proposals().last { it.id == id }.status)
            } else {
                assertTrue(ledger.effectiveRowsFor(id).isEmpty())
                assertEquals(EvoProposalStatus.REJECTED, ledger.proposals().last { it.id == id }.status)
            }
        }
    }
}
