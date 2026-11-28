// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百二十八批 · 四态签名表（唯一真相源）。
// 每个 STATE 用「物理事实」定义签名；同一场景匹配到两态即混写，匹配不到即不落态。
// 表驱动：改签名必须同步四态覆盖自检与夹具——这里没有第二份清单。
package com.example.zhengdao.baopu.state.garment

import com.example.zhengdao.baopu.state.garment.CompletionState.FULLY_OFF
import com.example.zhengdao.baopu.state.garment.CompletionState.HALF_OFF
import com.example.zhengdao.baopu.state.garment.CompletionState.IN_PLACE
import com.example.zhengdao.baopu.state.garment.CompletionState.LEG_OPENING
import com.example.zhengdao.baopu.state.garment.CompletionState.SEAM_ONLY
import com.example.zhengdao.baopu.state.garment.DifficultyTier.EASY
import com.example.zhengdao.baopu.state.garment.ExtractionRoute.LEG_OPENING as ROUTE_LEG
import com.example.zhengdao.baopu.state.garment.ExtractionRoute.POCKET as ROUTE_POCKET
import com.example.zhengdao.baopu.state.garment.ExtractionRoute.SEAM as ROUTE_SEAM
import com.example.zhengdao.baopu.state.garment.ExtractionRoute.ZIPPER as ROUTE_ZIP
import com.example.zhengdao.baopu.state.garment.WaistDrop.NONE as DROP_NONE
import com.example.zhengdao.baopu.state.garment.WaistDrop.THIGH as DROP_THIGH
import com.example.zhengdao.baopu.state.garment.ZipperState.ABSENT as ZIP_ABSENT
import com.example.zhengdao.baopu.state.garment.ZipperState.CLOSED as ZIP_CLOSED
import com.example.zhengdao.baopu.state.garment.ZipperState.OPENED as ZIP_OPEN

internal object GarmentStateCatalog {

    /** STATE_A 允许的路径：都保持裤腰原位（「从腰头」也是 G3 允许的改走法）。 */
    private val STATE_A_ROUTES = setOf(ROUTE_SEAM, ROUTE_ZIP, ExtractionRoute.WAISTBAND)

    /** 一个 STATE 的签名：只看物理事实，不看声明。每态一小函数，压住圈复杂度。 */
    fun matches(state: ExtractionState, scene: GarmentScene): Boolean = when (state) {
        ExtractionState.A -> matchA(scene)
        ExtractionState.B -> matchB(scene)
        ExtractionState.C -> matchC(scene)
        ExtractionState.D -> matchD(scene)
    }

    private fun matchA(scene: GarmentScene): Boolean = scene.waistbandInPlace &&
        scene.drop == DROP_NONE && scene.route in STATE_A_ROUTES && !scene.pocketOnlyExposure

    private fun matchB(scene: GarmentScene): Boolean = scene.waistbandInPlace &&
        scene.drop == DROP_NONE && scene.route == ROUTE_LEG && scene.kind.isShorts

    private fun matchC(scene: GarmentScene): Boolean = !scene.waistbandInPlace &&
        scene.drop in setOf(DROP_THIGH, WaistDrop.KNEE) && scene.zipper == ZIP_OPEN && scene.fabricOnLeg

    private fun matchD(scene: GarmentScene): Boolean = scene.waistbandInPlace &&
        scene.drop == DROP_NONE && scene.route == ROUTE_POCKET &&
        scene.pocketOnlyExposure && scene.zipper != ZIP_OPEN

    /** 场景命中的全部 STATE。恰好一个才叫「互斥成立」。 */
    fun matched(scene: GarmentScene): List<ExtractionState> =
        ExtractionState.entries.filter { matches(it, scene) }

    /** 唯一态；零个或两个以上返回 null（不落态或混写）。 */
    fun stateOf(scene: GarmentScene): ExtractionState? = matched(scene).singleOrNull()

    /** 每态一张规范样本：用于覆盖自检，也用于报告打印四态表。 */
    fun sample(state: ExtractionState): GarmentScene = when (state) {
        ExtractionState.A -> GarmentScene(
            kind = GarmentKind.SLACKS, waistbandInPlace = true, drop = DROP_NONE,
            zipper = ZIP_OPEN, route = ROUTE_SEAM, fabricOnLeg = false,
            pocketOnlyExposure = false, extracted = true, completion = SEAM_ONLY,
        )
        ExtractionState.B -> GarmentScene(
            kind = GarmentKind.SHORTS, waistbandInPlace = true, drop = DROP_NONE,
            zipper = ZIP_ABSENT, route = ROUTE_LEG, fabricOnLeg = false,
            pocketOnlyExposure = false, extracted = true, completion = LEG_OPENING,
        )
        ExtractionState.C -> GarmentScene(
            kind = GarmentKind.SLACKS, waistbandInPlace = false, drop = DROP_THIGH,
            zipper = ZIP_OPEN, route = ROUTE_LEG, fabricOnLeg = true,
            pocketOnlyExposure = false, extracted = true, completion = HALF_OFF,
        )
        ExtractionState.D -> GarmentScene(
            kind = GarmentKind.SLACKS, waistbandInPlace = true, drop = DROP_NONE,
            zipper = ZIP_CLOSED, route = ROUTE_POCKET, fabricOnLeg = false,
            pocketOnlyExposure = true, extracted = true, completion = IN_PLACE,
        )
    }

    /** 五态完成各一张样本：证明「五态全合法」，其中已脱落在四态之外。 */
    fun completionSample(completion: CompletionState): GarmentScene = when (completion) {
        IN_PLACE -> sample(ExtractionState.D)
        SEAM_ONLY -> sample(ExtractionState.A)
        LEG_OPENING -> sample(ExtractionState.B)
        HALF_OFF -> sample(ExtractionState.C)
        FULLY_OFF -> GarmentScene(
            kind = GarmentKind.SLACKS, waistbandInPlace = false, drop = WaistDrop.OFF,
            zipper = ZIP_OPEN, route = ExtractionRoute.WAISTBAND, fabricOnLeg = false,
            pocketOnlyExposure = false, extracted = true, completion = FULLY_OFF,
        )
    }

    /** 四态覆盖自检：表必须覆盖全部 STATE，且规范样本各自只落一态。 */
    init {
        require(ExtractionState.entries.size == ExtractionState.COUNT) {
            "四态枚举应有 ${ExtractionState.COUNT} 个，实为 ${ExtractionState.entries.size}"
        }
        ExtractionState.entries.forEach { state ->
            require(matched(sample(state)) == listOf(state)) {
                "规范样本 $state 未唯一落态：${matched(sample(state))}"
            }
        }
    }

    /** 一行四态表，供报告与夹具打印。 */
    fun line(state: ExtractionState): String = state.name + "｜" + state.label

    /** 困难档只取合法三档；IMPOSSIBLE 不在此列。 */
    fun legalDifficulty(): List<DifficultyTier> = DifficultyTier.LEGAL

    /** 便捷：最顺手的一档，夹具默认值。 */
    fun easiest(): DifficultyTier = EASY
}
