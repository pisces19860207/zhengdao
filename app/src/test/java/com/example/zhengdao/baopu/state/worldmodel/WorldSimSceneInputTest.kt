// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百零二批 · WorldModel 真实场景输入：判据 R1–R6。
// R1 真输入链（file:行，非写死）；R2 无 defaultScene/写死姿态/步数上限 1；
// R3 缺真源如实 absent；R4 门面 + 658 真调可达；R5 行为真跑；R6 硬规七全 internal。
package com.example.zhengdao.baopu.state.worldmodel

import com.example.zhengdao.ContentAnchor
import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.calibration.CalibrationPhysiology
import com.example.zhengdao.baopu.calibration.PhysioScene
import com.example.zhengdao.baopu.calibration.SceneInputFreshness
import com.example.zhengdao.baopu.state.physiology.AmbientTempBand
import com.example.zhengdao.baopu.state.physiology.ActivityBand
import com.example.zhengdao.baopu.state.physiology.DurationBand
import com.example.zhengdao.baopu.state.physiology.EmotionBand
import com.example.zhengdao.baopu.state.physiology.HumidityBand
import com.example.zhengdao.baopu.state.physiology.IndividualBand
import com.example.zhengdao.baopu.state.physiology.PhysioInputs
import com.example.zhengdao.baopu.state.simulate.SceneState
import com.example.zhengdao.baopu.state.simulate.SimDim
import com.example.zhengdao.baopu.state.simulate.SimRun
import com.example.zhengdao.baopu.worldmodel.WorldModel
import com.example.zhengdao.baopu.worldmodel.WorldSimRuntime
import com.example.zhengdao.baopu.worldmodel.WorldSimSceneSource
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

internal class WorldSimSceneInputTest {

    private val trigger = "一柱擎天"
    private val rt = "app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldSimRuntime.kt"
    private val src = "app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldSimSceneSource.kt"
    private val wire = "app/src/main/java/com/example/zhengdao/baopu/inspect/TriggerWiring.kt"

    private fun stripped(text: String): String =
        text.replace(Regex("/\\*[\\s\\S]*?\\*/"), " ").lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    /** 一份带出处的真来源头（等价 1369 卡读数的六维档）。 */
    private fun realInputs(): PhysioInputs = PhysioInputs(
        ambientTemp = AmbientTempBand.HOT,
        humidity = HumidityBand.SATURATED,
        activity = ActivityBand.INTENSE,
        duration = DurationBand.PROLONGED,
        emotion = EmotionBand.INTENSE,
        individual = IndividualBand.SENSITIVE,
    )

    private fun feedSource() {
        CalibrationPhysiology.sceneProvider = {
            PhysioScene(realInputs(), "1402夹具·剧烈长时", "2026-12-18")
        }
    }

    @Before
    fun setUp() {
        WorldSimRuntime.resetForTest()
        CalibrationPhysiology.sceneProvider = null
        // 1480：夹具 asOf=2026-12-18 的有效期基准日（pin 时钟，避免墙钟漂移）。
        SceneInputFreshness.installClock { java.time.LocalDate.of(2026, 12, 18) }
    }

    @After
    fun tearDown() {
        WorldSimRuntime.detach()
        CalibrationPhysiology.sceneProvider = null
        SceneInputFreshness.resetClock()
    }

    @Test
    fun `R3_1480_生理读数过期或坏格式_scene与sceneFrom都回null`() {
        // 30 天边界：2026-12-18 的读数在 2027-01-17 仍 Fresh，在 2027-01-18 起过期。
        SceneInputFreshness.installClock { java.time.LocalDate.of(2027, 1, 17) }
        feedSource()
        assertNotNull("30 天边界内仍可用", WorldSimSceneSource.scene())
        SceneInputFreshness.installClock { java.time.LocalDate.of(2027, 1, 18) }
        assertNull("过期生理读数不得进推演（scene）", WorldSimSceneSource.scene())
        assertNull("过期生理读数不得进推演（sceneFrom）",
            WorldSimSceneSource.sceneFrom(SceneState.start()))
        CalibrationPhysiology.sceneProvider = {
            PhysioScene(realInputs(), "1402夹具", "2026/12/18")
        }
        SceneInputFreshness.installClock { java.time.LocalDate.of(2026, 12, 18) }
        assertNull("坏格式 asOf 不得进推演", WorldSimSceneSource.scene())
    }

