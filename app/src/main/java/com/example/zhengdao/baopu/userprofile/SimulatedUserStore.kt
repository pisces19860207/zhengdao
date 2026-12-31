// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十九批 · 950 拟真用户的**持续账**（落盘件）。
//
// 由来（ChatGPT 12-21 审计）：950 的 PredictionLedger / SimulatedUserLoop 只在测试里被调——
// 预测没有生产写入、反馈没有持久化、周/月抽取没有真触发、applyLearning 不改画像。
// 本件把闭环的每一笔落成 append-only JSONL（`<抱朴记忆>/拟真用户/预测账.jsonl`）：
//   · PREDICTION 预测（id/理由类别/置信/时刻）→ REVIEW 用户真实反馈回看（命中/误否）；
//   · MISS 漏否（用户否了我们没提）；PROBE 求证回答 +/−；ACTION 校准动作（VOCAB_FIX）；
//   · LEARN 学习落点（画像层条目 / 词表修订，只画像层）；DISSENT 历史拍板对照；
//   · REASON 用户显式理由（原话词，来自真实用户消息）；PROBE_ROUND / REPLAY_ROUND / CALIBRATION 周月触发记录。
//
// 房型照 208/御批/意见判定：append-only、坏行跳过、写失败不抛（只记日志）、不读时钟。
// 纯解析/折算在 [SimulatedUserStore.load]：坏一行只丢那一行，不拖垮整本。
package com.example.zhengdao.baopu.userprofile

import com.example.zhengdao.baopu.DecisionLedger
import com.example.zhengdao.baopu.state.profile.CalibrationAction
import com.example.zhengdao.baopu.state.profile.CalibrationActionKind
import com.example.zhengdao.baopu.state.profile.CalibrationLedger
import com.example.zhengdao.baopu.state.profile.Confidence
import com.example.zhengdao.baopu.state.profile.DissentCase
import com.example.zhengdao.baopu.state.profile.DissentReplayCase
import com.example.zhengdao.baopu.state.profile.ExplicitEvidence
import com.example.zhengdao.baopu.state.profile.ExplicitExpression
import com.example.zhengdao.baopu.state.profile.LayeredClaim
import com.example.zhengdao.baopu.state.profile.LearningTarget
import com.example.zhengdao.baopu.state.profile.LookbackOutcome
import com.example.zhengdao.baopu.state.profile.MissedReject
import com.example.zhengdao.baopu.state.profile.PredictionLedger
import com.example.zhengdao.baopu.state.profile.ProbeAnswer
import com.example.zhengdao.baopu.state.profile.ProbeRecord
import com.example.zhengdao.baopu.state.profile.ProfileLayer
import com.example.zhengdao.baopu.state.profile.RejectReason
import com.example.zhengdao.baopu.state.profile.SimPrediction
import com.example.zhengdao.baopu.state.profile.SimUserFeedback
import com.example.zhengdao.baopu.state.profile.SimulatedUserLoopView
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** 一条用户显式理由（只存原话词表里的词 + 时刻；不存整句消息）。 */
internal data class ExplicitReason(
    val reason: RejectReason,
    val quote: String,
    val atMs: Long,
) {
    init {
        require(reason != RejectReason.UNKNOWN) { "显式理由必须是词表已知类" }
        require(quote.isNotBlank()) { "显式理由必须带原话词" }
        require(atMs > 0L) { "显式理由时刻不合法：$atMs" }
    }
}

/** 一周的高置信求证批次（周键 + 最多 3 条预测 id + 问题）。 */
internal data class ProbeRound(
    val week: String,
    val ids: List<String>,
    val questions: List<String>,
    val atMs: Long,
)

/** 一月的异见重放批次（月键 + 重放条数）。 */
internal data class ReplayRound(val month: String, val count: Int, val atMs: Long)

/** 一月的校准结论（三率 + 方向 + 动作记录：vocab_fix/none）。 */
internal data class CalibrationRound(
    val month: String,
    val hitPct: Int,
    val falseRejectPct: Int,
    val missPct: Int,
    val direction: String,
    val action: String,
    val atMs: Long,
)

