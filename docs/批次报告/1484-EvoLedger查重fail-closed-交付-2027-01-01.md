DONE

# 第 1484 批 · EvoLedger 查重 fail-closed（P3 · 776 提案 ID 唯一性返修）交付报告

- 分支：`fix/1484-evo-dedupe-fail-closed`｜独立工作树：`C:/Users/guoli/AndroidStudioProjects/wt-1484`
- 开工基线：`git fetch` 后 `origin/main = d805808f7a0224e238e2e1262ab3f5c6593cde30`（用户 19:01 所见同值）；期间 `origin/main` 前进至 `b94a6b3e5`（1534 验收合并，仅动 spend/UI 与 1534 文档，与本单 7 个改动文件零交集），已 `git rebase --autostash origin/main` 至 `b94a6b3e5`，并在最终基线上重跑全部证据。
- 派工单：`C:/Users/guoli/AndroidStudioProjects/_zd-private/docs/派工单-第1484批-EvoLedger查重fail-closed.md`（只读，未改）。
- 边界：只交付本地分支，不 push、不 merge、不改 main/tag/冻结、不删其它工作树、不动私有账本；只改 Kotlin/测试/报告，未改 Rust、jniLibs、PROVENANCE、版本号、依赖、UI、审批/驳回/事务语义、`EvoProposal` 字段。
- **DONE 只表示本单计划工作真实完成，不代表 776／整网／生产已验。**

## 一、1511 已修部分与本次剩余缺口

1511 已在 `EvoLedger.kt` 建立 `EvoReadResult<out T>` 三态（`Success`／`ReadFailed`／`Malformed`），`readLinesResult` 是唯一读盘入口（文件不存在⇒`Success(emptyList())`；`readGate` 拒绝、非普通文件、IOException⇒`ReadFailed`；坏 JSON／截断行⇒`Malformed(badLines,error)`，见 `EvoLedger.kt:17-43,180-224`），旧 `readLines()` 读失败抛 `EvoLedgerReadException`（`:232-236`）。原始工单「读失败→emptyList」已不成立，本单未重做读三态与 UI 错误卡。

1511 之后仍有三处 fail-open 缺口，本单逐一收口：

| 缺口（原位置） | 原行为 | 1484 收口 |
| --- | --- | --- |
| `EvoLedger.hasProposal()`（原 `:99`）与 `EvoService.submitLocked()`（原 `:158`） | 直接 `proposals().any{}`，读失败/坏行抛 `EvoLedgerReadException` 裸穿 `submit` | `submitLocked` 开头改走三态 `proposalIdCheck`，`UNKNOWN` 返回明确 `EvoSubmitResult` 失败，不裸抛 |
| `EvoService.proposalIdTaken()`（原 `:124-126`） | `runCatching{ ... }.getOrDefault(false)`，读失败静默成「未占用」 | 新增三态 `EvoGovernance.proposalIdCheck`，Boolean 兼容口只在 `ABSENT` 时 `false`，`EXISTS/UNKNOWN` 一律 `true` |
| `EvoProposalIdUniqueTest` 旧源码断言（原 `:190`、`:219-227`） | 钉死 `hasProposal` 旧签名与 Boolean 查重分支 | 升级为三态断言，未删测、未放宽无关断言 |

## 二、三态接口与 `file:line`

新增最小结果类型，全部 `internal`（硬规七）：

| 声明 | 位置 | 语义 |
| --- | --- | --- |
| `EvoProposalIdVerdict` | `EvoLedger.kt:52` | `EXISTS("确认存在")`／`ABSENT("确认不存在")`／`UNKNOWN("无法确认")` |
| `EvoProposalIdCheck(verdict, reason)` | `EvoLedger.kt:59` | 仅 `UNKNOWN` 带 `reason`（来自 1511 `uiText`，含文件名与错误定位） |
| `EvoLedger.proposalIdCheck(proposalId)` | `EvoLedger.kt:121-126` | 唯一查重真相源：`proposalsResult()` 为 `Success` ⇒ `EXISTS/ABSENT`；`Failure`（`ReadFailed`/`Malformed`）⇒ `UNKNOWN(reason)`，绝不降级为 `ABSENT` |
| `EvoLedger.hasProposal(proposalId)` | `EvoLedger.kt:115` | 保留旧 Boolean 兼容口；读失败仍抛 `EvoLedgerReadException`，但 `submit` 与治理口不再调用它 |
| `EvoGovernance.proposalIdCheck(rootPath, proposalId)` | `EvoService.kt:131-137` | 三态只读口；路径/ID 空 ⇒ `UNKNOWN`；`EvoLedger` 异常 ⇒ `UNKNOWN` 带异常类名与消息；不写盘 |
| `EvoProposalReadPort.check(rootPath, proposalId)` | `EvoProposalReadPort.kt:15-16` | Sim 侧中性三态口，只传 `String` 路径转发 `EvoGovernance.proposalIdCheck`（守 `SimSourceAssert` 禁字闸） |
| `EvoSubmitFail.LEDGER_UNREADABLE` | `EvoService.kt:42` | `"提案账读取失败或格式异常，无法确认提案 ID 唯一性，已拒绝提交（可重试）"` |
| `EvoSubmitResult.failDetail: String? = null` | `EvoService.kt:34` | 仅 `LEDGER_UNREADABLE` 时非空，透出 1511 读失败 `uiText`；带默认值故旧构造调用兼容 |

