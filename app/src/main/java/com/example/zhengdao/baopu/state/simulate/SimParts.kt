// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百九十二批 · 推演引擎：**唯一**的部件适配层（只调用，不改写）。
//
// 本包不重算任何部件内部，只做两件事：
//   ① **转交**：把调用方的入参原样递给部件（657 的产出、730 的入参、780 的一步、806 的 claim、
//      727 的力/子区、825 的跳跃）；
//   ② **投影**：把部件吐出来的东西读成档（`ThermoReading` → 六格、`FluidBody` → 四格、
//      `MatrixCell.tier` → 一格），一个连续量都不往状态里搬。
//
// 两处"投影常量"必须写明，它们是接线，不是新判定：
//   · `SKIN_WETNESS = 3 - dryness`：780 的干涸档（0 湿润…3 干涸）与 835 的 SKIN_WET
//     （0 无…3 多，越大越湿）方向相反，故反推。常数来自两包各自的四档闭集，没有新刻度。
//   · 657 的两个标签档（蒸发 低/中/高、日照 无/弱/中/强）：值由 657 给，本包只把**它的标签**
//     换成同序的序号；标签不在闭集里就抛，不许默认成 0（那会把"没算出来"说成"没有"）。
//
// 边界（派工单 §边界）：655/686 的几何内核算的是 Vec3 与 Double，入口是连续量，
// **本引擎不调它们的算法**；它只收 686 已经算好的接触档（`ContactBucket`）与 901 的出口三态
// （`PoseGateState`）——那两样本来就是档。
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.baopu.state.carryover.CarryoverChecks
import com.example.zhengdao.baopu.state.carryover.CarryoverLedger
import com.example.zhengdao.baopu.state.carryover.JumpTier
import com.example.zhengdao.baopu.state.carryover.ResidueItem
import com.example.zhengdao.baopu.state.causal.FELT_TEMP_KIND
import com.example.zhengdao.baopu.state.causal.LIGHT_LABELS
import com.example.zhengdao.baopu.state.causal.feltTempGrade
import com.example.zhengdao.baopu.state.environment.EnvironmentState
import com.example.zhengdao.baopu.state.fluid.DrynessGrade
import com.example.zhengdao.baopu.state.fluid.FluidBody
import com.example.zhengdao.baopu.state.fluid.FluidChange
import com.example.zhengdao.baopu.state.fluid.FluidStep
import com.example.zhengdao.baopu.state.fluid.FluidVerdict
import com.example.zhengdao.baopu.state.impact.ImpactMatrix
import com.example.zhengdao.baopu.state.impact.MatrixCell
import com.example.zhengdao.baopu.state.surfaceflow.SurfaceFlowClaim
import com.example.zhengdao.baopu.state.surfaceflow.SurfaceFlowResult
import com.example.zhengdao.baopu.state.surfaceflow.SurfaceFlowRule
import com.example.zhengdao.baopu.state.surfaceflow.SurfaceVerdict
import com.example.zhengdao.baopu.state.thermo.EvolverState
import com.example.zhengdao.baopu.state.thermo.LegacySwitch
import com.example.zhengdao.baopu.state.thermo.RealThermoInputs
import com.example.zhengdao.baopu.state.thermo.Thermo
import com.example.zhengdao.baopu.state.thermo.ThermoContract
import com.example.zhengdao.baopu.state.thermo.ThermoInput
import com.example.zhengdao.baopu.state.thermo.ThermoPath
import com.example.zhengdao.baopu.state.thermo.ThermoReading
import com.example.zhengdao.baopu.state.thermo.ThermoRun
import com.example.zhengdao.baopu.state.thermo.ThermoVerdict
import com.example.zhengdao.baopu.state.thermo.runRealSeven

internal object SimParts {

    /**
     * 657 的蒸发档标签 → 序号 0..2。闭集只有三个，别的标签一律抛。
     *
     * 不写成 `listOf(...)` 整轴词表：那是「档名表」的机器形态，AxisTierTest R1 会把它当成
     * 第二份档名↔数字表（657 的蒸发标签与 747 的肌量轴同字不同事）。照 657 自己的写法用 when。
     */
    private fun evapTierOf(label: String): Int = when (label) {
        "低" -> 0
        "中" -> 1
        "高" -> 2
        else -> error("${SimCodes.PART_RED}：657 的蒸发档「$label」不在闭集里（应为 低、中、高 之一）")
    }

    // ── ① 657 ─────────────────────────────────────────────────────────

    /** 657 一次求解的整体产出 ⇒ 四格档位投影（不含任何连续量）。 */
    fun envReading(state: EnvironmentState): EnvReading {
        val feel = feltTempGrade(state.sweat.effects)
            ?: error("${SimCodes.PART_RED}：657 的产汗效应里没有体感一项（kind=$FELT_TEMP_KIND）")
        return EnvReading(
            sweat = state.sweat.grade,
            feel = feel,
            evap = evapTierOf(state.humidity.evaporation),
            light = tierOf(state.sun.intensity, LIGHT_LABELS, "日照"),
        )
    }

