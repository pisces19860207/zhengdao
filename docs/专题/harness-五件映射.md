# harness 五件映射与缺口清单（791）

> 分支 `feat/harness-five` ｜ 工作树 `wt-791` ｜ 基线 origin/main `3a3cd2d3e`（2026-11-29）｜ **纯文档，零代码改动**。
> 引据一律真实路径与行号（基线 `3a3cd2d3e` 时点全仓 grep/读文件实测；行号漂移不红，**文不对码才红**——944 同款口径）。
> 路径前缀：`B` = `app/src/main/java/com/example/zhengdao/baopu`，`Z` = `app/src/main/java/com/example/zhengdao`（下文 `B/agent/RunEngine.kt:2147` 即全路径）。
> 「零消费」查法（三法，正文出现「零消费」处均已做）：①全仓 grep 符号名；②反查 import 与装配点（`B/BaopuRuntime.kt`）；③grep main 生产调用面（排除 `app/src/test`、`tools/`）。

## 〇、为什么做

我们做的本质是给模型配 harness，但**没人把五件摊开说清**：哪件落在哪个包、谁消费、哪里是空的。
不摊开，讨论架构就只能靠比喻。本文按五件各立一节，每节给四样：**落点（包/文件:行）｜实际消费方｜缺口｜比主流多什么/少什么**——只谈脚手架，不谈模型内部（§十边界）。

## 〇.五、五件定义与主流参照

| 件 | 一句话 | 本仓主落点包 |
|---|---|---|
| ① Loop | 谁在循环：回合驱动 / 工具返回再喂 / 重试上限 | `B/agent/`（RunEngine＋RunRules＋RunLoopRules） |
| ② ToolUse | 工具注册 / 权限 / 租约 / 结果回填 | `B/agent/ToolRegistry.kt`、`B/agent/GuardPipeline.kt`、`B/authz/` |
| ③ Observation | 环境与工具返回怎么进上下文（截断/摘要/引用/落盘） | `B/agent/GuardPipeline.kt`（围栏/spill）、`B/ContextAssembler.kt`（压缩）、`B/agent/CompressionRunner.kt` |
| ④ Context | 上下文怎么拼（系统提示/记忆/技能/读数/经验），各源优先级与预算 | `B/ContextAssembler.kt`＋`B/PersonaInjection.kt`＋`B/Memory.kt` |
| ⑤ Completion | 怎么算一轮结束（收工判定/验收/写账） | `B/agent/RunEngine.kt`（settle）＋`B/verify/ArtifactVerifier.kt`＋`B/agent/AnswerGate.kt` |

主流参照物（定性对拍用，○ 约定：是公开形态知识，不是量化基准）：**OpenAI/Anthropic function calling 形态**（原生 `role=tool`/`tool_use`–`tool_result` 消息配对、一次响应多条工具调用、provider strict/grammar 级 schema 约束）；**Google Harness²**（本仓 `docs/抱朴-现行架构-2026-10-24.md` §4.3 已核：系统提示/行为准则/记忆/工具使用指南/子代理/技能/脚本/插件八件＋经验档案）；**LangGraph/Temporal 类**（checkpoint/事件日志形态，本仓只抄结构不引运行时，同 §5 选型原则）。

## 一、① Loop（循环件）

**一句话**：单步 function-calling 循环——回合四口（发送/续跑/批准/排队）收敛进 `runLoop`，每步「拼上下文→调模型→解析工具调用→过闸执行→回填再喂」，七道熔断全带常量与人话文案。

### 1.1 落点与消费方

