// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百六十九批 · 世界状态只读原型测试：只三张表、候选默认 UNKNOWN、未人批 CONFIRMED 拒写、
// 双时间两轴可查（第 3 章开始 vs 第 5 章补设定）、证据抽 5 条逐条回跳内容一致、不做推演。
package com.example.zhengdao.baopu.worldproto

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.loop.BItemp
import com.example.zhengdao.baopu.loop.LoopLedger
import com.example.zhengdao.baopu.loop.LoopRecord
import com.example.zhengdao.baopu.loop.LoopStatus
import com.example.zhengdao.baopu.loop.Provenance
import com.example.zhengdao.baopu.loop.RecordWrite
import com.example.zhengdao.baopu.loop.SchemaTerm
import com.example.zhengdao.baopu.loop.UnknownRule
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class WorldProtoTest {

    private val dirs = mutableListOf<File>()

    private fun ws(): File = Files.createTempDirectory("worldproto-").toFile().also { dirs += it }

    @After
    fun cleanup() {
        dirs.forEach { runCatching { it.deleteRecursively() } }
    }

    private fun candidate(id: String, subject: String, predicate: String, value: String, doc: String, line: Int, quote: String) =
        CandidateFact(id, SchemaTerm.ATTRIBUTE.name, subject, predicate, value, 1_000L, null, 1_000L, doc, line, quote)

    @Test
    fun `只三张表且导入后目录只落三个文件`() {
        assertEquals(3, WorldTable.COUNT)
        assertEquals(3, WorldTable.entries.size)
        val root = ws()
        val corpus = File(root, "corpus").also { it.mkdirs() }
        File(corpus, "ch1.md").writeText("沈砚秋用黄铜游标卡尺量井口内径。\n陆行舟扛着钢卷尺去量风蚀墙。\n")
        val store = WorldProtoStore(root)
        val facts = WorldProtoImporter.importCandidates(
            store,
            listOf(
                candidate("f1", "沈砚秋", "量具", "黄铜游标卡尺", "corpus/ch1.md", 1, "黄铜游标卡尺"),
                candidate("f2", "陆行舟", "量具", "钢卷尺", "corpus/ch1.md", 2, "钢卷尺"),
            ),
        )
        assertEquals(2, facts.size)
        val names = WorldProtoFiles.dirOf(root).list()!!.sorted()
        assertEquals(listOf("world_entity.jsonl", "world_evidence.jsonl", "world_fact.jsonl"), names)
        assertEquals(3, store.allTables().size)
    }

    @Test
    fun `候选默认UNKNOWN且未人批CONFIRMED拒写`() {
        val root = ws()
        val store = WorldProtoStore(root)
        WorldProtoImporter.importCandidates(store, listOf(candidate("c1", "身", "体重", "180", "doc/a.md", 1, "体重")))
        val f = store.findFact("c1")!!
        assertEquals(ProtoStatus.UNKNOWN, f.status)
        assertFalse(f.approvedByUser)
        val bad = f.copy(id = "bad1", status = ProtoStatus.CONFIRMED, approvedByUser = false)
        assertFalse("未人批 CONFIRMED 拒写", store.importFact(bad))
        assertNull(store.findFact("bad1"))
        val noEv = f.copy(id = "bad2", status = ProtoStatus.CONFIRMED, approvedByUser = true, evidenceIds = emptyList())
        assertFalse("CONFIRMED 没证据拒写", store.importFact(noEv))
        val good = f.copy(id = "ok1", status = ProtoStatus.CONFIRMED, approvedByUser = true)
        assertTrue("人批且带证据才收", store.importFact(good))
        assertEquals(ProtoStatus.CONFIRMED, store.findFact("ok1")!!.status)
    }

    @Test
    fun `双时间两轴可查第3章开始与第5章补设定答案不同`() {
        val root = ws()
        val store = WorldProtoStore(root)
        WorldProtoImporter.importCandidates(
            store,
            listOf(
                CandidateFact("f-ch3", SchemaTerm.ATTRIBUTE.name, "沈砚秋", "职务", "临时工", 1_000L, null, 1_000L, "doc/c3.md", 3, "临时工"),
                CandidateFact("f-ch5", SchemaTerm.ATTRIBUTE.name, "沈砚秋", "职务", "正式观测员", 1_000L, null, 2_000L, "doc/c5.md", 9, "正式观测员"),
            ),
        )
        val atCh3 = store.currentFacts(validMs = 1_500L, txMs = 1_500L)
        assertEquals(listOf("f-ch3"), atCh3.map { it.id })
        val afterCh5 = store.currentFacts(validMs = 1_500L, txMs = 2_500L)
        assertEquals("第5章补的设定在第3章的有效时间上也看得见（按事务时间才放出来）", listOf("f-ch5"), afterCh5.map { it.id })
        assertTrue("valid 轴单独查得到两条", store.factsByValid(1_500L).map { it.id }.toSet() == setOf("f-ch3", "f-ch5"))
        assertEquals("tx 轴单独查只有第3章已知那条", listOf("f-ch3"), store.factsByTransaction(1_500L).map { it.id })
        assertTrue("第3章开始之前没有这条", store.currentFacts(validMs = 500L, txMs = 2_500L).isEmpty())
        val snap = store.queryAt(1_500L, 2_500L)
        assertEquals(1, snap.facts.size)
        assertEquals("f-ch5", snap.facts.single().id)
    }

    @Test
    fun `有效区间半开与未生效事实`() {
        val root = ws()
        val store = WorldProtoStore(root)
        val fact = WorldFact(
            id = "f-range", term = SchemaTerm.ATTRIBUTE.name, subject = "井", predicate = "水深", value = "12m",
            validFromMs = 1_000L, validToMs = 1_500L, recordedAtMs = 1_000L,
            evidenceIds = listOf("ev-range"),
        )
        assertTrue(store.importFact(fact))
        assertEquals(listOf("f-range"), store.factsAsOf(1_000L, 1_000L).map { it.id })
        assertEquals("validTo 是开区间", listOf("f-range"), store.factsAsOf(1_499L, 1_000L).map { it.id })
        assertTrue("到 validTo 那条不再有效", store.factsAsOf(1_500L, 1_000L).isEmpty())
    }

    @Test
    fun `证据抽五条逐条回跳文件行号且内容一致`() {
        val root = ws()
        val corpus = File(root, "corpus").also { it.mkdirs() }
        val lines = listOf(
            "沈砚秋蹲下身，用袖口擦了擦黄铜游标卡尺的刻度。",
            "陆行舟扛着钢卷尺去量风蚀墙。",
            "水文站清晨六点开始记录七号观测井的井口内径。",
            "沈砚秋把读数写进蓝皮登记簿，签上日期。",
            "风蚀墙根有一道新裂的缝，陆行舟拿金属探测器复查。",
        )
        File(corpus, "ch1.md").writeText(lines.joinToString("\n") + "\n")
        val candidates = lines.mapIndexed { idx, text ->
            val quote = text.substring(0, minOf(10, text.length))
            candidate("f-${idx + 1}", "subject-${idx + 1}", "pred-${idx + 1}", "v-${idx + 1}", "corpus/ch1.md", idx + 1, quote)
        }
        val store = WorldProtoStore(root)
        val facts = WorldProtoImporter.importCandidates(store, candidates)
        assertEquals(5, facts.size)
        assertEquals(5, store.evidence().size)
        facts.forEach { f ->
            val evId = f.evidenceIds.single()
            val jump = store.jump(evId)
            assertNotNull(jump)
            assertTrue("抽到的证据要能定位到文件+行号且原文一致：${jump!!.reason}", jump.ok)
            assertTrue(jump.ref.startsWith("file:corpus/ch1.md:"))
            assertTrue(jump.text.contains(store.findEvidence(evId)!!.quote))
        }
        val wrong = WorldEvidence("ev-wrong", "f-1", "corpus/ch1.md", 1, "原文里没有这句话", 1_000L)
        store.importEvidence(wrong)
        val bad = store.jump("ev-wrong")!!
        assertFalse("引文与原文不一致必须判不一致", bad.ok)
        assertEquals("引文与原文不一致", bad.reason)
        val out = store.jump(store.evidence().first { it.line == 5 }.id)!!
        assertTrue(out.ok)
    }

    @Test
    fun `766七条检查项在worldproto落盘上仍逐条生效`() {
        val root = ws()
        val ledger = LoopLedger(root)
        val base = LoopRecord(
            id = "c1", term = SchemaTerm.ATTRIBUTE, subject = "身", predicate = "体重", value = "176",
            time = BItemp(1_000L, 2_000L), status = LoopStatus.CONFIRMED, provenance = Provenance.SOURCE,
            evidence = listOf(com.example.zhengdao.baopu.loop.Evidence("file", "file:doc/a.md", 3)), approvedByUser = true,
        )
        val cases = listOf(
            base.copy(id = "r1", evidence = emptyList()) to UnknownRule.NO_EVIDENCE,
            base.copy(id = "r2", provenance = Provenance.LLM) to UnknownRule.LLM_UNVERIFIED,
            base.copy(id = "r3", provenance = Provenance.SANDBOX) to UnknownRule.SANDBOX_AS_FACT,
            base.copy(id = "r4", conflictsWithId = "cf") to UnknownRule.CONFLICT_UNRESOLVED,
            base.copy(id = "r5", provenance = Provenance.REPEAT) to UnknownRule.REPEAT_NO_UPGRADE,
            base.copy(id = "r6", supersededById = "newer") to UnknownRule.RETRACTED_AS_CURRENT,
            base.copy(id = "r7", approvedByUser = false) to UnknownRule.NO_HUMAN_APPROVAL,
        )
        cases.forEach { (rec, rule) ->
            val w = ledger.admit(rec)
            assertTrue("${rule.code} 必须拒写", w is RecordWrite.Rejected && (w as RecordWrite.Rejected).reasons.contains(rule))
        }
        assertTrue("拒写不留行", ledger.proto.facts().isEmpty())
        assertTrue(ledger.admit(base) is RecordWrite.Admitted)
        val stored = ledger.proto.findFact("c1")!!
        assertEquals(ProtoStatus.CONFIRMED, stored.status)
        assertEquals("ledger", stored.origin)
        assertEquals(1, ledger.proto.evidence().count { it.id == "ev:c1:0" })
    }

    @Test
    fun `只读原型无推演引擎引用且查询不写盘`() {
        val root = ws()
        val store = WorldProtoStore(root)
        WorldProtoImporter.importCandidates(store, listOf(candidate("c1", "身", "体重", "180", "doc/a.md", 1, "体重")))
        val before = WorldProtoFiles.dirOf(root).listFiles()!!.associate { it.name to it.readText() }
        store.queryAt(1_000L, 1_000L)
        store.currentFacts(1_000L, 1_000L)
        store.jump("ev:c1")
        val after = WorldProtoFiles.dirOf(root).listFiles()!!.associate { it.name to it.readText() }
        assertEquals("只查询不写盘", before, after)
        val dir = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/worldproto")
        assertTrue("worldproto 源目录应存在", dir.isDirectory)
        val code = dir.listFiles()!!.filter { it.extension == "kt" }.joinToString("\n") { it.readText() }
            .replace(Regex("(?s)/\\*.*?\\*/"), "")
            .lines().filterNot { it.trim().startsWith("//") }.joinToString("\n")
        listOf("SimEngine", "SimStep", "WorldModel", "SimRuntime", "advance(", "Simulate").forEach { token ->
            assertFalse("769 只读原型不得引用推演引擎：$token", code.contains(token))
        }
    }
}