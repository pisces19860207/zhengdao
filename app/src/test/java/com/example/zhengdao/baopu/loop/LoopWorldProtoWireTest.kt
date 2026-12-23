// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 × 第七百六十九批 · 段A 落在 769 三张表上的接线测试：
// 收工后世界状态/判定/冲突进 world_fact，错题/缺口 ref 指向 world_fact 行；候选走 world_fact + world_evidence。
package com.example.zhengdao.baopu.loop

import com.example.zhengdao.baopu.MemoryLayout
import com.example.zhengdao.baopu.agent.OpinionWiring
import com.example.zhengdao.baopu.loop.reflect.ReflectLedger
import com.example.zhengdao.baopu.state.simulate.SimCodes
import com.example.zhengdao.baopu.state.simulate.SimConflict
import com.example.zhengdao.baopu.state.simulate.SimDim
import com.example.zhengdao.baopu.worldmodel.WorldSimRuntime
import com.example.zhengdao.baopu.worldproto.ProtoStatus
import com.example.zhengdao.baopu.worldproto.WorldProtoFiles
import com.example.zhengdao.baopu.worldproto.WorldProtoStore
import com.example.zhengdao.baopu.worldproto.WorldTable
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class LoopWorldProtoWireTest {

    private val dirs = mutableListOf<File>()

    private fun ws(): File = Files.createTempDirectory("loop-proto-").toFile().also { dirs += it }

    @After
    fun cleanup() {
        dirs.forEach { runCatching { it.deleteRecursively() } }
    }

    private fun world(sim: WorldSimRuntime.SimReading?): WorldStateRead = WorldStateRead(
        activityGrades = listOf("中", "低"), activityWindow = "近三日", activitySource = "活动读数",
        weightMassSource = "重量读数", weightVolume = listOf("积液", "适中"), rankDirection = "常态", sim = sim,
    )

    private fun simConflict() = SimConflict(1, SimDim.SHAPE_EXTENT, "730", 2, "727", 0)

    @Test
    fun `收工后世界状态判定冲突落world_fact三张表且队列ref指向world_fact行`() {
        val root = ws()
        val products = MemoryLayout.productsDir(root).also { it.mkdirs() }
        OpinionWiring.installConflictProducts { products }
        val sim = WorldSimRuntime.SimReading(SimCodes.CONFLICT, 1, 7, listOf(simConflict()), 0, 2)
        val out = LoopService.settle(root, 1_000L, 7L, world = { world(sim) })
        assertEquals(ConflictVerdict.CONFLICT, out.verdict)
        // 1464 验收修复：该场景 world_fact 只有 origin="verdict" 的本轮判定（真源必须排除）⇒ 回放 Absent，不是 Reported。
        assertEquals(0, out.replaysAdded)
        val store = WorldProtoStore(root)
        val facts = store.facts()
        val wsFacts = facts.filter { it.origin == "world-state" }
        assertEquals(3, wsFacts.size)
        assertEquals(setOf("activity", "weight", "rank"), wsFacts.map { it.predicate }.toSet())
        assertTrue("世界状态事实默认候选 UNKNOWN", wsFacts.all { it.status == ProtoStatus.UNKNOWN })
        assertEquals(1, facts.count { it.origin == "verdict" })
        val cf = facts.single { it.origin == "conflict" }
        assertEquals(ProtoStatus.CONFLICT, cf.status)
        assertTrue(cf.id.startsWith("cfact:"))
        val wsEv = store.evidence().filter { it.factId in wsFacts.map { f -> f.id } }
        assertEquals(setOf(238, 189, 196), wsEv.map { it.line }.toSet())
        assertTrue(wsEv.all { it.doc.endsWith("WorldModel.kt") })
        // 队列 ref 落到 world_fact 行
        val wrong = LoopQueues(root).wrong().single()
        val jump = LoopRefs.parse(wrong.ref)!!
        assertEquals(WorldTable.FACT.file, jump.target)
        assertEquals(cf.id, jump.anchor)
        assertNotNull(store.findFact(jump.anchor))
        // 769 目录只有三张表
        assertEquals(
            listOf("world_entity.jsonl", "world_evidence.jsonl", "world_fact.jsonl"),
            WorldProtoFiles.dirOf(root).list()!!.sorted(),
        )
        // 段A 候选账过滤：投影事实不混进候选记录
        assertTrue(LoopLedger(root).records().isEmpty())
        // 段B 回放：真源只认独立事实，只有本轮判定 ⇒ Absent，不落回放账、不记「无差量」
        assertTrue("Absent 不许落回放账", ReflectLedger(root).records().isEmpty())
        // 治理中心只读快照扩到世界账/回放/待批
        val snap = LoopGovernance.snapshot(root)
        assertTrue(snap, snap.contains("世界账 实体"))
        assertTrue(snap, snap.contains("事实"))
        assertTrue(snap, snap.contains("｜回放 0｜"))
        assertTrue(snap, snap.contains("待批 0"))
    }

    @Test
    fun `无trace时缺口ref指向world_fact判定行`() {
        val root = ws()
        val products = MemoryLayout.productsDir(root).also { it.mkdirs() }
        OpinionWiring.installConflictProducts { products }
        val out = LoopService.settle(root, 1_000L, 7L, world = { world(null) })
        assertEquals(ConflictVerdict.UNKNOWN, out.verdict)
        val gap = LoopQueues(root).gap().single()
        val jump = LoopRefs.parse(gap.ref)!!
        assertEquals(WorldTable.FACT.file, jump.target)
        val fact = WorldProtoStore(root).findFact(jump.anchor)
        assertNotNull(fact)
        assertEquals("verdict", fact!!.predicate)
        assertEquals(ProtoStatus.UNKNOWN, fact.status)
    }

    @Test
    fun `候选propose落world_fact与world_evidence且未人批拒写`() {
        val root = ws()
        val candidate = LoopRecord(
            id = "c1", term = SchemaTerm.ATTRIBUTE, subject = "身", predicate = "体重", value = "180",
            time = BItemp(10L, 20L), evidence = listOf(Evidence("file", "file:doc/体重.md", 12)),
        )
        assertTrue(LoopService.propose(root, candidate) is RecordWrite.Admitted)
        val store = WorldProtoStore(root)
        val fact = store.findFact("c1")!!
        assertEquals("ledger", fact.origin)
        assertEquals(ProtoStatus.UNKNOWN, fact.status)
        assertEquals(10L, fact.validFromMs)
        assertEquals(20L, fact.recordedAtMs)
        val ev = store.findEvidence("ev:c1:0")!!
        assertEquals("doc/体重.md", ev.doc)
        assertEquals(12, ev.line)
        val gap = LoopQueues(root).gap().single()
        assertEquals("c1", LoopRefs.parse(gap.ref)!!.anchor)
        assertEquals("file:doc/体重.md:12", LoopLedger(root).records().single().evidence.single().locator())
        val bad = candidate.copy(id = "c2", status = LoopStatus.CONFIRMED)
        assertTrue(LoopService.propose(root, bad) is RecordWrite.Rejected)
        assertNull(store.findFact("c2"))
    }
}