// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段A · 冲突检测测试：
// 三态齐（PASS / CONFLICT / UNKNOWN）；CONFLICT 必带「冲突对象＋两边证据」；
// 1346 跨场检测只调不造；892 trace 冲突直接消费；候选对拍既有确定值。
package com.example.zhengdao.baopu.loop

import com.example.zhengdao.baopu.state.carryover.CarryoverLedger
import com.example.zhengdao.baopu.state.carryover.ResidueItem
import com.example.zhengdao.baopu.state.carryover.Slot
import com.example.zhengdao.baopu.state.carryover.SlotOrigin
import com.example.zhengdao.baopu.state.crossscene.SceneInput
import com.example.zhengdao.baopu.state.simulate.SimCodes
import com.example.zhengdao.baopu.state.simulate.SimConflict
import com.example.zhengdao.baopu.state.simulate.SimDim
import com.example.zhengdao.baopu.worldmodel.WorldSimRuntime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal class LoopConflictTest {

    private val time = BItemp(100L, 100L)

    private fun carryover(): CarryoverLedger = CarryoverLedger.of(
        ResidueItem.ordered().map { item ->
            if (item == ResidueItem.INJURY) {
                Slot.Present(item, "左肩三道抓痕，还在渗血", SlotOrigin.OBSERVED)
            } else {
                Slot.Absent(item, "这一场没记余量")
            }
        },
    )

    private fun simConflict() = SimConflict(
        beat = 1,
        dim = SimDim.SHAPE_EXTENT,
        first = "730",
        firstLevel = 2,
        second = "727",
        secondLevel = 0,
    )

    @Test
    fun `推演trace冲突三态齐`() {
        val unknown = LoopConflictGate.fromSimTrace(null, time)
        assertEquals(ConflictVerdict.UNKNOWN, unknown.verdict)
        val pass = LoopConflictGate.fromSimTrace(
            WorldSimRuntime.SimReading(SimCodes.OK, 1, 7, emptyList(), 0, 2),
            time,
        )
        assertEquals(ConflictVerdict.PASS, pass.verdict)
        val conflict = LoopConflictGate.fromSimTrace(
            WorldSimRuntime.SimReading(SimCodes.CONFLICT, 1, 7, listOf(simConflict()), 0, 2),
            time,
        )
        assertEquals(ConflictVerdict.CONFLICT, conflict.verdict)
        val refused = LoopConflictGate.fromSimTrace(
            WorldSimRuntime.SimReading("SIM-NO-BEAT", 0, 0, emptyList(), 0, 0),
            time,
        )
        assertEquals("推演没走完只算 UNKNOWN，不冒充无冲突", ConflictVerdict.UNKNOWN, refused.verdict)
    }

    @Test
    fun `CONFLICT必带冲突对象和两边证据`() {
        val check = LoopConflictGate.fromSimTrace(
            WorldSimRuntime.SimReading(SimCodes.CONFLICT, 1, 7, listOf(simConflict()), 0, 2),
            time,
        )
        val record = check.conflicts.single()
        assertEquals(SimDim.SHAPE_EXTENT.label, record.target)
        assertEquals("SIM-CONFLICT", record.code)
        assertTrue(record.beforeText.contains("730") && record.beforeText.contains("2"))
        assertTrue(record.nowText.contains("727") && record.nowText.contains("0"))
        assertEquals(1, record.beforeEvidence.size)
        assertEquals(1, record.nowEvidence.size)
        assertTrue(LoopRefs.jumpable(record.beforeEvidence.single().locator()))
        assertTrue(LoopRefs.jumpable(record.nowEvidence.single().locator()))
        assertTrue("要能回放到 892 trace 的那一拍", record.traceRef.contains("beat=1"))
    }

    @Test
    fun `跨场矛盾走1346三态齐且缺输入报UNKNOWN不猜`() {
        val scene = SceneInput("下一场他站到镜前，肩头皮肤光洁，伤痕全无。")
        assertEquals(ConflictVerdict.UNKNOWN, LoopConflictGate.fromCrossScene(null, scene, time, "s1").verdict)
        assertEquals(
            ConflictVerdict.UNKNOWN,
            LoopConflictGate.fromCrossScene(carryover(), SceneInput(), time, "s1").verdict,
        )
        val hit = LoopConflictGate.fromCrossScene(carryover(), scene, time, "s1")
        assertEquals(ConflictVerdict.CONFLICT, hit.verdict)
        val c = hit.conflicts.single()
        assertEquals("XS-INJURY-VANISH", c.code)
        assertTrue(c.target.contains(ResidueItem.INJURY.label))
        assertTrue(c.beforeText.contains("左肩三道抓痕"))
        assertTrue(c.nowText.contains("伤痕全无"))
        assertEquals(2, c.beforeEvidence.size + c.nowEvidence.size)
        assertEquals("走 1346 判定，本层不另造", ConflictVerdict.PASS, passScene())
    }

    private fun passScene(): ConflictVerdict {
        val scene = SceneInput("他还坐在沙发上，左肩抓痕渗血，累得腿发沉。")
        return LoopConflictGate.fromCrossScene(carryover(), scene, time, "s2").verdict
    }

    @Test
    fun `候选与既有确定值对拍三态`() {
        val existing = LoopRecord(
            id = "old",
            term = SchemaTerm.ATTRIBUTE,
            subject = "身",
            predicate = "体重",
            value = "180",
            time = time,
            status = LoopStatus.CONFIRMED,
            provenance = Provenance.SOURCE,
            evidence = listOf(Evidence("file", "file:doc/a.md", 1)),
            approvedByUser = true,
        )
        val candidate = LoopRecord(
            id = "new",
            term = SchemaTerm.ATTRIBUTE,
            subject = "身",
            predicate = "体重",
            value = "176",
            time = time,
            evidence = listOf(Evidence("file", "file:doc/b.md", 2)),
        )
        val clash = LoopConflictGate.againstExisting(candidate, listOf(existing), time)
        assertEquals(ConflictVerdict.CONFLICT, clash.verdict)
        val record = clash.conflicts.single()
        assertEquals("身.体重", record.target)
        assertEquals("180", record.beforeText)
        assertEquals("176", record.nowText)
        assertTrue(LoopRefs.jumpable(record.beforeEvidence.single().locator()))
        assertTrue(LoopRefs.jumpable(record.nowEvidence.single().locator()))
        assertEquals(ConflictVerdict.PASS, LoopConflictGate.againstExisting(candidate.copy(value = "180"), listOf(existing), time).verdict)
        val unknown = existing.copy(status = LoopStatus.UNKNOWN)
        assertEquals(ConflictVerdict.UNKNOWN, LoopConflictGate.againstExisting(candidate, listOf(unknown), time).verdict)
        assertEquals(ConflictVerdict.UNKNOWN, LoopConflictGate.againstExisting(candidate, emptyList(), time).verdict)
        assertFalse(clash.conflicts.isEmpty())
    }
}