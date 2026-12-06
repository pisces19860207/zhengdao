package com.example.zhengdao.baopu.state.environment

import com.example.zhengdao.SrcRoots
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 657 判据的源码断言臂（仿 655 GeometrySourceAssertTest）：
 * ① 零新依赖：生产源码只许 import kotlin.*（或那唯一一份文字口径闸，见下）；
 * ② 无时间积分（integrator/step 循环类禁词零命中）；
 * ③ 确定性来源（无随机数、无时钟）；
 * ④ 凡结果必带 assumption＋「模拟结果，非测量」（字面量钉死，不拿被测常量比常量）。
 */
class EnvironmentSourceAssertTest {

    private fun projectFile(rel: String): File {
        val cwd = File(".").canonicalFile
        return listOf(File(cwd, rel), File(cwd.parentFile, rel), File(cwd, "app/$rel"))
            .firstOrNull { it.exists() } ?: error("找不到 $rel")
    }

    private val environmentDir: File by lazy {
        projectFile("src/main/java/com/example/zhengdao/baopu/state/environment")
    }

    private val sources: List<File> by lazy {
        environmentDir.listFiles { f -> f.extension == "kt" }!!.sortedBy { it.name }
    }

    /** 剥注释（块注释先于线注释），禁词扫的是真代码不是文档。 */
    private fun stripped(text: String): String =
        text.replace(Regex("/\\*[\\s\\S]*?\\*/"), "").replace(Regex("//[^\\n]*"), "")

    private fun allCode(): String = sources.joinToString("\n") { stripped(it.readText()) }

    @Test
    fun environmentSourcesExist() {
        assertTrue("环境求解器源码不应为空", sources.size >= 6)
    }

    /**
     * 零新依赖（657 判据①的现行口径；1144 打回选项①后重写）。
     *
     * 原判据是「只许 import kotlin.*」。它把「公式层不拖 IO／时钟／随机／Android／第三方」
     * 这条**纯度**要求，用「import 前缀」当代理——当时环境包里没有任何跨包引用，代理刚好等价。
     * 1144 把 805 的三道文字闸从 state/bodyparts 提到 state/wording 之后，环境包要过同一把尺子
     * 就必须有一行跨包 import：按原判据这是红的，但被依赖的文件自身零 import、零 IO、零时钟，
     * 纯度并没有被破坏。
     *
     * 所以判据改成**结构性**的三条，而不是给某个包名开白名单：
     *  ① 全仓只许有**一份**文字口径闸——零 import 且同时定义三个 reject* 的文件；
     *  ② 环境包的非 kotlin import 必须正好是这一份（FQN 全等）；
     *  ③ 其余任何本仓包（含 state.bodyparts）／java／androidx／第三方的 import 一律红。
     * 判据自带负例（喂 bodyparts 必须红、喂 kotlin 必须绿），并带「复制第二份闸 ⇒ 数成两处」的
     * 唯一性夹具——与 1142「全仓只有一处 enum class Season」同一手法。
     */
    @Test
    fun onlyKotlinStdlibOrSingleWordingGate() {
        val gates = allMainKt().filter { isGateText(stripped(it.readText())) }
        assertEquals("文字口径闸全仓只许一份（第二份就是第二套真相）：$gates", 1, gates.size)
        assertTrue(
            "闸必须住 $GATE_PATH：${gates[0].path}",
            gates[0].path.replace('\\', '/').endsWith(GATE_PATH),
        )

        for (f in sources) {
            for (line in f.readText().lines()) {
                assertTrue(
                    "${f.name} 只许 import kotlin.* 或唯一的文字口径闸：${line.trim()}",
                    !forbiddenImport(line),
                )
            }
        }

        // 判据自带负例：本仓内容包／java／androidx 一律红；kotlin 与闸本身必须绿。
        assertTrue(forbiddenImport("import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard"))
        assertTrue(forbiddenImport("import com.example.zhengdao.baopu.state.causal.CausalRules"))
        assertTrue(forbiddenImport("import java.io.File"))
        assertTrue(forbiddenImport("import androidx.core.content.edit"))
        assertFalse(forbiddenImport("import kotlin.math.abs"))
        assertFalse(forbiddenImport("import $GATE_FQN"))
        assertFalse("注释里的 import 不算", forbiddenImport("// import java.io.File 只是说明"))

        // 唯一性夹具：把闸复制一份 ⇒ 必须被数成两份；只 import 不定义 ⇒ 不算闸。
        val real = stripped(gates[0].readText())
        assertTrue("正例对照：闸文本必须被认出来（判据不是恒假）", isGateText(real))
        assertEquals("复制第二份必须被数成两处", 2, listOf(real, real).count { isGateText(it) })
        assertFalse("只 import 不定义，不算第二份闸", isGateText("import $GATE_FQN\n" + real))
    }

