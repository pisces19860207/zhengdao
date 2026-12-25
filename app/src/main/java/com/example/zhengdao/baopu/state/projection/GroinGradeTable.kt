// GZAG · 抱朴 · :policy · 第875批（2026-12-25）· 原创纯判定。
//
// 外观隆起 0–3 的档位组合表（○ 设定：875 派工单＋工程假设，无实测系数、无 cm/角度）。
// 硬约束：本体形状档位标签（814/810）不进本表算术，杜绝「由本体直接推外观」。
// 2026-12-26 返修：§八十四变量里原先不读的 contentTier／毛发／年龄／腰高／层数／
// 面料名·厚薄·弹力·透度／缝线走向，全部纳入贴合或档位修正；只在真正读到的地方引用。
package com.example.zhengdao.baopu.state.projection

import com.example.zhengdao.baopu.body.ClothClingTier
import com.example.zhengdao.baopu.body.ClothDrapeTier
import com.example.zhengdao.baopu.body.ClothElasticity
import com.example.zhengdao.baopu.body.ClothSheerTier
import com.example.zhengdao.baopu.body.ClothThickness
import com.example.zhengdao.baopu.state.bodytype.AgeTier
import com.example.zhengdao.baopu.state.bodytype.BodyFatTier
import com.example.zhengdao.baopu.state.garment.Tightness

/** 覆盖贴合档：由 687 材质档＋裤型＋叠层推出，档名不新造几何量。 */
internal enum class CoverFit(val label: String) { BARE("无层"), LOOSE("松"), CONTOUR("贴"), COMPRESS("压") }

internal object GroinGradeTable {

