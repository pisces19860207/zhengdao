// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百六十九批返修 · 776 自动提案的 786 判分契约（收据）：
// 只有 `tools/evo-eval-report.py` 真跑 786 grader 之后才写这几件——收据钉住并校验：
// ① 真值集 SHA（EvoTruth786.PINNED_SHA256）；② 判分针对的当前生效值（fromValue，换档后旧收据作废）；
// ③ 生成时刻不早于该参数上一次生效、也不晚于本次 settle；
// ④ 改前/改后各是一份真 grader 报告（input SHA 与收据相符，且两臂不是同一份预测）。
// 消费端不认手写报告：没有收据、指纹不符、过期/跨档 ⇒ 一律 null（不产提案）。
package com.example.zhengdao.baopu.loop.evo

import java.io.File
import org.json.JSONObject

/** 786 改前/改后判分收据（生产契约）。字段缺失/不合法 ⇒ [read] 返回 null。 */
internal data class EvoEvalReceipt(
    val grader: String,
    val truthSha256: String,
    val param: EvoParamKey,
    val fromValue: Double,
    val generatedAtMs: Long,
    val baselineInputSha256: String,
    val candidateInputSha256: String,
) {
    /** 收据是否对得上当前生效状态（新鲜度＝绑当前档位＋晚于上一次生效）。 */
    fun usableFor(ledger: EvoLedger, currentValue: Double, nowMs: Long): Boolean {
        if (grader != GraderAuthority.NARRATIVE_786.wire) return false
        if (truthSha256 != EvoTruth786.PINNED_SHA256) return false
        if (kotlin.math.abs(fromValue - currentValue) > 1e-9) return false
        if (generatedAtMs <= 0L || generatedAtMs > nowMs) return false
        val lastAt = ledger.authorizedEffectives().filter { it.param == param }.maxOfOrNull { it.atMs } ?: 0L
        if (generatedAtMs < lastAt) return false
        return baselineInputSha256 != candidateInputSha256
    }

    companion object {
        fun read(file: File): EvoEvalReceipt? {
            val o = runCatching { JSONObject(file.readText(Charsets.UTF_8)) }.getOrNull() ?: return null
            val grader = o.optString("grader")
            val truthSha = o.optString("truthSha256").lowercase()
            val param = EvoParamRegistry.byWire(o.optString("param")) ?: return null
            val fromValue = o.optDouble("fromValue", Double.NaN)
            val generatedAtMs = o.optLong("generatedAtMs", -1L)
            val baseInput = o.optString("baselineInputSha256").lowercase()
            val candInput = o.optString("candidateInputSha256").lowercase()
            if (truthSha.length != 64 || baseInput.length != 64 || candInput.length != 64) return null
            if (fromValue.isNaN() || generatedAtMs <= 0L) return null
            return EvoEvalReceipt(grader, truthSha, param, fromValue, generatedAtMs, baseInput, candInput)
        }
    }
}

/** 过了收据＋真值指纹两道的判分证明。 */
internal data class EvoVerifiedEval(val proof: EvoEvalProof, val receipt: EvoEvalReceipt)

internal object EvoEvalContract {
    const val BASELINE_REPORT = "786改前.json"
    const val CANDIDATE_REPORT = "786改后.json"
    const val RECEIPT = "786评分收据.json"

    /** 读收据 → 钉真值 SHA → 校新鲜度 → 只认 grader 报告（带 input SHA 核对）。任一不符 ⇒ null。 */
    fun verify(ledger: EvoLedger, param: EvoParamKey, currentValue: Double, nowMs: Long): EvoVerifiedEval? {
        val receipt = EvoEvalReceipt.read(File(ledger.dir, RECEIPT)) ?: return null
        if (receipt.param != param || !receipt.usableFor(ledger, currentValue, nowMs)) return null
        val baseFile = File(ledger.dir, BASELINE_REPORT)
        val candFile = File(ledger.dir, CANDIDATE_REPORT)
        val baseline = Narrative786Score.parseReportFile(baseFile, EvoTruth786.PINNED_SHA256) ?: return null
        val candidate = Narrative786Score.parseReportFile(candFile, EvoTruth786.PINNED_SHA256) ?: return null
        if (baseline.truthSha256 != receipt.truthSha256 || candidate.truthSha256 != receipt.truthSha256) return null
        val baseInput = inputShaOf(baseFile) ?: return null
        val candInput = inputShaOf(candFile) ?: return null
        if (baseInput != receipt.baselineInputSha256 || candInput != receipt.candidateInputSha256) return null
        if (baseInput == candInput) return null
        return EvoVerifiedEval(EvoEvalProof(baseline, candidate), receipt)
    }

    private fun inputShaOf(file: File): String? = runCatching {
        val o = JSONObject(file.readText(Charsets.UTF_8))
        val sha = o.optJSONObject("input")?.optString("sha256")?.lowercase() ?: return@runCatching null
        if (sha.length == 64 && sha.all { it in "0123456789abcdef" }) sha else null
    }.getOrNull()
}
