// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段C · 唯一 grader＝786 叙事评测集判分器（禁模型自评）。
// 只认 786 grade.py 产出的 narrative-eval-report/1：schema/真值分布/分母/分子逐一核对，
// 解析不出来就没有分数；不接受任何「模型自评」「感觉不错」式的输入口。
package com.example.zhengdao.baopu.loop.evo

import java.io.File
import org.json.JSONObject

internal enum class GraderAuthority(val wire: String, val cn: String) {
    NARRATIVE_786("786-narrative-eval", "786 叙事评测集判分器"),
    // 第一千四百零六批 · 786 判分器对 SNN 排序读数的扩展覆盖（本单核心）：
    // 判分对象＝排序一致率/获选质量/真实逆序反例，读数来自 1405 确定性学习器对
    // 真实 feeds 的离线回放（同 round/feeds/seed 逐字可复现）——与叙事判分同一纪律：
    // 只认机械读数、禁模型自评；两把判分器同属 786 家族闭集，账面 wire 只认本枚举。
    SNN_RANK_786("786-snn-rank-eval", "786 排序一致率判分器"),
    ;

    companion object {
        /** 786 家族收窄口：审批/恢复前提只认本闭集里的 wire，其余（含手填）一律不可生效。 */
        fun knows(wire: String): Boolean = entries.any { it.wire == wire }
    }
}

/**
 * 第一千四百六十九批返修 · 786 真值集指纹（钉死）：
 * `docs/evals/narrative/items.jsonl` 的 SHA-256（2026-12-26 实测）。
 * 自动提案的判分报告与收据都须对上这把指纹；换真值集须同批改这里与 `tools/evo-eval-report.py`。
 */
internal object EvoTruth786 {
    /** 以 git blob 的 LF 规范形态为准（CI/Linux）；Windows 的 autocrlf 同内容会得到 [PINNED_CRLF_SHA256]。 */
    const val PINNED_SHA256 = "08f8ec36dca4565e26f02fd13c1cd515a28e44255f50b134e42bfc16c34f8dd9"
    const val PINNED_CRLF_SHA256 = "44d17ecc595406a783a71a1aca7f39b2e7d5c4d965d04b8565aec82346af43a7"

    fun canonical(sha256: String): String = when (sha256.lowercase()) {
        PINNED_CRLF_SHA256 -> PINNED_SHA256
        else -> sha256.lowercase()
    }

    fun matches(actual: String, expected: String): Boolean = canonical(actual) == canonical(expected)
}

/** 786 判分读数（私有构造：只能由 [parseReport] 从 786 报告产出）。 */
internal data class Narrative786Score private constructor(
    val accuracy: Double,
    val hallucinationRate: Double,
    val truthSha256: String,
    val validItems: Int,
    /** 判对条数（分母 100）：改善判据按整数分子比，不受报告 rate 小数舍入影响。 */
    val accuracyNumerator: Int,
    /** 幻觉条数（分母 18）：同上。 */
    val hallucinationNumerator: Int,
) {
    val authority: GraderAuthority get() = GraderAuthority.NARRATIVE_786

    companion object {
        private const val SCHEMA = "narrative-eval-report/1"
        private const val TOTAL = 100
        private const val UNKNOWN_TOTAL = 18

        /** 从 786 grade.py 的 eval-report.json 解析；不合格返回 null（不猜、不补）。 */
        fun parseReport(json: String, expectedTruthSha256: String? = null): Narrative786Score? {
            val o = runCatching { JSONObject(json) }.getOrNull() ?: return null
            if (o.optString("schema") != SCHEMA) return null
            val sha = truthShaOf(o, expectedTruthSha256) ?: return null
            val metrics = o.optJSONObject("metrics") ?: return null
            val accuracy = rateOf(metrics.optJSONObject("overall_accuracy"), TOTAL) ?: return null
            val hallucination = rateOf(metrics.optJSONObject("hallucination_rate"), UNKNOWN_TOTAL) ?: return null
            val valid = o.optJSONObject("input")?.optInt("valid", -1) ?: -1
            if (valid !in 0..TOTAL) return null
            return Narrative786Score(
                accuracy.rate, hallucination.rate, sha, valid,
                accuracy.numerator, hallucination.numerator,
            )
        }

        private fun truthShaOf(o: JSONObject, expected: String?): String? {
            val truth = o.optJSONObject("truth") ?: return null
            if (truth.optInt("total", -1) != TOTAL) return null
            val counts = truth.optJSONObject("counts") ?: return null
            if (!countsOk(counts)) return null
            val sha = truth.optString("sha256")
            if (sha.length != 64) return null
            if (expected != null && !EvoTruth786.matches(sha, expected)) return null
            return EvoTruth786.canonical(sha)
        }

        private fun countsOk(counts: JSONObject): Boolean =
            counts.optInt("支持", -1) == 40 && counts.optInt("矛盾", -1) == 42 && counts.optInt("未知", -1) == UNKNOWN_TOTAL

        fun parseReportFile(file: File, expectedTruthSha256: String? = null): Narrative786Score? =
            runCatching { parseReport(file.readText(Charsets.UTF_8), expectedTruthSha256) }.getOrNull()

        private data class Fraction(val numerator: Int, val rate: Double)

        private fun rateOf(m: JSONObject?, denominator: Int): Fraction? {
            if (m == null) return null
            val n = m.optInt("numerator", -1)
            val d = m.optInt("denominator", -1)
            val rate = m.optDouble("rate", Double.NaN)
            if (n < 0 || d != denominator || rate.isNaN()) return null
            val expect = n.toDouble() / d.toDouble()
            if (kotlin.math.abs(expect - rate) > 0.0001) return null
            return Fraction(n, rate)
        }
    }
}

