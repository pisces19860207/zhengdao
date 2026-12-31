// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十九批 · 950 拟真用户的**真反馈闭环接线**（预测账 · 回看 · 持久化）。
//
// 由来（ChatGPT 12-21 审计）：950 的纯件在 main 上没有任何生产调用者——
//   · PredictionLedger 没人 record/review；recordProbeAnswer 无入口、不落盘；
//   · weeklyHighConfidence / monthlyDissentReplay 无调度；applyLearning 不改画像/词表；
//   · SimulatedUserReading.line() 只是固定口径说明。
// 本件把五条链都接进真实流程，全部落盘到 [SimulatedUserStore]（`抱朴记忆/拟真用户/预测账.jsonl`）：
//
//   ① 预测账生产写入：每轮收工（TriggerWiring.onRunSettled）读真实冲突旁证（`.conflicts.jsonl`），
//      对**已上浮待拍板**的冲突卡按用户真实理由先验记一条预测（id=`pred:<卡键>`、理由类别、置信）；
//      无真实理由先验 ⇒ 不记（冷启动不猜）。
//   ② 真实反馈入口：御案点批/驳（ConflictRoyalWiring.record ＋ DecisionCenterScreen 御案页签）清 [onUserVerdict]：
//      有预测 ⇒ SimulatedUserLoop.recordProbeAnswer(+ 批 / − 驳) 落盘 ＋ PredictionLedger.review 回看
//      （驳=命中、批=误否）；没预测且用户驳 ⇒ 记漏否；同时把真实「建议 vs 用户拍板」落成 DissentCase。
//   ③ 周/月真触发（每轮收工，按 UTC+8 周键/月键各只跑一次）：周抽高置信 3 条求证落盘；
//      月重放近 30 天最近 3 条异见落盘（1478：逐条送**当前判定链**做「历史拍板 vs 当前判定」对照并落账）
//      ＋ PredictionLedger.calibrate 月度三率。
//   ④ applyLearning 真落画像/词表（只画像层）：收到用户显式理由词 ⇒ PROFILE（口味层条目，带原话证据）；
//      命中率 <70% ⇒ 记**词表修订建议**（1478 降格：只记录建议，不自动改生产词表，待人工确认）；
//      绝不加大置信。
//   ⑤ 动态口径：每次落账/收工后把落盘折算的视图 bind 给 SimulatedUserReading（中性只读口读盘时也会刷新），
//      无数据 ⇒ 冷启动中立/absent。
//
// 边界：不替用户拍板（本件从不写御批、不答题、不碰作品层判据）；预测/提示只作记录；不改 931 语义；
// 不新增拒绝理由（只认既有八类词表）与画像维度（只落既有三层里的口味层条目）。
package com.example.zhengdao.baopu.userprofile

import android.content.Context
import com.example.zhengdao.baopu.BaopuRuntime
import com.example.zhengdao.baopu.DecisionLedger
import com.example.zhengdao.baopu.MemoryLayout
import com.example.zhengdao.baopu.agent.OpinionConflicts
import com.example.zhengdao.baopu.agent.OpinionWiring
import com.example.zhengdao.baopu.agent.Ruling
import com.example.zhengdao.baopu.agent.RoyalDecision
import com.example.zhengdao.baopu.agent.RoyalDecisionLedger
import com.example.zhengdao.baopu.agent.RoyalVerdict
import com.example.zhengdao.core.RunLog
import com.example.zhengdao.baopu.inspect.OpinionConflict
import com.example.zhengdao.baopu.state.profile.CalibrationAction
import com.example.zhengdao.baopu.state.profile.CalibrationActionKind
import com.example.zhengdao.baopu.state.profile.CalibrationReport
import com.example.zhengdao.baopu.state.profile.Confidence
import com.example.zhengdao.baopu.state.profile.DissentCase
import com.example.zhengdao.baopu.state.profile.DissentReplay
import com.example.zhengdao.baopu.state.profile.DissentReplayCase
import com.example.zhengdao.baopu.state.profile.LearningTarget
import com.example.zhengdao.baopu.state.profile.LookbackOutcome
import com.example.zhengdao.baopu.state.profile.MissedReject
import com.example.zhengdao.baopu.state.profile.PredictionLedger
import com.example.zhengdao.baopu.state.profile.ProbeAnswer
import com.example.zhengdao.baopu.state.profile.ProbeRecord
import com.example.zhengdao.baopu.state.profile.ProfileLayer
import com.example.zhengdao.baopu.state.profile.RejectReason
import com.example.zhengdao.baopu.state.profile.RejectReasonVocab
import com.example.zhengdao.baopu.state.profile.SimPrediction
import com.example.zhengdao.baopu.state.profile.SimUserFeedback
import com.example.zhengdao.baopu.state.profile.SimulatedUserChecks
import com.example.zhengdao.baopu.state.profile.SimulatedUserLoop
import com.example.zhengdao.baopu.state.profile.SimulatedUserReading
import java.io.File
import java.time.Instant
import java.time.ZoneOffset

