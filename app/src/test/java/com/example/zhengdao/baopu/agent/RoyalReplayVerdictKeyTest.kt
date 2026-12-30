// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百二十九批 · 御批回放去重键补 verdict：
//   replay() 与 record()/findByTripleLocked 同口径按（意见 id＋裁定＋时刻）三元组去重；
//   同毫秒不同裁定是两条权威事件，回放/冲突对账/208 补偿/闭环 tally 都不得折叠；
//   完全相同的三元组（含文件与内存合并）仍只回放一次，顺序保持时间倒序＋稳定相对顺序。
package com.example.zhengdao.baopu.agent

import com.example.zhengdao.baopu.DecisionLedger
import com.example.zhengdao.baopu.inspect.OpinionConflict
import com.example.zhengdao.baopu.inspect.OpinionConflictSide
import com.example.zhengdao.baopu.inspect.Severity
import com.example.zhengdao.baopu.inspect.Source
import com.example.zhengdao.baopu.loop.BItemp
import com.example.zhengdao.baopu.loop.ConflictRecord
import com.example.zhengdao.baopu.loop.ConflictVerdict
import com.example.zhengdao.baopu.loop.Evidence
import com.example.zhengdao.baopu.loop.LoopEscalation
import com.example.zhengdao.baopu.loop.LoopLedger
import com.example.zhengdao.baopu.state.profile.SimulatedUserReading
import com.example.zhengdao.baopu.userprofile.SimulatedUserStore
import com.example.zhengdao.baopu.userprofile.SimulatedUserWiring
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

internal class RoyalReplayVerdictKeyTest {

    private companion object {
        /** 2026-12-10 12:00 UTC+8（避开午夜边界）。 */
        const val BASE = 1_796_875_200_000L
        const val DAY = 24L * 60L * 60L * 1000L
    }

    private lateinit var root: File
    private var previousRoot: File? = null

    @Before
    fun setUp() {
        root = Files.createTempDirectory("zd1529-replay").toFile()
        previousRoot = DecisionLedger.installedRoot()
        DecisionLedger.install(root)
        RoyalDecisionLedger.resetForTest()
        SimulatedUserWiring.resetForTest()
        SimulatedUserReading.resetViewForTest()
        SimulatedUserStore.installAppendFailureForTest(null)
    }

    @After
    fun tearDown() {
        SimulatedUserStore.installAppendFailureForTest(null)
        SimulatedUserWiring.resetForTest()
        SimulatedUserReading.resetViewForTest()
        RoyalDecisionLedger.resetForTest()
        DecisionLedger.uninstallForTest()
        previousRoot?.let { DecisionLedger.install(it) }
        root.deleteRecursively()
    }

    private fun conflict(key: String): OpinionConflict = OpinionConflict(
        eventKey = "ev:1529:$key",
        a = OpinionConflictSide("漏账", Severity.CRITICAL, Source.PATROL),
        b = OpinionConflictSide("账实不符", Severity.MAJOR, Source.AUDIT),
        at = BASE - 10_000L,
        evidence = listOf("event:$key"),
    )

    private fun rows() = DecisionLedger.read(root)

    private fun royalLines(): Int =
        runCatching { RoyalDecisionLedger.fileIn(root).readText(Charsets.UTF_8).lines().count { it.isNotBlank() } }
            .getOrDefault(0)

    @Test
    fun `同毫秒不同裁定_回放全部保留且顺序稳定`() {
        val id = "cf:1529:same-ms-replay"
        assertNotNull(RoyalDecisionLedger.record(id, RoyalVerdict.APPROVE, BASE, suggestion = "漏账／账实不符"))
        assertNotNull(RoyalDecisionLedger.record(id, RoyalVerdict.REJECT, BASE, suggestion = "漏账／账实不符"))
        assertNotNull(RoyalDecisionLedger.record(id, RoyalVerdict.HOLD, BASE, suggestion = "漏账／账实不符"))

        val rows = RoyalDecisionLedger.replay()
        assertEquals("同意见同毫秒三条不同裁定都必须回放", 3, rows.size)
        assertEquals(
            "同 atMs 保持写入相对顺序（时间倒序＋稳定排序）",
            listOf(RoyalVerdict.APPROVE, RoyalVerdict.REJECT, RoyalVerdict.HOLD),
            rows.map { it.verdict },
        )
        assertTrue(rows.all { it.opinionId == id && it.atMs == BASE })
        assertEquals("重复回放读数一致", rows, RoyalDecisionLedger.replay())

        RoyalDecisionLedger.resetForTest()
        val fromDisk = RoyalDecisionLedger.replay()
        assertEquals("重启只读盘仍三条", 3, fromDisk.size)
        assertEquals(
            listOf(RoyalVerdict.APPROVE, RoyalVerdict.REJECT, RoyalVerdict.HOLD),
            fromDisk.map { it.verdict },
        )
        assertTrue("批/驳永久压制不回归", RoyalDecisionLedger.suppressedIds(BASE + DAY).contains(id))
    }

