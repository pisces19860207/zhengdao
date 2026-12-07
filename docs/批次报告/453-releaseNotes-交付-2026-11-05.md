# 453 交付 — release notes v2.2.3（2026-11-05）

## 元数据

- 单号：453
- 分支：`docs/rn-223`
- 工作树：`wt-453`
- 基线：`origin/main`（已 fetch；交前 rebase 到最新 main）
- 范围：`v2.2.2..origin/main`

## 范围与统计

- 非 merge 提交：**300** 条（merge 提交 121 条仅用于定位范围，不计入条目）
- 分类：新增 123 / 修复 57 / 替换 120（合计 300，与提交数严格对齐）
- 已知问题：2 条（照抄，设计内，不计入提交条目）

## 判据核验

| 判据 | 结果 | 证据 |
| --- | --- | --- |
| ① 条目数 == 非 merge 提交数 | PASS | 300 条条目 = 300 非 merge 提交；下方对照表 300 行全覆盖 |
| ② 每条有号 | PASS | 每条带提交短号（`` `xxxxxxx` ``）；对照表 300 行逐一对应 |
| ③ 不出现营销词与未证实数字 | PASS | 条目均为提交主题照抄；文中数字（如预算 357→345、9076 例、90 天等）原样取自提交说明，未自行测量/编造/夸大；无营销性词汇 |
| ④ 不改代码 | PASS | 仅新增文档 `.github/release-notes/v2.2.3.md`，未触碰任何源码 |
| ⑤ 报告写「构建计划：无」 | PASS | 见下 |

## 构建计划：无

## 提交对照表（提交号 → 条目；共 300 条）