## 三、`submit` 拒绝路径

`EvoService.submitLocked`（`EvoService.kt:176-191`）开头在 `EvoGuard.violations(proposal)`、双审、任何 `save()` 之前执行 `val (dedupe, dedupeReason) = ledger.proposalIdCheck(proposal.id)`：

1. `EXISTS` ⇒ `EvoSubmitResult(DUPLICATE, null, emptyList(), emptyList(), 0, EvoSubmitFail.DUPLICATE_ID)`（1463 既有行为不变）；
2. `UNKNOWN` ⇒ `EvoSubmitResult(UNSAVED, null, emptyList(), emptyList(), 0, EvoSubmitFail.LEDGER_UNREADABLE, dedupeReason)`；不写任何新行、不吞异常、不裸抛异常、不进硬闸/双审；
3. `ABSENT`（含提案账文件不存在）⇒ 正常继续提交。

## 四、旧 Boolean 口兼容策略

保留 `EvoGovernance.proposalIdTaken(rootPath, proposalId): Boolean`（`EvoService.kt:144-147`）、`EvoProposalReadPort.taken`（`:22-23`）、`SimStep.evoProposalIdTaken`（`SimStep.kt:1160`）与 `WorldModel.evoProposalIdTaken`（`WorldModel.kt:499`）的**原签名**，既有调用与 UI 零改动；内部改为 fail-closed：`ABSENT -> false`，`EXISTS/UNKNOWN -> true`（不把「无法确认」当「未占用」放行）；路径空或 ID 空仍保持 1463 哨兵语义 `false`（不造默认占用）。`SimStep.kt:1159`／`WorldModel.kt:498` KDoc 同步新语义。

## 五、测试与门禁读数（证据等级：①真跑）

环境变量 `JAVA_HOME=D:/Program Files/Android/Android Studio1/jbr`、`--offline --no-parallel`、隔离 daemon 注册表 `C:/tmp/1484-daemons`；跨树构建锁 `slot 2` 取放成对。

| 门禁 | 本次读数 |
| --- | --- |
| 定向单测（最终基线上、变异还原后） | `BUILD SUCCESSFUL in 2m 45s`；`app/build/test-results/testDebugUnitTest/` 18 XML、**104 tests / 0 failures / 0 errors / 0 skipped**（mtime `2027-01-01 00:11:32`）；含新 `EvoDedupeFailClosedTest` 6/6、`EvoProposalIdUniqueTest` 4/4、`EvoApprovalReadFailureTest` 6/6、`SimSourceAssertTest` 12/12、`LoopWorldModelWireTest` 4/4、`LoopSurfaceTest` 8/8 |
| 全量单测（最终基线、清 `app/build/tmp` 后 `cleanTestDebugUnitTest :app:testDebugUnitTest`） | `BUILD SUCCESSFUL in 35m 25s`；**1888 XML / 20232 tests / 0 failures / 0 errors / 8 skipped**（XML mtime `2026-12-31 21:51:27–30`；全量之后仅对 `EvoProposalReadPort.kt:5` 改了一行注释，并已重跑定向绿复验） |
| detekt | `detekt-cli 1.23.8` 常规报告 + `--wall` rc=0；`tools/check-detekt-budget.py` **179/179**（预算 179，引擎 136/136，冻结 UI 43/44），rc=0，无新增；最终态复核仍 179/179 |
| Android lint | `:app:lintDebug` `BUILD SUCCESSFUL in 31m 56s`；`tools/check-lint-budget.py` **total=0 errors=0 warnings=0 infos=0**（0/0，无压制、基线未抬高） |
| test-temp 水位 | `tools/check-test-temp.py` **296 ≤ 315 PASS**（单轮口径） |
| 静态闸 | `check-public-surface.py` 27/27·28/28、`check-entry-coverage.py` 1342/1307、`check-dep-direction.py` 红 0、`check-evo-anchor-wiring.py` 17 域绿、`check-license-policy.py` 绿、`check-law-gates.py` 绿、`check-detekt-no-baseline.py` 绿，全 rc=0 |
| 变异自检 | 6 刀 fail-open 回归全部红且逐字节还原（sha256 校验）：`M1 submit 忽略 UNKNOWN` 3/3、`M2 ledger Failure 当 ABSENT` 3/3、`M3 Boolean 口 fail-open` 2/2、`M4 UNKNOWN 报 DUPLICATE_ID` 3/3、`M5 丢 failDetail` 3/3、`M6 Malformed 丢成 Success` 1/1；全部精确命中预期用例名 |