/** 从落盘账折出来的闭环状态（全部纯数据；不读盘不读钟）。 */
internal data class SimulatedUserState(
    val predictions: List<SimPrediction> = emptyList(),
    val misses: List<MissedReject> = emptyList(),
    val probes: List<ProbeRecord> = emptyList(),
    val actions: List<CalibrationAction> = emptyList(),
    val dissents: List<DissentCase> = emptyList(),
    val explicitReasons: List<ExplicitReason> = emptyList(),
    val profileClaims: List<LayeredClaim> = emptyList(),
    val vocabNotes: List<String> = emptyList(),
    val probeRounds: List<ProbeRound> = emptyList(),
    val replayRounds: List<ReplayRound> = emptyList(),
    val replayCases: List<DissentReplayCase> = emptyList(),
    val calibrations: List<CalibrationRound> = emptyList(),
    val lastMessageId: Long = 0L,
) {
    val ledger: CalibrationLedger get() = CalibrationLedger(predictions, misses)

    /** 有空账吗（没任何真数据 ⇒ 冷启动；空轮次不算数据）。 */
    val hasData: Boolean
        get() = predictions.isNotEmpty() || misses.isNotEmpty() || dissents.isNotEmpty() ||
            explicitReasons.isNotEmpty() || profileClaims.isNotEmpty() || vocabNotes.isNotEmpty()
}

/** 950 闭环落盘件：唯一文件名、唯一追加口、坏行跳过、写失败不抛。 */
internal object SimulatedUserStore {

    const val DIR_NAME: String = "拟真用户"
    const val FILE_NAME: String = "预测账.jsonl"
    const val VERSION: Int = 1

    // 行类型（append-only；文案可改、键不许改）
    const val OP_PREDICTION = "prediction"
    const val OP_REVIEW = "review"
    const val OP_MISS = "miss"
    const val OP_PROBE = "probe"
    const val OP_ACTION = "action"
    const val OP_LEARN = "learn"
    const val OP_DISSENT = "dissent"
    const val OP_REASON = "reason"
    const val OP_PROBE_ROUND = "probe_round"
    const val OP_REPLAY_ROUND = "replay_round"
    const val OP_REPLAY_CASE = "replay_case"
    const val OP_CALIBRATION = "calibration"
    const val OP_CURSOR = "cursor"

    fun dirIn(root: File): File = File(root, DIR_NAME)

    fun fileIn(root: File): File = File(dirIn(root), FILE_NAME)

    /** 测试专用写失败闸：按 op 强制 appendRow 返回 false；传 null 清除（生产不调用）。 */
    @Volatile
    private var appendFailureForTest: ((String) -> Boolean)? = null

    fun installAppendFailureForTest(predicate: ((String) -> Boolean)?) {
        appendFailureForTest = predicate
    }

    /** 唯一落盘口：追加一行；目录不存在就建；写失败只记日志返回 false（不抛进主链）。 */
    @Synchronized
    fun appendRow(root: File, row: JSONObject): Boolean {
        val op = row.optString("op")
        if (appendFailureForTest?.invoke(op) == true) {
            com.example.zhengdao.core.RunLog.log("拟真用户账：测试注入写失败（$op）")
            return false
        }
        return runCatching {
            val file = fileIn(root)
            file.parentFile?.mkdirs()
            file.appendText(row.toString() + "\n", Charsets.UTF_8)
            true
        }.getOrElse {
            com.example.zhengdao.core.RunLog.log(
                "拟真用户账：没落上（${row.optString("op")}）——${it.javaClass.simpleName}: ${it.message}",
            )
            false
        }
    }

    fun appendPrediction(root: File, p: SimPrediction): Boolean = appendRow(
        root,
        JSONObject().put("v", VERSION).put("op", OP_PREDICTION).put("id", p.id)
            .put("reason", p.reason.name).put("confidence", p.confidence.name).put("at", p.atMs),
    )

    fun appendReview(root: File, id: String, feedback: SimUserFeedback, atMs: Long): Boolean = appendRow(
        root,
        JSONObject().put("v", VERSION).put("op", OP_REVIEW).put("id", id)
            .put("feedback", feedback.name).put("at", atMs),
    )

