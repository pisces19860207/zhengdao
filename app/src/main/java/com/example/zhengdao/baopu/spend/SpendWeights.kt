// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百一十七批 · 外发花费预算拨盘：权重表（数据层，零 Android 依赖）。
// 第一千五百批 · 补齐 schema 与 asOf 日期校验（非法一律拒收，fail closed）。
//
// 三条口径（派工单判据④）：
//   ① 价目/权重一律来自 json，代码里不出现任何价格字面量；
//   ② json 必须带 schema / source / asOf（缺一个或日期非法就拒收，fail closed）；
//   ③ 三类「烧额度」动作（图像生成 / 视觉 / 评测 V35）缺任一权重也拒收。
package com.example.zhengdao.baopu.spend

import java.time.LocalDate
import java.time.ZoneId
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
 * @param schema 权重表格式版本（随包表必须是 [SCHEMA_V1]；解析层只要求非空以兼容 717 夹具）
 * @param unitLabel 抽象计量单位名（json 给；代码不写死货币）
 * @param source 权重出处（json 必填）
 * @param asOf 权重生效日期（json 必填，ISO yyyy-MM-dd）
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

    /** 安装期校验：随包表 schema 必须是当前版本，asOf 不得是未来或超过 [MAX_AGE_DAYS] 天。 */
    fun validForInstall(nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): String? {
        if (schema != SCHEMA_V1) return "权重表 schema 不支持：$schema（期望 $SCHEMA_V1）"
        val date = runCatching { LocalDate.parse(asOf) }.getOrNull()
            ?: return "权重表 asOf 不是合法日期：$asOf"
        val today = java.time.Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        if (date.isAfter(today)) return "权重表 asOf 在未来：$asOf"
        if (date.isBefore(today.minusDays(MAX_AGE_DAYS.toLong()))) {
            return "权重表 asOf 已过期（超过 $MAX_AGE_DAYS 天）：$asOf"
        }
        return null
    }

    companion object {
        /** 随包资源：`app/src/main/assets/baopu/spend/weights.json`。 */
        const val ASSET_PATH: String = "baopu/spend/weights.json"

        const val SCHEMA_V1: String = "zhengdao.spend-weights/v1"

        const val MAX_AGE_DAYS: Int = 90

        /** 解析即校验：缺 schema/source/asOf/unitLabel、日期非法或任一动作权重非正 ⇒ 抛异常。 */
        fun parse(json: String): SpendWeights {
            val root = JSONObject(json)
            val schema = root.optString("schema").trim()
            val source = root.optString("source").trim()
            val asOf = root.optString("asOf").trim()
            val unitLabel = root.optString("unitLabel").trim()
            require(schema.isNotEmpty()) { "花费权重表缺 schema" }
            require(source.isNotEmpty()) { "花费权重表缺 source" }
            require(asOf.isNotEmpty()) { "花费权重表缺 asOf" }
            require(runCatching { LocalDate.parse(asOf) }.isSuccess) { "花费权重表 asOf 不是合法日期：$asOf" }
            require(unitLabel.isNotEmpty()) { "花费权重表缺 unitLabel" }
            val table = root.optJSONObject("weights") ?: throw IllegalArgumentException("花费权重表缺 weights")
            val out = LinkedHashMap<String, Int>()
            for (action in SpendAction.entries) {
                val weight = table.optInt(action.key, 0)
                require(weight > 0) { "花费权重表动作 ${action.key} 权重必须为正整数" }
                out[action.key] = weight
            }
            return SpendWeights(
                schema = schema,
                unitLabel = unitLabel,
                source = source,
                asOf = asOf,
                weights = out,
            )
        }
    }
}