| 环节 | 落点（文件:行） | 实际消费方 |
|---|---|---|
| 循环入口 `runLoop`（四口收敛＋run 级计数器统一复位） | `B/agent/RunEngine.kt:2147`（复位 `:906`）；四口：`send :1094`、`resume :1988`、`drainQueue :1280`、跨重启排队恢复 `restoreQueuedTurns :1169` | UI 会话层（ChatController）、无人值守、语音、定时/日程触发（399） |
| 每步模型调用 `streamRound`（单步一问） | 调用 `B/agent/RunEngine.kt:2644`；定义 `:3661` | runLoop 步循环本体 |
| 每步 tools 数组唯一组装点 | `B/agent/RunEngine.kt:2601-2611`（只读 `ToolRegistry.visibleSpecs` `B/agent/ToolRegistry.kt:1250`；门禁 ProgressiveToolsTest G2 钉「全仓只此一处」） | LlmClient encode 侧（OpenAI/Gemini/Anthropic 三 wire） |
| 工具执行 | 串行 `pipeline.execute` `B/agent/RunEngine.kt:4807-4811`；并行读 `:5717-5729` | GuardPipeline→`spec.executor`（`B/agent/GuardPipeline.kt:115-133` 单线程池＋timeout） |
| **工具返回再喂** | `history += HistoryMessage(ROLE_ASSISTANT, wrapped)` `B/agent/RunEngine.kt:4568-4572`（Failed `:4611-4615`、Rejected `:4658-4662`） | 下一步 `assemble→streamRound`（历史纯文本，无原生配对） |
| 步数刹车 | `B/agent/RunEngine.kt:3204-3211`；`MAX_STEPS=300`（3 段×100）`B/kernel/BaopuKernel.kt:196,177`；判据 `B/agent/RunRules.kt:88` | 步循环头；到线 settle DONE＋「继续」重新计步 |
| 无进展熔断（连续 12 步工具结果无新内容） | `B/agent/RunEngine.kt:3254-3272`；`NO_PROGRESS_STEPS=12` `B/kernel/BaopuKernel.kt:214` | 步循环头；熔断即停轮问人 |
| 同参打转熔断（同工具同参 ≥3 次） | `REPEAT_CALL_LIMIT=3` `B/kernel/BaopuKernel.kt:206`；派发处 `B/agent/RunEngine.kt:2885-2905` | 步循环派发 |
| 坏参数重试（只 1 次，重试也计步计无进展） | `MAX_BAD_ARGS_RETRIES=1` `B/agent/RunRules.kt:99,118`；回灌 `B/agent/RunEngine.kt:3040-3087`；文案 `B/agent/RunLoopRules.kt:137,152` | runLoop BadArgs 分支 |
| 工具连续失败问人 | `MAX_TOOL_FAILURES=3` `B/kernel/BaopuKernel.kt:217`；`shouldAskUser` `B/agent/RunRules.kt:150` | runLoop Failed 分支 |
| 通道熔断/自动切换（≤2 次） | `STREAM_WAIT_TIMEOUT_MS=90s` `B/agent/RunRules.kt:169`；`shouldBreakChannel :172`；`channelDecision :192`；`MAX_CHANNEL_SWITCHES=2` `B/kernel/BaopuKernel.kt:226` | runLoop Failed 分支 `B/agent/RunEngine.kt:3085-3120` |
| 段检查点（每 100 步记账行） | `B/agent/RunEngine.kt:3235-3244`；`STEP_SEGMENTS=3` `B/kernel/BaopuKernel.kt:177` | run_log 记账 |
| 运行中插话注入 | `drainInterjections` `B/agent/RunEngine.kt:3284-3297` | 安全点进 history 当 ROLE_USER＋落库 |

### 1.2 缺口

1. **缺编排模式**：183 设计单「一次请求多条 tool_calls＋分段预算＋批边界确认」未实现——现每步只发一批、批内仅只读三路并行（`B/agent/ToolScheduling.kt:70`），`batch.recordDone` `B/agent/RunEngine.kt:4574` 只在编排开时启用（`docs/抱朴-现行架构-2026-10-24.md` §4.1 自述为设计单）。
2. **缺自动退避重试**：模型端 429/5xx 只有「换通道（≤2 次）→熔断停轮问人」两条路（`B/agent/RunRules.kt:169-192`），没有等待退避后原地重试的第三条路。
3. **缺步级 token 熔断**：`runTokens` 只记账不刹车（`B/agent/RunEngine.kt:837,3244`）——熔断家族七道全是「次数/步数」口径，没有一道按 token 花费停轮。

### 1.3 比主流多/少

- **多**：熔断家族七道（步数/无进展/打转/坏参/工具失败/通道/流等待）全有常量＋纯函数判据＋人话文案（`B/agent/RunLoopRules.kt:97-168`）；跨重启续跑三件套（run_queue/interrupted_step/compression 表）；段检查点记账；停机安全点与插话注入。
- **少**：一次响应多条工具调用的编排模式未实现（183）；无退避重试（主流客户端普遍有 429/5xx 退避）；无 token 口径的运行预算熔断。

## 二、② ToolUse（工具件）

**一句话**：三条链——注册表（119 条静态＋MCP 动态）、闸（五段闸序收进 GuardPipeline）、回填（围栏文本→历史→三连写落库）；外加一套租约（同类动作批量授权）。

### 2.1 注册表

| 环节 | 落点 | 实际消费方 |
|---|---|---|
| 静态注册 **119 条** `Entry("`（本机 `grep -c` 实测），一张表 | `B/agent/ToolRegistry.kt:1746`（条目 1748-1956） | 装配 `BaopuToolCatalog.loadInto :1965-1973`（装配点 `B/BaopuRuntime.kt:409`） |
| `ToolSpec` 11 字段（name/desc/inputSchema/permission/timeoutMs/group/riskTier/readOnly/parallelSafe/onUserApproved/executor；描述上限 500 字） | `B/agent/ToolRegistry.kt:776-836`（`MAX_DESC :840`） | GuardPipeline ① 段 `:505-515`；encode 侧 `B/agent/RunEngine.kt:2601-2611` |
| `ToolGroup` **19 组**（MCP 唯一 `dynamic=true`；组管可见性不管权限） | `B/agent/ToolRegistry.kt:57-164`（MCP `:106-110`） | `visibleSpecs :1250`＝可见组∩用户开关∩会话解锁∩MCP 装载名单 |
| 运行时注册两条 `write_skill`/`append_persona` | `B/BaopuRuntime.kt:556,570` | `register :1132-1153`（「默认可见必须只读」装配期 fail-closed） |
| MCP 外部工具动态注册/注销（wireName `mcp_<server>_<tool>`） | `B/mcp/McpToolSource.kt:296`（注销 `:549`；`B/mcp/McpToolAssembly.kt:22`） | 预算装配 `McpBudgetWiring.assembleForStep` `B/mcp/McpBudgetWiring.kt:86-119`（引擎每步调 `B/agent/RunEngine.kt:2531`） |
| MCP 占用拨盘 4–20 默认 8 | `Z/ui/baopu/McpBudgetDial.kt:17-20`；算法侧默认 0.08 `B/mcp/McpToolBudget.kt:24` | 设置页滑杆→`McpBudgetStore.setRatio`→assembleForStep |
| 渐进披露（免解锁不进名册九件 / 默认开清单） | `UNLOCK_FREE_SILENT :227-232`、`DEFAULT_ENABLED :1534` 起 | 名册与解锁判定 `:1226,1378-1416` |