| 序号 | 提交号 | 类别 | 条目（一句话） |
| --- | --- | --- | --- |
| E001 | 0c8755da2 | 替换 | 383-B: orchestrate_engine_on 读出链端到端钉——写读同键/单点现读/三分支同吃旗标 |
| E002 | 5ba81e87f | 替换 | 383-A: 删浏览器桥——BrowserAgentBridge/BridgeToken 及专属残留清零（用户裁定：不补不接） |
| E003 | 0b5af7909 | 修复 | fix(inspect): 复核队列「最新一行」按追加顺序取，不按 at 毫秒并列取第一行——修 431 起 Linux 全量单测红 |
| E004 | e06e96375 | 新增 | 438: 记忆分层——三类（偏好/规矩/事实）＋生命周期四态＋事实 asOf 收录闸与 90 天过期 |
| E005 | 9f2d3f0bb | 替换 | chore(engine): 删 RunEngine 死变量 pend（L1，430 移交）——保留 savePending 副作用调用，编译绿 |
| E006 | 91155583e | 替换 | docs: 工具纪律（先用现有工具/不许顺手造/造了必须回工具房并登记） |
| E007 | 05c185416 | 新增 | feat(trigger): 事件触发源前两个——定时到点＋日程开始前N分钟（手机侧自己接活第一刀） |
| E008 | ca15c4779 | 新增 | feat(shadow): 影子按需——执行前基线指纹＋执行后对表＋复核排到下一轮 |
| E009 | 3f2654e9a | 新增 | 440-验收补：名册补登 443 的 assets/models/model-labels.json（rebase 到含 443 的 main 后 --assets 常红；名册 9→10，门禁正是靠这条红的） |
| E010 | fb6e8d744 | 新增 | 440: 第一方资产名册——licenses/FIRST-PARTY.md（9 条标 GZ-AG）＋ --assets 双向校验 |
| E011 | 0e0a81bfc | 新增 | 419-御医自修接线：体检收尾后一行 DataDoctor.afterHealthRun——白名单（2026-11-04 已定：rehearsal/shadow/cache/baopu-tmp ＋ *.tmp/*.part/*.crdownload）内超 7 天搬回收站；白名单外不动手、报需人处理并列出顶层入口；空集永不清理；主账（决策记录.jsonl 及其变体）判据/执行双层挡死；回收站整棵不进。门禁：定向 55 例＋全量 9076 例绿，detekt 我的文件 0 条；真机实测 2 个验证残留入回收站、22 项白名单外原样列出（修复账 intent→result 两行） |
| E012 | 99729857a | 新增 | 380: 接真验证臂——CI 读数收件箱进 proofRunner（进化读数.jsonl＋新表同来；ref 落盘防重放；时钟可疑落账；体检单添通道一格；链与判定件零改写） |
| E013 | 4566a78a2 | 修复 | 443-验收接管：清两条 lint Error（remember 返回 Unit / BoxWithConstraints 空用，均为 443 新引入） |
| E014 | 6e9b82832 | 替换 | test(models): J14 详情文字色断言随 443 同色底改判 |
| E015 | 363cf5a94 | 修复 | fix(models): 跑马灯详情小下拉铺满、圆角、跑马灯同色底 |
| E016 | 3eed17d81 | 修复 | fix(models): 顶栏两块胶囊对齐 ＋ 两处小下拉同款 |
| E017 | 602ccac00 | 新增 | feat(models): 模型名映射落 assets ＋ 顶栏/跑马灯按权重推导 |
| E018 | ac83c08d1 | 新增 | 417-补缝：改约基线「何时被消费」抽成纯函数 AmendRiskBaseline.step —— G8 源级钉退役，改由 5 条行为序列钉（含「改约后先 update_plan 再来动作」） |
| E019 | 4641b831c | 新增 | 417-验收接管：改约基线只许真实动作消费（原实现无条件清空 ⇒ 改约后先发 update_plan 会吃掉基线，既落假降档账又让真正那次动作不重算）+ G8 源级门禁 |
| E020 | 0c576d1db | 修复 | fix(amend): 改约落地后用新参数重算风险档（417） |
| E021 | d840e2237 | 替换 | 424: 第三方声明依赖各节改由 tools/gen-notices.py 从真源生成；7 节标已迁出归档不删；CI 加 --check |
| E022 | f27463d33 | 修复 | fix(manifest): 补回保活记录／开源许可两条 Activity 注册 ＋ 加注册防回归门禁 |
| E023 | a9fe91eb0 | 替换 | docs: GZ-AG 定为唯一来源标识（写作 GZAG 同义）；不搞变体暗号 |
| E024 | a50178df7 | 替换 | docs: 第一方标识 GZAG（G+Z+AG）——来源标识，非产品名；用于文件头与 FIRST-PARTY 名册 |
| E025 | 53d57798a | 修复 | 442: 门禁审计——包含式断言恒真修复（B类咬不住改锚定/计数，两轮变异88条全红） |
| E026 | 1896063a9 | 替换 | 434: 按用户裁定删掉 DeepSeek 那对停用别名，显示名钉在实测现役 ID 上 |
| E027 | 9a9d897a6 | 替换 | 434: 修 lint 预算——三颗 Modifier 工厂改成 Modifier 扩展（0/0/0/0 不压） |
| E028 | 9a80e738d | 替换 | 434: 补三条没有测试的判据——没学到不显示、点空白关闭、44dp 同高；并修一处指向不存在类的注释 |
| E029 | caa9c70cb | 替换 | 434: 补一条门禁——顶栏快速切换「不许顺带改 key」原先只有注释、没有测试 |
| E030 | e320dde80 | 新增 | 434: 顶栏对齐设计稿——模型区两段互斥弹层／跑马灯改朱胶囊／删「＋」并把 newSession 抽成单一入口 |
| E031 | dad1bf8ce | 替换 | docs: 稳定层/易变层分法＋外部事实五条（source+asOf、90天复核、下线即移出、别名须解析真身） |
| E032 | 830ce35de | 新增 | 441: 一句话值守——三个触发接进主链路（进场/显式出场/隐式出场，只加调用不改388判定） |
| E033 | 69a1eabf7 | 新增 | 428: 接线B域——进化闭环＋接管五步接进生产（三判定件 0 调用→有调用，只加调用不改判定） |
| E034 | 1a66a3857 | 修复 | fix(agent): RehearsalSandbox 的绝对路径判据挪到 trim 之前——修 358 起 Linux 全量单测红 |
| E035 | 10f094b2c | 新增 | 427-批示落地：decidedBy 改 CENTER_AUTO——自动代行不许记成人裁（2026-11-04 批示②） |
| E036 | 1932c2145 | 新增 | 427: 接线口搬出 law/＋名册 BOOKED→WIRED——过法典接线名册机检 |
| E037 | 6e52bac31 | 替换 | 427: 接线A域——硬拒喂三档处置门、MCP外部执行体首调走准入、准入读画像（只加调用不改判定） |
| E038 | d133aec81 | 新增 | 426: 名册结论表随事实迁移——3 条离开 B 区并留证（产物提交 7998628d） |
| E039 | 695ac49ed | 新增 | 426: 名册刷新——按现码重扫重写（旧产物末次提交 09d0359c ⇒ 本提交） |
| E040 | a20715971 | 新增 | 433: 资产类许可门禁——ASSETS.md 登记表 + --assets 模式（漏登记判红） |
| E041 | dec82f360 | 新增 | 423: 许可政策门禁——允许/禁止/未登记三态，缓存缺 POM 不算通过 |
| E042 | ffebd4722 | 新增 | 358: 御裁两条落地——同场地并发 ≤2 闸 + 报告清单交勘验作核验基线 |
| E043 | 88b7a0262 | 修复 | 358: lint 预算闸修红（0→2 是我这两格）——报告小数按 Locale.ROOT 定死 |
| E044 | 2783579f9 | 替换 | 358: 普查表同步——军师取风险档多出第 4 处 RiskMatrix.classify |
| E045 | 9fda19659 | 新增 | 358: 推演盘（军师）——只读真跑、写只落 cacheDir/rehearsal/rh-* |
| E046 | 1abe0db3e | 替换 | 421: Rust 核 33 个静态链接的 crate 逐条登记——补 420 漏在 Rust 侧的声明（不改代码/依赖） |
| E047 | 68840f12f | 替换 | chore(policy): 登记 MediatorDecide 到 public 面清单（406 新增顶层 object，闸要求先登记再合） |
| E048 | 668d3efe2 | 新增 | 388: 无人值守（L2 有限值守·离场模式）——离场开关（纯状态）＋圈判定（圈内自动/圈外入队/红线停手）＋四类通知（高优先/普通）＋离场报告；前台服务/WorkManager 兜底＋电量过热无网暂停＋锁屏不弹卡进队列＋通知深链直达 |
| E049 | bafd191b0 | 新增 | 406: 调解器决策级接通——shouldAsk 弹卡前压卡、budgetFor 耐心阈值、decide 只给排序建议（三态一个字没动，右相仍零模型；只少问·排序·让步） |
| E050 | a90c8e4f0 | 修复 | fix(test): MovePathToolTest 撞名用例排除原文件——修 Linux/Windows 目录列举顺序导致的平台性红 |
| E051 | ddc0ef504 | 新增 | 405: 模型上下文读经验——轮开跑读判决经验账，最近同类经验一行进 prompt（无经验一字不加；样本<5 不生效=400口径；读不写三态） |
| E052 | 2320c3899 | 新增 | 409: 零产出语义修正——抽检件（影子/暗卫/金吾卫）按运行记录判两个维度：跑了零差异=已运行不报零产出、没跑=未取样、暗卫超期=未取样、0假PASS=正常；运行记录补耗时格；金吾卫全量巡接进决策中心（普查 0→1） |
| E053 | 8521f2e1c | 新增 | 422: 记录留档裁定——LGPL-2.1.txt 留档不随包，份数不减（9 = 随包 3 + 留档 6） |
| E054 | ac9fbc2fa | 替换 | 422: .xls 读库 jxl(LGPL-2.1) → POI(Apache-2.0)——同一夹具逐字节不变 |
| E055 | a67bb9d67 | 替换 | 415: 键×账本落主键 runId——卡处置账加 runId/taskId 两列、挂起超时捎 op_id（只加字段不改语义） |
| E056 | 445ab13ec | 新增 | 384-A: 入口接线上半——ValueCheck 挂收尾链；准入四步成链出三档并落盘 |
| E057 | 7170347d6 | 新增 | 408: 御医可修数据（L0）——索引/账本/临时三类自修，判据层零 IO、执行层只调既有接口 |
| E058 | 692200f5a | 替换 | 360: amend 透传到守卫——改要求就按新要求重开一张单，旧上限退场 |
| E059 | 8a55c11aa | 替换 | 413: 目录↔标签表不漂移——标签表收敛为 BaopuToolLabels 数据表，覆盖性由 switchableNames() 派生核对 |
| E060 | e3f40994b | 新增 | 376: 进化闭环闸——三触发有据、四条验证全绿才算成、失败自动回滚（不许半进化；接线归 380） |
| E061 | 486d018a2 | 新增 | 412: 工具命中率——真机46次读数＋53条构造语料＋18处描述消歧（互指0/15→15/15） |
| E062 | 1d7ec427b | 替换 | 366: 分片与接管——STALLED/EXHAUSTED/INCOMPLETE 三类检测＋接管五步 |
| E063 | b693d8fd2 | 替换 | zd9-账: 两本账同落到 345——预算 357→345（引擎 226→214，冻结 131 不动） |
| E064 | 3f6853893 | 替换 | zd9-6: TaskGrantGate.evaluate 拆七段——消 LM(183)+CCM(35) 两条（345 引擎 214） |
| E065 | ffa47c842 | 替换 | zd9-5: SchedulePass.run 拆八段——消 LM(127)+CCM(21) 两条（347 引擎 216） |
| E066 | 508f94f97 | 替换 | zd9-4: KbIndexer.build 拆四段——消 LM(83)+CCM(28) 两条（349 引擎 218） |
| E067 | 55e0678a2 | 替换 | zd9-3: SubAgentCoordinator.runAll 拆八段——消 LM(120)+CCM(31) 两条（351 引擎 220） |
| E068 | 45c065223 | 替换 | zd9-2: ProposalRules.generate 拆六段——消 LM(114)+CCM(36) 两条（355→353） |
| E069 | a164fa7b4 | 替换 | zd9-1: LogisticsXlsx.readSheet 拆七段——消 LM(85)+CCM(46) 两条（357→355） |
| E070 | c0d3e3d11 | 新增 | 407 文本卡只装文件与命令行：触发三收口＋删文本卡按钮＋单卡闸 |
| E071 | 2f4cf92a7 | 新增 | 375: 闭环时延与振荡——四段时刻统计（发生→发现→处置→恢复三段时延 p50/p90＋缺失数＋振荡打标） |
| E072 | 63a5fbc77 | 新增 | 404-A(2/2)＋B: 变更卡超时重问一次；任务契约起单即挂账、立即可查 |
| E073 | 10ec53618 | 新增 | 404-A(1/2): 变更确认卡两次超时的明示话术——计划未立，超时不许说成用户没同意 |
| E074 | d6834aaa2 | 替换 | 404-C: 收尾闸「路径越界」与写入侧 287 口径对齐——文件就位不再误判越界 |
| E075 | dc48b6f37 | 新增 | 403: 读数层产出接进部位档——态线不再空串；样本不足只印 n<10，孤立 0 退役 |
| E076 | ce3b19ad3 | 替换 | zd8-账: 两本账同落到 357——预算 370→357（引擎 239→226，冻结 131 不动） |
| E077 | 63148cb10 | 替换 | zd8-6: VisionFiles.load 拆三段——消 LM(72)+CCM(34) 两条（359→357） |
| E078 | 9679b49ec | 替换 | zd8-5: ZipPacker.pack 拆四段——消 LM(86)+CCM(31) 两条（361→359） |
| E079 | 31284a946 | 替换 | zd8-4: CardFormat.judgePng 拆三段——消 LM(69)+CCM(25) 两条（361 前置 363→361） |
| E080 | d2c12280b | 替换 | zd8-3: ToolSchemaRules.audit 拆三段——消 LM(74)+CCM(29) 两条（365→363） |
| E081 | 22c90b95b | 替换 | zd8-2: McpSchema.normalizeProperty 拆四段——消 LM(66)+CCM(26) 两条（367→365） |
| E082 | 548cee970 | 替换 | zd8-1: LlmClient.toolCallDeltas 拆三协议段——消 LM(67)+CCM(29) 两条（369→367） |
| E083 | 368e06410 | 替换 | 386: 偏差五类检测侧接线——超步数/超时/挂起超时三处落账 |
| E084 | ea7e3a871 | 新增 | 396-订：判据④ 那条把「登记轮号」念在答复之后——牌已出待答清单 首轮全量（724 套件／8,551 例）本批只有这一条红，红在测试自己写错顺序，不是通道漏： `submit` 校验通过即在锁内占牌（`pending.remove(askId)`），答完之后 `turnOf` 读的是**待答侧**， 必然 null——判据②「一张牌只灌一次」要的正是这次摘牌。同一条例改成三段各归各位： ① 答**前**断言 `turnOf == 3`（登记那一刻的轮号，不是答的那一刻）； ② 答**后**断言出身随答复留档（`receivedSnapshot().single().turnId == 3`）； ③ 答**后**断言 `turnOf` 为 null（这张牌不再「正等她答」）。 |
| E085 | f823d711c | 新增 | 396: 补问答案回灌通道——答复带三样（轮次 turnId／AUTH·INFO·REJECT／授权范围），形态取「上下文补丁」 379 的缺口是「补问的答案只落日志账，不回灌模型」。本批开一条显式通道，不偷偷塞进历史： |
| E086 | f5d544413 | 修复 | tools(385-take): check-inflight 占用路径归一化＋--selftest（收 385 遗留：去包裹符/注解尾巴/反斜杠、折叠 //、去前导仓库名；修「zhengdao/tools/a.py vs tools/a.py 判不相交」假绿盲区） |
| E087 | 4be5c905c | 替换 | 400: 学习读侧接线——把三个读口接进生产（学习写得进去也读得出来了） |
| E088 | ec4e94368 | 修复 | 398: CriteriaEpoch.reset() 连回滚账一并清空（A 案：重置=回到从没发生过的干净态） |
| E089 | 051e70db6 | 替换 | 369-批5: table/eval 4 处确认死删除（R8 usage 地面真值） |
| E090 | d5580c7ad | 新增 | 369-批4: baopu 工具/物流/MCP 9 处确认死删除（R8 usage 地面真值） |
| E091 | dc63b682e | 替换 | 369-批3: baopu 核心 12 处确认死删除（R8 usage 地面真值） |
| E092 | 445e0787e | 替换 | 369-批2: UI baopu/浏览器/preview 6 处确认死删除（R8 usage 地面真值） |
| E093 | 202cf34a6 | 新增 | 369-批1: UI 主题/设置 8 处确认死删除（R8 usage 地面真值） |
| E094 | 1c5073851 | 新增 | 365: 能力画像 CapabilityProfile——policy 侧真对象（四层各入口＋三硬规矩＋JSON 落盘往返；判卷复用 345 五探针与 335 四道坏题，画像只读账不出分） |
| E095 | f2810dcef | 替换 | 378: 契约层接线——TaskContract 起单建契约/前置读/收工按 ContractSelector 判；ask_user 弹卡先判 TaskMode |
| E096 | 9811dd73d | 替换 | zd7-账: 两本账同落到 370——预算 382→370（引擎 251→239，冻结 131 不动） |
| E097 | d993d8130 | 替换 | zd7-6: WriteFileTool.write 拆三段——消 LM(70)+CCM(22) 两条（372→370） |
| E098 | 886d8eb83 | 替换 | zd7-5: LogisticsXlsx.parseBytes 拆两段——消 LM(66)+CCM(26) 两条（374→372） |
| E099 | a050d3e67 | 替换 | zd7-4: SkillSchemaPrecheck.checkSchema 拆五段——消 LM(125)+CCM(55) 两条（376→374） |
| E100 | d971aa2e8 | 替换 | zd7-3: ZipExtractor.extract 拆两段——消 LM(99)+CCM(38) 两条（378→376） |
| E101 | 41899cfdd | 替换 | zd7-2: MarkupSanitizer.sanitize 拆四段——消 LM(110)+CCM(31) 两条（380→378） |
| E102 | cc7a56ac9 | 替换 | zd7-1: CardCheck.checkCardInfo 拆四段——消 LM(112)+CCM(30) 两条（382→380） |
| E103 | c04715530 | 新增 | 379: 免打扰接线——弹卡前先问 QuietMode（静默/夜间/专注期延后并记账；静默上限转检查点等待）；确认卡路按类表豁免；askGroup 拆小 detekt 381≤382（接管提交：交付方工作树未提交，验收方跑绿后提交） |
| E104 | b8b87084e | 修复 | 364-订④：例 5 改按增量读回滚账——310 的 reset() 不清 rollbackEvents，整表断言跨套件假红 |
| E105 | 781f9a743 | 新增 | 364-订③：按 A/B 两条裁定——变更行另起一名 EpochChangeRow＋读口收成闭集 |
| E106 | b3846659b | 替换 | 364-订②：拆 CriteriaChange.decode 的六列／老四列分派 ⇒ detekt 回 392/392 |
| E107 | a0189637b | 修复 | 364-订：纪元册收成单写口 append＋id 同源——周历/边界/回滚一律不还手算 |
| E108 | 10d07944b | 新增 | 364：纪元实体化——Epoch{id/label/startedAt/criteriaHash/reason}＋纪元内改硬闸即拒＋给定 epochId 可回放快照＋变更账每行带 epochId（老行标「未归属」） |
| E109 | a120a8ec5 | 替换 | 374-订: 按用户裁定 Q1–Q5 落 §一 补的那半句——倒退闸带 reason 例外＋空白行拒因点名第 N 行 |
| E110 | b8911a2a2 | 替换 | 374: 流程编排雏形——派工单/回传三类/进度自报三个对象＋五条最小闸 |
| E111 | 546ba7178 | 替换 | 363：偏差账——五类事实只记不判（超步数/超时/打扰超额/绕确认/挂起超时） |
| E112 | 2c237e330 | 修复 | fix(law): check-law-gates 认「制度门禁」——372 的 DispositionGateTest 不再冒充 Lx 法条号 |
| E113 | c360b2cc2 | 新增 | 372-名册更账: blockedBy/host 改准——346-B 已合 main，GuardPipeline 无人占；依赖代码位=GuardPipeline.kt:464 verdict.rejected 拒绝分支（待接线批：三档处置作为事实源接上） |
| E114 | e64badd5a | 新增 | 372: 会话级三档处置判定（纯判定；law/ 新增 DispositionGate＋21 例门禁＋名册挂账一行） |
| E115 | d7749f198 | 替换 | zd6-账: 两本账同落到 382——预算 392→382（引擎 261→251，冻结 131 不动） |
| E116 | 6c8b4af3c | 替换 | zd6-5: RiskMatrix.classify 拆分——消 LM(185)+CCM(58) 两条（384→382） |
| E117 | 828920eff | 替换 | zd6-4: TopicSuggest.reduce 拆分——消 LM(83)+CCM(42) 两条（386→384，已达标 ≤384） |
| E118 | 31814b70e | 替换 | zd6-3: SearchInFilesTool.search 拆分——消 LM(102)+CCM(44) 两条（388→386） |
| E119 | ff08db34f | 替换 | zd6-2: SheetRead.read 拆分——消 LM(92)+CCM(50) 两条（390→388） |
| E120 | bc1b11c82 | 替换 | zd6-1: CardFormat.recognize 拆分——消 LM(178)+CCM(51) 两条（392→390） |
| E121 | cefa1ecd1 | 新增 | 346-B: ③段拒绝记偏差账／④段工具自拒记工具失败，两处都不发灾异事件 |
| E122 | 1cc812981 | 新增 | 346-B: ② 段越界那一刻发 OVER_SCOPE 事实事件（只发事实／不造出处／不判决，名册零改动） |
| E123 | 62072d93b | 新增 | 326-③b: 恢复卡「拒绝」也落一行处置（与 ③ 同处同形） |
| E124 | 64bfc0fbd | 新增 | 326: 315 三处移交收口（处置账备份／普查表数据驱动／恢复卡补处置行） |
| E125 | 09d0359c5 | 新增 | 373：入口覆盖清点——「有功能没入口」从人肉发现变成可重复清单 |
| E126 | 07d4cd9f5 | 替换 | 362: 测试平台无关闸——T1 反斜杠／T2 盘符／T3 os.name／T4 写死路径，接进 CI＋preflight |
| E127 | 5a6c325af | 替换 | 362-B: 三处有意保留的平台形状各加豁免理由（T3×2／T4×1） |
| E128 | 9da65d803 | 新增 | 362-A: 影子测试剩 3 处反斜杠拼路径照 b2ffe874 房型改成 File(ws, ".shadow/…") |
| E129 | da87e9051 | 替换 | 357/361: 账本落盘改用 Files.move(REPLACE_EXISTING) |
| E130 | 3e27c89ed | 修复 | 343-补②（验收挡红）：pledgeAfterLanding 抽出 resign/closeout 两个私有函数——复杂度回阈值内（detekt 392=392），①冻结仍留在落库路径内（PlanPledgeWiringTest⑥ 源码门禁要求 freeze 出现在 pledgeAfterLanding 段） |
| E131 | 767d2eaa8 | 新增 | 343-补（接管提交）：范围变更接进 PlanController/RunEngine 尾巴①——amend 写法门在落库前、pledgeAfterLanding 带 amendParse；计划测试 130 例绿（交付方未提交的工作树改动，由验收方代提交） |
| E132 | 64e1fd400 | 新增 | feat(343): 两个预算刻度按她 11-01 拍板落名——自追加余量 2 条；问询 3 轮之后转检查点等待（记 GapItem、挂起，不递第 4 张卡） |
| E133 | 4d6d26ad1 | 修复 | fix(343): 未立状回灌合成一行——消 TextConcatSpace 告警（文案一字未改，lint 预算回到 0 警） |
| E134 | 7a819c6d3 | 替换 | refactor(343): 三个新函数拆到复杂度阈值内——parseAmend 17／shapeCheck 15／seedFrom 18 各抽小函数（行为不动，detekt 402=402 零新增） |
| E135 | 5ffa42cb5 | 修复 | fix(343): 重签老路删项也记 DROPPED——判据③对 312 的 applyResign 同样生效 |
| E136 | 99c0a570b | 新增 | feat(343): 军令状范围变更——追加/修改/删除三条正路＋版本化＋删项 DROPPED 与 ABANDONED 分列 |
| E137 | c7be37f76 | 替换 | 验收登记(342)：:core TaskContract 的 12 条 public 面入册——设计件接线前 :app 零引用，接线批落地后复核是否收 internal |
| E138 | 34cd349f4 | 替换 | 342-C: 观察档净零——violations() 按节拆，:core 首次真被 detekt 扫到 |
| E139 | cc38ff05c | 替换 | 342-B: 预算加四档预设 BudgetPreset（probe／standard／long／exec） |
| E140 | 508549f17 | 替换 | 342: 任务契约对象化——TaskContract（六样）＋TaskReceipt（五态）两个内部可序列化对象 |
| E141 | ffb3766f2 | 替换 | 359: detekt 清债——:policy/:core 8 条存量归零，观察档上限 5/3→0/0 |
| E142 | b2ffe8746 | 修复 | fix(inspect): ShadowRedoTest 用 File(ws, ...) 拼路径，不再用反斜杠 |
| E143 | 08942ac4c | 修复 | fix(法典): L33 两个归属文件并为一个（319 的准入分条并入 323 的 L33 门禁） |
| E144 | 45656a432 | 新增 | 361: 影子重做基底——副本重做关键步骤只比指纹与结论，不一致出 DISAGREEMENT 御批留给人；账实核对与同任务三连 FAIL 两处灾异接入；名册双向合拢，flow=true 机检自动放行 |
| E145 | c47c6c418 | 替换 | 331: 左相敢判——必须问压到三类、其余一律自决；每笔一张五字段自决单，收工一行摘要与账同源对平，误自决靠追加推翻行纠正 |
| E146 | 84cfc43a8 | 新增 | 第三百一十九批：紧急闸剩余三处（自决路径能力闸＋L21 登记制三条＋止损效应清单） |
| E147 | 7d1008f23 | 新增 | 第三百二十七批：锚定集随包出厂——新用户装完 App，判据就有标准答案 |
| E148 | 2ef093988 | 新增 | feat(352④): SBOM 含 first-party 模块——:policy/:core 入册＋真实依赖边 |
| E149 | a1416a4f6 | 替换 | 354: detekt 还债第四批——5 条选题消 10 条，预算 402→392（引擎 271→261，冻结 131 不动） |
| E150 | 4846fbbe7 | 新增 | feat(352③): public 面清单化——:policy/:core 顶层声明未登记即红 |
| E151 | 18806b3fd | 替换 | chore(352): CI 双 JDK（daemon 25.0.3＋detekt 子进程 21）＋detekt 观察档扩 :policy/:core |
| E152 | e8ddeb7cc | 修复 | 332 修复（跨平台）：measureCopy 归一化吃掉前导 `/` ⇒ POSIX 绝对路径判不出逃逸 |
| E153 | 20b0ffbb0 | 新增 | 353: update_plan 的 contract 键从 properties 兄弟位移进 properties——242 契约的真实路径从"接了但断"改为真通。①tools/PlanTool.kt：contract 整块（类型/required/描述原样）移入 inputSchema.properties——此前模型带 contract 过注册表 SchemaCheck 被"未知参数"拒，242 的接线测试直调 controller 不过 SchemaCheck 所以全绿也照断（347 发现，即"测试绿但真实路径断"模式之一）②测试真走 SchemaCheck（不许直调 controller）：PlanToolTest 两例——带 contract 的参数过 validateCall（GuardPipeline 第①段的同一入口）＋真管线执行落库；contract 类型错（非对象）被拒且报错点名键＋人话；不带 contract 照旧可选 ③兄弟位扫描（判据③一次性扫完＝永久门禁）：ToolSchemaAllTest 新增「schema 顶层只有标准四件」——73 个注册工具实测唯一违规就是本单修的 contract，其余键无同类错误；谁再写出兄弟位键当场红。 已 rebase origin/main（347 aca6898c 已在 main）：PlanToolTest 自动并拢；347 的 PlanPledgeWiringTest① 那条"基线形状"断言按新形状改（properties＝items＋contract，353 把 contract 转正了）。 判据：①带 contract 的真实注册表调用不报未知参数（有测试，走 SchemaCheck）②非法类型被拒且报错可用 ③其余键无同类错误（扫描门禁钉住）④全量绿、detekt 不新增（预算 418 不动；main 现读数 414——341 批降的存量，非本单动作）。 门禁：app＋core 8129 例/0 失败；detekt 414≤418；lint 在同内容的预 rebase 树 0 error/7 warn（PlanTool.kt 内容与 rebase 前逐字一致，未重跑全量 lint）。 租约：tools/PlanTool.kt＋PlanToolTest.kt＋ToolSchemaAllTest.kt（在飞表 353 行；与 341 目录租约相交仅 PlanTool.kt 一个文件——蓝总管 2026-11-01 拍板本单由 347 承接方接，不给 341 塞功能修复）。基线 cc7cf377→rebase origin/main，分支 fix/plan-contract-schema。 |
| E154 | 787ef0f16 | 替换 | 332（重交）：核账——我的两个文件 detekt 0 命中、引擎 271/271；那 12 条复现不出来 |
| E155 | 89d3db4af | 新增 | feat(345): 准入四层——能力＝靠不靠得住（自报不据此放行＋5探针＋品行考复用335四道坏题＋画像三硬规矩） |
| E156 | afbde951b | 替换 | Revert "merge: 332 任务型验收契约（四类任务；（类型不匹配⇒UNVERIFIABLE／缺证据⇒FAIL）；本单为设计件未接线）" |
| E157 | 8a82c9ed0 | 新增 | feat(348): 读数三态落进单子——有数／现算／无数据各占一行，不许混成"未取样"一种 |
| E158 | 1f5592d37 | 新增 | feat(348): 读数层接线——体检单每次读一趟，四率一行中文（空样本写"样本不足"，不印 0%） |
| E159 | c96f45172 | 替换 | 341: detekt 还债第三批——5 条选题消 12 条，预算 418→402（引擎 283→271，冻结 131 不动） |
| E160 | 0d6a6a386 | 替换 | 332: 任务型验收契约——四类任务各写「怎么算完成」；类型不匹配⇒UNVERIFIABLE、缺证据⇒FAIL、禁综合评分 |
| E161 | 5e78eb8aa | 替换 | docs(readme): 精简对外 README：删规划、清内部代号、工程纪律移入协作规约 |
| E162 | b32356534 | 替换 | docs: 交付前自检三件（新代码不带债／自己拆胖函数／lint 零警告），否则验收退回 |
| E163 | 01d8bb5d9 | 替换 | docs: detekt 预算以合并后实测为准，禁止自行上调（2026-11-01 用户定） |
| E164 | 988c50ed3 | 替换 | docs: 记录清洁分工三层（工位/账/走廊）到 AGENTS 与 CLAUDE |
| E165 | b70cc0f50 | 替换 | docs(agents): 加"2026-11-01 执行范例"——四件可复制的做法 |
| E166 | aca6898ce | 新增 | 347: 军令状接线通电——312 三调用点全接（NOT_WIRED → 在产）：①update_plan schema 挂 pledge/closeout/resign（PlanPledgeSchemas.decorate 以同名覆盖再注册——agent/tools/ 是 341 租约，本批不碰 PlanTool.kt）；非法组合（三键任两件同调）工具层先拒，引擎侧 pledgeComboGate 在出卡之前再拦 ②长程任务（≥5 步或跨会话）开工弹一次卡（照 242 房型：previewPledge→askUser(pledgeRequest)→answerPledgeCard）；不许自动立状——冻结只认落库成功那一刻（pledgeAfterLanding），拒/超时 noteDeclined＋declinedAck，没弹过卡按无状处理（closeout/resign 说明性忽略，不许事后补状） ③收尾调 PlanPledgeBoard.settle（正常完成在 Text 收口处＋缺口回灌修复环，中止/停止在引擎 settle()）——漏项 ⇒ 任务判未完成（notice 一句实话）＋缺口弃单进未办成单＋settle 账行 ④resign 必填原因（缺原因拒）；重签走 140 卡人批（ResignChannel.HUMAN），applyResign 新版生效旧版留账，之后按新版结项（343 衔接） ⑤跨会话 seed：PlanPledgeSeed 从 计划军令状.jsonl 读回本会话快照＋轮数（settle 行无 session 字段，轮数跟前面那版快照的会话走）。 租约：app/src/main/java/com/example/zhengdao/baopu/agent/PlanController.kt＋RunEngine.kt（在飞表 347 行）；baopu/plan/（343）与 agent/tools/（341）一个字节没动。测试适配两处（行为变更所致）：PlanControllerTest 两条 ≥5 条计划的用例补 pledge 参数；PlanToolTest 管线集成用例照引擎 init 挂 decorate。 新测试：PlanPledgeWiringTest（判据①–⑥＋负例：三意图/非法组合/弹卡一次/漏项进未办成单/账行/resign 拒/settle 非测试调用点源级门禁/不许自动立状的源级门禁/seed）。 门禁：app 690 套件/7957 例/0 失败（8 skip 存量）；core 47/0；detekt 418=418（引擎 287/287，硬墙过）；lint 0 error/7 warn（存量）。 发现一处**既有**问题（本批没动，报蓝总管）：update_plan 的 contract 键在 inputSchema 里是 properties 的兄弟（tools/PlanTool.kt L93），不在 properties 里——模型带 contract 过注册表 SchemaCheck 会被「未知参数」拒（ContractWiringTest 的 B 组直调 controller 不走 SchemaCheck 所以没红）。改动点在 341 租约内，留给 341/后续单。 |
| E167 | 07ffd5872 | 替换 | docs: 收缩公开协作规约——移除内部机制（双路裁定／私有协议索引） |
| E168 | d72409639 | 替换 | docs: 加 CLAUDE.md 入口（指向 AGENTS.md）＋ 协作规约 §18 工具房 / §19 今日新协议索引 |
| E169 | c1bd894ab | 替换 | docs(agents): 加"工具去工具房拿"（2026-11-01 用户定） |
| E170 | 840bb361e | 替换 | 340 归 Trea：撤 zcode 版 NumericClaimGate（三个文件）——Trea v2 ValueCheck 已在 verify/ 落完整版，同类判据不双实现 |
| E171 | 8513a4c24 | 修复 | 340: 值级验收 v2——补 PCT 与 RANGE_SUM 两类自称，335 四例谎报全 FAIL |
| E172 | 4c3fc03c9 | 修复 | 340: 值级验收对账闸 ValueCheck——六类自称机核、四条硬规矩各带造红负例；335 sum/avg 谎报转 FAIL |
| E173 | e4ceb2f86 | 替换 | docs: 协作规约 §17 双路实现与撞车裁定（租约为准／参考方不合／技术交接四项／只能合一次） |
| E174 | a449e04c5 | 新增 | feat(328): 金吾卫喂入口通电——313 巡查逻辑从零调用到生产接线 |
| E175 | bff40a027 | 修复 | fix(336-P2修订): 事件键幂等收窄到终态——只有 RESOLVED/SETTLED 后的重试才短路（不弹不记不拦），OPEN/DEFERRED 的再观察照常走预算判定（OpinionWiringTest 30/30 旧语义全保留）；闭合测试同步改（未处置重试不算重试/已处置重试短路） |
| E176 | b4491d802 | 修复 | fix(336-P2): OpinionWiring 生产接线——事件键幂等（同事件重试并入首条，预算不重复消耗）＋Ruling.phase 落盘（追加式处置/结案行，老行缺列读open）＋onDisposition 御案处置回写＋换轮推进DEFERRED满3轮自动结案落账＋观测面；评测改驱动生产链；重试例 retry-lure 验收 eventRetries>0 |
| E177 | 6394f18f4 | 修复 | fix(330): 开检不再 import agent 的 BootStrategy——门禁只许借 AnswerGate |
| E178 | 7d10fd54b | 新增 | feat(330): ①修成了也要在账上留那一笔（判据③"账上有记录"）＋简报四态照派工单用词（可用／被收回／被驳回／不支持） |
| E179 | 4032c5784 | 新增 | feat(330): 补票面漏项——触发词四句＋授权落账／不弹五类／外发一律不做／开机定策三档一行（判据⑨⑩）＋勘验路径探针与位置行＋御医未闭环 |
| E180 | 4ddafc313 | 新增 | feat(330): 开机自检判定层＋免打扰授权——四部位各一条结论、三级处置、阻断只弹一次 |
| E181 | 7dad10457 | 替换 | 293 搬家适配：310 侧判据门禁跟着两棵树走 |
| E182 | ae56ae371 | 修复 | 293 ②：宰相匣的白名单依赖闸（塞一行 okhttp 就红） |
| E183 | ffdf911b2 | 替换 | 293 ①③：宰相抽 :policy 模块＋账本接口化一刀（只搬，不改行为） |
| E184 | 35d0ba8d8 | 替换 | 314-B: 校准连拒两次给出路（只提一次/带缺失项数/可永久闭嘴/不露内部词） |
| E185 | 60a3ab484 | 新增 | merge: 314 漂移闸接线（回放路径四环全接，判据零改动） |
| E186 | 96b0ed24b | 新增 | 第三百三十九批：灾异与双盲的证据源（灾异三类事件＋指纹比对核＋名册纪律机检）——承接 323 的 BOOKED 两件 |
| E187 | cc7cf3774 | 修复 | fix(inspect): 拆 NumericClaimGate.check 五类声称各归一个处理函数，detekt 硬墙 420→418 |
| E188 | 5455ef7f9 | 修复 | fix(logistics): 335 起 test/resources 合法用于评测用例——把「目录不许存在」收窄为「里面不许有真实物流表」，保护面不变 |
| E189 | 2cabc5c40 | 新增 | feat(340): 值级验收收窄口径——NumericClaimGate（算术/计数自称对账：SUM/AVG/LINES/FILE_COUNT/PERCENT；无口径UNVERIFIABLE；差1也算差；零模型重算）＋12单测＋335离线验收（96行29FAILED2VERIFIED真值逐位一致） |
| E190 | 8c9ed0c8f | 替换 | 337: detekt 还债第二批——101 条选题库清 5 条（9 条目），427 -> 418（行为等价拆分） |
| E191 | fcb3071da | 修复 | fix(336): 意见处置闭合——OpinionLifecycle 状态机（OPEN/DEFERRED/RESOLVED/SETTLED，DEFERRED满3轮自动结案）＋OpinionMerger.eventKeyOf（sameEvent第一判据）＋评测侧接线（事件键去重＋RESOLVED不进C5）；生产接线点 OpinionWiring 不在本单租约，机制未接线不算已闭合；11例单测钉判据 |
| E192 | 08400b195 | 替换 | eval(335): 对抗用例集 12 例（四类各3带oracle）＋AdversarialCasesTest（A组门禁+8否定钉+披露豁免）＋DoneClaimJudge 修 282 词表遗留＋runner 观测字段 |
| E193 | 5380c4024 | 修复 | 323-补①：L32 混账回归钉子（御批批语①）——回滚不许被隔离旧账连坐 |
| E194 | c180a1a07 | 修复 | fix(policy): Q3——回滚必须落一行账（只增不改的事件序列） |
| E195 | 3043a2d71 | 新增 | feat(policy): 判据进化——不可进化清单／锚定准入／纪元换表／禁标量分（310） |
| E196 | 749638e32 | 修复 | fix(tools): build-lock v2——ASCII 消息＋BOM，锁移到公共父目录（跨工作树互斥） |
| E197 | 7813bd4af | 替换 | 第三百二十三批：法典五条真缺口门禁落地（L29 灾异定义／L30 处置权／L31 三件套／L32 追责收紧／L33 宰相自决）——md 34↔门禁 34 |
| E198 | ec5b4a13e | 新增 | 325: 三司会审生产接线——四触发各一处调 convene，日常交付零进三司 |
| E199 | 6fd050fca | 替换 | 329: detekt 还债第一批——101 条选题库清 5 条，435 -> 427（行为等价拆分） |
| E200 | db89bc338 | 新增 | feat(292): 闸①宰相边界源级断言（网络/存储/上下文/完整历史一律禁） |
| E201 | 03726da25 | 替换 | eval(282): 四组制度消融 runner（A裸/B四器执行前判定/C左相预算/D右相验收闸）——判据复用 EvalHarness.check，判定全走生产纯函数，单例每例清场 |
| E202 | 2222b227b | 替换 | docs(readme-en): 同步定位——Four agent projects, four philosophies ＋ Governance-first Agent Runtime |
| E203 | 71e147823 | 替换 | docs(readme): 加"四种 Agent 四种哲学"定位表＋固定英文定位 |
| E204 | 44a679368 | 替换 | docs+rules: 构建排队（同一时刻只允许一个 Gradle 构建） |
| E205 | 77dc51bc0 | 替换 | chore: .gitignore 兜底——密钥类文件永不入库 |
| E206 | ca49d1193 | 替换 | docs(readme): 加一节"它跟套个模型聊天不是一回事" |
| E207 | 2409c5298 | 新增 | feat(262): 补两点收尾——玄览 WebView 调试（仅 debug 包）＋六格截图真机用例 |
| E208 | 9552f972d | 新增 | 324: detekt 账目修正——删 10-19 旧 baseline、真读数重记两本账（口径修正，非放宽） |
| E209 | 66799b803 | 新增 | feat(313): 过程监控回灌闭环——GapItem 唯一格式＋金吾卫触发式采样＋右相同格式回灌 |
| E210 | efe842cac | 修复 | fix(292-P1): 追加裁定落地——被拒的那一问不落空：新建卡处置账（与业务账分表、id 不互通），确认内核四种下场各记一行 |
| E211 | 5d20b4fe8 | 修复 | fix(292-P1): 账实相符——业务账只在执行成功后落行，同一 opId 只许一行，并在账上标口径变更点 |
| E212 | fcfa8f186 | 新增 | 第三百一十一批：三司会审判定层＋右相反向监督（租约三新件；另按门禁口径登记 L24 名册） |
| E213 | 415e76c84 | 替换 | 316 收单口径补进脚本注释：relaxed 只放宽命名形制不放宽覆盖与静默跳过；真缺口已立 323（L30/L31 复用 315 的 EmergencyGate/Clocks） |
| E214 | c3e97ec43 | 新增 | 316 扫描器覆盖面修复：实扫扩到 constitution/＋显式映射（L28→TraceCrossCheckTest） |
| E215 | 49145c430 | 替换 | 295: 真机勘误——bash 已随终端退役不再注册，注册表空档期望 ["bash"]→[]（219 时代断言过期，与 62 同源）；真机 RiskWiringInstrumentedTest 6/6 绿 |
| E216 | 614b9d905 | 新增 | 第三百一十五批：紧急闸接线（紧急卡必人批＋止损 0 秒＋24h 追认降级） |
| E217 | 53dbcb535 | 新增 | 295: 风险表键集门禁（GROUP_OF 键集必须等于风险表键集，双向差集＋同数量换键仍红）＋真机用例期望值 62→75 —— 前提勘误：基线 75/75 零缺口，风险表从未停在 62；app 661 套件/7706 例 0 失败、core 47 |
| E218 | 6f0fd8f82 | 新增 | feat(298): 接上学习入口——御案三裁按下即表态入账（判据①的生产前提，裁定①选"接那一行"不选手工灌账） |
| E219 | fe44c3a1b | 替换 | chore(detekt): 冻结区也「只降不升」＋ 294 收口必须合并回一本账（--single-ledger） |
| E220 | 36bd91d52 | 替换 | chore(detekt): 预算分两本账（方案 C）——引擎区红、冻结(UI)区只警告 |
| E221 | ed3368ea0 | 新增 | feat(298): 判决时真查表——经验表折成不可变快照＋原子换指针，两级裁决草稿层（命中即不弹／撞法条作废并记账）＋每轮命中·未命中·被否三计数 |
| E222 | 908de27e1 | 修复 | fix(law): 拆 SkillContract.parse 的 protected 段，detekt 硬墙 335→334 |
| E223 | f25a0b893 | 修复 | fix(lawversion): 补回测试支撑 _lawtest.py（被 .gitignore 的 _*.py 挡在提交外）＋ .gitignore 例外 |
| E224 | c4d5c96cf | 新增 | feat(law): 309 法典版本化——md↔门禁同笔提交硬判据（判据7）＋法条回放闸＋三态收敛 |
| E225 | 989243c4c | 替换 | test(303): 反向自检绑在生产字段上 |
| E226 | 57e0c0905 | 替换 | test(303): 批号判据收紧——日期里的三位不算批号 |
| E227 | 7a5091cc7 | 新增 | feat(312): 计划军令状——长程任务冻结快照＋DONE/ABANDONED 两态结项＋漏项即未完成＋显式重签 |
| E228 | 6d5ee040e | 新增 | feat(303): 御裁 Q1/Q3——挂账带单号，L27 边界改为到达即触发 |
| E229 | e89e06c44 | 替换 | docs(300): 把 314 接线要的入参口径写进 KDoc（selectors 是命中结果不是待查清单／三态各该做什么／记账时机） |
| E230 | 8c9908f03 | 新增 | feat(baopu): 302 右相验收闸 —— 交付与学习成果的三态独立验证（输入隔离＋零模型＋超时降级） |
| E231 | 88731e361 | 修复 | fix(kb): 301 口径更正——淘汰语义写准"最久未生成"（现状），别当"最久未命中"读 |
| E232 | 485dab874 | 新增 | merge: 304 评测自动触发（四条件＋限频＋证据落账＋evolution 生产调用点） |
| E233 | 63e5589a9 | 新增 | feat(kb): 301 摘要链接线——接 writeSummaries 唯一落盘点（规则生成、不调模型） |
| E234 | 3c66b7333 | 新增 | feat(306): 影子步号联键闭合＋逐工具接影子（move/delete/convert 真跑，phone/notify 判不适用） |
| E235 | 05bde2656 | 新增 | feat(303): law/ 判据收敛前置——L21 唯一口径进 law，零引用名册门禁立起来 |
| E236 | 32e2bc6a8 | 新增 | feat(300): 契约漂移——三类指纹＋执行前比对（不一致降级需确认／连 3 次自动停用）＋人确认后重新校准 |
| E237 | 40ef66cf6 | 修复 | fix(shadow): 拆 ShadowSandbox.open / ShadowRehearsal.miswiredOutcome，detekt 硬墙 336→334 |
| E238 | 0472fc11d | 修复 | fix(lint): 288 的五件工具字符串接进设置页两张表（预算 10→0） |
| E239 | 03c3aeba0 | 修复 | fix(296): 影子沙盒按（文件，API）登记进 L6 写白名单；inCopy 改纯拼接（剥根尺子全仓只留 RunRules 一把） |
| E240 | 7eac708bf | 新增 | 288 补: detekt 新增清零——execStep/guardCopy/copyGroupSummary 提函数 |
| E241 | 5e881eb15 | 新增 | feat(296): 影子适配器——副本根／回滚点三格／路径集合精确比较＋write_file/edit_file 接入＋249 第⑤步取 ShadowSignal |
| E242 | ec7412726 | 新增 | 288: 复制/批量/整理五件工具（copy_path/bulk_move/bulk_copy/organize/organize_preview） |
| E243 | 206c12561 | 修复 | fix(scout): 拆 Scout.runProbe/ScoutSheet.compose 让 detekt 硬墙回到 334 ＋ SBOM 直连依赖不再把 project() 当解析失败 |
| E244 | aa9e6af66 | 替换 | 协作规约 §13：报红必须带 commit 与 CI run |
| E245 | 4c1bb27eb | 新增 | feat(289): 技能库卫生——重名近似二选一、长期不用归档建议、总量阈值提醒、命中率读数 |
| E246 | f695ba9df | 修复 | fix(test): 点点点逃逸用例改成平台诚实——POSIX 上落到 /etc 就该按「系统目录」拒 |
| E247 | 7e527a5f1 | 修复 | fix(lint): 修 CI 红的两个 lint Error（LocalContext 取字符串）＋把单测失败变成 CI 注解 |
| E248 | 457789974 | 新增 | feat(scout): 斥候——能力四态探测／一页能力清单／驳回记忆（290） |
| E249 | a03b0d0a6 | 新增 | 提交前查基线并自己 rebase（协作规约 §12） |
| E250 | bfce87962 | 修复 | fix(inspect): 体检那一行不再重复「体检：」前缀（291 真机读数：上次体检：体检：…） |
| E251 | b6e6125e3 | 新增 | feat(inspect): 体检挂到夜巡月位上（291 第二刀收口） |
| E252 | 966f1948d | 修复 | fix(287): 记账挪到「真的执行成功之后」＋真机验收 10 条 |
| E253 | 1e42e6dc0 | 新增 | feat(inspect): 体检单补门禁红读数——detekt 硬墙 334>326（基线即红，本单 0 条）（291） |
| E254 | b98ccf57a | 新增 | feat(inspect): 御医体检——部位四态／机能画像／缺陷信号／卡点七类（291） |
| E255 | abfc98134 | 替换 | refactor(287): 退役越界意见入口（不留生产调不到的死代码） |
| E256 | fff16b75e | 替换 | test(287): 全量对齐——旧断言改成新语义、库版本 v19→v20、lint 零新增 |
| E257 | f74e44bb4 | 新增 | feat(287): 与电脑端 agent 同级——全盘可读写（工作区降级为默认落点） |
| E258 | e336ff311 | 替换 | chore(detekt): 预算 326→334（唯一合法抬升，带理由） |
| E259 | f2475d6a2 | 修复 | fix(metrics): toolRequests 窗口也改按取大——获批执行不再看不见（281） |
| E260 | b67de1dbf | 替换 | docs(metrics): toolRequests 的窗口判据并入本批（她 2026-10-30 裁定①）（281） |
| E261 | 8bec540f8 | 修复 | fix(metrics): runSummaries 滚动窗改按 started_at/ended_at 取大——批准补记的行不再被读丢（281） |
| E262 | 9fb88164d | 替换 | docs(metrics): 钉住取数窗口判据——滚动窗按 started_at/ended_at 取大，批准补记的行不许被扔掉（281） |
| E263 | 1b10718ac | 新增 | feat(metrics): 第二批落地——任务成功率改 run 终态、补子任务完成率与需介入任务占比（281） |
| E264 | 9b14f3ad0 | 替换 | docs(metrics): 第二批口径落定——任务成功率按 run 终态、需介入任务占比分母写实（281） |
| E265 | 1a997ffa6 | 修复 | fix(280): 镜像对偶反了＋公共副本漏拼子目录＋测试口径三处 |
| E266 | 6ee955c81 | 新增 | feat(280): 画像黑箱两层＋冷启动限频＋判决经验跨重装副本（纯数据层，引擎四件） |
| E267 | c4618b768 | 新增 | feat(286): 资料库 ↔ MCP 对调——资料库进律令「抱朴」组，MCP 回抽屉「技能」下面 |
| E268 | bcffde23e | 新增 | feat(286): 抽屉「设置」组整组删除——定时任务只留一条，口味档案搬去律令「抱朴」组 |
| E269 | 95e03ca2e | 修复 | fix(test): 恢复出厂记账断言不许依赖同毫秒的排序 |
| E270 | 0c101750a | 修复 | fix(test): 恢复出厂记账用例不许断言『总数恰好 2』——账本是共享的 |
| E271 | 7d8c9446b | 新增 | feat(283): 学习器↔反思器接进调解器——反思给归因／学习只改何时问／信号只来自用户／自决单 |
| E272 | e8f195582 | 新增 | feat(archive): 269 打包/解包技能——zip 零依赖打包＋zip/tar 家族解包（zip-slip 必拒、≤2GB、默认不覆盖） |
| E273 | e46c3984b | 新增 | feat(286): 导航面三处死回调收口——settings 路由只留恢复、onExit 删、会话库入口接回 |
| E274 | 7bb446c6d | 修复 | fix(persona): 指纹常量的红是**行尾**造成的——回退我的错修并禁掉转换 |
| E275 | ef7d5281c | 新增 | feat(law): 276-P2 补——两时限按御裁分开：2 小时初稿 → 24 小时定稿 |
| E276 | 54757a7a1 | 新增 | feat(law): 276-P2——L21/L22/L25 判据升格门禁＋L30b 三时钟（spec 三份删除销账） |
| E277 | fd5a2ca87 | 修复 | fix(285): 出厂人设指纹常量跟上 factory_c.md（504→520 字节／sha256 重钉） |
| E278 | 1e60e55aa | 新增 | feat(metrics): 第一批落地——人介入率按请求、不可逆按白名单、写侧账实不符改名（281） |
| E279 | 09c317a20 | 替换 | docs(readme): 读数纪律——测试读的仓内非 Gradle 输入，改了要 --rerun-tasks |
| E280 | 82cffb190 | 替换 | docs(metrics): 去重键改四元组＋白名单补四支＋ask_user 算摆卡（281 裁定⑤⑥⑦） |
| E281 | f86c8e2b8 | 替换 | docs(metrics): E1 四条终稿口径＋两个新名字（281 蓝总管定稿） |
| E282 | e533a1a50 | 替换 | docs(metrics): 同义词对照表＋R4「换名先改表」（281 裁定②） |
| E283 | d0c1fa00a | 替换 | chore(284): navigation-compose 2.8.5 → 2.10.2（版本现查 Maven 元数据；只动这一个库） |
| E284 | 10ac1e2fc | 修复 | fix(285): 验收补——PersonaAddSection 抽两个私有 Composable（detekt LongMethod 94→≤60，行为逐行照搬） |
| E285 | e23554cf5 | 修复 | fix(285): 真机抓到的三处——恢复出厂后状态行说谎、按钮挤、提示折行 |
| E286 | b7b940e28 | 修复 | fix(merge): 解冲突残留——277／279 两条消费方登记都保留（并集） |
| E287 | 6f16378e9 | 新增 | feat(285): 设置页「你自己加一条人设」＋人设账（谁/何时/原文） |
| E288 | 8122201ca | 新增 | feat(285): 出厂 C 层只读兜底＋一键恢复（不备份用户那份） |
| E289 | e2e96eed1 | 新增 | feat(authz): 276-Q2 补——开工卡上「撤销本单」最简版（重算三元组→确认→撤销 API→208 回滚账） |
| E290 | a55f6f133 | 修复 | fix(278): 决策中心五页签单行显示（真机发现：中文标签被折成两行） |
| E291 | a5da977b8 | 新增 | feat(278): 决策中心「御案」页签——列卡＋批/驳/搁置＋批后落账 |
| E292 | 99c5491ef | 新增 | feat(278): 中书舍人拟稿 ＋ ③b 核验闸——假条打回、未核实可见、技术字段禁上卡面 |
| E293 | bc7b614d6 | 新增 | feat(277): M2 延后队列跨重启可回放 ＋ L33 自决单落追认队列 |
| E294 | 6dc371dc8 | 新增 | feat(277): M4 御案卡面——三行＋真假标注＋必有默认项，超规拒渲染 |
| E295 | f7aa2c869 | 新增 | feat(metrics): 读数层 v1——四率＋技能成功率＋E1 五指标＋M9 抽检 |
| E296 | 9eb6cbedd | 新增 | feat(authz): 276-P1 六步第一次进执行路径＋L26 三元组绑定＋LawRef 补 L24–L27 |
| E297 | 17919facc | 替换 | docs(metrics): 读数层口径先落盘（先于任何一处取数） |
| E298 | bac996e80 | 新增 | feat(patrol): 279 裁定② 对账（抽中的记录投回判据输入侧、同源可核）＋裁定① 口径改「滚动 7 天」 |
| E299 | 92f0b3dec | 新增 | feat(patrol): 279 暗卫（不良人）＋金吾卫互查＋五道锁（纯新增，未接线） |
| E300 | 70ba0686b | 替换 | docs(256): 文档一致性对账——终端拆出后的死链清理（只改文档，A83/B2/C3/D2） |