/** 一条用户消息行（只用于扫词表理由；不落库、不外传）。 */
internal data class UserMessageRow(val id: Long, val createdAt: Long, val text: String)

/** 1478：本周求证面板的一行（当前周轮次里的一条真实问题＋已答状态）。 */
internal data class WeeklyProbeRow(
    val predictionId: String,
    val question: String,
    val answered: Boolean,
    val answerLabel: String,
)

/** 1478：当前周的求证面板（无轮次 ⇒ null；问题来自真实 ProbeRound，不造假题）。 */
internal data class WeeklyProbePanel(val week: String, val rows: List<WeeklyProbeRow>)

/** 一轮闭环收工的读数（日志/测试用）。 */
internal data class LoopTickReport(val wrote: Int, val summary: String, val failed: Int = 0) {
    val ok: Boolean get() = failed == 0
}

/** 从真实用户消息里扫「显式理由词」：只认既有八类词表里的词，扫不到返回空（不猜）。 */
internal object UserReasonScanner {

    /** 一条消息里的词表理由（同一词只记一次；原话＝词表词本身，不存整句）。 */
    fun reasonsIn(text: String, atMs: Long): List<ExplicitReason> {
        if (text.isBlank() || atMs <= 0L) return emptyList()
        val out = ArrayList<ExplicitReason>()
        for (label in RejectReasonVocab.LABELS) {
            if (!text.contains(label)) continue
            val reason = RejectReasonVocab.fromUserRaw(label)
            if (reason == RejectReason.UNKNOWN) continue
            if (out.none { it.reason == reason }) out += ExplicitReason(reason, label, atMs)
        }
        return out
    }
}

internal object SimulatedUserWiring {

    private val lock = Any()

    @Volatile
    private var rootProvider: (() -> File?)? = null

    @Volatile
    private var traceSink: ((String) -> Unit)? = null

    private data class WriteResult(val wrote: Int, val failed: Int) {
        operator fun plus(other: WriteResult): WriteResult =
            WriteResult(wrote + other.wrote, failed + other.failed)
    }

    /** 生产初始化唯一装配点（BaopuRuntime.build）：登记落点 provider 与留痕口。 */
    fun install(
        root: () -> File? = { DecisionLedger.installedRoot() },
        trace: ((String) -> Unit)? = { RunLog.log(it) },
    ) {
        rootProvider = root
        traceSink = trace
    }

    /** 测试复位：只清 provider，不删盘上账（盘上账由测试自己的临时根销毁）。 */
    fun resetForTest() {
        rootProvider = null
        traceSink = null
        SimulatedUserStore.installAppendFailureForTest(null)
    }

    fun currentRoot(): File? = runCatching { rootProvider?.invoke() }.getOrNull() ?: DecisionLedger.installedRoot()

    /** 预测 id 规则：一条上浮卡（冲突卡键）一条预测。 */
    fun predictionIdOf(cardKey: String): String = "pred:$cardKey"

    /**
     * ② 真实反馈入口：用户御批（批/驳/搁置）落账后由御案调用。
     *
     * 搁置不算表态（不回看、不记漏否）；批=用户接受、驳=用户否定；有预测才回看，无预测的驳记漏否。
     * 返回是否写入了新账行；不改用户的裁定（裁定已由御批账落下）。
     */
    fun onUserVerdict(cardKey: String, verdict: RoyalVerdict, suggestion: String, nowMs: Long): Boolean {
        val root = currentRoot() ?: return false
        val outcome = synchronized(lock) {
            val changed = applyVerdict(root, cardKey, verdict, suggestion, nowMs)
            refreshView(root)
            changed
        }
        if (outcome.wrote > 0) traceSink?.invoke("拟真用户闭环：御批 ${verdict.cn} → 回看/漏否/异见已落账（$cardKey）")
        return outcome.wrote > 0
    }