### 2.2 闸（权限/守卫/确认/租约）

| 环节 | 落点 | 实际消费方 |
|---|---|---|
| 五段闸序 `prepareImpl`（停机缝→①注册表+Schema→②路径守卫→预读回执→③风险→契约偏离→249 授权链→租约闸） | `B/agent/GuardPipeline.kt:501-809`（生产唯一装配 `B/BaopuRuntime.kt:1055-1068`） | `RunEngine.handleSerialCall :4758-4925`（前置闸链 `:4770-4791`→`pipeline.execute :4807`） |
| ② 路径守卫 `guardPath`（拒系统/凭据目录、原件区红线、外域 scheme、批量原子拒） | `B/agent/GuardPipeline.kt:1113-1180`（红线 `:1140-1142`） | 全部涉路径工具 |
| ③ 风险矩阵 R0–R3（未分类按 R2 必问 fail-closed） | `RiskGate.judge` `B/RiskGate.kt:54`；`RiskClass` `B/RiskMatrix.kt:22`；fail-closed `B/agent/GuardPipeline.kt:662-668` | 全部调用 |
| 问人档位三档（严格/标准/放权；硬线 R3/未分类任何档都问） | `AskTierRules.decide` `B/agent/AskGovernance.kt:104-115`；`AskHardLines.hardAsk :66-70` | 管线 `:681-690`；UI 切档 `Z/ui/SettingsScreen.kt:217-232` |
| 249 任务级授权链 `decide`（ALLOW=免卡先入库/REJECT=硬拒记偏差账） | `B/authz/TaskGrantWire.kt:365`；管线 `B/agent/GuardPipeline.kt:751-782`；落账 `recordApplied :476`（管线 `:977`） | R2/R3 免卡/硬拒判定 |
| 租约闸三口（出卡前报价/拒绝记/用一次） | `B/authz/LeaseGate.kt:51,59,62`（`LiveLeaseGate :76-118`；管线 `:797,:565,:658,:776,:882`） | 确认卡报价；同 类目 免卡 `LeaseStore.hit :131` |
| 租约账本与内存账（内存权威、盘是证据、重启不复活；`.leases.jsonl` 七种 kind） | `B/authz/LeaseStore.kt:97,131,39,210,273`；`B/authz/LeaseLedger.kt:26-34` | grant/hit/expire/降权全链 |
| 确认卡（NeedsConfirm→挂起出卡；批准只跳③其余闸原样） | `B/agent/RunEngine.kt:4852-4858`；`B/agent/GuardPipeline.kt:1016-1035`；租约授予 `B/agent/ConfirmFlow.kt:421-424` | 人（卡面 `Z/ui/baopu/BaopuConfirmCard.kt:228`） |
| MCP 服务端反向租约闸（外部调用方无卡可答⇒fail closed） | `B/mcp/server/McpCallLease.kt:1-46`（584 单，与引擎同一本 LeaseStore） | 外部 Agent 经 MCP 调工具 |

### 2.3 回填

| 环节 | 落点 | 实际消费方 |
|---|---|---|
| 三协议解码 `decode` | `B/agent/RunEngine.kt:3703`；`B/agent/ToolCallCodec.kt:100,119,151` | streamRound |
| 排段（打转熔断在派发处；写单飞、段间硬屏障） | `ToolScheduling.plan` `B/agent/ToolScheduling.kt:100`（`MAX_READ_PARALLEL=3 :70`）；`B/agent/RunEngine.kt:2853-2984` | 步循环 |
| 执行器本体 `spec.executor`（串行单线程池+timeout；并行读独立池） | `B/agent/GuardPipeline.kt:115-133,998-1002,154-158` | 各工具 |
| 结果围栏与 spill（详见③） | `finish/fenceOutput` `B/agent/GuardPipeline.kt:871-928,1044-1072` | 回灌文本 |
| 结果 append 进历史 | `handleToolResult` `B/agent/RunEngine.kt:4516-4699` | 下一步模型 |
| 三连写落库（message＋tool part＋run_log 行，一事务） | `persistToolExchange` `B/agent/RunEngine.kt:5908-5956` | 会话 UI、续跑 loadHistory（`HistoryCodec.kt:23-45`）、620 归因/反思器 |
| 失败线索进 `run_log.err`（12 键固定短句→保语义截断→抹路径，≤200 字） | `B/agent/RunLoopRules.kt:213,225`；码表唯一份 `B/agent/ToolErrCodes.kt:5-13` | `B/agent/RunEngine.kt:5941-5943` 写入；620 归因/反思器读 |
| 失败建议回灌＋三级代跑梯子（代跑仅限只读免确认，重跑仍过全闸） | `ToolFailureAdvisor.advise` `B/agent/RunEngine.kt:4595-4604`；`fallbackLadder :4200-4254`（`rerunOnce` `:4296`） | runLoop Failed 分支 |
| 写成功后的账（208 决策账 auto_act＋授权链 `<opId>:applied`＋文件操作账） | `writeLedgers` `B/agent/GuardPipeline.kt:936-995`（`recordFileOps :909,1375`） | 决策中心/审计 |

