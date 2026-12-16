// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百五十九批 · 世界模型推演总装：行为用例（R1 转发等价 / R4 快照进 sceneState /
// R6 前列腺只读 / R7 relation 接进 825 关系余温）。
package com.example.zhengdao.baopu.state.worldmodel

import com.example.zhengdao.baopu.calc.CalcEngine
import com.example.zhengdao.baopu.worldmodel.WorldModel
import com.example.zhengdao.baopu.state.carryover.CarryoverLedger
import com.example.zhengdao.baopu.state.carryover.JumpTier
import com.example.zhengdao.baopu.state.carryover.ResidueItem
import com.example.zhengdao.baopu.state.carryover.Slot
import com.example.zhengdao.baopu.state.carryover.SlotOrigin
import com.example.zhengdao.baopu.state.prostate.ProstateSensation
import com.example.zhengdao.baopu.state.prostate.TriggerClass
import com.example.zhengdao.baopu.state.relation.RelationAnchor
import com.example.zhengdao.baopu.state.relation.RelationKind
import com.example.zhengdao.baopu.state.relation.RelationSheet
import com.example.zhengdao.baopu.state.simulate.CarryoverBeat
import com.example.zhengdao.baopu.state.simulate.ProstateTick
import com.example.zhengdao.baopu.state.simulate.SceneState
import com.example.zhengdao.baopu.state.simulate.SimBeat
import com.example.zhengdao.baopu.state.simulate.SimEngine
import com.example.zhengdao.baopu.state.simulate.SimRun
import com.example.zhengdao.baopu.state.simulate.SimSurface
import com.example.zhengdao.baopu.state.simulate.SurfaceTick
import com.example.zhengdao.baopu.state.snapshot.SnapshotAssembler
import com.example.zhengdao.baopu.state.snapshot.SnapshotInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

internal class WorldModelAssemblyBehaviorTest {

    private fun doneOf(run: SimRun): SimRun.Done {
        require(run is SimRun.Done) { "期望走完，得：$run" }
        return run
    }

    // ── R1：simulate 与 892.advance 输出逐字相同 ───────────────────────────

    @Test
    fun `R1_simulate与892advance同输入输出逐字相同`() {
        val initial = SceneState.start()
        val beats = listOf(SimBeat())
        assertEquals(
            SimEngine.advance(initial, beats).toString(),
            WorldModel.simulate(initial, beats).toString(),
        )
        assertEquals(
            CalcEngine.evaluate("1+2").toString(),
            WorldModel.calc("1+2").toString(),
        )
    }

    // ── R4：834 快照作为 sceneState 输入（读、不算） ─────────────────────────

    @Test
    fun `R4_834快照作sceneState输入_拍号取tick_快照原样带着走`() {
        val snapshot = SnapshotAssembler.assemble(SnapshotInput(tick = 7L))
        val initial = SceneState.fromSnapshot(snapshot)
        assertEquals("拍号读快照 tick", 7, initial.beat)
        assertSame("快照原样带入", snapshot, initial.snapshot)
        assertTrue("不派生任何档", initial.levels.isEmpty())
        val done = doneOf(WorldModel.simulate(initial, listOf(SimBeat())))
        assertEquals("下一拍接着 tick 走", 8, done.state.beat)
        assertSame("终态仍带着同一张快照", snapshot, done.state.snapshot)
    }

    @Test
    fun `R4_快照tick越界拒绝而不是截断`() {
        val snapshot = SnapshotAssembler.assemble(SnapshotInput(tick = -1L))
        var threw = false
        try {
            SceneState.fromSnapshot(snapshot)
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("负 tick 应拒绝", threw)
    }

    // ── R7：relation 接进 825 情绪与关系余温（步⑥ 读） ─────────────────────

    @Test
    fun `R7_relation接进825关系余温_WARMTH落为下游已定值`() {
        val anchor = RelationAnchor.fromSetting(RelationKind.FRIEND, "设定：老友")
        val sheet = RelationSheet.started("A", "B", anchor, anchor)
        val start = SceneState.start(carry = CarryoverLedger.unrecorded("上一场未记"))
        val beat = SimBeat(carry = CarryoverBeat(tier = JumpTier.HOURS, relation = sheet))
        val done = doneOf(WorldModel.simulate(start, listOf(beat)))
        val warm = requireNotNull(done.state.carry).slot(ResidueItem.WARMTH)
        assertTrue("WARMTH 应为有值", warm is Slot.Present)
        val present = warm as Slot.Present
        assertEquals("关系余温取 relation 的 summaryLine（只读，不重算）", sheet.summaryLine(), present.value)
        assertEquals(SlotOrigin.ESTABLISHED, present.origin)
        val stage = done.trace.steps.single().stages.first { it.part == "825 跨场结转" }
        assertTrue("步⑥ 读 relation 要留痕", stage.note.contains("关系余温（670/747）＝"))
        assertTrue(stage.note.contains(sheet.summaryLine()))
    }

    // ── R6：735 前列腺进 1357 允许清单（只读，不落维） ─────────────────────

    @Test
    fun `R6_735前列腺只读进读数_不写任何维`() {
        val tick = SurfaceTick(
            prostate = ProstateTick(
                sensation = ProstateSensation.DEEP_PRESS,
                trigger = TriggerClass.EXTERNAL,
            ),
        )
        val read = SimSurface.read(tick)
        assertTrue("735 只读：不写任何维", read.writes.isEmpty())
        assertTrue("735 跑过要登记", read.ranParts.contains("735"))
        assertTrue("读数来自 ProstateChannel.emit", read.line.contains("前列腺·感觉：深处压感"))
    }

    @Test
    fun `R6_735缺触发拒绝照实记_不悄悄吞`() {
        val tick = SurfaceTick(
            prostate = ProstateTick(sensation = ProstateSensation.NONE, trigger = null),
        )
        val read = SimSurface.read(tick)
        assertTrue(read.writes.isEmpty())
        assertTrue(read.line.contains("735=拒绝"))
        assertTrue(read.notes.any { it.contains("735 拒绝") })
    }
}