    /**
     * 1527：读盘判断某次御批（cardKey＋裁定＋决定时刻）的 950 反馈是否已全部落齐（与 [applyVerdict] 同口径，不写盘）。
     *
     * 同一事件重试时据此跳过已成功部分、只补缺项；HOLD 不写反馈视为已落齐；无落点按未落齐。
     */
    fun verdictSettled(
        cardKey: String,
        verdict: RoyalVerdict,
        suggestion: String,
        nowMs: Long,
        root: File? = currentRoot(),
    ): Boolean {
        if (verdict == RoyalVerdict.HOLD || cardKey.isBlank()) return true
        val r = root ?: return false
        return synchronized(lock) {
            verdictSettledIn(SimulatedUserStore.load(r), cardKey, verdict, suggestion, nowMs)
        }
    }

    private fun verdictSettledIn(
        state: SimulatedUserState,
        cardKey: String,
        verdict: RoyalVerdict,
        suggestion: String,
        nowMs: Long,
    ): Boolean {
        if (!feedbackRowsSettled(state, cardKey, verdict)) return false
        val text = suggestion.trim()
        if (text.isEmpty()) return true
        val candidate = DissentCase(text, verdict.cn, nowMs, cardKey)
        return state.dissents.any { it.isSameDissent(candidate) }
    }

    private fun feedbackRowsSettled(state: SimulatedUserState, cardKey: String, verdict: RoyalVerdict): Boolean {
        val pid = predictionIdOf(cardKey)
        val existing = state.predictions.firstOrNull { it.id == pid }
        return when {
            existing == null -> verdict != RoyalVerdict.REJECT || state.misses.any { it.target == cardKey }
            existing.outcome == LookbackOutcome.PENDING -> false
            else -> probeSettled(state, pid, existing.outcome, verdict)
        }
    }

    private fun probeSettled(
        state: SimulatedUserState,
        pid: String,
        outcome: LookbackOutcome,
        verdict: RoyalVerdict,
    ): Boolean {
        val expected = if (verdict == RoyalVerdict.REJECT) LookbackOutcome.HIT else LookbackOutcome.FALSE_REJECT
        if (outcome != expected) return true
        val answer = if (verdict == RoyalVerdict.REJECT) ProbeAnswer.PLUS else ProbeAnswer.MINUS
        return state.probes.any { it.predictionId == pid && it.answer == answer }
    }

    /**
     * ①③④ 每轮收工的真触发（TriggerWiring.onRunSettled 调）：扫真实用户消息理由 → 同步真实御批 →
     * 记预测 → 周抽取 → 月重放＋校准。无数据 ⇒ 零写入（冷启动）。
     */
    fun onRunSettled(ctx: Context, nowMs: Long, sessionId: Long?): LoopTickReport? {
        val root = currentRoot() ?: return null
        val since = SimulatedUserStore.load(root).lastMessageId
        val rows = runCatching { readMessageRows(ctx, since) }.getOrDefault(emptyList())
        val productsDir = runCatching { MemoryLayout.productsDir(BaopuRuntime.workspaceRoot(ctx)) }.getOrNull()
        return settleRows(root, productsDir, rows, nowMs)
    }

    /**
     * 逐消息收工：一条消息的理由/学习/回看等必要写入全成功才推进游标；
     * 任一写失败就停在这条之前，下次从同一游标重读，已落半笔由各写入点幂等补齐。
     */
    fun settleRows(
        root: File,
        productsDir: File?,
        rows: List<UserMessageRow>,
        nowMs: Long,
    ): LoopTickReport = synchronized(lock) {
        var cursor = SimulatedUserStore.load(root).lastMessageId
        val pending = rows.sortedBy { it.id }.filter { it.id > cursor }
        if (pending.isEmpty()) return@synchronized tickLocked(root, productsDir, emptyList(), nowMs)
        var wrote = 0
        var failed = 0
        var lastSummary = ""
        for (row in pending) {
            val reasons = UserReasonScanner.reasonsIn(row.text, row.createdAt)
            val report = tickLocked(root, productsDir, reasons, nowMs)
            wrote += report.wrote
            failed += report.failed
            lastSummary = report.summary
            if (report.failed > 0) break
            if (!SimulatedUserStore.appendCursor(root, row.id)) {
                failed += 1
                break
            }
            cursor = row.id
        }
        val summary = "$lastSummary | 游标至 $cursor（待推进 ${pending.size} 条，写失败+$failed）"
        LoopTickReport(wrote, summary, failed)
    }