### 2.4 缺口

1. **授权链缺开单口**：`TaskGrantWire.buildOffer` `B/authz/TaskGrantWire.kt:228` 与 `openGrant :280` 在 main 生产源码**零消费**（三法查实：全仓 grep 仅 `B/law/EmergencyGate.kt:22` 注释「门禁反钉」提及）——授权链只有「判」（decide）没有「开单」，任务级授权实际只由确认卡+租约承担。
2. **租约缺用户撤销接线**：`ConfirmFlow.endRun :444`、`endSession :447`、`revokeGrants :456` 的 KDoc 写明用途（引擎收尾/设置页一键撤销）但 main **零调用**——租约终止实际只有到期/降权/进程重启三条路。
3. **缺生成时 schema 约束**：schema 校验在 decode **之后**（坏参判语法/Schema 两类再重试 1 次，`B/agent/ToolCallCodec.kt`＋`B/agent/RunRules.kt:99`）；主流 provider strict/grammar 模式可在解码端强约束生成。
4. **缺原生 tool 配对回执**：回灌统一是 `ROLE_ASSISTANT` 的 `local-tool-*` 围栏文本（`B/agent/RunEngine.kt:4568`），三条协议同形——模型看不到 `tool_call id` 配对（188 门禁钉住该形态，属已裁定的取舍，但缺意大利语是事实）。

### 2.5 比主流多/少

- **多**：五段闸序＋租约闸＋问人档位三层叠闸；渐进披露（组解锁＋免解锁名册）；MCP 按预算按需装配（pin→意图预筛→LRU，整装整卸）；「默认可见必须只读」装配期 fail-closed（`B/agent/ToolRegistry.kt:1132-1153`）；失败代跑梯子重跑仍过全闸。
- **少**：无原生 `role=tool` 消息配对；授权链开单口与租约撤销口未接线；并行仅限只读三路（主流 provider 原生 parallel tool calls 无此限）；无生成时 schema 强约束。

## 三、③ Observation（观察件）

**一句话**：工具出参统一围栏→超 4000 字落盘改摘要→压缩按「窗口 70%／900k」触发且不删原文→环境进上下文的唯一通道是工具；落盘五本账（run_log/run_trace/compression/artifact/黑匣子）。

### 3.1 落点与消费方

| 环节 | 落点 | 实际消费方 |
|---|---|---|
| 出参统一围栏 `<tool_result>`（DataFence.wrap） | `B/agent/GuardPipeline.kt:99-103,1050` | 模型历史；围栏判定 `B/agent/HistoryCodec.kt:45` |
| **截断主闸：超 4000 字 spill 落盘改摘要回灌** | `B/agent/GuardPipeline.kt:1049-1061`；`SPILL_THRESHOLD_CHARS=4000` `B/kernel/BaopuKernel.kt:152` | `B/agent/RunEngine.kt:4567-4578` |
| spill 落 `.baopu-spill/spill-s<会话>-…txt`，`read_file` offset/limit 读回 | `B/agent/RunEngine.kt:6097-6110` | 模型（read_file）＋评测扫点（`B/eval/EvalHarness.kt:138`） |
| spill 失败才硬截 2000 字并明说「不静默丢」 | `B/agent/GuardPipeline.kt:1064-1070`；`SPILL_SNIPPET_CHARS=2000` `B/kernel/BaopuKernel.kt:155` | 同上 |
| 编排批回灌整条 ≤1500 字、单条超限截断打标 | `B/agent/BatchRules.kt:28,130,169` | 批末合成编号文本（`B/agent/RunEngine.kt:4565-4578`） |
| 压缩触发线 `min(窗口×0.70, 900k)`（条数只定「能不能压」） | `B/ContextAssembler.kt:155-172`（0.70 `B/kernel/BaopuKernel.kt:236`；900k `:245`） | `B/agent/RunEngine.kt:2479-2501` |
| 压缩执行（摘要 ≤1024 token、温度 0.2、失败冷却 10 步、单次 ≤200 条） | `B/agent/CompressionRunner.kt:120-218`（`:228,231,234,145-152`） | `runCompression` `B/agent/RunEngine.kt:6046-6094` |
| 压缩**不删原文**：skipIds 渲染跳过＋COMPRESSION 段代言 | `B/ContextAssembler.kt:362-377`（选区 `KEEP_RECENT=4` `B/Compressor.kt:49`） | 每步 assemble |
| 压缩落库 `compression` 表＋重启恢复 | `B/BaopuDb.kt:437-478`；`restoreCompression` `B/agent/RunEngine.kt:980` | 续跑/UI 回看 |
| 引据缓存（人设≤3/知识库≤2/web≤2；示例域出卡一律拒） | `B/cards/OutputCitationSources.kt:25-34,93-95,131-134` | 出卡闸 `B/cards/OutputCitation.kt:114-115`（挂接 `Z/ui/baopu/BaopuChatController.kt:4637-4640`） |
| 日记证据三态 OBSERVED/CITED/INFERRED（缺省最保守） | `B/Diary.kt:38-43,61,91` | EPISODE 段渲染 `B/ContextAssembler.kt:351-359` |
| 工具交换三连写（message＋part 存围栏后全文＋run_log） | `B/agent/RunEngine.kt:5908-5956` | UI/续跑/归因反思 |
| run_trace 物理无正文字段（参数只留 16 位 argsHash） | `B/agent/RunTrace.kt:11-13,140-143` | `RunTraceStore.traceOf :374-379` |
| 轨迹黑匣子 jsonl（金吾卫喂入口） | `B/trace/TraceBlackbox.kt:248-257`；喂入 `B/agent/JinwuObserve.kt:150-161` | 体检单 `B/inspect/HealthRun.kt:250` |
| 环境观察进上下文**唯一通道＝工具** `learn_trace_summary`（≤300 字，敏感整条丢弃） | `B/agent/tools/LearnTools.kt:90-120`；`B/learn/TraceSummary.kt:5-42` | 模型（经工具结果进历史） |
| 提示词里的「环境」只有硬事实卡：工作区路径＋模型名 | `B/ContextAssembler.kt:20-25,478-490,331` | 每轮 prompt |
| 用户插话（运行中）进 history 当 ROLE_USER | `B/agent/RunEngine.kt:3284-3297,2474,2941` | 模型下一步 |

