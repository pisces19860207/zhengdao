// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百四十一批 · Key 写回尾部内核的**判据与五夹具**（Context-free，JVM 直测）。
// 沿用 1329 纪律：每个判别器先喂故意违规的坏样本自证咬得住，再对真实现断言干净，
// 防「恒真绿灯」。五夹具对应派工单 F1–F5：
//   F1 删除失败报全部成功 ⇒ 红
//   F2 仍先读后写（读在锁外）⇒ 红（本文件并发夹具 + GateTest 源码闸双证）
//   F3 并发丢一把 ⇒ 红
//   F4 账本失败无记录 ⇒ 红
//   F5 为原子改了加密 ⇒ 红（见 GateTest 加密锚点 + 变异脚本）
package com.example.zhengdao.baopu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.atomic.AtomicInteger

class ProviderKeySaveTailTest {

    // ── R1 + F1：明文删除同步确认，失败不许报全部成功 ─────────────────────────

    @Test
    fun R1_明文一格未清就不算全落定() {
        // 两格都确认 ⇒ 全落定
        assertTrue(ProviderKeySaveTail.allSettled(ProviderKeySaveTail.outcome(true, true, true)))
        // 密文存了、明文任一格没清 ⇒ 都不算全落定
        assertFalse("老格没清", ProviderKeySaveTail.allSettled(ProviderKeySaveTail.outcome(true, false, true)))
        assertFalse("池格没清", ProviderKeySaveTail.allSettled(ProviderKeySaveTail.outcome(true, true, false)))
        assertFalse("两格都没清", ProviderKeySaveTail.allSettled(ProviderKeySaveTail.outcome(true, false, false)))
        // 密文本身没存 ⇒ 更不算
        assertFalse(ProviderKeySaveTail.allSettled(ProviderKeySaveTail.outcome(false, true, true)))
    }

    @Test
    fun F1_删除失败报全部成功_判据咬住() {
        // 坏实现：密文已存就对外报「保存成功」，明文清理失败被吞。
        // 真值：cipher=true, legacy=false, pool=true → plaintextCleared 必须为 false。
        val bad = ProviderKeySaveTail.outcome(true, false, true)
        assertFalse("F1：明文没清，allSettled 必须为 false（报全部成功会在此红）", ProviderKeySaveTail.allSettled(bad))
        val notes = ProviderKeySaveTail.notes(bad)
        assertTrue("密文已存要单列一条", SaveNote.CIPHER_SAVED in notes)
        assertTrue("明文清理未确认要单列一条", SaveNote.PLAINTEXT_UNCONFIRMED in notes)
        assertFalse("不许记「全部落定」", SaveNote.FULLY_SETTLED in notes)
        // 正向对照：三件都确认才三条齐。
        val good = ProviderKeySaveTail.notes(ProviderKeySaveTail.outcome(true, true, true))
        assertTrue(SaveNote.CIPHER_SAVED in good)
        assertTrue(SaveNote.FULLY_SETTLED in good)
        assertFalse("全部落定时不该有未确认回执", SaveNote.PLAINTEXT_UNCONFIRMED in good)
    }

    // ── R2：失败与成功分开记 ────────────────────────────────────────────────

    @Test
    fun R2_两件事分开记不是合并成一个bool() {
        val split = ProviderKeySaveTail.notes(ProviderKeySaveTail.outcome(true, false, false))
        assertEquals("密文已存 + 明文未确认 = 两条独立回执", 2, split.size)
        // 判据不许偷懒成「一个 success bool」：密文没存（薄壳里直接 return，不落 outcome）
        // 与明文没清给出不同的回执组合——前者无回执，后者有 PLAINTEXT_UNCONFIRMED。
        val cipherNotStored = ProviderKeySaveTail.notes(ProviderKeySaveTail.outcome(false, true, true))
        assertTrue("密文没存不许报全落定", SaveNote.FULLY_SETTLED !in cipherNotStored)
        assertTrue("明文未确认档位必在", SaveNote.PLAINTEXT_UNCONFIRMED in split)
        assertFalse("明文未确认时不许报全落定", SaveNote.FULLY_SETTLED in split)
    }

    @Test
    fun R2b_密文没存不许沿用上一次的全落定() {
        // 上一轮三件都落定，这一轮 commitPut 返回 false：薄壳必须当场落一条「未落定」回执，
        // 否则读 lastKeySaveOutcome 的人拿到的是**上一轮**的 FULLY_SETTLED —— 旧读数给新失败背书。
        val afterFailedSave = ProviderKeySaveTail.outcome(false, false, false)
        assertFalse("密文没存不算全落定", ProviderKeySaveTail.allSettled(afterFailedSave))
        val notes = ProviderKeySaveTail.notes(afterFailedSave)
        assertFalse("密文没存不许有 CIPHER_SAVED", SaveNote.CIPHER_SAVED in notes)
        assertFalse("更不许有 FULLY_SETTLED", SaveNote.FULLY_SETTLED in notes)
        assertTrue("明文原样在场 ⇒ 未清回执", SaveNote.PLAINTEXT_UNCONFIRMED in notes)
        // 对照：上一轮的全落定读数确实是那三条，用来证明「沿用旧值」会看着像成功。
        assertTrue(SaveNote.FULLY_SETTLED in ProviderKeySaveTail.notes(ProviderKeySaveTail.outcome(true, true, true)))
    }