    @Test
    fun `同三元组重复_文件与内存合并只回放一次`() {
        val id = "cf:1529:dup-triple"
        assertNotNull(RoyalDecisionLedger.record(id, RoyalVerdict.APPROVE, BASE))
        val f = RoyalDecisionLedger.fileIn(root)
        val line = f.readText(Charsets.UTF_8).trimEnd('\n')
        f.appendText(line + "\n" + line + "\n", Charsets.UTF_8)
        assertEquals("文件三行同三元组，内存一条同三元组", 3, royalLines())

        assertEquals("完全相同的三元组只回放一次", 1, RoyalDecisionLedger.replay().size)
        RoyalDecisionLedger.resetForTest()
        assertEquals("重启只读盘重复行也只回放一次", 1, RoyalDecisionLedger.replay().size)

        assertNotNull(RoyalDecisionLedger.record(id, RoyalVerdict.REJECT, BASE))
        val replay = RoyalDecisionLedger.replay()
        assertEquals("同毫秒不同裁定是第二条，重复 APPROVE 不增", 2, replay.size)
        assertEquals(listOf(RoyalVerdict.APPROVE, RoyalVerdict.REJECT), replay.map { it.verdict })
    }

    @Test
    fun `冲突御批同毫秒不同裁定_208对账各补一条不折叠`() {
        val c = conflict("same-ms-208")
        assertNotNull(RoyalDecisionLedger.record(c.id, RoyalVerdict.APPROVE, BASE, suggestion = "漏账／账实不符"))
        assertNotNull(RoyalDecisionLedger.record(c.id, RoyalVerdict.REJECT, BASE, suggestion = "漏账／账实不符"))
        assertTrue("208 此时没有行", rows().isEmpty())
        assertEquals("回放必须看到两条不同裁定", 2, RoyalDecisionLedger.replay().size)

        val r = ConflictRoyalWiring.reconcile()
        assertFalse(r.aborted)
        assertEquals("扫描到同毫秒两条", 2, r.scanned)
        assertEquals("两条都补写", 2, r.appended)
        assertEquals(0, r.failed)
        val all = rows()
        assertEquals(2, all.size)
        assertEquals(setOf("已批", "已驳"), all.map { it.after }.toSet())
        assertEquals(
            setOf("conflict:${c.id}:approve:$BASE", "conflict:${c.id}:reject:$BASE"),
            all.map { it.evidence }.toSet(),
        )

        val again = ConflictRoyalWiring.reconcile()
        assertEquals(0, again.appended)
        assertEquals(2, again.duplicate)
        assertEquals(2, rows().size)
    }

    @Test
    fun `冲突御批同毫秒不同裁定_按裁定各自锚定事件且各只一行`() {
        val c = conflict("same-ms-anchor")
        val approve = ConflictRoyalWiring.record(c, RoyalVerdict.APPROVE, BASE)
        assertEquals(RoyalConflictStatus.COMPLETE, approve.status)
        assertEquals("conflict:${c.id}:approve:$BASE", approve.eventKey)
        val reject = ConflictRoyalWiring.record(c, RoyalVerdict.REJECT, BASE)
        assertEquals(RoyalConflictStatus.COMPLETE, reject.status)
        assertEquals("同毫秒不同裁定各自成事件", "conflict:${c.id}:reject:$BASE", reject.eventKey)
        assertEquals("御批账两条", 2, royalLines())
        assertEquals("回放两条", 2, RoyalDecisionLedger.replay().size)
        assertEquals("208 两条", 2, rows().size)
        assertEquals(setOf("已批", "已驳"), rows().map { it.after }.toSet())

        // 重试按各自裁定的当日事件锚定，不串到另一裁定
        val retryApprove = ConflictRoyalWiring.record(c, RoyalVerdict.APPROVE, BASE + 5_000L)
        assertTrue(retryApprove.complete)
        assertEquals("conflict:${c.id}:approve:$BASE", retryApprove.eventKey)
        val retryReject = ConflictRoyalWiring.record(c, RoyalVerdict.REJECT, BASE + 6_000L)
        assertTrue(retryReject.complete)
        assertEquals("conflict:${c.id}:reject:$BASE", retryReject.eventKey)
        assertEquals("重试不追加御批账", 2, royalLines())
        assertEquals("重试不追加 208", 2, rows().size)
    }

    @Test
    fun `闭环tally消费回放两条不同裁定_冲突已消解`() {
        val ws = Files.createTempDirectory("zd1529-loop").toFile()
        try {
            val ledger = LoopLedger(ws)
            val conflict = ConflictRecord(
                id = "cf:1529:tally",
                target = "身·体重",
                code = "SIM-CONFLICT",
                verdict = ConflictVerdict.CONFLICT,
                beforeText = "180",
                beforeEvidence = listOf(Evidence("file", "file:a.md", 1)),
                nowText = "200",
                nowEvidence = listOf(Evidence("file", "file:b.md", 2)),
                time = BItemp(10L, 20L),
            )
            assertTrue(ledger.appendConflict(conflict))
            val opinionId = LoopEscalation.opinionConflictOf(conflict).id
            assertNotNull(RoyalDecisionLedger.record(opinionId, RoyalVerdict.APPROVE, BASE, suggestion = "甲／乙"))
            assertNotNull(RoyalDecisionLedger.record(opinionId, RoyalVerdict.REJECT, BASE, suggestion = "甲／乙"))

            val decisions = RoyalDecisionLedger.replay()
            assertEquals("闭环拿到的回放含两条裁定", 2, decisions.size)
            val tally = LoopEscalation.tallyOf(ledger, decisions)
            assertEquals("两条裁定都被消费，冲突已消解", 0, tally.unresolvedConflicts)
            assertTrue(LoopEscalation.adjudicatedKeys(decisions).contains(opinionId))
        } finally {
            ws.deleteRecursively()
        }
    }
}