    /**
     * 闭环一跳（纯参数版，JVM 可直测）：root=抱朴记忆根；productsDir=工作区产物目录（读 .conflicts.jsonl）；
     * userReasons=本轮从真实用户消息扫出的显式理由；nowMs=收工时刻。
     */
    fun tick(
        root: File,
        productsDir: File?,
        userReasons: List<ExplicitReason>,
        nowMs: Long,
    ): LoopTickReport = synchronized(lock) { tickLocked(root, productsDir, userReasons, nowMs) }

    private fun tickLocked(
        root: File,
        productsDir: File?,
        userReasons: List<ExplicitReason>,
        nowMs: Long,
    ): LoopTickReport {
        val reasonWrites = ingestReasons(root, userReasons)
        val verdictWrites = syncDecisions(root, productsDir)
        val predictionWrites = writePredictions(root, productsDir, nowMs)
        val weekly = runWeekly(root, nowMs)
        val monthly = runMonthly(root, productsDir, nowMs)
        refreshView(root)
        val wrote = reasonWrites.wrote + verdictWrites.wrote + predictionWrites.wrote + weekly.wrote + monthly.wrote
        val failed = reasonWrites.failed + verdictWrites.failed + predictionWrites.failed + weekly.failed +
            monthly.failed
        val summary = "拟真用户闭环：理由+${reasonWrites.wrote} 回看/漏否/异见+${verdictWrites.wrote} " +
            "预测+${predictionWrites.wrote} 周求证+${weekly.wrote} 月校准+${monthly.wrote}" +
            if (failed > 0) " 写失败+$failed" else ""
        if (wrote > 0 || failed > 0) traceSink?.invoke(summary)
        return LoopTickReport(wrote, summary, failed)
    }

    // ── ① 用户显式理由 → 证据 ＋ applyLearning(PROFILE) 真落画像层 ──────────

    private fun ingestReasons(root: File, reasons: List<ExplicitReason>): WriteResult {
        var wrote = 0
        var failed = 0
        for (reason in reasons) {
            val state = SimulatedUserStore.load(root)
            val seen = reasonSeen(state, reason)
            if (!seen) {
                if (!SimulatedUserStore.appendReason(root, reason)) {
                    failed++
                    continue
                }
                wrote++
            }
            val claim = "不要「${reason.reason.label}」"
            val learned = SimulatedUserLoop.applyLearning(LearningTarget.PROFILE, "口味：$claim", reason.atMs)
            if (!learned.applied || claimSeen(state, claim, reason.atMs)) continue
            val ok = SimulatedUserStore.appendLearn(
                root, LearningTarget.PROFILE, ProfileLayer.TASTE, claim, reason.quote, reason.atMs,
            )
            if (ok) wrote++ else failed++
        }
        return WriteResult(wrote, failed)
    }

    private fun reasonSeen(state: SimulatedUserState, reason: ExplicitReason): Boolean =
        state.explicitReasons.any {
            it.reason == reason.reason && it.quote == reason.quote && it.atMs == reason.atMs
        }

    private fun claimSeen(state: SimulatedUserState, claim: String, atMs: Long): Boolean =
        state.profileClaims.any {
            it.layer == ProfileLayer.TASTE && it.text == claim && it.observedAtMs == atMs
        }

    // ── ② 真实御批同步（落盘补账 + 实时入口共用同一口径）────────────────

    private fun syncDecisions(root: File, productsDir: File?): WriteResult {
        val conflicts = readConflicts(productsDir)
        val rulings = runCatching { OpinionWiring.replay() }.getOrDefault(emptyList())
        var total = WriteResult(0, 0)
        for (decision in RoyalDecisionLedger.replay().sortedBy { it.atMs }) {
            val suggestion = suggestionOf(conflicts, rulings, decision)
            total += applyVerdict(root, decision.cardKey, decision.verdict, suggestion, decision.atMs)
        }
        return total
    }

    private fun applyVerdict(
        root: File,
        cardKey: String,
        verdict: RoyalVerdict,
        suggestion: String,
        nowMs: Long,
    ): WriteResult {
        if (verdict == RoyalVerdict.HOLD || cardKey.isBlank()) return WriteResult(0, 0)
        val state = SimulatedUserStore.load(root)
        val pid = predictionIdOf(cardKey)
        val existing = state.predictions.firstOrNull { it.id == pid }
        val pending = existing?.takeIf { it.outcome == LookbackOutcome.PENDING }
        var total = WriteResult(0, 0)
        when {
            pending != null -> total += reviewPending(root, state, pending, verdict, nowMs)
            existing != null -> total += ensureProbeForReviewed(root, state, existing, verdict, nowMs)
            verdict == RoyalVerdict.REJECT -> total += recordMissIfNew(root, state, cardKey, nowMs)
        }
        total += recordDissentIfNew(root, state, cardKey, suggestion, verdict, nowMs)
        return total
    }