    // ── R3 + F2 + F3 + R4：读改写全在锁内，并发两路 add 不丢 ──────────────────

    @Test
    fun R4_并发两路add_锁内两把都在() {
        val cell = KeyPoolCell()
        val start = CyclicBarrier(2)
        val done = CyclicBarrier(2)
        val threads = listOf("sk-A", "sk-B").map { k ->
            Thread {
                start.await()
                cell.addLocked(k)
                done.await()
            }
        }
        threads.forEach { it.start() }
        threads.forEach { it.join() }
        val snap = cell.snapshot()
        assertEquals("两路并发 add 都要在（锁包住读改写）", 2, snap.size)
        assertTrue(snap.containsAll(listOf("sk-A", "sk-B")))
    }

    @Test
    fun F3_读在锁外并发丢一把_判据咬住() {
        // 坏实现夹具：读在锁外、写才进锁（病根②的形态）。两路都读到空池 →
        // 各自写回自己的一把 → 后写覆盖先写 → 只剩一把。这正是判据要咬住的丢写。
        val cell = KeyPoolCell()
        val barrier = CyclicBarrier(2)
        val done = CyclicBarrier(2)
        val threads = listOf("sk-A", "sk-B").map { k ->
            Thread {
                cell.addReadOutsideLock(k, barrier)
                done.await()
            }
        }
        threads.forEach { it.start() }
        threads.forEach { it.join() }
        assertEquals("F3：读在锁外 ⇒ 并发丢一把（只剩 1 把），判据必红", 1, cell.snapshot().size)

        // 对照：同一交错强度下，锁内读改写两把都在 —— 证明是「锁的位置」决定成败，不是调度运气。
        val good = KeyPoolCell()
        val b2 = CyclicBarrier(2)
        val d2 = CyclicBarrier(2)
        val hits = AtomicInteger(0)
        val goodThreads = listOf("sk-A", "sk-B").map { k ->
            Thread {
                b2.await()
                good.addLocked(k)
                hits.incrementAndGet()
                d2.await()
            }
        }
        goodThreads.forEach { it.start() }
        goodThreads.forEach { it.join() }
        assertEquals("两线程都完成", 2, hits.get())
        assertEquals("锁内两把都在", 2, good.snapshot().size)
    }

    // ── R5 + F4：账本两处 commitPut 都要确认，失败入报告 ──────────────────────

    @Test
    fun R5_账本两处都要确认() {
        assertTrue("开跑+收尾都确认", ProviderKeySaveTail.ledgerCommitted(true, true))
        assertFalse("开跑没确认", ProviderKeySaveTail.ledgerCommitted(false, true))
        assertFalse("收尾没确认", ProviderKeySaveTail.ledgerCommitted(true, false))
        assertFalse("两处都没确认", ProviderKeySaveTail.ledgerCommitted(false, false))
    }

    @Test
    fun F4_账本失败无记录_判据咬住() {
        // 坏实现：只看收尾、或压根不检查返回值 → 开跑写失败会被当成「账本已记」。
        val openFailed = ProviderKeySaveTail.ledgerCommitted(false, true)
        assertFalse("F4：开跑账本失败必须 ledgerCommitted=false（无记录会在此红）", openFailed)
        // 报告字段随判据走：false 时报告必须能标记出来。
        val report = KeyMigrationReport(
            tally = KeyTally(), failures = emptyList(), resumedIncomplete = false,
            ledgerCommitted = ProviderKeySaveTail.ledgerCommitted(false, true),
        )
        assertFalse("报告必须带出账本未落成", report.ledgerCommitted)
    }

    // ── F5：不改 1304 加密（源码闸在 GateTest，这里核内核不碰 cipher） ──────────

    @Test
    fun F5_内核不碰加密实现() {
        // 本内核与写回尾部都不 import / 引用任何 ProviderKeyCipher 或密码学类；
        // 加密算法仍唯一在 ProviderKeyCipher，源码闸另核其锚点。
        val raw = com.example.zhengdao.SrcRoots
            .find("src/main/java/com/example/zhengdao/baopu/ProviderKeySaveTail.kt").readText()
        // 剥掉行注释再核：文件头说明里提到 cipher 字样不算代码引用。
        val code = raw.lines().filterNot { it.trimStart().startsWith("//") }.joinToString("\n")
        assertFalse("写回尾部内核不许碰加密实现", code.contains("ProviderKeyCipher") || code.contains("javax.crypto"))
    }
}
