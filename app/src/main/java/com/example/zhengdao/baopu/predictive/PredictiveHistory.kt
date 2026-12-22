// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百六十七批 · 预测历史（纯数据 + 只读回显口；零 IO、零时钟、零裁决）。
// 一条预测 = 预测 id / 预测 / 实际 / 偏差 / 时间；缺预测或缺实际 ⇒ 不写账（absent，不造）。
package com.example.zhengdao.baopu.predictive

/** 预测历史一条：落盘字段五样齐（预测 id / 预测 / 实际 / 偏差 / 时间）。 */
internal data class PredictiveRecord(
    val id: String,
    val beat: Int,
    val predicted: List<PredictiveLevel>,
    val actual: List<PredictiveLevel>,
    val delta: Int,
    val tier: SurpriseTier,
    val atMs: Long,
) {
    init {
        require(id.isNotBlank()) { "预测历史必须带预测 id" }
        require(atMs >= 0L) { "预测时间不得为负：$atMs" }
        require(delta >= 0) { "预测偏差不得为负：$delta" }
        require(predicted.isNotEmpty()) { "缺预测不得写入预测账" }
        require(actual.isNotEmpty()) { "缺实际不得写入预测账" }
        require(predicted.map { it.dim }.distinct().size == predicted.size) { "预测账预测维度不得重复" }
        require(actual.map { it.dim }.distinct().size == actual.size) { "预测账实际维度不得重复" }
        require(tier != SurpriseTier.UNKNOWN) { "未知惊异不得写入预测账" }
    }

    fun predictedLine(): String = predicted.sortedBy { it.dim }.joinToString(",") { it.dim + "=" + it.level }

    fun actualLine(): String = actual.sortedBy { it.dim }.joinToString(",") { it.dim + "=" + it.level }

    /** 一行只读回显：只列差异与偏差，不带任何裁决词。 */
    fun line(): String =
        LINE_HEAD + " id=$id｜拍=$beat｜预测=${predictedLine()}｜实际=${actualLine()}｜偏差=${delta}档｜惊异=${tier.cn}｜时间=$atMs"

    companion object {
        const val LINE_HEAD = "[预测账]"
        const val ABSENT_LINE = LINE_HEAD + " absent"
    }
}

/** 预测账只读回显口：世界模型门面经 SimStep 读这一行（无记录 ⇒ absent，不沿用旧值造）。 */
internal object PredictiveHistoryReadPort {
    @Volatile
    private var latest: String = PredictiveRecord.ABSENT_LINE

    fun line(): String = latest

    fun update(line: String) {
        latest = line
    }

    fun reset() {
        latest = PredictiveRecord.ABSENT_LINE
    }
}