    fun appendMiss(root: File, miss: MissedReject): Boolean = appendRow(
        root,
        JSONObject().put("v", VERSION).put("op", OP_MISS).put("target", miss.target)
            .put("reason", miss.reason.name).put("conclusion", miss.conclusion).put("at", miss.atMs),
    )

    fun appendProbe(root: File, probe: ProbeRecord): Boolean = appendRow(
        root,
        JSONObject().put("v", VERSION).put("op", OP_PROBE).put("pid", probe.predictionId)
            .put("answer", probe.answer.name).put("at", probe.atMs),
    )

    fun appendAction(root: File, action: CalibrationAction): Boolean = appendRow(
        root,
        JSONObject().put("v", VERSION).put("op", OP_ACTION).put("kind", action.kind.name)
            .put("note", action.note).put("at", action.atMs),
    )

    fun appendLearn(
        root: File,
        target: LearningTarget,
        layer: ProfileLayer?,
        text: String,
        quote: String?,
        atMs: Long,
    ): Boolean = appendRow(
        root,
        JSONObject().put("v", VERSION).put("op", OP_LEARN).put("target", target.name)
            .put("layer", layer?.name ?: "").put("text", text)
            .put("quote", quote ?: "").put("at", atMs),
    )

    fun appendDissent(root: File, dissent: DissentCase): Boolean = appendRow(
        root,
        JSONObject().put("v", VERSION).put("op", OP_DISSENT).put("suggestion", dissent.suggestion)
            .put("userDecision", dissent.userDecision).put("at", dissent.atMs)
            .put("cardKey", dissent.cardKey),
    )

    fun appendReason(root: File, reason: ExplicitReason): Boolean = appendRow(
        root,
        JSONObject().put("v", VERSION).put("op", OP_REASON).put("reason", reason.reason.name)
            .put("quote", reason.quote).put("at", reason.atMs),
    )

    fun appendProbeRound(root: File, round: ProbeRound): Boolean = appendRow(
        root,
        JSONObject().put("v", VERSION).put("op", OP_PROBE_ROUND).put("week", round.week)
            .put("ids", JSONArray(round.ids)).put("questions", JSONArray(round.questions))
            .put("at", round.atMs),
    )

    fun appendReplayRound(root: File, round: ReplayRound): Boolean = appendRow(
        root,
        JSONObject().put("v", VERSION).put("op", OP_REPLAY_ROUND).put("month", round.month)
            .put("count", round.count).put("at", round.atMs),
    )

    /** 1478：一条异见的月度重放对照（不可重放的也落，标原因——不编造输入）。 */
    fun appendReplayCase(root: File, month: String, outcome: DissentReplayCase, atMs: Long): Boolean = appendRow(
        root,
        JSONObject().put("v", VERSION).put("op", OP_REPLAY_CASE).put("month", month)
            .put("cardKey", outcome.cardKey).put("suggestion", outcome.suggestion)
            .put("userDecision", outcome.userDecision).put("caseAt", outcome.caseAtMs)
            .put("replayable", outcome.replayable).put("whyNot", outcome.unreplayableReason)
            .put("currentReason", outcome.currentReason).put("currentConfidence", outcome.currentConfidence)
            .put("currentVerdict", outcome.currentVerdict).put("consistent", outcome.consistent)
            .put("at", atMs),
    )

    fun appendCalibration(root: File, round: CalibrationRound): Boolean = appendRow(
        root,
        JSONObject().put("v", VERSION).put("op", OP_CALIBRATION).put("month", round.month)
            .put("hitPct", round.hitPct).put("falseRejectPct", round.falseRejectPct)
            .put("missPct", round.missPct).put("direction", round.direction)
            .put("action", round.action).put("at", round.atMs),
    )

    fun appendCursor(root: File, messageId: Long): Boolean = appendRow(
        root,
        JSONObject().put("v", VERSION).put("op", OP_CURSOR).put("msgId", messageId),
    )