    /** 有预测：记 +/− 求证回答（recordProbeAnswer）＋回看记账（命中/误否）；半写可重试幂等。 */
    private fun reviewPending(
        root: File,
        state: SimulatedUserState,
        pending: SimPrediction,
        verdict: RoyalVerdict,
        nowMs: Long,
    ): WriteResult {
        val rejected = verdict == RoyalVerdict.REJECT
        val answer = if (rejected) ProbeAnswer.PLUS else ProbeAnswer.MINUS
        val probeSeen = state.probes.any { it.predictionId == pending.id && it.answer == answer }
        var wrote = if (probeSeen) 0 else 1
        if (!probeSeen) {
            val record: ProbeRecord = SimulatedUserLoop.recordProbeAnswer(pending.id, answer, nowMs)
            if (!SimulatedUserStore.appendProbe(root, record)) return WriteResult(0, 1)
        }
        val feedback = if (rejected) SimUserFeedback.REJECTED else SimUserFeedback.ACCEPTED
        val reviewed = PredictionLedger.review(pending, feedback, nowMs)
        if (reviewed.outcome == LookbackOutcome.PENDING) return WriteResult(wrote, 0)
        if (SimulatedUserStore.appendReview(root, pending.id, feedback, nowMs)) wrote++ else return WriteResult(wrote, 1)
        return WriteResult(wrote, 0)
    }

    /** 已有回看结果但缺求证回答的半写：按已落回看结果补 probe，不重复 review。 */
    private fun ensureProbeForReviewed(
        root: File,
        state: SimulatedUserState,
        prediction: SimPrediction,
        verdict: RoyalVerdict,
        nowMs: Long,
    ): WriteResult {
        val expected = if (verdict == RoyalVerdict.REJECT) LookbackOutcome.HIT else LookbackOutcome.FALSE_REJECT
        if (prediction.outcome != expected) return WriteResult(0, 0)
        val answer = if (verdict == RoyalVerdict.REJECT) ProbeAnswer.PLUS else ProbeAnswer.MINUS
        if (state.probes.any { it.predictionId == prediction.id && it.answer == answer }) return WriteResult(0, 0)
        val record = SimulatedUserLoop.recordProbeAnswer(prediction.id, answer, nowMs)
        return if (SimulatedUserStore.appendProbe(root, record)) WriteResult(1, 0) else WriteResult(0, 1)
    }

    private fun recordMissIfNew(root: File, state: SimulatedUserState, cardKey: String, nowMs: Long): WriteResult {
        if (state.misses.any { it.target == cardKey }) return WriteResult(0, 0)
        val miss: MissedReject = PredictionLedger.recordMiss(nowMs, cardKey, RejectReason.UNKNOWN, "用户驳：$cardKey")
        return if (SimulatedUserStore.appendMiss(root, miss)) WriteResult(1, 0) else WriteResult(0, 1)
    }

    private fun recordDissentIfNew(
        root: File,
        state: SimulatedUserState,
        cardKey: String,
        suggestion: String,
        verdict: RoyalVerdict,
        nowMs: Long,
    ): WriteResult {
        // 实时入口（御批账回调）不知道建议原文 ⇒ 留给下一轮收工按真实旁证补（syncDecisions 带建议）。
        val text = suggestion.trim()
        if (text.isEmpty()) return WriteResult(0, 0)
        // 1503：去重按真正身份（卡片键＋裁定＋时刻）；建议原文独立保存，缺建议回退成 cardKey 也不再兼作身份。
        // 旧行（无卡片键）只能按旧三元组识别（DissentCase.isSameDissent），不把建议文本当成卡片键。
        val candidate = DissentCase(text, verdict.cn, nowMs, cardKey)
        if (state.dissents.any { it.isSameDissent(candidate) }) return WriteResult(0, 0)
        return if (SimulatedUserStore.appendDissent(root, candidate)) WriteResult(1, 0) else WriteResult(0, 1)
    }

    // ── ① 预测账生产写入：已上浮待拍板的真实冲突卡 ──────────────────────

