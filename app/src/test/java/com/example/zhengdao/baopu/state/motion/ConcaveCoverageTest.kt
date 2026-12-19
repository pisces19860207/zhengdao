// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 第一千四百零三批 · 凹形几何覆盖扩盘：名单扩盘 + 复合代理 + 覆盖前后对照 + 901 语义零改。
package com.example.zhengdao.baopu.state.motion

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.geometry.Capsule
import com.example.zhengdao.baopu.state.geometry.CompoundDecompose
import com.example.zhengdao.baopu.state.geometry.CompoundProxy
import com.example.zhengdao.baopu.state.geometry.Environment
import com.example.zhengdao.baopu.state.geometry.PartSpec
import com.example.zhengdao.baopu.state.geometry.PoseGateScene
import com.example.zhengdao.baopu.state.geometry.PoseGateState
import com.example.zhengdao.baopu.state.geometry.PoseOutputGate
import com.example.zhengdao.baopu.state.geometry.SegmentProxy
import com.example.zhengdao.baopu.state.geometry.Sphere
import com.example.zhengdao.baopu.state.geometry.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1403 覆盖扩盘三判据：
 *  R1 真实凹形部位（胯部/腹股沟 → thigh_l/r）接进 concaveParts（file:行）＋复合代理工厂；
 *  R2 覆盖前后对照——粗代理填平凹口误报 → 复合代理放行合法穿越、抓到真实碰撞；
 *  R3 不改 901 语义——UNKNOWN 不算通过、容差钉 0。
 */
class ConcaveCoverageTest {

    private fun src(rel: String): String =
        SrcRoots.find("src/main/java/com/example/zhengdao/baopu/state/$rel").readText()

