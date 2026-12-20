// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段A · 事件账本测试：
// 入账可读可追溯、未人批 CONFIRMED 拒写、Belief 单独一本、双时间查询、坏行不堵账。
package com.example.zhengdao.baopu.loop

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class LoopLedgerTest {

    private val dirs = mutableListOf<File>()

    private fun ws(): File = Files.createTempDirectory("loop-ledger-").toFile().also { dirs += it }

    @After
    fun cleanup() {
        dirs.forEach { runCatching { it.deleteRecursively() } }
    }

    private fun evidence() = Evidence("file", "file:doc/体重.md", 12)

    @Test
    fun `事件入账可读且目录落在抱朴记忆智能闭环`() {
        val root = ws()
        val ledger = LoopLedger(root)
        val ev = LoopEvent(
            id = "ev:round:7:100",
            kind = LoopEventKind.ROUND_SETTLED,
            subject = "session",
            summary = "收工落账",
            time = BItemp(100L, 100L),
            evidence = listOf(Evidence("run", "run:session=7@100")),
            fields = mapOf("sessionId" to "7"),
        )
        assertTrue(ledger.appendEvent(ev))
        val read = ledger.events().single()
        assertEquals("ev:round:7:100", read.id)
        assertEquals(LoopEventKind.ROUND_SETTLED, read.kind)
        assertEquals("7", read.fields["sessionId"])
        assertEquals("run:session=7@100", read.evidence.single().locator())
        assertTrue(ledger.dir.path.endsWith("记忆" + File.separator + "智能闭环"))
        assertTrue(File(ledger.dir, LedgerFiles.EVENTS).isFile)
    }

    @Test
    fun `未人批却CONFIRMED拒写且默认UNKNOWN写入`() {
        val ledger = LoopLedger(ws())
        val candidate = LoopRecord("c1", SchemaTerm.ATTRIBUTE, "身", "体重", "180", BItemp(10L, 20L))
        assertTrue(ledger.admit(candidate) is RecordWrite.Admitted)
        assertEquals(LoopStatus.UNKNOWN, ledger.records().single().status)

        val bad = candidate.copy(id = "c2", status = LoopStatus.CONFIRMED, provenance = Provenance.SOURCE)
        val rejected = ledger.admit(bad)
        assertTrue(rejected is RecordWrite.Rejected)
        assertEquals(listOf(UnknownRule.NO_EVIDENCE, UnknownRule.NO_HUMAN_APPROVAL), (rejected as RecordWrite.Rejected).reasons)
        assertEquals("拒写不留行", 1, ledger.records().size)

        val good = candidate.copy(
            id = "c3",
            status = LoopStatus.CONFIRMED,
            provenance = Provenance.SOURCE,
            evidence = listOf(evidence()),
            approvedByUser = true,
        )
        assertTrue(ledger.admit(good) is RecordWrite.Admitted)
        val stored = ledger.records().first { it.id == "c3" }
        assertEquals(LoopStatus.CONFIRMED, stored.status)
        assertTrue(stored.approvedByUser)
        assertEquals("file:doc/体重.md:12", stored.evidence.single().locator())
    }

    @Test
    fun `Belief与world_fact分开存两本账`() {
        val root = ws()
        val ledger = LoopLedger(root)
        val belief = BeliefRecord(
            id = "b1",
            observer = "主角",
            proposition = "门已锁",
            beliefState = BeliefState.KNOWS,
            time = BItemp(10L, 20L),
            learnedFrom = "scene:s1",
            evidence = listOf(Evidence("scene", "scene:s1#door")),
        )
        assertTrue(ledger.appendBelief(belief))
        assertEquals(1, ledger.beliefs().size)
        assertTrue(ledger.records().isEmpty())
        assertTrue(File(ledger.dir, LedgerFiles.BELIEFS).isFile)
        val factsText = File(ledger.dir, LedgerFiles.RECORDS).let { if (it.isFile) it.readText() else "" }
        assertFalse("world_fact 册里不得混进观察者认知", factsText.contains("主角"))
    }

    @Test
    fun `双时间两轴分开可查晚录入也看得见`() {
        val ledger = LoopLedger(ws())
        val early = LoopEvent("e-valid-100", LoopEventKind.ROUND_SETTLED, subject = "s", summary = "早发生", time = BItemp(100L, 500L))
        val late = LoopEvent("e-valid-200", LoopEventKind.ROUND_SETTLED, subject = "s", summary = "补录", time = BItemp(200L, 300L))
        assertTrue(ledger.appendEvent(early))
        assertTrue(ledger.appendEvent(late))
        assertEquals(listOf("e-valid-100"), ledger.eventsByValid(150L).map { it.id })
        assertEquals(listOf("e-valid-200"), ledger.eventsByTransaction(350L).map { it.id })
        assertTrue("两轴同时限：此刻既没过 valid 也没登记", ledger.eventsAsOf(150L, 350L).isEmpty())
        assertEquals(setOf("e-valid-100", "e-valid-200"), ledger.eventsAsOf(250L, 600L).map { it.id }.toSet())
        val rec = LoopRecord("r1", SchemaTerm.ATTRIBUTE, "身", "体重", "180", BItemp(100L, 400L))
        assertTrue(ledger.admit(rec) is RecordWrite.Admitted)
        assertTrue(ledger.recordsAsOf(150L, 300L).isEmpty())
        assertEquals(listOf("r1"), ledger.recordsAsOf(150L, 450L).map { it.id })
    }

    @Test
    fun `纠错撤销后的旧值不当作当前确定值`() {
        val ledger = LoopLedger(ws())
        val old = LoopRecord("r1", SchemaTerm.ATTRIBUTE, "身", "体重", "180", BItemp(100L, 200L), supersededById = "r2")
        val fixed = LoopRecord("r2", SchemaTerm.ATTRIBUTE, "身", "体重", "176", BItemp(100L, 500L))
        assertTrue(ledger.admit(old) is RecordWrite.Admitted)
        assertTrue(ledger.admit(fixed) is RecordWrite.Admitted)
        assertEquals("补录前系统只知道旧值", "180", ledger.currentRecord("身", "体重", 150L, 300L)!!.value)
        assertEquals("纠错入账后现行值换成新值", "176", ledger.currentRecord("身", "体重", 150L, 600L)!!.value)
        assertEquals("旧账行不删，仍可按事务时间回放", 2, ledger.records().size)
    }

    @Test
    fun `坏行跳过不堵整本账`() {
        val ledger = LoopLedger(ws())
        assertTrue(
            ledger.appendEvent(
                LoopEvent("e1", LoopEventKind.ROUND_SETTLED, subject = "s", summary = "好行", time = BItemp(1L, 2L)),
            ),
        )
        ledger.fileOf(LedgerFiles.EVENTS).appendText("{not json\n{\"id\":\"bad\"}\n")
        val events = ledger.events()
        assertEquals(1, events.size)
        assertEquals("e1", events.single().id)
        assertNull(ledger.fileOf(LedgerFiles.CONFLICTS).takeIf { it.exists() })
        assertNotNull(ledger.fileOf(LedgerFiles.EVENTS))
    }
}