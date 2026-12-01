// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 依据：982 派工单《时钟注入第一刀》判据 C1/C2/C5 的源码门禁。
//
// 为什么源码门禁：两文件 122 处直调归零（C2）是"回归会静默溜回来"的形状——
// 新代码再写一处直调，行为闸（ClockInjectTest）根本看不见。必须剥注释扫源码。
package com.example.zhengdao.baopu.science.time

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import java.io.File
import org.junit.Test

class ClockInjectSourceAssertTest {

    private fun repoFile(rel: String): File =
        File("src/main/java/com/example/zhengdao/$rel")
            .let { if (it.isFile) it else File("app/src/main/java/com/example/zhengdao/$rel") }

    /** 先剥注释（块注释＋行注释），再断言——文档里提"系统墙钟"不算直调。 */
    private fun stripComments(src: String): String = src
        .replace("\r\n", "\n")
        .replace(Regex("(?s)/\\*.*?\\*/"), "")
        .replace(Regex("(?m)^[ \\t]*//.*$"), "")

    private fun code(rel: String): String = stripComments(repoFile(rel).readText())

    /** token 拆开拼：本测试自己不许被 C4 读数吞进去（自吞陷阱）。 */
    private val token = "System.current" + "TimeMillis"

    /** 门禁本体（单实现）：源码里还有几处墙钟直调。 */
    private fun directClockHits(src: String): Int =
        Regex(Regex.escape(token)).findAll(src).count()

    private val engine = code("baopu/agent/RunEngine.kt")
    private val controller = code("ui/baopu/BaopuChatController.kt")

    // ── C2：两文件直调归零（先做双侧自证，再证现状是零） ──────────────────

    @Test
    fun `门禁自证_违规样本必红_合规样本不误伤`() {
        // 正例：合成一行直调必须被数出来（否则门禁是摆设）
        assertEquals(
            "门禁没抓住违规行（负例自检失败＝门禁是摆设）",
            1,
            directClockHits("val now = $token()"),
        )
        // 负例：注入形态一个都不许数（防"字面量恒真"式自检）
        assertEquals(
            "合规形态被误数（门禁会假红）",
            0,
            directClockHits("val now = clock.nowMillis()"),
        )
        // 剥注释口径：写在注释里的直调不算（文档允许提它）
        assertEquals(
            "注释剥离不合格（文档提墙钟会被当直调）",
            0,
            directClockHits(stripComments("// 不许写 $token()\nval x = 1")),
        )
    }

    @Test
    fun `C2_RunEngine直调归零`() {
        // 空跑防护：读到的必须是真源码（文件读空时 contains 永远 false＝假绿）
        assertTrue("RunEngine.kt 读到的源码太短，疑似空跑：${engine.length}", engine.length > 100_000)
        assertEquals("引擎体不许再直调系统墙钟（982 后一律走注入钟）", 0, directClockHits(engine))
    }

    @Test
    fun `C2_ChatController直调归零`() {
        assertTrue("BaopuChatController.kt 读到的源码太短，疑似空跑：${controller.length}", controller.length > 100_000)
        assertEquals("壳层不许再直调系统墙钟（982 后一律走注入钟）", 0, directClockHits(controller))
    }

    // ── 注入点在（防止有人把注入参数删了、判据却还绿着） ──────────────────

    @Test
    fun `两文件注入点都在`() {
        assertTrue(
            "引擎的钟必须构造注入（默认 RealClock＝行为不变）",
            engine.contains("private val clock: Clock = RealClock"),
        )
        assertTrue(
            "壳层的钟必须构造注入（宿主构造点一个字不用改）",
            controller.contains("private val clock: com.example.zhengdao.baopu.science.time.Clock"),
        )
    }

    // ── C1：Clock 是接口不是 object（源码形状） ───────────────────────────

    @Test
    fun `C1_Clock声明为接口`() {
        val clockSrc = code("baopu/science/time/Clock.kt")
        assertTrue("Clock 必须是 interface", clockSrc.contains("internal interface Clock"))
        assertFalse("Clock 不许是 object（替身没法换）", clockSrc.contains("internal object Clock"))
    }

    @Test
    fun `RealClock是唯一object实现_FixedClock是类`() {
        val real = code("baopu/science/time/RealClock.kt")
        val fixed = code("baopu/science/time/FixedClock.kt")
        assertTrue("RealClock 是无状态生产实现（object 合法）", real.contains("internal object RealClock : Clock"))
        assertTrue("FixedClock 必须是类（替身要可实例化）", fixed.contains("internal class FixedClock"))
    }

    // ── C5：新包零 android ───────────────────────────────────────────────

    @Test
    fun `C5_新包零android`() {
        listOf("Clock.kt", "RealClock.kt", "FixedClock.kt").forEach { name ->
            val src = code("baopu/science/time/$name")
            // 空跑防护：剥掉注释后 Clock.kt 只剩接口本体（约 149 字符），
            // 门槛取 80 足以证"读到了真代码"而不误伤纯声明文件。
            assertTrue("$name 读到的源码太短，疑似空跑：${src.length}", src.length > 80)
            assertFalse("$name 不许 import android.*", src.contains("import android"))
            assertFalse("$name 不许出现 android. 调用", src.contains("android."))
        }
    }

    // ── 域内时钟已在 1032 收编（982 时只登记；此闸随那一刀改钉注入形状） ────

    @Test
    fun `域内时钟已收编为注入Clock_不再是自持object`() {
        // 982 钉"域内时钟不动"；1032 就是它明示的后续刀——这里改钉新形状：
        // 两处必须构造注入统一 Clock（默认 RealClock），且不再自持 object。
        val wet = code("baopu/state/wet/WetClock.kt")
        val thermo = code("baopu/state/thermo/ThermoClock.kt")
        assertTrue("WetClock 必须是注入 Clock 的类", wet.contains("internal class WetClock("))
        assertTrue("ThermoClock 必须是注入 Clock 的类", thermo.contains("internal class ThermoClock("))
        assertFalse("WetClock 不许退回自持 object", wet.contains("internal object WetClock"))
        assertFalse("ThermoClock 不许退回自持 object", thermo.contains("internal object ThermoClock"))
        assertTrue("WetClock 必须构造注入统一 Clock（默认 RealClock）", wet.contains("clock: Clock = RealClock"))
        assertTrue("ThermoClock 必须构造注入统一 Clock（默认 RealClock）", thermo.contains("clock: Clock = RealClock"))
        assertEquals("WetClock 不许直调墙钟", 0, directClockHits(wet))
        assertEquals("ThermoClock 不许直调墙钟", 0, directClockHits(thermo))
    }
}
