// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百五十九批 · 世界模型推演总装：源码闸（R1–R3 / R6–R8）＋ 五条负例夹具自检。
// 每条判据读生产源码文本（剥注释），并配一条坏文本自检——撤掉红分支照样全绿的闸不算闸。
package com.example.zhengdao.baopu.state.worldmodel

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

internal class WorldModelAssemblyTest {

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun stripped(text: String): String =
        text.replace(Regex("/\\*[\\s\\S]*?\\*/"), " ").lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }

    private fun simulateIsForward(text: String): Boolean {
        val code = stripped(text)
        val start = code.indexOf("fun simulate(")
        if (start < 0) return false
        val end = code.indexOf("()", start).let { if (it < 0) code.length else it }
        val body = code.substring(start, minOf(code.length, end.coerceAtMost(start + 400)))
        val callsAdvance = body.contains("SimEngine.advance(")
        val rewrites = listOf("SimStep.run(", "forEach", "while (", "for (", "SimEngine.walk(").any { body.contains(it) }
        return callsAdvance && !rewrites
    }

    // ── R1：WorldModel.simulate 只转发 892.advance；四个口登记转给谁 ─────────

    @Test
    fun `R1_门面四个口各自转发_登记file行`() {
        val text = source("src/main/java/com/example/zhengdao/baopu/state/worldmodel/WorldModel.kt")
        val code = stripped(text)
        assertTrue("calc 口须转 CalcEngine.evaluate", code.contains("CalcEngine.evaluate(expression)"))
        assertTrue("verify 口须转 ArtifactVerifier.check", code.contains("ArtifactVerifier.check(root, touched)"))
        assertTrue("rehearse 口须转 RehearsalRunner.run", code.contains("RehearsalRunner.run(plan, cacheRoot, env, availableBytes, stop)"))
        assertTrue("simulate 口须只转 SimEngine.advance", simulateIsForward(text))
        listOf(
            "calc/CalcEngine.kt:21",
            "verify/ArtifactVerifier.kt:48",
            "agent/RehearsalRunner.kt:63",
            "state/simulate/SimEngine.kt:39",
        ).forEach { reg -> assertTrue("门面登记缺 file:行 → $reg", text.contains(reg)) }
    }

    @Test
    fun `夹具F1_门面自己重写推演一遍没转892_必须红`() {
        val real = source("src/main/java/com/example/zhengdao/baopu/state/worldmodel/WorldModel.kt")
        assertTrue(simulateIsForward(real))
        val rewritten = "internal object WorldModel { fun simulate(initial: SceneState, beats: List<SimBeat>): SimRun { " +
            "beats.forEach { SimStep.run(initial, it, 1) }; return SimRun.Done(initial, SimTrace(emptyList(), emptyList(), emptyList(), \"OK\", \"\")) } }"
        assertFalse("门面重写一遍没转 892 必须被咬住（F1/R1）", simulateIsForward(rewritten))
    }

    // ── R2：1347 / 1357 两步在 892 调度表里 ─────────────────────────────

    private fun stageOrder(code: String): List<String> {
        val names = listOf("stageEnv(", "stageThermo(", "stageFluid(", "stagePose(", "stagePenile(", "stageSurface(", "stageCausal(", "stageCarry(")
        return names.map { it to code.indexOf(it) }.filter { it.second >= 0 }.sortedBy { it.second }.map { it.first }
    }

    @Test
    fun `R2_1347与1357两步在892调度表里_顺序写死`() {
        val step = stripped(source("src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt"))
        assertEquals(
            listOf(
                "stageEnv(", "stageThermo(", "stageFluid(", "stagePose(",
                "stagePenile(", "stageSurface(", "stageCausal(", "stageCarry(",
            ),
            stageOrder(step),
        )
        val pen = step.indexOf("stagePenile(")
        val sur = step.indexOf("stageSurface(")
        val causal = step.indexOf("stageCausal(")
        assertTrue("1347 阴茎状态步须在 1357 之前", pen < sur)
        assertTrue("1357 体表与整体步须在 835 因果链之前", sur < causal)
        assertTrue("1347 步须真调 SimPenile.read", step.contains("SimPenile.read("))
        assertTrue("1357 步须真调 SimSurface.read", step.contains("SimSurface.read("))
        val rawStep = source("src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt")
        assertTrue("SimStep 须写明 1347", rawStep.contains("1347"))
        assertTrue("SimStep 须写明 1357", rawStep.contains("1357"))
    }

    @Test
    fun `夹具F2_1347或1357不在调度表_必须红`() {
        val real = source("src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt")
        val expected = listOf(
            "stageEnv(", "stageThermo(", "stageFluid(", "stagePose(",
            "stagePenile(", "stageSurface(", "stageCausal(", "stageCarry(",
        )
        assertEquals(expected, stageOrder(stripped(real)))
        val missingPenile = "stageEnv( stageThermo( stageFluid( stagePose( stageSurface( stageCausal( stageCarry("
        val missingSurface = "stageEnv( stageThermo( stageFluid( stagePose( stagePenile( stageCausal( stageCarry("
        assertFalse("缺 1347 必须红（F2）", stageOrder(missingPenile) == expected)
        assertFalse("缺 1357 必须红（F2）", stageOrder(missingSurface) == expected)
    }

    // ── R3：835 / 825 在步⑤⑥被调 ──────────────────────────────────────

    @Test
    fun `R3_835因果链与825跨场在引擎步里被调_包外有引用`() {
        val step = stripped(source("src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt"))
        assertTrue("步⑤须调 835 CausalReplay", step.contains("CausalReplay.of("))
        assertTrue("步⑥须调 825 CarryoverChecks", step.contains("CarryoverChecks.summary("))
        assertTrue("因果链阶段在姿态/体表之后", step.indexOf("stageSurface(") < step.indexOf("stageCausal("))
        assertTrue("跨场阶段在因果链之后", step.indexOf("stageCausal(") < step.indexOf("stageCarry("))
        val simulateFiles = File(SrcRoots.find("src/main/java/com/example/zhengdao/baopu/state/simulate").absolutePath)
            .listFiles { f: File -> f.isFile && f.name.endsWith(".kt") }!!.joinToString("\n") { it.readText() }
        assertTrue("causal 包外引用在 simulate", simulateFiles.contains("baopu.state.causal."))
        assertTrue("carryover 包外引用在 simulate", simulateFiles.contains("baopu.state.carryover."))
    }

    // ── R4：snapshot 用途落地（sceneState 输入，读不算） ──────────────────

    private fun snapshotInputLanded(stateCode: String, stepCode: String): Boolean =
        stateCode.contains("baopu.state.snapshot.Snapshot") &&
            stateCode.contains("val snapshot: Snapshot? = null") &&
            stateCode.contains("fun fromSnapshot(") &&
            stateCode.contains("snapshot.tick") &&
            stateCode.contains("snapshot = snapshot") &&
            stepCode.contains("snapshot = cur.snapshot")

    @Test
    fun `R4_834快照作为sceneState输入只读带入`() {
        val state = stripped(source("src/main/java/com/example/zhengdao/baopu/state/simulate/SimState.kt"))
        val step = stripped(source("src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt"))
        assertTrue("快照须进 sceneState（读、不算）", snapshotInputLanded(state, step))
        assertTrue("从快照起拍：拍号读 tick", state.contains("beat = snapshot.tick.toInt()"))
        val fromStart = state.indexOf("fun fromSnapshot(")
        val fromEnd = state.indexOf("\n        }", fromStart)
        val fromBody = state.substring(fromStart, if (fromEnd > fromStart) fromEnd else state.length)
        assertTrue("禁止把快照当计算器：fromSnapshot 不派生任何档", !fromBody.contains("SimDim."))
    }

    @Test
    fun `夹具F3_snapshot只说要用没落地_必须红`() {
        val realState = source("src/main/java/com/example/zhengdao/baopu/state/simulate/SimState.kt")
        val realStep = source("src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt")
        assertTrue(snapshotInputLanded(stripped(realState), stripped(realStep)))
        val onlyWords = "// 834 快照要用作 sceneState 输入\ninternal data class SceneState(val beat: Int)"
        assertFalse("只说不做必须红（F3/R4）", snapshotInputLanded(stripped(onlyWords), stripped(realStep)))
    }

    // ── R6：735 prostate 进 1357 允许清单（只读） ─────────────────────────

    @Test
    fun `R6_735进1357允许清单且只读不落维`() {
        val surface = stripped(source("src/main/java/com/example/zhengdao/baopu/state/simulate/SimSurface.kt"))
        assertTrue("1357 允许清单须含 prostate", surface.contains("import com.example.zhengdao.baopu.state.prostate."))
        assertTrue("须真调 ProstateChannel.emit", surface.contains("ProstateChannel.emit("))
        val proof = surface.substring(surface.indexOf("private fun prostateOf("))
        assertTrue("735 只读：不写任何维", !proof.contains("SurfaceWrite("))
        assertTrue("735 只读：不改档表", !proof.contains("SimLevel("))
    }

    // ── R8：profile 写明不入推演（用户偏好/左右相） ───────────────────────

    private fun profileLeak(files: List<String>): List<String> = files.filter { text ->
        val code = stripped(text)
        listOf("baopu.state.profile.", "UserValues", "UserState", "LeftPhaseInput", "RightChancellorBridge").any { code.contains(it) }
    }

    @Test
    fun `R8_profile不入推演_推演与门面零引用`() {
        val dirs = listOf(
            "src/main/java/com/example/zhengdao/baopu/state/simulate",
            "src/main/java/com/example/zhengdao/baopu/state/worldmodel",
        )
        val contents = dirs.flatMap { dir ->
            File(SrcRoots.find(dir).absolutePath).listFiles { f: File -> f.isFile && f.name.endsWith(".kt") }!!
                .map { it.readText() }
        }
        assertTrue("profile 是用户偏好＋左右相，不入推演", profileLeak(contents).isEmpty())
        // 夹具 F5：profile 被硬塞进 892 ⇒ 必须红
        val stuffed = "package com.example.zhengdao.baopu.state.simulate\n" +
            "import com.example.zhengdao.baopu.state.profile.UserValues\n" +
            "internal object Bad { fun f(v: UserValues) = v }"
        assertTrue("硬塞 profile 必须被咬住（F5/R8）", profileLeak(listOf(stuffed)).isNotEmpty())
    }
}