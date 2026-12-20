// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段B · 回放落盘（<工作区>/记忆/智能闭环/回放账.jsonl，append-only）。
package com.example.zhengdao.baopu.loop.reflect

import com.example.zhengdao.baopu.loop.BItemp
import com.example.zhengdao.baopu.loop.ConflictCheck
import com.example.zhengdao.baopu.loop.ConflictVerdict
import com.example.zhengdao.baopu.loop.LedgerFiles
import com.example.zhengdao.core.RunLog
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** 回放账一行。 */
internal data class ReflectionRecord(
    val decisionId: String,
    val verdict: String,
    val replayedAtMs: Long,
    val lines: List<ReflectionLine>,
)

internal class ReflectLedger(private val wsRoot: File) {

    val dir: File = LedgerFiles.dirOf(wsRoot)

    fun file(): File = File(dir, LedgerFiles.REPLAY)

    fun records(): List<ReflectionRecord> {
        val f = file()
        if (!f.isFile) return emptyList()
        return runCatching { f.readLines(Charsets.UTF_8).mapNotNull(::parse) }.getOrDefault(emptyList())
    }

    @Synchronized
    fun append(record: ReflectionRecord): Boolean = runCatching {
        val f = file()
        f.parentFile?.mkdirs()
        f.appendText(toJson(record).toString() + "\n", Charsets.UTF_8)
    }.onFailure {
        RunLog.log("智能闭环：回放账没落上——${it.javaClass.simpleName}: ${it.message}")
    }.isSuccess

    private fun parse(raw: String): ReflectionRecord? {
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val id = o.optString("decisionId")
        if (id.isBlank()) return null
        val lines = lineList(o.optJSONArray("lines"))
        if (lines.size != 3) return null
        return ReflectionRecord(id, o.optString("verdict"), o.optLong("at", 0L), lines)
    }

    private fun lineList(arr: JSONArray?): List<ReflectionLine> {
        if (arr == null) return emptyList()
        val out = ArrayList<ReflectionLine>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val cat = ReflectCategory.entries.firstOrNull { it.name == o.optString("cat") } ?: continue
            val rule = RuleVersion(o.optString("ruleId"), o.optString("ruleVer"))
            val detail = o.optString("detail")
            val step = o.optString("step")
            if (detail.isBlank() || step.isBlank()) continue
            out += ReflectionLine(cat, step, rule, o.optBoolean("diff"), detail)
        }
        return out
    }

    companion object {
        fun toJson(r: ReflectionRecord): JSONObject {
            val arr = JSONArray()
            r.lines.forEach { l ->
                arr.put(
                    JSONObject().put("cat", l.category.name).put("step", l.stepId)
                        .put("ruleId", l.rule.ruleId).put("ruleVer", l.rule.version)
                        .put("diff", l.hasDiff).put("detail", l.detail),
                )
            }
            return JSONObject().put("v", 1).put("decisionId", r.decisionId)
                .put("verdict", r.verdict).put("at", r.replayedAtMs).put("lines", arr)
        }
    }
}

internal object ReflectionService {

    /** 回放一次裁决并落回放账；生成的三行必须过门禁，否则抛错（不静默落脏行）。 */
    fun replayAndRecord(wsRoot: File, trace: DecisionTrace, nowMs: Long): ReflectionReport {
        val report = ReflectReconciler.reconcile(trace)
        val bad = ReflectionGate.violations(report)
        check(bad.isEmpty()) { "三行差量未过门禁：${bad.map { it.code }}" }
        ReflectLedger(wsRoot).append(ReflectionRecord(trace.decisionId, trace.verdict, nowMs, report.lines))
        return report
    }

    /** 收工判定回放快照：值/规则/时点均取本轮已入账事实（无差量）。 */
    fun simVerdictTrace(nowMs: Long, check: ConflictCheck, time: BItemp): DecisionTrace {
        val rule = RuleVersion("loop.conflict.sim", "v1")
        val step = DecisionStep(
            stepId = "step:sim-verdict@$nowMs",
            ruleUsed = rule,
            ruleInForce = rule,
            valueUsed = check.verdict.cn,
            valueAtSource = check.verdict.cn,
            validFromMs = time.validTimeMs,
            validToMs = null,
            recordedAtTxMs = time.transactionTimeMs,
            decisionValidMs = time.validTimeMs,
            decisionTxMs = time.transactionTimeMs,
        )
        return DecisionTrace("verdict:$nowMs", check.verdict.cn, listOf(step))
    }
}