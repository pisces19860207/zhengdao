// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百六十八批 · 默认场景真实输入扩展判据（R1 四字段生产给源 / R2 默认 scene()→1419 完整链 /
// R3 缺→null/absent 不造 / R4 1452 pose 不回归 / R5 源码锚＋硬规七＋门面可读＋SimStep 可达）。
package com.example.zhengdao.baopu.state.worldmodel

import com.example.zhengdao.ContentAnchor
import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.BaopuRuntime
import com.example.zhengdao.baopu.calibration.CalibrationAssembly
import com.example.zhengdao.baopu.calibration.PhysioCardSource
import com.example.zhengdao.baopu.calibration.SceneInputCardSource
import com.example.zhengdao.baopu.calibration.SceneInputFreshness
import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.ejaculation.ArousalGrade
import com.example.zhengdao.baopu.state.ejaculation.EjaculationChecks
import com.example.zhengdao.baopu.state.simulate.EjaculationSource
import com.example.zhengdao.baopu.state.ejaculation.EmissionGrade
import com.example.zhengdao.baopu.state.ejaculation.ExpulsionGrade
import com.example.zhengdao.baopu.state.ejaculation.PlateauGrade
import com.example.zhengdao.baopu.state.ejaculation.RecoveryGrade
import com.example.zhengdao.baopu.state.prostate.ExpulsionKind
import com.example.zhengdao.baopu.state.prostate.ProstateSensation
import com.example.zhengdao.baopu.state.prostate.TriggerClass
import com.example.zhengdao.baopu.state.simulate.PenileState
import com.example.zhengdao.baopu.state.simulate.SimRun
import com.example.zhengdao.baopu.state.simulate.StageStatus
import com.example.zhengdao.baopu.state.simulate.StimulusCarrier
import com.example.zhengdao.baopu.state.workscope.WorkScopePaths
import com.example.zhengdao.baopu.worldmodel.DefaultSceneInputs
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

internal class DefaultSceneRealInputsTest {

    private val work = "测试作品"
    private val role = "男主甲"
    private val penileStage = "810/926/731/734/1009 阴茎状态"
    private lateinit var ws: File
    private lateinit var ledger: File

    private val sceneSrc = "app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldSimSceneSource.kt"
    private val inputsSrc = "app/src/main/java/com/example/zhengdao/baopu/worldmodel/DefaultSceneInputs.kt"
    private val cardSrc = "app/src/main/java/com/example/zhengdao/baopu/calibration/SceneInputCardSource.kt"
    private val asmSrc = "app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationAssembly.kt"
    private val stepSrc = "app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt"
    private val modelSrc = "app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt"

    @Before
    fun setUp() {
        // 1480：夹具 asOf=2026-12-23 的有效期基准日（pin 时钟，避免墙钟漂移）。
        SceneInputFreshness.installClock { LocalDate.of(2026, 12, 23) }
        CalibrationAssembly.resetForTest()
        BaopuRuntime.currentRoleId = null
        DefaultSceneInputs.detach()
        ws = File(System.getProperty("java.io.tmpdir"), "zd1468-${UUID.randomUUID()}")
        ws.mkdirs()
        ledger = File(ws, "ledger.jsonl")
        CalibrationAssembly.wire({ ws }, { ledger }, { work }, { role })
        writeCard()
        val facts = File(ws, "docs/facts")
        facts.mkdirs()
        val zones = listOf(File("docs/facts/anatomy-zones.json"), File("../docs/facts/anatomy-zones.json"))
            .firstOrNull { it.isFile } ?: error("找不到 669 词表 docs/facts/anatomy-zones.json")
        zones.copyTo(File(facts, "anatomy-zones.json"))
        writePhysio()
        writeInputs()
    }

    @After
    fun tearDown() {
        SceneInputFreshness.resetClock()
        CalibrationAssembly.resetForTest()
        BaopuRuntime.currentRoleId = null
        DefaultSceneInputs.detach()
        ws.deleteRecursively()
    }

    private fun roleDir(): File = File(ws, WorkScopePaths.roleDir(work, role))

