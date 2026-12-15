// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百九十二批 · 推演引擎：判据⑤的源码断言（**只调用，不改写**）＋ 本包自己给自己上的四道闸。
//
// 这一组断言分两头：
//   · 向上：被调的七个部件，入口签名还在（引擎依赖的契约没被人拆掉）；
//   · 向下：本包自己不许越界——不许出现浮点、不许读时钟与随机、不许在别人的包里定义东西、
//     不许在渲染器之外拼渲染串。
//
// 每条闸都配一个**负例自检**（[gateOf] 喂一段坏文本必须咬住）：闸不会咬人的时候，
// 它看起来和"全绿"长得一模一样。
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.thermo.ThermoClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

internal class SimSourceAssertTest {

    private val pkg = "src/main/java/com/example/zhengdao/baopu/state/simulate"

    private fun files(): List<File> {
        val dir = SrcRoots.find(pkg)
        return dir.listFiles { f: File -> f.isFile && f.name.endsWith(".kt") }!!.sortedBy { it.name }
    }

    private fun sources(): Map<String, String> = files().associate { it.name to it.readText() }

    /** 去掉注释，只留代码：注释里写"Double"是说明，不是用法。 */
    private fun codeOf(text: String): String {
        val noBlock = text.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), " ")
        return noBlock.lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }
    }

    // ── 向下：本包自己的四道闸 ────────────────────────────────────────

    @Test
    fun `闸一_本包代码里没有一个浮点`() {
        sources().forEach { (name, text) ->
            val hits = gateOf(codeOf(text))
            assertTrue("$name 碰到禁字：$hits", hits.isEmpty())
        }
    }

    @Test
    fun `闸一自检_喂一段浮点与时钟_必须咬住`() {
        val bad = "val x = 1.5\nval d: Double = 2.0\nval r = java.util.Random()\nval t = System.nanoTime()\nval f = Float.MAX_VALUE"
        val hits = gateOf(bad)
        assertTrue("浮点没咬住", hits.contains("Double"))
        assertTrue("随机没咬住", hits.contains("Random"))
        assertTrue("时钟没咬住", hits.contains("nanoTime"))
        assertTrue("Float 没咬住", hits.contains("Float"))
    }

    @Test
    fun `闸二_渲染串只在渲染器里拼`() {
        sources().filterKeys { it != "SimRenderer.kt" }.forEach { (name, text) ->
            assertTrue("$name 里出现了渲染函数", !codeOf(text).contains("fun render"))
        }
    }

    @Test
    fun `闸三_本包不在别人的包里定义东西`() {
        val foreign = listOf(
            "package com.example.zhengdao.baopu.state.thermo",
            "package com.example.zhengdao.baopu.state.fluid",
            "package com.example.zhengdao.baopu.state.causal",
            "package com.example.zhengdao.baopu.state.carryover",
            "package com.example.zhengdao.baopu.state.impact",
            "package com.example.zhengdao.baopu.state.environment",
        )
        sources().forEach { (name, text) ->
            val own = text.lines().first { it.startsWith("package ") }
            assertEquals("$name 的包名必须是本包", "package com.example.zhengdao.baopu.state.simulate", own.trim())
            foreign.forEach { assertTrue("$name 想替别人定义东西", !text.contains(it)) }
        }
        // 也不许把部件的类型抄一份进来（抄一份就等于"改写"）
        val copies = listOf("data class ThermoReading", "data class FluidBody", "data class CausalLog", "class CarryoverLedger(")
        sources().forEach { (name, text) ->
            copies.forEach { assertTrue("$name 抄了部件的类型：$it", !text.contains(it)) }
        }
    }

    @Test
    fun `闸四_维度表与码表都收得住`() {
        assertEquals(SimDim.COUNT, SimDim.entries.size)
        assertEquals(59, SimDim.COUNT)
        val codes = listOf(
            SimCodes.OK, SimCodes.NO_BEAT, SimCodes.STEP_CAP, SimCodes.STEP_LIMIT,
            SimCodes.STEP_SIZE, SimCodes.PART_RED, SimCodes.CONFLICT, SimCodes.DIM_RANGE,
        )
        assertEquals("码不许重样", codes.size, codes.toSet().size)
    }

    @Test
    fun `闸五_步数上限与730同一读数`() {
        assertEquals(ThermoClock.MAX_STEPS, SimClock.MAX_STEPS)
        assertEquals(1, SimClock.STEP)
    }

    @Test
    fun `闸六_每条维度的闭集都不空且下限不大于上限`() {
        SimDim.entries.forEach { dim ->
            assertTrue(dim.label + " 的闭集反了", dim.low <= dim.high)
            assertTrue(dim.label + " 的闭集只有一档，那就不叫档", dim.high > dim.low)
            assertTrue(dim.label + " 没有业主", dim.owner.isNotBlank())
        }
    }

    // ── 向上：被调的部件，入口还在（只调用、不改写） ──────────────────

    @Test
    fun `契约_657的求解口还在`() {
        assertHas("src/main/java/com/example/zhengdao/baopu/state/environment/EnvironmentSolver.kt", "fun solve(")
    }

    @Test
    fun `契约_730的门面与时钟还在`() {
        assertHas("src/main/java/com/example/zhengdao/baopu/state/thermo/Thermo.kt", "fun judge(input: ThermoInput): ThermoVerdict")
        assertHas("src/main/java/com/example/zhengdao/baopu/state/thermo/Thermo.kt", "fun render(value: ThermoReading)")
        assertHas("src/main/java/com/example/zhengdao/baopu/state/thermo/ThermoClock.kt", "const val MAX_STEPS = 6")
    }

    @Test
    fun `契约_780的一步与806的判据还在`() {
        assertHas("src/main/java/com/example/zhengdao/baopu/state/fluid/FluidRules.kt", "fun step(before: FluidBody, step: FluidStep): FluidVerdict<FluidBody>")
        assertHas("src/main/java/com/example/zhengdao/baopu/state/surfaceflow/SurfaceFlowRules.kt", "fun judge(claim: SurfaceFlowClaim): SurfaceVerdict<SurfaceFlowResult>")
    }

    @Test
    fun `契约_727的矩阵口与835的回放口与825的结转口还在`() {
        assertHas("src/main/java/com/example/zhengdao/baopu/state/impact/ImpactMatrix.kt", "fun cell(")
        assertHas("src/main/java/com/example/zhengdao/baopu/state/causal/CausalReplay.kt", "fun of(log: CausalLog)")
        assertHas("src/main/java/com/example/zhengdao/baopu/state/causal/CausalReplay.kt", "fun at(")
        assertHas("src/main/java/com/example/zhengdao/baopu/state/carryover/CarryoverChecks.kt", "fun applyJump(")
        assertHas("src/main/java/com/example/zhengdao/baopu/state/carryover/CarryoverChecks.kt", "fun review(")
    }

    @Test
    fun `契约_901的姿态出口三态还在`() {
        assertHas("src/main/java/com/example/zhengdao/baopu/state/geometry/PoseOutputGate.kt", "enum class PoseGateState")
    }

    private fun assertHas(path: String, needle: String) {
        val text = SrcRoots.find(path).readText()
        assertTrue("部件入口不见了：$path 里找不到「$needle」——引擎只许调用，这个契约不能改", text.contains(needle))
    }

    /** 本包的禁字闸：浮点／时钟／随机／线程／文件。喂坏文本必须吐出命中项。 */
    private fun gateOf(code: String): List<String> {
        val banned = listOf(
            "Double", "Float", "BigDecimal",
            "System.", "Random", "currentTimeMillis", "nanoTime",
            "java.time", "Thread", "java.io.File",
        )
        return banned.filter { code.contains(it) }
    }
}
