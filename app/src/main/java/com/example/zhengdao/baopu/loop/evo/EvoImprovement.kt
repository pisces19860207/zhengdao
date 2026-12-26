// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百零九批 · 自进化评测「实际改善」三态与最小改善幅度契约：
// 786 判分器的两个指标都是「整数分子 / 固定分母」：
//   overall_accuracy    = 判对条数 / 100（最小可分辨步进 0.01 = 多判对 1 条）
//   hallucination_rate  = 幻觉条数 / 18 （最小可分辨步进 1/18 ≈ 0.055556 = 少幻觉 1 条）
// 门槛取「一个真实条目」而非 1e-9 浮点噪声：低于这一格的差值不可能来自真实判分进步，
// 只能是报告小数位舍入或同分不同字节的预测写法差异，不得反复触发自进化。
// 门槛配置由 tools/evo-eval-report.py 落盘为 786改善门槛.json，消费端读盘并校验；
// 缺失/非法/低于单条粒度/未对齐整数步进一律明确拒绝，不静默回退到宽松值。
package com.example.zhengdao.baopu.loop.evo

import java.io.File
import java.io.IOException
import org.json.JSONException
import org.json.JSONObject

/** 评测三态：只有 [ACTUAL_IMPROVEMENT] 才可进入下一阶段（双审→人批）。 */
internal enum class EvoEvalVerdict(val cn: String) {
    ACTUAL_IMPROVEMENT("有实际改善"),
    NO_IMPROVEMENT("无改善"),
    REGRESSION("有退步"),
}

/** 显式最小改善幅度：两项指标各自以「至少 1 个真实条目」为最小有意义步进。 */
internal data class EvoImprovementThreshold(
    val minAccuracyGain: Double,
    val minHallucinationReduction: Double,
) {
    companion object {
        const val ACCURACY_DENOMINATOR = 100
        const val HALLUCINATION_DENOMINATOR = 18

        /** 0.01 = 100 条真值里至少多判对 1 条；1/18 ≈ 0.055556 = 18 条未知里至少少幻觉 1 条。 */
        val DEFAULT = EvoImprovementThreshold(
            minAccuracyGain = 1.0 / ACCURACY_DENOMINATOR,
            minHallucinationReduction = 1.0 / HALLUCINATION_DENOMINATOR,
        )

        /** 校验门槛合法性；返回 null 表示合法，否则返回拒绝原因。 */
        fun validate(t: EvoImprovementThreshold?): String? {
            if (t == null) return "门槛配置缺失"
            return aligned(t.minAccuracyGain, ACCURACY_DENOMINATOR, "minAccuracyGain")
                ?: aligned(t.minHallucinationReduction, HALLUCINATION_DENOMINATOR, "minHallucinationReduction")
        }

        private fun aligned(value: Double, denominator: Int, name: String): String? {
            if (!value.isFinite() || value <= 0.0 || value > 1.0) return "$name 必须是 (0,1] 内有限数"
            val steps = value * denominator
            val nearest = kotlin.math.round(steps).toInt()
            if (nearest < 1) return "$name 小于最小可分辨粒度 1/$denominator（浮点噪声不得当门槛）"
            if (kotlin.math.abs(steps - nearest) > 1e-6) return "$name 未对齐 1/$denominator 的整数步进"
            return null
        }
    }

    fun accuracySteps(): Int = kotlin.math.round(minAccuracyGain * ACCURACY_DENOMINATOR).toInt()
    fun hallucinationSteps(): Int = kotlin.math.round(minHallucinationReduction * HALLUCINATION_DENOMINATOR).toInt()
}

/** 门槛读盘结果：要么有合法门槛，要么给出明确失败口径（不静默回落默认）。 */
internal data class EvoThresholdRead(
    val threshold: EvoImprovementThreshold? = null,
    val fail: EvoVerifyFail? = null,
    val detail: String = "",
)

internal object EvoImprovementPolicy {
    const val THRESHOLD_FILE = "786改善门槛.json"
    const val VERSION = 1
    val DEFAULT: EvoImprovementThreshold get() = EvoImprovementThreshold.DEFAULT

    fun read(file: File): EvoThresholdRead {
        if (!file.isFile) return EvoThresholdRead(fail = EvoVerifyFail.THRESHOLD_MISSING, detail = THRESHOLD_FILE)
        val o = try {
            JSONObject(file.readText(Charsets.UTF_8))
        } catch (e: IOException) {
            return EvoThresholdRead(fail = EvoVerifyFail.THRESHOLD_INVALID, detail = "${THRESHOLD_FILE} 读失败")
        } catch (e: JSONException) {
            return EvoThresholdRead(fail = EvoVerifyFail.THRESHOLD_INVALID, detail = "${THRESHOLD_FILE} 不是合法 JSON")
        }
        if (o.optInt("v", -1) != VERSION ||
            o.optInt("accuracyDenominator", -1) != EvoImprovementThreshold.ACCURACY_DENOMINATOR ||
            o.optInt("hallucinationDenominator", -1) != EvoImprovementThreshold.HALLUCINATION_DENOMINATOR
        ) {
            return EvoThresholdRead(fail = EvoVerifyFail.THRESHOLD_INVALID, detail = "${THRESHOLD_FILE} 版本或分母不符")
        }
        val minAcc = o.optDouble("minAccuracyGain", Double.NaN)
        val minHall = o.optDouble("minHallucinationReduction", Double.NaN)
        val t = EvoImprovementThreshold(minAcc, minHall)
        val bad = EvoImprovementThreshold.validate(t)
        return if (bad == null) EvoThresholdRead(threshold = t)
        else EvoThresholdRead(fail = EvoVerifyFail.THRESHOLD_INVALID, detail = bad)
    }
}