    private fun writePredictions(root: File, productsDir: File?, nowMs: Long): WriteResult {
        val state = SimulatedUserStore.load(root)
        val prior = reasonPriorOf(state) ?: return WriteResult(0, 0)
        val decided = RoyalDecisionLedger.replay()
            .filter { it.verdict == RoyalVerdict.APPROVE || it.verdict == RoyalVerdict.REJECT }
            .map { it.cardKey }
            .toSet()
        val known = state.predictions.map { it.id }.toMutableSet()
        var wrote = 0
        var failed = 0
        for (conflict in readConflicts(productsDir)) {
            if (conflict.id in decided) continue
            val pid = predictionIdOf(conflict.id)
            if (pid in known) continue
            val prediction: SimPrediction = PredictionLedger.record(pid, prior.first, prior.second, nowMs)
            if (SimulatedUserStore.appendPrediction(root, prediction)) {
                wrote++
                known += pid
            } else {
                failed++
            }
        }
        return WriteResult(wrote, failed)
    }

    /** 最近理由先验（口径如实：只取最近一条用户显式理由＋该理由证据条数的频次置信；非学成模型）。 */
    private fun reasonPriorOf(state: SimulatedUserState): Pair<RejectReason, Confidence>? {
        val latest = state.explicitReasons.maxByOrNull { it.atMs } ?: return null
        val count = state.explicitReasons.count { it.reason == latest.reason }
        val confidence = when {
            count >= 3 -> Confidence.HIGH
            count == 2 -> Confidence.MEDIUM
            else -> Confidence.LOW
        }
        return latest.reason to confidence
    }

    // ── ③ 周求证的用户入口（1478）：读当前周真实轮次给 UI ＋ 收 +/− 回答真落盘 ──

    /** 当前周求证面板：无轮次/无问题 ⇒ null（UI 如实空态，不造假问题）。 */
    fun weeklyProbePanel(nowMs: Long, root: File? = currentRoot()): WeeklyProbePanel? {
        val r = root ?: return null
        return synchronized(lock) {
            val state = SimulatedUserStore.load(r)
            val week = weekKeyOf(nowMs)
            val round = state.probeRounds.lastOrNull { it.week == week } ?: return@synchronized null
            val rows = round.ids.mapIndexed { i, pid ->
                val given = state.probes.firstOrNull { it.predictionId == pid }
                WeeklyProbeRow(
                    predictionId = pid,
                    question = round.questions.getOrNull(i).orEmpty()
                        .ifBlank { "这条高置信预测对不对？（回 + 或 −）" },
                    answered = given != null,
                    answerLabel = given?.answer?.label ?: "",
                )
            }.filter { it.question.isNotBlank() }
            if (rows.isEmpty()) null else WeeklyProbePanel(week, rows)
        }
    }

    /**
     * 1478：周求证 +/− 回答（决策中心御案页签的真实入口）：
     * ProbeRecord 真落盘（SimulatedUserLoop.recordProbeAnswer ＋ appendProbe），且与对应预测的
     * 回看状态一致（+ ⇒ 预测命中、− ⇒ 误否；只对仍 PENDING 的预测补回看，已回看不重复）。
     * 重复回答幂等（已答过任何答案 ⇒ 不再记账返回 false）；半写可重试补齐；不自动替用户答。
     */
    fun answerWeeklyProbe(predictionId: String, plus: Boolean, nowMs: Long, root: File? = currentRoot()): Boolean {
        val r = root ?: return false
        if (predictionId.isBlank()) return false
        val wanted = if (plus) ProbeAnswer.PLUS else ProbeAnswer.MINUS
        val outcome = synchronized(lock) {
            val state = SimulatedUserStore.load(r)
            // 只收真实周轮次里的问题（不收编外 id，防伪造落账）
            if (state.probeRounds.none { predictionId in it.ids }) return@synchronized false
            val existing = state.probes.lastOrNull { it.predictionId == predictionId }
            var wrote = false
            val used: ProbeAnswer = if (existing == null) {
                val record: ProbeRecord = SimulatedUserLoop.recordProbeAnswer(predictionId, wanted, nowMs)
                if (!SimulatedUserStore.appendProbe(r, record)) return@synchronized false
                wrote = true
                wanted
            } else {
                if (existing.answer != wanted) return@synchronized false // 已答过：幂等，不重复记账
                existing.answer
            }
            val prediction = state.predictions.firstOrNull { it.id == predictionId }
            if (prediction?.outcome == LookbackOutcome.PENDING) {
                val feedback = if (used == ProbeAnswer.PLUS) SimUserFeedback.REJECTED else SimUserFeedback.ACCEPTED
                val reviewed = PredictionLedger.review(prediction, feedback, nowMs)
                if (reviewed.outcome != LookbackOutcome.PENDING) {
                    if (!SimulatedUserStore.appendReview(r, predictionId, feedback, nowMs)) {
                        return@synchronized false
                    }
                    wrote = true
                }
            }
            if (wrote) refreshView(r)
            wrote
        }
        if (outcome) traceSink?.invoke("拟真用户闭环：周求证已答 ${wanted.label}（$predictionId）")
        return outcome
    }

