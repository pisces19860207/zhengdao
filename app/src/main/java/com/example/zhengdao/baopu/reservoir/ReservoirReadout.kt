// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十四批 · 低维线性/逻辑读出（共享一份 reservoir，每候选只读 16→4）。
//
// 四个出口（全部只是影子读数，不裁决、不改档、不写任何状态）：
//   rankScore     排序分（线性头；候选可叠加自身低维档位项，不重建网）
//   nextSurprise  下一状态/惊异预测（逻辑头，0..1）
//   anomalyScore  异常分（逻辑头，0..1）
//   gateHint      门控建议（线性头 [0,1] → 0..3 档建议；只是建议，绝不落地）
package com.example.zhengdao.baopu.reservoir

import kotlin.math.exp
import kotlin.math.roundToInt

internal data class ReservoirOutput(
    val rankScore: Double,
    val nextSurprise: Double,
    val anomalyScore: Double,
    val gateHint: Int,
)

/** 候选的低维档位（只收 0..3 的整数档；候选只读共享 readout，不各开一张网）。 */
internal data class CandidateTiers(
    val id: String,
    val relevanceTier: Int,
    val urgencyTier: Int,
    val ruleTier: Int,
    val contextTier: Int,
) {
    init {
        require(relevanceTier in 0..3 && urgencyTier in 0..3 && ruleTier in 0..3 && contextTier in 0..3) {
            "候选档位必须落在 0..3"
        }
    }
}

internal data class CandidateRank(val id: String, val score: Double)

/**
 * 冻结读出权重：每个头 FEATURE_DIM+1（末位偏置）。离线训练后写死，运行期只读。
 */
internal class ReservoirReadoutWeights(
    val rank: FloatArray,
    val nextSurprise: FloatArray,
    val anomaly: FloatArray,
    val gate: FloatArray,
    val trainedRows: Int = 0,
    val trainSessions: Int = 0,
    val testNote: String = "",
) {
    init {
        val need = ReservoirParams.FEATURE_DIM + 1
        require(rank.size == need && nextSurprise.size == need && anomaly.size == need && gate.size == need) {
            "每个读出头的权重长度必须为 $need"
        }
    }
}

internal object ReservoirReadout {

    const val FEATURE_DIM = ReservoirParams.FEATURE_DIM
    const val WEIGHT_LEN = FEATURE_DIM + 1

    /** 线性头：w[0..15]·features + w[16]。 */
    fun linear(weights: FloatArray, features: FloatArray): Double {
        var sum = weights[FEATURE_DIM].toDouble()
        for (i in 0 until FEATURE_DIM) sum += weights[i] * features[i]
        return sum
    }

    fun sigmoid(z: Double): Double = 1.0 / (1.0 + exp(-z.coerceIn(-30.0, 30.0)))

    /** 共享 16 维特征 → 四出口。纯函数，不改特征、不改 reservoir。 */
    fun score(weights: ReservoirReadoutWeights, features: FloatArray): ReservoirOutput {
        require(features.size == FEATURE_DIM) { "特征维数必须为 $FEATURE_DIM" }
        val gateValue = linear(weights.gate, features)
        val gateHint = (gateValue.coerceIn(0.0, 1.0) * 3.0).roundToInt().coerceIn(0, 3)
        return ReservoirOutput(
            rankScore = linear(weights.rank, features),
            nextSurprise = sigmoid(linear(weights.nextSurprise, features)),
            anomalyScore = sigmoid(linear(weights.anomaly, features)),
            gateHint = gateHint,
        )
    }

    /** 候选排序分 = 共享 rank 头基分 ＋ 候选自身低维档位项（不重跑 reservoir）。 */
    fun rankWithCandidate(baseScore: Double, candidate: CandidateTiers): Double =
        baseScore + 0.25 * candidate.relevanceTier + 0.15 * candidate.urgencyTier +
            0.10 * candidate.ruleTier + 0.10 * candidate.contextTier

    /** 16 个候选共用一次基分，再各自只加 4 个低维档位项。 */
    fun rankAll(baseScore: Double, candidates: List<CandidateTiers>): List<CandidateRank> =
        candidates.map { CandidateRank(it.id, rankWithCandidate(baseScore, it)) }

    /** 零权重（未训练占位）：四出口全为中性值，不冒充已训练。 */
    fun zero(): ReservoirReadoutWeights = ReservoirReadoutWeights(
        rank = FloatArray(WEIGHT_LEN),
        nextSurprise = FloatArray(WEIGHT_LEN),
        anomaly = FloatArray(WEIGHT_LEN),
        gate = FloatArray(WEIGHT_LEN),
    )
}