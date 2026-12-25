// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百三十批 P1 · 机制接口与 fixture：接口就位给 P2，但本批**只接 fixture**。
// 明确不 import 七条真实机制（MechanismTable / MechanismIds / ThermoRules），
// 也不改旧 730 的任何算法；真实七机制接入是 P2，不在本批。
package com.example.zhengdao.baopu.state.thermo

/**
 * 一条机制的演化目标：目标定点（0–100）＋耦合项（每子步叠加的定点差）。
 * 耦合默认 0；非零时由边界闸夹紧并留痕，不允许溢出。
 */
internal data class MechanismTarget(
    val target: EvolverFixed,
    val couplingRaw: Int = 0,
)

/** 机制一次求值：按输出维给三态目标；Unknown 表示不伪造更新。 */
internal data class MechanismEvaluation(
    val targets: Map<OutDim, Presence<MechanismTarget>>,
)

/**
 * P1 机制接口：给定环境快照（三态），返回各输出维的目标态。
 * P2 才允许接真实七机制；本批唯一实现者是 [FixtureMechanisms]。
 */
internal interface ThermoMechanism {
    val id: String
    val label: String

    fun evaluate(environment: EnvironmentSnapshot): MechanismEvaluation
}

/** fixture：湿度档 → 湿膜目标档（0–3 档映射到 0–100 定点）。 */
internal class FixtureHumidityMechanism : ThermoMechanism {
    override val id: String = FixtureMechanisms.ID_PREFIX + "humidity"
    override val label: String = "夹具·湿度→湿膜"

    override fun evaluate(environment: EnvironmentSnapshot): MechanismEvaluation =
        MechanismEvaluation(mapOf(OutDim.WET_FILM to humidityTarget(environment.humidity)))
}

/** fixture：温度档 → 皱缩目标档（用于第二维与多机制同场）。 */
internal class FixtureThermalMechanism : ThermoMechanism {
    override val id: String = FixtureMechanisms.ID_PREFIX + "thermal"
    override val label: String = "夹具·温度→皱缩"

    override fun evaluate(environment: EnvironmentSnapshot): MechanismEvaluation =
        MechanismEvaluation(mapOf(OutDim.RUGOSITY to thermalTarget(environment.thermal)))
}

/** fixture：恒定高档目标＋可调耦合，专门验证越界记录与夹紧。 */
internal class FixtureOverflowMechanism(
    private val couplingRaw: Int,
) : ThermoMechanism {
    override val id: String = FixtureMechanisms.ID_PREFIX + "overflow"
    override val label: String = "夹具·越界耦合"

    override fun evaluate(environment: EnvironmentSnapshot): MechanismEvaluation =
        MechanismEvaluation(
            mapOf(
                OutDim.WET_FILM to Present(
                    MechanismTarget(EvolverFixed.ofGrade(ThermoModelConfig.GRADE_MAX), couplingRaw),
                ),
            ),
        )
}

/** fixture 注册表：默认只含两条 fixture；真实七机制一个都不在此列。 */
internal object FixtureMechanisms {
    const val ID_PREFIX = "fixture-"

    val ALL: List<ThermoMechanism> = listOf(
        FixtureHumidityMechanism(),
        FixtureThermalMechanism(),
    )

    fun overflow(couplingRaw: Int = ThermoModelConfig.EVOLVE_FIXED_MAX): ThermoMechanism =
        FixtureOverflowMechanism(couplingRaw)
}

private fun humidityTarget(field: Presence<HumidityBand>): Presence<MechanismTarget> =
    when (field) {
        is Present -> Present(targetOfLevel(field.value.level))
        is Unknown -> Unknown("夹具湿度未知:" + field.reason)
        is NotApplicable -> NotApplicable("夹具湿度不适用:" + field.reason)
    }

private fun thermalTarget(field: Presence<ThermalBand>): Presence<MechanismTarget> =
    when (field) {
        is Present -> Present(targetOfLevel(field.value.level))
        is Unknown -> Unknown("夹具温度未知:" + field.reason)
        is NotApplicable -> NotApplicable("夹具温度不适用:" + field.reason)
    }

private fun targetOfLevel(level: Int): MechanismTarget {
    val max = EvolverFixed.RAW_MAX
    val grade = level.coerceIn(ThermoModelConfig.GRADE_MIN, ThermoModelConfig.GRADE_MAX)
    val raw = (grade * max + ThermoModelConfig.GRADE_MAX - 1) / ThermoModelConfig.GRADE_MAX
    return MechanismTarget(EvolverFixed.ofRaw(raw))
}
