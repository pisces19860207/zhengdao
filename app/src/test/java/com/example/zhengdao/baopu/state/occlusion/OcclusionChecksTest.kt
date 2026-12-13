// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百六十一批 · 遮挡三判定的行为单测（R1/R2/R3/R5）。
//
// 期望值全部手算写在这里，不从被测实现取常量自证；几何摆位在 OcclusionFixtures。
// F2/F3 以「夹具」形态常驻：F2 = 缺侧的 PARTIAL 必须构造不出来；F3 = 树后的人脸不可见。
package com.example.zhengdao.baopu.state.occlusion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class OcclusionChecksTest {

    // ── R5 用例一：树后的人（脸不可见）──────────────────────────────

    @Test
    fun `树后的人_整颗人头判不可见且遮挡者是树`() {
        val (target, viewpoint) = OcclusionFixtures.behindTree()
        val verdict = OcclusionChecks.visibilityTier(target, viewpoint)
        assertEquals(VisibilityTier.HIDDEN, verdict.tier)
        assertNull("不可见没有露侧可言", verdict.exposedSide)
        assertNull("不可见没有剪影边界", verdict.silhouette)

        val occluders = OcclusionChecks.occluderOf(target, viewpoint)
        assertEquals("只该有树一个遮挡者", listOf("树"), occluders.map { it.occluder.id })
        assertEquals("三个采样部位全被挡", 3, occluders.single().blockedSamples)
    }

    /** F3 夹具：树后的人「脸」这个部位，必须单独判为不可见——脸被判可见就会红。 */
    @Test
    fun `F3_树后的人脸不可见`() {
        val faceOnly = OcclusionTarget("脸", listOf(OcclusionFixtures.face))
        val (_, viewpoint) = OcclusionFixtures.behindTree()
        assertEquals(
            "树挡住脸的视线：脸必须判不可见（F3）",
            VisibilityTier.HIDDEN,
            OcclusionChecks.visibilityTier(faceOnly, viewpoint).tier,
        )
    }

    // ── R5 用例二：门框挡半边（露右侧）──────────────────────────────

    @Test
    fun `门框挡半边_部分可见且露右侧并给剪影`() {
        val (target, viewpoint) = OcclusionFixtures.behindDoorFrame()
        val verdict = OcclusionChecks.visibilityTier(target, viewpoint)
        assertEquals(VisibilityTier.PARTIAL, verdict.tier)
        assertEquals("门框只挡左肩，露出的是右侧", ExposedSide.RIGHT, verdict.exposedSide)

        val edge = verdict.silhouette
        assertTrue("部分可见必须给剪影边界（R3）", edge != null)
        assertEquals(ExposedSide.RIGHT, edge!!.exposedSide)
        assertEquals("可见两部位（脸+右肩）", 2, edge.visibleSamples)
        assertEquals("被挡一部位（左肩）", 1, edge.hiddenSamples)

        val occluders = OcclusionChecks.occluderOf(target, viewpoint)
        assertEquals(listOf("门框"), occluders.map { it.occluder.id })
        assertEquals("只挡到左肩一个采样部位", 1, occluders.single().blockedSamples)

        // ③ silhouetteEdge 的公开入口与 verdict 内的一致
        val viaApi = OcclusionChecks.silhouetteEdge(target, viewpoint)
        assertTrue(viaApi != null)
        assertEquals(edge.exposedSide, viaApi!!.exposedSide)
    }

    // ── R5 用例三：完全可见（无遮挡者）──────────────────────────────

    @Test
    fun `完全可见_无遮挡者时判可见且无侧无剪影`() {
        val (target, viewpoint) = OcclusionFixtures.fullyVisible()
        val verdict = OcclusionChecks.visibilityTier(target, viewpoint)
        assertEquals(VisibilityTier.VISIBLE, verdict.tier)
        assertNull("全露没有哪一侧", verdict.exposedSide)
        assertNull("全露没有剪影", verdict.silhouette)
        assertTrue("没有遮挡者", OcclusionChecks.occluderOf(target, viewpoint).isEmpty())
        assertNull("没有剪影边界", OcclusionChecks.silhouetteEdge(target, viewpoint))
    }

    // ── R2 三档＋必给侧 ────────────────────────────────────────────

    @Test
    fun `R2_可见三档恰好三档`() {
        assertEquals(3, VisibilityTier.entries.size)
        assertEquals(VisibilityTier.VISIBLE, VisibilityTier.entries[0])
        assertEquals(VisibilityTier.PARTIAL, VisibilityTier.entries[1])
        assertEquals(VisibilityTier.HIDDEN, VisibilityTier.entries[2])
    }

    /** F2 夹具：缺侧的「部分可见」构造当场抛异常——判据从类型层就咬死。 */
    @Test
    fun `F2_缺侧的PARTIAL构造必须抛异常`() {
        val ex = assertThrows(IllegalArgumentException::class.java) {
            VisibilityVerdict(VisibilityTier.PARTIAL, null, null)
        }
        assertTrue("必须点名缺侧", ex.message!!.contains("露哪侧"))
    }

    @Test
    fun `F2_有侧无剪影的PARTIAL也必须抛异常`() {
        assertThrows(IllegalArgumentException::class.java) {
            VisibilityVerdict(VisibilityTier.PARTIAL, ExposedSide.RIGHT, null)
        }
    }

    @Test
    fun `R2_可见与不可见不许带露侧`() {
        assertThrows(IllegalArgumentException::class.java) {
            VisibilityVerdict(VisibilityTier.VISIBLE, ExposedSide.RIGHT, null)
        }
        assertThrows(IllegalArgumentException::class.java) {
            VisibilityVerdict(VisibilityTier.HIDDEN, ExposedSide.LEFT, null)
        }
    }

    /**
     * R2 fail-closed：只露脸（side=null）、其余被挡 —— 说不出露哪侧，
     * 绝不许硬凑一个"部分可见"，必须降级为不可见。
     */
    @Test
    fun `R2_只露脸说不出侧时fail_closed判不可见`() {
        // 人只保留脸与左肩：门框挡左肩、不挡脸
        val target = OcclusionTarget("半身", listOf(OcclusionFixtures.face, OcclusionFixtures.leftShoulder))
        val (_, viewpoint) = OcclusionFixtures.behindDoorFrame()
        val verdict = OcclusionChecks.visibilityTier(target, viewpoint)
        assertFalse("露的只有脸（无侧），不许返回部分可见", verdict.tier == VisibilityTier.PARTIAL)
        assertEquals("说不出露哪侧就降级为不可见", VisibilityTier.HIDDEN, verdict.tier)
    }

    // ── R1 occluderOf：可多个＋按遮挡比例排序 ─────────────────────

    @Test
    fun `R1_多个遮挡者按遮挡比例从高到低排`() {
        val target = OcclusionFixtures.person()
        // 小盒子只挡脸；大树挡全部三个人
        val smallBlocker = Occluder("小挡板", com.example.zhengdao.baopu.state.geometry.Box(
            com.example.zhengdao.baopu.state.geometry.Vec3(0.0, 0.0, 50.0),
            com.example.zhengdao.baopu.state.geometry.Vec3(5.0, 5.0, 2.0),
        ))
        val viewpoint = OcclusionFixtures.viewpoint(listOf(smallBlocker, OcclusionFixtures.tree))
        val shares = OcclusionChecks.occluderOf(target, viewpoint)
        assertEquals("两个遮挡者都在表里", listOf("树", "小挡板"), shares.map { it.occluder.id })
        assertTrue("大树比例高于小挡板", shares[0].shareMilli > shares[1].shareMilli)
        assertEquals(3, shares[0].blockedSamples)
        assertEquals(1, shares[1].blockedSamples)
        // 排序按比例降序，绝不按传入顺序
        assertTrue(shares[0].shareMilli >= shares[1].shareMilli)
    }

    @Test
    fun `R1_没挡到任何部位的遮挡者不进表`() {
        val target = OcclusionFixtures.person()
        // 一个偏到天际的盒，什么也挡不住
        val faraway = Occluder("远处盒", com.example.zhengdao.baopu.state.geometry.Box(
            com.example.zhengdao.baopu.state.geometry.Vec3(1000.0, 1000.0, 50.0),
            com.example.zhengdao.baopu.state.geometry.Vec3(2.0, 2.0, 2.0),
        ))
        val viewpoint = OcclusionFixtures.viewpoint(listOf(faraway))
        assertTrue(OcclusionChecks.occluderOf(target, viewpoint).isEmpty())
    }
}
