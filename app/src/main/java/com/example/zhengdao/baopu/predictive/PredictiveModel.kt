// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十一批 · 预测编码的纯数据形态（零 Android、零时钟、零 IO）。
// 「上一拍已给的档」才有值；缺的/absent/冲突的维度不进押注，绝不造默认档。
package com.example.zhengdao.baopu.predictive

/**
 * 一拍里某一维的已给档位：dim 取自 SimDim.name（档域由业主包声明，本包不新造刻度）。
 * [level] 只能是「上一拍确实写过的档」——缺的维根本不会出现在这里（absent）。
 */
internal data class PredictiveLevel(val dim: String, val level: Int) {
    init {
        require(dim.isNotBlank()) { "预测维度名不得为空" }
    }
}

/** 押注：下一拍各维档（惯性延续上一拍已给档）；[basis] 记一句可解释依据。 */
internal data class Prediction(
    val beat: Int,
    val predicted: List<PredictiveLevel>,
    val basis: String,
) {
    /** 押注只有同维一条；按 dim 排序保证渲染/断言不依赖插入顺序。 */
    fun byDim(): Map<String, Int> = predicted.associate { it.dim to it.level }
}

/**
 * 惊异读数：预测档 vs 实际档，逐维算出最大档差并分档。
 * [report] 仅在 [tier] == HIGH 时为真（阈值档；低惊异不刷屏）。
 * 冲突/缺数据 ⇒ [tier] = UNKNOWN、[report] = false（不硬算）。
 */
internal data class SurpriseReading(
    val beat: Int,
    val tier: SurpriseTier,
    val delta: Int,
    val dim: String,
    val predicted: Int?,
    val actual: Int?,
    val report: Boolean,
) {
    /** 一行可读文本（给反思/回看链）；只在 [report] 时由出口写出。 */
    fun line(): String = "拍=$beat｜押=$dim:$predicted｜实=$dim:$actual｜差=${delta}档｜惊异=${tier.cn}"
}
