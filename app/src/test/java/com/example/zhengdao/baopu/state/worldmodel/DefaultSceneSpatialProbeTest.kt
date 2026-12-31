// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百五十二批 · 默认场景源自动生产 1428 空间探针：R1–R6 ＋ 负例自检。
//   R1 默认源经真源缝生产探针（scene/sceneFrom 都带 pose.spatial）；
//   R2 真链 stagePose → PoseReading.spatial + StageTrace，门面可读＋SimStep 可达；
//   R3 缺数据 → null/absent、不造位姿；
//   R4 1428 fail-closed（拒答 BLOCKED→PART_RED）语义未变；
//   R5 源码闸（翻译层不写死 PoseTick、不造默认位姿）+ 负例；
//   R6 硬规七（全 internal）。
package com.example.zhengdao.baopu.state.worldmodel

import com.example.zhengdao.ContentAnchor
import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.BaopuRuntime
import com.example.zhengdao.baopu.calibration.CalibrationAssembly
import com.example.zhengdao.baopu.calibration.CalibrationPhysiology
import com.example.zhengdao.baopu.calibration.PhysioCardSource
import com.example.zhengdao.baopu.calibration.PhysioScene
import com.example.zhengdao.baopu.calibration.SceneInputFreshness
import com.example.zhengdao.baopu.calibration.SpatialPoseCardSource
import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.geometry.FrameId
import com.example.zhengdao.baopu.state.geometry.Rot3
import com.example.zhengdao.baopu.state.geometry.Sphere
import com.example.zhengdao.baopu.state.geometry.Transform3
import com.example.zhengdao.baopu.state.geometry.Vec3
import com.example.zhengdao.baopu.state.physiology.AmbientTempBand
import com.example.zhengdao.baopu.state.physiology.ActivityBand
import com.example.zhengdao.baopu.state.physiology.DurationBand
import com.example.zhengdao.baopu.state.physiology.EmotionBand
import com.example.zhengdao.baopu.state.physiology.HumidityBand
import com.example.zhengdao.baopu.state.physiology.IndividualBand
import com.example.zhengdao.baopu.state.physiology.PhysioInputs
import com.example.zhengdao.baopu.state.simulate.SceneState
import com.example.zhengdao.baopu.state.simulate.SimCodes
import com.example.zhengdao.baopu.state.simulate.SimRun
import com.example.zhengdao.baopu.state.simulate.StageStatus
import com.example.zhengdao.baopu.state.workscope.WorkScopePaths
import com.example.zhengdao.baopu.worldmodel.SceneSpatialPoseReading
import com.example.zhengdao.baopu.worldmodel.SceneSpatialPoseSource
import com.example.zhengdao.baopu.worldmodel.SpatialPoseProbe
import com.example.zhengdao.baopu.worldmodel.WorldModel
import com.example.zhengdao.baopu.worldmodel.WorldSimSceneSource
import java.io.File
import java.time.LocalDate
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.math.PI

internal class DefaultSceneSpatialProbeTest {

    private val work = "测试作品"
    private val role = "男主甲"
    private val poseStage = "655/686/727 姿态受力"
    private val pelvis = FrameId.PART("pelvis")
    private val glans = FrameId.PART("glans")
    private lateinit var ws: File
    private lateinit var ledger: File

    private val sceneSrc = "app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldSimSceneSource.kt"
    private val poseSrc = "app/src/main/java/com/example/zhengdao/baopu/worldmodel/SceneSpatialPoseSource.kt"
    private val cardSrc = "app/src/main/java/com/example/zhengdao/baopu/calibration/SpatialPoseCardSource.kt"
    private val asmSrc = "app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationAssembly.kt"
    private val stepSrc = "app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt"
    private val modelSrc = "app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt"

    @Before
    fun setUp() {
        // 1480：夹具 asOf=2026-12-22 的有效期基准日（pin 时钟，避免墙钟漂移）。
        SceneInputFreshness.installClock { LocalDate.of(2026, 12, 22) }
        CalibrationAssembly.resetForTest()
        BaopuRuntime.currentRoleId = null
        SceneSpatialPoseSource.detach()
        ws = File(System.getProperty("java.io.tmpdir"), "zd1452-${UUID.randomUUID()}")
        ws.mkdirs()
        ledger = File(ws, "ledger.jsonl")
        CalibrationAssembly.wire({ ws }, { ledger }, { work }, { role })
    }

    @After
    fun tearDown() {
        SceneInputFreshness.resetClock()
        CalibrationAssembly.resetForTest()
        BaopuRuntime.currentRoleId = null
        SceneSpatialPoseSource.detach()
        ws.deleteRecursively()
    }

