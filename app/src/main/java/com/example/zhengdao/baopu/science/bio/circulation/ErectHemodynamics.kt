// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百七十八批 · 血流动力学 v0（勃起：动脉流入 → 白膜下静脉回流受阻 → 内压 → 硬度）。
//
// 只落一条最小机制链，内算外档：
//   ① 输入是海绵体动脉流入档（0 静息 … 3 显著增），换成动脉导纳 G；
//   ② 稳态流量平衡：Q_in = (Pa - P) * G，Q_out = (P - Pv) / Rv(P)；
//      Rv(P) 随海绵体充盈（P 升高）上升——就是白膜下静脉丛被压向白膜的回流受阻；
//   ③ 二分求平衡压力 P，再把 P 与受压程度分别折成内膜回压档与硬度档；
//   ④ 出门只给 [HemodynamicReading] 四个档，压力/流量数值全部留在本文件私有计算里。
//
// 与 810 / 868 的关系：
//   · 810 管勃起五行的**判定**（分型/增长/角度/EHS/廓形）；本件只产机制输入档，不改 810 的判定。
//   · 868 管起/维持/消退的**时间进程**；本件是单次稳态，不含时间曲线。
//   · 本包不 import state/**（科学底座不反向依赖事实层/判定层）。
//
// 来源 / asOf / 适用范围：见 [ErectHemodynamics.PROVENANCE]。
package com.example.zhengdao.baopu.science.bio.circulation

import kotlin.math.exp

/** 机制输入：只收动脉流入档（先一条链）。 */
internal data class HemodynamicInput(val arterialInflow: ArterialInflowTier)

/** 机制输出：四个档，一个数值都不带。 */
internal data class HemodynamicReading(
    val inflow: ArterialInflowTier,
    val venousObstruction: VenousObstructionTier,
    val pressure: IntracavernosalPressureTier,
    val hardness: MechanismHardnessTier,
) {
    /** 唯一出口：只出档名。 */
    fun line(): String = "流入=" + inflow.label +
        "｜回流受阻=" + venousObstruction.label +
        "｜内压=" + pressure.label +
        "｜硬度=" + hardness.label
}

/** 来源、复核日期与适用范围：随机制一起落码，不只写在报告里。 */
internal data class HemodynamicProvenance(
    val sources: List<String>,
    val asOf: String,
    val appliesTo: String,
    val notFor: String,
) {
    fun line(): String = "来源：" + sources.joinToString("；") +
        "｜asOf=" + asOf + "｜适用：" + appliesTo + "｜不适用：" + notFor
}

/**
 * 勃起血流动力学 v0：一条稳态压力/流量链。
 *
 * 参数是 v0 工程标定（○，非临床测量），只保证方向、单调与档位分层；
 * 不用于诊断、治疗或用药判断。公式与边界写在这里，供复核与后续标定。
 */
internal object ErectHemodynamics {

    const val AS_OF = "2026-12-17"

    val SOURCES: List<String> = listOf(
        "Lue TF. Erectile Dysfunction. N Engl J Med. 2000;342:1802-1813.",
        "Andersson KE. Mechanisms of Penile Erection and Basis for Pharmacological Treatment of Erectile Dysfunction. Pharmacol Rev. 2011;63(4):811-859.",
    )

    const val APPLIES_TO =
        "成年男性海绵体勃起机制链 v0：动脉流入→白膜下静脉回流受阻→海绵体内压→硬度；单次稳态、档位级推演"
    const val NOT_FOR =
        "不用于临床诊断、治疗或用药判断；不含刚性勃起期球海绵体肌压迫、动脉病变、静脉漏及年龄/激素/药物差异；不改 810/868 的判定"

    val PROVENANCE: HemodynamicProvenance = HemodynamicProvenance(
        sources = SOURCES,
        asOf = AS_OF,
        appliesTo = APPLIES_TO,
        notFor = NOT_FOR,
    )

    // ── 内部数值参数（不对外）──────────────────────────────────────────
    // 系统平均动脉压与静脉压（mmHg）；海绵体内压满勃起约 100 mmHg（Lue 2000）。
    private const val PA_MMHG = 100.0
    private const val PV_MMHG = 10.0

    // 白膜下静脉阻力模型 Rv(P)=RV_MIN+(RV_MAX-RV_MIN)*sigmoid((P-P50)/W)。
    private const val RV_MIN = 1.0
    private const val RV_MAX = 30.0
    private const val P50_MMHG = 55.0
    private const val WIDTH_MMHG = 18.0

