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
}