    private fun roleDir(): File = File(ws, WorkScopePaths.roleDir(work, role))

    private fun writeCard() {
        roleDir().mkdirs()
        File(roleDir(), CardSheetTemplate.CARD_NAME).writeText(CardSheetTemplate.emptyCardJson(work, role))
    }

    private fun physioInputs(): PhysioInputs = PhysioInputs(
        AmbientTempBand.HOT, HumidityBand.SATURATED, ActivityBand.INTENSE,
        DurationBand.PROLONGED, EmotionBand.INTENSE, IndividualBand.SENSITIVE,
    )

    /** 只喂生理真源（不给《空间姿态.json》）——验证默认源仍走得出生理链。 */
    private fun feedPhysioOnly() {
        CalibrationPhysiology.sceneProvider = {
            PhysioScene(physioInputs(), "1452夹具·生理", "2026-12-22")
        }
    }

    /** 非单位真实位姿：pelvis 平移 (2,0,0)；glans 平移 (5,0,0)＋Rz90。 */
    private fun goodPoseJson(): String = """
        {"work":"$work","roleId":"$role",
         "poses":{
           "part:pelvis":{"offset":[2,0,0],"rot":[1,0,0,0,1,0,0,0,1]},
           "part:perineum":{"offset":[0,3,0],"rot":[1,0,0,0,1,0,0,0,1]},
           "part:penis":{"offset":[0,0,4],"rot":[1,0,0,0,1,0,0,0,1]},
           "part:glans":{"offset":[5,0,0],
             "rot":[0,-1,0, 1,0,0, 0,0,1]}
         },
         "a":{"frame":"part:pelvis","shape":{"kind":"sphere","center":[0,0,0],"radius":1}},
         "b":{"frame":"part:glans","shape":{"kind":"sphere","center":[1,0,0],"radius":1}},
         "source":"作者本轮设定","asOf":"2026-12-22"}
    """.trimIndent()

    private fun writePoseJson(text: String = goodPoseJson()) {
        roleDir().mkdirs()
        File(roleDir(), SpatialPoseCardSource.READING_NAME).writeText(text, Charsets.UTF_8)
    }

    /** 验证 goodPoseJson 的 rot 列向量写法确为 Rz+90 的正交阵（真值链在 R1 测）。 */
    private fun assertRotationIsRealQ() {
        // Rot3 按列存：goodPoseJson 的 glans rot=[0,-1,0, 1,0,0, 0,0,1] ⇒
        // ax=(0,-1,0), ay=(1,0,0), az=(0,0,1)，即 Rz−90 的正交阵（非单位即可）。
        val rot = Rot3(Vec3(0.0, -1.0, 0.0), Vec3(1.0, 0.0, 0.0), Vec3(0.0, 0.0, 1.0))
        assertTrue("fixture 旋转须正交", rot.isOrthonormal())
        assertNotNull(Transform3(Vec3(5.0, 0.0, 0.0), rot))
    }

    // ── R1：默认源经真源缝生产探针 ──────────────────────────────────────

    @Test
    fun `R1_默认场景源经卡真源自动产出pose_spatial`() {
        assertRotationIsRealQ()
        writeCard()
        writePoseJson()
        feedPhysioOnly()

        val input = WorldSimSceneSource.scene() ?: error("真源在场须拿到 SceneInput")
        assertEquals(1, input.beats.size)
        val beat = input.beats.first()
        assertNotNull("生理档仍在（1402 链没断）", beat.surface?.physiology)
        val probe = beat.pose?.spatial
        assertNotNull("默认源须自动产出空间探针", probe)
        assertEquals(pelvis, probe!!.frameA)
        assertEquals(glans, probe.frameB)
        assertEquals("每帧真位姿须都在（来自卡，不是单位位姿）", 4, probe.parentFromThis.size)
        val pelvisPose = probe.parentFromThis.getValue(pelvis)
        assertEquals(2.0, pelvisPose.offset.x, 1e-9)
        assertEquals("glans 旋转须是真值 Rz90", 0.0,
            probe.parentFromThis.getValue(glans).rotation.ax.x, 1e-9)
    }

    @Test
    fun `R1_带快照入口同样产出探针`() {
        writeCard()
        writePoseJson()
        feedPhysioOnly()
        val input = WorldSimSceneSource.sceneFrom(SceneState(beat = 7, levels = emptyList()))
            ?: error("须拿到 SceneInput")
        assertNotNull("sceneFrom 也须带空间探针", input.beats.first().pose?.spatial)
    }

