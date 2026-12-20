// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百三十六批 · 868 SexualDrive 生产给源的判据测试：
//   R1 生产构造点在 main（SexualDriveSource.kt）—— 不只是测试里构造；四档一一对应；
//   R2 真实链走通：上游刺激强度档 → 给源 → 868 SexualDrive → 1426 通路 → 1378 机制 → ⑤ 段，
//      经 WorldModel 门面可读 ＋ SimStep ⑤ 段可达；1426 显式口优先、1432 不混；
//   R3 缺读数 absent（null / 无机制读数），不造默认档；显式「无直接刺激」与「没给」分开；
//   R4 不改 868 语义（档定义/档数/顺序逐字在）、不改 1426 通路（两行原样）；
//   R5 硬规七（新文件顶层声明全 internal）＋ 水位/预算另见门禁读数。
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.science.bio.circulation.ArterialInflowTier
import com.example.zhengdao.baopu.science.bio.circulation.ErectHemodynamics
import com.example.zhengdao.baopu.science.bio.circulation.HemodynamicInput
import com.example.zhengdao.baopu.state.erect.SexualDrive
import com.example.zhengdao.baopu.state.erect.StimulusTier
import com.example.zhengdao.baopu.worldmodel.WorldModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class SexualDriveSourceTest {

    private val mainRoot = "app/src/main/java/com/example/zhengdao/baopu/"
    private val sourceFile = mainRoot + "state/simulate/SexualDriveSource.kt"
    private val simStepFile = mainRoot + "state/simulate/SimStep.kt"
    private val worldModelFile = mainRoot + "worldmodel/WorldModel.kt"
    private val gradesFile = mainRoot + "state/erect/DynamicsGrades.kt"
    private val driveFile = mainRoot + "state/erect/DynamicsReading.kt"
    private val hemoSourceFile = mainRoot + "state/simulate/HemodynamicSource.kt"
    private val penileStage = "810/926/731/734/1009 阴茎状态"

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun codeOf(text: String): String {
        val noBlock = text.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), " ")
        return noBlock.lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }
    }

    private fun reading(level: Int, carrier: StimulusCarrier = StimulusCarrier.EVENT): StimulusReading =
        StimulusReading(level, "判据夹具：档 $level 来自 " + carrier.label, carrier)

    /** 四档一一对应（独立期望，不抄实现里的 of）。 */
    private val mapping: List<Pair<Int, StimulusTier>> = listOf(
        0 to StimulusTier.NONE,
        1 to StimulusTier.LIGHT,
        2 to StimulusTier.CLEAR,
        3 to StimulusTier.SUSTAINED,
    )

    /** 1378 既有四档读数（外部以档名钉死，与 1426 报告逐字一致）。 */
    private val expectedLines: Map<Int, String> = mapOf(
        0 to "流入=静息｜回流受阻=无受阻｜内压=低｜硬度=疲软",
        1 to "流入=略增｜回流受阻=轻度受阻｜内压=中｜硬度=稍硬",
        2 to "流入=明显增｜回流受阻=中度受阻｜内压=高｜硬度=可插入",
        3 to "流入=显著增｜回流受阻=重度受阻｜内压=充盈｜硬度=坚挺",
    )

    // ── R1 生产构造点（file:行）────────────────────────────────────

    @Test
    fun `R1_生产构造点在main的SexualDriveSource_不是只在测试里`() {
        val src = codeOf(source(sourceFile))
        assertTrue("给源必须声明可空的输入口", src.contains("fun driveFrom(reading: StimulusReading?): SexualDrive?"))
        assertTrue("给源必须逐字构造 SexualDrive", src.contains("SexualDrive(tierOf(it.level), it.basis)"))

        val step = codeOf(source(simStepFile))
        assertTrue("SimStep ⑤ 段必须真调给源", step.contains("SexualDriveSource.driveFrom(beat.stimulusReading)"))
        assertTrue("SimStep 须有 SexualDrive 本体只读出口", step.contains("fun sexualDriveFrom(reading: StimulusReading?): SexualDrive?"))
        assertTrue("SimStep 须有机制读数只读出口", step.contains("fun sexualDriveReadingFrom(reading: StimulusReading?): HemodynamicReading?"))

        val wm = codeOf(source(worldModelFile))
        assertTrue("门面须只转发 SimStep", wm.contains("fun sexualDriveFrom(reading: StimulusReading?): SexualDrive? = SimStep.sexualDriveFrom(reading)"))
        val wmRaw = source(worldModelFile)
        assertTrue("门面登记须写 file:行", wmRaw.contains("state/simulate/SimStep.kt:sexualDriveFrom"))
        assertTrue("门面登记须写到生产构造点", wmRaw.contains("state/simulate/SexualDriveSource.kt:driveFrom"))
    }

    @Test
    fun `R1_四档一一对应_不越档不夹取`() {
        assertEquals(4, mapping.size)
        assertEquals(
            "四档映射必须逐档对上",
            mapping.map { it.second },
            mapping.map { SexualDriveSource.tierOf(it.first) },
        )
        assertEquals("四个输入档必须映成四个不同输出档", 4, mapping.map { it.second }.toSet().size)
        mapping.forEach { (level, tier) ->
            val drive = SexualDriveSource.driveFrom(reading(level))
            assertNotNull("给了读数就必须造出驱动：$level", drive)
            assertEquals(tier, drive!!.tier)
            assertEquals("依据原样交给 868", reading(level).basis, drive.basis)
        }
    }

    @Test
    fun `R1_三类上游载体齐全且标签互不相同`() {
        assertEquals(3, StimulusCarrier.entries.size)
        assertEquals(3, StimulusCarrier.ALL.toSet().size)
        assertEquals(listOf("场景", "刺激事件", "人物卡"), StimulusCarrier.ALL)
        // 载体只作溯源标签，不参与映射：同一档序换载体，映射结果不变。
        val byCarrier = StimulusCarrier.entries.map { SexualDriveSource.driveFrom(reading(2, it))!!.tier }
        assertEquals(1, byCarrier.toSet().size)
        assertTrue(byCarrier.all { it == StimulusTier.CLEAR })
    }

    // ── R2 真实链走通 ───────────────────────────────────────────────

    @Test
    fun `R2_真实链_门面可读_输出档与1378机制逐字一致`() {
        mapping.forEach { (level, tier) ->
            val drive = WorldModel.sexualDriveFrom(reading(level))
            assertNotNull("给了读数门面必须有驱动：$level", drive)
            assertEquals(tier, drive!!.tier)

            val fromFacade = WorldModel.sexualDriveHemodynamicsFrom(reading(level))
            assertNotNull("给了读数门面必须有读数：$level", fromFacade)
            // 独立期望：档序 level 直落 1378 四档（不抄实现）
            val inflow = when (level) {
                0 -> ArterialInflowTier.BASAL
                1 -> ArterialInflowTier.SLIGHT
                2 -> ArterialInflowTier.CLEAR
                else -> ArterialInflowTier.STRONG
            }
            val direct = ErectHemodynamics.evaluate(HemodynamicInput(inflow))
            assertEquals("给源读数必须等于直调 1378 机制", direct, fromFacade)
            assertEquals(expectedLines.getValue(level), fromFacade!!.line())
        }
    }

    @Test
    fun `R2_真实链_门面给源与1426通路同一读数`() {
        mapping.forEach { (level, _) ->
            val drive = WorldModel.sexualDriveFrom(reading(level))!!
            // 1436 产出的 SexualDrive 交给 1426 的门面，读数须与 1436 自己的给源门面一致。
            assertEquals(
                "1436→1426 串联与 1436 直给同一读数",
                WorldModel.hemodynamicsFrom(drive),
                WorldModel.sexualDriveHemodynamicsFrom(reading(level)),
            )
        }
    }

    @Test
    fun `R2_真实链_SimStep第5段trace带机制档`() {
        val done = WorldModel.simulate(
            SceneState.start(),
            listOf(SimBeat(stimulusReading = reading(2))),
        ) as SimRun.Done
        val stage = done.trace.steps.single().stages.first { it.part == penileStage }
        assertTrue("⑤ 段须带 1436 给源的机制读数", stage.read.contains("血流机制(1378)"))
        assertTrue("档序 2 → 明显增", stage.read.contains(expectedLines.getValue(2)))
    }

    @Test
    fun `R2_显式sexualDrive与hemodynamics优先_给源分支不顶掉`() {
        // 显式 hemodynamics 优先（1426 原样）
        val withHemo = WorldModel.simulate(
            SceneState.start(),
            listOf(SimBeat(
                hemodynamics = HemodynamicInput(ArterialInflowTier.BASAL),
                sexualDrive = SexualDrive(StimulusTier.SUSTAINED, "夹具"),
                stimulusReading = reading(3),
            )),
        ) as SimRun.Done
        val s1 = withHemo.trace.steps.single().stages.first { it.part == penileStage }
        assertTrue(s1.read.contains("流入=静息"))
        assertFalse("显式 hemodynamics 已给，不得用给源档", s1.read.contains("流入=显著增"))

        // 显式 sexualDrive 优先于 stimulusReading（1426 两行不动）
        val withDrive = WorldModel.simulate(
            SceneState.start(),
            listOf(SimBeat(
                sexualDrive = SexualDrive(StimulusTier.LIGHT, "夹具"),
                stimulusReading = reading(3),
            )),
        ) as SimRun.Done
        val s2 = withDrive.trace.steps.single().stages.first { it.part == penileStage }
        assertTrue(s2.read.contains("流入=略增"))
        assertFalse("显式 SexualDrive 优先，给源分支不得顶掉", s2.read.contains("流入=显著增"))
    }

    @Test
    fun `R2_与1432运动给源分开_本单不认运动强度`() {
        // 本单只接「性刺激」一条通道，输入口是 StimulusReading；不存在任何运动/劳动入参。
        val src = codeOf(source(sourceFile))
        assertFalse("本单不得含运动/劳动驱动入参", Regex("(exertion|locomotion|labor|workout|运动强度|劳动)").containsMatchIn(src))
    }

    // ── R3 缺输入 absent，不造默认档 ─────────────────────────────────

    @Test
    fun `R3_缺读数absent_不造默认档`() {
        assertNull("driveFrom(null) 必须 absent", SexualDriveSource.driveFrom(null))
        assertNull("门面给源口缺读数必须 absent", WorldModel.sexualDriveFrom(null))
        assertNull("门面给源读数口缺读数必须 absent", WorldModel.sexualDriveHemodynamicsFrom(null))
        assertNull("引擎只读出口缺读数必须 absent", SimStep.sexualDriveFrom(null))
        assertNull("引擎读数出口缺读数必须 absent", SimStep.sexualDriveReadingFrom(null))

        val done = WorldModel.simulate(SceneState.start(), listOf(SimBeat())) as SimRun.Done
        val bare = done.trace.steps.single().stages.first { it.part == penileStage }
        assertEquals(StageStatus.SKIPPED, bare.status)
        assertFalse("缺读数不得出现机制读数", (bare.read + bare.note).contains("血流机制(1378)"))

        val withPenile = WorldModel.simulate(
            SceneState.start(),
            listOf(SimBeat(penile = SimScenarios.penileTick())),
        ) as SimRun.Done
        val stage = withPenile.trace.steps.single().stages.first { it.part == penileStage }
        assertFalse("没给读数就没机制读数（不拿静息顶）", (stage.read + stage.note).contains("血流机制(1378)"))
        assertFalse("不得造默认流入档", (stage.read + stage.note).contains("流入="))
    }

    @Test
    fun `R3_给源源码不得拿默认档顶缺读数`() {
        val src = codeOf(source(sourceFile))
        assertTrue("缺读数必须原样回 null", src.contains("reading?.let { SexualDrive(tierOf(it.level), it.basis) }"))
        assertTrue("不得用默认档兜底", defaultFallbackOf(src).isEmpty())
        val bad = "fun driveFrom(reading: StimulusReading?): SexualDrive? =" +
            " reading?.let { SexualDrive(tierOf(it.level), it.basis) } ?: SexualDrive(StimulusTier.NONE, \"default\")"
        assertTrue("负例自检：默认档兜底必须被咬住", defaultFallbackOf(bad).isNotEmpty())
    }

    @Test
    fun `R3_显式无直接刺激是真实一档_与没给读数分开`() {
        val none = WorldModel.sexualDriveHemodynamicsFrom(reading(0))
        assertNotNull("显式给了 NONE 档就要照常出读数", none)
        assertEquals("流入=静息｜回流受阻=无受阻｜内压=低｜硬度=疲软", none!!.line())
        assertNull("没给读数是 absent，不是静息", WorldModel.sexualDriveHemodynamicsFrom(null))

        // 缺依据/越界档在构造期 fail-closed，不进生产链。
        assertFalse("依据空必须构造失败", runCatching { StimulusReading(2, "", StimulusCarrier.SCENE) }.isSuccess)
        assertFalse("档序越界必须构造失败", runCatching { StimulusReading(4, "夹具", StimulusCarrier.SCENE) }.isSuccess)
        assertFalse("档序负数必须构造失败", runCatching { StimulusReading(-1, "夹具", StimulusCarrier.SCENE) }.isSuccess)
    }

    /** 缺读数兜底默认档的写法（代码行）。 */
    private fun defaultFallbackOf(code: String): List<String> =
        code.lines().filter {
            it.contains("?: SexualDrive(") || it.contains("?: StimulusTier.") ||
                it.contains("?: ArterialInflowTier.")
        }

    // ── R4 不改 868 语义 / 不改 1426 通路 ───────────────────────────

    @Test
    fun `R4_868档定义逐字未改`() {
        val grades = codeOf(source(gradesFile))
        assertTrue("性刺激档仍恰好四档", grades.contains("const val COUNT = 4"))
        assertTrue("NONE 档定义原样", grades.contains("NONE(\"无直接刺激\""))
        assertTrue("LIGHT 档定义原样", grades.contains("LIGHT(\"轻度\""))
        assertTrue("CLEAR 档定义原样", grades.contains("CLEAR(\"明确\""))
        assertTrue("SUSTAINED 档定义原样", grades.contains("SUSTAINED(\"持续强化\""))

        val drive = codeOf(source(driveFile))
        assertTrue("SexualDrive 结构原样（tier + basis，无运动入参）",
            drive.contains("data class SexualDrive(val tier: StimulusTier, val basis: String)"))
        assertEquals("四档标签未改", listOf("无直接刺激", "轻度", "明确", "持续强化"),
            StimulusTier.entries.map { it.label })
    }

    @Test
    fun `R4_1426通路三档优先原样保留`() {
        val step = codeOf(source(simStepFile))
        // 1426 门禁字面串原样保留（CirculationWiring1378Test.R_W3 钉住这行）。
        assertTrue("1426 显式 hemodynamics 门禁行原样",
            step.contains("val hemo = beat.hemodynamics?.let { HEMO_PREFIX + ErectHemodynamics.evaluate(it).line() }"))
        assertTrue("⑤ 段 drive 侧收进辅助函数（守圈复杂度 15）", step.contains("?: hemoFromDrive(beat)"))
        // 两档优先语义原样：显式 sexualDrive ＞ 1436 给源。
        assertTrue("1426 显式 sexualDrive → HemodynamicSource 原样",
            step.contains("HemodynamicSource.inputFrom(beat.sexualDrive)?.let {"))
        assertTrue("1436 给源分支在 1426 档之后兜底",
            step.contains("HemodynamicSource.inputFrom(SexualDriveSource.driveFrom(beat.stimulusReading))?.let {"))

        val hemo = codeOf(source(hemoSourceFile))
        assertTrue("1426 的 HemodynamicSource.inputFrom 未被改", hemo.contains("fun inputFrom(drive: SexualDrive?): HemodynamicInput?"))
    }

    // ── R5 硬规七（新文件顶层全 internal）───────────────────────────

    @Test
    fun `R5_硬规七_新文件顶层声明全internal`() {
        val code = codeOf(source(sourceFile))
        val declaration = Regex("^(?:(?:public|private|internal) )?(?:(?:data|enum|sealed|abstract|open) )*(?:class|object|interface|fun|val|var) ")
        val lines = code.lines().filter { it.isNotEmpty() && !it[0].isWhitespace() }
            .filter { declaration.containsMatchIn(it) }
        assertTrue("至少该有一个顶层声明", lines.isNotEmpty())
        assertTrue("给源对象应在顶层", lines.any { it.startsWith("internal object SexualDriveSource") })
        assertTrue("读数类型应在顶层且 internal", lines.any { it.startsWith("internal data class StimulusReading") })
        assertTrue("载体枚举应在顶层且 internal", lines.any { it.startsWith("internal enum class StimulusCarrier") })
        lines.forEach { line -> assertTrue("顶层声明必须是 internal：$line", line.startsWith("internal ")) }
        assertFalse("不许出现公开顶层声明", lines.any { !it.startsWith("internal ") })
        val bad = "internal object Good\nobject Leak {\n    fun inner() = 1\n}"
        val badLines = bad.lines().filter { it.isNotEmpty() && !it[0].isWhitespace() }
            .filter { declaration.containsMatchIn(it) }
        assertTrue("负例自检：公开顶层声明必须被咬住", badLines.any { !it.startsWith("internal ") })
    }
}
