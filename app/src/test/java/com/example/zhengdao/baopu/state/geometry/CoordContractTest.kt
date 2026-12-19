// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第九百一十六批 · G-1 空间坐标与变换契约：行为测试。
// 验收性质（派工单 §四）：① 同一刚体变换距离不变；② A/B 交换距离不变；
// ③ 旋转不改内部距离；④ parentFromChild 往返误差在既有容差内。
package com.example.zhengdao.baopu.state.geometry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class CoordContractTest {

    private fun dist(a: Vec3, b: Vec3): Double = (a - b).norm()

    private fun rotation(): Rot3 = checkNotNull(Rot3.fromAxisAngle(Vec3(1.0, 2.0, 3.0), 0.37))

    // ── 六件齐 ────────────────────────────────────────────────────────

    @Test
    fun `六件齐_身份变换位姿语境诊断轴角均可构造`() {
        assertEquals("world", FrameId.WORLD.text())
        assertNotNull(Transform3.IDENTITY)
        assertNotNull(Pose3.atOrigin(FrameId.BODY))
        assertNotNull(GeometryContext.DEFAULT)
        assertNotNull(RotationValidator.inspect(Rot3.IDENTITY))
        assertNotNull(RotationValidator.fromAxisAngle(Vec3.UNIT_Z, 0.1))
    }

    // ── 判据②：PointRef 而非泛型 Point3<TFrame> ───────────────────────

    @Test
    fun `PointRef_带帧身份而非泛型点`() {
        val p = PointRef(FrameId.PART("chest"), Vec3(1.0, 2.0, 3.0))
        assertEquals("part:chest", p.frameId.text())
        assertEquals(Vec3(1.0, 2.0, 3.0), p.vec)
    }

    @Test
    fun `FrameId_五类闭集_解析往返`() {
        val all = listOf(
            FrameId.WORLD, FrameId.BODY, FrameId.CAMERA,
            FrameId.PART("x"), FrameId.OBJECT("y"),
        )
        all.forEach { assertEquals(it.text(), FrameId.parse(it.text())?.text()) }
        assertNull(FrameId.parse("bogus"))
        assertNull(FrameId.parse("part:"))
    }

    // ── 验收①：同一刚体变换保持两点距离 ───────────────────────────────

    @Test
    fun `同一刚体变换_A与B距离不变`() {
        val a = Vec3(1.0, 2.0, 3.0)
        val b = Vec3(-4.0, 5.0, 1.5)
        val tf = Transform3(Vec3(10.0, -3.0, 7.0), rotation())
        assertEquals(dist(a, b), dist(tf.parentFromChild(a), tf.parentFromChild(b)), 1e-12)
    }

    // ── 验收③：旋转不改变刚体内部距离 ────────────────────────────────

    @Test
    fun `旋转不改变内部距离`() {
        val a = Vec3(1.0, 2.0, 3.0)
        val b = Vec3(2.0, 0.0, -1.0)
        val r = rotation()
        assertEquals(dist(a, b), dist(r.times(a), r.times(b)), 1e-12)
    }

    // ── 验收②：A、B 交换距离不变 ──────────────────────────────────────

    @Test
    fun `AB交换距离不变`() {
        val a = Vec3(3.0, -1.0, 2.0)
        val b = Vec3(0.5, 7.0, -4.0)
        assertEquals(dist(a, b), dist(b, a), 0.0)
    }

    // ── 验收④：parentFromChild 往返误差在既有容差内 ───────────────────

    @Test
    fun `往返变换误差在既有容差内`() {
        val p = Vec3(2.0, -5.0, 1.3)
        val tf = Transform3(Vec3(7.0, 2.0, -9.0), rotation())
        val back = tf.inverse().parentFromChild(tf.parentFromChild(p))
        assertTrue("往返误差 ${dist(p, back)} 应 <= Rot3.ORTHO_TOL", dist(p, back) <= Rot3.ORTHO_TOL)
    }

    @Test
    fun `串联变换等价于逐次变换`() {
        val p = Vec3(1.0, 2.0, 3.0)
        val t1 = Transform3(Vec3(1.0, 0.0, 0.0), rotation())
        val t2 = Transform3(Vec3(0.0, 4.0, 0.0), checkNotNull(Rot3.fromAxisAngle(Vec3.UNIT_Y, 0.8)))
        val direct = t1.then(t2).parentFromChild(p)
        val step = t1.parentFromChild(t2.parentFromChild(p))
        // 浮点结合律：预合成与逐次施加的运算顺序不同，末位可能有 1 ulp 差——用既有容差口径。
        assertTrue("串联与逐次差 ${dist(direct, step)} 应在既有容差内", dist(direct, step) <= Rot3.ORTHO_TOL)
    }

    // ── 判据⑦：两处改造示范逐位一致 ──────────────────────────────────

    @Test
    fun `CompoundProxy_worldPoint新旧逐位一致`() {
        val r = rotation()
        val offset = Vec3(3.0, -2.0, 8.0)
        val local = Vec3(0.7, 1.3, -0.2)
        val old = offset + r.times(local)                       // 旧式（原始表达式）
        val new = LocalTransform(offset, r).worldPoint(local)   // 新式（走 Transform3）
        assertEquals("逐位一致：x", old.x, new.x, 0.0)
        assertEquals("逐位一致：y", old.y, new.y, 0.0)
        assertEquals("逐位一致：z", old.z, new.z, 0.0)
    }

    @Test
    fun `CompoundProxy_适配器往返不改数值`() {
        val lt = LocalTransform(Vec3(1.0, 2.0, 3.0), rotation())
        assertEquals(lt, LocalTransform.fromTransform3(lt.asTransform3()))
    }

    @Test
    fun `JointChain_新旧换算逐位一致`() {
        val joint = JointSpec("j", 2.5, Vec3.UNIT_Z, JointLimit(-1.0, 1.0))
        val chain = JointChain(listOf(joint), rootPosCm = Vec3(1.0, 0.0, 0.0), rootRot = rotation())
        val pose = chain.pose(listOf(0.3))
        assertEquals(1, pose.joints.size)
        val applied = joint.limit.clamp(0.3)
        val jr = checkNotNull(Rot3.fromAxisAngle(joint.axis, applied))
        val nextRot = chain.rootRot * jr
        val oldP = chain.rootPosCm + nextRot.times(Vec3(joint.lengthCm, 0.0, 0.0))
        assertEquals("JointChain 逐位一致", oldP, pose.joints[0].worldPosCm)
    }

    // ── 1424：正交是 inverse 的前提（构造期不变量）───────────────────

    @Test
    fun `非正交旋转构造期被拒_不能进逆变换链`() {
        val skewed = Rot3(Vec3(1.0, 0.0, 0.0), Vec3(0.1, 1.0, 0.0), Vec3(0.0, 0.0, 1.0))
        assertFalse("负例前置：该旋转确实非正交", RotationValidator.isOrthonormal(skewed))
        val err = assertThrows(IllegalArgumentException::class.java) {
            Transform3(Vec3(1.0, 2.0, 3.0), skewed).inverse()
        }
        assertTrue("拒绝理由须点名正交", err.message?.contains("正交") == true)
        assertTrue("拒绝理由须点名 inverse 前提", err.message?.contains("inverse") == true)
        // 旧适配器与 copy 同走主构造器，不得绕过不变量。
        assertThrows(IllegalArgumentException::class.java) {
            Transform3.fromLocal(Vec3.ZERO, skewed)
        }
        assertThrows(IllegalArgumentException::class.java) {
            Transform3.IDENTITY.copy(rotation = skewed)
        }
    }

    @Test
    fun `反射缩放与NaN旋转同样被拒`() {
        val reflection = Rot3(Vec3.UNIT_X, Vec3.UNIT_Y, -Vec3.UNIT_Z)
        val scaled = Rot3(Vec3(2.0, 0.0, 0.0), Vec3.UNIT_Y, Vec3.UNIT_Z)
        val nan = Rot3(Vec3(Double.NaN, 0.0, 0.0), Vec3.UNIT_Y, Vec3.UNIT_Z)
        listOf(reflection, scaled, nan).forEach { bad ->
            assertFalse("负例前置：$bad 不是合法旋转", RotationValidator.isOrthonormal(bad))
            assertThrows(IllegalArgumentException::class.java) {
                Transform3(Vec3.ZERO, bad)
            }
        }
    }

    @Test
    fun `合法正交逆变换逐位一致_旧公式未变`() {
        val r = rotation()
        val offset = Vec3(7.0, -2.0, 1.5)
        val tf = Transform3(offset, r)
        val rt = Rot3(
            Vec3(r.ax.x, r.ay.x, r.az.x),
            Vec3(r.ax.y, r.ay.y, r.az.y),
            Vec3(r.ax.z, r.ay.z, r.az.z),
        )
        val expected = Transform3(rt.times(-offset), rt)
        val inv = tf.inverse()
        assertEquals("offset.x 逐位一致", expected.offset.x, inv.offset.x, 0.0)
        assertEquals("offset.y 逐位一致", expected.offset.y, inv.offset.y, 0.0)
        assertEquals("offset.z 逐位一致", expected.offset.z, inv.offset.z, 0.0)
        assertEquals("rotation.ax 逐位一致", expected.rotation.ax, inv.rotation.ax)
        assertEquals("rotation.ay 逐位一致", expected.rotation.ay, inv.rotation.ay)
        assertEquals("rotation.az 逐位一致", expected.rotation.az, inv.rotation.az)
        assertTrue("合法正交构造须通过", RotationValidator.isOrthonormal(tf.rotation))
    }

    // ── ⑤ 默认不静默修复 ──────────────────────────────────────────────

    @Test
    fun `RotationValidator_inspect默认不修复_诊断漂移但原样返回`() {
        val skewed = Rot3(
            Vec3(1.0, 0.0, 0.0),
            Vec3(0.1, 1.0, 0.0),  // 非正交：ay 与 ax 有分量
            Vec3(0.0, 0.0, 1.0),
        )
        val d = RotationValidator.inspect(skewed)
        assertFalse("非正交应被诊断", d.orthogonal)
        assertTrue("漂移量应 > 0", d.drift > 0.0)
        // 原对象未被改（Rot3 不可变）；诊断只读。
        assertEquals(Vec3(0.1, 1.0, 0.0), skewed.ay)
    }

    @Test
    fun `显式orthonormalized修复后通过既有判定`() {
        val skewed = Rot3(Vec3(1.0, 0.0, 0.0), Vec3(0.1, 1.0, 0.0), Vec3(0.0, 0.0, 1.0))
        assertFalse(skewed.isOrthonormal())
        val fixed = RotationValidator.orthonormalized(skewed)
        assertNotNull(fixed)
        assertTrue("修复后应正交", fixed!!.isOrthonormal())
    }

    @Test
    fun `反射矩阵行列式为负_右手系诊断红`() {
        val reflection = Rot3(Vec3.UNIT_X, Vec3.UNIT_Y, -Vec3.UNIT_Z)
        val d = RotationValidator.inspect(reflection)
        assertTrue(d.finite)
        assertFalse("反射不是右手系", d.rightHanded)
        assertFalse("整体判定红", d.ok)
        assertTrue(d.determinant < 0.0)
        // 反射矩阵各列仍单位正交 ⇒ 正交类漂移为 0；失败由行列式/右手系诊断承担。
        assertEquals(0.0, d.drift, 1e-12)
    }

    // ── ⑥ 零轴拒绝 ────────────────────────────────────────────────────

    @Test
    fun `零轴近零轴NaN与Inf经契约入口全部拒绝`() {
        val invalid = listOf(
            Vec3.ZERO,
            Vec3(1e-13, 0.0, 0.0),
            Vec3(Double.NaN, 0.0, 0.0),
            Vec3(Double.POSITIVE_INFINITY, 0.0, 0.0),
        )
        invalid.forEach { axis ->
            assertNull("axis=$axis 必须拒绝", RotationValidator.fromAxisAngle(axis, PI / 2))
        }
        assertNull(RotationValidator.fromAxisAngle(Vec3.UNIT_Z, Double.NaN))
        assertNull(RotationValidator.fromAxisAngle(Vec3.UNIT_Z, Double.POSITIVE_INFINITY))
    }

    // ── ① 父子关系防环 ────────────────────────────────────────────────

    @Test
    fun `父子关系_合法森林通过`() {
        val edges = listOf(
            FrameEdge(FrameId.WORLD, FrameId.BODY),
            FrameEdge(FrameId.BODY, FrameId.PART("chest")),
            FrameEdge(FrameId.WORLD, FrameId.CAMERA),
        )
        assertTrue(FrameGraph.validate(edges).ok)
    }

    @Test
    fun `父子关系_成环必红`() {
        val a = FrameId.PART("a")
        val b = FrameId.PART("b")
        val edges = listOf(
            FrameEdge(FrameId.WORLD, a),
            FrameEdge(a, b),
            FrameEdge(b, a), // 回指成环，且 a 已有父 → 多重父先红
        )
        assertFalse(FrameGraph.validate(edges).ok)
    }

    @Test
    fun `父子关系_纯环无world根必红`() {
        val a = FrameId.PART("a")
        val b = FrameId.PART("b")
        assertFalse(FrameGraph.validate(listOf(FrameEdge(a, b), FrameEdge(b, a))).ok)
    }

    // ── Pose3 不重复定义 Transform3 ───────────────────────────────────

    @Test
    fun `Pose3_换算委托内嵌变换`() {
        val tf = Transform3(Vec3(5.0, 0.0, 0.0), rotation())
        val pose = Pose3(FrameId.BODY, tf)
        assertEquals(tf.parentFromChild(Vec3(1.0, 2.0, 3.0)), pose.toParent(Vec3(1.0, 2.0, 3.0)))
    }

    // ── ④ 单位唯一 cm ─────────────────────────────────────────────────

    @Test
    fun `GeometryContext_单位唯一cm_缺省语境有效`() {
        assertEquals("单位闭集只有 CM", 1, LengthUnit.entries.size)
        val ctx = GeometryContext.DEFAULT
        assertTrue(ctx.unit == LengthUnit.CM)
        assertNotNull(ctx.tolerance)
    }
}
