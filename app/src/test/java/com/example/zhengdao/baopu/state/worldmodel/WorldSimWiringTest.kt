// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百六十七批 · WorldModel 生产接线 v1：判据 R1–R5。
// R1 生产调用点（非测试）；R2 端到端真跑一次有 trace；R3 absent 不冒充、缺项照旧；
// R4 不改 SimEngine 语义；R5 硬规七（新增声明全 internal、公开面零变化）。
// 第一千四百零二批：默认 scene 源换成真源（WorldSimSceneSource），setUp 补真源夹具；
// R2 不再依赖写死的 defaultScene()。1402 的新判据在本包 WorldSimSceneInputTest。
package com.example.zhengdao.baopu.state.worldmodel

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.calibration.CalibrationPhysiology
import com.example.zhengdao.baopu.calibration.CalibrationWiring
import com.example.zhengdao.baopu.calibration.PhysioScene
import com.example.zhengdao.baopu.calibration.SceneInputFreshness
import com.example.zhengdao.baopu.state.physiology.PhysioInputs
import com.example.zhengdao.baopu.state.simulate.SceneState
import com.example.zhengdao.baopu.state.simulate.SimBeat
import com.example.zhengdao.baopu.state.simulate.SimEngine
import com.example.zhengdao.baopu.state.simulate.SimRun
import com.example.zhengdao.baopu.state.simulate.StageStatus
import com.example.zhengdao.baopu.state.form.FormFixtures
import com.example.zhengdao.baopu.state.readback.BodyReadback
import com.example.zhengdao.baopu.worldmodel.WorldModel
import com.example.zhengdao.baopu.worldmodel.WorldSimRuntime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

internal class WorldSimWiringTest {