### 3.2 缺口

1. **`TOOL_RESULT_MAX_CHARS=8*1024` 零消费**：`B/kernel/BaopuKernel.kt:146` 全仓 grep 只有定义一行（三法查实）——回灌实际走 4000 字 spill，8k 硬闸是个未接线的死常量。
2. **环读数（LoopReadings）无生产写点**：`B/loops/LoopReadingsLedger.kt:25,38-49`（`环读数.jsonl` append/filesOf）全仓只有测试调用——下游读方 `B/ReadingFactsAdapter.kt:54-55` 活着，上游写入空转，读数链断在源头。
3. **时间/电量/通知零注入**：全仓找不到把当前时间/电量/通知读进 prompt 的代码（时间只做内部判据：记忆分层 `nowMillis` `B/ContextAssembler.kt:315`；通知是出站件 `B/BaopuCompletionNotifier.kt:85-97`）——主流 harness 普遍注入当前时间/工作目录等环境基线行，本仓 prompt 里模型不知道「今天几号」。
4. **R3 预算降级阶梯默认关闭**：`ENGAGED_BY_DEFAULT=false` `B/ContextBudget.kt:279`（`:326` execute 默认空表）——「压缩→截断→拒绝」三阶梯纯判定件被门禁钉住，无生产消费。
5. **引据不盖正文**：引据闸只挂出卡链与日记段（`Z/ui/baopu/BaopuChatController.kt:4637-4640`），普通文本回答里的数字没有引据强制（对照⑤ AnswerGate 只报不拦）。

### 3.3 比主流多/少

- **多**：spill 落盘＋`read_file` 读回（主流一般是整体截断或全文灌历史）；压缩不删原文可回看＋落库跨重启恢复；run_trace 物理无正文（隐私红线钉在数据形状上）；日记证据三态；失败线索 err 列三道隐私闸（`B/agent/RunLoopRules.kt:213-232`）。
- **少**：无统一回灌硬闸（8k 件未接线）；无时间等环境基线行；引据不盖普通正文；R3 阶梯默认关。

## 四、④ Context（上下文件）

**一句话**：段序枚举钉死（A 内核→B 全局→C 项目→硬事实→项目记忆→记忆召回→情景→压缩→历史→本轮），三判据保前缀稳定；人设/记忆/知识库有 token 预算，经验/校准/影响提示等九路信箱纯追加。

### 4.1 落点与消费方

