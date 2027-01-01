// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 依据：抱朴-Agent设计-程枢版 §2 状态机（每步迁移一次 SQLite 事务；max_steps=300（189 起＝3 段×100；此前 2026-10-19 两次上调 16→48→120，见 RunRules）；
// 一步 = 一次模型轮次；确认批不计步；全局单活跃会话；通道熔断）+ §8 错误矩阵。
//
// 2026-10-17（抱朴刀 3）：纯判据拆去 `RunRules.kt`、历史编解码拆去 `HistoryCodec.kt`、
// 确认制内核拆去 `ConfirmFlow.kt`——派工单 §9 行数纪律「单文件新增 ≤400 行；
// 超了拆文件」。本文件只剩引擎壳（状态机 + 接线 + 落库）。
package com.example.zhengdao.baopu.agent

import androidx.compose.runtime.State
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.core.database.sqlite.transaction
import com.example.zhengdao.baopu.AssembledPrompt
import com.example.zhengdao.baopu.BaopuDb
import com.example.zhengdao.baopu.BaopuPreset
import com.example.zhengdao.baopu.BaopuSql
import com.example.zhengdao.baopu.Compressor
import com.example.zhengdao.baopu.ContextAssembler
import com.example.zhengdao.baopu.HardFacts
import com.example.zhengdao.baopu.BudgetTable
import com.example.zhengdao.baopu.HistoryMessage
import com.example.zhengdao.baopu.LlmClient
import com.example.zhengdao.baopu.LlmEvent
import com.example.zhengdao.baopu.LlmMessage
import com.example.zhengdao.baopu.LlmUsage
import com.example.zhengdao.baopu.MemoryLayout
import com.example.zhengdao.baopu.MemoryRules
import com.example.zhengdao.baopu.MemoryStore
import com.example.zhengdao.baopu.PendingStore
import com.example.zhengdao.baopu.PersonaFiles
import com.example.zhengdao.baopu.PersonaRules
import com.example.zhengdao.baopu.PlanRules
import com.example.zhengdao.baopu.PlanStore
import com.example.zhengdao.baopu.Provider
import com.example.zhengdao.baopu.ReflectionWiring
import com.example.zhengdao.baopu.ShotTier
import com.example.zhengdao.baopu.ShotTierRule
import com.example.zhengdao.baopu.TokenBudget
import com.example.zhengdao.baopu.science.time.Clock
import com.example.zhengdao.baopu.science.time.RealClock
import com.example.zhengdao.baopu.ScaffoldSwitches
import com.example.zhengdao.baopu.ScreenshotConsent
import com.example.zhengdao.baopu.ScreenshotSwitchConsent
import com.example.zhengdao.baopu.ScreenSwitch
import com.example.zhengdao.baopu.ScreenSwitchDesk
import com.example.zhengdao.baopu.SensitivePage
import com.example.zhengdao.baopu.SessionCompressionStore
import com.example.zhengdao.baopu.inspect.DeviationLedger
import com.example.zhengdao.baopu.inspect.LoopTiming
import com.example.zhengdao.baopu.SessionPendingStore
import com.example.zhengdao.baopu.SessionPlanStore
import com.example.zhengdao.baopu.SkillRefine
import com.example.zhengdao.baopu.SkillRules
import com.example.zhengdao.baopu.StepRef
import com.example.zhengdao.baopu.TaskMode
import com.example.zhengdao.baopu.TaskModeBoundary
import com.example.zhengdao.baopu.VisionConsent
import com.example.zhengdao.baopu.VisionFiles
import com.example.zhengdao.baopu.VisionRouting
import com.example.zhengdao.baopu.harness.AcceptanceGate
import com.example.zhengdao.baopu.harness.AcceptanceLayer
import com.example.zhengdao.baopu.harness.AcceptanceTier
import com.example.zhengdao.baopu.harness.CircuitVerdict
import com.example.zhengdao.baopu.harness.AppendArbiter
import com.example.zhengdao.baopu.harness.EnvBaseline
import com.example.zhengdao.baopu.harness.EnvBaselineInput
import com.example.zhengdao.baopu.harness.DoneEvidence
import com.example.zhengdao.baopu.harness.DoneJudge
import com.example.zhengdao.baopu.harness.HarnessSwitches
import com.example.zhengdao.baopu.harness.ModelRetry
import com.example.zhengdao.baopu.harness.TokenCircuit
import com.example.zhengdao.baopu.harness.TokenReading
import com.example.zhengdao.baopu.kernel.BaopuKernel
import com.example.zhengdao.baopu.loops.AppendOutcome
import com.example.zhengdao.baopu.loops.Loop
import com.example.zhengdao.baopu.loops.LoopReadingRow
import com.example.zhengdao.baopu.loops.LoopReadingsLedger
import com.example.zhengdao.baopu.loops.SourceKind
import com.example.zhengdao.baopu.loops.Status
import com.example.zhengdao.baopu.plan.AmendRiskBaseline
import com.example.zhengdao.baopu.plan.AmendRiskProbe
import com.example.zhengdao.baopu.plan.AmendRiskRecheck
import com.example.zhengdao.baopu.plan.ContractApprovalRules
import com.example.zhengdao.baopu.plan.ContractDeviation
import com.example.zhengdao.baopu.plan.ContractDeviationAction
import com.example.zhengdao.baopu.plan.ContractDeviationRules
import com.example.zhengdao.baopu.plan.GoalBoard
import com.example.zhengdao.baopu.plan.GoalRules
import com.example.zhengdao.baopu.plan.PlanContractBoard
import com.example.zhengdao.baopu.plan.PlanContractCards
import com.example.zhengdao.baopu.plan.PlanContractRules
import com.example.zhengdao.baopu.plan.PlanPledgeAmendCards
import com.example.zhengdao.baopu.plan.PlanPledgeAmendRules
import com.example.zhengdao.baopu.plan.PlanPledgeAmendRules.AmendDecision
import com.example.zhengdao.baopu.plan.PlanPledgeBoard
import com.example.zhengdao.baopu.plan.PlanPledgeCards
import com.example.zhengdao.baopu.plan.PlanPledgeRules
import com.example.zhengdao.baopu.verify.ArtifactVerifier
import com.example.zhengdao.baopu.verify.ChancellorWiring
import com.example.zhengdao.baopu.verify.Finding
import com.example.zhengdao.baopu.verify.RunContractWiring
import com.example.zhengdao.baopu.verify.RoundTrace
import com.example.zhengdao.baopu.verify.ShapeRules
import com.example.zhengdao.baopu.verify.ValueGateWiring
import com.example.zhengdao.baopu.verify.VerifyTargets
import com.example.zhengdao.baopu.wire.ToolDeclSnapshot
import com.example.zhengdao.core.RunLog
import com.example.zhengdao.core.TaskContract
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking

/** 引擎状态（程枢版 §2 状态表；UI 只读这些）。 */
enum class RunState { IDLE, THINKING, ACTING, AWAIT_CONFIRM, COMPRESSING, ABORTED, DONE }

/**
 * 全局单活跃会话门（程枢版 §2 补录：一次只允许一个活跃会话；
 * 后台会话不允许自动跑）。
 *
 * 进程级单例：两个入口（Tab 重进/深链）抢同一个会话时要看到同一扇门。
 */
internal object ActiveSessionGate {
    private val active = java.util.concurrent.atomic.AtomicReference<String?>(null)

    /** @return true = 抢到（或本就持有）；false = 别的会话正活跃。 */
    fun tryAcquire(sessionKey: String): Boolean {
        while (true) {
            val cur = active.get()
            if (cur == null) {
                if (active.compareAndSet(null, sessionKey)) return true
            } else {
                return cur == sessionKey
            }
        }
    }

    /**
     * 释放（2026-10-18 真机修正）：**必须按值比较**再 CAS。
     *
     * 原来写的是 `active.compareAndSet(sessionKey, null)` —— `AtomicReference`
     * 用的是**引用相等**，而 `"id:$sessionId"` 每次都是新字符串 ⇒ CAS 永远失败，
     * 门放不掉。症状：跑完一轮后**换一个会话**发送被挡（「已有另一个会话在跑」），
     * 同一会话重发却能过（[tryAcquire] 用的是 `==`）——真机排查了两次才定位。
     */
    fun release(sessionKey: String) {
        while (true) {
            val cur = active.get() ?: return
            if (cur != sessionKey) return
            if (active.compareAndSet(cur, null)) return
        }
    }

    fun current(): String? = active.get()
}

/** 给 UI 的事件（引擎 → 界面；界面不回数据给引擎，只观察）。 */
sealed interface EngineEvent {
    /**
     * 一条消息落库完成（UI 从 db 重读列表——先落库再渲染）。
     *
     * [imageRelPaths]（第一百一十七批）：这条**用户消息自己的**图片相对路径。
     * 排队后不能再用控制器里的单个 `pendingImagePaths` 字段——两条带图消息会串。
     */
    data class MessagePersisted(
        val messageId: Long,
        val role: String,
        val imageRelPaths: List<String> = emptyList(),
    ) : EngineEvent

    /** 工具调用可见卡（入参出参摘要；UI 渲染后仍从 db 读全量）。 */
    data class ToolCallVisible(val tool: String, val summary: String, val ok: Boolean) : EngineEvent

    /** 需要人看一眼（停下问人 / 熔断 / 步数耗尽——都是"可报告地失败"）。 */
    data class AskUser(val message: String) : EngineEvent

    /** 收尾时把抱朴自己造的 `临时/` 垃圾移进回收站，搬走了几个（2026-10-20 用户口径）。 */
    data class ScratchLeft(val count: Int) : EngineEvent

    /**
     * 本轮彻底收尾（单活跃门**已释放**、`run_log` 收尾行**已落库**）：UI 该重读一次库。
     *
     * 为什么必须单独有这一条（2026-10-17 真机实测）：收尾那一下如果没人通知 UI，
     * 界面就会一直停在"运行中最后一次刷新"的值上——正常完成的会话仍显示
     * 「上次中断于第 N 步（进程当时被杀了）」。判据本身没错（`run_log` 最后一条是
     * `Done` 就算没中断），错在**没人去重算**。
     */
    data object Settled : EngineEvent

    /**
     * 某会话排队条数变了（第一百一十七批）：入队/开跑/清空时发。
     *
     * UI 只更新输入栏上方那一行，不为了一个数字重读整库。
     */
    data class QueueChanged(val sessionId: Long, val queued: Int) : EngineEvent
}

/**
 * 运行引擎（刀 1 · A 段）——**状态机 + 刹车 + 每步一次 SQLite 事务**。
 *
 * ## 线程模型
 * - 循环跑在 `zd-baopu-run`（daemon 单线程）：一次只有一个会话在跑（单活跃门）；
 * - 网络阻塞解析在 `LlmClient.netExecutor`（`zd-baopu-net`）：sink 回调在它上面，
 *   本类用 [CountDownLatch] 等本轮流结束（run 线程等，不占 UI）；
 * - 工具执行在 `zd-baopu-tool`（GuardPipeline 的 ToolRunner 里）。
 *
 * ## 每步一次事务（程枢版 §2）
 * 步迁移（IDLE→THINKING→ACTING→…）+ 该步落库（message/part + session.interrupted_step）
 * 包在一个事务里 ⇒ 进程在任何时刻被杀，重进都能看到一致的一步。
 *
 * ## UI 状态绑定（第⑮刀经验）
 * [state]/[step] 是 `mutableStateOf` + [State]，**不裸 @Volatile**。
 */
internal class RunEngine(
    /**
     * 当前通道（刀 1 补丁：熔断后会被换成候选通道）。
     * 构造期仍由 [com.example.zhengdao.baopu.BaopuRuntime.build] 注入**一份**，
     * 之后只在熔断降级时改写，别处不换。
     */
    @Volatile private var provider: Provider,
    private val db: BaopuDb,
    private val registry: ToolRegistry,
    private val pipeline: GuardPipeline,
    private val personaFiles: PersonaFiles? = null,
    private val memoryStore: MemoryStore? = null,
    private val spillRoot: () -> File,
    /**
     * 缩图实现（第二十四批 C 段追加）：手机照片普遍 3 MB 上下，超过单张 2 MB 的图上送前先缩。
     *
     * 为什么由外部注入：解码/重编码要 Android `Bitmap`，引擎自己要能在 JVM 里跑
     * （单测喂假实现就能验「超限先缩、缩不成必须报原因」两条）；真实现是 `ImageShrink`。
     */
    private val shrinkImage: ((File) -> com.example.zhengdao.baopu.VisionFiles.ShrinkOutcome)? = null,
    /**
     * 截图目录的根（第一百七十七批；268 改指系统截屏夹的父目录）。
     *
     * 生产传 `Environment.getExternalStorageDirectory()/Pictures`（＝`<SD根>/Pictures`）：
     * `VisionFiles.load` 的越界判据要认这第二个根，抱朴才读得到自己截的图——268 起截图
     * 全落 `<SD根>/Pictures/Screenshots/`（系统截屏夹），相对路径 `Screenshots/…` 在这里
     * 解析。默认 `{ null }` ⇒ 关闭第二个根，存量调用点（含 JVM 测试）一个字都不用改。
     */
    private val shotRoot: () -> File? = { null },
    /**
     * 熔断后的候选（刀 1 补丁 ＋ 第一百三十一批 ②）：入参（当前通道, 失败原文），返回候选或 null。
     *
     * 为什么不给引擎一个"通道列表"：Key 只该在 ProviderPrefs 手里，引擎拿到的
     * 已经是拼好的 [Provider]（含 Key），它不需要知道 Key 从哪来。
     * 为什么要多收一个失败原文、为什么不直接返回 Provider：见 [RunRules.ChannelCandidate]。
     */
    private val channelFallback: (Provider, String) -> RunRules.ChannelCandidate? = { _, _ -> null },
    /**
     * 第六百三十单：MCP 全局预算装配器（每步在组装 tools 数组前调一次）。
     *
     * null ＝ 未接线（默认）：MCP 工具全量进 tools 数组，行为与从前逐字节一致。
     * 生产由 BaopuRuntime 注入 [com.example.zhengdao.baopu.mcp.McpBudgetWiring]；
     * 它把装载名单写进注册表（[ToolRegistry.setMcpLoadedNames]），本引擎自己
     * **不过滤** tools 数组——G2 门禁钉的「判据只有一条链」原样成立。
     */
    private val mcpAssembler: com.example.zhengdao.baopu.mcp.McpTurnAssembler? = null,
    /**
     * 安全点切换效应（第六十四批）：入参 (当前通道 id, 目标通道 id)，
     * 返回重建后的新 Provider；null = 没切过去（调用方要回滚并留因）。
     *
     * 写只经 [com.example.zhengdao.baopu.ProviderPrefs]（BaopuRuntime 装配层
     * 注入，引擎不持 context——与 [channelFallback] 同一纪律：Key 不进引擎）。
     * 引擎的 [provider] 字段只许两处被写：①熔断降级（含 ② 换 Key，同一个口子）②本效应的安全点切换。
     */
    private val switchChannel: (String, String) -> Provider? = { _, _ -> null },
    /**
     * 并行读段的执行器（第九十二批）。默认就是生产口径（读池 `zd-baopu-tool-read` ＋ 墙钟）；
     * 单测要控时序/池大小时注入自己的（引擎本身要 Android SQLite，JVM 里起不来，
     * 所以并行段的时序用例都在 `ToolSchedulingTest` 里直接驱这个执行器）。
     */
    private val batchRunner: ToolBatchRunner = ToolBatchRunner(),
    /**
     * 知识库自动注入（第一百二十八批）：入参＝本轮用户输入，出参＝要拼进本轮输入
     * 末尾的一节 note（或 null＝不注入）。
     *
     * 为什么是注入的函数而不是持存储：索引文件在 App 私有目录，引擎自己要能在 JVM 里跑
     * （单测不注入就没有自动注入，既有用例一个都不动）；真实现由装配层闭包
     * `KbTools.store` 提供（Context 只出现在 BaopuRuntime）。
     */
    private val kbRecall: ((String) -> String?)? = null,
    /**
     * 649 批一：内容创作资料包的**挂载判定口**（入参＝本轮用户输入，出参＝挂不挂）。
     *
     * 为什么是注入的闭包：判定要读设置开关（Context）与包索引（磁盘），引擎两样都不持
     * （与 [kbRecall] 同一条纪律）；真实现由装配层给（`BaopuRuntime` 里 `ContentPackGate`
     * ＋`PackStore.l1Hits`）。
     *
     * **每轮都调、每轮都写回**（包括 false）：挂载是逐轮的，不是会话内一挂到底——
     * 上一轮命中了这个话题、这一轮换了话题，工具就该收回去。
     */
    private val packMount: ((String) -> Boolean)? = null,
    /**
     * 提示词抓取口（第四百五十九批）：入参＝(这一步拼好的 system 段原文, 当前通道)。
     *
     * 为什么是注入的闭包而不是持 Context：引擎不持 Context（与 [kbRecall]／
     * [channelFallback] 同一条纪律），落盘与开关都在装配层（`BaopuRuntime`）。
     * **默认 null ⇒ 行为与今天逐字节相同**（JVM 测试与所有既有调用点一个字都不用改）。
     * 它只收不还：返回 Unit，没有任何回写提示词的通道（派工单边界「只读复制」）。
     */
    private val promptTap: ((String, Provider) -> Unit)? = null,
    /**
     * user 段抓取口（第一千三百批）：入参＝(这一步拼好的本轮用户消息原文, 当前通道)。
     *
     * 为什么和 [promptTap] 分开两根：459 的 system 抓取点与既有源级闸钉死（只许一处、
     * 位置固定），一根改成「同时递两段」会破那条闸；1300 只**新增**这根平行口，默认 null
     * ⇒ 所有既有调用点逐字节不变。注入行九个行头挂在 [rest]（本轮用户消息）末尾，
     * 这里原样递出去，不改 738 拼装、不改请求体、不改 1185（派工单边界）。
     */
    private val userTap: ((String, Provider) -> Unit)? = null,
    private val log: (String) -> Unit = { RunLog.log(it) },
    /**
     * 会话任务队列（152批 F 可注入缝）：生产默认 [DefaultSessionRunQueue]（117批原实现）；
     * 单测注入替身构造「poll 后 stop 到达」的确定性时序。注入只换队列本体，停止/排队
     * 语义由 [QueueStopGate] 的同锁协议钉死，替身不许改。
     */
    private val runQueue: SessionRunQueue = DefaultSessionRunQueue(),
    /**
     * 第一百六十五批 · 人设包：返回本轮要套用的用户模板（null＝不套包，按抱朴默认人设走）。
     *
     * 为什么是注入的闭包而不是持存储：包正文在工作区文件里，装配层（BaopuRuntime）负责
     * 按工作区读设置；引擎不持 Context。**默认 null ⇒ 提示词与今天逐字节相同**（判据 1）。
     * 包只作为 C 段前面的一段文本，碰不到工具注册表、GuardPipeline 与 A 内核。
     */
    private val personaPack: (() -> com.example.zhengdao.baopu.PersonaPackPayload?)? = null,
    /**
     * 编排开关（第二百一十四批 · 183-a）：true = 一轮可提交多条 tool_calls，
     * 整批结果合成**一条**编号回灌（[BatchRules]）。
     *
     * 默认 `{ false }` ⇒ **关掉＝今天的行为一行不改**（构造不传就永远是 native 路径；
     * JVM 测试也因此不用碰 SharedPreferences）。生产由装配层接
     * `OrchestrationGate.enabledNow(appCtx)`。
     */
    private val orchestrationEnabled: () -> Boolean = { false },
    /** 第五百六十批：脚手架开关（历史预过滤/压卡摘要）。默认开＝今天行为一行不改。 */
    private val historyPrefilterEnabled: () -> Boolean = { true },
    private val compressionPromptEnabled: () -> Boolean = { true },

    /**
     * 第三百八十八单（离场值守）的锁屏探针：**开值守且锁着屏** ⇒ 弹卡闸把卡压进队列
     * （388 派工单：锁屏期间不弹卡，进队列）。默认 `{ false }` ⇒ 不开值守的行为一行不改；
     * 生产由装配层接 `UnattendedStatus.awayAndLocked()`——引擎不摸 SharedPreferences、
     * 不摸 KeyguardManager（与 orchestrationEnabled 同一条"Context 只在装配层"的老规矩）。
     */
    private val awayLocked: () -> Boolean = { false },

    /**
     * 388 离场值守的事件口：卡被**离场锁屏**这一格压进队列的那一刻调用（装配层据此
     * 记值守账＋发高优先通知；免打扰/夜间压下的不归它管——那两路的账 330/379 已记）。
     * 默认空操作 ⇒ 值守未接线时行为不变。
     */
    private val awayEvent: (String) -> Unit = {},
    /**
     * 停机记录的落盘壳（第五百零七批）：人手叫停 ⇒ 落盘；重启 App/重启手机 ⇒ 引擎
     * 构造时读回，「仍是停的」。**默认 null ⇒ 纯内存行为**（既有 JVM 用例一个字不用改）；
     * 生产由装配层接 App 私有目录的文件（模型工具够不着 ⇒ 没有改掉停机记录的通道，
     * 解除只能人做——发一条新消息，或把活跃点切到别的会话）。
     */
    private val stopState: StopStateStore? = null,
    /**
     * 982 时钟注入（不可回放总根的第一刀）：落库时刻/账本时间戳/截止期全部从这口钟读，
     * 引擎体不再直调系统墙钟（本文件原 57 处直调归零＝判据 C2）。
     *
     * 为什么是注入而不是 object 直取：回放、单测（[FixedClock] 把"现在"钉死）、
     * 状态复现三件事都要能换钟。默认 [RealClock] ⇒ 与改动前逐字节一致（判据 C3）；
     * 域内 WetClock/ThermoClock 本轮不动（982 边界：只登记）。
     */
    private val clock: Clock = RealClock,

    // ── 978 harness 六件开关（默认从 HarnessSwitches；装配层可注入覆盖） ──
    // 每件都有独立可关闭口（H1）；引擎只吃布尔，不摸 SP/Context（同一老规矩）。
    private val modelRetryEnabled: () -> Boolean = { HarnessSwitches.MODEL_RETRY_ENABLED_DEFAULT },
    private val tokenCircuitEnabled: () -> Boolean = { HarnessSwitches.TOKEN_CIRCUIT_ENABLED_DEFAULT },
    private val envBaselineEnabled: () -> Boolean = { HarnessSwitches.ENV_BASELINE_ENABLED_DEFAULT },
    private val appendArbitrationEnabled: () -> Boolean = { HarnessSwitches.APPEND_ARBITRATION_ENABLED_DEFAULT },
    private val acceptanceGateEnabled: () -> Boolean = { HarnessSwitches.ACCEPTANCE_GATE_ENABLED_DEFAULT },
    private val doneEvidenceEnabled: () -> Boolean = { HarnessSwitches.DONE_EVIDENCE_ENABLED_DEFAULT },
) {

    /**
     * UI 观察用。
     *
     * ⚠️ 2026-11-10（v2.2.5 P0）：**从 Compose State 改成 StateFlow**。
     * 原实现是 `mutableStateOf`——它的创建会绑定"创建时的快照 id"；引擎一旦在
     * 组合期/子组合（Scaffold 的 SubcomposeLayout 在 measure 里起组合）里被构造，
     * 该 State 的快照 id 就比主组合晚，主组合再读它就抛
     * `IllegalStateException: Reading a state that was created after the snapshot was taken`
     * ⇒ 冷启闪退（真机 3/3）。StateFlow 不携带快照 id，读写都只走普通值语义；
     * UI 侧用 `collectAsState()` 收（`BaopuScreen`），跨线程写入也不会撞 Snapshot 断言。
     */
    private val _state = MutableStateFlow(RunState.IDLE)
    val state: StateFlow<RunState> get() = _state

    private val _step = mutableIntStateOf(0)
    val step: State<Int> get() = _step

    private val _sessionKey = mutableStateOf<String?>(null)
    val sessionKey: State<String?> get() = _sessionKey

    /** 当前会话的 interrupted_step（-1 = 未中断；UI 标「中断于第 N 步」）。 */
    private val _interruptedStep = mutableIntStateOf(RunRules.NOT_INTERRUPTED)
    val interruptedStep: State<Int> get() = _interruptedStep

    /**
     * 收尾闸（2026-10-17）：本轮写过的相对路径。
     *
     * 为什么记在内存而不是查库：要验的是「这一轮到底落了什么盘」，重进 App 后
     * 该轮已经结束、也没有「继续验收」的义务；查库里 800 行 run_log 反而会把
     * 上一轮的文件算进来（假红比不验更坏）。
     */
    private val verifyTouched = LinkedHashSet<String>()

    /**
     * 第六百八十二批：本轮**真跑成**的工具行读数（只读/写类分开数；G-673-3 的取数口）。
     *
     * 为什么按注册表的 `readOnly` 分桶：读还是写只有一个真源（`ToolSpec.readOnly`），
     * 另立一张名字表就是两套真相（`VerifyTargets` 那张只认会落盘的五件，够不着只读工具）。
     * 表外工具（MCP 等）按写处理——与 531 子代理名单同一条兜底：拿不准就往严的一侧算。
     * 只认 `Result.Done` 那一支：失败/被拒不是"做成了的事"，与 run_log 的 ok 列同口径。
     */
    private var roundReadRows = 0
    private var roundWriteRows = 0

    /** 本轮工具行的结果摘要（只留头几条：账行要短，摘要只用来证明"有结果可对"）。 */
    private val roundToolLines = ArrayList<String>()

    /**
     * 第三百七十八批：本轮用户的**原话**（起单那一刻定；弹卡闸与契约起单都读它）。
     *
     * 为什么是字段而不是 runLoop 的局部：读它的 [askModeGate] 在工具线程上跑
     * （[handleSerialCall] 的执行路径），而"这一轮用户说了什么"只有 runLoop 入口知道——
     * 与 [planSessionId]／`registry.currentSessionId` 同一个房型（引擎每轮入口喂一次）。
     * 续跑/插话轮没有本轮原话 ⇒ 置 null，弹卡闸保守放行（宁可多问，不吞该问的）。
     */
    @Volatile
    private var turnUserText: String? = null

    /**
     * 第二百六十五批 R1：本轮的 runId 与起点（收工后那一次反思按这个窗口认领证据）。
     *
     * 为什么不现问 `trace.currentRunId()`：有两条收尾路（会话不存在／发图同意闸）在
     * `trace.newRun` **之前**就收尾了，那时问它只会拿到**上一轮**的 runId ⇒ 把上一轮的
     * 失败算到这一轮头上（错认的证据比没证据更坏）。起点同理：账本行的认领窗口是
     * `[起点, 收工]`，起点为 0 时 [SettledReflectionRules.ledgerInRound] 一条都不认。
     */
    private var roundRunId: String = ""
    private var roundStartedAtMs: Long = 0L

    /**
     * 第四百零四批：本轮起单建的那张任务契约（378① 建在 runLoop 起单处，这里把它
     * 从"收尾验收才消费的一张纸"升级成**起单即挂账、跑的期间立即可查**的引擎状态）。
     *
     * 为什么是字段：起单发生在 runLoop 入口、消费方（闸/工具/验收）在别的线程与时机——
     * 局部变量够不着；查询口 [currentTaskContract] 让"契约起单后立即可查"有真落点
     * （404 判据③）。每个 run 开始先清、起单才挂：续跑/闲聊轮不背上一轮的单。
     */
    @Volatile
    private var activeRunOrder: RunContractWiring.RunOrder? = null

    // 第四百一十七批：改约风险档重算的两个事实（本层只搬运，不判档）。
    /** 改约前最后一次**真实动作**调用（`update_plan` 不算）；重算时当旧参数。 */
    private var lastActionCall: ToolCall? = null

    /** 改约落地后挂着的基线：下一次动作带着新参数进来时消费掉。 */
    private var amendRiskBaseline: ToolCall? = null

    /** 与基线同一份改约的「改后要求」原文（降档账行要用，不转述）。 */
    private var amendRiskRequirement: String = ""

    /**
     * 本轮的任务契约（404 判据③：起单即建、起单后立即可查——闲聊轮/续跑轮/收工后 ⇒ null）。
     */
    fun currentTaskContract(): TaskContract? = activeRunOrder?.contract

    /**
     * 第三百六十批：改约透传到**起单处**——用新要求重开一张单，让守卫按新单再判一次。
     *
     * 修的是什么：amend（用户中途改要求）原先只落到计划/军令状，起单处那张
     * [TaskContract] 还挂着**旧要求** ⇒ 改了要求却没重新过闸（判据①）。这里把改约
     * 交给 [RunContractWiring.amendRun] 重开一版（revision +1，授权/预算逐字沿用），
     * 再挂回 [activeRunOrder]——404 的"起单即挂账"因此立刻可查（判据②）。
     *
     * 三条边界：
     * - **只加调用、不改判定**：风险仍归 `RiskMatrix`、授权仍归 `TaskGrantWire`、
     *   契约判定仍归 `PlanContractRules`——本函数只决定"哪一版单子在场"；
     * - 404 的起单块（`RunContractWiring.startRun(roundRunId, …)` 与 `activeRunOrder = order`）
     *   一个字不动，这里只是它之上的**再开一版**；
     * - 本轮没有已起的单（闲聊/续跑/短任务）⇒ 不新起单（起单仍归起单处），如实记一行。
     *
     * @return 拼进 update_plan ack 的一句；空串 = 没改单（没单可改 / 改约已单上 / 形状不合规）
     */
    private fun reissueOrderForAmend(requirement: String): String {
        // 417：改约**落地**了 ⇒ 挂上旧参数基线，等下一次动作带新参数进来重算档位。
        // 与 360 的重开单并行、互不替代：360 管透传，本单管档位跟着变。
        amendRiskBaseline = lastActionCall
        amendRiskRequirement = requirement
        val current = activeRunOrder
        if (current == null) {
            log("抱朴契约：改约生效，但本轮没有已起的单（闲聊/续跑/短任务）⇒ 不新起单（起单仍归起单处）")
            return ""
        }
        val next = RunContractWiring.amendRun(current, requirement) ?: return ""
        activeRunOrder = next
        log(next.amendLine(current.contract.revision))
        return next.reissueAck(current.contract.revision)
    }

    /**
     * 227 §0.5：本轮**成功工具结果**的回灌原文（只在内存里攒）。
     *
     * 这是答案自检「数字必须来自表」的唯一依据：纯问答这轮 `verifyTouched` 为空，
     * 旧收尾闸等于没验收；有了这份原文，才能判「回答里的数字本轮到底读没读过」。
     * 一次 run 开始清空（续跑是新 run，不继承上一轮的表）。
     */
    private val roundToolText = StringBuilder()

    /** 已经让模型「按自检报告修过一次」的次数（只给一次机会，修不好就如实说没通过）。 */
    private var verifyRepairs = 0

    // ── 军令状收口（347）的 run 级读数 ──────────────────────────────────────

    /** 收口未过已经回灌过几轮（一个 run 内；回灌上限认 PlanPledgeRules 的交人线）。 */
    private var pledgeRepairs = 0

    /** 上一轮回灌的缺口文案（一字不差 ⇒ 模型没动，不再空转）。 */
    private var lastPledgeFeedback: String? = null

    /** 收口给用户的一句实话（完成／未完成＋缺口数；贴在 notice 最外层，不许静默结项）。 */
    private var pledgeCloseoutNotice: String? = null

    /**
     * 连续几轮「工具参数不是合法 JSON」（P1-2，2026-10-19 第五十四批）。
     *
     * 只在**连续**坏的时候数：模型自己改对了（Text/ToolCalls 正常回来）就归零。
     * 为什么需要它：坏参数不是通道坏，给它一次看错误原文的机会；但同一个错误
     * 连着来第二次，说明这一轮状态不对，继续重试只是烧 token。
     */
    private var badArgsRetries = 0

    /**
     * 换通道后重跑同一步 ⇒ 这一步**不重复计**预算（P1-3，2026-10-19 第五十四批）。
     *
     * 旧行为：换通道分支 `continue` 回循环头，`stepCount++` 照跑 ⇒ 每次换通道白烧一步
     * （注释写着「不涨步数」，代码却涨了——典型的注释与实现打架）。
     */
    private var reuseStep = false

    /** 给人看的一句话（错误号口径：不直出英文 err）。 */
    private val _notice = mutableStateOf<String?>(null)
    val notice: State<String?> get() = _notice

    /**
     * 装配层的一句话上屏口（第四百四十一单加法）：值守触发层要反问／要报收场，
     * 走引擎同一格 notice 显示，不另造第二块上屏面。只写不读，不碰任何判定。
     */
    fun showNotice(text: String) {
        _notice.value = text
    }

    var onEvent: ((EngineEvent) -> Unit)? = null

    private val runExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "zd-baopu-run").apply { isDaemon = true }
    }

    /**
     * spill 文件名序号（第九十二批）：并行读之后 [writeSpill] 会被几个读线程同时调，
     * 毫秒时间戳不足以区分「同一毫秒里的两个同名工具」⇒ 补一个自增序号（原子）。
     */
    private val spillSeq = java.util.concurrent.atomic.AtomicLong(0L)

    // ── 第一百一十七批：会话内任务队列（内存镜像 ＋ run_queue 落库）─────────
    //
    // 152批 F：队列本体抽成 [SessionRunQueue] 接口（生产默认 [DefaultSessionRunQueue]，
    // 117批原实现逐行原样）由构造注入；取条/清队/置位/计在飞的同锁协议收进
    // [QueueStopGate]——150/151 批的临界区形状原样搬家，JVM 运行期用例直接驱动它。
    // 本段字段仍在冻结创建点 `Thread(r, "zd-baopu-run")` **之下**，不挪对账单。
    //
    // 150批 F：`drainQueue` 的「poll ＋ stopRequested 检查」与 `stop` 的「置位 ＋ clearQueue」
    // 共用一把锁 ⇒ 取条与清队不再有竞争窗口：要么 stop 先拿锁（排队条还在队列里、被
    // clearQueue 一起清掉并计入「清掉 N 条」），要么这条过了闸（过了闸就必须进 runLoop，
    // 停止迟到由循环头看到 stopRequested 收尾 Aborted，用户消息已落库、可续跑）。
    // 151 批 F：已过闸（poll 出）但还没收尾的条数由门计数，stop 的 notice 把两条分开说。
    private val queueGate = QueueStopGate(runQueue, { stopRequested }, { stopRequested = true })
    private val draining = java.util.Collections.synchronizedSet(mutableSetOf<Long>())

    /**
     * 每轮入口钩子（第一百五十六批起；第二百八十七批起**只喂会话身份**）。
     *
     * 生产接线：`onSessionEnter = FileOpLog::enterSession`——文件操作账按会话分账，
     * 回放时看得清哪一笔是哪一轮干的（287 起授权账本已随权限模型退役）。
     * 默认空实现 ⇒ 引擎直测（没有装配层）行为逐字节不变；声明点在冻结创建点
     * `Thread(r, "zd-baopu-run")` **之下**，不挪对账单。
     */
    var onSessionEnter: (Long) -> Unit = {}


    init {
        // 第五百零七批：重启仍停——叫停记录先读回（[stopState] 落的那份），再恢复队列。
        // 读不动/没有记录 ＝ 没有叫停（不猜）；有记录 ⇒ stopRequested 与 stoppedSessionId
        // 一起恢复，续跑/恢复闸在 [stopGateForResume] 里照常拦，解除只能人做。
        runCatching { stopState?.load() }.getOrNull()?.let { saved ->
            stopRequested = true
            stoppedSessionId = saved.sessionId
            // 1287：坏文件/半成品的读数是 UNKNOWN，照样置停（宁可误停不可误跑），
            // 并把「为何停」记成一条可区分的日志；读完的 saved 仍是同一条记录。
            val recoveredKind = if (saved.kind == StopReadKind.UNKNOWN) "停机记录读不动/半成品（未知，按最保守视为已停）" else "叫停记录"
            log("抱朴引擎：恢复$recoveredKind（会话 ${saved.sessionId ?: "?"}，at=${saved.atMs}）——仍是停的，发新消息解除")
        }
        // 冷启动把上次没开跑的排队条读回内存；**不自动开跑**（避免背地里烧 token）。
        // 提交在 runExecutor 最前面：之后任何 send 的 drain 都排在它后面，恢复与入队不抢。
        runExecutor.execute { restoreQueuedTurns() }
    }

    // ── 第八十七批 R1：运行轨迹 ────────────────────────────────────────────
    //
    // ⚠️ 同样只能写在冻结创建点（上面那个 `Thread(r, "zd-baopu-run")`）**之下**：
    // `BareThreadGuardTest` 的对账单按 file:line 钉着它，在它上面插一行就平移、门禁红。
    //
    // 记录器本身不含 IO（[TraceJournal] 只配对时刻、发号、拼行），落库经 [persistTrace]
    // 丢给 db 单写者线程，**不 `.get()`**：轨迹是账本，不该让一次运行等它写盘。
    private val trace = TraceJournal(emit = ::persistTrace)

    /**
     * 轨迹落库（唯一写入口）。
     *
     * 失败只记日志、绝不把整轮跑崩：轨迹是「观测」，观测坏掉不许连带任务失败
     * （与产物台账 [persistArtifactLedger] 同一房型）。不 `.get()` ⇒ 不等提交，
     * 顺序由 db 单写者线程保证（同一 run 的行天然有序）。
     */
    private fun persistTrace(row: TraceRow) {
        val stmt = row.toStmt()
        runCatching { db.write { d -> d.execSQL(stmt.sql, stmt.args) } }
            .onFailure { log("抱朴引擎：轨迹落库失败 ${it.javaClass.simpleName}: ${it.message}") }
    }

    // ── 第三十八批 A/B 段：用量透给壳层 ＋ 本轮文本产物视图 ──────────────────
    //
    // ⚠️ 这一段只能写在 runExecutor **之下**：`BareThreadGuardTest` 的冻结对账单按
    // `file:line` 钉住全部裸线程创建点，里面有 `RunEngine.kt:192`（就是上面那个
    // `Thread(r, "zd-baopu-run")`）。在它上面插任何一行 ⇒ 192 平移 ⇒ 门禁红。

    /**
     * 每步拿到 usage 就回调一次；null 表示这一步真没读到（不是 0）。
     *
     * 形制照 `AskUserTool.sink`：可空的 `var` lambda，由壳层在构造后挂上，引擎不假设有人听。
     * 调用点只有 [persistUsage] 一处（派工单 §1.1：同一处，别另起一条链），所以
     * 「落库的读数」与「界面上的读数」永远同源——不会出现库里 600、界面 500。
     *
     * **线程**：回调在 `zd-baopu-run` 上跑。实现体里只许改 `mutableStateOf`（Compose
     * 状态可跨线程写），不许读盘、不许起线程（判据 A6 用源码级用例钉着这条）。
     *
     * 与派工单片段的**一处偏差**（申报）：形参从 `LlmUsage` 换成 [BaopuUsageStep]——
     * §1.2 要求每步列表带「步骤号、耗时」，而步号与耗时只有引擎知道（壳层按回调
     * 到达顺序编号会把「中间有一步没读到 usage」的轮次编错号，那是编数）。
     */
    var onUsage: ((BaopuUsageStep) -> Unit)? = null

    /**
     * 本步开步时刻（`Thinking` 行落下时记）。0 = 还没开过步（断点续跑的第一个
     * 回调就是这种）⇒ [BaopuUsageStep.elapsedMs] 给 -1 = 未知，界面**不显示耗时**，
     * 不写「0.0s」假装知道。
     */
    private var stepStartedAtMs = 0L

    // ── 第六十四批：资源机（跨模型/通道切换状态机）────────────────────────
    //
    // ⚠️ 本段放在 `zd-baopu-run` 冻结创建点（BareThreadGuardTest 对账单按
    // file:line 钉）**下方**：在上面插行会平移创建点行号、把门禁弄红
    // （213–217 行那段警告说的是同一件事）。构造参 [switchChannel] 无法避开
    // （在类签名里），它的平移已按实测回填对账单。

    /**
     * 正交协作层。引擎只经它发请求（[requestChannelSwitch]）与落切换
     * （[drainChannelSwitch]，三个安全点共用）；「当前通道」真相仍是
     * ProviderPrefs ＋ 本类 [provider] 字段，本机不另存一份。
     */
    private val channelSwitch = ChannelSwitchCoordinator(
        applySwitch = ::applyChannelSwitch,
        hasPendingImages = { pendingImageRelPaths.isNotEmpty() },
        log = log,
    )

    private val _channelSwitchStatus = mutableStateOf(ChannelSwitchSnapshot())
    val channelSwitchStatus: State<ChannelSwitchSnapshot> get() = _channelSwitchStatus

    /**
     * 「已验证能看图的候选通道」接缝（第一百二十四批）。
     *
     * 形制照 [onUsage] / `AskUserTool.sink`：可空的 `var` lambda，由装配层
     * （`BaopuRuntime.build`）在构造后挂上，判据本体在 `VisionRouting`。
     *
     * 为什么引擎只要一个 `(当前通道 id) -> List<Provider>`：Key 只该在 `ProviderPrefs` 手里
     * （与 [channelFallback] 同一纪律）——引擎拿到的已经是拼好的 [Provider]，
     * 它既不知道 Key 从哪来，也不许知道。默认空表是**fail-safe**：装配层没挂 ⇒ 同意闸
     * 上根本不出现「切到已验证通道」这一项，只剩「仍要发送／取消」，绝不会凭空切去一条
     * 没验证过的通道。
     */
    var visionCandidates: (String) -> List<Provider> = { emptyList() }

    /**
     * 147 ②：日记召回源（闭包注入，同 [visionCandidates] 房型）。
     *
     * 引擎自己不碰盘：条目由 [com.example.zhengdao.baopu.BaopuRuntime] 接线时从
     * `DiaryStore` 读（文件是真相）；默认空 ⇒ 不注入 EPISODE 段，行为与之前逐字相同。
     */
    var diaryRecall: () -> List<com.example.zhengdao.baopu.DiaryEntry> = { emptyList() }

    /**
     * 157：本轮日记检索查询（本轮用户输入提一次；账 §B-待做 149）。
     *
     * 房型同 [turnNotes]／知识库自动注入：**每轮算一次、工具循环里每步同一份**——
     * 中途换查询会换 EPISODE 段内容，打破同会话前缀稳定（147 判据 4）。
     * null ⇒ 不检索（续跑不带：原轮已注过，同 kbRecall 口径）。提取是纯函数
     * （[com.example.zhengdao.baopu.DiaryRecall.queryFromInput]），引擎不读时钟；
     * 挑选与预算仍全在 [com.example.zhengdao.baopu.DiaryRecall]。
     */
    private var turnDiaryQuery: com.example.zhengdao.baopu.DiaryRecall.DiaryQuery? = null

    /**
     * 本轮**够格进「产物」行**的相对路径（写成功、文本、≤512 KB、前 8 KB 无 NUL）。
     *
     * 数据源就是 [verifyTouched]（收尾闸那份「这一轮真落了哪些盘」），只是在它之上
     * 加了一层筛选并把可变集合换成不可变快照给 Compose 读。**只读视图**：查看器
     * 一个字也不往盘上写（判据 B6）。
     */
    private val _roundArtifacts = mutableStateOf<List<String>>(emptyList())
    val roundArtifacts: State<List<String>> get() = _roundArtifacts

    /**
     * 第三百一十七批 · 本轮收工那张单子翻成的**一行话**（null = 这一轮没有验收单）。
     *
     * 引擎只**发布读数**，一个字也不在这儿判断：三态由 378 的 `RunContractWiring.closeRun`
     * （→ 332 判据表）算，翻人话由 317 的 `VerifyNarrative` 做（纯键名＋参数，中文在
     * `strings_baopu_verify.xml`）。这一格是"结论只进运行日志"到"结论对人可见"之间
     * 缺的那一根线——派工单 317 §一。
     *
     * 房型照 [roundArtifacts]：跑前清、收尾时按本轮真读数写一次，壳层只读不抄
     * （抄一份就有两个真源）。全限定名调 `com.example.zhengdao.baopu.verify.*`——
     * 本文件头**不许加 import**（会把 `Thread(r, "zd-baopu-run")` 从它现在的行位顶走，
     * 同文件里 `selectTextArtifacts`／usage 那条链早就是同一个写法）。
     */
    private val _roundVerifyLine =
        mutableStateOf<com.example.zhengdao.baopu.verify.VerifyLine?>(null)
    val roundVerifyLine: State<com.example.zhengdao.baopu.verify.VerifyLine?> get() = _roundVerifyLine

    /**
     * 换会话 / 开新会话 / 开新一轮时清空本轮视图（引擎内那份 [verifyTouched] 不动——它只在
     * 一个 run 里有意义）。不清就会看到上个会话的文件名，点进去是别人的产物。
     *
     * 第三百一十七批：验收那一行跟着同一个口子清。它和产物行是**同一轮的两张脸**
     * （产物行说"落了哪些"，验收行说"这一轮算不算做完"），留着上一轮的那一句就等于
     * 让新一轮顶着旧结论上屏——比不显示更糟。
     */
    fun clearRoundArtifactView() {
        _roundArtifacts.value = emptyList()
        _roundVerifyLine.value = null
    }

    /**
     * 把 [verifyTouched] 筛成产物列表（**在引擎线程上跑**：每个候选要开一次流读前
     * 8 KB 判二进制，所以不许搬到主线程去算）。
     *
     * 不在这里砍到 8 个——「最多 8 片 ＋ 还有 N 个」是展示层的事，在这儿砍了就
     * 数不出 N（判据 B5）。
     *
     * 用全限定名调 `com.example.zhengdao.baopu.selectTextArtifacts`：这批**不许在
     * 文件头加 import**——加一行就把 `Thread(r, "zd-baopu-run")` 从 192 行顶走，
     * `BareThreadGuardTest` 的冻结对账单立刻红（同文件里 `android.database.sqlite.SQLiteDatabase`
     * 早就是同一个写法）。
     */
    private fun publishRoundArtifacts() {
        _roundArtifacts.value =
            com.example.zhengdao.baopu.selectTextArtifacts(spillRoot(), verifyTouched.toList())
    }

    /**
     * 第三十八批 §9.1：把**这一子调用真写成功**的产物记进 `artifact` 台账。
     *
     * 「什么算产物」一个字都不在这里重写——直接复用纯函数那两份：
     * `selectArtifacts`（文本族走 `selectTextArtifacts` 的老三道，再并上 docx/xlsx 与
     * png/jpg/webp；**台账只有这一本**）与 `artifactEntries`（字节数取自盘，不编）。
     * 顶栏产物条仍只显示文本族（那里的片是「点开＝只读查看器」，二进制进去就是一屏乱码），
     * 用户要看/要打开 docx 走抽屉里的产物区——两边读的都是这一本台账。
     *
     * 表里只有**相对路径**与字节数（§9.4：不存绝对路径、不存文件内容）；
     * 同一 `(workspace, rel_path)` 再写 ⇒ `ON CONFLICT DO UPDATE` 只刷字节与时间，
     * 一份文件永远一行（判据 C1）。
     *
     * 线程：读盘跟 `publishRoundArtifacts` 一样在 `zd-baopu-run` 上；写库走 `db.write`
     * 的单写者线程（与本文件 usage 落库同房型）。落库失败只 log 一句——台账是账本，
     * 不该把整轮跑崩，更不许静默假装记上了。
     *
     * 全程全限定名调 `com.example.zhengdao.baopu.*`：本文件头**不许加 import**——加一行
     * 就把 `Thread(r, "zd-baopu-run")`（192 行）顶走，`BareThreadGuardTest` 的冻结
     * 对账单立刻红（同文件里 usage 那条链早就是同一个写法）。
     */
    private fun persistArtifactLedger(sessionId: Long, touched: List<String>) {
        val root = spillRoot()
        val kept = com.example.zhengdao.baopu.selectArtifacts(root, touched)
        if (kept.isEmpty()) return
        // workspace 存绝对路径**字符串**（与 session.workspace 同一取法：spillRoot() 就是
        // BaopuRuntime.workspaceRoot ⇒ 与 hostDir 同一个目录），产物按工作区隔离全靠它。
        val workspace = root.absolutePath
        val now = clock.nowMillis()
        val stmts = com.example.zhengdao.baopu.artifactEntries(root, kept).map { e ->
            com.example.zhengdao.baopu.BaopuSql.upsertArtifact(sessionId, workspace, e.relPath, e.fileBytes, now)
        }
        runCatching { db.write { d -> stmts.forEach { s -> d.execSQL(s.sql, s.args) } }.get() }
            .onFailure { log("抱朴引擎：产物台账落库失败 ${it.javaClass.simpleName}: ${it.message}") }
    }

    @Volatile
    private var stopRequested = false

    /**
     * 叫停时正在跑的会话 id（第五百零七批；null ＝ 叫停时没记住会话——保守按全停算）。
     *
     * 为什么记它：507 的口径是「被停的那个会话，续跑/恢复一律仍停；人把活跃点切到
     * 别的会话再续，按 176 §2 的既有口径放行」。与 [stopRequested] 同步写，落盘由
     * [stopState] 带（重启后两个字段一起恢复）。
     */
    @Volatile
    private var stoppedSessionId: Long? = null

    /**
     * 当前这一轮流式调用的句柄（P2-5，2026-10-19 第五十六批）。
     *
     * 只为「停止」服务：用户点停止时立刻 cancel 底层的 Call，不用干等
     * readTimeout（60s）。@Volatile：写在引擎线程、读在调用 stop() 的那条线程。
     */
    @Volatile
    private var activeCall: okhttp3.Call? = null

    /** 连续工具失败计数（到 [RunRules.MAX_TOOL_FAILURES] 停下问人）。 */
    private var consecutiveToolFailures = 0

    /**
     * 第二百三十七批 A：三级降级的**已用状态**（①换参数／②换工具／③求助卡各一次）。
     *
     * 为什么归引擎而不是 [ToolFallback]：判据对象必须是纯函数（无跨调用状态）才能在 JVM
     * 里钉死「只重试一次」；而这本账属于「这一轮」，与 [consecutiveToolFailures] 同生命周期，
     * 所以同样在 [resetRunScopedCounters] 复位（续跑是新 run ⇒ 重新给一次梯子，
     * 与 150 批「第二轮不许继承上一轮的失败账」同口径）。
     */
    private var ladderCounters = LadderCounters()

    /**
     * 梯子留痕（§1 判据「日志里两次尝试都留痕」）：①②各记一句，③的卡面与审计行都读它。
     *
     * 只在 `zd-baopu-run` 这一条线程上读写（与 [consecutiveToolFailures] 同款纪律），
     * 所以不需要同步；[resetRunScopedCounters] 与 [ladderCounters] 一道清。
     */
    private val ladderAttempts = mutableListOf<String>()

    /**
     * 710 · 品行六条观察接线（**只 warn 不改写**）：记本轮工具尝试与输出侧提示。
     *
     * 与 [consecutiveToolFailures] 同生命周期，[resetRunScopedCounters] 复位；只产提示日志，
     * 不改任何判定、授权与三态语义（判据⑥）。全限定名是刻意的（不动文件头 import）。
     * 1521 R2：真实接线收在 [com.example.zhengdao.baopu.conduct.ConductObserver]，
     * 测试注入 log 直驱同一份接线；引擎这里只传构造期的 log。
     */
    private val conductObserver = com.example.zhengdao.baopu.conduct.ConductObserver(log)

    /** 当前通道连续失败计数（到 [RunRules.CHANNEL_BREAK_THRESHOLD] 熔断）。 */
    private var consecutiveChannelFailures = 0

    @Volatile
    private var channelBroken = false

    /** 本次运行里自动换过几次通道（到 [RunRules.MAX_CHANNEL_SWITCHES] 就把候选关掉）。 */
    private var channelSwitches = 0

    // ── 第一百八十九批：分段预算 ＋ 打转/无进展熔断（判据在 RunRules，这里只记账） ──

    /**
     * 同工具同参重复计数（§1.1）：key = [RunRules.repeatCallKey] → 已见次数。
     * **按 run 计**（在 [resetRunScopedCounters] 清）；换通道/退避重跑同一步不涨
     * （P1-3 口径：模型没变、活没变，不该为通道的失败多背一次重复）。
     */
    private val seenCallKeys = HashMap<String, Int>()

    /** 本 run 出现过的「步工具结果哈希」（§1.3 无进展熔断的比对集合）。 */
    private val seenStepHashes = HashSet<String>()

    /** 连续多少步没产生新工具结果（§1.3；到 [RunRules.NO_PROGRESS_STEPS] 停）。 */
    private var noProgressSteps = 0

    /** 本 run 已调工具次数（§1.2 段复盘日志读数；每次模型产出 tool_calls 时累加）。 */
    private var runToolCalls = 0

    /** 本 run 累计 token（§1.2 段复盘日志读数；prompt+completion，拿不到的算 0）。 */
    private var runTokens = 0L

    /** 上一次记过段复盘日志的段号（0 = 还没记；段变化时记一行，300 步整不再记）。 */
    private var lastLoggedSegment = 0

    /** 段边界提示本轮出过没有（§1.2「可整轮只问一次」；出过就不再打扰）。 */
    private var segmentCardShown = false

    /** 本步工具结果的稳定内容哈希（§1.3 记账缓冲；步末取哈希后清空）。 */
    private val stepResultTexts = ArrayList<String>()

    /** 运行中插话 FIFO（§1.4.2；UI 半归 176，引擎在步循环头部这个安全点注入）。 */
    private val interjections = InterjectionQueue()

    /**
     * 当前这一批的编排收口器（第二百一十四批）：null ＝ native 路径。
     *
     * 编排关时**永远是 null**（工具结果照旧逐条回灌），关掉=今天行为一行不改。
     * 编排开时只在「批执行」那一段被置位，`try/finally` 保证退出时清回 null。
     */
    private var batch: BatchCollector? = null

    /** 本 run 的第几批（回灌头部「第 N 批」与 checkpoint 的 `bN`；run 级计数）。 */
    private var batchSeq = 0

    /**
     * 插话待生效镜像（176 §2 UI 半）：[interjections] 队列的 Compose 可观测快照。
     *
     * 队列是唯一真源（UI 线程 offer、引擎线程 drainAll）；本镜像只给界面看，
     * 对外出口只有 [interjectionsFor]（按会话过滤后给 UI）——**不**另开同名
     * 公有属性（与私有字段撞名，Kotlin 重载歧义，编译红）。
     * 三个写入口（[interject]／[revokeInterjection]／[drainInterjections]）都按
     * 队列**重读**同步 ⇒ 竞态里晚到的那条下一拍自己跟上（自愈，不会卡在
     * 「队列里有、界面不显示」）。等值快照不触发重组（空列表恒等）。
     */
    private val _interjections = mutableStateOf<List<String>>(emptyList())

    /**
     * 积压插话属于哪个会话（null＝没有积压；[interjections] 入队时记）。
     *
     * 为什么记它：**停止不清插话**（176 §2「插话不丢」——停了也留着，可撤），
     * 但用户停了 A 去开 B 时，A 的积压不该漏进 B 的第一步。四个开局口
     * （[send] 的 STARTED／[resume]／[approveRestoredPending]／[rejectRestoredPending]）
     * 开跑前调 [adoptInterjectionsFor]：
     * 同会话接着带（「继续」＋ 待生效的话，语境连着），换会话丢弃并记日志。
     */
    @Volatile private var interjectOwner: Long? = null

    /**
     * 此刻的轮号（第三百九十六批：补问答案回灌要按轮记账，见 [AnswerReflow]）。
     *
     * 惟一的写点是 [resetRunScopedCounters] 里那次 `beginRound()`——与授权链（TaskGrantGate）
     * 领 (roundId, step) 用的是**同一口钟**，别处不许自己臆造一个轮号出来。
     * 0 ＝ 还没开过轮（进程刚起）：此时 [AnswerReflow.notes] 返回空，一条补丁也不会进上下文。
     */
    @Volatile private var currentRoundId: Int = 0

    /**
     * 150批 A：四个 run 级计数器在新一轮入口统一复位（调用点在 [runLoop] 第一行）。
     *
     * 为什么收口成一个方法、且只在 runLoop 入口调：send/resume/approveRestoredPending/
     * rejectRestoredPending/drainQueue 全部收敛到 runLoop，各入口自己写一遍就会漏
     * （resume 路径此前就漏）；只复位 channelBroken 不修其余三个，第二轮照样继承
     * 上一轮的失败账（工具失败直接判到第 4 次、换通道预算被上一轮吃光）。
     *
     * 157 补充：**这里不再清工作区外授权账本**（156 批是清）。用户 2026-10-23 裁定粒度是
     * 「一次会话问一次」⇒ 同会话跨运行仍算批过、账在库里活过进程；这里只把「这一轮是
     * 哪个会话」喂给账本（[onSessionEnter]，纯赋值不清账）。
     */
    private fun resetRunScopedCounters(sessionId: Long) {
        consecutiveToolFailures = 0
        // 755：归因指针未立（开轮唯一复位点；newRound/seedFromStore 跑完才再立）——
        // 通道熔断这类早退收尾在这之后发生，内存计划可能是上一轮旧指针，不认。
        stepRefArmed = false
        // 第三百零六批：开新一轮——动作步号钟换轮（轮号 +1、步号清零重来）。四个开局口
        // （send/resume/approveRestoredPending/rejectRestoredPending/drainQueue）全收敛到
        // runLoop ⇒ 这里是唯一的开轮点；授权链（TaskGrantGate）按 opId 从这口钟领
        // (roundId, step)，免卡结论与影子账从此引用得到具体第几步（旧口径恒 0 的断点闭合）。
        val roundMark = com.example.zhengdao.baopu.authz.ActionStepClock.beginRound()
        currentRoundId = roundMark.roundId
        log("抱朴引擎：开轮 R${roundMark.roundId}（步号从 1 重记）")
        // 431②：上一轮没验完的按需复核，排在这一轮开头消化（判据②「复核排到下一轮，
        // 不在收尾重做」——settle/收尾闸不挂这一格，开轮点是唯一的消化口）。
        com.example.zhengdao.baopu.inspect.ShadowOnDemand.drainDue(log)
        // 第二百三十七批：梯子三旗同批复位（续跑＝新 run，重新给一次「先换再问」）
        ladderCounters = LadderCounters()
        ladderAttempts.clear()
        // 710 · 品行观察账按 run 清（不把上一轮的尝试带进这一轮的绕闸/同参判断）；
        // 1521 R3：approveRestoredPending 那条路径在进 runLoop 前打了标，这一次复位保住首条尝试。
        conductObserver.reset()
        consecutiveChannelFailures = 0
        channelSwitches = 0
        channelBroken = false
        // 189：分段/熔断的 run 级账本一并复位（续跑是新 run，不继承上一段的运气——
        // 与 badArgsRetries 同一口径；段边界**不**清这些，见 runLoop 的记账点）。
        seenCallKeys.clear()
        seenStepHashes.clear()
        noProgressSteps = 0
        runToolCalls = 0
        runTokens = 0L
        lastLoggedSegment = 0
        segmentCardShown = false
        // 214：编排的批账也是 run 级（上一轮没收尾的批不许把这一轮的结果吞进它的编号里）
        batch = null
        batchSeq = 0
        // 会话身份在 runLoop 入口喂一次（approveRestoredPending 走 executeApproved 时
        // 还没进 runLoop，那里另喂一次，见 acquireOrNotice——同一赋值点、幂等）。
        onSessionEnter(sessionId)
    }

    // ── 确认制（刀 3 A 段） ──────────────────────────────────────────────

    /** pending 列的存取（清与读；"进 AWAIT_CONFIRM"的写在引擎事务里，见 [enterAwaitConfirm]）。 */
    private val pendingStore: PendingStore = SessionPendingStore(db)

    // ── 压缩（第十三批：桩换成真跑） ──────────────────────────────────────

    /** 压缩落库与留痕（薄壳，照 [pendingStore] 房型）。 */
    private val compressionStore: CompressionStore = SessionCompressionStore(db)

    /** 本会话已压过的消息 id（摘要替身；**也是**组装时要跳过的 id——同一个集合两用）。 */
    private var compressedIds: Set<String> = emptySet()

    /** 压缩摘要替身（null = 还没压过；进程被杀后由 [restoreCompression] 塞回来）。 */
    private var compressionSummary: String? = null

    /**
     * 压缩内核（真跑一次压缩；判据 J3/J6/J7 在内核层用假件验，引擎这里只接线）。
     *
     * `complete` 里每次 new 一个 [LlmClient]（与 [streamRound] 同款：压缩是低频动作，
     * 不值得为它常驻一个客户端；provider 换了也会跟着换，不会压到旧通道上）。
     */
    private val compression = CompressionRunner(
        complete = { messages, maxTokens, temperature ->
            LlmClient(provider).completeOnce(messages, maxTokens, temperature)
        },
        store = compressionStore,
        log = log,
    )

    /**
     * 会话恢复时把压过的摘要与跳过列表塞回来（第十三批 C 段 · 派工单 §4.3）。
     *
     * 为什么需要：进程被杀重进，内存里的 [compressionSummary] 是空的 ⇒ 摘要丢了、
     * 被压的旧消息又全量进 prompt，等于白压。控制器构造时从 `compression` 表读回来。
     */
    fun restoreCompression(summary: String?, ids: Set<String>) {
        compressionSummary = summary
        compressedIds = ids
    }

    // ── 工作计划（第十七批 A 段：update_plan 接线） ────────────────────────

    /**
     * 当前轮会话（[PlanController] 落库要知道落到哪；单活跃门保证同时只有一个）。
     * runLoop 开头设，工具执行线程（submit）读 ⇒ [Volatile]。
     */
    @Volatile
    private var planSessionId: Long = -1

    /**
     * 755：本轮的计划指针是否已立（[PlanController.newRound]／[PlanController.seedFromStore]
     * 跑完才算立）。立了之后发生的失败/工具报错才认内存计划做步号归因；立之前的失败
     * （通道熔断、消息落库失败这类开轮前的收尾）内存里可能是**上一轮**的旧计划——
     * 宁可按"无指针"走显式 unattributed，也不拿旧 doing 冒充本轮归因（宁可 unattributed
     * 也不给好看的假值）。runLoop 设、工具线程读 ⇒ [Volatile]（planSessionId 同款）。
     * 复位点在 [resetRunScopedCounters]（开轮唯一入口，通道熔断早退也在它之后）。
     */
    @Volatile
    private var stepRefArmed = false

    /**
     * update_plan 内核（第十七批 A+B 段）：校验归一化 ⇒ sticky done ⇒ 落库 ⇒ 回灌。
     *
     * 为什么内核单独一个类：它要 JVM 直测（派工单 §3「JVM，纯函数优先」）——
     * 判据全压 [PlanController] ＋ 假 store；引擎壳只喂 sessionId 与轮次事件
     * （照 [CompressionRunner] 的房型：内核零 Android、壳只接线）。
     */
    private val planController = PlanController(
        sessionId = { planSessionId },
        store = SessionPlanStore(db),
        log = log,
        // 第二百四十二批：契约里写的相对目标要按工作区根解析。根的取法与守卫/spill 同源
        // （[spillRoot] 就是 BaopuRuntime.workspaceRoot），不在这里另立一个真相源。
        workspaceRoot = { spillRoot().absolutePath },
        // 第三百四十七批：军令状的立状线是「≥5 步**或**跨会话」——续跑的长计划照样
        // 要过开工卡。resumed 是 runLoop 的局部，喂给内核只能走这个口（房型同 planSessionId）。
        crossSession = { crossSessionRun },
        // 第三百六十批：改约落地 ⇒ 透传到起单处重开一张单（见 [reissueOrderForAmend]）。
        // 只加调用：起单仍归 runLoop 的起单处，这里只是"改了要求就把单子按新要求再开一版"。
        onAmend = { requirement -> reissueOrderForAmend(requirement) },
    )

    /** 这一步有没有成功执行过 update_plan（软档计数用；每步开始时清零）。 */
    private var planUpdatedInStep = false

    /** 本轮是不是续跑（军令状的跨会话线读它；runLoop 入口设，工具线程读 ⇒ Volatile）。 */
    @Volatile
    private var crossSessionRun = false

    init {
        PlanTool.sink = planController
        // 第三百四十七批①：update_plan 的 schema 挂上军令状三键（pledge/closeout/resign）。
        // 键的 schema 片段在 PlanPledgeSchemas（PlanController.kt 一侧）——agent/tools/ 是
        // 341 的在飞租约，本批不碰 PlanTool.kt；注册表本来就支持同名覆盖（后注册的赢），
        // 装配层全注册完引擎才构造 ⇒ 这里再注册的一定生效，注册期的 schema 体检重跑一遍。
        registry.register(PlanPledgeSchemas.decorate(PlanTool.spec()))
    }

    /**
     * 确认制内核。回调全是引擎侧接线：
     * - [enterAwaitConfirm]：run_log 的 AwaitConfirm 行 + session pending 列**同事务**；
     * - 出卡事件直接转 [onEvent]（UI 从事件拿卡，不轮询）；
     * - 前台计时见 [confirmForegroundMs]（屏幕生命周期经 [noteConfirmBackground] 喂）。
     */
    private val confirmFlow = ConfirmFlow(
        pipeline = pipeline,
        store = pendingStore,
        foregroundElapsedMs = {
            synchronized(confirmTimingLock) {
                RunRules.confirmElapsedMs(confirmForegroundMs, confirmResumeAt, clock.nowMillis())
            }
        },
        onPersistPending = { sid, step, tool, argsJson, at, runId, taskId ->
            enterAwaitConfirm(sid, step, tool, argsJson, at, runId, taskId)
            // 前台计时从进确认这一刻起算（进后台再由 noteConfirmBackground 暂停累计）
            synchronized(confirmTimingLock) {
                confirmForegroundMs = 0L
                confirmResumeAt = at
            }
        },
        onRequestCard = { req -> onEvent?.invoke(req) },
        log = log,
        // 1286：两条执行锚接到真 PendingStore（db.write().get() 等落库）。默认空实现只给
        // 内存假件用；生产少接这一行，锚就永远不落盘，1285 的崩溃窗口照样重做。
        onMarkExecuted = { sid, at -> pendingStore.markExecuted(sid, at) },
        onMarkVerified = { sid, at -> pendingStore.markVerified(sid, at) },
        // 组5：确认卡摘要按工作区根剥成相对路径显示（根与②段改写路径用的是同一个 spillRoot，
        // ⇒ 剥得掉；剥不掉（工作区外的路径）原样印，不编一个短路径出来）。
        projectRoot = { spillRoot() },
    )

    /** 确认等待的**前台累计毫秒**（后台不计时——切后台时 [noteConfirmBackground] 结账）。 */
    private var confirmForegroundMs = 0L

    /** 本次进前台的时刻（null = 当前在后台或没有确认在等）。 */
    private var confirmResumeAt: Long? = null

    /**
     * 150批 E：前台计时的写×3（进确认 / 切后台 / 回前台）与读×1（[RunRules.confirmElapsedMs]）
     * 共用这一把内部锁。为什么不用 @Volatile 糊：`confirmForegroundMs += ` 是复合操作，
     * 「结账后置空」又是两步写——不加锁时任意交错都能造出读数回退（整段前台时间丢失）
     * 与「回前台了还在暂停」的卡死计时。
     */
    private val confirmTimingLock = Object()

    // ── 对外动作 ──────────────────────────────────────────────────────────

    /**
     * 用户发一条消息（会话不存在则由调用方先 [createSession]）。
     *
     * 第一百一十七批起不再是「忙就丢」：本会话跑着时入队（最多 [RunQueueRules.MAX_QUEUED] 条），
     * 门被别的会话占着时明确拒绝。返回值同步告诉调用方**输入框该不该清**——被拒时保留原文。
     */
    fun send(
        sessionId: Long,
        text: String,
        imageRelPaths: List<String> = emptyList(),
    ): SendAcceptance {
        val key = "id:$sessionId"
        val owner = when (ActiveSessionGate.current()) {
            null -> GateOwner.NONE
            key -> GateOwner.SAME_SESSION
            else -> GateOwner.OTHER_SESSION
        }
        val verdict = RunQueueRules.acceptance(owner, runQueue.size(sessionId), text.isBlank())
        when (verdict) {
            SendAcceptance.REFUSED_EMPTY -> Unit
            SendAcceptance.REFUSED_BUSY_OTHER_SESSION -> {
                log("抱朴引擎：单活跃门占用（当前=${ActiveSessionGate.current()}，要=$key）")
                _notice.value = "已有另一个会话在跑（全局单活跃）：先等它结束或停止它"
            }
            SendAcceptance.REFUSED_QUEUE_FULL ->
                _notice.value = "排队已满（最多 ${RunQueueRules.MAX_QUEUED} 条）：等前面的跑完或点停止"
            SendAcceptance.STARTED, SendAcceptance.QUEUED -> Unit
        }
        if (!verdict.accepted) return verdict

        if (verdict == SendAcceptance.STARTED) {
            // 先抢门再入队：抢不到就明确拒绝，绝不把消息悄悄塞进别人的队列。
            if (!ActiveSessionGate.tryAcquire(key)) {
                log("抱朴引擎：单活跃门抢占失败（当前=${ActiveSessionGate.current()}，要=$key）")
                _notice.value = "已有另一个会话在跑（全局单活跃）：先等它结束或停止它"
                return SendAcceptance.REFUSED_BUSY_OTHER_SESSION
            }
            _sessionKey.value = key
            // 507 判定①（:1009）：**新一轮该清**——STARTED 只能由 send 进来，人手发新消息
            // 正是「解除只能人做」里那个人做的解除；清内存标志＋删叫停记录（重启后仍停的
            // 停机态在这里第一次被人工解开）。
            stopRequested = false
            stoppedSessionId = null
            runCatching { stopState?.clear() }
                .onFailure { log("抱朴引擎：停机记录清除失败 ${it.javaClass.simpleName}: ${it.message}") }
            _notice.value = null
            // 176 §2：插话队列按会话过户（同会话带着走；上会话的积压不跟进）
            adoptInterjectionsFor(sessionId)
            // 新一轮：上一轮的「这次学到」卡与信号都清掉（卡不跨轮保留）
            learnSignals.clear()
            learnShown = false
            _learnNames.value = emptySet()
            _learn.value = null
            // 新一轮 ⇒ 上一轮的「尾部被截断」标记作废
            _tailTruncated.value = false
        }

        val turn = QueuedTurn(
            sessionId = sessionId,
            text = text,
            imageRelPaths = imageRelPaths,
            persist = persistQueuedTurn(sessionId, text, imageRelPaths),
            submittedAt = clock.nowMillis(),
        )
        runQueue.enqueue(turn)
        emitQueueChanged(sessionId)
        if (verdict == SendAcceptance.STARTED) {
            startDrain(sessionId)
        } else {
            // 竞态兜底：刚判「本会话在跑」，那一轮可能正好收尾放门；放门后没人抽就会躺到下次。
            maybeContinueQueued(sessionId)
        }
        return verdict
    }

    // ── 第一百一十七批：队列调度 ──────────────────────────────────────────

    /** 当前排在本会话里的条数（UI 输入栏上方那一行）。 */
    fun queuedCount(sessionId: Long): Int = runQueue.size(sessionId)

    /** 冷启动恢复：只读 `run_queue` 排进内存，**不自动跑**；用户点「继续排队」才动。 */
    private fun restoreQueuedTurns() {
        runCatching {
            val turns = db.read { d ->
                val stmt = BaopuSql.selectAllRunQueue()
                d.rawQuery(stmt.sql, stmt.args).use { c ->
                    buildList {
                        while (c.moveToNext()) {
                            add(
                                QueuedTurn(
                                    sessionId = c.getLong(1),
                                    text = c.getString(2) ?: "",
                                    imageRelPaths = BaopuSql.idsFromJson(c.getString(3)),
                                    rowId = c.getLong(0),
                                ),
                            )
                        }
                    }
                }
            }
            if (turns.isEmpty()) return
            turns.groupBy { it.sessionId }.forEach { (sid, list) ->
                runQueue.restore(sid, list)
                emitQueueChanged(sid)
            }
            log("抱朴引擎：恢复了 ${turns.size} 条排队消息（不自动开跑）")
        }.onFailure {
            log("抱朴引擎：恢复排队消息失败 ${it.javaClass.simpleName}: ${it.message}")
        }
    }

    /** 入队即落 `run_queue`；返回插入 Future，开跑事务用它拿 id。 */
    private fun persistQueuedTurn(
        sessionId: Long,
        text: String,
        imageRelPaths: List<String>,
    ): java.util.concurrent.Future<Long>? = runCatching {
        db.write { d ->
            val stmt = BaopuSql.insertRunQueue(
                sessionId, text, imageRelPaths, clock.nowMillis(),
            )
            d.execSQL(stmt.sql, stmt.args)
            lastInsertId(d)
        }
    }.onFailure {
        log("抱朴引擎：排队行落库失败 ${it.javaClass.simpleName}: ${it.message}")
    }.getOrNull()

    private fun emitQueueChanged(sessionId: Long) {
        onEvent?.invoke(EngineEvent.QueueChanged(sessionId, runQueue.size(sessionId)))
    }

    private fun startDrain(sessionId: Long) {
        synchronized(draining) {
            if (!draining.add(sessionId)) return
        }
        runExecutor.execute { drainQueue(sessionId) }
    }

    /** 门空着且队列里有货 ⇒ 接上；否则什么都不做（正常收尾路径自己接力）。 */
    private fun maybeContinueQueued(sessionId: Long) {
        if (stopRequested) return
        if (_state.value != RunState.DONE) return
        if (!runQueue.hasItems(sessionId)) return
        val key = "id:$sessionId"
        if (!ActiveSessionGate.tryAcquire(key)) return
        _sessionKey.value = key
        startDrain(sessionId)
    }

    /** 用户点「继续排队」（恢复出来的队列不会自己跑）。 */
    fun resumeQueue(sessionId: Long): Boolean {
        // 507 判定②（:1127）：**续跑不该清**——「继续排队」是续，不是解除；叫停后这里
        // 原样清掉 stopRequested，正是「叫停 → 续跑 ⇒ 仍停」要堵的洞。闸在 [stopGateForResume]：
        // 被停的会话被拒（发新消息解除）；停的是别的会话才按 176 §2 口径解除放行。
        if (stopGateForResume(sessionId)) return false
        if (!runQueue.hasItems(sessionId)) {
            _notice.value = "没有排队的消息"
            return false
        }
        val key = "id:$sessionId"
        if (!ActiveSessionGate.tryAcquire(key)) {
            _notice.value = "已有另一个会话在跑（全局单活跃）：先等它结束或停止它"
            return false
        }
        _sessionKey.value = key
        _notice.value = null
        _tailTruncated.value = false
        startDrain(sessionId)
        return true
    }

    /** 清空某会话的排队（**不动正在跑的那一轮**）。返回清掉的条数。 */
    fun clearQueue(sessionId: Long): Int {
        val removed = runQueue.clear(sessionId)
        runCatching {
            val stmt = BaopuSql.deleteRunQueueForSession(sessionId)
            db.write { d -> d.execSQL(stmt.sql, stmt.args) }
        }.onFailure {
            log("抱朴引擎：清排队行落库失败 ${it.javaClass.simpleName}: ${it.message}")
        }
        emitQueueChanged(sessionId)
        if (removed.isNotEmpty()) log("抱朴引擎：清掉 ${removed.size} 条排队消息（session=$sessionId）")
        return removed.size
    }

    /**
     * 抽队列主循环（**只在 `zd-baopu-run` 单线程上跑**，且调用方已握门）。
     *
     * 一轮 `DONE` 才自动抽下一条；`ABORTED`/停止 ⇒ 立即停手、剩余条目保留。
     * 整个批次持有全局单活跃门 ⇒ 两条排队任务之间也插不进别的会话。
     */
    private fun drainQueue(sessionId: Long) {
        try {
            while (true) {
                // 150批 F：取条与停止检查同锁（[queueGate]）。stop 先拿锁 ⇒ 这条还排在队列里、
                // 被 clearQueue 一起清掉并计入「清掉 N 条」；这条先拿锁 ⇒ 过闸，过了闸就必须
                // 进 runLoop——不许在检查点之后再 break 丢弃（那正是审计 F 的「取出后永久丢失」）。
                // 152批 F：临界区本体收进 [QueueStopGate.pollForRun]，门内顺序逐字保留。
                val turn = queueGate.pollForRun(sessionId) ?: break
                emitQueueChanged(sessionId)
                val rowId = ensureQueueRow(turn)
                _state.value = RunState.THINKING
                _notice.value = null
                learnSignals.clear()
                learnShown = false
                _learnNames.value = emptySet()
                _learn.value = null
                _tailTruncated.value = false
                pendingImageRelPaths = turn.imageRelPaths
                try {
                    runLoop(
                        sessionId, userText = turn.text, resumed = false,
                        queueRowId = rowId, queueSubmittedAt = turn.submittedAt,
                    )
                } catch (e: Exception) {
                    log("抱朴引擎：排队轮崩了 ${e.javaClass.simpleName}: ${e.message}")
                    _state.value = RunState.ABORTED
                    _notice.value = "引擎内部错误（已记录日志）：${e.javaClass.simpleName}"
                } finally {
                    turnImages = emptyList()
                    turnNotes = emptyList()
                    turnDiaryQuery = null
                    pendingImageRelPaths = emptyList()
                    queueGate.polledInFlight.decrementAndGet()
                }
                if (!RunQueueRules.canAutoAdvance(
                        _state.value, stopRequested, runQueue.size(sessionId),
                    )
                ) {
                    break
                }
            }
        } finally {
            turnImages = emptyList()
            turnNotes = emptyList()
            turnDiaryQuery = null
            pendingImageRelPaths = emptyList()
            ActiveSessionGate.release("id:$sessionId")
            emitQueueChanged(sessionId)
            reapScratch()
            onEvent?.invoke(EngineEvent.Settled) // 门已释放 ⇒ UI 重算中断标记
            synchronized(draining) { draining.remove(sessionId) }
            // 收尾瞬间又进了一条（判 QUEUED）的竞态：这里把接力补上。
            maybeContinueQueued(sessionId)
        }
    }

    /** 开跑前拿到 `run_queue.id`：优先等入队 Future；失败就同步补一行（消息不能凭空消失）。 */
    private fun ensureQueueRow(turn: QueuedTurn): Long {
        if (turn.rowId > 0) return turn.rowId
        val fromFuture = runCatching {
            turn.persist?.get(5, TimeUnit.SECONDS)
        }.onFailure {
            log("抱朴引擎：排队行落库失败 ${it.javaClass.simpleName}: ${it.message}")
        }.getOrNull()
        if (fromFuture != null && fromFuture > 0) return fromFuture
        return runCatching {
            db.write { d ->
                val stmt = BaopuSql.insertRunQueue(
                    turn.sessionId, turn.text, turn.imageRelPaths, clock.nowMillis(),
                )
                d.execSQL(stmt.sql, stmt.args)
                lastInsertId(d)
            }.get(5, TimeUnit.SECONDS)
        }.getOrElse {
            log("抱朴引擎：排队行补写失败 ${it.javaClass.simpleName}: ${it.message}")
            0L
        }
    }

    /**
     * `ask_user` 的选项卡状态（UI 拿它在输入栏上方渲染）。
     *
     * null = 现在没有卡。UI 只读；清空是引擎收到答案后自己做的。
     */
    private val _choice = mutableStateOf<AskUserRequest?>(null)
    val choice: State<AskUserRequest?> get() = _choice

    // ── 「这次学到」提案卡（第三十七批 B 段）─────────────────────────────
    //
    // 口径（用户 2026-10-19）：**收尾才出卡、只出卡不落盘、点采纳才写、拒绝一字不动**、
    // 同一次收尾只出一次；**被保护闸拦下的写尝试不算学到，不许进卡**——所以信号只在
    // GuardPipeline.Result.Done（真写成功）时记，Rejected/Failed 一律不记。
    private val learnSignals = mutableListOf<SkillRefine.LearnSignal>()
    private var learnShown = false
    private val _learn = mutableStateOf<List<SkillRefine.LearnProposal>?>(null)
    val learn: State<List<SkillRefine.LearnProposal>?> get() = _learn

    /** 出卡那一刻的「已有技能名」快照（C 段门禁判同名冲突用；纯卡片展示，不落盘）。 */
    private val _learnNames = mutableStateOf<Set<String>>(emptySet())
    val learnExistingNames: Set<String> get() = _learnNames.value

    /**
     * 用户点了「不记」⇒ **只清卡，一个字节都不写**（采纳才有落盘路径，且不在这里）。
     */
    fun dismissLearn() {
        _learn.value = null
    }

    /**
     * 收尾时才出卡：**没信号不出**（不许每轮都弹）、**同一次收尾只出一次**（[learnShown]）。
     *
     * 只生成卡片内容，**不落盘**——落盘是控制器收到「采纳」之后的事，走 `SkillStore.apply`
     * 那唯一一条写盘口（带备份、进索引、标草稿）。
     */
    private fun emitLearnCardIfDue() {
        if (!SkillRefine.shouldEmit(learnSignals, learnShown)) return
        learnShown = true
        // 先取一次已有技能名：既决定建议「草稿/转正式」，也是 C 段门禁判同名冲突的依据
        val names = existingSkillNames()
        _learnNames.value = names
        // 第五十七批 §1.3：被丢弃过的候选这轮直接跳过（读失败 ⇒ 空 set，不拦出卡）。
        // 只换 learnProposals 的入参，主循环语义一行没动。
        val rejected = runCatching {
            val s = com.example.zhengdao.baopu.BaopuSql.rejectedDecisionHashes()
            db.read { d ->
                d.rawQuery(s.sql, s.args).use { c ->
                    buildSet {
                        while (c.moveToNext()) c.getString(0)?.let { add(it) }
                    }
                }
            }
        }.getOrDefault(emptySet())
        _learn.value = SkillRefine.learnProposals(learnSignals, names, rejected)
    }

    /** 已有技能名（决定卡上建议「草稿」还是「转正式」）。 */
    private fun existingSkillNames(): Set<String> = runCatching {
        SkillRules.projectSkillDir(spillRoot()).listFiles()
            ?.filter { it.isDirectory }
            ?.map { it.name }
            ?.toSet() ?: emptySet()
    }.getOrDefault(emptySet())

    // ── 尾部被截断（第四十批）─────────────────────────────────────────────
    /**
     * 上一次回答是不是被服务端截在输出上限（`finish_reason=length` / Anthropic 的
     * `max_tokens`）。
     *
     * 为什么要单独一个状态：这种截断**不抛异常**，正文看起来完整，只有 finish_reason
     * 说了实话。壳层据此在输入栏上方给「继续说完」；不认它，用户只能自己发现「话说一半」。
     */
    private val _tailTruncated = mutableStateOf(false)
    val tailTruncated: androidx.compose.runtime.State<Boolean> get() = _tailTruncated

    /** 清掉截断标记（用户点了「继续说完」，或新开一轮）。 */
    fun clearTailTruncated() {
        _tailTruncated.value = false
    }

    // ── 免打扰弹卡闸（330 接线：左相弹卡前先问 QuietMode）───────────────────
    //
    // `QuietMode` 自 330 定型起生产零引用，弹卡决策从没问过它。授权（[quietGrant]）与
    // 补问队列（[quietGate]）的判定全在 [QuietCardGate]（纯逻辑），本层只供时钟、形状
    // 与落账（[log]）：授权由轮次入口从用户原话开（[noteQuietGrant]——认不出触发词的
    // 句子不开授权，也没资格关授权）；夜间／专注的形状每问现算（[quietShape]）。
    // v1 单活跃会话（`RunConcurrency.maxParallelSessions = 1`），授权与队列在引擎内
    // 各一份即可，任务号仍写进授权本体（"哪件事免打扰"可查的形状不省）。
    private val quietGate = QuietCardGate()

    /** 当前会话的免打扰授权（null ＝ 没开过；到期不是清掉，是 [QuietState.EXPIRED] 可查）。 */
    @Volatile private var quietGrant: QuietGrant? = null

    /**
     * 676 回响的**只读**快照口：收工触发的下意识执行器（`SubconsciousWiring`）在
     * IO 上判「免打扰窗口内不弹」时，用本会话授权现查（判定本体在
     * `QuietVerify.hushedReasons`，本层不重抄）。没有写口——授权的开/关仍只走
     * [noteQuietGrant] 那条路。
     */
    internal fun quietGrantSnapshot(): QuietGrant? = quietGrant

    /** 上次看授权的时刻（[QuietMode.justExpired] 的边沿检测；轮次入口刷新）。 */
    private var quietSeenMs: Long = 0L

    /** 补问轮的互斥（[drainQuietQueue] 整轮握住；不与闸内部的锁嵌套，见其 KDoc）。 */
    private val quietDrainLock = Object()

    private val choiceLock = Object()
    private var choiceResult: AskUserOption? = null

    /**
     * 弹卡并**阻塞**等用户点（`ask_user` 的执行体在工具线程上调它）。
     *
     * 为什么阻塞：选项是**同一步**里的决定，拆成两轮等于让模型带着半截上下文重来。
     * 阻塞有界（与确认卡同一超时），超时返回 null，由工具如实说「没人回答」。
     *
     * 第五百零七批收口：左相闸只有一个薄封装（[AskGovernance.askViaMediator]）——
     * 问调解器、压卡落账（who=LEFT、依据＝档位＋预算、卡类型、时间）全在闸里，
     * 这里不再各写一遍判断。铁律（406）：**只少问，不压必问**——[mustAsk]=true
     * 走让步格恒放行（法条必问的人批闸：发图/截屏许可、计划结构变更、军令状
     * 立状/改约、契约批准），压得掉的只有可省的问卡。
     *
     * @param mustAsk 必问让步格：调解器无权过问——恒放行、不占问卡预算
     *   （[MediatorDecide.shouldAsk] 的让步格）。
     */
    fun askUser(req: AskUserRequest, mustAsk: Boolean = false): AskUserOption? {
        // 调解器弹卡闸（406 接线、507 收口成一道薄封装）：压下的卡不弹也不排队
        // （少问，不是延后问），工具侧如实收"没人答"。免打扰闸在它后面。
        AskGovernance.askViaMediator(mustAsk = mustAsk, card = cardLabelOf(req)) ?: return null
        // 第一千四百五十八批：931 真源 → CardDecision.decide，只产一行提示留痕；
        // 不改左相闸结论、不改卡面与是否弹卡；真源 absent / state 无读数时桥一次不调。
        val promptNow = clock.nowMillis()
        com.example.zhengdao.baopu.userprofile.ProfileBridgeWiring.beforeAsk(
            ProfileAskBridge.availabilityState(quietGrant, quietShape(promptNow), promptNow),
            promptNow,
        )?.let { log(it) }
        // 免打扰弹卡闸（330 接线）：左相放行后再问 QuietMode——静默中这张卡压进补问队列
        // （记一条"因免打扰延后"）；放行则先按序补问积压，再出这张。
        if (quietDefer(req)) return null
        drainQuietQueue()
        return askUserRaw(req)
    }

    /** 这张卡在治理账上的类型名（§二 落账判据：压卡行要带卡类型）。 */
    private fun cardLabelOf(req: AskUserRequest): String = when (req.kind) {
        AskKind.GROUP_AUTHORIZATION -> "组授权御批卡"
        AskKind.PERSONA_PROPOSAL -> "人设提案卡"
        // 619：显式验证动作（用户说「验卡」）弹的自检卡——事由仍是 QUESTION（走同一张选项卡），
        // 但账上要认得出"这是自检"，不然夜里那一张混在 ask_user 里没人分得清。
        AskKind.QUESTION -> when {
            req.selfCheck -> "自检卡"
            req.subject.startsWith("help:") -> "求助卡"
            else -> "ask_user"
        }
    }

    /** [askUser] 的原始弹卡体（过闸放行之后才走这里；检查点补问也走这里，不再过闸）。 */
    private fun askUserRaw(req: AskUserRequest): AskUserOption? {
        // 第二百四十二批 D 段第三项：每张"要人点"的卡都进问人账（对账的"实际"那一侧）。
        // 没契约时板上自己短路 ⇒ 一次都不记。330 接线后挪到**真弹**那一刻：
        // 被免打扰压下的卡没问过人，不许占"实际问了几次"的格（它记在免打扰延后账上）。
        PlanContractBoard.noteAsk()
        synchronized(choiceLock) {
            _choice.value = req
            choiceResult = null
            val deadline = clock.nowMillis() + RunRules.CONFIRM_TIMEOUT_MS
            while (choiceResult == null && clock.nowMillis() < deadline) {
                runCatching { choiceLock.wait(RunRules.CONFIRM_POLL_MS) }
            }
            val picked = choiceResult
            _choice.value = null
            choiceResult = null
            return picked
        }
    }

    /** UI 点了一个选项（主线程调）。 */
    fun answerChoice(id: String) {
        synchronized(choiceLock) {
            choiceResult = _choice.value?.options?.firstOrNull { it.id == id }
            runCatching { choiceLock.notifyAll() }
        }
    }

    // ── 第二百零三批：多问卡（一组问题、一次提交）────────────────────────
    //
    // 阻塞口径与 [askUser] 同一条（不改 RunEngine 的阻塞语义：仍等用户，每张卡
    // 最长 CONFIRM_TIMEOUT_MS）；差别只在收答案的形状：N 项一次答完，并成一条
    // answers（键＝问题 id）。同会话同批只问一次（AskBatchLedger，与 171 的
    // 「同作用域只问一次」同口径）：第二次问不弹卡，原样回上次的答案。

    private val groupLock = Object()
    private var groupResult: Map<String, String>? = null

    /**
     * 弹「多问卡」并阻塞到**整组**答完（`ask_user` 的问题组形状走这里）。
     *
     * - 超 [AskUserTool.MAX_PER_CARD] 项自动拆卡、按卡序接着问（第一张带
     *   「另有 N 项」提示）；任何一张超时/没人答 ⇒ **整组**如实回 null（半截
     *   答案回灌会误导模型，不许假装答过了）；
     * - 全部答完才并成一条 answers 记账（AskBatchLedger），下次同批免打扰。
     *
     * @param request 这一组问题
     * @param viaUserChoice 用户点名要的这一组（失败帮扶卡④「告诉我该怎么做」）：
     *   必问档——调解器无权过问（406 铁律的让步格；不占问卡预算）。
     */
    fun askGroup(request: AskUserRequest, viaUserChoice: Boolean = false): Map<String, String>? {
        val questions = request.questions
        if (questions.isEmpty()) return null
        val sessionId = _sessionKey.value?.removePrefix("id:")?.toLongOrNull()
        val batchKey = if (sessionId != null) AskBatchLedger.keyOf(questions) else null
        if (sessionId != null && batchKey != null) {
            AskBatchLedger.answers(sessionId, batchKey)?.let { stored ->
                log("抱朴引擎：同批问题本会话已答过，原样回上次的答案（${stored.size} 项），不再弹卡")
                return stored
            }
        }
        // 调解器弹卡闸（406 接线、507 收口）：与 [askUser] 同一道薄封装，整组一起判——
        // 压就整组压（落账带卡类型＝多问卡；④路让步格带 mustAsk，压不掉）。
        AskGovernance.askViaMediator(
            mustAsk = viaUserChoice,
            card = if (viaUserChoice) "多问卡·用户点名" else "多问卡",
        ) ?: return null
        // 调解器的排序建议（406）：档位升起来时省力的问先弹（只给排序建议；CALM 恒照旧）。
        // 重量按问题形状给（判据不读内容）：TEXT 要打字最重、NUMBER 次之、点一下的最轻。
        // 采纳＝只把出卡的序换成建议的序（重排，不改卡不丢卡）；此后 req 就是出卡的那一份。
        val order = com.example.zhengdao.baopu.MediatorWiring.orderAdvice(
            questions.map { askEffortWeight(it.kind) },
        )
        val req = if (order.changed) {
            log(order.line)
            request.copy(questions = order.order.map { questions[it] })
        } else {
            request
        }
        // 免打扰弹卡闸（330 接线）：整组一起判——压就整组压（补问时整组原样重递），不许拆一半。
        if (quietDefer(req)) return null
        drainQuietQueue()
        // 第一千四百零一批：过完两道闸、临出卡之前问一次画像排序桥（1401 的生产调用点）。
        // 放在闸之后：压掉的卡没有排序这回事；放在拆卡之前：卡序即出序（与 406 排序建议同位）。
        // 免打扰授权与"队列正忙"两个真读数都不在场 ⇒ 原卡递进去，与接线前逐字相同。
        return askGroupRaw(orderProfileOptions(req))
    }

    /**
     * 1401 · SNN 选项排序的引擎侧落点（只换一张卡里选项的先后，集合／答案键／必答不动，
     * 不进右相三态、不改两道闸的结论）。留痕一行进 RunLog，真机可取证。
     */
    private fun orderProfileOptions(req: AskUserRequest): AskUserRequest {
        val now = clock.nowMillis()
        val ordered = ProfileAskBridge.orderBeforeShow(req, quietGrant, quietShape(now), now)
        ordered.trace?.let { log(it) }
        // 1458：931 真源 → MediatorProfileBridge.optionsAfterReading，只排多问卡的呈现先后；
        // 与 1401 的卡内选项换序正交，集合／id／必答／默认／文案一律不动。
        val state = ProfileAskBridge.availabilityState(quietGrant, quietShape(now), now)
        val rearranged = com.example.zhengdao.baopu.userprofile.ProfileBridgeWiring.reorderByTitles(
            ordered.request.questions,
            { it.title },
            state,
            now,
        )
        return if (rearranged == null) {
            ordered.request
        } else {
            log("用户画像提示排序｜只换问题先后，集合与答案键不动")
            ordered.request.copy(questions = rearranged)
        }
    }

    /** 问题形状 ⇒ 档感重量（406 排序建议的输入；只看形状不看内容）。 */
    private fun askEffortWeight(kind: AskQuestionKind): Int = when (kind) {
        AskQuestionKind.TEXT -> 2
        AskQuestionKind.NUMBER -> 1
        else -> 0
    }

    /** [askGroup] 的原始出卡体（过闸放行之后才走这里；检查点补问也走这里，不再过闸）。 */
    private fun askGroupRaw(req: AskUserRequest): Map<String, String>? {
        val questions = req.questions
        val sessionId = _sessionKey.value?.removePrefix("id:")?.toLongOrNull()
        val batchKey = if (sessionId != null) AskBatchLedger.keyOf(questions) else null
        val chunks = AskGroupRules.split(questions)
        val merged = LinkedHashMap<String, String>()
        synchronized(groupLock) {
            for ((index, chunk) in chunks.withIndex()) {
                // 拆出来的每一张都算一次问人（第二百四十二批 D 段：账要能对上"她点了几回"）
                PlanContractBoard.noteAsk()
                _choice.value = req.copy(
                    questions = chunk,
                    note = if (index == 0) AskGroupRules.moreNote(questions.size, chunk.size) else "",
                )
                groupResult = null
                val deadline = clock.nowMillis() + RunRules.CONFIRM_TIMEOUT_MS
                while (groupResult == null && clock.nowMillis() < deadline) {
                    runCatching { groupLock.wait(RunRules.CONFIRM_POLL_MS) }
                }
                val got = groupResult
                if (got == null) break // 超时/没人答：整组作废，外面如实回 null
                merged.putAll(got)
            }
            _choice.value = null
            groupResult = null
        }
        val askedIds = questions.map { it.id }.toSet()
        if (merged.keys.toSet() != askedIds) return null // 有卡没答完：整组不算数
        if (sessionId != null && batchKey != null) {
            AskBatchLedger.record(sessionId, batchKey, merged)
        }
        return merged
    }

    /** UI 提交多问卡（主线程调；answers 以问题 id 为键，当前这张卡的那份）。 */
    fun answerGroup(answers: Map<String, String>) {
        synchronized(groupLock) {
            groupResult = answers
            runCatching { groupLock.notifyAll() }
        }
    }

    // ── 免打扰弹卡闸（330 接线）：问闸、检查点补问、授权与形状 ───────────────

    /**
     * 弹卡前问闸（判据①）：静默中不弹、记一条"因免打扰延后"；延后堆满
     * [QuietGateLimits.MAX_DEFERRED] 件之后来的记"转检查点等待"（判据④）。
     *
     * 返回 true ＝ 这张卡被压下了：调用方立即收手，把"没人答"照实往上报——
     * 被压的卡没消失（在 [quietGate] 的队列里），只是这一轮不问。
     */
    private fun quietDefer(req: AskUserRequest): Boolean {
        val now = clock.nowMillis()
        val locked = awayLocked()
        val outcome = quietGate.onAsk(quietGrant, quietShape(now), now, req, locked)
        // 619：**豁免**放行的那一张要留痕——"照常弹"的账行是空串（这行平时什么都不做），
        // 但免打扰期里凭空多出一张卡，事后必须有人说得清它是凭什么过的闸。
        // 位置在下面 379 那句短路**之前**：短路一走后头的 log 就到不了，而那一行一个字不许动
        // （`ReflowWiringGateTest` W3 把它原样钉着）。
        if (outcome.verdict == QuietCardVerdict.ASK && outcome.line.isNotEmpty()) log(outcome.line)
        if (outcome.verdict == QuietCardVerdict.ASK) return false
        log(outcome.line)
        // 388 接线：这一格是**离场锁屏**压下的 ⇒ 交值守装配层记账＋通知（圈外入队的高优先一声）。
        // 免打扰/夜间压下的不响（330/379 的账已记），判据就是这一次问闸时锁没锁。
        if (locked) awayEvent(outcome.deferred?.headline ?: req.question)
        // 第三百九十六批接线（判据⑤：压与放的判据一个字没改）：这张卡被压下的**这一刻**
        // 把它登记进回灌通道，带的轮号是当下这一轮——她后来答的那一句才有地方挂。
        // 为什么在这里而不是在补问时：补问发生在下一个检查点，那时轮号已经换过；
        // 判据②「挂错轮次 ⇒ 拒」的对照面必须是**问的那一刻**，否则过期答复也能灌进去。
        outcome.deferred?.let { AnswerReflow.register(it, currentRoundId) }
        return true
    }

    /**
     * 检查点补问（判据②"按序补问（不丢）"）：把压着的卡按**入队序**原样重递。
     *
     * 两个检查点都调它：她回话（轮次入口）与一张新卡已获准要弹（askUser/askGroup 放行后）。
     * 补问走原始出口（[askUserRaw]／[askGroupRaw]，**不再过闸**——再过一次闸，检查点
     * 那一格会被重新压回去，"必现"就落了空）。
     *
     * 379 的原话是「答案落日志账；不回灌模型——模型那一轮早已带着"没人答"走完，这里只负责
     * "她面前一件不落"」。**后半句仍然成立，前半句由第三百九十六批接上**：答上了的话除日志账
     * 之外还进 [AnswerReflow]（下一轮拼上下文时带过去），"她面前一件不落"与"模型那边一句不丢"
     * 从此是两本账。没人答（超时）依旧只落日志——空话不回灌。
     *
     * 整轮补问握 [quietDrainLock]：两个检查点同时到（轮次入口 vs 工具线程放行）也要
     * 一先一后，队列顺序才不会在两线程手里穿插；它不碰闸本身的锁——补问挂着等她点卡
     * 的那几分钟里，别的线程照常问闸、照常查状态。
     */
    private fun drainQuietQueue() {
        synchronized(quietDrainLock) {
            while (true) {
                val now = clock.nowMillis()
                val locked = awayLocked()
                val item = quietGate.takeNext(quietGrant, quietShape(now), now, locked) ?: return
                log(quietGate.comebackLine(item, quietGrant, quietShape(now), now, locked))
                // 第四百二十九批①（AUTH／REJECT 两档接上）：补问前先递处置卡——她点的档自己
                // 声明算不算授权（AUTH／REJECT 收下即止，不再重递原卡）；选「只补信息」／没人答
                // ＝false，落回下面 396 的原路（原卡补问＋INFO 回灌），一个字没改。
                if (reflowDisposition(item)) continue
                // 一次出卡、两本账各取所需：`picked` 是 379 原来的日志口径（单问＝选项 label，
                // 问题组＝答完的题号），一个字没改；回灌要的是**她答的话**，问题组那份
                // 从 answers 的值里取（题号不是答案，把 "q1、q2" 灌给模型等于没灌）。
                val isGroup = item.request.questions.isNotEmpty()
                val label = if (isGroup) null else askUserRaw(item.request)?.label
                val answers = if (isGroup) askGroupRaw(item.request) else null
                val picked = label ?: answers?.keys?.joinToString("、")
                log("补问收答｜${item.headline}｜她答=${picked ?: "没人答"}")
                reflowQuietAnswer(item, label, answers)
            }
        }
    }

    /**
     * 429① 的补问处置卡（普通 [AskUserRequest]，通用选择卡原样渲染，零 composable 改动）。
     *
     * BrowserAgentBridge 随 383-A 删了（用户裁定：不补不接），她能对"被压的卡"表态的引擎
     * 自有面只剩检查点补问——三选一就拼在这里：授权／只补信息／取消，选项 id 带稳定前缀
     * `reflow:`（与模型自己起的选项 id 撞不了车）。
     */
    private fun reflowCardOf(item: DeferredAsk): AskUserRequest = AskUserRequest(
        question = item.headline,
        note = "这是免打扰时压下的补问——先定它怎么算；选「只补信息」才接着递原卡。",
        options = listOf(
            AskUserOption("reflow:auth", "授权（就这一次）"),
            AskUserOption("reflow:info", "只补信息（接着答原卡）"),
            AskUserOption("reflow:reject", "取消，这件事不用做了"),
        ),
    )

    /**
     * 处置卡收答并回灌（第四百二十九批①：AUTH／REJECT 两档接上）。
     *
     * 三档由**她点的选项自己声明**（396 的纪律原样成立：引擎不把"她点了 A"读成
     * "她批了 A"——AUTH 档的卡面上写的就是授权）：
     * - 授权（就这一次）→ [ReflowKind.AUTH]＋[ReflowScope.ONCE]：处置卡面上摆不出范围族，
     *   宁窄勿宽；范围更长的授权等有真卡面再接；
     * - 取消 → [ReflowKind.REJECT]：动作作废，处置账由通道自己落（引擎不碰账，W7 原样）；
     * - 只补信息／没人答／拒收 ⇒ 返回 false：落回 [reflowQuietAnswer] 的原路（重递原卡、
     *   答上的话按 INFO 灌），拒因落日志不静默吞。
     *
     * 收下 AUTH／REJECT ⇒ 返回 true（待答清单里那张牌已被 submit 摘掉，原卡再重递等于
     * 同一问问两遍）。AUTH 收下后原卡是否真可省，**问通道**（第四百二十九批②的调用点：
     * [AnswerReflow.executable]——可执行性判据本体在通道里，引擎只认问句不自己推）：
     * 在账却判不可执行（异常态）⇒ 如实记一行，仍走原卡补问，宁多问一遍，不把没生效的
     * 授权当生效。取用（useAuthorization）本批照旧零消费——重试是模型下一次决策的事。
     */
    private fun reflowDisposition(item: DeferredAsk): Boolean {
        val now = clock.nowMillis()
        val card = reflowCardOf(item)
        val picked = askUserRaw(card) ?: return false
        val (kind, scopeWire) = when (picked.id) {
            "reflow:auth" -> ReflowKind.AUTH to ReflowScope.ONCE.wire
            "reflow:reject" -> ReflowKind.REJECT to ""
            else -> return false
        }
        val sessionId = _sessionKey.value?.removePrefix("id:")?.toLongOrNull()
        val taskId = sessionId?.let { "session:$it" }.orEmpty()
        val outcome = AnswerReflow.submit(
            answer = ReflowAnswer(
                askId = item.id,
                turnId = AnswerReflow.turnOf(item.id) ?: currentRoundId,
                kind = kind,
                scopeWire = scopeWire,
                text = picked.label,
            ),
            currentRoundId = currentRoundId,
            currentTaskId = taskId,
            nowMs = now,
        )
        when (outcome) {
            is ReflowOutcome.Rejected -> {
                log("补问回灌｜${item.headline}｜没灌：${outcome.reason}")
                return false
            }

            is ReflowOutcome.Accepted -> if (kind == ReflowKind.AUTH) {
                if (AnswerReflow.executable(item.id, taskId, now)) {
                    log("补问回灌｜${item.headline}｜她授权（范围=一次）｜原卡不再补问，下一轮上下文带 1 条补丁")
                    return true
                }
                log("补问回灌｜${item.headline}｜授权在账但可执行性为假（异常态），按未处置走原卡补问")
                return false
            } else {
                log("补问回灌｜${item.headline}｜她取消了，动作作废（处置账 1 行）｜原卡不再补问")
                return true
            }
        }
    }

    /**
     * 检查点补问答上之后把话带给模型（第三百九十六批；派工单 §2B 的自发那一路）。
     *
     * 种类只取 [ReflowKind.INFO]（**只补信息，不动可执行性**）：这是**原卡**收答的那条路，
     * 卡面上没有"我授权你这么做"那一格；算不算授权由处置卡（[reflowDisposition]，429①）
     * 的三选一自己声明，不经这里。把"她点了 A"读成"她批了 A"，等于替她签收一张她没批过的
     * 授权（判据①的不对称守的就是这条）。
     *
     * 灌进去的正文是**她答的话**：单问＝选项 label，问题组＝逐问「标题＝答案」并列
     * （题号不是答案，把 "q1、q2" 灌给模型等于没灌）。一个字没答 ⇒ 不灌（空话不回灌）。
     *
     * 轮号从 [AnswerReflow.turnOf] 回读登记那一刻：检查点补问答的正是那一轮问下的问题，
     * 不该被自己的判据②拒掉。回读不到（没登记过）就照当下轮号送上去，由通道如实回一句
     * "不在待答清单里"——拒因写进日志，不静默吞。
     *
     * 拒了/收了都只记一行日志：这条通道是留痕，不是闸门（[CardDisposition] 同一口径）。
     */
    private fun reflowQuietAnswer(item: DeferredAsk, label: String?, answers: Map<String, String>?) {
        val text = if (item.request.questions.isEmpty()) {
            label.orEmpty()
        } else {
            answers.orEmpty().entries.joinToString("；") { entry ->
                val title = item.request.questions.firstOrNull { it.id == entry.key }?.title
                    ?.takeIf { it.isNotBlank() } ?: entry.key
                "$title＝${entry.value}"
            }
        }
        if (text.isBlank()) return
        val sessionId = _sessionKey.value?.removePrefix("id:")?.toLongOrNull()
        val outcome = AnswerReflow.submit(
            answer = ReflowAnswer(
                askId = item.id,
                turnId = AnswerReflow.turnOf(item.id) ?: currentRoundId,
                kind = ReflowKind.INFO,
                text = text,
            ),
            currentRoundId = currentRoundId,
            // 会话号读不出来就当没有任务号（空串）：宁可被"等于无限"拒掉，不编一个 session:null。
            // 本路的 INFO 不查这一格，写在这里是给 UI 批的 AUTH 留同一个口径。
            currentTaskId = sessionId?.let { "session:$it" }.orEmpty(),
            nowMs = clock.nowMillis(),
        )
        when (outcome) {
            is ReflowOutcome.Accepted ->
                log("补问回灌｜${item.headline}｜只补信息（动作不动），下一轮上下文带 1 条")

            is ReflowOutcome.Rejected -> log("补问回灌｜${item.headline}｜没灌：${outcome.reason}")
        }
    }

    /**
     * 本会话此刻的静默形状（330 补充页"时段与节奏"那格的读数）：
     * 夜间读时钟（22 点起、7 点前）；专注期＝连发指令中（队列里还有没开跑的轮次）。
     * 缺的格不硬造——会话号读不出来就当不忙（不据此降级，照 [SessionShape] 的纪律）。
     */
    /**
     * 值守页与离场报告取"现在还压着几件、都是什么"（388 未做项的来源；只读快照，
     * 队列本体仍归 [quietGate]，别处不许借这条口改队列）。
     */
    internal fun awayDeferredHeadlines(): List<String> = quietGate.snapshot().map { it.headline }

    private fun quietShape(nowMs: Long): SessionShape {
        val hour = java.util.Calendar.getInstance()
            .apply { timeInMillis = nowMs }.get(java.util.Calendar.HOUR_OF_DAY)
        val sessionId = _sessionKey.value?.removePrefix("id:")?.toLongOrNull()
        return SessionShape(hourOfDay = hour, busy = sessionId != null && runQueue.hasItems(sessionId))
    }

    /**
     * 轮次入口过一遍免打扰授权（判据③"一句话进静默可查"）。
     *
     * 两件事：上一张授权**跨过到期线**就说一声（[QuietMode.justExpired] 只在边沿为真）；
     * 这句话认得出触发词（不弹卡／别弹了／直接干／只要结果）就开一张新授权并落账
     * （[QuietMode.authRecord]——哪件事、凭什么话、多久、到几点，一行全在）。
     * 认不出 ⇒ 什么都不动：普通句子不开授权，也没资格关授权。
     */
    private fun noteQuietGrant(sessionId: Long, text: String) {
        val now = clock.nowMillis()
        if (QuietMode.justExpired(quietGrant, quietSeenMs, now)) {
            log("免打扰：已自动退出（满 ${QuietLimits.MAX_MINUTES / 60} 小时）；" +
                "延后的问题在下一个检查点按序补问")
        }
        quietSeenMs = now
        val grant = QuietMode.grantFromText(text, taskId = "session:$sessionId", nowMs = now) ?: return
        quietGrant = grant
        log(QuietMode.authRecord(grant, now))
        log(quietGate.stateLine(grant, now))
    }

    /**
     * 轮次入口过一遍**显式验证动作**（619：用户亲口说「验卡」⇒ 弹一张自检卡）。
     *
     * 为什么由引擎弹、而不是等模型去调 `ask_user`：验的是**卡路**（闸让不让、卡画不画得出、
     * 点不点得动）。模型的提问走 [AskKind.QUESTION]、本来就被免打扰压回去——569 报的
     * 病灶正是这个；而"验卡"这三个字对模型只是普通一句话，它认不出这是个命令。
     * 所以命令归引擎，卡上带 [AskUserRequest.selfCheck] 这个标，闸里才有豁免可认。
     *
     * 三件小事：
     * - 先记一行账（[QuietVerify.armLine]）再弹：569 那晚账上只有"因免打扰延后"，
     *   事后分不清"没人验"和"验了被吞"；
     * - `mustAsk = true`：人亲口要验的东西，调解器的问卡预算不许把它压掉（406 让步格）；
     * - 没人点 ⇒ 15 分钟超时如实回 null（与 `ask_user` 同一条纪律），不重弹、不假装点过。
     */
    private fun noteQuietVerify(sessionId: Long, text: String) {
        val trigger = QuietVerify.triggerOf(text) ?: return
        val now = clock.nowMillis()
        log(QuietVerify.armLine(trigger, sessionId, quietGrant, quietShape(now), now))
        askUser(QuietVerify.request(trigger), mustAsk = true)
    }

    /** 用户点「停止」：半成品保留（写工具归刀 2；本刀只读，停止即止循环）。 */
    fun stop() {
        // 150批 F：置位与清队必须和 drainQueue 的取条同锁（[queueGate]），否则「已 poll 出、
        // 还没开跑」的那条会被 clearQueue 删行却没人接——永久丢失且不计入「清掉 N 条」。
        // 临界区内全是非阻塞调用（cancel/abandon 立即返回；clearQueue 只提交写，不等落库）。
        // 152批 F：临界区本体收进 [QueueStopGate.onStopArrived]（置位→砍流→废确认→清队→读
        // 在飞，顺序逐字保留）；文案抽成 [stopNoticeText] 纯函数，运行期用例可直测。
        queueGate.onStopArrived(
            interrupt = {
                // P2-5：取消正在飞的流式 Call。旧实现只置标志位 ⇒ 网络流照收，
                // 最长耗到 readTimeout（60s）才收工；用户看到的就是「点了停止还在写」。
                // 取消后 stream() 收到 IOException ⇒ 转 Failed，不会再回调成功。
                runCatching { activeCall?.cancel() }
                // 挂起的确认一并作废（不执行；循环头部随即收尾 ABORTED）
                confirmFlow.abandon()
            },
        ) {
            // 第一百一十七批：停止 = 连本会话还没开跑的排队条一起清（派工单「按设计清队列」）。
            _sessionKey.value?.removePrefix("id:")?.toLongOrNull()?.let { sid ->
                val n = clearQueue(sid)
                // 151 批 F：已 poll 出、还没收尾的那条不在内存队列里 ⇒ n 不含它。
                // 这里把两条分开说，别让用户以为「都清完了」而续跑时又冒出一条。
                val running = queueGate.polledInFlight.get()
                stopNoticeText(n, running)?.let { _notice.value = it }
            }
        }
        log("抱朴引擎：用户点停止（会话 ${_sessionKey.value}）")
        // 第五百零七批：叫停落盘（在门外写——临界区纪律「全是非阻塞调用」，几十字节的
        // 文件不进锁）。记下停的是哪个会话，重启后 [stopGateForResume] 靠它分「续的是
        // 被停的会话（闸）」还是「停了别的会话来续这个（放行，176 §2 同口径）」。
        val stoppedSid = _sessionKey.value?.removePrefix("id:")?.toLongOrNull()
        stoppedSessionId = stoppedSid
        runCatching { stopState?.mark(stoppedSid, clock.nowMillis()) }
            .onFailure { log("抱朴引擎：停机记录落盘失败 ${it.javaClass.simpleName}: ${it.message}") }
    }

    /**
     * 叫停态下的续跑/恢复闸（第五百零七批；判据本体在 [RunRules.resumeBlockedWhileStopped]）。
     *
     * - 没叫停 ⇒ 放行（行为与接线前逐字一致）；
     * - 叫停的是**别的会话** ⇒ 这次人工切换本身就是解除（176 §2「停了别的会话来续这个」）：
     *   清内存标志＋删落盘记录，放行；
     * - 叫停的就是**这个会话**（或叫停时没记住会话）⇒ 闸：只出提示不动任何状态——
     *   「继续排队/一键续跑/恢复确认」都是**续**，不是解除；人要解除就发一条新消息。
     *
     * @return true ＝ 这次续跑被闸住（调用方直接返回，不再走开跑路径）
     */
    private fun stopGateForResume(sessionId: Long): Boolean {
        if (!stopRequested) return false
        if (!RunRules.resumeBlockedWhileStopped(stoppedSessionId, sessionId)) {
            val wasStopped = stoppedSessionId
            stoppedSessionId = null
            stopRequested = false
            runCatching { stopState?.clear() }
                .onFailure { log("抱朴引擎：停机记录清除失败 ${it.javaClass.simpleName}: ${it.message}") }
            log("抱朴引擎：会话切换续跑（停的是 ${wasStopped ?: "?"}，续的是 $sessionId）⇒ 解除停机")
            return false
        }
        _notice.value = "已叫停，仍是停的：发一条新消息才会解除（解除只能人工）"
        log("抱朴引擎：续跑被闸（会话 $sessionId 处于叫停态）——继续排队/一键续跑/恢复确认都不解停")
        return true
    }

    /**
     * 停止标志的**只读观测口**（第一百二十七批：子 Agent 级联取消靠它）。
     *
     * 为什么不改 [stop] 的语义：停止的权威仍在 [stop]（置位 ＋ 砍流 ＋ 废确认 ＋
     * 清队列）；这里只是让多 Agent 协调器能**看见**「父已经停了」——它每 50ms
     * 轮询一次这个口，在子任务的轮次边界收队（未开的记 CANCELLED，在飞的跑到
     * 当前轮边界即止）。加观测口不改任何既有行为；本方法刻意放在
     * `zd-baopu-run` 创建点**之下**，不动裸线程对账单钉的行号。
     */
    fun stopRequestedNow(): Boolean = stopRequested

    /**
     * 当前通道的只读观测口（第一百二十七批）：子 Agent 的每一轮都用**父此刻的通道**。
     *
     * 为什么不直接从 ProviderPrefs 现读：熔断降级时引擎的 [provider] 是兜底通道，
     * 而 prefs 里选的还是原来那条坏的——现读会让子 Agent 拿一条父刚刚才绕开的通道。
     * （安全点切换与熔断都只经引擎改这个字段，所以它是「父此刻在用哪条」的唯一真相。）
     */
    fun currentProviderNow(): Provider = provider

    /**
     * 一键续跑（进程被杀后重进）：先标「中断于第 N 步」，再从历史重建上下文继续。
     * @param interruptedStepValue 该会话落库的 interrupted_step（-1 = 其实没中断）
     */
    fun resume(sessionId: Long, interruptedStepValue: Int) {
        // 507 判定③（:1781）：**恢复不该清**——一键续跑（进程被杀后重进）是续，不是解除。
        // 原来这里先抢门再清 stopRequested：叫停后重启，点一下续跑就把「仍是停的」解掉了。
        // 现在闸在抢门**之前**（被拒时不碰活跃门）；跨会话的解除语义在 [stopGateForResume]。
        if (stopGateForResume(sessionId)) return
        acquireOrNotice(sessionId) ?: return
        // 176 §2：与 send 的 STARTED 同口径——续跑也可能是「停了别的会话来续这个」
        // （507 起「停别的会话」的解除动作在 stopGateForResume 里做，这里不再清标志）。
        adoptInterjectionsFor(sessionId)
        // 续跑也要清：上一轮的截断提示不许跟着这一轮（第四十批）
        _tailTruncated.value = false
        runExecutor.execute {
            try {
                markInterrupted(sessionId, interruptedStepValue)
                runLoop(sessionId, userText = null, resumed = true)
            } catch (e: Exception) {
                log("抱朴引擎：续跑崩了 ${e.javaClass.simpleName}: ${e.message}")
                _state.value = RunState.ABORTED
                _notice.value = "引擎内部错误（已记录日志）：${e.javaClass.simpleName}"
            } finally {
                ActiveSessionGate.release("id:$sessionId")
                onEvent?.invoke(EngineEvent.Settled) // 门已释放 ⇒ UI 重算中断标记
                maybeContinueQueued(sessionId)
            }
        }
    }

    /** 抢单活跃门；抢不到 ⇒ notice 说明原因并返回 null（调用方据此放弃）。 */
    private fun acquireOrNotice(sessionId: Long): Unit? {
        if (!ActiveSessionGate.tryAcquire("id:$sessionId")) {
            log("抱朴引擎：单活跃门占用（当前=${ActiveSessionGate.current()}，要=id:$sessionId）")
            _notice.value = "已有另一个会话在跑（全局单活跃）：先等它结束或停止它"
            return null
        }
        _sessionKey.value = "id:$sessionId"
        // 157 补充：拿到活跃门的这一刻就把会话身份喂给工作区外授权账本——approveRestoredPending
        // 走的是「先 executeApproved 再 runLoop」，比 runLoop 入口更早碰管线（那时账本不能
        // 还停在上一个会话上）。与 resetRunScopedCounters 里那次是同一个赋值点、幂等。
        onSessionEnter(sessionId)
        return Unit
    }

    // ── 确认制对外动作（UI 线程调） ───────────────────────────────────────

    /**
     * 用户点批准/拒绝（派工单 §3.2 公开方法）。
     * callId 不匹配 = 陈旧点击 ⇒ 内核丢弃（J4）；匹配 ⇒ 挂起的等待苏醒。
     */
    fun resumeWithApproval(callId: String, approved: Boolean, note: String?) {
        confirmFlow.resumeWithApproval(callId, approved, note)
    }

    /**
     * 撤销授权/租约（第一千零八十一批：记录页那颗钮的唯一挂钩）。
     *
     * 只做**转发**：判定与落账全在 [com.example.zhengdao.baopu.authz.LiveGrantRevoke]，
     * 撤销链本身（`ConfirmFlow.revokeGrants`：171 的范围授权 ＋ 467 的全撤租约）一个字没动。
     * 之前这个口在引擎上是空的 ⇒ 界面拿不到撤销链 ⇒ 假按钮（1078 §五 G-8）。
     *
     * @param key 空＝全撤（连租约一起，467 的口径）；非空＝只撤这一条范围授权
     */
    fun revokeGrants(sessionId: Long, key: String? = null): Int =
        confirmFlow.revokeGrants(sessionId, key)

    /** 确认等待期间App进后台：前台计时暂停（累计到现在的段落，回前台再续）。 */
    fun noteConfirmBackground() {
        synchronized(confirmTimingLock) {
            val since = confirmResumeAt ?: return
            confirmForegroundMs += (clock.nowMillis() - since).coerceAtLeast(0L)
            confirmResumeAt = null
        }
    }

    /** 确认等待期间App回前台：前台计时继续。 */
    fun noteConfirmForeground() {
        synchronized(confirmTimingLock) {
            if (confirmResumeAt == null) confirmResumeAt = clock.nowMillis()
        }
    }

    /**
     * 重启后批准落库的 pending（T3）：进程被杀过 ⇒ 内存里没有挂起，
     * 从库里恢复参数直接执行；执行完**把这一轮继续跑完**（同 [resume]——
     * 模型要看见工具结果才接着往下说，C 段回灌保证它看得见）。
     */
    fun approveRestoredPending(sessionId: Long) {
        // 507 判定④（:1850）：**恢复不该清**——重启后批准落库的确认并继续跑完，是恢复，
        // 不是解除；叫停后重启，批一张旧卡不该把「仍是停的」顺手解掉。闸在抢门**之前**
        // （被拒时不碰活跃门）；跨会话的解除语义在 [stopGateForResume]。
        if (stopGateForResume(sessionId)) return
        acquireOrNotice(sessionId) ?: return
        // 176 §2：与 send/resume 同口径——恢复确认也可能是「停了别的会话来恢复这个」
        // （507 起「停别的会话」的解除动作在 stopGateForResume 里做，这里不再清标志）。
        adoptInterjectionsFor(sessionId)
        runExecutor.execute {
            try {
                val row = pendingStore.load(sessionId)
                if (row == null) {
                    _notice.value = "这条确认已经处理过了（没有待确认的动作）"
                    return@execute
                }
                // 1286：有执行锚就不重做（内核里也有一道，这是入口处的同一口径）。
                // 「结果未知」也按已执行处理——宁可让人看到未知，不许再跑一遍改盘。
                if (!ExecutedAnchor.shouldExecute(row)) {
                    val line = ExecutedAnchor.lineOf(ExecutedAnchor.stateOf(row))
                    log("抱朴引擎：$line，不重复执行")
                    _notice.value = line
                    return@execute
                }
                val step = awaitConfirmStepOf(sessionId)
                _state.value = RunState.ACTING
                persistStep(sessionId, step, "Acting").get()
                val result = confirmFlow.restoredExecute(sessionId, row) { name, text ->
                    writeSpill(sessionId, name, text)
                }
                when (handleToolResult(sessionId, step, result, mutableListOf())) {
                    ToolResultFlow.CONTINUE, ToolResultFlow.TERMINATE_ROUND -> Unit
                    ToolResultFlow.STOP_RUN -> return@execute
                }
                // 继续这一轮（历史已含刚落的工具结果 ⇒ 模型接着往下说）
                // 1521 R3：恢复确认已在 handleToolResult 里记过一次 attempt；开轮复位会清观察账，
                // 这里先打标，让紧随其后的 runLoop reset 保住这一条（不重发 warn）。
                conductObserver.holdAttemptsForNextReset()
                runLoop(sessionId, userText = null, resumed = true)
            } catch (e: Exception) {
                log("抱朴引擎：恢复确认执行崩了 ${e.javaClass.simpleName}: ${e.message}")
                _state.value = RunState.ABORTED
                _notice.value = "引擎内部错误（已记录日志）：${e.javaClass.simpleName}"
            } finally {
                ActiveSessionGate.release("id:$sessionId")
                onEvent?.invoke(EngineEvent.Settled)
                maybeContinueQueued(sessionId)
            }
        }
    }

    /**
     * 重启后拒绝落库的 pending：清 pending ＋ 回灌「用户拒绝」＋ 把这一轮继续
     * 跑完（与在线拒绝同口径：对话继续，模型知道这动作被拒了）。
     *
     * 第三百二十六批 ③b：**拒绝也落一行处置账**——先 `load` 再 `clear`（清完就取不到"哪张卡"了），
     * `row == null`（已经处理过）则不落。走向一个字没动：清库、回灌、续跑全在原位。
     */
    fun rejectRestoredPending(sessionId: Long, summary: String) {
        acquireOrNotice(sessionId) ?: return
        // 176 §2：与 send/resume 同口径——恢复拒绝同样可能换会话开局
        adoptInterjectionsFor(sessionId)
        runExecutor.execute {
            try {
                // ③b：必须在 clear 之前取（clear 之后 load 只能拿到 null，"哪张卡"就丢了）
                val row = pendingStore.load(sessionId)
                confirmFlow.restoredReject(row, summary)
                pendingStore.clear(sessionId)
                persistAssistantMessage(sessionId, RunRules.rejectNote(summary, null))
                runLoop(sessionId, userText = null, resumed = true)
            } catch (e: Exception) {
                log("抱朴引擎：恢复拒绝崩了 ${e.javaClass.simpleName}: ${e.message}")
                _state.value = RunState.ABORTED
                _notice.value = "引擎内部错误（已记录日志）：${e.javaClass.simpleName}"
            } finally {
                ActiveSessionGate.release("id:$sessionId")
                onEvent?.invoke(EngineEvent.Settled)
                maybeContinueQueued(sessionId)
            }
        }
    }

    /** 新建会话（返回 sessionId；UI 在首次发送时调）。write 回 Future ⇒ .get() 等结果。 */
    fun createSession(title: String, now: Long): Long = db.write { d ->
        val stmt = BaopuSql.insertSession(title, provider.model, provider.id, now)
        d.transaction {
            execSQL(stmt.sql, stmt.args)
        }
        // execSQL 拿不到 insertId ⇒ 回头查（单写者线程内无并发，安全）
        d.rawQuery(
            "SELECT id FROM session WHERE created_at = ? ORDER BY id DESC LIMIT 1",
            arrayOf(now.toString()),
        ).use { c -> if (c.moveToFirst()) c.getLong(0) else -1L }
    }.get()

    // ── 状态机主循环 ──────────────────────────────────────────────────────

    private fun runLoop(
        sessionId: Long,
        userText: String?,
        resumed: Boolean,
        queueRowId: Long = -1L,
        queueSubmittedAt: Long = 0L,
    ) {
        // 150批 A：四个 run 级计数器在入口统一复位——必须在 channelBroken 判断**之前**调，
        // 否则上一轮熔断会把这一轮直接拦死；send/resume/approveRestoredPending/
        // rejectRestoredPending/drainQueue 全收敛到这里，一处复位全盖住。
        // 第三百四十七批：军令状账的落点先接好（<工作区>/记忆/——与 决策记录/未办成单
        // 同一棵记忆树）。引擎没有 Context，工作区这一份由 spillRoot 推得；attach 只设
        // 落点不写盘。放在复位之前：channel-broken 的早退收尾也要过结项门（有状就对账），
        // 而 150 批 A 的复位必须紧贴 channelBroken 判断（RunEngineConcurrencyGateTest 钉死）。
        PlanPledgeBoard.attach(listOf(MemoryLayout.memoryDir(spillRoot())))
        // 第四百八十二批：目标账的落点（`<工作区>/产物/.goal.json`）同一处接好。
        // attach 只设落点并把盘上那份目标接回来（跨轮续跑认账），不写盘。
        GoalBoard.attach(spillRoot())
        resetRunScopedCounters(sessionId)
        if (channelBroken) {
            // 150批 G：早退也收尾——旧行为只切 ABORTED，run_log 没有 Aborted 行、
            // interrupted_step 不更新，UI 会把这一轮当成「进程被杀」。settle 只写
            // run_log/interrupted_step；Settled 事件仍由调用方 finally 发，不双记账。
            log("抱朴引擎：通道熔断，本轮直接收尾（session=$sessionId）")
            settle(sessionId, 0, RunState.ABORTED, "Aborted", err = "channel-broken")
            _notice.value = "当前通道已熔断（连续失败）：换一个 provider 再试"
            return
        }
        // 工作计划（第十七批）：update_plan 落到哪个会话，由这里喂给 PlanController
        planSessionId = sessionId
        // 第三百四十七批：本轮是不是续跑——军令状立状线「跨会话」那一脚的读数。
        crossSessionRun = resumed
        // 工具渐进披露（第五十九批 §1.4）：**同一处、同一个值**告诉注册表"这一轮是哪个会话"。
        // 为什么和 planSessionId 挤在一行下面：解锁状态按会话持久，而 capabilities 的
        // executor 拿不到 sessionId（它是工具层的 `JSONObject -> ToolOutcome`，签名不许改）⇒
        // 只能由引擎在每轮入口把身份喂进来，房型与 [planSessionId] 逐字一致（同一个 @Volatile
        // 落点、同一个 runLoop 入口）。下面步循环里每次组装 tools 数组时显式再传一次同一个
        // sessionId，读的是同一份「可见组 ∩ 用户开关」判据（[ToolRegistry.visibleSpecs]）——
        // 全仓只有那一处算 tools 数组，门禁 ProgressiveToolsTest 判据 G2 钉的就是那一处。
        registry.currentSessionId = sessionId
        // 第九百九十批：**同一处、同一个房型**喂本轮模式判定（979 #16 的接线收口——
        // `AnswerGate` 的 workMode 不再硬传 true，来源优先级：① 会话级设置 > ② 卡片声明 > ③ 默认 work）。
        // ① 读 `session.work_mode`（v26 列；'' = 没设过，不是"设成了 work"）；
        // ② 本批仓内还没有会话↔卡片的绑定（173ac 只到设计）⇒ 卡片档如实喂 null，
        //    档位与映射本体在 `CardModeRules`（领域字面照 §4.2c 表头），卡片接线批供上即可；
        // 两档都没数 ⇒ Absent(理由) 走 work——§4.2c:160「判不出按工作模式（从严）」，不许猜创作。
        RoundWorkMode.set(
            WorkModeRules.resolve(
                sessionSetting = WorkModeRules.parse(readSessionWorkMode(sessionId)),
                cardDeclaration = null,
            ),
        )
        // ── 第一百二十四批：未验证通道发图**之前**的同意闸 ──────────────────────
        // 触发＝本轮有图片附件 且 `Provider.vision=false`。位置有三条硬约束，少一条都不对：
        // 1. **在 runLoop 里、不在 send() 里**：`askUser` 是阻塞调用，而 send() 在 UI 线程上跑
        //    ⇒ 放那里就是主线程卡死（ANR）；
        // 2. **在 `VisionFiles.load` 之前**：取消＝图片一个字节都不读盘，更谈不上编码上传
        //    （派工单红线「不自动上传、不后台偷传」的落点）；
        // 3. **在 `persistUserMessage` 之前**：取消＝这条消息不落库，库里不会出现
        //    「有问题没答案」的半轮（`run_queue` 那一行仍按第一百一十七批的路径留着，
        //    重启后能看到「排队的消息」并点「继续排队」）。
        // 「切到已验证通道」走第六十四批既有机器（请求→安全点→效应），本轮入口**就是**一个
        // 安全点（第 0 步与第 1 步之间、没有任何在飞的步）；没切成就明说并收轮，
        // 绝不退化成「悄悄按原通道发」——那是派工单点名的静默丢图。
        turnVisionAuthorized = false
        stepImagesSent = 0
        if (!resumed && pendingImageRelPaths.isNotEmpty() && !provider.vision) {
            if (!askVisionConsent(pendingImageRelPaths.size)) return
        }
        // 用户明说「记住／记下来／以后都这样」⇒ 一条高置信信号（排卡时排最前）
        userText?.let { learnSignals += SkillRefine.learnMarkersIn(it) }
        // 免打扰（330 接线·判据③）：这句话认得出触发词就开授权并落账；随后把轮次入口
        // 当检查点过一遍（判据②）——她回来了，压着的卡在这里按序现身。
        userText?.let {
            noteQuietGrant(sessionId, it)
            drainQuietQueue()
            // 619：她亲口说「验卡」⇒ 弹一张自检卡。位置在补问之后：先把压着的按序放完，
            // 再出这张新卡（同一张卡也不许越过队首先冒出来）。
            noteQuietVerify(sessionId, it)
        }
        val workspacePath = spillRoot().absolutePath
        // 第一千一百六十四批：内容档每轮算一次（步循环复用同一份 ⇒ 前缀稳定）。
        // 990 的 RoundWorkMode 只读不写（R7）：会话设置 WORK 时，下面三路补充信号一律不翻档。
        // 工具名只取本会话**显式解锁**的组：默认可见的 novel 读物不算，否则「判不出」
        // 会被默认工具顶成创作档（F6 要红）。
        val unlockedToolGroups = registry.unlockedGroups(sessionId)
        val unlockedToolNames = registry.all().filter { it.group in unlockedToolGroups }.map { it.name }
        turnContentDecision = com.example.zhengdao.baopu.agent.content.ContentModeResolver.resolve(
            verdict = RoundWorkMode.get(),
            signals = com.example.zhengdao.baopu.agent.content.ContentSignals(
                toolNames = unlockedToolNames,
                text = userText,
                workspacePath = workspacePath,
            ),
        )
        val windowTokens = ContextAssembler.ContextBudgets.windowOf(provider)
        // 第一百六十五批 · 人设包：只叠在 C 段前面；没启用/读不了 ⇒ null，原 C 文本一字不差。
        val activePack = runCatching { personaPack?.invoke() }.onFailure {
            log("人设包读取失败，按抱朴默认人设继续：${it.message}")
        }.getOrNull()
        val projectRaw = personaFiles?.read(com.example.zhengdao.baopu.PersonaLayer.C_PROJECT)
        // 第四百六十四批 ③ · 按需注入：**每轮算一次**（步循环复用同一个值 ⇒ 前缀稳定），
        // 常驻＝A 内核＋B/C 前三条，其余按这句话检索，没命中只留一行索引。
        // 算在 `assemble` **之前**：assemble 与 `ContextAssembler` 一个字没改，
        // 没超预算的层原样通过，本批之前那套前缀不变式不会被 464 碰到。
        // 人设包**不参与**降级：它是这一轮用户显式选的，整包恒在（所以注入先算文件正文）。
        val turnQuery = userText.orEmpty()
        // 索引行里的路径要**真的能打开**：`read_file` 的相对路径按工作区根算，B 层却在 App 私有目录，
        // 所以这里给绝对路径（拿不到文件对象时退回裸名，由 [PersonaInjection.indexNote] 兜底）。
        val globalInjected = com.example.zhengdao.baopu.PersonaInjection.prepare(
            personaFiles?.read(com.example.zhengdao.baopu.PersonaLayer.B_GLOBAL),
            com.example.zhengdao.baopu.PersonaLayer.B_GLOBAL,
            turnQuery,
            pathHint = personaFiles?.fileOf(com.example.zhengdao.baopu.PersonaLayer.B_GLOBAL)
                ?.takeIf { it.isFile }?.absolutePath,
        )
        val projectInjected = com.example.zhengdao.baopu.PersonaInjection.prepare(
            projectRaw,
            com.example.zhengdao.baopu.PersonaLayer.C_PROJECT,
            turnQuery,
            // C 层新位置没有时读的是旧落点（199 的只读回落）⇒ 索引行也得指那一份
            pathHint = personaFiles?.fileOf(com.example.zhengdao.baopu.PersonaLayer.C_PROJECT)
                ?.takeIf { it.isFile }?.absolutePath
                ?: personaFiles?.legacyProjectFile()?.absolutePath,
        )
        val projectPersona = com.example.zhengdao.baopu.PersonaPackRules.composeProjectPersona(
            projectInjected.text,
            activePack,
        )
        val persona = PersonaRules.assemble(
            BaopuPreset.personaText(workspacePath),
            globalInjected.text,
            projectPersona,
        )
        log(com.example.zhengdao.baopu.PersonaInjection.report(listOf(globalInjected, projectInjected)))
        activePack?.let { log("人设包：本轮套用「${it.name}」") }
        // 第一百八十一批 #2：召回预算按本通道模型窗口取（recallBudgetOf 判据；大窗口仍封顶 2k）。
        val recalled = memoryStore
            ?.let { MemoryRules.trimToBudget(it.loadAll(), ContextAssembler.recallBudgetFor(windowTokens)) }
            ?.picked ?: emptyList()
        recalledCache = recalled
        // 第四百三十八批：本轮时刻随召回一起定（记忆「待复核→仅供参考」的判定基准；
        // 与 recalledCache 同一转级口径——循环内不变，前缀稳定）。
        turnNowMillis = clock.nowMillis()
        // 978 #9：环境基线进 prompt（≤N 字，阈值来自 kernel）。每轮算好一次喂给组装器；
        // 开关关 / 时钟缺 ⇒ EnvBaseline.render 返回 null ⇒ facts 不带这一行（逐字节不变）。
        val envLine = EnvBaseline.render(
            EnvBaselineInput(
                nowMillis = turnNowMillis,
                workspacePath = workspacePath,
                model = provider.model,
                providerId = provider.id,
            ),
            enabled = envBaselineEnabled(),
        )
        val facts = HardFacts(
            workspacePath = workspacePath,
            model = provider.model,
            envBaseline = envLine.orEmpty(),
        )
        // 第二百五十九批 #7（A-P2-17）＋第四百九十四批：扫描结论按四类分列。
        // 259 只报「N 个文件解析失败」，把「合法 markdown 但没有 front-matter」也并进「坏」
        // ⇒ `项目记忆.md` 天天被报「解析失败」，用户以为记忆坏了。494 起合法 .md 永不进坏，
        // 至多标「未结构化」；三类真坏各带名字与原因，原样保留、不删不改、不弹卡。
        // 为什么多扫一遍：上面 `trimToBudget(it.loadAll(), …)` 是 MemoryQualityGateTest
        // 钉住的口径，不许改成走新 API；记忆目录只有几个到几十个 .md，换「失败可见」值。
        memoryStore?.loadAllWithBroken()?.let { read ->
            if (read.sheet.hasFindings()) {
                log("记忆读侧：" + read.sheet.line())
                read.sheet.detailLines().forEach { log("记忆读侧明细：$it") }
                log("记忆读侧：这些文件原样保留，一个字节没动；要收编请补 front-matter／改回 UTF-8／缩小体积")
            }
        }
        // tools 数组**不在这里算**——它在下面步循环里、每次请求前算一次（第五十九批 §1.3）。
        // 为什么必须进循环：`capabilities` 解锁只改「模型能看见哪些组」，而解锁本身是一次
        // 工具调用——如果数组在循环外算死，模型这一整段（用户的一个回合）都拿不到刚解锁的
        // 工具，"按需解锁"就变成"解锁了但要等下一条用户消息才管用"，§7 那条
        // 「一轮里同时看到写 html 与玄览预览两张卡」也永远验不过。
        // 一个回合内数组通常只变 0–2 次（不解锁就一次都不变 ⇒ 前缀缓存不受扰动）。

        // 历史（续跑 = 重建上下文：人设 + 硬事实 + 最近 N 轮原文；C 段起含工具结果回灌）
        var history = loadHistory(sessionId).toMutableList()
        var stepCount = if (resumed) stepOf(sessionId) else 0

        // 第二十四批 C 段：本轮图片在**引擎线程**上读好一次，全程复用。
        // 续跑不带图（上一轮的图已经跟着那一轮发出去了，重发等于给模型看第二遍）。
        turnNotes = emptyList()
        // 这一轮自己的图片相对路径：既用来读图，也随 MessagePersisted 回给控制器补 part。
        val turnImagePaths = if (resumed) {
            emptyList()
        } else {
            pendingImageRelPaths.also { pendingImageRelPaths = emptyList() }
        }
        turnImages = if (resumed) {
            emptyList()
        } else {
            if (turnImagePaths.isEmpty()) {
                emptyList()
            } else {
                val loaded = runCatching {
                    VisionFiles.load(spillRoot(), turnImagePaths, shrink = shrinkImage)
                }
                    .onFailure { log("抱朴引擎：读图失败（本轮按纯文本走）${it.javaClass.simpleName}") }
                    .getOrNull()
                if (loaded == null) {
                    // 连 load 都炸了：那就**明说**这一轮没图，不留一句「用户附了 1 张图片」误导模型
                    turnNotes = listOf("（图片没读出来：本轮按纯文本处理，请让用户用文字说一遍图里内容）")
                    emptyList()
                } else {
                    if (loaded.shrunk.isNotEmpty()) {
                        log("抱朴引擎：${loaded.shrunk.size} 张图超限已缩图后发送")
                    }        // 逐张跳过的原因必须跟着本轮输入走——静默丢图正是 2026-10-18 的病
                    val note = loaded.note()
                    if (note.isNotEmpty()) {
                        log("抱朴引擎：${loaded.skipped.size} 张图没能发出去（原因已写进本轮输入）")
                        turnNotes = listOf(note)
                    }
                    loaded.payloads
                }
            }
        }
        // 第一百七十七批：turnImages 此刻只含用户贴的图（浏览器截图是后面逐步追加的）
        // ⇒ 记下张数，之后替换浏览器帧时用它当分界线。
        userImageCount = turnImages.size
        // 第一百二十八批：知识库自动注入——索引存在时，用**本轮用户输入**检索一次，
        // TopK 按 2k 预算裁成 note 拼进 turnNotes（房型同图片说明：每轮算一次、
        // 工具循环里每步都看得到）。索引缺失/损坏 ⇒ 静默跳过，不阻塞对话；
        // 续跑不重复注入（原轮已注过，同 turnImages 口径）；无命中 ⇒ 不注
        // （"没找到"的明说属于显式检索 kb_search）。
        if (userText != null && !resumed) {
            val kbNote = runCatching { kbRecall?.invoke(userText) }.getOrNull()
            if (!kbNote.isNullOrBlank()) {
                turnNotes = turnNotes + kbNote
                log("抱朴引擎：知识库自动注入已拼入本轮输入（${kbNote.length} 字符）")
            }
        }
        // 649 批一：资料包挂载位（每轮重算）。关着 ⇒ 闭包第一行就返回 false，**不读包**；
        // 没命中 ⇒ 也 false。写回注册表后，tools 数组那一处（[ToolRegistry.visibleSpecs]）
        // 自然就看不见这一组——不在这里做任何 filter（§2 门禁只认那一处）。
        val packWant = if (userText.isNullOrBlank()) {
            false
        } else {
            runCatching { packMount?.invoke(userText) ?: false }.getOrDefault(false)
        }
        if (registry.isPackMountOn() != packWant) {
            log("抱朴引擎：内容创作资料包挂载位 = $packWant")
        }
        registry.setPackMount(packWant)
        // 157：日记检索查询——用本轮用户输入提一次（房型同上面的知识库自动注入：
        // 每轮算一次、全程同一份；纯函数提取，引擎不读时钟）。续跑不重复提
        // （原轮已注过，同 kbRecall 口径）⇒ else 分支显式置 null，不留上一轮残值。
        turnDiaryQuery = if (userText != null && !resumed) {
            com.example.zhengdao.baopu.DiaryRecall.queryFromInput(userText)
        } else {
            null
        }
        // 第四百零五批：模型上下文读经验（400 的留白半）——轮开跑读一次判决经验账，把最近
        // 同类经验折成一行「上次同类：<做法> ⇒ <结果>」。无经验／样本<5／读账失败 ⇒ null
        // ⇒ prompt 与接线前逐字一致（铁律①「无经验一个字不加」）；续跑不带（原轮已注过，
        // 同上面两项口径）；账只读不写（铁律②）。每轮算一次、全程同一份（前缀判据）。
        turnLearnNote = com.example.zhengdao.baopu.LearnContextNote.roundNote(resumed)
        // 第七百三十八批：校准注入（纯上下文，轮开跑算一次、每步同一份）。未装配/未命中 ⇒ 空表。
        turnCalibrationNotes = com.example.zhengdao.baopu.calibration.CalibrationWiring.notes(userText)
        // 1164：738 的注入行按内容档裁剪——创作档只在用户明说时给，工具档只认 tools 里的 schema。
        turnContentNotes = com.example.zhengdao.baopu.agent.content.ContentPresentation.injection(
            mode = turnContentDecision.mode,
            notes = turnCalibrationNotes,
            onDemand = com.example.zhengdao.baopu.agent.content.ContentModeResolver.wantsInjection(userText),
        )
        if (userText != null) {
            // 150批 F：能走到这里 ⇒ 这条已在 drain 的同锁闸上过了检查（取出那一刻 stop 还没立）。
            // 停止哪怕在闸后这一瞬到达：用户消息照落库（run_queue 行与消息同一事务——stop 的
            // clearQueue 已删也不碍事，DELETE 幂等），随即由下面的步循环头看到 stopRequested
            // ⇒ 收尾 Aborted——消息可续跑，不凭空消失。117批在这里设的「不落用户消息」第二
            // 丢弃闸正是审计 F 的病灶（丢条且不计入「清掉 N 条」），随同锁闸一并撤销。
            // 新一轮 ⇒ 新计划：不继承上一轮的勾选状态（新任务不该因同名条目被钉 done）
            planController.newRound()
            // 755：计划指针从这一刻起算"本轮已立"——之后的失败才认内存计划做步号归因。
            stepRefArmed = true
            val persistedMsgId = persistUserMessage(
                sessionId, userText, turnImagePaths, queueRowId, queueSubmittedAt,
            )
            if (persistedMsgId <= 0L) {
                // 消息没落库就不许跑：跑了等于「库里有答案、没有问题」，续跑也会错位。
                _notice.value = "用户消息没落库（已记日志）：这一轮没有跑"
                settle(sessionId, stepCount, RunState.ABORTED, "Aborted", err = "user-persist-failed")
                return
            }
            // 574：本轮出处进来源信箱——`ledger_add` / `todo_add` 不传来源号时，
            // 工具层用这个 id 自动补（定时/后台轮没有这句话 ⇒ 信箱空 ⇒ 落 null）。
            TurnSourceWiring.installTurn(persistedMsgId)
            history += HistoryMessage("local-user-${System.nanoTime()}", HistoryMessage.ROLE_USER, userText)
        }
        // 第四十八批 P0-3：这里**不许**再声明同名局部 `var compressionSummary`——
        // 局部会遮蔽字段：`restoreCompression()` 写的是字段，`runLoop` 读写的是局部 ⇒
        // 进程重启后摘要看不见、同进程第二轮又从 null 起，而 `compressedIds` 还在 ⇒
        // 组装时跳过被压消息却没有摘要替身，模型**永久丢掉那段上下文**。
        // 摘要的唯一存储是字段 `compressionSummary`；写入口只有两处：
        // `restoreCompression()`（重启回种）与 `runCompression()` 的返回值（压缩当场生成）。
        // 形状门禁：CompressionSummaryShadowGateTest（runLoop 内不得再出现同名局部 var）。

        // 收尾闸按「一次 run」重置：续跑是新 run，只验它自己写的东西
        verifyTouched.clear()
        // 682：工具行读数同口径按 run 清（上一轮的只读步不许让这一轮判成"只读任务"）。
        roundReadRows = 0
        roundWriteRows = 0
        roundToolLines.clear()
        // 404 判据③：任务契约同口径按 run 挂账——先清（续跑/闲聊轮不背上一张），起单才挂。
        activeRunOrder = null
        roundToolText.setLength(0)
        verifyRepairs = 0
        // 军令状收口（347）的三个 run 级读数同口径重置（每项的轮数在板子上，跨 run 有效）
        pledgeRepairs = 0
        lastPledgeFeedback = null
        pledgeCloseoutNotice = null
        // P1-2 / P1-3 的两个跨轮计数同样按 run 重置（续跑是新 run，不继承上一段的运气）
        badArgsRetries = 0
        reuseStep = false
        // 第三十八批 B 段：产物视图跟着 verifyTouched 一起清（上个 run 的文件名
        // 不许在这一轮的产物行里赖着不走）。
        clearRoundArtifactView()
        // 第八十七批 R1：**新 run ⇒ 新轨迹**。runId ＝ `r<sessionId>@<开跑时刻>`，
        // 回放时一眼看出是哪个会话、什么时候起的（续跑也是新 run，与 run_log 同口径）。
        // 265 R1：runId 与起点一并留下来——收工后那一次反思要按 `[起点, 收工]` 认领本轮证据。
        roundStartedAtMs = clock.nowMillis()
        roundRunId = trace.newRun(sessionId, roundStartedAtMs)
        // 第三百八十六批：本轮出处进接线信箱（工具/确认两条判定线落账时取；每轮覆盖）。
        DeviationWiring.installRun(roundRunId)

        // ── 第三百七十八批①：起单建契约（TaskContract 的生产接线点）─────────────
        // 闲聊不立单：TaskModeBoundary 判闲聊 ⇒ 没有契约、收工也没有验收读数（闲聊不打扰）。
        // 判任务态才立单；目标＝用户原话、范围＝产物目录、预算＝常单档（真值见 RunContractWiring）。
        // 建完立刻"前置读"一次：目标/范围/预算拼进本轮上下文（模型真读得到），痕迹进运行日志。
        turnUserText = if (!resumed) userText?.trim().takeUnless { it.isNullOrEmpty() } else null
        // 第四百八十二批②：用户说「目标模式」⇒ 本轮第一件事是立目标。
        // 只加一句**提示**，不动 347 的立状线（长任务照 347 问开工卡，目标在同一份话里带上）；
        // 短任务说这三个字也照样提示——模型会如实说清「得先立状」。
        if (turnUserText?.contains(GoalRules.GOAL_MODE_WORD) == true) {
            turnNotes = turnNotes + GoalRules.GOAL_MODE_NOTE
            log("抱朴目标：用户开了目标模式（本轮要求先立 goal）")
        }
        val runOrder = turnUserText
            ?.takeIf { TaskModeBoundary.classify(it) == TaskMode.TASK }
            ?.let { RunContractWiring.startRun(roundRunId, it) }
        runOrder?.let { order ->
            // 404 判据③：起单即挂账（跑的期间随时 currentTaskContract 可查），
            // 不再只是一张"收尾验收才被消费"的纸。
            activeRunOrder = order
            // 457：起单行——运行日志＋run_log 表两路全落（见 [contractLine]）。
            contractLine(sessionId, stepCount, order.startLine())
            // 457：前置读行。378 报告 §3 本来写的就是"运行日志三行"，实现却只把它
            // 拼进了 prompt——真机上这一行因此在三个出口都看不见（456 A11 的空 grep
            // 有它一份）。prompt 照旧拼（模型真读），缺的两路在这里补齐。
            val precheck = order.precheckLine()
            turnNotes = turnNotes + precheck
            contractLine(sessionId, stepCount, precheck)
        }

        // 工作计划（第十七批）：续跑＝同一轮的继续 ⇒ 计划态从库回种。进程被杀过
        // 内存是空的；不回种的话模型重发计划时 sticky done 失效，done 会被打回
        // doing（用户看到「打完的勾又亮了」）。
        if (resumed) {
            planController.seedFromStore(sessionId)
            // 755：续跑回种完成 ⇒ 计划指针已立（与新轮 newRound 后同一口径）。
            stepRefArmed = true
            // 第三百一十二批 §4.5：跨会话续跑——账上的军令状接回来（同版不写第二行），
            // settle 行里记的轮数一并恢复（重签不清零幸存项——那是「对项」的记录）。
            seedPledge(sessionId)
        }

        while (!stopRequested) {
            // 189 §1.4.2：插话在「下一步开始前」这个安全点注入——FIFO 取空、按序进历史
            // （落库＋模型下一步可见），**不碰停止标志**（插话 ≠ 打断）。当前工具调用返回后
            // 走到循环头即此点；界面上输入框保持可用是 176 的 UI 半。
            drainInterjections(sessionId, history)
            // ── Thinking 前：预算检查（第十五批口径：token 超触发线 **或** 可压旧
            //    消息 ≥ 60 条，任一满足 ⇒ 先 Compressing；都不满足 ⇒ 一定不压）──
            // 条数复用选区函数算（pendingOldMessageCount），并扣除已压进摘要的
            // 消息——否则压完条数线仍满足，每轮重压（C 段明令禁止的抖动）。
            val oldMessageCount = ContextAssembler.pendingOldMessageCount(history, compressedIds)
            val probe = assemble(
                persona, facts, history, "", windowTokens,
                compressionSummary, compressedIds, compressedIds,
                oldMessageCount = oldMessageCount,
            )
            if (ScaffoldSwitches.shouldRunCompression(
                    compressionPromptEnabled(),
                    probe.needsCompressing,
                )
            ) {
                _state.value = RunState.COMPRESSING
                persistStep(sessionId, stepCount, "Compressing")
                // 双读数落一行：估算/触发线 ＋ 可压条数/条数线，T1 一眼看出是哪条触发
                // 触发线从 ContextBudgets.thresholdOf 取（第一百四十九批 组2）：判定与读数
                // 同一个出处，不许在这里再按 windowTokens 手写一遍乘积。
                log(
                    "抱朴引擎：压缩触发（估算 ${probe.estimatedTokens} tokens / 触发线 " +
                        "${ContextAssembler.ContextBudgets.thresholdOf(provider).toInt()}；" +
                        "可压旧消息 $oldMessageCount 条 / 线 ${RunRules.COMPRESS_OLD_MESSAGE_MIN}）" +
                        "进 Compressing",
                )
                // 977 #10：R3 预算读数（只读度量；降级执行仍默认关）。让 usage/plan/note
                // 接进真实预算决策点——不再是零消费的死代码；不截断、不拒绝、不改判定。
                log(
                    "抱朴引擎：R3预算（" +
                        TokenBudget.degradationNote(BudgetTable.forProvider(provider), probe.estimatedTokens) +
                        "）",
                )
                compressionSummary = runCompression(sessionId, stepCount, history, provider, compressionSummary)
                    ?: compressionSummary
            }

            // ── 一步 = 一次模型轮次 ──
            // 安全点 1（第六十四批）：两步之间（stepCount 增长前）。用户点了
            // 「换通道」也只在这里生效 ⇒ 不打断当前步、不烧预算。
            drainChannelSwitch(SafePoint.StepBoundary)
            // 189 §1.1：这一步是不是「重跑同一步」（换通道/退避重试）——重复调用计数
            // 要跳过它（P1-3 口径：重跑不算新的一次）。capture 必须在下一行消费旗标**之前**。
            val rerunSameStep = reuseStep
            // P1-3：换通道后是**重跑同一步**（换了通道，模型的活没变）⇒ 不重复计预算。
            // 只在这一处跳计数：其他 continue（收尾闸重跑、坏参数重试）都是新的一步，照计。
            if (reuseStep) reuseStep = false else stepCount++
            // 189 §1.2：段边界只是记账点（只写一行复盘日志；可选的非阻塞提示整轮最多
            // 一次）——**不许**在这里等人点（§1.4.3），用户没点也继续跑。
            maybeSegmentCheckpoint(sessionId, stepCount, userText, history)
            // 978 #3：token 口径熔断（先读数后阈值）。runTokens 是本 run 已花的真读数；
            // 从未拿到 usage（runTokens 仍 0）时走 Absent（H5：不按 0 放行），交 TokenCircuit 判。
            // 达线 ⇒ 如实停手（不记 DONE）；缺读数 ⇒ 只提示不误判；开关关 ⇒ 旧行为。
            val tokenReading = if (runTokens > 0L) {
                TokenReading.Present(runTokens)
            } else {
                TokenReading.Absent("本 run 还没拿到任何 token usage（runTokens 仍为 0）")
            }
            when (val tv = TokenCircuit.check(tokenReading, tokenCircuitEnabled())) {
                is CircuitVerdict.Tripped -> {
                    log("抱朴引擎：${TokenCircuit.notice(tv)}")
                    TokenCircuit.notice(tv)?.let { _notice.value = it }
                    trace.settleStep(stepCount, TraceStatus.FAILED, FailureKind.TOOL_ERROR)
                    settle(sessionId, stepCount, RunState.ABORTED, "TokenCircuit")
                    return
                }
                is CircuitVerdict.Absent ->
                    log("抱朴引擎：token 熔断读数缺失——${tv.reason}（未判是否超限）")
                else -> Unit
            }
            _step.intValue = stepCount
            _state.value = RunState.THINKING
            persistStep(sessionId, stepCount, "Thinking")
            // 第三十八批 A 段：记开步时刻 ⇒ usage 到手时能说「这步花了多久」。
            // 口径写进界面文案（耗时 = 本步开步到模型读数到手），别当成整步含工具的墙钟时间。
            stepStartedAtMs = clock.nowMillis()
            // 第八十七批 R1：轨迹的开步时刻——与 usage 的 elapsedMs 同一个起点
            // （两处读数因此永远同源，不会出现「界面 3.2s、轨迹 2.1s」）。
            trace.beginStep(stepCount, stepStartedAtMs)

            // 第六百三十单：MCP 全局预算装配（每步一次；挤出说明进本轮上下文）。
            // 放在 prompt 组装前：notice 要进 extraNotes 与本轮请求同发；装载名单写进
            // 注册表后，下面 tools 数组的那条唯一链自动按名单出——这里不做任何 filter。
            val mcpAssembly = mcpAssembler?.assembleForStep(sessionId, turnUserText)
            if (mcpAssembly?.notice != null) {
                log("抱朴引擎：${mcpAssembly.notice}")
            }
            // 第六百四十七批（L3 轮）建议注入：把 L1/L2 的组选择作为**一句话提示**放进本轮上下文
            // （≤60 字、无 schema、不说"你必须这么做"；超长 fail-closed 不注入）。只在首步消费：
            // 续跑轮／后台轮不消费（漏斗只判用户亲口说的话）；最多等 2s 让 L2 那一枪落账，
            // 等不到就放弃——建议是加分项不是拦路项。判据②：建议只进 extraNotes，
            // **不进下面 tools 装配段**（唯一链不动；FunnelL3GateTest G2 钉那一段零漏斗字样）。
            val funnelSuggestion = if (stepCount == 1 && !resumed && userText != null) {
                com.example.zhengdao.baopu.funnel.FunnelSuggest.consumeForTurn(sessionId.toString()) { stopRequested }
            } else {
                null
            }
            val funnelExtraNotes = turnNotes + listOfNotNull(mcpAssembly?.notice, funnelSuggestion?.line)
            val prompt = assemble(
                persona, facts, history, "", windowTokens,
                compressionSummary, compressedIds, compressedIds,
                extraNotes = funnelExtraNotes,
            )
            // 第一百二十四批：记下**这一步真的带上 wire 的图数**（失败那句要报得出几张；
            // 1213 行那次探针不算——它只为判断要不要压缩，不进请求体）。
            stepImagesSent = prompt.images.size
            // 唯一出口产出的渲染：前缀（人设+硬事实+记忆）作 system，其余作 user
            // （0b 的 renderHistory 已把角色写进文本 ⇒ 拆两半不改变模型看到的内容）
            val rendered = prompt.render()
            val prefix = prompt.prefixText()
            val rest = rendered.removePrefix(prefix).removePrefix(AssembledPrompt.SEP)
            // 214 §6：编排指引只追加在**编排开**的那一路；关掉时 systemText 就是 prefix
            // 本身（逐字节一致），下面 buildList 的条件与 native 完全相同。
            val orchestrated = orchestrationEnabled()
            val systemText = if (orchestrated) BatchRules.systemPrefix(prefix) else prefix
            // 第二百五十八批：调解器的**稳定契约**——一句话、恒定不变（所以不破前缀缓存），
            // 说明"末尾那一行《调解指令》是系统给的基调，不是用户刚说的话，也不要复述"。
            // **恒常追加**（不是"有话才加"）：随状态出现/消失才会让 system 逐轮变，等于自毁缓存。
            // 单独一个变量是为了不动 214 那条源码门禁钉的 `val systemText = ...` 一行（编排关时
            // 仍走 native 表达式，这里只在其后追加常量文本）。
            val systemFinal = if (prefix.isBlank()) {
                systemText
            } else {
                // 第四百三十六批 A ③：判据与坑账的**运行时包摘要**接在 258 那句契约之后
                // （尾巴追加 ⇒ 前面字节不动）。恒常追加、同版本字节相同——
                // 见 CriteriaPitPack 的裁定三条（摘要／哈希去重／不混 438 的记忆分层）。
                // 与上面两段同一条边界：`prefix` 为空时整段跳过（214 钉的"逐字节一致"照旧成立）。
                systemText + "\n\n" + com.example.zhengdao.baopu.MediatorWiring.PROMPT_CONTRACT +
                    // 1164：判据集按内容档裁剪。WORK 原样用 436 运行时包；CREATE 只留四条硬红线；
                    // TOOL 只留格式与引用。三档首行都有 [模式] 行（缺行＝没判）。
                    com.example.zhengdao.baopu.agent.content.ContentPresentation.systemTail(
                        turnContentDecision,
                        com.example.zhengdao.baopu.CriteriaPitPack.systemSuffix(),
                    ) +
                    // 第五百五十批：相处模式段排在**最末**（`companionSuffix()` 自带 "\n\n" 前导）。
                    // 恒常追加、两档各一种固定字节 ⇒ 只有"切换那一次"打掉前缀缓存（用户 2026-11-11
                    // 裁定：省略＝没信号，模型分不清"这次没判"与"判成工作"，学习档会残留到下一轮）。
                    com.example.zhengdao.baopu.MediatorWiring.companionSuffix()
            }
            // 第四百五十九批：把**这一步真正要发出去的** system 段只读抄一份（debug 默认开）。
            // 位置刻意放在拼装完成之后、发请求之前：抄到的就是这一次请求的原文；
            // 它不参与任何判断——promptTap 默认 null 时这一行什么都不做。
            promptTap?.invoke(systemFinal, provider)
            // 第一千三百批：把**这一步真正要发出去的** user 段（本轮用户消息，738 注入行挂在它末尾）
            // 只读抄一份。位置与 system 抓取点相邻、都在发请求之前；userTap 默认 null 时什么都不做。
            // 递的是 [rest] 原文（messages 那条 user 的 content 就是 `rest.ifBlank { "（继续）" }`），
            // 不改拼装、不改请求体——导出器拿到的和模型看到的是同一段。
            userTap?.invoke(rest.ifBlank { "（继续）" }, provider)
            val messages = buildList {
                if (systemFinal.isNotBlank()) add(LlmMessage(LlmMessage.ROLE_SYSTEM, systemFinal))
                // 图片必须挂在这一条 user 上（第二十四批 A 段的本意）。
                // 2026-10-18 真机事故：这里从前只传文本，`prompt.images` 算出来就没人用 ⇒
                // 图一路缩好、选好、日志也写了「已发送」，请求体里却一个 image 块都没有，
                // 模型于是老实回「我看不到」。这是整条视觉链上唯一没接上的一根线。
                add(
                    LlmMessage(
                        role = LlmMessage.ROLE_USER,
                        content = rest.ifBlank { "（继续）" },
                        images = prompt.images,
                    ),
                )
            }

            // ── tools 数组：全仓**唯一**一处组装（第五十九批 §2 源码门禁 G2 的钉点）──
            // 判据只有一条链：`registry.toolsJsonXxx(sessionId)` 内部走
            // [ToolRegistry.visibleSpecs] = 可见组 ∩ 用户两种开关。这里不许出现任何 filter。
            // 放在步循环内 = 模型刚用 capabilities 解锁的组，**同一个回合的下一次请求**就看得见。
            val tools = when (provider.protocol) {
                com.example.zhengdao.baopu.LlmProtocol.OPENAI_COMPAT -> registry.toolsJsonOpenAi(sessionId)
                com.example.zhengdao.baopu.LlmProtocol.ANTHROPIC -> registry.toolsJsonAnthropic(sessionId)
                // Gemini 原生吃 OpenAI 形状的 function 包装；GeminiWire 里再转
                // functionDeclarations（工具表只有一套，不在注册表层复制第二份）。
                com.example.zhengdao.baopu.LlmProtocol.GEMINI_NATIVE -> registry.toolsJsonOpenAi(sessionId)
            }

            // 第一百八十八批 §1.7：工具声明快照——每次发请求前**一行**（走 RunLog，
            // 不进用户可见区）。只记哈希与名单摘要，不记参数值。抱朴再说「工具无法
            // 调用」时，这一行答四问：① tools.count=0 ⇒ 压根没发出去；
            // ② schema.digest 与预期不符 ⇒ 形状被转换逻辑改了；③ filtered 非 none
            // ⇒ 被能力/工具组过滤；④ budget 非 0 ⇒ 被上下文预算裁掉。
            log(
                ToolDeclSnapshot.of(
                    provider,
                    tools,
                    filtered = registry.filteredLine(sessionId),
                    // 第六百三十单：188 批立好的 budget 列从此有了真读数——被全局工具
                    // 预算挤出的外部工具数（未接线时恒 0，与原口径一致）。
                    budgetCut = mcpAssembly?.evictedCount ?: 0,
                ),
            )
            // 第六百四十七批（L3 轮）读数：每轮一行、五字段齐（与 L1/L2 同一张 RunLog 表，判据④）。
            // 实际装载工具数＝本步 tools 数组长度（唯一链的产出，不另算一遍）；注入段数＝本轮
            // extraNotes 实参条数；耗时ms＝本步开步到现在（与 usage 的 elapsed 同一口径）。
            if (stepCount == 1 && !resumed && userText != null) {
                RunLog.log(
                    com.example.zhengdao.baopu.funnel.FunnelSuggest.readingLineOf(
                        sessionId.toString(),
                        funnelSuggestion,
                        tools.length(),
                        funnelExtraNotes.size,
                        clock.nowMillis() - stepStartedAtMs,
                    ),
                )
            }

            // ── 流式一轮（内存累积，流结束一次性落库——判据 7）──
            when (val outcome = streamRound(sessionId, messages, tools)) {
                is RoundOutcome.Text -> {
                    // P1-1（第五十四批）：流式回答期间用户点了停止 ⇒ 状态与日志不许撒谎。
                    // 旧行为：这个分支一路走到 settle(DONE)——回答照出、run_log 记「正常完成」，
                    // 用户明明按了停止（`stopRequested` 只在循环头与工具批查，文本流是盲区）。
                    if (stopRequested) {
                        // token 真花了，账照记；但**不记 DONE**、不出学习卡、不提示计划未勾
                        persistUsage(sessionId, stepCount, outcome.usage)
                        // 第八十七批 R1：这一步是「被用户停掉」的，轨迹如实记 CANCELLED
                        // （记 OK 会让回放的人以为模型这一轮正常结束了）
                        trace.settleStep(stepCount, TraceStatus.CANCELLED, FailureKind.CANCELLED)
                        // 已收到的正文留下（用户不丢已经打出来的字），但不走收尾闸/学习卡
                        persistAssistantMessage(sessionId, outcome.text)
                        history += HistoryMessage(
                            "local-a-${System.nanoTime()}",
                            HistoryMessage.ROLE_ASSISTANT,
                            outcome.text,
                        )
                        _notice.value = "已停止（这轮的回答到这儿为止）"
                        log("抱朴引擎：流式期间用户点停止 ⇒ ABORTED（不记 DONE；已保留已收到的正文）")
                        settle(sessionId, stepCount, RunState.ABORTED, "Aborted")
                        return
                    }
                    // usage 接线（J13）：此刻该 step 的最新一行还是 Thinking 行
                    //（settle 的 Done 行还没落）⇒ 更到的就是它
                    persistUsage(sessionId, stepCount, outcome.usage)
                    // 第八十七批 R1：这一步的轨迹（模型正常答完；耗时/读数/状态一行收口）
                    trace.settleStep(stepCount, TraceStatus.OK)
                    // P1-2：正常回来一轮 ⇒ 坏参数计数归零（只算**连续**坏）
                    badArgsRetries = 0
                    // ── 收尾闸：模型说完了，机器先核对这一轮写过的产物 ──
                    // 过了 ⇒ 正常收尾；没过 ⇒ 给一次「按清单修」的机会，再不过就如实说没通过。
                    val findings = if (verifyTouched.isEmpty()) {
                        emptyList()
                    } else {
                        // 384-A：值级对账（340）挂收尾闸之后——FAIL 并进 findings，走既有「按清单修一次」
                        ArtifactVerifier.check(spillRoot(), verifyTouched) +
                            ValueGateWiring.findingsOf(outcome.text, spillRoot(), verifyTouched)
                    }
                    if (findings.isNotEmpty() && verifyRepairs < RunRules.MAX_VERIFY_REPAIRS) {
                        verifyRepairs++
                        persistAssistantMessage(sessionId, outcome.text)
                        history += HistoryMessage(
                            "local-a-${System.nanoTime()}",
                            HistoryMessage.ROLE_ASSISTANT,
                            outcome.text,
                        )
                        val report = ArtifactVerifier.render(findings)
                        _notice.value = RunLoopRules.verifyRepairNotice(findings.size)
                        history += HistoryMessage(
                            "local-verify-${System.nanoTime()}",
                            HistoryMessage.ROLE_ASSISTANT,
                            DataFence.wrap("verify_output", clock.nowMillis(), report),
                        )
                        continue
                    }
                    if (findings.isNotEmpty()) {
                        // notice 的最终值在下方统一裁决（RunLoopRules.textSettleNotice）——
                        // 先落的日志保持原样：未过项摘要只进 run_log，文案以裁决结果为准
                        log("抱朴引擎：收尾闸未通过（已修过 ${verifyRepairs} 次），${findingBrief(findings)}")
                    }
                    // ── 第三百四十七批③：军令状收口（结项门禁）——有状才对账，漏项不装完成 ──
                    // settle 一轮只结一次（板子幂等，重复调取回同一份不重写账）；未收口且有
                    // 未升级的缺口 ⇒ 照收尾闸的修复环回灌一次、续一轮（补做，或如实申报
                    // abandoned 带原因）；缺口全升级／回灌到线／文案没动 ⇒ 如实收官——
                    // 任务记未完成（缺口与弃单在 settle 里已进未办成单），不许静默。
                    val pledgeVerdict = PlanPledgeBoard.settle(planController.doneTexts(), clock.nowMillis())
                    if (pledgeVerdict != null && !pledgeVerdict.complete) {
                        val feed = PlanPledgeRules.gapFeedback(pledgeVerdict)
                        if (feed != null && feed != lastPledgeFeedback && pledgeRepairs < PlanPledgeRules.ESCALATE_FAILURES) {
                            pledgeRepairs++
                            lastPledgeFeedback = feed
                            log(
                                "抱朴军令状：收口未过（${pledgeVerdict.ended.size}/${pledgeVerdict.total} 有结局）" +
                                    "⇒ 回灌缺口，续一轮",
                            )
                            persistAssistantMessage(sessionId, outcome.text)
                            history += HistoryMessage(
                                "local-a-${System.nanoTime()}",
                                HistoryMessage.ROLE_ASSISTANT,
                                outcome.text,
                            )
                            history += HistoryMessage(
                                "local-pledge-${System.nanoTime()}",
                                HistoryMessage.ROLE_ASSISTANT,
                                feed,
                            )
                            continue
                        }
                        log(
                            "抱朴军令状：收口未过、不再回灌 ⇒ 任务记未完成" +
                                "（${pledgeVerdict.ended.size}/${pledgeVerdict.total} 有结局，缺口 ${pledgeVerdict.gaps.size}）",
                        )
                        pledgeCloseoutNotice = "【军令状收口】任务记未完成：" +
                            "${pledgeVerdict.ended.size}/${pledgeVerdict.total} 项有结局，" +
                            "缺口 ${pledgeVerdict.gaps.size} 项（已进未办成单）。"
                    } else if (pledgeVerdict != null) {
                        pledgeCloseoutNotice =
                            "【军令状收口】完成：${pledgeVerdict.ended.size}/${pledgeVerdict.total} 项全部有结局。"
                    }
                    // ── 第四百八十二批④：目标收尾（右相按判据判三态）─────────────────
                    // 判据是开工时立的那些：文件类由机器真去查（工作区里在不在），
                    // 三态直接复用 332 的 Contracts.Status —— 不写第二套 PASS/FAIL。
                    // PASS 才「已达成」，判不了就停在「待验收」；只出 notice 与账行，
                    // 不进上面的修复回路（报数不拦人，与 227 §0.5 同一条纪律）。
                    val goalNotice = GoalBoard.settle(
                        pledgeVerdict?.ended?.size ?: 0,
                        pledgeVerdict?.total ?: 0,
                        { rel -> File(spillRoot(), rel).exists() },
                        clock.nowMillis(),
                    )?.notice
                    // 227 §0.5：产物闸之外，再对**回答本身**跑三条程序判据（纯问答轮也验收）。
                    // 只报可疑、只进 notice 与日志——**不进上面的修复回路**（不阻断、不判卷）。
                    // 990：workMode 从轮入口的判定来（会话级设置 > 卡片声明 > 默认 work）——
                    // 创作模式一条都不报，工作模式照旧三条全判；判不出走 work（§4.2c:160 从严）。
                    val modeVerdict = RoundWorkMode.get()
                    val answerFindings = AnswerGate.check(
                        answer = outcome.text,
                        ground = roundToolText.toString(),
                        workMode = modeVerdict.workMode,
                    )
                    if (answerFindings.isNotEmpty()) {
                        log(
                            "抱朴引擎：答案自检 ${answerFindings.size} 条可疑——" +
                                AnswerGate.brief(answerFindings),
                        )
                    }
                    // ── 第三百七十八批②：收工按契约判（右相验收入口）─────────────────
                    // PASS/FAIL/UNVERIFIABLE 真由 ContractSelector.evaluate 算
                    // （verify/RunContractWiring → 332 判据表，判据一个字没改）；证据是本轮
                    // 真落盘的文档产物，打勾的依据是上面收尾闸的既有读数——本层不新造判据、
                    // 不判卷。只进日志（FAIL 也不贴 notice：见下面 317 那段）。
                    // 978 #14：留一份契约三态给验收硬闸（只搬运 report.status，不重算判据）。
                    var roundContractStatus: String? = null
                    runOrder?.let { order ->
                        // 682：把本轮工具行读数一起交上去——收工先认形态（只读/写入/混合），
                        // 只读任务不再按产物判据收卷（673 那条"只读也判缺证据"的误判在这条线上断）。
                        val report = RunContractWiring.closeRun(
                            order,
                            spillRoot(),
                            verifyTouched.toList(),
                            findings,
                            RoundTrace(
                                readRows = roundReadRows,
                                writeRows = roundWriteRows,
                                summaries = roundToolLines.toList(),
                            ),
                        )
                        // 457：收工行同样两路全落（起单/前置读/收工三行 × 三处对齐）。
                        contractLine(sessionId, stepCount, RunContractWiring.reportLine(report))
                        roundContractStatus = report.status.name
                        // 第三百一十七批：同一份三态翻成人话，交给壳层在对话流里上那一行。
                        // 这里**只发布读数**（键名＋参数），一个字不在这儿判、一句中文不在这儿写。
                        // 378 原先往 `_notice` 贴的那一句（`noticeLine`）带着 `PASS`／
                        // `UNVERIFIABLE（判不了）` 原词上屏——正是 317 负例①的形状，已删；
                        // 验收结论从此只有**一个出口**（那一行人话），不再有第二处措辞会漂。
                        _roundVerifyLine.value =
                            com.example.zhengdao.baopu.verify.VerifyNarrative.fromContract(
                                report = report,
                                files = _roundArtifacts.value,
                                gateFindings = findings.size,
                                // 682：只读任务的依据要说"做成几件"，这个数只有引擎有。
                                toolRows = roundReadRows + roundWriteRows,
                            )
                    }
                    // 2026-10-19：收尾时计划若还有没勾的条目，说一句实话（不许装成按计划走完了）。
                    // 覆盖顺序（改前源码的顺序，一级压一级）：截断 > 计划未勾 > 收尾闸摘要；
                    // 都不命中 ⇒ 不动 notice（保留本轮此前可能已贴的提示）。
                    RunLoopRules.textSettleNotice(
                        findingsCount = findings.size,
                        findingsSummary = if (findings.isEmpty()) null else ArtifactVerifier.summarize(findings),
                        unfinishedPlanCount = planController.unfinishedCount(),
                        truncated = outcome.truncated,
                        answerNotice = AnswerGate.notice(answerFindings),
                        // 第二百四十二批 D 段：勘验对账的读数就在这一步结（一轮只结一次，
                        // 后面的 settle 再拿只会取回同一份，不会重复写 208）。
                        contractRecon = PlanContractBoard.reconcile()?.let { PlanContractRules.reconBrief(it) },
                    )?.let { _notice.value = it }
                    // 347：收口的一句实话贴在最外层（不许静默结项——几项/完成几项/漏几项；
                    // 没立状 ⇒ 读数为 null，一个字不加）。
                    pledgeCloseoutNotice?.let { p ->
                        _notice.value = _notice.value?.let { cur -> "$cur $p" } ?: p
                    }
                    // 482：目标那一句贴在同一层（「已达成」才说达成，判不了就说待验收）。
                    goalNotice?.let { g ->
                        _notice.value = _notice.value?.let { cur -> "$cur $g" } ?: g
                    }
                    // 378② 的契约验收**不再往这里贴**（第三百一十七批）：那一句带内部词，
                    // 且与对话流里那一行是同一件事的两处措辞。结论的唯一出口是
                    // [_roundVerifyLine] → 壳层 `BaopuVerifyLineRow`。

                    persistAssistantMessage(sessionId, outcome.text)
                    history += HistoryMessage(
                        "local-a-${System.nanoTime()}",
                        HistoryMessage.ROLE_ASSISTANT,
                        outcome.text,
                    )
                    // 第四十批：被输出上限截断 ⇒ 记下标记（壳层给「继续说完」）——
                    // 「看着写完了其实没写完」必须让用户看见（notice 文案在上面裁决）。
                    _tailTruncated.value = outcome.truncated
                    // 第三百二十五批 · 三司会审触发①：不可逆动作的交付（本 run 动过删/移类）
                    // ⇒ 收尾时刻送三司会审；只出结论进运行日志，不拦收尾、不改文件。
                    // 本 run 没动过删/移 ⇒ 日常交付，接线层直接返回（convene 一次都不调）。
                    ChancellorWiring.conveneIrreversibleDelivery(
                        deliveryId = roundRunId,
                        sessionId = sessionId,
                        sinceMs = roundStartedAtMs,
                        nowMs = clock.nowMillis(),
                    )
                    // ── 978 #14/#15：验收硬闸 + 显式收工判定 ──
                    // 三层读数早有（产物闸 findings / 契约 status / 回答自检 answerFindings），
                    // 但一直只报不拦；这里映射成档交 AcceptanceGate 裁决（H2：红必须停）。
                    val layers = listOf(
                        AcceptanceLayer("产物闸", AcceptanceGate.fromArtifacts(findings.size)),
                        AcceptanceLayer("任务契约", AcceptanceGate.fromContract(roundContractStatus)),
                        AcceptanceLayer("回答自检", AcceptanceGate.fromAnswer(answerFindings.size)),
                    )
                    val acceptance = AcceptanceGate.judge(layers, acceptanceGateEnabled())
                    log("抱朴引擎：${acceptance.summary}")
                    if (acceptance.mustStop) {
                        val note = AcceptanceGate.stopNotice(acceptance)
                        log("抱朴引擎：$note")
                        _notice.value = note
                        settle(sessionId, stepCount, RunState.ABORTED, "AcceptanceRed")
                        return
                    }
                    // #15：done 判定器要求证据（验收行/回答正文/验收放行），缺则不 done 并说缺什么。
                    val doneVerdict = DoneJudge.judge(
                        DoneEvidence(
                            hasVerifyLine = _roundVerifyLine.value != null,
                            hasAnswer = outcome.text.isNotBlank(),
                            acceptancePassed = acceptance.tier != AcceptanceTier.RED,
                        ),
                        doneEvidenceEnabled(),
                    )
                    DoneJudge.notice(doneVerdict)?.let {
                        log("抱朴引擎：$it")
                        _notice.value = it
                        settle(sessionId, stepCount, RunState.ABORTED, "DoneEvidenceMissing")
                        return
                    }
                    emitLearnCardIfDue()
                    settle(sessionId, stepCount, RunState.DONE, "Done")
                    return
                }

                is RoundOutcome.ToolCalls -> {
                    // usage 接线（J13；派工单 12.2 第 1 条）：**必须在本 step 的
                    // Acting 行插入之前**调——updateRunLogUsage 取该 (session, step)
                    // 最新一行做 UPDATE，Acting 行后落就更到它头上（时序硬约束）。
                    persistUsage(sessionId, stepCount, outcome.usage)
                    // 第八十七批 R1：模型这一轮**成功**了（要调工具是它的正常产出）——
                    // 后面的工具成败由 ACT 行单独记，不混进这一步的 THINK 行里。
                    trace.settleStep(stepCount, TraceStatus.OK)
                    // P1-2：正常回来一轮 ⇒ 坏参数计数归零（只算**连续**坏）
                    badArgsRetries = 0
                    if (outcome.text.isNotBlank()) {
                        persistAssistantMessage(sessionId, outcome.text)
                        history += HistoryMessage(
                            "local-a-${System.nanoTime()}",
                            HistoryMessage.ROLE_ASSISTANT,
                            outcome.text,
                        )
                    }
                    // ── 189 §1.1：主循环的「同工具同参 ≥3 次」打转熔断（子 Agent 同款）──
                    // 计数点在**执行前**：模型第 3 次要同一个调用 ⇒ 这一批一个都不执行，
                    // 走既有「问人」通道停轮（判据：文案带次数/工具名/参数摘要/换路建议）。
                    // 重跑同一步（换通道/退避）不涨计数；段边界也不清这本账（§1.2）。
                    runToolCalls += outcome.calls.size
                    // 214 §1：编排开时**超批不整批拒**——只有前 MAX_BATCH_CALLS 个进执行与
                    // 打转计数；第 9 个起一个都不执行（回灌由 BatchCollector 预填「未执行」）。
                    // 关掉时 batchCalls 就是 outcome.calls 本身 ⇒ native 路径逐字不变。
                    val batchCalls = if (orchestrated) {
                        outcome.calls.take(RunRules.MAX_BATCH_CALLS)
                    } else {
                        outcome.calls
                    }
                    if (!rerunSameStep) {
                        for (call in batchCalls) {
                            val key = RunRules.repeatCallKey(call.name, call.arguments)
                            val times = (seenCallKeys[key] ?: 0) + 1
                            seenCallKeys[key] = times
                            if (times >= RunRules.REPEAT_CALL_LIMIT) {
                                // 710：第三次同参调用在预检就被停轮（不会进入 handleToolResult），在此喂一次观察器，
                                // 让「同参连续重试」在黑名单里真的可见；只记 warn，是否停轮仍由既有熔断决定。
                                noteConductAttempt(stepCount, call, com.example.zhengdao.baopu.conduct.ConductOutcome.REJECTED)
                                val msg = RunRules.repeatCallNotice(
                                    times,
                                    call.name,
                                    RunRules.argsBrief(call.arguments),
                                )
                                log(
                                    "抱朴引擎：打转熔断（第 $times 次同参调用 ${call.name}）" +
                                        "⇒ 停轮问人，本批 ${outcome.calls.size} 个调用未执行",
                                )
                                _notice.value = msg
                                settle(sessionId, stepCount, RunState.ABORTED, "Aborted")
                                onEvent?.invoke(EngineEvent.AskUser(msg))
                                return
                            }
                        }
                    }
                    _state.value = RunState.ACTING
                    persistStep(sessionId, stepCount, "Acting")
                    var terminateRound = false
                    planUpdatedInStep = false
                    // ── 第九十二批：工具调度（读并行 ＋ 写单飞）──────────────────
                    // 先把这一批**排段**：连续的只读工具合成一段（并发上限见
                    // ToolScheduling.MAX_READ_PARALLEL），写工具各自独占一段。
                    // 段与段之间是硬屏障 ⇒「写与写不并行」「写之后的读一定读到新值」
                    // 是**结构**保证（不靠谁记得加锁）。排段是纯函数，JVM 直测。
                    val stages = ToolScheduling.plan(batchCalls) { call -> laneOfCall(call) }
                    // 整批总时限：各段预算之和。为什么不拍一个固定秒数——单工具上限量级差很大
                    // （文件 5s / 浏览器 20s / ask_user 等用户 15 分钟），拍死一个值要么掐死
                    // 正经的等用户，要么形同虚设；按段求和在任何合法批次上都够用，又给
                    // 「线程卡死不返回」留了上界。
                    val batchDeadlineMs = clock.nowMillis() +
                        ToolScheduling.batchBudgetMs(stages) { call -> timeoutOfCall(call) }
                    // 214 §4：编排开时为这一批开一行 run_log BatchCheckpoint（批首）——
                    // payload 只写 err 列，state 用新行型；**表结构与 VERSION 都不动**。
                    // 传全部 outcome.calls：超批的那些也要在批账里留名（它们没被执行）。
                    val collector = if (orchestrated) {
                        batchSeq++
                        BatchCollector(batchSeq, "b$batchSeq", outcome.calls).also { c ->
                            persistBatchCheckpoint(sessionId, stepCount, c, stages)
                        }
                    } else {
                        null
                    }
                    batch = collector
                    var stageIndex = 0
                    try {
                        for (stage in stages) {
                            // 214 §5：插话安全点在**段边界**——上一段已收口、下一段还没开始。
                            // 批内不注入：handleSerialCall / runParallelStage 里没有这个调用。
                            // 第一段之前不重复取（循环头刚取空过）。
                            if (collector != null && stageIndex > 0) {
                                drainInterjections(sessionId, history)
                            }
                            val headCall = when (stage) {
                                is ToolStage.Serial -> stage.call
                                is ToolStage.Parallel -> stage.calls.first()
                            }
                            if (stopRequested) {
                                // 第八十七批 R1：这次工具调用**没执行**（批里前面那个还在跑就停了）
                                abortBeforeCall(sessionId, stepCount, headCall)
                                return
                            }
                            when (stage) {
                                is ToolStage.Serial ->
                                    when (handleSerialCall(sessionId, stepCount, stage.call, history)) {
                                        ToolResultFlow.CONTINUE -> Unit
                                        ToolResultFlow.TERMINATE_ROUND -> terminateRound = true
                                        ToolResultFlow.STOP_RUN -> return
                                    }

                                is ToolStage.Parallel ->
                                    when (runParallelStage(sessionId, stepCount, stage, history, batchDeadlineMs)) {
                                        ToolResultFlow.CONTINUE -> Unit
                                        ToolResultFlow.TERMINATE_ROUND -> terminateRound = true
                                        ToolResultFlow.STOP_RUN -> return
                                    }
                            }
                            // §3.5 段收口：这一段谁落了地，更新**同一行** checkpoint（不新增行）。
                            collector?.let { c ->
                                updateBatchCheckpoint(
                                    sessionId,
                                    BatchRules.checkpointStage(
                                        batchId = c.batchId,
                                        stage = stageIndex + 1,
                                        done = c.stageIndices(stage),
                                        doneAll = c.stageClosed(stage),
                                    ),
                                )
                            }
                            stageIndex++
                            if (terminateRound) break
                        }
                    } finally {
                        // 停止/失败提前 return 时也必须清回 null（下一段/下一轮不许误收）
                        batch = null
                    }
                    // 214 §3：整批结果合成**一条** assistant 文本（每个调用都有结局）。
                    // 编排关时 collector 恒 null ⇒ 这一整段不存在（逐条回灌照旧）。
                    collector?.let { c ->
                        val feed = c.feed()
                        persistAssistantMessage(sessionId, feed)
                        history += HistoryMessage(
                            "local-batch-${System.nanoTime()}",
                            HistoryMessage.ROLE_ASSISTANT,
                            feed,
                        )
                        log("抱朴编排：${c.batchId} 回灌 ${feed.length} 字（${c.size} 个调用，步 $stepCount）")
                    }
                    // 软档（140）：这一步跑完按「有没有成功 update_plan」记账；
                    // 连续 3 步都没有 ⇒ 弹御批卡。只提示，不阻断下一步，也不要求一步一勾。
                    if (!terminateRound) {
                        if (planUpdatedInStep) {
                            planController.notePlanUpdated()
                        } else if (planController.noteToolStep()) {
                            promptPlanDeviation(sessionId, stepCount, history)
                        }
                    }
                }

                is RoundOutcome.BadArgs -> {
                    // P1-2（第五十四批）：坏参数**不是通道坏**。
                    // 旧行为把它塞进 `Failed` ⇒ `consecutiveChannelFailures++`、可能切通道/熔断：
                    // 模型一次引号写错，整轮被判成「网络坏了」，三次还真熔断。
                    persistUsage(sessionId, stepCount, outcome.usage)
                    if (outcome.text.isNotBlank()) {
                        persistAssistantMessage(sessionId, outcome.text)
                        history += HistoryMessage(
                            "local-a-${System.nanoTime()}",
                            HistoryMessage.ROLE_ASSISTANT,
                            outcome.text,
                        )
                    }
                    val retry = RunRules.shouldRetryBadArgs(badArgsRetries)
                    // 第八十七批 R1/R2：坏参数这一步的轨迹（失败分类 ＋ 策略结论都留痕）。
                    // 判据仍走 [RunRules.shouldRetryBadArgs]（它已是策略表的适配器，两者不可能打架）。
                    trace.settleStep(
                        stepCount,
                        TraceStatus.FAILED,
                        FailureKind.BAD_JSON,
                        if (retry) FailureAction.Retry(0L, badArgsRetries + 1) else FailureAction.Abort,
                    )
                    // 第一百一十五批：Schema 错额外给一条归因/建议（只生成，不执行）。
                    // 语法层（JSON 都坏了）没有结构化的参数证据，不硬猜，沿用原文回灌。
                    val repair = if (outcome.kind == ToolCallCodec.BadArgsKind.SCHEMA) {
                        ToolFailureAdvisor.advise(
                            ToolFailureEvidence(
                                toolName = outcome.toolName,
                                errorText = outcome.error,
                                arguments = outcome.arguments,
                                failureKind = FailureKind.BAD_JSON,
                            ),
                        ).also { log(ToolFailureAdvisor.auditLine(it, outcome.error)) }
                    } else {
                        null
                    }
                    // 错误原文**回灌进历史**：只说「参数不对」模型改不对，得让它看见自己错在哪。
                    // 第九十五批：前缀按**坏在哪**分两说（JSON 语法 / Schema）——原文逐字不动。
                    val feed = RunRules.badArgsFeed(outcome.kind, outcome.error) +
                        (repair?.let { "\n${it.feedbackSuffix()}" } ?: "")
                    history += HistoryMessage(
                        "local-badargs-${System.nanoTime()}",
                        HistoryMessage.ROLE_ASSISTANT,
                        feed,
                    )
                    persistAssistantMessage(sessionId, feed)
                    log("抱朴引擎：坏参数 ${outcome.kind.name}（不记通道失败、不切通道）：${outcome.error.take(200)}")
                    if (!retry) {
                        // 第一百八十八批 §1.6：省钱闸到线 ⇒ 当场停，并把「哪家／哪字段／
                        // 服务端原话」写进可读错误——完整版进 run_log.err（工程取证列），
                        // notice 给人话版（带工具名与原文摘要），不再只说「错误已记日志」。
                        val stopError = RunRules.badArgsStopSummary(
                            providerId = provider.id,
                            protocol = provider.protocol.name,
                            toolName = outcome.toolName,
                            rawError = outcome.error,
                            attempts = badArgsRetries + 1,
                        )
                        log("抱朴引擎：省钱闸 $stopError")
                        _notice.value = RunLoopRules.badArgsStopNotice(
                            outcome.toolName,
                            badArgsRetries + 1,
                            outcome.error.take(60),
                        )
                        settle(sessionId, stepCount, RunState.ABORTED, "Aborted", err = stopError.take(300))
                        return
                    }
                    badArgsRetries++
                    _notice.value = RunLoopRules.badArgsRetryNotice(badArgsRetries)
                    // 189 §1.3：坏参数重试是**新的一步**（P1-3 口径：不跳计步）但没有工具
                    // 结果 ⇒ 计入「无进展」。连续 12 步全在坏参数里打转也该停，不能只靠
                    // 「坏参数只重试 1 次」的旧闸（那道闸拦的是连续，拦不住循环往复）。
                    if (accountNoProgress(sessionId, stepCount)) return
                    continue
                }

                is RoundOutcome.Failed -> {
                    consecutiveChannelFailures++
                    // 原文只进 run_log.err（≤300 字）；界面拿的仍是 humanize 后的人话。
                    val errText = outcome.raw.take(300)
                    // 换够次数就把候选关掉（防「两个坏通道来回切」的死循环，见 MAX_CHANNEL_SWITCHES）
                    val candidate = if (channelSwitches < RunRules.MAX_CHANNEL_SWITCHES) {
                        channelFallback(provider, errText)
                    } else {
                        null
                    }
                    // 第一百三十一批 ②：同一条模型换一把 Key 也是"候选"，但它**不花换通道次数**
                    // （id 没变 ⇒ 只是凭据换了；判据为什么安全，写在 RunRules.ChannelCandidate）。
                    // 有界性靠池子自己排空：每换一把就把刚失败的那把记冷却/禁用，
                    // 一把 Key 池最多 [com.example.zhengdao.baopu.KeyPool.MAX_KEYS] 把 ⇒ 必然走到"没候选"。
                    val keySwap = candidate?.keySwap == true
                    val fallback = candidate?.next
                    // 第一百三十一批 ②：候选带来的"人话尾巴"（全池不可用那一句）。
                    // 没带 ⇒ 空串 ⇒ 下面三处拼串与本行存在之前**逐字相同**（不硬塞一个句号）。
                    val candidateNotice = candidate?.notice
                        ?.takeIf { it.isNotEmpty() }
                        ?.let { "。$it" }
                        .orEmpty()
                    // ── 第八十七批 R2：先问**统一失败策略**（本批唯一新增的一层）──
                    // 旧口径：失败 ⇒ 直接进熔断三件套（没到熔断线就整轮停）。
                    // 新口径：先按分类问策略要不要「退避重试同一步」；不要重试才落到下面那套
                    // 既有出口（换通道/问人/停）——**没有第二套状态机**，仍然只有这一个循环。
                    // 分类只看原文里的状态码/关键词，不看正文（`classifyModel` 是纯函数）。
                    val failureKind = FailurePolicy.classifyModel(outcome.raw.ifEmpty { outcome.userFacing })
                    val action = FailurePolicy.decide(
                        kind = failureKind,
                        attempt = consecutiveChannelFailures,
                        fallbackAvailable = fallback != null,
                        keyRotationAvailable = keySwap,
                    )
                    // 第八十七批 R1：这一步失败点 ＋ 策略结论都进轨迹（回放时一眼看出当时判了什么）
                    trace.settleStep(stepCount, TraceStatus.FAILED, failureKind, action)
                    // 978 #2：退避预算用尽给一条明确「可放弃」结论（次数/间隔/理由全有出处，
                    // 阈值来自 kernel 经 ModelRetry；不建第二套状态机，只补人话与读数标签）。
                    if (action !is FailureAction.Retry) {
                        // 开关只在 decide 这一处起作用：关 ⇒ Disabled ⇒ notice 为 null，与上面老的
                        // 「不出这条结论」完全等价（不在调用处写死 true，也不留第二个开关点）。
                        val gave = ModelRetry.decide(
                            consecutiveChannelFailures,
                            enabled = modelRetryEnabled(),
                        )
                        ModelRetry.notice(gave)?.let {
                            log("抱朴引擎：#2 ${ModelRetry.label(gave)}——$it")
                        }
                    }
                    if (action is FailureAction.Retry) {
                        // 有界重试：延迟退避后**重跑同一步**（步数不涨，与换通道同一个 reuseStep 口子）。
                        // 为什么敢在这里睡：循环跑在 zd-baopu-run 这颗专用线程上（它本来就在等网络），
                        // 睡 500ms 不挡 UI；重试预算由策略表封顶（MAX_RETRY_ATTEMPTS），不会睡成死循环。
                        log(
                            "抱朴引擎：失败判为 ${failureKind.name}，${action.delayMs}ms 后重试同一步" +
                                "（第 ${action.attempt} 次失败；通道 ${provider.id}/${provider.model}）",
                        )
                        _notice.value = "这条通道刚才没通，${action.delayMs}ms 后重试同一步（第 ${action.attempt} 次）"
                        if (action.delayMs > 0) runCatching { Thread.sleep(action.delayMs) }
                        reuseStep = true
                        continue
                    }
                    when (val d = RunRules.channelDecision(action, fallback)) {
                        is RunRules.ChannelDecision.SwitchTo -> {
                            val next = d.next
                            // ② 换 Key 不涨"换通道"预算：它没换通道，只是凭据换了一把。
                            // 把它算进 channelSwitches 的后果是"两个坏通道来回切"的那道闸
                            // 被 Key 轮询提前吃光，真正的通道降级反而轮不上。
                            if (!keySwap) channelSwitches++
                            consecutiveChannelFailures = 0
                            log(
                                if (keySwap) {
                                    "抱朴引擎：通道 ${provider.id}/${provider.model} 的这把 Key 失败，" +
                                        "换同一条模型的下一把 Key 重试（Key 原文不进日志）"
                                } else {
                                    "抱朴引擎：通道 ${provider.id}/${provider.model} 熔断，自动切到 " +
                                        "${next.id}/${next.model}（第 $channelSwitches 次）"
                                },
                            )
                            _notice.value = (
                                if (keySwap) {
                                    "这把 Key 刚才没通过（限流或额度），已换同一条模型的下一把 Key 重试"
                                } else {
                                    "当前通道不通，已自动切到 ${next.model} 重试"
                                }
                                ) + candidateNotice
                            provider = next
                            if (keySwap) {
                                persistStep(sessionId, stepCount, "KeyRotated", err = errText)
                            } else {
                                persistStep(sessionId, stepCount, "Switched", err = errText)
                            }
                            // P1-3：标记「这一步重跑」⇒ 循环头不再 stepCount++。
                            // 旧行为：continue 回循环头照涨一步，每次换通道白烧一步预算。
                            reuseStep = true
                            continue // 重跑同一步，不涨步数
                        }

                        RunRules.ChannelDecision.BrokenAskUser -> {
                            channelBroken = true
                            // 两个分支的文案判据（换过次数到顶 ⇄ 连续失败）搬去纯判据（第七十九批）
                            val msg = RunLoopRules.channelBrokenNotice(channelSwitches, consecutiveChannelFailures, stepCount) +
                                candidateNotice
                            _notice.value = msg
                            settle(sessionId, stepCount, RunState.ABORTED, "Aborted", err = errText)
                            onEvent?.invoke(EngineEvent.AskUser(msg))
                            return
                        }

                        RunRules.ChannelDecision.KeepCurrent -> {
                            // 还没到熔断线（重试预算也已用尽，见上面的策略判定）：本轮失败即停，
                            // 不硬试（0b 口径）；退避重试那一层是第八十七批新加的，走到这里说明它不同意。
                            // 第一百二十四批：这一轮若是用户选了「仍要发送」才把图发给一条没验证过
                            // 看图的通道，那句人话后面**必须再补一步可操作的话**（派工单：失败给可读
                            // 原因）。三个条件不齐 ⇒ 空串 ⇒ 这一行与改之前逐字相同。
                            _notice.value = outcome.userFacing + VisionConsent.failureHint(
                                provider,
                                turnVisionAuthorized,
                                stepImagesSent,
                            ) + candidateNotice
                            settle(sessionId, stepCount, RunState.ABORTED, "Aborted", err = errText)
                            onEvent?.invoke(EngineEvent.AskUser(_notice.value!!))
                            return
                        }
                    }
                }
            }

            // 189 §1.3：本步的「无进展」记账（ToolCalls 落到这里的都真执行完了一批；
            // 失败重跑/换通道在各自分支 continue，不经过这行——重跑不算一步）。
            if (accountNoProgress(sessionId, stepCount)) return

            // ── 步数刹车：RunRules.MAX_STEPS 步必停（现 300，3 段×100） ──
            if (RunRules.isStepExhausted(stepCount)) {
                // 第三百八十六批：刹车落地即偏差实锤，落一行账（386；静默——记账不改判定）。
                DeviationWiring.recordOverSteps(stepCount, RunRules.MAX_STEPS, stepCount)
                val msg = "已到 ${RunRules.MAX_STEPS} 步上限，停下。继续说「继续」会重新计步。"
                _notice.value = msg
                emitLearnCardIfDue()
                settle(sessionId, stepCount, RunState.DONE, "Done")
                onEvent?.invoke(EngineEvent.AskUser(msg))
                return
            }
        }
        // 用户停止
        settle(sessionId, stepCount, RunState.ABORTED, "Aborted")
    }

    // ── 第一百八十九批：段复盘记账 ＋ 无进展熔断 ＋ 插话注入（判据在 RunRules） ──

    /**
     * 段边界记账（§1.2）：段号变化时写一行复盘日志；进第 2/3 段时给一次**非阻塞**
     * 提示（整轮最多一次）。**不许**在这里等人点（§1.4.3）——没有等待、没有超时、
     * 没点也继续跑；想停的人随时有停止键（一个心跳内生效）。
     *
     * 为什么段号判据放引擎侧：它依赖 [lastLoggedSegment] 这个 run 级游标（判重），
     * 纯函数 [RunRules.segmentOf] 只算「第几段」；300 步整不再记（那是步数刹车的收尾，
     * 复盘日志必须恰 3 行：0/100/200）。
     */
    private fun maybeSegmentCheckpoint(
        sessionId: Long,
        step: Int,
        userText: String?,
        history: List<HistoryMessage>,
    ) {
        if (RunRules.isStepExhausted(step)) return
        val seg = RunRules.segmentOf(step)
        if (seg == lastLoggedSegment) return
        lastLoggedSegment = seg
        val goal = userText?.takeIf { it.isNotBlank() }
            ?: history.lastOrNull { it.role == HistoryMessage.ROLE_USER }?.text
            ?: "（续跑）"
        log(RunRules.segmentCheckpointLine(seg, step, runToolCalls, runTokens, goal))
        if (seg > 1 && !segmentCardShown) {
            segmentCardShown = true
            val msg = RunRules.segmentCardNotice(seg, step)
            _notice.value = msg
            onEvent?.invoke(EngineEvent.AskUser(msg))
        }
    }

    /**
     * 无进展记账（§1.3）：本步工具结果哈希与集合比对——新 ⇒ 清零并入集合；
     * 重复（或本步没有工具结果，含坏参数重试这类空步）⇒ 计数 +1。
     * 到 [RunRules.NO_PROGRESS_STEPS] ⇒ 走既有「问人」通道停轮，返回 true 让调用方 return。
     *
     * 计数按步走（每消耗一步计一次），重跑同一步的失败尝试不经过这里（它们在自己的
     * 分支 continue）；段边界**不**清这本账（§1.2：段边界不重置已有熔断计数）。
     */
    private fun accountNoProgress(sessionId: Long, step: Int): Boolean {
        val hash = RunRules.stepResultHash(stepResultTexts)
        stepResultTexts.clear()
        if (hash.isEmpty() || hash in seenStepHashes) {
            noProgressSteps++
        } else {
            seenStepHashes += hash
            noProgressSteps = 0
        }
        if (!RunRules.noProgressExceeded(noProgressSteps)) return false
        val msg = RunRules.noProgressNotice(noProgressSteps)
        log("抱朴引擎：无进展熔断（连续 $noProgressSteps 步工具结果无新内容）⇒ 停轮问人")
        _notice.value = msg
        settle(sessionId, step, RunState.ABORTED, "Aborted")
        onEvent?.invoke(EngineEvent.AskUser(msg))
        return true
    }

    /**
     * 插话注入（§1.4.2）：取空 FIFO，逐条落库成用户消息＋进历史（模型下一步看到）。
     * 注入**不碰** [stopRequested]（插话 ≠ 打断）；落库失败的那条如实记日志——
     * 不静默吞（判据「插话吞掉一条 ⇒ 用例红」的引擎侧兜底）。
     */
    private fun drainInterjections(sessionId: Long, history: MutableList<HistoryMessage>) {
        val pending = interjections.drainAll()
        // 镜像按队列重读（含竞态里晚到的那条）；队列见底 ⇒ 积压归属一起清。
        _interjections.value = interjections.snapshot()
        if (interjections.pending() == 0) interjectOwner = null
        if (pending.isEmpty()) return
        for (text in pending) {
            val id = persistInterjection(sessionId, text)
            if (id > 0) {
                history += HistoryMessage("local-inject-${System.nanoTime()}", HistoryMessage.ROLE_USER, text)
            }
        }
        log("抱朴引擎：插话注入 ${pending.size} 条（下一步开始前安全点，不打断当前步）")
    }

    /**
     * 某会话的待生效插话（176 §2 界面显示用）。
     *
     * 只给**归属会话**的积压露面：用户停了 A 去看 B 时，B 的输入栏不该显示
     * A 的话（引擎侧 [adoptInterjectionsFor] 只保证不**注入**到 B，这里保证
     * 连**看**都看不见）。归属为空（没积压）⇒ 一律空表。
     */
    fun interjectionsFor(sessionId: Long): List<String> {
        // **无条件先读镜像**：Compose 只有读到这个 State 才会订阅重组。若像原来那样
        // 「归属不符就不读」，归属从 null→本会话那一刻（第一条插话）界面收不到通知，
        // 得靠别处（比如清草稿）碰巧触发重组才显示——今天的输入框刚好每次发送都清
        // 草稿，但那是巧合，不能当契约（换任何模型改输入框就可能静默丢这一行）。
        val snapshot = _interjections.value
        return if (interjectOwner == sessionId) snapshot else emptyList()
    }

    /**
     * 撤销一条还没生效的插话（176 §2「可编辑/撤销未生效插话」的引擎侧）。
     *
     * @return true = 撤掉了（界面收回那个 chip）；false = 没有这条（从没插过／
     *   已经注入了——后者如实说「来不及了」，不许假装撤掉）。
     */
    fun revokeInterjection(text: String): Boolean {
        val removed = interjections.remove(text)
        if (removed) {
            _interjections.value = interjections.snapshot()
            if (interjections.pending() == 0) interjectOwner = null
            log("抱朴引擎：撤销一条待生效插话：${text.take(80)}")
        }
        return removed
    }

    /** 插话落库（房型同 [persistUserMessage] 的消息半：message＋part＋touch；无队列行）。 */
    private fun persistInterjection(sessionId: Long, text: String): Long {
        var msgId = -1L
        val ok = runCatching {
            db.write { d ->
                d.beginTransaction()
                try {
                    val now = clock.nowMillis()
                    val seq = nextSeq(d, sessionId)
                    val m = BaopuSql.insertMessage(sessionId, seq, HistoryMessage.ROLE_USER, now, "done")
                    d.execSQL(m.sql, m.args)
                    val id = lastInsertId(d)
                    val p = BaopuSql.insertPart(id, 0, "text", text, now)
                    d.execSQL(p.sql, p.args)
                    val t = BaopuSql.touchSession(sessionId, now, text.take(80))
                    d.execSQL(t.sql, t.args)
                    d.setTransactionSuccessful()
                    msgId = id
                } finally {
                    d.endTransaction()
                }
            }.get()
        }.isSuccess
        if (!ok) {
            log("抱朴引擎：插话落库失败（session=$sessionId，原文已记日志不丢）：${text.take(80)}")
            return -1L
        }
        // 574：插话也是本轮的用户消息——落库成功就覆盖来源信箱（之后的工具调用以它为出处）。
        TurnSourceWiring.installTurn(msgId)
        onEvent?.invoke(EngineEvent.MessagePersisted(msgId, HistoryMessage.ROLE_USER, emptyList()))
        return msgId
    }

    /**
     * 运行中插话（189 §1.4.2 引擎侧 API；UI 半归 176）。
     *
     * @return true = 已进 FIFO（下一个安全点注入）；false = 没有在跑的 run（调用方
     *   应把这句话当**新消息**正常发送，别塞进队列——塞了没人消费就真吞了）。
     */
    fun interject(text: String): Boolean {
        val running = when (_state.value) {
            RunState.THINKING, RunState.ACTING, RunState.AWAIT_CONFIRM, RunState.COMPRESSING -> true
            else -> false
        }
        if (!running) return false
        if (!interjections.offer(text)) return false
        // 624C：回放在跑 ⇒ 这句插话同时是「针对回放的纠正」——转发给回放暂停闸
        // （CorrectInbox 只在回放活动时收；插话本来的落点与语义一字未改，判据⑤不碰端口与闸）
        com.example.zhengdao.baopu.correct.CorrectInbox.noteInterjection(text)
        if (interjectOwner == null) {
            interjectOwner = _sessionKey.value?.removePrefix("id:")?.toLongOrNull()
        }
        _interjections.value = interjections.snapshot()
        return true
    }

    /**
     * 新 run 开局：插话队列按会话「过户」（176 §2）。
     *
     * 同会话 ⇒ 原样带着（「继续」与还没生效的话语境相连）；换会话 ⇒ 上会话的
     * 积压**丢弃并记日志**（不静默吞——「插话不丢」指的是 FIFO 管道不丢，
     * 不是上个会话说的话要跨会话跟进）。两个开局口（[send] 的 STARTED 与
     * [resume]）在 runLoop 之前调 ⇒ 循环头第一个安全点看到的积压必是本会话的。
     */
    private fun adoptInterjectionsFor(sessionId: Long) {
        val owner = interjectOwner ?: return
        if (owner == sessionId) return
        val dropped = interjections.drainAll()
        interjectOwner = null
        _interjections.value = emptyList()
        if (dropped.isNotEmpty()) {
            log(
                "抱朴引擎：换会话开跑（$owner→$sessionId），丢弃上会话未生效插话 " +
                    "${dropped.size} 条：${dropped.joinToString(" / ") { it.take(20) }}",
            )
        }
    }

    /** 组装（薄封装：调 0b 的唯一出口；本引擎不私拼——判据 1）。 */
    private fun assemble(
        persona: List<com.example.zhengdao.baopu.PersonaSegment>,
        facts: HardFacts,
        history: List<HistoryMessage>,
        current: String,
        windowTokens: Int,
        compressionSummary: String?,
        compressedIds: Set<String> = emptySet(),
        skipIds: Set<String> = emptySet(),
        oldMessageCount: Int = 0,
        /**
         * 本轮要随请求发出去的图片（第二十四批 C 段）。
         *
         * 默认取 [turnImages]：本轮开跑那一刻读好的一批。**每一步都发同一批**是刻意的——
         * 用户这一轮的内容里就包含那几张图，工具循环的后续步骤仍在回答同一个请求；
         * 省 token 的正确做法是 `VisionRules` 的 4 张/6 MB 上限，不是「第二轮就不给看」。
         */
        images: List<com.example.zhengdao.baopu.VisionRules.ImagePayload> = turnImages,
        /** 本轮额外说明（图没发出去的原因等）；默认取 [turnNotes]。 */
        extraNotes: List<String> = turnNotes,
        /**
         * 147 ②：日记召回条目。默认读 [diaryRecall]（工具循环里每步同一批——
         * 同会话内只增不改是提示词缓存判据，途中换批等于打破前缀）。
         */
        diaryEntries: List<com.example.zhengdao.baopu.DiaryEntry> = diaryRecall(),
        /**
         * 157：日记检索查询。默认取 [turnDiaryQuery]（本轮开跑时算好一份，工具循环里
         * 每步同一份——同会话内 EPISODE 段只增不改是提示词缓存判据）。
         */
        diaryQuery: com.example.zhengdao.baopu.DiaryRecall.DiaryQuery? = turnDiaryQuery,
        /**
         * 第四百三十八批：记忆分层的「待复核」判定时刻。默认取 [turnNowMillis]
         * （本轮开跑算好一份，工具循环里每步同一份——同轮内记忆段只随跨 90 天边界变）。
         */
        nowMillis: Long = turnNowMillis,
    ) = ContextAssembler.assemble(
        persona = persona,
        facts = facts,
        stickyMemories = stickyMemories,
        newMemories = recalledCache,
        history = history,
        current = current,
        windowTokens = windowTokens,
        compressionSummary = compressionSummary,
        compressedIds = compressedIds,
        skipIds = ScaffoldSwitches.historySkipIds(historyPrefilterEnabled(), skipIds),
        oldMessageCount = oldMessageCount,
        // 第四百三十八批：记忆「待复核→仅供参考」的时刻判据（转级一份，循环内不变）。
        nowMillis = nowMillis,
        // 2026-10-19 最小版项目记忆：157 起落 `记忆/项目记忆.md`（旧根只读回退），每轮开工自动读（见 ProjectMemory）；
        // 文件缺失 ⇒ 注入 missingHint（提示抱朴收尾自己写），不是静默跳过。
        projectMemory = com.example.zhengdao.baopu.ProjectMemory.load(spillRoot())
            ?: com.example.zhengdao.baopu.ProjectMemory.missingHint(),
        images = images,
        // 第二百二十批：影响提示的**注入**（限流在 `ImpactInject.noteFor`：只对写/删/移动、
        // 单次 ≤40 字、同一句 8 秒内只注一次；只读动作永不入队）。信箱是**取走即清**，
        // 所以每步拼提示词时最多多出这一条，不会累积、不会重放（续跑也不重放）。
        // 第二百五十八批 W3：调解器那句语气指令（≤60 字、零档位名/数字/画像词）。不加前缀
        // 不换行——"只把那一句拼进去"是判据；CALM 时返回空列表 ⇒ 与接线前逐字节一致。
        // 不消费（同一轮每一步同一句）：换批等于打破提示词前缀。
        // 第三百九十六批：补问回灌的上下文补丁（派工单 §2B）。排在最后一段＝纯追加：
        // 队列空时与接线前逐字节一致，非空时也不改动上面两段已有的顺序（前缀判据的另一半）。
        // [AnswerReflow.notes] 同轮重复调用返回逐字相同、不消费不置标志位——拼提示词每一步
        // 都会重算这里，中途换批等于打破前缀（与上面两段同一口径）。寿命写死在形状里：
        // 到达轮＋下一轮，到点自己退场，不往历史里塞（选 B 不选 A 的理由见 AnswerReflow 文件头）。
        // 第六百七十七批（534 灵感闪回）：点开灵感卡放行的原文附注（信箱取走即清、不重放）。
        // 不点 ⇒ 信箱空 ⇒ 空表 ⇒ 与接线前逐字节一致（判据③「不点不进上下文」的拼装侧）。
        extraNotes = extraNotes +
            com.example.zhengdao.baopu.ImpactMailbox.drain() +
            com.example.zhengdao.baopu.subconscious.InspirationMailbox.drain() +
            // 第五百三十四批（534 灵感捕获与关联唤醒）：点开「关联到的念头」那一行才放行的原文。
            // 不点 ⇒ 信箱空 ⇒ 空表 ⇒ 与接线前逐字节一致（判据③「不点不进上下文」的拼装侧）。
            com.example.zhengdao.baopu.insight.InsightMailbox.drain() +
            // 第六百二十五批：静默回想只在用户点开那一行字后放行一次；未点/开关关 ⇒ 空表 ⇒ 逐字节一致。
            com.example.zhengdao.baopu.subconscious.SilentMailbox.drain() +
            com.example.zhengdao.baopu.MediatorWiring.promptNotes() +
            AnswerReflow.notes(currentRoundId) +
            // 第四百零五批：最近同类经验一行（轮开跑算好的一份）。null ⇒ 空表 ⇒ 与接线前
            // 逐字节一致（铁律①）；排最末＝纯追加，不动上面各段的顺序（前缀判据另一半）。
            listOfNotNull(turnLearnNote) +
                // 第七百三十八批：校准注入行——排在经验注之后＝纯追加，不动既有四路顺序
                // （532 顺序门的 slice 止于 turnLearnNote，本路在 slice 之外）。
                // 未装配数据源／开关关／未命中 ⇒ 空表 ⇒ 逐字节一致；只进上下文，不进闸。
                turnContentNotes,
        // V5：视觉能力只许来自 `Provider.vision`，组装层不许自己猜模型名
        visionSupported = provider.vision,
        // 第一百二十四批：本轮这张「仍要发送（风险自负）」的通行证（默认 false ⇒ 行为与
        // 本行存在之前逐字相同；只有同意闸选了「仍发送」才为 true）
        visionAuthorized = turnVisionAuthorized,
        // 147 ②：日记召回。**必须转本函数的 [diaryEntries] 参数**（默认值即 diaryRecall()）——
        // 蓝总管 2026-10-22 20:1x 指出：原先这里写 diaryRecall()，签名里的参数被忽略，
        // 调用方显式传值会被静默丢掉（死参数陷阱）。现行为不变（调用方都没显式传，
        // 走默认），但显式传参从此有效。
        diaryEntries = diaryEntries,
        diaryQuery = diaryQuery,
        // 978 #13：追加面 token 级统一仲裁（开关关 ⇒ 组装器原样返回，逐字节不变）。
        appendArbitrationEnabled = appendArbitrationEnabled(),
        appendArbitrationBudget = AppendArbiter.BUDGET,
    )

    /**
     * 本轮已读好的图片（第二十四批 C 段）。
     *
     * 为什么是字段而不是参数：`assemble` 在工具循环里被调用多次，参数一路传下去要改十几处
     * 调用点（那是本批不想要的风险）；字段只有「本轮开跑时赋值、本轮结束时清空」两个触点。
     */
    private var turnImages: List<com.example.zhengdao.baopu.VisionRules.ImagePayload> = emptyList()

    /**
     * 已获「本次会话允许截图」的会话（第一百七十七批）。
     *
     * 口径：**进程内**记住，App 重启失效——重启后第一次截图会再问一次（如实写进报告）。
     * 敏感页不受此表影响：`screenshotGate` 每次都问。
     */
    private val shotAuthorizedSessions: MutableSet<Long> =
        java.util.Collections.synchronizedSet(HashSet<Long>())

    // ── 第二百六十二批：切屏征询的等待参数 ─────────────────────────────────
    //
    // 卡面承诺「约 2 秒」：切进后等玄览上屏就只等这么久（上屏 = BrowserScreen 组合进
    // 界面；zd-baopu-run 线程睡等，切换是主线程的事）。等不到也执行——离屏照拍，
    // 拍不出是工具自己的诚实错误，不假装成功。

    /** 切进玄览后等上屏的上限（毫秒）——与征询卡文案「约 2 秒」对账。 */
    private val switchOnScreenTimeoutMs = 2_000L

    /** 上屏轮询间隔（毫秒）。 */
    private val switchPollIntervalMs = 200L

    /**
     * 本轮**用户自带**的图片张数（`turnImages` 的前 N 个）。
     *
     * 为什么要这个数：浏览器截图是「当前视口」，会随导航/滚动过期——新截图必须**替换**
     * 旧浏览器帧（派工单禁「旧帧」），但不能动用户这一轮亲手贴的那几张。
     */
    private var userImageCount = 0

    /**
     * 本轮要拼进输入末尾的说明（第二十四批 C 段追加）。
     *
     * 目前只有一个来源：图片没发出去的逐张原因（[com.example.zhengdao.baopu.VisionFiles.Loaded.note]）。
     * 与 [turnImages] 同寿命：本轮开跑时赋值、本轮结束时清空——否则上一轮丢图的说明会跟着
     * 下一轮的话重复出现，模型会以为用户这次也发了图。
     */
    private var turnNotes: List<String> = emptyList()

    /**
     * 本轮的「上次同类」经验行（第四百零五批：模型上下文读经验——400 的留白半）。
     *
     * 轮开跑读一次判决经验账，把最近同类经验折成一行（[com.example.zhengdao.baopu.LearnContextNote.roundNote]）；
     * 无经验／样本 <5／读账失败 ⇒ null ⇒ [assemble] 的 extraNotes 一个字节不增
     * （铁律①「无经验一个字不加」的机械形状）。与 [turnNotes] 同寿命：本轮开跑时赋值、
     * 工具循环每步同一份（前缀判据）；续跑不带（原轮已注过，同 turnImages／kbNote 口径）。
     * 账只读不写（铁律②）。
     */
    private var turnLearnNote: String? = null

    /**
     * 第七百三十八批：本轮校准注入行（722 三行读回 + 带源条目，纯上下文）。
     * [com.example.zhengdao.baopu.calibration.CalibrationWiring.notes] 在轮开跑算一次，
     * 工具循环每步同一份（前缀判据）；未装配数据源／开关关时为空表 ⇒ 逐字节一致。
     * 只进 extraNotes，不进任何闸、不改判定。
     */
    private var turnCalibrationNotes: List<String> = emptyList()

    /**
     * 第一千一百六十四批：本轮内容档判定（990 判定另存 [RoundWorkMode]，本格只读它、不改它）。
     * 轮开跑算一次，步循环每步同一份；没喂过 ⇒ WORK/默认，与 990 的从严口径一致。
     */
    private var turnContentDecision: com.example.zhengdao.baopu.agent.content.ContentDecision =
        com.example.zhengdao.baopu.agent.content.ContentDecision(
            com.example.zhengdao.baopu.agent.content.ContentMode.WORK,
            com.example.zhengdao.baopu.agent.content.ContentSource.DEFAULT_WORK,
        )

    /** 1164：按内容档裁剪后的注入行（默认空 ⇒ 与接线前逐字节一致）。 */
    private var turnContentNotes: List<String> = emptyList()

    /** 本轮附件里图片的**相对路径**（[send] 写入，[runLoop] 开跑时消费并清空）。 */
    private var pendingImageRelPaths: List<String> = emptyList()

    /**
     * 本轮图片是不是**用户显式同意**发给一条没验证过看图的通道（第一百二十四批）。
     *
     * 与 [turnImages] 同寿命：`runLoop` 入口置 false，只有同意闸上用户点了「仍要发送（风险
     * 自负）」才置 true，本轮结束自然被下一次入口重置。**不落盘、不跨轮、不跨会话**——
     * 「这次同意」不是「以后都同意」，派工单红线是机器不许替用户默认上传。
     *
     * 它只喂给 [ContextAssembler.assemble] 的 `visionAuthorized`（→ `VisionRules.select`
     * 的授权分支）与失败文案那一处；别处不许拿它当「这轮可以不看通道就发图」的通行证。
     */
    private var turnVisionAuthorized = false

    /**
     * 本步**真的进了请求体**的图片块数（第一百二十四批）。
     *
     * 只有一个用途：用户选了「仍要发送」而这一大步失败时，那句可读原因要说得出几张。
     * 赋值点就是发请求前那次 [assemble]（不是压缩探针那次——探针不进 wire）。
     * 不拿它做能力判断，也不进日志以外的任何地方。
     */
    private var stepImagesSent = 0

    /** 本会话已注入的记忆（只增不改——0b 的 sticky 语义；候选确认后才进这里）。 */
    private val stickyMemories = mutableListOf<com.example.zhengdao.baopu.MemoryEntry>()

    /** 本轮召回到的记忆（循环内不变 ⇒ 每轮前缀一致，缓存友好）。 */
    private var recalledCache: List<com.example.zhengdao.baopu.MemoryEntry> = emptyList()

    /**
     * 本轮的时刻（第四百三十八批）：记忆分层判「待复核」用。**每轮开工算一次**,
     * 工具循环里每步同一份——同轮内记忆段的「仅供参考」标注不许抖（前缀稳定判据）。
     * 0＝还没开工（此时组装器按未到复核周期渲染，与 438 之前逐字相同）。
     */
    private var turnNowMillis: Long = 0L

    // ── 流式一轮 ──────────────────────────────────────────────────────────

    private sealed interface RoundOutcome {
        /**
         * @param truncated 服务端把回复截在了输出上限（`finish_reason=length` /
         *   Anthropic 的 `max_tokens`）。**"看起来写完了其实没写完"必须让用户看见**，
         *   所以这里单独带一个标记，壳层据此给「继续说完」按钮（第四十批）。
         */
        data class Text(
            val text: String,
            val usage: LlmUsage? = null,
            val truncated: Boolean = false,
        ) : RoundOutcome
        data class ToolCalls(
            val text: String,
            val calls: List<ToolCall>,
            val usage: LlmUsage? = null,
        ) : RoundOutcome

        /**
         * 坏参数：模型这轮的 tool_calls 参数不是合法 JSON / 过不了 Schema（P1-2）。
         *
         * **刻意不与 [Failed] 合用**：`Failed` 的语义是「通道/网络坏了」——它会让
         * `consecutiveChannelFailures++`、触发换通道与熔断。模型写错一次引号不该
         * 把整轮判成网络故障，所以单开一类，走「回灌错误原文 + 重试一次」的路。
         *
         * @param error 错误原文（回灌给模型看的那句；用户侧只看到人话 notice）
         * @param text 同一轮里已经收到的正文（有就留下，别把打了一半的字丢了）
         * @param kind 坏在哪：JSON 语法 / Schema（第九十五批；回灌前缀按它二选一）
         */
        data class BadArgs(
            val error: String,
            val text: String = "",
            val usage: LlmUsage? = null,
            val kind: ToolCallCodec.BadArgsKind = ToolCallCodec.BadArgsKind.JSON_SYNTAX,
            /** 出错的那个调用（第一百一十五批：Schema 错时给归因/建议用；语法层为空）。 */
            val toolName: String = "",
            val arguments: org.json.JSONObject? = null,
        ) : RoundOutcome

        /**
         * @param userFacing 给人看的人话（UI 只显示这个）
         * @param raw 服务端原文（只落 `run_log.err`；空串 = 没有原文可取）
         */
        data class Failed(val userFacing: String, val raw: String = "") : RoundOutcome
    }

    /**
     * 跑一轮流式调用。
     * 内存累积（文本 + tool_calls + usage 都在 LlmClient 内累积），流结束一次性给结果；
     * 流中断该轮作废（[RoundOutcome.Failed]——"看着成功其实没有"不接受）。
     */
    private fun streamRound(sessionId: Long, messages: List<LlmMessage>, tools: org.json.JSONArray): RoundOutcome {
        val textBuf = StringBuilder()
        val latch = CountDownLatch(1)
        var failure: String? = null
        var failureRaw: String? = null
        var rawCalls: List<com.example.zhengdao.baopu.RawToolCall> = emptyList()
        var finishedUsage: LlmUsage? = null
        // 第四十批：服务端把它截在输出上限时，finish_reason 会说 length（OpenAI 系）/
        // max_tokens（Anthropic 系）。不认这个的话，"半截回复"会被当成正常写完存下来。
        var stopReason: String? = null
        val client = LlmClient(provider)
        // P2-5（第五十六批）：句柄存进字段 ⇒ stop() 能立刻 cancel。旧实现本地 Call
        // 用完即弃，用户点停止后最多要干等 readTimeout（60s）。
        val call = client.streamAsync(messages, tools) { ev ->
            when (ev) {
                is LlmEvent.Delta -> textBuf.append(ev.text)
                is LlmEvent.Finished -> {
                    rawCalls = ev.toolCalls
                    finishedUsage = ev.usage
                    stopReason = ev.reason
                }
                is LlmEvent.Failed -> {
                    failure = ev.error.message ?: ev.error.javaClass.simpleName
                    failureRaw = ev.raw
                }
            }
            if (ev is LlmEvent.Finished || ev is LlmEvent.Failed) latch.countDown()
        }
        activeCall = call
        // P2-5：等也要有上限。旧实现 `latch.await()` 无参 ⇒ 通道只连上不收数据时
        // 这里能挂死整个 run 线程（唯一一条引擎线程，后面全排队）。
        val arrived = latch.await(RunRules.STREAM_WAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        activeCall = null
        if (!arrived) {
            // 超时按失败处理，并把 Call 砍掉（不砍的话底层连接还占着）
            runCatching { call.cancel() }
            log("抱朴引擎：等模型流超过 ${RunRules.STREAM_WAIT_TIMEOUT_MS / 1000}s，本轮作废")
            return RoundOutcome.Failed("等模型回复超时（${RunRules.STREAM_WAIT_TIMEOUT_MS / 1000}s）：这条通道只连上不收数据")
        }
        // 原文取不到时退回异常 message（至少 err 列不为空，能看出是哪一类失败）
        failure?.let { return RoundOutcome.Failed(RunLoopRules.humanizeNetFailure(it), failureRaw ?: it) }
        if (rawCalls.isNotEmpty()) {
            val decoded = ToolCallCodec.decode(rawCalls, registry)
            return when (decoded) {
                is ToolCallCodec.DecodeResult.Ok -> RoundOutcome.ToolCalls(textBuf.toString(), decoded.calls, finishedUsage)
                // 坏 JSON/坏参数：**不**走 Failed 通道（P1-2）。错误原文已在 decode 里备好，
                // 交给引擎回灌给模型看 + 重试一次；再坏才如实收尾。
                is ToolCallCodec.DecodeResult.Bad -> RoundOutcome.BadArgs(
                    decoded.error,
                    textBuf.toString(),
                    finishedUsage,
                    decoded.kind,
                    decoded.toolName,
                    decoded.arguments,
                )
            }
        }
        val truncated = RunLoopRules.isTruncatedStopReason(stopReason)
        return RoundOutcome.Text(textBuf.toString(), finishedUsage, truncated)
    }

    /** 工具调用可见卡的摘要（入参出参各取一段；全量在 db 的 tool part 里）。 */
    private fun toolSummary(call: ToolCall, wrapped: String): String = buildString {
        append(call.name).append("（")
        append(call.arguments.toString().take(120))
        append("）→ ")
        append(wrapped.take(160))
    }

    /**
     * 第六百八十二批：记一行「真跑成的工具行」（收工认任务形态的唯一取数口）。
     *
     * 只认 `Result.Done` 那一支调用它：失败走 `Failed`、被闸拦下走 `Rejected`，两条都不该
     * 算"这一轮做过的事"——与 run_log 的 ok 列同一条口径（[RunLoopRules.toolExchangeOk]）。
     * 摘要只留头 [ShapeRules.MAX_SUMMARIES] 条且截到 200 字：它只用来证明"有结果可对"，
     * 不是账本，攒全量只会把内存和账行一起撑大。
     */
    private fun noteRoundToolRow(call: ToolCall, wrapped: String) {
        if (registry.find(call.name)?.readOnly == true) roundReadRows++ else roundWriteRows++
        if (roundToolLines.size < ShapeRules.MAX_SUMMARIES) {
            roundToolLines += toolSummary(call, wrapped).take(200)
        }
    }

    // ── 落库（每步一次事务） ──────────────────────────────────────────────

    /**
     * 收尾一步：**先落库、再切状态**（顺序不能反）。
     *
     * 为什么：UI 收到收尾事件时会重算「中断于第 N 步」，判据是 `run_log` 的最后一条
     * （见 `BaopuRuntime.interruptedStep`）。若先把状态切成 DONE/ABORTED、再去落
     * `Done`/`Aborted` 行，中间那一瞬 UI 会看到「状态已结束、最后一条还是 Acting」
     * ⇒ 把一轮**正常完成**显示成「上次中断于第 N 步（进程当时被杀了）」。
     * 2026-10-17 真机实测踩到（一轮 3 步正常完成后显示「中断于第 3 步」）。
     *
     * 反过来被杀时走不到这里 ⇒ `run_log` 最后一条停在 Thinking/Acting ⇒ 判为中断（判据 6）。
     */
    /** 收尾闸未通过时的 run_log 摘要（只写路径＋检查项名，绝不写文件内容）。 */
    private fun findingBrief(findings: List<Finding>): String =
        findings.take(10).joinToString("；") { f -> "${f.path}(${ArtifactVerifier.label(f.check)})" }
    /**
     * 收尾：把抱朴自己造的 `临时/` 垃圾**移进回收站**（2026-10-20 用户：「垃圾就让他自己弄到回收站」）。
     *
     * 只搬进回收站、不真删 ⇒ 可反悔；用户不需要为它点确认（那是它自己的草稿区）。
     */
    private fun reapScratch() {
        runCatching {
            val n = com.example.zhengdao.baopu.TempScratch.reap(spillRoot(), clock.nowMillis())
            if (n > 0) onEvent?.invoke(EngineEvent.ScratchLeft(n))
        }.onFailure { log("抱朴引擎：临时目录回收失败 ${it.javaClass.simpleName}") }
    }
    // ── 第六十四批：资源机的三个入口/效应（状态机本体在 ChannelSwitchFsm.kt）──

    /**
     * UI 入口：请求切换通道。任何时刻可调（含任务在跑）——只置 PENDING，
     * **到安全点才生效，不打断当前步**。返回给用户看的一句话。
     *
     * @param allowDropImages 用户在「去图再切 / 留在原通道」里显式选了前者才 true
     *   （派工单 §3 三选一：默认拒切，不静默剥图；历史消息一个字节不动）。
     */
    fun requestChannelSwitch(target: Provider, allowDropImages: Boolean = false): String {
        val msg = channelSwitch.requestSwitch(provider, target, allowDropImages)
        _channelSwitchStatus.value = channelSwitch.snapshot()
        log("资源机：请求切换 ⇒ ${target.id}（${msg}）")
        return msg
    }

    /**
     * 切换效应（引擎内部装配）：写只经注入的 [switchChannel]（Prefs 唯一真相），
     * 解析漂移/异常由装配层回滚；本方法只做「同一个通道别切」的前判与翻译。
     */
    private fun applyChannelSwitch(target: Provider): SwitchApplyOutcome {
        val oldId = provider.id
        if (target.id == oldId) {
            return SwitchApplyOutcome.Failed("目标通道就是当前通道（$oldId）")
        }
        val p = switchChannel(oldId, target.id)
            ?: return SwitchApplyOutcome.Failed("没切过去（已留在 $oldId）")
        return SwitchApplyOutcome.Applied(p)
    }

    /**
     * 安全点抽干：三个安全点（两步之间 / 出确认卡之前 / 本轮 Settled 之后）
     * 共用这一处。只有 PENDING 才真落切换；成功才改 [provider] 字段并提示，
     * 失败只提示（状态机留 FALLBACK ＋ lastResult，已留在原通道）。
     */
    private fun drainChannelSwitch(point: SafePoint) {
        val o = channelSwitch.atSafePoint(point)
        _channelSwitchStatus.value = channelSwitch.snapshot()
        if (o.switched && o.provider != null) {
            provider = o.provider
            _notice.value = "已切换到 ${o.provider.label}（${o.provider.model}）"
            log("资源机：安全点 ${point.name} 完成 ⇒ ${o.provider.id}")
        } else if (!o.switched && o.message != null) {
            _notice.value = o.message
            log("资源机：安全点 ${point.name} 未切成（${o.message}）")
        }
    }

    /**
     * 第一百二十四批：未验证通道要发图 ⇒ 弹卡问用户（**只在 runLoop 入口调**）。
     *
     * 三条分支（派工单口径逐字对上了）：
     * - **切到已验证通道** ⇒ [requestChannelSwitch] ＋ 当场 [drainChannelSwitch]（本轮入口就是
     *   安全点），切成了返回 true 让这一轮继续跑——图跟着**新通道**发，`provider.vision`
     *   已经为真 ⇒ 不需要授权旗；没切成 ⇒ 明说并收轮（返回 false），**不退化成按原通道发**；
     * - **仍要发送（风险自负）** ⇒ [turnVisionAuthorized] = true，图真的读盘、真的上 wire；
     * - **取消 / 超时 / 认不出的答案** ⇒ 返回 false，一个字节不读、不落库、不发（默认不发）。
     *
     * 阻塞安全性：调用点在 `zd-baopu-run` 线程上；[askUser] 有界等待
     * （`RunRules.CONFIRM_TIMEOUT_MS`），超时返回 null，由这里按取消收尾。
     */
    private fun askVisionConsent(imageCount: Int): Boolean {
        val verified = runCatching { visionCandidates(provider.id) }
            .onFailure { log("抱朴引擎：取已验证看图候选失败 ${it.javaClass.simpleName}: ${it.message}") }
            .getOrNull()
            .orEmpty()
        log("抱朴引擎：发图同意闸开（本轮 $imageCount 张；${VisionRouting.describe(verified)}）")
        // 507：发图许可是法条必问（124 派工单口径）——走让步格，调解器压不掉。
        val picked = askUser(VisionConsent.request(verified, imageCount), mustAsk = true)
        return when (VisionConsent.decide(picked?.id)) {
            VisionConsent.Decision.SEND -> {
                turnVisionAuthorized = true
                log(
                    "抱朴引擎：用户选「仍要发送」（${provider.id}/${provider.model}，" +
                        "${VisionConsent.authorizedNote(provider, imageCount)}）",
                )
                _notice.value = "已按你的选择原样上送 $imageCount 张图（这条通道未验证看图，失败会给原因）"
                true
            }

            VisionConsent.Decision.SWITCH -> {
                val target = VisionConsent.switchTarget(verified, picked?.id)
                if (target == null) {
                    // 候选在弹卡这段时间里变了（用户刚改了设置）⇒ 认不出这个目标，按取消处理。
                    // 绝不拿一个「没在候选名单里的通道」硬切：那正好是派工单禁的自动 fallback。
                    _notice.value = "已取消：那张卡上的候选通道已经不作数了（可能刚改过设置）"
                    _state.value = RunState.ABORTED
                    log("抱朴引擎：发图同意闸的切换目标认不出（${picked?.id}）⇒ 按取消收轮")
                    false
                } else {
                    val msg = requestChannelSwitch(target)
                    drainChannelSwitch(SafePoint.StepBoundary)
                    if (provider.vision) {
                        log("抱朴引擎：发图同意闸 ⇒ 已切到 ${target.id}/${target.model}，本轮按它发图")
                        true
                    } else {
                        _notice.value = "没切到 ${target.label}（$msg）：本轮图片没有发送，也没有上传"
                        _state.value = RunState.ABORTED
                        log("抱朴引擎：发图同意闸 ⇒ 切没成（$msg）⇒ 收轮，不按原通道硬发")
                        false
                    }
                }
            }

            VisionConsent.Decision.CANCEL -> {
                _notice.value = "已取消：本轮图片没读盘、没上传，这条消息也没落库"
                _state.value = RunState.ABORTED
                log("抱朴引擎：发图同意闸 ⇒ 用户取消或没人回答（${picked?.id ?: "超时"}）⇒ 本轮不发")
                false
            }
        }
    }

    private fun settle(sessionId: Long, step: Int, state: RunState, runLogState: String, err: String = "") {        // 第二百四十二批 D 段：中止／熔断／停止这几条收尾路也要结账（正常完成那条在贴
        // notice 时已经结过，这里只会取回同一份——板上"一轮只结一次"）。
        // 没契约 ⇒ reconcile() 立刻返 null，一个字不记、一句不说：这一层完全惰性。
        PlanContractBoard.reconcile()
        // 第三百四十七批③：中止／停止这几条收尾路同样要过结项门（正常完成那条在贴
        // notice 时结过，这里取回同一份——板上"一轮只结一次"）。没状 ⇒ null：
        // 无状任务不设门，一行不记，完全惰性（不许事后补状掩盖漏项）。
        PlanPledgeBoard.settle(planController.doneTexts(), clock.nowMillis())
        // 第四百八十二批④（收口那条链的最后一格）：目标在**每条**收尾路上都要结——
        // 中止／停止／熔断同样过（正常完成那条在贴 notice 时结过，板子「一轮只结一次」⇒
        // 这里返 null，不重写账、不重复贴话）。判据照判；被打断的记「已停下」而不是「未达成」。
        closeGoalOnSettle(stopped = state != RunState.DONE)
        // **必须等落库真的完成**：db.write 返回的是 Future（单写者线程 submit 排队），
        // 只调用不 get 就等于"先切状态、收尾行稍后才落"。2026-10-17 真机复现：
        // 一轮 3 步正常完成后显示「上次中断于第 3 步」——就是这一瞬被 UI 读到了。
        runCatching { persistStep(sessionId, step, runLogState, err).get() }
            .onFailure { log("抱朴引擎：收尾落库失败 ${it.javaClass.simpleName}: ${it.message}") }
        _state.value = state
        // 安全点 3（第六十四批）：本轮 Settled 之后——收尾后立刻切，不等下一轮。
        drainChannelSwitch(SafePoint.AfterSettled)
        // 第三百六十三批：收工读偏差账（判据④「接口存在且被调用」）。静默只读——
        // 一行日志，不弹卡、不改行为；放在 reflectOnSettled 之前是因为那边会把 roundRunId 摘空。
        reportDeviationCount()
        // 977 #5：run 收尾 ⇒ 收回本轮的 THIS_RUN/THIS_SKILL 范围授权（ConfirmFlow.endRun
        // 此前零消费）。THIS_SESSION 跨运行仍有效（157 同口径）；失败只记日志、不拦收尾。
        runCatching { confirmFlow.endRun(sessionId) }
            .onFailure { log("抱朴授权：收尾清 run 级授权失败 ${it.javaClass.simpleName}: ${it.message}") }
        // 977 #8：轮末写一条环读数（环读数账本此前只有测试调 append）。静默、不拦收尾。
        runCatching { noteLoopReadingOnSettle(sessionId, step, state, err) }
            .onFailure { log("抱朴环读数：轮末写失败 ${it.javaClass.simpleName}: ${it.message}") }
        // 第二百六十五批 R1：**收工后**调一次反思判定（全仓唯一调用点，`ReflectionWiringTest` 钉住）。
        // 放在最后是有意的：状态先切给 UI、通道先排空，反思读的才是刚 `.get()` 落完库的这一轮轨迹；
        // 也绝不在轮次**开始**时调——那时本轮一行轨迹都还没写，反思的是残缺状态（负例②）。
        reflectOnSettled()
    }

    /**
     * 977 #8：轮末写一条 PLAN 环读数（`LoopReadingsLedger.append` 此前只有测试调用）。
     *
     * 为什么落在 PLAN 环：八环是闭集且没有「轮末总账」环（`LoopReadings.kt:102-154`），
     * 白名单不接受自造字段。PLAN 环的 `stepsLeft/stuckAt/stepRef/reason` 恰好能承载
     * 「本轮到哪一步、为什么收」——步数放 `stepsLeft`、当前步号放 `stepRef`、工具数与耗时
     * 与收尾原因压进 `reason` 一句（≤200 字、清洗控制符）。判不了的项目一律不猜。
     *
     * 静默纪律：写失败只出声、不连累收尾（账是留痕不是闸门）。放在 reflectOnSettled 之前，
     * 因为那边会把 roundRunId 摘空。
     */
    private fun noteLoopReadingOnSettle(sessionId: Long, step: Int, state: RunState, err: String) {
        val runId = roundRunId
        val scene = (if (runId.isNotBlank()) runId else "session-$sessionId").take(64)
        val elapsed = if (roundStartedAtMs > 0) (clock.nowMillis() - roundStartedAtMs).coerceAtLeast(0L) else 0L
        // 收尾原因：状态名必带；err 非空时清洗成单行短句附上（633 红线：禁换行/控制符）。
        val reason = buildString {
            append("轮末 步=").append(step)
            append(" 工具=").append(runToolCalls)
            append(" 耗时=").append(elapsed).append("ms")
            append(" 状态=").append(state.name)
            val tail = err.map { if (it.code < 0x20) ' ' else it }.joinToString("").trim()
            if (tail.isNotEmpty()) append(" 因=").append(tail.take(80))
        }.take(200)
        val row = LoopReadingRow(
            ts = clock.nowMillis(),
            sceneId = scene,
            loop = Loop.PLAN,
            status = Status.OK,
            reading = mapOf<String, Any?>(
                // 剩余步数（到硬刹车 MAX_STEPS 还有多少）；用满 = 0，不会负。
                "stepsLeft" to (BaopuKernel.Budget.MAX_STEPS - step).coerceAtLeast(0).toLong(),
                "stuckAt" to null,
                "stepRef" to if (step >= 1) step.toLong() else null,
                "reason" to reason,
            ),
            source = SourceKind.TOOL,
            ref = "RunTrace:$runId".take(200),
        )
        when (val out = LoopReadingsLedger.append(spillRoot(), row)) {
            is AppendOutcome.Appended -> log("抱朴环读数：轮末已记 1 行（${out.file.name}）")
            is AppendOutcome.Rejected -> log("抱朴环读数：轮末行被判废 ${out.problems.joinToString("；")}")
            is AppendOutcome.Failed -> log("抱朴环读数：轮末写失败 ${out.why}")
        }
    }

    /**
     * 收尾路上的目标结项（第四百八十二批④）。
     *
     * 为什么单列一个函数：`settle()` 已经有九件事（读偏差账、反思、切状态…），再塞一段判定
     * 会把它的圈复杂度顶过 detekt 的线；而且这段与「收口」这一个语义绑在一起，读起来也该独立。
     *
     * 惰性：没目标／已经结过 ⇒ [GoalBoard.settle] 返 null，这里一个字节不写、一句不说。
     */
    private fun closeGoalOnSettle(stopped: Boolean) {
        val verdict = PlanPledgeBoard.lastVerdict()
        val outcome = GoalBoard.settle(
            verdict?.ended?.size ?: 0,
            verdict?.total ?: 0,
            { rel -> File(spillRoot(), rel).exists() },
            clock.nowMillis(),
            stopped = stopped,
        ) ?: return
        log("抱朴目标（收尾路）：${outcome.goal.state.cn}（进度 ${outcome.goal.done}/${outcome.goal.total}）")
        _notice.value = _notice.value?.let { cur -> "$cur ${outcome.notice}" } ?: outcome.notice
    }

    /**
     * 收工读偏差账（第三百六十三批判据④：接口存在且被调用）。
     *
     * · **静默只读**：只出这一行日志，不弹卡、不改行为、不进上下文（363 硬规矩 1＋4：账本只供数）；
     * · **惰性**：没起 run 或没挂账（JVM 存量构造点、BaopuRuntime 没 install）＝一个字节不写；
     * · **不连累收尾**：读数出错只出声，绝不把 settle() 带崩——与收工反思同一口径；
     * · **不碰 208**：这里只认偏差账自己的挂载点，DecisionLedger 一个字不沾（C5 红线同款纪律）。
     */
    private fun reportDeviationCount() {
        val runId = roundRunId
        if (runId.isBlank()) return
        val root = DeviationLedger.installedRoot() ?: return
        runCatching {
            // 第三百七十五批：读数行换成 LoopTiming——「偏差 N 条」原样（363 口径不变），
            // 后面接三段时延与缺失数（统计器纯读，不写任何账；见 LoopTiming.kt 文件头）。
            log("抱朴引擎：收工${LoopTiming.reportLine(root, runId)}（run $runId）")
        }.onFailure {
            log("抱朴引擎：偏差账读数没跑成 ${it.javaClass.simpleName}: ${it.message}")
        }
    }

    /**
     * 收工反思（265 R1–R3；判据与四条纪律全在 [ReflectionWiring] 的文件头，这里只说引擎侧两件事）。
     *
     * · **惰性**：没注入人设（JVM 单测的存量构造点）或本轮没起 run ⇒ 一个字节不写、一行日志不出；
     * · **不许连累收尾**：反思自己出错只出声，绝不把 `settle()` 带崩——收尾失败比没反思严重得多。
     *
     * 一轮只调一次：进来先把 `roundRunId` 摘空，同一轮里万一再进一次 `settle()` 也不会重复入账。
     * 结果**不进上下文**（负例③）：这里连返回值都不接，档案与日志就是它全部的出口。
     */
    private fun reflectOnSettled() {
        val pf = personaFiles ?: return
        val runId = roundRunId
        val startedAt = roundStartedAtMs
        roundRunId = ""
        roundStartedAtMs = 0L
        // 第三百八十六批：出处信箱同步摘空（偏差判定都发生在跑轮期间，收工后不许再记给旧轮）。
        DeviationWiring.clearRun()
        // 574：来源信箱同口径摘空（收工后的工具调用拿不到上一轮的消息号——宁空勿猜）。
        TurnSourceWiring.clearTurn()
        if (runId.isBlank()) return
        runCatching {
            ReflectionWiring.of(spillRoot(), pf, db, log).onSettled(runId, startedAt)
        }.onFailure {
            log("抱朴引擎：收工反思没跑成 ${it.javaClass.simpleName}: ${it.message}（这不等于「本轮没得反思」）")
        }
        // 第五百零八批：收工归因（503 §3.4 的「接上」——落点就在收工反思同列，读同一份进化档案）：
        // 「提出→否决」的配对进判决经验账（与学习器同一本账），同一配对由装配壳去重不重记；
        // 档案不存在 ⇒ 空结果，一个字节不写。出错只出声，绝不把 settle() 带崩——与上一段同一口径。
        runCatching {
            AttributionWiring.onSettled(spillRoot())
        }.onFailure {
            log("抱朴引擎：收工归因没跑成 ${it.javaClass.simpleName}: ${it.message}")
        }
    }

    // ── 457：契约三行三处（logcat／日志分文件／run_log 表）────────────────────

    /**
     * 契约一行落两路：运行日志（[log]＝RunLog.log，logcat 镜像＋`filesDir/logs/`
     * 分文件同源）＋ run_log 表一行（[persistContractLine]）。
     * 起单／前置读／收工三行都走这里——少任何一行、少任何一路，457 的门禁都会红。
     */
    private fun contractLine(sessionId: Long, step: Int, line: String) {
        log(line)
        persistContractLine(sessionId, step, line)
    }

    /**
     * run_log 表的契约行（457 判据"三行同进 run_log 表"的落点）：
     * - **state 列＝行文原文**——表里 grep/贴原文都按它（456 A11 就是拿表文 grep `抱朴契约`）；
     * - **tool 恒空串**——步骤卡只读 tool 非空的行（`RUN_LOG_STEPS_SELECT`），契约行不进 UI；
     * - **ok 恒 1、err 恒空**——收工反思的失败账只读 ok=0 的行（ReflectionRunner），契约行不进；
     * - state 的既有消费方（续跑 interruptedStep／AwaitConfirm／BatchCheckpoint）全是精确匹配
     *   或 else 兜底，未知串安全；契约行永远不冒充那些状态字面量。
     */
    private fun persistContractLine(sessionId: Long, step: Int, line: String) {
        val stmt = BaopuSql.insertRunLog(
            sessionId = sessionId,
            step = step,
            state = line,
            model = "",
            tokensIn = 0,
            tokensOut = 0,
            tokensInEst = 0,
            tokensOutEst = 0,
            tool = "",
            ok = true,
            latencyMs = 0,
            err = "",
            createdAt = clock.nowMillis(),
        )
        runCatching { db.write { d -> d.execSQL(stmt.sql, stmt.args) }.get() }
            .onFailure {
                log("抱朴契约：run_log 留痕失败 ${it.javaClass.simpleName}: ${it.message}")
            }
    }

    /** 步迁移 = 一次事务（session.interrupted_step + updated_at + run_log）。返回落库 Future。 */
    private fun persistStep(
        sessionId: Long,
        step: Int,
        state: String,
        err: String = "",
    ): java.util.concurrent.Future<Unit> {
        val rl = BaopuSql.insertRunLog(
            sessionId = sessionId,
            step = step,
            state = state,
            model = provider.model,
            tokensIn = 0,
            tokensOut = 0,
            tokensInEst = 0,
            tokensOutEst = 0,
            tool = "",
            // 有原文 = 这次失败（ok=0）；收尾成功行 ok=1 ⇒ 运维侧能直接按 ok 过滤失败
            ok = err.isEmpty(),
            latencyMs = 0,
            err = err,
            createdAt = clock.nowMillis(),
            // 755：失败收尾行同样当场归因（熔断/中止死在哪一步，收工读数才追得到）；
            // 成功收尾行 null（门只盖失败）。
            stepRef = if (err.isEmpty()) null else stepRefNow(sessionId).wire,
        )
        return db.write { d ->
            d.beginTransaction()
            try {
                val now = clock.nowMillis()
                d.execSQL(
                    "UPDATE session SET updated_at = ?, interrupted_step = ? WHERE id = ?",
                    arrayOf<Any?>(now.toString(), step.toString(), sessionId.toString()),
                )
                d.execSQL(rl.sql, rl.args)
                d.setTransactionSuccessful()
            } finally {
                d.endTransaction()
            }
        }
    }

    /**
     * 读会话级模式（990 ①档；`session.work_mode`，''/无行/读败 ⇒ 空串＝没设过）。
     *
     * 读败不炸轮：这一档拿不到数就是"缺模式信息"——`WorkModeRules.parse('')` 给 null，
     * 判定落③默认 work（保守）。把 IO 异常冒到收尾闸，等于让"模式读数失败"
     * 反过来拦人，与 227「只报 finding 不阻断」同一条纪律。
     */
    private fun readSessionWorkMode(sessionId: Long): String =
        runCatching {
            val stmt = com.example.zhengdao.baopu.BaopuSql.sessionWorkModeSelect(sessionId)
            db.read { d ->
                d.rawQuery(stmt.sql, stmt.args).use { c ->
                    if (c.moveToFirst()) c.getString(0) ?: "" else ""
                }
            }
        }.getOrDefault("")

    // ── 确认制落库（刀 3 A 段；与 run_log 同事务） ────────────────────────

    /**
     * 进 AWAIT_CONFIRM：**一个事务**里写 run_log 的 AwaitConfirm 行 ＋ session 的
     * pending 列（含第四百三十批的出处两列）＋ interrupted_step（派工单 §3.3「同事务写」）。
     *
     * 为什么必须同事务：分成两次写，进程死在中间就会留下「run_log 说在等确认、
     * 却没有 pending 行」的半边状态 ⇒ 重启后卡丢了，那一轮永远等不到人。
     *
     * 出处两格（[runId]／[taskId]，第四百三十批）由内核从出处信箱取好传进来：这一行是
     * 挂起那张卡重启后**唯一还剩的真相**，此刻不落库，恢复卡的处置行就永远拿不到号。
     * 空串 ⇒ 库里落 NULL（没出处就是没出处，不写空串占位）。
     *
     * 先落库、再切状态（[settle] 的同一条纪律：反了会让 UI 闪到旧状态）。
     */
    private fun enterAwaitConfirm(
        sessionId: Long,
        step: Int,
        tool: String,
        argsJson: String,
        at: Long,
        runId: String,
        taskId: String,
    ) {
        val rl = BaopuSql.insertRunLog(
            sessionId = sessionId,
            step = step,
            state = "AwaitConfirm",
            model = provider.model,
            tokensIn = 0,
            tokensOut = 0,
            tokensInEst = 0,
            tokensOutEst = 0,
            tool = tool,
            ok = true,
            latencyMs = 0,
            err = "",
            createdAt = at,
        )
        // 2026-11-05（L1）：此处原为 `val pend = …`，全函数无引用（死变量）；保留副作用调用。
        // 430：签名加出处两列（空白由 savePending 内部绑 NULL）。
        BaopuSql.savePending(sessionId, tool, argsJson, at, runId, taskId)
        runCatching {
            db.write { d ->
                d.beginTransaction()
                try {
                    d.execSQL(
                        "UPDATE session SET updated_at = ?, interrupted_step = ?, " +
                            "pending_tool = ?, pending_args = ?, pending_at = ?, " +
                            "pending_run_id = ?, pending_task_id = ? WHERE id = ?",
                        arrayOf<Any?>(
                            at.toString(), step.toString(), tool, argsJson, at.toString(),
                            // 出处两格：空白绑 NULL（与 [BaopuSql.savePending]／clearPending 同一
                            // 条纪律——没出处就是没出处，不许留一个空串让读的人以为有号是空的）。
                            runId.takeIf { it.isNotBlank() }, taskId.takeIf { it.isNotBlank() },
                            sessionId.toString(),
                        ),
                    )
                    d.execSQL(rl.sql, rl.args)
                    d.setTransactionSuccessful()
                } finally {
                    d.endTransaction()
                }
            }.get() // 等真落库（与 settle 同纪律：Future 不 get 等于没写）
        }.onFailure { log("抱朴引擎：AwaitConfirm 落库失败 ${it.javaClass.simpleName}: ${it.message}") }
        _state.value = RunState.AWAIT_CONFIRM
    }

    /** 那张卡原本挂在第几步（恢复执行时接着这一步记；没有 AwaitConfirm 行 ⇒ 0）。 */
    private fun awaitConfirmStepOf(sessionId: Long): Int = db.read { d ->
        d.rawQuery(
            "SELECT COALESCE(MAX(step), 0) FROM run_log WHERE session_id = ? AND state = 'AwaitConfirm'",
            arrayOf(sessionId.toString()),
        ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
    }

    /**
     * 把一轮的用量读数更新进 run_log（J13；派工单 12.2 第 1 条，B 段交接项）。
     *
     * **时序硬约束**：必须在本 step 的 Acting 行插入**之前**调——
     * [BaopuSql.updateRunLogUsage] 取该 (session, step) 最新一行做 UPDATE。
     * usage = null（服务端没给）⇒ 直接跳过：不写半行空话（「没测到不编数」），
     * 也**不会**往 `tokens_in/out` 这些 NOT NULL 列绑 null（SQL 层只 SET 有读数的列）。
     */
    private fun persistUsage(sessionId: Long, step: Int, usage: LlmUsage?) {
        // 第八十七批 R1：读数先记进轨迹的内存态（这一步稍后 settle 时一起落行）。
        // 放在两道 `?: return` **之前**：没读到也要让「这一步用了多少」有个明确的 0，
        // 而不是等 settle 时才发现压根没记（那样只能编数）。
        trace.noteUsage(step, usage)
        // 189 §1.2：run 级 token 累计（段复盘日志的读数；prompt+completion，缺的算 0）。
        // 记在轨迹之后、两道 `?: return` 之前——读数没落库也要进累计（账面从宽）。
        usage?.let { u -> runTokens += (u.promptTokens ?: 0).toLong() + (u.completionTokens ?: 0).toLong() }
        val readings = usage ?: return
        val stmt = BaopuSql.updateRunLogUsage(sessionId, step, readings) ?: return
        runCatching { db.write { d -> d.execSQL(stmt.sql, stmt.args) }.get() }
            .onFailure { log("抱朴引擎：usage 落库失败 ${it.javaClass.simpleName}: ${it.message}") }
        // 第三十八批 A 段：同一处把这步的读数透给壳层（派工单 §1.1「别另起一条链」）。
        // 两道 `?: return` 已经把「没读到」的都在上面拦掉了：usage 为 null、或五列
        // 全空 ⇒ stmt 为 null ⇒ **不回调**（判据 A3 的「没有读数就不加这一条」，
        // 引擎侧才是源头）。elapsedMs 的口径见 [stepStartedAtMs]；负数 = 未知。
        onUsage?.invoke(
            BaopuUsageStep(
                step = step,
                usage = readings,
                elapsedMs = if (stepStartedAtMs == 0L) -1L else clock.nowMillis() - stepStartedAtMs,
            ),
        )
    }

    // ── 第二百三十七批 A/B/C：失败到线后的「先换再问」梯子 ＋ 求助卡 ＋ 聚合一句 ──
    //
    // 派工单把判据全放 [ToolFallback]（纯函数、JVM 直测），这里只剩四件事：
    // 记账（[ladderCounters]／[ladderAttempts]／[FailureAuditLog]）、动手（一次
    // `pipeline.execute` 或一句回灌）、弹卡（复用 203 的阻塞口 [askUser]／[askGroup]，
    // 不新造第二套卡机制）、收尾（梯子没出路时照 87 批停轮，文案换成「没做成」的实话）。
    // 三条红线在这一段的形状：① 引擎只**重跑已注册的工具**，且只重跑免确认＋只读＋R0/R1
    // 的目标（[ToolFallback.autoRunnable]），执行前闸在人手里的两件（计划结构、截图授权）
    // 一律不代跑；② 开能力只发一次 `capabilities(enable=[组])`，落不落授权由 97 批御批卡
    // 决定；③ 草稿技能只记一条 208 账＋一句历史，不 bumpUses、不 promote。

    /**
     * 三级梯子的分派（87 批「到线就停」那个位置换成这里）。
     *
     * @return 梯子自己的流向；CONTINUE＝还有一步可走，STOP_RUN＝没出路（如实收尾）
     */
    private fun fallbackLadder(
        sessionId: Long,
        step: Int,
        call: ToolCall?,
        tool: String,
        error: String,
        kind: FailureKind,
        advice: ToolRepairAdvice,
        history: MutableList<HistoryMessage>,
    ): ToolResultFlow {
        val facts = FailureFacts(call, tool, error, kind, advice, ladderAttempts.toList())
        val plan = ToolFallback.ladder(facts, ladderCounters, registry, sessionId, ladderDrafts())
        return when (plan) {
            is LadderPlan.RetryArgs -> {
                ladderCounters = ladderCounters.markStage1()
                ladderAttempts += "①同工具换参数：${plan.why}"
                val target = ToolCall("tf1-${clock.nowMillis()}", plan.tool, plan.args)
                if (plan.autoRun && !ladderGateHeldByUser(plan.tool)) {
                    auditFailure(facts, "①", "换参数重跑：${plan.why}", com.example.zhengdao.baopu.DecisionActor.MODEL)
                    rerunOnce(sessionId, step, facts, target, history)
                } else {
                    instructLadder(
                        sessionId,
                        facts,
                        "①",
                        "同一个目标只许再试一次，参数按建议改成 ${plan.args}（原因：${plan.why}）；" +
                            "跑不跑由你决定，不许拿原参数再撞。",
                        history,
                    )
                }
            }

            is LadderPlan.SwapTool -> {
                ladderCounters = ladderCounters.markStage2()
                ladderAttempts += "②换等价工具：${plan.from}→${plan.to}"
                val target = ToolCall("tf2-${clock.nowMillis()}", plan.to, plan.args)
                if (plan.autoRun && !ladderGateHeldByUser(plan.to)) {
                    auditFailure(facts, "②", "${plan.from}→${plan.to}", com.example.zhengdao.baopu.DecisionActor.MODEL)
                    rerunOnce(sessionId, step, facts, target, history)
                } else {
                    instructLadder(sessionId, facts, "②", ToolFeedback.swapNote(plan.from, plan.to), history)
                }
            }

            is LadderPlan.InstructRetry -> {
                ladderCounters = if (plan.stage == "②") ladderCounters.markStage2() else ladderCounters.markStage1()
                ladderAttempts += "${plan.stage}${plan.note}"
                instructLadder(sessionId, facts, plan.stage, plan.note, history)
            }

            is LadderPlan.Help -> helpStep(sessionId, step, facts, plan.card, history)

            is LadderPlan.Stop -> stopLadder(sessionId, step, facts, plan.line, history)
        }
    }

    /** 草稿技能候选（②的输入）。扫盘失败就当没有草稿——梯子照走，不为一本目录炸掉一轮。 */
    private fun ladderDrafts(): List<FallbackDraft> =
        runCatching { ToolFallback.draftsFor(spillRoot()) }.getOrDefault(emptyList())

    /**
     * 执行前闸**在人手里**的那两件：计划结构变更卡（140）与截图授权卡（177）。
     *
     * 它们不在 [ToolSpec.permission] 里（两件都是 FREE，闸是引擎侧加的），所以
     * [ToolFallback.autoRunnable] 判不出——梯子必须自己认账：代跑等于替用户点同意。
     */
    private fun ladderGateHeldByUser(tool: String): Boolean =
        tool == PlanTool.NAME || tool == BrowserTools.NAME_SCREENSHOT

    /** ①②的「不可自动执行」形态：下达**唯一一次**指令，真重跑仍由模型决定。 */
    private fun instructLadder(
        sessionId: Long,
        facts: FailureFacts,
        stage: String,
        note: String,
        history: MutableList<HistoryMessage>,
    ): ToolResultFlow {
        auditFailure(facts, stage, "回灌指令：$note", com.example.zhengdao.baopu.DecisionActor.MODEL)
        injectLadderNote(sessionId, "降级梯子 $stage（只此一次）：$note", history)
        return ToolResultFlow.CONTINUE
    }

    /**
     * ①②的「引擎自己再跑一次」：只读＋免确认＋R0/R1 才走到这里（[ToolFallback.autoRunnable]）。
     *
     * 结果**不进** [handleToolResult]：那条路会再涨一次 consecutiveToolFailures、再下一层梯子
     * （一次失败套两张卡），而这一支的语义是「只此一次」。所以只记轨迹＋按同形形状回灌。
     */
    private fun rerunOnce(
        sessionId: Long,
        step: Int,
        facts: FailureFacts,
        attempt: ToolCall,
        history: MutableList<HistoryMessage>,
    ): ToolResultFlow {
        val startedAt = clock.nowMillis()
        val outcome = pipeline.execute(attempt) { name, text -> writeSpill(sessionId, name, text) }
        trace.noteTool(
            step = step,
            tool = attempt.name,
            args = attempt.arguments,
            startedAtMs = startedAt,
            status = traceStatusOf(outcome),
            failureKind = traceFailureOf(outcome),
        )
        val ok = settleAttemptOutcome(sessionId, step, attempt, outcome, history)
        if (ok) consecutiveToolFailures = 0
        return ToolResultFlow.CONTINUE
    }

    /**
     * 一次梯子动手的结果记账＋回灌，形状与 [handleToolResult] 逐字同（Done 用已围栏原文，
     * 失败/被拒先落原文、回灌时套围栏）。
     *
     * @return 这次重跑成没成
     */
    private fun settleAttemptOutcome(
        sessionId: Long,
        step: Int,
        attempt: ToolCall,
        outcome: GuardPipeline.Result,
        history: MutableList<HistoryMessage>,
    ): Boolean {
        // 这里用 if/else 而不是 `when (outcome) { is …Done -> … }`：`is GuardPipeline.Result.Done ->`
        // 这串原文是 220 批 C2 门禁（[com.example.zhengdao.ui.baopu.BaopuArtifactShelfTest]）
        // 按 indexOf 找「记账只发生在真写成功那一支」的锚点，本文件里它必须**只出现在
        // handleToolResult 那一处**；梯子这边多写一份，那条门禁就会把锚点认在这里。
        val done = outcome as? GuardPipeline.Result.Done
        val text = if (done != null) {
            done.wrapped
        } else if (outcome is GuardPipeline.Result.Failed) {
            "失败：${outcome.error}"
        } else if (outcome is GuardPipeline.Result.Rejected) {
            "被拒：${outcome.reason}"
        } else {
            "没执行：目标要用户确认，降级梯子不代批。"
        }
        persistToolExchange(sessionId, step, attempt.name, text)
        history += HistoryMessage(
            "local-tool-${System.nanoTime()}",
            HistoryMessage.ROLE_ASSISTANT,
            if (done != null) {
                text
            } else {
                DataFence.wrap(attempt.name, clock.nowMillis(), text)
            },
        )
        return done != null
    }

    /**
     * ③：弹一张求助卡（§2 四个可点选项），按用户点的那一项分派。
     *
     * 进这里就先置 `helpIssued`（[ToolFallback.ladder] 之后只给 [LadderPlan.Stop]）——
     * 「同一轮最多一张」不靠自觉。没人点（超时/忽略）⇒ 本轮结束并如实说「没做成」。
     */
    private fun helpStep(
        sessionId: Long,
        step: Int,
        facts: FailureFacts,
        card: HelpCardSpec,
        history: MutableList<HistoryMessage>,
    ): ToolResultFlow {
        ladderCounters = ladderCounters.markHelp()
        ladderAttempts += "③停下问人"
        auditFailure(facts, "③", "弹求助卡", com.example.zhengdao.baopu.DecisionActor.MODEL)
        ToolHelpPending = card
        val picked = try {
            askUser(card.toAskRequest())
        } finally {
            ToolHelpPending = null
        }
        if (picked == null) {
            val line = ToolFeedback.ignoredLine(facts.tool)
            auditFailure(facts, "③", "这张卡没人点", com.example.zhengdao.baopu.DecisionActor.USER)
            return stopLadder(sessionId, step, facts, line, history)
        }
        auditFailure(facts, "③", "用户选了「${picked.label}」", com.example.zhengdao.baopu.DecisionActor.USER)
        return dispatchHelpOption(sessionId, step, facts, card, picked, history)
    }

    /** 卡上那一项点下去之后做什么（四个出口，没有一个越过人）。 */
    private fun dispatchHelpOption(
        sessionId: Long,
        step: Int,
        facts: FailureFacts,
        card: HelpCardSpec,
        picked: AskUserOption,
        history: MutableList<HistoryMessage>,
    ): ToolResultFlow = when {
        // ①开能力：引擎只发一次 capabilities(enable=[组])——同意与否在 97 批那张御批卡里
        picked.id.startsWith(ToolFeedback.OPTION_GROUP_PREFIX) -> {
            val groupKey = picked.id.removePrefix(ToolFeedback.OPTION_GROUP_PREFIX)
            val enableCall = ToolFallback.groupEnableCall(groupKey, "tf-enable-$groupKey")
            val enableOutcome = pipeline.execute(enableCall) { name, text -> writeSpill(sessionId, name, text) }
            settleAttemptOutcome(sessionId, step, enableCall, enableOutcome, history)
            injectLadderNote(sessionId, ToolFeedback.groupAskedLine(groupKey), history)
            ToolResultFlow.CONTINUE
        }
        // ②只本次允许草稿技能：208 记一条**不可回滚**的账＋历史一句；uses 不变、不转正
        picked.id.startsWith(ToolFeedback.OPTION_DRAFT_PREFIX) -> {
            val skill = picked.id.removePrefix(ToolFeedback.OPTION_DRAFT_PREFIX)
            val draft = ladderDrafts().firstOrNull { it.name == skill }
            val uses = draft?.uses ?: 0
            val wrote = com.example.zhengdao.baopu.DecisionLedger.record(
                ToolFallback.draftAllowedRecord(skill, uses, sessionId, clock.nowMillis()),
            ) != null
            if (!wrote) log("抱朴引擎：②的 208 账没落上（本次允许仍只在历史里生效一句）")
            injectLadderNote(
                sessionId,
                ToolFallback.draftAllowedNote(skill, uses, draft?.scenario ?: card.evidence),
                history,
            )
            ToolResultFlow.CONTINUE
        }
        // ③先做技能：演示是用户的动作，引擎既不做观察也不编一条假技能硬跑 ⇒ 本轮如实停
        picked.id == ToolFeedback.OPTION_MAKE_SKILL -> {
            stopLadder(
                sessionId,
                step,
                facts,
                "你选了「先做一个技能再执行」：这一步停下，等你在玄览里演示完（235 观察/示教）再叫我。" +
                    "本轮不编技能、不硬跑——没有技能就是没做成。",
                history,
            )
        }
        // ④告诉我该怎么做：203 的多问卡（≤3 问、每问带证据），答完原样交回模型。
        // 这一组是用户在帮扶卡上亲自点的「问我」⇒ 必问档：调解器无权压（406 让步格）。
        picked.id == ToolFeedback.OPTION_ASK -> {
            val answers = askGroup(card.questionCardRequest(), viaUserChoice = true)
            val line = ToolFeedback.helpFeedback(card, picked.label) + "\n" +
                ToolFeedback.answersLine(answers ?: emptyMap())
            injectLadderNote(sessionId, line, history)
            if (answers.isNullOrEmpty()) {
                auditFailure(facts, "④", "提问卡没人答", com.example.zhengdao.baopu.DecisionActor.USER)
                stopLadder(sessionId, step, facts, ToolFeedback.ignoredLine(facts.tool), history)
            } else {
                auditFailure(facts, "④", "用户口述了做法", com.example.zhengdao.baopu.DecisionActor.USER)
                ToolResultFlow.CONTINUE
            }
        }

        else -> stopLadder(sessionId, step, facts, ToolFeedback.stoppedLine(facts.tool), history)
    }

    /** 梯子的终点：如实收尾（沿用 87 批的停轮语义，只把文案换成「没做成」那句实话）。 */
    private fun stopLadder(
        sessionId: Long,
        step: Int,
        facts: FailureFacts,
        line: String,
        history: MutableList<HistoryMessage>,
    ): ToolResultFlow {
        // 1521 R1：真失败收尾出口按 710 三行模板落一份失败报告（只记日志，不改既有
        // notice／回灌／settle 语义）。模板的 fromFailure 由此在真失败出口被真实调用。
        logConductFailureReport(step, facts, line)
        injectLadderNote(sessionId, line, history)
        _notice.value = line
        settle(sessionId, step, RunState.ABORTED, "Aborted")
        onEvent?.invoke(EngineEvent.AskUser(line))
        log("抱朴引擎：梯子收尾（${facts.tool}）：$line")
        return ToolResultFlow.STOP_RUN
    }

    /**
     * 1521 R1 · 710 失败报告模板的真失败出口：梯子耗尽、如实收尾时调用
     * [com.example.zhengdao.baopu.conduct.FailureReportRules.fromFailure]，把真实失败事实
     * 渲染成三行（做了什么／卡在哪（证据）／下一步或需要你什么）并记日志。
     *
     * 只用日志承载：既有 [line]、notice、回灌、settle 与授权/三态一个字节不动（R4「只 warn 不拦」）。
     */
    private fun logConductFailureReport(step: Int, facts: FailureFacts, next: String) {
        runCatching {
            val attempt = com.example.zhengdao.baopu.conduct.ConductObserver.attemptOf(
                step = step,
                tool = facts.tool,
                arguments = facts.call?.arguments,
                outcome = com.example.zhengdao.baopu.conduct.ConductOutcome.FAILED,
            ) ?: com.example.zhengdao.baopu.conduct.ConductAttempt(
                step = step,
                tool = facts.tool,
                intentKey = "",
                argsKey = "",
                outcome = com.example.zhengdao.baopu.conduct.ConductOutcome.FAILED,
            )
            val report = com.example.zhengdao.baopu.conduct.FailureReportRules.fromFailure(
                done = "第 $step 步调用「${facts.tool}」",
                attempt = attempt,
                evidence = facts.error.ifBlank { facts.attempts.lastOrNull().orEmpty() },
                next = next.replace('\n', ' '),
            )
            val problems = com.example.zhengdao.baopu.conduct.FailureReportRules.check(report)
            log(report)
            if (problems.isNotEmpty()) {
                log("${com.example.zhengdao.baopu.conduct.ConductWarning.LOG_TAG} 失败报告自检：" +
                    problems.joinToString("；"))
            }
        }.onFailure {
            log("抱朴引擎：品行失败报告落日志失败（已忽略，不影响收尾）：${it.javaClass.simpleName}")
        }
    }

    /** 一句引擎的话：既落库（刷新后看得见），也进在途历史（模型下一轮看得见）。 */
    private fun injectLadderNote(sessionId: Long, text: String, history: MutableList<HistoryMessage>) {
        persistAssistantMessage(sessionId, text)
        history += HistoryMessage("local-note-${System.nanoTime()}", HistoryMessage.ROLE_ASSISTANT, text)
    }

    /**
     * 一行明细落 [FailureAuditLog]（§2.6），顺手算 §3 那句聚合。
     *
     * 明细**只进盘**：卡面与回灌都只读 [ToolFallback.auditBrief] 那一句聚合，
     * 所以「审计明细进模型上下文」这条在本函数与 [ToolFeedback.feedbackForModel] 的
     * 签名层都写不出来（另有源码闸钉着）。
     */
    private fun auditFailure(
        facts: FailureFacts,
        stage: String,
        outcome: String,
        actor: com.example.zhengdao.baopu.DecisionActor,
    ) {
        val group = registry.find(facts.tool)?.group ?: ToolGroup.CORE
        val now = clock.nowMillis()
        FailureAuditLog.append(
            FailureAuditLog.row(
                tool = facts.tool,
                group = group,
                stage = stage,
                risk = ToolFallback.riskBrief(facts),
                actor = actor,
                outcome = outcome,
                evidence = facts.error.ifBlank { ToolFallback.targetOf(facts) },
                atMs = now,
            ),
        )
        // §3：同能力/同技能近 7 天 ≥3 次 ⇒ 页面顶部一行（不弹窗、不中断、不替人决定）。
        // 停轮那句更具体，所以收尾路径（stopLadder）在它之后才覆盖。
        ToolFallback.aggregateLine(
            tool = facts.tool,
            group = group,
            rows = FailureAuditLog.readAll(),
            nowMs = now,
        )?.let { _notice.value = it }
    }

    // ── 工具结果处理（在线路径与批准路径共用：回灌、历史、可见卡同形） ──────

    /** 一次工具结果的流向（调用方据此决定：继续 / 终止本轮 / 整轮停下）。 */
    private enum class ToolResultFlow { CONTINUE, TERMINATE_ROUND, STOP_RUN }

    /**
     * 处理一个工具执行结果（在线直行 与 批准后执行 共用同一函数 ⇒ 两条路径
     * 回灌给模型的东西**逐字节同形**——模型对不上账的根源就是两处写法漂移）。
     *
     * @param history 调用方的在途历史（就地追加；恢复路径传一次性空表）
     * @return 见 [ToolResultFlow]
     */
    private fun handleToolResult(
        sessionId: Long,
        step: Int,
        result: GuardPipeline.Result,
        history: MutableList<HistoryMessage>,
    ): ToolResultFlow = when (result) {
        is GuardPipeline.Result.Done -> {
            consecutiveToolFailures = 0
            noteConductAttempt(step, result.call, com.example.zhengdao.baopu.conduct.ConductOutcome.OK)
            // 软档（140）：update_plan 真成功才算「更新了计划」（被卡拦下的走 Failed）。
            if (result.call.name == PlanTool.NAME) planUpdatedInStep = true
            // 收尾闸记账：只记真写成功的调用（失败/被拒不算产物）
            val touchedPaths = VerifyTargets.pathsOf(result.call.name, result.call.arguments)
            touchedPaths.forEach { verifyTouched += it }
            // 227 §0.5：答案自检的「表」＝本轮所有成功工具结果的原文（不落盘）。
            AnswerGate.appendGround(roundToolText, result.wrapped)
            // 第三十八批 B 段：产物行就记账在这里——与收尾闸同一个源头（只有真写
            // 成功的才进来），失败走 Failed、被闸拦下走 Rejected，两个都不到这一行。
            publishRoundArtifacts()
            // 第三十八批 §9.1：抽屉「产物区」那本台账也记在这一行——与产物行同一个源头
            // （只有真写成功的才走到这里：失败走 Failed、被闸拦下走 Rejected，两条都不到
            // 这一行），所以判据 C2「写失败/被拒不记」靠的是**分支归属**，不是额外判断。
            persistArtifactLedger(sessionId, touchedPaths)
            // 只有**真写成功**的调用才算「学到」：被保护闸拦下的走 Rejected 分支、失败的走
            // Failed 分支，两个都不记信号 ⇒ 进不了「这次学到」卡（用户 2026-10-19 口径）。
            // 信号内容怎么取由 [SkillRefine.learnDetailFor] 一处决定（第一百零七批·EVO-D2）：
            // 技能类拿不到路径时用**技能名**，连名字都没有就不出信号——不许拿工具名兜底，
            // 否则会推出 `write-skill` 这种没有场景的垃圾技能。
            SkillRefine.signalKindFor(result.call.name)?.let { kind ->
                val skillName = result.call.arguments.optString("name")
                SkillRefine.learnDetailFor(kind, result.call.name, touchedPaths, skillName)?.let { detail ->
                    learnSignals += SkillRefine.LearnSignal(kind, detail)
                }
            }
            persistToolExchange(sessionId, step, result.call.name, result.wrapped)
            // 682：真跑成的一步记进本轮读数（收工用它认「这单算哪类任务」）。
            noteRoundToolRow(result.call, result.wrapped)
            // 189 §1.3：本步工具结果的稳定内容哈希入账（围栏前算的，见 Result.Done）；
            // 步末 [accountNoProgress] 统一取哈希比对。空 = 非 finish 产的结果，不参与。
            result.contentHash.takeIf { it.isNotEmpty() }?.let { stepResultTexts += it }
            onEvent?.invoke(
                EngineEvent.ToolCallVisible(result.call.name, toolSummary(result.call, result.wrapped), true),
            )
            // 2026-10-19（用户报「打完一步不打勾」）：普通工具结果后面附一句计划提醒。
            // 只进**模型可见的历史**，不进 UI 的工具卡（卡片仍显示工具原文）。
            val planHint = if (result.call.name != "update_plan") planController.reminderLine() else null
            // 第一百七十七批：工具产出的图（浏览器截图）在这里收口——能不能进模型由通道
            // 能力决定（provider.vision 为假就只给路径＋指向 snapshot，不读盘不上送）。
            val shotNote = adoptToolImages(result)
            val extraNote = listOfNotNull(shotNote, planHint).joinToString("\n\n")
            // 214 §3：编排开 ⇒ 本批只收口、不逐条回灌（批末尾合成一条编号文本）。
            // 关掉时 batch 恒 null ⇒ 下面这条历史与今天逐字相同。
            if (batch == null) {
                history += HistoryMessage(
                    "local-tool-${System.nanoTime()}",
                    HistoryMessage.ROLE_ASSISTANT,
                    if (extraNote.isEmpty()) result.wrapped else result.wrapped + "\n\n" + extraNote,
                )
            } else {
                batch?.recordDone(
                    result.call,
                    if (extraNote.isEmpty()) result.wrapped else result.wrapped + "\n\n" + extraNote,
                )
            }
            ToolResultFlow.CONTINUE
        }

        is GuardPipeline.Result.Failed -> {
            consecutiveToolFailures++
            noteConductAttempt(step, result.call, com.example.zhengdao.baopu.conduct.ConductOutcome.FAILED)
            val name = result.call?.name ?: "tool"
            // 第八十七批 R2：工具失败也归统一策略——**工具超时单独一类**（它不是通道坏，
            // 第五十四批 P1-2 的同一条教训：一次工具报错不该把整轮判成网络故障）。
            val kind = FailurePolicy.classifyTool(result.error)
            val action = FailurePolicy.decide(
                kind = kind,
                attempt = consecutiveToolFailures,
                fallbackAvailable = false, // 工具坏了换通道没用（不是通道的事）
            )
            // 第一百一十五批：先给出**可读的归因/建议**（只生成、只记日志，不执行）。
            // 建议文本随失败原文一起回灌（模型据此决定下一步），执行权仍在模型/用户手里。
            val repair = ToolFailureAdvisor.advise(
                ToolFailureEvidence(
                    toolName = name,
                    errorText = result.error,
                    arguments = result.call?.arguments,
                    failureKind = kind,
                ),
            )
            log(ToolFailureAdvisor.auditLine(repair, result.error))
            val failureText = "失败：${result.error}\n${repair.feedbackSuffix()}"
            persistToolExchange(sessionId, step, name, failureText)
            // 189 §1.3：反复失败同样是「无新信息」——失败原文的哈希也入账
            result.contentHash.takeIf { it.isNotEmpty() }?.let { stepResultTexts += it }
            onEvent?.invoke(EngineEvent.ToolCallVisible(name, failureText, false))
            // 214 §3：编排开 ⇒ 结局进批回灌；关掉时逐条围栏回灌（原文不变）。
            if (batch == null) {
                history += HistoryMessage(
                    "local-tool-${System.nanoTime()}",
                    HistoryMessage.ROLE_ASSISTANT,
                    DataFence.wrap(name, clock.nowMillis(), failureText),
                )
            } else {
                batch?.recordFailed(result.call, failureText)
            }
            if (action is FailureAction.Retry) {
                // Retry 在这里的语义＝「回灌错误原文、让模型自己看着办」（与坏参数同款）：
                // 工具层没有「偷偷再跑一次」这回事——真重跑决定权在模型，不在引擎。
                ToolResultFlow.CONTINUE
            } else if (batch == null) {
                // 第二百三十七批 A：到线不再直接停——先走「先换再问」三级梯子
                // （判据在 [ToolFallback]，这里只动手）。梯子没出路时仍落到下面那句停轮。
                fallbackLadder(sessionId, step, result.call, name, result.error, kind, repair, history)
            } else {
                // 214 §3：编排开时批自己收尾（每条调用都要有结局），不叠梯子。
                val msg = "工具连续失败 ${consecutiveToolFailures} 次，已停下。" +
                    "换个说法或换个文件再试（不许硬试）。"
                _notice.value = msg
                settle(sessionId, step, RunState.ABORTED, "Aborted")
                onEvent?.invoke(EngineEvent.AskUser(msg))
                ToolResultFlow.STOP_RUN
            }
        }

        is GuardPipeline.Result.Rejected -> {
            // 越界/权限 ⇒ 终止本轮（§8）：回灌理由让模型知道边界，本轮到此
            // **不记进「这次学到」的信号**——被保护闸拦下的写尝试不算学到，不许进卡。
            noteConductAttempt(step, result.call, com.example.zhengdao.baopu.conduct.ConductOutcome.REJECTED)
            val name = result.call?.name ?: "tool"
            // 第一百一十五批：被拒不等于可重试——建议层只负责把「该找用户」说清楚。
            val repair = ToolFailureAdvisor.advise(
                ToolFailureEvidence(
                    toolName = name,
                    errorText = result.reason,
                    arguments = result.call?.arguments,
                ),
            )
            log(ToolFailureAdvisor.auditLine(repair, result.reason))
            val rejectedText = "被拒：${result.reason}\n${repair.feedbackSuffix()}"
            persistToolExchange(sessionId, step, name, rejectedText)
            // 189 §1.3：被拒也入账（模型反复撞同一堵墙也是打转）
            result.contentHash.takeIf { it.isNotEmpty() }?.let { stepResultTexts += it }
            onEvent?.invoke(EngineEvent.ToolCallVisible(name, rejectedText, false))
            // 214 §3：被拒是「失败」结局（本批不再执行后面的调用，但每个调用都要有结局）。
            if (batch == null) {
                history += HistoryMessage(
                    "local-tool-${System.nanoTime()}",
                    HistoryMessage.ROLE_ASSISTANT,
                    DataFence.wrap(name, clock.nowMillis(), rejectedText),
                )
            } else {
                batch?.recordRejected(result.call, rejectedText)
            }
            // 第二百三十七批 §5 场景①：模型撞在「这一组没解锁」上（59 批那句桩文案）。
            // 看不见工具这件事只有人能解（开关在他手里），所以它就是③的形状——
            // 卡上的①只**申请**，授权仍走 97 批御批卡。被用户在设置里关掉的组不弹：
            // 卡上给不出①，而拒绝原文已经把「被关了、我解不开」说尽了。
            if (batch == null && ToolFallback.isGroupLockedRejection(result.reason) &&
                !ladderCounters.helpIssued
            ) {
                val lockedFacts = FailureFacts(
                    call = result.call,
                    tool = name,
                    error = result.reason,
                    kind = FailurePolicy.classifyTool(result.reason),
                    advice = repair,
                    attempts = ladderAttempts.toList(),
                )
                helpStep(
                    sessionId,
                    step,
                    lockedFacts,
                    ToolFallback.helpCard(lockedFacts, registry, sessionId, ladderDrafts()),
                    history,
                )
            } else {
                ToolResultFlow.TERMINATE_ROUND
            }
        }

        is GuardPipeline.Result.NeedsConfirm -> {
            // 在线路径的 NeedsConfirm 由调用方先处理（挂起出卡）；走到这里说明
            // 有人拿未经批准的路径调了本函数（负例演练①的靶心）⇒ 记日志、不执行。
            log("抱朴引擎：handleToolResult 收到未经批准的 NeedsConfirm（${result.call.name}），已拒")
            ToolResultFlow.STOP_RUN
        }
    }

    // ── 第九十二批：工具调度的两条路（读并行 / 串行含确认卡） ────────────────

    /** 这个调用走哪条 lane（纯判据在 [ToolScheduling.laneOf]；这里只做一次注册表查询）。 */
    private fun laneOfCall(call: ToolCall): ToolLane = ToolScheduling.laneOf(registry.find(call.name))

    /** 这个调用的单工具时限（与管线第 ④ 段用的是**同一个数**：`ToolSpec.timeoutMs`）。 */
    private fun timeoutOfCall(call: ToolCall): Long =
        registry.find(call.name)?.timeoutMs ?: ToolTimeout.FILE_MS

    /**
     * 一个工具结果的收口（轨迹 ＋ 回灌/历史/可见卡）。
     *
     * 串行路与并行段**共用这一个函数** ⇒ 两条路径记的东西逐字节同形
     * （第八十七批 trace 的 ACT 行不会因为走了哪条 lane 而长成两个样子）。
     *
     * @param startedAtMs 实测起点；`0` = 未测（等用户点批准的那段不算工具耗时）
     */
    private fun handleResultAndTrace(
        sessionId: Long,
        step: Int,
        call: ToolCall,
        result: GuardPipeline.Result,
        history: MutableList<HistoryMessage>,
        startedAtMs: Long,
        endedAtMs: Long = clock.nowMillis(),
    ): ToolResultFlow {
        trace.noteTool(
            step = step,
            tool = call.name,
            args = call.arguments,
            startedAtMs = startedAtMs,
            endedAtMs = endedAtMs,
            status = traceStatusOf(result),
            failureKind = traceFailureOf(result),
        )
        return handleToolResult(sessionId, step, result, history)
    }

    /** 停止信号落在**执行前**：这次调用没执行，如实记一行 CANCELLED（批里剩下的不再记）。 */
    private fun abortBeforeCall(sessionId: Long, step: Int, call: ToolCall) {
        trace.noteTool(
            step = step,
            tool = call.name,
            args = call.arguments,
            startedAtMs = 0L,
            status = TraceStatus.CANCELLED,
            failureKind = FailureKind.CANCELLED,
        )
        settle(sessionId, step, RunState.ABORTED, "Aborted")
    }

    /**
     * 一个工具调用的**串行**处理（含确认卡）：第九十二批从工具批循环里整段抽出，
     * **行为逐字不变**——确认卡仍在执行前出、批准后只跳第 ③ 段（`executeApproved`）、
     * 拒绝/超时/放弃仍按原样收尾。抽出来只是让并行的读段能走另一条路，
     * 而不是让两种语义挤在一个 for 里互相将就。
     */
    private fun handleSerialCall(
        sessionId: Long,
        step: Int,
        call: ToolCall,
        history: MutableList<HistoryMessage>,
    ): ToolResultFlow {
        // 出卡前的第一道闸链（347① 军令状组合闸 ＋ 378③ 闲聊弹卡闸，判定域不相交、
        // 短路求并；收进一个出口 dispatch，handleSerialCall 的复杂度不增——detekt 引擎区
        // 预算只降不升）。378③ 的判态走 :policy 的 TaskModeBoundary.classify（本单只调
        // 判定，词表一个字没动）；同意卡/军令状卡/求助卡走各自出口不经本闸，一张都不拦。
        // 接线点报备 379：MediatorWiring 归 379，弹卡判态的生产位置在本闸（闸链首位）——
        // 379 接免打扰时段闸时与本闸**串联**（先判态、再问时段），不是二选一。
        preExecutionGate(call)?.let { blocked ->
            return handleResultAndTrace(sessionId, step, call, blocked, history, 0L)
        }
        // 第三百四十三批尾巴①：范围变更卡——立状之后用户一句话改约（改一下/加一项/
        // 删一项）走 amend 三条正路，**不新开单**。位置在 140 计划变更卡之前：批了 ⇒
        // authorizeNextChange 放行，140 卡不再为同一件事重复问；没批 ⇒ 本次不执行。
        amendGate(call)?.let { blocked ->
            return handleResultAndTrace(sessionId, step, call, blocked, history, 0L)
        }
        // 软档（140）：计划结构变更必须在真执行前过用户那张卡。被拒 ⇒ 本次调用
        // 不执行、不落库，失败原文回灌给模型；等人耗时不计进工具耗时（传 0）。
        planChangeGate(call)?.let { blocked ->
            return handleResultAndTrace(sessionId, step, call, blocked, history, 0L)
        }
        // 第一百七十七批：截图前的授权闸（会话首次确认＋敏感页每次问）。
        // 位置与 planChangeGate 同：**真执行之前**——不批就一个字节不截、不落盘。
        screenshotGate(call, sessionId)?.let { blocked ->
            return handleResultAndTrace(sessionId, step, call, blocked, history, 0L)
        }
        // 第二百六十二批：切屏征询闸（隐私闸**之后**——拒截就无所谓切不切屏；真执行之前）。
        // 跳过 ⇒ SKIPPED_NO_VISUAL 收场（不算失败）；同意 ⇒ 真执行包进切进/切回之间。
        val switchForShot = switchGate(call, sessionId)
        if (switchForShot is ShotSwitch.Skip) {
            return handleSkippedScreenshot(sessionId, step, call, switchForShot.note, history)
        }
        // 第三百四十七批②：军令状开工卡——长程任务（≥5 步或跨会话）开工**弹一次**，
        // 确认计划快照（几项/每项验收方式全列在卡上）。照 242 批准卡房型：真执行之前、
        // 只问没问过的；她点了「立状并冻结」⇒ submit 落库成功那一刻才冻结（不许自动立状）。
        askPledgeCard(call)
        // 第二百四十二批 B 段：这一版计划带了新上限 ⇒ **执行之前**先请她批准。
        // 位置在 pipeline.execute 之前是判据 1/2 的本体：批准后由 submit 把契约装进板上，
        // 于是"契约内 R0/R1 不弹卡"从这一步之后才成立。不批准**不拦这次** update_plan：
        // 计划照旧落库、卡面照旧看得见，只是本次不设执行范围上限（不封顶 ≠ 可以乱来）。
        askContractApproval(call)
        val toolStartedAt = clock.nowMillis()
        // 262 征询式：同意切屏 ⇒ 执行包在切进玄览/切回原页签之间（两处 execute 都包——
        // 偏离卡批准后重跑的那一次，也还是同一场「切过去截一张」）。
        val result = executeWithSwitch(switchForShot) {
            pipeline.execute(call) { name, text ->
                writeSpill(sessionId, name, text)
            }
        }
        // 第二百四十二批 C 段②：契约外的动作**没发生之前**停下来问人（判据 3——不是跑完再报）。
        // 她选「扩计划」⇒ 重跑的是完整管线（不是 executeApproved）：范围谈拢之后，
        // 危险性那一问照旧要问（红线①：批准计划不构成任何 R2/R3 授权）。
        val settled = contractDeviationGate(call, result) {
            executeWithSwitch(switchForShot) {
                pipeline.execute(call) { name, text -> writeSpill(sessionId, name, text) }
            }
        }
        if (settled !is GuardPipeline.Result.NeedsConfirm) {
            // 在线路径（不经人看）：工具真跑了，耗时是实测的；偏离卡等过人的那一段不算工具耗时
            return handleResultAndTrace(
                sessionId,
                step,
                call,
                settled,
                history,
                if (settled === result) toolStartedAt else 0L,
            )
        }
        // 第八十七批 R1：挂起那一刻先记一行 CONFIRM——它不是成功也不是失败，
        // 记成 OK 会让回放的人以为这次写已经生效了（P1-1 的同一类谎言）。
        trace.noteTool(
            step = step,
            tool = call.name,
            args = call.arguments,
            startedAtMs = toolStartedAt,
            status = TraceStatus.CONFIRM,
        )
        // 安全点 2（第六十四批）：出确认卡之前——不能卡在工具
        // 半途切（那一步的模型决定已经是旧通道做的，卡要出给
        // 当前用户看；切换影响的是下一步）。
        drainChannelSwitch(SafePoint.BeforeConfirmCard)
        // 确认制（刀 3 A 段）：落 pending → 出卡 → 挂起等 → 执行/拒绝/超时。
        // runBlocking 桥：循环跑在裸线程 zd-baopu-run 上（本来就常驻阻塞
        // 等网络），这里等的是人点按钮——同一颗线程，等什么不是等。
        // 第二百四十二批 D 段第三项：这张卡要进"实际问了几次人"的账（对账的"实际"那一侧）。
        // 免打扰**不闸这条路**（330 接线的有意豁免）：确认卡是 CardClass.IRREVERSIBLE
        // （必弹档，quietSuppresses=false）——[QuietMode.cardAllowed] 对它恒放行，
        // 免打扰压不掉"什么必须问"；左相闸只管询问／过程确认／许可那五类（askUser/askGroup）。
        PlanContractBoard.noteAsk()
        val oc = runBlocking {
            // 第二百二十三批：把矩阵给的判定理由带进卡（卡面上那一行；null ⇒ 不摆）
            // 第四百六十七批：卡上那一句「同类都允许」的报价跟着卡一起走（null ⇒ 卡面不变）
            confirmFlow.enter(sessionId, step, settled.call, settled.reasonLine, settled.leaseOffer) { name, text ->
                writeSpill(sessionId, name, text)
            }
        }
        return when (oc) {
            is ConfirmFlow.Outcome.Approved -> {
                // 第八十七批 R1：真执行完了补一行（`startedAtMs = 0` ⇒ 耗时
                // 记「未测」：那段时间耗在等人点按钮上，不是工具的耗时）。
                trace.noteTool(
                    step = step,
                    tool = call.name,
                    args = call.arguments,
                    startedAtMs = 0L,
                    status = traceStatusOf(oc.result),
                    failureKind = traceFailureOf(oc.result),
                )
                // 批准后执行的结果与在线路径**同形**处理（回灌/历史/可见卡）
                handleToolResult(sessionId, step, oc.result, history)
            }

            is ConfirmFlow.Outcome.Rejected -> {
                trace.noteTool(
                    step = step,
                    tool = call.name,
                    args = call.arguments,
                    startedAtMs = 0L,
                    status = TraceStatus.REJECTED,
                )
                // 拒绝不执行；回灌进历史（模型下一轮看得见）＋ 落库可见；对话继续
                // 214 §3：编排开时这条不单独回灌，作为「未执行：用户拒绝…」进整批那一条。
                if (batch == null) {
                    persistAssistantMessage(sessionId, oc.note)
                    history += HistoryMessage(
                        "local-note-${System.nanoTime()}",
                        HistoryMessage.ROLE_ASSISTANT,
                        oc.note,
                    )
                } else {
                    batch?.recordSkipped(call, oc.note)
                }
                ToolResultFlow.CONTINUE
            }

            is ConfirmFlow.Outcome.Abandoned -> {
                // 用户点了停止：循环头部收尾（批回灌不发了——这一轮已作废）。
                batch?.recordSkipped(call, "用户点了停止")
                ToolResultFlow.CONTINUE
            }

            is ConfirmFlow.Outcome.TimedOut -> {
                trace.noteTool(
                    step = step,
                    tool = call.name,
                    args = call.arguments,
                    startedAtMs = 0L,
                    status = TraceStatus.TIMEOUT,
                    failureKind = FailureKind.CANCELLED,
                )
                _notice.value = oc.note
                persistAssistantMessage(sessionId, oc.note)
                batch?.recordSkipped(call, "确认超时，本轮停下")
                settle(sessionId, step, RunState.ABORTED, "Aborted")
                ToolResultFlow.STOP_RUN
            }

            is ConfirmFlow.Outcome.Ignored -> {
                // 双保险：不该发生，跳过这个调用（编排开时也要在批回灌里留下结局）
                batch?.recordSkipped(call, "没有收到确认结果")
                ToolResultFlow.CONTINUE
            }
        }
    }

    /**
     * 软档（140）· 计划结构变更闸：在工具真执行前问用户。
     *
     * 为什么放在引擎而不是 `PlanController.submit`：submit 跑在工具线程上，而那一步的
     * 执行线程（zd-baopu-run）本来就在等它；卡要弹给界面、等人点，必须回到引擎线程用
     * [askUser]（与视觉授权卡同一条路）。submit 里仍保留第二道闸（JVM 直测
     * 「悄悄改 ⇒ 拒绝」）。
     *
     * @return null = 放行（不是 update_plan / 初始计划 / 只改进度 / 已获授权）；
     *   非 null = 用户没同意，按失败结果回灌（不执行、不落库）。
     */
    // ── 第一百七十七批：截图授权闸 ＋ 像素进模型 ─────────────────────────────

    /**
     * 截图前的授权闸（**只在 `zd-baopu-run` 线程上调**；[askUser] 有界等待）。
     *
     * 三条口径（用户 2026-10-24 13:2x：「不逐张弹卡可以，但必须有一次会话授权/首次确认
     * ＋审计，不能后台偷截」）：
     * 1. **会话首次确认**：本会话第一次截图弹一次卡；选「本次会话允许」后同会话不再问
     *    （[shotAuthorizedSessions]，进程内，重启失效）；
     * 2. **敏感页每次都问**：登录/支付/验证码类页面即使已授权也要再点一次
     *    （[SensitivePage] 判据；模型侧提示词另有一句「用户没要求就别截敏感页」）；
     * 3. **不批就不截**：拒绝/超时 ⇒ [GuardPipeline.Result.Failed] 回灌，**不执行、不落盘**
     *    ——「超时算同意」就是后台偷截的另一种写法。
     *
     * 每次裁决（同意/单次/拒绝）都落一行审计（[ScreenshotConsent.auditLine]，URL 去
     * query/fragment 后截断——token 常藏在 query 里）。
     */
    private fun screenshotGate(call: ToolCall, sessionId: Long): GuardPipeline.Result.Failed? {
        if (call.name != BrowserTools.NAME_SCREENSHOT) return null
        // 玄览没开就不弹卡：让工具自己回那句「玄览还没打开」的人话——为一个必然失败的
        // 调用去打扰用户，比不弹更糟（用户会以为截图已经发生）。
        if (BaopuBrowser.require() == null) return null
        val info = runCatching { BaopuBrowser.require()?.pageInfo() }.getOrNull()
        val sensitive = info != null && SensitivePage.isSensitive(info.url, info.title)
        if (!sensitive && shotAuthorizedSessions.contains(sessionId)) return null
        log("抱朴截图：需用户确认（session=$sessionId，sensitive=$sensitive）")
        // 507：截屏上送许可也是法条必问——走让步格，调解器压不掉。
        val picked = askUser(ScreenshotConsent.request(hostOf(info?.url), info?.title, sensitive), mustAsk = true)
        val url = redactedUrl(info?.url)
        val title = info?.title.orEmpty()
        return when (ScreenshotConsent.decide(picked?.id)) {
            ScreenshotConsent.Decision.ALLOW_SESSION -> {
                shotAuthorizedSessions.add(sessionId)
                log(ScreenshotConsent.auditLine("会话授权", url, title, null, null))
                null
            }

            ScreenshotConsent.Decision.ALLOW_ONCE -> {
                log(ScreenshotConsent.auditLine("单次授权", url, title, null, null))
                null
            }

            ScreenshotConsent.Decision.DENY -> {
                log(ScreenshotConsent.auditLine("拒绝/无应答", url, title, null, null))
                GuardPipeline.Result.Failed(call = call, error = ScreenshotConsent.deniedText())
            }
        }
    }

    // ── 第二百六十二批：切屏征询闸 ＋ SKIPPED_NO_VISUAL ＋ 切屏包裹 ────────────

    /** 切屏征询的结果（没有「失败」态——工单原话「跳过记 SKIPPED_NO_VISUAL，不算失败」）。 */
    private sealed interface ShotSwitch {
        /** 同意：真执行包进切进/切回之间（[executeWithSwitch]；url/title 供切屏环节的审计行）。 */
        data class SwitchFirst(val auditUrl: String, val auditTitle: String) : ShotSwitch

        /** 跳过（或没应答）：本次不截，如实回灌。 */
        data class Skip(val note: String) : ShotSwitch

        /**
         * §6 ②（前台无感载入）：**不出卡、不切屏**——App 在前台，页面没渲染过，
         * 1dp 离屏挂窗把页面拉起来再画，用户无感。只多一个载入包裹（url/title 供
         * 载入环节的审计行）。
         */
        data class LoadFirst(val auditUrl: String, val auditTitle: String) : ShotSwitch
    }

    /**
     * 切屏征询闸（262 第二步·征询式；§6 起**三级分流**；**只在 `zd-baopu-run` 线程调**）。
     *
     * 与 [screenshotGate]（隐私层）**两层独立、都过才截**：那张管「截了给模型看」的数据
     * 外发授权，这张管「要把你的屏幕切到玄览几秒」的界面打扰。隐私闸拒了根本走不到这里
     * （拒截 ⇒ 无所谓切不切屏）。为何另立一道闸而不并进 [screenshotGate]：那一带的源码
     * 被 `ScreenshotWiringTest`（177 批接线门禁）逐字钉死，且两层语义本就不同。
     *
     * §6（2026-10-28 追加，依据 263 实测「成败取决于载入时是否在前台」）：先按
     * [ShotTierRule.decide]（渲染过没有 × App 在不在前台）分流——
     * - [ShotTier.PAINT_OFFSCREEN]（渲染过）⇒ 直接画，免征询、免切屏（null）；
     * - [ShotTier.LOAD_THEN_PAINT]（没渲染过、App 在前台）⇒ **不出卡**，1dp 离屏挂窗
     *   载入包裹（[ShotSwitch.LoadFirst]）；
     * - [ShotTier.ASK_TO_FOREGROUND]（没渲染过、App 在后台）⇒ 才出征询卡。卡面口径
     *   不变：玄览已在屏上不问、没装配切屏台放行、超时/没人答/认不出一律跳过。
     *
     * @return null = 照常执行（可能带 [ShotSwitch.LoadFirst] 包裹已另行返回）；
     *   [ShotSwitch.Skip] = 跳过收场；[ShotSwitch.SwitchFirst] = 切屏包裹。
     */
    private fun switchGate(call: ToolCall, sessionId: Long): ShotSwitch? {
        if (call.name != BrowserTools.NAME_SCREENSHOT) return null
        // 玄览没开就不问切屏（与隐私闸同一条理由：为一个必然失败的调用打扰用户，比不问更糟）。
        if (BaopuBrowser.require() == null) return null
        val sw = ScreenSwitchDesk.impl ?: return null
        // §6 三级判定（两个事实都由切屏台回答；拿不到按保守档走——宁可多问不拿白图）。
        val renderable = runCatching { sw.pageRenderable() }.getOrDefault(false)
        val foreground = runCatching { sw.appInForeground() }.getOrDefault(true)
        val tier = ShotTierRule.decide(renderable, foreground)
        val info = runCatching { BaopuBrowser.require()?.pageInfo() }.getOrNull()
        val url = redactedUrl(info?.url)
        val title = info?.title.orEmpty()
        when (tier) {
            ShotTier.PAINT_OFFSCREEN -> {
                log(ScreenshotConsent.auditLine("离屏直画（页面已渲染，免征询）", url, title, null, null))
                return null
            }

            ShotTier.LOAD_THEN_PAINT -> {
                log(ScreenshotConsent.auditLine("前台载入（1dp 挂窗，不出卡）", url, title, null, null))
                return ShotSwitch.LoadFirst(auditUrl = url, auditTitle = title)
            }

            // 唯一打扰档。「玄览在屏就不问」的旧免问判据在这里**刻意没有**：页面有
            // 没有像素已由 renderable 覆盖；走到这一档就是没渲染过——在屏也直拍＝
            // 白图（§6 原话「别在页面未载入时直接画」）。App 在后台时卡等用户回来
            // 再答；超时没人答 ⇒ 跳过（SKIPPED_NO_VISUAL），不偷截。
            ShotTier.ASK_TO_FOREGROUND -> Unit
        }
        log("抱朴截图：玄览不在屏上，征询是否切屏（session=$sessionId）")
        // 507：截屏开关许可——法条必问，走让步格。
        val picked = askUser(ScreenshotSwitchConsent.request(hostOf(info?.url), info?.title), mustAsk = true)
        return when (ScreenshotSwitchConsent.decide(picked?.id)) {
            ScreenshotSwitchConsent.Decision.AGREE -> {
                log(ScreenshotConsent.auditLine("切屏征询=同意", url, title, null, null))
                ShotSwitch.SwitchFirst(auditUrl = url, auditTitle = title)
            }

            ScreenshotSwitchConsent.Decision.SKIP -> {
                log(ScreenshotConsent.auditLine("切屏征询=跳过/无应答", url, title, null, null))
                ShotSwitch.Skip(ScreenshotSwitchConsent.skippedText())
            }
        }
    }

    /**
     * 跳过收场（262·[ShotSwitch.Skip]）：本次不截，记 SKIPPED_NO_VISUAL。
     *
     * 为什么不是 `GuardPipeline.Result.Failed`：工单原话「不算失败」——失败会教模型重试，
     * 重试只会再弹一次卡。账法照 [handleSerialCall] 的 Rejected 分支（trace 一行＋编排/单发
     * 两条落点），status 用 [TraceStatus.SKIPPED] 让回放的人分得清「用户拒了」与「用户没给
     * 视觉证据」。GuardPipeline 本体不动（249 批占用中）。
     */
    private fun handleSkippedScreenshot(
        sessionId: Long,
        step: Int,
        call: ToolCall,
        note: String,
        history: MutableList<HistoryMessage>,
    ): ToolResultFlow {
        trace.noteTool(
            step = step,
            tool = call.name,
            args = call.arguments,
            startedAtMs = 0L,
            status = TraceStatus.SKIPPED,
        )
        if (batch == null) {
            persistAssistantMessage(sessionId, note)
            history += HistoryMessage(
                "local-note-${System.nanoTime()}",
                HistoryMessage.ROLE_ASSISTANT,
                note,
            )
        } else {
            batch?.recordSkipped(call, note)
        }
        return ToolResultFlow.CONTINUE
    }

    /**
     * 切屏/载入包裹（262·[ShotSwitch.SwitchFirst] 与 §6·[ShotSwitch.LoadFirst] 的执行
     * 形态；switch 不是它们 ⇒ 原样执行）。
     *
     * **LoadFirst（§6 ②）**：进——[ScreenSwitch.loadForShot]（1dp 离屏挂窗前台载入，
     * 不出卡不切屏，用户无感），等就绪 ≤载入上限（等不到也执行——离屏照拍，拍不出是
     * 工具自己的诚实错误）；出——finally 里 [ScreenSwitch.detachForShot]，执行抛异常
     * 也必须摘下挂载。
     *
     * **SwitchFirst（262 ③）**：进——[ScreenSwitch.openForShot] 记原页签并请求切到玄览，
     * 等上屏 ≤[switchOnScreenTimeoutMs]；§6 起**切进后先 [ScreenSwitch.loadForShot]**
     * （页面没渲染过就拍＝白图，263 实测口径），再执行。出——finally 里恢复＋摘挂载；
     * 用户此刻已手动切走 ⇒ 那边不动（「用户手动切走就不抢」的落点，如实记审计）。
     * 切进切出只切 App 内页签：滚动位置归 WebView 自己，切页签不碰它（工单红线）。
     */
    private fun <T> executeWithSwitch(switch: ShotSwitch?, block: () -> T): T {
        when (switch) {
            is ShotSwitch.SwitchFirst -> {
                val sw = ScreenSwitchDesk.impl ?: return block()
                val origin = sw.openForShot()
                val ready = waitBrowserOnScreen(sw)
                log(
                    ScreenshotConsent.auditLine(
                        if (ready) "切屏就位" else "切屏等待超时（仍执行）",
                        switch.auditUrl,
                        switch.auditTitle,
                        null,
                        null,
                    ),
                )
                // §6：切进玄览 ≠ 页面活了。没渲染过的页先前台载入（此刻用户已同意看
                // 这一眼，就地载入他看得见），再拍。
                val loaded = runCatching { sw.loadForShot() }.getOrDefault(false)
                log(
                    ScreenshotConsent.auditLine(
                        if (loaded) "前台载入就位" else "前台载入等待超时（仍执行）",
                        switch.auditUrl,
                        switch.auditTitle,
                        null,
                        null,
                    ),
                )
                try {
                    return block()
                } finally {
                    sw.detachForShot()
                    val restored = sw.restoreAfterShot(origin)
                    log(
                        ScreenshotConsent.auditLine(
                            if (restored) "切回原页签" else "切回不动（用户已手动切走）",
                            switch.auditUrl,
                            switch.auditTitle,
                            null,
                            null,
                        ),
                    )
                }
            }

            is ShotSwitch.LoadFirst -> {
                val sw = ScreenSwitchDesk.impl ?: return block()
                val ready = runCatching { sw.loadForShot() }.getOrDefault(false)
                log(
                    ScreenshotConsent.auditLine(
                        if (ready) "前台载入就位" else "前台载入等待超时（仍执行）",
                        switch.auditUrl,
                        switch.auditTitle,
                        null,
                        null,
                    ),
                )
                try {
                    return block()
                } finally {
                    sw.detachForShot()
                }
            }

            // Skip 在 handleSerialCall 已分流收场，走不到这里；exhaustive 需要这一支。
            is ShotSwitch.Skip -> return block()

            null -> return block()
        }
    }

    /** 等玄览真正上屏（组合进界面才算，[ScreenSwitch.browserOnScreen]）；超时如实回 false。 */
    private fun waitBrowserOnScreen(sw: ScreenSwitch): Boolean {
        val deadline = clock.nowMillis() + switchOnScreenTimeoutMs
        while (clock.nowMillis() < deadline) {
            if (sw.browserOnScreen()) return true
            Thread.sleep(switchPollIntervalMs)
        }
        return sw.browserOnScreen()
    }

    /**
     * 把工具产出的图接进本轮上下文（第一百七十七批 S1）。
     *
     * 三条硬规矩：
     * 1. **只有 `provider.vision` 为真才读盘**（已验证看图的通道）；否则把文件路径交给
     *    模型、让它改用 `browser_snapshot` 读文字——派工单 §1 原话「没有 vision 的模型
     *    回退 DOM 文本」，也避免给未验证通道塞图片块。
     * 2. **浏览器帧只留最新一张**：`turnImages` 每一步都会重发同一批，旧帧就是派工单
     *    明禁的「旧帧」；用户这一轮亲手贴的图（前 [userImageCount] 张）不动。
     * 3. **读不出来的原因要明说**（[VisionFiles.Loaded.note]），不许静默丢图。
     *
     * @return 追加到工具回执后面的说明；null = 这次没有图
     */
    private fun adoptToolImages(result: GuardPipeline.Result.Done): String? {
        val paths = result.imageRelPaths
        if (paths.isEmpty()) return null
        val info = runCatching { BaopuBrowser.require()?.pageInfo() }.getOrNull()
        val url = redactedUrl(info?.url)
        val title = info?.title.orEmpty()
        if (!provider.vision) {
            log(ScreenshotConsent.auditLine("未发送（通道未验证看图）", url, title, paths.firstOrNull(), null))
            return "（这张截图**没有发给模型**：当前通道未验证看图。文件在 ${paths.joinToString("、")}；" +
                "要看内容请用 browser_snapshot 读文字，或换一条已验证看图的通道）"
        }
        val loaded = runCatching {
            VisionFiles.load(spillRoot(), paths, shrink = shrinkImage, extraRoot = shotRoot())
        }
            .onFailure { log("抱朴截图：读图失败 ${it.javaClass.simpleName}") }
            .getOrNull()
        if (loaded == null || loaded.payloads.isEmpty()) {
            val why = loaded?.note()?.takeIf { it.isNotBlank() } ?: "读图失败"
            log(ScreenshotConsent.auditLine("读图失败", url, title, paths.firstOrNull(), null))
            return "（截图读不出来：$why；可改用 browser_snapshot 看文字）"
        }
        turnImages = turnImages.take(userImageCount) + loaded.payloads.take(1)
        log(ScreenshotConsent.auditLine("已附图", url, title, paths.first(), null))
        return "（截图已附上，模型下一步就能看到；文件 ${paths.joinToString("、")}）"
    }

    /** 授权卡上只写主机名（整条 URL 里有路径与参数，不必铺在卡上）。 */
    private fun hostOf(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val noScheme = url.substringAfter("://", url)
        return noScheme.substringBefore('/').substringBefore('?').substringBefore('#').ifBlank { null }
    }

    /** 审计/日志用：去 query/fragment 再截断。 */
    private fun redactedUrl(url: String?): String {
        if (url.isNullOrBlank()) return "-"
        return url.substringBefore('?').substringBefore('#').take(120)
    }

    private fun planChangeGate(call: ToolCall): GuardPipeline.Result.Failed? {
        if (call.name != PlanTool.NAME) return null
        val change = planController.previewChange(call.arguments) ?: return null
        if (!change.needsCard || planController.isChangeAuthorized()) return null
        // 161 降噪：这一版改动她本轮已经明确拒过 ⇒ 不再重复弹卡，只回灌模型。
        // 只认「真点过按钮」的裁决；超时／没点根本不会出现在登记表里（下面才记）。
        if (planController.decisionFor(change) == PlanChangeDecision.REJECTED) {
            log("抱朴计划：同一改动已被拒 ⇒ 不再重复弹卡（新增 ${change.added.size} 条 / 删去 ${change.removed.size} 条）")
            return GuardPipeline.Result.Failed(
                call = call,
                error = PlanGuardRules.repeatRejected(change),
            )
        }
        log("抱朴计划：结构变更待确认（新增 ${change.added.size} 条 / 删去 ${change.removed.size} 条）")
        // 507：计划结构变更是人批闸——必问，走让步格（档位升起来也压不掉）。
        val picked = askUser(PlanGuardCards.changeRequest(change), mustAsk = true)
        settleChangeAnswer(call, change, picked)?.let { return it }
        // 第四百零四批·缺陷A：超时 ≠ 她答过（161 纪律照旧），但**不许静默降级**——
        // 401 验机 M7 实锤的成因链第一环：一次超时就回「用户没同意改动」，模型信以为真
        // 放弃更新 ⇒ 计划没立 ⇒ 长程任务的军令状全程 0 行。先重问一次（第一次可能只是
        // 没看见）；两次都没人 ⇒ 如实告知「计划未立」（连军令状也未立），见 changeTimeoutNoPlan。
        log("抱朴计划：确认卡没人回答（timeout）⇒ 重问一次")
        val again = askUser(PlanGuardCards.changeRequest(change), mustAsk = true)
        settleChangeAnswer(call, change, again)?.let { return it }
        // 这次被拦的调用带没带立状候选（长程任务本来要在这一版上开工立状）——降级话术要点名。
        val withPledgeCandidate = planController.previewPledge(call.arguments) != null
        log(
            "抱朴计划：确认卡两次没人回答 ⇒ 计划未立" +
                if (withPledgeCandidate) "、军令状未立（计划落库成功才会开工立状）" else "",
        )
        return GuardPipeline.Result.Failed(
            call = call,
            error = PlanGuardRules.changeTimeoutNoPlan(change, withPledgeCandidate),
        )
    }

    /**
     * 一张计划变更卡的答案收场（404 抽出：首问与重问共用同一条收场路，两处不漂移）。
     *
     * 批准 ⇒ 放行（返回 null）；明确点「不改」⇒ 记账（只有真点过按钮才记）＋拒；
     * 超时/没点/别的 id ⇒ 返回 null 让调用方决定下一步（不替她记裁决）。
     */
    private fun settleChangeAnswer(
        call: ToolCall,
        change: PlanChange,
        picked: AskUserOption?,
    ): GuardPipeline.Result.Failed? {
        if (PlanGuardRules.changeAccepted(picked?.id)) {
            planController.authorizeNextChange()
            return null
        }
        if (picked?.id == PlanGuardRules.OPT_CHANGE_REJECT) {
            planController.noteDecision(change, PlanChangeDecision.REJECTED)
            log("抱朴计划：用户没同意改动（reject）⇒ 本次 update_plan 不执行")
            return GuardPipeline.Result.Failed(
                call = call,
                error = PlanGuardRules.changeBlocked(change),
            )
        }
        return null
    }

    /**
     * 出卡前的第一道闸链（短路求并）：347① 的军令状组合闸在前（它只认 update_plan），
     * 378③ 的闲聊弹卡闸在后（它只认 ask_user）——判定域不相交，谁命中谁收场。
     * 合在一个出口里 dispatch，[handleSerialCall] 的复杂度不增（detekt 引擎区预算只降不升）。
     */
    private fun preExecutionGate(call: ToolCall): GuardPipeline.Result.Failed? {
        pledgeComboGate(call)?.let { return it }
        goalStepGate(call)?.let { return it }
        return askModeGate(call)
    }

    /**
     * 目标模式的每步对照（第四百八十二批③的引擎侧；判据全在 [GoalRules.stepCheck]）。
     *
     * 三种结局，两种停：
     * - **越界**（这一步落在目标的不做清单里）⇒ 停并**问**：不执行、原话回灌让模型先问用户；
     * - **超预算**（步数或时长过了）⇒ 停并**报**：不执行、原话回灌让模型把进度报上来；
     * - 其余 ⇒ 放行（没目标时本闸一个字都不说，今天的路径逐字节不变）。
     *
     * `ask_user`／`update_plan` 任何时刻放行（[GoalRules.ALWAYS_ALLOWED]）：把它们也拦掉，
     * 「停并问」「停并报」就变成了哑掉。
     */
    private fun goalStepGate(call: ToolCall): GuardPipeline.Result.Failed? {
        val goal = GoalBoard.active() ?: return null
        val check = GoalBoard.tickAndCheck(
            goal,
            call.name,
            GoalRules.pathsOf(call.arguments),
            clock.nowMillis(),
        )
        if (check !is GoalRules.StepCheck.Stop) return null
        log("抱朴目标：${check.kind.cn} ⇒ 这一步不执行（${call.name}）")
        return GuardPipeline.Result.Failed(call = call, error = check.message)
    }

    /**
     * 闲聊态弹卡闸（第三百七十八批③的引擎侧）。
     *
     * 只拦 `ask_user` 工具自己的卡：闲聊轮里模型要弹问卡 ＝ 打扰，不弹、如实回"没答"，
     * 模型接着聊它的天。任务轮照常弹（[askAllowedForTurn] 的判定与起单立单用的是
     * **同一个** [TaskModeBoundary.classify]——判 TASK 才立单，也才弹卡，两边不打架）。
     *
     * @return null = 放行（不是 ask_user ／没有本轮原话的续跑轮／本轮是任务态）
     */
    private fun askModeGate(call: ToolCall): GuardPipeline.Result.Failed? {
        if (call.name != "ask_user") return null
        val turnText = turnUserText ?: return null
        if (askAllowedForTurn(turnText)) return null
        log("抱朴引擎：闲聊态不打扰（ask_user 不弹卡，如实回没答）")
        return GuardPipeline.Result.Failed(
            call = call,
            error = "没弹卡：这一轮是闲聊，不打扰用户——正常接着聊就行，别再调 ask_user。",
        )
    }

    /**
     * 军令状参数的非法组合闸（第三百四十七批①的引擎侧；工具层 [PlanPledgeSchemas.comboError]
     * 是权威判，这里只是提前到出卡之前——不给一次注定被拒的调用弹任何卡）。
     *
     * @return null = 放行（不是 update_plan / 没带军令状键 / 组合合法）
     */
    private fun pledgeComboGate(call: ToolCall): GuardPipeline.Result.Failed? {
        if (call.name != PlanTool.NAME) return null
        val err = PlanPledgeSchemas.comboError(call.arguments) ?: return null
        log("抱朴军令状：拒绝（$err）")
        return GuardPipeline.Result.Failed(call = call, error = err)
    }

    /**
     * 范围变更卡（343 尾巴①的接线点；判据全在 [PlanPledgeAmendRules] ＋ 板子）。
     *
     * 立状之后用户一句话改约 ⇒ 模型带 `amend` 调 update_plan，走三条正路（追加/修改/
     * 删除），**不新开单**。本闸在 140 计划变更卡**之前**，三条口径：
     * - 没立状 ⇒ amend 参数本次忽略（板子 [PlanPledgeBoard.amend] 自己会说明性忽略），
     *   计划改动照 140 卡走——军令状是封底不是门槛，无状任务今天怎么走还怎么走；
     * - 申报被拒／问询满轮 ⇒ 原文回灌失败、不为它弹任何卡（半张申报不进 140 卡）；
     * - 要她点头 ⇒ 弹三行变更卡（加了什么/改了什么/要不要重签）；批 ⇒ 放行 submit
     *   （[PlanController.authorizeNextChange]，140 卡不再重复问），落库成功那一刻板子
     *   落版；没批／超时 ⇒ 本次 update_plan 不执行，计划与状都保持原版。
     */
    private fun amendGate(call: ToolCall): GuardPipeline.Result.Failed? {
        // 第四百一十七批：改约落地后的基线**在这道既有闸里**取用。
        // 为什么不放 handleSerialCall：那条函数的圈复杂度基线正好压在 15 的阈值上，
        // 多一个 `?.let` 就 16 ⇒ detekt 多一条（417 首轮实测 339→340）。挂在这里，
        // 主链一个分支都不加；本闸每次串行调用都跑，且比「判是不是 update_plan」更早，
        // 所以下一次带新参数的动作照样会被重算。
        // 先快照再清空 ⇒ 本次 update_plan 里刚置的基线不会在同一次调用被消费。
        // 第四百一十七批（验收接管补缝）：基线「何时被消费」的判定挪进纯函数
        // [com.example.zhengdao.baopu.plan.AmendRiskBaseline.step]，本处只搬字段。
        // 语义：改约后的 update_plan 不消费基线（否则拿 R0 比出假降档、还把基线吃掉）；
        // 其余调用消费基线并刷新「最后一次动作」。
        val riskStep = AmendRiskBaseline.step(call, amendRiskBaseline)
        amendRiskBaseline = riskStep.nextBaseline
        riskStep.lastAction?.let { lastActionCall = it }
        amendRiskGate(call, riskStep.taken)?.let { return it }
        if (call.name != PlanTool.NAME) return null
        if (PlanPledgeBoard.activeSnapshot() == null) return null
        val items = (PlanRules.parseItems(call.arguments) as? PlanRules.Parse.Ok)?.items
        when (val first = PlanPledgeBoard.amend(items, call.arguments, null, clock.nowMillis())) {
            is AmendDecision.Reject -> {
                log("抱朴军令状：变更被拒（${first.message}）")
                return GuardPipeline.Result.Failed(
                    call = call,
                    error = PlanPledgeAmendCards.rejectedAck(first.message),
                )
            }
            is AmendDecision.CheckpointWait -> {
                // 第 4 轮不再递卡：缺口板子里已记，模型拿这句话去推进其余部分。
                log("抱朴军令状：变更转检查点等待（不再递卡）")
                return GuardPipeline.Result.Failed(
                    call = call,
                    error = PlanPledgeAmendCards.checkpointAck(first),
                )
            }
            is AmendDecision.NeedUser -> {
                log("抱朴军令状：范围变更卡（第 ${first.change.fromVersion} 版，${first.change.kinds.size} 类变更）")
                // 507：军令状范围变更是人批闸——必问，走让步格。
                val picked = askUser(PlanPledgeAmendCards.amendRequest(first.change), mustAsk = true)
                if (PlanPledgeAmendCards.approved(picked?.id)) {
                    planController.authorizeNextChange()
                    return null
                }
                log("抱朴军令状：变更没批（${picked?.id ?: "timeout"}）⇒ 本次 update_plan 不执行")
                return GuardPipeline.Result.Failed(
                    call = call,
                    error = PlanPledgeAmendCards.keptAck(PlanPledgeBoard.activeSnapshot()!!),
                )
            }
            else -> return null
        }
    }

    /**
     * 第四百一十七批：改约风险档重算闸（真执行之前）。
     *
     * [baseline] 是改约落地时挂上的旧参数；[call] 是改约之后**这一次**要执行的动作
     * （新参数）。两者一起交给 [AmendRiskWiring.onAmendLanded]，判定全在 `plan/AmendRisk.kt`
     * 里调 `RiskMatrix.classify`——本函数只搬运、只处置，不判档。
     *
     * 升档且她没重新点头 ⇒ 拦下本次动作；降档只落一行账、不拦；档位不变 ⇒ 一个字不回灌。
     */
    private fun amendRiskGate(call: ToolCall, baseline: ToolCall?): GuardPipeline.Result.Failed? {
        if (baseline == null) return null
        val outcome = AmendRiskWiring.onAmendLanded(
            probe = AmendRiskProbe(baseline, call),
            requirement = amendRiskRequirement,
            gate = amendRiskGateImpl,
        )
        outcome.line?.let { log(it) }
        if (!outcome.blocked) return null
        return GuardPipeline.Result.Failed(
            call = call,
            error = "【重新授权未通过】改约后风险升档，旧确认不能沿用：本次动作不执行，" +
                "下一次请按新要求重新申报。",
        )
    }

    /** 三态的两个真执行口：真弹一张重新授权卡 ＋ 真往 `计划军令状变更.jsonl` 追加一行。 */
    private val amendRiskGateImpl = object : AmendRiskGate {
        override fun reauthorize(recheck: AmendRiskRecheck): Boolean {
            log("抱朴授权：改约升档 ⇒ 重新过授权闸（${recheck.brief()}）")
            // 507：改约升档的重新授权——法条必问，走让步格。
            val picked = askUser(AmendRiskCards.reauthorizeRequest(recheck), mustAsk = true)
            return AmendRiskCards.approved(picked?.id)
        }

        override fun recordDowngrade(recheck: AmendRiskRecheck, requirement: String) {
            log("抱朴军令状：改约降档 ⇒ 落变更账（${recheck.brief()}）")
            PlanPledgeBoard.noteRiskDowngrade(
                AmendRiskLedger.downgradeRow(recheck, requirement, clock.nowMillis()),
            )
        }
    }

    /**
     * 军令状开工卡（第三百四十七批②；判据②的接线点）。
     *
     * 只在 `update_plan` **真执行之前**问一次：这一版是长程任务（≥5 步或跨会话）、
     * 板上还没状、本轮没问过、同一版候选没被拒过，才弹（[PlanController.previewPledge]
     * 把这些全挡了）。卡面是计划快照：几项、每项一句话＋验收方式，一次问清。
     *
     * 两条不让步的口径：
     * - **不许自动立状**：只有她真点「立状并冻结」才算数；「先不立状」／超时／没点
     *   ⇒ [PlanController.answerPledgeCard] 里 noteDeclined（同版不再问）——
     *   没弹过卡就算无状任务，不设结项门（不许事后补状掩盖漏项）；
     * - **弹一次**：同轮同版只问一次，进度更新不再打扰（pledged ⇒ Skip）。
     */
    private fun askPledgeCard(call: ToolCall) {
        if (call.name != PlanTool.NAME) return
        val candidate = planController.previewPledge(call.arguments) ?: return
        log("抱朴军令状：长程任务开工卡（${candidate.entries.size} 项，候选 pledge:${candidate.id}）")
        // 507：开工立状是人批闸——必问，走让步格（压掉＝无声地把长程任务打成无状）。
        val picked = askUser(PlanPledgeCards.pledgeRequest(candidate), mustAsk = true)
        val approved = PlanPledgeCards.approved(picked?.id)
        planController.answerPledgeCard(candidate, approved)
        if (!approved && picked == null) log("抱朴军令状：开工卡没人回答（超时）⇒ 不立状，本任务不设结项门")
    }

    /**
     * 跨会话接回军令状（312 §4.5；第三百四十七批⑤号接线；343 尾巴②补变更账）。
     *
     * 读侧在 [PlanPledgeSeed]（JVM 直测）；这里只把读到的落进板子（同一版不写第二行）。
     * 两本账都只读不写：状态账接快照与轮数，变更账接 DROPPED／顶替关系／已问次数
     * （[PlanPledgeAmendRules.seedFrom] 解——重启后删项记录仍在；账是只追加的，seed
     * 不覆盖任何行）。账读不到／没有本会话的行 ⇒ 静默不接：无状续跑，照既有口径走
     * （不编一份状出来）。
     */
    private fun seedPledge(sessionId: Long) {
        PlanPledgeSeed.read(
            sessionId,
            PlanPledgeBoard.ledgerFile(),
            PlanPledgeBoard.changeLedgerFile(),
        )?.let { recovered ->
            PlanPledgeBoard.seed(recovered.snapshot, recovered.failures, priorChanges = recovered.changes)
        }
        // 482 续跑：目标账（`产物/.goal.json`）在同一处接回——盘上是权威，读不到就是没目标
        // （不编一份）。[GoalBoard.attach] 只读不写；接回来的是「进度/预算已用」的实数，
        // 重启后不许把完成度归零。
        GoalBoard.attach(spillRoot())
        // 1337 续跑：把写作目标读回来，只显示「做到第几步 / 下一步」——
        // 本行一个字都不写正文（续跑层是只读层，源级断言见 GoalResumeAudit）。
        com.example.zhengdao.baopu.goal.WritingGoalRound.onResume(spillRoot())?.let { log(it) }
    }

    /**
     * 软档（140）· 连续 3 步偏离卡：回计划 / 更新计划 / 继续。
     *
     * 只在引擎线程（zd-baopu-run）调；[askUser] 有界等待，超时按「继续」收场。
     * 「回计划 / 更新计划」各往模型历史里塞一条提示（只进内存历史，不落库、不进正文）；
     * 「继续」什么都不塞——用户要的是不打断。
     */
    private fun promptPlanDeviation(
        sessionId: Long,
        step: Int,
        history: MutableList<HistoryMessage>,
    ) {
        val items = planController.currentPlan()
        log(
            "抱朴计划：连续 $PLAN_STALE_STEPS 步未推进计划 ⇒ 弹偏离卡" +
                "（session=$sessionId, step=$step）",
        )
        val picked = askUser(PlanGuardCards.deviationRequest(items))
        val action = PlanGuardRules.deviationAction(picked?.id)
        planController.noteDeviationAnswered(action)
        PlanGuardRules.deviationFeed(action, items)?.let { feed ->
            history += HistoryMessage(
                "local-plan-${System.nanoTime()}",
                HistoryMessage.ROLE_ASSISTANT,
                feed,
            )
        }
    }

    /**
     * 契约批准闸（第二百四十二批 B 段；判据 1/2 的接线点）。
     *
     * 只在 `update_plan` **真执行之前**问一次：这一版带了一份没被批准过的新上限才弹
     * （同一版她明确拒过 ⇒ 不再打扰；超时／没点不算她答过 ⇒ 下次照问——见
     * [PlanController.previewContract]）。
     *
     * 两条不让步的口径：
     * - **批准计划 ≠ 授权改盘**（红线①）：这张卡只决定"要不要给它设范围上限"，
     *   任何 R2/R3 动作之后照旧各弹各的确认卡——契约只封上限，不放水；
     * - **不批也放行 update_plan**：计划本身是她要看的（卡面、进度、勾选），
     *   拦掉它等于为了一个附加字段把主功能扣了。
     */
    private fun askContractApproval(call: ToolCall) {
        if (call.name != PlanTool.NAME) return
        val declared = planController.previewContract(call.arguments) ?: return
        log(
            "抱朴契约：新上限声明待批准（${declared.steps.size} 步／白名单 ${declared.touches.size} 项／" +
                "只读 ${declared.readonly.size} 项／预估问 ${declared.expectedAsks} 次）",
        )
        // 507：契约上限批准——人批闸，必问，走让步格。
        val picked = askUser(PlanContractCards.approvalRequest(declared), mustAsk = true)
        val accepted = ContractApprovalRules.approved(picked?.id)
        // 只有真点了「批准」才算数；点了「不批准」记这一版（同版不再问）；超时两者都不记。
        planController.answerContractCard(declared.takeIf { accepted }, accepted)
        if (!accepted && picked == null) log("抱朴契约：批准卡没人回答（超时）⇒ 本次不装上限，下次照问")
    }

    /**
     * 偏离卡的弹与收（第二百四十二批 C 段②；判据 3/4 的接线点）。
     *
     * 三条硬口径，都写在这几行里而不是注释里：
     * 1. **动作还没发生**：卡是在 `prepare` 阶段截下来的（[GuardPipeline.prepare] 里契约那一格），
     *    executor 一次都没跑；
     * 2. **默认不执行**：没点／超时／点「取消」⇒ 这次动作不做（fail-closed）；
     * 3. **「扩计划」只放宽契约这一格**，放宽之后调用方重跑**完整管线**（[rerun]）——
     *    走 `executeApproved` 就等于把"她同意扩范围"当成"她批准了这个动作"（红线①）。
     *
     * 只重跑一次：扩完仍然超限 ⇒ 如实回灌、不再问第二遍（同一件事连问两次是骚扰，
     * 问第三次就是把人逼到随手点）。
     *
     * @return 与 [result] 同形状：没偏离 ⇒ 原样返回；否则这次的终局，或重跑之后的新结果
     */
    private fun contractDeviationGate(
        call: ToolCall,
        result: GuardPipeline.Result,
        rerun: () -> GuardPipeline.Result,
    ): GuardPipeline.Result {
        val dev = (result as? GuardPipeline.Result.NeedsConfirm)?.deviation ?: return result
        val terminal = contractDeviationCard(call, dev) ?: return stillBreach(call, rerun())
        return GuardPipeline.Result.Failed(call, terminal)
    }

    /** 重跑之后的结果仍然超限 ⇒ 终局回灌（两条 lane 共用那一句）。 */
    private fun stillBreach(call: ToolCall, result: GuardPipeline.Result): GuardPipeline.Result {
        val again = (result as? GuardPipeline.Result.NeedsConfirm)?.deviation ?: return result
        return GuardPipeline.Result.Failed(call, ContractDeviationRules.stillBreachText(again.check, call.name))
    }

    /**
     * 偏离卡本体（两条 lane 共用；只在引擎线程调，[askUser] 有界等待）。
     *
     * @return null ⇒ 她同意扩计划、而且**扩得动**（调用方该重跑一遍）；
     *   非 null = 回灌给模型的那句实话（取消／换做法／这一条扩不动）。
     */
    private fun contractDeviationCard(call: ToolCall, dev: ContractDeviation): String? {
        // 507：契约偏离卡截在动作发生之前（fail-closed）——必问，走让步格。
        val picked = askUser(dev.request, mustAsk = true)
        val action = ContractDeviationRules.actionFor(picked?.id)
        log("抱朴契约：偏离卡回答 $action（违约 ${dev.check.breach}，工具 ${call.name}）")
        if (action == ContractDeviationAction.EXTEND_CONTRACT) {
            // 只放宽这一格；扩不动的两种违约（只读区／步骤已勾完）如实说明该走哪条路
            return if (PlanContractBoard.extendFor(dev.check)) null
            else ContractDeviationRules.notExtendableText(dev.check, call.name)
        }
        // EXTEND 那一支上面已经走了；这里拿到的必是取消／换做法那句
        return ContractDeviationRules.feedFor(action, dev.check, call.name)
            ?: "【这次没做】${ContractDeviationRules.whyText(dev.check)}——这一步**没有发生**，别当成已完成。"
    }

    /**
     * 并行读段里的偏离卡（第二百四十二批）：判据 3 对读动作同样成立——
     * 「读计划外的目录」也是计划外动作，不能因为它不改盘就事后追报。
     *
     * 与串行那条的唯一差别：这一段的形状是"先全部判完、再并发执行"，所以扩过计划之后
     * 重跑的是 [GuardPipeline.prepare]（拿一个新的 Ready 回批次），不是执行。
     */
    private fun contractDeviationInLane(
        call: ToolCall,
        prepared: GuardPipeline.Prepared,
    ): GuardPipeline.Prepared {
        val dev = (prepared as? GuardPipeline.Prepared.Settled)
            ?.result
            ?.let { (it as? GuardPipeline.Result.NeedsConfirm)?.deviation }
            ?: return prepared
        val terminal = contractDeviationCard(call, dev)
            ?: return stillBreachPrepared(call, pipeline.prepare(call))
        return GuardPipeline.Prepared.Settled(GuardPipeline.Result.Failed(call, terminal))
    }

    /** [contractDeviationInLane] 的重判版：还超限 ⇒ 终局 Failed（不循环弹卡）。 */
    private fun stillBreachPrepared(call: ToolCall, prepared: GuardPipeline.Prepared): GuardPipeline.Prepared {
        val dev = (prepared as? GuardPipeline.Prepared.Settled)
            ?.result
            ?.let { (it as? GuardPipeline.Result.NeedsConfirm)?.deviation }
            ?: return prepared
        return GuardPipeline.Prepared.Settled(
            GuardPipeline.Result.Failed(call, ContractDeviationRules.stillBreachText(dev.check, call.name)),
        )
    }

    /**
     * 一个**并行读段**（第九十二批）：
     * 1. 先按提交顺序把 ①②③（注册表/Schema、路径守卫、权限）跑完——这三段带顺序语义，
     *    第一个越界就要终止本轮、后面的不许再跑，所以**不能**丢进并发里；
     * 2. 再把通过的那几个同时丢进读池（上限 `ToolScheduling.MAX_READ_PARALLEL`）；
     * 3. 最后仍按**提交顺序**收口（回灌给模型、落库、可见卡、轨迹的顺序都不变）。
     *
     * 停止信号落在段中间：已跑完的照常采信，没回来的 `cancel(true)` 并按 CANCELLED 收尾
     * ——读工具不写盘，中断是安全的（写工具根本不进这里）。
     */
    private fun runParallelStage(
        sessionId: Long,
        step: Int,
        stage: ToolStage.Parallel,
        history: MutableList<HistoryMessage>,
        batchDeadlineMs: Long,
    ): ToolResultFlow {
        val ready = ArrayList<GuardPipeline.Prepared.Ready>(stage.calls.size)
        for (call in stage.calls) {
            val before = clock.nowMillis()
            // 第四百八十二批（接线缝）：**并行段也过同一道出卡前闸**。
            // 三条判据（347 军令状组合／482 目标越界与预算／378 闲聊弹卡）只认工具名与参数，
            // 与"串行还是并行"无关；只在 handleSerialCall 里判＝换个写法（模型一次发多个并行读）
            // 就能绕过越界与预算。被挡的调用与串行走**同一条**收口（handleResultAndTrace），
            // 失败原话照样回灌。
            preExecutionGate(call)?.let { blocked ->
                val flow = handleResultAndTrace(sessionId, step, call, blocked, history, before)
                if (flow != ToolResultFlow.CONTINUE) return flow
                continue
            }
            // 第二百四十二批：读动作同样受契约上限管（判据 3 不区分读写——
            // 「读计划外的目录」也是计划外动作，不能因为不改盘就事后追报）。
            when (val p = contractDeviationInLane(call, pipeline.prepare(call))) {
                is GuardPipeline.Prepared.Ready -> ready += p
                // ①②③ 已定论（坏 Schema / 越界 / 需确认）：与串行走**同一个**收口函数
                is GuardPipeline.Prepared.Settled -> {
                    val flow = handleResultAndTrace(sessionId, step, call, p.result, history, before)
                    if (flow != ToolResultFlow.CONTINUE) return flow
                }
            }
        }
        if (ready.isEmpty()) return ToolResultFlow.CONTINUE
        val items = batchRunner.runParallel(
            stage = ToolStage.Parallel(ready.map { it.call }),
            timeoutOf = { call -> timeoutOfCall(call) },
            // 索引回查：并行读走 executeInline（④ 直跑；超时由本层封，
            // 因为段任务本身就跑在读池上，再 submit 一次就是拿线程等自己）
            execute = { index, _ ->
                pipeline.executeInline(ready[index]) { name, text ->
                    writeSpill(sessionId, name, text)
                }
            },
            shouldStop = { stopRequested },
            deadlineAtMs = batchDeadlineMs,
        )
        for (item in items) {
            if (item.cancelled) {
                // 停止落在这段里：如实记 CANCELLED（`startedAtMs = 0` ＝ 未采信它的耗时）
                abortBeforeCall(sessionId, step, item.call)
                return ToolResultFlow.STOP_RUN
            }
            val result = item.result ?: continue
            val flow = handleResultAndTrace(
                sessionId, step, item.call, result, history, item.startedAtMs, item.endedAtMs,
            )
            if (flow != ToolResultFlow.CONTINUE) return flow
        }
        return ToolResultFlow.CONTINUE
    }

    /**
     * 工具结果 → 轨迹状态（第八十七批 R1）。
     *
     * 为什么单列一个映射函数：`NeedsConfirm` 在**在线路径**这里不会出现（它走另一个分支），
     * 但类型上仍要穷尽——真出现就记 CONFIRM（绝不当成功）。
     */
    private fun traceStatusOf(result: GuardPipeline.Result): TraceStatus = when (result) {
        is GuardPipeline.Result.Done -> TraceStatus.OK
        is GuardPipeline.Result.Failed -> TraceStatus.FAILED
        is GuardPipeline.Result.Rejected -> TraceStatus.REJECTED
        is GuardPipeline.Result.NeedsConfirm -> TraceStatus.CONFIRM
    }

    /** 工具结果 → 失败分类（只在失败/被拒时有值；成功为 null）。 */
    private fun traceFailureOf(result: GuardPipeline.Result): FailureKind? = when (result) {
        is GuardPipeline.Result.Failed -> FailurePolicy.classifyTool(result.error)
        // 被保护闸拦下不是「失败」，是边界：分类留空，状态已经写了 REJECTED。
        is GuardPipeline.Result.Rejected -> null
        is GuardPipeline.Result.Done -> null
        is GuardPipeline.Result.NeedsConfirm -> null
    }

    // 第八十七批 R1：工具结果 → 轨迹状态/分类的两个映射**必须放在 handleToolResult 之后**。
    // 为什么：`BaopuArtifactShelfTest.C2` 用 `indexOf("is GuardPipeline.Result.Done ->")` 认
    // 「记账调用落在 Done 支、且在 Failed 支之前」——同形的 when 支写在前面会把那个窗口认错。
    /**
     * 用户消息先落库再渲染（§3：顺序反了断点续跑就是空话）。
     *
     * 第一百一十七批追加：排队条开跑时，**删 `run_queue` 行与插用户消息在同一个事务**。
     * - 崩在事务前 ⇒ 队列行还在，消息没落 ⇒ 重进还能再跑，不丢；
     * - 崩在事务后 ⇒ 消息已落、队列行已删 ⇒ 不会重复跑。
     *
     * @return 消息 id（≤0 ＝ 事务失败：调用方必须停下这一轮，不许「库里没问题、模型却答了」）。
     */
    private fun persistUserMessage(
        sessionId: Long,
        text: String,
        imageRelPaths: List<String> = emptyList(),
        queueRowId: Long = -1L,
        queueSubmittedAt: Long = 0L,
    ): Long {
        var msgId = -1L
        // P2-3（第五十六批）：① `.get()` 等事务真的提交（旧实现把 Future 丢了，
        // 写失败静默）；② 事件移到 `endTransaction()` **之后**——旧实现在事务体内就发，
        // UI 可能先收到事件、库里还没有（用户看到一条"存在"的消息，杀进程就没了）。
        val ok = runCatching {
            db.write { d ->
                d.beginTransaction()
                try {
                    if (queueRowId > 0) {
                        val q = BaopuSql.deleteRunQueue(queueRowId)
                        d.execSQL(q.sql, q.args)
                    } else {
                        // 150批 I：ensureQueueRow 返回 0L ⇒ 队列行可能残留（落库 Future 丢失、
                        // 补写也没成功时拿不到 id）。按 (session, text) 兜底删：消息这就要落库，
                        // 同文队列行必须跟着走，否则重进 App 会被 restore 再排一遍（双发）。
                        // 151 批 I：**只删最新的一条匹配行**。同一会话可能连发两条完全相同的
                        // 文本（连点发送/复制粘贴）；按文案全删会误删另一条合法排队消息。
                        // 迟到落库的那条按 id 一定是较新的 ⇒ 取 max(id) 删一条；若我们的行还
                        // 没落库、这里匹配到的是别人的旧行，宁可留一条残留（下次冷启动可见）
                        // 也不误删用户消息——残留的代价是重复问一次，误删的代价是消息没了。
                        val sel = BaopuSql.selectRunQueue(sessionId)
                        var newestMatch = 0L
                        d.rawQuery(sel.sql, sel.args).use { c ->
                            while (c.moveToNext()) {
                                if (c.getString(2) == text) {
                                    val id = c.getLong(0)
                                    if (id > newestMatch) newestMatch = id
                                }
                            }
                        }
                        if (newestMatch > 0) {
                            val q = BaopuSql.deleteRunQueue(newestMatch)
                            d.execSQL(q.sql, q.args)
                            log("抱朴引擎：队列行兜底删（id=$newestMatch，同文案仅删最新一条）")
                        }
                    }
                    val now = clock.nowMillis()
                    val seq = nextSeq(d, sessionId)
                    val m = BaopuSql.insertMessage(sessionId, seq, HistoryMessage.ROLE_USER, now, "done")
                    d.execSQL(m.sql, m.args)
                    val id = lastInsertId(d)
                    val p = BaopuSql.insertPart(id, 0, "text", text, now)
                    d.execSQL(p.sql, p.args)
                    val t = BaopuSql.touchSession(sessionId, now, text.take(80))
                    d.execSQL(t.sql, t.args)
                    d.setTransactionSuccessful()
                    msgId = id
                } finally {
                    d.endTransaction()
                }
            }.get()
        }.isSuccess
        if (!ok) {
            log("抱朴引擎：用户消息落库失败（session=$sessionId），本次不发 MessagePersisted")
            return -1L
        }
        onEvent?.invoke(EngineEvent.MessagePersisted(msgId, HistoryMessage.ROLE_USER, imageRelPaths))
        return msgId
    }

    /**
     * 710 · 品行六条观察点（**只记日志，不拦不改**）：把一次工具尝试喂给 [conductWatch]，
     * 命中「同参连续重试」「疑似绕闸」就按 warn 行记日志，随后照原流程继续。
     *
     * 意图键＝常见目标参数里第一个非空值（路径/文件名/网址/查询…）；没有目标参数时留空
     * （不参与绕闸匹配）。参数键＝全部参数按键排序拼接（保证比对确定）。
     */
    private fun noteConductAttempt(
        step: Int,
        call: ToolCall?,
        outcome: com.example.zhengdao.baopu.conduct.ConductOutcome,
    ) {
        conductObserver.noteAttempt(step, call?.name, call?.arguments, outcome)
    }

    /** assistant 消息：流结束一次性落库（判据 7：流式期间内存累积，不每 token 写一次）。 */
    private fun persistAssistantMessage(sessionId: Long, raw: String) {
        // 213 批·答案先行（派工单 §1 次落点）：落库前删掉开头的铺垫句——本函数只加 2 行代码
        // ＋形参 text→raw 一处改名（原 blank 守卫改判 tidy 之后的文本），其余是注释。
        // 只删**不含事实的半句**——数字/路径/引用/代码块/表格一个字节都不动；词表见 AnswerFirstRules。
        // 全限定名是刻意的：文件头加 import 会挪动对账单里冻结的 zd-baopu-run 创建点。
        val text = com.example.zhengdao.baopu.AnswerFirstRules.tidy(raw)
        if (text != raw) log("抱朴引擎：答案先行删铺垫 ${raw.length - text.length} 字（只删开场白，不动事实）")
        // 710 · 品行六条输出侧黑名单：只 warn 不改写（text 一个字节不动；只记日志，不拦不判）。
        conductObserver.scanOutput(text)
        if (text.isBlank()) return
        var msgId = -1L
        // P2-3：同 persistUserMessage——等提交 + 事件在事务外
        val ok = runCatching {
            db.write { d ->
                d.beginTransaction()
                try {
                    val now = clock.nowMillis()
                    val seq = nextSeq(d, sessionId)
                    val m = BaopuSql.insertMessage(sessionId, seq, HistoryMessage.ROLE_ASSISTANT, now, "done")
                    d.execSQL(m.sql, m.args)
                    val id = lastInsertId(d)
                    val p = BaopuSql.insertPart(id, 0, "text", text, now)
                    d.execSQL(p.sql, p.args)
                    val t = BaopuSql.touchSession(sessionId, now, text.take(80))
                    d.execSQL(t.sql, t.args)
                    d.setTransactionSuccessful()
                    msgId = id
                } finally {
                    d.endTransaction()
                }
            }.get()
        }.isSuccess
        if (!ok) {
            log("抱朴引擎：assistant 消息落库失败（session=$sessionId），本次不发 MessagePersisted")
            return
        }
        onEvent?.invoke(EngineEvent.MessagePersisted(msgId, HistoryMessage.ROLE_ASSISTANT))
    }

    /**
     * 755：失败/工具报错事件的**当场**归因（发射那一刻算一次，随事件落账）。
     *
     * · 指针已立**且属于本会话**（stepRefArmed ＋ planSessionId 对上——恢复确认这类
     *   不先进 runLoop 的路径上，内存指针可能是别的会话/上一轮的旧计划）才认内存计划；
     *   否则传空表——旧 doing 不冒充本轮归因；
     * · 空指针时才查一次库里有没有计划史（区分 no-plan／tool-failed-early；
     *   指针已立且有计划时根本不碰库）；查库炸按"没有计划史"走——两个去向
     *   都是显式 unattributed，不猜步号，也不许让归因把落库链路带炸；
     * · 没有事后回扫：输入只有内存指针与这一条 EXISTS 式读，日志/账行一概不看。
     */
    private fun stepRefNow(sessionId: Long): StepRef {
        val plan = if (stepRefArmed && planSessionId == sessionId) {
            planController.currentPlan()
        } else {
            emptyList()
        }
        if (plan.isNotEmpty()) return StepRef.from(plan, storeHasPlan = true)
        val hasPlanHistory = runCatching { SessionPlanStore(db).latest(sessionId) != null }
            .getOrDefault(false)
        return StepRef.from(plan, hasPlanHistory)
    }

    /** 工具交换（入参 + 围栏后的出参）落一条 tool part：会话里看得见（设计 §9 施工细节）。 */
    private fun persistToolExchange(sessionId: Long, step: Int, tool: String, wrapped: String) {
        // P2-3：`.get()` 等提交；失败落日志（旧实现丢弃 Future ⇒ 工具结果丢了你都不知道）
        // 755：成败先判一次（ok 与 err 同一把尺）；失败 ⇒ 当场归因，随这一行落 step_ref。
        val exchangeOk = RunLoopRules.toolExchangeOk(wrapped)
        val stepRef = if (exchangeOk) null else stepRefNow(sessionId).wire
        val ok = runCatching {
            db.write { d ->
                d.beginTransaction()
                try {
                    val now = clock.nowMillis()
                    val seq = nextSeq(d, sessionId)
                    val m = BaopuSql.insertMessage(sessionId, seq, HistoryMessage.ROLE_ASSISTANT, now, "done")
                    d.execSQL(m.sql, m.args)
                    val msgId = lastInsertId(d)
                    val payload = org.json.JSONObject()
                        .put("tool", tool)
                        .put("step", step)
                        .put("result", wrapped)
                        .toString()
                    val p = BaopuSql.insertPart(msgId, 0, "tool", payload, now)
                    d.execSQL(p.sql, p.args)
                    val rl = BaopuSql.insertRunLog(
                        sessionId = sessionId,
                        step = step,
                        state = "Acting",
                        model = provider.model,
                        tokensIn = 0,
                        tokensOut = 0,
                        tokensInEst = 0,
                        tokensOutEst = 0,
                        tool = tool,
                        ok = exchangeOk,
                        latencyMs = 0,
                        // 第六百三十一批：失败线索写进 err（成功恒空串）。620 的归因与反思器
                        // 的分类都读这一列——原先恒 `err = ""` 让那两处永远读到空。
                        err = RunLoopRules.runLogErr(wrapped),
                        createdAt = now,
                        // 755：失败行的当场归因（三态线）；成功行 null（门只盖失败）。
                        stepRef = stepRef,
                    )
                    d.execSQL(rl.sql, rl.args)
                    d.setTransactionSuccessful()
                } finally {
                    d.endTransaction()
                }
            }.get()
        }.isSuccess
        if (!ok) log("抱朴引擎：工具交换落库失败（session=$sessionId, tool=$tool）")
    }

    // ── 第二百一十四批 · 编排批账（§3.5；run_log 新行型，**不动表结构/VERSION**） ──

    /**
     * 批首行：`state="BatchCheckpoint"`，payload 写进 `err` 列。
     *
     * 为什么 `tool=""`：`BaopuSql.RUN_LOG_STEPS_SELECT` 只取 `tool != ''` 的行
     * （界面「本步跑了哪些工具」）——空工具名让批账**不进**步活动列表，只做取证。
     */
    private fun persistBatchCheckpoint(
        sessionId: Long,
        step: Int,
        collector: BatchCollector,
        stages: List<ToolStage>,
    ) {
        val payload = BatchRules.checkpointStart(collector.batchId, step, collector.calls, stages)
        val rl = BaopuSql.insertRunLog(
            sessionId = sessionId,
            step = step,
            state = "BatchCheckpoint",
            model = provider.model,
            tokensIn = 0,
            tokensOut = 0,
            tokensInEst = 0,
            tokensOutEst = 0,
            tool = "",
            ok = true,
            latencyMs = 0,
            err = payload,
            createdAt = clock.nowMillis(),
        )
        runCatching { db.write { d -> d.execSQL(rl.sql, rl.args) }.get() }
            .onFailure {
                log(
                    "抱朴编排：批 checkpoint 落库失败（${collector.batchId}）" +
                        "${it.javaClass.simpleName}: ${it.message}",
                )
            }
    }

    /** 段收口：UPDATE 本批那一行（`MAX(id)` 的 BatchCheckpoint）——不新增行。 */
    private fun updateBatchCheckpoint(sessionId: Long, payload: String) {
        runCatching {
            db.write { d ->
                d.execSQL(
                    "UPDATE run_log SET err = ? WHERE id = " +
                        "(SELECT MAX(id) FROM run_log WHERE session_id = ? AND state = 'BatchCheckpoint')",
                    arrayOf<Any?>(payload, sessionId.toString()),
                )
            }.get()
        }.onFailure {
            log("抱朴编排：批 checkpoint 段收口更新失败 ${it.javaClass.simpleName}: ${it.message}")
        }
    }

    /**
     * 标「中断于第 N 步」（续跑时）。
     *
     * **不再往 `notice` 里写一遍**：会话头已经有红字「上次中断于第 N 步（进程当时被杀了）」
     * ＋「续跑」按钮，两条同时出现就是同一句话说两遍（2026-10-17 真机实测）。
     */
    private fun markInterrupted(sessionId: Long, interruptedStepValue: Int) {
        _interruptedStep.intValue = interruptedStepValue
    }

    /** 续跑起点 = 落库的 interrupted_step（没有就从 0 起）。 */
    private fun stepOf(sessionId: Long): Int = db.read { d ->
        d.rawQuery(
            "SELECT COALESCE(interrupted_step, -1) FROM session WHERE id = ?",
            arrayOf(sessionId.toString()),
        ).use { c -> if (c.moveToFirst()) c.getInt(0) else RunRules.NOT_INTERRUPTED }
            .coerceAtLeast(0)
    }

    // ── 压缩（最小接线） ──────────────────────────────────────────────────

    /**
     * **真跑一次压缩**（第十三批 A 段 —— 替换刀 0b 留下的恒返回 null 的桩）。
     *
     * 桩的问题（派工单 §1 现状证据）：只选区 + 记日志，恒 null ⇒ 长会话反复进
     * `COMPRESSING` 却什么都没压，最后靠 `MAX_STEPS`（现 300＝3 段×100，见 RunRules）硬刹车——用户看到的
     * 「压缩中」一直是假的。
     *
     * 现在交给 [CompressionRunner]（内核：选区 → 判通道 → 一次非流式补全 → 解析 →
     * 落库）。引擎这里只做两件事：
     * 1. 成功 ⇒ 把被压的 id 并进 [compressedIds]（**组装时跳过它们**是压缩真正生效
     *    的那一半——不跳过，光有摘要等于没压，旧消息照样占满窗口）；
     * 2. 跳过/失败/冷却 ⇒ 返回 null，**本轮按没压继续跑**（压缩是优化，不配让整轮陪葬）。
     */
    private fun runCompression(
        sessionId: Long,
        step: Int,
        history: List<HistoryMessage>,
        provider: Provider,
        previousSummary: String?,
    ): String? {
        // 第八十七批 R1：压缩也是轨迹里的一种边界（耗时/成没成都要看得见——
        // 「压缩中」曾经假了十三批，就是因为没人记它到底跑没跑成）。
        val compressStartedAt = clock.nowMillis()
        val outcome = compression.runOnce(
            sessionId, history, provider, step,
            // 第十六批：把 compressedIds 传给内核扣选区（「压过的不再重发」）——
            // 组装跳过、条数判据、压缩选区三处从此同源，不再各算各的。
            skipIds = compressedIds,
            previousSummary = previousSummary,
        )
        trace.noteCompress(
            step = step,
            startedAtMs = compressStartedAt,
            status = when (outcome) {
                is CompressionRunner.Outcome.Ok -> TraceStatus.OK
                is CompressionRunner.Outcome.Skipped -> TraceStatus.SKIPPED
                is CompressionRunner.Outcome.Cooling -> TraceStatus.SKIPPED
                is CompressionRunner.Outcome.Failed -> TraceStatus.FAILED
            },
            failureKind = when (outcome) {
                is CompressionRunner.Outcome.Failed ->
                    FailurePolicy.classifyModel("HTTP ${outcome.code} ${outcome.message}")
                else -> null
            },
        )
        return when (outcome) {
            is CompressionRunner.Outcome.Ok -> {
                val added = outcome.record.compressedIds.size
                compressedIds = compressedIds + outcome.record.compressedIds
                log("抱朴引擎：压缩完成，累计已压 ${compressedIds.size} 条（本轮新增 $added 条）")
                outcome.record.summary
            }

            is CompressionRunner.Outcome.Skipped -> {
                log("抱朴引擎：本次不压——${outcome.reason}")
                null
            }

            // 失败与冷却：内核已记 run_log，这里连日志都不重复打（避免两处各说一遍口径）
            is CompressionRunner.Outcome.Failed -> null
            is CompressionRunner.Outcome.Cooling -> null
        }
    }

    // ── spill（第 ⑤ 段配套） ──────────────────────────────────────────────

    /**
     * spill 落盘：落工作区内 `.baopu-spill/`（read_file 够得着——范围读的前提）。
     *
     * 第九十二批：文件名后缀加了**自增序号**。并行读之后这个函数会被几个读线程同时调，
     * 而旧名字只到毫秒——同一毫秒里两个同名工具各溢出一份，后写的会把先写的覆盖掉，
     * 两条回灌于是指向同一个文件（内容只剩一份）。加序号是唯一不依赖时钟精度的解法。
     */
    private fun writeSpill(sessionId: Long, name: String, text: String): SpillResult? = runCatching {
        val dir = File(spillRoot(), ".baopu-spill")
        dir.mkdirs()
        val f = File(
            dir,
            "spill-s$sessionId-$name-${clock.nowMillis()}-${spillSeq.incrementAndGet()}.txt",
        )
        f.writeText(text, Charsets.UTF_8)
        SpillResult(f, text.length)
    }.getOrNull().also {
        if (it == null) log("抱朴引擎：spill 落盘失败（$name，${text.length} 字符）")
    }

    // ── db 小工具 ─────────────────────────────────────────────────────────

    /**
     * 读历史（C 段：**含工具结果回灌**——被杀续跑原来只取 `kind='text'`，
     * 模型因此对不上账；判据 J9）。
     *
     * SQL 取全部 part（不再按 kind 过滤），映射判据全在纯函数 [HistoryCodec]
     * （JVM 直测）；顺序 = `message.seq ASC, part.seq ASC` ⇒ 与在线时一致
     * （工具结果紧跟发起它的那轮——落库时就这个顺序）。
     *
     * 第十七批例外：`kind='plan'` 的 part **不进历史**——计划是给用户看的
     * （工作计划卡），模型侧的计划回灌是 update_plan 的 tool part（执行结果
     * 已经含摘要）。放它进去等于让模型读一嘴裸 JSON，白白吃上下文。
     */
    private fun loadHistory(sessionId: Long): List<HistoryMessage> = db.read { d ->
        d.rawQuery(
            "SELECT message.id, message.role, part.kind, part.payload FROM message " +
                "LEFT JOIN part ON part.message_id = message.id " +
                "WHERE message.session_id = ? AND (part.kind IS NULL OR part.kind <> 'plan') " +
                "ORDER BY message.seq ASC, part.seq ASC",
            arrayOf(sessionId.toString()),
        ).use { c ->
            val rows = mutableListOf<HistoryRow>()
            var n = 0
            while (c.moveToNext()) {
                rows += HistoryRow(
                    id = "db-${n++}",
                    role = c.getString(1),
                    kind = if (c.isNull(2)) null else c.getString(2),
                    payload = if (c.isNull(3)) "" else c.getString(3),
                )
            }
            HistoryCodec.decode(rows)
        }
    }

    private fun nextSeq(d: android.database.sqlite.SQLiteDatabase, sessionId: Long): Int =
        d.rawQuery(
            "SELECT COALESCE(MAX(seq), -1) + 1 FROM message WHERE session_id = ?",
            arrayOf(sessionId.toString()),
        ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

    private fun lastInsertId(d: android.database.sqlite.SQLiteDatabase): Long =
        d.rawQuery("SELECT last_insert_rowid()", null).use { c -> if (c.moveToFirst()) c.getLong(0) else -1L }
}

/**
 * 一步的用量读数 ＋ 步号 ＋ 这步耗时（第三十八批 A 段，[RunEngine.onUsage] 的参数）。
 *
 * 为什么不直接传 `LlmUsage`（派工单 §1.1 的片段就只写了它）：§1.2 要每步列表带
 * 「步骤号、耗时 ms」，而这两样只有引擎知道——壳层按回调到达顺序编号，遇到
 * 「中间某步服务端没返 usage」就把第 3 步标成第 2 步，那是编数。
 * 申报在交付报告的「与文档偏差」一节（形制没变：还是可空 `var` lambda、还是
 * `persistUsage` 同一处调）。
 *
 * `elapsedMs < 0` = 未知（续跑开局没有开步时刻）⇒ 界面不显示耗时那一截。
 */
data class BaopuUsageStep(
    val step: Int,
    val usage: LlmUsage,
    val elapsedMs: Long,
)

/**
 * 第三百七十八批③：这一轮该不该弹 ask_user 的卡（纯函数，JVM 直测）。
 *
 * 判定走 [TaskModeBoundary.classify]（:policy 的任务/闲聊判据，词表一字未动）：
 * 任务态才问，闲聊态不打扰。保守方向写死一条：**没有本轮原话**（续跑、插话轮、
 * 队列取出轮）一律放行——宁可多问一张，不把该问的吞了（与判态的"宁可漏判进不了
 * 禁令、不把玩笑当办事"同一个方向：闸只在"确实是闲聊"时才拦）。
 *
 * 判据③的读数口：同一句话判 TASK ⇒ true（卡照弹）、判 CHAT ⇒ false（不弹）——
 * 弹卡次数因此不同。生产接线点在 [RunEngine.askModeGate]（handleSerialCall 首位）；
 * MediatorWiring 归 379，本单只调判定函数，接线点已在交付报告报备。
 */
internal fun askAllowedForTurn(userText: String?): Boolean {
    val text = userText?.trim().orEmpty()
    if (text.isEmpty()) return true
    return TaskModeBoundary.classify(text) == TaskMode.TASK
}
