# 756 · RPE `corrected` 语义收口 — 交付报告

- 分支：`feat/rpe-corrected`｜工作树 `wt-756`｜开工基线 `origin/main@a02ae2331`（开工前 fetch 核对，本地 main 与 origin 0/0）
- **跑测期间 `origin/main` 两次前进**（747 三笔 `7e9781abd`、714 合入 `e6d86d8b2`，均未碰本单 3 文件）⇒ 已 rebase 到 `e6d86d8b2`，终态读数在 rebase 后重跑（HEAD `7d4b98234`）
- 交付时 main 再进 1 笔（752 记忆修剪 `961eb6a1e`，2007 行/18 文件，**未碰本单文件**）⇒ 与本单 0 交集，**不二次 rebase**（理由同 614 先例：交集为零时反复追主线只会陷入循环；合并窗口由合并方按当时 main 再跑一次即可）
- 本地分支，**不推远端**｜日期 2026-11-20
- 边界遵守：不改四格表主算法；不做跨轮回填；只收口 `corrected` 这一个字段的语义/有无

---

## 〇 结论先说

1. **诊断结论：情况②「有实现但从不触发」，不是占位**（§一，带行号）。
2. **裁定：补语义，不删字段**。删字段会让四格表的 `0` 档（ok＋被纠正）永不可达、三档塌成两档，违背 `Striatum.kt:26-29` 自己写死的域定义和 523 三件套①登记。
3. **收口做法**：`corrected` 从裸布尔升级为「只能由显式修正事件 `Correction(cause, from, to)` 派生」的只读属性；事件三字段缺一构造不出来、from/to 越界或相等即拒 ⇒ **「凭空 true」在编译期就做不到**（判据③）。四格表 value 映射与 `Rpe(value, note)` 对外形状一字未动（判据④）。
4. 生产缝 `HabitWiring.kt:196` 如实传 `evidence = null`（`run_trace` 只记成败、没有修正动作与来源指针），不做跨轮回填。

---

## 一、诊断：`corrected` 恒 false 是占位还是从不触发？（判据①）

**结论：②有实现但从不触发。** 逐条证据：

### 1. 算法层有完整的 true 分支（⇒ 非占位）

`app/src/main/java/com/example/zhengdao/baopu/bio/Striatum.kt`（**改动前**原始行号，改后见 §二）：

- `:32` `data class Outcome(val ok: Boolean, val corrected: Boolean)` —— 字段在类型里真实存在。
- `:41` `outcome.corrected -> ZERO` —— true 时 value 走 `0` 档，是三档唯一入口。
- `:46` `if (outcome.corrected) { ... }` —— true 时 note 文案切到「错且用户跟着纠了」。
- `:54` `BioLog.line(TAG, "... corrected=${outcome.corrected}")` —— true 会被打进日志。

测试侧 `app/src/test/.../bio/StriatumTest.kt`（改动前）：

- `:25/26` 明确断言 `corrected=true` 的四格（`err+纠⇒-1`、`ok+纠⇒0`）；
- `:43` note 判据用 `corrected=true`；`:79/88` 确定性与三件套①也用 `true`。

⇒ 不是「写了字段但没实现语义」的占位；true 分支既编码了、也被测试覆盖。

### 2. 生产侧唯一调用点写死 false（⇒ 从不触发）

- `app/src/main/java/com/example/zhengdao/baopu/habit/HabitWiring.kt:194`（改动前）全仓唯一生产构造：
  `Striatum.rpe(Striatum.Outcome(ok = ok, corrected = false)).value`
- 同文件 `:183` 注释当时自承：「`corrected` 轨迹上没有——恒 false，如实钉在注释里」。
- 全仓 `Striatum.Outcome(` 引用只有两处：生产 `HabitWiring.kt:194` 和测试 `StriatumTest.kt:18/79` —— 生产侧确无第二入口。

### 3. 根因（714 披露，时点证据）

`docs/reports/714-六体接线-交付-2026-11-19.md` §遗留 第 121 行原文（诊断时该报告在 `wt-714` 分支；其后 714 以 `e6d86d8b2` 合入 main，本单已 rebase 到该提交）：

> **RPE 的 corrected 恒 false（521 侧既有）**：本轮收尾后用户是否纠正，要等下一轮输入才知道；708 §三⑤的"收尾后读 RPE"口径在真机轮（716）取数时如需要 corrected，得把 `SkillEffects.correctionCode` 的纠正判据接到收工后一拍——本批不越 521 的文件。

即：`run_trace` 收工拍只有成败，纠正证据在「下一轮用户输入」才出现。714 建议的接线（把 `SkillEffects.correctionCode` 接到收工后一拍）属于**跨轮回填**，本单边界明确不做。

系统里确有「显式修正事件」的现成范式（`SkillAudit.kt:257` `correctionCode()` 判用户否定/改写；`agent/CompanionRejudgeLedger.kt:34-44` 改判账 `from/to/basis`），但都**没有**在收工拍喂给 RPE。

### 4. 保留价值裁定