    private fun writeCard() {
        roleDir().mkdirs()
        File(roleDir(), CardSheetTemplate.CARD_NAME).writeText(CardSheetTemplate.emptyCardJson(work, role))
    }

    /** 1369《生理读数.json》：activity=2、emotion=3 ⇒ 1440 driveTierOf = 3（SUSTAINED）。 */
    private fun writePhysio(text: String = """
        {"work":"$work","roleId":"$role",
         "ambientTemp":1,"humidity":1,"activity":2,
         "duration":1,"emotion":3,"individual":1,
         "source":"1468夹具·作者设定","asOf":"2026-12-23"}
    """.trimIndent()) {
        roleDir().mkdirs()
        File(roleDir(), PhysioCardSource.READING_NAME).writeText(text, Charsets.UTF_8)
    }

    /** 《场景输入.json》：人写 810/731 状态＋735 前列腺通道输入。 */
    private fun writeInputs(text: String = """
        {"work":"$work","roleId":"$role",
         "penile":{"state":"ERECT","zone":{"zoneId":"shaft","radius":3}},
         "prostate":{"sensation":"DEEP_PRESS","trigger":"EXTERNAL",
                     "kind":"EMISSION","emissionCondition":"有节律，搏动由强到弱"},
         "source":"1468夹具·作者设定","asOf":"2026-12-23"}
    """.trimIndent()) {
        roleDir().mkdirs()
        File(roleDir(), SceneInputCardSource.READING_NAME).writeText(text, Charsets.UTF_8)
    }

    private fun doneOf(run: SimRun): SimRun.Done {
        require(run is SimRun.Done) { "期望走完，得：$run" }
        return run
    }

    // ── R1：四字段生产给源（全部经默认 scene() 真源缝）────────────────────────

    @Test
    fun `R1_默认scene四字段全从真源来_两入口一致`() {
        val input = requireNotNull(WorldSimSceneSource.scene()) { "真源齐必须产出默认场景" }
        assertEquals(1, input.beats.size)
        val beat = input.beats.single()

        val penile = requireNotNull(beat.penile) { "penile 必须来自《场景输入.json》" }
        assertEquals(PenileState.ERECT, penile.state)
        assertEquals(3, penile.zone!!.shape.radius)

        val stimulus = requireNotNull(beat.stimulusReading) { "stimulusReading 必须来自 1369/1440 真源" }
        assertEquals(3, stimulus.level)
        assertEquals(StimulusCarrier.SCENE, stimulus.carrier)
        assertTrue("依据须带出处 source/asOf", stimulus.basis.contains("1468夹具·作者设定") &&
            stimulus.basis.contains("2026-12-23"))

        val drive = requireNotNull(beat.sexualDrive) { "sexualDrive 必须经 1436 现生产" }
        assertEquals("1440 刺激档 3 → 868 SUSTAINED", "持续强化", drive.tier.label)

        val surface = requireNotNull(beat.surface)
        assertNotNull("1369 六维生理照旧在场", surface.physiology)
        val prostate = requireNotNull(surface.prostate) { "surface.prostate 必须来自《场景输入.json》" }
        assertEquals(ProstateSensation.DEEP_PRESS, prostate.sensation)
        assertEquals(TriggerClass.EXTERNAL, prostate.trigger)
        assertEquals(ExpulsionKind.EMISSION, prostate.kind)

        val fromSnapshot = requireNotNull(WorldSimSceneSource.sceneFrom(input.initial))
        assertEquals("sceneFrom 与 scene 同一真源一拍", beat, fromSnapshot.beats.single())
    }

    // ── R2：默认 scene() → SimStep ⑤ 段 1419 EjaculationReading 真触发 ─────────