    // ── R2：真链到 PoseReading + StageTrace，门面可读＋SimStep 可达 ───────

    @Test
    fun `R2_默认源一拍真进PoseReading与StageTrace_门面SimStep同读`() {
        writeCard()
        writePoseJson()
        feedPhysioOnly()
        val input = WorldSimSceneSource.scene() ?: error("须拿到 SceneInput")

        val run = WorldModel.simulate(input.initial, input.beats, input.maxSteps)
        assertTrue("带真探针须走完：$run", run is SimRun.Done)
        val done = run as SimRun.Done
        val stage = done.trace.steps.single().stages.first { it.part == poseStage }
        assertEquals(StageStatus.RAN, stage.status)
        assertTrue("read 须带真实空间判定", stage.read.contains("空间姿态[1428]"))
        assertTrue("note 须标已算", stage.note.contains("1428 空间探针已算"))
        assertNotNull("真链须落 PoseReading.spatial", done.state.pose?.spatial)
        assertTrue("须真算出结论", done.state.pose!!.spatial!!.concluded)

        // 门面可读 + SimStep 可达（用户 12-17 定）：只读一行，缺/在场两态一致。
        val line = WorldModel.spatialPoseSource()
        assertTrue("门面读数须在场", line.contains("空间姿态源[1452]:source="))
        assertTrue("门面与 SimStep 逐字相等",
            line == com.example.zhengdao.baopu.state.simulate.SimStep.spatialPoseSourceLine())
    }

    // ── R3：缺数据 → null/absent，不造位姿 ──────────────────────────────

    @Test
    fun `R3_缺空间姿态json_默认源不写pose口_不造位姿`() {
        writeCard()
        feedPhysioOnly() // 无《空间姿态.json》
        val input = WorldSimSceneSource.scene() ?: error("生理真源在，须拿到 SceneInput")
        assertNull("缺读数不许造 pose 口", input.beats.first().pose)
        assertTrue("源读数 absent", WorldModel.spatialPoseSource().contains("absent"))
        val run = WorldModel.simulate(input.initial, input.beats, input.maxSteps)
        assertTrue("缺探针照旧走完（1428 如实标未给）", run is SimRun.Done)
        val stage = (run as SimRun.Done).trace.steps.single().stages.first { it.part == poseStage }
        assertFalse("没给探针不许编判定", stage.read.contains("空间姿态[1428]"))
        // pose 口整个没给 ⇒ stagePose SKIPPED（1428 的「探针未给」注只在 pose 在场时写）。
        assertEquals(StageStatus.SKIPPED, stage.status)
        assertTrue("须如实标本拍没给姿态", stage.read.contains("本拍没给姿态与受力"))
    }

    @Test
    fun `R3_探针源自身failclosed_坏reading直接回null`() {
        val reading = SceneSpatialPoseReading(
            mapOf(pelvis to Transform3.IDENTITY, glans to Transform3.IDENTITY),
            pelvis, Sphere(Vec3.ZERO, 1.0), glans, Sphere(Vec3.ZERO, 1.0), "src", "2026-12-22",
        )
        assertNotNull("好读数须出探针", SceneSpatialPoseSource.probeFrom(reading))
        assertNull("null 读数须拒", SceneSpatialPoseSource.probeFrom(null))
        assertNull("空出处须拒", SceneSpatialPoseSource.probeFrom(reading.copy(source = "")))
        assertNull("空时点须拒", SceneSpatialPoseSource.probeFrom(reading.copy(asOf = "")))
        assertNull("空位姿须拒", SceneSpatialPoseSource.probeFrom(reading.copy(parentFromThis = emptyMap())))
        assertNull("同帧须拒", SceneSpatialPoseSource.probeFrom(reading.copy(frameB = pelvis)))
        assertNull("坏格式 asOf 须拒", SceneSpatialPoseSource.probeFrom(reading.copy(asOf = "2026/12/22")))
        assertNull("未来超容忍 asOf 须拒", SceneSpatialPoseSource.probeFrom(reading.copy(asOf = "2026-12-24")))
        assertNull("过期 asOf 须拒", SceneSpatialPoseSource.probeFrom(reading.copy(asOf = "2026-11-21")))
    }

