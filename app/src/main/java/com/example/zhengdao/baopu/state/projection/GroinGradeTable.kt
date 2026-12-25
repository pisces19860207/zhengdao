// GZAG · 抱朴 · :policy · 第875批（2026-12-25）· 原创纯判定。
//
// 外观隆起 0–3 的档位组合表（○ 设定：875 派工单＋工程假设，无实测系数、无 cm/角度）。
// 硬约束：本体形状档位标签（814/810）不进本表算术，杜绝「由本体直接推外观」。
package com.example.zhengdao.baopu.state.projection

import com.example.zhengdao.baopu.body.ClothClingTier
import com.example.zhengdao.baopu.body.ClothDrapeTier
import com.example.zhengdao.baopu.state.garment.Tightness

/** 覆盖贴合档：由 687 材质档＋裤型＋叠层推出，档名不新造几何量。 */
internal enum class CoverFit(val label: String) { BARE("无层"), LOOSE("松"), CONTOUR("贴"), COMPRESS("压") }

internal object GroinGradeTable {

    /** 覆盖贴合档：只由 B 侧驱动，裤型缺失时返回 null（不猜）。 */
    fun coverFit(mode: GroinMode, e: GroinEvidence): CoverFit? = when (mode) {
        GroinMode.BARE -> CoverFit.BARE
        GroinMode.UNDERWEAR -> e.underwearCover.knownOrNull()?.let { underwearFitOf(it) }
        GroinMode.OUTERWEAR -> outerwearFitOf(e)
    }

    private fun outerwearFitOf(e: GroinEvidence): CoverFit? {
        val pants = e.groinPants.knownOrNull() ?: return null
        val layers = e.groinLayers.knownOrNull() ?: return null
        val fabric = e.groinFabric.knownOrNull() ?: return null
        return fitOf(pants, layers, fabric, e.groinSeam.knownOrNull())
    }

    private fun underwearFitOf(u: UnderwearCover): CoverFit {
        var fit = when (u.tightness) {
            Tightness.TIGHT -> CoverFit.COMPRESS
            Tightness.LOOSE -> CoverFit.LOOSE
            else -> CoverFit.CONTOUR
        }
        if (u.fabric.cling == ClothClingTier.ON || u.fabric.wetFilm >= 2) fit = tighter(fit)
        if (u.fabric.drape == ClothDrapeTier.LOOSE && u.tightness != Tightness.TIGHT) fit = looser(fit)
        if (u.seam.lifted && fit == CoverFit.CONTOUR) fit = CoverFit.COMPRESS
        return fit
    }

    private fun fitOf(
        pants: PantsSpec,
        layers: LayersSpec,
        fabric: FabricSpecRef,
        seam: SeamSpec?,
    ): CoverFit {
        val anyTight = layers.innerTightness == Tightness.TIGHT || layers.outerTightness == Tightness.TIGHT
        val base = baseFitOf(pants, layers, anyTight)
        return applyFabric(base, fabric, anyTight, seam?.lifted == true)
    }

    private fun baseFitOf(pants: PantsSpec, layers: LayersSpec, anyTight: Boolean): CoverFit {
        val bothTight = layers.innerTightness == Tightness.TIGHT && layers.outerTightness == Tightness.TIGHT
        return when {
            pants.cut == PantsCut.WIDE || pants.cut == PantsCut.CARGO ->
                if (anyTight) CoverFit.CONTOUR else CoverFit.LOOSE
            pants.cut == PantsCut.TIGHT || bothTight -> CoverFit.COMPRESS
            else -> CoverFit.CONTOUR
        }
    }

    private fun applyFabric(
        base: CoverFit,
        fabric: FabricSpecRef,
        anyTight: Boolean,
        seamLifted: Boolean,
    ): CoverFit {
        var fit = base
        if (fabric.cling == ClothClingTier.ON || fabric.wetFilm >= 2) fit = tighter(fit)
        if (fabric.drape == ClothDrapeTier.LOOSE && !anyTight) fit = looser(fit)
        if (seamLifted && fit == CoverFit.CONTOUR) fit = CoverFit.COMPRESS
        return fit
    }

    private fun tighter(fit: CoverFit): CoverFit = when (fit) {
        CoverFit.LOOSE -> CoverFit.CONTOUR
        CoverFit.CONTOUR -> CoverFit.COMPRESS
        else -> fit
    }

    private fun looser(fit: CoverFit): CoverFit = when (fit) {
        CoverFit.COMPRESS -> CoverFit.CONTOUR
        CoverFit.CONTOUR -> CoverFit.LOOSE
        else -> fit
    }

    /** 三档分别给：裸／内裤／外裤各出 0–3 与依据。 */
    fun gradeMode(
        mode: GroinMode,
        fit: CoverFit,
        poseRank: Int,
        state: ErectState?,
        fatDir: FatDirection?,
        thermal: ThermalTightness?,
    ): GroinBulge {
        var level = poseRank
        if (fit == CoverFit.COMPRESS && state != null && state != ErectState.SOFT) level += 1
        if (state == ErectState.HARD && fit != CoverFit.LOOSE) level += 1
        if (fatDir == FatDirection.MORE_BULGE) level += 1
        if (fatDir == FatDirection.SMOOTH) level -= 1
        if (thermal == ThermalTightness.HOT_LOOSE && poseRank >= 2) level += 1
        if (thermal == ThermalTightness.COLD_TIGHT && poseRank <= 1) level -= 1
        return GroinBulge.of(level.coerceIn(0, 3))
    }

    /** groinCover 形：由贴合档＋姿态＋状态推出四档之一。 */
    fun coverShape(
        fit: CoverFit,
        pose: GroinPose,
        state: ErectState?,
        scrotumOutcome: PoseOutcome,
    ): GroinCover {
        val seated = pose == GroinPose.SIT || pose == GroinPose.SQUAT
        return when {
            seated && scrotumOutcome.rank >= PoseOutcome.CLEAR.rank && fit != CoverFit.LOOSE -> GroinCover.SIDE_SQUEEZE
            fit == CoverFit.BARE && state == ErectState.HARD -> GroinCover.LIFTED
            fit == CoverFit.COMPRESS && seated -> GroinCover.COMPRESSED
            fit != CoverFit.LOOSE && state != null && state != ErectState.SOFT -> GroinCover.LIFTED
            else -> GroinCover.CONTOUR
        }
    }

    /** groinAxis 走向：由 810 走向＋不对称＋姿态推出四档之一。 */
    fun axisOf(
        orientation: BodyOrientation?,
        asym: AsymState?,
        fit: CoverFit,
        pose: GroinPose,
        scrotumOutcome: PoseOutcome,
    ): GroinAxis = when {
        orientation == BodyOrientation.UP && fit == CoverFit.COMPRESS -> GroinAxis.BOUND
        asym == AsymState.ONE_SIDE -> GroinAxis.SIDE
        orientation == BodyOrientation.DOWN ||
            ((pose == GroinPose.SIT || pose == GroinPose.SQUAT) && scrotumOutcome.rank >= PoseOutcome.CLEAR.rank) ->
            GroinAxis.DOWN
        else -> GroinAxis.FRONT
    }
}