/** 改前/改后都必须出自 786 判分器，同一真值集。 */
internal data class EvoEvalProof(val baseline: Narrative786Score, val candidate: Narrative786Score) : EvoEvalEvidence

/**
 * 第一千四百零六批 · 786 判分证明的统一形态：叙事（776 既有）或排序（1406 扩展）。
 * EvoGuard／生效前提按本接口分派三态纪律，两种证明都过同一套「禁模型自评」闸。
 */
internal sealed interface EvoEvalEvidence

internal enum class EvoEvalFail(val why: String) {
    NO_PROOF("没有 786 判分读数"),
    TRUTH_SHA_MISMATCH("改前改后不是同一份 786 真值集"),
    HALLUCINATION_REGRESSION("幻觉率变差"),
    ACCURACY_REGRESSION("总体准确率下降"),
    NO_ACTUAL_IMPROVEMENT("无实际改善（未达最小改善幅度）"),
    THRESHOLD_INVALID("改善门槛配置缺失或非法"),
}

internal object EvoEvalGate {

    /** 三态结论：先判退步，再按显式门槛判是否达到实际改善；门槛非法一律拒绝。 */
    fun verdict(
        proof: EvoEvalProof?,
        threshold: EvoImprovementThreshold = EvoImprovementPolicy.DEFAULT,
    ): EvoEvalVerdict {
        if (proof == null || EvoImprovementThreshold.validate(threshold) != null) return EvoEvalVerdict.REGRESSION
        if (proof.baseline.truthSha256 != proof.candidate.truthSha256) return EvoEvalVerdict.REGRESSION
        val gain = accuracyGain(proof)
        val reduction = hallucinationReduction(proof)
        if (gain < 0 || reduction < 0) return EvoEvalVerdict.REGRESSION
        return if (gain >= threshold.accuracySteps() || reduction >= threshold.hallucinationSteps()) {
            EvoEvalVerdict.ACTUAL_IMPROVEMENT
        } else {
            EvoEvalVerdict.NO_IMPROVEMENT
        }
    }

    fun failures(
        proof: EvoEvalProof?,
        threshold: EvoImprovementThreshold = EvoImprovementPolicy.DEFAULT,
    ): List<EvoEvalFail> {
        if (proof == null) return listOf(EvoEvalFail.NO_PROOF)
        val out = ArrayList<EvoEvalFail>()
        if (EvoImprovementThreshold.validate(threshold) != null) out += EvoEvalFail.THRESHOLD_INVALID
        if (proof.baseline.truthSha256 != proof.candidate.truthSha256) out += EvoEvalFail.TRUTH_SHA_MISMATCH
        if (hallucinationReduction(proof) < 0) out += EvoEvalFail.HALLUCINATION_REGRESSION
        if (accuracyGain(proof) < 0) out += EvoEvalFail.ACCURACY_REGRESSION
        if (out.isEmpty() && verdict(proof, threshold) != EvoEvalVerdict.ACTUAL_IMPROVEMENT) {
            out += EvoEvalFail.NO_ACTUAL_IMPROVEMENT
        }
        return out
    }

    fun passed(
        proof: EvoEvalProof?,
        threshold: EvoImprovementThreshold = EvoImprovementPolicy.DEFAULT,
    ): Boolean = verdict(proof, threshold) == EvoEvalVerdict.ACTUAL_IMPROVEMENT

    /** 第一千四百零六批 · 按证据形态分派的统一闸口：叙事/排序各自过同纪律三态，空证据一律不过。 */
    fun passed(
        evidence: EvoEvalEvidence?,
        threshold: EvoImprovementThreshold = EvoImprovementPolicy.DEFAULT,
    ): Boolean = when (evidence) {
        null -> false
        is EvoEvalProof -> passed(evidence, threshold)
        is SnnRankEvalProof -> EvoRankEvalGate.passed(evidence)
    }

    /** 准确率提升条数（分母 100）；整数差，不掺浮点噪声。 */
    private fun accuracyGain(proof: EvoEvalProof): Int =
        proof.candidate.accuracyNumerator - proof.baseline.accuracyNumerator

    /** 幻觉率下降条数（分母 18）；负数即幻觉变差。 */
    private fun hallucinationReduction(proof: EvoEvalProof): Int =
        proof.baseline.hallucinationNumerator - proof.candidate.hallucinationNumerator
}
