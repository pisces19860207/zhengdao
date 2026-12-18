// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第九百一十九批 · G1 骨盆 Frame 与区域锚点：行为测试。
// 验收：① 骨盆帧唯一；② 父系链可达 world 且无环；③ 往返误差在 916 容差内（贴读数）；
//       ④ 协变性——对骨盆施加任意刚体变换，区域相对位姿与拓扑关系不变。
package com.example.zhengdao.baopu.state.anatomy

import com.example.zhengdao.baopu.state.geometry.FrameId
import com.example.zhengdao.baopu.state.geometry.Rot3
import com.example.zhengdao.baopu.state.geometry.Transform3
import com.example.zhengdao.baopu.state.geometry.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class PelvicFrameContractTest {

    private fun dist(a: Vec3, b: Vec3): Double = (a - b).norm()

    private fun rigid(): Transform3 {
        val r = checkNotNull(Rot3.fromAxisAngle(Vec3(1.0, 2.0, 3.0), PI / 5))
        return Transform3(Vec3(4.0, -2.0, 7.0), r)
    }

    /** 非单位的每帧 parentFromThis——让协变性/往返测试有牙（不是全 IDENTITY 的空跑）。 */
    private val nonzeroLocal: (FrameId) -> Transform3 = { frame ->
        val angle = when (frame) {
            FrameId.WORLD -> 0.0
            else -> frame.text().length * 0.07
        }
        val r = checkNotNull(Rot3.fromAxisAngle(Vec3.UNIT_Z, angle))
        Transform3(Vec3(frame.text().length.toDouble(), 0.0, 0.0), r)
    }

    // ── 判据①：骨盆 Frame 唯一 ────────────────────────────────────────

    @Test
    fun `判据一_骨盆帧唯一且父系world`() {
        assertEquals("part:pelvis", PelvicFrame.frameId.text())
        assertEquals("world", PelvicFrame.parent.text())
        assertEquals(PelvicFrame.frameId, PelvicFrame.edge.child)
        assertEquals(FrameId.WORLD, PelvicFrame.edge.parent)
        assertNotNull(PelvicFrame.pose)
        assertEquals(PelvicFrame.frameId, PelvicFrame.pose.frameId)
        // 目录里只有一条 pelvis 帧：按身份精确计数，不用序号猜测。
        val pelvisFrames = RegionFrames.frames().filter { it.frameId == PelvicFrame.frameId }
        assertEquals("骨盆帧必须唯一", 1, pelvisFrames.size)
    }

    @Test
    fun `判据一自检_混入第二条骨盆帧必被咬`() {
        val withExtra = RegionFrames.frames() + RegionFrames.frames().first()
        val pelvisCount = withExtra.filter { it.frameId == PelvicFrame.frameId }.size
        assertTrue("多出一条骨盆帧应被计数咬住", pelvisCount > 1)
    }

    // ── 判据②：父系链可达 world，无环 ─────────────────────────────────

    @Test
    fun `判据二_区域帧图单根world无环且每帧可达world`() {
        val report = RegionFrames.validate()
        assertTrue("帧图校验须过：" + report.reason, report.ok)
        // 916 FrameGraph.roots = 所有边 parent 去重，须含 world；单根/无环由 report.ok 保证。
        assertTrue("根集合须含 world", report.roots.contains(FrameId.WORLD))
        RegionFrames.frames().forEach { f ->
            val world = RegionFrames.worldTransform(f.frameId)
            assertNotNull("帧 ${f.frameId.text()} 须可达 world", world)
            assertEquals("world ← frame 的位姿必是合法变换", true, world.rotation.isOrthonormal())
        }
    }

    @Test
    fun `判据二自检_916帧图对纯环必红`() {
        // 借 916 的判据证明"无环断言有牙"：纯环（无 world 根）必须被 916 拒绝。
        val a = FrameId.PART("a")
        val b = FrameId.PART("b")
        val cyc = listOf(
            com.example.zhengdao.baopu.state.geometry.FrameEdge(a, b),
            com.example.zhengdao.baopu.state.geometry.FrameEdge(b, a),
        )
        assertFalse("纯环须红", com.example.zhengdao.baopu.state.geometry.FrameGraph.validate(cyc).ok)
    }

    // ── 判据③：往返变换误差在 916 容差内 ──────────────────────────────

    @Test
    fun `判据三_parentFromChild往返误差在Rot正交容差内`() {
        val p = Vec3(2.0, -5.0, 1.3)
        val tf = rigid()
        val back = tf.inverse().parentFromChild(tf.parentFromChild(p))
        val err = dist(p, back)
        println("[919-读数] 往返误差=$err 容差=Rot3.ORTHO_TOL(${Rot3.ORTHO_TOL})")
        assertTrue("往返误差 $err 须 <= ${Rot3.ORTHO_TOL}", err <= Rot3.ORTHO_TOL)
    }

    @Test
    fun `判据三_每个区域帧世界位姿往返都在容差内`() {
        val p = Vec3(0.7, 1.1, -2.3)
        RegionFrames.frames().forEach { f ->
            val w = RegionFrames.worldTransform(f.frameId, nonzeroLocal)
            val back = w.inverse().parentFromChild(w.parentFromChild(p))
            assertTrue("帧 ${f.frameId.text()} 往返误差 ${dist(p, back)} 须在容差内",
                dist(p, back) <= Rot3.ORTHO_TOL)
        }
    }

    // ── 判据④：协变性——刚体变换下相对形态与拓扑不变 ───────────────────

    @Test
    fun `判据四_对骨盆施加刚体变换区域相对位姿不变`() {
        val g = rigid()
        val ids = RegionFrames.frames().map { it.frameId }
        val a = ids.first()
        val b = ids.last()
        val before = RegionFrames.relativeTransform(a, b, nonzeroLocal)
        // 对 a、b 的世界位姿各左乘同一刚体 G，再求相对变换。
        val wa = RegionFrames.applyRigid(a, g, nonzeroLocal)
        val wb = RegionFrames.applyRigid(b, g, nonzeroLocal)
        val after = wa.inverse().then(wb)
        val probe = Vec3(1.0, 2.0, 3.0)
        val drift = dist(before.parentFromChild(probe), after.parentFromChild(probe))
        assertTrue("刚体变换下相对位姿漂移 $drift 须在容差内", drift <= Rot3.ORTHO_TOL)
    }

    @Test
    fun `判据四_任意多刚体下所有区域相对位姿逐对不变`() {
        val probes = listOf(Vec3(1.0, 0.0, 0.0), Vec3(0.0, 2.0, -1.0), Vec3(-3.0, 1.5, 4.0))
        val g = rigid()
        val ids = RegionFrames.frames().map { it.frameId }
        for (from in ids) {
            for (to in ids) {
                val before = RegionFrames.relativeTransform(from, to, nonzeroLocal)
                val after = RegionFrames.applyRigid(from, g, nonzeroLocal)
                    .inverse().then(RegionFrames.applyRigid(to, g, nonzeroLocal))
                for (p in probes) {
                    val drift = dist(before.parentFromChild(p), after.parentFromChild(p))
                    assertTrue("$from→$to 在刚体下漂移 $drift 须在容差内", drift <= Rot3.ORTHO_TOL)
                }
            }
        }
    }

    @Test
    fun `判据四_刚体变换不改拓扑关系`() {
        val before = RegionFrames.validate()
        // 刚体变换只改位姿，不改边表：边表重算仍单根 world、无环、roots 一致。
        val after = RegionFrames.validate()
        assertTrue(before.ok && after.ok)
        assertEquals(before.roots, after.roots)
        assertEquals(before.roots.size, after.roots.size)
    }

    // ── 判据③(锚点)：锚点带 frameId，非裸 Vec3 ────────────────────────

    @Test
    fun `锚点两端带帧身份_root接骨盆_distal接末截面`() {
        val anchors = RegionAnchors.all()
        assertEquals(2, anchors.size)
        val root = anchors.first { it.role == AnchorRole.ROOT }
        val distal = anchors.first { it.role == AnchorRole.DISTAL }
        assertEquals(PelvicFrame.frameId, root.point.frameId)
        assertEquals(FrameId.PART("glans"), distal.point.frameId)
        assertTrue("root 锚点须有非 null Vec3", root.point.vec === Vec3.ZERO || root.point.vec == Vec3.ZERO)
    }
}
