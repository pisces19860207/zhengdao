// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千一百八十五批 · 判据 R1／R2／R7 的端到端真跑轮：
// 真 722 三行 + 真 738 管道 + 真 addBodyLine 多贡献者表，只换类脑样本夹具。
// 要当场看见的是：`[神经读数]` 真从 738 尾部出得去；缺读数写 absent 不补 0；
// 把贡献者摘掉之后与本单之前逐字节一致。
package com.example.zhengdao.baopu.brain

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.calibration.CalibrationWiring
import com.example.zhengdao.baopu.state.form.FormFixtures
import com.example.zhengdao.baopu.state.readback.BodyReadback
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class BrainReadoutRuntimeTest {

    /** 738 的触发词（与 AppearanceReadingRuntimeTest 同一枚）。 */
    private val trigger = "一柱擎天"

    private fun sample(
        proxy: Int?,
        turgor: Int?,
        adapt: Int? = null,
        arousal: Int? = null,
    ) = NeuralSample("glans", proxy, turgor, adapt, arousal)

    private fun notesWithLine(): Pair<List<String>, String> {
        val notes = CalibrationWiring.notes(trigger)
        val line = notes.firstOrNull { it.startsWith(NeuralReadout.LINE_HEAD) }
            ?: error("738 尾部没抓到 [神经读数]：$notes")
        return notes to line
    }

    @Before
    fun setUp() {
        CalibrationWiring.resetForTest()
        BrainReadoutRuntime.resetForTest()
        CalibrationWiring.readbackProvider = {
            BodyReadback.render(FormFixtures.state(), FormFixtures.anatomy).lines
        }
    }

    @After
    fun tearDown() {
        BrainReadoutRuntime.detach()
        CalibrationWiring.resetForTest()
    }

    // ── R1：注入缝复用 738，不另开缝 ───────────────────────────────────────

    @Test
    fun R1_生产链路接的是addBodyLine不是新缝() {
        val wiring = codeOf("app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationWiring.kt")
        assertTrue("738 的多贡献者出口必须在", "fun addBodyLine(" in wiring)
        assertTrue("notes() 必须遍历那条出口", "bodyLineProviders.flatMap" in wiring)
        assertFalse("不许为类脑新开一根 provider 缝", "brainReadoutProvider" in wiring)

        val triggerSrc = codeOf("app/src/main/java/com/example/zhengdao/baopu/inspect/TriggerWiring.kt")
        assertTrue("生产装配必须注册贡献者", "BrainReadoutRuntime.contributor" in triggerSrc)
        assertTrue("注册动作必须走 addBodyLine", "CalibrationWiring.addBodyLine(" in triggerSrc)
        assertTrue("读数层要被装配", "BrainReadoutRuntime.install(" in triggerSrc)

        val runtimeSrc = codeOf("app/src/main/java/com/example/zhengdao/baopu/brain/BrainReadoutRuntime.kt")
        assertTrue("唯一出口逐字走 NeuralReadout.line", "NeuralReadout.line(samples())" in runtimeSrc)

        // 负例自检：空源码不许假绿成"接了缝"。
        assertFalse("负例自检", "fun addBodyLine(" in "")
        assertFalse("负例自检", "BrainReadoutRuntime.contributor" in "")
    }

    @Test
    fun R1_829的脑影守卫锚点未被改动() {
        val src = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/inspect/TriggerWiring.kt").readText()
        assertTrue("守卫锚点必须还在", "// 第八百二十九批：" in src)
        assertTrue("旁路说明必须还在", "影子是旁路，不参与产出计数" in src)
        // 1470：写入调用新增尾参 nowMs（接线层墙钟）——锚点仍在，只多这一个参数。
        assertTrue(
            "唯一写入调用必须还在",
            "BrainShadow.onRoundEnd(root, round, feeds, enabled = true, nowMs = nowMs)" in src,
        )
    }

    // ── R7：端到端抓到该行 ─────────────────────────────────────────────────

    @Test
    fun R7_端到端_738尾部抓到神经读数行() {
        BrainReadoutRuntime.install(samples = { listOf(sample(proxy = 1, turgor = 2, adapt = 1, arousal = 3)) })
        CalibrationWiring.addBodyLine(BrainReadoutRuntime.contributor)
        val (notes, line) = notesWithLine()
        println("── 1185 R7 本轮 738 注入口 ──\n" + notes.joinToString("\n"))
        assertTrue("722 三行仍在最前", notes.indexOf(line) >= 3)
        assertTrue("行头 + 三档 + 互校 + 影差 + 不一致率", "互校=不一致(待核)" in line && "影差=+1" in line)
        assertTrue("内存回执里能看见注入的那一行", BrainReadoutRuntime.receiptLines().contains(line))
    }

    @Test
    fun R2_端到端_缺读数写absent不补0档() {
        BrainReadoutRuntime.install(samples = { emptyList() })
        CalibrationWiring.addBodyLine(BrainReadoutRuntime.contributor)
        val (_, line) = notesWithLine()
        println("── 1185 R2 缺读数行 ── $line")
        assertEquals("[神经读数] absent", line)
        for (fabricated in listOf("turgor=0", "adapt=0", "arousal=0")) {
            assertFalse("缺读数不许补 $fabricated", fabricated in line)
        }

        // 第二条路径：**有样本但右相缺档**（生产上影子只跑成一部分物类就是这种）。
        // 空表那条走早退，根本不经过逐档渲染，所以必须单独喂一次。
        BrainReadoutRuntime.install(samples = { listOf(sample(proxy = 1, turgor = null)) })
        val (_, partial) = notesWithLine()
        println("── 1185 R2 缺档行 ── $partial")
        assertTrue("右相缺档逐字 absent：$partial", "turgor=absent" in partial)
        for (fabricated in listOf("turgor=0", "adapt=0", "arousal=0")) {
            assertFalse("缺档不许补 $fabricated", fabricated in partial)
        }
    }

    @Test
    fun R2_读源抛错当这一轮没有_不把异常带进738() {
        BrainReadoutRuntime.install(samples = { error("读源炸了") })
        CalibrationWiring.addBodyLine(BrainReadoutRuntime.contributor)
        val (notes, line) = notesWithLine()
        assertEquals("[神经读数] absent", line)
        assertTrue("本轮照走", notes.size >= 3)
    }

    @Test
    fun R2_摘掉贡献者后与没有本单逐字节一致() {
        BrainReadoutRuntime.install(samples = { listOf(sample(proxy = 2, turgor = 2)) })
        CalibrationWiring.addBodyLine(BrainReadoutRuntime.contributor)
        val withReadout = CalibrationWiring.notes(trigger)
        assertTrue("夹具轮本身要有内容", withReadout.any { it.startsWith(NeuralReadout.LINE_HEAD) })

        CalibrationWiring.removeBodyLine(BrainReadoutRuntime.contributor)
        BrainReadoutRuntime.detach()
        assertEquals(
            "只摘缝 ⇒ 零注入且逐字节一致",
            withReadout.filterNot { it.startsWith(NeuralReadout.LINE_HEAD) },
            CalibrationWiring.notes(trigger),
        )
        assertTrue("摘了缝就没有回执", BrainReadoutRuntime.receiptLines().isEmpty())
    }

    @Test
    fun R6_默认读源取影子轮末样本_零IO() {
        latestSamples = listOf(sample(proxy = 3, turgor = 1, adapt = 2, arousal = 0))
        BrainReadoutRuntime.install()
        CalibrationWiring.addBodyLine(BrainReadoutRuntime.contributor)
        val (_, line) = notesWithLine()
        assertTrue(line, "turgor=1" in line)
        assertTrue("差异 -2", "影差=-2" in line)
        latestSamples = emptyList()
    }

    /** 剥注释后取源码（本测试只查字面量，不把注释当证据）。 */
    private fun codeOf(path: String): String = SrcRoots.find(path).readText()
        .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("//[^\\n]*"), "")
}
