// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第九百一十六批 · G-1 坐标契约接入验证：
//   ① 经 WorldModel 门面可读（coord 口，源码 file:行 + 转发断言）；
//   ② SimStep 可达（stagePose 留痕，源码 file:行 断言）；
//   ③ CoordWiring 只读读数纯函数确定性（不碰 892 运行时，避免拖入宽依赖）。
package com.example.zhengdao.baopu.state.worldmodel

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.geometry.FrameId
import com.example.zhengdao.baopu.state.geometry.Rot3
import com.example.zhengdao.baopu.state.geometry.Transform3
import com.example.zhengdao.baopu.state.geometry.Vec3
import com.example.zhengdao.baopu.worldmodel.CoordWiring
import com.example.zhengdao.baopu.worldmodel.WorldModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoordContractWiringTest {

    private fun stripped(text: String): String = text
        .replace(Regex("/\\*[\\s\\S]*?\\*/"), " ")
        .lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }

    private fun mainSrc(rel: String): String =
        stripped(SrcRoots.find("src/main/java/com/example/zhengdao/baopu/$rel").readText())

    // ── ① 经 WorldModel 门面可读 ──────────────────────────────────────

    @Test
    fun `R1_门面coord口可读G1契约且只转发`() {
        val raw = SrcRoots.find("src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt").readText()
        val code = stripped(raw)
        assertTrue("门面须有 coord() 口", code.contains("fun coord(): String"))
        assertTrue("coord 口须转发 CoordWiring", code.contains("CoordWiring.identityLine()"))
        assertTrue("登记 file:行", raw.contains("worldmodel/CoordWiring.kt:22"))
        // 不重写：coord 口只一行 return，无 forEach/循环。
        val at = code.indexOf("fun coord(): String")
        val body = code.substring(at, minOf(code.length, at + 160))
        assertFalse("coord 口不许重写逻辑", body.contains("forEach") || body.contains("while ("))
    }

    // ── ② SimStep 可达（file:行 源码断言）─────────────────────────────

    @Test
    fun `R2_SimStep可达坐标契约_只读留痕不改档`() {
        val step = mainSrc("state/simulate/SimStep.kt")
        assertTrue("SimStep 须 import CoordWiring", step.contains("import com.example.zhengdao.baopu.worldmodel.CoordWiring"))
        assertTrue("stagePose 须真调坐标读数", step.contains("CoordWiring.defaultLine()"))
        assertTrue("可达留痕只进 note，不写维", step.contains("note = coordNote"))
    }

    @Test
    fun `R2_留痕不引入浮点与时钟禁词`() {
        val step = mainSrc("state/simulate/SimStep.kt")
        val coordLine = step.lines().first { it.contains("CoordWiring.defaultLine()") }
        listOf("Double", "Float", "System.", "Random", "nanoTime", "currentTimeMillis").forEach {
            assertFalse("可达行不得引入禁词 $it", coordLine.contains(it))
        }
    }

    // ── ③ CoordWiring 纯函数确定性 ────────────────────────────────────

    @Test
    fun `R3_契约回显逐字一致且钉住唯一语义`() {
        val line = CoordWiring.identityLine()
        assertEquals(line, CoordWiring.identityLine())
        assertTrue("钉住 parentFromChild", line.contains("parentFromChild"))
        assertTrue("钉住 cm 唯一", line.contains("unit=cm"))
        assertTrue("钉住五类身份", line.contains("world/body/part/camera/object"))
    }

    @Test
    fun `R3_位姿诊断纯函数同输入逐字一致`() {
        val r = checkNotNull(Rot3.fromAxisAngle(Vec3(1.0, 2.0, 3.0), 0.37))
        val tf = Transform3(Vec3(1.0, 0.0, 0.0), r)
        assertEquals(CoordWiring.poseLine(FrameId.BODY, tf), CoordWiring.poseLine(FrameId.BODY, tf))
        assertTrue(CoordWiring.poseLine(FrameId.BODY, tf).contains("frame=body"))
    }

    @Test
    fun `R3_默认读数与语境行稳定`() {
        assertEquals(CoordWiring.defaultLine(), CoordWiring.defaultLine())
        assertTrue(CoordWiring.contextLine().contains("unit=CM"))
    }

    // ── ④ 1424：逆变换正交前提经门面可读、SimStep 可达 ──────────────────

    @Test
    fun `R4_门面inversePremiseMet只转发SimStep`() {
        val raw = SrcRoots.find("src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt").readText()
        val code = stripped(raw)
        assertTrue("门面须有 inversePremiseMet 口",
            code.contains("fun inversePremiseMet(rotation: Rot3): Boolean"))
        assertTrue("口须真转 SimStep.inversePremiseMet",
            code.contains("SimStep.inversePremiseMet(rotation)"))
        assertTrue("登记 file:行", raw.contains("state/simulate/SimStep.kt:inversePremiseMet"))
        val at = code.indexOf("fun inversePremiseMet(")
        val body = code.substring(at, minOf(code.length, at + 180))
        assertFalse("口不许自判阈值或重写", body.contains("isOrthonormal") || body.contains("RotationValidator"))
    }

    @Test
    fun `R4_SimStep逆变换前提可达_委托RotationValidator`() {
        val step = mainSrc("state/simulate/SimStep.kt")
        assertTrue("SimStep 须有只读出口",
            step.contains("fun inversePremiseMet(rotation: Rot3): Boolean = RotationValidator.isOrthonormal(rotation)"))
        assertTrue("SimStep 须依赖 916 的 RotationValidator",
            step.contains("import com.example.zhengdao.baopu.state.geometry.RotationValidator"))
    }

    @Test
    fun `R4_经门面合法正交为真_非正交反射非有限为假`() {
        val valid = checkNotNull(Rot3.fromAxisAngle(Vec3(1.0, 2.0, 3.0), 0.37))
        assertTrue("合法正交须 true", WorldModel.inversePremiseMet(valid))
        val skewed = Rot3(Vec3(1.0, 0.0, 0.0), Vec3(0.1, 1.0, 0.0), Vec3(0.0, 0.0, 1.0))
        val reflection = Rot3(Vec3.UNIT_X, Vec3.UNIT_Y, -Vec3.UNIT_Z)
        val nonFinite = Rot3(Vec3(Double.NaN, 0.0, 0.0), Vec3.UNIT_Y, Vec3.UNIT_Z)
        assertFalse("非正交须 false", WorldModel.inversePremiseMet(skewed))
        assertFalse("反射须 false", WorldModel.inversePremiseMet(reflection))
        assertFalse("非有限须 false", WorldModel.inversePremiseMet(nonFinite))
    }
}