    private val trigger = "一柱擎天"

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun stripped(text: String): String =
        text.replace(Regex("/\\*[\\s\\S]*?\\*/"), " ").lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }

    @Before
    fun setUp() {
        CalibrationWiring.resetForTest()
        WorldSimRuntime.resetForTest()
        // 1480：夹具 asOf=2026-12-18 的有效期基准日（pin 时钟，避免墙钟漂移）。
        SceneInputFreshness.installClock { java.time.LocalDate.of(2026, 12, 18) }
        // 1402：install() 默认源是真源 WorldSimSceneSource，它读 CalibrationPhysiology.sceneProvider。
        // 这里给一份带出处的真源夹具（等价 1369 卡读数），好让"无参 install"仍走完一拍；
        // 需要测"真源缺 ⇒ absent"的用例在 WorldSimSceneInputTest 里显式清空。
        CalibrationPhysiology.sceneProvider = {
            PhysioScene(PhysioInputs.BASELINE, "1367夹具·安静短时", "2026-12-18")
        }
        // 738 notes() 在读源缺时早退空表（CalibrationWiring.kt:124）——端到端用例必须给它真读源，
        // 否则抓不到尾部注入行（与 BrainReadoutRuntimeTest.setUp 同款）。
        CalibrationWiring.readbackProvider = {
            BodyReadback.render(FormFixtures.state(), FormFixtures.anatomy).lines
        }
    }

    @After
    fun tearDown() {
        WorldSimRuntime.detach()
        CalibrationWiring.resetForTest()
        CalibrationPhysiology.sceneProvider = null
        SceneInputFreshness.resetClock()
    }

    // ── R1：生产侧（非测试）调用门面 simulate，且落点在运行期入口 ───────────

    @Test
    fun `R1_生产装配层真调门面simulate_落在file行`() {
        val runtime = source("app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldSimRuntime.kt")
        val code = stripped(runtime)
        assertTrue("装配层须真调门面 simulate", code.contains("WorldModel.simulate("))
        // 调用点在装配层 lines() 内，位置可读：给出 file:行 供报告引用。
        val lineNo = runtime.lines().indexOfFirst { it.contains("WorldModel.simulate(") } + 1
        assertTrue("调用点须有确定 file:行（实际 $lineNo）", lineNo > 0)

        val wiring = source("app/src/main/java/com/example/zhengdao/baopu/inspect/TriggerWiring.kt")
        assertTrue("运行期入口须装配世界推演", stripped(wiring).contains("WorldSimRuntime.install("))
        assertTrue("须复用 738 那条出口", stripped(wiring).contains("WorldSimRuntime.contributor"))
        assertTrue("注册须走 addBodyLine", stripped(wiring).contains("CalibrationWiring.addBodyLine("))
        // 1402：生产入口须显式接真源，不再靠默认场景。
        assertTrue("生产入口须接真源 scene",
            stripped(wiring).contains("WorldSimSceneSource.scene()"))
        // 负例自检：空源码不许假绿。
        assertFalse("负例自检", stripped("").contains("WorldModel.simulate("))
    }

    @Test
    fun `R1_门面仍在worldmodel包_没搬回state`() {
        val model = source("app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt")
        assertTrue("954-C 搬家要保住：门面在 baopu.worldmodel 包",
            stripped(model).contains("package com.example.zhengdao.baopu.worldmodel"))
        assertTrue("simulate 口仍只转 892.advance", stripped(model).contains("SimEngine.advance(initial, beats, maxSteps)"))
        assertFalse("不许把门面搬回 state 包",
            stripped(model).contains("package com.example.zhengdao.baopu.state"))
    }

    // ── R2：端到端真跑一次有 trace ─────────────────────────────────────────

    @Test
    fun `R2_运行期入口走一次_端到端抓到世界推演行且有回执`() {
        val sink = ArrayList<String>()
        WorldSimRuntime.install(trace = { sink.add(it) })
        CalibrationWiring.addBodyLine(WorldSimRuntime.contributor)

        val notes = CalibrationWiring.notes(trigger)
        val line = notes.firstOrNull { it.startsWith(WorldSimRuntime.LINE_HEAD) }
            ?: error("738 尾部没抓到 [世界推演]：$notes")

        assertTrue("走完码须来自真 trace", line.contains("SIM-OK"))
        assertTrue("真走了一拍", line.contains("｜走1拍"))
        assertTrue("姿态受力段真调过（调≥1件）", Regex("｜调[1-9]\\d*件").containsMatchIn(line))
        assertTrue("终态拍号来自 SimRun.Done.state.beat", line.contains("｜终态拍1"))
        assertTrue("回执里能 grep 到 TRACE_TAG", sink.any { it.contains(WorldSimRuntime.TRACE_TAG) })

        // 同输入同输出：门面 simulate 与引擎 advance 的 trace 摘要逐字相同（门面只转发）。
        // 1402：输入取自真源（不是写死的 defaultScene）。
        val input = com.example.zhengdao.baopu.worldmodel.WorldSimSceneSource.scene()
            ?: error("真源夹具在场，须拿到真实 SceneInput")
        val viaFacade = WorldModel.simulate(input.initial, input.beats, input.maxSteps)
        val viaEngine = SimEngine.advance(input.initial, input.beats, input.maxSteps)
        assertEquals("门面与引擎输出逐字相同", viaEngine.toString(), viaFacade.toString())
    }

    @Test
    fun `R2_真跑用的是门面出口不是引擎直调`() {
        val code = stripped(source("app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldSimRuntime.kt"))
        assertTrue("走门面", code.contains("WorldModel.simulate("))
        assertFalse("不许绕过门面直调引擎", code.contains("SimEngine.advance("))
    }

    // ── R3：absent 不冒充、缺项照旧 ───────────────────────────────────────

    @Test
    fun `R3_未装配不出行_与没有本单逐字节一致`() {
        val before = CalibrationWiring.notes(trigger)
        WorldSimRuntime.install(trace = {})
        CalibrationWiring.addBodyLine(WorldSimRuntime.contributor)
        // 未 install ⇒ contributor 出空表 ⇒ 与没有本单逐字节一致。
        WorldSimRuntime.resetForTest()
        CalibrationWiring.addBodyLine(WorldSimRuntime.contributor)
        val after = CalibrationWiring.notes(trigger)
        assertEquals(before, after)
    }

    @Test
    fun `R3_读源抛错出absent_不冒充SIM_OK`() {
        WorldSimRuntime.install(
            scene = { error("读源炸了") },
            trace = {},
        )
        CalibrationWiring.addBodyLine(WorldSimRuntime.contributor)
        val line = CalibrationWiring.notes(trigger).first { it.startsWith(WorldSimRuntime.LINE_HEAD) }
        assertTrue("读源抛错须写 absent", line.contains("absent"))
        assertFalse("不许冒充走完", line.contains("SIM-OK"))
    }

    @Test
    fun `R3_拒绝照写拒绝码_不冒充走完`() {
        // 空拍 ⇒ SimEngine guard 拒绝 NO-BEAT（一拍都没给：推演口不空转）。
        WorldSimRuntime.install(
            scene = { WorldSimRuntime.SceneInput(SceneState.start(), emptyList(), maxSteps = 1) },
            trace = {},
        )
        CalibrationWiring.addBodyLine(WorldSimRuntime.contributor)
        val line = CalibrationWiring.notes(trigger).first { it.startsWith(WorldSimRuntime.LINE_HEAD) }
        assertTrue("拒绝码须照写", line.contains("SIM-NO-BEAT"))
        assertTrue("拒绝也带已走拍数（0 拍）", line.contains("已走0拍"))
        assertFalse("拒绝不许冒充 SIM-OK", line.contains("SIM-OK"))
    }

    @Test
    fun `R3_缺项照旧_缺席计数来自ABSENT不是造零`() {
        // 给 780 三液一个带液体输入、但起点没有液体体的拍 ⇒ 前置缺 ABSENT，照实记，不拿默认体顶。
        // （与 892 SimEngineTest 的同名用例同款；空 SimBeat 时 780 是 SKIPPED 而非 ABSENT。）
        val fluidBeat = listOf(
            SimBeat(fluid = com.example.zhengdao.baopu.state.simulate.SimScenarios.fluidDry()),
        )
        WorldSimRuntime.install(
            scene = { WorldSimRuntime.SceneInput(SceneState.start(), fluidBeat, 1) },
            trace = {},
        )
        CalibrationWiring.addBodyLine(WorldSimRuntime.contributor)
        val line = CalibrationWiring.notes(trigger).first { it.startsWith(WorldSimRuntime.LINE_HEAD) }
        assertTrue("缺席计数须出现在账里", line.contains("｜缺席"))
        assertTrue("未合层须照旧标注（726/749 未合）", line.contains("｜未合"))
        val run = SimEngine.advance(SceneState.start(), fluidBeat, 1) as SimRun.Done
        assertTrue("引擎确实报了 ABSENT（本单不造、只渲染）",
            run.trace.steps.first().stages.any { it.status == StageStatus.ABSENT })
        assertTrue("缺席至少 1 条被如实渲染", Regex("｜缺席[1-9]\\d*").containsMatchIn(line))
    }

    // ── R4：不改 SimEngine 语义 ────────────────────────────────────────────

    @Test
    fun `R4_门面模拟与引擎advance逐字等价_语义未改`() {
        val initial = SceneState.start()
        val beats = listOf(SimBeat())
        assertEquals(
            "simulate 必须与 advance 逐字相同",
            SimEngine.advance(initial, beats).toString(),
            WorldModel.simulate(initial, beats).toString(),
        )
    }

    @Test
    fun `R4_SimEngine与SimStep源码闸未被动过`() {
        val engine = stripped(source("app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimEngine.kt"))
        assertTrue("advance 签名在", engine.contains("fun advance("))
        assertTrue("Refused 两条路都在", engine.contains("is StepRun.Stop ->"))
        assertTrue("trace 收账在", engine.contains("SimRun.Done(state, traceOf("))
        val step = stripped(source("app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt"))
        assertTrue("缺席照标", step.contains("StageStatus.ABSENT"))
        // 冲突在 SimLedger 生成（同维两写报出来、不静默取一），不在 SimStep。
        val ledger = stripped(source("app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimLedger.kt"))
        assertTrue("冲突照报（不静默取一，SimLedger 生成）", ledger.contains("SimConflict("))
    }

    // ── R5：硬规七（新增声明全 internal，公开面零变化）─────────────────────

    @Test
    fun `R5_新增声明全internal_公开面零变化`() {
        val code = stripped(source("app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldSimRuntime.kt"))
        assertTrue("入口 object 是 internal", code.contains("internal object WorldSimRuntime"))
        assertTrue("输入类型是 internal", code.contains("internal data class SceneInput"))
        // 逐行扫顶层/成员声明：不许出现 public 显式声明（硬规七）。
        val bad = code.lines().filter { line ->
            Regex("^\\s*public\\s+(object|class|data class|interface|fun|val|var|const val)").containsMatchIn(line)
        }
        assertTrue("不许有 public 声明：$bad", bad.isEmpty())
    }
}
