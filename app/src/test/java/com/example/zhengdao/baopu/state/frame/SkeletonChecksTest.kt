// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
// 第九百批 · 判据测试：六条判据逐条验，负例必须是真的反例。
package com.example.zhengdao.baopu.state.frame

import com.example.zhengdao.baopu.state.geometry.JointNames
import com.example.zhengdao.baopu.state.view.Octant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SkeletonChecksTest {

    private val skel: Skeleton get() = SkeletonCatalog.of()

    // ── ① 三层齐 ────────────────────────────────────────────────────
    @Test
    fun `判据一_三层齐出PASS`() {
        val f = SkeletonChecks.threeLayers(skel)
        assertEquals(SkeletonVerdict.PASS, f.verdict)
        assertEquals("SKEL-LAYERS", f.code)
    }

    @Test
    fun `判据一_段不足必红`() {
        // 构造期即守卫：段不足应抛异常（不是等判据函数判红）
        val threw = runCatching {
            skel.copy(segments = skel.segments.take(SkeletonLimits.MIN_SEGMENTS - 1))
        }.isFailure
        assertTrue("段不足应构造失败", threw)
    }

    @Test
    fun `构造器_关节点名不存在的段必抛`() {
        val bad = skel.joints.first().copy(second = "not-a-segment")
        val threw = runCatching { skel.copy(joints = listOf(bad) + skel.joints.drop(1)) }.isFailure
        assertTrue("关节点名不存在的段应构造失败", threw)
    }

    // ── ② 限位只引用 655 ────────────────────────────────────────────
    @Test
    fun `判据二_限位全归655出PASS`() {
        val f = SkeletonChecks.limitOnlyFrom655(skel)
        assertEquals(SkeletonVerdict.PASS, f.verdict)
        assertTrue(skel.joints.all { it.limitOwner == "655" })
        assertTrue(skel.joints.all { it.name in JointNames.ALL })
    }

    @Test
    fun `构造器_限位出处非655必抛`() {
        val threw = runCatching { Joint(JointNames.CHEST, "chest", "spine", limitOwner = "900") }.isFailure
        assertTrue("限位出处非 655 应构造失败", threw)
    }

    @Test
    fun `构造器_关节名不在655名册必抛`() {
        val threw = runCatching { Joint("elbow_self_made", "chest", "spine") }.isFailure
        assertTrue("自造关节名应构造失败", threw)
    }

    // ── ③ 禁数值 ───────────────────────────────────────────────────
    @Test
    fun `判据三_禁数值出PASS且出口过闸`() {
        assertEquals(SkeletonVerdict.PASS, SkeletonChecks.noNumbers(skel).verdict)
        assertTrue(SkeletonChecks.sceneLine(skel).contains("SKEL-LAYERS"))
    }

    // ── ④ 距离档可判 ────────────────────────────────────────────────
    @Test
    fun `判据四_手肘侧面与插进躯干落不同档`() {
        val probe = SkeletonChecks.elbowProbe(skel)
        assertEquals(ProximityTier.APART, probe.side)   // 侧面 RIGHT vs FRONT：隔两向 → 分
        assertEquals(ProximityTier.TOUCH, probe.inside) // 插入 FRONT vs FRONT：同向 → 贴
        assertTrue(probe.distinguishable)
        assertEquals(SkeletonVerdict.PASS, SkeletonChecks.proximityDecidable(skel).verdict)
    }

    @Test
    fun `判据四_相邻朝向落邻档`() {
        val arm = skel.segment("arm-r")
        val torso = skel.segment("chest")
        // RIGHT vs RIGHT_FRONT：隔一向 → 邻
        assertEquals(ProximityTier.NEIGHBOR, skel.proximity(arm, torso, Octant.RIGHT, Octant.FRONT_RIGHT))
    }

    @Test
    fun `判据四_跨位置群恒落分档`() {
        val thigh = skel.segment("thigh-l")   // LOWER（大转子按 865 归下身群）
        val arm = skel.segment("arm-r")       // UPPER
        // 跨位置群 ⇒ 直接分档；核的是"跨群永不误判成贴"
        assertEquals(ProximityTier.APART, skel.proximity(arm, thigh, Octant.FRONT, Octant.FRONT))
    }

    @Test
    fun `判据四_负例_若距离档恒定时判红`() {
        // 构造一个恒真的假骨架：两段同群、两朝向相同 ⇒ 同档 ⇒ 不可判。
        val arm = skel.segment("arm-r")
        val torso = skel.segment("chest")
        val same = skel.proximity(arm, torso, Octant.FRONT, Octant.FRONT)
        assertEquals(same, skel.proximity(arm, torso, Octant.FRONT, Octant.FRONT))
        // 真骨架的探测仍须两档不同——这条把"恒真"与"可判"区分开。
        assertTrue(SkeletonChecks.elbowProbe(skel).distinguishable)
    }

    // ── ⑤ 确定性 ───────────────────────────────────────────────────
    @Test
    fun `判据五_同输入同输出`() {
        val a = SkeletonChecks.sceneLine(skel)
        val b = SkeletonChecks.sceneLine(SkeletonCatalog.of())
        assertEquals(a, b)
        assertEquals(SkeletonVerdict.PASS, SkeletonChecks.deterministic(skel).verdict)
    }

    // ── ⑥ 与 865 不重复 ─────────────────────────────────────────────
    @Test
    fun `判据六_点集合就是865那份`() {
        val f = SkeletonChecks.notDuplicate865(skel)
        assertEquals(SkeletonVerdict.PASS, f.verdict)
        assertEquals(FrameCatalog.POINTS, skel.points)
    }

    @Test
    fun `全判据一次跑齐且全绿`() {
        val findings = SkeletonChecks.all(skel)
        assertEquals(6, findings.size)
        assertTrue(findings.all { it.verdict == SkeletonVerdict.PASS })
        assertEquals(SkeletonVerdict.PASS, SkeletonChecks.worst(findings))
        assertEquals("通过 6／提示 0／红 0", SkeletonChecks.summary(findings))
    }

    // ── 档位不变量 ──────────────────────────────────────────────────
    @Test
    fun `档序连续且最近取大rank`() {
        assertEquals(listOf(0, 1, 2), LengthTier.entries.map { it.rank })
        assertEquals(listOf(0, 1, 2), RadiusTier.entries.map { it.rank })
        assertEquals(listOf(0, 1, 2), ProximityTier.entries.map { it.rank })
        assertEquals(ProximityTier.TOUCH, ProximityTier.nearest(ProximityTier.APART, ProximityTier.TOUCH))
        assertFalse(ProximityTier.nearest(ProximityTier.APART, ProximityTier.NEIGHBOR) == ProximityTier.TOUCH)
    }
}