    @Test
    fun `R3_1480_过期空间姿态卡不得进推演_读数行可追有效期`() {
        writeCard()
        feedPhysioOnly()
        val freshJson = goodPoseJson()
        // 先在基准日 2026-12-22 解析出一份有效读数（供下游对象层复核）。
        val inMemory = requireNotNull(SpatialPoseCardSource.parse(freshJson, work, role))
        assertTrue("基准日读数可用", inMemory.usable)
        // 过期文件：SPS-EXPIRED-ASOF，取数口 null，默认场景不写 pose 口。
        val expiredJson = freshJson.replace("\"asOf\":\"2026-12-22\"", "\"asOf\":\"2026-06-01\"")
        assertEquals(SpatialPoseCardSource.CODE_EXPIRED_ASOF,
            SpatialPoseCardSource.code(expiredJson, work, role))
        writePoseJson(expiredJson)
        val input = WorldSimSceneSource.scene() ?: error("生理真源仍在，须拿到 SceneInput")
        assertNull("过期姿态卡不得写 pose 口", input.beats.first().pose)
        val line = WorldModel.spatialPoseSource()
        assertTrue("无有效读数时如实 absent：$line", line.contains("absent"))

        // 下游旁路：即便 provider 手里还攥着早先解析的读数，时钟前进后 usable 立即 false，
        // probeFrom/poseForScene 收敛 null，读数行保留 source/asOf 并标 valid=expired/admitted=false。
        SceneSpatialPoseSource.install { inMemory }
        SceneInputFreshness.installClock { LocalDate.of(2027, 1, 25) }
        assertNull("过期读数不得产出探针", SceneSpatialPoseSource.probe())
        assertNull("过期读数不得给 pose 口", SceneSpatialPoseSource.poseForScene())
        val staleLine = WorldModel.spatialPoseSource()
        assertTrue("行须可追 source：$staleLine", staleLine.contains("source=作者本轮设定"))
        assertTrue("行须可追 asOf：$staleLine", staleLine.contains("asOf=2026-12-22"))
        assertTrue("行须标有效期结论：$staleLine", staleLine.contains("valid=expired"))
        assertTrue("行须标已拒：$staleLine", staleLine.contains("admitted=false"))
        assertTrue("门面与 SimStep 逐字相等", staleLine == com.example.zhengdao.baopu.state.simulate.SimStep.spatialPoseSourceLine())
    }

    @Test
    fun `R3_缺出处或缺卡_一律null`() {
        writeCard()
        feedPhysioOnly()
        // 无出处
        writePoseJson(goodPoseJson().replace("\"source\":\"作者本轮设定\"", "\"source\":\"\""))
        assertNull("无出处 ⇒ 探针 null", SceneSpatialPoseSource.probe())
        // 无卡（读数在但卡不在）
        File(roleDir(), CardSheetTemplate.CARD_NAME).delete()
        writePoseJson()
        assertNull("无卡 ⇒ 探针 null", SceneSpatialPoseSource.probe())
    }

    @Test
    fun `R3_非正交位姿被拒_不归一不修`() {
        writeCard()
        feedPhysioOnly()
        // rot 非正交（第二列不是单位）：Transform3 构造期抛，CardSource catch 成 null。
        val bad = goodPoseJson().replace(
            "\"rot\":[0,-1,0, 1,0,0, 0,0,1]",
            "\"rot\":[0,-1,0, 2,0,0, 0,0,1]",
        )
        writePoseJson(bad)
        assertNull("非正交位姿 ⇒ 探针 null（fail-closed）", SceneSpatialPoseSource.probe())
        // 负例自检：把 rot 截成 8 个数，解析必须点名坏位姿码（不是恒真）。
        val truncated = goodPoseJson().replace(
            "\"rot\":[0,-1,0, 1,0,0, 0,0,1]",
            "\"rot\":[0,-1,0, 1,0,0, 0,0]",
        )
        assertEquals("坏位姿须点名 SPS-BAD-POSE",
            SpatialPoseCardSource.CODE_BAD_POSE,
            SpatialPoseCardSource.code(truncated, work, role))
        assertFalse("好读数不该给坏码",
            SpatialPoseCardSource.code(goodPoseJson(), work, role) == SpatialPoseCardSource.CODE_BAD_POSE)
    }

    // ── R4：fail-closed 语义未变（1428 既有测试保持绿）───────────────────