    /** 账行归集桶（只在本文件内用；拆开行分发，防单函数圈复杂度顶预算）。 */
    private class Collector {
        val predictions = LinkedHashMap<String, SimPrediction>()
        val misses = ArrayList<MissedReject>()
        val probes = ArrayList<ProbeRecord>()
        val actions = ArrayList<CalibrationAction>()
        val dissents = ArrayList<DissentCase>()
        val reasons = ArrayList<ExplicitReason>()
        val claims = ArrayList<LayeredClaim>()
        val vocabNotes = ArrayList<String>()
        val probeRounds = ArrayList<ProbeRound>()
        val replayRounds = ArrayList<ReplayRound>()
        val replayCases = ArrayList<DissentReplayCase>()
        val calibrations = ArrayList<CalibrationRound>()
        var cursor = 0L

        fun toState(): SimulatedUserState = SimulatedUserState(
            predictions = predictions.values.toList(),
            misses = misses,
            probes = probes,
            actions = actions,
            dissents = dissents,
            explicitReasons = reasons,
            profileClaims = claims,
            vocabNotes = vocabNotes,
            probeRounds = probeRounds,
            replayRounds = replayRounds,
            replayCases = replayCases,
            calibrations = calibrations,
            lastMessageId = cursor,
        )
    }

    /** 读全本并折算：无文件 ⇒ 空账；坏行只跳过这一行。 */
    @Synchronized
    fun load(root: File?): SimulatedUserState {
        val file = root?.let { fileIn(it) } ?: return SimulatedUserState()
        if (!file.isFile) return SimulatedUserState()
        val lines = runCatching { file.readLines(Charsets.UTF_8) }.getOrElse { return SimulatedUserState() }
        val bucket = Collector()
        for (line in lines) {
            if (line.isBlank()) continue
            val o = runCatching { JSONObject(line) }.getOrNull() ?: continue
            dispatch(o, bucket)
        }
        return bucket.toState()
    }

    private fun dispatch(o: JSONObject, c: Collector) {
        if (collectLedgerRow(o, c)) return
        collectTriggerRow(o, c)
    }

    private fun collectLedgerRow(o: JSONObject, c: Collector): Boolean {
        when (o.optString("op")) {
            OP_PREDICTION -> reducePrediction(o, c.predictions)
            OP_REVIEW -> reduceReview(o, c.predictions)
            OP_MISS -> reduceMiss(o, c.misses)
            OP_PROBE -> reduceProbe(o, c.probes)
            OP_ACTION -> reduceAction(o, c.actions)
            OP_LEARN -> reduceLearn(o, c.claims, c.vocabNotes)
            else -> return false
        }
        return true
    }

    private fun collectTriggerRow(o: JSONObject, c: Collector) {
        when (o.optString("op")) {
            OP_DISSENT -> reduceDissent(o, c.dissents)
            OP_REASON -> reduceReason(o, c.reasons)
            OP_PROBE_ROUND -> reduceProbeRound(o, c.probeRounds)
            OP_REPLAY_ROUND -> reduceReplayRound(o, c.replayRounds)
            OP_REPLAY_CASE -> reduceReplayCase(o, c.replayCases)
            OP_CALIBRATION -> reduceCalibration(o, c.calibrations)
            OP_CURSOR -> c.cursor = maxOf(c.cursor, o.optLong("msgId", 0L))
        }
    }

    /** 状态 → 动态视图（纯折算；无数据 ⇒ hasData=false）。 */
    fun viewOf(state: SimulatedUserState): SimulatedUserLoopView {
        val rates = PredictionLedger.rates(state.ledger)
        return SimulatedUserLoopView(
            predictions = state.predictions.size,
            pending = state.predictions.count { it.outcome == LookbackOutcome.PENDING },
            hits = rates.hits,
            falseRejects = rates.falseRejects,
            misses = rates.misses,
            hitPct = rates.hitPct,
            falseRejectPct = rates.falseRejectPct,
            missPct = rates.missPct,
            direction = rates.direction,
            profileClaims = state.profileClaims.size,
            vocabNotes = state.vocabNotes.size,
            vocabFixes = state.actions.count { it.kind == CalibrationActionKind.VOCAB_FIX },
            probesAsked = state.probeRounds.sumOf { it.ids.size },
            probesAnswered = state.probes.size,
            dissents = state.dissents.size,
            replays = state.replayRounds.size,
            replayConsistent = state.replayCases.count { it.replayable && it.consistent },
            replayInconsistent = state.replayCases.count { it.replayable && !it.consistent },
            replayUnreplayable = state.replayCases.count { !it.replayable },
        )
    }

