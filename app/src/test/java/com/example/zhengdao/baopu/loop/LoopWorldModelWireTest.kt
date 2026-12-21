// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段A · 接入与边界源码门禁：
// WorldModel 门面可读＋SimStep 可达（file:行）、推演 trace 可达、生产落点在收工旁路、
// 零新增入口（治理中心只读块）、硬规七（顶层声明全 internal）、不碰段B/C 与 786。
package com.example.zhengdao.baopu.loop

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.cavity.ContactBucket
import com.example.zhengdao.baopu.state.geometry.PoseGateState
import com.example.zhengdao.baopu.state.impact.ForceKind
import com.example.zhengdao.baopu.state.impact.ImpactSite
import com.example.zhengdao.baopu.state.simulate.ForceHit
import com.example.zhengdao.baopu.state.simulate.PoseTick
import com.example.zhengdao.baopu.state.simulate.SceneState
import com.example.zhengdao.baopu.state.simulate.SimBeat
import com.example.zhengdao.baopu.state.simulate.SimClock
import com.example.zhengdao.baopu.state.thermo.CremasterTrigger
import com.example.zhengdao.baopu.state.thermo.Direction
import com.example.zhengdao.baopu.state.thermo.HumidityBand
import com.example.zhengdao.baopu.state.thermo.Medium
import com.example.zhengdao.baopu.state.thermo.Posture
import com.example.zhengdao.baopu.state.thermo.ThermalBand
import com.example.zhengdao.baopu.state.thermo.ThermoInput
import com.example.zhengdao.baopu.state.thermo.WindBand
import com.example.zhengdao.baopu.worldmodel.WorldModel
import com.example.zhengdao.baopu.worldmodel.WorldSimRuntime
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class LoopWorldModelWireTest {

    @After
    fun cleanup() {
        WorldSimRuntime.resetForTest()
    }

    private fun src(rel: String): String {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            val f = File(dir, rel)
            if (f.isFile) return f.readText()
            dir = dir.parentFile
        }
        error("找不到源码：$rel")
    }

    private fun flat(text: String): String = text.replace(Regex("\\s+"), " ")

    private fun loopFiles(): List<String> =
        SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/loop")
            .let { dir ->
                if (dir.isDirectory) dir.listFiles()?.filter { it.extension == "kt" }?.map { it.name }.orEmpty()
                else emptyList()
            }

    @Test
    fun `WorldModel门面可读且SimStep可达`() {
        val read = LoopWorldState.read()
        val activity = WorldModel.activityFrequency()
        val weight = WorldModel.weightMassVolume()
        assertEquals(activity.grades, read.activityGrades)
        assertEquals(activity.window, read.activityWindow)
        assertEquals(weight.volume, read.weightVolume)
        assertEquals(WorldModel.rankDirection(), read.rankDirection)
        val worldModel = flat(src("app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt"))
        val simStep = flat(src("app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt"))
        val stateSrc = flat(src("app/src/main/java/com/example/zhengdao/baopu/loop/LoopWorldState.kt"))
        assertTrue(worldModel.contains("fun activityFrequency(): ActivityView = SimStep.activityFrequency()"))
        assertTrue(worldModel.contains("fun weightMassVolume(): WeightMassView = SimStep.weightMassVolume()"))
        assertTrue(worldModel.contains("fun rankDirection(): String = SimStep.rankDirection()"))
        assertTrue(simStep.contains("fun activityFrequency(): ActivityView = ACTIVITY_READ"))
        assertTrue(stateSrc.contains("WorldModel.activityFrequency()"))
        assertTrue(stateSrc.contains("WorldModel.weightMassVolume()"))
        assertTrue(stateSrc.contains("WorldModel.rankDirection()"))
        assertTrue(stateSrc.contains("WorldSimRuntime.lastReading()"))
    }

    /** 与 892 SimConflictTest 同款：热天让 730 写垂度 2，挤压让 727 写垂度 0 ⇒ 同拍同维冲突。 */
    private fun thermoHot(): ThermoInput = ThermoInput(
        thermal = ThermalBand.HOT,
        humidity = HumidityBand.HUMID,
        wind = WindBand.STILL,
        medium = Medium.NONE,
        posture = Posture.STAND,
        trigger = CremasterTrigger.NONE,
        turgor = Direction.FLAT,
        sweatGrade = 2,
        steps = SimClock.STEP,
    )

    private fun poseWithCompression(): PoseTick = PoseTick(
        joint = 3,
        com = 3,
        contact = ContactBucket.FEW,
        gate = PoseGateState.OK,
        violations = 0,
        hits = listOf(ForceHit(ForceKind.COMPRESSION, ImpactSite.GLANS)),
    )

    @Test
    fun `推演引擎可达且同维冲突能落进读数`() {
        WorldSimRuntime.resetForTest()
        WorldSimRuntime.install(
            scene = {
                WorldSimRuntime.SceneInput(
                    initial = SceneState.start(),
                    beats = listOf(SimBeat(thermo = thermoHot(), pose = poseWithCompression())),
                )
            },
        )
        val line = WorldSimRuntime.lines().single()
        assertTrue(line.contains("SIM-CONFLICT"))
        val reading = WorldSimRuntime.lastReading()
        assertNotNull(reading)
        assertEquals(1, reading!!.conflicts.size)
        val read = LoopWorldState.read()
        assertNotNull("世界状态读数要带上最近推演 trace", read.sim)
        assertEquals("SIM-CONFLICT", read.sim!!.code)
        val runtime = src("app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldSimRuntime.kt")
        assertTrue(runtime.contains("WorldModel.simulate("))
        assertTrue(runtime.contains("fun lastReading(): SimReading?"))
        // 本轮 absent ⇒ 读数清空，不沿用上一轮
        WorldSimRuntime.install(scene = { null })
        WorldSimRuntime.lines()
        assertNull(WorldSimRuntime.lastReading())
        assertNull(LoopWorldState.read().sim)
    }

    @Test
    fun `生产落点在收工旁路且零新增入口`() {
        val trigger = src("app/src/main/java/com/example/zhengdao/baopu/inspect/TriggerWiring.kt")
        assertTrue(trigger.contains("safe(\"智能闭环\")"))
        assertTrue(trigger.contains("com.example.zhengdao.baopu.loop.LoopWiring.onRunSettled(ctx, nowMs, sessionId)"))
        val wiring = src("app/src/main/java/com/example/zhengdao/baopu/loop/LoopWiring.kt")
        assertTrue(wiring.contains("LoopService.settle(wsRoot, nowMs, sessionId)"))
        assertTrue(wiring.contains("BaopuRuntime.workspaceRoot(ctx)"))
        val screen = src("app/src/main/java/com/example/zhengdao/ui/baopu/GovernanceCenterScreen.kt")
        assertTrue(screen.contains("LoopSection(summary = snapshot.loop)"))
        assertTrue(screen.contains("LoopGovernance.snapshot(wsRoot)"))
        assertEquals(1, Regex("LoopSection\\(").findAll(screen).count())
        val block = src("app/src/main/java/com/example/zhengdao/ui/baopu/GovernanceCenterLoop.kt")
        assertTrue(block.contains("R.string.gc_tag_readonly"))
        assertTrue("只读块不得有按钮/点击/开关", listOf("Button(", "clickable", "onClick", "Switch(").none { block.contains(it) })
        val strings = src("app/src/main/res/values/strings_baopu_governance_zone.xml")
        val stringsEn = src("app/src/main/res/values-en/strings_baopu_governance_zone.xml")
        assertTrue(strings.contains("name=\"gc_loop_title\""))
        assertTrue(stringsEn.contains("name=\"gc_loop_title\""))
    }

    @Test
    fun `硬规七顶层声明全internal且不碰段BC与786`() {
        val files = loopFiles()
        assertTrue("loop 包文件应存在", files.size >= 8)
        files.forEach { name ->
            val text = src("app/src/main/java/com/example/zhengdao/baopu/loop/$name")
            val bad = text.lines().filter { line ->
                line.isNotEmpty() && !line.startsWith(" ") && !line.startsWith("\t") &&
                    Regex("^(?:public\\s+|protected\\s+)?(?:(?:sealed|abstract|open|data|enum|value|annotation|inline|suspend|const|external|operator|infix|tailrec|lateinit)\\s+)*(?:class|object|interface|fun|val|var|typealias)\\b")
                        .containsMatchIn(line) &&
                    !line.startsWith("internal ") && !line.startsWith("private ")
            }
            assertTrue("$name 出现公开顶层声明（硬规七）：$bad", bad.isEmpty())
            val code = text.replace(Regex("(?m)^\\s*//.*$"), "")
            listOf("evolution.", "EvoProposal", "grader", "786", "自进化提案").forEach { token ->
                assertTrue("$name 不许碰段B/C 或 786：$token", !code.contains(token))
            }
        }
        val sim = src("app/src/main/java/com/example/zhengdao/baopu/loop/LoopService.kt")
        assertTrue("本段不做推演，只消费 trace 读数", !sim.contains("SimEngine."))
        assertTrue("收工判定只走三态门（不另造判定）", sim.contains("LoopConflictGate.fromSimTrace("))
        val ledger = src("app/src/main/java/com/example/zhengdao/baopu/loop/LoopLedger.kt")
        assertTrue("未人批的 CONFIRMED 在入账口被七条检查拦住", ledger.contains("UnknownRules.check(record, resolvedConflictIds)"))
    }
}