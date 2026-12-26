// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百六十九批返修 · 776 自动提案的 786 判分契约（收据）：
// 只有 `tools/evo-eval-report.py` 真跑 786 grader 之后才写这几件——收据钉住并校验：
// ① 真值集 SHA（EvoTruth786.PINNED_SHA256）；② 判分针对的当前生效值（fromValue，换档后旧收据作废）；
// ③ 生成时刻不早于该参数上一次生效、也不晚于本次 settle；
// ④ 改前/改后各是一份真 grader 报告（input SHA 与收据相符，且两臂不是同一份预测）；
// ⑤ 第一千五百零八批：两份报告文件（786改前.json／786改后.json）的原始字节 SHA-256 进收据
//    （baselineReportSha256／candidateReportSha256），消费端重新读文件 bytes 重算 SHA-256 逐字节复核，
//    不拿收据自报值当结果；只改报告里的准确率/幻觉率（保留 input/truth SHA 不变）或只改一个字节都会被拒。
// 旧 v1 收据（无 ⑤ 的两把报告 SHA）一律拒收：read 返回 null ⇒ verify 失败 ⇒ 不产提案（不做旧格式绕过）。
// 可信边界：收据与报告同为工作区明文文件，本轮封死的是「只单方面改报告字段/字节」；
// 能同时改写报告与收据的本地对手不在本契约防线内（后续由受信任 App 侧签发收据才可闭合）。
// 消费端不认手写报告：没有收据、指纹不符、过期/跨档、报告缺失/读失败/字节 SHA 不符 ⇒ 一律不产提案。
package com.example.zhengdao.baopu.loop.evo

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import org.json.JSONException
import org.json.JSONObject

/** SHA-256 十六进制工具（收据字段校验与报告字节复核共用）。 */
internal object EvoSha256 {
    private const val HEX = "0123456789abcdef"

    fun ofBytes(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun isHash(s: String): Boolean = s.length == 64 && s.all { it in HEX }
}

/** 786 报告复核失败原因：消费端明确失败口径（缺文件/读失败/字节不符/内容不合格各有其名，不静默降级）。 */
internal enum class EvoVerifyFail(val why: String) {
    NO_RECEIPT("没有合法 786 评分收据（缺失/损坏/旧 v1 缺报告 SHA）"),
    RECEIPT_MISMATCH("收据与当前参数/生效档位/新鲜度不符"),
    REPORT_MISSING("786 判分报告文件不存在"),
    REPORT_UNREADABLE("786 判分报告读取失败"),
    REPORT_SHA_MISMATCH("786 判分报告字节 SHA-256 与收据不符"),
    REPORT_INVALID("786 判分报告内容不合格"),
    INPUT_SHA_MISMATCH("报告 input.sha256 与收据不符"),
    SAME_INPUT("改前改后是同一份预测"),
}

/** 收据验真结果：要么 [verified] 非空，要么 [fail] 给出明确原因。 */
internal data class EvoVerifyResult(
    val verified: EvoVerifiedEval? = null,
    val fail: EvoVerifyFail? = null,
    val detail: String = "",
) {
    val ok: Boolean get() = verified != null
}

/** 786 改前/改后判分收据（生产契约）。字段缺失/不合法/旧版本 ⇒ [read] 返回 null。 */
internal data class EvoEvalReceipt(
    val grader: String,
    val truthSha256: String,
    val param: EvoParamKey,
    val fromValue: Double,
    val generatedAtMs: Long,
    val baselineInputSha256: String,
    val candidateInputSha256: String,
    val baselineReportSha256: String,
    val candidateReportSha256: String,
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
        /** 收据版本：v2 = 绑定两份报告文件原始字节 SHA-256；v1（旧，无报告 SHA）一律拒绝。 */
        const val VERSION = 2

        fun read(file: File): EvoEvalReceipt? {
            val o = try {
                JSONObject(file.readText(Charsets.UTF_8))
            } catch (e: IOException) {
                return null
            } catch (e: JSONException) {
                return null
            }
            if (o.optInt("v", -1) != VERSION) return null // 旧 v1 收据缺报告 SHA：拒收，不得绕过
            val grader = o.optString("grader")
            val truthSha = o.optString("truthSha256").lowercase()
            val param = EvoParamRegistry.byWire(o.optString("param")) ?: return null
            val fromValue = o.optDouble("fromValue", Double.NaN)
            val generatedAtMs = o.optLong("generatedAtMs", -1L)
            val baseInput = o.optString("baselineInputSha256").lowercase()
            val candInput = o.optString("candidateInputSha256").lowercase()
            val baseReport = o.optString("baselineReportSha256").lowercase()
            val candReport = o.optString("candidateReportSha256").lowercase()
            if (!EvoSha256.isHash(truthSha) || !EvoSha256.isHash(baseInput) || !EvoSha256.isHash(candInput) ||
                !EvoSha256.isHash(baseReport) || !EvoSha256.isHash(candReport)) return null
            if (fromValue.isNaN() || generatedAtMs <= 0L) return null
            return EvoEvalReceipt(
                grader, truthSha, param, fromValue, generatedAtMs,
                baseInput, candInput, baseReport, candReport,
            )
        }
    }
}

/** 过了收据＋真值指纹两道＋报告字节 SHA-256 复核的判分证明。 */
internal data class EvoVerifiedEval(val proof: EvoEvalProof, val receipt: EvoEvalReceipt)

