// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百一十七批 · 外发花费预算拨盘：权重表（数据层，零 Android 依赖）。
//
// 三条口径（派工单判据④）：
//   ① 价目/权重一律来自 json，代码里不出现任何价格字面量；
//   ② json 必须带 source 与 asOf（缺一个就拒收，fail closed）；
//   ③ 三类「烧额度」动作（图像生成 / 视觉 / 评测 V35）缺任一权重也拒收。
package com.example.zhengdao.baopu.spend

import org.json.JSONObject

/** 三类「烧额度」动作（key 与 weights.json 的字段一一对应）。 */
internal enum class SpendAction(val key: String, val label: String) {
    IMAGE_GENERATION("image_generation", "图像生成"),
    VISION_DESCRIBE("vision_describe", "视觉描述"),
    EVAL_V35("eval_v35", "评测（V35）"),
}

/**
 * 随包发布的权重表（只读、不联网、不回写）。
 *
 * @param unitLabel 抽象计量单位名（json 给；代码不写死货币）
 * @param source 权重出处（json 必填）
 * @param asOf 权重生效日期（json 必填）
 * @param weights 动作 key → 权重（json 给；全为正整数）
 */
internal data class SpendWeights(
    val schema: String,
    val unitLabel: String,
    val source: String,
    val asOf: String,
    val weights: Map<String, Int>,
) {
    fun weightOf(action: SpendAction): Int =
        weights[action.key] ?: error("权重表缺「${action.label}」（$source @ $asOf）")

    companion object {
        /** 随包资源：`app/src/main/assets/baopu/spend/weights.json`。 */
        const val ASSET_PATH: String = "baopu/spend/weights.json"

        /** 解析即校验：缺 source / asOf / unitLabel，或任一动作为缺少正权重 ⇒ 抛异常。 */
        fun parse(json: String): SpendWeights {
            val root = JSONObject(json)
            val source = root.optString("source").trim()
            val asOf = root.optString("asOf").trim()
            val unitLabel = root.optString("unitLabel").trim()
            require(source.isNotEmpty()) { "花费权重表缺 source" }
            require(asOf.isNotEmpty()) { "花费权重表缺 asOf" }
            require(unitLabel.isNotEmpty()) { "花费权重表缺 unitLabel" }
            val table = root.optJSONObject("weights") ?: throw IllegalArgumentException("花费权重表缺 weights")
            val out = LinkedHashMap<String, Int>()
            for (action in SpendAction.entries) {
                val weight = table.optInt(action.key, 0)
                require(weight > 0) { "花费权重表动作 ${action.key} 权重必须为正整数" }
                out[action.key] = weight
            }
            return SpendWeights(
                schema = root.optString("schema"),
                unitLabel = unitLabel,
                source = source,
                asOf = asOf,
                weights = out,
            )
        }
    }
}