// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 依据：派工单第九批 §4.3（B 段抱朴页）+ 第⑮刀经验（可观察性 bug 改状态载体：
// 引擎状态用 mutableStateOf + State 暴露）+ 设计 §9 施工细节第 1/8 条
// （流式期间内存累积、记忆写入要在会话里可见）。
// 本文件是派工单 §4.3 表格之外的第 6 个 UI 文件（偏差清单报备）：
// 没有它，装配逻辑只能散在 Composable 里，进一次页面建一次线程池。
package com.example.zhengdao.ui.baopu

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import com.example.zhengdao.R
import com.example.zhengdao.baopu.AskUserCard
import com.example.zhengdao.baopu.AskUserOption
import com.example.zhengdao.baopu.BaopuRuntime
import com.example.zhengdao.baopu.BaopuSql
import com.example.zhengdao.baopu.BaopuUsageRow
import com.example.zhengdao.baopu.BaopuWorkspace
import com.example.zhengdao.baopu.DiaryEntry
import com.example.zhengdao.baopu.DiaryEvidence
import com.example.zhengdao.baopu.DiaryIndexStore
import com.example.zhengdao.baopu.DiaryRules
import com.example.zhengdao.baopu.LearnRead
import com.example.zhengdao.baopu.DiaryStore
import com.example.zhengdao.baopu.EvolutionAuditLog
import com.example.zhengdao.baopu.EvolutionDecision
import com.example.zhengdao.baopu.EvolutionDecisionPort
import com.example.zhengdao.baopu.EvolutionEvidence
import com.example.zhengdao.baopu.toAssessment
import com.example.zhengdao.baopu.EvolutionShadowHuman
import com.example.zhengdao.baopu.EvolutionShadowLog
import com.example.zhengdao.baopu.ExampleBank
import com.example.zhengdao.baopu.HistoryMessage
import com.example.zhengdao.baopu.MemoryBackup
import com.example.zhengdao.baopu.SkillHygiene
import com.example.zhengdao.baopu.MemoryEntry
import com.example.zhengdao.baopu.MemoryInjectionBudget
import com.example.zhengdao.baopu.MemoryLayout
import com.example.zhengdao.baopu.MemoryRefine
import com.example.zhengdao.baopu.MemoryScope
import com.example.zhengdao.baopu.MemoryStatus
import com.example.zhengdao.baopu.MemoryStore
import com.example.zhengdao.baopu.PendingStore
import com.example.zhengdao.baopu.PersonaLayer
import com.example.zhengdao.baopu.ProposalCandidateStore
import com.example.zhengdao.baopu.ProposalRules
import com.example.zhengdao.baopu.ReflectionArchive
import com.example.zhengdao.baopu.ReflectionCandidate
import com.example.zhengdao.baopu.ReflectionRunner
import com.example.zhengdao.baopu.ReflectionTrigger
import com.example.zhengdao.baopu.recall.RecallCardRules
import com.example.zhengdao.baopu.recall.RecallCardView
import com.example.zhengdao.baopu.recall.RecallDbSearch
import com.example.zhengdao.baopu.recall.RecallEngine
import com.example.zhengdao.baopu.recall.RecallFallback
import com.example.zhengdao.baopu.recall.RecallIndexSearch
import com.example.zhengdao.baopu.recall.RecallLogLine
import com.example.zhengdao.baopu.recall.RecallTimes
import com.example.zhengdao.baopu.recall.VagueTrigger
import com.example.zhengdao.baopu.recall.sessionIndexPort
import com.example.zhengdao.baopu.SessionCompressionStore
import com.example.zhengdao.baopu.SessionPendingStore
import com.example.zhengdao.baopu.ShadowJudgement
import com.example.zhengdao.baopu.SkillAudit
import com.example.zhengdao.baopu.SkillDraftGovernor
import com.example.zhengdao.baopu.SkillPromote
import com.example.zhengdao.baopu.SkillRules
import com.example.zhengdao.baopu.SkillScope
import com.example.zhengdao.baopu.SkillWriteResult
import com.example.zhengdao.baopu.TasteDrop
import com.example.zhengdao.baopu.TasteInjection
import com.example.zhengdao.baopu.TasteProfile
import com.example.zhengdao.baopu.TasteRanked
import com.example.zhengdao.baopu.TopicArticleResult
import com.example.zhengdao.baopu.TopicFlowPhase
import com.example.zhengdao.baopu.TopicFlowRules
import com.example.zhengdao.baopu.TopicFlowState
import com.example.zhengdao.baopu.TopicPublishedRef
import com.example.zhengdao.baopu.TopicStyle
import com.example.zhengdao.baopu.TopicSuggest
import com.example.zhengdao.baopu.TopicSuggestBatch
import com.example.zhengdao.baopu.accumulateUsage
import com.example.zhengdao.baopu.agent.AskKind
import com.example.zhengdao.baopu.agent.AskUserRequest
import com.example.zhengdao.baopu.agent.ConfirmRequest
import com.example.zhengdao.baopu.agent.EngineEvent
import com.example.zhengdao.baopu.agent.ExecutedAnchor
import com.example.zhengdao.baopu.agent.RunRules
import com.example.zhengdao.baopu.agent.RunState
import com.example.zhengdao.baopu.agent.SendAcceptance
import com.example.zhengdao.baopu.agreementShadow
import com.example.zhengdao.baopu.cards.Citation
import com.example.zhengdao.baopu.cards.CitationHitCache
import com.example.zhengdao.baopu.cards.CitationMessages
import com.example.zhengdao.baopu.cards.CitationSourceDoc
import com.example.zhengdao.baopu.cards.CitationSourceView
import com.example.zhengdao.baopu.cards.CitationVerdict
import com.example.zhengdao.baopu.cards.OutputCitationGate
import com.example.zhengdao.baopu.cards.OutputCitationSources
import com.example.zhengdao.baopu.emptyRoundUsage
import com.example.zhengdao.baopu.eval.EvalAttempt
import com.example.zhengdao.baopu.eval.EvalEvidenceSource
import com.example.zhengdao.baopu.eval.EvalResultFile
import com.example.zhengdao.baopu.eval.ProdEval
import com.example.zhengdao.baopu.eval.ProdEvalGate
import com.example.zhengdao.baopu.eval.ProdEvalOutcome
import com.example.zhengdao.baopu.eval.ProdEvalResultFile
import com.example.zhengdao.baopu.eval.ProdEvalSchedule
import com.example.zhengdao.baopu.eval.ProposalRedline
import com.example.zhengdao.baopu.eval.ProposalRestore
import com.example.zhengdao.baopu.eval.ProposalSelfCheck
import com.example.zhengdao.baopu.eval.RuntimeEval
import com.example.zhengdao.baopu.eval.SelfCheckGate
import com.example.zhengdao.baopu.eval.SelfCheckOutcome
import com.example.zhengdao.baopu.eval.SelfCheckText
import com.example.zhengdao.baopu.eval.SkillBodyGuard
import com.example.zhengdao.baopu.eval.SkillBodyInput
import com.example.zhengdao.baopu.eval.SkillBodyOutcome
import com.example.zhengdao.baopu.eval.TargetKind
import com.example.zhengdao.baopu.eval.TargetSnapshot
import com.example.zhengdao.baopu.latestByCandidate
import com.example.zhengdao.baopu.library.LibraryItem
import com.example.zhengdao.baopu.library.LibraryKind
import com.example.zhengdao.baopu.library.LibrarySource
import com.example.zhengdao.baopu.library.MoveChoice
import com.example.zhengdao.baopu.shadowSummaryLine
import com.example.zhengdao.baopu.shadowVerdictOf
import com.example.zhengdao.baopu.tallyShadow
import com.example.zhengdao.baopu.toEffectSnapshot
import com.example.zhengdao.core.scan.ScanTolerance
import com.example.zhengdao.core.RunLog
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import com.example.zhengdao.core.TimeFormats
import com.example.zhengdao.ui.browser.BrowserTabManager
import com.example.zhengdao.baopu.todo.TodoStore
import com.example.zhengdao.baopu.todo.TodoWrite
import com.example.zhengdao.baopu.verify.VerifyAction
import com.example.zhengdao.baopu.verify.VerifyFailureKind
import com.example.zhengdao.baopu.verify.VerifyLine
import com.example.zhengdao.baopu.verify.VerifyLines
import com.example.zhengdao.baopu.verify.VerifyNarrative
import com.example.zhengdao.baopu.verify.VerifyRow
import com.example.zhengdao.baopu.verify.verifyTodoSummary

/**
 * 会话库一行（第二十批 §2.1 浮层数据源；SQL 在
 * [com.example.zhengdao.baopu.BaopuSql.sessionLibraryEntries]）。
 *
 * [closedAt] / [workspace] 可空都是**事实**不是缺省：closed_at 空 = 没封过卷（可继续），
 * workspace 空 = 老会话当时没记（不许拿当前工作区补——K3）。
 * [rounds] = 真轮数（role='user' 消息条数，SQL 实时数出；第二十五批 A 段——
 * 之前叫 msgCount 读 msg_count 列，那列没维护、真机全线 0）。
 */
data class BaopuSessionEntry(
    val id: Long,
    val title: String,
    val rounds: Int,
    val updatedAt: Long,
    val closedAt: Long?,
    val workspace: String?,
)

/** 一个消息的 UI 形状（role 分组由列表层做）。 */
data class BaopuUiMessage(
    val id: Long,
    val role: String,
    val parts: List<BaopuUiPart>,
    /** 落库时间（十六批第一件：轮窗口与「消息时间差」兜底用时的数据源；只读透出）。 */
    val createdAt: Long = 0L,
    /**
     * 第十七批 C 段：本条消息挂的计划（`part(kind='plan')` 解析而来；没有 ⇒ null）。
     * 计划**只走这个字段**——parts 里永远不出现 kind='plan'（J16：payload 不当正文）。
     */
    val plan: BaopuUiPlan? = null,
)

/** 一个 part 的 UI 形状（text 直显；tool 显示调用名 + 结果摘要，可展开全文）。 */
data class BaopuUiPart(
    // 库里 part.kind 原值："text" | "tool" | "compressed" | "image"
    // （第十七批的 "plan" 在 readMessages 里解析进 BaopuUiMessage.plan，不进这里——见该函数 KDoc；
    //  第二十四批 B 段的 "image" 直接进这里：text 字段装的**就是相对路径**，由列表层渲染缩略图）
    val kind: String,
    val text: String,
    val tool: String = "",
)

/**
 * 便签级别（第六十一批 §2「错误留痕 1b」）。
 *
 * 现场：`libraryNote` / `skillNote` 这两类一句话里混着两种东西——
 * 「记下来中…／收料处理中…／导出中…」是**进度**，
 * 「技能上限拒绝／写盘失败／资料库选项对不上」是**出错**。
 * 而 UI 只有一条规矩：非空 8 秒后清空。于是错误和进度一起蒸发，
 * 用户 8 秒后看到的是一片安静，什么都没发生。
 *
 * 两档各走各的：**Info 照旧 8 秒自清**（进度提示不许钉在屏上），
 * **Error 常驻、点掉才清**（那条错误就是用户下一步的依据）。
 */
internal enum class BaopuNoteLevel { Info, Error }

/**
 * 一条便签 = 文案 ＋ 级别（§2 选「`data class Note(text, level)`」这一型，不选「多一个
 * `*NoteLevel` 字段」）：级别跟文案同一个对象 ⇒ **赋值点不可能只写文案漏标级别**，
 * 也不可能出现「文案是错误、级别还是 Info」那种半新半旧的状态。
 *
 * 副作用范围：只影响「这条提示怎么留」，不改 SKILL 写盘与资料库动作本身。
 */
internal data class BaopuNote(val text: String, val level: BaopuNoteLevel) {
    /**
     * 这条会不会自己走。判据本体只有一个（[BaopuNotePolicy.shouldAutoClear]），
     * 这里只是 UI 那边少写一层的入口——别在显示处再抄一遍 `level == Info`。
     */
    val autoClears: Boolean get() = BaopuNotePolicy.shouldAutoClear(level)
}

/**
 * 级别 → 行为 的纯判据（零 Android，§2 判据直接打）。
 */
internal object BaopuNotePolicy {

    /** 只有进度（Info）挂 8 秒自清；错误常驻——这是那条延迟唯一的开关。 */
    fun shouldAutoClear(level: BaopuNoteLevel): Boolean = level == BaopuNoteLevel.Info

    /**
     * 结果播报的定级：有出问题的件数（被拒／跳过／撞名／失败）⇒ Error。
     *
     * 为什么不能一律 Info：「收料完成：3 件进私有；被拒 5 件」这句话 8 秒后没了，
     * 用户记住的只有「完成了」半截——那 5 件为什么没进，一个字都不剩。
     */
    fun levelOfResult(problemCount: Int): BaopuNoteLevel =
        if (problemCount > 0) BaopuNoteLevel.Error else BaopuNoteLevel.Info
}

/**
 * 一条「进化建议」：86 的候选快照 ＋ 88 决策口的判定（第九十九批，供设置页那张卡读）。
 *
 * 为什么带 payload：卡上要显示建议正文给人看——**审计里不进**（[EvolutionAuditEntry] 只有
 * 输入摘要与判定），这里只是 UI 状态，不是账本。
 *
 * @param requiresApproval 是否需要人批（v1 恒 true：L3 开关默认关）
 * @param reasons 只带证据 id 的原因链（渲染时按原因码查 strings.xml，不把 id 当文案显示）
 * @param evalSource 第一百六十八批：本次判定用的 eval 证据来源（null = 没有可用证据 ⇒ policy 判 DEFER）
 * @param evalRanAt 证据产出时刻（null = 不知道 ⇒ 卡上显示「日期不详」，不编）
 */
internal data class EvolutionSuggestion(
    val candidateId: String,
    val kind: com.example.zhengdao.baopu.ProposalKind,
    val target: String,
    val payload: String,
    val createdAt: Long,
    val recommendation: com.example.zhengdao.baopu.EvolutionRecommendation,
    val confidence: Double,
    val riskClass: com.example.zhengdao.baopu.EvolutionRisk,
    val requiresApproval: Boolean,
    val reasons: List<com.example.zhengdao.baopu.EvolutionReason>,
    val evalSource: com.example.zhengdao.baopu.eval.EvalEvidenceSource? = null,
    val evalRanAt: Long? = null,
)

/**
 * 第一百批：采纳前的基线快照（**写盘之前**取）。[source] 的三态含义见
 * [com.example.zhengdao.baopu.PostAdoptionBaseline]。
 */
private data class PreAdoptionBaseline(
    val counts: Map<com.example.zhengdao.baopu.SkillOutcome, Int>,
    val source: com.example.zhengdao.baopu.PostAdoptionBaseline,
)

/**
 * 抱朴页的胶水（进程级单例挂在 [BaopuRuntime]；本类只持 UI 可观察状态）。
 *
 * 数据流：引擎落库（先落库再渲染）⇒ onEvent ⇒ [refresh] 重读 db ⇒ Compose 状态更新。
 * UI 不回写引擎数据，只调动作（send/stop/resume/记忆确认）。
 */

/** 灵感唤醒读近期上下文的字数上限（只喂词面匹配，不灌全文——上下文是大段也能算得快）。 */
private const val INSPIRATION_CONTEXT_CHARS = 2_000

internal class BaopuChatController(
    context: Context,
    /**
     * 982 时钟注入（不可回放总根的第一刀）：壳层的落库时刻/自省便签戳/导出时间戳
     * 全部从这口钟读，壳层不再直调系统墙钟（本文件原 65 处直调
     * 归零＝判据 C2）。默认 [RealClock] ⇒ 行为与改动前逐字节一致（判据 C3）；
     * 宿主构造点（MainActivity 的 `remember{}`）一个字不用改。域内 WetClock/
     * ThermoClock 本轮不动（982 边界：只登记）。
     */
    private val clock: com.example.zhengdao.baopu.science.time.Clock =
        com.example.zhengdao.baopu.science.time.RealClock,
) {

    private val appCtx = context.applicationContext
    // 2026-10-18 真机：「这次学到怎么没有啊」——自省便签原来只在内存里，进程一重启就没了，
    // 而「已压缩」是从库里恢复的 ⇒ 跑马灯只剩一条。这里按会话 id 落到 SP，重启后照旧可读。
    private val notePrefs = context.applicationContext
        .getSharedPreferences("baopu-introspection", android.content.Context.MODE_PRIVATE)
    private val db = BaopuRuntime.db(appCtx)
    private val engine = BaopuRuntime.engine(appCtx)
    private val store: MemoryStore = BaopuRuntime.memoryStore(appCtx)

    /** 1325：对话补卡轮次序号，与 sessionId 拼成 turnId；同一会话内严格递增，重发不会撞批。 */
    private val chatCardSeq = java.util.concurrent.atomic.AtomicLong(0)

    /** 1325 · 启动扫到的未完成批次提示；二选一走 [chatCardAdopt]／[chatCardRollback]。 */
    var chatCardUnfinishedHint: String? by mutableStateOf(null)
        private set

    // ── 1343 · 未完成批次的「能做」：把 1325 已识别的批次结构化交给界面挂按钮 ──
    // 1325 的识别（ChatCardFlow.unfinished）与幂等（dedupeKeyOf）一行未动；这里只是把
    // 同一份识别结果多存一份**结构化读数**，供恢复卡逐批挂「按卡为准／按账本回滚」。
    // 空表 ⇒ 恢复卡不渲染（没有未完成批次就不给一个点了会报「没有这批」的空按钮）。

    /** 1343 · 一批待恢复补卡：`planned` 条数 + 字段名，界面只读，不改账本。 */
    internal data class ChatCardRecoveryBatch(
        val batchId: String,
        val planned: Int,
        val fields: List<String>,
    )

    /** 1343 · 待恢复批次列表；扫描得到／恢复后重扫更新。 */
    internal var chatCardRecoveryBatches: List<ChatCardRecoveryBatch> by mutableStateOf(emptyList())
        private set

    /** 1343 · 最近一次恢复回执原文（含「做了什么、影响几条」），恢复后上屏。 */
    internal var chatCardRecoveryReceipt: String? by mutableStateOf(null)
        private set

    /** pending 列（430 起含出处两列）的存取（控制器重建确认卡与销卡都经它；清库由引擎负责）。 */
    private val pendingStore: PendingStore = SessionPendingStore(db)

    /**
     * 工作区根 = 确认卡显示相对路径的基准（第一百四十九批 组5）。
     *
     * 必须是 [BaopuRuntime.workspaceRoot] 那一个目录：装配层把它注入给引擎的 `spillRoot`，
     * 管线②段改写绝对路径用的也是它 ⇒ 同一个根才剥得掉。这里现取不缓存，
     * 因为换工作区（[BaopuRuntime] 支持）后卡面要跟着一变。
     */
    val workspaceRoot: File get() = BaopuRuntime.workspaceRoot(appCtx)

    /** UI 线程 Handler：引擎事件从后台线程来，统一 post 回主线程再刷（见 [onEngineEvent]）。 */
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    /**
     * 壳层自己的协程 scope（资料库收料/导出是 IO 活，压主线程会 ANR）。
     *
     * 房型与 `oc/` 曾经的进程级作用域同款：Main 派发（状态写回天然在主线程）＋
     * SupervisorJob（一个活失败不连坐）＋ 协程名 ＋ [CoroutineCrashHandler]
     * （未捕获异常照旧交系统处理器，只多一行带协程名的日志）。
     */
    private val scope = CoroutineScope(
        SupervisorJob() +
            Dispatchers.Main +
            CoroutineName("zd-baopu-shell") +
            com.example.zhengdao.keepalive.CoroutineCrashHandler,
    )

    init {
        // 第一千三百二十五批 · 启动扫未完成批次：卡已写、账本回执未落的不当成功，只提示二选一。
        chatCardScanUnfinished()
        // 第二百零七批 · 首启种子安装（幂等：已装/已拒绝/被用户改过 ⇒ 各自跳过，不覆盖）。
        // IO 上跑、绝不拦着进抱朴；装成了几条说一句便签（**不弹卡**），失败只落 RunLog（不静默）。
        // 第四百九十批 · 同一个机会窗口里先跑版本迁移：老手机上「未被人改过的旧种子」升到内置新版，
        // 改过的/自建的一律不覆盖（自建连提示都不出）。升级整体异常也只落日志，不许影响首屏。
        scope.launch {
            val window = withContext(Dispatchers.IO) {
                val pf = com.example.zhengdao.baopu.BaopuRuntime.personaFiles(appCtx)
                val readAsset: (String) -> String? = { path ->
                    runCatching {
                        appCtx.assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }
                    }.getOrNull()
                }
                val globalRoot = java.io.File(pf.globalFile().parentFile ?: workspaceRoot, "")
                val stamp = com.example.zhengdao.core.TimeFormats.fileStamp()
                // 先升级后首装：upgrade 见过旧版就换成新版，install 随后看到的是最新版（幂等跳过）。
                val up = runCatching {
                    com.example.zhengdao.baopu.SeedSkillUpgrade.upgrade(
                        readAsset = readAsset,
                        globalRoot = globalRoot,
                        projectRoot = workspaceRoot,
                        personaFiles = pf,
                        backupStamp = stamp,
                    )
                }.getOrElse { t ->
                    com.example.zhengdao.core.RunLog.log(
                        "种子技能升级窗口异常（不影响启动）：${t.javaClass.simpleName}",
                    )
                    null
                }
                val report = runCatching {
                    com.example.zhengdao.baopu.SeedSkills.install(
                        readAsset = readAsset,
                        globalRoot = globalRoot,
                        projectRoot = workspaceRoot,
                        personaFiles = pf,
                        backupStamp = stamp,
                    )
                }.getOrElse { t ->
                    com.example.zhengdao.core.RunLog.log(
                        "种子技能首装窗口异常（不影响启动）：${t.javaClass.simpleName}",
                    )
                    null
                }
                Pair(up, report)
            }
            val (up, report) = window
            val newer = up?.modified?.firstOrNull()
            when {
                newer != null ->
                    skillNote = BaopuNote(
                        appCtx.getString(R.string.seed_skill_new_version, newer.from, newer.to),
                        BaopuNoteLevel.Info,
                    )
                up?.upgraded?.isNotEmpty() == true ->
                    skillNote = BaopuNote(
                        appCtx.getString(R.string.seed_skill_upgraded_note, up.upgraded.size),
                        BaopuNoteLevel.Info,
                    )
                report?.installed?.isNotEmpty() == true ->
                    skillNote = BaopuNote(
                        appCtx.getString(R.string.skill_seed_installed_note, report?.installed?.size ?: 0),
                        BaopuNoteLevel.Info,
                    )
                report?.failed?.isNotEmpty() == true ->
                    skillNote = BaopuNote(
                        appCtx.getString(R.string.skill_seed_install_failed, report?.failed?.size ?: 0),
                        BaopuNoteLevel.Error,
                    )
            }
        }
    }

    // ── 第二百零五批 · 反思器（四源→≤3 候选卡→进化档案）＋技能列表页的读数 ──────
    //
    // 触发两条（派工单 §3）：①进抱朴时若今天没跑过（下面 init 里的 dueToday 门）；
    // ②用户说「复盘一下／最近有什么该改的」（send() 头上的话术判据）＋技能页
    // 「现在复盘一次」按钮（runReflectionNow，同一入口）。四源全空 ⇒ 只记一行
    // RunLog、不弹卡不打扰；确认前零写盘（ReflectionRunner 只有进化档案 append）。

    /** 反思器本轮产出的候选（≤3；技能页「复盘区」消费；采纳走 184 卡宿主）。 */
    var reflectionCards by mutableStateOf<List<ReflectionCandidate>>(emptyList())
        private set

    /** 复盘结果的一句话（有卡/无卡都说话——空源降级也要让用户知道跑过了）。 */
    var reflectionNote by mutableStateOf<BaopuNote?>(null)
        private set

    var reflectionBusy by mutableStateOf(false)
        private set

    /** 每日一次的 stamp（SP 与 introspection 同一份文件，键独立）。 */
    private var reflectionLastRunKey: String = "reflection_last_run_ms"

    /** 第二百零六批：对拍额度与去重的 SP 键（额度按日计数，去重键=changeKey→上次时刻）。 */
    private var evalQuotaDateKey: String = "eval_quota_date"
    private var evalQuotaCountKey: String = "eval_quota_count"

    private fun reflectionRunner(): ReflectionRunner {
        val pf = BaopuRuntime.personaFiles(appCtx)
        return ReflectionRunner(
            wsRoot = workspaceRoot,
            globalRoot = java.io.File(pf.globalFile().parentFile ?: workspaceRoot, ""),
            db = db,
        )
    }

    init {
        // 触发①：进抱朴时若今天没跑过（跑没跑过按日算；IO 上跑，绝不拦着进抱朴）。
        scope.launch {
            val last = notePrefs.getLong(reflectionLastRunKey, 0L)
            if (ReflectionTrigger.dueToday(last, clock.nowMillis())) {
                withContext(Dispatchers.IO) { reflectionRunInternal() }
            }
        }
        // 752：进抱朴刷一次修剪读数（有可撤销的修剪轮才摆读数卡；IO 上读，不拦进页）。
        refreshPruneReadout()
    }

    /** 触发②（话术/按钮共用）：IO 上跑一轮，出卡就摆到技能页，不出卡就一句话。 */
    fun runReflectionNow() {
        if (reflectionBusy) return
        reflectionBusy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { reflectionRunInternal() }
            } finally {
                reflectionBusy = false
            }
        }
    }

    private fun reflectionRunInternal() {
        val runner = reflectionRunner()
        val (scan, cards) = runner.scanAndPresent()
        if (cards.isNotEmpty()) {
            // 第四百批①：反思候选出卡前问学习（压着的类不摆卡；样本 <5 不生效）。
            // 只改"摆不摆"，不改写侧——档案的「待定」行照落（读不许改三态）；
            // 压下的留一行依据（铁律③）。全部压下 ⇒ 空手不清已有活卡（口径不变）。
            val kept = cards.filter { c ->
                val consult = LearnRead.cardAllowed("反思:${c.dedupKey}")
                if (!consult.allowed) {
                    RunLog.log("${LearnRead.LOG_PREFIX}反思卡压下｜反思:${c.dedupKey}｜${consult.evidence}")
                }
                consult.allowed
            }
            if (kept.isNotEmpty()) reflectionCards = kept
        }
        reflectionNote = BaopuNote(
            if (cards.isNotEmpty()) {
                appCtx.getString(R.string.reflection_note_cards, cards.size)
            } else {
                appCtx.getString(R.string.reflection_note_none)
            },
            BaopuNoteLevel.Info,
        )
        notePrefs.edit { putLong(reflectionLastRunKey, clock.nowMillis()) }
        // 第二百二十六批 G4：「本轮无候选」那一行只由 ReflectionRunner.present() 写
        // （scanAndPresent 内部已写）。这里再写一遍就是 222 验收里 `08:52:26 ×2` 的来源。
    }

    /** 用户对着候选卡做了决定：进化档案追加一行（否决 ⇒ 同键 30 天不再提）。 */
    fun decideReflection(candidate: ReflectionCandidate, decision: String) {
        reflectionCards = reflectionCards.filterNot { it.dedupKey == candidate.dedupKey }
        scope.launch {
            withContext(Dispatchers.IO) { reflectionRunner().decide(candidate, decision) }
        }
    }

    /** 技能页的一行卡宿主（184 的编辑/保全走它；本控制器不开第二个写口）。 */
    internal fun newSkillCardHost(): SkillCardHost =
        SkillCardHost(
            projectRoot = { workspaceRoot },
            globalRoot = {
                val pf = BaopuRuntime.personaFiles(appCtx)
                java.io.File(pf.globalFile().parentFile ?: workspaceRoot, "")
            },
            personaFiles = { BaopuRuntime.personaFiles(appCtx) },
        )

    /** 技能页读数（IO 上调）：先跑一轮**草稿自动治理**（追加件③，不弹卡、全部留痕），
     *  再列三组行＋进化档案里待定候选的条数；疑似重复对在行上标出来。 */
    internal fun loadSkillLibrary(): SkillLibraryState {
        val pf = BaopuRuntime.personaFiles(appCtx)
        val globalRoot = java.io.File(pf.globalFile().parentFile ?: workspaceRoot, "")
        val lastUse = runCatching {
            db.read { d ->
                d.rawQuery(
                    "SELECT name, MAX(at) FROM skill_event WHERE kind='use' GROUP BY name",
                    emptyArray(),
                ).use { c ->
                    val out = mutableMapOf<String, Long>()
                    while (c.moveToNext()) out[c.getString(0)] = c.getLong(1)
                    out
                }
            }
        }.getOrDefault(emptyMap())
        // 289④：命中率三数的数据面（被选用/成功/被检索到）＋ 289②成败序列——取数在 [loadSkillUsageData]。
        val usage = loadSkillUsageData()
        val governance = governDrafts(
            projectRoot = workspaceRoot,
            globalRoot = globalRoot,
            personaFiles = pf,
            lastUseMs = lastUse,
            nowMs = clock.nowMillis(),
            log = { com.example.zhengdao.core.RunLog.log(it) },
            // 第二百二十批：技能自治的影响提示（**无卡场景**：技能页治理是自动跑的，
            // 没有确认卡 ⇒ 按 §2.5 屏幕上一个字都不显示，只把摘要写进事后账，
            // 决策中心（208）读它。判据复用 205 的 Plan，这里一分钱不多花。
            onPreview = { plan, size ->
                if (plan.idleRetire.isNotEmpty() || plan.overflowRetire.isNotEmpty() ||
                    plan.promoteDue.isNotEmpty()
                ) {
                    val impact = com.example.zhengdao.baopu.ImpactGovernance.skillGovern(
                        plan = plan,
                        statsSize = size,
                        recentUsed = (size - plan.idleRetire.size).coerceAtLeast(0),
                    )
                    com.example.zhengdao.baopu.ImpactLine.text(impact)?.let { line ->
                        com.example.zhengdao.baopu.ImpactLedger.record("skill_govern", line, shown = false)
                    }
                }
            },
        )
        if (!governance.isEmpty) {
            com.example.zhengdao.core.RunLog.log(
                "草稿治理：转正 ${governance.promoted.size}（${governance.promoted.joinToString("、")}）、" +
                    "软退役 ${governance.retiredIdle.size + governance.retiredOverflow.size}、疑似重复 ${governance.duplicates.size} 对（只标不删）",
            )
        }
        val duplicateOf = buildMap<String, String> {
            for ((a, b) in governance.duplicates) {
                putIfAbsent(a, b)
                putIfAbsent(b, a)
            }
        }
        val rows = assembledLibraryRows(globalRoot, lastUse, usage, duplicateOf)
        // 289②③：归档/重验建议＋总量到线提醒（判据都在 SkillHygiene 纯层，这里只喂数）。
        val (suggestions, totalReminder) = hygieneReadouts(rows, lastUse, usage)
        val pending = ReflectionArchive.parse(reflectionRunner().archiveText())
            .count { it.decision == ReflectionArchive.DECISION_PENDING }
        return SkillLibraryState(
            rows = rows,
            pendingCount = pending,
            totalReminder = totalReminder,
            suggestions = suggestions,
        )
    }

    /** 289：技能页行装配（命中率三数挂上、草稿疑似重复标上）。从 [loadSkillLibrary] 拆出。 */
    private fun assembledLibraryRows(
        globalRoot: File,
        lastUse: Map<String, Long>,
        usage: SkillUsageData,
        duplicateOf: Map<String, String>,
    ): List<SkillLibraryRow> =
        skillLibraryRows(workspaceRoot, globalRoot, lastUse).map { row ->
            val hit = usage.hitFor(row.name)
            if (row.status == SkillLibraryStatus.DRAFT) {
                row.copy(duplicateOf = duplicateOf[row.name], hits = hit)
            } else {
                row.copy(hits = hit)
            }
        }

    /** 289②③：归档/重验建议＋总量到线提醒（草稿＋正式合计；退役的不占线）。 */
    private fun hygieneReadouts(
        rows: List<SkillLibraryRow>,
        lastUse: Map<String, Long>,
        usage: SkillUsageData,
    ): Pair<List<SkillHygiene.Suggestion>, String?> {
        val suggestions = SkillHygiene.hygieneSuggestions(
            (rows.filter { it.status != SkillLibraryStatus.RETIRED }.map { it.name } + lastUse.keys).distinct()
                .map { name -> SkillHygiene.UsageStat(name, lastUse[name], usage.oks[name].orEmpty()) },
            nowMs = clock.nowMillis(),
        )
        val totalReminder = SkillHygiene.totalReminder(
            rows.count { it.status != SkillLibraryStatus.RETIRED },
        )
        return suggestions to totalReminder
    }

    /**
     * 289④：命中率读数的数据面（**289 专用取数壳**，从 `loadSkillLibrary` 里拆出来）。
     *
     * - 被检索到＝`file_op` 读账里指向 `技能/<名>/SKILL.md` 的行（file_op 留 30 天，读数窗口随它）；
     * - 被选用＝`skill_event` kind=use 的次数；成功＝kind=effect 且 outcome=SUCCESS；
     * - 成败序列＝use 行的 ok（旧→新，喂过期判据的失败率窗口）。
     *
     * 任一条读失败按空表处理（读数缺失不冒充 0，行上不显示），与 lastUse 同一口径。
     */
    private class SkillUsageData(
        val useCounts: Map<String, Int>,
        val oks: Map<String, List<Boolean>>,
        val successCounts: Map<String, Int>,
        val readPaths: List<String>,
    ) {
        /** 一条技能的命中率三数（纯装配）。 */
        fun hitFor(name: String): SkillHygiene.HitRate = SkillHygiene.HitRate(
            retrieved = SkillHygiene.retrievedCountOf(name, readPaths),
            used = useCounts[name] ?: 0,
            succeeded = successCounts[name] ?: 0,
        )
    }

    private fun loadSkillUsageData(): SkillUsageData {
        val db = db
        val useCounts = runCatching {
            db.read { d ->
                d.rawQuery(
                    "SELECT name, COUNT(*) FROM skill_event WHERE kind='use' GROUP BY name",
                    emptyArray(),
                ).use { c ->
                    val out = mutableMapOf<String, Int>()
                    while (c.moveToNext()) out[c.getString(0)] = c.getInt(1)
                    out
                }
            }
        }.getOrDefault(emptyMap())
        val oks = runCatching {
            db.read { d ->
                d.rawQuery(
                    "SELECT name, ok FROM skill_event WHERE kind='use' ORDER BY id ASC",
                    emptyArray(),
                ).use { c ->
                    val out = mutableMapOf<String, MutableList<Boolean>>()
                    while (c.moveToNext()) out.getOrPut(c.getString(0)) { mutableListOf() }.add(c.getInt(1) != 0)
                    out
                }
            }
        }.getOrDefault(emptyMap<String, List<Boolean>>())
        val successCounts = runCatching {
            db.read { d ->
                d.rawQuery(
                    "SELECT name, COUNT(*) FROM skill_event WHERE kind='effect' AND outcome='SUCCESS' GROUP BY name",
                    emptyArray(),
                ).use { c ->
                    val out = mutableMapOf<String, Int>()
                    while (c.moveToNext()) out[c.getString(0)] = c.getInt(1)
                    out
                }
            }
        }.getOrDefault(emptyMap())
        val readPaths = runCatching {
            db.read { d ->
                d.rawQuery(
                    "SELECT DISTINCT path FROM file_op WHERE kind='read' AND path LIKE '%/SKILL.md'",
                    emptyArray(),
                ).use { c ->
                    val out = mutableListOf<String>()
                    while (c.moveToNext()) out.add(c.getString(0) ?: "")
                    out
                }
            }
        }.getOrDefault(emptyList())
        return SkillUsageData(useCounts, oks, successCounts, readPaths)
    }

    /**
     * 222 验收 G1：「跑一次对拍」的异步入口。
     *
     * 对拍会发**真网络请求**（`EvalHarness` 里 OkHttp `execute()`）——绝不能在 Compose `onClick`
     * 的主线程上跑，否则必抛 `NetworkOnMainThreadException`、两轮都失败、结论被兜成假 DEFER。
     * 这里用控制器自己的 scope（Main＋SupervisorJob＋[CoroutineCrashHandler]），内部切 IO；
     * 完成后回主线程把失败原因交给页面（成功给 null）。
     */
    fun runSkillEvaluateAsync(row: SkillLibraryRow, onDone: (String?) -> Unit) {
        scope.launch {
            val err = withContext(Dispatchers.IO) {
                runCatching { runSkillRowAction(row, SkillRowAction.EVALUATE) }
                    .getOrElse { "对拍失败：${it.javaClass.simpleName}: ${it.message}" }
            }
            onDone(err)
        }
    }

    /**
     * 第二百二十六批第 2 条：「回放」前的检查（**只读、不动作**）。
     *
     * 回放要真操作玄览里的那个页面：没有会话就给人话（不许静默失败）；
     * 有会话则把这条技能的参数表交给界面——空表直接跑，非空先要一句话。
     * 参数声明只读 [TeachSessionUiModel.paramsOf]；取不到参数时怎么反问、怎么停，
     * 仍由 200 批的 `TeachParams.plan` 判，本入口不另立一套。
     */
    fun prepareSkillReplay(
        row: SkillLibraryRow,
        onDone: (String?, List<com.example.zhengdao.baopu.TeachParam>) -> Unit,
    ) {
        scope.launch {
            if (BrowserTabManager.activeTab() == null) {
                onDone(appCtx.getString(R.string.skill_replay_no_session, row.name), emptyList())
                return@launch
            }
            val taught = withContext(Dispatchers.IO) {
                com.example.zhengdao.baopu.TeachReplayStore.load(workspaceRoot, row.name) != null
            }
            if (!taught) {
                onDone(appCtx.getString(R.string.skill_replay_not_taught, row.name), emptyList())
                return@launch
            }
            teachModel().paramsOf(row.name) { params -> onDone(null, params) }
        }
    }

    /**
     * 第二百二十六批第 2 条：真正开跑（内部切 IO；完成回主线程）。
     *
     * 每步取证、「失败停在第几步」由 196 的 `TeachExecutor` 给；提交类按钮的拒绝也在那一层
     * （`TeachSafety.CLICK_REFUSAL_TEXT`）——本入口不加重试、不改判据，只把结果交回界面。
     */
    fun runSkillReplayAsync(
        row: SkillLibraryRow,
        sentence: String,
        onDone: (com.example.zhengdao.baopu.TeachParamRun) -> Unit,
    ) {
        teachModel().replayWith(row.name, sentence, workspaceRoot) { run -> onDone(run) }
    }

    /** 回放用的会话模型（现拼：只取 tabId／两个根，不持有录制状态）。 */
    private fun teachModel(): com.example.zhengdao.baopu.TeachSessionUiModel {
        val pf = BaopuRuntime.personaFiles(appCtx)
        return com.example.zhengdao.baopu.TeachSessionUiModel(
            scope = scope,
            context = { appCtx },
            tabId = { BrowserTabManager.activeTab()?.id },
            projectRoot = { workspaceRoot },
            globalRoot = { java.io.File(pf.globalFile().parentFile ?: workspaceRoot, "") },
            personaFiles = { BaopuRuntime.personaFiles(appCtx) },
        )
    }

    /**
     * 技能页行内动作（转正/删除/恢复）——全部收口到既有口：
     * 转正＝`commitSkillDraft`（32 批唯一写口；写成了自动进决策中心留痕＝207）；
     * 删除＝`softDeleteSkill`（软删＋索引去行，不真删）；恢复＝`restoreArchived`（34 批 B）。
     *
     * @return null＝成了；非 null＝给用户看的失败原因（页顶一行）。
     */
    fun runSkillRowAction(row: SkillLibraryRow, action: SkillRowAction): String? {
        val pf = BaopuRuntime.personaFiles(appCtx)
        val globalRoot = java.io.File(pf.globalFile().parentFile ?: workspaceRoot, "")
        val stamp = com.example.zhengdao.core.TimeFormats.fileStamp()
        return when (action) {
            SkillRowAction.PROMOTE -> {
                val draftRow = row.toDraftRow()
                    ?: return "「${row.name}」不是草稿，没有「转正」这一步"
                // 第六百四十三批 · 生产调用点②：**回放脚本**的转正走「脚本 → 候选 → 568-A 灰度」
                // 那条链（够不够格看 ScriptEvoRules，能不能进灰度看 LowRiskEvo.gate）；
                // 纯文字技能的转正口径一个字节没改（还是下面这条）。
                if (row.scope == SkillScope.PROJECT &&
                    com.example.zhengdao.baopu.evolution.script.ScriptEvo.isScript(workspaceRoot, row.name)
                ) {
                    return com.example.zhengdao.baopu.evolution.script.ScriptEvo.promote(
                        workspaceRoot,
                        globalRoot,
                        pf,
                        row.name,
                        clock.nowMillis(),
                    ).message
                }
                when (
                    val r = commitSkillDraft(
                        row = draftRow,
                        newBody = promoteBody(draftRow.body),
                        stillDraft = false,
                        projectRoot = workspaceRoot,
                        globalRoot = globalRoot,
                        personaFiles = pf,
                        backupStamp = stamp,
                    )
                ) {
                    is SkillWriteResult.Written ->
                        if (r.indexUpdated) null else appCtx.getString(R.string.skill_draft_index_full, SkillRules.INDEX_CAP)
                    is SkillWriteResult.Rejected -> r.reason
                }
            }
            SkillRowAction.DELETE ->
                when (val r = softDeleteSkill(row, pf, stamp)) {
                    is SkillWriteResult.Written -> null
                    is SkillWriteResult.Rejected -> r.reason
                }
            SkillRowAction.RESTORE -> {
                val archived = archivedSkillRows(workspaceRoot, globalRoot)
                    .firstOrNull { it.name == row.name && it.scope == row.scope }
                    ?: return "归档件不在了（${row.name}）——刷新一下再看"
                when (val r = restoreArchived(archived, workspaceRoot, globalRoot, pf)) {
                    is ArchivedOutcome.Restored -> {
                        // 205 追加件③：退役的恢复也要留痕（决策中心记录可查：draft_retire_undo）
                        SkillAudit.record(
                            skillFile = archived.target,
                            scope = if (row.scope == SkillScope.GLOBAL) "global" else "project",
                            name = row.name,
                            action = SkillPromote.ACTION_DRAFT_RETIRE_UNDO,
                            reason = "退役恢复（${row.name}）",
                            beforeSha = "-",
                            indexUpdated = r.index == RestoredIndex.Added,
                            nowMs = clock.nowMillis(),
                        )
                        if (r.index == RestoredIndex.Added) null else "正文恢复了，但索引行没补上（上限？）——去技能索引看一眼"
                    }
                    is ArchivedOutcome.Occupied -> r.target
                    is ArchivedOutcome.IoFailed -> r.why
                    else -> null
                }
            }
            SkillRowAction.MERGE -> {
                // 一键合并（追加件③的「只标不删」配套）：保留本条，对方软退役（可从已退役组恢复）
                val peerName = row.duplicateOf ?: return "这条没有标过疑似重复"
                val peer = skillLibraryRows(workspaceRoot, globalRoot)
                    .firstOrNull { it.name == peerName && it.status == SkillLibraryStatus.DRAFT }
                    ?: return "疑似重复的那条（$peerName）已经不在草稿组了——刷新一下"
                val scenarios = indexScenarios(pf)
                val stat = SkillDraftGovernor.draftStats(workspaceRoot, globalRoot, emptyMap(), scenarios)
                    .firstOrNull { it.name == peerName }
                    ?: return "拿不到 $peerName 的草稿读数——刷新一下再看"
                when (retireDraft(stat, pf, stamp, "重复合并（保留 ${row.name}）", clock.nowMillis())) {
                    is SkillWriteResult.Written -> null
                    is SkillWriteResult.Rejected -> "合并失败：$peerName 没有退役成，两条都还在"
                }
            }
            SkillRowAction.EVALUATE -> {
                // 第二百零六批：「跑一次对拍」（不强制、不阻塞——同步取数，真跑在 IO 上单飞，
                // 结果以便签＋进化档案给出）。错误串走页顶一行；成功返回 null。
                val indexLine = SkillRules.parseIndexLines(pf.read(PersonaLayer.C_PROJECT), MemoryScope.PROJECT)
                    .firstOrNull { it.name == row.name }?.scenario
                    ?: SkillRules.parseIndexLines(pf.read(PersonaLayer.B_GLOBAL), MemoryScope.GLOBAL)
                        .firstOrNull { it.name == row.name }?.scenario
                    ?: return "「${row.name}」不在索引里，没有可复现的任务原话——先把它记进索引"
                val body = runCatching { row.file.readText(Charsets.UTF_8) }.getOrNull()
                    ?: return "读不到「${row.name}」的正文"
                val oldBody = com.example.zhengdao.baopu.SkillStore.backupsOf(row.file)
                    .firstOrNull()?.let { runCatching { it.readText(Charsets.UTF_8) }.getOrNull() } ?: ""
                evaluateSkillNow(
                    skillName = row.name,
                    userText = indexLine,
                    skillBodyOld = oldBody,
                    skillBodyNew = body,
                )
                null
            }
        }
    }

    /**
     * 第二百零六批 · 对拍一次（编排）：fixture 现造 → runOnce（双跑/UNRUN/去重/额度）→
     * 进化档案 append（结论未变不重复写）→ 便签一句话。调用方在 IO 协程里调。
     */
    private fun evaluateSkillNow(
        skillName: String,
        userText: String,
        skillBodyOld: String,
        skillBodyNew: String,
    ) {
        val pf = BaopuRuntime.personaFiles(appCtx)
        val globalRoot = java.io.File(pf.globalFile().parentFile ?: workspaceRoot, "")
        val provider = RuntimeEval.providerOf(appCtx)
        val modelSummary = "${provider.id}/${provider.model}@t=${com.example.zhengdao.baopu.eval.EvalDeterminism.EVAL_TEMPERATURE}"
        val runner = com.example.zhengdao.baopu.EvalRunner(workspaceRoot, globalRoot)
        val fixture = runner.fixtureOf(skillName, userText, skillBodyOld, skillBodyNew, modelSummary)
        val key = com.example.zhengdao.baopu.EvalGate.changeKey(fixture)
        val today = java.time.LocalDate.now().toString()
        val runsToday = if (notePrefs.getString(evalQuotaDateKey, "") == today) notePrefs.getInt(evalQuotaCountKey, 0) else 0
        val outcome = runner.runOnce(fixture, provider, notePrefs.getLong(key, 0L), runsToday)
        notePrefs.edit {
            putLong(key, clock.nowMillis())
            putString(evalQuotaDateKey, today)
            putInt(evalQuotaCountKey, runsToday + 1)
        }
        val archive = com.example.zhengdao.baopu.ReflectionRunner.archiveFile(workspaceRoot)
        val archiveText = if (archive.isFile) runCatching { archive.readText(Charsets.UTF_8) }.getOrNull() else null
        val noteLine = when (outcome) {
            is com.example.zhengdao.baopu.EvalOutcome.Ran -> {
                val c = outcome.compare
                val readout = "旧ok=${c.old.ok}/新ok=${c.new.ok}｜步数${c.old.steps}→${c.new.steps}"
                if (com.example.zhengdao.baopu.EvalGate.archiveNeedsAppend(archiveText, fixture.id, skillName, c.verdict.name)) {
                    appendEvalArchive(
                        com.example.zhengdao.baopu.EvalGate.archiveLineOf(
                            fixture.id, skillName, c.verdict.name, c.reason, readout, java.time.LocalDate.now(),
                        ),
                    )
                }
                com.example.zhengdao.core.RunLog.log("对拍：\n${outcome.table}")
                // 第二百零八批 §1 `eval_verdict`：对拍结论进决策中心（只留档、不回滚；
                // 证据 id＝fixture＋技能，判错的样本才由 §2.7 的「判错了」生成）
                com.example.zhengdao.baopu.DecisionLedger.record(
                    com.example.zhengdao.baopu.DecisionDraft(
                        kind = com.example.zhengdao.baopu.DecisionKind.EVAL_VERDICT,
                        actor = com.example.zhengdao.baopu.DecisionActor.AUTO,
                        reason = "对拍结论：${c.verdict.name}——${c.reason}",
                        evidence = "eval:${fixture.id}/$skillName",
                        before = "无结论",
                        after = c.verdict.name,
                        atMs = clock.nowMillis(),
                        sessionId = sessionId ?: -1L,
                    ),
                )
                appCtx.getString(R.string.eval_note_done, skillName, c.verdict.name, c.reason)
            }
            is com.example.zhengdao.baopu.EvalOutcome.NotRun -> {
                appendEvalArchive(
                    com.example.zhengdao.baopu.EvalGate.unrunArchiveLine(
                        fixture.id, skillName, outcome.reason, java.time.LocalDate.now(),
                    ),
                )
                com.example.zhengdao.baopu.DecisionLedger.record(
                    com.example.zhengdao.baopu.DecisionDraft(
                        kind = com.example.zhengdao.baopu.DecisionKind.EVAL_VERDICT,
                        actor = com.example.zhengdao.baopu.DecisionActor.AUTO,
                        reason = "对拍没跑：${outcome.reason}",
                        evidence = "eval:${fixture.id}/$skillName",
                        before = "无结论",
                        after = "UNRUN",
                        atMs = clock.nowMillis(),
                        sessionId = sessionId ?: -1L,
                    ),
                )
                appCtx.getString(R.string.eval_note_unrun, outcome.line)
            }
            is com.example.zhengdao.baopu.EvalOutcome.Invalid -> outcome.reason
        }
        reflectionNote = BaopuNote(noteLine, BaopuNoteLevel.Info)
    }

    /** 进化档案 append（与 205 反思器同一落点同一协议：首建写表头，末尾追加，历史行不改）。 */
    private fun appendEvalArchive(line: String) {
        val file = com.example.zhengdao.baopu.ReflectionRunner.archiveFile(workspaceRoot)
        runCatching {
            file.parentFile?.mkdirs()
            val header = if (file.isFile) "" else com.example.zhengdao.baopu.ReflectionArchive.header() + "\n"
            file.appendText(header + line + "\n", Charsets.UTF_8)
        }.onFailure {
            com.example.zhengdao.core.RunLog.log("对拍：进化档案追加失败（${it.javaClass.simpleName}：${it.message}）")
        }
    }

    /** 1478：本周求证面板（950 真反馈闭环的当前周轮次；读盘慢，调用方须在 IO 线程调）。 */
    fun weeklyProbePanel(): com.example.zhengdao.baopu.userprofile.WeeklyProbePanel? =
        com.example.zhengdao.baopu.userprofile.SimulatedUserWiring.weeklyProbePanel(clock.nowMillis())

    /** 1478：周求证 +/− 回答真落盘（读改账慢，调用方须在 IO 线程调）。 */
    fun answerWeeklyProbe(predictionId: String, plus: Boolean): Boolean =
        com.example.zhengdao.baopu.userprofile.SimulatedUserWiring.answerWeeklyProbe(
            predictionId, plus, clock.nowMillis(),
        )

    /** 每周一次批量（入口＝技能页「每周对拍」）：最近 7 天改过的技能逐个对拍。 */
    fun runWeeklyEval() {
        if (reflectionBusy) return
        reflectionBusy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val pf = BaopuRuntime.personaFiles(appCtx)
                    val globalRoot = java.io.File(pf.globalFile().parentFile ?: workspaceRoot, "")
                    val weekAgo = clock.nowMillis() - 7L * 24 * 60 * 60 * 1000
                    val recent = mutableListOf<Pair<String, SkillScope>>()
                    for ((scope, dir) in listOf(
                        SkillScope.PROJECT to SkillRules.projectSkillDir(workspaceRoot),
                        SkillScope.GLOBAL to SkillRules.globalSkillDir(globalRoot),
                    )) {
                        val ledger = com.example.zhengdao.baopu.SkillAudit.fileIn(dir)
                        if (!ledger.isFile) continue
                        runCatching { ledger.readText(Charsets.UTF_8) }.getOrNull()?.lines()?.forEach { raw ->
                            val o = runCatching { org.json.JSONObject(raw) }.getOrNull() ?: return@forEach
                            if (o.optLong("ts", 0L) >= weekAgo && o.optString("action") in setOf("write", "update")) {
                                val pair = o.optString("name") to scope
                                if (recent.none { it.first == pair.first }) recent += pair
                            }
                        }
                    }
                    if (recent.isEmpty()) {
                        reflectionNote = BaopuNote(appCtx.getString(R.string.eval_week_none), BaopuNoteLevel.Info)
                        return@withContext
                    }
                    recent.take(com.example.zhengdao.baopu.EvalGate.DAILY_QUOTA).forEach { (name, scope) ->
                        val dir = if (scope == SkillScope.GLOBAL) SkillRules.globalSkillDir(globalRoot) else SkillRules.projectSkillDir(workspaceRoot)
                        val bodyFile = java.io.File(java.io.File(dir, name), SkillRules.SKILL_FILE)
                        val body = runCatching { bodyFile.readText(Charsets.UTF_8) }.getOrNull() ?: return@forEach
                        val oldBody = com.example.zhengdao.baopu.SkillStore.backupsOf(bodyFile)
                            .firstOrNull()?.let { runCatching { it.readText(Charsets.UTF_8) }.getOrNull() } ?: ""
                        val indexLine = SkillRules.parseIndexLines(pf.read(PersonaLayer.C_PROJECT), MemoryScope.PROJECT)
                            .firstOrNull { it.name == name }?.scenario
                            ?: SkillRules.parseIndexLines(pf.read(PersonaLayer.B_GLOBAL), MemoryScope.GLOBAL)
                                .firstOrNull { it.name == name }?.scenario
                            ?: return@forEach
                        evaluateSkillNow(name, indexLine, oldBody, body)
                    }
                    reflectionNote = BaopuNote(appCtx.getString(R.string.eval_week_done, recent.size), BaopuNoteLevel.Info)
                }
            } finally {
                reflectionBusy = false
            }
        }
    }

    /**
     * 第五十批：模型提案**落盘后**的自检（单飞）。
     *
     * 三个刻意的设计：
     * 1. `runEval` 里**现读**人设与通道，不缓存任何东西——落盘后调用时读到的就是新版
     *    （用 `BaopuPreset.personaText` 单独跑＝测旧人设，派工单 §0 的硬约束）；
     * 2. **只挂「模型提案被采纳」这一条路**（人设 B/C 采纳、技能卡采纳），设置页手写
     *    （`BaopuSettingsScreen` / `BaopuSkillCard`）是用户自己的编辑，不挂；
     * 3. 不阻塞：自检在 IO 上跑，用户照旧继续聊；第二个并发调用直接 Busy，不互相回滚。
     */
    private val proposalSelfCheck: ProposalSelfCheck by lazy {
        ProposalSelfCheck(
            runEval = {
                val provider = RuntimeEval.providerOf(appCtx)
                val why = RuntimeEval.unusableReason(provider)
                if (why != null) {
                    EvalAttempt.Skip(why)
                } else {
                    val run = RuntimeEval.runFor(
                        appCtx,
                        com.example.zhengdao.baopu.BaopuRuntime.personaFiles(appCtx),
                        com.example.zhengdao.baopu.BaopuWorkspace.hostDir(appCtx),
                        provider,
                    )
                    if (run == null) {
                        EvalAttempt.Skip("用例读不到（APK 里没有 eval/cases.json）")
                    } else {
                        EvalAttempt.Ran(run)
                    }
                }
            },
        )
    }

    /**
     * 排一次自检：先照快照与允许集合算红线，再在 IO 上跑（结果回写 [skillNote]）。
     *
     * [targets] 必须**落盘前**建好（`TargetSnapshot.of` 记当时的 sha256 与"文件在不在"）。
     */
    private fun scheduleSelfCheck(scene: String, targets: List<TargetSnapshot>) {
        if (targets.isEmpty()) return
        val workspace = com.example.zhengdao.baopu.BaopuWorkspace.hostDir(appCtx)
        val pf = com.example.zhengdao.baopu.BaopuRuntime.personaFiles(appCtx)
        val globalRoot = java.io.File(pf.globalFile().parentFile ?: workspace, "")
        val redline = targets.flatMap { t ->
            ProposalRedline.violationsOf(
                target = t.file,
                workspace = workspace,
                allowedFiles = listOf(pf.globalFile(), pf.projectFile()),
                allowedDirs = listOf(
                    SkillRules.projectSkillDir(workspace),
                    SkillRules.globalSkillDir(globalRoot),
                ),
            )
        }
        // 派工单 84 批 v1 适配项：main 上 skillNote 已是 BaopuNote（便签系统）而非 String
        skillNote = BaopuNote("自检中…", BaopuNoteLevel.Info)
        scope.launch {
            val out = withContext(Dispatchers.IO) {
                proposalSelfCheck.execute(scene, targets, redline)
            }
            // Busy 不覆盖屏上已有的「自检中…」（另一个自检还在跑）
            if (out != SelfCheckOutcome.Busy) {
                skillNote = BaopuNote(SelfCheckText.of(out).orEmpty(), selfCheckLevel(out))
            }
        }
    }

    /** 自检结果 → 便签级别（派工单 84 批 v1 适配项：等级与 SelfCheckText 口径同源）。 */
    private fun selfCheckLevel(o: SelfCheckOutcome): BaopuNoteLevel = when (o) {
        is SelfCheckOutcome.Passed -> BaopuNoteLevel.Info
        is SelfCheckOutcome.NotRun -> BaopuNoteLevel.Info
        else -> BaopuNoteLevel.Error
    }

    /**
     * 第一百六十八批：ProdEval 调用点（派工单 §2：会话收尾触发、节流、不阻塞）。
     *
     * 四个刻意的设计：
     * 1. **闸门第一道**：开关关着 ⇒ 除了读一次 prefs 什么都不做（不查网络、不排协程、
     *    不读用例）——「零动作」而不是「很快返回」；
     * 2. **节流 24h**：同一台设备最多一天一轮（[ProdEvalSchedule.shouldRun] 纯判定，
     *    JVM 直测）；烧的是用户的额度，收尾事件比它勤得多；
     * 3. **单飞**：上一轮还在 IO 上跑就不排第二次（[ProdEvalSchedule.tryAcquire]）；
     * 4. **不阻塞**：整轮在 Dispatchers.IO 上跑，任何失败只变 [ProdEvalOutcome.NotRun]
     *    （[ProdEval.execute] 自己兜底），聊天路径一行都不等它。
     *
     * 只有一个调用点：这里（会话收尾）。引擎（RunEngine）不接线——两处触发就会出现
     * 「同一天烧两轮额度」，`ProdEvalTest` 的源码门禁盯着这件事。
     */
    private fun scheduleProdEvalOnSettle() {
        runCatching {
            val ctx = appCtx
            if (!ProdEvalGate.enabledNow(ctx)) return
            if (!ProdEvalSchedule.tryAcquire()) return
            val due = ProdEvalSchedule.shouldRun(
                enabled = true,
                networkAvailable = networkAvailable(ctx),
                lastRanAt = ProdEvalSchedule.lastRanAt(ctx),
                now = clock.nowMillis(),
            )
            if (!due) {
                ProdEvalSchedule.release()
                return
            }
            scope.launch {
                val out = runCatching {
                    withContext(Dispatchers.IO) {
                        ProdEval.of(
                            ctx,
                            com.example.zhengdao.baopu.BaopuRuntime.personaFiles(ctx),
                            com.example.zhengdao.baopu.BaopuWorkspace.hostDir(ctx),
                        ).execute("会话收尾")
                    }
                }.getOrNull()
                // 只有真跑成了才记节流账（NotRun 不记：没 key 记一笔会堵掉之后 24h）。
                if (out is ProdEvalOutcome.Recorded) {
                    ProdEvalSchedule.markRan(ctx, clock.nowMillis())
                }
                ProdEvalSchedule.release()
            }
        }.onFailure {
            // 只记录不阻塞（65/89 口径）：排程自己崩了也不许把会话收尾带下去。
            ProdEvalSchedule.release()
            com.example.zhengdao.core.RunLog.log(
                "[prod-eval] 排程异常（不阻塞对话）：${it.javaClass.simpleName}: ${it.message}",
            )
        }
    }

    /**
     * 第三百零四批：评测自动触发的调用点（[com.example.zhengdao.baopu.agent.EngineEvent.Settled]）。
     *
     * 与 [scheduleProdEvalOnSettle] 的分工：那边是**网络**评测（烧额度，用户拨了开关才跑）；
     * 这边是**离线**机械评测（零额度，事件驱动，限频在引擎里）。取数与判定全在
     * `EvalTriggerWiring`／`EvalTriggerEngine`，这里只递 Context／库／会话号——
     * 唯一的生产调用点（源级门禁 `EvalTriggerSourceGateTest` 盯着，删了就红）。
     */
    private fun evalTriggerOnSettle() {
        val sid = sessionId ?: return
        com.example.zhengdao.baopu.evolution.trigger.EvalTriggerWiring.onRunSettled(appCtx, db, sid, scope)
    }

    /**
     * 第四百二十八批：进化闭环接线 + 接管心跳扫（合并一行，避免 onEngineEvent 触发 LongMethod）。
     *
     * 与 [evalTriggerOnSettle] 的分工：那边是 304 的离线评测触发（零额度、限频）；
     * 这边是 376/380 的进化闭环（判据进化）＋ 366 的接管心跳扫（STALLED/EXHAUSTED → 接管五步）。
     * 崩了只记一行日志不阻塞对话（65/89 口径：记账不许挡住用户的事）。
     */
    private fun wireBOnSettle() {
        runCatching {
            com.example.zhengdao.baopu.evolution.EvolutionWiring.onRunSettled(clock.nowMillis())
            com.example.zhengdao.baopu.agent.TakeoverWiring.sweepStalled(clock.nowMillis())
            // 第五百一十一批：后台维护的机会式触发（负载那一截）——收工是"又干完一批活"的唯一
            // 权威信号；巡按是重活，所以放到 IO 上跑（判据不满足时它只读两本小账就返回）。
            // 第七百一十四批：补传刚收尾那轮的会话号（可空）——六体读数用它定位本轮用户
            // 消息与计划快照；只在 IO 协程里读，主线程与对话路径一个字节不碰。
            scope.launch(Dispatchers.IO) {
                com.example.zhengdao.baopu.inspect.TriggerWiring.onRunSettled(appCtx, sessionId = sessionId)
            }
        }.onFailure {
            com.example.zhengdao.core.RunLog.log(
                "[wire-b] 收工触发异常（不阻塞对话）：${it.javaClass.simpleName}: ${it.message}",
            )
        }
    }

    /**
     * 网络通不通（节流判据之一）。
     *
     * 与 [com.example.zhengdao.ui.EnvHealth] 的体检同款取法，但只做轻量判断：
     * 拿不到能力／无活跃网络 ⇒ 按不通处理（不赌，也不做 TCP 探测——那是体检的活）。
     */
    private fun networkAvailable(ctx: android.content.Context): Boolean = try {
        val cm = ctx.getSystemService(android.content.Context.CONNECTIVITY_SERVICE)
            as? android.net.ConnectivityManager
            ?: return false
        val net = cm.activeNetwork ?: return false
        cm.getNetworkCapabilities(net)
            ?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    } catch (t: Throwable) {
        false
    }

    /** 第八十四批 v2：技能正文自检器（本地判据 + 失败回滚，不调模型）。 */
    private val skillBodyGuard: SkillBodyGuard by lazy { SkillBodyGuard() }

    /** 当前会话（null = 还没有；首次发送时建）。 */
    var sessionId by mutableStateOf(BaopuRuntime.latestSessionId(db))
        private set

    /** 会话里落库的 interrupted_step（-1 = 未中断）。 */
    var interruptedStep by mutableIntStateOf(-1)
        private set

    /** 消息列表（从 db 读——先落库再渲染，UI 永远不比库新）。 */
    var messages by mutableStateOf(listOf<BaopuUiMessage>())
        private set

    /** 记忆候选（status=CANDIDATE 的条目；确认/不记都在这里操作）。 */
    var memoryCandidates by mutableStateOf(listOf<com.example.zhengdao.baopu.MemoryEntry>())
        private set

    /**
     * 记忆注入预算的只读预览（第九十一批 R3）。
     *
     * **不驱动实际注入**：RunEngine 的注入仍走原来的 `MemoryRules.trimToBudget`；
     * 这里只把「按分数/新鲜度/相关性排序后，条数/字符预算装得下几条」算出来，
     * 供后续批次与报告取读数（本批 UI 不渲染它，视觉零变化）。
     */
    internal var memoryInjectionPreview by mutableStateOf(MemoryInjectionBudget.Plan.EMPTY)
        private set

    // ── 第七百五十二批：记忆修剪（夜间淘汰与退役的读数＋一键撤销）────────────

    /**
     * 最近一轮修剪的读数（状态文件投影；null ＝ 没跑过/已撤销——读数卡不渲染）。
     * 界面零加工：总账一句（合并 N / 退役 M / 跳过 K）＋跳过明细原样带出。
     */
    var pruneReadout by mutableStateOf<com.example.zhengdao.baopu.memoryprune.PruneReadout?>(null)
        private set

    /** 撤销结果的一句话（点过「撤销本次修剪」才有；复用既有单行回显口径）。 */
    var pruneNote by mutableStateOf<String?>(null)
        private set

    /** 撤销进行中（防连点——回滚是整轮原像写回，不重入）。 */
    private var pruneUndoing = false

    /** 本会话把读数卡收起（只藏卡，不动任何数据；下次修剪轮出现自然回来）。 */
    private var pruneCardDismissed = false

    /** 读数卡要不要摆出来（有可撤销的一轮且本会话没收起）。 */
    internal val pruneCardVisible: Boolean
        get() = pruneReadout != null && !pruneCardDismissed

    /** 读状态文件刷读数（IO 上读，主线程写状态——441 同款纪律）。 */
    fun refreshPruneReadout() {
        scope.launch {
            val state = withContext(Dispatchers.IO) {
                runCatching {
                    com.example.zhengdao.baopu.memoryprune.PruneDayGate.lastState(
                        BaopuRuntime.workspaceRoot(appCtx),
                    )
                }.getOrNull()
            }
            pruneReadout = com.example.zhengdao.baopu.memoryprune.pruneReadoutOf(state)
        }
    }

    /** 撤销最近一轮修剪（判据④一键回滚；IO 上跑，结果一句话回显）。 */
    fun undoPrune() {
        if (pruneUndoing) return
        pruneUndoing = true
        scope.launch {
            val msg = withContext(Dispatchers.IO) {
                com.example.zhengdao.baopu.memoryprune.undoLatestPrune(appCtx, clock.nowMillis())
            }
            pruneUndoing = false
            pruneNote = msg
            refreshPruneReadout()
        }
    }

    /** 「知道了」：本会话收起读数卡（只藏卡；数据与账零改动）。 */
    fun dismissPruneCard() {
        pruneCardDismissed = true
        pruneReadout = null
    }

    /**
     * C 段提炼出的候选记忆（[com.example.zhengdao.baopu.MemoryStatus.PENDING]、**未落盘**）。
     *
     * 为什么单独一份而不是并进 [memoryCandidates]：那边是库里已存在的 CANDIDATE
     * （刀 0b 的老机制），这边是本刀新产的、**还没资格落盘**的候选（派工单 C 段：
     * 确认前一律 PENDING）。两条通道的确认动作也不同（老通道 update、新通道 write）。
     */
    var pendingMemories by mutableStateOf(listOf<com.example.zhengdao.baopu.MemoryEntry>())
        private set

    /** C 段自省便签（**恰好一条**；本轮结束时刷新，新会话清空）。 */
    var introspectionNote by mutableStateOf<String?>(null)
        private set

    /**
     * 第九十九批：进化建议（PENDING 候选＋判定快照；每轮收尾判定后刷新）。
     *
     * 这是 §2 要的「controller 可观察状态」接缝：judge 结果**只影响展示**，
     * 没有任何自动执行路径读它。UI 批未到之前它就先在这儿等着（判据钉它非空链路）。
     */
    var evolutionSuggestions by mutableStateOf(listOf<EvolutionSuggestion>())
        private set

    // ── 第一百零四批：决策卡家族＋全局单卡槽（设计稿 v1.4 §2/§2.3）────────────
    //
    // 四类事（授权 97 / 效果 100 / 提案 96 / 建议 99）共用一张卡；对话流里
    // **任何时刻只展示一张**，按优先级占槽，其余排队（判据在 DecisionCardRules，
    // JVM 直测）。本类只回答两件事：这一刻有哪些待办、当前这一件的规格是什么。

    /**
     * 第一百批的效果卡从「单张」改成「队列」：recheck 可能一次返回多张，
     * 旧代码 `if (postAdoptionNotice == null)` 会把多出来的**直接丢掉**——
     * 而账本已经记了 SUGGESTED，丢掉＝再也不回来（只弹一次被浪费在排队上）。
     * 现在进队列，按槽位优先级逐张出示。
     */
    var postAdoptionQueue by mutableStateOf(listOf<com.example.zhengdao.baopu.PostAdoptionNotice>())
        private set

    /** 槽里当前展示的那一件（null = 空槽；判据见 [decisionSlotCurrent]）。 */
    private var decisionCurrent by mutableStateOf<DecisionItem?>(null)

    /**
     * 这一刻的全部待办（授权/效果/提案/建议四类；普通 `ask_user` 提问**不进**决策槽——
     * 那是对话不是决策，仍走原选项卡 [pendingChoice]）。
     *
     * 投影本身是纯函数（[decisionPendingItems]），这里只负责把可观察状态摊平。
     */
    val decisionPending: List<DecisionItem>
        get() = decisionPendingItems(
            choiceKind = pendingChoice?.kind,
            choiceSubject = pendingChoice?.subject.orEmpty(),
            effectIds = postAdoptionQueue.map { it.eventId },
            suggestionIds = evolutionSuggestions.map { it.candidateId },
        )

    /** 当前该展示哪一件（不抢占：处理/消失才换，见 [decisionSlotCurrent]）。 */
    val decisionSlot: DecisionItem?
        get() = decisionSlotCurrent(decisionCurrent, decisionPending)

    /**
     * 槽位展示登记（屏幕层在 [androidx.compose.runtime.SideEffect] 里调）。
     *
     * 为什么需要它：不抢占（§2.3 第 2 条）靠「当前展示的那一件被钉住」实现——
     * 每次重组都重算「优先级最高的一件」的话，后来的高优先级卡会把用户正在看的卡
     * 抢走。登记是幂等的（同值不写），item 为 null＝空槽。
     */
    fun noteDecisionShown(item: DecisionItem?) {
        if (decisionCurrent != item) decisionCurrent = item
    }

    /** 排队数（「还有 N 条在排队」那一行）。 */
    val decisionQueueCount: Int
        get() = decisionQueueCount(decisionCurrent, decisionPending)

    /** 顶栏盾牌徽标（前三页签待处理总数；记录页不计）。0 = 不显示。 */
    val decisionBadge: Int
        get() {
            val auth = if (pendingChoice?.kind == AskKind.GROUP_AUTHORIZATION) 1 else 0
            val proposal = if (pendingChoice?.kind == AskKind.PERSONA_PROPOSAL) 1 else 0
            return decisionBadgeCount(auth, postAdoptionQueue.size + evolutionSuggestions.size, proposal)
        }

    // ── 决策卡规格（接线层填文案；判据在 DecisionCardRules，JVM 直测） ──────────

    /** 当前槽位那一件的卡片规格（null = 空槽，不渲染卡）。 */
    fun decisionCardSpec(): DecisionCardSpec? {
        val slot = decisionSlot ?: return null
        return when (slot.kind) {
            DecisionVariant.AUTHORIZATION -> pendingChoice
                ?.takeIf { it.kind == AskKind.GROUP_AUTHORIZATION }
                ?.let { authorizationSpec(it) }

            DecisionVariant.PERSONA -> pendingChoice
                ?.takeIf { it.kind == AskKind.PERSONA_PROPOSAL }
                ?.let { personaSpec(it) }

            DecisionVariant.POST_ADOPTION -> postAdoptionQueue
                .firstOrNull { "effect:${it.eventId}" == slot.id }
                ?.let { effectSpec(it) }

            DecisionVariant.SUGGESTION -> evolutionSuggestions
                .firstOrNull { "suggestion:${it.candidateId}" == slot.id }
                ?.let { suggestionSpec(it) }
        }
    }

    // 四变体规格的构建在 `DecisionCardSpecs.kt`（纯映射＋文案解析器注入，JVM 直测）；
    // 这里只包一层「生产解析器」——appCtx.getString 就是那唯一的 Android 依赖。
    private val decisionStr = DecisionStrRes { id, args -> appCtx.getString(id, *args) }

    private fun authorizationSpec(req: AskUserRequest): DecisionCardSpec =
        DecisionSpecs.authorization(req, decisionStr)

    private fun personaSpec(req: AskUserRequest): DecisionCardSpec =
        DecisionSpecs.persona(req, decisionStr)

    private fun suggestionSpec(s: EvolutionSuggestion): DecisionCardSpec =
        DecisionSpecs.suggestion(s, decisionStr)

    private fun effectSpec(n: com.example.zhengdao.baopu.PostAdoptionNotice): DecisionCardSpec =
        DecisionSpecs.effect(n, decisionStr)

    /** 676 回响卡（只有一枚收尾钮：看过就收——信号不是任务，没有采纳/拒绝那一路）。 */
    private fun subconsciousSpec(s: com.example.zhengdao.baopu.subconscious.SubconsciousSignal): DecisionCardSpec =
        com.example.zhengdao.ui.baopu.SubconsciousCardSpecs.spec(s, decisionStr)
    private fun replaySpec(row: com.example.zhengdao.baopu.subconscious.ReplayRow): DecisionCardSpec =
        DecisionSpecs.replay(row, decisionStr)
    /** 重放卡的规格（键不存在 ⇒ null）。抽出来是为了不把 [decisionCardSpecFor] 顶过复杂度墙。 */
    /** 这三类键都来自行槽（回响/灵感/重放）：判定与分派各一处，免得 [decisionCardSpecFor] 越墙。 */
    private fun isSignalRowKey(key: String): Boolean =
        key.startsWith("sub:") || key.startsWith("inspiration:") || key.startsWith("replay") ||
            key.startsWith("habit:") || key.startsWith("insula:")

    /** 行槽类信号卡的规格（按前缀分派；键不存在 ⇒ null）。 */
    private fun signalRowSpecForKey(key: String): DecisionCardSpec? = when {
        key.startsWith("sub:") -> subconsciousSpecForKey(key)
        key.startsWith("inspiration:") -> inspirationSpecForKey(key)
        key.startsWith("habit:") -> habitSpecForKey(key)
        key.startsWith("insula:") -> insulaSpecForKey(key)
        else -> replaySpecForKey(key)
    }

    private fun replaySpecForKey(key: String): DecisionCardSpec? =
        com.example.zhengdao.baopu.subconscious.ReplayRowStore
            .latest()
            .firstOrNull { it.id == key }
            ?.let { replaySpec(it) }

    // ── 534/677 灵感闪回（装配层；判据本体在 subconscious 纯层） ────────────────

    /**
     * 打开「建议」页签时算一轮灵感唤醒（**机会式**：用户打开页签才算，零后台调度——
     * 不是第二个执行器；676 的 SubconsciousRunner 合入后由它低频调同一判据并回归）。
     *
     * 浮不浮全归纯层判据（三重命中缺一不浮、≤1 条/天、忽略 24h 不再浮）；
     * 本方法只装配：读 L0 候选＋读会话近期上下文＋读本账 ⇒ 喂给纯层 ⇒ publish＋落账。
     * 开关关掉 ⇒ 连算都不算（判据「可关」；记录灵感不受它管）。
     */
    fun refreshInspirationRows() {
        if (!com.example.zhengdao.baopu.subconscious.InspirationSwitch.get(appCtx)) return
        scope.launch(Dispatchers.IO) {
            runCatching {
                val ws = workspaceRoot
                // 「灵感」来源＝本单注册进执行器约定的唯一新增面（676 合入后整缝交接）。
                val source = com.example.zhengdao.baopu.subconscious.InspirationSource(inspirationStore())
                val signals = inspirationContextSignals()
                val round = com.example.zhengdao.baopu.subconscious.runInspirationRecall(
                    candidates = source.inspirationCandidates(),
                    signals = signals,
                    // 676 未合入 ⇒ 生产暂走「模型不可用」形：判据层退回关键词规则版
                    //（统一口径⑥的既定退路）。模型判的选择器等 676 执行器合入后接上并回归。
                    selector = { _, _ -> com.example.zhengdao.baopu.subconscious.InspirationSelection.Unavailable },
                    ledgerEvents = com.example.zhengdao.baopu.subconscious.InspirationLedger
                        .read(inspirationLedgerFile()),
                )
                com.example.zhengdao.baopu.subconscious.InspirationRowStore.publish(round.rows)
                // 浮 N 条 ⇒ 本账 N 行（行数与该次建议一致；起居注同形 ACTION，635 房型）。
                round.rows.forEach { row ->
                    com.example.zhengdao.baopu.subconscious.InspirationLedger.append(
                        inspirationLedgerFile(),
                        com.example.zhengdao.baopu.subconscious.InspirationLedger.floatedEvent(
                            row.atMs, row.l0Id, row.title, row.subtitle,
                        ),
                    )
                }
                val broken = source.brokenCount()
                if (broken > 0) RunLog.log("灵感 L0：$broken 个坏文件跳过（不静默）")
                RunLog.log("灵感唤醒：${round.note}")
            }.onFailure { RunLog.log("灵感唤醒没跑成：${it.javaClass.simpleName}") }
        }
    }

    /** 记一条灵感（用户手记；一句话直写 L0——判据①）。IO 上落盘，结果回调回主线程。 */
    fun recordInspiration(text: String, tags: List<String>, onResult: (String?) -> Unit) {
        scope.launch(Dispatchers.IO) {
            val result = inspirationStore().record(clock.nowMillis(), text, tags)
            when (result) {
                is com.example.zhengdao.baopu.subconscious.InspirationStore.SaveResult.Saved -> {
                    RunLog.log("灵感 L0：落盘 ${result.record.id}（原文 ${result.record.body.length} 字可点开）")
                    withContext(Dispatchers.Main) { onResult(null) }
                }
                is com.example.zhengdao.baopu.subconscious.InspirationStore.SaveResult.Rejected -> {
                    RunLog.log("灵感 L0：拒收——${result.reason}")
                    withContext(Dispatchers.Main) { onResult(result.reason) }
                }
            }
        }
    }

    /**
     * 点开灵感卡＝放行注入（判据③「不点不进上下文」的**唯一放行口**；全仓只有这里
     * offer——源码门禁钉）。放行的是下一轮提示词的附注（[InspirationMailbox] 取走即清，
     * 不重放）：原文＋标签＋L0 指针，一次；不点 ⇒ 信箱空 ⇒ 提示词与没有本功能时逐字节相同。
     */
    private fun openInspiration(row: com.example.zhengdao.baopu.subconscious.InspirationRow) {
        com.example.zhengdao.baopu.subconscious.InspirationMailbox.offer(
            buildString {
                append("【灵感闪回·用户点开】").append(row.title)
                if (row.tags.isNotEmpty()) append("（标签：").append(row.tags.joinToString("、")).append("）")
                append('\n').append(row.body)
                append("\n（L0 ").append(row.l0Id).append("；仅因用户点开放行本轮，用完即清）")
            },
        )
        RunLog.log("灵感点开：${row.l0Id} 原文放行注入（一次）")
        scope.launch(Dispatchers.IO) {
            com.example.zhengdao.baopu.subconscious.InspirationLedger.append(
                inspirationLedgerFile(),
                com.example.zhengdao.baopu.subconscious.InspirationLedger.openedEvent(
                    clock.nowMillis(), row.l0Id,
                ),
            )
        }
    }

    /** 忽略一条浮出（行即刻消失＋本账一行 ⇒ 24h 内不再浮——625 口径）。 */
    private fun decideInspirationIgnored(l0Id: String) {
        com.example.zhengdao.baopu.subconscious.InspirationRowStore.publish(
            com.example.zhengdao.baopu.subconscious.InspirationRowStore.latest().filterNot { it.l0Id == l0Id },
        )
        RunLog.log("灵感忽略：$l0Id（24h 内不再浮）")
        scope.launch(Dispatchers.IO) {
            com.example.zhengdao.baopu.subconscious.InspirationLedger.append(
                inspirationLedgerFile(),
                com.example.zhengdao.baopu.subconscious.InspirationLedger.ignoredEvent(
                    clock.nowMillis(), l0Id,
                ),
            )
        }
    }

    /** L0 灵感库（目录跟工作区；现取不缓存——换工作区后要跟着变）。 */
    private fun inspirationStore() = com.example.zhengdao.baopu.subconscious.InspirationStore(
        com.example.zhengdao.baopu.subconscious.InspirationStore.dirOf(workspaceRoot),
    )

    /** 本账落点（`<工作区>/产物/灵感闪回.jsonl`）。 */
    private fun inspirationLedgerFile() =
        com.example.zhengdao.baopu.subconscious.InspirationLedger.fileOf(workspaceRoot)

    // ── 625 静默回想（装配层；判据本体在 subconscious 纯层） ──────────────────

    /**
     * 打开「建议」页签时算一轮静默回想（机会式、零后台调度；不是第二个执行器）。
     *
     * 只从既有账行/L0 取候选，先过 676/677/625 共享 24h 去重，再按日历日闸取一条。
     * 开关关 ⇒ 连算都不算（第一行就返回），零 publish、零落账、零上下文增量。
     */
    fun refreshSilentRecall() {
        if (!com.example.zhengdao.baopu.subconscious.SilentRecallSwitch.get(appCtx)) {
            com.example.zhengdao.baopu.subconscious.SilentLineStore.publish(null)
            silentLine = null
            return
        }
        scope.launch(Dispatchers.IO) {
            runCatching {
                val now = clock.nowMillis()
                val ws = workspaceRoot
                val own = com.example.zhengdao.baopu.subconscious.SilentRecallLedger.fileOf(ws)
                val items = com.example.zhengdao.baopu.ledger.LedgerStore.items(ws)
                val scan = com.example.zhengdao.baopu.subconscious.InspirationStore(
                    com.example.zhengdao.baopu.subconscious.InspirationStore.dirOf(ws),
                ).scan()
                val knownIds = items.map { it.id } + scan.records.map { it.id }
                val files = buildList {
                    com.example.zhengdao.baopu.DecisionLedger.installedRoot()?.let { root ->
                        add(java.io.File(root, com.example.zhengdao.baopu.subconscious.ECHO_LEDGER_FILE))
                    }
                    add(inspirationLedgerFile())
                    add(own)
                }
                val line = com.example.zhengdao.baopu.subconscious.selectSilentLine(
                    candidates = com.example.zhengdao.baopu.subconscious.recallCandidate(
                        items, scan.records, now,
                    ),
                    knownIds = knownIds.toSet(),
                    nowMs = now,
                    lastFloatedDay = com.example.zhengdao.baopu.subconscious.SilentRecallLedger
                        .lastFloatedDay(com.example.zhengdao.baopu.subconscious.SilentRecallLedger.read(own)),
                    recentKeys = com.example.zhengdao.baopu.subconscious.SharedRecallDedupe.readKeys(files, now),
                )
                com.example.zhengdao.baopu.subconscious.SilentLineStore.publish(line)
                withContext(Dispatchers.Main) { silentLine = line }
                if (line != null) {
                    com.example.zhengdao.baopu.subconscious.SilentRecallLedger.append(
                        own,
                        com.example.zhengdao.baopu.subconscious.SilentRecallLedger.floatedEvent(now, line),
                    )
                }
                RunLog.log("静默回想：${if (line == null) "本轮不浮" else "浮一行·账行 ${line.ledgerId}"}")
            }.onFailure { RunLog.log("静默回想没跑成：${it.javaClass.simpleName}") }
        }
    }

    /** 点开那一行字＝唯一的回响放行口；同一行重复点不再往上下文塞东西。 */
    fun onSilentRecallOpened() {
        val line = com.example.zhengdao.baopu.subconscious.SilentLineStore.consumeOpen() ?: return
        com.example.zhengdao.baopu.subconscious.SilentMailbox.offer(
            buildString {
                append("【静默回想·用户点开】账行 ").append(line.ledgerId)
                append('\n').append(line.reason)
                append("\n（来源 ").append(line.sourceLabel)
                append("；仅因用户点开放行本轮，用完即清）")
            },
        )
        RunLog.log("静默回想点开：账行 ${line.ledgerId} 的缘由放行一次")
        scope.launch(Dispatchers.IO) {
            com.example.zhengdao.baopu.subconscious.SilentRecallLedger.append(
                com.example.zhengdao.baopu.subconscious.SilentRecallLedger.fileOf(workspaceRoot),
                com.example.zhengdao.baopu.subconscious.SilentRecallLedger.openedEvent(
                    clock.nowMillis(), line,
                ),
            )
        }
    }

    /**
     * 近期上下文信号（IO 上调）：当前会话最近若干条 text 消息的正文＋最新时刻＋
     * 用户最近一句话。会话没有/读不到 ⇒ 全空信号 ⇒ 判据层如实判「缺近期上下文」，不编。
     */
    private fun inspirationContextSignals(): com.example.zhengdao.baopu.subconscious.RecallSignals {
        val sid = sessionId ?: return com.example.zhengdao.baopu.subconscious.RecallSignals(
            clock.nowMillis(), "", 0L, "",
        )
        return db.read { d ->
            d.rawQuery(
                "SELECT m.created_at, m.role, p.payload FROM message m " +
                    "LEFT JOIN part p ON p.message_id = m.id " +
                    "WHERE m.session_id = ? AND (p.kind IS NULL OR p.kind = 'text') " +
                    "ORDER BY m.seq DESC, p.seq ASC LIMIT 24",
                arrayOf(sid.toString()),
            ).use { c ->
                var newestAt = 0L
                var latestUser = ""
                val texts = StringBuilder()
                while (c.moveToNext()) {
                    val at = c.getLong(0)
                    if (newestAt == 0L) newestAt = at
                    if (latestUser.isEmpty() && c.getString(1) == "user") latestUser = c.getString(2) ?: ""
                    val payload = c.getString(2) ?: ""
                    if (texts.length < INSPIRATION_CONTEXT_CHARS) texts.append(payload).append('\n')
                }
                com.example.zhengdao.baopu.subconscious.RecallSignals(
                    nowMs = clock.nowMillis(),
                    contextText = texts.toString(),
                    lastMessageAtMs = newestAt,
                    latestUserText = latestUser,
                )
            }
        }
    }

    // ── 522/678 海马重放（装配层；判据本体在 subconscious 纯层） ────────────────

    /**
     * 建议页签的重放行（Compose 状态——行槽 publish/撤销/收起后这里重算，
     * 页签自动重组；屏幕层只渲染，不自己判）。
     */
    var replayRows by mutableStateOf<List<DecisionCenterRow>>(emptyList())
        private set

    /** 625 的一行字（不是页签行、不是卡；页签只读它，点开副作用走 [onSilentRecallOpened]）。 */
    var silentLine by mutableStateOf<com.example.zhengdao.baopu.subconscious.SilentLine?>(null)
        private set

    /** 行槽 → 页签行（重放类 typeLabel；行自带稳定 id 与 L0 指针）。 */
    private fun refreshReplayRowState() {
        replayRows = com.example.zhengdao.baopu.subconscious.ReplayRowStore.latest().map { r ->
            DecisionCenterRow(
                id = r.id,
                variant = DecisionVariant.SUGGESTION,
                title = r.title,
                subtitle = r.subtitle,
                typeLabel = appCtx.getString(R.string.replay_type_label),
            )
        }
    }

    /**
     * 打开「建议」页签时算一轮重放（**机会式**：用户打开页签才算，零后台调度——
     * 不是第二个执行器；676 的 SubconsciousRunner 合入后由它低频调同一判据并回归）。
     *
     * 跑不跑全归纯层判据（空闲窗口＋天闸 ≤1 次/天；判据②的负例「前台忙碌跑就红」
     * 拦在 [com.example.zhengdao.baopu.subconscious.idleVerdict]）；本方法只装配：
     * 读 L2 记忆＋账行键＋L0 原话（全只读）⇒ 喂纯层 ⇒ publish＋落账。
     */
    fun refreshReplayRows() {
        scope.launch(Dispatchers.IO) {
            runCatching {
                com.example.zhengdao.baopu.subconscious.runReplayRound(
                    appCtx,
                    clock.nowMillis(),
                    com.example.zhengdao.baopu.subconscious.screenOnNow(appCtx),
                )
            }.onSuccess {
                withContext(Dispatchers.Main) { refreshReplayRowState() }
            }.onFailure { RunLog.log("重放没跑成：${it.javaClass.simpleName}") }
        }
    }

    /** 一键撤销本轮重放（判据④；结果一句话回调回主线程——页签钮与卡上钮都走这里）。 */
    fun undoReplay(onResult: (String) -> Unit) {
        scope.launch(Dispatchers.IO) {
            val note = runCatching {
                com.example.zhengdao.baopu.subconscious.undoLatestReplay(
                    appCtx,
                    clock.nowMillis(),
                )
            }.getOrDefault("撤销没跑成（见日志）")
            withContext(Dispatchers.Main) {
                refreshReplayRowState()
                onResult(note)
            }
        }
    }

    /** 卡上「知道了」：收起这一行（不动撤销快照——撤销是整轮的事）。 */
    fun dismissReplayRow(rowId: String) {
        com.example.zhengdao.baopu.subconscious.ReplayRowStore.dismiss(rowId)
        refreshReplayRowState()
        RunLog.log("重放收起：$rowId")
    }

    /**
     * 卡上点了一枚按钮（屏幕层原样转交 id，本层按当前槽位归类）。
     *
     * 授权/提案的按钮 id 就是引擎选项 id ⇒ 原路 [answerChoice] 答回去，
     * 执行路径（解锁/落盘）一个字没动；「去设置页处理」由屏幕层拦截（它拥有
     * 设置页开关），不往控制器传。
     */
    fun onDecisionAction(id: String) {
        val slot = decisionSlot ?: return
        onDecisionCardAction(slot.id, id)
    }

    /**
     * 对**指定**的一张卡动手（决策中心里点行开的卡；不依赖当前槽位）。
     *
     * 分派层只认前缀（动作本体在下面三个助手——本函数曾因分支体全在怀里被 detekt
     * 点名复杂度，678 起拆出；各分支的按钮 id 与落点一字未改）。
     *
     * @param key 卡键（`auth:`/`persona:`/`effect:`/`suggestion:`/`replay` 前缀，见 [DecisionItem]）
     */
    fun onDecisionCardAction(key: String, buttonId: String) {
        when {

            // 676 回响卡：只有一枚收尾钮——人看过就收（从页签行里撤下这一枚信号；
            // 账行与账本一行不动——信号不是任务）。
            key.startsWith("sub:") -> dismissSubconsciousSignal(key, buttonId)
            key.startsWith("inspiration:") -> ignoreInspirationSignal(key, buttonId)
            // 521 纹状体固化建议卡（采纳＝递许愿）与岛叶自调卡（回默认）：
            // 动作本体在下面两个助手，分派只认前缀——同 676 的拆法。
            key.startsWith("habit:") -> habitCardAction(key, buttonId)
            key.startsWith("insula:") -> insulaCardAction(key, buttonId)

            key.startsWith("effect:") -> onEffectCardAction(key.removePrefix("effect:"), buttonId)
            key.startsWith("suggestion:") -> onSuggestionCardAction(key.removePrefix("suggestion:"), buttonId)
            key.startsWith("replay") -> onReplayCardAction(key, buttonId)
            else -> answerChoice(buttonId) // auth: / persona: ⇒ 引擎选项 id 原路答回
        }
    }

    /** effect 卡三钮（本尊一行不动——只把分派挪出 [onDecisionCardAction]）。 */
    private fun onEffectCardAction(eventId: String, buttonId: String) {
        when (buttonId) {
            "keep" -> keepPostAdoption(eventId)
            "later" -> laterPostAdoption(eventId)
            "rollback" -> rollbackPostAdoption(eventId)
            else -> Unit // tosettings：屏幕层拦截
        }
    }

    /** 建议卡三决策（99 批报告 §6：采纳只走现有落盘通道）。 */
    private fun onSuggestionCardAction(candidateId: String, buttonId: String) {
        when (buttonId) {
            "reject" -> decideSuggestion(candidateId, SuggestionDecision.REJECT)
            "defer" -> decideSuggestion(candidateId, SuggestionDecision.DEFER)
            "adopt" -> decideSuggestion(candidateId, SuggestionDecision.ADOPT)
            else -> Unit
        }
    }

    /** 重放卡两钮（522/678：知道了＝收起这一行；撤销＝一键回到重放前——判据④）。 */
    private fun onReplayCardAction(key: String, buttonId: String) {
        when (buttonId) {
            "dismiss" -> dismissReplayRow(key)
            "undo" -> undoReplay { }
            else -> Unit
        }
    }

    // ── 决策中心的数据口（屏幕层只渲染，不自己判） ────────────────────────────

    /** 待授权页签：当前那张授权卡（引擎单槽，最多一张）。 */
    fun pendingAuthorizationSpec(): DecisionCardSpec? =
        pendingChoice?.takeIf { it.kind == AskKind.GROUP_AUTHORIZATION }?.let { authorizationSpec(it) }

    /** 提案页签：当前那张人设提案卡。 */
    fun pendingProposalSpec(): DecisionCardSpec? =
        pendingChoice?.takeIf { it.kind == AskKind.PERSONA_PROPOSAL }?.let { personaSpec(it) }

    /**
     * 建议页签的行（99 建议＋100 效果＋635 对账三类型；效果排前，类型签区分——不并串）。
     *
     * 行可点开同款卡；行上的徽标/副标题与卡面同源（标题函数复用）。
     * 635 第三类只认本进程最近一轮对账结果：0 缺口 ⇒ 0 行（判据③）。
     */
    fun decisionCenterSuggestionRows(): List<DecisionCenterRow> = suggestionTabRows(
        buildList {
            postAdoptionQueue.forEach { n ->
                val retire = n.verdict == com.example.zhengdao.baopu.PostAdoptionVerdict.RETIRE
                add(
                    DecisionCenterRow(
                        id = "effect:${n.eventId}",
                        variant = DecisionVariant.POST_ADOPTION,
                        title = appCtx.getString(R.string.post_adopt_title, n.skillName),
                        subtitle = appCtx.getString(
                            if (retire) R.string.post_adopt_verdict_retire else R.string.post_adopt_verdict_rollback,
                        ),
                        badge = appCtx.getString(R.string.decision_badge_effect),
                        typeLabel = appCtx.getString(R.string.decision_type_effect),
                    ),
                )
            }
            evolutionSuggestions.forEach { s ->
                add(
                    DecisionCenterRow(
                        id = "suggestion:${s.candidateId}",
                        variant = DecisionVariant.SUGGESTION,
                        title = DecisionSpecs.suggestionTitle(s, decisionStr),
                        subtitle = appCtx.getString(
                            R.string.decision_suggest_judge,
                            appCtx.getString(recommendationRes(s.recommendation)),
                        ),
                        badge = appCtx.getString(riskBadgeRes(s.riskClass)),
                        typeLabel = appCtx.getString(R.string.decision_type_suggestion),
                    ),
                )
            }
            // 635 第三类「对账」：只认本进程最近一轮结果（0 缺口那一轮 publish 空表 ⇒ 0 行），
            // 不读历史账本，免得上一轮的旧缺口一直顶着。行自带稳定 id 与时间。
            com.example.zhengdao.baopu.audit.ClaimEvidenceRowStore.latest().forEach { r ->
                add(
                    DecisionCenterRow(
                        id = r.id,
                        variant = DecisionVariant.SUGGESTION,
                        title = r.title,
                        subtitle = r.subtitle,
                        typeLabel = appCtx.getString(R.string.decision_type_audit),
                    ),
                )
            }
            // 676 第四类「回响」：下意识执行器浮出的信号（只出信号不执行；typeLabel
            // 区分下意识/想起——677 的灵感走同一执行器，到时同区加一类）。
            // 行只认本进程最近一轮真跑出的信号：延后/天闸跳过的轮不 publish ⇒ 原样保留。
            com.example.zhengdao.baopu.subconscious.SubconsciousRowStore.latest().forEach { s ->
                add(
                    DecisionCenterRow(
                        id = "sub:${s.id}",
                        variant = DecisionVariant.SUGGESTION,
                        title = s.title,
                        subtitle = appCtx.getString(
                            R.string.subconscious_row_subtitle,
                            s.ledgerId,
                        ),
                        typeLabel = appCtx.getString(
                            com.example.zhengdao.ui.baopu.subconsciousTypeRes(s.kind),
                        ),
                    ),
                )
            }
            // 534/677 灵感类行：三重命中才浮（闸在 subconscious 纯层，≤1 条/天）；
            // 行只进本页签（无第二浮出入口），点开同款卡看 L0 原文。
            com.example.zhengdao.baopu.subconscious.InspirationRowStore.latest().forEach { r ->
                add(
                    DecisionCenterRow(
                        id = r.id,
                        variant = DecisionVariant.SUGGESTION,
                        title = r.title,
                        subtitle = r.subtitle,
                        typeLabel = appCtx.getString(R.string.inspiration_type_label),
                    ),
                )
            }
            // 522/678 重放类行：经验条目＋合并建议（每条带 L0 指针；replayRows 是
            // Compose 状态，读它进组合 ⇒ 行槽一变页签自动重算——判据①的行只进本页签）。
            replayRows.forEach { add(it) }
            // 521 纹状体固化建议行：同一流程 ≥5 次一次过才浮（闸在 habit 纯层＋三问门）；
            // 行只认本进程最近一轮的建议，点开同款卡看证据，采纳走既有许愿流水线。
            com.example.zhengdao.baopu.habit.HabitCardStore.latest().forEach { h ->
                add(
                    DecisionCenterRow(
                        id = h.id,
                        variant = DecisionVariant.SUGGESTION,
                        title = appCtx.getString(R.string.habit_card_title),
                        subtitle = appCtx.getString(R.string.habit_card_subtitle, h.count),
                        typeLabel = appCtx.getString(R.string.habit_row_type),
                    ),
                )
            }
            // 521 岛叶自调行：真调过才浮（每动作一行摘要；账行在调节账里，行只是展示槽）。
            com.example.zhengdao.baopu.insula.InsulaCardStore.latest().forEach { c ->
                add(
                    DecisionCenterRow(
                        id = c.id,
                        variant = DecisionVariant.SUGGESTION,
                        title = appCtx.getString(R.string.insula_card_title),
                        subtitle = c.moves.joinToString("；") { "${it.param.cn} ${it.from}→${it.to}" },
                        typeLabel = appCtx.getString(R.string.insula_row_type),
                    ),
                )
            }
        },
    )

    /** 按卡键取规格（决策中心点行开卡用；键不存在 ⇒ null）。 */
    fun decisionCardSpecFor(key: String): DecisionCardSpec? = when {
        key.startsWith("auth:") -> pendingChoice
            ?.takeIf { it.kind == AskKind.GROUP_AUTHORIZATION && "auth:${it.subject}" == key }
            ?.let { authorizationSpec(it) }

        key.startsWith("persona:") -> pendingChoice
            ?.takeIf { it.kind == AskKind.PERSONA_PROPOSAL && "persona:${it.subject}" == key }
            ?.let { personaSpec(it) }

        key.startsWith("effect:") -> postAdoptionQueue
            .firstOrNull { "effect:${it.eventId}" == key }
            ?.let { effectSpec(it) }

        key.startsWith("suggestion:") -> evolutionSuggestions
            .firstOrNull { "suggestion:${it.candidateId}" == key }
            ?.let { suggestionSpec(it) }

        // 行槽类信号卡（回响 676／灵感 677／重放 678）：三支合成一条，分派见 [signalRowSpecForKey]。
        // 卡面都是「同款卡 + 纯读」——点开的副作用在屏幕层点击回调里走一次。
        isSignalRowKey(key) -> signalRowSpecForKey(key)

        else -> null
    }

    /**
     * 回响卡上唯一的钮（`dismiss` ＝ 人看过就收）。**抽成小函数是为了不把
     * [onDecisionCardAction] 的圈复杂度顶过墙**（677 与 676 两支并进同一个 when，
     * detekt 实测 191 > 189；抽走两支实现而不动预算——闸不放宽）。
     */
    private fun dismissSubconsciousSignal(key: String, buttonId: String) {
        if (buttonId == "dismiss") {
            com.example.zhengdao.baopu.subconscious.SubconsciousRowStore
                .dismiss(key.removePrefix("sub:"))
        }
    }

    /** 灵感卡上的「知道了」钮（忽略 24h 不再浮）。抽出来的理由同上。 */
    private fun ignoreInspirationSignal(key: String, buttonId: String) {
        if (buttonId == "ignore") decideInspirationIgnored(key.removePrefix("inspiration:"))
    }

    /** 固化建议卡两钮（521；抽出来同理，不把 [onDecisionCardAction] 顶过墙）。 */
    private fun habitCardAction(key: String, buttonId: String) {
        when (buttonId) {
            "adopt" -> scope.launch(Dispatchers.IO) {
                val notice = com.example.zhengdao.baopu.habit.adoptHabit(
                    com.example.zhengdao.baopu.DecisionLedger.installedRoot(),
                    key,
                    { text ->
                        com.example.zhengdao.baopu.wish.WishFlow.pipeline(appCtx)
                            .submit(text, com.example.zhengdao.baopu.wish.WishProduct.SKILL)
                    },
                    clock.nowMillis(),
                )
                if (notice != null) RunLog.log("纹状体采纳：$notice")
            }
            else -> com.example.zhengdao.baopu.habit.HabitCardStore.dismiss(key)
        }
    }

    /** 岛叶自调卡两钮（521）：回默认＝整组还原为出厂档＋落 reset 账；知道了＝收卡。 */
    private fun insulaCardAction(key: String, buttonId: String) {
        when (buttonId) {
            "reset" -> scope.launch(Dispatchers.IO) {
                val root = com.example.zhengdao.baopu.DecisionLedger.installedRoot()
                if (root != null) {
                    val before = com.example.zhengdao.baopu.insula.resetTuningToDefaults(
                        root,
                        clock.nowMillis(),
                    )
                    RunLog.log("岛叶回默认：$before → 出厂档（账行已记）")
                }
                com.example.zhengdao.baopu.insula.InsulaCardStore.dismiss(key)
            }
            else -> com.example.zhengdao.baopu.insula.InsulaCardStore.dismiss(key)
        }
    }

    /** 固化建议卡的规格（键不存在 ⇒ null；同 [subconsciousSpecForKey] 的房型）。 */
    private fun habitSpecForKey(key: String): DecisionCardSpec? =
        com.example.zhengdao.baopu.habit.HabitCardStore
            .latest()
            .firstOrNull { it.id == key }
            ?.let { DecisionSpecs.habit(it, decisionStr) }

    /** 岛叶自调卡的规格（键不存在 ⇒ null；同款房型）。 */
    private fun insulaSpecForKey(key: String): DecisionCardSpec? =
        com.example.zhengdao.baopu.insula.InsulaCardStore
            .latest()
            .firstOrNull { it.id == key }
            ?.let { DecisionSpecs.insulaTuning(it, decisionStr) }

    /** 回响卡的规格（键不存在 ⇒ null）。抽出来同理：让 [decisionCardSpecFor] 保持一屏内。 */
    private fun subconsciousSpecForKey(key: String): DecisionCardSpec? =
        com.example.zhengdao.baopu.subconscious.SubconsciousRowStore
            .latest()
            .firstOrNull { "sub:${it.id}" == key }
            ?.let { subconsciousSpec(it) }

    /** 灵感卡的规格（同款卡展示 L0 原文；纯读，副作用不在这里）。 */
    private fun inspirationSpecForKey(key: String): DecisionCardSpec? =
        com.example.zhengdao.baopu.subconscious.InspirationRowStore
            .latest()
            .firstOrNull { it.id == key }
            ?.let { DecisionSpecs.inspiration(it, decisionStr) }

    /**
     * 用户点开一条灵感（屏幕层点击回调转交，**每次真点只走一次**）：
     * 放行注入（判据③唯一放行口，见 [openInspiration]）。
     */
    fun onInspirationOpened(id: String) {
        com.example.zhengdao.baopu.subconscious.InspirationRowStore.latest()
            .firstOrNull { it.id == id }
            ?.let(::openInspiration)
    }

    // ── 建议卡三决策（99 批报告 §6：采纳只走现有落盘通道） ─────────────────────

    /** 建议卡上人的三个动作（卡上永远三钮俱全，建议只是建议）。 */
    internal enum class SuggestionDecision { ADOPT, REJECT, DEFER }

    /** 高风险采纳的二次确认层（验收 #8：无确认不可采纳）。 */
    var pendingAdoptConfirm by mutableStateOf<EvolutionSuggestion?>(null)
        private set

    /**
     * 二次确认层的「采纳前／采纳后」一对正文（IO 现算；null ＝ 还没算出来）。
     *
     * 高风险采纳的确认层要展示**完整前后对比**（设计稿 §0 决策 #4、验收 #8）。第六百一十八批前
     * 这里是「前＝盘上正文、后＝[EvolutionSuggestion.payload]」——而 payload 只是一段待追加的正文，
     * 于是弹窗上「前」是全文、「后」是增量，逐字对不上（539-(5)）。现在两边都走
     * [com.example.zhengdao.baopu.AdoptPreviewRules]：**它就是写盘用的那份算法**，
     * 弹窗展示的「后」与将来落盘的正文是同一个函数的同一个输出。
     */
    var pendingAdoptDiff by mutableStateOf<com.example.zhengdao.baopu.AdoptPreviewRules.Preview?>(null)
        private set

    fun dismissAdoptConfirm() {
        pendingAdoptConfirm = null
        pendingAdoptDiff = null
    }

    /** 二次确认层里点「确认采纳」。 */
    fun confirmAdoptSuggestion() {
        val s = pendingAdoptConfirm ?: return
        pendingAdoptConfirm = null
        pendingAdoptDiff = null
        applySuggestionAdopt(s)
    }

    /** 打开二次确认层，并异步算「前／后」两份正文（IO 不压重组）。 */
    private fun openAdoptConfirm(s: EvolutionSuggestion) {
        pendingAdoptConfirm = s
        pendingAdoptDiff = null
        scope.launch {
            pendingAdoptDiff = withContext(Dispatchers.IO) {
                runCatching {
                    when (s.kind) {
                        com.example.zhengdao.baopu.ProposalKind.SKILL_BODY -> {
                            val projectRoot = com.example.zhengdao.baopu.BaopuRuntime.workspaceRoot(appCtx)
                            // 「前」读**会被覆盖的那一个**（项目落点），不拿全局同名技能顶替
                            val target = com.example.zhengdao.baopu.AdoptPreviewRules.skillTargetFile(projectRoot, s.target)
                            val previous = target?.takeIf { it.isFile }?.readText(Charsets.UTF_8)
                            // 997：「后」与 [writeLearnedSkill] 真落盘的那一份同源——
                            // 同一条 skillBodyFor 正文，再过写盘口同一个 withDraftHeader（机器头只由它生成）。
                            // 两个函数的语义一字未动；AdoptPreviewRules 的逐字契约也未改（B 方案未获授权）。
                            val p = learnProposalOf(s)
                            val proposal = com.example.zhengdao.baopu.SkillProposal(
                                scope = com.example.zhengdao.baopu.SkillScope.PROJECT,
                                name = com.example.zhengdao.baopu.SkillRefine.nameOf(p),
                                body = com.example.zhengdao.baopu.SkillRefine.skillBodyFor(p),
                                reason = "「这次学到」卡片采纳",
                                draft = p.suggest != com.example.zhengdao.baopu.SkillRefine.Suggest.FORMAL,
                            )
                            com.example.zhengdao.baopu.AdoptPreviewRules.skillBody(
                                previous = previous,
                                body = com.example.zhengdao.baopu.SkillStore.withDraftHeader(proposal),
                            )
                        }

                        // 2026-10-23：TOOL_RULE 采纳落点＝本项目人设（C 层），
                        // 与 PERSONA_APPEND 同一条有备份的写盘通道；采纳前也要读旧正文做对比。
                        com.example.zhengdao.baopu.ProposalKind.PERSONA_APPEND,
                        com.example.zhengdao.baopu.ProposalKind.TOOL_RULE ->
                            com.example.zhengdao.baopu.AdoptPreviewRules.personaAppend(
                                current = com.example.zhengdao.baopu.BaopuRuntime.personaFiles(appCtx)
                                    .read(com.example.zhengdao.baopu.PersonaLayer.C_PROJECT),
                                payload = s.payload,
                            )
                    }
                }.getOrNull()
            }
        }
    }

    fun decideSuggestion(candidateId: String, decision: SuggestionDecision) {
        val s = evolutionSuggestions.firstOrNull { it.candidateId == candidateId } ?: return
        when (decision) {
            SuggestionDecision.REJECT -> {
                // 出卡即离槽（队列补位）；拒绝留痕同 57 批口径：同 hash 以后不再判定
                evolutionSuggestions = evolutionSuggestions.filter { it.candidateId != candidateId }
                scope.launch {
                    withContext(Dispatchers.IO) {
                        recordSkillDecision(
                            name = s.target.ifBlank { "（人设）" },
                            adopted = false,
                            hash = s.candidateId,
                            detail = "进化建议卡拒绝",
                        )
                    }
                    auditSuggestionAction(s, "reject")
                }
                skillNote = BaopuNote(
                    appCtx.getString(R.string.decision_history_rejected, s.target),
                    BaopuNoteLevel.Info,
                )
            }

            SuggestionDecision.DEFER -> {
                // 只写审计；候选仍是 PENDING（下一轮收尾再判）
                evolutionSuggestions = evolutionSuggestions.filter { it.candidateId != candidateId }
                scope.launch { auditSuggestionAction(s, "defer") }
            }

            SuggestionDecision.ADOPT -> {
                if (!suggestionAdoptEnabled(s.kind)) {
                    skillNote = BaopuNote(
                        appCtx.getString(R.string.decision_suggest_adopt_blocked_tool_rule),
                        BaopuNoteLevel.Error,
                    )
                    return
                }
                if (adoptNeedsConfirm(s.riskClass)) {
                    openAdoptConfirm(s)
                    return
                }
                applySuggestionAdopt(s)
            }
        }
    }

    /**
     * 失败行「修一下」（第一百八十一批 #6）：既有归因（ToolFailureAdvisor，115 批纯函数）
     * 拼成一句修复请求**预填**进输入框——只预填不发送（与分享文本同一安全姿势），
     * 真正的修复/重试走引擎既有自修与确认链，人批不改。
     * 顾问判「不建议重试」⇒ 不预填，给一句人话（不把用户点进死胡同）。
     */
    fun requestToolRepair(tool: String, err: String) {
        val request = com.example.zhengdao.baopu.toolRepairRequestText(tool, err)
        if (request == null) {
            skillNote = BaopuNote(
                appCtx.getString(R.string.baopu_activity_repair_none),
                BaopuNoteLevel.Info,
            )
            return
        }
        com.example.zhengdao.ui.baopu.BaopuIntents.requestPrompt(request, truncated = false)
    }

    /**
     * 采纳一条建议 ⇒ **现有落盘通道**（99 批报告 §6）：
     * - SKILL_BODY：`SkillStore.plan/apply`（写前备份＋索引更新时挂自检）；
     * - PERSONA_APPEND：`PersonaFiles.applyProposal`（写前自动备份）。
     * 两条都不新开写盘路径；TOOL_RULE 自 2026-10-23 起也走这里（追加进 C 层人设）。
     */
    private fun applySuggestionAdopt(s: EvolutionSuggestion) {
        skillNote = BaopuNote("采纳中…", BaopuNoteLevel.Info)
        scope.launch {
            // 第一百批 §1：基线必须在**写盘之前**取（写完后读到的就是「采纳后」了）
            val baseline = if (s.kind == com.example.zhengdao.baopu.ProposalKind.SKILL_BODY) {
                withContext(Dispatchers.IO) { postAdoptionBaseline(s.target) }
            } else {
                null
            }
            val out = withContext(Dispatchers.IO) {
                when (s.kind) {
                    com.example.zhengdao.baopu.ProposalKind.SKILL_BODY ->
                        // 与学习卡**共用同一个落盘口**（writeLearnedSkill → SkillStore.plan/apply）：
                        // 99 批报告 §6「采纳只走现有落盘通道，不新开写盘路径」——把建议包成
                        // 学习卡同形状的提案，门禁（危险指令/平台事实/同名）也一并复用。
                        writeLearnedSkill(learnProposalOf(s))

                    // 2026-10-23：TOOL_RULE 也走这条人设追加通道（payload 形如
                    // 「工具使用约束：同一工具连续失败两次就停下…」），
                    // 有 PersonaFiles 的写前自动备份；不新开写盘路径。
                    com.example.zhengdao.baopu.ProposalKind.PERSONA_APPEND,
                    com.example.zhengdao.baopu.ProposalKind.TOOL_RULE -> appendSuggestionPersona(s)
                }
            }
            if (out.level != BaopuNoteLevel.Error) {
                withContext(Dispatchers.IO) {
                    recordSkillDecision(
                        name = s.target.ifBlank { "（人设）" },
                        adopted = true,
                        hash = s.candidateId,
                        detail = "进化建议卡采纳",
                    )
                    // 真落了盘才记采纳事件 ⇒ 100 的效果回环接着盯它（同学习卡口径）
                    if (s.kind == com.example.zhengdao.baopu.ProposalKind.SKILL_BODY && baseline != null) {
                        val globalRoot = java.io.File(appCtx.filesDir, "抱朴记忆")
                        val projectRoot = com.example.zhengdao.baopu.BaopuRuntime.workspaceRoot(appCtx)
                        recordPostAdoption(
                            channel = com.example.zhengdao.baopu.PostAdoptionChannel.PROPOSAL_CANDIDATE,
                            candidateId = s.candidateId,
                            skillName = s.target,
                            file = skillFileOf(s.target, projectRoot, globalRoot),
                            baseline = baseline,
                        )
                    }
                }
                auditSuggestionAction(s, "adopt")
            }
            evolutionSuggestions = evolutionSuggestions.filter { it.candidateId != s.candidateId }
            skillNote = out
        }
    }

    /**
     * 把一条技能正文建议包成**学习卡同形状**的提案（落盘与门禁全部复用
     * [writeLearnedSkill]：`SkillStore.plan/apply`＋写前备份＋索引自检）。
     *
     * id 取 `suggestion-<target>`：[com.example.zhengdao.baopu.SkillRefine.nameOf] 按
     * `-` 后半段取名 ⇒ 正好是候选的 target；正文走 [com.example.zhengdao.baopu.SkillRefine.skillBodyFor]
     * 的结构化包装（场景＝payload）——与 103 批 EVO-D1 的标题/正文自检同一条路。
     */
    private fun learnProposalOf(s: EvolutionSuggestion): com.example.zhengdao.baopu.SkillRefine.LearnProposal =
        com.example.zhengdao.baopu.SkillRefine.LearnProposal(
            id = "suggestion-${s.target}",
            content = s.payload,
            source = "进化建议卡",
            suggest = com.example.zhengdao.baopu.SkillRefine.Suggest.DRAFT,
            fromUser = false,
        )

    /** 把一条人设追加建议写进 C 层（通道＝`PersonaFiles.applyProposal`，写前自动备份）。 */
    private fun appendSuggestionPersona(s: EvolutionSuggestion): BaopuNote {
        val pf = com.example.zhengdao.baopu.BaopuRuntime.personaFiles(appCtx)
        val current = pf.read(com.example.zhengdao.baopu.PersonaLayer.C_PROJECT).orEmpty()
        // 618：追加算法只有一份（AdoptPreviewRules.appended）——弹窗「采纳后」展示的就是这一份，
        // 谁再在这儿自己拼空行，弹窗与落盘就会第二次分叉。
        val proposed = com.example.zhengdao.baopu.AdoptPreviewRules.personaAppend(current, s.payload).after
        val p = com.example.zhengdao.baopu.PersonaProposal(
            layer = com.example.zhengdao.baopu.PersonaLayer.C_PROJECT,
            current = current,
            proposed = proposed,
            reason = "进化建议卡采纳",
        )
        return if (pf.applyProposal(p)) {
            BaopuNote("已追加进人设（旧版已自动备份，可回滚）", BaopuNoteLevel.Info)
        } else {
            BaopuNote("没能写进人设（可能超上限或被规则挡下）——一个字节都没动", BaopuNoteLevel.Error)
        }
    }

    /** 建议卡动作审计（99 批报告 §6 定的格式；失败只 log，不回滚用户的选择）。 */
    private fun auditSuggestionAction(s: EvolutionSuggestion, action: String) {
        runCatching {
            com.example.zhengdao.baopu.EvolutionAuditLog
                .under(java.io.File(appCtx.filesDir, "抱朴记忆"))
                .recordAction(
                    candidateId = s.candidateId,
                    action = action,
                    riskClass = s.riskClass.name,
                    recommendation = s.recommendation.name,
                )
        }.onFailure {
            com.example.zhengdao.core.RunLog.log(
                "抱朴：建议动作审计没记上（${action}/${s.candidateId}）${it.javaClass.simpleName}: ${it.message}",
            )
        }
    }


    // ── 第一千零八十一批 · 记录页「生效中的授权」栏（撤销钮的真实调用点）──────────
    //
    // 1078 §五 G-8 的对账：`ConfirmFlow.kt:456` 的 `revokeGrants` 全仓只有定义处、
    // 记录页的 `undoable` 只有位没有钮 ⇒ 假按钮。本栏就是那颗钮的落点：
    // 行 ← 171 的范围授权 ＋ 467 的租约；钮 ← [LiveGrantRevoke]（撤 → 立即停 → 落账）。
    //
    // 纪律：控制器只**转发**（撤销链、叫停、落账都在 `authz/LiveGrantRevoke`）；这里只管
    // ①现读两侧账本拼行 ②把撤销那一刻的结论说成一句人话 ③留 tombstone（撤完那行不消失，
    // 变成「已撤销 · 时间」，点开才看原因）。

    /** 撤销过的那一行（行 id → 那一行的样子 ＋ 时刻 ＋ 原因）。只在进程内：授权本身也只住内存。 */
    private data class RevokedGrantRow(
        val title: String,
        val subtitle: String,
        val atMs: Long,
        val reason: String,
    )

    private val revokedGrantRows = mutableStateOf<Map<String, RevokedGrantRow>>(emptyMap())

    /** 工具名 → 人话（目录里有就用目录那张表的标签；没有就原样给工具名，不编）。 */
    private fun toolLabelOf(tool: String): String =
        BaopuToolLabels.LABEL[tool]?.let { appCtx.getString(it) } ?: tool

    private fun hhmm(ms: Long): String = java.time.Instant.ofEpochMilli(ms)
        .atZone(java.time.ZoneId.systemDefault())
        .toLocalTime()
        .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))

    /**
     * 生效中的授权/租约（记录页那一栏的行；默认收起在界面侧）。
     *
     * 两条来源各自现读（都是内存权威，不读盘）：
     * - 范围授权：`ConfirmGrants.activeGrants`（工具＋全部参数精确匹配，171）；
     * - 租约：`LeaseStore.active`（类目＋范围，467）。
     * 撤过的行从 tombstone 补回来（`undoable=false`）——一按就消失的界面看不出撤的是哪一条。
     */
    fun liveGrantRows(): List<DecisionCenterRow> {
        val sid = sessionId ?: -1L
        if (sid < 0) return emptyList()
        val now = clock.nowMillis()
        val out = mutableListOf<DecisionCenterRow>()
        runCatching { com.example.zhengdao.baopu.ConfirmGrants.activeGrants(sid) }
            .getOrDefault(emptyList())
            .forEach { g ->
                out += DecisionCenterRow(
                    id = com.example.zhengdao.baopu.authz.LiveGrantRevoke.rowIdOf(
                        com.example.zhengdao.baopu.authz.LiveGrantKind.SCOPE,
                        g.key,
                    ),
                    variant = DecisionVariant.AUTHORIZATION,
                    title = appCtx.getString(
                        R.string.baopu_authz_live_scope,
                        toolLabelOf(g.tool),
                        (g.scope ?: com.example.zhengdao.baopu.ConfirmScope.ONLY_ONCE).label,
                    ),
                    subtitle = appCtx.getString(R.string.baopu_authz_live_used, g.useCount),
                    undoable = true,
                )
            }
        runCatching { com.example.zhengdao.baopu.authz.LeaseStore.active(sid) }
            .getOrDefault(emptyList())
            .forEach { l ->
                val leftMin = ((l.grantedAtMs + l.ttlMs - now) / 60_000L).coerceAtLeast(0L)
                out += DecisionCenterRow(
                    id = com.example.zhengdao.baopu.authz.LiveGrantRevoke.rowIdOf(
                        com.example.zhengdao.baopu.authz.LiveGrantKind.LEASE,
                        l.id,
                    ),
                    variant = DecisionVariant.AUTHORIZATION,
                    title = appCtx.getString(
                        R.string.baopu_authz_live_lease,
                        l.cls,
                        appCtx.getString(leaseScopeLabel(l.scope.kind)),
                    ),
                    subtitle = appCtx.getString(
                        R.string.baopu_authz_live_lease_left,
                        l.remaining(),
                        leftMin,
                    ),
                    undoable = true,
                )
            }
        revokedGrantRows.value.forEach { (id, t) ->
            out += DecisionCenterRow(
                id = id,
                variant = DecisionVariant.AUTHORIZATION,
                title = t.title,
                subtitle = t.subtitle,
                badge = appCtx.getString(R.string.baopu_authz_live_revoked_badge, hhmm(t.atMs)),
                undoable = false,
            )
        }
        return out
    }

    /** 撤过的那一行「点开才看」的那段（时间＋原因；没撤过 ⇒ null）。 */
    fun liveGrantRevokeDetail(id: String): String? {
        val t = revokedGrantRows.value[id] ?: return null
        return appCtx.getString(R.string.baopu_authz_live_revoked_detail, hhmm(t.atMs), t.reason)
    }

    private fun leaseScopeLabel(kind: com.example.zhengdao.baopu.authz.LeaseScope.Kind): Int = when (kind) {
        com.example.zhengdao.baopu.authz.LeaseScope.Kind.DIR -> R.string.baopu_authz_live_scope_dir
        com.example.zhengdao.baopu.authz.LeaseScope.Kind.HOST -> R.string.baopu_authz_live_scope_host
        com.example.zhengdao.baopu.authz.LeaseScope.Kind.WORKSPACE -> R.string.baopu_authz_live_scope_any
    }

    /**
     * 等引擎落到终态（第一千一百零七批：**「已停止」的可观测依据**）。
     *
     * 依据是引擎已有的权威信号：[RunEngine.state]——`settle()` 里那行
     * `_state.value = state`（`RunEngine.kt:4059`）是终态唯一的写点，且它在
     * `persistStep(...).get()` **之后**才切；所以「离开在跑集合」＝这一趟真的收工了，
     * 而不是 1081 那个「请求已发出」。本方法**只读状态**，不碰循环、不造新语义。
     *
     * ⚠️ 阻塞轮询：只在 IO 线程被调（调用方在 `withContext(Dispatchers.IO)` 的
     * `revoke(...)` 里），绝不放到主线程——3 秒的主线程 sleep 就是 ANR。
     *
     * @return true＝窗口内看到终态；false＝等满了还在跑（或等满那一刻刚好收工，算 true）
     */
    private fun awaitEngineSettled(timeoutMs: Long): Boolean {
        val deadline = System.nanoTime() + timeoutMs.coerceAtLeast(0L) * 1_000_000L
        while (true) {
            if (!engineRunningNow()) return true
            if (System.nanoTime() >= deadline) return !engineRunningNow()
            Thread.sleep(SETTLE_POLL_MS)
        }
    }

    /** 引擎此刻在跑吗（只读；单一定义，[busy] 也走它——两份集合会漂移）。 */
    private fun engineRunningNow(): Boolean = engineState.value in ENGINE_RUNNING_STATES

    /**
     * 撤销一行（记录页那颗钮；二次确认在界面，这里只执行）。
     *
     * 三件事的顺序由 [com.example.zhengdao.baopu.authz.LiveGrantRevoke.revoke] 定：
     * 先真撤 → 撤成了**现在就停**那一趟 → 再落账。停是既有停止闸（[stop]），不另造语义。
     */
    fun onRevokeLiveGrant(id: String) {
        val sid = sessionId ?: -1L
        val target = com.example.zhengdao.baopu.authz.LiveGrantRevoke.targetOfRowId(id, sid) ?: return
        val row = runCatching { liveGrantRows().firstOrNull { it.id == id } }.getOrNull()
        val title = row?.title.orEmpty()
        val subtitle = row?.subtitle.orEmpty()
        val reason = appCtx.getString(R.string.baopu_authz_live_revoke_reason, title.ifBlank { target.ref })
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                com.example.zhengdao.baopu.authz.LiveGrantRevoke.revoke(
                    target = target.copy(label = title.ifBlank { target.ref }),
                    revokeGrants = { s, k -> engine.revokeGrants(s, k) },
                    stop = com.example.zhengdao.baopu.authz.RunStopPort { s ->
                        // 撤销那一刻正在跑 ⇒ 现在就叫停（主线程跑既有停止闸；读 busy 是只读）。
                        // 撤的是别的会话的授权就不许停这一趟（一人做事一人当）。
                        val wasBusy = busy && s == sid
                        if (wasBusy) scope.launch { stop() }
                        wasBusy
                    },
                    // 第一千一百零七批：`stop()` 只发起，**不保证线程已退**——等回执再说「已停止」。
                    awaitStop = com.example.zhengdao.baopu.authz.StopAwaitPort { ms -> awaitEngineSettled(ms) },
                    nowMs = clock.nowMillis(),
                    root = decisionLedgerRoot(),
                    reason = reason,
                )
            }
            when (outcome) {
                is com.example.zhengdao.baopu.authz.LiveRevokeOutcome.Revoked -> {
                    revokedGrantRows.value = revokedGrantRows.value + (
                        id to RevokedGrantRow(title, subtitle, clock.nowMillis(), reason)
                        )
                    val (text, level) = when {
                        // 第一千一百零七批：三种停法说三句话，不许把「已请求」说成「已停止」。
                        // 超时排在**最前**：既然可能还在跑，这条比「账没落上」更该先被人看见
                        //（安全信息优先于记账信息；R3 的判据就钉在这里）。
                        outcome.stop is com.example.zhengdao.baopu.authz.StopReceipt.Stopping &&
                            (outcome.stop as com.example.zhengdao.baopu.authz.StopReceipt.Stopping).timedOut ->
                            appCtx.getString(
                                R.string.baopu_authz_live_revoked_stop_timeout,
                                title,
                                (com.example.zhengdao.baopu.authz.LiveGrantRevoke.STOP_CONFIRM_TIMEOUT_MS / 1000L).toInt(),
                            ) to BaopuNoteLevel.Error
                        !outcome.accounted ->
                            appCtx.getString(R.string.baopu_authz_live_revoked_no_ledger, title) to BaopuNoteLevel.Error
                        outcome.stop is com.example.zhengdao.baopu.authz.StopReceipt.Stopped ->
                            appCtx.getString(R.string.baopu_authz_live_revoked_stopped, title) to BaopuNoteLevel.Info
                        // 请求已发、没有回执口（只会在没装配等待口的场景出现）：说「等待确认」。
                        outcome.stop is com.example.zhengdao.baopu.authz.StopReceipt.Stopping ->
                            appCtx.getString(R.string.baopu_authz_live_revoked_stopping, title) to BaopuNoteLevel.Info
                        else -> appCtx.getString(R.string.baopu_authz_live_revoked, title) to BaopuNoteLevel.Info
                    }
                    decisionNote = BaopuNote(text, level)
                }
                com.example.zhengdao.baopu.authz.LiveRevokeOutcome.Nothing ->
                    decisionNote = BaopuNote(appCtx.getString(R.string.baopu_authz_live_gone), BaopuNoteLevel.Error)
                is com.example.zhengdao.baopu.authz.LiveRevokeOutcome.Failed ->
                    decisionNote = BaopuNote(
                        appCtx.getString(R.string.baopu_authz_live_failed, outcome.note),
                        BaopuNoteLevel.Error,
                    )
            }
            decisionRecordVersion += 1
        }
    }

    // ── 第二百零八批 · 决策记录页（统一记录流：查／筛／回滚／抽检）────────────────────
    //
    // 纪律：本段只**转发**——读账本用 `DecisionLedger.read`，分组/筛选/分页在
    // `DecisionGroups`（纯函数），抽检命中在 `DecisionSampling`（纯函数），
    // 回滚执行经 `DecisionRollbacks.run`（失败**不留** `rollback_of`）。
    // 这样「记录页显示什么」可以全在 JVM 里断言，控制器只剩接线。

    /** 记录页版本号（回滚/抽检后 +1；UI 在组合里**无条件先读它**再读账本）。 */
    var decisionRecordVersion by mutableIntStateOf(0)
        private set

    /** 记录页的一句话回执（回滚成没成、抽检记没记上；不许静默）。 */
    var decisionNote by mutableStateOf<BaopuNote?>(null)

    /** 决策记录流的落点目录（与 `BaopuRuntime` 装配的那个同一处）。 */
    fun decisionLedgerRoot(): java.io.File =
        java.io.File(appCtx.filesDir, com.example.zhengdao.baopu.kernel.BaopuKernel.Data.DIR_GLOBAL_MEMORY)

    /** 记录页现读（新→旧，最多 [com.example.zhengdao.baopu.DecisionLedger.READ_LIMIT] 条）。 */
    fun decisionRecordList(): List<com.example.zhengdao.baopu.DecisionRecord> =
        com.example.zhengdao.baopu.DecisionLedger.read(decisionLedgerRoot())

    /** 已经判过的记录 id（待抽检组要把它们排除）。 */
    fun decisionRecordJudgedIds(): Set<String> =
        com.example.zhengdao.baopu.DecisionReview.judgedIds(
            com.example.zhengdao.baopu.DecisionReview.read(decisionLedgerRoot()),
        )

    /** 待抽检 id（§2.7 的命中集，已在纯函数层扣过配额）。 */
    fun decisionRecordPendingIds(records: List<com.example.zhengdao.baopu.DecisionRecord>): Set<String> =
        com.example.zhengdao.baopu.DecisionSampling.pendingIds(records, decisionRecordJudgedIds())

    /**
     * 阈值行（`threshold:` 前缀）的回滚活体（第五百六十八批 B 域①）。
     *
     * 从 [rollbackDecisionNow] 抽出（502 同款：冻结区复杂度不许过墙）：把值退回被回滚那行的
     * before——回滚也是一次调整行，闸下一问就用回退值；盘上已换新值 ⇒ 老实话 false，
     * `DecisionRollbacks.run` 对 false 不留 `rollback_of`。
     */
    private fun rollbackThresholdRowNow(r: com.example.zhengdao.baopu.DecisionRecord): Boolean {
        val toValue = r.before.toIntOrNull() ?: return false
        return com.example.zhengdao.baopu.evolution.midrisk.MidRiskEvo.revertThreshold(
            toValue,
            r.after.toIntOrNull(),
            clock.nowMillis(),
        )
    }

    /**
     * 白名单行（`whitelist:` 前缀）的回滚活体（第五百六十八批 C 域①）。
     *
     * 从 [rollbackDecisionNow] 抽出（502 同款：冻结区复杂度不许过墙）：把键集退回被回滚那行的
     * before——回滚也是一次调整行，闸下一问就用回退集；盘上已换新值 ⇒ 老实话 false，
     * `DecisionRollbacks.run` 对 false 不留 `rollback_of`。
     */
    private fun rollbackWhitelistRowNow(r: com.example.zhengdao.baopu.DecisionRecord): Boolean =
        com.example.zhengdao.baopu.evolution.highrisk.HighRiskEvo.revertWhitelist(
            com.example.zhengdao.baopu.evolution.highrisk.WhitelistRules.decode(r.before),
            com.example.zhengdao.baopu.evolution.highrisk.WhitelistRules.decode(r.after),
            clock.nowMillis(),
        )

    /**
     * 路由行（`route:` 前缀）的回滚活体（第五百六十八批 C 域②）。
     *
     * 从 [rollbackDecisionNow] 的 else 分派抽出（502 同款：冻结区复杂度不许过墙，走 else 而非
     * 新开 when 支净零不抬预算）：先判前缀——不是路由行（depth: 等其余授权行）⇒ 老实话 false；
     * 是路由行 ⇒ 把偏好退回被回滚那行的 before，盘上已换新值 ⇒ false，`DecisionRollbacks.run`
     * 对 false 不留 `rollback_of`。
     */
    private fun rollbackRouteRowNow(r: com.example.zhengdao.baopu.DecisionRecord): Boolean {
        if (!r.evidence.startsWith(com.example.zhengdao.baopu.consequence.ConsequenceEvidence.ROUTE)) return false
        return com.example.zhengdao.baopu.evolution.highrisk.RouteEvo.revertRoute(
            com.example.zhengdao.baopu.evolution.highrisk.RouteSemantics.decode(r.before),
            com.example.zhengdao.baopu.evolution.highrisk.RouteSemantics.decode(r.after),
            clock.nowMillis(),
        )
    }

    /**
     * 站点信任行的回滚活体（228-C 的加/撤对偶）。从 [rollbackDecisionNow] 抽出（502 同款）：
     * 本函数在冻结区，白名单支补进来后复杂度撞墙，把唯一带嵌套 when 的站点信任支抽出去净零，
     * 行为逐字节不变（canary/threshold/whitelist 三支仍留在回滚 when 里，各域门禁照钉）。
     */
    private fun rollbackSiteTrustNow(r: com.example.zhengdao.baopu.DecisionRecord): Boolean {
        val host = r.evidence.substringAfter(':', "")
        return when {
            host.isBlank() -> false
            r.evidence.startsWith("site_trust_add:") ->
                com.example.zhengdao.baopu.TeachSiteTrust.remove(decisionLedgerRoot(), host)
            else ->
                com.example.zhengdao.baopu.TeachSiteTrust.add(decisionLedgerRoot(), host)
        }
    }

    /**
     * 回滚一条记录（二次确认在 UI；这里只执行）。
     *
     * 失败（没有回滚通道／盘上已变／kind 本来就不回滚）⇒ **不留** `rollback_of`、
     * 也不把那条标成已回滚——只说一句话。
     */
    fun onDecisionRecordRollback(record: com.example.zhengdao.baopu.DecisionRecord) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                com.example.zhengdao.baopu.DecisionRollbacks.run(
                    target = record,
                    root = decisionLedgerRoot(),
                    handler = com.example.zhengdao.baopu.DecisionRollbackHandler { rollbackDecisionNow(it) },
                    atMs = clock.nowMillis(),
                )
            }
            decisionRecordVersion += 1
            decisionNote = BaopuNote(
                if (ok) "已回滚：${record.reason}" else "没能回滚：${record.reason}（盘上已变或这类动作没有回滚通道）",
                if (ok) BaopuNoteLevel.Info else BaopuNoteLevel.Error,
            )
        }
    }

    /** 各 kind 的回滚干活体（IO 线程跑；只认 `reversible` 的那几类）。 */
    private fun rollbackDecisionNow(r: com.example.zhengdao.baopu.DecisionRecord): Boolean =
        when (r.kind) {
            // 转正 ⇒ 回退为草稿（207 的那条路；账本再留一条 promote_undo）
            com.example.zhengdao.baopu.DecisionKind.SKILL_PROMOTE ->
                revertSkillPromoteNow(r.evidence.substringAfter('/')).first

            // 退役/软退役 ⇒ 归档件搬回正文位＋补索引行（`.deleted-*` → `SKILL.md`）
            com.example.zhengdao.baopu.DecisionKind.SKILL_RETIRE,
            com.example.zhengdao.baopu.DecisionKind.SKILL_DRAFT_RETIRE,
            -> restoreRetiredSkillNow(r)

            // 免批写入的技能 ⇒ 撤销它（正文改名 `.deleted-*` ＋ 索引去行，不真删）
            com.example.zhengdao.baopu.DecisionKind.SKILL_AUTO_WRITE -> revokeAutoWrittenSkillNow(r)

            // 产物删除 ⇒ 从回收站搬回原位（逐条 rename；有一条搬不动就算失败）
            com.example.zhengdao.baopu.DecisionKind.ARTIFACT_DELETE -> restoreArtifactsNow(r)

            // 站点信任（228 批 C 片）⇒ 加的回滚＝撤、撤的回滚＝加（名单文件纯文件操作，
            // 就是回滚通道；回滚行已由 rollback_of 记，这里不再写第二条 site_trust）
            // 活体抽成 [rollbackSiteTrustNow]（502 同款）：本函数在冻结区，复杂度不许过墙。
            com.example.zhengdao.baopu.DecisionKind.SITE_TRUST -> rollbackSiteTrustNow(r)

            // 第五百六十八批 A：灰度档位行（473 的 `canary:` 前缀 tool_grant——达标自动转全开/
            // 回灰的档位账）⇒ **一键回灰**（506 的 humanRevertCanary：人按的那颗钮，账行照落）。
            // 这一颗补的是判据②「转正后可一键回滚」的生产入口：转全开的档位行在决策中心
            // 点一下回滚，档位回灰度，四域的门当场收紧（档从账读，没有第二处真相）。
            // 本来就在灰度（humanRevert 原样返回）或已关闭 ⇒ false，UI 那句「没能回滚」照实说。
            com.example.zhengdao.baopu.DecisionKind.TOOL_GRANT ->
                when {
                    // 第五百六十八批 A：灰度档位行（473 的 `canary:` 前缀 tool_grant——达标自动转全开/
                    // 回灰的档位账）⇒ **一键回灰**（506 的 humanRevertCanary：人按的那颗钮，账行照落）。
                    // 这一颗补的是判据②「转正后可一键回滚」的生产入口：转全开的档位行在决策中心
                    // 点一下回滚，档位回灰度，四域的门当场收紧（档从账读，没有第二处真相）。
                    // 本来就在灰度（humanRevert 原样返回）或已关闭 ⇒ false，UI 那句「没能回滚」照实说。
                    r.evidence.startsWith(com.example.zhengdao.baopu.consequence.ConsequenceEvidence.CANARY) -> {
                        val cap = r.evidence
                            .removePrefix(com.example.zhengdao.baopu.consequence.ConsequenceEvidence.CANARY)
                            .substringBefore(':')
                        val now = com.example.zhengdao.baopu.consequence.ConsequenceWiring
                            .humanRevertCanary(cap, clock.nowMillis())
                        now != com.example.zhengdao.baopu.consequence.CanaryBand.ofWire(r.after)
                    }
                    // 第五百六十八批 B 域①：判定阈值调整行（`threshold:` 前缀）⇒ 回滚＝把值退回
                    // 那行的 before（回滚也是一次调整行，闸下一问就用回退值；盘上已换新值 ⇒ 老实话
                    // false，`DecisionRollbacks.run` 对 false 不留 `rollback_of`）。
                    // 活体抽成 [rollbackThresholdRowNow]（502 同款）：本函数在冻结区，复杂度不许过墙。
                    r.evidence.startsWith(com.example.zhengdao.baopu.consequence.ConsequenceEvidence.THRESHOLD) ->
                        rollbackThresholdRowNow(r)
                    // 第五百六十八批 C 域①：工具白名单调整行（`whitelist:` 前缀）⇒ 回滚＝把键集退回
                    // 那行的 before（回滚也是一次调整行；盘上已换新值 ⇒ 老实话 false）。
                    // 活体抽成 [rollbackWhitelistRowNow]（502 同款）：本函数在冻结区，复杂度不许过墙。
                    r.evidence.startsWith(com.example.zhengdao.baopu.consequence.ConsequenceEvidence.WHITELIST) ->
                        rollbackWhitelistRowNow(r)
                    // 第五百六十八批 C 域②：路由调整行（`route:` 前缀）⇒ 回滚＝把路由偏好退回那行的
                    // before（回滚也是一次调整行；盘上已换新值 ⇒ 老实话 false）。活体抽成
                    // [rollbackRouteRowNow]（502 同款）：本函数在冻结区，走 else 分派而非新开 when 支，
                    // 净零不抬预算；depth: 等其余授权行由活体判前缀后仍走老实话 false。
                    else -> rollbackRouteRowNow(r)
                }

            // 其余（搜索范围／日记维护／评测／自治动作）没有统一回滚通道 ⇒ 老实返回 false。
            // 搜索范围为什么不在这里：198 的 ⑥① 把拨开关的写入点钉死在设置页一处，
            // 「读侧可见面只有那两片 UI」这条门禁不许控制器引 search 包 ⇒ 它记录为不可回滚，
            // 回滚动作＝点行跳回设置页拨回去。
            else -> false
        }

    /**
     * 撤销一条「免批写入」的技能（`skill_auto_write` 的回滚含义）。
     *
     * 只做两件既有动作的组合，不新开写口：`SkillStore.archive` 把正文改名
     * `.deleted-*`（原件字节不动）＋ 索引去行（`SkillRules.removeIndexLine` ＋
     * `PersonaFiles.applyProposal`）——与技能页「删除」同一条路（[softDeleteSkill] 的口径）。
     */
    private fun revokeAutoWrittenSkillNow(r: com.example.zhengdao.baopu.DecisionRecord): Boolean {
        val file = java.io.File(r.rollbackRef)
        if (!file.isFile) return false
        val key = r.evidence.removePrefix("skill:")
        val scope = key.substringBefore('/')
        val name = key.substringAfter('/', "").substringBefore('@')
        if (name.isEmpty()) return false
        val archived = com.example.zhengdao.baopu.SkillStore.archive(
            file,
            com.example.zhengdao.core.TimeFormats.fileStamp(),
        )
        if (archived !is com.example.zhengdao.baopu.SkillWriteResult.Written) return false
        val pf = com.example.zhengdao.baopu.BaopuRuntime.personaFiles(appCtx)
        val layer = if (scope == "global") {
            com.example.zhengdao.baopu.PersonaLayer.B_GLOBAL
        } else {
            com.example.zhengdao.baopu.PersonaLayer.C_PROJECT
        }
        val current = pf.read(layer).orEmpty()
        val edit = com.example.zhengdao.baopu.SkillRules.removeIndexLine(current, name)
        if (edit is com.example.zhengdao.baopu.SkillRules.EditResult.Ok) {
            return pf.applyProposal(
                com.example.zhengdao.baopu.PersonaProposal(
                    layer = layer,
                    current = current,
                    proposed = edit.newText,
                    reason = "决策中心回滚：撤销免批写入的技能（$name）",
                ),
            )
        }
        // 索引里本来就没有这一行 ⇒ 正文撤掉了也算撤成（没有假索引可去）
        return true
    }

    /** 归档件搬回正文位（复用技能页「恢复」那条唯一入口 [restoreArchived]）。 */
    private fun restoreRetiredSkillNow(r: com.example.zhengdao.baopu.DecisionRecord): Boolean {
        val archived = java.io.File(r.rollbackRef)
        if (!archived.isFile) return false
        val name = archived.parentFile?.name ?: return false
        val pf = com.example.zhengdao.baopu.BaopuRuntime.personaFiles(appCtx)
        val ws = workspaceRoot
        val gRoot = java.io.File(pf.globalFile().parentFile ?: ws, "")
        val scope = if (archived.absolutePath.startsWith(gRoot.absolutePath)) {
            com.example.zhengdao.baopu.SkillScope.GLOBAL
        } else {
            com.example.zhengdao.baopu.SkillScope.PROJECT
        }
        val target = java.io.File(archived.parentFile, com.example.zhengdao.baopu.SkillRules.SKILL_FILE)
        val row = ArchivedSkillRow(
            name = name,
            scope = scope,
            file = archived,
            target = target,
            relPath = archived.name,
            targetRelPath = com.example.zhengdao.baopu.SkillRules.SKILL_FILE,
            archivedAt = "",
        )
        return restoreArchived(row, ws, gRoot, pf) is ArchivedOutcome.Restored
    }

    /** 从回收站搬回原位（`原位=>回收站位` 一对一对；缺一半就不动）。 */
    private fun restoreArtifactsNow(r: com.example.zhengdao.baopu.DecisionRecord): Boolean {
        if (r.rollbackRef.isBlank()) return false
        val root = workspaceRoot
        return r.rollbackRef.split("；").filter { it.contains("=>") }.map { pair ->
            val orig = pair.substringBefore("=>")
            val trash = pair.substringAfter("=>")
            runCatching {
                val from = java.io.File(root, trash)
                val to = java.io.File(root, orig)
                if (!from.isFile || to.exists()) return@runCatching false
                to.parentFile?.mkdirs()
                from.renameTo(to)
            }.getOrDefault(false)
        }.let { results -> results.isNotEmpty() && results.all { it } }
    }

    /**
     * 抽检结论（「确认无误」／「判错了」）。
     *
     * 判错**就是**回归样本（`DecisionReview` 一行写全动作摘要＋`matrixVersion`＋`reasonCode`），
     * 219 的测试读 [com.example.zhengdao.baopu.DecisionReview.regressionSamples] 即可。
     */
    fun onDecisionRecordJudge(record: com.example.zhengdao.baopu.DecisionRecord, wrong: Boolean) {
        val entry = com.example.zhengdao.baopu.DecisionReview.entryOf(
            record,
            if (wrong) {
                com.example.zhengdao.baopu.DecisionRecord.VERDICT_WRONG
            } else {
                com.example.zhengdao.baopu.DecisionRecord.VERDICT_CONFIRMED
            },
            clock.nowMillis(),
        )
        val ok = com.example.zhengdao.baopu.DecisionReview.append(decisionLedgerRoot(), entry)
        decisionRecordVersion += 1
        decisionNote = BaopuNote(
            if (ok) {
                if (wrong) "已记为判错：回归样本已生成（${entry.matrixVersion}／${entry.reasonCode}）" else "已确认无误"
            } else {
                "抽检结论没记上（要不再点一次）"
            },
            if (ok) BaopuNoteLevel.Info else BaopuNoteLevel.Error,
        )
    }


    /** 回退的干活体（IO 线程跑）；返回「成没成 ＋ 给用户的一句话」，失败也要有声（不静默）。 */
    private fun revertSkillPromoteNow(name: String): Pair<Boolean, String> {
        val pf = com.example.zhengdao.baopu.BaopuRuntime.personaFiles(appCtx)
        val ws = workspaceRoot
        val gRoot = java.io.File(pf.globalFile().parentFile ?: ws, "")
        val resolved = SkillRules.resolveSkillFile(ws, gRoot, name)
            ?: return false to appCtx.getString(R.string.skill_promote_revert_missing, name)
        val body = runCatching { resolved.file.readText(Charsets.UTF_8) }.getOrNull()
            ?: return false to appCtx.getString(R.string.skill_promote_revert_missing, name)
        // 第六百四十三批 · 生产调用点③：**回放脚本**的「一键收回」走 ScriptEvo.revoke——
        // 只把状态头改回草稿、账上留一行 `promote_undo`，`回放.json` 一个字节不动（判据⑤）。
        // 纯文字技能仍走下面这条老路（207 的回退口径没改）。
        if (resolved.scope == MemoryScope.PROJECT &&
            com.example.zhengdao.baopu.evolution.script.ScriptEvo.isScript(ws, name)
        ) {
            val r = com.example.zhengdao.baopu.evolution.script.ScriptEvo.revoke(
                ws,
                gRoot,
                pf,
                name,
                clock.nowMillis(),
            )
            return r.ok to r.message
        }
        val newBody = com.example.zhengdao.baopu.SkillPromote.revertBody(body)
            ?: return false to appCtx.getString(R.string.skill_promote_revert_not_active, name)
        val rowScope = when (resolved.scope) {
            MemoryScope.PROJECT -> com.example.zhengdao.baopu.SkillScope.PROJECT
            MemoryScope.GLOBAL -> com.example.zhengdao.baopu.SkillScope.GLOBAL
        }
        val r = commitSkillDraft(
            row = SkillDraftRow(
                name = name,
                scope = rowScope,
                file = resolved.file,
                body = body,
                uses = com.example.zhengdao.baopu.SkillStore.usesOf(body),
                canPromote = false,
            ),
            newBody = newBody,
            stillDraft = true, // 索引行跟着回「草稿·未验证」标（判据：回退后索引标记复原）
            projectRoot = ws,
            globalRoot = gRoot,
            personaFiles = pf,
            backupStamp = com.example.zhengdao.core.TimeFormats.fileStamp(),
            reason = "决策中心回退为草稿",
        )
        return when (r) {
            is com.example.zhengdao.baopu.SkillWriteResult.Written -> {
                val audited = com.example.zhengdao.baopu.SkillPromote.auditRevert(
                    resolved.file,
                    if (rowScope == com.example.zhengdao.baopu.SkillScope.GLOBAL) "global" else "project",
                    name,
                    clock.nowMillis(),
                )
                if (!audited) {
                    com.example.zhengdao.core.RunLog.log("技能回退记录写入失败：$name")
                }
                true to appCtx.getString(R.string.skill_promote_reverted, name)
            }
            is com.example.zhengdao.baopu.SkillWriteResult.Rejected -> false to r.reason
        }
    }

    /** 动作结果的一句话（确认失败/重复等；给 UI 显示，5 秒后由 UI 清）。 */
    var pendingNote by mutableStateOf<String?>(null)
        private set

    // ── 确认制（刀 3 A 段） ──────────────────────────────────────────────

    /**
     * 文件改动确认卡（要动文件时出；批准/拒绝后清）。
     *
     * 两个来源：① 引擎的 [ConfirmRequest] 事件（在线挂起——活的卡）；
     * ② 构造时从 session 的 pending 列重建（430 起该组还带出处两列；进程被杀后重进——恢复的卡，
     * 见 [restoreConfirmCard]）。[confirmRestored] 记是哪一种，批准/拒绝
     * 据此走不同的引擎入口（活的等挂起苏醒；恢复的直接执行）。
     */
    var confirmCard by mutableStateOf<ConfirmRequest?>(null)
        private set

    /** 当前卡是重启重建的（没有活的挂起可苏醒）⇒ 批准/拒绝走恢复路径。 */
    private var confirmRestored = false

    // ── 第二百二十批 · 影响提示（只在上面那张卡里加一行小字）───────────────
    //
    // 三条纪律（派工单 §2.5，逐条对应下面这份实现）：
    // 1. **不新增卡**：这只是一个 String?，没有任何 UI 分支会因为它的存在多弹东西；
    // 2. **卡先出行后到**：预览在 `Dispatchers.IO` 上算，主线程立刻先把卡摆出来——
    //    算得慢/算炸了，用户看到的只是少一行字，不是少了那张卡；
    // 3. **可关**：`ImpactPrefs.get` 为 false ⇒ 这里直接返回，连算都不算（关掉＝与现在
    //    逐字节一致，负例「关掉开关仍有提示」的靶心）。
    //
    // 为什么钉 callId 而不是另开一个要到处清的字段：确认卡有 6 个置 null 的赋值点——
    // 批准（`approveConfirm`）、拒绝（`rejectConfirm`）、换会话三个入口（`newSession`／
    // `openSession`／`clearSessionView`）、引擎收尾（`pendingGone`：批准/拒绝/停止/超时
    // 由 `ConfirmFlow` 清行，卡随 refresh 消失）。另开一个字段就是六处清理点，漏一处就是
    // 「上一张卡的影响挂在这一张上」那种脏数据。这里只认「当前卡的 callId」，
    // 卡一换（或清空）这行自动失效。

    /** (callId, 要显示的那一行)；callId 与当前卡不符 ⇒ 当作没有。 */
    private var impactLineFor by mutableStateOf<Pair<String, String?>?>(null)

    /**
     * 第二百二十三批：判定理由那一行（`RiskMatrix` 的主判据人话，随 [ConfirmRequest] 回来）。
     *
     * 为什么和"影响那一行"分开存、显示时才合成：两件事的**来路与寿命不同**——
     * 理由是判定当场定的（同步、永远有），影响要去查盘（异步、可能算不出来/被开关关掉）。
     * 分开存 ⇒ 影响算得慢或算崩了，理由那一行照样在（卡上的"为什么问你"不许跟着丢）。
     */
    private var reasonLineFor by mutableStateOf<Pair<String, String?>?>(null)

    /**
     * 卡面要显示的那一行（null = 不显示任何东西）。
     *
     * 合成规则在 `RiskTell.cardLine`（都无 ⇒ 不摆；只有一件 ⇒ 就是它；都有 ⇒
     * 「原因｜影响」，超 30 字保原因）。两条都按 callId 对齐当前卡：卡一换，
     * 旧卡的两行自动失效（不多一个要清的字段）。
     */
    val confirmImpactLine: String?
        get() {
            val id = confirmCard?.callId ?: return null
            val reason = reasonLineFor?.takeIf { it.first == id }?.second
            val impact = impactLineFor?.takeIf { it.first == id }?.second
            return com.example.zhengdao.baopu.RiskTell.cardLine(reason, impact)
        }

    /**
     * 算影响（后台）——**只读、限时、失败即静默降级**。
     *
     * 时序：卡已出（[confirmCard] 已写）⇒ 这里慢慢算 ⇒ 算完回到主线程写 [impactLineFor]。
     * 用户若是抢在预览回来之前就点了批准，卡已经没了 ⇒ 那次写入自然没人看（不闪、不补）。
     */
    private fun queueImpactPreview(req: ConfirmRequest) {
        if (!com.example.zhengdao.baopu.ImpactPrefs.get(appCtx)) return
        val call = runCatching {
            com.example.zhengdao.baopu.agent.ToolCall(
                req.callId,
                req.tool,
                org.json.JSONObject(req.argsJson),
            )
        }.getOrNull() ?: return
        scope.launch {
            val line = withContext(Dispatchers.IO) {
                val facts = com.example.zhengdao.baopu.AndroidFacts.of(appCtx, workspaceRoot, db)
                val t0 = facts.nowMs()
                val impact = runCatching {
                    com.example.zhengdao.baopu.ImpactPreview.preview(call, facts)
                }.getOrNull()
                com.example.zhengdao.baopu.ImpactStats.record(facts.nowMs() - t0)
                if (impact == null) {
                    // 预览自己崩了：**不崩卡、不拦动作**，只当没有这一行（负例 7）
                    null
                } else if (impact.unknown) {
                    com.example.zhengdao.baopu.ImpactLine.UNKNOWN_TEXT
                } else if (com.example.zhengdao.baopu.RiskGate.tierOf(call) == 0) {
                    // R0 只读：即便意外出了卡，也不摆任何影响字（负例「R0 也显示」）。
                    // 第二百二十三批：档位改由矩阵给；`== 0`（只读）才不摆——R1 写工具
                    // 也会出卡（`permission==CONFIRM`），它的事实照样该给用户看。
                    null
                } else {
                    val text = com.example.zhengdao.baopu.ImpactLine.text(impact)
                    if (text != null) {
                        com.example.zhengdao.baopu.ImpactLedger.record(req.tool, text, shown = true)
                    }
                    // 227 §0.6：审计的唯一回灌——同类动作近 7 天被拒/判错 ≥3 次 ⇒ 一句聚合事实。
                    // 只读两本账（决策记录/抽检结论），失败静默；句子由 AuditHint 生成，
                    // 不列条目、不带时间/证据 id、不摊台账原文。
                    val historyHint = runCatching {
                        val root = com.example.zhengdao.baopu.DecisionLedger.installedRoot()
                            ?: return@runCatching null
                        com.example.zhengdao.baopu.AuditHint.lineFor(
                            call = call,
                            impact = impact,
                            records = com.example.zhengdao.baopu.DecisionLedger.read(root),
                            reviews = com.example.zhengdao.baopu.DecisionReview.read(root),
                            nowMs = clock.nowMillis(),
                        )
                    }.getOrNull()
                    // 注入限流：只对写/删/移动（tier>=2 已保证）；同一句 8 秒内只注一次。
                    // 聚合提示与影响提示共用这一格节流（historyHint 非空时优先）。
                    com.example.zhengdao.baopu.ImpactInject.noteFor(
                        call = call,
                        impact = impact,
                        historyHint = historyHint,
                    )?.let { com.example.zhengdao.baopu.ImpactMailbox.offer(it) }
                    text
                }
            }
            impactLineFor = req.callId to line
        }
    }

    // ── 题材与写法三卡（第一百九十批：建议→推荐→确认→批量产出）──────────────
    //
    // 分工：判据/候选池/查重/状态机全在 `baopu/TopicSuggest.kt`（纯函数，JVM 直测）；
    // 这里只做装配——读台账在 IO 线程、UI 按钮折成 FlowEvent、确认后逐篇驱动引擎，
    // 落盘与台账 append 复用 179 已合入的 BaopuLongformStore（不另造第二套路径）。
    // 红线：确认按钮按下之前零落盘零台账——状态机里只有 ConfirmWrite 能开写闸，
    // 用户文字对状态零副作用（「确认卡不被文字绕过」，沿御批卡口径）。

    /** 三卡流状态（null＝没在走；迁移只经 [TopicFlowRules.reduce]）。 */
    var topicFlow by mutableStateOf<TopicFlowState?>(null)
        private set

    /** 推荐档 id（流程开始时从本地偏好取定，整条流程稳定；「按推荐的来」用它）。 */
    var topicRecommendedStyleId by mutableStateOf<String?>(null)
        private set

    /** 确认卡要显示的落点（相对工作区根；开流程时在 IO 上算好，渲染期不读盘）。 */
    var topicDirRel by mutableStateOf("产物")
        private set

    /** 465：这一批题材的依据（人设／知识库／搜索）；只有过闸之后才有值。 */
    var topicCitations by mutableStateOf<List<Citation>>(emptyList())
        private set

    /** 465：卡面顶部「依据：…」那一行。 */
    var topicCitationLine by mutableStateOf<String?>(null)
        private set

    /** 465：闸拒时的提示（如「先读人设/知识库」）；非 null ⇒ 本次一张卡都不出。 */
    var topicCitationNote by mutableStateOf<String?>(null)
        private set

    // ── 第五百四十七批 · 产出卡（有依据才出卡；查询类不走这里）────────────────
    //
    // 实核：`OutputCards.push`（465 定的唯一出卡入口，依据闸在它里面）改前只有测试在调；
    // 465 的闸确实在 [topicStart] 跑，但那只挡住「开选题流」这一处，**对任何一张产出卡都没
    // 生效过**（docs/entry-coverage.md 把这条挂在 B 区）。本批把「产出」接上：一轮跑完、引擎认下
    // **真写出过文本文件**（`engine.roundArtifacts`——顶栏产物条与产物台账用的是同一份
    // 判据，本批不另立第二条「什么算产出」）⇒ 在这条链上收依据（人设／知识库／搜索），
    // 交界面过闸入卡区。**无依据 ⇒ 一张卡都不加**，只留一句人话（判据①）。
    //
    // 为什么这里只「发请求」不直接推卡：卡区状态（ResultCardState）跟着抱朴页走
    // （查询卡的唯一出口也在那一层），跨层直接改会把一份状态拆成两份——两份迟早不一致。

    /**
     * 一次「产出卡入库」的请求（纯数据）。
     *
     * @param id 单调号：界面消费完只清自己那条，迟到的旧请求不许抹掉新的
     * @param view 收依据时用的只读视图（「还在不在」由 [OutputCitationSources.exists] 拿它判）
     */
    data class ProduceCardOffer(
        val id: Long,
        val templateId: String,
        val values: Map<String, String>,
        val itemCount: Int,
        val citations: List<Citation>,
        val view: CitationSourceView,
    )

    var produceCardOffer by mutableStateOf<ProduceCardOffer?>(null)
        private set

    /** 产出卡没出成的原因（依据闸拒／模板读不出）；界面显示一行，下一轮覆盖。 */
    var produceCardNote by mutableStateOf<String?>(null)
        private set

    private var produceCardSeq = 0L

    /** 界面消费完一条请求。 */
    internal fun consumeProduceCardOffer(id: Long) {
        if (produceCardOffer?.id == id) produceCardOffer = null
    }

    /** 本地偏好（不联网）：上次成功落盘那套写法的 id。 */
    private val topicPrefs = appCtx.getSharedPreferences("baopu-topic", android.content.Context.MODE_PRIVATE)

    /**
     * 第二百零二批：本轮注入的口味档案＋范例（确认卡上那行「本次参考/避开」直接读它）。
     *
     * **每轮现算、绝不缓存**——`ExampleBank.injectFor` 每次都重读 `产物/口味档案.md` 与范例库，
     * 所以设置页删掉一条偏好，下一轮就按新的来（派工单负例 2 的结构保证）。
     */
    var tastePreview by mutableStateOf<TasteInjection?>(null)
        private set

    /** 批次里被禁区剔除的账（给便签/报告用；不做成 UI 列表，卡面只报条数）。 */
    private var tasteDropped: List<TasteDrop> = emptyList()

    /** 正在等收尾的那轮写作指令（收尾对账按它锚定是哪一篇）。 */
    private var topicPendingInstruction: String? = null

    /**
     * 发往引擎、还没收尾的用户文本队列（FIFO 对账用）。
     *
     * 为什么需要它：引擎是全局单活跃门、每轮只产出一条助手回复，但**光看消息位置
     * 分不清哪条回复回答哪条消息**（用户中途插话时，插话的回复可能排在我们指令的
     * 正文后面）。所以按发送顺序记账：每次 Settled 弹队首＝刚收尾那轮的用户文本，
     * 弹出来正好是我们的指令 ⇒ 这轮的文章就是它（单活跃门保证一轮一回复）。
     * 上限 32：正常聊天永远到不了；真到了说明对账早乱了，丢最老的比撑爆强。
     */
    private val topicRoundQueue = ArrayDeque<String>()

    /** 一次台账+产物目录扫描的结果（[topicScan] 在 IO 上装好）。 */
    private class TopicScan(
        val refs: List<TopicPublishedRef>,
        val productCount: Int,
        val dirRel: String,
    )

    // ── 资料库（A 段收料提问卡 / D 段导出 / 顶条统计）─────────────────────────

    /**
     * 收料提问卡（投递里有料时出；答完即清）。
     *
     * 卡由 [com.example.zhengdao.baopu.library.LibraryImport.card] 造（纯函数），
     * 壳层只负责出示与回收——**形状判据全在数据层**（AskUserCardRules），
     * UI 不自己发明选项（判据 §5.7）。
     */
    var askCard by mutableStateOf<AskUserCard?>(null)
        private set

    // ── 540 模糊唤回卡（只出信号不拦话）────────────────────────────────────
    //
    // 这句话像在找旧话 ⇒ 异步检索既有消息、出一张可跳原文的卡。判据全在
    // `baopu/recall` 纯层（触发／线索／次数账／提炼），这里只有出示与回收——
    // 同 askCard 一条纪律：卡是给用户点「跳原文」用的，不做判定、不改档。

    /** 模糊唤回卡（null = 没在出卡；新的一问会先收旧卡）。 */
    var recallCard by mutableStateOf<RecallCardView?>(null)
        private set

    /**
     * 533/702 的会话索引（懒建：第一次唤回才开 `search.db` 连接并让它的 DDL 自愈建表）。
     * 只由 [runVagueRecall] 在 IO 线程上取用；索引的维护（增量入库）在 533 的 `search` 里。
     */
    private val sessionIndex by lazy { sessionIndexPort(db, appCtx) }

    /** 收起唤回卡（点「收起」；下一句触发时也会自动收旧出新的）。 */
    fun dismissRecallCard() {
        recallCard = null
    }

    /**
     * 资料库动作的一句话结果（收料/导出；成功失败都明说，不静默）。
     *
     * 第六十一批 §2：带级别——进度（收料处理中…）8 秒自清，错误（选项对不上、
     * 什么都没做成、有件被拒）常驻到用户点掉。
     */
    var libraryNote by mutableStateOf<BaopuNote?>(null)
        private set

    /** 顶条防丢提醒要的两个数（[BackupStats.lastExportAt] ≤0 = 从没导出过）。 */
    data class BackupStats(val lastExportAt: Long, val unexported: Int, val total: Int)

    var backupStats by mutableStateOf(BackupStats(0L, 0, 0))
        private set

    /** 导出是否在跑（备份对话框按钮的禁用态；顶条「去导出」也看它）。 */
    var exportBusy by mutableStateOf(false)
        private set

    /**
     * 已出过卡（或已答过）的投递签名——防同一批料反复问。
     *
     * 签名 = 件数:文本字节:mtime 之和。用户答完（含「先不搬」）后签名不变就不再问；
     * 真往投递里丢了新文件 ⇒ 签名变 ⇒ 再问。没有签名机制，搬完那一刻投递还在
     * （搬＝复制进私有＋列待删除清单，不删源），卡会立刻重新弹出来。
     */
    private var deliverSignature: String? = null

    /** 首次搬原件进私有的一次性提示Flag（D 段第 2 条；记在库里，同一件事只提示一次）。 */
    private val noticeFirstMove = "first-move"

    /** 引擎可观察状态（直接透出 Compose State）。 */
    val engineState: kotlinx.coroutines.flow.StateFlow<RunState> get() = engine.state
    val engineStep: androidx.compose.runtime.State<Int> get() = engine.step
    val engineNotice: androidx.compose.runtime.State<String?> get() = engine.notice

    /** `ask_user` 的选项卡（输入栏上方那张卡）；null = 没有卡。 */
    val pendingChoice: com.example.zhengdao.baopu.agent.AskUserRequest? get() = engine.choice.value

    /** 用户点了一个选项。 */
    fun answerChoice(id: String) = engine.answerChoice(id)

    /** 用户提交了多问卡（第二百零三批；answers 以问题 id 为键，原样交引擎）。 */
    fun answerGroup(answers: Map<String, String>) = engine.answerGroup(answers)

    // ── 「这次学到」提案卡（第三十七批 B 段）─────────────────────────────
    //
    // 用户 2026-10-19 口径：**收尾才出卡、只出卡不落盘、点采纳才写、拒绝一字不动**。

    /**
     * 引擎收尾给的提案（null = 现在没有卡 / 全部不合格）。
     *
     * 第一百零三批 §B②：**前置校验在这里**——每条候选真跑 `SkillBodySelfCheck`
     * （[com.example.zhengdao.baopu.SkillRefine.learnPrecheckIssues]），不合格的
     * 不进卡（用户看不到采纳按钮＝「不出采纳卡」），只落一条审计（同一 id 同一套原因只记一次）。
     * 全都不合格 ⇒ 返回 null（不出空卡：空壳比没卡更像坏了）。
     */
    val learnProposals: List<com.example.zhengdao.baopu.SkillRefine.LearnProposal>?
        get() {
            val raw = engine.learn.value ?: return null
            val kept = raw.filter { p ->
                val issues = com.example.zhengdao.baopu.SkillRefine.learnPrecheckIssues(p)
                if (issues.isEmpty()) {
                    true
                } else {
                    auditLearnPrecheck(p, issues)
                    false
                }
            }
            return kept.ifEmpty { null }
        }

    /**
     * 第一百零三批 §B②：采纳/出卡前的前置校验（不合格 ⇒ 审计＋一句人话，返回 false）。
     *
     * 抽出来是为了让 [adoptLearn] 主路径保持「取基线 → 写盘」两行之内
     * （既有门禁 `BaopuLearnCardGuardTest` 用 12 行窗钉这点，别把它挤出去）。
     */
    private fun precheckOrRefuse(
        p: com.example.zhengdao.baopu.SkillRefine.LearnProposal,
        prefix: String = "这条候选本身不合格，没有写盘",
    ): Boolean {
        val issues = com.example.zhengdao.baopu.SkillRefine.learnPrecheckIssues(p)
        if (issues.isEmpty()) return true
        auditLearnPrecheck(p, issues)
        skillNote = BaopuNote("$prefix：${issues.joinToString("；")}", BaopuNoteLevel.Error)
        return false
    }

    /** 前置校验不过的候选已记过审计的键（id＋原因；同一套只记一次，不刷日志）。 */
    private val learnPrecheckAudited = java.util.Collections.synchronizedSet(HashSet<String>())

    /** 上一次「坏候选没给出」已经提示过的那批（同批只提示一次，不每轮重弹）。 */
    private var learnFilteredNoted: String? = null

    /**
     * 第一百零三批 §B②：坏候选**不出卡**，但用户要能看到一句人话原因。
     *
     * 只在收尾（Settled）看一次：引擎这一轮确实产了候选、且其中有过不了前置校验的，
     * 用既有的 `skillNote`（技能动作的一句话结果）说清是哪条、为什么——同一条不重复说。
     */
    private fun noteFilteredLearn() {
        val raw = engine.learn.value ?: return
        val bad = raw.mapNotNull { p ->
            val issues = com.example.zhengdao.baopu.SkillRefine.learnPrecheckIssues(p)
            if (issues.isEmpty()) null else p to issues
        }
        if (bad.isEmpty()) {
            learnFilteredNoted = null
            return
        }
        val sig = bad.joinToString("|") { (p, issues) -> p.id + ":" + issues.joinToString("；") }
        if (sig == learnFilteredNoted) return
        learnFilteredNoted = sig
        val (p, issues) = bad.first()
        skillNote = BaopuNote(
            "这次「学到」有 ${bad.size} 条没给出来（" +
                "${com.example.zhengdao.baopu.SkillRefine.nameOf(p)}：${issues.joinToString("；")}）" +
                "——修好再记，或直接告诉我要记什么。",
            BaopuNoteLevel.Error,
        )
    }

    /** 前置校验不过 ⇒ 一条审计（`[skill-body-selfcheck]` 锚，与 v2 自检同一个 grep 口）。 */
    private fun auditLearnPrecheck(
        p: com.example.zhengdao.baopu.SkillRefine.LearnProposal,
        issues: List<String>,
    ) {
        val key = p.id + "|" + issues.joinToString("；")
        if (learnPrecheckAudited.add(key)) {
            com.example.zhengdao.core.RunLog.log(
                "[skill-body-selfcheck] 采纳卡前置校验不过（${p.id}）：${issues.joinToString("；")}",
            )
        }
    }

    /** 用户点了「不记」⇒ 只把卡收起来，**一个字节都不写**。 */
    fun dismissLearn() {
        // 第五十七批 §1.3：整卡「不记」= 全部候选记成丢弃留痕（下轮提炼不再重复提）。
        engine.learn.value?.forEach { p ->
            recordSkillDecision(
                name = com.example.zhengdao.baopu.SkillRefine.nameOf(p),
                adopted = false,
                hash = com.example.zhengdao.baopu.SkillRefine.dedupeKeyOf(p),
                detail = null,
            )
        }
        engine.dismissLearn()
    }

    /**
     * 采纳一条 ⇒ **唯一落盘路径**：`SkillStore.plan` → `SkillStore.apply`
     * （写前先备份、进索引并标「草稿·未验证」）。没点采纳就什么都不写。
     */
    fun adoptLearn(id: String) {
        val list = engine.learn.value ?: return
        val p = list.firstOrNull { it.id == id } ?: return
        // 第一百零三批 §B②：卡上已经滤过一遍，这里再拒一次（卡可能过期/被旧版本填过）；
        // 拒在取基线之前、写盘之前（J7 的顺序不会被打乱）。
        if (!precheckOrRefuse(p)) return
        skillNote = BaopuNote("记下来中…", BaopuNoteLevel.Info)
        scope.launch {
            val name = com.example.zhengdao.baopu.SkillRefine.nameOf(p)
            // 第一百批 §1：基线必须**写盘之前**取（写完之后再读就是「采纳后」了，口径会反）
            val baseline = withContext(Dispatchers.IO) { postAdoptionBaseline(name) }
            val out = withContext(Dispatchers.IO) { writeLearnedSkill(p) }
            // 第五十七批 §1.3：采纳留痕（新草稿的 uses 头从 0 起算——试用期从采纳起算）
            recordSkillDecision(
                name = name,
                adopted = true,
                hash = com.example.zhengdao.baopu.SkillRefine.dedupeKeyOf(p),
                detail = null,
            )
            // 第一百批 §1：**真落了盘**才记采纳事件。判据用便签级别：writeLearnedSkill 只有
            // 「成」才给 Info，被门禁挡住/自检不过（含已回滚）一律 Error——那种情形等于没采纳。
            if (out.level != BaopuNoteLevel.Error) {
                withContext(Dispatchers.IO) {
                    val globalRoot = File(appCtx.filesDir, "抱朴记忆")
                    val projectRoot = com.example.zhengdao.baopu.BaopuRuntime.workspaceRoot(appCtx)
                    recordPostAdoption(
                        channel = com.example.zhengdao.baopu.PostAdoptionChannel.LEARN_CARD,
                        candidateId = p.id,
                        skillName = name,
                        file = skillFileOf(name, projectRoot, globalRoot),
                        baseline = baseline,
                    )
                }
            }
            skillNote = out
            engine.dismissLearn() // 采纳完就收卡，不重复写（收卡这里不记丢弃——上面记过采纳了）
        }
    }

    /** 卡片要用「已有技能名」判同名冲突（引擎出卡时的快照，纯展示用）。 */
    val learnExistingNames: Set<String> get() = engine.learnExistingNames

    /** 采纳前的三道门禁（危险指令／平台事实没标未实测／同名冲突），IO 线程现读，纯本地判断。 */
    private fun reviewBeforeWrite(
        p: com.example.zhengdao.baopu.SkillRefine.LearnProposal,
        root: java.io.File,
    ): com.example.zhengdao.baopu.SkillRefine.LearnReview {
        val existing = runCatching {
            com.example.zhengdao.baopu.SkillRules.projectSkillDir(root).listFiles()
                ?.filter { it.isDirectory }?.map { it.name }?.toSet() ?: emptySet()
        }.getOrDefault(emptySet())
        return com.example.zhengdao.baopu.SkillRefine.reviewLearn(p, existing)
    }

    /** 把卡上一条提案写成技能（草稿/转正式按卡上的建议）。 */
    private fun writeLearnedSkill(p: com.example.zhengdao.baopu.SkillRefine.LearnProposal): BaopuNote {
        val root = com.example.zhengdao.baopu.BaopuWorkspace.hostDir(appCtx)
        val pf = com.example.zhengdao.baopu.BaopuRuntime.personaFiles(appCtx)
        val globalRoot = java.io.File(pf.globalFile().parentFile ?: root, "")
        // C 段硬闸：卡上标红只是提示，**真落盘前再查一次**（卡可能已经过期）
        val review = reviewBeforeWrite(p, root)
        if (!review.ok) return BaopuNote("不能写：${review.summary}", BaopuNoteLevel.Error)
        val name = com.example.zhengdao.baopu.SkillRefine.nameOf(p)
        val proposal = com.example.zhengdao.baopu.SkillProposal(
            scope = com.example.zhengdao.baopu.SkillScope.PROJECT,
            name = name,
            body = com.example.zhengdao.baopu.SkillRefine.skillBodyFor(p),
            reason = "「这次学到」卡片采纳",
            draft = p.suggest != com.example.zhengdao.baopu.SkillRefine.Suggest.FORMAL,
        )
        val plan = com.example.zhengdao.baopu.SkillStore.plan(
            proposal,
            root,
            globalRoot,
            com.example.zhengdao.core.TimeFormats.fileStamp(),
        )
        plan.blocked?.let { return BaopuNote(it, BaopuNoteLevel.Error) }
        val layer = com.example.zhengdao.baopu.PersonaLayer.C_PROJECT
        // 第五十批：落盘**前**记快照（sha256 + 文件在不在）——回滚要核的就是这一刻
        val skillTarget = TargetSnapshot.of(plan.file, TargetKind.SKILL)
        val personaTarget = TargetSnapshot.of(pf.projectFile(), TargetKind.PERSONA)
        return when (val r = com.example.zhengdao.baopu.SkillStore.apply(plan, pf, pf.read(layer).orEmpty())) {
            is com.example.zhengdao.baopu.SkillWriteResult.Written -> {
                // 技能正文本身不在 v1 的 eval 覆盖内（现 10 例不测技能正文）；
                // 只有**索引（B/C 人设）被改**时，这份新索引才值得跑一次自检。
                if (r.indexUpdated) {
                    scheduleSelfCheck(
                        scene = "技能提案（索引已改）",
                        targets = listOf(skillTarget, personaTarget),
                    )
                }
                // 派工单 84 批 v1 适配项：main 上返回值从 String 改成 BaopuNote（信息便签）
                val written = BaopuNote(
                    "已记下：${r.file.name}" + (r.backup?.let { "（旧版备份：$it）" } ?: ""),
                    BaopuNoteLevel.Info,
                )
                // 第八十四批 v2：**正文级**自检（派工单 §0.1）。默认不跑（SelfCheckGate），
                // 跑了也不过是本地四条判据 + 失败回滚，不调模型、不要 key、不新增备份通道。
                val guarded = skillBodySelfCheck(
                    scene = "技能正文（${r.file.name}）",
                    target = skillTarget,
                    name = name,
                    file = r.file,
                ) ?: return written
                return when (guarded) {
                    is SkillBodyOutcome.FailedRolledBack -> BaopuNote(
                        "已写但自检不过（${guarded.reason}），已回滚（sha256 与落盘前一致）",
                        BaopuNoteLevel.Error,
                    )

                    is SkillBodyOutcome.RollbackFailed -> BaopuNote(
                        "已写但自检不过（${guarded.reason}），回滚也没成功：${guarded.paths.joinToString("、")}——请手动核对",
                        BaopuNoteLevel.Error,
                    )

                    SkillBodyOutcome.Passed -> written
                }
            }
            is com.example.zhengdao.baopu.SkillWriteResult.Rejected ->
                BaopuNote(r.reason, BaopuNoteLevel.Error)
        }
    }

    /**
     * 第八十四批 v2：技能正文自检（[SkillBodyGuard]）。返回 null = 闸门关着，没跑。
     *
     * 闸门默认关（[SelfCheckGate]）：调试构建/CI 开箱即跑，Release 要用户自己拨开关。
     */
    private fun skillBodySelfCheck(
        scene: String,
        target: TargetSnapshot,
        name: String,
        file: java.io.File,
    ): SkillBodyOutcome? {
        if (!SelfCheckGate.enabledNow(com.example.zhengdao.BuildConfig.DEBUG, appCtx)) return null
        val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return null
        // 第一百零三批 §B：`SkillStore` 落盘时给草稿前置了机器头（`<!-- status=draft uses=0 -->`），
        // 而结构自检把「第一个非空行」当标题 ⇒ 草稿永远判「缺标题段」、采纳永远回滚
        // （真机 EVO-D1 逐字如此）。机器头是纯注释、不是正文 ⇒ 喂判据前去掉它（判据本体不动）。
        val body = com.example.zhengdao.baopu.SkillRefine.contentWithoutMachineHeader(raw)
        val input = SkillBodyInput(
            name = name,
            body = body,
            backups = com.example.zhengdao.baopu.SkillStore.backupsOf(file).size,
            existed = target.existed,
        )
        return skillBodyGuard.execute(scene, target, input)
    }

    /**
     * 「在跑」的集合（第一千一百零七批抽出来：等终态要反复读，每次新建 Set 是白扔的分配）。
     *
     * 终态（`IDLE`／`ABORTED`／`DONE`）**不在**这里——[awaitEngineSettled] 等的就是
     * 它离开这个集合。集合少一个终态，等待就会永远等不到（判据 G7 咬这一条）。
     *
     * ⚠️ 放 companion 而不是实例属性：[busy] 是 public getter，[init] 块在本文件第 339 行，
     * 可能早于实例属性初始化就被问到「在不在跑」；实例 `val` 那时还是 null ⇒ 隐藏 NPE。
     * companion 在类加载期就绪，与实例构造顺序无关。
     */
    private companion object {
        val ENGINE_RUNNING_STATES = setOf(
            RunState.THINKING, RunState.ACTING, RunState.COMPRESSING, RunState.AWAIT_CONFIRM,
        )

        /** 等终态的轮询间隔（毫秒）：60ms 一次，3 秒窗口最多 50 次读——够快，也不烧 CPU。 */
        const val SETTLE_POLL_MS = 60L
    }

    /** 会话中（可停止）。 */
    val busy: Boolean get() = engineRunningNow()

    /**
     * 本会话还没开跑的排队条数（第一百一十七批：输入栏上方那一行）。
     *
     * 真源在引擎内存队列（同步可见），这里只是把 `QueueChanged` / `refresh` 的读数
     * 摊成 Compose 状态；**不是**另一本账，切会话/新会话都按引擎的读数重写。
     */
    var queuedCount by mutableIntStateOf(0)
        private set

    /**
     * 待生效插话（第一百七十六批 §2）：只给**当前会话**的积压露面。
     *
     * 引擎侧已按会话绑定（[com.example.zhengdao.baopu.agent.RunEngine.interjectionsFor]：
     * 换会话开会话丢弃上会话的），这里再按可见会话过滤一次——停了 A 去看 B 时，
     * B 的输入栏不该显示 A 的话。真源是引擎的 Compose 快照，不是第二本账。
     */
    val interjections: List<String>
        get() = engine.interjectionsFor(sessionId ?: -1L)

    /**
     * 撤销一条还没生效的插话（chip 上的 ×，或点 chip 文本＝撤回输入框改）。
     * 已注入（来不及了）时引擎如实返回 false，界面那条 chip 届时早已不在。
     */
    fun revokeInterject(text: String) {
        engine.revokeInterjection(text)
    }

    /**
     * 有「要人动手」的卡在 ⇒ 最近一轮不许收（十六批第一件 C 段：确认卡/问人卡/
     * 待过目候选卡都是要人点的东西，它们所在的轮收起来就是事故）。
     *
     * 口径说明：确认卡与问人卡跟着当前 run 走（[confirmCard] / [askCard]）；
     * 待过目候选（[pendingMemories]）本轮刚产、等用户点。刀 0b 的老候选
     * （[memoryCandidates]）可跨轮积压多日，**不**参与钉住——不然最近一轮
     * 永远收不起来；卡片本体渲染在消息流之外，本就不受收纳影响。
     */
    val actionCardsPresent: Boolean
        // 2026-10-18 修：这里原来还带着 `|| pendingMemories.isNotEmpty()`，与上面自己写的
        // 口径互相打架（候选卡渲染在消息流之外，钉住那一轮毫无意义），后果是**只要有一条
        // 没点的记忆候选，最近一轮就永远收不起来**——用户点的正是这句「干了几步点开后
        // 没法收回」。钉住只留给「跟当前 run 走」的两张卡。
        get() = confirmCard != null || askCard != null

    /**
     * 提炼游标（防同一轮双提炼）：记下「哪个会话、已经提炼到第几条用户消息」。
     *
     * 为什么需要：[EngineEvent.Settled] 每轮发一次，但同一会话里用户会连发多轮；
     * 没有游标就会把老用户的原话反复提炼（候选 id 含时间戳，body 去重能挡住一部分，
     * 但「这次学到什么」的自省会重复刷）。游标只认**新增**的用户消息。
     */
    private var refineMarkSession = -1L
    private var refineMarkUserCount = -1

    // ── 情景记忆（147）：Settled ⇒ 日记 upsert（结构化拼装，无模型文本）────────
    //
    // 与提炼游标同款手法：记「哪个会话、已经记到第几行 run_log」，只认基线之后
    // 的新增行——老历史不回填（日记从本功能落地后的新活动开始记，如实）。
    // 活动判据是**结构化**的（判据 3）：本轮有成功工具步（stepRows 增量里 ok=true）
    // 或有新增产物（engine.roundArtifacts），两者皆无 ⇒ 不记，闲聊不产生日记。

    private var diaryMarkSession = -1L
    private var diaryMarkSteps = 0

    /** 跑前基线：用户消息落库时标定（此刻 stepRows 还不含本轮）。 */
    private fun diaryMarkBeforeRun() {
        val sid = sessionId ?: return
        if (diaryMarkSession != sid) {
            diaryMarkSession = sid
            diaryMarkSteps = stepRows.size
        } else if (diaryMarkSteps > stepRows.size) {
            diaryMarkSteps = stepRows.size
        }
    }

    private fun diaryOnSettle() {
        val sid = sessionId ?: return
        if (diaryMarkSession != sid) {
            // 没经过本控制器跑前标定（如切回老会话后直接收尾）⇒ 只标定不回填。
            diaryMarkSession = sid
            diaryMarkSteps = stepRows.size
            return
        }
        val delta = stepRows.drop(diaryMarkSteps.coerceAtMost(stepRows.size))
        diaryMarkSteps = stepRows.size
        val okSteps = delta.count { it.ok }
        val newArtifacts = DiaryRules.sanitizeArtifacts(engine.roundArtifacts.value)
        if (!DiaryRules.hasActivity(okSteps, newArtifacts.size)) return // 判据 3：结构化无产出不记

        val now = clock.nowMillis()
        val date = DiaryRules.dateOf(now)
        // 157：日记根随记忆目录走 `<工作区>/记忆/日记/`（MemoryLayout 单一真源）。
        val wsRoot = BaopuRuntime.workspaceRoot(appCtx)
        val store = DiaryStore(MemoryLayout.memoryDir(wsRoot), db)
        val prev = store.loadDay(date).firstOrNull { it.id == DiaryRules.diaryId(sid, date) }
        // 当日累计（同会话同日多轮合并；provenance 六字段原样带回，见 mergeDailyEntry，
        // MEM-D1：原来 timeToMs 写 now，第二次起会被 amendGuard 全拒）。
        val entry = DiaryRules.mergeDailyEntry(
            prev = prev,
            id = DiaryRules.diaryId(sid, date),
            date = date,
            sessionId = sid,
            now = now,
            firstActivityAt = delta.firstOrNull()?.createdAt ?: now,
            okDelta = okSteps,
            failedDelta = delta.size - okSteps,
            newArtifacts = newArtifacts,
        )
        // 157 四步：①写前备份（App 私有 `filesDir/抱朴记忆/备份/` 快照，保留最近 N 份，
        // 不进工作区、模型只读）→ ②当日已有条目走 **amend**（provenance 六字段闸：
        // id/date/sessionId/timeFromMs/createdAt 不许改；首条走 upsert）→ ③索引增量替换
        // ＋ 全量重建（文件是真相，索引只是加速）→ ④收尾维护。
        runCatching {
            MemoryBackup(MemoryLayout.memoryBackupDir(appCtx.filesDir))
                .snapshot(MemoryLayout.memoryDir(wsRoot), now)
        }.onFailure {
            com.example.zhengdao.core.RunLog.log(
                "抱朴日记：写前备份失败 ${it.javaClass.simpleName}: ${it.message}（仍继续写日记）",
            )
        }
        val res = if (prev != null) store.amend(entry) else store.upsert(entry)
        if (res.ok) {
            DiaryIndexStore(db).replace(entry)
            store.rebuildIndex()
            // 147 ②：收尾顺手维护（浓缩/归档/清理）——判据在 DiaryRecall（纯函数），
            // 失败不阻塞会话收尾（try/catch ＋ 运行日志，同 MemoryStore 既有风格）。
            runCatching { store.maintain(now) }
                .onFailure {
                    com.example.zhengdao.core.RunLog.log(
                        "抱朴日记：维护失败 ${it.javaClass.simpleName}: ${it.message}",
                    )
                }
        } else {
            com.example.zhengdao.core.RunLog.log("抱朴日记：$res.reason")
        }
    }

    /** 待过目候选的进程内上限（UI 同屏放得下 3 张；超了先到先得，截断记日志）。 */
    private val maxPending = 6

    // ── 技能沉淀（第十九批）：封卷提炼的提案，等用户在确认卡上拍板 ──────────

    /**
     * 技能索引提案（PersonaProposal，layer=B/C，PENDING）：封卷提炼与启动补算产出，
     * 用户「采纳」⇒ 走 [PersonaFiles.applyProposal] 落盘（唯一合法写盘口，K4）；
     * 「丢弃」⇒ 只从列表移除（本来就是内存态，没有文件可删）。
     */
    var pendingSkillProposals by mutableStateOf<List<com.example.zhengdao.baopu.PersonaProposal>>(emptyList())
        private set

    /**
     * 技能动作的一句话结果（上限拒绝 / 写盘失败 / 记下来中…／已记下）——
     * 第六十一批 §2：出错那一档常驻、点掉才清，进度那一档仍是 8 秒自己走。
     */
    var skillNote by mutableStateOf<BaopuNote?>(null)
        private set


    // ⚠️ 这两行必须声明在 init **之前**：init 里的 refresh() → restoreCompression()
    // 会写 compressionNote；Kotlin 按声明顺序初始化属性，声明在后面时委托对象还是 null
    // ⇒ 进程重进时（库里有压缩记录）一开抱朴页就 NPE 崩（2026-10-18 真机 T2 抓出）。
    /** 已压缩一条的展示数据（界面细条用；null = 还没压过，不显示）。 */
    var compressionNote by mutableStateOf<CompressionNote?>(null)
        private set

    /** 界面细条的数据（条数 + 摘要全文）。 */
    data class CompressionNote(val count: Int, val summary: String)

    /**
     * 全会话的 run_log 活动行（十六批第一件 · 步骤卡汇总行的数据源）。
     *
     * 只读：引擎照旧自己写 run_log，壳层只 SELECT；轮窗口切片与汇总判据
     * 全在 [BaopuMessageList.kt] 的纯函数里（J1–J7 JVM 直测）。
     */
    var stepRows by mutableStateOf<List<BaopuStepRow>>(emptyList())
        private set

    // ── 本轮用量 ＋ 本轮产物（第三十八批 A/B 段）──────────────────────────

    /**
     * 本轮的用量账（累计 ＋ 每步明细）——顶栏跑马灯「本轮用量」的唯一数据源。
     *
     * 三个数都在 [accumulateUsage] 里长（**纯函数，JVM 直测 A1/A2/A4**），控制器只做
     * 「收到 ⇒ 换一份 state」这一件事。为什么不是从 `stepRows` 反推：run_log 的
     * `latency_ms` 是**工具**耗时，模型那几步花了多久与 token 数都不在那条 SELECT 里。
     *
     * 线程：写它的是 `engine.onUsage` 回调，跑在 `zd-baopu-run` 上——`mutableStateOf`
     * 可跨线程写（本仓既有口径），所以回调体里不改别的、不读盘、不起线程（判据 A6）。
     */
    var roundUsage by mutableStateOf(emptyRoundUsage())

    /** 顶栏「玄览正在干什么」那一行（2026-10-19）；`Settled` 时清空。 */
    var browserActivity by mutableStateOf<String?>(null)

    /**
     * 本轮有没有调过工具（169 §3「不通知每条普通回复」）。
     *
     * 普通问答不产生 [EngineEvent.ToolCallVisible]；只有真的跑了工具/子 Agent 才算长任务。
     * `Settled` 后清零，排队中的下一轮从干净状态起算。
     */
    private var roundUsedTools = false

    /** `临时/` 还剩几个文件（收尾时由引擎事件告知）。 */
    var scratchLeft by mutableIntStateOf(0)
        private set

    /**
     * 本轮够格的文本产物（相对路径，写入顺序）。
     *
     * 引擎那份 [com.example.zhengdao.baopu.agent.RunEngine.roundArtifacts] 的只读透传：
     * 组合里读它会随引擎写入自动重组（同一个 `mutableStateOf`，别再抄一份进控制器——
     * 抄一份就有两个真源，产物行会比实际落盘慢一拍）。
     */
    val roundArtifacts: List<String> get() = engine.roundArtifacts.value

    // ── 第三百一十七批：每轮结束那**一行**验收结论（人话层上屏）────────────────
    //
    // 判定不在这里：三态是引擎收工那一步由 332 判据表算好的（`RunEngine` →
    // `VerifyNarrative.fromContract`），这里只把那一行**收进台账**、把按钮**接到真去处**。
    // 台账与"一轮最多一行"的状态机在 [VerifyLines]（判据②的唯一落点），本层不判
    // "要不要再起一行"——那是结构上就不可能的分支。

    /** 本会话每一轮的那一行结论（锚＝该轮用户消息的库 id；换会话一起清）。 */
    var verifyLines by mutableStateOf<List<VerifyRow>>(emptyList())
        private set

    /**
     * 本轮用户那条消息的库 id＝结论的锚。
     *
     * 只从 [EngineEvent.MessagePersisted]（role=user）取——**不猜、不从消息流反推**：
     * 引擎落库那一刻给的就是渲染层 [BaopuRound.userMessageId] 用的那个 id，两头同源，
     * 结论才挂得对轮。
     */
    private var lastUserMessageId = 0L

    /**
     * 本轮真实命中的失败类别（派工单 §二 那两类）＋它发生在哪一页。
     *
     * 读数是工具回执本身（[VerifyNarrative.failureKindOf] 只认 224 的 `needsHumanClick`
     * 那一格与玄览器件族的 `ok=false`），多次调用取最强的一条；`Settled` 后清零。
     */
    private var roundFailureKind: VerifyFailureKind? = null
    private var roundFailurePlace: String? = null
    private var roundFailureUrl: String? = null

    /** 现在点开的是哪个产物（null = 查看器没开）。只读查看器自己不开，由产物行点片写。 */
    var viewingArtifact by mutableStateOf<String?>(null)
        private set

    fun openArtifact(relPath: String) {
        viewingArtifact = relPath
    }

    fun closeArtifact() {
        viewingArtifact = null
    }

    /**
     * 回到「本轮还没有用量」的样子（判据 A4 的落点）。
     *
     * 三件事一起做：清累计与每步列表、请引擎清产物视图、关掉还开着的查看器。
     * 调用时机 = **新开一轮**（[send]）与**换会话**（[newSession] / [openSession] /
     * [clearSessionView]）——后三个是顺手补的：上个会话的「本轮用量」赖在顶栏
     * 跑马灯上，切过去就能看到一串不属于这个会话的数，那是假账。
     */
    private fun resetRoundUsage() {
        roundUsage = emptyRoundUsage()
        engine.clearRoundArtifactView()
        viewingArtifact = null
    }

    init {
        engine.onEvent = { ev -> onEngineEvent(ev) }
        // 第三十八批 A 段：把「每步拿到 usage 就回调一次」挂到本轮用量账上。
        // 判据 A6 钉的就是**这个 lambda 的实现体**：它跑在 `zd-baopu-run` 线程上，
        // 里面只许改 `mutableStateOf`——出现 `File(`／`Thread(`／`Dispatchers` 就是
        // 拿后台线程读盘或另起线程（BaopuCostAndArtifactsTest 的 A6 用源码级用例拦它，
        // 并配判别器自证：往体里塞一行 `File("x").readText()` 必须报红）。
        //
        // 三列**照抄可空**（null = 服务端没测到）：不在这里 `?: 0` 把它坐实成 0，
        // 显示层（usageTotalLine / usageDetailLines）自己会跳过没读到的那一项。
        // `?.toLong()` 只是类型口径：LlmUsage 是 Int?（各家返回的都是 32 位内的 token 数），
        // 而累计账用 Long——单步永远不溢出，累加到几十万轮也不会。
        engine.onUsage = { s ->
            roundUsage = accumulateUsage(
                roundUsage,
                BaopuUsageRow(
                    step = s.step,
                    tokensIn = s.usage.promptTokens?.toLong(),
                    tokensOut = s.usage.completionTokens?.toLong(),
                    cacheHit = s.usage.cacheHitTokens?.toLong(),
                    elapsedMs = s.elapsedMs,
                ),
            )
        }
        refresh()
        // 进程重启后重建确认卡（派工单 §3.3：pending_tool 非空 ⇒ 卡还在）
        restoreConfirmCard()
        // 进程重启后把压过的摘要与跳过列表塞回引擎（第十三批 C 段：不然等于白压）
        restoreCompression()
        // 第十九批：封卷自检补算（K6）——closed_at 有、refined_at 没有的会话补提炼一次
        selfCheckUnclosedSessions()
        // 进页面先看投递有没有料（A 段：扫投递 → 一次 ask_user）与顶条的两个数
        checkDeliver()
        refreshBackupStats()
    }

    /**
     * 进程重启后恢复压缩（第十三批 C 段 · 派工单 §4.3）：`compression` 表里有本会话
     * 最近一条记录 ⇒ 摘要与跳过列表一起塞回引擎，界面细条也照这条渲染。
     *
     * **没有就什么都不做**（现状不变）——新会话本来就没压过，不许凭空显示「已压缩」。
     */
    private fun restoreCompression() {
        val sid = sessionId ?: return
        val rec = runCatching { SessionCompressionStore(db).latest(sid) }.getOrNull() ?: return
        engine.restoreCompression(rec.summary, rec.compressedIds.toSet())
        compressionNote = CompressionNote(count = rec.compressedIds.size, summary = rec.summary)
    }


    /**
     * 进程重启后重建确认卡（T3 的第一半）：session 的 pending 列（工具名）非空 ⇒ 造一张卡。
     *
     * 三格的合成判据在 [BaopuConfirmRestore]（第七十二批抽出的纯函数）：
     * summary 由工具名＋参数**重新生成**（与在线出卡同一个函数，不落库；
     * callId 合成 `restored-<pending_at>`，稳定）；参数坏 JSON ⇒ 摘要照给。
     */
    private fun restoreConfirmCard() {
        val sid = sessionId ?: return
        val row = pendingStore.load(sid) ?: return
        // 1286：已执行过的卡不再出给人工点——点了就会走 approverestored 再执行一次。
        // 有锚就只留一行人话日志（"能看出它执行过"），不建卡、不置 confirmRestored。
        if (!ExecutedAnchor.shouldRestoreCard(row)) {
            val line = ExecutedAnchor.lineOf(ExecutedAnchor.stateOf(row))
            com.example.zhengdao.core.RunLog.log("抱朴确认：$line，恢复时不另出卡")
            return
        }
        // 三格合成在 BaopuConfirmRestore（第七十二批抽出的纯函数，坏 JSON 也不抛）
        // 组5：给根 ⇒ 摘要里的路径与在线出卡同一口径（相对工作区显示）
        confirmCard = BaopuConfirmRestore.card(row, workspaceRoot)
        confirmRestored = true
    }

    /** 确认卡：批准（恢复卡走引擎的恢复执行；活卡走挂起苏醒）。 */
    fun approveConfirm() {
        val card = confirmCard ?: return
        val sid = sessionId
        confirmCard = null
        if (confirmRestored && sid != null) {
            engine.approveRestoredPending(sid)
        } else {
            engine.resumeWithApproval(card.callId, approved = true, note = null)
        }
    }

    /** 确认卡：拒绝（不执行；回灌「用户拒绝」，对话继续）。 */
    fun rejectConfirm() {
        val card = confirmCard ?: return
        val sid = sessionId
        confirmCard = null
        if (confirmRestored && sid != null) {
            engine.rejectRestoredPending(sid, card.summary)
        } else {
            engine.resumeWithApproval(card.callId, approved = false, note = null)
        }
    }

    /** 确认等待期间App进后台（屏幕生命周期报给引擎：前台计时暂停）。 */
    fun onScreenPause() = engine.noteConfirmBackground()

    /** 确认等待期间App回前台（前台计时继续）。 */
    fun onScreenResume() = engine.noteConfirmForeground()

    // 第一百一十七批：图片路径**不再**停在控制器这一格（单格排在队列里会串图：
    // 用户连发两条、各自带图，事件回来时全挂到最后一条上）。现在路径随每条
    // QueuedTurn 走，引擎落库后在 MessagePersisted.imageRelPaths 里带回；
    // 事件处理直接按 messageId 补 part（线程纪律不变：apply 恒在主线程）。

    /**
     * 第五百零二批 · 自动 C「粘贴即解析」的落账口（从 ``send()`` 抽出来，见下方接管说明）。
     * 纯读文本、零网络、零拦截：只决定要不要在日志里记一行解析结果。
     */
    private fun logPasteParse(text: String) {
        com.example.zhengdao.baopu.mcp.McpPasteRule.singleUrl(text)?.let { parsed ->
            com.example.zhengdao.core.RunLog.log(
                if (parsed.invalid == null) {
                    "[mcp] 粘贴即解析：单个地址（${parsed.url.length} 字）→ 名称「${parsed.name}」· ${parsed.transportHint}"
                } else {
                    "[mcp] 粘贴即解析：形状像地址但不许可（${parsed.url.length} 字），不自动处理"
                },
            )
        }
    }

    /**
     * 第五百一十三批：对话里带着令牌形单词 ⇒ 提示一次「这会留在对话记录里」。
     * 不拦截、不落库、不记内容（判定在 McpClipboardToken，进程内只提示一次）；
     * 抽成小函数与 502 同一口径——send() 的圈复杂度一格不加。
     */
    private fun hintTokenInChat(text: String) {
        if (!com.example.zhengdao.baopu.mcp.McpClipboardToken.shouldHintChatToken(text)) return
        engine.showNotice(appCtx.getString(R.string.baopu_mcp_clipboard_chat_hint))
    }

    /**
     * 第五百一十六批：许愿回合（拦截命中后的整段抽出来——send() 的圈复杂度顶着 15，
     * 本批只许「不往 UI 区加债」，与 502 抽 logPasteParse 同一口径）。
     * IO 在 WishFlow 内部落 Dispatchers.IO；通知回主线程贴（scope 是 Main）。
     */
    private fun wishTurn(text: String) {
        scope.launch {
            com.example.zhengdao.baopu.wish.WishFlow.onUserSend(appCtx, text)?.let {
                engine.showNotice(it)
            }
        }
    }

    /**
     * 第一千三百二十五批 · 对话补卡接线（[send] 唯一调用点）。
     *
     * 作品／角色从 1249/1255 的同一套上下文缝读；任一是 null／空 ⇒ 直接返回，
     * **连 onUtterance 都不调**（派工单「拿不到上下文就不调」）。磁盘 IO 走 Dispatchers.IO，
     * 一行 hint 回主线程贴；捕获失败只落日志，绝不拦这句话进引擎。
     */
    private fun chatCardTurn(text: String) {
        val ctx = com.example.zhengdao.baopu.state.chatcard.ChatCardWiring.contextOf(
            com.example.zhengdao.baopu.calibration.WorkScopeSelection.current(),
            com.example.zhengdao.baopu.calibration.WorkScopeSelection.currentRole(),
        ) ?: return
        val asOf = java.time.Instant.ofEpochMilli(clock.nowMillis())
            .atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()
        val turnId = "s${sessionId ?: 0}#${chatCardSeq.incrementAndGet()}"
        val root = workspaceRoot
        scope.launch(Dispatchers.IO) {
            runCatching {
                com.example.zhengdao.baopu.state.chatcard.ChatCardWiring.capture(root, ctx, text, asOf, turnId)
            }.onSuccess { out ->
                out.hint?.let { line -> main.post { engine.showNotice(line) } }
            }.onFailure { e ->
                com.example.zhengdao.core.RunLog.log("对话补卡：捕获失败 ${e.javaClass.simpleName}: ${e.message}")
            }
        }
    }

    /** 1325 · 启动识别：卡已写、账本回执未落的批次不能静默当成功，提示作者二选一。 */
    private fun chatCardScanUnfinished() {
        scope.launch {
            val batches = withContext(Dispatchers.IO) {
                val ctx = com.example.zhengdao.baopu.state.chatcard.ChatCardWiring.contextOf(
                    com.example.zhengdao.baopu.calibration.WorkScopeSelection.current(),
                    com.example.zhengdao.baopu.calibration.WorkScopeSelection.currentRole(),
                ) ?: return@withContext emptyList()
                com.example.zhengdao.baopu.state.chatcard.ChatCardFlow.unfinished(workspaceRoot, ctx)
            }
            if (batches.isEmpty()) return@launch
            // 1343：同一份识别结果，除了那行提示另存结构化读数——界面据此逐批挂两个按钮。
            chatCardRecoveryBatches = batches.map {
                ChatCardRecoveryBatch(it.batchId, it.planned, it.fields)
            }
            chatCardUnfinishedHint = "对话补卡有 ${batches.size} 批未完成（卡已写、回执未落）：" +
                batches.joinToString("、") { it.batchId } + "。请选「按卡为准」或「按账本回滚」。"
            engine.showNotice(chatCardUnfinishedHint!!)
        }
    }

    /** 二选一之一：按卡为准——账本 planned 追认 applied，卡一个字节不动。 */
    fun chatCardAdopt(batchId: String) = chatCardRecover(batchId, com.example.zhengdao.baopu.state.chatcard.RecoveryChoice.ADOPT_CARD)

    /** 二选一之二：按账本回滚——卡上仍是计划值的格清回去，账本 planned 标 undone。 */
    fun chatCardRollback(batchId: String) = chatCardRecover(batchId, com.example.zhengdao.baopu.state.chatcard.RecoveryChoice.ROLLBACK_LEDGER)

    private fun chatCardRecover(
        batchId: String,
        choice: com.example.zhengdao.baopu.state.chatcard.RecoveryChoice,
    ) {
        scope.launch(Dispatchers.IO) {
            val ctx = com.example.zhengdao.baopu.state.chatcard.ChatCardWiring.contextOf(
                com.example.zhengdao.baopu.calibration.WorkScopeSelection.current(),
                com.example.zhengdao.baopu.calibration.WorkScopeSelection.currentRole(),
            ) ?: return@launch
            val asOf = java.time.Instant.ofEpochMilli(clock.nowMillis())
                .atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()
            val out = com.example.zhengdao.baopu.state.chatcard.ChatCardFlow.recover(
                workspaceRoot, ctx, batchId, asOf, choice,
            )
            // 1343：重扫一次，把还剩的批次同步给界面（全处理完 ⇒ 空表 ⇒ 恢复卡自然消失）。
            val remaining = com.example.zhengdao.baopu.state.chatcard.ChatCardFlow.unfinished(workspaceRoot, ctx)
            main.post {
                // 回执仍走引擎那一行（1325 原样保留），另存一份结构化回执给恢复卡的回执行。
                engine.showNotice(out.hint ?: "恢复没给回执")
                chatCardRecoveryReceipt = out.hint
                chatCardRecoveryBatches = remaining.map {
                    ChatCardRecoveryBatch(it.batchId, it.planned, it.fields)
                }
                chatCardUnfinishedHint = if (remaining.isEmpty()) null else "还有 ${remaining.size} 批对话补卡未完成"
            }
        }
    }

    /**
     * 第六百四十七批：一轮 L1 漏斗读数（**唯一**接线点，与调解器同一道、同一理由：
     * send 是「用户亲口说一句话」的唯一入口）。判定纯、IO 壳里走 Dispatchers.IO；
     * 只记读数不拦消息——这句话后面照常进引擎（装配改动留给后续单，判据⑤）。
     * L2 轮（同批续刀）：L1 读数之后**同一协程顺序**接 L2 一枪——previousRoute 取 L1
     * 更新前的值（重算的 L1 判定与 L1 壳必同：纯函数同输入同输出）；L1 命中则 L2 只记跳过账，
     * 未命中才开便宜一枪；超时/失败一律回退 L1 记 warning，整轮不崩（工单⑤）。
     */
    private fun funnelReadTurn(text: String, attachments: List<BaopuAttachments.Saved>) {
        val sid = (sessionId ?: com.example.zhengdao.baopu.MediatorWiring.NO_SESSION).toString()
        val hasImage = attachments.any { it.isImage }
        scope.launch {
            val prevRoute = com.example.zhengdao.baopu.funnel.FunnelRead.snapshot()[sid]
            com.example.zhengdao.baopu.funnel.FunnelRead.onUserTurn(sid, text, hasImage, workspaceRoot)
            val provider = com.example.zhengdao.baopu.eval.RuntimeEval.providerOf(appCtx)
                .takeIf { com.example.zhengdao.baopu.eval.RuntimeEval.unusableReason(it) == null }
            com.example.zhengdao.baopu.funnel.FunnelL2Read.onUserTurn(sid, text, hasImage, workspaceRoot, prevRoute, provider)
        }
    }

    /**
     * 发送（首次自动建会话）。
     *
     * 第一百一十七批起**不再「忙就丢」**：本会话跑着 ⇒ 进该会话 FIFO 队列；
     * 别的会话占着全局单活跃门 ⇒ 明确拒绝（原文留在输入框）。
     *
     * @return 引擎接没接（Composer 据此决定清不清输入框）：
     *   [SendAcceptance.STARTED] 立刻开跑；[SendAcceptance.QUEUED] 已排队；
     *   `false` = 拒绝（原因由引擎 notice 显示）。
     * @param attachments 本轮附件（Composer 传来）。**只挑 `isImage` 的落 image part**；
     *   非图片附件仍只出现在文本 hint 里（本轮不做文件块）。
     */
    fun send(text: String, attachments: List<BaopuAttachments.Saved> = emptyList()): Boolean {
        if (text.isBlank()) return false
        // 第五百零二批 · 自动 C「粘贴即解析」：整句话恰好是一个地址 ⇒ 落一行解析账
        // （名称/传输候选）。**零网络、零拦截**：消息照常进引擎，模型看到的是原话。
        // 蓝总管验收接管（2026-11-07）：原样内联把 send() 的圈复杂度顶过 15，落进**冻结 UI 区**
        // 多出 1 条（126 > 125，闸红）。抽成小函数——本批只许「不往 UI 区加债」。
        logPasteParse(text)
        // 第五百一十三批：这句话里若带令牌形，提示一次「会留在对话记录里」（纯提示，不拦不存）。
        hintTokenInChat(text)
        // 第二百五十八批 W1：调解器的**唯一**接线点——每轮用户输入在这里过一道。
        // 放在所有分支之前（含插话与题材流）：插话也是用户说的一句话，档位该跟着换；
        // 别在 resume/retry/editUser 上再补一次——两处换档会让档位乱跳（派工单负例⑥）。
        // 模型上一轮的回复从内存里的消息列表取（不额外查库）；档位只活在进程内，不落盘。
        com.example.zhengdao.baopu.MediatorWiring.onUserTurn(
            userText = text,
            modelText = lastNonUserPartText(messages),
            sessionId = sessionId ?: com.example.zhengdao.baopu.MediatorWiring.NO_SESSION,
            now = clock.nowMillis(),
        )
        // 第一千三百二十五批 · 对话补卡的唯一生产接线点：每轮用户话后捕获一次。
        // 作品／角色从 1249/1255 的同一套上下文缝读；拿不到时 chatCardTurn 直接不调捕获。
        // 这里只加一行普通调用（不给 send 增加圈复杂度）；磁盘 IO 与提示都在壳层小函数里。
        chatCardTurn(text)
        // 第五百零七批收口 §二：本轮三数（问卡 N／被压 M／必问 K）跟调解器的回合同源同清——
        // send 是 onUserTurn 的唯一调用点，beginTurn 只许在这里调（别处清会让守恒对不上）。
        com.example.zhengdao.baopu.agent.AskGovernance.beginTurn()
        // 第六百四十七批：能力路由漏斗 L1 读数（每轮一行，**只记不装**——判据④⑤：
        // 判定在 FunnelL1Rules 纯函数、IO 在壳层 scope 里异步走，这句话照常进引擎。
        funnelReadTurn(text, attachments)
        // 第四百四十一单：一句话值守触发（**唯一**接线点，与调解器同一道、同一理由：
        // 点通知走深链、点问卡按钮走 engine.answerChoice——都不经过 send，天然不触发
        // 隐式解除；网页内容/工具返回值根本没有一条道能进触发层）。放在所有分支之前：
        // 插话、题材流都是用户亲口说的一句话，进场/出场/反问的判定不该被拦在门外。
        // 判定与执行都在壳层 scope 里异步走（IO 落 Dispatchers.IO），不拦这句话进引擎。
        scope.launch {
            val plan = com.example.zhengdao.unattended.UnattendedChatTrigger.onUserSend(
                ctx = appCtx,
                text = text,
                nowMs = clock.nowMillis(),
            )
            plan.noticeLine?.let { engine.showNotice(it) }
        }
        // 540 模糊唤回（**唯一**接线点，与 441 同一道同理由）：这句话像在找旧话 ⇒
        // 异步出一张可跳原文的召回卡。只出卡：不拦话、不改档，引擎照常跑。
        runVagueRecall(text)
        // 第二百零五批：复盘话术 ⇒ 本地跑反思器（IO 单飞，不拦这句话进引擎——
        // 复盘结果以技能页候选卡＋便签给出，引擎照常聊天）。
        if (ReflectionTrigger.isReviewRequest(text)) runReflectionNow()
        // 第一百九十批：题材触发词 ⇒ 本地开三卡流（建议→推荐→确认），不进引擎。
        // 确认前零落盘零台账；确认后才逐篇驱动引擎写作（落盘走 179 的出口）。
        // WRITING 中不拦：批量正在跑，重开建议卡会搅批次，文字照常进引擎当聊天。
        if (TopicSuggest.isTopicRequest(text) && topicFlow?.phase != TopicFlowPhase.WRITING) {
            topicStart()
            return true
        }
        // 第五百一十六批：许愿触发词 ⇒ 本地进许愿流水线（与题材流同一房型：判定在壳层、
        // 不进引擎；规格候选经通知上屏，回「许愿确认 <编号>」挑验收——零新增 UI）。
        // 灰度并轨 506：登记档（CanaryCapability.WISH_PIPELINE）是关闭档时不拦，当普通聊天放行。
        if (com.example.zhengdao.baopu.wish.WishFlow.intercepts(text)) {
            wishTurn(text)
            return true
        }        // 第二十四批 C 段：同一批判据喂给引擎——**只传相对路径**，读盘在引擎线程里做
        // 第一百七十六批：运行中发送 ＝ 插话（下一安全点生效，不停止、不进回合队列）。
        // 只走**纯文字**：带附件的消息照旧进回合队列——图要随消息落 image part，
        // 插话通道只带文本（hint 里的相对路径模型能自己 read_file，但 image part
        // 补不上；硬塞等于把「带图」静默降级成「带路径」）。
        // 没在跑 ⇒ interject 拒收 ⇒ 落回下面的普通发送（新开一轮／排队）。
        if (attachments.isEmpty() && engine.interject(text)) return true

        // （这里是主线程，不许在这儿读 2 MB 的图）。图片路径随这条消息排队，不共享格子。
        val imageRelPaths = AttachmentParts.imageRelPaths(attachments)
        val sid = sessionId ?: engine.createSession(
            title = text.take(40),
            now = clock.nowMillis(),
        ).also { created ->
            sessionId = created
            recordSessionWorkspace(created)
        }
        val verdict = engine.send(sid, text, imageRelPaths)
        if (verdict == SendAcceptance.STARTED) {
            // 第三十八批 A4：新一轮开局清账（与 introspectionNote 同一处节奏）——
            // 「本轮累计」必须是**本轮**的。只在本轮真开跑时清：排队的消息还没跑，
            // 清了会把正在跑那一轮的账抹掉。
            resetRoundUsage()
        }
        // 第一百九十批：FIFO 轮次记账（题材批量写作的收尾对账用，见 topicRoundQueue）。
        // 第五百一十六批：抽成小函数——send() 的圈复杂度要给许愿那一个 if 让一格
        // （与 502 抽 logPasteParse 同一口径：只许「不往 UI 区加债」）。
        recordTopicRound(verdict.accepted, text)
        return verdict.accepted
    }

    /** 题材批量的 FIFO 轮次账（从 send() 抽出来；语义一行没动）。 */
    private fun recordTopicRound(accepted: Boolean, text: String) {
        if (!accepted) return
        topicRoundQueue.addLast(text)
        while (topicRoundQueue.size > 32) topicRoundQueue.removeFirst()
    }

    /**
     * 540 模糊唤回：像在找旧话的那句话 ⇒ 出一张召回卡（判定在 [VagueTrigger] 纯函数）。
     *
     * 线索三组（顺序＝组优先级）：①这句话自己的实词；②上一条助手回复的实词——
     * 「那个」最常指的是它刚说过的话；③最近几轮用户原话的实词。每组一次检索，
     * 次数硬顶 3（[RecallEngine.clueGroups] 截断，计数器进 [RecallEngine.Outcome]）。
     *
     * **检索底座＝533/702 的会话索引**（[RecallIndexSearch] 适配 `search/digest/status`
     * 三件）：有实词走命中原文，光杆指代走会话摘要；索引零命中时用**同一批线索**
     * 直读兜底一次（索引是增量的，头几次可能还没铺到——只查索引会把「没铺到」
     * 说成「没找到」）。两条路都空才叫没找到，兜底不新增线索组 ⇒ 仍守 ≤3 次。
     * 提炼在 [RecallEngine]（≤5 条、每条 ≤60 字、缺消息 id 就丢、找不到直说）。
     *
     * 只出卡不拦话：异步在壳层 scope 里跑，这句照常进引擎；账只记组数/次数/条数
     * ——查询词一个字都不进日志（与搜索索引同一条隐私线，读数行由 [RecallLogLine] 拼）。
     */
    private fun runVagueRecall(text: String) {
        val signal = VagueTrigger.signalOf(text) ?: return
        recallCard = null // 新的一问，旧卡先收：卡只回答最近这一句
        val replyKw = VagueTrigger.contentKeywords(lastNonUserPartText(messages))
        val userKw = VagueTrigger.contentKeywords(
            recentUserTexts(3).joinToString(" "), // 3 轮：一个「上次」最远追溯多远，再多就翻到别的事了
        )
        val groups = RecallEngine.clueGroups(signal.keywords, replyKw, userKw)
        // 光杆指代（本句零实词）⇒ 指的是一整段旧话 ⇒ 要点走 533 的会话摘要；
        // 有实词 ⇒ 走命中原文（更准，不把整段会话里的高分噪音句端上来）。
        val preferDigest = signal.keywords.isEmpty()
        scope.launch {
            // 查库只在 IO 线程（scope 本体是 Main）：441 同款——判定与执行都在壳层
            // scope 里异步走，IO 落 Dispatchers.IO；回主线程再写卡状态。
            val (result, indexMessages) = withContext(Dispatchers.IO) {
                // 索引是懒建的：第一次唤回才开 search.db 连接（533 的 DDL 自愈建表）。
                val index = sessionIndex
                val primary = RecallEngine.recall(
                    groups,
                    RecallIndexSearch(index, { ids -> RecallTimes.of(db, ids) }, preferDigest),
                )
                val outcome = RecallFallback.run(primary) {
                    RecallEngine.recall(groups, RecallDbSearch(db))
                }
                // 索引读数只用于日志（不参与判定）：读不出按 -1 如实说「不知道」。
                val messages = runCatching { index.status().messages }.getOrDefault(-1L)
                outcome to messages
            }
            RunLog.log(RecallLogLine.of(result.outcome, indexMessages, result.usedFallback))
            recallCard = RecallCardRules.viewOf(result.outcome)
        }
    }

    /** 最近几轮用户原话的正文（线索②③的原料；取内存消息，不另开一次读库）。 */
    private fun recentUserTexts(n: Int): List<String> =
        messages.filter { it.role == "user" }.takeLast(n.coerceAtLeast(0))
            .mapNotNull { m -> m.parts.firstOrNull { it.kind == "text" }?.text }
            .filter { it.isNotBlank() }

    /**
     * 把本轮附件按**相对路径**补写成用户消息的 `part.kind='image'`（B1）。
     *
     * seq 从 1 起：0 是引擎落的 `text` part。写入是**事务**（要么整批在、要么都不在），
     * 避免"三张图只落了两张"这种半边状态。
     *
     * 只存相对路径：不存 base64（库会被撑爆）、不存绝对路径（换工作区就全废，且是
     * 本机路径该待的地方之外）。
     */
    private fun attachImageParts(messageId: Long, relPaths: List<String>) {
        if (relPaths.isEmpty()) return
        runCatching {
            val now = clock.nowMillis()
            db.write { d ->
                d.beginTransaction()
                try {
                    relPaths.forEachIndexed { i, rel ->
                        val stmt = BaopuSql.insertPart(messageId, i + 1, "image", rel, now)
                        d.execSQL(stmt.sql, stmt.args)
                    }
                    d.setTransactionSuccessful()
                } finally {
                    d.endTransaction()
                }
            }.get()
        }.onFailure {
            com.example.zhengdao.core.RunLog.log(
                "抱朴附件：写 image part 失败 ${it.javaClass.simpleName}: ${it.message}",
            )
        }
    }

    /**
     * 新会话记下当时的工作区（第二十批 §2.3.2，K2）。
     *
     * 引擎的 createSession 不认识这列（agent 包本批禁改）⇒ 建完补一条 UPDATE；
     * 写的是 [com.example.zhengdao.terminal.Workspace.hostDir] 的**解析结果**
     * （含无权限回落私有等既有口径），跟终端/资料库看到的是同一个目录。
     */
    private fun recordSessionWorkspace(sid: Long) {
        val path = com.example.zhengdao.baopu.BaopuWorkspace.hostDir(appCtx).absolutePath
        val stmt = com.example.zhengdao.baopu.BaopuSql.setSessionWorkspace(sid, path)
        runCatching { db.write { d -> d.execSQL(stmt.sql, stmt.args) }.get() }
            .onFailure {
                com.example.zhengdao.core.RunLog.log(
                    "抱朴会话：记工作区失败 ${it.javaClass.simpleName}: ${it.message}",
                )
            }
    }

    /**
     * 停止（半成品保留）。
     *
     * 第一百一十七批：引擎同时**清掉本会话还没开跑的排队条**（当前这一轮照旧收尾）；
     * 计数由 `QueueChanged` 回来更新，这里不先斩后奏地写 0。
     */
    fun stop() = engine.stop()

    /**
     * 「继续排队」：冷启动恢复的队列**不会自己跑**（见设计页「恢复边界」），
     * 用户点一下才接上；别的会话占着门时引擎会明确拒绝并给 notice。
     */
    fun continueQueue() {
        val sid = sessionId ?: return
        if (engine.resumeQueue(sid)) refresh()
    }

    /** 「清空排队」：只清还没开跑的消息，不动正在跑的这一轮。 */
    fun clearQueue() {
        val sid = sessionId ?: return
        engine.clearQueue(sid)
        queuedCount = 0
    }

    /** 一键续跑（中断于第 N 步）。 */
    fun resume() {
        val sid = sessionId ?: return
        engine.resume(sid, interruptedStep)
    }

    // ── 截断 / 重试 / 编辑上一条（第四十批）───────────────────────────────

    /** 上一次回答是不是被服务端截在输出上限（引擎给的真实读数）。 */
    val tailTruncated: Boolean get() = engine.tailTruncated.value

    /** 上一次跑挂了 / 被截断后停下来 ⇒ 可以「重试」。 */
    val canRetry: Boolean
        get() = !busy && sessionId != null && engineState.value == RunState.ABORTED

    /**
     * 「继续说完」：接着把话写完，**不新增一条用户消息**。
     *
     * 走引擎续跑那条链（`resume` ⇒ `runLoop(userText=null, resumed=true)`）：历史从库里
     * 重建，模型看到的就是自己那半截回答，接着说。
     */
    fun continueTruncated() {
        val sid = sessionId ?: return
        if (busy) return
        engine.clearTailTruncated()
        engine.resume(sid, -1)
    }

    /** 「重试」：把失败的那一轮重发一次（同样不新增用户消息，步数接着算）。 */
    fun retryLastTurn() {
        val sid = sessionId ?: return
        if (busy) return
        engine.clearTailTruncated()
        engine.resume(sid, -1)
    }

    /** 某条用户消息的正文（长按菜单「编辑这条」预填用）。 */
    fun userMessageText(messageId: Long): String? = db.read { d ->
        d.rawQuery(
            "SELECT payload FROM part WHERE message_id = ? AND kind = 'text' ORDER BY seq ASC LIMIT 1",
            arrayOf(messageId.toString()),
        ).use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }

    /**
     * 改某条用户消息并让它重跑（用户 2026-10-19：长按那条消息 ⇒ 编辑 ⇒ 重新输出）。
     *
     * 三步，**一个事务**：① 改正文 part；② 删掉它之后的所有消息（助手回复、工具卡、计划卡
     * 一并清掉，part 靠外键级联）；③ 清掉该会话的计划快照（旧计划不该跟着新内容走）。
     * 然后引擎续跑——**不新增用户消息**，模型看到的就是改后的那句。
     *
     * @param messageId 长按的那条用户消息 id（不一定是最后一条：改中间那条 ＝ 从那儿重来）
     */
    fun editUser(messageId: Long, newText: String) {
        val sid = sessionId ?: return
        if (busy) return
        val text = newText.trim()
        if (text.isEmpty()) return
        runCatching {
            db.write { d ->
                d.beginTransaction()
                try {
                    val u = BaopuSql.updateUserText(messageId, text)
                    d.execSQL(u.sql, u.args)
                    val del = BaopuSql.deleteMessagesAfter(sid, messageId)
                    d.execSQL(del.sql, del.args)
                    val plan = BaopuSql.deletePlanBatches(sid)
                    d.execSQL(plan.sql, plan.args)
                    d.setTransactionSuccessful()
                } finally {
                    d.endTransaction()
                }
            }.get()
        }.onFailure {
            com.example.zhengdao.core.RunLog.log(
                "抱朴：编辑消息失败 ${it.javaClass.simpleName}: ${it.message}",
            )
        }
        engine.clearTailTruncated()
        interruptedStep = -1
        refresh(force = true)
        engine.resume(sid, -1)
    }

    /**
     * 会话结束/切换/删除的授权收口（1104；977 只收了 run 级，会话级原来能活到进程退出）。
     *
     * 走 171/467/1007/1081 已定的「全撤」口（范围授权＋租约），不另造清法；
     * 重复调用不报错、不重复落账——真撤返回 0 时 `SessionGrantRevoke` 直接收手。
     * 账是留痕不是闸门：写盘失败只出声，不拦会话切换/删除。
     */
    private fun revokeSessionGrants(sid: Long?) {
        if (sid == null || sid <= 0L) return
        val outcome = try {
            com.example.zhengdao.baopu.authz.SessionGrantRevoke.revoke(
                sessionId = sid,
                revokeGrants = { s, k -> engine.revokeGrants(s, k) },
                nowMs = clock.nowMillis(),
                root = decisionLedgerRoot(),
            )
        } catch (t: Exception) {
            // 边界外的异常（取时钟/账本目录那两格）：同 Failed 口径出声，不许静默。
            com.example.zhengdao.baopu.authz.SessionRevokeOutcome.Failed(
                reason = "${t.javaClass.simpleName}: ${t.message.orEmpty()}",
                accounted = false,
            )
        }
        // 1146 R4：五个结束点都经这一口。Failed 在 SessionGrantRevoke 里已落 208，
        // 这里再把它说出来（日志＋界面），不许静默；Ok/幂等不打扰人。
        if (outcome is com.example.zhengdao.baopu.authz.SessionRevokeOutcome.Failed) {
            com.example.zhengdao.core.RunLog.log(
                "抱朴授权：会话收尾清授权失败 ${outcome.reason}（账上已留痕=${outcome.accounted}）",
            )
            decisionNote = BaopuNote(
                appCtx.getString(R.string.baopu_authz_session_revoke_failed, outcome.reason),
                BaopuNoteLevel.Error,
            )
        }
    }

    /** 新会话：释放旧视图状态（库里的会话不删——账本只增）。 */
    fun newSession() {
        // 第十九批 §2.4：点「新会话」＝旧会话**封卷**——先写 closed_at，提炼成功才写
        // refined_at；没跑成留给下次启动自检补算（同一会话只补一次，见 selfCheckUnclosedSessions）。
        closeCurrentSession()
        revokeSessionGrants(sessionId) // 1104：旧会话的 THIS_SESSION 授权/租约不许跟到新会话
        sessionId = null
        interruptedStep = -1
        messages = emptyList()
        pendingMemories = emptyList()
        introspectionNote = null
        scratchLeft = 0
        pendingNote = null   // 50 批遗留：换会话必须清掉"没记住"便签（原来只靠 UI 8 秒计时器兜底）
        refineMarkSession = -1L
        refineMarkUserCount = -1
        confirmCard = null
        confirmRestored = false
        compressionNote = null // 新会话没压过，细条不许跟着上个会话走
        queuedCount = 0       // 新会话没有队列，计数不许跟着上个会话走
        resetRoundUsage() // 用量与产物同理：顶栏跑马灯不许把上个会话的本轮账带过来
        verifyLines = VerifyLines.clear() // 317：上个会话那一行的结论也不许带过来
    }

    // ── 会话库（第二十批 §2.1：旧会话能开能删）─────────────────────────────

    /**
     * 读会话库（**只读**；排序/徽标/分组的判据在浮层的纯函数里，这里只搬运库行）。
     * 标题兜底（空标题取首条用户消息前 20 字）在这里一并做——一条补查，不进 SQL 主句。
     */
    fun loadSessionLibrary(): List<BaopuSessionEntry> {
        val stmt = com.example.zhengdao.baopu.BaopuSql.sessionLibraryEntries()
        val rows = db.read { d ->
            d.rawQuery(stmt.sql, stmt.args).use { c ->
                buildList {
                    while (c.moveToNext()) {
                        add(
                            BaopuSessionEntry(
                                id = c.getLong(0),
                                title = c.getString(1) ?: "",
                                rounds = c.getInt(2),
                                updatedAt = c.getLong(3),
                                closedAt = if (c.isNull(4)) null else c.getLong(4),
                                workspace = if (c.isNull(5)) null else c.getString(5),
                            ),
                        )
                    }
                }
            }
        }
        // 标题兜底（§2.1.2）：空标题取首条用户消息**前 20 字**；再空由 UI 显示「未命名会话」。
        // 判据本体在 BaopuSessionTitles（第七十二批抽出的纯函数），这里只补查数据源。
        val blankIds = BaopuSessionTitles.blankIds(rows)
        if (blankIds.isEmpty()) return rows
        return BaopuSessionTitles.withFallback(rows, readFirstUserTexts(blankIds))
    }

    /** 空标题会话的首条用户消息正文（标题兜底的数据源；没有 ⇒ 不在该表里）。 */
    private fun readFirstUserTexts(ids: List<Long>): Map<Long, String> = db.read { d ->
        val out = mutableMapOf<Long, String>()
        val marks = ids.joinToString(",") { "?" }
        val args = ids.map { it.toString() }.toTypedArray()
        d.rawQuery(
            "SELECT message.session_id, part.payload FROM message " +
                "JOIN part ON part.message_id = message.id " +
                "WHERE message.session_id IN ($marks) AND message.role = 'user' AND part.kind = 'text' " +
                "ORDER BY message.session_id ASC, message.seq ASC, part.seq ASC",
            args,
        ).use { c ->
            while (c.moveToNext()) {
                val sid = c.getLong(0)
                if (!out.containsKey(sid)) {
                    val t = c.getString(1)
                    if (!t.isNullOrBlank()) out[sid] = t
                }
            }
        }
        out
    }

    /**
     * 打开旧会话接着聊（第二十批 §2.1.3）。
     *
     * 三条口径：
     * - **busy 拒切**：引擎单活跃门还挂在旧会话上，跑到一半切走现场必乱；
     * - **不封卷当前会话**：切走不是定稿（「新会话」才是），再切回来还能接着聊；
     * - **恢复卡由现有机制负责**（[refresh] ＋ [restoreConfirmCard]，别自己重造）：
     *   中断可续照旧由 [interruptedStep] 与 BaopuSessionBar 承担；目标会话若挂着
     *   pending 确认卡，进来就重建。
     */
    fun openSession(sid: Long) {
        if (busy) return
        if (sessionId == sid) return
        revokeSessionGrants(sessionId) // 1104：切走就把旧会话的会话级授权收回（换会话不继承）
        sessionId = sid
        interruptedStep = -1
        messages = emptyList()
        pendingMemories = emptyList()
        introspectionNote = null
        scratchLeft = 0
        pendingNote = null   // 50 批遗留：换会话必须清掉"没记住"便签（原来只靠 UI 8 秒计时器兜底）
        refineMarkSession = -1L
        refineMarkUserCount = -1
        confirmCard = null
        confirmRestored = false
        compressionNote = null
        queuedCount = 0 // 先归零，refresh 再按目标会话的引擎队列写回真值
        resetRoundUsage() // 切会话 ⇒ 上个会话的本轮账一起清（A4 同一口径）
        verifyLines = VerifyLines.clear() // 317：上一会话每一轮那行结论跟着会话一起清
        refresh()
        restoreConfirmCard()
    }

    /**
     * 544：把账本里的**来源号**解析成「哪条消息」——只读一条 SELECT，解析不出就回 null（不猜）。
     *
     * 两个输入来自 `LedgerBoardRules.parseJump`：纯数字 ⇒ `(0, 消息id)`（会话按消息反查）；
     * `<会话id>:<消息id>` ⇒ 两段都给（还要校验那条消息真在那个会话里——手改账本跳串的要挡住）。
     *
     * 为什么放在控制器而不是账本包：查库要 DB 句柄，而账本包是纯 IO 文件层（不认 Android、
     * 不认 SQLite）。这一路**只读**，不动账、不改会话，跳转本身仍由屏幕层调 [openSession]。
     */
    fun resolveJump(target: Pair<Long, Long>): Pair<Long, Long>? = db.read { d ->
        d.rawQuery("SELECT session_id FROM message WHERE id = ?", arrayOf(target.second.toString())).use { c ->
            if (!c.moveToFirst()) {
                null
            } else {
                val sid = c.getLong(0)
                if (target.first <= 0L || target.first == sid) sid to target.second else null
            }
        }
    }

    // ── 单活跃门的「先问人」（第二十九批 B 段）─────────────────────────────
    //
    // 引擎那一侧一个字没改（`baopu/agent/**` 本批禁改，[com.example.zhengdao.baopu.agent.ActiveSessionGate]
    // 本身也不动）：门照旧挡第二个 run，`已有另一个会话在跑（全局单活跃）` 那句照旧是它的。
    // 这一批改的是**壳层怎么把这件事交给人**：以前抽屉/会话库点一条在跑的别的会话，
    // [openSession] 第一行 `if (busy) return` 就哑了——用户看到的是"点了没反应"。
    // 现在点它 ⇒ 出确认卡：「X 还在跑。要停掉它，并切到 Y 继续吗？」
    // ⛔ 不许自动停：用户没点就停别人的会话是事故（派工单 §2 B 段红字）。

    /** 确认卡的数据（两句标题都是**给用户看的名字**，不是内部 id）。 */
    data class SessionSwitchAsk(
        val targetSessionId: Long,
        val targetTitle: String,
        val runningSessionId: Long?,
        val runningTitle: String,
    )

    /** 等用户拍板的那张卡（null = 没在问）。只有 [requestOpenSession] 撞门时会立起来。 */
    var sessionSwitchAsk by mutableStateOf<SessionSwitchAsk?>(null)
        private set

    /**
     * 用户已拍板"停掉并切过去"、但那个 run 还没收尾时记的目标会话。
     *
     * 为什么需要这一格：`engine.stop()` 只是把停止意图立起来，循环在**工具调用中间**
     * 不回来看这个标志——要等手头那步跑完才收尾并释放单活跃门。所以"停"和"切"天然不在
     * 同一毫秒：切过去的动作必须等 [EngineEvent.Settled]（引擎在放门之后才发它）。
     * 这一格只由用户点击产生，[dismissSessionSwitch]（取消）与切成功都会清掉。
     */
    private var pendingSwitchTo: Long? = null

    /**
     * 抽屉里点一条会话（A5／B 段入口）。
     *
     * 三条分支：① 点的就是当前会话 ⇒ 什么都不做；② 门是空的 ⇒ 直接 [openSession]；
     * ③ 别的会话在跑 ⇒ **只出卡，不停任何东西**。
     */
    fun requestOpenSession(sid: Long) {
        if (sessionId == sid) return
        if (!busy && !runningNow()) {
            openSession(sid)
            return
        }
        val running = runningSessionId()
        sessionSwitchAsk = SessionSwitchAsk(
            targetSessionId = sid,
            targetTitle = sessionTitleOf(sid),
            runningSessionId = running,
            runningTitle = sessionTitleOf(running),
        )
    }

    /** 取消：卡收起来，**什么都不做**（在跑的那个会话继续跑，不许被这次点击停掉）。 */
    fun dismissSessionSwitch() {
        sessionSwitchAsk = null
    }

    /** 「停掉并切过来」：走既有停止路径（[stop] = `engine.stop()`），不新造任何停止状态。 */
    fun acceptSessionSwitch() {
        val ask = sessionSwitchAsk ?: return
        sessionSwitchAsk = null
        pendingSwitchTo = ask.targetSessionId
        stop()
        // 那个 run 其实已经收尾了（点击与收尾撞在一起）⇒ 门已经空了，立刻切，不必等下一次事件。
        if (!runningNow()) consumePendingSwitch()
    }

    /** 本轮彻底结束（[EngineEvent.Settled]）时兑现用户已经拍板的切换；没拍板就什么都不做。 */
    private fun consumePendingSwitch() {
        val target = pendingSwitchTo ?: return
        if (runningNow() || busy) return // 还没停干净：等下一次 Settled（不硬切，见上面那一格的理由）
        pendingSwitchTo = null
        openSession(target)
    }

    /** 单活跃门现在挂在哪个会话上（只读 [com.example.zhengdao.baopu.agent.ActiveSessionGate]；没有 ⇒ null）。 */
    private fun runningSessionId(): Long? =
        com.example.zhengdao.baopu.agent.ActiveSessionGate.current()
            ?.removePrefix("id:")
            ?.toLongOrNull()

    /** 会话标题（确认卡那句话要用）：库里读一条，兜底口径与会话库浮层同一个 [displayTitle]。 */
    private fun sessionTitleOf(sid: Long?): String {
        if (sid == null) return appCtx.getString(R.string.baopu_session_unnamed)
        val row = runCatching { loadSessionLibrary().firstOrNull { it.id == sid } }.getOrNull()
        return displayTitle(row?.title.orEmpty(), appCtx.getString(R.string.baopu_session_unnamed))
    }

    /**
     * 清空会话视图（第二十五批 C 段：删当前会话后的落点）——与「新会话」同样的清空动作，
     * 但**不封卷**（会话行已经删了，没有可封的对象）。回空态「还没有对话」；
     * **不许**自动跳到别的会话——用户没选，别替他选（P4）。
     */
    private fun clearSessionView() {
        revokeSessionGrants(sessionId) // 1104：删掉当前会话 ⇒ 它的会话级授权一起收
        sessionId = null
        interruptedStep = -1
        messages = emptyList()
        pendingMemories = emptyList()
        introspectionNote = null
        scratchLeft = 0
        pendingNote = null   // 50 批遗留：换会话必须清掉"没记住"便签（原来只靠 UI 8 秒计时器兜底）
        refineMarkSession = -1L
        refineMarkUserCount = -1
        confirmCard = null
        confirmRestored = false
        compressionNote = null
        queuedCount = 0
        resetRoundUsage() // 删掉当前会话回空态 ⇒ 顶栏也不许留着它的本轮账
        verifyLines = VerifyLines.clear() // 317：会话没了，它每一轮的那行结论一起没
    }

    /**
     * 永久删除一个会话（第二十批 §2.1.4；**唯一调用方是浮层删除确认框的确认按钮**）。
     *
     * 五步语句与顺序由 [com.example.zhengdao.baopu.BaopuSql.deleteSessionStatements]
     * 给定（ops 子批 → 提案批 → run_log → message → session 本体；part 靠外键级联），
     * 同一个写事务里跑完——删一半断电等于没删（单写者线程串行，天然原子）。
     *
     * 第二十五批追加一 A/D4：**Future 必须 .get() 等真落库再返回**——之前不 get，
     * 删除排队异步跑，浮层 tick++ 重读列表可能抢在事务前 ⇒ 会话还在 ⇒ 真机「删不掉」
     * 的另一半真因；且异常吞在 Future 里 ⇒ 失败静默。现在同步等结果，成败返回给
     * 浮层（失败 Toast「删除失败」，不许静默）。
     * 删的**不是**当前会话 ⇒ 只删库，当前会话不动（P5）；删的**正是**当前会话 ⇒
     * [clearSessionView] 回空态（P4；提示由浮层负责）。
     */
    fun deleteSession(sid: Long): Boolean {
        if (busy) return false // 在跑不许删：引擎还在往库里写
        val ok = runCatching {
            db.write { d ->
                val stmt = com.example.zhengdao.baopu.BaopuSql.softDeleteSession(sid, clock.nowMillis())
                d.execSQL(stmt.sql, stmt.args)
            }.get()
        }.isSuccess
        if (ok) {
            revokeSessionGrants(sid) // 1104：删的不是当前会话也要收它那张（P5 只约束视图，不约束授权）
            if (sessionId == sid) {
                clearSessionView() // 同一 sid 会被收两次——幂等，不重复落账（见 R3）
            }
        }
        return ok
    }

    /**
     * 重命名一个会话（1315 · 走查三期③）：只改库里**已有的** `session.title` 一列，不加字段、不加表。
     *
     * 三条口径：
     * 1. **只动 title**：不碰 `updated_at`——改名不是"又聊了一轮"，列表顺序不该因此往前跳；
     * 2. **空标题不许存**：空串在列表里会退回"取首条消息当标题"，等于改名没生效（看着成功、其实是假的）；
     * 3. **Future 必须 .get()**（同 [deleteSession] 那条教训）：不等落库就返回，界面会先显示新名、
     *    库失败后又被旧名盖回来。失败返回 false，由界面提示，不静默。
     *
     * @return true＝库真的写进去了；false＝参数空或写失败
     */
    fun renameSession(sid: Long, title: String): Boolean {
        val clean = title.trim()
        if (clean.isEmpty()) return false
        return runCatching {
            db.write { d ->
                val stmt = com.example.zhengdao.baopu.BaopuSql.renameSession(sid, clean)
                d.execSQL(stmt.sql, stmt.args)
            }.get()
        }.isSuccess
    }

    /** 从回收站恢复一个会话（第四十七批）；返回是否成功。 */    fun restoreSession(sid: Long): Boolean = runCatching {
        db.write { d ->
            val stmt = com.example.zhengdao.baopu.BaopuSql.restoreSession(sid, clock.nowMillis())
            d.execSQL(stmt.sql, stmt.args)
        }.get()
    }.isSuccess

    /** 从回收站彻底删除（复用既有的五条删除语句）；返回是否成功。 */
    fun purgeSession(sid: Long): Boolean {
        val ok = runCatching {
            db.write { d ->
                com.example.zhengdao.baopu.BaopuSql.deleteSessionStatements(sid).forEach { stmt ->
                    d.execSQL(stmt.sql, stmt.args)
                }
            }.get()
        }.isSuccess
        if (ok) revokeSessionGrants(sid) // 1104：彻底删除的会话不留会话级授权
        return ok
    }

    /** 记忆候选：确认（落盘 CONFIRMED）。 */
    fun confirmMemory(id: String) {
        val e = memoryCandidates.firstOrNull { it.id == id } ?: return
        val confirmed = e.copy(status = MemoryStatus.CONFIRMED, updatedAt = clock.nowMillis())
        store.update(confirmed)
        syncIndex(confirmed)
        refreshMemory()
    }

    /** 记忆候选：不记（文件与索引都删——候选没资格占地方）。 */
    fun forgetMemory(id: String) {
        store.delete(id)
        // P2-2（第五十六批）：写完**等它落库**再刷新。旧实现把 db.write 的 Future 丢掉：
        // 写失败被静默吞掉，refreshMemory() 照常按"成功"刷新 ⇒ 用户看到候选没了，
        // 库里那行还在，下次进页面又冒出来。
        runCatching {
            db.write { d ->
                val stmt = com.example.zhengdao.baopu.BaopuSql.deleteMemory(id)
                d.execSQL(stmt.sql, stmt.args)
            }.get()
        }.onFailure {
            com.example.zhengdao.core.RunLog.log(
                "抱朴：忘记记忆失败 ${it.javaClass.simpleName}: ${it.message}",
            )
            pendingNote = "这条没删掉（写库失败），稍后再试；错误已记日志"
        }
        refreshMemory()
    }

    // ── C 段：会话结束提炼（候选未落盘，等用户过目）─────────────────────────

    /**
     * 提炼候选：确认 ⇒ 转 CONFIRMED 落盘（[com.example.zhengdao.baopu.MemoryStore.write]
     * 只收 CONFIRMED，且自己过校验＋去重）⇒ 从待过目列表移除。
     *
     * 失败不静默：重复/不合格都会在 [pendingNote] 里说出来（条目留在列表里，
     * 用户可以改天再试或点「不记」）——**绝不自动落盘**（派工单 C 段红线）。
     */
    fun confirmPendingMemory(id: String) {
        val e = pendingMemories.firstOrNull { it.id == id } ?: return
        val confirmed = e.copy(status = MemoryStatus.CONFIRMED, updatedAt = clock.nowMillis())
        val r = store.write(confirmed)
        if (!r.ok) {
            pendingNote = r.reason
            return
        }
        syncIndex(confirmed)
        pendingMemories = pendingMemories.filterNot { it.id == id }
    }

    /** 提炼候选：不记（只从进程里的待过目列表扔——它本来就没落盘，没有可删的文件）。 */
    fun forgetPendingMemory(id: String) {
        pendingMemories = pendingMemories.filterNot { it.id == id }
    }

    /** 清掉动作结果那句话（UI 显示几秒后调）。 */
    fun clearPendingNote() {
        pendingNote = null
    }

    /**
     * 清掉资料库动作结果那句话。
     *
     * 第六十一批 §2：进度那一档由 UI 的 8 秒定时器调；错误那一档**只**由用户点便签
     * 上的 `×` 调（错误不许自己走）。
     */
    fun clearLibraryNote() {
        libraryNote = null
    }

    // ── 资料库动作（A 段收料 / D 段导出；全部 IO 线程，状态回主线程） ───────────

    /**
     * 扫 `投递/`：有料就出一次提问卡（没料什么都不做——不打扰）。
     *
     * 进页面与每轮引擎 Settled 时由 UI 调；重复调无副作用（签名机制挡着）。
     */
    fun checkDeliver() {
        if (askCard != null) return
        scope.launch {
            val imp = BaopuRuntime.libraryImport(appCtx)
            val scan = withContext(Dispatchers.IO) { imp.scan() }
            if (scan.files.isEmpty()) {
                deliverSignature = null // 料被清空了 ⇒ 下次有新料要能再问
                return@launch
            }
            val sig = "${scan.files.size}:${scan.textBytes}:${scan.files.sumOf { it.mtime }}"
            if (sig == deliverSignature) return@launch
            deliverSignature = sig
            askCard = imp.card(scan)
        }
    }

    /** 提问卡：点选项（[AskUserOption.id] 就是档位名字，见 [MoveChoice]）。 */
    fun answerAskCard(option: AskUserOption) {
        val choice = runCatching { MoveChoice.valueOf(option.id.uppercase()) }.getOrNull()
        if (choice == null) {
            libraryNote = BaopuNote("没能对上选项（${option.id}）——没有执行任何动作", BaopuNoteLevel.Error)
            return
        }
        runImport(choice)
    }

    /**
     * 提问卡：自由输入（**永远留的那一行空白**）⇒ 档位。
     *
     * 解释是纯函数（[com.example.zhengdao.baopu.library.LibraryImport.parseChoice]），
     * 对不上就说对不上——**不猜、不静默按某个档执行**（那是替用户做决定）。
     */
    fun answerAskCardFree(text: String) {
        val imp = BaopuRuntime.libraryImport(appCtx)
        val choice = imp.parseChoice(text)
        if (choice == null) {
            libraryNote = BaopuNote("没能对上选项，请直接点上面的按钮（不猜、不静默执行）", BaopuNoteLevel.Error)
            return
        }
        runImport(choice)
    }

    // ── 题材与写法三卡（第一百九十批）的方法段 ─────────────────────────────

    /**
     * 465：收依据的只读视图。**不读台账**——台账只在 [topicScan] 给
     * [TopicSuggest.nextBatch] 查重用，两条数据在这里连字段都不相交。
     *
     * 人设取「项目层优先、全局层次之」的那份实际文件；知识库只认工作区
     * `知识库/整理|原始` 下登记过的 md；搜索结果取本轮 [CitationHitCache]。
     */
    private fun citationView(): CitationSourceView {
        val docs = ArrayList<CitationSourceDoc>(4)
        val pf = BaopuRuntime.personaFiles(appCtx)
        val project = pf.projectFile()
        val global = pf.globalFile()
        var personaRel: String? = null
        if (project.isFile) {
            personaRel = "抱朴记忆/人设-本项目.md"
            docs += CitationSourceDoc(personaRel, project)
        } else if (global.isFile) {
            personaRel = "抱朴记忆/全局/人设.md"
            docs += CitationSourceDoc(personaRel, global)
        }
        val kbRoot = java.io.File(workspaceRoot, "知识库")
        listOf("整理", "原始").forEach { sub ->
            val dir = java.io.File(kbRoot, sub)
            // 765：列举换单条目容错——坏名/属性失败条目跳过并记账，整批照走（G-716-4）。
            (ScanTolerance.listTolerant(dir).entries.filter { it.isFile && it.name.endsWith(".md") })
                .sortedBy { it.name }
                .forEach { f -> docs += CitationSourceDoc("知识库/$sub/${f.name}", f) }
        }
        return CitationSourceView(
            docs = docs,
            personaRel = personaRel,
            webHits = CitationHitCache.snapshot(),
        )
    }

    /** 465：闸文案从 strings 取（判据层不写中文字面量；中英随系统语言走）。 */
    private fun citationMessages(): CitationMessages = CitationMessages(
        prefix = appCtx.getString(R.string.baopu_citation_prefix),
        emptyHint = appCtx.getString(R.string.baopu_citation_empty_hint),
        ledgerHint = appCtx.getString(R.string.baopu_citation_ledger_hint),
        badRefHint = appCtx.getString(R.string.baopu_citation_bad_ref_hint),
        danglingHint = appCtx.getString(R.string.baopu_citation_dangling_hint),
    )

    /**
     * 547：屏幕侧过产出卡依据闸时用的同一份文案（**只读转发**）。
     *
     * 为什么不把 [citationMessages] 直接开成 internal：465 的接线门禁是按
     * `private fun citationView()` 切片到下一个 `private fun` 的，把中间这层改可见性
     * 会把 [topicScan] 吞进切片（实测：判据五当场红）。所以正文一个字不动，另加一层转发。
     */
    internal fun citationGateMessages(): CitationMessages = citationMessages()

    /**
     * 台账＋产物目录扫描（IO；落点与台账选择**原样复用 179**：
     * [BaopuLongformStore.vaultRoot]/[BaopuLongformPolicy.pickLedger]，不另找路径）。
     * 只读不写——确认前的「零落盘」从这里开始保证。
     */
    private suspend fun topicScan(): TopicScan = withContext(Dispatchers.IO) {
        val root = BaopuLongformStore.vaultRoot(appCtx)
        val dir = BaopuLongformStore.productDirOf(root)
        val ledger = BaopuLongformPolicy.pickLedger(root, dir)
        // 765：列举换单条目容错——坏名/属性失败条目跳过并记账，整批照走（G-716-4）。
        val names = (ScanTolerance.listTolerant(dir).entries.filter { it.isFile }.map { it.name })
            .filter { it != "台账.md" && it != BaopuLongformPolicy.EXTERNAL_LEDGER && !it.endsWith(".bak") && !it.endsWith(".tmp") }
        val refs = TopicSuggest.publishedFromFiles(names) +
            TopicSuggest.publishedFromLedger(
                runCatching { if (ledger.isFile) ledger.readText() else null }.getOrNull(),
            )
        TopicScan(refs, names.size, RunRules.relativizePath(dir.absolutePath, workspaceRoot))
    }

    /** 触发词 ⇒ 开三卡流：IO 上算首批候选（已查重）与推荐档；不落任何盘。 */
    private fun topicStart() {
        scope.launch {
            val scan = topicScan()
            // 465 出卡前的依据闸：依据只来自人设／知识库／本轮搜索；台账只给上面查重用。
            // 闸不过 ⇒ 一张卡都不出，只留一句人话（先读人设/知识库 …）。
            val view = withContext(Dispatchers.IO) { citationView() }
            val citations = OutputCitationSources.collect(view)
            val verdict = OutputCitationGate.check(
                citations,
                OutputCitationSources.exists(view),
                citationMessages(),
            )
            if (verdict is CitationVerdict.Reject) {
                topicCitations = emptyList()
                topicCitationLine = null
                topicCitationNote = verdict.detail
                topicFlow = null
                return@launch
            }
            val pass = verdict as CitationVerdict.Pass
            topicCitations = pass.citations
            topicCitationLine = pass.line
            topicCitationNote = null
            val last = runCatching { topicPrefs.getString("style_last", null) }.getOrNull()
            val style = TopicSuggest.defaultStyle(last)
            topicRecommendedStyleId = style.id
            topicDirRel = scan.dirRel
            // 轮转起点锚在已发条数上：不同天数出的首批自然不同
            val ranked = tasteRank(TopicSuggest.nextBatch(scan.refs, emptySet(), scan.productCount), style)
            applyTasteDropNote(ranked)
            topicFlow = TopicFlowRules.start(ranked.batch, style.id, scan.productCount)
        }
    }

    /** 建议卡：点选某条（可多选；默认全选）。 */
    fun topicSelect(seedId: String) {
        topicFlow = TopicFlowRules.reduce(topicFlow, TopicFlowRules.FlowEvent.Select(seedId))
    }

    /** 建议卡「换一批」：排除本流程展示过的**全部**种子重算（与上批零重复）。 */
    fun topicChangeBatch() {
        val cur = topicFlow ?: return
        scope.launch {
            val scan = topicScan()
            val nextOffset = cur.poolOffset + TopicSuggest.CANDIDATES
            val style = TopicSuggest.styleOf(cur.styleId)
            val ranked = tasteRank(TopicSuggest.nextBatch(scan.refs, cur.shownSeedIds, nextOffset), style)
            applyTasteDropNote(ranked)
            topicFlow = TopicFlowRules.reduce(
                cur,
                TopicFlowRules.FlowEvent.BatchSwapped(ranked.batch, nextOffset),
            )
        }
    }

    // ── 第二百零二批：口味档案 / 范例库接线（判据在 baopu/TasteProfile.kt，落盘在 ExampleBank）──

    /**
     * 把一批候选过一遍口味档案：**禁区命中的剔掉、题材偏与范例像的提前**。
     *
     * 档案与范例库都在 IO 上**现读**（`ExampleBank` 没有任何缓存字段）——
     * 这是「设置页删一条，下一轮立即生效」的唯一实现，别在这里加 memo。
     */
    private suspend fun tasteRank(batch: TopicSuggestBatch, style: TopicStyle): TasteRanked =
        withContext(Dispatchers.IO) {
            val dir = ExampleBank.productDir(appCtx)
            val archive = ExampleBank.loadArchive(dir)
            val samples = ExampleBank.loadSamples(dir)
            if (archive.isEmpty && samples.isEmpty()) {
                TasteRanked(batch, emptyList())
            } else {
                val affinity = batch.candidates.associate { c ->
                    c.seed.id to TasteProfile.affinityOf(c.seed, style, samples)
                }
                TasteProfile.rankCandidates(batch, archive, affinity)
            }
        }

    /** 禁区剔除的账要说话（不许静默少几条）：便签一行，报告里另有逐条证据。 */
    private fun applyTasteDropNote(ranked: TasteRanked) {
        tasteDropped = ranked.dropped
        if (ranked.dropped.isNotEmpty()) {
            pendingNote = "按禁区剔掉了 ${ranked.dropped.size} 条：" +
                ranked.dropped.joinToString("；") { it.reason }
        }
    }

    /**
     * 算「本轮会参考/避开哪几篇」（确认卡那一行）。
     * 挑的是**当前选中的第一篇**——它是用户最可能要写的那条。
     */
    private fun loadTastePreview() {
        val flow = topicFlow ?: return
        val first = flow.candidates.firstOrNull { it.seed.id in flow.selected } ?: return
        val style = TopicSuggest.styleOf(flow.styleId)
        scope.launch {
            tastePreview = withContext(Dispatchers.IO) {
                ExampleBank.injectFor(appCtx, first.seed, style)
            }
        }
    }

    /** 建议卡「就写这些」⇒ 推荐卡。 */
    fun topicToStyle() {
        val before = topicFlow?.phase
        topicFlow = TopicFlowRules.reduce(topicFlow, TopicFlowRules.FlowEvent.ToStyle)
        // 进推荐卡就先把「本轮参考/避开」算好：确认卡上那行不必等开写才出来
        if (before != topicFlow?.phase) loadTastePreview()
    }

    /** 推荐卡：点某套写法（就地切换，不自动进确认卡）。 */
    fun topicPickStyle(styleId: String) {
        topicFlow = TopicFlowRules.reduce(topicFlow, TopicFlowRules.FlowEvent.PickStyle(styleId))
        loadTastePreview()
    }

    /** 推荐卡「按推荐的来」：选回推荐档再直接进确认卡（卡上点过别的档也不影响）。 */
    fun topicUseRecommended() {
        val rec = topicRecommendedStyleId ?: return
        topicFlow = TopicFlowRules.reduce(
            TopicFlowRules.reduce(topicFlow, TopicFlowRules.FlowEvent.PickStyle(rec)),
            TopicFlowRules.FlowEvent.UseRecommended,
        )
        // 档位可能从「刚点的别的档」切回推荐档 ⇒ 参考/避开按新档重算（现读，不缓存）
        loadTastePreview()
    }

    /** 推荐卡「改一档」：就地切下一套，随后进确认卡。 */
    fun topicShiftStyle() {
        topicFlow = TopicFlowRules.reduce(topicFlow, TopicFlowRules.FlowEvent.ShiftStyle)
        loadTastePreview()
    }

    /** 确认卡「改题材」⇒ 回建议卡。 */
    fun topicBackToSuggest() {
        topicFlow = TopicFlowRules.reduce(topicFlow, TopicFlowRules.FlowEvent.BackToSuggest)
    }

    /** 确认卡「改写法」⇒ 回推荐卡。 */
    fun topicBackToStyle() {
        topicFlow = TopicFlowRules.reduce(topicFlow, TopicFlowRules.FlowEvent.BackToStyle)
    }

    /** 各卡「先不写」⇒ 整条流程作废（WRITING 中没有这个入口，只给「停下这批」）。 */
    fun topicDismiss() {
        if (topicFlow?.phase == TopicFlowPhase.WRITING) return
        topicFlow = null
        topicPendingInstruction = null
        tastePreview = null
        tasteDropped = emptyList()
    }

    /** 「停下这批」：当前轮也停（半成品留在会话里、不落盘），已出的结果保留在卡上。 */
    fun topicStopWrite() {
        engine.stop()
        topicFlow = TopicFlowRules.reduce(topicFlow, TopicFlowRules.FlowEvent.StopWrite)
        topicPendingInstruction = null
        // stop 清的是「还没开跑」的排队条；轮次队列里可能还躺着没弹的头，
        // 全清掉——批次已停，对账不继续。
        topicRoundQueue.clear()
    }

    /**
     * 「就按这些写」——**唯一开写闸**。此后逐篇：发一轮写作指令 → 等收尾 →
     * 用 179 的落库出口存正文 → 记账 → 下一篇。顺序落盘，哪篇没落在卡上逐行可见。
     */
    fun topicConfirmWrite() {
        val next = TopicFlowRules.reduce(topicFlow, TopicFlowRules.FlowEvent.ConfirmWrite) ?: return
        if (next.phase != TopicFlowPhase.WRITING) return
        topicFlow = next
        val n = next.writing?.queue?.size ?: return
        pendingNote = appCtx.getString(R.string.baopu_topic_note_started, n.toString())
        topicWriteNext()
    }

    /**
     * 发当前篇的写作指令（引擎忙 ⇒ 排队，收尾时自然轮到）。
     *
     * 第二百零二批：指令＝190 原文 ＋ 口味档案/范例段（[TasteProfile.writeInstruction]）。
     * 档案与范例库**每篇现读一次**——这样「设置页删了一条，下一轮就不按它」不需要任何失效回调。
     */
    private fun topicWriteNext() {
        val flow = topicFlow ?: return
        val w = flow.writing ?: return
        val cur = w.queue.getOrNull(w.done) ?: return
        val style = TopicSuggest.styleOf(flow.styleId)
        scope.launch {
            val injection = withContext(Dispatchers.IO) { ExampleBank.injectFor(appCtx, cur.seed, style) }
            // 读盘的这点时间里可能已经被「停下这批」或别的收尾推进 ⇒ 只认当前状态，不重复发
            val live = topicFlow ?: return@launch
            if (live.phase != TopicFlowPhase.WRITING || live.writing?.done != w.done) return@launch
            val instruction = TasteProfile.writeInstruction(cur.seed, style, injection)
            tastePreview = injection
            // 卡上/会话顶部那行「本次参考：《…》；避开：《…》」（派工单 §2 的可解释要求）
            TasteProfile.cardNote(injection)?.let { pendingNote = it }
            val sid = sessionId ?: engine.createSession(
                title = "题材批量写作",
                now = clock.nowMillis(),
            ).also { created ->
                sessionId = created
                recordSessionWorkspace(created)
            }
            topicPendingInstruction = instruction
            val verdict = engine.send(sid, instruction, emptyList())
            if (verdict == SendAcceptance.STARTED) resetRoundUsage()
            if (verdict.accepted) {
                topicRoundQueue.addLast(instruction)
                while (topicRoundQueue.size > 32) topicRoundQueue.removeFirst()
            } else {
                // 引擎拒收（别的会话占门等）⇒ 这篇没落，如实记账后接着试下一篇
                topicRecordArticle(TopicArticleResult(cur.seed.title, false, "引擎没接这一轮（${verdict.name}）"))
            }
        }
    }

    /**
     * 引擎每轮收尾（Settled）后到这里对账（refresh(force) 刚重读过 messages）。
     *
     * 配对：弹 [topicRoundQueue] 队首＝刚收尾那轮的用户文本；弹出来不是我们的指令
     * ⇒ 这轮是别人的（用户插话/上一轮遗留下来的），不动批次账。是我们的 ⇒ 单活跃门
     * 保证这条回复就是本篇正文（用户在我们写作期间又发的消息只会**排队**，不会插进
     * 这一轮）。正文判据用**不带用户关键词**的形态：指令里写了「微头条」，带着
     * userText 判会让任何短回复都算文章。
     */
    private fun topicBatchOnSettled() {
        val flow = topicFlow ?: return
        if (flow.phase != TopicFlowPhase.WRITING) return
        val instruction = topicPendingInstruction ?: return
        val head = topicRoundQueue.firstOrNull()
        // 队首不是我们的指令：别人的轮次收尾，弹掉它继续等（FIFO）
        if (head != instruction) {
            if (head != null) topicRoundQueue.removeFirst()
            return
        }
        topicRoundQueue.removeFirst()
        val cur = flow.writing?.queue?.getOrNull(flow.writing.done) ?: return
        val article = lastNonUserPartText(messages)
        when {
            engineState.value == RunState.ABORTED ->
                topicRecordArticle(TopicArticleResult(cur.seed.title, false, "这一轮被中止，没写成"))
            article.isBlank() ->
                topicRecordArticle(TopicArticleResult(cur.seed.title, false, "这一轮没有产出正文"))
            // 407：话题批落库走含字数的旧口径（isArticleLike）——聊天卡入口取消字数触发
            // 不影响这里（收的是「文章」，纯长文没有标题/围栏也该落）。
            !BaopuLongformPolicy.isArticleLike(article) ->
                topicRecordArticle(TopicArticleResult(cur.seed.title, false, "这轮回复不像一篇长文（太短/没结构），没落"))
            else -> scope.launch {
                val out = withContext(Dispatchers.IO) { BaopuLongformStore.save(appCtx, article, "md") }
                topicRecordArticle(
                    if (out.ok) TopicArticleResult(cur.seed.title, true, out.message, out.path)
                    else TopicArticleResult(cur.seed.title, false, out.message),
                )
            }
        }
    }

    /** 记一篇的账（reduce 自守相位；没记上＝重复收尾/相位已过，直接弃），还有下一篇就接着发。 */
    private fun topicRecordArticle(result: TopicArticleResult) {
        val cur = topicFlow ?: return
        val next = TopicFlowRules.reduce(cur, TopicFlowRules.FlowEvent.ArticleDone(result)) ?: return
        // done 没前进说明这条没记上（比如用户已「停下这批」）——不许重复收尾、重复便签
        if (next.writing?.done == cur.writing?.done) return
        topicFlow = next
        if (next.phase == TopicFlowPhase.DONE) topicBatchFinished(next) else topicWriteNext()
    }

    /** 整批收尾：写本地偏好（上次成功那套）＋一句话便签（几篇落、几篇没落）。 */
    private fun topicBatchFinished(flow: TopicFlowState) {
        val results = flow.writing?.results.orEmpty()
        val ok = results.count { it.ok }
        if (ok > 0) runCatching { topicPrefs.edit { putString("style_last", flow.styleId) } }
        topicPendingInstruction = null
        // 明细（哪篇落了/哪篇没落、为什么）在进度卡上逐行常驻；这里只给一句总结
        pendingNote = appCtx.getString(
            R.string.baopu_topic_note_done,
            results.size.toString(), ok.toString(), (results.size - ok).toString(),
        )
    }

    // ── 第五百四十七批 · 产出卡的请求与拒绝原因 ────────────────────────────

    /** 产出卡模板（assets/baopu/cards/output.produce.json）与它那两行的键。 */
    private val outputCardTemplate = "output.produce"
    private val outputRowCount = "count"
    private val outputRowFiles = "files"

    /**
     * 收尾（Settled）⇒ 本轮真有产出就发一条产出卡请求（IO 上收依据，主线程只赋值）。
     *
     * 触发点与 [topicBatchOnSettled] 同一处：`EngineEvent.Settled` 是「这个 run 真结束了」
     * 的唯一权威信号；`roundArtifacts` 跑前清空、收尾时按 `verifyTouched` 重算，
     * 所以「本轮写过哪些文本文件」在这里是最新的那一份。
     *
     * **闸不在这里判**：依据齐不齐由 [OutputCards.push] 一次判完（收集只负责收集），
     * 免得两处各判一遍、迟早判出两个答案。
     */
    private fun offerProduceCardOnSettle() {
        val artifacts = engine.roundArtifacts.value
        if (artifacts.isEmpty()) return
        scope.launch {
            val view = withContext(Dispatchers.IO) { citationView() }
            val citations = OutputCitationSources.collect(view)
            produceCardSeq += 1
            // 上一轮留下的「不出卡」原因到这一轮就过期了（与 465 的 topicCitationNote 同口径）。
            produceCardNote = null
            produceCardOffer = ProduceCardOffer(
                id = produceCardSeq,
                templateId = outputCardTemplate,
                values = mapOf(
                    outputRowCount to artifacts.size.toString(),
                    outputRowFiles to artifacts.joinToString("\n"),
                ),
                itemCount = artifacts.size,
                citations = citations,
                view = view,
            )
            com.example.zhengdao.core.RunLog.log(
                "抱朴产出卡：本轮产出 ${artifacts.size} 个文本文件、依据 ${citations.size} 条，交界面过闸",
            )
        }
    }

    /** 依据闸拒了这张产出卡：不出卡，但把理由说给人听（判据①「不出卡并给原因」）。 */
    internal fun noteProduceCardRejected(detail: String) {
        produceCardNote = detail
        com.example.zhengdao.core.RunLog.log("抱朴产出卡：依据闸拒 ⇒ 不出卡（$detail）")
    }

    /** 模板读不出（与 212 同口径：没有模板的卡就是空壳，宁可不弹）。 */
    internal fun noteProduceCardMissing() {
        produceCardNote = null
        com.example.zhengdao.core.RunLog.log("抱朴产出卡：模板 $outputCardTemplate 读不出 ⇒ 不出卡")
    }

    /**
     * 执行收料（A 段第 3/4 步）：私有复制 ＋ 两份清单 ＋ 索引镜像 ＋ 五步流水线。
     *
     * 顺序（派工单 A 段原话「每次收料，顺序不许改」）：先搬（含 `isolated` 标注与
     * 待删除清单），再跑流水线出 `整理/` 产出与 `_认脸索引.json`，最后首次提示一次。
     * **不删投递里的任何文件**（§2.8）。
     */
    private fun runImport(choice: MoveChoice) {
        askCard = null
        libraryNote = BaopuNote("收料处理中…", BaopuNoteLevel.Info)
        scope.launch {
            val imp = BaopuRuntime.libraryImport(appCtx)
            val store = BaopuRuntime.libraryStore(appCtx)
            val pipeline = BaopuRuntime.libraryPipeline(appCtx)
            val out = withContext(Dispatchers.IO) { imp.execute(choice, clock.nowMillis()) }
            // ① 索引镜像（library_item）：复制档当场标 isolated=0（A 段第 3 步）
            withContext(Dispatchers.IO) {
                out.copied.forEach { c ->
                    runCatching {
                        store.insertItemIfAbsent(
                            LibraryItem(
                                sha256 = c.sha256,
                                name = c.relPath,
                                size = c.size,
                                mtime = clock.nowMillis(),
                                source = LibrarySource.DELIVER,
                                isolated = c.isolated,
                                kind = LibraryKind.TEXT,
                                privatePath = c.privateRelPath,
                                createdAt = clock.nowMillis(),
                            ),
                        ).get()
                    }
                    if (!c.isolated) runCatching { store.markNotIsolated(c.sha256).get() }
                }
            }
            // ② 五步流水线（私有 → 整理/ ＋ _认脸索引.json）；同批跑两遍第二遍全记 duplicate
            val report = withContext(Dispatchers.IO) {
                pipeline.run(
                    source = LibrarySource.DELIVER,
                    isolatedBySha = out.copied.associate { it.sha256 to it.isolated },
                    onItem = { item ->
                        // 镜像写失败不该炸掉整趟收料（文件侧产出已经是真的）⇒ 单独兜住
                        runCatching {
                            store.insertItemIfAbsent(
                                LibraryItem(
                                    sha256 = item.sha256,
                                    name = item.name,
                                    size = item.size,
                                    mtime = item.mtime,
                                    source = item.source,
                                    isolated = item.isolated,
                                    kind = item.kind,
                                    createdAt = clock.nowMillis(),
                                ),
                            ).get()
                        }
                    },
                )
            }
            // ③ 首次搬原件提示一次（D 段第 2 条；记在 library_move_log，行在即提示过）
            val firstMove = withContext(Dispatchers.IO) {
                out.copied.isNotEmpty() && !store.hasNotice(noticeFirstMove)
            }
            if (firstMove) withContext(Dispatchers.IO) { runCatching { store.markNoticed(noticeFirstMove).get() } }

            val parts = mutableListOf<String>()
            when (choice) {
                MoveChoice.SKIP -> parts += "先不搬——投递里的件原样没动。"
                else -> {
                    val moved = out.copied.count { !it.alreadyThere }
                    parts += "收料完成：$moved 件进私有" +
                        if (out.copied.any { it.alreadyThere }) "（${out.copied.count { it.alreadyThere }} 件本来就在）" else ""
                    // 派工单 A 段第 3 步原话：选「复制」必须在 UI 上写明「这批没隔离」
                    if (choice == MoveChoice.COPY) {
                        parts += "；注意：选的是复制，共享区里还留着原件，这批没有隔离"
                    }
                    if (out.leftBehind.isNotEmpty()) parts += "；仍在投递 ${out.leftBehind.size} 件"
                    if (out.pendingDelete.isNotEmpty()) parts += "；待删除清单 ${out.pendingDelete.size} 件（在 整理/_待删除清单.json，删不删你定）"
                    if (out.rejected.isNotEmpty()) parts += "；被拒 ${out.rejected.size} 件"
                    parts += "；整理产出 ${report.processed.size} 件"
                }
            }
            if (firstMove) parts += "（首次搬原件：以后在 设置 → 终端与资料 → 抱朴 里能一键导出备份）"
            // §2：这句里带着「被拒 N 件」那半截失败——整句 8 秒蒸发后用户只记得"完成"，
            // 所以有被拒就按错误留痕（选「先不搬」那一档不报被拒，仍是 Info）。
            val rejectedCount = if (choice == MoveChoice.SKIP) 0 else out.rejected.size
            libraryNote = BaopuNote(parts.joinToString(""), BaopuNotePolicy.levelOfResult(rejectedCount))
            refreshBackupStats()
            // 第一百八十二批：收料完成即触发一次知识库增量（只发现变化，不全量重扫）。
            com.example.zhengdao.baopu.KnowledgeRefresh.request(
                appCtx,
                com.example.zhengdao.baopu.knowledge.KnowledgeRefreshRules.Trigger.IMPORT_DONE,
            )
        }
    }

    /** 导出原件（D 段第 1/3 条）：`textOnly` = 只导文本件那一档。 */
    fun exportOriginals(textOnly: Boolean) {
        exportBusy = true
        libraryNote = BaopuNote("导出中…", BaopuNoteLevel.Info)
        scope.launch {
            try {
                val pipeline = BaopuRuntime.libraryPipeline(appCtx)
                val store = BaopuRuntime.libraryStore(appCtx)
                val report = withContext(Dispatchers.IO) {
                    val onExported: (String, Long) -> Unit = { sha, at ->
                        runCatching { store.markExported(sha, at).get() }
                    }
                    if (textOnly) {
                        pipeline.exportKind(LibraryKind.TEXT, clock.nowMillis(), onExported)
                    } else {
                        pipeline.exportAll(clock.nowMillis(), onExported)
                    }
                }
                libraryNote = when {
                    // 一件都没导出去 = 这次动作没做成，用户得知道为什么 ⇒ Error 常驻
                    report.exported.isEmpty() -> BaopuNote(
                        "没有可导出的原件（索引是空的）。" +
                            (report.notes.firstOrNull()?.let { "（$it）" } ?: ""),
                        BaopuNoteLevel.Error,
                    )
                    else -> BaopuNote(
                        buildString {
                            append("导出完成：${report.exported.size} 件（在 整理/原件导出-<时间戳>/）")
                            if (report.notes.isNotEmpty()) append("；另有 ${report.notes.size} 条备注（跳过/撞名/失败）")
                        },
                        // 「另有 N 条备注（跳过/撞名/失败）」那半截是部分失败 ⇒ Error
                        BaopuNotePolicy.levelOfResult(report.notes.size),
                    )
                }
                refreshBackupStats()
            } finally {
                exportBusy = false
            }
        }
    }

    /** 读顶条要的两个数（db 读，走 IO；进页面与导出/收料后调）。 */
    fun refreshBackupStats() {
        scope.launch {
            val store = BaopuRuntime.libraryStore(appCtx)
            val s = withContext(Dispatchers.IO) {
                BackupStats(store.lastExportAt(), store.unexportedCount(), store.totalCount())
            }
            backupStats = s
        }
    }

    // ── 内部 ──────────────────────────────────────────────────────────────

    /**
     * 引擎事件一律**回到主线程**再刷新。
     *
     * 为什么（2026-10-17 真机两次实测对比）：引擎事件是从 `zd-baopu-run` 后台线程发的，
     * 在后台线程直接写 Compose 的 `mutableStateOf`（messages / interruptedStep）时，
     * 界面**有时**跟着变、有时不变——"续跑完了中断红字还挂着"就是这么来的。
     * 主线程里读库 + 写状态才稳定（同第㊳刀「View.post 对未 attach 的 View 无限期推迟」的教训：
     * 跨线程的界面更新要显式回到主线程，别指望别人替你切）。
     */
    private fun onEngineEvent(ev: EngineEvent) {
        // `Settled` 是"本轮彻底结束"的权威信号（引擎在释放单活跃门之后才发）⇒ 强制重算中断标记，
        // 不再靠 `runningNow()` 去猜（真机上猜错过一次：正常完成的会话红字挂着不下来）。
        // 引擎事件一律**回到主线程**再写状态（2026-10-17 真机两次实测：后台线程直写
        // Compose 状态会时灵时不灵）。
        val apply: () -> Unit = {
            if (ev is ConfirmRequest) {
                confirmCard = ev
                confirmRestored = false
                // 第二百二十三批：判定理由（同步来、必定有）——先于预览落位，
                // 这样卡一出现，"为什么问你"就已经在那一行里了。
                reasonLineFor = ev.callId to ev.reasonLine
                // 第二百二十批：影响提示——**卡先出、行后到**（预览跑在 IO 协程上，
                // 绝不挡出卡，也绝不挡动作）。算不出来就显示「后果未知」。
                impactLineFor = null
                queueImpactPreview(ev)
            }
            // 第二十四批 B 段：用户消息刚落库 ⇒ 把本轮附件补成 image part（B1）。
            // 必须在 refresh **之前**写：refresh 会重读 db，晚一步就要等下一次刷新才看得见图。
            // 线程纪律：apply 恒在主线程（上面那层判断保证），所以这里 db.write{}.get()
            // 只是等单写者把活干完，不会与引擎自己的写事务互相等待。
            if (ev is EngineEvent.MessagePersisted && ev.role == HistoryMessage.ROLE_USER) {
                // 路径随事件回来（排队时各自独立）——别再从一个共享格子里取。
                // 317：这一轮结论的锚（库 id）也在这同一刻结——续跑/重试不发这条事件，
                // 所以重跑覆盖同一行不另起。
                attachImageParts(ev.messageId, ev.imageRelPaths); lastUserMessageId = ev.messageId
                // 147：跑前基线（提炼游标同款）——只认本会话在此之后新增的 run_log 行。
                diaryMarkBeforeRun()
            }
            if (ev is EngineEvent.QueueChanged && ev.sessionId == sessionId) {
                queuedCount = ev.queued
            }
            // 顶栏玄览状态：只有浏览器工具在跑时才出现，本轮结束就撤（不留在屏上骗人）
            if (ev is EngineEvent.ScratchLeft) scratchLeft = ev.count
            if (ev is EngineEvent.ToolCallVisible) {
                // 并成一行不是洁癖：`onEngineEvent` 正顶在 detekt 的 60 行闸上（冻结区预算
                // 只降不升），判读本身在 readToolFailure 里。
                roundUsedTools = true; readToolFailure(ev) // 317 §二：这一跳读数命中哪一类失败
                com.example.zhengdao.baopu.browserActivityLine(ev.tool, ev.summary)?.let {
                    browserActivity = it
                }
                // 第一百六十九批 §3：子 Agent 批结束也是一次「长任务完成」。
                // 只报结果、不带 summary（summary 可能有正文）；前台/权限/合并窗口由
                // BaopuCompletionRules 判，重复事件不会刷屏。
                if (ev.tool == com.example.zhengdao.baopu.agent.multiagent.SubTaskTool.NAME) {
                    sessionId?.let {
                        com.example.zhengdao.baopu.BaopuCompletionNotifier.onSubAgentsFinished(
                            appCtx, it, ev.ok,
                        )
                    }
                }
            }
            val force = ev is EngineEvent.Settled
            if (force) browserActivity = null
            refresh(force)
            if (force) {
                // 第一百六十九批 §3：整轮结束的完成通知（后台才发；自带权限/合并判据）。
                // 普通问答没有工具调用 ⇒ 不算长任务，不打扰用户（派工单「不通知每条普通回复」）。
                // 放在其他收尾动作之前：日记/提炼失败不许把这条也吞掉。
                if (roundUsedTools) {
                    sessionId?.let {
                        com.example.zhengdao.baopu.BaopuCompletionNotifier.onRunSettled(
                            appCtx, it, engine.state.value, engine.notice.value,
                        )
                    }
                }
                roundUsedTools = false
                // 147：日记 upsert 放在 refresh 之后——stepRows 刚重读过，拿到的是本轮的最终行。
                diaryOnSettle()
                refineOnSettle()
                // 第八十六批：任务收尾 ⇒ 从已有记录生成提案候选（只生成、不应用）。
                // 放在 refineOnSettle 之后：学习卡在引擎收尾时已经出好，这里读的是同一轮。
                generateProposalCandidatesOnSettle()
                // 第一百六十八批：ProdEval 调用点（收尾触发；闸门默认关，
                // 关着这一行除了读一次 prefs 什么都不做；IO 上跑，不阻塞聊天）。
                scheduleProdEvalOnSettle()
                // 第三百零四批：评测自动触发（四条件：终态 FAILED/回滚、连续纠错、
                // 成功率跌破阈值、手动预留；限频后跑离线机械评测，证据进账本与
                // 未办成单/提案——不弹卡；IO 上跑，不阻塞聊天）。
                evalTriggerOnSettle()
                // 第四百二十八批：进化闭环接线 + 接管心跳扫（合并一行，给 onEngineEvent 留代码行余量）。
                wireBOnSettle()
                // 第一百零三批 §B②：被前置校验挡下的候选不出卡，但要给一句人话原因
                // （审计行在采样处已落 `[skill-body-selfcheck]` 锚）。
                noteFilteredLearn()
                // 第二十九批 B 段：用户在确认卡上拍过「停掉并切过来」⇒ 门一放就兑现那一下切换。
                // 放在这里而不是 acceptSessionSwitch 里死等：Settled 由引擎在释放单活跃门之后才发，
                // 是"这个 run 真结束了"的唯一权威信号（同上面对 interruptedStep 的那条口径）。
                consumePendingSwitch(); offerProduceCardOnSettle(); verifyOnSettle() // 547：本轮真有产出 ⇒ 产出卡请求（闸在 OutputCards 里判；317：本轮那一行验收结论收进台账。合并一行，给 onEngineEvent 留余量）
                // 第一百九十批：题材批量写作的逐篇对账（只在我们等的那轮上动作；
                // messages 已在 refresh(force) 里重读过，拿到的是刚落库的最终消息集）。
                topicBatchOnSettled()
            }
        }
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            apply()
        } else {
            main.post { apply() }
        }
    }

    // ── 第三百一十七批：那一行结论的收尾与出路 ────────────────────────────────

    /**
     * 一跳工具读数 ⇒ 记下它命中了 §二 的哪一类失败、发生在哪一页（有地址就连地址一起记）。
     *
     * 只认回执里真有的那两样（224 的 `needsHumanClick` 那一格、玄览器件族的 `ok=false`），
     * 都不命中 ⇒ 什么都不改（不猜「看起来像在等人」）。抽成独立函数是为了不在
     * [onEngineEvent] 里铺开——那个函数已经在冻结区的欠债名单上，别再给它加行。
     */
    private fun readToolFailure(ev: EngineEvent.ToolCallVisible) {
        VerifyNarrative.failureKindOf(ev.tool, ev.summary, ev.ok)?.let {
            roundFailureKind = VerifyNarrative.strongest(roundFailureKind, it)
        }
        val url = VerifyNarrative.failureUrlOf(ev.summary)
        if (url != null) {
            roundFailureUrl = url
            roundFailurePlace = VerifyNarrative.failurePlaceOf(ev.summary)
        }
    }

    /**
     * 收尾那一刻把这一行收进台账（判据①②的落点）。
     *
     * 两步，都不判断：① 把引擎算好的三态人话叠上本轮真实命中的失败类别（§二 那两类；
     * 纯问答轮没有验收单，页面照样能读失败 ⇒ **仍然出行**）；② 按锚收进 [VerifyLines]——
     * "同一轮只有一行"是那里结构上保证的，所以这里**不管**这一轮是不是已经有一行。
     */
    private fun verifyOnSettle() {
        val line = VerifyNarrative.withFailureKind(
            base = engine.roundVerifyLine.value,
            kind = roundFailureKind,
            location = roundFailurePlace,
            url = roundFailureUrl,
        )
        verifyLines = VerifyLines.absorb(verifyLines, lastUserMessageId, line)
        roundFailureKind = null
        roundFailurePlace = null
        roundFailureUrl = null
    }

    /**
     * 那一行下面的出路按钮（判据③：每个按钮都落到一个**真存在**的动作）。
     *
     * 四个去处全是既有通道，本批不开新的执行路径：
     * · 重试／再试一次 ⇒ [retryLastTurn]（引擎续跑，不新增用户消息）；
     * · 换个做法 ⇒ [BaopuIntents.requestPrompt] 预填输入框（只预填不发送，与 181 批
     *   「修一下」同一姿势——发不发由人定）；
     * · 你点一下玄览／去点 ⇒ [openInXuanlan]（有地址就带着地址交卷给玄览），
     *   没地址 ⇒ 至少把人送到玄览那一页（`requestBrowserTab`），**不许出现"点了没反应"**；
     * · 就这样，先记下来 ⇒ [TodoStore.add]（541 的账、565 的看板；判据④）。
     */
    fun onVerifyAction(line: VerifyLine, action: VerifyAction) {
        when (action) {
            VerifyAction.RETRY, VerifyAction.AGAIN -> retryLastTurn()
            VerifyAction.SWAP -> BaopuIntents.requestPrompt(
                verifySwapPrefillText(appCtx.resources),
                truncated = false,
            )

            VerifyAction.XUANLAN, VerifyAction.GO_TAP -> if (line.url.isNotBlank()) {
                openInXuanlan(line.url)
            } else {
                // 没地址 ⇒ 至少把人送到玄览那一页；**不编一个地址**，也不许"点了没反应"。
                com.example.zhengdao.ui.browser.BrowserHolder.requestBrowserTab()
            }

            VerifyAction.NOTE -> verifyNoteDown(line)
        }
    }

    /** 「就这样，先记下来」⇒ 写进未办成单，回执一句人话（点了必须有反应，负例④）。 */
    private fun verifyNoteDown(line: VerifyLine) {
        val res = appCtx.resources
        val summary = verifyTodoSummary(verifyNoteText(line, res))
        val source = verifyNoteSourceText(res)
        val root = workspaceRoot
        scope.launch {
            val write = withContext(Dispatchers.IO) {
                runCatching { TodoStore.add(root, summary, source, clock.nowMillis()) }
                    .getOrElse { TodoWrite.Refused(verifyNoteFailText(res)) }
            }
            // 级别随回执一起定：记上了是进度（8 秒自清），没记上是错误（常驻可点掉）。
            // 写成 `BaopuNote(文案, 级别)` 那一型——`NoteLevelTest` B5 拦的就是漏标级别的裸文案。
            val note = when (write) {
                is TodoWrite.Ok -> verifyNoteDoneText(res) to BaopuNoteLevel.Info
                is TodoWrite.Refused -> write.reason to BaopuNoteLevel.Error
            }
            skillNote = BaopuNote(note.first, note.second)
        }
    }

    // ── C 段提炼（本刀不跑模型：纯确定性推导，见 MemoryRefine 的 KDoc）────────

    /**
     * 一轮结束 ⇒ 提炼一次（派工单 C 段：Done/Aborted 时提炼，候选一律 PENDING、
     * 顺带恰好一条自省、**不额外多跑一轮模型**）。
     *
     * 触发点选在这里而不是 BaopuScreen 观察状态：`Settled` 由引擎在单活跃门**释放后**
     * 发，是「本轮彻底结束」的权威信号；[refresh] 刚在同一次主线程块里重读过 messages，
     * 这里拿到的就是刚落库的最终消息集。
     *
     * 事实三查（都不出进程、不联网）：用户原话（[readMessages] 已读出的 text part）、
     * 用过的工具（本轮消息里 tool part 的名字，去重保序）、步数与结束状态（run_log）。
     */
    private fun refineOnSettle() {
        val sid = sessionId ?: return
        // 游标切片与工具统计是纯判据（第七十二批抽到 BaopuRefineWindow）：返回 null = 没新输入
        val slice = BaopuRefineWindow.slice(
            messages = messages,
            sessionId = sid,
            markSession = refineMarkSession,
            markCount = refineMarkUserCount,
        ) ?: return
        refineMarkSession = sid
        refineMarkUserCount = slice.markCount

        val facts = MemoryRefine.SessionFacts(
            sessionId = sid,
            userTexts = slice.freshUserTexts,
            toolsUsed = slice.toolsUsed,
            steps = db.read { d ->
                d.rawQuery(
                    "SELECT COALESCE(MAX(step), 0) FROM run_log WHERE session_id = ?",
                    arrayOf(sid.toString()),
                ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
            },
            endState = db.read { d ->
                d.rawQuery(
                    "SELECT state FROM run_log WHERE session_id = ? ORDER BY id DESC LIMIT 1",
                    arrayOf(sid.toString()),
                ).use { c -> if (c.moveToFirst()) c.getString(0) ?: "Done" else "Done" }
            },
            now = clock.nowMillis(),
        )
        val r = MemoryRefine.refine(facts)
        // 追加（不冲掉用户还没过目的老候选）＋ 同正文去重 ＋ 上限截断（先到先得）
        val merge = BaopuRefineWindow.mergePending(pendingMemories, r.candidates, maxPending)
        if (merge.dropped > 0) {
            com.example.zhengdao.core.RunLog.log(
                "[baopu-refine] 待过目候选超过 $maxPending 条，截断 ${merge.dropped} 条（body 去重后仍超限）",
            )
        }
        pendingMemories = merge.kept
        introspectionNote = r.introspection.text
        runCatching {
            notePrefs.edit { putString("note_$sid", r.introspection.text) }
        }
    }

    // ── 提案候选（第八十六批）：任务后从已有记录生成，只存不应用 ─────────────

    /**
     * 一轮收尾 ⇒ 生成一次提案候选（派工单第八十六批 §1/§2）。
     *
     * **只生成、不应用**：候选写进 `抱朴记忆/提案候选.json` 等 82/⑤ 来读；
     * 这里绝不调 `SkillStore.apply` / `PersonaFiles.applyProposal` / `restore`，
     * 也不碰任何技能/人设文件。
     *
     * 输入全是**已有记录**：引擎刚出的学习卡（[RunEngine.learn]，主线程先快照）、
     * `skill_event` 的 use/decision 行、`run_log` 的工具行；不新抓用户正文、不跑模型。
     * 读库/读盘放在 IO 线程，收尾主线程只做一次状态快照，不压 UI。
     *
     * 第九十九批：生成之后**紧接着判定**（[judgeProposalCandidates]）——候选没人读就永远是
     * 死代码，判定结果进 [evolutionSuggestions] 与 `决策审计.jsonl`。判定失败只 log，
     * 不堵主流程（65/89 口径）；判定只影响展示与审计，不影响任何自动执行路径。
     */
    private fun generateProposalCandidatesOnSettle() {
        val sid = sessionId ?: return
        // Compose State 只在主线程读；先快照，再进 IO。
        val learn = engine.learn.value.orEmpty()
        val now = clock.nowMillis()
        scope.launch {
            val settled = runCatching {
                withContext(Dispatchers.IO) {
                    appendProposalCandidates(sid, learn, now)
                    val suggestions = judgeProposalCandidates()
                    // 第一百批：同一个收尾点复测「采纳之后」的效果——只判、只出建议卡，
                    // 不执行任何回滚（回滚要人点，见 rollbackPostAdoption）
                    suggestions to postAdoptionRecheck()
                }
            }
            settled.onFailure {
                com.example.zhengdao.core.RunLog.log(
                    "[baopu-proposal] 候选生成本轮失败（${it.javaClass.simpleName}）：${it.message}",
                )
            }
            // 回主线程再写状态（withContext 回来天然在 Main；失败就保留上一轮的判定）
            settled.onSuccess {
                evolutionSuggestions = it.first
                // 第一百零四批：效果卡进**队列**而不是「有就丢」——账本已记 SUGGESTED，
                // 丢掉＝再也不回（只弹一次被浪费在排队上）。同 eventId 去重。
                it.second?.let { notice ->
                    if (postAdoptionQueue.none { q -> q.eventId == notice.eventId }) {
                        postAdoptionQueue = postAdoptionQueue + notice
                    }
                }
            }
        }
    }

    /**
     * 读记录 → 纯判据生成 → 追加落盘（IO 线程）。返回真正写入的条数。
     *
     * 「同会话」口径（派工单 §1 的阈值都挂在这上面）：
     * - skill `use` 行本来就带 `session_id`，直接按它取；
     * - `decision` 行（第五十七批）当时没写 `session_id`，只能按**会话时间窗**
     *   `[session.created_at, now]` 取。单活跃门保证同一时刻只有一轮在跑，
     *   这是现有账本下最窄、可解释的口径（不新增列、不动 migration）。
     * - `run_log` 工具行带 `session_id`，直接按它取。
     */
    private fun appendProposalCandidates(
        sid: Long,
        learn: List<com.example.zhengdao.baopu.SkillRefine.LearnProposal>,
        now: Long,
    ): Int {
        val since = db.read { d ->
            d.rawQuery(
                "SELECT created_at FROM session WHERE id = ?",
                arrayOf(sid.toString()),
            ).use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }
        }.takeIf { it > 0L } ?: now

        val uses = db.read { d ->
            d.rawQuery(
                "SELECT id, name, ok, at, step FROM skill_event " +
                    "WHERE kind = 'use' AND session_id = ? ORDER BY id",
                arrayOf(sid.toString()),
            ).use { c ->
                buildList {
                    while (c.moveToNext()) {
                        add(
                            ProposalRules.SkillEvent(
                                id = c.getLong(0),
                                name = c.getString(1).orEmpty(),
                                ok = c.getInt(2) != 0,
                                atMs = c.getLong(3),
                                step = if (c.isNull(4)) null else c.getInt(4),
                            ),
                        )
                    }
                }
            }
        }

        val decisions = db.read { d ->
            d.rawQuery(
                "SELECT id, target, name, ok, at FROM skill_event " +
                    "WHERE kind = 'decision' AND at >= ? AND at <= ? ORDER BY id",
                arrayOf(since.toString(), now.toString()),
            ).use { c ->
                buildList {
                    while (c.moveToNext()) {
                        add(
                            ProposalRules.SkillEvent(
                                id = c.getLong(0),
                                name = c.getString(2).orEmpty(),
                                ok = c.getInt(3) != 0,
                                atMs = c.getLong(4),
                                target = c.getString(1).orEmpty().ifEmpty { "skill" },
                            ),
                        )
                    }
                }
            }
        }

        // 第六百二十批：多读一列已有的 `err`（不动记账写入）当作失败线索，供
        // `ToolFailureAttribution` 先分清「谁的错」。空串 ⇒ 未归因 ⇒ 不硬猜。
        val toolRuns = db.read { d ->
            d.rawQuery(
                "SELECT id, tool, ok, created_at, err FROM run_log " +
                    "WHERE session_id = ? AND tool != '' ORDER BY id",
                arrayOf(sid.toString()),
            ).use { c ->
                buildList {
                    while (c.moveToNext()) {
                        add(
                            ProposalRules.ToolRun(
                                id = c.getLong(0),
                                tool = c.getString(1).orEmpty(),
                                ok = c.getInt(2) != 0,
                                atMs = c.getLong(3),
                                err = c.getString(4).orEmpty(),
                            ),
                        )
                    }
                }
            }
        }

        val globalRoot = File(appCtx.filesDir, "抱朴记忆")
        val projectRoot = BaopuRuntime.workspaceRoot(appCtx)
        val store = ProposalCandidateStore.under(globalRoot)
        val pf = BaopuRuntime.personaFiles(appCtx)
        val personaText = listOfNotNull(
            pf.read(com.example.zhengdao.baopu.PersonaLayer.B_GLOBAL),
            pf.read(com.example.zhengdao.baopu.PersonaLayer.C_PROJECT),
        ).joinToString("\n")

        val input = ProposalRules.Input(
            sessionId = sid,
            nowMs = now,
            learn = learn,
            skillUses = uses,
            decisions = decisions,
            toolRuns = toolRuns,
            existingSkillBodies = readExistingSkillBodies(globalRoot, projectRoot),
            personaText = personaText,
            // 读失败 ⇒ 空 set（只记录的链断了也不拦生成；与 refineSkillsForSession 同口径）。
            rejectedIds = runCatching { readRejectedDecisionHashes() }.getOrDefault(emptySet()),
            pendingIds = store.listPending().mapTo(mutableSetOf()) { it.id },
        )
        val r = ProposalRules.generate(input)
        val written = store.appendNew(r.candidates, now)
        if (r.candidates.isNotEmpty() || r.dropped > 0 || r.skipped.isNotEmpty()) {
            // 只记计数与目标，不记 payload/用户正文（证据留痕的同一口径）。
            com.example.zhengdao.core.RunLog.log(
                "[baopu-proposal] 候选生成：产出 ${r.candidates.size} 条，写入 $written，" +
                    "跳过 ${r.skipped.size} 条，超上限丢弃 ${r.dropped} 条",
            )
        }
        return written
    }

    /** 两层技能正文（项目覆盖全局；只读，供「已有技能」去重）。 */
    private fun readExistingSkillBodies(globalRoot: File, projectRoot: File): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (dir in listOf(
            com.example.zhengdao.baopu.SkillRules.globalSkillDir(globalRoot),
            com.example.zhengdao.baopu.SkillRules.projectSkillDir(projectRoot),
        )) {
            val children = runCatching { dir.listFiles() }.getOrNull() ?: continue
            for (child in children) {
                if (!child.isDirectory) continue
                val f = File(child, com.example.zhengdao.baopu.SkillRules.SKILL_FILE)
                val text = runCatching {
                    if (f.isFile) f.readText(Charsets.UTF_8) else null
                }.getOrNull() ?: continue
                out[child.name] = text
            }
        }
        return out
    }

    // ── 进化闭环 v1（第九十九批）：候选判定（证据桥 → judge → 审计 → 状态）──────

    /**
     * 对 PENDING 候选逐条判定（派工单 §2）。**只读＋记账，不写技能/人设一个字节**：
     *   候选   ← [ProposalCandidateStore.listPending]（86 的唯一读口；已被 57 批拒绝留痕
     *            挡掉的同 hash 候选直接跳过，不重复判定）；
     *   效果   ← [com.example.zhengdao.baopu.SkillEffects.outcomesFor]（85 的按技能聚合）；
     *   自检   ← [com.example.zhengdao.baopu.dryRunSelfCheck]（84 判据层事前试跑，只读）；
     *   eval   ← [com.example.zhengdao.baopu.eval.selectEvalEvidence]（第一百六十八批：
     *            prod → 触发账本读数（507）→ 发版证据 的次序；都没有 ⇒ null ⇒ DEFER；
     *            来源与日期随证据带进审计与建议卡，不许两套分数混用）；
     *   决策   ← [EvolutionDecisionPort.decide]（88 决策口，每次调用恰好落一条审计）。
     *
     * 失败不阻塞主流程：任一条候选判定抛异常只 log 并跳过它（65/89「只记录不阻塞」），
     * 其余候选照判；整段失败由调用方兜（[generateProposalCandidatesOnSettle]）。
     *
     * @return 「候选＋判定」快照（进 [evolutionSuggestions] 供 UI 读；**只影响展示**）
     */
    private fun judgeProposalCandidates(): List<EvolutionSuggestion> {
        val globalRoot = File(appCtx.filesDir, "抱朴记忆")
        val store = ProposalCandidateStore.under(globalRoot)
        // 57 批拒绝留痕：同 hash 被明确拒绝过的候选不再判定（用户说「不」要算数）
        val rejected = runCatching { readRejectedDecisionHashes() }.getOrDefault(emptySet())
        val pending = store.listPending().filter { it.id !in rejected }
        if (pending.isEmpty()) return emptyList()

        val projectRoot = com.example.zhengdao.baopu.BaopuRuntime.workspaceRoot(appCtx)
        val audit = EvolutionAuditLog.under(globalRoot)
        // 决策口自带默认策略（全人批；L3 开关默认 false）——本类不实例化 EvolutionPolicy
        val port = EvolutionDecisionPort(audit = audit)
        // eval 证据：第一百六十八批起按**来源**选（派工单 §2 消费点 B）——
        // 优先 7 天内的个人生产证据（本机 files/eval/prod-result.json），
        // 否则回退发版证据（assets/eval/eval-result.json）；
        // 两者都没有 ⇒ null ⇒ policy 判 DEFER（不许默认过线）。
        // 507：第三来源＝触发账本读数的汇总（装配细节在 [selectEvalEvidenceForJudge]）。
        val evalResult = selectEvalEvidenceForJudge()
        // 第一百零九批：L3-lite **影子**。同一轮判定顺带问一句「若把低风险自动批准那条闸
        // 开起来，这条会批／会拒／会搁置」，只往 进化影子.jsonl 追加账。红线三条：
        //   不改候选状态、不自批、不碰开关（L3_AUTO_LOW_RISK 仍是 false，本类也不实例化策略）。
        val shadowLog = EvolutionShadowLog.under(globalRoot)
        val shadowAt = clock.nowMillis()
        val shadowRows = ArrayList<ShadowJudgement>(pending.size)

        // 第一百八十一批 #1：证据装配先行（每条各自兜，装不出来的只 log 跳过——
        // 65/89「只记录不阻塞」，与旧手写循环同口径），决策本体改走 88 批的
        // `decidePending`（此前控制器手写逐条 `port.decide`，把批量读口晾成生产零调用）。
        // 被拒留痕（rejected 上面已滤）与装配失败的候选都不进决策口：不判、不落审计。
        //
        // 第五百零七批：装配改走 **EvolutionEvidence → inputFor** 这条桥（99 批立的原装形状）
        // ——先装证据包，再经 `toAssessment`/`inputFor` 进决策口。装配点与桥从此是同一把尺
        // （不许长出第二套字段映射），触发账本喂进 eval 槽的读数也随同一个口进审计与影子。
        val evidences = LinkedHashMap<String, com.example.zhengdao.baopu.EvolutionEvidence>(pending.size)
        for (c in pending) {
            runCatching {
                evidences[c.id] = com.example.zhengdao.baopu.EvolutionEvidence(
                    effect = (
                        if (c.target.isNotBlank()) {
                            com.example.zhengdao.baopu.SkillEffects.outcomesFor(db, c.target)
                        } else {
                            emptyMap()
                        }
                        ),
                    effectSignalIds = com.example.zhengdao.baopu.evidenceIdsOf(c),
                    selfCheck = com.example.zhengdao.baopu.dryRunSelfCheck(
                        c,
                        skillFileOf(c.target, projectRoot, globalRoot),
                    ),
                    eval = evalResult,
                )
            }.onFailure {
                com.example.zhengdao.core.RunLog.log(
                    "[baopu-evolution] 候选证据装配跳过（${it.javaClass.simpleName}）：${it.message}",
                )
            }
        }
        val decisions = port
            .decidePending(
                store,
                com.example.zhengdao.baopu.EvolutionAssessmentSource { c ->
                    evidences[c.id]?.toAssessment(c.kind) ?: com.example.zhengdao.baopu.EvolutionAssessment()
                },
                operatorId = "settle",
            ) { c -> evidences.containsKey(c.id) }
            .associateBy { it.candidateId }

        val out = ArrayList<EvolutionSuggestion>(evidences.size)
        for (c in pending) {
            val suggestion = runCatching {
                val decision = decisions[c.id] ?: return@runCatching null
                // 影子要的 input 与 decidePending 内部喂决策口的是同一把尺（纯函数重放，
                // 507 起真走 inputFor——与决策口同一个组装函数，不是第二份手写映射）。
                val input = com.example.zhengdao.baopu.inputFor(c, evidences[c.id]!!)
                // 影子单独兜：账记不上**不许**把真判定一起带走——人是决定，影子只是数。
                runCatching {
                    shadowRows += shadowVerdictOf(input, decision, shadowAt)
                }.onFailure {
                    com.example.zhengdao.core.RunLog.log(
                        "[baopu-shadow] 影子判定跳过（${it.javaClass.simpleName}）：${it.message}",
                    )
                }
                EvolutionSuggestion(
                    candidateId = c.id,
                    kind = c.kind,
                    target = c.target,
                    payload = c.payload,
                    createdAt = c.createdAt,
                    recommendation = decision.recommendation,
                    confidence = decision.confidence,
                    riskClass = decision.riskClass,
                    requiresApproval = decision.requiresApproval,
                    reasons = decision.reasons,
                    // 第一百六十八批：证据来源与日期带上卡（UI 必须标「个人生产证据/发版证据」）。
                    evalSource = evalResult?.source,
                    evalRanAt = evalResult?.ranAt,
                )
            }.getOrElse {
                com.example.zhengdao.core.RunLog.log(
                    "[baopu-evolution] 候选判定跳过（${it.javaClass.simpleName}）：${it.message}",
                )
                null
            }
            if (suggestion != null) {
                // 第二百二十六批 G5：自检没过的候选不出卡（降级为一行日志）。
                // 判定与影子照常落账（上面已写），这里只决定"给不给用户看这张卡"。
                val selfCheck = evidences[c.id]?.selfCheck
                if (com.example.zhengdao.baopu.shouldPresentSuggestion(selfCheck)) {
                    out += suggestion
                } else {
                    com.example.zhengdao.core.RunLog.log(
                        "[baopu-evolution] 候选 ${c.id}（${c.target}）自检未过 ⇒ 不出卡" +
                            "（规则：${selfCheck?.failedRuleIds?.joinToString(",").orEmpty()}）",
                    )
                }
            }
        }
        if (shadowRows.isNotEmpty()) {
            // 落账 → 汇总，两步各自兜底：影子是攒给「以后开不开闸」看的数，
            // 记不上/读不动只 log，绝不回头堵住 99 那条判定链（65/89「只记录不阻塞」口径）。
            runCatching { shadowRows.forEach { shadowLog.record(it) } }.onFailure {
                com.example.zhengdao.core.RunLog.log(
                    "[baopu-shadow] 影子账本写入失败（本轮不记账）${it.javaClass.simpleName}: ${it.message}",
                )
            }
            runCatching {
                // 汇总读**整份账本**并按候选取最后一行：同一候选每轮都被重判，
                // 不去重就会把一致率灌满重复票。人工留痕读不到 ⇒ 本轮没有配对样本（不猜）。
                val dedup = latestByCandidate(shadowLog.load().orEmpty())
                val human = EvolutionShadowHuman.fromDb(db)
                com.example.zhengdao.core.RunLog.log(
                    "[baopu-shadow] " + shadowSummaryLine(tallyShadow(dedup), agreementShadow(dedup, human)),
                )
            }.onFailure {
                com.example.zhengdao.core.RunLog.log(
                    "[baopu-shadow] 汇总跳过（${it.javaClass.simpleName}）：${it.message}",
                )
            }
        }
        return out
    }

    /**
     * eval 证据的**生产读法**（168 的消费点 B ＋ 507 的第三来源；从判定流程里抽出来
     * 是为了让「次序与记账」只有一个家，判定函数只拿结果）：
     *
     *   ① 7 天内的个人生产证据（files/eval/prod-result.json）；
     *   ② 第五百零七批：触发账本最近 N 条读数的汇总（files/evolution/trigger-ledger.jsonl，
     *      此前这本账的唯一读者是限频预算——评了也白评）；同一天平上的**本机读数**，
     *      比随包的构建期快照新，插在 prod 与发版之间；同样受保鲜期约束（旧读数不冒充）；
     *   ③ 发版证据（assets/eval/eval-result.json）；
     *   都没有 ⇒ null ⇒ policy 判 DEFER（UNVERIFIABLE，不得当通过——不猜、不编分数）。
     *
     * 有生产证据但落到了更低优先级 ⇒ 留一行账（不许安静地换来源，按真落点记账）。
     */
    private fun selectEvalEvidenceForJudge(): com.example.zhengdao.baopu.EvolutionEval? {
        val prodEval = ProdEvalResultFile.latest(appCtx)
        val releaseEval = EvalResultFile.latest(appCtx)
        val triggerRows = runCatching {
            com.example.zhengdao.baopu.evolution.trigger.TriggerLedgerStore(
                com.example.zhengdao.baopu.evolution.trigger.EvalTriggerWiring.ledgerFile(appCtx),
            ).read()
        }.getOrDefault(emptyList())
        val triggerEval = com.example.zhengdao.baopu.triggerEvalOf(triggerRows)
        val evalResult = com.example.zhengdao.baopu.eval.selectEvalEvidence(
            prod = prodEval,
            release = releaseEval,
            now = clock.nowMillis(),
            trigger = triggerEval,
        )
        if (prodEval != null && evalResult !== prodEval) {
            val fellTo = when (evalResult?.source) {
                com.example.zhengdao.baopu.eval.EvalEvidenceSource.TRIGGER -> "本机触发评测读数"
                com.example.zhengdao.baopu.eval.EvalEvidenceSource.RELEASE -> "发版证据"
                else -> "无证据（按 DEFER 判）"
            }
            com.example.zhengdao.core.RunLog.log(
                "[baopu-eval] 个人生产证据已过期（ranAt=${prodEval.ranAt}），本次判定按$fellTo",
            )
        }
        return evalResult
    }

    /**
     * 候选目标技能在盘上的文件（项目层优先、全局层兜底；两层都没有 ⇒ null = 首写）。
     *
     * 只读现查，给 [com.example.zhengdao.baopu.dryRunSelfCheck] 判「回滚走哪条路」用——
     * 查找优先级与 [readExistingSkillBodies] 同一口径（项目覆盖全局）。
     */
    private fun skillFileOf(name: String, projectRoot: File, globalRoot: File): File? {
        if (name.isBlank()) return null
        val project = File(
            File(
                com.example.zhengdao.baopu.SkillRules.projectSkillDir(projectRoot),
                name,
            ),
            com.example.zhengdao.baopu.SkillRules.SKILL_FILE,
        )
        if (project.isFile) return project
        val global = File(
            File(
                com.example.zhengdao.baopu.SkillRules.globalSkillDir(globalRoot),
                name,
            ),
            com.example.zhengdao.baopu.SkillRules.SKILL_FILE,
        )
        return global.takeIf { it.isFile }
    }

    // ── 采纳后效果回环（第一百批）：记事件 → 窗口复测 → **只出建议卡** ──────────────
    // （效果卡队列 postAdoptionQueue 声明在决策卡槽那一节——它同时是槽位的数据源）

    /**
     * 回环端口：读数走 85 的 `SkillEffects.outcomesFor`，版本走盘上正文的 sha12。
     *
     * 两个依赖都现取现传（不在端口里 new DB），所以端口本身可以拿假数据直测。
     */
    private fun postAdoptionPort(): com.example.zhengdao.baopu.PostAdoptionPort {
        val globalRoot = File(appCtx.filesDir, "抱朴记忆")
        val projectRoot = com.example.zhengdao.baopu.BaopuRuntime.workspaceRoot(appCtx)
        return com.example.zhengdao.baopu.PostAdoptionPort(
            log = com.example.zhengdao.baopu.PostAdoptionLog.under(globalRoot),
            readOutcomes = { name ->
                runCatching { com.example.zhengdao.baopu.SkillEffects.outcomesFor(db, name) }.getOrNull()
            },
            versionOf = { name ->
                skillFileOf(name, projectRoot, globalRoot)
                    ?.let { com.example.zhengdao.baopu.SkillAudit.shaOf(it) }
                    ?: "-"
            },
        )
    }

    /**
     * 采纳**之前**的基线（第一百批 §1 的三态）。
     *
     * 顺序是硬的：这个函数必须在写盘之前调用。写完之后再读，读到的就已经混进了
     * 「采纳后」的样本——那样比出来的增量永远偏小，等于把效果藏起来。
     */
    private fun postAdoptionBaseline(name: String): PreAdoptionBaseline {
        val globalRoot = File(appCtx.filesDir, "抱朴记忆")
        val projectRoot = com.example.zhengdao.baopu.BaopuRuntime.workspaceRoot(appCtx)
        val file = skillFileOf(name, projectRoot, globalRoot)
        // 文件本来不存在 ⇒ 基线全 0 是事实（不是「读不到」）
        if (file == null) return PreAdoptionBaseline(emptyMap(), com.example.zhengdao.baopu.PostAdoptionBaseline.NEW)
        return runCatching {
            PreAdoptionBaseline(
                com.example.zhengdao.baopu.SkillEffects.outcomesFor(db, name),
                com.example.zhengdao.baopu.PostAdoptionBaseline.MEASURED,
            )
        }.getOrElse {
            // 读不到就标 UNKNOWN：判定时只出 DEFER，绝不当 0 用
            com.example.zhengdao.core.RunLog.log(
                "抱朴：采纳前基线读失败（记 UNKNOWN）${it.javaClass.simpleName}: ${it.message}",
            )
            PreAdoptionBaseline(emptyMap(), com.example.zhengdao.baopu.PostAdoptionBaseline.UNKNOWN)
        }
    }

    /**
     * 记一条采纳事件（**写盘之后**，因为「有没有备份」要现读一次）。
     *
     * 名字过不了 85 的名字闸门 ⇒ 整条不写并 log（与 `SkillEffects.toStmt` 同口径：
     * 名字里混进正文/用户原话就不许进账本）。
     */
    private fun recordPostAdoption(
        channel: com.example.zhengdao.baopu.PostAdoptionChannel,
        candidateId: String?,
        skillName: String,
        file: java.io.File?,
        baseline: PreAdoptionBaseline,
    ) {
        if (com.example.zhengdao.baopu.SkillEffects.nameToken(skillName) == null) {
            com.example.zhengdao.core.RunLog.log("抱朴：采纳事件的名字过不了闸门，不记（channel=$channel）")
            return
        }
        val backups = file?.let { com.example.zhengdao.baopu.SkillStore.backupsOf(it) }.orEmpty()
        val now = clock.nowMillis()
        val event = com.example.zhengdao.baopu.PostAdoptionEvent(
            eventId = "adopt-" + (candidateId ?: skillName) + "-" + now,
            channel = channel,
            candidateId = candidateId,
            skillName = skillName,
            skillVersion = file?.let { com.example.zhengdao.baopu.SkillAudit.shaOf(it) } ?: "-",
            appliedAtMs = now,
            baseline = baseline.counts,
            baselineSource = baseline.source,
            // 现读：写完之后盘上到底有没有备份（不按「应该备了」写 true）
            rollbackAvailable = backups.isNotEmpty(),
            backupIds = backups.mapNotNull {
                it.name.substringAfter(com.example.zhengdao.baopu.SkillStore.BACKUP_MARK, "")
                    .takeIf(String::isNotBlank)
            },
        )
        postAdoptionPort().onAdopted(event)
    }

    /**
     * 复测所有还开着的事件（挂在会话收尾，见 [generateProposalCandidatesOnSettle]）。
     *
     * 失败只 log：采纳后效果是账本，不该把收尾流程拖垮（57/65/89 同口径）。
     *
     * @return 本轮新要弹的那一张卡（通常 0 张）
     */
    private fun postAdoptionRecheck(): com.example.zhengdao.baopu.PostAdoptionNotice? =
        runCatching { postAdoptionPort().recheck().firstOrNull() }.getOrElse {
            com.example.zhengdao.core.RunLog.log(
                "抱朴：采纳后复测失败（不影响收尾）${it.javaClass.simpleName}: ${it.message}",
            )
            null
        }

    /**
     * 卡上点「回滚」⇒ **唯一**会真的换文件的入口（人批之后）。
     *
     * 走到这里说明用户刚点过按钮，`approvedBy` 就是「人批」这件事本身；
     * 失败要把原因说出来，并**保留卡**（让人可以再试或改主意）。
     *
     * 第一百零四批：入参从「当前那张」改成 eventId——决策中心里也能对排队中的
     * 某一张动手，不再隐式绑定槽位。
     */
    fun rollbackPostAdoption(eventId: String) {
        val notice = postAdoptionQueue.firstOrNull { it.eventId == eventId } ?: return
        postAdoptionQueue = postAdoptionQueue.filter { it.eventId != eventId }
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                if (notice.channel == com.example.zhengdao.baopu.PostAdoptionChannel.SKILL_PROPOSAL) {
                    // 人设索引没有「技能正文」可滚：这条通道不出口滚卡（没有量尺 ⇒ 永远 DEFER），
                    // 万一到了这里也只是指路，不擅自动人设。
                    com.example.zhengdao.baopu.PostAdoptionRollbackResult.Rejected(
                        "人设索引的回滚请到设置页用人设回滚，这里不代劳",
                    )
                } else {
                    val globalRoot = File(appCtx.filesDir, "抱朴记忆")
                    val projectRoot = com.example.zhengdao.baopu.BaopuRuntime.workspaceRoot(appCtx)
                    val file = skillFileOf(notice.skillName, projectRoot, globalRoot)
                    val backups = file?.let { com.example.zhengdao.baopu.SkillStore.backupsOf(it) }.orEmpty()
                    val r = com.example.zhengdao.baopu.PostAdoptionRollback.applyOnUserApproval(
                        channel = notice.channel,
                        rollbackAvailable = backups.isNotEmpty(),
                        approvedBy = "user",
                        skillFile = file,
                        personaFile = null,
                        stamp = com.example.zhengdao.core.TimeFormats.fileStamp(),
                    )
                    if (r is com.example.zhengdao.baopu.PostAdoptionRollbackResult.Done) {
                        postAdoptionPort().recordUserAction(
                            eventId = notice.eventId,
                            action = com.example.zhengdao.baopu.PostAdoptionAction.APPLIED,
                            verdict = notice.verdict,
                            reason = notice.reason,
                            delta = notice.delta,
                        )
                    }
                    r
                }
            }
            // 失败（Rejected）⇒ 把卡放回去，别逼人再等一轮收尾
            if (result is com.example.zhengdao.baopu.PostAdoptionRollbackResult.Rejected) {
                postAdoptionQueue = postAdoptionQueue + notice
            }
            skillNote = when {
                result is com.example.zhengdao.baopu.PostAdoptionRollbackResult.Done ->
                    BaopuNote("已回滚到备份：${result.backupName}", BaopuNoteLevel.Info)

                else -> BaopuNote(
                    "没回滚：${(result as com.example.zhengdao.baopu.PostAdoptionRollbackResult.Rejected).reason}",
                    BaopuNoteLevel.Error,
                )
            }
        }
    }

    /** 卡上点「先留着」⇒ 接受风险，结案不再提。 */
    fun keepPostAdoption(eventId: String) {
        val notice = postAdoptionQueue.firstOrNull { it.eventId == eventId } ?: return
        postAdoptionQueue = postAdoptionQueue.filter { it.eventId != eventId }
        scope.launch {
            withContext(Dispatchers.IO) {
                postAdoptionPort().recordUserAction(
                    eventId = notice.eventId,
                    action = com.example.zhengdao.baopu.PostAdoptionAction.DISMISSED,
                    verdict = notice.verdict,
                    reason = notice.reason,
                    delta = notice.delta,
                )
            }
            skillNote = BaopuNote("这条建议不再提：${notice.skillName}", BaopuNoteLevel.Info)
        }
    }

    /** 卡上点「稍后处理」⇒ 只关卡，事件**仍未结案**，下次收尾再判。 */
    fun laterPostAdoption(eventId: String) {
        val notice = postAdoptionQueue.firstOrNull { it.eventId == eventId } ?: return
        postAdoptionQueue = postAdoptionQueue.filter { it.eventId != eventId }
        scope.launch {
            withContext(Dispatchers.IO) {
                postAdoptionPort().recordUserAction(
                    eventId = notice.eventId,
                    action = com.example.zhengdao.baopu.PostAdoptionAction.LATER,
                    verdict = notice.verdict,
                    reason = notice.reason,
                    delta = notice.delta,
                )
            }
        }
    }

    // ── 技能沉淀（第十九批）：会话封卷 → 提炼 → 提案等确认 ──────────────────

    /**
     * 封卷当前会话（点「新会话」的第一步）：写 `closed_at` → 提炼一次 → **成功才写**
     * `refined_at`。提炼抛异常 ⇒ refined_at 不写，留给下次启动自检补算（K6）。
     */
    private fun closeCurrentSession() {
        // 触发点判据（K6）：技能提炼只挂在会话封卷，每轮结束留给记忆候选
        if (com.example.zhengdao.baopu.SkillRefine.skillTriggerFor("new_session") == null) return
        val sid = sessionId ?: return
        val now = clock.nowMillis()
        db.write { d ->
            val stmt = com.example.zhengdao.baopu.BaopuSql.markSessionClosed(sid, now)
            d.execSQL(stmt.sql, stmt.args)
        }
        val ok = runCatching { refineSkillsForSession(sid) }
            .onFailure {
                com.example.zhengdao.core.RunLog.log(
                    "[baopu-skill] 封卷提炼失败（${it.javaClass.simpleName}）：${it.message} ⇒ 留给下次启动补算",
                )
            }
            .isSuccess
        if (ok) markRefined(sid, now)
    }

    /** 启动自检补算（K6 的另一半）：封了卷没提炼成功的会话，每个只补一次。 */
    private fun selfCheckUnclosedSessions() {
        // 触发点判据（K6）：启动自检也是技能提炼的合法触发点
        if (com.example.zhengdao.baopu.SkillRefine.skillTriggerFor("startup") == null) return
        val ids = db.read { d ->
            val out = mutableListOf<Long>()
            val stmt = com.example.zhengdao.baopu.BaopuSql.listUnclosedRefinements()
            d.rawQuery(stmt.sql, stmt.args).use { c ->
                while (c.moveToNext()) out += c.getLong(0)
            }
            out
        }
        for (sid in ids) {
            val ok = runCatching { refineSkillsForSession(sid) }
                .onFailure {
                    com.example.zhengdao.core.RunLog.log(
                        "[baopu-skill] 自检补算失败（${it.javaClass.simpleName}）：${it.message}",
                    )
                }
                .isSuccess
            if (ok) markRefined(sid, clock.nowMillis())
        }
    }

    private fun markRefined(sid: Long, at: Long) {
        db.write { d ->
            val stmt = com.example.zhengdao.baopu.BaopuSql.markSessionRefined(sid, at)
            d.execSQL(stmt.sql, stmt.args)
        }
    }

    /**
     * 对一个会话跑技能提炼（封卷与补算共用）：从库里读该会话的用户原话（不依赖
     * 当前视图——补算时 [messages] 是别的会话），产出 [PersonaProposal]（PENDING）
     * 进 [pendingSkillProposals] 等用户拍板。**这里绝不写人设**（K4：未确认不落盘）。
     *
     * 索引总量两层合计超 20 ⇒ 拒绝并提示先删旧的（[skillNote]），**不许靠截断兜底**（K2）。
     */
    private fun refineSkillsForSession(sid: Long) {
        val pf = com.example.zhengdao.baopu.BaopuRuntime.personaFiles(appCtx)
        val bText = pf.read(com.example.zhengdao.baopu.PersonaLayer.B_GLOBAL)
        val cText = pf.read(com.example.zhengdao.baopu.PersonaLayer.C_PROJECT)
        val globalLines = com.example.zhengdao.baopu.SkillRules.parseIndexLines(
            bText, com.example.zhengdao.baopu.MemoryScope.GLOBAL,
        )
        val projectLines = com.example.zhengdao.baopu.SkillRules.parseIndexLines(
            cText, com.example.zhengdao.baopu.MemoryScope.PROJECT,
        )
        val facts = com.example.zhengdao.baopu.MemoryRefine.SessionFacts(
            sessionId = sid,
            userTexts = readUserTextsFor(sid),
            now = clock.nowMillis(),
        )
        // 第五十七批 §1.3：被丢弃过的候选（名称＋正文摘要 hash）这一轮直接跳过——
        // 丢弃留痕的另一半：丢过的东西不许下轮再端上来。读失败 ⇒ 空 set（只记录的链
        // 断了也不拦提炼，与「记录不阻塞」同一口径）。
        val rejectedKeys = runCatching {
            readRejectedDecisionHashes()
        }.getOrDefault(emptySet())
        val r = com.example.zhengdao.baopu.SkillRefine.refine(
            facts, globalLines + projectLines, rejectedKeys,
        )
        if (r.candidates.isEmpty()) {
            if (r.dropped > 0) {
                skillNote = BaopuNote(
                    appCtx.resources.getQuantityString(R.plurals.skill_refine_dropped, r.dropped, r.dropped),
                    BaopuNoteLevel.Error,
                )
            }
            return
        }
        val total = globalLines.size + projectLines.size
        // 上限判据只有一处算术（BaopuIndexBudget，第七十二批抽出）
        if (BaopuIndexBudget.wouldExceed(total, r.candidates.size)) {
            // K2：超上限 ⇒ 拒绝并提示先删旧的（不是截断）
            skillNote = BaopuNote(
                appCtx.resources.getQuantityString(
                    R.plurals.skill_cap_reached, total, total, com.example.zhengdao.baopu.SkillRules.INDEX_CAP,
                ),
                BaopuNoteLevel.Error,
            )
            return
        }
        for (c in r.candidates) {
            val layer = if (c.scope == com.example.zhengdao.baopu.MemoryScope.GLOBAL) {
                com.example.zhengdao.baopu.PersonaLayer.B_GLOBAL
            } else {
                com.example.zhengdao.baopu.PersonaLayer.C_PROJECT
            }
            val current = pf.read(layer).orEmpty()
            val add = com.example.zhengdao.baopu.SkillRules.addIndexLine(
                current,
                com.example.zhengdao.baopu.SkillRules.IndexLine(c.scope, c.name, c.scenario),
            )
            val newText = (add as? com.example.zhengdao.baopu.SkillRules.EditResult.Ok)?.newText
                ?: continue
            if (newText == current) continue
            val reason = appCtx.getString(
                if (c.fromUser) R.string.skill_reason_user else R.string.skill_reason_refine,
            )
            val proposal = com.example.zhengdao.baopu.PersonaRules.propose(layer, current, newText, reason)
                ?: continue // A 内核不可提案（K5）——B/C 不会走到这，防御性跳过
            pendingSkillProposals = pendingSkillProposals + proposal
        }
    }

    /** 从库里读一个会话的全部用户原话（text part 的 payload 就是正文，按序）。 */
    private fun readUserTextsFor(sid: Long): List<String> = db.read { d ->
        val out = mutableListOf<String>()
        d.rawQuery(
            "SELECT part.payload FROM message JOIN part ON part.message_id = message.id " +
                "WHERE message.session_id = ? AND message.role = 'user' AND part.kind = 'text' " +
                "ORDER BY message.seq ASC, part.seq ASC",
            arrayOf(sid.toString()),
        ).use { c ->
            while (c.moveToNext()) {
                val t = c.getString(0)
                if (!t.isNullOrBlank()) out += t
            }
        }
        out
    }

    /**
     * 技能提案：采纳。落盘前**再查一次**两层合计上限（用户可能刚在设置页手动加过）；
     * 走 [PersonaFiles.applyProposal]——它只收 PENDING 且可写层（K4 的执行面）。
     */
    fun confirmSkillProposal(p: com.example.zhengdao.baopu.PersonaProposal) {
        val pf = com.example.zhengdao.baopu.BaopuRuntime.personaFiles(appCtx)
        val total = com.example.zhengdao.baopu.SkillRules.totalIndexCount(
            pf.read(com.example.zhengdao.baopu.PersonaLayer.B_GLOBAL),
            pf.read(com.example.zhengdao.baopu.PersonaLayer.C_PROJECT),
        )
        val scope = if (p.layer == com.example.zhengdao.baopu.PersonaLayer.B_GLOBAL) {
            com.example.zhengdao.baopu.MemoryScope.GLOBAL
        } else {
            com.example.zhengdao.baopu.MemoryScope.PROJECT
        }
        val adding = BaopuIndexBudget.addedIndexLines(p.proposed, p.current, scope)
        if (BaopuIndexBudget.wouldExceed(total, adding)) {
            skillNote = BaopuNote(
                appCtx.resources.getQuantityString(
                    R.plurals.skill_cap_reached, total, total, com.example.zhengdao.baopu.SkillRules.INDEX_CAP,
                ),
                BaopuNoteLevel.Error,
            )
            return
        }
        // 第五十批：落盘前记快照；采纳成功且真的落了盘才排自检
        val personaTarget = TargetSnapshot.of(pf.fileOf(p.layer), TargetKind.PERSONA)
        val ok = pf.applyProposal(p)
        if (!ok) {
            skillNote = BaopuNote(
                appCtx.getString(R.string.skill_apply_failed),
                BaopuNoteLevel.Error,
            )
            return
        }
        pendingSkillProposals = pendingSkillProposals.filterNot { it === p }
        // 第五十七批 §1.3：采纳留痕（名字/摘要从 proposed 比 current 多出的那一行提）
        recordSkillDecisionFor(p, adopted = true, detail = null)
        // 第一百批 §1：记采纳事件（人设索引通道）。这一条**没有技能正文**（file = null ⇒
        // 版本记 "-"、备份记 false）：技能效果信号本来也量不到人设索引，所以它之后只会
        // 得到 DEFER，不会凭「没有效果信号」被判成变差——这是刻意的保守，不是漏做。
        val indexName = com.example.zhengdao.baopu.SkillRefine.proposalNameOf(p)
        if (indexName != null) {
            // 注意：本函数上面有个同名局部 val scope（MemoryScope），协程作用域要显式取成员
            this.scope.launch {
                withContext(Dispatchers.IO) {
                    val baseline = runCatching {
                        PreAdoptionBaseline(
                            com.example.zhengdao.baopu.SkillEffects.outcomesFor(db, indexName),
                            com.example.zhengdao.baopu.PostAdoptionBaseline.MEASURED,
                        )
                    }.getOrElse {
                        PreAdoptionBaseline(emptyMap(), com.example.zhengdao.baopu.PostAdoptionBaseline.UNKNOWN)
                    }
                    recordPostAdoption(
                        channel = com.example.zhengdao.baopu.PostAdoptionChannel.SKILL_PROPOSAL,
                        candidateId = null,
                        skillName = indexName,
                        file = null,
                        baseline = baseline,
                    )
                }
            }
        }
        // 第五十批：采纳成功且真的落了盘才排自检（v1）
        scheduleSelfCheck(scene = "人设/索引提案采纳", targets = listOf(personaTarget))
    }

    /** 技能提案：丢弃（只在内存列表里移除——PENDING 本来就没落盘，没有文件可删）。 */
    fun discardSkillProposal(
        p: com.example.zhengdao.baopu.PersonaProposal,
        reason: String? = null,
    ) {
        pendingSkillProposals = pendingSkillProposals.filterNot { it === p }
        // 第五十七批 §1.3：丢弃留痕（理由可空不强制；记了 hash，下轮提炼跳过同一候选）
        recordSkillDecisionFor(p, adopted = false, detail = reason?.take(120))
    }

    // ── 第五十七批 §1.3：采纳/丢弃留痕（skill_event 表；只记录、写失败只 log）────

    /**
     * 记一条 decision（学习卡候选口径：名字＋content 摘要 hash）。
     * 写失败只 RunLog——留痕是账本不是闸门，账本卡住业务就是本末倒置（红线原话口径）。
     */
    private fun recordSkillDecision(name: String, adopted: Boolean, hash: String?, detail: String?) {
        runCatching {
            val stmt = com.example.zhengdao.baopu.BaopuSql.insertSkillDecision(
                "skill", name, adopted, hash, detail, clock.nowMillis(),
            )
            db.write { d -> d.execSQL(stmt.sql, stmt.args) }
                .get(3, java.util.concurrent.TimeUnit.SECONDS)
            // 第五百二十五批：卡片被采纳 ⇒ 许愿灰度的一次真实使用（幂等键＝卡片 id；
            // 不在灰度期 ⇒ 只留痕不计数）。只加这一行调用，上面的记录逻辑一个字没动。
            if (adopted) runCatching {
                com.example.zhengdao.baopu.agent.WishUsageWiring.onCardAdopted(appCtx, name)
            }
        }.onFailure {
            com.example.zhengdao.core.RunLog.log(
                "抱朴：skill_decision 记录失败（不影响本轮）${it.javaClass.simpleName}: ${it.message}",
            )
        }
    }

    /** 封卷确认卡候选口径：名字/摘要从 proposed 比 current 多出的那一行提（提不出 ⇒ 不记 hash）。 */
    private fun recordSkillDecisionFor(
        p: com.example.zhengdao.baopu.PersonaProposal,
        adopted: Boolean,
        detail: String?,
    ) {
        val name = com.example.zhengdao.baopu.SkillRefine.proposalNameOf(p)
        if (name == null) {
            com.example.zhengdao.core.RunLog.log("抱朴：提案留痕提不出名字，只记条目不记 hash")
            recordSkillDecision("（提不出名字）", adopted, hash = null, detail = detail)
            return
        }
        recordSkillDecision(name, adopted, com.example.zhengdao.baopu.SkillRefine.dedupeKeyOfProposal(p), detail)
    }

    /** 被**丢弃**过的候选去重键全集（提炼时跳过；读失败由调用方当空 set 处理）。 */
    private fun readRejectedDecisionHashes(): Set<String> {
        val stmt = com.example.zhengdao.baopu.BaopuSql.rejectedDecisionHashes()
        return db.read { d ->
            d.rawQuery(stmt.sql, stmt.args).use { c ->
                buildSet {
                    while (c.moveToNext()) c.getString(0)?.let { add(it) }
                }
            }
        }
    }

    /**
     * 清掉技能动作那句话。
     *
     * 第六十一批 §2：同 [clearLibraryNote]——进度走 8 秒自清，错误只走用户那一击。
     */
    fun clearSkillNote() {
        skillNote = null
    }

    /**
     * 重读消息列表 ＋ 中断标记 ＋ 记忆候选（一次 db 读，不逐事件逐表）。
     *
     * P2-1（第五十六批）：**库读全部在 `Dispatchers.IO` 上做**。旧实现在主线程直读
     * `readMessages` / `readStepRows` / `interruptedStep`——引擎事件每个都回主线程调一次
     * refresh，消息多时逐帧掉。状态写回仍留主线程：2026-10-17 真机两次实测过「后台线程
     * 直写 Compose 状态会时灵时不灵」，那条教训不变，所以只搬读、不搬写。
     *
     * 对外语义不变：`force` 仍表示「不看在不在跑，直接重算中断标记」；更新顺序
     * （消息 → 步骤行 → 自省便签 → 中断标记 → 确认卡 → 压缩细条 → 记忆候选）与原实现一致。
     *
     * @param force true = 不看"在不在跑"，直接重算中断标记（[EngineEvent.Settled] 专用）
     */
    fun refresh(force: Boolean = false) {
        scope.launch {
            val sid = sessionId
            val recomputeInterrupt = force || !runningNow()
            val queued = if (sid == null) 0 else engine.queuedCount(sid)
            val snap = if (sid == null) null else withContext(Dispatchers.IO) {
                // 第九十一批：记忆一次读、两处用（候选列表 ＋ 注入预算预览），
                // 不再在 refresh 收尾时回主线程读文件。
                val memories = store.loadAll()
                RefreshSnapshot(
                    messages = readMessages(sid),
                    stepRows = readStepRows(sid),
                    interruptedStep = if (recomputeInterrupt) BaopuRuntime.interruptedStep(db, sid) else null,
                    pendingGone = pendingStore.load(sid) == null,
                    compression = runCatching { SessionCompressionStore(db).latest(sid) }.getOrNull(),
                    memories = memories,
                    injectionPreview = MemoryInjectionBudget.plan(
                        memories.filter { it.status == MemoryStatus.CONFIRMED },
                        clock.nowMillis(),
                    ),
                )
            }
            messages = snap?.messages ?: emptyList()
            // 步骤卡汇总行跟着消息一起刷（同一轮生命周期；只读一条 SELECT，跟着 refresh 走最省心）
            stepRows = snap?.stepRows ?: emptyList()
            // 排队计数跟引擎内存队列走（切回页面/后台跑完都靠这一下对齐）
            if (sid != null) queuedCount = queued
            if (introspectionNote == null && sid != null) {
                introspectionNote = runCatching { notePrefs.getString("note_$sid", null) }.getOrNull()
            }
            // 中断标记：**引擎在跑的时候不刷新**。真机实测（2026-10-17）两条教训：
            // ① 跑到第 N 步时库里最后一条 run_log 正是 Thinking/Acting，此刻重算会把
            //    "正在思考"误读成"被杀了"——所以运行中跳过；
            // ② 判"在不在跑"**不能看 `engine.state`**：那是后台线程写的 Compose State，
            //    主线程读到的可能是旧值（本次实测读到过 DONE），于是运行中照样重算并误报。
            //    改用 `ActiveSessionGate`（AtomicReference，跨线程立即可见）——它在整个
            //    循环期间被持有，收尾 finally 里才释放，正是"本轮还没结束"的真值。
            // 收尾那一下引擎会发 `EngineEvent.Settled`，带着 `force = true` 过来，因此
            // "跑完了红字还不下来"这种情况不可能再出现（不依赖上面那个判据的对错）。
            if (recomputeInterrupt) interruptedStep = snap?.interruptedStep ?: -1
            // 确认卡的生命周期跟 DB 的 pending 行走（派工单 §3.3）：活的卡在等 ⇒ 库里
            // 有行；引擎超时/处理完清行 ⇒ 卡跟着消失（不等用户手动关——T4 的「卡消失」）。
            if (confirmCard != null && snap?.pendingGone == true) {
                confirmCard = null
                confirmRestored = false
            }
            // 压缩细条跟着库走：压成功那一刻库里才有行，细条才出现（失败/跳过 ⇒ 不出现，
            // 不许凭空报「已压缩」）。一条主键查询，跟着 refresh 走最省心，也最不容易漂。
            val rec = snap?.compression
            if (sid != null && rec != null) {
                engine.restoreCompression(rec.summary, rec.compressedIds.toSet())
                compressionNote = CompressionNote(count = rec.compressedIds.size, summary = rec.summary)
            }
            refreshMemory(snap?.memories, snap?.injectionPreview)
        }
    }

    /** [refresh] 在 IO 上读到的一批快照（读与写分开：读在 IO，写回主线程）。 */
    private data class RefreshSnapshot(
        val messages: List<BaopuUiMessage>,
        val stepRows: List<BaopuStepRow>,
        val interruptedStep: Int?,
        val pendingGone: Boolean,
        val compression: com.example.zhengdao.baopu.CompressionRecord?,
        /** 第九十一批：全会话记忆（IO 段读，主线程只消费）。 */
        val memories: List<MemoryEntry>,
        /** 第九十一批：注入预算只读预览（纯计算，不写盘、不删记忆）。 */
        val injectionPreview: MemoryInjectionBudget.Plan,
    )

    /** 本轮是否还在跑（单活跃门的持有即"在跑"）。 */
    private fun runningNow(): Boolean =
        com.example.zhengdao.baopu.agent.ActiveSessionGate.current() != null

    /**
     * 读全会话 run_log 活动行（十六批第一件 · **只读**；SQL 是
     * [com.example.zhengdao.baopu.BaopuSql.RUN_LOG_STEPS_SELECT] 那一条常量）。
     * 汇总判据不在这里：窗口切片与步数/失败数/用时全在 UI 层纯函数（可 JVM 直测）。
     */
    private fun readStepRows(sessionId: Long): List<BaopuStepRow> = db.read { d ->
        d.rawQuery(
            com.example.zhengdao.baopu.BaopuSql.RUN_LOG_STEPS_SELECT,
            arrayOf(sessionId.toString()),
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        BaopuStepRow(
                            tool = c.getString(0),
                            ok = c.getInt(1) == 1,
                            latencyMs = if (c.isNull(2)) 0L else c.getLong(2),
                            err = if (c.isNull(3)) "" else c.getString(3),
                            createdAt = c.getLong(4),
                        ),
                    )
                }
            }
        }
    }

    /**
     * 刷新记忆候选与注入预算预览。
     *
     * [all] / [preview] 由 [refresh] 在 IO 段读好传入；其它调用点（确认/忘记之后）
     * 不传 ⇒ 沿用旧行为现场读（这两处是低频用户操作，不在每帧热路径上）。
     */
    private fun refreshMemory(
        all: List<MemoryEntry>? = null,
        preview: MemoryInjectionBudget.Plan? = null,
    ) {
        val entries = all ?: store.loadAll()
        memoryCandidates = entries.filter { it.status == MemoryStatus.CANDIDATE }
        memoryInjectionPreview = preview ?: MemoryInjectionBudget.plan(
            entries.filter { it.status == MemoryStatus.CONFIRMED },
            clock.nowMillis(),
        )
    }

    private fun readMessages(sessionId: Long): List<BaopuUiMessage> = db.read { d ->
        d.rawQuery(
            "SELECT message.id, message.role, message.created_at, part.kind, part.payload " +
                "FROM message LEFT JOIN part ON part.message_id = message.id " +
                "WHERE message.session_id = ? ORDER BY message.seq ASC, part.seq ASC",
            arrayOf(sessionId.toString()),
        ).use { c ->
            // 装配判据（plan 进 msg.plan、tool JSON、空消息丢不丢）是纯函数，
            // 第七十二批抽到 BaopuMessageAssembler；这里只把游标摊成行。
            val rows = buildList {
                while (c.moveToNext()) {
                    add(
                        BaopuPartRow(
                            messageId = c.getLong(0),
                            role = c.getString(1),
                            createdAt = if (c.isNull(2)) 0L else c.getLong(2),
                            kind = if (c.isNull(3)) "text" else c.getString(3),
                            payload = if (c.isNull(4)) "" else c.getString(4),
                        ),
                    )
                }
            }
            BaopuMessageAssembler.assemble(rows)
        }
    }

    /** 索引同步（0b 定的职责：文件是真相，SQLite 只是索引）。 */
    private fun syncIndex(entry: com.example.zhengdao.baopu.MemoryEntry) {
        db.write { d ->
            val stmt = com.example.zhengdao.baopu.BaopuSql.upsertMemory(entry)
            d.execSQL(stmt.sql, stmt.args)
        }
    }
}
