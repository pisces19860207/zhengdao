// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段A · 766 schema 判据测试：
// 九术语闭集、候选默认 UNKNOWN、七条「不得升级为确定」逐条夹具、双时间正交、证据 ref 可跳。
package com.example.zhengdao.baopu.loop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class LoopSchemaTest {

    private val time = BItemp(validTimeMs = 1_000L, transactionTimeMs = 2_000L)

    private fun cleanConfirmed(): LoopRecord = LoopRecord(
        id = "r1",
        term = SchemaTerm.ATTRIBUTE,
        subject = "身",
        predicate = "体重",
        value = "176",
        time = time,
        status = LoopStatus.CONFIRMED,
        provenance = Provenance.SOURCE,
        evidence = listOf(Evidence("file", "file:doc/体重.md", 12)),
        approvedByUser = true,
    )

    @Test
    fun `九术语闭集齐且不重`() {
        assertEquals(9, SchemaTerm.COUNT)
        assertEquals(9, SchemaTerm.entries.size)
        assertEquals(
            listOf("实体", "属性", "关系", "事件", "状态", "规则", "证据", "主体认知", "时间"),
            SchemaTerm.entries.map { it.cn },
        )
    }

    @Test
    fun `候选默认都是UNKNOWN`() {
        val candidate = LoopRecord("c1", SchemaTerm.ATTRIBUTE, "身", "体重", "180", time)
        assertEquals(LoopStatus.UNKNOWN, candidate.status)
        assertEquals(Provenance.LLM, candidate.provenance)
        assertTrue("UNKNOWN 候选不被七条拦", UnknownRules.allowed(candidate))
    }

    @Test
    fun `766七条检查项逐条夹具`() {
        assertEquals(7, UnknownRule.COUNT)
        assertEquals(7, UnknownRule.entries.size)
        assertTrue("全干净才可 CONFIRMED", UnknownRules.allowed(cleanConfirmed()))
        // R1 无可定位证据
        assertEquals(
            listOf(UnknownRule.NO_EVIDENCE),
            UnknownRules.check(cleanConfirmed().copy(evidence = emptyList())),
        )
        // R2 仅模型提案无核验
        assertEquals(
            listOf(UnknownRule.LLM_UNVERIFIED),
            UnknownRules.check(cleanConfirmed().copy(provenance = Provenance.LLM)),
        )
        // R3 模拟/反事实分支不写正式事实账
        assertEquals(
            listOf(UnknownRule.SANDBOX_AS_FACT),
            UnknownRules.check(cleanConfirmed().copy(provenance = Provenance.SANDBOX)),
        )
        // R4 冲突未消解不得 CONFIRMED
        val inConflict = cleanConfirmed().copy(conflictsWithId = "cf-9")
        assertEquals(listOf(UnknownRule.CONFLICT_UNRESOLVED), UnknownRules.check(inConflict))
        assertTrue("冲突已消解后放行", UnknownRules.allowed(inConflict, resolvedConflictIds = setOf("cf-9")))
        // R5 重复多轮不自动升级
        assertEquals(
            listOf(UnknownRule.REPEAT_NO_UPGRADE),
            UnknownRules.check(cleanConfirmed().copy(provenance = Provenance.REPEAT)),
        )
        // R6 纠错/撤销后的旧值不当现行确定值
        assertEquals(
            listOf(UnknownRule.RETRACTED_AS_CURRENT),
            UnknownRules.check(cleanConfirmed().copy(supersededById = "r2")),
        )
        // R7 未人批却 CONFIRMED ⇒ 红
        assertEquals(
            listOf(UnknownRule.NO_HUMAN_APPROVAL),
            UnknownRules.check(cleanConfirmed().copy(approvedByUser = false)),
        )
    }

    @Test
    fun `UNKNOWN与CONFLICT不被七条拦且Belief三态齐`() {
        assertTrue(UnknownRules.allowed(cleanConfirmed().copy(status = LoopStatus.UNKNOWN, approvedByUser = false)))
        assertTrue(UnknownRules.allowed(cleanConfirmed().copy(status = LoopStatus.CONFLICT, approvedByUser = false)))
        assertEquals(
            listOf("knows", "does_not_know", "misbelieved"),
            BeliefState.entries.map { it.wire },
        )
        val belief = BeliefRecord(
            id = "b1",
            observer = "主角",
            proposition = "门已锁",
            beliefState = BeliefState.MISBELIEVED,
            time = time,
            conflictWithId = "fact-1",
            evidence = listOf(Evidence("scene", "scene:s1#door")),
        )
        assertEquals(BeliefState.MISBELIEVED, belief.beliefState)
        assertEquals("fact-1", belief.conflictWithId)
    }

    @Test
    fun `双时间两轴可分开取值`() {
        val stamp = BItemp(validTimeMs = 10L, transactionTimeMs = 20L)
        assertEquals(10L, stamp.validTimeMs)
        assertEquals(20L, stamp.transactionTimeMs)
        assertTrue(runCatching { BItemp(-1L, 1L) }.isFailure)
    }

    @Test
    fun `证据ref可跳格式解析`() {
        val f = LoopRefs.parse("file:doc/体重.md:12")
        assertNotNull(f)
        assertEquals(RefKind.FILE, f!!.kind)
        assertEquals(12, f.line)
        val l = LoopRefs.parse("ledger:事件账.jsonl#ev:round:1:1700")
        assertNotNull(l)
        assertEquals(RefKind.LEDGER, l!!.kind)
        assertEquals("事件账.jsonl", l.target)
        assertEquals("ev:round:1:1700", l.anchor)
        assertEquals(RefKind.RUN, LoopRefs.parse("run:session=1@1700")!!.kind)
        assertEquals(RefKind.SIM, LoopRefs.parse("sim:trace/beat=0/dim=SHAPE_EXTENT/by=730")!!.kind)
        assertEquals(RefKind.SCENE, LoopRefs.parse("scene:s1#item")!!.kind)
        assertFalse(LoopRefs.jumpable(""))
        assertFalse(LoopRefs.jumpable("file:doc/体重.md"))
        assertFalse(LoopRefs.jumpable("ledger:事件账.jsonl"))
        assertNull(LoopRefs.parse("http://example.com"))
        assertEquals("file:doc/体重.md:12", Evidence("file", "file:doc/体重.md", 12).locator())
    }
}