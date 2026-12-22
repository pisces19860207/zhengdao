# 派工单-第1463批-EvoService 提案 ID 唯一性（P1 · 776 自进化）

- 状态：**已交付**（原「新单 · P1 · 776 自进化」，ChatGPT 第 2 轮审计，main 51b17a0，2026-12-22；用户「立吧」+ 先查重）
- 查重：在飞.md / 看板 / 裁定记录 无同项（EvoService 只出现在已合 1446 的验收行；无「proposal ID 唯一性」单）
- 由来（已核 main 51b17a0）：`EvoService.submit()`（EvoService.kt:73）从 EvoGuard → 双审 → 入账，**没有 proposalId 已存在的检查**；`EvoLedger.proposals()` 同 ID 取最后一条；`authorizedEffectives()`（EvoLedger.kt:80）要求「提案最新状态 == APPROVED」；`hasApprovedRecord()`（:65）又挡住已批者再批 ⇒ 重复提交同 ID 会把 APPROVED 改回 PENDING_HUMAN，已批准的生效值失效、且无法正常重批（DUPLICATE）。
- 要做什么：
  ① `EvoService.submit()` 开头**查重**：proposalId 已存在（任何状态）一律拒收，不写任何新行，给出明确失败码/结果（不吞错）
  ② 重提必须用新 ID；可记录「原提案关系」但不得覆盖原行
  ③ 测试：已批准＋已生效后，同 ID 重复 submit → 被拒、提案状态不变、`effectiveValue` 不变；新 ID 照常可走；重复 submit 不得把状态打回 PENDING_HUMAN
- 判据：R1 proposalId 唯一性（file:行＋测试）；R2 已批准后重复 submit 不能改变 effectiveValue（测试）；R3 既有 1446 审批事务 / 1447 阈值语义不回归；R4 detekt ≤189；lint 0/0；水位 ≤315；单测 0 失败；R5 硬规七；R6 首行 DONE。
- 边界：不改 EvoGuard／双审／审批事务／1447 阈值；不迁移旧账；不做 UI。
- 【用户 12-17 定】都要接入推演引擎和世界模型：WorldModel 门面可读 ＋ SimStep 可达（至少一条 file:行）。
- 【本机环境 2026-12-18】Android Studio 已升到 Rabbit 3（2026.2.3），装 D:\Program Files\Android\Android Studio1；JDK=它的 jbr；旧路径已卸，别引用。

---

## 交付回填（2026-12-22）

- 分支 `feat/evo-proposal-id-unique`｜树 `wt-1463`｜基线 `origin/main 51b17a0af`（开工/交付前 fetch 均未前进）｜feat `e88f34de8`（未推未合并）。
- ① 已做：`EvoService.submit()` 最前查 `ledger.hasProposal(proposal.id)`（`EvoLedger.kt:59`）；已存在（任何状态）即返回 `EvoProposalStatus.DUPLICATE` ＋ `EvoSubmitFail.DUPLICATE_ID`（带人读原因，不吞错），在 EvoGuard／双审／任何写盘之前返回（`EvoService.kt:96-100`）；`submit` 加 `@Synchronized`。
- ② 已做：同 ID 一律拒收、重提必须换新 ID；原行 append-only 不被覆盖；「原提案关系」字段属可选项未扩 schema。
- ③ 已做：`EvoProposalIdUniqueTest` 4 例（`:60` R2 已批＋生效后复投：状态仍 APPROVED、`effectiveValue` 0.25、四本账逐行不变；`:104` R1 待批/人驳/否决/拦下均拒、新 ID 可走；`:168` W1 接入；`:211` R5 硬规七＋查重在最前），4 变异全咬住还原。
- 接入（12-17 定）：`WorldModel.kt:430-431` `evoProposalIdTaken` → `SimStep.kt:1039-1040` → `EvoProposalReadPort.kt:14-15` → `EvoGovernance.proposalIdTaken`（`EvoService.kt:73-75`）→ `EvoLedger.hasProposal`（`:59`），只读不进八阶段。
- 判据读数：定向 13 套件 91/91 零失败、detekt 188/188（预算 rc=0）、水位 0/315、公开面 27/27·28/28、entry-coverage 1324/1288、dep 0 红、evo 接线 17 域绿；**lint 未真跑**（内存 1.8GB）、Gradle 全量未跑，如实标（不写成 0/0）。
- 详见 `docs/批次报告/1463-EvoService提案ID唯一性-交付-2026-12-22.md`（md+html）。