    // ── R1：真输入链（从真源构造 SceneState/SimBeat → 门面），file:行 可点名 ──────

    @Test
    fun `R1_真源构造scene_拍里带真实six维生理档`() {
        feedSource()
        val input = WorldSimSceneSource.scene() ?: error("真源在场须拿到 SceneInput")
        assertEquals("步数上限用引擎上限，不写死 1", 6, input.maxSteps)
        assertEquals("真源一拍", 1, input.beats.size)
        val beat = input.beats.first()
        assertNotNull("这一拍须带真实生理输入（658 的口）", beat.surface?.physiology)
        assertEquals("六维档逐字来自真源", realInputs(), beat.surface!!.physiology)
        assertNull("不许造写死的 pose（joint=3/com=3）", input.beats.first().pose)
    }

    @Test
    fun `R1_真输入链经门面走完且file行可点名`() {
        feedSource()
        val input = WorldSimSceneSource.scene() ?: error("须拿到真源输入")
        val run = WorldModel.simulate(input.initial, input.beats, input.maxSteps)
        assertTrue("真源一拍须走完（SIM-OK）", run is SimRun.Done)
        assertEquals("真走一拍", 1, (run as SimRun.Done).trace.steps.size)
        // 真调 658：surface physiology 步真落 BODY_TEMP/HEART_RATE/SWEAT_LEVEL/FATIGUE 维。
        // part 是组合名「827/883/728/929/658/1072 体表与整体状态推进」，658 是其中的 wrote.part。
        val beatTrace = run.trace.steps.first()
        val surfStage = beatTrace.stages.firstOrNull { it.part.contains("658") }
        assertNotNull("体表与整体状态推进步须在 trace 里", surfStage)
        assertEquals("该步真调过（不是 SKIPPED）",
            com.example.zhengdao.baopu.state.simulate.StageStatus.RAN, surfStage!!.status)
        val wroteDims = beatTrace.wrote.map { it.dim }.toSet()
        assertTrue("658 physiology 真落了 BODY_TEMP/HEART_RATE/SWEAT_LEVEL/FATIGUE 四维",
            listOf(SimDim.BODY_TEMP, SimDim.HEART_RATE, SimDim.SWEAT_LEVEL, SimDim.FATIGUE)
                .all { it in wroteDims })
        // file:行 锚点：真源缝 + 翻译口 + 门面调用点，都唯一，可对账。
        assertTrue("真源缝唯一", ContentAnchor.violationsOf(
            "app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationAssembly.kt",
            "CalibrationPhysiology.sceneProvider = { physioScene() }").isEmpty())
        assertTrue("真源翻译口唯一", ContentAnchor.violationsOf(src, "fun scene(): WorldSimRuntime.SceneInput?").isEmpty())
        assertTrue("门面调用点唯一", ContentAnchor.violationsOf(rt, "WorldModel.simulate(input.initial, input.beats, input.maxSteps)").isEmpty())
        // 生产入口接真源（非测试）
        assertTrue("生产入口接真源", stripped(source(wire)).contains("WorldSimSceneSource.scene()"))
        // 负例自检：空源码不许假绿
        assertFalse("负例自检", stripped("").contains("WorldSimSceneSource.scene()"))
    }

    @Test
    fun `R1_带快照入口用真实SceneState作起点`() {
        feedSource()
        val snapState = SceneState(beat = 7, levels = emptyList())
        val input = WorldSimSceneSource.sceneFrom(snapState) ?: error("须拿到真源输入")
        assertEquals("起点取真实传入的状态拍号", 7, input.initial.beat)
        val run = WorldModel.simulate(input.initial, input.beats, input.maxSteps) as SimRun.Done
        assertEquals("终态拍号从真实起点 +1", 8, run.state.beat)
    }

