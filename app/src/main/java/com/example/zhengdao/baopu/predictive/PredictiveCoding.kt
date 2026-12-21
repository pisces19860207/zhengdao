// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十一批 · 规则版预测编码判据（纯函数、零 IO、零时钟、零裁决）。
// 三段：predict（先押一步）→ surprise（兑现算档差）→ reportLine（只把高惊异那一行交出去）。
// 不写判定、不打断主流程、不改任何 SimLevel；冲突/缺数据标 unknown，不硬算。
package com.example.zhengdao.baopu.predictive

import kotlin.math.abs

internal object PredictiveCoding {

    /** ① 先押一步：惯性延续——下一拍各维档 = 上一拍已给档；缺的维不押（absent，不造默认档）。 */
    fun predict(beat: Int, previous: List<PredictiveLevel>): Prediction =
        Prediction(
            beat = beat,
            predicted = previous.sortedBy { it.dim }.map { PredictiveLevel(it.dim, it.level) },
            basis = "惯性延续上一拍已给档",
        )

    /**
     * ② 兑现算惊异：逐共同维取 |预测档 − 实际档| 的最大值，按 [PredictivePolicy.tierOf] 分档。
     * 冲突/缺数据 → UNKNOWN（不硬算、不报）：
     *   · 押注或实际为空 ⇒ 无可比维；
     *   · 实际里同维出现两条不同档 ⇒ 冲突；
     *   · 没有任何共同维 ⇒ 缺数据。
     */
    fun surprise(prediction: Prediction, actual: List<PredictiveLevel>): SurpriseReading {
        val bet = prediction.byDim()
        val real = actual.groupBy { it.dim }
        if (bet.isEmpty() || actual.isEmpty() || conflicted(real)) return unknown(prediction.beat)
        val common = bet.keys.intersect(real.keys)
        if (common.isEmpty()) return unknown(prediction.beat)
        val worst = common.mapNotNull { dim ->
            val act = real[dim]!!.first().level
            val delta = abs(bet[dim]!! - act)
            Triple(dim, delta, act)
        }.maxByOrNull { it.second } ?: return unknown(prediction.beat)
        val (dim, delta, act) = worst
        val tier = PredictivePolicy.tierOf(delta)
        return SurpriseReading(
            beat = prediction.beat,
            tier = tier,
            delta = delta,
            dim = dim,
            predicted = bet[dim],
            actual = act,
            report = tier == PredictivePolicy.REPORT_TIER,
        )
    }

    /** ③ 只把高惊异那一行交出去；低惊异/UNKNOWN ⇒ null（不刷屏）。 */
    fun reportLine(reading: SurpriseReading): String? =
        if (reading.report) PredictivePolicy.LINE_HEAD + " " + reading.line() else null

    /** UNKNOWN 固定形状：不硬算、不报、无维度与档位。 */
    private fun unknown(beat: Int): SurpriseReading = SurpriseReading(
        beat = beat,
        tier = SurpriseTier.UNKNOWN,
        delta = -1,
        dim = "",
        predicted = null,
        actual = null,
        report = false,
    )

    /** 同维两条不同档即为冲突（同维同档不算）。 */
    private fun conflicted(real: Map<String, List<PredictiveLevel>>): Boolean =
        real.values.any { entries -> entries.map { it.level }.distinct().size > 1 }
}