新测试 `EvoDedupeFailClosedTest.kt` 6 例覆盖：三态判定与 1463 兼容哨兵、读盘闸 false、同名目录顶替的真 I/O 失败、坏行 `Malformed(badLines=2)`、提案账不存在可正常提交与正常去重、硬规七全 `internal`；三类不可确认场景均断言 `UNSAVED + LEDGER_UNREADABLE + failDetail`、双审结论为 null、四本账逐行不变，并断言中性口/门面 fail-closed。旧 `EvoProposalIdUniqueTest` 的 W1/R5 源码断言已升级为三态合同断言。

## 六、未做边界

- 未改审批/驳回/事务语义（1469/1510/1511/1522）、未改 UI、未改 `EvoProposal` 字段、未扩大到 1406 SNN/EvoParam/grader、未碰 1510 中间态与 1511 读三态主体。
- `EvoSubmitResult` 仅新增带默认值的 `failDetail`；`EvoSubmitFail.LEDGER_UNREADABLE` 是可重试提示，未提供自动回滚/自动重试机制，由调用方重试。
- 三态只读口 `EvoGovernance.proposalIdCheck`／`EvoProposalReadPort.check` 已就位，但 SimStep/WorldModel 门面仍只暴露 1463 Boolean 兼容口，未新增门面三态方法（不改 UI/调用面）。
- 未跑 release 编译、真机/模拟器 UI、APK 打包安装；作者之外独立复审后再谈合入。

---

**验收备注（蓝总管，2027-01-01）**：合前 `origin/main=6ffc4e5be`（含 1532/1533/1534/1406/1482/1483/1478/1480）；交付树原基线 `b94a6b3e5`，验收 rebase 到 `6ffc4e5be`（零冲突）。链：`ccbb71962`（fix，rebase 前 `7e3bda114`）→`11ecfad46`（docs，rebase 前 `4c18ea8f9`）→本验收 docs 提交另记。README 追加节中 1484 只有 1 行，验收就地追加后缀。报告首行已是 `DONE`，原文按其基线 `b94a6b3e5` 的读数、行号留原文，以下为验收终态。

**验收读数（最终树 `11ecfad46`，含 `testDebugUnitTest`／`detektWall`／`detektReport`／`lintDebug`／`compileReleaseKotlin`）**：**rc=0，BUILD SUCCESSFUL in 50m 58s**（3059 秒）。全量 **1893 份 XML／20281 例／0 失败／0 错误／8 跳**（新 XML mtime 2027-01-01 06:22:51–06:22:53）；新测 `EvoDedupeFailClosedTest` **6/6**、旧 `EvoProposalIdUniqueTest` 4/4、`EvoApprovalReadFailureTest` 6/6、`EvoPlasticitySubmitTest` 11/11、`EvoRankEvalTest` 4/4、`SimSourceAssertTest` 12/12（均 0 红）；相对合前 main 的 1892/20275 增 1 套件／6 例。detekt **179/179**（引擎 136/136、冻结(UI) 43/44，check-detekt-budget rc=0）；lint **0 错误／0 警告**（lint-results-debug.xml mtime 2027-01-01 06:47:46；check-lint-budget rc=0，无压制、基线未抬高）；**release 编译绿**（作者未跑，验收补跑）；临时目录水位 **296 ≤ 315**（check-test-temp --strict，ci 模式）；静态闸 15 项（含 check-evo-anchor-wiring）＋`check-entry-coverage --strict`（1342/1307）＋`entry-coverage-ledger --check`＋`wiring-report --check`＋`git diff --check` 全 rc=0；`git status` clean、HEAD `11ecfad46`；相对合前 main 9 件 ＋407−19。

**验收结论**：通过，合入 main；无生产／测试验收修（仅验收 docs＋README 后缀）。

**边界登记（复核确认）**：
1. 本单只收口查重 fail-closed：三态 `EvoProposalIdVerdict`（EXISTS／ABSENT／UNKNOWN）、`EvoLedger.proposalIdCheck` 复用 1511 `EvoReadResult`、`submitLocked` 在硬闸／双审／写盘前对 `UNKNOWN` 返回 `UNSAVED + LEDGER_UNREADABLE + failDetail`；`EXISTS` 保留 `DUPLICATE_ID`，`ABSENT` 正常提交；旧 Boolean 兼容口仅 `ABSENT` 返回 false（路径/ID 空仍 false 哨兵）。
2. 未改审批／驳回／事务语义（1469/1510/1511/1522）、未改 UI、未改 `EvoProposal` 字段、未扩大到 1406 SNN／EvoParam／grader。
3. `LEDGER_UNREADABLE` 为可重试提示，无自动重试／自动回滚机制；`SimStep`／`WorldModel` 门面仍只暴露 1463 Boolean 兼容口，未新增门面三态方法；`EvoGovernance.proposalIdCheck`／`EvoProposalReadPort.check` 三态口已就位。
4. 作者 6 刀变异我未复演（按其报告与逐字节还原记录登记）；真机/模拟器/UI、APK 打包安装未验；`DONE` 仅表示本单计划工作完成，不代表 776／整网／生产已验。
5. 验收时 main 已包含 1406 对 EvoService 等的改动，rebase 零冲突，最终树全链已覆盖合后集成（含 1406 的 EvoRankEvalTest/EvoPlasticitySubmitTest 均绿）。