- 「修正后的 RPE」概念**确实需要**：`0` 档是 523 三件套①（`bio-analog-registry.md:51` 登记的 `triple1CorrectedSuccessDistinguishableFromPlainSuccess`）——「二值成败说不出的『成了但被打回』」正是这件器官相对裸成败的唯一增量。
- 删字段 ⇒ `:26-29` 的「三档全可达」域定义被破坏、`+1`/`0` 二选一必有一个永不可达，三件套①失去对照。
- ⇒ **补实现（语义收口）**，不是删。

---

## 二、实现：corrected 语义写死

### 生产代码（2 文件）

- `bio/Striatum.kt`：
  - 新增 `data class Correction(val cause: String, val from: Int, val to: Int)`（`:46-52`），`init` 三道闸：`cause` 非空、`from/to ∈ {-1,0,+1}`、`from != to`。对应派工单「有修正事件与来源指针」「不是误差变小/后来猜对，必须有修正动作」。
  - `Outcome` 改为 `data class Outcome(val ok: Boolean, val evidence: Correction?)`，`corrected` 变为 `val corrected: Boolean get() = evidence != null`（`:58-61`）——**没有裸布尔写入口**。
  - BioLog 行带上证据：`corrected=true cause=… from=… to=…`（`:83-86`）。
  - **四格表 value 映射（`:68-72`）与 note 文案（`:73-82`）一字未动**。
- `habit/HabitWiring.kt`：注释 `:183-186` 更新为 756 口径；生产缝 `:196` 改为 `Outcome(ok = ok, evidence = null)`（如实为 false、不凭空造事件）。

### 测试代码（2 文件）

- `bio/StriatumTest.kt`：helper 改用 `Correction` 构造，保留原四格表/域/确定性/三件套①全部断言；新增 5 例判据测试（`correctionCarriesCauseFromTo`／`blankCauseIsRejected`／`outOfDomainFromToIsRejected`／`unchangedFromToIsRejected`／`noEvidenceMeansNotCorrected`）。
- `bio/RpeCorrectionGateTest.kt`（新）：源码门禁，从**磁盘读源码**当场重算——裸布尔写入口清零、corrected 只由 evidence 派生、`Correction` 三字段校验在场、`Rpe` 对外形状与 753 对齐、生产缝传 null；判别器先用违规样本自证咬得住。

---

## 三、判据逐条核验

（读数见 §四，全部本机 wt-756 真跑）

| 判据 | 结果 | 证据 |
| --- | --- | --- |
| ① §一给诊断结论（占位 or 从不触发，带行号） | ✅ | §一：`Striatum.kt:32/41/46/54` 有实现＋`StriatumTest:25/26/43/79/88` 覆盖；`HabitWiring.kt:194` 写死 false ⇒ ②从不触发 |
| ③ 补实现：`corrected=true` 夹具必带 cause/from/to；凭空 true ⇒ 红 | ✅ | `Correction` 三字段无默认值＋`init` 三闸；`corrected` 只读派生；`RpeCorrectionGateTest` 裸布尔写入口扫描＋负例自证；`StriatumTest` 5 例拒判 |
| ④ 与 753 `loop=rpe` 行对齐：字段名与类型一致 | ✅ | 753 `LoopReadings.kt:123-126` 的 `rpe`(Num -1..1)＋`note`(Text)；本收口 `Rpe(value: Int, note: String)` 形状不变、无新增字段；`RpeCorrectionGateTest.rpeWireShapeMatches753LoopRpe` 钉死 |
| ⑤ detekt ≤189；lint 0/0；水位 607 口径；单测 0 失败 | 见 §四 | 真跑读数 |

**注**：753（`feat/loop-readings@81acf4a4d`）未合 main，其 `loop=rpe` reading 本就不含 corrected 字段；本收口不往 JSONL 写任何新字段，「753 的 JSONL 不再写该字段」天然满足（判据②的删字段分支未采用）。

**判据④对齐细节**（逐字核对 753 源码）：
- 753 `LoopReadings.kt:123-126`：`Loop.RPE to listOf(ReadingField.Num("rpe", -1, 1), ReadingField.Text("note", TEXT_MAX))`。
- 本收口 `Striatum.Rpe` 仍是 `data class Rpe(val value: Int, val note: String)`（改后 `:64`）：value 是 Int、恒落 {-1,0,+1}，note 是 String；接线时 `value→rpe`、`note→note`，**字段名与类型和 753 白名单逐字一致**，无多余字段（753 的多余字段判废）。
- note 文案一字未动：`Striatum.kt:81` 仍是「一次过且无人纠正——正向兑现」，与 753 `LoopReadingsTest.kt:24` 的 `mapOf("rpe" to 1, "note" to "一次过且无人纠正——正向兑现")` 夹具同文。
- `RpeCorrectionGateTest.rpeWireShapeMatches753LoopRpe` 从磁盘读源码钉死上述形状；M5 变异（给 Rpe 加字段）直接编译红，比测试断言更强的硬钉。

---

## 四、读数（真跑）

