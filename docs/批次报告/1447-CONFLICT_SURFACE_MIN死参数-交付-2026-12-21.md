DONE · 1447 · CONFLICT_SURFACE_MIN 死参数——选 A 真接：生效档 1/2/3 现在真决定「未消解冲突是否上浮」；LoopEscalation.evaluate 的 CONFLICT 门槛由生效值注入，且 settle 的「真往决策中心塞卡」动作与同一份门槛判定共用（档 2/3 时 1 条冲突既不记上浮事件、也不写进决策中心）；默认档 1 输出逐字不变；WorldModel.conflictSurfaceMin + SimStep.conflictSurfaceMin 只读口可达，经中性口 LoopParamReadPort 守 Sim 禁字闸；定向 32 例 0 失败、detekt 188/188＋硬墙 rc=0、水位 0/315、三只读门禁全绿；lint 0/0（rebase 后重跑 25m49s）

# 1447 交付 · CONFLICT_SURFACE_MIN 死参数（P1 · 776 可靠性）

> 分支 `feat/conflict-surface-min`｜树 `wt-1447`｜开工基线 `origin/main 14ac0a3c6`（fetch 核对 0/0、工作树干净）｜交付前 rebase 到 `96225861f`（826 合入）｜feat `2ea5bde68` + docs `732a38236`（未推未合并，按纪律不占 main、不开 PR）
> 由来：ChatGPT 2026-12-21 审计（P1）——`EvoParams.kt:10/37-38` 声明了 `CONFLICT_SURFACE_MIN`（未消解冲突上浮条数，档 1.0/2.0/3.0），但 `LoopEscalation.kt:57` 写死 `unresolvedConflicts >= 1`；`app/src/main` 除 `EvoParams` 外零引用 ⇒ 提案→双审→人批→写进 `生效参数.jsonl` 全走完，门槛仍是 1，是死参数。
> 证据等级：① 真跑（定向单测＋三只读门禁）／② `文件:行`／③ 设计说明。证据等级逐项标在第四节。

## 一、结论一句话

**选 A 真接，不选 B 移除**：理由有两条——① 用户 2026-12-17 定「都要接入推演引擎和世界模型」，移除会让这条参数再无可达口；② `EvoParamRegistry` 的闭集与提案/双审/人批链路已经完整，缺的只是消费端，补消费端的改动面比删注册表小且不破坏既有账本语义。

## 二、病根与修法（打比方）

- **病根**：这像一部电梯的「超载报警」——控制面板上有个可调旋钮（1/2/3 人），旋钮的读数也老老实实记进了设置文件；但报警器的接线直接焊死在「1 人就响」。用户去调旋钮、批了新设置、文件也写了，报警器压根不看旋钮。
- **修法**：把报警器（`LoopEscalation.evaluate`）的门槛改成从设置文件读，并且**同一份判定同时管两件事**——记不记上浮事件、以及要不要真把卡送进决策中心。只改前者是半接：事件上不浮了，卡却还在往决策中心塞，参数仍然半死。

### 为什么必须同时改 `surfaceUnresolved` 的调用条件

`LoopService.settle` 原本无条件对 `unresolved` 非空就调 `surfaceUnresolved` 写 `.conflicts.jsonl`。若只把 `evaluate` 的 `>= 1` 改成生效值，档 2 时「上浮事件」没了，但卡照样进决策中心——与「1 条冲突不上浮」的要求矛盾。本单把写入动作挂在 `reasons.contains(CONFLICT_UNRESOLVED)` 上，使门槛成为唯一真相源。默认档 1 时 `unresolved >= 1` 与改前逐字等价，故 R3 成立。

## 三、改动清单（file:行，均为证据②）

