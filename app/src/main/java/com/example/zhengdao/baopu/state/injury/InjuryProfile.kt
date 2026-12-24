// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 依据：派工单-2026-11-19-第七百四十八批 · 2026-11-24 追加「男性的耐受与恢复档」。
//
// 三轴只给档、不给医学结论：承受档（身体）、恢复快慢档（多久缓过来）、
// 疼痛外显档（表现）。谁都能忍不代表谁都能受——三轴彼此独立，不许绑定。
package com.example.zhengdao.baopu.state.injury

/** 承受档 0–3：低／中／偏高／高。默认中；写「高」须给依据。 */
internal enum class ToleranceTier(val level: Int, val label: String) {
    LOW(0, "低"),
    MEDIUM(1, "中"),
    ELEVATED(2, "偏高"),
    HIGH(3, "高"),
    ;

    val requiresBasis: Boolean get() = this == HIGH

    companion object {
        const val COUNT = 4
    }
}

/** 恢复能力档 0–3：慢／中／快／很快。只影响恢复档起点，不改观察子档。 */
internal enum class RecoverySpeedTier(val level: Int, val label: String) {
    SLOW(0, "慢"),
    MEDIUM(1, "中"),
    FAST(2, "快"),
    VERY_FAST(3, "很快"),
    ;

    /** 对恢复档位级的平移：慢 +1、中 0、快 −1、很快 −2（再钳到 1..3）。 */
    fun shift(baseLevel: Int): Int = when (this) {
        SLOW -> baseLevel + 1
        MEDIUM -> baseLevel
        FAST -> baseLevel - 1
        VERY_FAST -> baseLevel - 2
    }.coerceIn(1, RecoveryGrade.LONGER.level)

    companion object {
        const val COUNT = 4
    }
}

/** 疼痛外显档 0–3：不显／忍着／明显／失能。只写外显，不改实际后果。 */
internal enum class PainShowTier(val level: Int, val label: String) {
    HIDDEN(0, "不显"),
    ENDURE(1, "忍着"),
    OBVIOUS(2, "明显"),
    DISABLED(3, "失能"),
    ;

    companion object {
        const val COUNT = 4
    }
}

/** 高承受档的依据种类：年龄档／体型与肌量／训练或劳动史／既往伤。 */
internal enum class ToleranceBasis(val label: String) {
    AGE("年龄档"),
    BUILD("体型与肌量"),
    TRAINING("训练/劳动史"),
    PRIOR_INJURY("既往伤"),
}

/**
 * 三轴档位。可空是为了把「缺档」显式判红；渲染前必须 [requireComplete]。
 * 默认三轴都为「中」、无依据：绝不默认「男人能扛」。
 */
internal data class InjuryProfile(
    val tolerance: ToleranceTier? = null,
    val recoverySpeed: RecoverySpeedTier? = null,
    val painShow: PainShowTier? = null,
    val toleranceBasis: Set<ToleranceBasis> = emptySet(),
) {
    val complete: Boolean
        get() = tolerance != null && recoverySpeed != null && painShow != null

    fun requireComplete(): InjuryProfile {
        require(complete) { "承受档/恢复能力档/外显档三档必须齐全" }
        return this
    }

    companion object {
        fun default(): InjuryProfile = InjuryProfile(
            tolerance = ToleranceTier.MEDIUM,
            recoverySpeed = RecoverySpeedTier.MEDIUM,
            painShow = PainShowTier.OBVIOUS,
            toleranceBasis = emptySet(),
        )
    }
}

/** 恢复档位级平移：1–3 档内钳位，慢更慢、快更快。 */
internal object InjuryProfileAdjust {
    fun recovery(base: RecoveryGrade, speed: RecoverySpeedTier): RecoveryGrade {
        val shifted = speed.shift(base.level)
        return RecoveryGrade.values().first { it.level == shifted }
    }
}