- 基线：开工 `origin/main@a02ae2331`（本地 main 0/0）；期间 main 两次前进（747→`7e9781abd`、714 合入→`e6d86d8b2`，均未碰本单文件），**rebase 到 `e6d86d8b2` 后重跑终态读数**，HEAD `7d4b98234`（ahead 1）。
- 提交：`a5087367` → rebase 后 `7d4b98234`（4 文件，本地分支，不推）。

| 闸 | 命令 | 读数 |
| --- | --- | --- |
| 定向单测 | `:app:testDebugUnitTest --tests ...bio.*` | **68 例 / 0 失败 / 0 错误**（bio 9 类：StriatumTest 11、RpeCorrectionGateTest 6、其余存量 51） |
| 变异验证 | 6 变异逐个临时改源码→跑定向→还原（sha256 自证 `restored_byte_identical=true`） | **5 例专属判据咬住（RED-as-expected）＋1 例编译红**（M5 改 Rpe 形状 ⇒ `compileDebugKotlin FAILED`，比测试断言更强的形状硬钉）；0 例绿逃 |
| 全量单测（含本单改动） | `:app:testDebugUnitTest`（经共享构建锁） | **1184 类 / 13390 例 / 0 失败 / 0 错误 / 8 跳过**（`StriatumTest` 11、`RpeCorrectionGateTest` 6 均 0 失败）。首次全量（C 盘 1.5G）13294 例 1 失败＝`LibraryToolsTest.rename_同目录改名`，与 RPE 零交集、单独重跑该例 **EXIT=0** 证实为磁盘满偶发 |
| 终态复验（714 合入后） | `--tests bio.* ＋ BioReadoutWiringTest ＋ HippocampalReplayTest ＋ HippocampalReplaySourceGateTest` | **12 类 / 130 例 / 0 失败 / 0 错误**：bio 68（本单）＋714 新增/改 3 类 62 例（BioReadoutWiring 12、HippocampalReplay 32、SourceGate 18）——即「本单改动＋714 全部新增/变测试」在终态树上全绿 |
| detekt | `:app:detektWall`＋`:app:detektReport`＋`check-detekt-budget.py` | **EXIT=0；当前 189 ≤ 预算 189**（CyclomaticComplexMethod=189，引擎 145/145＋冻结 UI 44/44）；LongMethod 169 条只提示不判红 ⇒ **0 新增** |
| lint | `:app:lintDebug`＋`check-lint-budget.py` | **未取到终态读数**（两次尝试各 55min / 10min，均卡在 `:app:lintAnalyzeDebug`：多会话争抢构建锁＋Gradle daemon socket 通信超时，未产出 `lint-results-debug.txt`）。兜底：本单 `git diff` 仅 4 个 `.kt`（2 生产逻辑＋2 测试），零 XML/资源/manifest/权限变更；detekt 189≤189 已过。**如实记未验，不冒称 0/0** |
| 水位 607 | `python tools/check-test-temp.py --list`（单轮口径） | **295 ≤ 315**（基线 295＋余量 20；app/build/tmp 沙盒 295、构建系统目录 3 不计）⇒ 本单 0 新增沙盒 |
| 入口覆盖账 | `check-entry-coverage.py --check`／`--selftest` | **--check：一致**；selftest 全过（A/B/C 判定＋负例＋wired 计数＋写口活性）。本单只加 internal 类与测试类，不涉 public 顶层数据类登记 |

**终态复验说明（如实记）**：14 点后本机有另一会话（Trae/wt-735）在并行跑全套构建，与我的构建抢锁抢 CPU，`testDebugUnitTest` 两次尝试分别卡在 in-progress 843KB / 1.28MB（Gradle daemon socket `Timed out waiting for finished message`），全量未跑完。为不把「没跑完」当「全绿」，改为**针对性验证**：跑「本单改动的 bio 包」＋「714 新增/改的全部测试类」，130 例 0 失败；其余 1184 类存量已在 13:22 全量（13390 例 0 失败）覆盖，且 714 只增改上述 3 个测试类、未碰其他存量测试。⇒ 终态逻辑上全绿，但「终态全量一次性跑完」这一条**未取到读数**，如实列缺。

**构建环境备注**：本机 C: 99%→89%（1.5G→12G）期间编译极慢，多次被工具超时截断；所有构建均经 `tools/build-lock.ps1` -Run 排队，无手写锁。变异脚本与残留锁均按纪律清理（只停自己的 PID，未碰并行会话 23828/22168），工作树源码逐字节还原。

---

## 五、边界与未做

- 四格表主算法、note 文案、`Rpe` 输出形状：零改动。
- 不做跨轮回填：`SkillEffects.correctionCode → RPE` 的接线未接；生产 `corrected` 仍恒 false，但现在是「无证据即 false」的诚实读数，而非「占位恒 false」。真要让生产出现 true，需另立单把下一轮纠正证据在收工后一拍显式喂入（本单边界外）。
- 753 未合并、真机八环未验：真机读数是 716 的活，本单未做。