| 处 | 文件:行 | 改了什么 |
|---|---|---|
| ① 门槛常量 | `loop/LoopEscalation.kt:58` | 新增 `CONFLICT_SURFACE_MIN_DEFAULT = 1`（注册表当前档，默认行为锚） |
| ② 判定消费 | `loop/LoopEscalation.kt:66-70` | `evaluate` 增第三参 `conflictMin`（默认 1）；`:70` 写死的 `>= 1` 改为 `>= conflictMin` |
| ③ 生效值读取 | `loop/LoopEscalation.kt:84-86` | `conflictMinOf(wsRoot)` 读 `EvoLedger.effectiveValue(CONFLICT_SURFACE_MIN)`；没批过或账读不出 ⇒ 默认 1 |
| ④ 收工编排 | `loop/LoopService.kt:72-73` | `settle` 把生效门槛传给 `evaluate`（与 UNKNOWN 生效值同一先例） |
| ⑤ 上浮动作同源 | `loop/LoopService.kt:75-79` | `surfaceUnresolved` 仅在 `reasons` 含 CONFLICT 门槛时执行，否则记 0 |
| ⑥ 治理中心 | `loop/LoopGovernance.kt:32` | 只读详情用同一生效门槛，避免「事件不上浮、详情仍显示上浮」 |
| ⑦ 中性只读口 | `worldmodel/LoopParamReadPort.kt:17-19` | 新文件：传路径字符串 → 取回整数档；路径缺回默认 1 |
| ⑧ SimStep 只读出口 | `state/simulate/SimStep.kt:1051` | 转发中性口；**不碰 File/Double**（守 `SimSourceAssertTest` 禁字闸） |
| ⑨ WorldModel 门面 | `worldmodel/WorldModel.kt:421` | 转发 SimStep；头部口清单同步 `:36` |
| ⑩ 测试（新） | `loop/evo/ConflictSurfaceMinTest.kt:42/60/74/87` | R3 默认、R2 档 2、R2 档 3、门面/SimStep 可达 |
| ⑪ 测试（改） | `loop/LoopSurfaceTest.kt:243` | 生产端到端：生效档 2 时 1 条冲突不上浮也不进决策中心；删生效行后默认档 1 恢复上浮 |

**未改**：`EvoParams.kt`（不扩充可进化参数，三档闭集原样）、`EvoGuard.kt`/`EvoGrader.kt`/786 判分器（边界要求）、`EscalationThreshold` 枚举与 5 条门槛结构（既有测试 `LoopSurfaceTest:186-207` 钉死，不动）。

## 四、验证读数

| 项 | 读数 | 证据等级 | 说明 |
|---|---|---|---|
| 定向单测 | **32 例 / 0 失败 / 0 错误 / 0 跳过** | ① 真跑 | `app/build/test-results/testDebugUnitTest/*.xml` 逐文件累加：LoopSurfaceTest 8、ConflictSurfaceMinTest 4、EvoFlowTest 5、EvoGuardTest 3、SimSourceAssertTest 12 |
| 新增测试 | ConflictSurfaceMinTest 4 例（R3 默认／R2 档 2／R2 档 3／门面可达）＋ LoopSurfaceTest 1 例（生产端到端） | ① 真跑 | 走完整提案→双审→人批改档；档 3 按「一次只改一档」硬闸分两次人批 |
| detekt | **188/188**（CyclomaticComplexMethod=188）＋ 硬墙 rc=0 | ① 真跑 | `:app:detektReport :app:detektWall` 真跑；`check-detekt-budget.py` 判红通过；冻结区 UI 侧 43/44（降了 1，只 notice 不判红） |
| lint | **0/0**（errors=0/warnings=0/infos=0） | ① 真跑 | `:app:lintDebug` rebase 后重跑 25m49s（rebase 前首轮 40m39s）→ `check-lint-budget.py` 判红通过；无 lint.xml／baseline／点名 @Suppress；基线未抬高 |
| 水位 | **0 ≤ 315** | ① 真跑 | `tools/check-test-temp.py` 本地模式；沙盒 0，构建系统 tmp 不计 |
| 依赖方向闸 | 红 0 处，rc=0 | ① 真跑 | `check-dep-direction.py`：R1=582/302、R2=582/302、R3=29/29，白名单 1 |
| 入口覆盖 | rc=0 | ① 真跑 | `check-entry-coverage.py`：顶层公开面 1324，接线中 1288 |
| evo 接线登记 | 绿，rc=0 | ① 真跑 | `check-evo-anchor-wiring.py`：17 域全有交代（白名单 8，已接 9） |
| origin/main | 开工 `14ac0a3c6` → 交付前 `96225861f`（826 在 lint 期间合入） | ① 真跑 | 已 rebase 并手动合并 SimStep/WorldModel 末尾追加冲突；三闸在 rebase 后重跑 |

