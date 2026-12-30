// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十四批 · 离线 replay 样本 / 读数 / 评估（离线侧，不进影子运行入口）。
package com.example.zhengdao.baopu.reservoir

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

internal class ReplaySample(
    val features: FloatArray,
    val nextSurprise: Double,
    val anomaly: Double,
    val gate: Double,
    val rank: Double,
    val session: String,
    val timeMs: Long,
)

internal class ReplaySplit(
    val train: List<ReservoirReplayRow>,
    val test: List<ReservoirReplayRow>,
    val trainSessions: List<String>,
    val testSessions: List<String>,
)

internal data class ReadoutMetrics(
    val rows: Int,
    val nextSurpriseAcc: Double,
    val nextSurpriseBrier: Double,
    val anomalyAcc: Double,
    val anomalyBrier: Double,
    val gateMae: Double,
    val rankAcc: Double,
) {
    fun line(): String = buildString {
        append("rows=").append(rows)
        append(" 下一升级代理 acc=").append(fmt(nextSurpriseAcc)).append(" brier=").append(fmt(nextSurpriseBrier))
        append(" 异常 acc=").append(fmt(anomalyAcc)).append(" brier=").append(fmt(anomalyBrier))
        append(" 门控 MAE=").append(fmt(gateMae))
        append(" 排序 acc=").append(fmt(rankAcc))
    }

    private fun fmt(x: Double): String = String.format(Locale.ROOT, "%.3f", x)
}

internal class TrainedReadout(
    val weights: ReservoirReadoutWeights,
    val train: ReadoutMetrics,
    val test: ReadoutMetrics,
)

internal object ReservoirEvaluator {

    /** 在冻结权重上评估四出口读数（测试/离线用，不改任何状态）。 */
    fun evaluate(weights: ReservoirReadoutWeights, samples: List<ReplaySample>): ReadoutMetrics {
        if (samples.isEmpty()) {
            return ReadoutMetrics(0, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN)
        }
        var nextHit = 0
        var anomHit = 0
        var rankHit = 0
        var nextBrier = 0.0
        var anomBrier = 0.0
        var gateAbs = 0.0
        for (s in samples) {
            val out = ReservoirReadout.score(weights, s.features)
            val nextPred = if (out.nextSurprise >= 0.5) 1.0 else 0.0
            val anomPred = if (out.anomalyScore >= 0.5) 1.0 else 0.0
            val rankPred = if (ReservoirReadout.linear(weights.rank, s.features) >= 0.5) 1.0 else 0.0
            if (nextPred == s.nextSurprise) nextHit++
            if (anomPred == s.anomaly) anomHit++
            if (rankPred == s.rank) rankHit++
            nextBrier += (out.nextSurprise - s.nextSurprise) * (out.nextSurprise - s.nextSurprise)
            anomBrier += (out.anomalyScore - s.anomaly) * (out.anomalyScore - s.anomaly)
            gateAbs += abs(out.gateHint - s.gate * 3.0)
        }
        val n = samples.size.toDouble()
        return ReadoutMetrics(
            rows = samples.size,
            nextSurpriseAcc = nextHit / n,
            nextSurpriseBrier = nextBrier / n,
            anomalyAcc = anomHit / n,
            anomalyBrier = anomBrier / n,
            gateMae = gateAbs / n,
            rankAcc = rankHit / n,
        )
    }

    fun baseRate(samples: List<ReplaySample>): Double =
        if (samples.isEmpty()) 0.0 else samples.sumOf { it.nextSurprise } / samples.size

    /** 离线 legacy 账本的 spikeRate 相邻差量化到 -3..3（离线特征，不是真实 RPE）。 */
    fun bucketDelta(delta: Double): Int = (delta * 100.0).roundToInt().coerceIn(-3, 3)

    /** 四舍五入到小数点后 digits 位（离线写权重/报告用）。 */
    fun rounded(source: FloatArray, digits: Int = 4): FloatArray {
        var scale = 1f
        repeat(digits) { scale *= 10f }
        return FloatArray(source.size) { Math.round(source[it] * scale) / scale }
    }
}