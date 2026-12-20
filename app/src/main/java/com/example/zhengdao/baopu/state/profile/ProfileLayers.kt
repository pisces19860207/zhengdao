// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百五十批 · 画像三层与三套时效（S3）：别用一个 TTL。
//   · 价值观层：长期看重什么 —— 90 天
//   · 口味层：题材/风格偏好 —— 30 天
//   · 状态层：当前累不累/赶不赶 —— 当天（按 UTC+8 自然日）
//
// 边界：超过时效的条目不再参与先验；TTL 各自独立，S3 判据见 [SimulatedUserChecks.ttlSpecs]。
//
// 零 Android / 零 IO / 零时钟：now 一律由调用方传入。
package com.example.zhengdao.baopu.state.profile

/** 画像三层（S3）。 */
internal enum class ProfileLayer(val label: String) {
    VALUES("价值观层"),
    TASTE("口味层"),
    STATE("状态层"),
}

/** 一层的时效说明：要么「N 天」，要么「当天」。 */
internal data class LayerTtl(
    val layer: ProfileLayer,
    val maxAgeDays: Long?,
    val sameDay: Boolean,
) {
    init {
        require((maxAgeDays != null) != sameDay) { "TTL 只能是 N 天或当天（二选一）：$layer" }
        require(maxAgeDays == null || maxAgeDays > 0L) { "TTL 天数必须为正：$maxAgeDays" }
    }

    val token: String get() = if (sameDay) "当天" else "${maxAgeDays}天"
}

internal object ProfileTtl {
    const val DAY_MS = 24L * 60L * 60L * 1000L
    const val VALUES_DAYS = 90L
    const val TASTE_DAYS = 30L

    /** 生产真源：价值观 90 天 · 口味 30 天 · 状态 当天。 */
    fun specOf(layer: ProfileLayer): LayerTtl {
        if (SimulatedUserSwitch.sharedTtl30Days) return LayerTtl(layer, TASTE_DAYS, false)
        return when (layer) {
            ProfileLayer.VALUES -> LayerTtl(layer, VALUES_DAYS, false)
            ProfileLayer.TASTE -> LayerTtl(layer, TASTE_DAYS, false)
            ProfileLayer.STATE -> LayerTtl(layer, null, true)
        }
    }

    fun specs(): Map<ProfileLayer, LayerTtl> =
        ProfileLayer.entries.associateWith { specOf(it) }

    /** 是否仍在时效内（边界：第 N 天当天仍有效，超过才过期）。 */
    fun isFresh(layer: ProfileLayer, observedAtMs: Long, nowMs: Long): Boolean {
        require(observedAtMs > 0L) { "观测时刻不合法：$observedAtMs" }
        require(nowMs >= observedAtMs) { "now 早于观测时刻：$nowMs < $observedAtMs" }
        val spec = specOf(layer)
        return if (spec.sameDay) {
            civilDayIndex(observedAtMs) == civilDayIndex(nowMs)
        } else {
            nowMs - observedAtMs <= spec.maxAgeDays!! * DAY_MS
        }
    }
}

/** 一条带层的画像条目：必须带证据（S1）与观测时刻（S3）。 */
internal data class LayeredClaim(
    val layer: ProfileLayer,
    val text: String,
    val evidence: UserEvidence,
    val observedAtMs: Long,
) {
    init {
        require(text.isNotBlank()) { "画像条目不许为空" }
        require(observedAtMs > 0L) { "画像条目观测时刻不合法：$observedAtMs" }
    }
}