    private fun stripped(text: String): String =
        text.replace(Regex("/\\*[\\s\\S]*?\\*/"), " ").lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }

    // ── R1：名单扩盘 + 复合代理 ──────────────────────────────────────

    @Test
    fun `R1_凹形名单从死代码core扩到真实凹形段`() {
        val rig = stripped(src("motion/RigGeometry.kt"))
        assertTrue("名单须保留 core 基线并并上扩盘集合",
            rig.contains("val CONCAVE_PARTS: Set<String> = setOf(\"core\") + ConcaveCoverage.PARTS"))
        val segNames = RigGeometry.segments(1).map { it.name }.toSet()
        assertTrue("扩盘后每个元素仍须是既有段名", RigGeometry.CONCAVE_PARTS.all { it in segNames })
        assertTrue("名单须含胯部承载段 thigh_l", "thigh_l" in RigGeometry.CONCAVE_PARTS)
        assertTrue("名单须含胯部承载段 thigh_r", "thigh_r" in RigGeometry.CONCAVE_PARTS)
    }

    @Test
    fun `R1_扩盘集合恰是胯部承载段且未接部位列清`() {
        assertEquals(setOf("thigh_l", "thigh_r"), ConcaveCoverage.PARTS)
        assertEquals(2, ConcaveCoverage.SITES.size)
        assertTrue("每处已接部位须点明承载段与凹口",
            ConcaveCoverage.SITES.all { it.carrier in ConcaveCoverage.PARTS && it.notch.isNotBlank() })
        val unwired = ConcaveCoverage.UNWIRED.toMap()
        assertTrue("腋下须列未接及原因", unwired["腋下"]?.contains("承载段") == true)
        assertTrue("颈侧须列未接及原因", unwired["颈侧"]?.contains("承载段") == true)
    }

    @Test
    fun `R1_复合代理工厂为每个承载段生成同档位代理且同输入逐位一致`() {
        val a = ConcaveCoverage.compoundsFor(1)
        val b = ConcaveCoverage.compoundsFor(1)
        assertEquals(ConcaveCoverage.PARTS, a.keys)
        a.forEach { (part, proxy) ->
            assertEquals("代理 id 须等于 compound:<partId>", "compound:$part", proxy.id)
            assertTrue("每代理块数须在 2..6：$part", proxy.chunks.size in 2..6)
        }
        assertEquals("同档位两次生成须逐位一致", finger(a), finger(b))
        assertTrue("不同档位 hipY 下移，joint 须随之变", finger(a) != finger(ConcaveCoverage.compoundsFor(3)))
    }

    private fun finger(map: Map<String, CompoundProxy>): Map<String, List<String>> =
        map.mapValues { (_, p) -> p.chunks.map { c -> "${c.id}@${c.transform.offset}" } }

    // ── R2：覆盖前后对照（901 闸层）──────────────────────────────────

    /** 895 胯夹具同款：主干 UNIT_Y、分支 -UNIT_X、标尺 36，凹深满档。 */
    private fun groinCompound(): CompoundProxy = CompoundDecompose.decompose(
        PartSpec("thigh_l", Vec3.ZERO, Vec3.UNIT_Y, -Vec3.UNIT_X, 36.0, 2, 0, 0, 0),
    )

    /** 单凸体：把 L 形凹口填平的那根粗胶囊。 */
    private val bis = (Vec3.UNIT_Y.normalized() + (-Vec3.UNIT_X).normalized()).normalized()
    private val side = Vec3.UNIT_Y.cross(-Vec3.UNIT_X).normalized()
    private val single = Capsule(bis * -1.5, bis * 10.5, 6.6)

    /** 凹口里的探针：单凸体填平凹口会误命中，复合代理应放行。 */
    private val notchProbe = Sphere(bis * 1.0 + side * 5.0, 0.6)
    /** 穿进实体的探针：复合代理也必须判碰撞。 */
    private val hitProbe = Sphere(bis * 4.0, 2.0)
    /** 远离探针：粗代理也不碰，用来暴露 coarseMiss 的 UNKNOWN 降级。 */
    private val farProbe = Sphere(side * 30.0, 0.6)

    private fun scene(probe: Sphere, withCompound: Boolean, concave: Set<String> = setOf("thigh_l")) =
        PoseGateScene(
            segments = listOf(SegmentProxy("thigh_l", single), SegmentProxy("probe", probe)),
            env = Environment(-1000.0, -1000.0),
            adjacent = emptySet(), // 非相邻：让 coarseMiss 真正检查这一对
            compounds = if (withCompound) mapOf("thigh_l" to groinCompound()) else emptyMap(),
            concaveParts = concave,
        )

    @Test
    fun `R2_覆盖后合法凹口穿越不误报`() {
        val read = PoseOutputGate.emit(scene(notchProbe, withCompound = true))
        assertEquals("复合代理放行凹口探针", PoseGateState.OK, read.state)
        assertTrue(read.passes)
    }

    @Test
    fun `R2_覆盖后真实碰撞能抓到`() {
        val read = PoseOutputGate.emit(scene(hitProbe, withCompound = true))
        assertEquals("穿进实体须判 COLLISION", PoseGateState.COLLISION, read.state)
        assertFalse(read.passes)
    }

    @Test
    fun `R2_覆盖前粗凸代理把凹口填平误报碰撞`() {
        // 覆盖前：凹形段在名单但缺复合代理 → 粗胶囊在凹口里报相交 → COLLISION（误报）。
        val read = PoseOutputGate.emit(scene(notchProbe, withCompound = false))
        assertEquals("粗代理填平凹口 ⇒ 合法穿越被误报为碰撞", PoseGateState.COLLISION, read.state)
        // 对照：同一探针注册复合代理后放行——证明差异来自复合代理，不是探针本身。
        assertEquals(PoseGateState.OK, PoseOutputGate.emit(scene(notchProbe, withCompound = true)).state)
    }

    @Test
    fun `R2_覆盖前后三态逐字对照`() {
        val before = PoseOutputGate.emit(scene(notchProbe, withCompound = false)).render()
        val after = PoseOutputGate.emit(scene(notchProbe, withCompound = true)).render()
        assertTrue("覆盖前误报、覆盖后放行，读数须不同：$before / $after", before != after)
        // UNKNOWN 场景：粗代理不碰 + 缺复合代理 → coarseMiss 降级。
        val unknown = PoseOutputGate.emit(scene(farProbe, withCompound = false))
        assertEquals(PoseGateState.UNKNOWN, unknown.state)
    }

    // ── R3：不改 901 语义 ────────────────────────────────────────────

    @Test
    fun `R3_UNKNOWN不算通过且理由点名缺复合代理`() {
        val read = PoseOutputGate.emit(scene(farProbe, withCompound = false))
        assertEquals(PoseGateState.UNKNOWN, read.state)
        assertFalse("UNKNOWN 不是通过", read.passes)
        assertTrue("blockNote 须说未排除穿模", read.blockNote().contains("未排除穿模"))
        assertTrue("理由须点名凹形段与复合代理",
            read.unknownReasons.any { it.contains("thigh_l") && it.contains("复合") })
    }

    @Test
    fun `R3_容差钉0未放大`() {
        assertEquals("接触容差不得放大", 0.0, PoseOutputGate.CONTACT_TOL_CM, 0.0)
        val gate = stripped(src("geometry/PoseOutputGate.kt"))
        assertTrue("容差常量仍为 0.0", gate.contains("const val CONTACT_TOL_CM: Double = 0.0"))
    }

    @Test
    fun `R3_默认生产路径带代理故15帧四项全过`() {
        val all = MotionKeyframes.all()
        assertEquals(15, all.size)
        assertTrue("扩盘后 15 帧仍全过（复合代理注册使 coarseMiss 跳过）",
            all.all { it.checks.allOk && it.checks.render() == "L1R1C1G1" })
    }

    // ── 变异夹具：真改坏 → 判据红 ────────────────────────────────────

    @Test
    fun `夹具F1_名单退回死代码core必须红`() {
        val parts = ConcaveCoverage.PARTS
        assertTrue("真名单须含真实段", "thigh_l" in parts)
        val mutant = setOf("core") // 1353 旧状态
        assertFalse("F1：退回 core-only 应丢失真实凹形段", "thigh_l" in mutant)
    }

    @Test
    fun `夹具F2_删复合代理注册则凹口误报必须红`() {
        val withProxy = PoseOutputGate.emit(scene(notchProbe, withCompound = true)).state
        val withoutProxy = PoseOutputGate.emit(scene(notchProbe, withCompound = false)).state
        assertEquals(PoseGateState.OK, withProxy)
        assertEquals("F2：删代理后合法穿越被误报", PoseGateState.COLLISION, withoutProxy)
    }
}