    @Test
    fun `R2_默认scene一拍真进SimStep第五段_1419EjaculationReading真触发`() {
        val input = requireNotNull(WorldSimSceneSource.scene())
        val beat = input.beats.single()
        val reading = requireNotNull(EjaculationSource.readingFrom(beat)) { "1419 链必须真触发" }
        assertEquals(ArousalGrade.HIGH, reading.arousal)
        assertEquals(PlateauGrade.of(3), reading.plateau)
        assertEquals(EmissionGrade.COMPLETE, reading.emission)
        assertEquals(ExpulsionGrade.JET, reading.expulsion)
        assertEquals(RecoveryGrade.NONE, reading.recovery)
        assertTrue("1419 自判据全绿：${reading.line()}", EjaculationChecks.green(reading))
        assertEquals("门面读到同一读数", reading, WorldModel.ejaculationReadingFrom(beat))

        val done = doneOf(WorldModel.simulate(input.initial, input.beats))
        val step = done.trace.steps.single()
        val stage = step.stages.first { it.part == penileStage }
        assertEquals("⑤ 段真跑", StageStatus.RAN, stage.status)
        assertTrue("1419 链读数真进 ⑤ 段 note：${stage.note}", stage.note.contains("射精链(1419)｜"))
        assertTrue("1436/1426 血流机制也真进 note", stage.note.contains("血流机制(1378)｜"))
        assertTrue("731 充血现值真进 ⑤ 段读", stage.read.contains("turgor=3"))
        assertTrue("735 前列腺通道真进 ⑥ 段读", step.stages.any { it.read.contains("735=前列腺·感觉") })
        assertTrue("硬度未给不脑补 EHS", stage.note.contains("硬度=未给"))

        val line = WorldModel.defaultSceneInputs()
        assertEquals("门面可读＋SimStep 可达", line, com.example.zhengdao.baopu.state.simulate.SimStep.defaultSceneInputsLine())
        assertTrue("门面行四字段全在场", line.contains("penile=在场") &&
            line.contains("sexualDrive=在场") &&
            line.contains("stimulusReading=在场") &&
            line.contains("prostate=在场"))
    }

    // ── R3：缺→null/absent 不造 ─────────────────────────────────────────────

    @Test
    fun `R3_缺场景输入卡_penile与prostate缺席_不造档`() {
        assertTrue(File(roleDir(), SceneInputCardSource.READING_NAME).delete())
        val input = requireNotNull(WorldSimSceneSource.scene())
        val beat = input.beats.single()
        assertNull("不造疲软/勃起默认态", beat.penile)
        assertNull("不造 735 默认触发", beat.surface!!.prostate)
        assertNotNull("stimulusReading 独立于卡，照旧在场", beat.stimulusReading)
        assertNotNull("sexualDrive 照旧在场", beat.sexualDrive)
        assertNull("1419 链缺读数 ⇒ null", EjaculationSource.readingFrom(beat))

        val step = doneOf(WorldModel.simulate(input.initial, input.beats)).trace.steps.single()
        val penile = step.stages.first { it.part == penileStage }
        assertTrue("⑤ 段如实说没给阴茎状态，血流机制照旧", penile.read.contains("本拍没给阴茎状态") &&
            penile.read.contains("血流机制(1378)｜"))
        assertFalse("⑥ 段不记 735", step.stages.any { it.read.contains("735=") })
        assertFalse("note 不入 1419", step.stages.any { it.note.contains("射精链(1419)｜") })
        val line = WorldModel.defaultSceneInputs()
        assertTrue("门面报 penile/prostate 缺席", line.contains("penile=absent") &&
            line.contains("prostate=absent"))
    }

    @Test
    fun `R3_缺生理读数_默认源整条null_不造合成基线`() {
        assertTrue(File(roleDir(), PhysioCardSource.READING_NAME).delete())
        assertNull("scene() 无真源 ⇒ null", WorldSimSceneSource.scene())
        assertNull("sceneFrom() 同样 null", WorldSimSceneSource.sceneFrom(com.example.zhengdao.baopu.state.simulate.SceneState.start()))
        val line = WorldModel.defaultSceneInputs()
        assertTrue("门面报 stimulusReading/sexualDrive 缺席", line.contains("stimulusReading=absent") &&
            line.contains("sexualDrive=absent"))
    }

