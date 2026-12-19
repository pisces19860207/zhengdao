// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百二十六批 · 1378 血流动力学生产给源的判据测试：
//   R1 生产构造点在 main（HemodynamicSource.kt）—— 不只是测试里构造；四档一一对应；
//   R2 真实链走通：868 性刺激驱动 → 给源 → HemodynamicInput → 1378 机制 → 输出档，
//      经 WorldModel 门面可读 ＋ SimStep ⑤ 段可达；
//   R3 缺驱动 absent（null / 无机制读数），不造默认档；显式「无直接刺激」与「没给驱动」分开；
//   R4 硬规七（新文件顶层声明全 internal）＋ 机制读数不改 810 的 EHS 判定。
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.science.bio.circulation.ArterialInflowTier
import com.example.zhengdao.baopu.science.bio.circulation.ErectHemodynamics
import com.example.zhengdao.baopu.science.bio.circulation.HemodynamicInput
import com.example.zhengdao.baopu.state.erect.HardnessTier
import com.example.zhengdao.baopu.state.erect.SexualDrive
import com.example.zhengdao.baopu.state.erect.StimulusTier
import com.example.zhengdao.baopu.worldmodel.WorldModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class HemodynamicSourceTest {

    private val mainRoot = "app/src/main/java/com/example/zhengdao/baopu/"
    private val sourceFile = mainRoot + "state/simulate/HemodynamicSource.kt"
    private val simStepFile = mainRoot + "state/simulate/SimStep.kt"
    private val worldModelFile = mainRoot + "worldmodel/WorldModel.kt"
    private val penileStage = "810/926/731/734/1009 阴茎状态"

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun codeOf(text: String): String {
        val noBlock = text.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), " ")
        return noBlock.lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }
    }

    private fun drive(tier: StimulusTier): SexualDrive = SexualDrive(tier, "判据夹具：" + tier.label)

    /** 四档一一对应（独立期望，不抄实现里的 when）。 */
    private val mapping: List<Pair<StimulusTier, ArterialInflowTier>> = listOf(
        StimulusTier.NONE to ArterialInflowTier.BASAL,
        StimulusTier.LIGHT to ArterialInflowTier.SLIGHT,
        StimulusTier.CLEAR to ArterialInflowTier.CLEAR,
        StimulusTier.SUSTAINED to ArterialInflowTier.STRONG,
    )

    /** 1378 既有四档读数（外部以档名钉死）。 */
    private val expectedLines: Map<StimulusTier, String> = mapOf(
        StimulusTier.NONE to "流入=静息｜回流受阻=无受阻｜内压=低｜硬度=疲软",
        StimulusTier.LIGHT to "流入=略增｜回流受阻=轻度受阻｜内压=中｜硬度=稍硬",
        StimulusTier.CLEAR to "流入=明显增｜回流受阻=中度受阻｜内压=高｜硬度=可插入",
        StimulusTier.SUSTAINED to "流入=显著增｜回流受阻=重度受阻｜内压=充盈｜硬度=坚挺",
    )

    // ── R1 生产构造点（file:行）────────────────────────────────────

    @Test
    fun `R1_生产构造点在main的HemodynamicSource_不是只在测试里`() {
        val src = codeOf(source(sourceFile))
        assertTrue("给源必须声明可空的输入口", src.contains("fun inputFrom(drive: SexualDrive?): HemodynamicInput?"))
        assertTrue("给源必须逐字构造 HemodynamicInput", src.contains("HemodynamicInput(inflowOf(it.tier))"))

        val step = codeOf(source(simStepFile))
        assertTrue("SimStep ⑤ 段必须真调给源", step.contains("HemodynamicSource.inputFrom(beat.sexualDrive)"))
        assertTrue(
            "SimStep 须有只读出口",
            step.contains("fun hemodynamicReadingFrom(drive: SexualDrive?): HemodynamicReading?"),
        )

        val wm = codeOf(source(worldModelFile))
        assertTrue(
            "门面须只转发 SimStep",
            wm.contains("fun hemodynamicsFrom(drive: SexualDrive?): HemodynamicReading? = SimStep.hemodynamicReadingFrom(drive)"),
        )
        val wmRaw = source(worldModelFile)
        assertTrue("门面登记须写 file:行", wmRaw.contains("state/simulate/SimStep.kt:hemodynamicReadingFrom"))
        assertTrue("门面登记须写到生产构造点", wmRaw.contains("state/simulate/HemodynamicSource.kt"))
    }

    @Test
    fun `R1_四档一一对应_不越档不夹取`() {
        assertEquals(4, mapping.size)
        assertEquals(
            "四档映射必须逐档对上",
            mapping.map { it.second },
            mapping.map { HemodynamicSource.inflowOf(it.first) },
        )
        assertEquals("四个输入档必须映成四个不同输出档", 4, mapping.map { it.second }.toSet().size)
        mapping.forEach { (stimulus, inflow) ->
            val input = HemodynamicSource.inputFrom(drive(stimulus))
            assertNotNull("给了驱动就必须造出输入：$stimulus", input)
            assertEquals(inflow, input!!.arterialInflow)
        }
    }

    // ── R2 真实链走通 ───────────────────────────────────────────────

    @Test
    fun `R2_真实链_门面可读_输出档与1378机制逐字一致`() {
        mapping.forEach { (stimulus, inflow) ->
            val fromFacade = WorldModel.hemodynamicsFrom(drive(stimulus))
            assertNotNull("给了驱动门面必须有读数：$stimulus", fromFacade)
            val direct = ErectHemodynamics.evaluate(HemodynamicInput(inflow))
            assertEquals("给源读数必须等于直调 1378 机制", direct, fromFacade)
            assertEquals(expectedLines.getValue(stimulus), fromFacade!!.line())
            assertEquals("门面旧口与给源同一读数", WorldModel.hemodynamics(HemodynamicInput(inflow)), fromFacade)
        }
    }

    @Test
    fun `R2_真实链_SimStep可达_第5段trace带机制档`() {
        val run = WorldModel.simulate(
            SceneState.start(),
            listOf(SimBeat(sexualDrive = drive(StimulusTier.CLEAR))),
        )
        assertTrue("应为 Done：$run", run is SimRun.Done)
        val done = run as SimRun.Done
        val stage = done.trace.steps.single().stages.first { it.part == penileStage }
        assertEquals(StageStatus.RAN, stage.status)
        assertEquals(
            "本拍没给阴茎状态｜血流机制(1378)｜流入=明显增｜回流受阻=中度受阻｜内压=高｜硬度=可插入",
            stage.read,
        )
        assertTrue("须写明不改 810", stage.note.contains("1378 血流动力学只作机制输入，不改 810 判定"))
        assertTrue("机制步必须算一次调用", done.trace.calledTotal() > 0)
        assertNull("机制输入不得写 810 的 EHS 维", done.state.level(SimDim.PENILE_EHS))
    }

    @Test
    fun `R2_真实链_与810并存_机制读数进note且不改EHS判定`() {
        val run = WorldModel.simulate(
            SceneState.start(),
            listOf(
                SimBeat(
                    penile = SimScenarios.penileTick(erect = SimScenarios.erectSheet(ehs = HardnessTier.EHS2)),
                    sexualDrive = drive(StimulusTier.SUSTAINED),
                ),
            ),
        ) as SimRun.Done
        val stage = run.trace.steps.single().stages.first { it.part == penileStage }
        assertTrue("810 原读数照在", stage.read.contains("EHS=2（可插入）"))
        assertTrue(
            "机制读数并存",
            stage.note.contains("血流机制(1378)｜流入=显著增｜回流受阻=重度受阻｜内压=充盈｜硬度=坚挺"),
        )
        assertEquals("810 判 EHS2 原样保留", 2, run.state.level(SimDim.PENILE_EHS))
    }

    @Test
    fun `R2_显式hemodynamics优先_给源不顶掉直接输入`() {
        val done = WorldModel.simulate(
            SceneState.start(),
            listOf(
                SimBeat(
                    hemodynamics = HemodynamicInput(ArterialInflowTier.BASAL),
                    sexualDrive = drive(StimulusTier.SUSTAINED),
                ),
            ),
        ) as SimRun.Done
        val stage = done.trace.steps.single().stages.first { it.part == penileStage }
        assertTrue(stage.read.contains("血流机制(1378)｜流入=静息｜回流受阻=无受阻｜内压=低｜硬度=疲软"))
        assertFalse("显式给了 hemodynamics 就不再用给源档", stage.read.contains("流入=显著增"))
    }

    // ── R3 缺输入 absent，不造默认档 ─────────────────────────────────

    @Test
    fun `R3_缺驱动absent_不造默认档`() {
        assertNull("inputFrom(null) 必须 absent", HemodynamicSource.inputFrom(null))
        assertNull("readingFrom(null) 必须 absent", HemodynamicSource.readingFrom(null))
        assertNull("门面给源口缺驱动必须 absent", WorldModel.hemodynamicsFrom(null))
        assertNull("引擎只读出口缺驱动必须 absent", SimStep.hemodynamicReadingFrom(null))

        val done = WorldModel.simulate(SceneState.start(), listOf(SimBeat())) as SimRun.Done
        val bare = done.trace.steps.single().stages.first { it.part == penileStage }
        assertEquals(StageStatus.SKIPPED, bare.status)
        assertFalse("缺驱动不得出现机制读数", (bare.read + bare.note).contains("血流机制(1378)"))

        val withPenile = WorldModel.simulate(
            SceneState.start(),
            listOf(SimBeat(penile = SimScenarios.penileTick())),
        ) as SimRun.Done
        val stage = withPenile.trace.steps.single().stages.first { it.part == penileStage }
        assertFalse("没给驱动就没机制读数（不拿静息顶）", (stage.read + stage.note).contains("血流机制(1378)"))
        assertFalse("不得造默认流入档", (stage.read + stage.note).contains("流入="))
    }

    @Test
    fun `R3_给源源码不得拿默认档顶缺驱动`() {
        val src = codeOf(source(sourceFile))
        assertTrue("缺驱动必须原样回 null", src.contains("fun inputFrom(drive: SexualDrive?): HemodynamicInput?"))
        assertTrue("不得用默认档兜底", defaultFallbackOf(src).isEmpty())
        val bad = "fun inputFrom(drive: SexualDrive?): HemodynamicInput =" +
            " drive?.let { HemodynamicInput(inflowOf(it.tier)) } ?: HemodynamicInput(ArterialInflowTier.BASAL)"
        assertTrue("负例自检：默认档兜底必须被咬住", defaultFallbackOf(bad).isNotEmpty())
    }

    @Test
    fun `R3_显式无直接刺激是真实一档_与没给驱动分开`() {
        val none = WorldModel.hemodynamicsFrom(drive(StimulusTier.NONE))
        assertNotNull("显式给了 NONE 档就要照常出读数", none)
        assertEquals("流入=静息｜回流受阻=无受阻｜内压=低｜硬度=疲软", none!!.line())
        assertNull("没给驱动是 absent，不是静息", WorldModel.hemodynamicsFrom(null))
    }

    /** 缺驱动兜底默认档的写法（代码行）。 */
    private fun defaultFallbackOf(code: String): List<String> =
        code.lines().filter { it.contains("?: HemodynamicInput(") || it.contains("?: ArterialInflowTier.") }

    // ── R4 硬规七（新文件顶层全 internal）───────────────────────────

    @Test
    fun `R4_硬规七_新文件顶层声明全internal`() {
        val code = codeOf(source(sourceFile))
        val declaration = Regex("^(?:(?:public|private|internal) )?(?:(?:data|enum|sealed|abstract|open) )*(?:class|object|interface|fun|val|var) ")
        // 只认列 0 的顶层声明（成员函数在 object 里缩进，不算顶层）。
        val lines = code.lines().filter { it.isNotEmpty() && !it[0].isWhitespace() }
            .filter { declaration.containsMatchIn(it) }
        assertTrue("至少该有一个顶层声明", lines.isNotEmpty())
        assertTrue("给源对象应在顶层", lines.any { it.startsWith("internal object HemodynamicSource") })
        lines.forEach { line -> assertTrue("顶层声明必须是 internal：$line", line.startsWith("internal ")) }
        assertFalse("不许出现公开顶层声明", lines.any { !it.startsWith("internal ") })
        val bad = "internal object Good\nobject Leak {\n    fun inner() = 1\n}"
        val badPublic = bad.lines().filter { it.isNotEmpty() && !it[0].isWhitespace() }
            .filter { declaration.containsMatchIn(it) }.filter { !it.startsWith("internal ") }
        assertEquals("负例自检：公开顶层 object 必须被咬住", 1, badPublic.size)
    }
}
