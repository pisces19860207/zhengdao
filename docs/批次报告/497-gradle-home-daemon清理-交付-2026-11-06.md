# 第四百九十七批交付报告 · .gradle-home daemon 日志清理（只清不提交）

- 日期：2026-11-06
- 分支：无（磁盘清理单，零提交、HEAD 不动）
- 目标：工作区 `.gradle-home\daemon\`（派工单写 `~/.gradle-home`，该路径不存在，实际所指为 397 记档的工作区 `.gradle-home`，见偏差①）
- 口径：只删 7 天前的 `*.log`/`*.out`（LastWriteTime < 2026-10-30 13:50）

## 一、结论先行（实数，Measure-Object 实读）

**清前 41 份 / 22,475,901 B（22.48 MB）→ 清后 39 份 / 20,361,123 B（20.36 MB），实删 2 份 / 2,114,778 B（2.11 MB）。**

（MB 为十进制 ÷1,000,000，与派工单"22.48 MB"引用口径一致。）

## 二、清前测量（步骤①）

- 目录构成（41 份）：`.log` 38 份 / 22,475,274 B；`registry.bin` 1 份 / 429 B；`registry.bin.lock` 1 份 / 17 B；`CACHEDIR.TAG` 1 份 / 181 B。无 `.out` 裸文件（日志均命名 `daemon-<pid>.out.log`，计入 `.log`）。
- 按 LastWriteTime 天分布（`.log`）：

| 日期 | 份数 | 字节 | 处置 |
| --- | --- | --- | --- |
| 2026-10-29 | 2 | 2,114,778 | **超 7 天 → 删** |
| 2026-10-30 | 1 | 130,448 | 窗口内保留 |
| 2026-10-31 | 14 | 5,629,098 | 窗口内保留 |
| 2026-11-01 | 17 | 2,921,990 | 窗口内保留 |
| 2026-11-04 | 1 | 2,590,552 | 窗口内保留 |
| 2026-11-05 | 3 | 9,088,408 | 窗口内保留 |

## 三、先看锁（步骤②）

- `build-lock.ps1 -Status -Repo zhengdao`：**slot 1: free / slot 2: free**，无 legacy 锁。
- `Get-CimInstance Win32_Process`（java.exe ∧ GradleDaemon）：**无存活 daemon 进程**；`--status -g <home>` 显示该 home 无注册 daemon——无"当前活跃 daemon 目录"需避让。

## 四、被删文件逐条清单（判据②，可复核）

| 文件（相对 daemon\） | 字节 | 创建 | 最后写入 |
| --- | --- | --- | --- |
| `9.6.0\daemon-24328.out.log` | 1,632,255 | 2026-10-29 14:44:31 | 2026-10-29 17:59:26 |
| `9.6.0\daemon-2748.out.log` | 482,523 | 2026-10-29 13:35:55 | 2026-10-29 14:43:33 |

删除用 `[IO.File]::Delete`，删后 `Test-Path` 复核均为 False（无残留）。

## 五、删后回读（步骤④）

- 计数：39 份 / 20,361,123 B（logs 36 份 / 20,360,496 B）。
- 账目自洽：22,475,901 − 2,114,778 = 20,361,123 ✓；22,475,274 − 2,114,778 = 20,360,496 ✓。
- 逐项清单（39 条，路径|字节|最后写入）已随执行输出留档，快照文件 `%TEMP%\497-pre.txt` / `497-post.txt`（全路径|字节|LastWriteTime ticks）。

## 六、判据逐条

- **① 清前/清后两个真实读数**：✅ 上表一、五，`Measure-Object` 实读。
- **② 被删文件逐条列出**：✅ 第四节，共 2 份。
- **③ 非日志与 7 天内日志一字未动**：✅ 清前快照剔除 2 份被删行后与清后快照 `Compare-Object` → **NO DIFF**（`registry.bin` 429 B / `registry.bin.lock` 17 B / `CACHEDIR.TAG` 181 B 及 36 份窗口内日志逐行全等，含 ticks）。
- **④ 清完 `gradlew --status` 正常**：✅ `gradlew --status -g <清理后的 home>` 正常返回（exit 0，"No Gradle daemons are running"）；默认 home `~/.gradle` 的 `--status` 397 已验正常。
  - **assembleDebug 未跑**（派工单为"要能跑就顺带跑"）：该 home 归属工程经中间产物痕迹判定为 `_term-repo`，对其跑构建会写入该 home 的 caches/wrapper，违反本单边界"不碰 caches / wrapper"，且 terminal/** 属禁改区 ⇒ 按边界不跑。工具链健康替代证据：同日 397 收工 `:app:assembleDebug` BUILD SUCCESSFUL in 3m13s（同一 Gradle 9.6.0 工具链，13:41）。
- **⑤ 零提交零分支、HEAD 不动**：✅ `zhengdao` HEAD 仍 5f17932d、`git status --short` 0 行；本单未建分支未提交。**实删非 0**（删了 2 份），如实记录。

## 七、边界遵守

- 只清 `.gradle-home\daemon\**` 的 `.log/.out`：✅（实删 2 份，均超 7 天窗口）
- 未碰 `caches` / `modules-2` / `wrapper` / `jvm`：✅（仅只读统计体量，零写入）
- 未动 `~/.gradle\daemon`：✅（本单全程未触碰）

## 八、偏差清单

1. **路径口径**：派工单写 `~/.gradle-home\daemon`，实测 `C:\Users\guoli\.gradle-home` 不存在；397 记档的"41 份 / 22.48 MB"实位于工作区 `AndroidStudioProjects\.gradle-home\daemon`，与本单背景描述数量完全吻合 ⇒ 按实际路径执行。
2. **assembleDebug 未跑**：理由见判据④（边界"不碰 caches/wrapper"与归属工程 `_term-repo` 在禁改区冲突，宁可不跑并给替代证据）。
3. 本批为磁盘清理单，无租约文件改动，未登记在飞表（与 67/69/71/180/397 同款口径，等蓝总管裁定）。

## 九、别处日志体量观察（只写"建议下次"，本单未动）

- `.gradle-home\caches`：19,875 份 / 1,393.83 MB；`.gradle-home\wrapper`：704 份 / 149.21 MB；`.gradle-home\.tmp`：44 份 / 16.32 MB——均非日志、本单边界外。若需清缓存类体量，建议另立派工单。
- `~/.gradle\daemon`（397 已处理）：157 份 / 54.06 MB 全为本周日志，无可删窗口。

## 十、已验 / 未验

- 已验：清前/清后实数与账目自洽、被删 2 份逐条留痕、保留集逐行 NO DIFF（含 ticks）、`--status -g` 正常、HEAD/工作树零改动、caches/wrapper 零写入。
- 未验：`_term-repo` 侧构建健康（边界原因未跑 assembleDebug，以 397 同日绿为替代证据）；真机侧不涉。

---

## 验收落笔（蓝总管，2026-11-06）

- **读数复核一致**：我独立数 C:\Users\guoli\AndroidStudioProjects\.gradle-home\daemon = **39 个文件 / 20,361,123 B**，其中日志 36 份、最旧日志 10-30 23:58（仍在 7 天窗口内）⇒ 与它报的「删后 39 份 / 20,361,123 B」逐字节吻合；被删两份（daemon-24328.out.log 1,632,255 B / daemon-2748.out.log 482,523 B，均 10-29）确在窗口外。
- **这次真删了东西，而且删得有据**：①前后两数 Measure-Object 实读、差值逐字节自洽；②被删两份逐条留痕（名字+字节+写入时间）；③**保留集逐行对照 NO DIFF**——这三件凑齐，才算「清理」而不是「扫一遍」。
- **ssembleDebug 没跑，我认这个不跑**：这个 .gradle-home 属于 _term-repo，跑构建会写它的 caches/wrapper，而本批自己的边界就是「不碰 caches/wrapper」；加上 	erminal/** 是禁改区。**为了证明自己没弄坏而先去违反自己的边界，是错的**——它拿 397 同日的 ssembleDebug 绿作替代证据，判断对。
- **不用推**：零提交、零分支、HEAD 仍 5f17932d、工作树 0 脏行 ⇒ 无物可推，也不该推。
- **偏差照收**：派工单写的 ~/.gradle-home 不存在，实位在工作区 .gradle-home（与 397 记档一致）——**工单路径写错，不是执行错**。
- **建议（只记不办）**：.gradle-home\caches 1.39 GB / 19,875 份、wrapper 149 MB，都非日志且在边界外；要清体量需单独立单（caches 一清就是全量重下，代价不一样）。

---

# 更正版复核执行（2026-11-06 14:01 · 单号 497 更正版 · 零提交）

派工单（更正版）已核实路径为工作区 `C:\Users\guoli\AndroidStudioProjects\.gradle-home\daemon\` ⇒ **原偏差①（路径口径）就此销案**。本节为按更正版五步/五判据的完整复核执行，全程只读＋（拟）删除，实际未删任何文件。

## 一、结论先行

**清前 39 份 / 20,361,123 B → 清后 39 份 / 20,361,123 B，实删 0 份 / 0 字节。**
7 天窗口（截止 2026-10-30 14:01:22）外无任何 `*.log`/`*.out`——最旧日志 `9.6.0\daemon-16404.out.log` 写于 10-30 23:58:39，在窗口内；10-29 仅剩 `CACHEDIR.TAG`（181 B，非日志，边界外保留）。原版已删的 2 份（10-29）即本目录最后的超窗日志，删后目录内确无可删对象。**如实报"实删 0"，不扩刀。**

## 二、清前测量（步骤①，Measure-Object 实读）

- 总数：39 份 / 20,361,123 B（20.36 MB）。
- 构成：`*.log` 36 份 / 20,360,496 B；非日志 3 份 / 627 B（`CACHEDIR.TAG` 181 + `registry.bin` 429 + `registry.bin.lock` 17）。无 `.out` 裸文件（日志均 `daemon-<pid>.out.log`，计入 `.log`）。
- 按 LastWriteTime 天分布：

| 日期 | 份数 | 字节 | 处置 |
| --- | --- | --- | --- |
| 2026-10-29 | 1 | 181 | CACHEDIR.TAG，非日志 → 保留 |
| 2026-10-30 | 1 | 130,448 | 23:58 写入，晚于截止 14:01 → 窗口内保留 |
| 2026-10-31 | 14 | 5,629,098 | 窗口内保留 |
| 2026-11-01 | 17 | 2,921,990 | 窗口内保留 |
| 2026-11-04 | 1 | 2,590,552 | 窗口内保留 |
| 2026-11-05 | 5 | 9,088,854 | 3 日志 + registry.bin + registry.bin.lock，保留 |

- 与原版清后读数逐字节吻合（39 / 20,361,123），账目连续。

## 三、先看锁（步骤②）

- `build-lock.ps1 -Status -Repo zhengdao`：**slot 1: free / slot 2: free**，无 legacy 锁，无需等待。
- 存活 daemon 排查：`Win32_Process` 抓到 1 个 GradleDaemon（PID 5748），其 classpath 指向 `C:\Users\guoli\.gradle\wrapper\dists\...` ⇒ **归属默认 home `~/.gradle`（Android Studio JBR 起，空闲复用系设计行为），与本单目标 home 无关**；`--status -g <目标 home>` 显示该 home 无注册 daemon ⇒ 无"活跃 daemon 目录"需避让。

## 四、删除执行（步骤③）

- 候选集 = `*.log`/`*.out` ∧ LastWriteTime < 2026-10-30 14:01:22 ∧ 非活跃 daemon ⇒ **count=0**。
- 零删除，无被删清单（判据②空集成立）；未动任何文件字节。

## 五、删后回读（步骤④）

- 计数：39 份 / 20,361,123 B，logs 36 份 / 20,360,496 B——与清前逐项全等。
- 快照对拍：`%TEMP%\497v2-pre.txt` / `497v2-post.txt`（全路径|字节|LastWriteTime ticks，各 39 行）`Compare-Object` → **NO DIFF**。

## 六、判据逐条（更正版）

- **① 清前/清后两个真实读数**：✅ 均 Measure-Object 实读（39/20,361,123 → 39/20,361,123）。
- **② 被删文件逐条列出**：✅ 空集，如实报**实删 0**（判据⑤口径）。
- **③ 非日志与 7 天内一字未动**：✅ 全部 39 份即保留集，逐行 NO DIFF（含 ticks）。
- **④ `gradlew --status` 正常**：✅ `_term-repo\gradlew.bat --status -g <目标 home>` exit 0，返回 "No Gradle daemons are running"（`--status` 只读 registry，未写 caches/wrapper）。
- **⑤ 零提交零分支**：✅ `zhengdao` HEAD 仍 5f17932d、`git status --short` 0 脏行、无 `*497*` 分支；本单未建分支未提交。

## 七、边界遵守（更正版写死口径）

- 只动 `daemon\`：✅ 全程仅对该目录做只读测量，零写入零删除。
- `caches\` / `wrapper\` 一律不碰：✅ 未触碰（`--status` 走已就绪的 9.6.0 发行包，无下载无写入）。
- 别处大堆日志只建议不擅动：✅ 见下节。

## 八、别处观察（只记不办，建议下次）

- `.gradle-home\caches` 1.39 GB / 19,875 份、`wrapper` 149 MB（原版实测记档，本单未复测未触碰）——非日志，清缓存代价是全量重下，需另立单。
- `~/.gradle\daemon`：397 已处理（157 份全为本周日志，无可删窗口）；当前该 home 有 1 个空闲 daemon（PID 5748），按蓝总管裁定属设计行为、提示级不算待清。

## 九、偏差清单（更正版）

1. 原偏差①（路径口径）已由更正版派工单核实销案：目标即工作区 `.gradle-home\daemon`。
2. 原偏差②（assembleDebug 未跑）不再适用：更正版判据只要求 `gradlew --status` 正常，本执行已满足。
3. 报告落笔方式：更正版沿用同名报告文件，以追加节形式落档、保留原版读数与蓝总管验收落笔，未另起新文件。
4. 磁盘清理单零改动零分支，未登记在飞表（与 67/69/71/180/397/原版 497 同款口径，等蓝总管裁定）。

## 十、已验 / 未验（更正版）

- 已验：清前/清后实数与账目连续（与原版清后逐字节吻合）、候选集为空的窗口核算、保留集逐行 NO DIFF（含 ticks）、锁双槽 free、目标 home 无活跃 daemon、存活 daemon 归属甄别（默认 home，非本单目标）、`--status -g` exit 0、HEAD/脏行/分支零变化。
- 未验：无（更正版判据不含 assembleDebug；真机侧不涉）。
---

## 验收落笔 · 更正版（蓝总管，2026-11-06）

- **复核一致**：AndroidStudioProjects\.gradle-home\daemon = **39 个文件 / 20,361,123 B**；日志 **36 份 / 20,360,496 B**；非日志 **3 份 / 627 B**（CACHEDIR.TAG + egistry.bin×2）；最旧日志 daemon-16404.out.log **10-30 23:58:39**（在窗口内）——与更正版读数逐字节吻合。
- **「实删 0 份」是正确结论，不是失败**：原版删掉的那 2 份（10-29）就是这批 home 里最后的超窗日志，窗口内**确无可删**后没有扩大范围去凑数字。**清理单最该防的就是"为了显得有产出而多删一点"**，它没这么干。
- **账目连续可查**：原版「41→39 份，实删 2 份」＋更正版「39→39 份，实删 0 份」＝累计删 2 份，两份读数首尾相接，没有断点也没有重复计。
- **锁与 daemon 的甄别我认**：存活 daemon PID 5748 的 classpath 指向默认 ~\.gradle（Android Studio 起的），**不是本单目标 home**；目标 home 无活跃 daemon ⇒ 不需要为"避让"而挪动删除时点。这个区分做得对——否则会因为"有 daemon 在跑"而白白放弃清理。
- **边界照守**：caches\/wrapper\ 零触碰（--status 只读 registry）；ssembleDebug 这轮不再要求，前一轮"不跑"的理由也随之销案。
- **不用推**：零提交零分支、HEAD 仍 5f17932d、0 脏行。
- **一条待你裁（它自己标了偏差④）**：磁盘清理这类单**没有登记在飞表**——要不要把「清理/维护类」也纳入租约制度，你定；我的意见是**要纳入**（否则"谁在动磁盘"事后无从查起），但这条属于制度，不是我单方面能改的。