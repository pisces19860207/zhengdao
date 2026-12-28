// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百一十八批 P2 · 真实机制输入契约：逐项三态（Present / Unknown / NotApplicable），
// 每项的来源出处随 [sources] 一起交进来；缺源就是 Unknown，绝不填 0、不回 fixture、不造默认档。
// 本文件只存档位与出处，不重算天气、不读墙钟、不做 IO。
package com.example.zhengdao.baopu.state.thermo

/**
 * 七条真实机制的逐项输入快照（全部七项必填、无缺省值）。
 *
 * [thermal]/[humidity]/[activity]/[exposureDuration] 来自 1369《生理读数.json》六维真档；
 * [wind]/[sweatGrade] 来自 834 统一快照环境段（657 产出）或 658 求解；
 * [trigger] 来自 727 真实受力事件；[turgor] 来自 1468《场景输入.json》区级充血半径档与上一拍基线；
 * [medium]/[posture]/[radiation]/[clothing] 若生产无真源，一律 Unknown／NotApplicable。
 */
internal data class RealThermoInputs(
    val thermal: Presence<ThermalBand>,
    val humidity: Presence<HumidityBand>,
    val wind: Presence<WindBand>,
    val medium: Presence<Medium>,
    val posture: Presence<Posture>,
    val trigger: Presence<CremasterTrigger>,
    val turgor: Presence<Direction>,
    val activity: Presence<ActivityBand>,
    val exposureDuration: Presence<ExposureDurationBand>,
    val radiation: Presence<RadiationBand>,
    val clothing: Presence<ClothingBand>,
    /** 湿膜初值来源档（658 出汗档 0–3）；缺源为 null，不顶 0。 */
    val sweatGrade: Int?,
    /** 逐项出处行（来源单号＋字段＋source/asOf），只读留痕。 */
    val sources: List<String>,
    /** 本拍显著事件（912 量级守卫用）；没有就是空集，不凭空补事件。 */
    val significantEvents: Set<SignificantEvent> = emptySet(),
) {

    /** 折成 P0 环境快照七项三态：七项原样透传，Unknown 不退化成默认档。 */
    fun environment(): EnvironmentSnapshot = EnvironmentSnapshot(
        thermal = thermal,
        humidity = humidity,
        wind = wind,
        radiation = radiation,
        clothing = clothing,
        activity = activity,
        exposureDuration = exposureDuration,
    )

    /** 观测完整度：环境七项 Unknown ＋ 机制输入 Unknown 全部计入缺失。 */
    fun missingInputs(): List<String> {
        val out = mutableListOf<String>()
        fields().forEach { (key, value) ->
            if (value is Unknown) out.add(key)
        }
        if (sweatGrade == null) out.add("sweatGrade")
        return out.distinct()
    }

    private fun fields(): Map<String, Presence<*>> = linkedMapOf(
        "thermal" to thermal,
        "humidity" to humidity,
        "wind" to wind,
        "medium" to medium,
        "posture" to posture,
        "trigger" to trigger,
        "turgor" to turgor,
        "activity" to activity,
        "exposureDuration" to exposureDuration,
        "radiation" to radiation,
        "clothing" to clothing,
    )

    companion object {
        /** 全部输入未知的空真源：用于缺源时的诚实表达，不作为任何默认场景值。 */
        fun allUnknown(reason: String): RealThermoInputs = RealThermoInputs(
            thermal = Unknown(reason),
            humidity = Unknown(reason),
            wind = Unknown(reason),
            medium = Unknown(reason),
            posture = Unknown(reason),
            trigger = Unknown(reason),
            turgor = Unknown(reason),
            activity = Unknown(reason),
            exposureDuration = Unknown(reason),
            radiation = Unknown(reason),
            clothing = Unknown(reason),
            sweatGrade = null,
            sources = emptyList(),
        )
    }
}
