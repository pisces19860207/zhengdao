// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百一十八批 P2 · 旧 730 真实七机制（M1..M7）接入：
// 方向唯一真源仍是 [MechanismTable]（一行不改），这里只把真实输入三态转成 [MechanismEvaluation]。
// 缺源 / Unknown / 不适用一律如实返回 Unknown／NotApplicable，绝不退回 fixture、填 0 或伪造更新。
// 档位→内层定点为 ○ 工程映射（0..3 档线性映到 0..100 定点），不宣称人体实测。
package com.example.zhengdao.baopu.state.thermo

/** 七条真实机制的公共求值骨架：先核真源三态，再查旧 730 方向表。 */
internal abstract class RealSevenMechanism(
    override val id: String,
    protected val outputs: List<OutDim>,
    protected val real: RealThermoInputs,
) : ThermoMechanism {

    override val label: String = MechanismTable.byId(id).label

    /** [ThermoEvolver] 只传环境快照；真实机制绑定完整真源 [real]，环境快照同源只读。 */
    final override fun evaluate(environment: EnvironmentSnapshot): MechanismEvaluation =
        evaluateInputs(real)

    internal abstract fun evaluateInputs(input: RealThermoInputs): MechanismEvaluation

    /** 所需真源全为 Present 时才有资格查方向表；Unknown/NotApplicable 直接如实返回。 */
    protected fun evaluateFrom(
        input: RealThermoInputs,
        requirements: List<Presence<*>>,
        makeInput: (RealThermoInputs) -> ThermoInput,
    ): MechanismEvaluation {
        val unknown = requirements.filterIsInstance<Unknown>()
        if (unknown.isNotEmpty()) {
            return absent(Unknown(id + ":缺真源(" + unknown.joinToString("；") { it.reason } + ")"))
        }
        val notApplicable = requirements.filterIsInstance<NotApplicable>()
        if (notApplicable.isNotEmpty()) {
            return absent(NotApplicable(id + ":" + notApplicable.joinToString("；") { it.reason }))
        }
        val byDim = MechanismTable.byId(id).direction(makeInput(input))
            .associate { it.dim to Present(targetOf(it.dir)) }
        return MechanismEvaluation(outputs.associateWith { byDim[it] ?: NotApplicable(id + ":本拍未触发") })
    }

    protected fun unknown(reason: String): MechanismEvaluation =
        absent(Unknown(id + ":" + reason))

    protected fun notApplicable(reason: String): MechanismEvaluation =
        absent(NotApplicable(id + ":" + reason))

    private fun absent(presence: Presence<Nothing>): MechanismEvaluation =
        MechanismEvaluation(outputs.associateWith { presence })

    /** 方向→内层定点（○ 工程映射，非实测）；耦合恒 0。 */
    private fun targetOf(dir: Direction): MechanismTarget = MechanismTarget(
        EvolverFixed.ofRaw(
            when (dir) {
                Direction.UP -> EvolverFixed.RAW_MAX * 2 / ThermoModelConfig.GRADE_MAX
                Direction.FLAT -> EvolverFixed.RAW_MAX * ThermoModelConfig.EVAL_BASE_LEVEL /
                    ThermoModelConfig.GRADE_MAX
                Direction.DOWN -> ThermoModelConfig.FIXED_MIN * EvolverFixed.RAW_ONE_UNIT
            },
        ),
    )

    /** 只给机制未读取的字段填空位；占位只用于调用方向表，不参与输出判断。 */
    protected fun proxyOf(
        input: RealThermoInputs,
        thermal: ThermalBand = ThermalBand.MILD,
        humidity: HumidityBand = HumidityBand.NORMAL,
        wind: WindBand = WindBand.STILL,
        medium: Medium = Medium.NONE,
        trigger: CremasterTrigger = CremasterTrigger.NONE,
        turgor: Direction = Direction.FLAT,
    ): ThermoInput = ThermoInput(
        thermal = (input.thermal as? Present)?.value ?: thermal,
        humidity = (input.humidity as? Present)?.value ?: humidity,
        wind = (input.wind as? Present)?.value ?: wind,
        medium = (input.medium as? Present)?.value ?: medium,
        posture = (input.posture as? Present)?.value ?: Posture.STAND,
        trigger = (input.trigger as? Present)?.value ?: trigger,
        turgor = (input.turgor as? Present)?.value ?: turgor,
        sweatGrade = input.sweatGrade ?: ThermoModelConfig.EVAL_BASE_LEVEL,
        steps = ThermoModelConfig.DELTA_TIME_TICKS,
    )
}

