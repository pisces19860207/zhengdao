// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百四十七批 · 5 条判据的测试：R1 位置／R2 只搬不算／R3 四块读数／R4 确定性／
// R5 冲突照报／R6 缺件记 absent／R8 步数上限不变。
//
// 夹具 F1–F5 都落在这里：
//   F1 引擎里没有这一步 ⇒ 红（[R1] 顺序断言）；
//   F2 自己算 EHS（没读 810）⇒ 红（[R2] 四档原样通过 ＋ 源码断言见 SimPenileSourceAssertTest）；
//   F3 命中 926 却看不见 ⇒ 红（[F3] 读数里必须有"反射=夜勃"）；
//   F4 与 730 垂度矛盾静默取一 ⇒ 红（[R5] 必须 SIM-CONFLICT）；
//   F5 同输入两次不一致 ⇒ 红（[F5] 逐字节）。
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.baopu.state.erect.ErectAngle
import com.example.zhengdao.baopu.state.erect.HardnessTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class SimPenileTest {

    // ── R1 位置与顺序 ─────────────────────────────────────────────────

    @Test
    fun `R1_顺序表里阴茎状态在姿态受力之后_因果链之前`() {
        val done = SimEngine.advance(SceneState.start(), listOf(SimScenarios.penileAlignedBeat())) as SimRun.Done
        val parts = done.trace.steps.single().stages.map { it.part }
        val at = parts.indexOf("810/926/731/734/1009 阴茎状态")
        assertTrue("第⑤段必须在表里：$parts", at >= 0)
        assertEquals("紧跟在姿态受力之后", "655/686/727 姿态受力", parts[at - 1])
        assertEquals("其后紧接 1357 的体表与整体步，再进因果链", "827/883/728/929/658/1072 体表与整体状态推进", parts[at + 1])
        assertEquals("位置固定在第 6 行（0 起算 5）", 5, at)
    }

    @Test
    fun `R1_没有阴茎输入时记跳过_不占调用数`() {
        val done = SimEngine.advance(SceneState.start(), listOf(SimBeat())) as SimRun.Done
        val stage = done.trace.steps.single().stages.first { it.part == "810/926/731/734/1009 阴茎状态" }
        assertEquals(StageStatus.SKIPPED, stage.status)
        assertEquals("跳过不算调用", 0, done.trace.calledTotal())
    }

    // ── R2 只搬 810 的档，不算 EHS ───────────────────────────────────

    @Test
    fun `R2_四个EHS档原样落表_一个都不改`() {
        HardnessTier.entries.forEach { tier ->
            val tick = SimScenarios.penileTick(erect = SimScenarios.erectSheet(ehs = tier))
            val done = SimEngine.advance(SceneState.start(), listOf(SimBeat(penile = tick))) as SimRun.Done
            assertEquals("810 给 EHS" + tier.ehs + "，引擎必须原样落", tier.ehs, done.state.level(SimDim.PENILE_EHS))
        }
    }

    @Test
    fun `R2_疲软态取810的疲软档0_不从EHS反推`() {
        val tick = SimScenarios.penileTick(state = PenileState.FLACCID)
        val done = SimEngine.advance(SceneState.start(), listOf(SimBeat(penile = tick))) as SimRun.Done
        assertEquals("疲软档 0 来自 810 的 FullnessTier", 0, done.state.level(SimDim.PENILE_EHS))
        assertEquals("疲软列角度略下", 3, done.state.level(SimDim.PENILE_ANGLE))
    }

    // ── R3 三块读数各贴一条 ──────────────────────────────────────────

    @Test
    fun `R3_硬度_增长角度廓形_反射_turgor_敏感_青筋_各有一条读数`() {
        val done = SimEngine.advance(SceneState.start(), listOf(SimScenarios.penileAlignedBeat())) as SimRun.Done
        val stage = done.trace.steps.single().stages.first { it.part == "810/926/731/734/1009 阴茎状态" }
        listOf(
            "EHS=4（极硬）",
            "分型=增长型",
            "增长=明显增",
            "角度=上翘（勃起列）",
            "廓形=变直",
            "反射=夜勃",
            "turgor=",
            "敏感=常态（←734）",
            "青筋=可见=2（可见）",
            "形数=双干/明显/斜",
            "驱动=",
            "受击后果=absent(未给748受击输入)",
        ).forEach { piece ->
            assertTrue("读数缺「$piece」：${stage.read}", stage.read.contains(piece))
        }
        assertEquals("十六条写全落", 16, stage.wrote.size)
        assertTrue(stage.wrote.any { it.dim == SimDim.PENILE_REFLEX })
        assertTrue(stage.wrote.any { it.dim == SimDim.PENILE_TURGOR })
        assertTrue(stage.wrote.any { it.dim == SimDim.PENILE_SENS })
        assertTrue(stage.wrote.any { it.dim == SimDim.VEIN_VISIBLE })
    }

    @Test
    fun `R3_青筋四维与三组原样落表_一档不改`() {
        val done = SimEngine.advance(SceneState.start(), listOf(SimBeat(penile = SimScenarios.penileTick()))) as SimRun.Done
        assertEquals(2, done.state.level(SimDim.VEIN_VISIBLE))
        assertEquals(1, done.state.level(SimDim.VEIN_FIRM))
        assertEquals(2, done.state.level(SimDim.VEIN_MOBILE))
        assertEquals(0, done.state.level(SimDim.VEIN_PULSE))
        assertEquals(1, done.state.level(SimDim.VEIN_PATTERN))
        assertEquals(2, done.state.level(SimDim.VEIN_PROMINENCE))
        assertEquals(1, done.state.level(SimDim.VEIN_COURSE))
        assertEquals(2, done.state.level(SimDim.PENILE_SENS))
    }

    @Test
    fun `R2_敏感只认734_青筋在也不冒充`() {
        val tick = SimScenarios.penileTick(sensitivity = null)
        val done = SimEngine.advance(SceneState.start(), listOf(SimBeat(penile = tick))) as SimRun.Done
        val stage = done.trace.steps.single().stages.first { it.part == "810/926/731/734/1009 阴茎状态" }
        assertTrue("要记缺：${stage.read}", stage.read.contains("敏感=absent(pending:734)"))
        assertNull("青筋在也不许顶敏感", done.state.level(SimDim.PENILE_SENS))
        assertEquals("青筋照旧落", 2, done.state.level(SimDim.VEIN_VISIBLE))
    }

    // ── F3 926 命中必须看得见 ────────────────────────────────────────

    @Test
    fun `F3_命中926的无性欲反射_trace里必须看得见类别与频度`() {
        val done = SimEngine.advance(SceneState.start(), listOf(SimBeat(penile = SimScenarios.penileTick()))) as SimRun.Done
        val stage = done.trace.steps.single().stages.first { it.part == "810/926/731/734/1009 阴茎状态" }
        assertTrue("要看见夜勃", stage.read.contains("反射=夜勃"))
        assertTrue("要看见频度", stage.read.contains("频度=时有"))
        assertEquals(0, done.state.level(SimDim.PENILE_REFLEX))
        assertEquals(1, done.state.level(SimDim.PENILE_REFLEX_FREQ))
    }

    @Test
    fun `F3反例_性欲来源不冒充无性欲反射_但读数必须留痕`() {
        val tick = SimScenarios.penileTick(reflex = SimScenarios.sexualReflex())
        val done = SimEngine.advance(SceneState.start(), listOf(SimBeat(penile = tick))) as SimRun.Done
        val stage = done.trace.steps.single().stages.first { it.part == "810/926/731/734/1009 阴茎状态" }
        assertTrue("要说明不归本步：${stage.read}", stage.read.contains("不归本步"))
        assertNull("性欲来源不许记成反射档", done.state.level(SimDim.PENILE_REFLEX))
        assertTrue(stage.note.contains("不淡化"))
    }

    // ── R5 与 730/727 冲突照报 ───────────────────────────────────────

    @Test
    fun `F4_与730垂度矛盾_必须报冲突不静默取一`() {
        val refused = refusedOf(SimEngine.advance(SceneState.start(), listOf(SimScenarios.penileConflictBeat())))
        assertEquals(SimCodes.CONFLICT, refused.code)
        val conflict = refused.trace.conflicts.single()
        assertEquals(SimDim.SHAPE_EXTENT, conflict.dim)
        assertEquals("730", conflict.first)
        assertEquals("810", conflict.second)
        assertEquals("730 说垂度 2", 2, conflict.firstLevel)
        assertEquals("810 说上翘 0", 0, conflict.secondLevel)
        assertTrue("拒绝理由要点名两条来路", refused.detail.contains("先由") && refused.detail.contains("又由"))
    }

    @Test
    fun `R5_同档算一致不算冲突_不误伤`() {
        val done = SimEngine.advance(SceneState.start(), listOf(SimScenarios.penileAlignedBeat())) as SimRun.Done
        val step = done.trace.steps.single()
        assertEquals("同档不该红", 0, step.conflicts.size)
        assertTrue("同档要记一笔一致", step.agreements >= 1)
        assertEquals("垂度还是 730 的 0", 0, done.state.level(SimDim.SHAPE_EXTENT))
    }

    @Test
    fun `R5_没有人写过垂度时_810不替730造垂度`() {
        val tick = SimScenarios.penileTick(erect = SimScenarios.erectSheet(angleErect = ErectAngle.SLIGHT_DOWN))
        val done = SimEngine.advance(SceneState.start(), listOf(SimBeat(penile = tick))) as SimRun.Done
        assertNull("810 的角度只对账，不落形态·垂度", done.state.level(SimDim.SHAPE_EXTENT))
        assertEquals(0, done.trace.steps.single().conflicts.size)
    }

    // ── R6 缺件记 absent，推演继续 ───────────────────────────────────

    @Test
    fun `R6_缺810_记absent_pending_810_其余照推`() {
        val tick = SimScenarios.penileTick(erect = null)
        val done = SimEngine.advance(SceneState.start(), listOf(SimBeat(penile = tick))) as SimRun.Done
        val stage = done.trace.steps.single().stages.first { it.part == "810/926/731/734/1009 阴茎状态" }
        assertTrue("要点名缺谁：${stage.read}", stage.read.contains("absent(pending:810)"))
        assertEquals("926 照记", 0, done.state.level(SimDim.PENILE_REFLEX))
        assertTrue("731 照记", done.state.level(SimDim.PENILE_TURGOR) != null)
        assertNull("810 的档不许出现", done.state.level(SimDim.PENILE_EHS))
    }

    @Test
    fun `R6_缺731_记absent_pending_731_其余照推`() {
        val tick = SimScenarios.penileTick(zone = null)
        val done = SimEngine.advance(SceneState.start(), listOf(SimBeat(penile = tick))) as SimRun.Done
        val stage = done.trace.steps.single().stages.first { it.part == "810/926/731/734/1009 阴茎状态" }
        assertTrue("要点名缺谁：${stage.read}", stage.read.contains("absent(pending:731)"))
        assertEquals(4, done.state.level(SimDim.PENILE_EHS))
        assertNull(done.state.level(SimDim.PENILE_TURGOR))
    }

    @Test
    fun `R6_五件全缺_记前置缺且不造档`() {
        val tick = PenileTick(PenileState.ERECT)
        val done = SimEngine.advance(SceneState.start(), listOf(SimBeat(penile = tick))) as SimRun.Done
        val stage = done.trace.steps.single().stages.first { it.part == "810/926/731/734/1009 阴茎状态" }
        assertEquals(StageStatus.ABSENT, stage.status)
        listOf("pending:810", "pending:926", "pending:731", "pending:734", "pending:1009", "absent(未给748受击输入)")
            .forEach { token -> assertTrue("缺项没记全：$token｜${stage.note}", stage.note.contains(token)) }
        assertFalse("五件全缺不得残留 pending:748", stage.note.contains("pending:748"))
        assertNull(done.state.level(SimDim.PENILE_EHS))
        assertNull(done.state.level(SimDim.PENILE_SENS))
        assertNull(done.state.level(SimDim.VEIN_VISIBLE))
    }

    @Test
    fun `R6_缺734_记absent_青筋照推`() {
        val tick = SimScenarios.penileTick(sensitivity = null)
        val done = SimEngine.advance(SceneState.start(), listOf(SimBeat(penile = tick))) as SimRun.Done
        val stage = done.trace.steps.single().stages.first { it.part == "810/926/731/734/1009 阴茎状态" }
        assertTrue(stage.read.contains("敏感=absent(pending:734)"))
        assertNull(done.state.level(SimDim.PENILE_SENS))
        assertEquals(2, done.state.level(SimDim.VEIN_VISIBLE))
    }

    @Test
    fun `R6_缺1009_记absent_敏感照推`() {
        val tick = SimScenarios.penileTick(vein = null)
        val done = SimEngine.advance(SceneState.start(), listOf(SimBeat(penile = tick))) as SimRun.Done
        val stage = done.trace.steps.single().stages.first { it.part == "810/926/731/734/1009 阴茎状态" }
        assertTrue(stage.read.contains("青筋=absent(pending:1009)"))
        assertNull(done.state.level(SimDim.VEIN_VISIBLE))
        assertEquals(2, done.state.level(SimDim.PENILE_SENS))
    }

    @Test
    fun `R6_受击后果读748真源_缺输入记absent_不自造受击逻辑`() {
        val done = SimEngine.advance(SceneState.start(), listOf(SimScenarios.penileAlignedBeat())) as SimRun.Done
        val stage = done.trace.steps.single().stages.first { it.part == "810/926/731/734/1009 阴茎状态" }
        assertTrue("受击后果必须记缺：${stage.read}", stage.read.contains("受击后果=absent(未给748受击输入)"))
        assertFalse("不得残留 pending:748", stage.read.contains("pending:748"))
        assertTrue("本步不许写伤情维", stage.wrote.none { it.dim == SimDim.INJURY })
    }

    // ── R4 / F5 确定性 ───────────────────────────────────────────────

    @Test
    fun `F5_同输入两次trace逐字节一致`() {
        val first = SimEngine.advance(SceneState.start(), listOf(SimScenarios.penileAlignedBeat()))
        val second = SimEngine.advance(SceneState.start(), listOf(SimScenarios.penileAlignedBeat()))
        assertEquals(SimRenderer.renderTrace(first.trace), SimRenderer.renderTrace(second.trace))
        assertEquals(
            SimRenderer.renderState((first as SimRun.Done).state),
            SimRenderer.renderState((second as SimRun.Done).state),
        )
    }

    @Test
    fun `R4_回放只吃trace的写_折出来与终态一致`() {
        val initial = SceneState.start()
        val run = SimEngine.advance(initial, listOf(SimScenarios.penileAlignedBeat(), SimScenarios.penileAlignedBeat())) as SimRun.Done
        val folded = SimReplay.fold(run.trace, initial)
        assertEquals(SimRenderer.renderState(run.state), SimRenderer.renderState(folded))
        assertEquals(run.state.levels, folded.levels)
    }

    // ── R8 步数上限 ──────────────────────────────────────────────────

    @Test
    fun `R8_步数上限仍是6_七拍当场拒绝`() {
        assertEquals(6, SimClock.MAX_STEPS)
        val seven = List(7) { SimScenarios.penileAlignedBeat() }
        val refused = refusedOf(SimEngine.advance(SceneState.start(), seven))
        assertEquals(SimCodes.STEP_LIMIT, refused.code)
        assertEquals("开跑前就拒绝，一拍拍都不走", 0, refused.trace.steps.size)
    }
}