    @Test
    fun `R3_坏档各字段独立缺席_不连坐`() {
        writeInputs("""
            {"work":"$work","roleId":"$role",
             "penile":{"state":"ERECT","zone":{"zoneId":"shaft","radius":9}},
             "prostate":{"sensation":"DEEP_PRESS","trigger":"EXTERNAL"},
             "source":"1468夹具·作者设定","asOf":"2026-12-23"}
        """.trimIndent())
        val badPenile = requireNotNull(WorldSimSceneSource.scene()).beats.single()
        assertNull("半径越界 ⇒ penile null", badPenile.penile)
        assertNotNull("prostate 独立在场", badPenile.surface!!.prostate)
        assertNull("1419 仍不产读数", EjaculationSource.readingFrom(badPenile))

        writeInputs("""
            {"work":"$work","roleId":"$role",
             "penile":{"state":"ERECT","zone":{"zoneId":"shaft","radius":3}},
             "prostate":{"sensation":"BAD","trigger":"EXTERNAL"},
             "source":"1468夹具·作者设定","asOf":"2026-12-23"}
        """.trimIndent())
        val badProstate = requireNotNull(WorldSimSceneSource.scene()).beats.single()
        assertNotNull("penile 独立在场", badProstate.penile)
        assertNull("坏枚举 ⇒ prostate null", badProstate.surface!!.prostate)
        assertNull("1419 仍不产读数", EjaculationSource.readingFrom(badProstate))
    }

    // ── R4：1452 pose 不回归（本基线 09d1873f6 未合 1452，且本单不造位姿）────

    @Test
    fun `R4_本单不造位姿_1452未合基线pose仍缺席`() {
        val beat = requireNotNull(WorldSimSceneSource.scene()).beats.single()
        assertNull("1452 未合入 main 09d1873f6，默认场景不造 pose", beat.pose)
        val code = listOf(sceneSrc, inputsSrc).joinToString("\n") { rel ->
            SrcRoots.find(rel).readText().lines().joinToString("\n") { it.substringBefore("//") }
        }
        assertFalse("本单不得自造 PoseTick", "PoseTick(" in code)
        assertFalse("本单不得自造 SpatialPoseProbe", "SpatialPoseProbe(" in code)
    }

    // ── R5：源码锚（ContentAnchor）＋硬规七 ＋ 负例自检 ─────────────────────────

    @Test
    fun `R5_内容锚_关键生产符号恰一次`() {
        val anchors = listOf(
            sceneSrc to "internal fun truePhysio()",
            inputsSrc to "fun beatOf(physio: PhysioScene): SimBeat",
            inputsSrc to "SexualDriveSource.driveFrom(stimulus)",
            inputsSrc to "BrainFeedSource.driveTierOf(physio)",
            cardSrc to "const val READING_NAME: String = \"场景输入.json\"",
            asmSrc to "DefaultSceneInputs.install { sceneInputReading() }",
            asmSrc to "DefaultSceneInputs.detach()",
            stepSrc to "fun defaultSceneInputsLine(): String",
            modelSrc to "fun defaultSceneInputs(): String",
        )
        anchors.forEach { (rel, anchor) ->
            assertEquals("锚 $rel｜$anchor", emptyList<String>(), ContentAnchor.violationsOf(rel, anchor))
        }
        assertEquals("scene() 与 sceneFrom() 两入口都走同一生产构造点", 2,
            SrcRoots.find(sceneSrc).readText().split("DefaultSceneInputs.beatOf(physio)").size - 1)
    }

    @Test
    fun `R1_1480_有效读数行可追source_asOf与有效期`() {
        val line = WorldModel.defaultSceneInputs()
        assertTrue("行须带 source：$line", line.contains("｜source=1468夹具·作者设定"))
        assertTrue("行须带 asOf：$line", line.contains("｜asOf=2026-12-23"))
        assertTrue("行须带有效期结论：$line", line.contains("｜valid=fresh"))
        assertTrue("有效路径四字段照旧在场", line.contains("penile=在场") && line.contains("prostate=在场"))
    }

