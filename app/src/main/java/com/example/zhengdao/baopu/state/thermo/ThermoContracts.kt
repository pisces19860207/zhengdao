// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百三十批 P0 · 输入侧契约：环境快照（七项三态，不得缺省填 0/无风）与暴露上下文。
// 本文件只存闭集档位与三态；环境只接 657 的档，不重算天气、不接完整场景。
package com.example.zhengdao.baopu.state.thermo

/** 三态字段：有值 / 未知（带原因）/ 不适用（带原因）。未知不得退化成 0 或“无风”。 */
internal sealed interface Presence<out T>

internal data class Present<T : Any>(val value: T) : Presence<T>

internal data class Unknown(val reason: String) : Presence<Nothing> {
    init {
        require(reason.isNotBlank()) { "Unknown 必须带原因" }
    }
}

internal data class NotApplicable(val reason: String) : Presence<Nothing> {
    init {
        require(reason.isNotBlank()) { "NotApplicable 必须带原因" }
    }
}

/** 辐射档：只作环境输入档，不给剂量/强度数值。 */
internal enum class RadiationBand(val level: Int, val label: String) {
    NONE(0, "无直射"),
    LOW(1, "弱"),
    MODERATE(2, "中"),
    STRONG(3, "强"),
    ;

    companion object {
        const val COUNT = 4
    }
}

/** 衣物档：只作环境输入档，不给保温/厚度数值。 */
internal enum class ClothingBand(val level: Int, val label: String) {
    LIGHT(0, "轻薄"),
    MID(1, "适中"),
    WARM(2, "偏厚"),
    HEAVY(3, "厚密"),
    ;

    companion object {
        const val COUNT = 4
    }
}

/** 活动档：只作环境输入档，不给代谢/功率数值。 */
internal enum class ActivityBand(val level: Int, val label: String) {
    REST(0, "静息"),
    LIGHT(1, "轻动"),
    MODERATE(2, "中动"),
    INTENSE(3, "剧烈"),
    ;

    companion object {
        const val COUNT = 4
    }
}

/** 暴露时长档：短/中/长/持久；只表档，不给秒/分钟。 */
internal enum class ExposureDurationBand(val level: Int, val label: String) {
    SHORT(0, "短时"),
    MEDIUM(1, "中时"),
    LONG(2, "长时"),
    PROLONGED(3, "持久"),
    ;

    companion object {
        const val COUNT = 4
    }
}

/** 遮蔽档：露天/半遮/遮蔽。 */
internal enum class ShelterBand(val level: Int, val label: String) {
    EXPOSED(0, "露天"),
    PARTIAL(1, "半遮"),
    SHELTERED(2, "遮蔽"),
    ;

    companion object {
        const val COUNT = 3
    }
}

/** 时间窗档：只存档场景时段，不携带钟点/秒数。 */
internal enum class TimeWindowBand(val level: Int, val label: String) {
    DAWN(0, "清晨"),
    DAY(1, "白天"),
    DUSK(2, "傍晚"),
    NIGHT(3, "夜间"),
    ;

    companion object {
        const val COUNT = 4
    }
}

/**
 * 环境快照：七项全部必填且各带三态，不提供缺省构造参数。
 * 缺项必须是 Unknown(reason) / NotApplicable(reason)，不得缺省填 0 或“无风”。
 */
internal data class EnvironmentSnapshot(
    val thermal: Presence<ThermalBand>,
    val humidity: Presence<HumidityBand>,
    val wind: Presence<WindBand>,
    val radiation: Presence<RadiationBand>,
    val clothing: Presence<ClothingBand>,
    val activity: Presence<ActivityBand>,
    val exposureDuration: Presence<ExposureDurationBand>,
) {

    /** 未提供的字段码（按固定顺序）；Unknown 原样保留，不退化成任何默认档。 */
    fun missingInputs(): List<String> = fields().filterValues { it is Unknown }.keys.toList()

    /** 明确不适用的字段码（不等同于缺失）。 */
    fun notApplicableInputs(): List<String> = fields().filterValues { it is NotApplicable }.keys.toList()

    private fun fields(): Map<String, Presence<*>> = linkedMapOf(
        "thermal" to thermal,
        "humidity" to humidity,
        "wind" to wind,
        "radiation" to radiation,
        "clothing" to clothing,
        "activity" to activity,
        "exposureDuration" to exposureDuration,
    )

    companion object {
        /** 从旧 730 输入造快照：只取 657 口径已有的温/湿/风档；其余没有就是 Unknown。 */
        fun from(input: ThermoInput): EnvironmentSnapshot = EnvironmentSnapshot(
            thermal = Present(input.thermal),
            humidity = Present(input.humidity),
            wind = Present(input.wind),
            radiation = Unknown("未接辐射档"),
            clothing = Unknown("未接衣物档"),
            activity = Unknown("未接活动档"),
            exposureDuration = Unknown("未接暴露时长档"),
        )
    }
}

/** 暴露上下文：仅存档，不参与本单求解；不写精确时刻/时长数值。 */
internal data class ExposureContext(
    val posture: Posture,
    val clothing: Presence<ClothingBand>,
    val shelter: Presence<ShelterBand>,
    val indoor: Presence<Boolean>,
    val timeWindow: Presence<TimeWindowBand>,
) {
    companion object {
        fun from(input: ThermoInput): ExposureContext = ExposureContext(
            posture = input.posture,
            clothing = Unknown("未提供衣着档"),
            shelter = Unknown("未提供遮蔽档"),
            indoor = Unknown("未提供室内外标志"),
            timeWindow = Unknown("未提供时间窗档"),
        )
    }
}
