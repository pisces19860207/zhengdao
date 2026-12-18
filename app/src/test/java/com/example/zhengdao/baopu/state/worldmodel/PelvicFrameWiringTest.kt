// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第九百一十九批 · G1 帧/锚点接入验证：
//   ① 经 WorldModel 门面可读（pelvicFrame 口，源码 file:行 + 转发断言）；
//   ② SimStep 可达（stagePose 留痕，源码 file:行 断言）；
//   ③ PelvicWiring 只读读数纯函数确定性（不碰 892 运行时）。
package com.example.zhengdao.baopu.state.worldmodel

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.worldmodel.PelvicWiring
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PelvicFrameWiringTest {

    private fun stripped(text: String): String = text
        .replace(Regex("/\\*[\\s\\S]*?\\*/"), " ")
        .lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }

    private fun mainSrc(rel: String): String =
        stripped(SrcRoots.find("src/main/java/com/example/zhengdao/baopu/$rel").readText())

    // ── ① 门面可读 ────────────────────────────────────────────────────

    @Test
    fun `R1_门面pelvicFrame口可读G1帧且只转发`() {
        val raw = SrcRoots.find("src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt").readText()
        val code = stripped(raw)
        assertTrue("门面须有 pelvicFrame() 口", code.contains("fun pelvicFrame(): String"))
        assertTrue("pelvicFrame 口须转发 PelvicWiring", code.contains("PelvicWiring.identityLine()"))
        assertTrue("登记 file:行", raw.contains("worldmodel/PelvicWiring.kt:"))
        val at = code.indexOf("fun pelvicFrame(): String")
        val body = code.substring(at, code.length)
        assertFalse("门面口不许重写逻辑", body.contains("forEach") || body.contains("while ("))
    }

    // ── ② SimStep 可达（file:行 源码断言）─────────────────────────────

    @Test
    fun `R2_SimStep可达骨盆帧_只读留痕不改档`() {
        val step = mainSrc("state/simulate/SimStep.kt")
        assertTrue("SimStep 须 import PelvicWiring",
            step.contains("import com.example.zhengdao.baopu.worldmodel.PelvicWiring"))
        assertTrue("stagePose 须真调骨盆帧读数", step.contains("PelvicWiring.defaultLine()"))
        assertTrue("可达留痕只进 note，不写维", step.contains("note = coordNote + \"｜\" + spatialNote + \"｜\" + pelvicNote"))
    }

    @Test
    fun `R2_留痕不引入浮点与时钟禁词`() {
        val step = mainSrc("state/simulate/SimStep.kt")
        val pelvicLine = step.lines().first { it.contains("PelvicWiring.defaultLine()") }
        listOf("Double", "Float", "System.", "Random", "nanoTime", "currentTimeMillis").forEach {
            assertFalse("可达行不得引入禁词 $it", pelvicLine.contains(it))
        }
    }

    @Test
    fun `R2_原有916坐标留痕未被破坏`() {
        val step = mainSrc("state/simulate/SimStep.kt")
        assertTrue("916 的 coordNote 仍在", step.contains("val coordNote = CoordWiring.defaultLine()"))
    }

    // ── ③ 纯函数确定性 ────────────────────────────────────────────────

    @Test
    fun `R3_读数逐字一致且钉住唯一语义`() {
        val line = PelvicWiring.identityLine()
        assertEquals(line, PelvicWiring.identityLine())
        assertTrue("钉住唯一骨盆帧", line.contains("frame=part:pelvis"))
        assertTrue("钉住父系 world", line.contains("parent=world"))
        assertTrue("钉住区域帧数", line.contains("regions=4"))
        assertTrue("钉住锚点两端", line.contains("ROOT@part:pelvis") && line.contains("DISTAL@part:glans"))
    }

    @Test
    fun `R3_帧图校验行稳定且为ok`() {
        val line = PelvicWiring.graphLine()
        assertEquals(line, PelvicWiring.graphLine())
        assertTrue("帧图须 ok", line.contains("graphOk=true"))
        assertTrue("根集合须列出 world", line.contains("roots=4"))
    }

    @Test
    fun `R3_默认读数与身份行一致`() {
        assertEquals(PelvicWiring.identityLine(), PelvicWiring.defaultLine())
    }
}
