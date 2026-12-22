// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段C · 提案/双审/人批/生效参数四本 append-only 账；
// 在 786 评测集完成前只出提案不入库；现在仍只在「人批」之后才写生效参数。
package com.example.zhengdao.baopu.loop.evo

import com.example.zhengdao.baopu.loop.LedgerFiles
import com.example.zhengdao.core.RunLog
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

internal object EvoFiles {
    const val PROPOSALS = "进化提案.jsonl"
    const val REVIEWS = "双审账.jsonl"
    const val APPROVALS = "审批账.jsonl"
    const val EFFECTIVE = "生效参数.jsonl"
}

internal data class EvoReviewRecord(
    val proposalId: String,
    val left: ChancellorVote,
    val right: ChancellorVote,
    val checked: List<String>,
    val outcome: ReviewOutcome,
    val atMs: Long,
)

internal data class EvoApprovalRecord(val proposalId: String, val approved: Boolean, val atMs: Long)

internal data class EffectiveParam(
    val param: EvoParamKey,
    val from: Double,
    val to: Double,
    val proposalId: String,
    val atMs: Long,
)

internal class EvoLedger(
    private val wsRoot: File,
    /** 写盘闸：仅测试注入模拟失败（返回 false 表示这一本账没写下去）；生产默认 null 即真写。 */
    private val writeGate: ((String) -> Boolean)? = null,
) {

    val dir: File = LedgerFiles.dirOf(wsRoot)

    fun file(name: String): File = File(dir, name)

    /** 每个提案取最后一次状态行（append-only 账本，状态迁移追加不改旧行）。 */
    fun proposals(): List<StoredEvoProposal> {
        val map = LinkedHashMap<String, StoredEvoProposal>()
        readLines(EvoFiles.PROPOSALS).forEach { raw ->
            parseProposal(raw)?.let { map[it.id] = it }
        }
        return map.values.toList()
    }

    /** 1463：该提案 ID 是否已在提案账出现（任何状态）——submit 查重的唯一真相源。 */
    fun hasProposal(proposalId: String): Boolean = proposals().any { it.id == proposalId }

    fun reviews(): List<EvoReviewRecord> = readLines(EvoFiles.REVIEWS).mapNotNull(::parseReview)

    fun approvals(): List<EvoApprovalRecord> = readLines(EvoFiles.APPROVALS).mapNotNull(::parseApproval)

    fun effectiveRows(): List<EffectiveParam> = readLines(EvoFiles.EFFECTIVE).mapNotNull(::parseEffective)

    /** 该提案是否已有已落盘的批准记录（approved=true）。 */
    fun hasApprovedRecord(proposalId: String): Boolean =
        approvals().any { it.proposalId == proposalId && it.approved }

    /** 该提案是否已有生效参数行（不论是否对应批准记录）。 */
    fun hasEffectiveRow(proposalId: String): Boolean =
        effectiveRows().any { it.proposalId == proposalId }

    fun effectiveRowsFor(proposalId: String): List<EffectiveParam> =
        effectiveRows().filter { it.proposalId == proposalId }

    /**
     * 经批准的生效行（1446 · 生效参数必须对应已落盘的批准记录）：
     * 须同时满足 ①审批账有 approved=true 记录 ②提案最新状态为 APPROVED ③该提案恰一行生效参数
     * 且其 param/from/to 与提案改动相符。无批准记录的、重复的、与改动对不上的一律不算数。
     */
    fun authorizedEffectives(): List<EffectiveParam> {
        val approvedIds = approvals().filter { it.approved }.map { it.proposalId }.toSet()
        if (approvedIds.isEmpty()) return emptyList()
        val props = proposals().associateBy { it.id }
        return effectiveRows().groupBy { it.proposalId }.mapNotNull { (proposalId, rows) ->
            if (proposalId !in approvedIds || rows.size != 1) return@mapNotNull null
            val stored = props[proposalId] ?: return@mapNotNull null
            if (stored.status != EvoProposalStatus.APPROVED) return@mapNotNull null
            val change = stored.changes.singleOrNull() ?: return@mapNotNull null
            val e = rows.single()
            if (change.param == e.param && change.fromValue() == e.from && change.toValue() == e.to) e else null
        }
    }

    /** 现行生效值：只认经批准的生效行（见 [authorizedEffectives]），否则取注册表当前档。 */
    fun effectiveValue(key: EvoParamKey): Double =
        authorizedEffectives().lastOrNull { it.param == key }?.to ?: EvoParamRegistry.spec(key).currentValue()

    @Synchronized
    fun appendProposal(p: StoredEvoProposal): Boolean = appendLine(EvoFiles.PROPOSALS, proposalJson(p).toString())

    @Synchronized
    fun appendReview(r: EvoReviewRecord): Boolean = appendLine(EvoFiles.REVIEWS, reviewJson(r).toString())

    @Synchronized
    fun appendApproval(r: EvoApprovalRecord): Boolean = appendLine(EvoFiles.APPROVALS, approvalJson(r).toString())

    @Synchronized
    fun appendEffective(e: EffectiveParam): Boolean = appendLine(EvoFiles.EFFECTIVE, effectiveJson(e).toString())

    private fun readLines(name: String): List<String> {
        val f = file(name)
        if (!f.isFile) return emptyList()
        return runCatching { f.readLines(Charsets.UTF_8) }.getOrDefault(emptyList())
    }

    private fun appendLine(name: String, line: String): Boolean {
        if (writeGate?.invoke(name) == false) {
            RunLog.log("智能闭环：段C 账没落上（$name）——写盘闸模拟失败")
            return false
        }
        return runCatching {
            val f = file(name)
            f.parentFile?.mkdirs()
            f.appendText(line + "\n", Charsets.UTF_8)
        }.onFailure {
            RunLog.log("智能闭环：段C 账没落上（$name）——${it.javaClass.simpleName}: ${it.message}")
        }.isSuccess
    }

    private fun parseProposal(raw: String): StoredEvoProposal? {
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val id = o.optString("id")
        if (id.isBlank()) return null
        val changes = changeList(o.optJSONArray("changes"))
        val ce = counterexampleList(o.optJSONArray("ce"))
        val status = EvoProposalStatus.entries.firstOrNull { it.wire == o.optString("status") } ?: return null
        return StoredEvoProposal(
            id = id,
            changes = changes,
            counterexamples = ce,
            status = status,
            atMs = o.optLong("at", 0L),
            evalPassed = o.optBoolean("evalPassed", false),
            graderWire = o.optString("grader"),
        )
    }

    private fun changeList(arr: JSONArray?): List<ParamChange> {
        if (arr == null) return emptyList()
        val out = ArrayList<ParamChange>()
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            val key = EvoParamRegistry.byWire(c.optString("param")) ?: continue
            val from = c.optInt("from", -1)
            val to = c.optInt("to", -1)
            val spec = EvoParamRegistry.spec(key)
            if (from in spec.ladder.indices && to in spec.ladder.indices) out += ParamChange(key, from, to)
        }
        return out
    }

    private fun counterexampleList(arr: JSONArray?): List<EvoCounterexample> {
        if (arr == null) return emptyList()
        val out = ArrayList<EvoCounterexample>()
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            val id = c.optString("id")
            val input = c.optString("input")
            val observed = c.optString("observed")
            if (id.isNotBlank() && input.isNotBlank() && observed.isNotBlank()) out += EvoCounterexample(id, input, observed)
        }
        return out
    }

    private fun parseReview(raw: String): EvoReviewRecord? {
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val id = o.optString("id")
        val left = ChancellorVote.entries.firstOrNull { it.wire == o.optString("left") } ?: return null
        val right = ChancellorVote.entries.firstOrNull { it.wire == o.optString("right") } ?: return null
        val outcome = ReviewOutcome.entries.firstOrNull { it.wire == o.optString("outcome") } ?: return null
        if (id.isBlank()) return null
        val checked = ArrayList<String>()
        val arr = o.optJSONArray("checked") ?: JSONArray()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i)
            if (s.isNotBlank()) checked += s
        }
        return EvoReviewRecord(id, left, right, checked, outcome, o.optLong("at", 0L))
    }

    private fun parseApproval(raw: String): EvoApprovalRecord? {
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val id = o.optString("id")
        if (id.isBlank()) return null
        return EvoApprovalRecord(id, o.optBoolean("approve", false), o.optLong("at", 0L))
    }

    private fun parseEffective(raw: String): EffectiveParam? {
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val key = EvoParamRegistry.byWire(o.optString("param")) ?: return null
        return EffectiveParam(key, o.optDouble("from", 0.0), o.optDouble("to", 0.0), o.optString("proposal"), o.optLong("at", 0L))
    }

    companion object {
        fun proposalJson(p: StoredEvoProposal): JSONObject {
            val changes = JSONArray()
            p.changes.forEach { c ->
                changes.put(JSONObject().put("param", c.param.name).put("from", c.fromGrade).put("to", c.toGrade))
            }
            val ce = JSONArray()
            p.counterexamples.forEach { c ->
                ce.put(JSONObject().put("id", c.id).put("input", c.input).put("observed", c.observed))
            }
            return JSONObject().put("v", 1).put("id", p.id).put("changes", changes).put("ce", ce)
                .put("status", p.status.wire).put("at", p.atMs)
                .put("evalPassed", p.evalPassed).put("grader", p.graderWire)
        }

        fun reviewJson(r: EvoReviewRecord): JSONObject {
            val arr = JSONArray()
            r.checked.forEach { arr.put(it) }
            return JSONObject().put("v", 1).put("id", r.proposalId).put("left", r.left.wire)
                .put("right", r.right.wire).put("checked", arr).put("outcome", r.outcome.wire).put("at", r.atMs)
        }

        fun approvalJson(r: EvoApprovalRecord): JSONObject =
            JSONObject().put("v", 1).put("id", r.proposalId).put("approve", r.approved).put("by", "user").put("at", r.atMs)

        fun effectiveJson(e: EffectiveParam): JSONObject = JSONObject().put("v", 1)
            .put("param", e.param.name).put("from", e.from).put("to", e.to).put("proposal", e.proposalId).put("at", e.atMs)
    }
}