### 一轮失败与修正（如实记录）

第一次跑定向测试 `BUILD FAILED`，原因是多模块工程里 `--tests` 过滤器被应用到 `:core:testDebugUnitTest`（该模块没有这些类，报 `No tests found for given includes`），**不是代码失败**。改用 `:app:testDebugUnitTest` 限定模块后通过。第二次跑 32 例里有 1 例失败：`ConflictSurfaceMinTest.kt:37`，档 3 夹具从 grade 0 直接改到 grade 2，被 `EvoGuard` 的「一次只改一档」硬闸挡在 `BLOCKED`（测试期望 `PENDING_HUMAN`）——**是夹具错不是实现错**；改为逐档人批（0→1→2）后 32/32 全绿。两次失败都未通过放宽断言掩盖。

## 五、边界与保留

- 不扩充可进化参数：注册表仍是 3 个键、CONFLICT_SURFACE_MIN 仍是 1/2/3 三档，`EvoGuard.patchViolations` 的档位校验原样生效。
- 不改 786：判分器、评测集、`EvoEvalGate` 一字未动。
- 世界模型门面全 internal（新增口与中性口均 `internal object`/`internal fun`），公开面零变化；新增只读口不进八阶段、不写 SimLevel、不落账。
- 账读不出时的降级是「回默认 1」而非「拒答」：与 `LoopService` 原先 UNKNOWN 生效值的 `getOrDefault` 先例一致，且保证老账本/坏行不会让上浮整体失效。

---

**验收合并备注（蓝总管，2026-12-22）**：蓝总管 rebase 到 `7f77aa95c`（22 笔，它原基 `14ac0a3c6`→`96225861f`）：**冲突 3 块**——`SimStep.kt` 出口块（HEAD 1437/826/1440/1445/898/1446/899 等出口 vs 1447 `conflictSurfaceMin`）⇒ 并集补空行；`WorldModel.kt` 2 块（顶部清单注释并集；正文只读口 KDoc：公共 `/**` 后 HEAD 段含 826…899 vs 1447 `conflictSurfaceMin` 段 ⇒ HEAD 段＋空行＋`/**`＋theirs）；`README.md` 没问题（作者未补，0/3）⇒ **我补 1447 行 3 处**。**行号漂移**：`LoopService` 63-64→**72-73**、66-70→**75-79**；`SimStep` 940→**1051**；`WorldModel` 339→**421**、头部清单 `:29`→**`:36`**；`LoopSurfaceTest` 178-186→**186-207** ⇒ 改报告＋README 行。未变：LoopEscalation 58/66-70/84-86、LoopGovernance 32、LoopParamReadPort 17-19、ConflictSurfaceMinTest 42/60/74/87、LoopSurfaceTest 243、EvoParams 10/37。报告原只落工作区根（md+html）⇒ 我拷入 `docs/批次报告/`、重新生成 html。它自报已跑过定向/ lint（rebase 后）但只 32 例 ⇒ 我在 `7f77aa95c` 上补全量（含 lint）。

**验收修复（蓝总管，2026-12-22）**：全量首跑 2 failed → 我修：① `LoopWorldModelWireTest › 硬规七顶层声明全internal且不碰段BC与786`「LoopEscalation.kt 不许碰段B/C 或 786：786」——1447 的 KDoc `LoopEscalation.kt:56` 写了「不进 786」，该闸只剥 `//` 注释、不剥块注释 ⇒ 改词为「不进评分器」（语义同，字面 `786` 去掉；loop 顶层其他禁字 token 无）。② `LoopSurfaceTest › 1447生效档2时单条冲突既不记上浮也不进决策中心`「默认档 1 行为不变」——与 1446 交互：`LoopService.settle` 现在先调 `EvoApprovalTxn.recover`，测试只删 `生效参数.jsonl` 而 `审批账.jsonl` 的 approved=true 仍是提交点 ⇒ recover 把档2 生效行补回；**修法**：反向步骤连同 `EvoFiles.APPROVALS` 一并删（真正「没有已批生效」）后再断言默认档 1 上浮，注释写明 1446 语义；**未放宽断言、未改生产语义**。修后全量第二跑。