| 源/环节 | 落点 | 实际消费方 | 预算 |
|---|---|---|---|
| 段序枚举（9 段，枚举序即优先级） | `B/ContextAssembler.kt:29-38`（拼装 `:260-397`） | 全部请求 | — |
| 前缀缓存三判据（顺序固定/记忆只增不改/压缩不动前缀） | `B/ContextAssembler.kt:104-109` | 提示词缓存/计费 | — |
| 引擎唯一组装薄封装（「引擎不私拼」判据 1） | `B/agent/RunEngine.kt:3410-3520`（`ContextAssembler.assemble :3445`） | `streamRound :2644` | — |
| 系统提示＝人设三层：常驻（A 内核＋B/C 各前三条）＋按需检索＋兜底索引行 | `B/PersonaInjection.kt:1-16,65,94`；`PersonaRules.assemble` `B/PersonaFiles.kt:48`（调用 `B/agent/RunEngine.kt:2250`） | PERSONA_A/B/C 段 | `RESIDENT_BUDGET_TOKENS=2500` `:65` |
| 硬事实卡（工作区路径＋模型名） | `B/ContextAssembler.kt:20-25,478-490,331` | HARD_FACTS 段 | — |
| 项目记忆（`记忆/项目记忆.md` 每轮读，缺失给 missingHint 不静默） | `ProjectMemory.load`（`B/agent/RunEngine.kt:3457-3460`） | PROJECT_MEMORY 段 | — |
| 记忆召回（A/B/C 分层＋待复核 90 天转级） | `trimToBudget` `B/agent/RunEngine.kt:2260`；`nowMillis` `B/ContextAssembler.kt:315` | MEMORY 段（sticky 在前、新召回在后，只增不改） | `RECALL_TOKEN_BUDGET=2000` `B/Memory.kt:111`（按窗口缩放 `B/ContextAssembler.kt:117-124`） |
| 情景记忆（日记召回＋检索查询） | `diaryQuery` `B/agent/RunEngine.kt:2358-2365`；渲染 `B/ContextAssembler.kt:351-359` | EPISODE 段 | 随 recall 预算 |
| 知识库自动注入（每轮用本轮输入检索一次，TopK 裁 2k） | `B/agent/RunEngine.kt:2330-2339` | turnNotes→CURRENT 段 | 2k（128 批口径，注释 `:2330`） |
| **技能**：正文零拼段——只走工具面（`write_skill`）与学习链 | 注册 `B/BaopuRuntime.kt:556`；学习卡 `:1384-1416` | 工具面（无技能段进 prompt） | — |
| **读数**：环读数账本无生产写点（见③缺口 2），进化档案只读不进上下文 | `B/loops/LoopReadingsLedger.kt:25`；收工反思「结果不进上下文」`B/agent/RunEngine.kt:3960-3990` | 无（读数链断在源头） | — |
| **经验**：判决经验一行「上次同类：做法⇒结果」（样本<5⇒不加一字） | `B/LearnContextNote.kt:85`；挂接 `B/agent/RunEngine.kt:2369-2371` | extraNotes 末段（405 铁律①） | 一行 |
| 校准注入（未装配/开关关/未命中⇒空表） | `B/calibration/`；挂接 `B/agent/RunEngine.kt:2373-2374` | extraNotes 末段（738） | — |
| 九路信箱纯追加：影响提示（≤40 字/8 秒去重）/调解器（≤60 字）/补问回灌/灵感/静默回想等 | 拼接处 `B/agent/RunEngine.kt:3456-3512` | extraNotes（取走即清、不重放、不破前缀） | 字数级（40/60/300），无 token 级 |
| 图片 | `B/VisionRules.kt:40,43-46` | assemble images | 4 张/36 MB |
| 历史预过滤（压过的旧消息由摘要代言，开关可消融） | 开关注入 `B/agent/RunEngine.kt:310`；拼装侧 `historySkipIds` `:3455` | HISTORY 段渲染 | — |

### 4.2 缺口

1. **单轮输入预算未接生产**：`min(窗口×0.6, 输出×0.9)` 判据在 `B/ContextAssembler.kt:216-219` 自述「本批没接生产，是刻意的」——线上没有「这一轮还能塞多少输入」的执行口（请求体 `max_tokens` 是输出上限）。
2. **追加面无 token 级仲裁**：九路追加源中仅记忆（≤2k）/知识库（2k）/人设常驻（2500）有 token 预算常量；影响提示/调解器/校准/经验/补问只有字数级上限（40/60/300 字），没有按 token 的统一预算器与优先级仲裁——超限时的取舍靠字数巧合不靠口径。
3. **技能不进上下文**：技能正文与「工具使用指南」零拼段（对照 Harness² 八件里的 tool-use guidelines 与 Claude Code 类把技能文件注入 prompt 的形态）——模型只能靠工具描述（≤500 字）与 `write_skill` 工具面间接用技能。
4. **读数源断供**：④要喂的「读数」在源头就断（环读数无生产写点，见③缺口 2）——「读数进上下文」目前只有 `learn_trace_summary` 一条工具路（≤300 字）。

### 4.3 比主流多/少

- **多**：段序钉死＋前缀稳定三判据（缓存友好，改段序即破门禁）；人设三层按需注入＋兜底索引（文件可长、上下文恒定）；记忆待复核 90 天转级；九路信箱「取走即清不重放」；压缩不动前缀。
- **少**：单轮输入预算未接生产；技能/工具使用指南不进系统提示；追加面无 token 级统一仲裁；token 估算只有字符系数法（中文×1.0、ASCII÷4、×1.15，`B/ContextAssembler.kt:138-145`），无真 tokenizer（与 usage 对拍 `*_est` 列校准）。

## 五、⑤ Completion（收工件）

**一句话**：收工判定＝模型纯文本不再发工具调用；收尾统一走 `settle` 九件事（中止/熔断也结账）；验收三层（收尾闸/答案自检/勘验对账）全只报不拦。

### 5.1 落点与消费方