    /** 657 的四格投影 ⇒ 四条写。 */
    fun envWrites(reading: EnvReading): List<SimLevel> = listOf(
        SimLevel(SimDim.ENV_SWEAT, reading.sweat),
        SimLevel(SimDim.SENSE_FEEL, reading.feel),
        SimLevel(SimDim.ENV_EVAP, reading.evap),
        SimLevel(SimDim.SUN_LIGHT, reading.light),
    )

    private fun tierOf(label: String, tiers: List<String>, what: String): Int {
        val index = tiers.indexOf(label)
        require(index >= 0) { "${SimCodes.PART_RED}：657 的$what 档「$label」不在闭集 $tiers 里" }
        return index
    }

    // ── ② 730 ─────────────────────────────────────────────────────────

    /** 730 的对外门面（判据 → 求值 → 红线闸 → 出口）。 */
    fun thermoJudge(input: ThermoInput): ThermoVerdict = Thermo.judge(input)

    /**
     * 1518 P2 生产唯一调用口：默认关（[LegacySwitch.realSevenEnabled] = false）⇒ null，
     * 旧路径逐字节不变；显式打开才调 [ThermoContract.runRealSeven] 走真实七机制。
     */
    fun thermoRealSeven(real: RealThermoInputs, priorState: EvolverState? = null): ThermoRun? =
        if (LegacySwitch.pathForRealSeven(LegacySwitch.realSevenEnabled) == ThermoPath.LEGACY) {
            null
        } else {
            ThermoContract.runRealSeven(real, state = priorState ?: EvolverState.initial())
        }

    /** 730 的读数文本：渲染用它，不另拼一份（730 的格式归 730）。 */
    fun thermoText(reading: ThermoReading): String = Thermo.render(reading)

    /** 730 的六格：垂度／体积／皱缩／贴合／提睾／湿膜。 */
    fun thermoWrites(reading: ThermoReading): List<SimLevel> = listOf(
        SimLevel(SimDim.SHAPE_EXTENT, reading.hang),
        SimLevel(SimDim.THERMO_VOLUME, reading.volume),
        SimLevel(SimDim.THERMO_RUGOSITY, reading.rugosity),
        SimLevel(SimDim.THERMO_CLING, reading.cling),
        SimLevel(SimDim.CREMASTERIC, reading.cremasteric),
        SimLevel(SimDim.SURFACE_WET_FILM, reading.surface.wetFilm),
    )

    // ── ③ 806 / 780 ───────────────────────────────────────────────────

    /** 806 的判定口：吃 claim、吐 verdict（**不产状态**，所以它只出现在 trace 的"读"里）。 */
    fun flowJudge(claim: SurfaceFlowClaim): SurfaceVerdict<SurfaceFlowResult> =
        SurfaceFlowRule.judge(claim)

    /** 780 的一步：吃上一拍的体 ＋ 这一拍的四类驱动，吐这一拍之后的体。 */
    fun fluidStep(before: FluidBody, step: FluidStep): FluidVerdict<FluidBody> =
        FluidChange.step(before, step)

    /** 780 的四格 ＋ 由干涸档反推的体表湿档。 */
    fun fluidWrites(body: FluidBody): List<SimLevel> = listOf(
        SimLevel(SimDim.FLUID_VOLUME, body.volume.grade.level),
        SimLevel(SimDim.FLUID_VISCOSITY, body.viscosity.grade.level),
        SimLevel(SimDim.FLUID_TEMP, body.temperature.grade.level),
        SimLevel(SimDim.SKIN_WETNESS, wetnessOf(body.dryness.grade)),
    )

    /** 干涸档 0..3（越干越大）⇒ 湿档 0..3（越湿越大）。闭集大小相同，只做反向。 */
    fun wetnessOf(dryness: DrynessGrade): Int = DrynessGrade.COUNT - 1 - dryness.level

    // ── ④ 727 ─────────────────────────────────────────────────────────

    /** 727 的查表主口：力 × 子区，带覆盖位／皮量缓冲。 */
    fun impactCell(hit: ForceHit): MatrixCell =
        ImpactMatrix.cell(hit.force, hit.site, hit.coverage, hit.skin)

    // ── ⑥ 825 ─────────────────────────────────────────────────────────

    /** 825 的一次跳跃：十项逐格推进，出结论清单。 */
    fun carryJump(
        prev: CarryoverLedger,
        tier: JumpTier,
        established: Map<ResidueItem, String>,
    ): CarryoverChecks.JumpResult = CarryoverChecks.applyJump(prev, tier, established)

    /** 825 的复核：对"别处给的下一场清单"做全套判据（结构＋表＋补默认＋凭空消失）。 */
    fun carryReview(
        prev: CarryoverLedger,
        next: CarryoverLedger,
        tier: JumpTier,
    ): List<CarryoverChecks.Finding> = CarryoverChecks.review(prev, next, tier)
}