/** M1 提睾收缩反射：真源＝727 阴囊/睾丸/精索受力事件映射的 TOUCH；无命中＝本拍未触发。 */
internal class RealM1Reflex(real: RealThermoInputs) : RealSevenMechanism(
    MechanismIds.M1_REFLEX,
    listOf(OutDim.CREMASTERIC, OutDim.RUGOSITY),
    real,
) {
    override fun evaluateInputs(input: RealThermoInputs): MechanismEvaluation =
        evaluateFrom(input, listOf(input.trigger)) { proxyOf(it) }
}

/** M2 冷：真源＝1369 生理读数 ambientTemp。 */
internal class RealM2Cold(real: RealThermoInputs) : RealSevenMechanism(
    MechanismIds.M2_COLD,
    listOf(OutDim.VOLUME, OutDim.HANG, OutDim.RUGOSITY),
    real,
) {
    override fun evaluateInputs(input: RealThermoInputs): MechanismEvaluation =
        evaluateFrom(input, listOf(input.thermal)) { proxyOf(it) }
}

/** M3 热：真源＝1369 生理读数 ambientTemp。 */
internal class RealM3Heat(real: RealThermoInputs) : RealSevenMechanism(
    MechanismIds.M3_HEAT,
    listOf(OutDim.VOLUME, OutDim.HANG, OutDim.RUGOSITY, OutDim.WET_FILM),
    real,
) {
    override fun evaluateInputs(input: RealThermoInputs): MechanismEvaluation =
        evaluateFrom(input, listOf(input.thermal)) { proxyOf(it) }
}

/** M4 湿：真源＝1369 生理读数 humidity。 */
internal class RealM4Humid(real: RealThermoInputs) : RealSevenMechanism(
    MechanismIds.M4_HUMID,
    listOf(OutDim.WET_FILM, OutDim.CLING),
    real,
) {
    override fun evaluateInputs(input: RealThermoInputs): MechanismEvaluation =
        evaluateFrom(input, listOf(input.humidity)) { proxyOf(it) }
}

/** M5 干/风：真源＝1369 humidity（干）或 834 environment.wind.feels（有风/大风）。 */
internal class RealM5DryWind(real: RealThermoInputs) : RealSevenMechanism(
    MechanismIds.M5_DRY_WIND,
    listOf(OutDim.WET_FILM, OutDim.RUGOSITY),
    real,
) {
    override fun evaluateInputs(input: RealThermoInputs): MechanismEvaluation {
        val dry = (input.humidity as? Present)?.value == HumidityBand.DRY
        if (dry) return evaluateFrom(input, listOf(input.humidity)) { proxyOf(it) }
        return evaluateFrom(input, listOf(input.wind)) { proxyOf(it) }
    }
}

/** M6 接触介质：生产无 medium 读数时如实 Unknown/NotApplicable，不把 657 沙含水改写为接触沙。 */
internal class RealM6Medium(real: RealThermoInputs) : RealSevenMechanism(
    MechanismIds.M6_MEDIUM,
    listOf(OutDim.HANG, OutDim.RUGOSITY, OutDim.CLING),
    real,
) {
    override fun evaluateInputs(input: RealThermoInputs): MechanismEvaluation =
        evaluateFrom(input, listOf(input.medium)) { proxyOf(it) }
}

/** M7 turgor 联动：真源＝1468 区级充血半径档与上一拍 PENILE_TURGOR 的真实升降方向。 */
internal class RealM7Turgor(real: RealThermoInputs) : RealSevenMechanism(
    MechanismIds.M7_TURGOR,
    listOf(OutDim.VOLUME, OutDim.HANG),
    real,
) {
    override fun evaluateInputs(input: RealThermoInputs): MechanismEvaluation =
        evaluateFrom(input, listOf(input.turgor)) { proxyOf(it) }
}

/** 真实七机制注册表：与 [MechanismIds.ALL] 一一对应，零 fixture。 */
internal object RealSevenMechanisms {

    /** 逐机制消融：只构造指定 id；空集＝七条全关（不产生任何 offer）。 */
    fun of(
        real: RealThermoInputs,
        enabledIds: Set<String> = MechanismIds.ALL.toSet(),
    ): List<RealSevenMechanism> = builders()
        .filter { it.first in enabledIds }
        .map { it.second(real) }

    fun ids(): List<String> = builders().map { it.first }

    private fun builders(): List<Pair<String, (RealThermoInputs) -> RealSevenMechanism>> = listOf(
        MechanismIds.M1_REFLEX to ::RealM1Reflex,
        MechanismIds.M2_COLD to ::RealM2Cold,
        MechanismIds.M3_HEAT to ::RealM3Heat,
        MechanismIds.M4_HUMID to ::RealM4Humid,
        MechanismIds.M5_DRY_WIND to ::RealM5DryWind,
        MechanismIds.M6_MEDIUM to ::RealM6Medium,
        MechanismIds.M7_TURGOR to ::RealM7Turgor,
    )
}