    // ── ③ 周触发：每周抽 3 条高置信求证（落 PROBE_ROUND）────────────────

    private fun runWeekly(root: File, nowMs: Long): WriteResult {
        val state = SimulatedUserStore.load(root)
        if (!state.hasData) return WriteResult(0, 0)
        val week = weekKeyOf(nowMs)
        if (state.probeRounds.any { it.week == week }) return WriteResult(0, 0)
        val probes = SimulatedUserLoop.weeklyHighConfidence(state.predictions)
        val round = ProbeRound(week, probes.map { it.predictionId }, probes.map { it.question }, nowMs)
        return if (SimulatedUserStore.appendProbeRound(root, round)) WriteResult(1, 0) else WriteResult(0, 1)
    }

    // ── ③④ 月触发：异见重放（送当前判定链对照）＋ 月度三率校准（<70% 记词表修订建议）──

    private fun runMonthly(root: File, productsDir: File?, nowMs: Long): WriteResult {
        val state = SimulatedUserStore.load(root)
        if (!state.hasData) return WriteResult(0, 0)
        val month = monthKeyOf(nowMs)
        if (state.calibrations.any { it.month == month }) return WriteResult(0, 0)
        var wrote = 0
        var failed = 0
        if (state.replayRounds.none { it.month == month }) {
            val replay = SimulatedUserLoop.monthlyDissentReplay(state.dissents, nowMs)
            // 1478：逐条送当前判定链做「历史拍板 vs 当前判定」对照并落账（不可重放如实标注）。
            val cases = runMonthlyReplayCases(root, state, replay, month, nowMs)
            wrote += cases.wrote
            failed += cases.failed
            if (cases.failed > 0) return WriteResult(wrote, failed)
            // 1472 验收修：重放写失败不得继续写 calibration——否则下一跳会被「本月已有校准」早退，
            // 重放行就永久补不回来。这里立即返回失败，让本条消息停游标、下轮先补回放。
            if (!SimulatedUserStore.appendReplayRound(root, ReplayRound(month, replay.cases.size, nowMs))) {
                return WriteResult(wrote, failed + 1)
            }
            wrote++
        }
        val report = PredictionLedger.calibrate(state.ledger, state.actions)
        val action = resolveMonthlyAction(root, state, report, month, nowMs)
        if (action == null) return WriteResult(wrote, failed + 1)
        val round = CalibrationRound(
            month = month,
            hitPct = report.rates.hitPct,
            falseRejectPct = report.rates.falseRejectPct,
            missPct = report.rates.missPct,
            direction = report.rates.direction.name,
            action = action,
            atMs = nowMs,
        )
        if (SimulatedUserStore.appendCalibration(root, round)) wrote++ else failed++
        return WriteResult(wrote, failed)
    }

    /** 1478 S11：重放样本逐条送**当前判定链**（当前理由先验，与 writePredictions 同链）做对照并落账；同月幂等。 */
    private fun runMonthlyReplayCases(
        root: File,
        state: SimulatedUserState,
        replay: DissentReplay,
        month: String,
        nowMs: Long,
    ): WriteResult {
        if (replay.cases.isEmpty()) return WriteResult(0, 0)
        val prior = reasonPriorOf(state)
        var wrote = 0
        var failed = 0
        for (case in replay.cases) {
            val (replayable, whyNot) = replayabilityOf(case)
            val outcome: DissentReplayCase =
                SimulatedUserLoop.dissentReplayOutcome(case, prior, replayable, whyNot)
            if (SimulatedUserStore.appendReplayCase(root, month, outcome, nowMs)) wrote++ else failed++
        }
        return WriteResult(wrote, failed)
    }

    /** 1478：可重放性——有卡片键且建议原文不是回退键，才算有可重放输入；旧行/缺建议如实标缺输入。 */
    private fun replayabilityOf(case: DissentCase): Pair<Boolean, String> = when {
        case.cardKey.isBlank() -> false to "旧账无卡片键，无法关联当时判断输入"
        case.suggestion == case.cardKey -> false to "建议原文缺失（当时只落了回退卡片键）"
        else -> true to ""
    }