    // ── 零新依赖判据的机器件 ────────────────────────────────────────────────

    /** 一段源码是不是「文字口径闸」：零 import ＋ 三个 reject* 齐。 */
    private fun isGateText(code: String): Boolean =
        code.lines().none { it.trim().startsWith("import ") } &&
            THREE_REJECTS.all { code.contains(it) }

    /** 全仓生产源码（main 根）的 .kt —— 用来数「闸只许一份」。 */
    private fun allMainKt(): List<File> {
        val roots = SrcRoots.javaRoots().filter { it.isDirectory }
        check(roots.isNotEmpty()) { "找不到 Java 源码根：${SrcRoots.javaRoots()}" }
        return roots.flatMap { r ->
            r.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        }
    }

    /**
     * 一条 import 是否越界：只许 kotlin.*，或那唯一一份文字口径闸。
     * 闸的位置由「全仓零 import 且三函数齐」认出来（见上），不按包名列表放行。
     */
    private fun forbiddenImport(raw: String): Boolean {
        val t = raw.trim()
        if (!t.startsWith("import ")) return false
        val target = t.removePrefix("import ").trim().substringBefore(" as ")
        return !(target.startsWith("kotlin.") || target == GATE_FQN)
    }

    private companion object {
        const val GATE_PATH = "state/wording/WordingGate.kt"
        const val GATE_FQN = "com.example.zhengdao.baopu.state.wording.WordingGate"
        val THREE_REJECTS = listOf(
            "fun rejectMeasures(",
            "fun rejectAbsoluteColor(",
            "fun rejectDiagnosis(",
        )
    }

    @Test
    fun noTimeIntegrationTokens() {
        val banned = listOf(
            "integrator", "integrate(", "timestep", "time_step", "deltatime",
            "fun step(", ".step(", "dt =", "dt:", "simulate(", "thread.sleep",
        )
        val code = allCode().lowercase()
        for (b in banned) {
            assertTrue("环境求解器不得含时间积分词 $b", !code.contains(b))
        }
    }

    @Test
    fun noRandomOrClockTokens() {
        val banned = listOf(
            "random(", "math.random", "kotlin.random", "currenttimemillis",
            "nanotime", "instant.now", "localdatetime",
        )
        val code = allCode().lowercase()
        for (b in banned) {
            assertTrue("环境求解器不得含随机/时钟词 $b", !code.contains(b))
        }
    }

    @Test
    fun everyResultCarriesAssumptionAndNote() {
        val chain = listOf(
            SolarSolver.solve(18.0, 172, 12.0).note to SolarSolver.solve(18.0, 172, 12.0).assumption,
            SolarSolver.sunsetOf(18.0, 172).note to SolarSolver.sunsetOf(18.0, 172).assumption,
            SolarSolver.toTrueSolarTime(12.0, 120.0, 8.0, 172).note to
                SolarSolver.toTrueSolarTime(12.0, 120.0, 8.0, 172).assumption,
            WindTable.of(3, 90.0).note to WindTable.of(3, 90.0).assumption,
            HumiditySolver.humidityOf(30.0, 60.0, 2.0).note to HumiditySolver.humidityOf(30.0, 60.0, 2.0).assumption,
            HumiditySolver.sweatOf(2, 30.0, 60.0, 1.0, 1).note to HumiditySolver.sweatOf(2, 30.0, 60.0, 1.0, 1).assumption,
            HumiditySolver.sandMoistureOf(1).note to HumiditySolver.sandMoistureOf(1).assumption,
            EnvironmentSolver.solve(18.0, 172, 12.0, 3, 90.0, 30.0, 60.0, 1, 0).note to
                EnvironmentSolver.solve(18.0, 172, 12.0, 3, 90.0, 30.0, 60.0, 1, 0).assumption,
        )
        for ((note, assumption) in chain) {
            assertEquals("模拟结果，非测量", note)
            assertTrue(assumption.isNotBlank())
        }
    }
}