    /** 现读已装配落点的动态视图（世界模型/推演中性口用；未装配或无文件 ⇒ 冷启动视图）。 */
    fun viewNow(): SimulatedUserLoopView {
        val root = DecisionLedger.installedRoot() ?: return SimulatedUserLoopView.COLD
        return viewOf(load(root))
    }

    // ── 各行折算（坏行静默跳过：账是历史，读不了就丢那一行）──────────────

    private fun reducePrediction(o: JSONObject, into: MutableMap<String, SimPrediction>) {
        val id = o.optString("id"); if (id.isBlank() || into.containsKey(id)) return
        val reason = runCatching { RejectReason.valueOf(o.optString("reason")) }.getOrNull() ?: return
        val confidence = runCatching { Confidence.valueOf(o.optString("confidence")) }.getOrNull() ?: return
        val at = o.optLong("at", 0L)
        if (at <= 0L) return
        runCatching { PredictionLedger.record(id, reason, confidence, at) }.getOrNull()?.let { into[id] = it }
    }

    private fun reduceReview(o: JSONObject, into: MutableMap<String, SimPrediction>) {
        val id = o.optString("id")
        val pred = into[id] ?: return
        if (pred.outcome != LookbackOutcome.PENDING) return
        val feedback = runCatching { SimUserFeedback.valueOf(o.optString("feedback")) }.getOrNull() ?: return
        val at = o.optLong("at", 0L)
        if (at < pred.atMs) return
        runCatching { PredictionLedger.review(pred, feedback, at) }.getOrNull()?.let { reviewed ->
            if (reviewed.outcome != LookbackOutcome.PENDING) into[id] = reviewed
        }
    }

    private fun reduceMiss(o: JSONObject, into: MutableList<MissedReject>) {
        val target = o.optString("target"); val conclusion = o.optString("conclusion")
        val at = o.optLong("at", 0L)
        if (target.isBlank() || conclusion.isBlank() || at <= 0L) return
        val reason = runCatching { RejectReason.valueOf(o.optString("reason")) }.getOrDefault(RejectReason.UNKNOWN)
        runCatching { PredictionLedger.recordMiss(at, target, reason, conclusion) }.getOrNull()?.let { into += it }
    }

    private fun reduceProbe(o: JSONObject, into: MutableList<ProbeRecord>) {
        val pid = o.optString("pid"); val at = o.optLong("at", 0L)
        val answer = runCatching { ProbeAnswer.valueOf(o.optString("answer")) }.getOrNull() ?: return
        if (pid.isBlank() || at <= 0L) return
        into += ProbeRecord(pid, answer, at)
    }

    private fun reduceAction(o: JSONObject, into: MutableList<CalibrationAction>) {
        val note = o.optString("note"); val at = o.optLong("at", 0L)
        val kind = runCatching { CalibrationActionKind.valueOf(o.optString("kind")) }.getOrNull() ?: return
        if (note.isBlank() || at <= 0L) return
        runCatching { CalibrationAction(at, kind, note) }.getOrNull()?.let { into += it }
    }

    private fun reduceLearn(
        o: JSONObject,
        claims: MutableList<LayeredClaim>,
        vocabNotes: MutableList<String>,
    ) {
        val target = runCatching { LearningTarget.valueOf(o.optString("target")) }.getOrNull() ?: return
        val text = o.optString("text"); val at = o.optLong("at", 0L)
        if (text.isBlank() || at <= 0L) return
        if (target == LearningTarget.VOCAB) {
            if (text !in vocabNotes) vocabNotes += text
            return
        }
        if (target != LearningTarget.PROFILE) return
        val layer = runCatching { ProfileLayer.valueOf(o.optString("layer")) }.getOrNull() ?: return
        val quote = o.optString("quote")
        if (quote.isBlank()) return
        val claim = runCatching {
            LayeredClaim(layer, text, ExplicitEvidence(ExplicitExpression(quote, at)), at)
        }.getOrNull() ?: return
        if (claims.none { it.layer == claim.layer && it.text == claim.text && it.observedAtMs == at }) {
            claims += claim
        }
    }