    /** 面料名里的硬挺标签（○ 设定：同厚薄同弹力时，硬挺面更不易贴出轮廓）。 */
    private val STIFF_FABRIC_HINTS = listOf("牛仔", "帆布", "毛呢", "灯芯绒", "工装", "粗布", "麻")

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
        fit = fabricAdjusted(fit, u.fabric, u.tightness == Tightness.TIGHT)
        return seamAdjusted(fit, u.seam)
    }

    private fun fitOf(
        pants: PantsSpec,
        layers: LayersSpec,
        fabric: FabricSpecRef,
        seam: SeamSpec?,
    ): CoverFit {
        val anyTight = layers.innerTightness == Tightness.TIGHT || layers.outerTightness == Tightness.TIGHT
        val base = baseFitOf(pants, layers)
        val fabricFit = fabricAdjusted(base, fabric, anyTight)
        return seamAdjusted(fabricFit, seam)
    }

    private fun baseFitOf(pants: PantsSpec, layers: LayersSpec): CoverFit {
        val anyTight = layers.innerTightness == Tightness.TIGHT || layers.outerTightness == Tightness.TIGHT
        val bothTight = layers.innerTightness == Tightness.TIGHT && layers.outerTightness == Tightness.TIGHT
        val base = when {
            pants.cut == PantsCut.WIDE || pants.cut == PantsCut.CARGO ->
                if (anyTight) CoverFit.CONTOUR else CoverFit.LOOSE
            pants.cut == PantsCut.TIGHT || bothTight -> CoverFit.COMPRESS
            else -> CoverFit.CONTOUR
        }
        // §八⑦⑧：两层各有一份压迫（两层 ⇒ 再贴一档）；单一变量缺省不进来。
        return if (layers.count == LayerCount.DOUBLE) tighter(base) else base
    }

    /** §八⑨：材质薄厚/弹力/透度与面料名都真参与贴合；不是只拿来凑引用。 */
    private fun fabricAdjusted(base: CoverFit, fabric: FabricSpecRef, anyTight: Boolean): CoverFit {
        var fit = base
        if (fabric.cling == ClothClingTier.ON || fabric.wetFilm >= 2) fit = tighter(fit)
        if (fabric.drape == ClothDrapeTier.LOOSE && !anyTight) fit = looser(fit)
        if (fabric.thickness == ClothThickness.THIN) fit = tighter(fit)
        if (fabric.thickness == ClothThickness.THICK) fit = looser(fit)
        if (fabric.elasticity == ClothElasticity.ELASTIC) fit = tighter(fit)
        if (fabric.sheer == ClothSheerTier.SHEER) fit = tighter(fit)
        if (isStiffFabricName(fabric.fabricName)) fit = looser(fit)
        return fit
    }

    private fun isStiffFabricName(name: String): Boolean = STIFF_FABRIC_HINTS.any { it in name }

    /** §八⑩：缝线走向与「是否被顶起」一起决定是否更贴；只有中缝/拉链被顶起才加一档。 */
    private fun seamAdjusted(fit: CoverFit, seam: SeamSpec?): CoverFit {
        if (seam == null) return fit
        var out = fit
        if (seam.lifted && (seam.route == SeamRoute.CENTER || seam.route == SeamRoute.ZIPPER)) {
            out = tighter(out)
        }
        if (seam.route == SeamRoute.ZIPPER && out == CoverFit.LOOSE) out = CoverFit.CONTOUR
        return out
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

    /**
     * 三档分别给：裸／内裤／外裤各出 0–3 与依据。
     * state 与 thermal 是硬输入（缺位由 GroinChecks 拦成 Absent）；fatDir 缺位只给提示（§四⑤）。
     * hair／age／waist 是 §八 的修正项，缺省不回退成「默认档」——只表示本项未给。
     */
    fun gradeMode(
        mode: GroinMode,
        fit: CoverFit,
        poseRank: Int,
        state: ErectState,
        fatDir: FatDirection?,
        thermal: ThermalTightness,
        hair: HairDensity? = null,
        age: AgeTier? = null,
        bodyFat: BodyFatTier? = null,
        waist: WaistHeight? = null,
    ): GroinBulge {
        var level = poseRank
        level = stateLevel(level, fit, state)
        level = fatLevel(level, fatDir, bodyFat)
        level = thermalLevel(level, thermal, poseRank)
        level = buildLevel(level, hair, age)
        level = waistLevel(level, mode, waist)
        return GroinBulge.of(level.coerceIn(0, 3))
    }

    private fun stateLevel(level0: Int, fit: CoverFit, state: ErectState): Int {
        var level = level0
        if (fit == CoverFit.COMPRESS && state != ErectState.SOFT) level += 1
        if (state == ErectState.HARD && fit != CoverFit.LOOSE) level += 1
        return level
    }

    private fun fatLevel(level0: Int, fatDir: FatDirection?, bodyFat: BodyFatTier?): Int {
        var level = level0
        if (bodyFat != null && fatDir == FatDirection.MORE_BULGE) level += 1
        if (bodyFat != null && fatDir == FatDirection.SMOOTH) level -= 1
        return level
    }

    private fun thermalLevel(level0: Int, thermal: ThermalTightness, poseRank: Int): Int {
        var level = level0
        if (thermal == ThermalTightness.HOT_LOOSE && poseRank >= 2) level += 1
        if (thermal == ThermalTightness.COLD_TIGHT && poseRank <= 1) level -= 1
        return level
    }

    private fun buildLevel(level0: Int, hair: HairDensity?, age: AgeTier?): Int {
        var level = level0
        if (hair == HairDensity.DENSE) level -= 1 // 毛发浓密可分摊轮廓
        if (age == AgeTier.ELDER) level += 1 // 老年皮松更显
        return level
    }

    private fun waistLevel(level0: Int, mode: GroinMode, waist: WaistHeight?): Int {
        var level = level0
        if (mode != GroinMode.BARE) {
            if (waist == WaistHeight.HIGH) level -= 1 // 高腰压平
            if (waist == WaistHeight.LOW) level += 1 // 低腰露根
        }
        return level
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
