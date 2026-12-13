// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百零一批 · 穿模防线：姿态出口闸的用例（三态／收口／细代理优先／触点清单／容差）。
package com.example.zhengdao.baopu.state.geometry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PoseOutputGateTest {

    private val ground: Environment = Environment(0.0, 0.0)

    // ── 构造帮手 ──────────────────────────────────────────────────────
    private fun scene(vararg segs: SegmentProxy): PoseGateScene =
        PoseGateScene(segments = segs.toList(), env = ground)

    private fun sphere(name: String, x: Double, y: Double, z: Double, r: Double): SegmentProxy =
        SegmentProxy(name, Sphere(Vec3(x, y, z), r))

    private fun capsule(name: String, a: Vec3, b: Vec3, r: Double): SegmentProxy =
        SegmentProxy(name, Capsule(a, b, r))

    private fun gate(s: PoseGateScene): PoseGateReading = PoseOutputGate.emit(s)

    // ── 判据②：三态齐 ────────────────────────────────────────────────
    @Test
    fun 三态齐_ok_collision_unknown三条都要出得来() {
        val ok = gate(scene(sphere("a", 0.0, 50.0, 0.0, 5.0), sphere("b", 20.0, 50.0, 0.0, 5.0)))
        val collision = gate(scene(sphere("a", 0.0, 50.0, 0.0, 5.0), sphere("b", 9.0, 50.0, 0.0, 5.0)))
        val unknown = gate(
            scene(
                SegmentProxy("bad", Sphere(Vec3(Double.NaN, 50.0, 0.0), 5.0)),
                sphere("b", 20.0, 50.0, 0.0, 5.0),
            ),
        )
        assertEquals(PoseGateState.OK, ok.state)
        assertEquals(PoseGateState.COLLISION, collision.state)
        assertEquals(PoseGateState.UNKNOWN, unknown.state)
        assertEquals(
            "三态必须齐；只有 ok/collision 两态就是假绿来源",
            setOf(PoseGateState.OK, PoseGateState.COLLISION, PoseGateState.UNKNOWN),
            setOf(ok.state, collision.state, unknown.state),
        )
    }

    // ── 判据②最重要的一条：unknown 不算通过（F2 咬这里）─────────────────
    @Test
    fun 判不了不算通过_UNKNOWN必须拦住而不是放行() {
        val unknown = gate(
            scene(
                SegmentProxy("bad", Sphere(Vec3(Double.NaN, 50.0, 0.0), 5.0)),
                sphere("b", 20.0, 50.0, 0.0, 5.0),
            ),
        )
        assertEquals(PoseGateState.UNKNOWN, unknown.state)
        assertFalse("UNKNOWN 不许当通过", unknown.passes)
        assertTrue("UNKNOWN 必须拦住", unknown.blocks)
        assertFalse("台账本身也不许说合法", unknown.verdict.valid)
        assertTrue("必须写清为什么判不了", unknown.unknownReasons.any { it.contains("不可判") })
        assertTrue("给人看的话要说明未排除穿模", unknown.blockNote().contains("未排除穿模"))
    }

    @Test
    fun 只有OK才放行_另两态都不放行() {
        val cases = listOf(
            gate(scene(sphere("a", 0.0, 50.0, 0.0, 5.0), sphere("b", 20.0, 50.0, 0.0, 5.0))) to true,
            gate(scene(sphere("a", 0.0, 50.0, 0.0, 5.0), sphere("b", 9.0, 50.0, 0.0, 5.0))) to false,
            gate(
                scene(
                    SegmentProxy("bad", Sphere(Vec3(Double.NaN, 50.0, 0.0), 5.0)),
                    sphere("b", 20.0, 50.0, 0.0, 5.0),
                ),
            ) to false,
        )
        cases.forEach { (reading, expectPass) ->
            assertEquals("${reading.state} 的放行结论错了", expectPass, reading.passes)
        }
    }

    // ── 判据①：收口存在（手肘插进躯干）──────────────────────────────
    @Test
    fun 手肘插进躯干必须判碰撞_不许ok() {
        val reading = gate(scene(sphere("torso", 0.0, 50.0, 0.0, 20.0), sphere("elbow_l", 0.0, 50.0, 18.0, 5.0)))
        assertEquals(PoseGateState.COLLISION, reading.state)
        assertFalse(reading.passes)
        assertTrue("要指名道姓哪两段", reading.blockNote().contains("torso") && reading.blockNote().contains("elbow_l"))
    }

    // ── 判据⑤：触点清单五对 ─────────────────────────────────────────
    @Test
    fun 触点清单五对都要报碰撞() {
        val fixtures = linkedMapOf(
            "膝-膝" to scene(sphere("knee_l", 0.0, 30.0, 0.0, 6.0), sphere("knee_r", 10.0, 30.0, 0.0, 6.0)),
            "手-胯" to scene(sphere("hand_l", 18.0, 40.0, 0.0, 4.0), sphere("hip_l", 0.0, 40.0, 0.0, 16.0)),
            "肘-肋" to scene(sphere("elbow_r", 12.0, 60.0, 0.0, 4.0), sphere("rib_r", 0.0, 60.0, 0.0, 14.0)),
            "脚-小腿" to scene(
                capsule("shin_l", Vec3(0.0, 26.0, 0.0), Vec3(0.0, 11.0, 0.0), 6.0),
                SegmentProxy("foot_l", Box(Vec3(0.0, 5.0, 0.0), Vec3(5.0, 4.0, 5.0))),
            ),
            "头-胸" to scene(sphere("head", 0.0, 80.0, 0.0, 9.0), sphere("chest", 0.0, 60.0, 0.0, 14.0)),
        )
        val collided = fixtures.filterValues { gate(it).state == PoseGateState.COLLISION }
        assertEquals("五对都必须判碰撞，实际：${fixtures.keys - collided.keys}", fixtures.size, collided.size)
    }

    // ── 判据③④：细代理优先（凹形没注册 ⇒ unknown；注册后 ⇒ collision）──
    @Test
    fun 凹形部位没注册复合体_粗代理的没碰到不算通过() {
        val coarse = PoseGateScene(
            segments = listOf(sphere("torso", 0.0, 50.0, 0.0, 10.0), sphere("elbow_l", 14.0, 50.0, 0.0, 2.0)),
            env = ground,
            concaveParts = setOf("torso"),
        )
        val reading = gate(coarse)
        assertEquals("粗凸代理填平了凹口，它的「没碰到」不足信", PoseGateState.UNKNOWN, reading.state)
        assertFalse(reading.passes)
        assertTrue("要写清是哪个部位没注册", reading.unknownReasons.any { it.contains("torso") })
    }

    @Test
    fun 注册复合体后同一夹具从unknown变成collision_与895联动() {
        val segments = listOf(
            sphere("torso", 0.0, 50.0, 0.0, 10.0),
            sphere("elbow_l", 14.0, 50.0, 0.0, 2.0),
        )
        val before = gate(PoseGateScene(segments, ground, concaveParts = setOf("torso")))
        assertEquals(PoseGateState.UNKNOWN, before.state)

        // 895 复合体：脊柱块 + 一块伸向手肘的凹口侧唇（粗胶囊没有这一块 ⇒ 漏判）。
        val torsoCompound = CompoundProxy(
            "compound:torso",
            listOf(
                ProxyChunk("spine", Sphere(Vec3.ZERO, 10.0), LocalTransform(Vec3(0.0, 50.0, 0.0), Rot3.IDENTITY)),
                ProxyChunk("lip", Sphere(Vec3.ZERO, 3.0), LocalTransform(Vec3(13.0, 50.0, 0.0), Rot3.IDENTITY)),
            ),
        )
        val after = gate(
            PoseGateScene(segments, ground, compounds = mapOf("torso" to torsoCompound), concaveParts = setOf("torso")),
        )
        assertEquals("同一夹具：粗代理漏判 ⇒ 复合体判出穿模", PoseGateState.COLLISION, after.state)
        assertFalse(before.passes)
        assertFalse(after.passes)
    }

    // ── 判据⑥：容差只许钉死（F3 咬这里）────────────────────────────
    @Test
    fun 容差钉死为0_穿透3毫米必须报碰撞() {
        assertEquals("接触容差必须钉在 655/686 的同值 0.0", 0.0, PoseOutputGate.CONTACT_TOL_CM, 0.0)
        assertTrue("必须注明依据与不许放大", PoseOutputGate.TOL_BASIS.contains("0.0cm"))
        val reading = gate(scene(sphere("a", 0.0, 50.0, 0.0, 1.0), sphere("b", 0.0, 50.0, 1.7, 1.0)))
        assertEquals("穿进去 0.3cm 必须算碰撞", PoseGateState.COLLISION, reading.state)
    }

    @Test
    fun 容差一旦放大3毫米就会被吞掉_证明这个pin有牙() {
        val segments = listOf(sphere("a", 0.0, 50.0, 0.0, 1.0), sphere("b", 0.0, 50.0, 1.7, 1.0))
        // 同一夹具：闸（0.0）报碰撞；若把容差放大到 0.5cm，655 会判"搭着" ⇒ 违规为空。
        val widened = PoseValidity.check(segments, ground, null, emptySet(), 0.5)
        val pinned = PoseValidity.check(segments, ground, null, emptySet(), PoseOutputGate.CONTACT_TOL_CM)
        assertEquals("0.3cm 穿透在 0.0 容差下必须有违规", 1, pinned.violations.size)
        assertTrue("证明「调大容差就能过」是真的——所以容差只许钉死，不许为过用例放宽", widened.violations.isEmpty())
    }

    // ── 边界：空姿态与相邻跳过 ───────────────────────────────────────
    @Test
    fun 空段集构造即拒_不留空转成过的口子() {
        assertThrows(IllegalArgumentException::class.java) {
            PoseGateScene(segments = emptyList(), env = ground)
        }
    }

    @Test
    fun 相邻段天然接触_跳过不算碰撞() {
        val reading = gate(
            PoseGateScene(
                segments = listOf(sphere("core", 0.0, 50.0, 0.0, 10.0), sphere("thigh_l", 9.0, 50.0, 0.0, 6.0)),
                env = ground,
                adjacent = setOf("core" to "thigh_l"),
            ),
        )
        assertEquals(PoseGateState.OK, reading.state)
        assertTrue(reading.passes)
    }

    // ── 逐字节一致 ──────────────────────────────────────────────────
    @Test
    fun 同输入两次读数逐字节一致() {
        val s = scene(sphere("a", 0.0, 50.0, 0.0, 5.0), sphere("b", 20.0, 50.0, 0.0, 5.0))
        assertEquals(gate(s).render(), gate(s).render())
    }
}