    @Test
    fun `R3_1480_过期场景输入卡_penile与prostate缺席不造档`() {
        val stale = """
            {"work":"$work","roleId":"$role",
             "penile":{"state":"ERECT","zone":{"zoneId":"shaft","radius":3}},
             "prostate":{"sensation":"DEEP_PRESS","trigger":"EXTERNAL"},
             "source":"1468夹具·作者设定","asOf":"2026-01-01"}
        """.trimIndent()
        assertEquals(SceneInputCardSource.CODE_EXPIRED_ASOF,
            SceneInputCardSource.code(stale, work, role))
        writeInputs(stale)
        val input = requireNotNull(WorldSimSceneSource.scene()) { "生理真源仍在，须拿到场景输入" }
        val beat = input.beats.single()
        assertNull("过期卡不得给 penile", beat.penile)
        assertNull("过期卡不得给 prostate", beat.surface!!.prostate)
        val line = WorldModel.defaultSceneInputs()
        assertTrue("门面报 penile/prostate 缺席：$line",
            line.contains("penile=absent") && line.contains("prostate=absent"))
    }

    @Test
    fun `R3_1480_过期读数旁路_下游usable同口径拒且行标expired`() {
        val freshJson = """
            {"work":"$work","roleId":"$role",
             "penile":{"state":"ERECT","zone":{"zoneId":"shaft","radius":3}},
             "prostate":{"sensation":"DEEP_PRESS","trigger":"EXTERNAL"},
             "source":"1468夹具·作者设定","asOf":"2026-12-23"}
        """.trimIndent()
        val inMemory = requireNotNull(SceneInputCardSource.parse(freshJson, work, role))
        assertTrue("基准日读数可用", inMemory.usable)
        DefaultSceneInputs.install { inMemory }
        // 时钟前进 40 天：provider 仍回同一对象，但 usable 当场转 false，下游不得当当前。
        SceneInputFreshness.installClock { LocalDate.of(2027, 2, 1) }
        assertFalse("过期后 usable 必须 false", inMemory.usable)
        // 1369 生理读数另写一份当天有效（asOf=2027-02-01），把「只剩过期场景输入卡」单独隔离出来：
        // 否则 1369 自身也过期，scene() 会先回 null（WorldSimSceneSource.truePhysio）。
        writePhysio(text = """
            {"work":"$work","roleId":"$role",
             "ambientTemp":1,"humidity":1,"activity":2,
             "duration":1,"emotion":3,"individual":1,
             "source":"1468夹具·作者设定","asOf":"2027-02-01"}
        """.trimIndent())
        val input = requireNotNull(WorldSimSceneSource.scene()) { "生理真源仍在，须拿到场景输入" }
        val beat = input.beats.single()
        assertNull("过期读数不得进 penile", beat.penile)
        assertNull("过期读数不得进 prostate", beat.surface!!.prostate)
        val line = WorldModel.defaultSceneInputs()
        assertTrue("行须可追 source：$line", line.contains("source=1468夹具·作者设定"))
        assertTrue("行须可追 asOf：$line", line.contains("asOf=2026-12-23"))
        assertTrue("行须标 valid=expired：$line", line.contains("｜valid=expired"))
        assertTrue("字段须如实缺席：$line",
            line.contains("penile=absent") && line.contains("prostate=absent"))
    }

    @Test
    fun `R5_硬规七_新生产文件顶层声明全internal`() {
        val topDecl = Regex("^(?:internal )?(?:data |sealed |enum )?(?:class|object|interface|typealias|const val|val|fun) ")
        listOf(sceneSrc, inputsSrc, cardSrc).forEach { rel ->
            val lines = SrcRoots.find(rel).readText().lines()
            lines.filter { topDecl.containsMatchIn(it) && !it.startsWith("internal ") }.forEach {
                assertTrue("$rel 顶层声明须 internal：$it", false)
            }
        }
        assertNotNull("源码锚负例自检：缺片段须红",
            ContentAnchor.violations("val x = 1", "NO-SUCH-ANCHOR-1468").firstOrNull())
        assertFalse("源码锚负例自检：重复片段须红",
            ContentAnchor.violations("a=beatOf()\na=beatOf()", "beatOf()").isEmpty())
    }
}
