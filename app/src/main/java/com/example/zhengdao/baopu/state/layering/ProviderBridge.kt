// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百五十九批 · 内部 3D 真值／外部 2D 呈现（分层原则）· 已交付判据的接线桥。
//
// 只有 READY 的三项走这里，且只走**正向**：先由 3D 真值包出两个真值量，缺项即原样下传；
// 两量都有据才调已交付的判据本体（860 视点投影 / 666 轮廓比值 / 860 四件输出的遮挡侧）：
//   · 视线方向（860）   ← 场景格位（位置）＋ 视点朝向（朝向）
//   · 轮廓/侧影（666）  ← 形体高度场（几何，660）＋ 姿态（朝向）
//   · 遮挡关系（861）   ← 861 遮挡结论（遮挡）＋ 场景格位（位置）
// 814 切面、830 投影显著度**未交付**：本文件不写一个字的占位实现，留给 ProjectionKind.NOT_READY。
//
// 本文件不 import 任何几何求解器包（655/686/741/742/790/795/861 的求解器都不 import），
// 只读已交付判据的输出——整包零求解器 import，源码门禁会扫。
package com.example.zhengdao.baopu.state.layering

import com.example.zhengdao.baopu.body.HeightFieldSource
import com.example.zhengdao.baopu.body.Silhouette
import com.example.zhengdao.baopu.body.SilhouettePosition
import com.example.zhengdao.baopu.body.SilhouettePosture
import com.example.zhengdao.baopu.body.SilhouetteThresholds
import com.example.zhengdao.baopu.body.SilhouetteVerdict
import com.example.zhengdao.baopu.state.view.NodeRef
import com.example.zhengdao.baopu.state.view.OcclusionClaim
import com.example.zhengdao.baopu.state.view.Projection
import com.example.zhengdao.baopu.state.view.SceneNodes
import com.example.zhengdao.baopu.state.view.ViewChecks
import com.example.zhengdao.baopu.state.view.Viewpoint

internal object ProviderBridge {

    /**
     * 860 视线方向：位置取自场景图格位、朝向取视点朝向；两项都有据才调 860 投影。
     *
     * 视点锚点没落场景图、格位装订不上、取景目标没落格位 ⇒ 位置真值 Absent ⇒ 整条 Absent，
     * 860 投影一次都不调（不把漂浮坐标当读数）。
     */
    fun sightDirection860(viewpoint: Viewpoint, scene: SceneNodes, target: NodeRef): ProjectionReading {
        val anchored = scene.holds(viewpoint.anchor) && scene.cellOf(viewpoint.anchor) == viewpoint.at
        val targetCell = scene.cellOf(target)?.takeIf { scene.canCarryPosition(target) }
        val positionReading = if (anchored && targetCell != null) {
            TruthReading.Present(targetCell.label)
        } else {
            TruthReading.Absent(positionAbsentWhy(anchored, targetCell == null))
        }
        val truth = TruthBundle.of(
            TruthQuantity.POSITION to TruthEntry(TruthProvider.VIEW_860, positionReading),
            TruthQuantity.ORIENTATION to TruthEntry(TruthProvider.VIEW_860, TruthReading.Present(viewpoint.facing.label)),
        )
        return ProjectionChecks.project(ProjectionKind.SIGHT_DIRECTION, truth) { _, _ ->
            val from = requireNotNull(scene.cellOf(viewpoint.anchor))
            val to = requireNotNull(targetCell)
            CriterionOutcome.Word(Projection.projected(viewpoint, from, to).visibility.label)
        }
    }

    /**
     * 666 轮廓/侧影：几何真值＝形体高度场（660），朝向真值＝姿态；两项都有据才调 666 比值模型。
     *
     * 高度场读数非有限或为负 ⇒ 几何真值 Absent ⇒ 整条 Absent，666 一次都不调（否则它会抛）。
     * 666 自己拒绝（未测面料／缺阈值表）⇒ 原样 Refused，不出档位词。
     */
    fun silhouette666(
        heightField: HeightFieldSource,
        fabricName: String,
        position: SilhouettePosition,
        posture: SilhouettePosture,
        thresholds: SilhouetteThresholds = SilhouetteThresholds.DEFAULT,
    ): ProjectionReading {
        val bumpHeightCm = heightField.bumpHeightCm(position)
        val geometryReading = if (bumpHeightCm.isFinite() && bumpHeightCm >= 0.0) {
            TruthReading.Present("形轨高度场")
        } else {
            TruthReading.Absent("高度场读数非法（非有限或为负）")
        }
        val truth = TruthBundle.of(
            TruthQuantity.GEOMETRY to TruthEntry(TruthProvider.BODY_660, geometryReading),
            TruthQuantity.ORIENTATION to TruthEntry(TruthProvider.BODY_660, TruthReading.Present(posture.label)),
        )
        return ProjectionChecks.project(ProjectionKind.SILHOUETTE, truth) { _, _ ->
            when (val verdict = Silhouette.grade(bumpHeightCm, fabricName, position, posture, thresholds)) {
                is SilhouetteVerdict.Graded -> CriterionOutcome.Word(verdict.tier.label)
                is SilhouetteVerdict.Refused -> CriterionOutcome.Refused(verdict.sentence)
            }
        }
    }

    /**
     * 遮挡关系：遮挡真值＝861 遮挡结论（null＝还没判，Absent），位置真值＝场景格位；
     * 两项都有据才调 860 的四件输出（[ViewChecks.report]），按 occludedBy 是否为空出词。
     *
     * 861 结论传入 null（未判）⇒ 遮挡真值 Absent ⇒ 整条 Absent，不把「没判」说成「无遮挡」。
     */
    fun occlusionRelation861(
        viewpoint: Viewpoint,
        scene: SceneNodes,
        target: NodeRef,
        claims: List<OcclusionClaim>?,
    ): ProjectionReading {
        val anchored = scene.holds(viewpoint.anchor) && scene.cellOf(viewpoint.anchor) == viewpoint.at
        val targetCell = scene.cellOf(target)?.takeIf { scene.canCarryPosition(target) }
        val positionReading = if (anchored && targetCell != null) {
            TruthReading.Present(targetCell.label)
        } else {
            TruthReading.Absent(positionAbsentWhy(anchored, targetCell == null))
        }
        val occlusionReading = if (claims == null) {
            TruthReading.Absent("未提供 861 遮挡结论（未判不等于无遮挡）")
        } else {
            TruthReading.Present("遮挡结论${claims.size}条")
        }
        val truth = TruthBundle.of(
            TruthQuantity.OCCLUSION to TruthEntry(TruthProvider.OCCLUSION_861, occlusionReading),
            TruthQuantity.POSITION to TruthEntry(TruthProvider.VIEW_860, positionReading),
        )
        return ProjectionChecks.project(ProjectionKind.OCCLUSION_RELATION, truth) { _, _ ->
            val report = ViewChecks.report(viewpoint, scene, listOf(target), claims.orEmpty())
            val projection = report.projections.firstOrNull { it.target == target }
                ?: return@project CriterionOutcome.Refused("860 未给出该目标的四件输出")
            CriterionOutcome.Word(if (projection.occludedBy.isEmpty()) "无遮挡" else "有遮挡")
        }
    }

    private fun positionAbsentWhy(anchorOk: Boolean, targetMissing: Boolean): String = when {
        !anchorOk -> "视点锚点未落场景图或格位装订不上（位置缺项）"
        targetMissing -> "取景目标未落场景图格位（位置缺项）"
        else -> "场景格位不可用（位置缺项）"
    }
}
