// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百六十一批 · 遮挡三判定：谁挡、露多少/露哪侧、剪影边界。
//
// ══ R4 复用 655 射线：本文件唯一的求交入口是 sightBlocked()，它只做一件事——
//    把"眼睛→采样点"这段视线做成 655 的细胶囊 Capsule，再交给 655 的 Gjk.distance 求交。
//    本包不含第二套相交算法：没有线段-球/线段-盒的解析式、没有 AABB、没有三角形遍历。
//    源码门禁（OcclusionSourceAssertTest）扫本文件确认"所有相交只有这一处、且必走 Gjk"。
//
// ══ 三档就够：visibilityTier 只吐 VisibilityVerdict(可见/部分/不可见)，不吐连续比例当档。
//    比例只用来给 occluderOf 排序与决定三档，不对外冒充第四档。
//
// ══ "部分可见"必给侧：露侧从"未被挡的采样部位的 side"推出；推不出来就 fail-closed
//    判 HIDDEN（宁可说看不见，也不说一句没有方向的"部分可见"）。
package com.example.zhengdao.baopu.state.occlusion

import com.example.zhengdao.baopu.state.geometry.Capsule
import com.example.zhengdao.baopu.state.geometry.Gjk
import com.example.zhengdao.baopu.state.geometry.Vec3

internal object OcclusionChecks {

    /**
     * 视线胶囊半径（655 Capsule 的形状参数，不是新几何）。
     *
     * 取一个正的小半径：GJK 对"零半径线段"在共线退化时支撑域不稳；细胶囊把它抬成
     * 有体积的凸体，判定仍走 655 的 ZERO_NORM_SQ 接触口径。半径本身不进档位读数。
     */
    private const val SIGHT_RADIUS_CM: Double = 0.05

    // ── ① 谁挡住了它 ────────────────────────────────────────────────

    /**
     * 遮挡者列表，可多个，按遮挡比例从高到低排；比例相同按 id 稳定。
     *
     * 只收真正挡住至少一个采样部位的遮挡者（比例 > 0）；完全没挡到的不进表。
     */
    internal fun occluderOf(
        target: OcclusionTarget,
        viewpoint: OcclusionViewpoint,
    ): List<OccluderShare> {
        val total = target.samples.size
        return viewpoint.candidates
            .map { occluder ->
                val blocked = target.samples.count { sample -> sightBlocked(viewpoint.eye, sample.point, occluder) }
                OccluderShare(occluder, blocked, total)
            }
            .filter { it.blockedSamples > 0 }
            .sortedWith(compareByDescending<OccluderShare> { it.shareMilli }.thenBy { it.occluder.id })
    }

    // ── ② 露多少 + 必给露哪侧 ──────────────────────────────────────

    /**
     * 可见三档；"部分可见"时必带露侧与剪影，否则构造守卫直接拒绝（见 VisibilityVerdict）。
     *
     * 判定口径：
     *  - 所有采样部位被挡 ⇒ HIDDEN；
     *  - 没有采样部位被挡 ⇒ VISIBLE（全露，无侧可言）；
     *  - 有露有挡 ⇒ 露侧 = 露出的采样部位里第一个有 side 的那个。
     *    露出的全是无 side 的部位（例如只有脸）⇒ 说不出侧 ⇒ fail-closed 判 HIDDEN。
     */
    internal fun visibilityTier(
        target: OcclusionTarget,
        viewpoint: OcclusionViewpoint,
    ): VisibilityVerdict {
        val visible = ArrayList<SamplePoint>()
        val hidden = ArrayList<SamplePoint>()
        for (sample in target.samples) {
            val blocked = viewpoint.candidates.any { occluder -> sightBlocked(viewpoint.eye, sample.point, occluder) }
            if (blocked) hidden += sample else visible += sample
        }
        return when {
            visible.isEmpty() -> VisibilityVerdict(VisibilityTier.HIDDEN, null, null)
            hidden.isEmpty() -> VisibilityVerdict(VisibilityTier.VISIBLE, null, null)
            else -> {
                val side = visible.firstOrNull { it.side != null }?.side
                    ?: return VisibilityVerdict(VisibilityTier.HIDDEN, null, null)
                VisibilityVerdict(
                    tier = VisibilityTier.PARTIAL,
                    exposedSide = side,
                    silhouette = edgeBetween(visible, hidden, side),
                )
            }
        }
    }

    // ── ③ 部分可见给剪影 ────────────────────────────────────────────

    /**
     * 部分可见时的剪影边界；可见/不可见返回 null（没有边界可言）。
     *
     * 边界取两区质心的连线：露区质心 → 挡区质心。质心只是 Vec3 的加和/除法（655 提供），
     * 不是新的求交算法。确定性：输入顺序固定 ⇒ 质心逐位相同。
     */
    internal fun silhouetteEdge(
        target: OcclusionTarget,
        viewpoint: OcclusionViewpoint,
    ): SilhouetteEdge? = visibilityTier(target, viewpoint).silhouette

    private fun edgeBetween(
        visible: List<SamplePoint>,
        hidden: List<SamplePoint>,
        side: ExposedSide,
    ): SilhouetteEdge = SilhouetteEdge(
        exposedSide = side,
        from = centroid(visible.map { it.point }),
        to = centroid(hidden.map { it.point }),
        visibleSamples = visible.size,
        hiddenSamples = hidden.size,
    )

    private fun centroid(points: List<Vec3>): Vec3 {
        var acc = Vec3.ZERO
        for (p in points) acc = acc + p
        return acc / points.size.toDouble()
    }

    // ── 唯一求交入口（R4）────────────────────────────────────────────

    /**
     * 眼睛到采样点这段视线，是否被该遮挡者挡住。
     *
     * 本包**唯一**的相交判定：细胶囊 + 655 的 Gjk.distance。禁止在这里写第二套几何——
     * 光线参数式、线段-球/盒解析式、AABB/三角形遍历都不许出现。改这一句须同步门禁与夹具。
     */
    private fun sightBlocked(eye: Vec3, sample: Vec3, occluder: Occluder): Boolean {
        val sight = Capsule(a = eye, b = sample, radius = SIGHT_RADIUS_CM)
        return Gjk.distance(sight, occluder.shape).intersecting
    }
}