internal object EvoEvalContract {
    const val BASELINE_REPORT = "786改前.json"
    const val CANDIDATE_REPORT = "786改后.json"
    const val RECEIPT = "786评分收据.json"

    private sealed class ReportBytes {
        class Ok(val bytes: ByteArray) : ReportBytes()
        class Fail(val fail: EvoVerifyFail, val detail: String) : ReportBytes()
    }

    private data class ParsedArm(val score: Narrative786Score, val inputSha256: String)

    /**
     * 读收据 → 钉真值 SHA → 校新鲜度 → 按实际报告 bytes 重算 SHA-256 逐字节复核
     * → 只认 grader 报告（input SHA 核对）。任一不符 ⇒ null（不产提案）。
     */
    fun verify(ledger: EvoLedger, param: EvoParamKey, currentValue: Double, nowMs: Long): EvoVerifiedEval? =
        verifyDetailed(ledger, param, currentValue, nowMs).verified

    /** 与 [verify] 同口径，失败时给出明确原因（缺文件/读失败/字节 SHA 不符/内容不合格各有其名）。 */
    fun verifyDetailed(ledger: EvoLedger, param: EvoParamKey, currentValue: Double, nowMs: Long): EvoVerifyResult {
        val receipt = EvoEvalReceipt.read(File(ledger.dir, RECEIPT))
            ?: return fail(EvoVerifyFail.NO_RECEIPT, RECEIPT)
        if (receipt.param != param || !receipt.usableFor(ledger, currentValue, nowMs)) {
            return fail(EvoVerifyFail.RECEIPT_MISMATCH, param.name)
        }
        val baseBytes = when (val b = checkedBytes(File(ledger.dir, BASELINE_REPORT), "改前", receipt.baselineReportSha256)) {
            is ReportBytes.Ok -> b.bytes
            is ReportBytes.Fail -> return EvoVerifyResult(fail = b.fail, detail = b.detail)
        }
        val candBytes = when (val c = checkedBytes(File(ledger.dir, CANDIDATE_REPORT), "改后", receipt.candidateReportSha256)) {
            is ReportBytes.Ok -> c.bytes
            is ReportBytes.Fail -> return EvoVerifyResult(fail = c.fail, detail = c.detail)
        }
        return authenticated(receipt, baseBytes, candBytes)
    }

    /** 读报告原文件的**原始字节**并重算 SHA-256，与收据里登记的报告 SHA 比；缺文件/读失败/不符都明确失败。 */
    private fun checkedBytes(file: File, label: String, expectedSha256: String): ReportBytes {
        if (!file.exists()) return ReportBytes.Fail(EvoVerifyFail.REPORT_MISSING, "$label 报告不存在：${file.name}")
        val bytes = try {
            file.readBytes()
        } catch (e: IOException) {
            return ReportBytes.Fail(
                EvoVerifyFail.REPORT_UNREADABLE,
                "$label 报告读失败：${file.name}（${e.javaClass.simpleName}）",
            )
        }
        val actual = EvoSha256.ofBytes(bytes)
        if (actual != expectedSha256) {
            return ReportBytes.Fail(
                EvoVerifyFail.REPORT_SHA_MISMATCH,
                "$label 报告字节 SHA-256 不符（实际 ${actual.take(12)}… ≠ 收据 ${expectedSha256.take(12)}…）",
            )
        }
        return ReportBytes.Ok(bytes)
    }

    /** 字节 SHA 已核过：从同一份 bytes 解出 score 与 input.sha256，再对真值 SHA／收据 input SHA。 */
    private fun authenticated(receipt: EvoEvalReceipt, baseBytes: ByteArray, candBytes: ByteArray): EvoVerifyResult {
        val base = parseArm(String(baseBytes, Charsets.UTF_8), receipt)
            ?: return fail(EvoVerifyFail.REPORT_INVALID, "改前报告解析/真值 SHA/input.sha256 不合格")
        val cand = parseArm(String(candBytes, Charsets.UTF_8), receipt)
            ?: return fail(EvoVerifyFail.REPORT_INVALID, "改后报告解析/真值 SHA/input.sha256 不合格")
        if (base.inputSha256 != receipt.baselineInputSha256 || cand.inputSha256 != receipt.candidateInputSha256) {
            return fail(EvoVerifyFail.INPUT_SHA_MISMATCH, "报告 input.sha256 与收据不符")
        }
        if (base.inputSha256 == cand.inputSha256) return fail(EvoVerifyFail.SAME_INPUT, "改前改后是同一份预测")
        return EvoVerifyResult(verified = EvoVerifiedEval(EvoEvalProof(base.score, cand.score), receipt))
    }

    private fun parseArm(json: String, receipt: EvoEvalReceipt): ParsedArm? {
        val score = Narrative786Score.parseReport(json, EvoTruth786.PINNED_SHA256) ?: return null
        if (score.truthSha256 != receipt.truthSha256) return null
        val input = inputSha(json) ?: return null
        return ParsedArm(score, input)
    }

    private fun inputSha(json: String): String? {
        val o = try {
            JSONObject(json)
        } catch (e: JSONException) {
            return null
        }
        val sha = o.optJSONObject("input")?.optString("sha256")?.lowercase() ?: return null
        return if (EvoSha256.isHash(sha)) sha else null
    }

    private fun fail(fail: EvoVerifyFail, detail: String = ""): EvoVerifyResult =
        EvoVerifyResult(fail = fail, detail = detail)
}