    // 二分收敛步数：区间 [Pv, Pa] 上 80 次足够到双精度机器精度，完全确定。
    private const val BISECT_STEPS = 80

    // 档位阈值（内部比较用，不出门）：按压力与静脉受压比例分层。
    private const val PRESSURE_LOW = 25.0
    private const val PRESSURE_MID = 55.0
    private const val PRESSURE_HIGH = 80.0
    private const val OBSTRUCTION_NONE = 0.20
    private const val OBSTRUCTION_MILD = 0.50
    private const val OBSTRUCTION_MODERATE = 0.80

    /** 一次稳态结算的内部数值结果：只在本文件内活，不暴露给外。 */
    private data class RawState(val pressureMmHg: Double, val flowMlPerMin: Double, val compression: Double)

    /** 唯一计算口：吃流入档，吐四档读数；同输入逐字同输出。 */
    fun evaluate(input: HemodynamicInput): HemodynamicReading {
        val raw = solve(input.arterialInflow)
        return HemodynamicReading(
            inflow = input.arterialInflow,
            venousObstruction = obstructionOf(raw.compression),
            pressure = pressureOf(raw.pressureMmHg),
            hardness = hardnessOf(raw.pressureMmHg),
        )
    }

    /** 平衡方程 f(P)=(Pa-P)*G-(P-Pv)/Rv(P)；f 单调降，[Pv, Pa] 上二分求根。 */
    private fun solve(tier: ArterialInflowTier): RawState {
        val conductance = conductanceOf(tier)
        var lo = PV_MMHG
        var hi = PA_MMHG
        repeat(BISECT_STEPS) {
            val mid = (lo + hi) / 2.0
            val net = (PA_MMHG - mid) * conductance - (mid - PV_MMHG) / venousResistance(mid)
            if (net > 0.0) lo = mid else hi = mid
        }
        val p = (lo + hi) / 2.0
        val flow = (PA_MMHG - p) * conductance
        return RawState(pressureMmHg = p, flowMlPerMin = flow, compression = compressionOf(p))
    }

    /** 动脉流入档 → 海绵体动脉导纳（mL/(min·mmHg)）。 */
    private fun conductanceOf(tier: ArterialInflowTier): Double = when (tier) {
        ArterialInflowTier.BASAL -> 0.020
        ArterialInflowTier.SLIGHT -> 0.050
        ArterialInflowTier.CLEAR -> 0.120
        ArterialInflowTier.STRONG -> 0.300
    }

    /** 白膜下静脉受压比例 0..1：随内压升高单调上升（充盈→压迫白膜下静脉丛）。 */
    private fun compressionOf(pressureMmHg: Double): Double =
        1.0 / (1.0 + exp(-(pressureMmHg - P50_MMHG) / WIDTH_MMHG))

    /** 白膜下静脉回流阻力（mmHg/(mL/min)）：受压越重，回流阻力越大。 */
    private fun venousResistance(pressureMmHg: Double): Double =
        RV_MIN + (RV_MAX - RV_MIN) * compressionOf(pressureMmHg)

    private fun obstructionOf(compression: Double): VenousObstructionTier = when {
        compression < OBSTRUCTION_NONE -> VenousObstructionTier.NONE
        compression < OBSTRUCTION_MILD -> VenousObstructionTier.MILD
        compression < OBSTRUCTION_MODERATE -> VenousObstructionTier.MODERATE
        else -> VenousObstructionTier.SEVERE
    }

    private fun pressureOf(pressureMmHg: Double): IntracavernosalPressureTier = when {
        pressureMmHg < PRESSURE_LOW -> IntracavernosalPressureTier.LOW
        pressureMmHg < PRESSURE_MID -> IntracavernosalPressureTier.MID
        pressureMmHg < PRESSURE_HIGH -> IntracavernosalPressureTier.HIGH
        else -> IntracavernosalPressureTier.FULL
    }

    private fun hardnessOf(pressureMmHg: Double): MechanismHardnessTier = when {
        pressureMmHg < PRESSURE_LOW -> MechanismHardnessTier.FLACCID
        pressureMmHg < PRESSURE_MID -> MechanismHardnessTier.SLIGHT
        pressureMmHg < PRESSURE_HIGH -> MechanismHardnessTier.INSERTABLE
        else -> MechanismHardnessTier.FIRM
    }
}