    private fun reduceDissent(o: JSONObject, into: MutableList<DissentCase>) {
        val suggestion = o.optString("suggestion"); val decision = o.optString("userDecision")
        val at = o.optLong("at", 0L)
        val cardKey = o.optString("cardKey")
        if (suggestion.isBlank() || decision.isBlank() || at <= 0L) return
        val candidate = runCatching { DissentCase(suggestion, decision, at, cardKey) }.getOrNull() ?: return
        if (into.any { it.isSameDissent(candidate) }) return
        into += candidate
    }

    private fun reduceReason(o: JSONObject, into: MutableList<ExplicitReason>) {
        val reason = runCatching { RejectReason.valueOf(o.optString("reason")) }.getOrNull() ?: return
        val quote = o.optString("quote"); val at = o.optLong("at", 0L)
        if (reason == RejectReason.UNKNOWN || quote.isBlank() || at <= 0L) return
        if (into.any { it.reason == reason && it.quote == quote && it.atMs == at }) return
        runCatching { ExplicitReason(reason, quote, at) }.getOrNull()?.let { into += it }
    }

    private fun reduceProbeRound(o: JSONObject, into: MutableList<ProbeRound>) {
        val week = o.optString("week"); val at = o.optLong("at", 0L)
        if (week.isBlank() || at <= 0L) return
        val ids = stringsOf(o.optJSONArray("ids"))
        val questions = stringsOf(o.optJSONArray("questions"))
        into += ProbeRound(week, ids, questions, at)
    }

    private fun reduceReplayRound(o: JSONObject, into: MutableList<ReplayRound>) {
        val month = o.optString("month"); val at = o.optLong("at", 0L)
        if (month.isBlank() || at <= 0L) return
        into += ReplayRound(month, o.optInt("count", 0), at)
    }

    /** 1478：重放对照行折算（坏行跳过；同月同卡同案时刻不重复归集）。 */
    private fun reduceReplayCase(o: JSONObject, into: MutableList<DissentReplayCase>) {
        val month = o.optString("month"); val at = o.optLong("at", 0L)
        val cardKey = o.optString("cardKey"); val suggestion = o.optString("suggestion")
        val caseAt = o.optLong("caseAt", 0L)
        if (month.isBlank() || at <= 0L || caseAt <= 0L || suggestion.isBlank()) return
        val outcome = DissentReplayCase(
            cardKey = cardKey,
            suggestion = suggestion,
            userDecision = o.optString("userDecision"),
            caseAtMs = caseAt,
            replayable = o.optBoolean("replayable", false),
            unreplayableReason = o.optString("whyNot"),
            currentReason = o.optString("currentReason"),
            currentConfidence = o.optString("currentConfidence"),
            currentVerdict = o.optString("currentVerdict"),
            consistent = o.optBoolean("consistent", false),
        )
        if (into.any { it.caseAtMs == outcome.caseAtMs && it.cardKey == outcome.cardKey && it.suggestion == outcome.suggestion }) return
        into += outcome
    }

    private fun reduceCalibration(o: JSONObject, into: MutableList<CalibrationRound>) {
        val month = o.optString("month"); val at = o.optLong("at", 0L)
        if (month.isBlank() || at <= 0L) return
        into += CalibrationRound(
            month = month,
            hitPct = o.optInt("hitPct", 0),
            falseRejectPct = o.optInt("falseRejectPct", 0),
            missPct = o.optInt("missPct", 0),
            direction = o.optString("direction"),
            action = o.optString("action"),
            atMs = at,
        )
    }

    private fun stringsOf(arr: JSONArray?): List<String> =
        if (arr == null) emptyList() else (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
}