| 环节 | 落点 | 实际消费方 |
|---|---|---|
| 收工判定＝纯文本分支 settle DONE | `B/agent/RunEngine.kt:2807-2849` | 每轮 Text 分支 |
| `RunState` 七态枚举 | `B/agent/RunEngine.kt:96`（状态流 `:347`） | UI |
| notice 三级覆盖（截断＞计划未勾＞收尾闸摘要＋答案自检＋勘验对账补充） | `textSettleNotice` `B/agent/RunLoopRules.kt:63-94`（调用 `B/agent/RunEngine.kt:2807`） | UI 顶部提示（不装完成） |
| 截断检测（只认 finish_reason `length`/`max_tokens`） | `B/agent/RunLoopRules.kt:169`（消费 `:3718`） | 「继续说完」按钮状态 |
| **收尾闸**（本轮真写过产物＋自检有未过项⇒让模型修一轮，上限 1 次） | `B/verify/ArtifactVerifier.kt:26`；`MAX_VERIFY_REPAIRS=1` `B/kernel/BaopuKernel.kt:220`（经 `B/agent/RunRules.kt:39`）；重修 notice `B/agent/RunLoopRules.kt:38` | Text 分支收尾闸重修臂 |
| **答案自检**（数字来自表/缺字段写未填/查不到就说查不到；`不判卷、不打分、不阻断`） | `B/agent/AnswerGate.kt:6-11,23`（地面文本挂接 `B/agent/RunEngine.kt:4530`，上限 20 万字） | notice 里的 answerNotice |
| **统一收尾 settle 九件事**（契约对账 242/军令状 347/目标账 482/persistStep/切态/通道排空/偏差账 363/收工反思 265/收工归因 508） | `B/agent/RunEngine.kt:3885-3921` | 全部收尾路（ABORTED `:3217,:3274`、步上限 DONE `:3211` 同走） |
| 写账：run_log＋`session.interrupted_step` 同事务 | `persistStep` `B/agent/RunEngine.kt:4033-4064` | 续跑 `resume :1988`；UI「中断于第 N 步」 |
| token 记账（run 级计数＋onUsage 回调） | `B/agent/RunEngine.kt:837,610`；段检查点 `:3244` | BaopuCostWiring（装配层）/run_log 用量列（`B/BaopuDb.kt:694-721` 回填） |
| 工具交换账（ok 标记＋err 线索列） | `B/agent/RunLoopRules.kt:180,213`；写 `B/agent/RunEngine.kt:5908-5956` | 620 归因/反思器/运维按 ok 过滤 |
| 勘验对账（计划 vs 执行，没契约⇒一层不存在） | `PlanContractBoard.reconcile`（`B/agent/RunEngine.kt:3890`） | notice 的 contractRecon |

### 5.2 缺口

1. **缺硬验收门**：答案自检「只报 finding——不判卷、不打分、不阻断」（`B/agent/AnswerGate.kt:11`）；收尾闸只盖「本轮真写过产物」的轮（`B/agent/RunLoopRules.kt:33-36`），纯问答/查单轮没有重修臂——收工没有一条会拦住「验收不过就不算完」的硬闸。
2. **缺显式收工协议**：收工只有「模型停止发工具调用」一条路（`B/agent/RunEngine.kt:2849`）；无显式 done/finish 工具或「任务出口判据达成⇒收工」的判定器（342 TaskContract 的「出口」字段由勘验对账消费，但那是事后对账，不是收工条件）。
3. **双模式口径未实现**：工作/创作两模式的验收松紧没有设置项（`B/agent/AnswerGate.kt:11-12` 自述 173ac 只到设计；判不出按工作模式从严）——「玩要尽兴、活要零错」的档位差目前只存在于文档。
4. **步上限收尾算 DONE**：300 步到线 settle 的是 `DONE`（`B/agent/RunEngine.kt:3211`）＋一句「已到上限」提示——账面上「跑满 300 步被刹车」与「真做完」同状态，只靠 notice 文案区分。

### 5.3 比主流多/少

- **多**：收尾统一结账九件事且中止/熔断同样结账（不留「进程被杀」假象）；三级 notice 覆盖「不许装成按计划走完了」；收工反思/收工归因/偏差账三个收工读数；跨重启续跑认 `interrupted_step`；截断单独成态（「看着写完了其实没写完」必须可见）。
- **少**：无硬验收闸（三层验收全只报不拦）；无显式收工协议（主流 plan-confirmed/exit-criteria 形态）；双模式口径未实现；步上限与真完成共用 DONE 态。

## 六、总缺口清单（跨件汇总）