    // ── R2：去掉写死 default 场景 / 写死姿态 / 步数上限 1 ────────────────────

    @Test
    fun `R2_源码闸_无defaultScene无写死姿态无步数1`() {
        val code = stripped(source(rt))
        assertFalse("不许有 defaultScene 写死场景", code.contains("defaultScene"))
        assertFalse("不许写死 joint=3/com=3 姿态", Regex("PoseTick\\(joint\\s*=\\s*3,\\s*com\\s*=\\s*3").containsMatchIn(code))
        assertFalse("不许写死 maxSteps = 1", Regex("maxSteps\\s*=\\s*1\\b").containsMatchIn(code))
        assertTrue("默认源须改为真源", code.contains("WorldSimSceneSource.scene()"))
        // 真源翻译层也不许出现写死姿态/步数 1/合成基线。
        val tcode = stripped(source(src))
        assertFalse("翻译层不许写死姿态", Regex("PoseTick\\(").containsMatchIn(tcode))
        assertFalse("翻译层不许写死 maxSteps=1", Regex("maxSteps\\s*=\\s*1\\b").containsMatchIn(tcode))
        assertFalse("翻译层不许用合成基线顶真源", tcode.contains("PhysioInputs.BASELINE"))
        // 负例自检
        assertTrue("负例自检：写死量应被判红", Regex("maxSteps\\s*=\\s*1").containsMatchIn("maxSteps = 1"))
    }

    // ── R3：缺真源如实 absent ──────────────────────────────────────────────

    @Test
    fun `R3_无真源_scene回null_不造默认场景`() {
        CalibrationPhysiology.sceneProvider = null
        assertNull("无真源须回 null，不造合成基线", WorldSimSceneSource.scene())
        assertNull("无出处也须回 null（sceneFrom）", WorldSimSceneSource.sceneFrom(SceneState.start()))
        CalibrationPhysiology.sceneProvider = { PhysioScene(realInputs(), "", "2026-12-18") }
        assertNull("source 空须回 null", WorldSimSceneSource.scene())
        CalibrationPhysiology.sceneProvider = { PhysioScene(realInputs(), "夹具", "") }
        assertNull("asOf 空须回 null", WorldSimSceneSource.scene())
    }

    @Test
    fun `R3_真源缺_lines出absent_不冒充SIM_OK`() {
        CalibrationPhysiology.sceneProvider = null
        WorldSimRuntime.install(trace = {})
        val line = WorldSimRuntime.lines().first()
        assertTrue("须如实写 absent", line.contains("absent"))
        assertFalse("不许冒充走完", line.contains("SIM-OK"))
    }

    @Test
    fun `R3_真源抛错_lines出absent_异常不进主链`() {
        CalibrationPhysiology.sceneProvider = { error("读源炸了") }
        WorldSimRuntime.install(trace = {})
        val line = WorldSimRuntime.lines().first()
        assertTrue("读源抛错须 absent", line.contains("absent"))
        assertFalse("不许冒充 SIM-OK", line.contains("SIM-OK"))
    }

    // ── R4：门面 + 658 真调可达 ─────────────────────────────────────────────

    @Test
    fun `R4_门面与引擎逐字等价_语义未改`() {
        feedSource()
        val input = WorldSimSceneSource.scene() ?: error("须拿到真源输入")
        assertEquals("门面只转发，输出逐字相同",
            WorldModel.simulate(input.initial, input.beats, input.maxSteps).toString(),
            com.example.zhengdao.baopu.state.simulate.SimEngine.advance(
                input.initial, input.beats, input.maxSteps).toString())
    }

    // ── R6：硬规七（全 internal，公开面零变化）──────────────────────────────

    @Test
    fun `R6_新增声明全internal_公开面零变化`() {
        val code = stripped(source(src))
        assertTrue("真源翻译 object 是 internal", code.contains("internal object WorldSimSceneSource"))
        val bad = code.lines().filter { line ->
            Regex("^\\s*public\\s+(object|class|data class|interface|fun|val|var|const val)").containsMatchIn(line)
        }
        assertTrue("不许有 public 声明：$bad", bad.isEmpty())
    }
}
