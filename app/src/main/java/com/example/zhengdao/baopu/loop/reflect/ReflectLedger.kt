// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段B · 回放落盘（<工作区>/记忆/智能闭环/回放账.jsonl，append-only）。
package com.example.zhengdao.baopu.loop.reflect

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

/**
 * 1465 回放落账结局：Recorded＝计算成功且落盘成功；PersistFailed＝计算成功但回放账 append 返回 false。
 * 两者都得带 report（计算确实成了），但只有 Recorded 算成功——用类型分开，不靠布尔/异常混跑。
 */
internal sealed class ReplayRecordOutcome {
    data class Recorded(val report: ReflectionReport) : ReplayRecordOutcome()
    data class PersistFailed(val report: ReflectionReport, val reason: String) : ReplayRecordOutcome()
}

internal object ReflectionService {

    /**
     * 回放一次裁决并落回放账；生成的三行必须过门禁，否则抛错（不静默落脏行）。
     * 1465：append 的 Boolean 必须检查——false 走 [ReplayRecordOutcome.PersistFailed]，绝不返回成功。
     * 选「返回明确失败类型」而非抛错：计算与落盘分开表达，失败仍带 report 供上层诊断。
     */
    fun replayAndRecord(wsRoot: File, trace: DecisionTrace, nowMs: Long): ReplayRecordOutcome {
        val report = ReflectReconciler.reconcile(trace)
        val bad = ReflectionGate.violations(report)
        check(bad.isEmpty()) { "三行差量未过门禁：${bad.map { it.code }}" }
        val persisted = ReflectLedger(wsRoot).append(ReflectionRecord(trace.decisionId, trace.verdict, nowMs, report.lines))
        return if (persisted) {
            ReplayRecordOutcome.Recorded(report)
        } else {
            ReplayRecordOutcome.PersistFailed(report, "回放账 append 返回 false（计算成功但未落盘）")
        }
    }

    // 1445：自证无差量的旧收工快照构造口已移除。回放两端改由 ReflectHistoryService 从三路真源独立读取
    // （实际决策时快照 / 真源当时可见版本 / 实际生效规则版本），见 ReflectHistory.kt。
}