| # | 件 | 缺口 | 证据 | 性质 |
|---|---|---|---|---|
| 1 | ① | 编排模式（一次请求多条 tool_calls＋分段预算） | `B/agent/RunEngine.kt:4574`＋抱朴现行架构 §4.1 | 未实现（183 设计单） |
| 2 | ① | 模型端失败无退避重试 | `B/agent/RunRules.kt:169-192` | **已实现（978）**：次数/间隔/可放弃，阈值在 `BaopuKernel.Harness`，判据 `harness/ModelRetry` |
| 3 | ① | 无 token 口径运行熔断 | `B/agent/RunEngine.kt:837,3244` | **已实现（978）**：先读数后阈值，缺读数 `absent(reason)`，判据 `harness/TokenCircuit` |
| 4 | ② | 授权链开单口 `buildOffer`/`openGrant` | `B/authz/TaskGrantWire.kt:228,280` | 零消费（三法查实） |
| 5 | ② | 租约/授权用户撤销 `endRun`/`endSession`/`revokeGrants` | `B/agent/ConfirmFlow.kt:444,447,456` | 零消费（三法查实） |
| 6 | ② | 原生 `role=tool` 配对缺失 | `B/agent/RunEngine.kt:4568` | 形态取舍（188 门禁钉住） |
| 7 | ③ | `TOOL_RESULT_MAX_CHARS` 回灌硬闸 | `B/kernel/BaopuKernel.kt:146` | 零消费（三法查实） |
| 8 | ③ | 环读数生产写点 | `B/loops/LoopReadingsLedger.kt:25,38-49` | 零消费（仅测试调用） |
| 9 | ③ | 时间等环境基线行进 prompt | `B/ContextAssembler.kt:20-25,315` | **已实现（978）**：`HardFacts.envBaseline`，≤80 字，缺时间不编，判据 `harness/EnvBaseline` |
| 10 | ③ | R3 预算降级阶梯 | `B/ContextBudget.kt:279,326` | 未接线（默认 false） |
| 11 | ④ | 单轮输入预算 `min(0.6 窗口, 0.9 输出)` | `B/ContextAssembler.kt:216-219` | 未接线（自述刻意） |
| 12 | ④ | 技能/工具使用指南进上下文 | `B/ContextAssembler.kt:29-38`（九段无技能段） | 形态取舍（对照 Harness² 八件） |
| 13 | ④ | 追加面 token 级统一仲裁 | `B/agent/RunEngine.kt:3456-3512` | **已实现（978）**：九路合账 1.5k 预算、谁多谁让、恒为子序列，判据 `harness/AppendArbiter` |
| 14 | ⑤ | 硬验收闸（三层验收全只报不拦） | `B/agent/AnswerGate.kt:11` | **已实现（978）**：红/黄/绿三档，红 `mustStop` 真拦（settle ABORTED 并 return），判据 `harness/AcceptanceGate` |
| 15 | ⑤ | 显式收工协议（done 判定器） | `B/agent/RunEngine.kt:2849` | **已实现（978）**：done 需证据（验收行/回答/验收放行），缺则 NotDone 并列缺口，判据 `harness/DoneJudge` |
| 16 | ⑤ | 工作/创作双模式口径 | `B/agent/AnswerGate.kt:11-12` | 未实现（173ac 设计） |

## 七、判据（H1–H6，自查结论）

| # | 判据 | 自查 |
|---|---|---|
| H1 | 五件齐，每件 ≥2 个真实 file:行 | **过**：§一~§五每节落点表 ≥10 行 file:行（全为基线 `3a3cd2d3e` 实测） |
| H2 | 每件给消费方，找不到写「零消费（三法查法）」 | **过**：每行表都有消费方列；四处零消费（§六 #4/#5/#7/#8）均标三法查法（查法总定义在文头） |
| H3 | 缺口必须具体（「缺 X」不是「待完善」） | **过**：16 条缺口全部点名缺的件与证据行；全文无「待完善/待优化」字样 |
| H4 | 多/少各至少一条，诚实不许只夸 | **过**：§1.3/§2.5/§3.3/§4.3/§5.3 每件「少」≥2 条；含形态取舍类（#6/#12）也如实标 |
| H5 | 只 docs | **过**：本单唯一改动是本文件（`git show --stat` 可验） |
| H6 | 不评价模型能力，只谈脚手架 | **过**：全文无模型能力断言；「不判卷不打分」等引文均指脚手架自身口径 |

## 八、夹具（F1–F5）

| # | 夹具 | 判 |
|---|---|---|
| F1 | 只写包名无 file:行（如「闸在 GuardPipeline」无行号） | **RED**——本文每个落点带 `文件:行`；抽查方式：任取一行引据 `grep -n` 复核 |
| F2 | 缺口写「待完善/待优化」 | **RED**——§六 16 条均为「缺 X＋证据行」 |
| F3 | 只写多不写少 | **RED**——五节各有「少」小节；删任一节「少」即破 H4 |
| F4 | 把模型能力写进五件（如「模型会编/模型够强」） | **RED**——五件描述全部落在常量/函数/表/账本上 |
| F5 | 五件齐、证据齐、缺口具体 | **GREEN**——§一~§五＋§六同时成立 |

## 九、变异（三条必须红）

| # | 变异 | 预期 |
|---|---|---|
| V1 | 删一件（删 §三 Observation 整节） | H1 红（五件不齐）＋§六缺口表失据（#7–#10 无出处） |
| V2 | 缺口模糊（把 §4.2 缺口 1 改成「预算待完善」） | H3/F2 红（丢 `B/ContextAssembler.kt:216-219` 证据与「未接生产」具体性） |
| V3 | 只夸不少（删 §2.5「少」） | H4/F3 红（②只剩「多」，且 §六 #4/#5/#6 失去正文支撑） |

## 十、边界

- **不谈模型内部**：五件全部落在仓内脚手架（常量/函数/表/账本/信箱），不假设模型会怎么想。
- **不改代码**：本单唯一改动是本文件；文中发现的未接线件（§六）只登记，不接线——接线各归各单。
- **不把规划写成已实现**：编排模式（183）、双模式（173ac）、单轮预算（149 自述）、R3 阶梯、环读数写点、授权链开单口、租约撤销口，一律如实标「未实现/未接线/零消费」。
- 主流对比是**定性对拍**（○ 约定：公开形态知识＋本仓 §4.3 已核的 Harness²），不是量化基准；本仓场景（手机端本地 agent）没有同构参照物时，按抱朴现行架构 §4.2d 的口径不拿「别人都这么做」当依据。