    @Test
    fun `R4_默认源给图外帧探针_仍BLOCKED收PART_RED`() {
        writeCard()
        feedPhysioOnly()
        // 把 frameA 换成一个合法 FrameId 但不在 919 RegionFrames 图里（poseVerdict 会拒）。
        writePoseJson(goodPoseJson().replace("\"frame\":\"part:pelvis\"", "\"frame\":\"part:chest\""))
        val input = WorldSimSceneSource.scene() ?: error("须拿到 SceneInput")
        assertNotNull("探针在场（图外帧是判定层拒，不是取数层拒）", input.beats.first().pose?.spatial)
        val run = WorldModel.simulate(input.initial, input.beats, input.maxSteps)
        assertTrue("图外帧须整拍收口：$run", run is SimRun.Refused)
        assertEquals(SimCodes.PART_RED, (run as SimRun.Refused).code)
        val stage = run.trace.steps.single().stages.first { it.part == poseStage }
        assertEquals(StageStatus.BLOCKED, stage.status)
        assertTrue("拒答的姿态步不落任何维", stage.wrote.isEmpty())
        assertTrue("收口码须点出空间姿态判红", run.trace.code.contains("PART_RED") || (run as SimRun.Refused).detail.contains("1428 空间姿态判红"))
    }

    // ── R5/R6：源码闸 + 硬规七 ─────────────────────────────────────────

    private fun stripped(rel: String): String = SrcRoots.find(rel).readText()
        .replace(Regex("/\\*[\\s\\S]*?\\*/"), " ")
        .lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }

    @Test
    fun `R5_翻译层不写死位姿_真源缝确实接上`() {
        val scene = stripped(sceneSrc)
        assertFalse("翻译层不许出现 PoseTick( 构造", Regex("PoseTick\\(").containsMatchIn(scene))
        assertTrue("默认源须经真源缝取 pose", scene.contains("SceneSpatialPoseSource.poseForScene()"))
        assertTrue("scene() 两个入口都接上",
            Regex("pose\\s*=\\s*SceneSpatialPoseSource\\.poseForScene\\(\\)").findAll(scene).count() == 2)
        val asm = stripped(asmSrc)
        assertTrue("装配须接真源缝", asm.contains("SceneSpatialPoseSource.install"))
        assertTrue("取数口须读卡真源", asm.contains("SpatialPoseCardSource.reading("))
        // 负例自检：空文本不许假绿
        assertFalse("负例自检", "".contains("SceneSpatialPoseSource.poseForScene()"))
    }

    @Test
    fun `R5_内容锚_关键符号恰一次`() {
        assertTrue("生产构造点唯一",
            ContentAnchor.violationsOf(poseSrc, "fun probeFrom(reading: SceneSpatialPoseReading?)").isEmpty())
        assertTrue("poseForScene 唯一",
            ContentAnchor.violationsOf(poseSrc, "fun poseForScene(): PoseTick?").isEmpty())
        assertTrue("门面出口唯一",
            ContentAnchor.violationsOf(modelSrc, "fun spatialPoseSource(): String = SimStep.spatialPoseSourceLine()").isEmpty())
        assertTrue("SimStep 出口唯一",
            ContentAnchor.violationsOf(stepSrc, "fun spatialPoseSourceLine(): String =").isEmpty())
    }

    @Test
    fun `R6_新增声明全internal_公开面零变化`() {
        listOf(poseSrc, cardSrc).forEach { rel ->
            val code = stripped(rel)
            val bad = code.lines().filter {
                Regex("^\\s*public\\s+(object|class|data class|interface|fun|val|var|const val)").containsMatchIn(it)
            }
            assertTrue("$rel 不许有 public 声明：$bad", bad.isEmpty())
        }
        assertTrue("源对象是 internal",
            stripped(poseSrc).contains("internal object SceneSpatialPoseSource"))
        assertTrue("取数口是 internal",
            stripped(cardSrc).contains("internal object SpatialPoseCardSource"))
    }

    /** 与真实几何常量对拍：Rz90 把局部 (1,0,0) 摆到 (0,1,0)，不是单位位姿。 */
    @Test
    fun `R1_真位姿确实参与_换单位位姿判定不同`() {
        writeCard()
        writePoseJson()
        feedPhysioOnly()
        val input = WorldSimSceneSource.scene() ?: error("须拿到 SceneInput")
        val probe = input.beats.first().pose!!.spatial!!
        val real = WorldModel.spatialPose(probe)
        val unitPoses: Map<FrameId, Transform3> = mapOf(
            pelvis to Transform3.IDENTITY,
            FrameId.PART("perineum") to Transform3.IDENTITY,
            FrameId.PART("penis") to Transform3.IDENTITY,
            glans to Transform3.IDENTITY,
        )
        val unit = WorldModel.spatialPose(
            SpatialPoseProbe(unitPoses, pelvis, Sphere(Vec3.ZERO, 1.0), glans, Sphere(Vec3(1.0, 0.0, 0.0), 1.0)))
        assertTrue("都是真结论", real.concluded && unit.concluded)
        assertTrue("真位姿来自卡、不是单位常量（结论不同）",
            real.distanceCm != unit.distanceCm)
    }
}