    private fun resolveMonthlyAction(
        root: File,
        state: SimulatedUserState,
        report: CalibrationReport,
        month: String,
        nowMs: Long,
    ): String? {
        val lowHit = report.findings().any { it.code == SimulatedUserChecks.S6_HIT_LOW_NO_FIX }
        if (lowHit) return applyVocabFix(root, report.rates.hitPct, nowMs)
        val fixedThisMonth = state.actions.any {
            it.kind == CalibrationActionKind.VOCAB_FIX && monthKeyOf(it.atMs) == month
        }
        return if (fixedThisMonth) "vocab_fix" else "none"
    }

    /**
     * 命中率 <70% ⇒ 记**词表修订建议**（1478 降格：applyLearning(VOCAB) 权限闸通过后只落建议记录
     * ＋ VOCAB_FIX 动作；不自动改生产词表 RejectReasonVocab，待人工确认）；不加大置信。
     * 两笔各自看落盘返回值，任一失败返回 null（调用方不落 calibration，不改报 vocab_fix）。
     */
    private fun applyVocabFix(root: File, hitPct: Int, nowMs: Long): String? {
        val note = "命中率 ${hitPct}% < ${PredictionLedger.HIT_FLOOR_PCT}%：词表修订建议" +
            "（只记录，未自动改词表，待人工确认），不加大置信"
        val learned = SimulatedUserLoop.applyLearning(LearningTarget.VOCAB, note, nowMs)
        if (!learned.applied) return "none"
        val state = SimulatedUserStore.load(root)
        if (note !in state.vocabNotes) {
            if (!SimulatedUserStore.appendLearn(root, LearningTarget.VOCAB, null, note, null, nowMs)) return null
        }
        if (state.actions.none { it.kind == CalibrationActionKind.VOCAB_FIX && it.note == note }) {
            val action = CalibrationAction(nowMs, CalibrationActionKind.VOCAB_FIX, note)
            if (!SimulatedUserStore.appendAction(root, action)) return null
        }
        return "vocab_fix"
    }

    // ── 读真实旁证（只读；缺文件 ⇒ 空）─────────────────────────────────

    private fun readConflicts(productsDir: File?): List<OpinionConflict> {
        val dir = productsDir ?: return emptyList()
        return runCatching { OpinionConflicts.readAll(dir) }.getOrDefault(emptyList())
    }

    private fun suggestionOf(conflicts: List<OpinionConflict>, rulings: List<Ruling>, decision: RoyalDecision): String {
        conflicts.firstOrNull { it.id == decision.cardKey }?.let { return "${it.a.gist}／${it.b.gist}" }
        rulings.firstOrNull { it.id == decision.cardKey }?.let { return it.opinion.gist }
        return decision.cardKey
    }

    /** 读会话库里「游标之后」的真实用户消息（只读；只取正文与时刻，不落原文）。 */
    private fun readMessageRows(ctx: Context, afterId: Long): List<UserMessageRow> {
        val db = BaopuRuntime.db(ctx)
        return db.read { d ->
            d.rawQuery(
                "SELECT m.id, m.created_at, p.payload FROM message m JOIN part p ON p.message_id = m.id " +
                    "WHERE m.role = 'user' AND p.kind = 'text' AND p.seq = 0 AND m.id > ? " +
                    "ORDER BY m.id ASC LIMIT 50",
                arrayOf(afterId.toString()),
            ).use { c ->
                val out = ArrayList<UserMessageRow>()
                while (c.moveToNext()) out += UserMessageRow(c.getLong(0), c.getLong(1), c.getString(2) ?: "")
                out
            }
        }
    }

    // ── 视图刷新与周/月键 ─────────────────────────────────────────────

    fun refreshView(root: File) {
        SimulatedUserReading.bind(SimulatedUserStore.viewOf(SimulatedUserStore.load(root)))
    }

    /** UTC+8 周键（每 7 个自然日一换；只做键，不做时钟读取）。 */
    fun weekKeyOf(nowMs: Long): String {
        val day = Math.floorDiv(nowMs + 8L * 60L * 60L * 1000L, 24L * 60L * 60L * 1000L)
        return "W" + Math.floorDiv(day, 7L)
    }

    /** UTC+8 月键（YYYY-MM）。 */
    fun monthKeyOf(nowMs: Long): String {
        val d = Instant.ofEpochMilli(nowMs).atOffset(ZoneOffset.ofHours(8))
        return "${d.year}-${d.monthValue.toString().padStart(2, '0')}"
    }
}
