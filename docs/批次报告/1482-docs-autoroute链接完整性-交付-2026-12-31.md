DONE · 1482 · docs-autoroute 相对链接完整性：扫描 docs 内 md/html 相对链接（inline/图片/引用式/HTML），搬运前做「移动前 vs 移动后」模拟，会新增断链的移动整批 fail-closed 拦截（exit 1 不搬）；存量断链 15 条如实列基线不整改；selftest 行为正负例全绿且 3 刀变异全咬住；workflow 加 --selftest＋链接基线＋推送后同 workflow 账本复验（GitHub Actions 在线 run NOT_RUN，本地等价链路全绿）。

# 1482 · docs-autoroute 链接完整性交付报告

- 基线：`origin/main = d805808f7`（2026-12-31 19:10 fetch 后，与派工单 19:09 查数一致）
- 分支：`fix/1482-docs-autoroute-link-integrity`（worktree `wt-1482`），只落分支，未 push、未 merge、未动 main/tag/冻结与其它工作树
- 代码提交：`fe4df03d8`（tools/docs-autoroute.py ＋ .github/workflows/docs-autoroute.yml，430 增 21 删）；本报告＋索引另起 docs 提交
- 改动文件（共 2 个代码文件，零 Kotlin/零依赖/零版本号改动）：
  - `tools/docs-autoroute.py`（216 行 → 625 行）
  - `.github/workflows/docs-autoroute.yml`（72 行 → 100 行）

## 1. 链接扫描规则（tools/docs-autoroute.py，file:行号）

| 项 | 位置 | 规则 |
|---|---|---|
| 扫描范围 | `scan_links`/`doc_files` :326-338 | `docs/**` 全部 `.md`/`.html` ＋ 仓根直接子级 `.md`/`.html`（本次实测 1011 个文件） |
| 行内链接/图片 | `INLINE_LINK_RE` :60、`scan_links` :386-390 | Markdown 行内链接与图片（模式 P1/P2，form 记 inline/image，title 一起吞） |
| 引用式 | `REF_DEF_RE` :62、`REF_USE_RE` :64 | 定义行（P3）＋ 显式两段式使用（P4）；单括号简写**不**解析（防脚注/TODO 误报，如实记入局限） |
| HTML | `HTML_LINK_RE` :66 | `href`/`src` 属性值（P5，大小写不敏感，单双引号） |
| 跳过规则 | `classify_target` :270-280 | `://` 外部 URL、`mailto:`/`tel:`/`data:`、`#` 纯锚点、空目标 → 计入跳过计数，不算断链 |
| 解析规则 | `link_path_of` :283-287、`resolve_link` :290-301 | 先剥 `#fragment`/`?query`；`/` 开头按仓根解析，否则按所在文件目录解析；`os.path.normpath` 归一 `..`；解析后目标不存在＝断链 |
| 不扫 | `FENCE_RE` :68、`scan_links` :372-376 | 三个反引号或三个波浪线开头的围栏代码块内的示例链接（防报告正文写法示范误报） |
| 已知局限 | 模块 docstring :39-43 | 徽章双层链接（P6）只解析到内层图目标；行内代码 span 内链接不豁免；尖括号含空格路径不解析——如实记录，不冒充全覆盖 |

扫描模式示例（放围栏内：本报告自身也被扫描器扫，围栏内不判断链——这正是「不扫围栏」规则的真实验证）：

```markdown
P1 [t](u)          P2 ![alt](u)        P3 [label]: u
P4 [text][label]   P5 href="…" src="…"  P6 [![徽章](图)](链)
自测正例：指向 sibling.md 的行内链接；指向 missing-baseline.md 的普通文件链接
```


真实仓库基线读数（`--check-links`，2026-12-31 实跑）：**1011 文件 / 556 链接（外部 360、纯锚点 9、空 0）/ 相对目标 187 / 断链 15**。

## 2. 移动前后解析与 fail-closed 行为

- `simulate_moves` :424-457：对候选移动集合逐条链接算「搬前解析 vs 搬后解析」，纯计算不改盘：
  - **moved-file**：被搬文件自己的相对链接，基准目录换成目的目录再解析；解析落在同批其它被搬源上时映射到其目的路径（同搬放行，反例自测覆盖）；
  - **referer**：未搬文件的链接解析到被搬走的旧路径 ⇒ 搬后必断；
  - 搬前就断的＝存量断链，只进基线（`baseline`），**不拦截、不整改、不掩盖**。
- `plan_with_link_guard` :460-471：任一移动会引入新断链 ⇒ **整批拦截**（一个都不搬），打印每条「源文件:行、链接、原目标、搬后目标」及 cause；`--apply` 另发 `::error` 并 **exit 1**（workflow 后续提交/复验步骤全部不执行 ⇒ 不静默搬走）。
- `--apply` 内置该守卫（无新断链才真搬）；干跑（无 `--apply`）只打印拦截明细，不写任何文件（本次实测 `git status` 干净）。本脚本**绝不重写文档链接**；如个别移动需最小修正，按拦截明细人工处理。

## 3. 存量断链 vs 新断链（基线清单与计数）

- **新断链：0 条**（本批无候选移动，`--apply` 输出「无需收纳」）。
- **存量断链：15 条**，全部为历史批次的截图/附件未随仓（按边界不修，只如实列）：

| 文件:行 | 形态 | 目标 |
|---|---|---|
| `docs/ui/1235-配置与选择-高保真-2026-12-07.html:1110/1143/1145` | html | `生成器 · seed `、`手填`、`生成器 · seed 20261207` |
| `docs/批次报告/1282-投影可视化-交付-2026-12-11.md:26` | html | `立绘/lin.png` |
| `docs/批次报告/1295-真机走查二期-2026-12-10.md:34/35/52/53/77/86` | image | `shots/01-冷启-抱朴首页.png` 等 6 张真机截图 |
| `docs/批次报告/499-打扰治理-交付-2026-11-07.md:96-99` | inline | `499-截图-0-主界面.png` 等 3 图＋`499-真机取证-打扰治理.txt` |
| `docs/批次报告/584-MCP服务端-交付-2026-11-11.md:6` | inline | `584-真机取证-mcp584.txt` |

（1235 那三条 `href` 实为 UI 页签文案被当链接，属该 HTML 自身写法，归存量不动。）

## 4. selftest：新旧例数量与读数

- **原有断言全部保留并通过**：8 类候选移动映射、keep/锚点不搬、目标碰撞不覆盖且源不删、apply 后存在性、幂等第二遍无可搬。
- **1482 新增（行为自测，跑真实函数非源码正则断言）**：
  - 夹具一（解析）：文链/图片/外部/锚点/mailto/根相对 `/docs/b.md`/引用式定义＋两段式使用/HTML href+src/围栏示例不扫；断言 broken 集合恰为 2 条坏链、跳过计数 external=3/anchor=2、total=13/relative=8、form 集合齐全、围栏目标不出现；
  - 夹具二（守卫）：正例「X 搬走后自己指向 sibling.md 的行内链接断（moved-file）＋ `批次报告/R-ref.md` 用相对路径指回 X 的链接断（referer）」⇒ 整批拦截、safe 为空、盘上未写；反例「Z1/Z2 同批搬进同目录，相对链接跟着走」⇒ 0 新断链放行；存量断链（`K-普通.md` 指向不存在的 missing-baseline.md）只进基线不拦守卫。
- 读数（真跑）：`[docs-autoroute] selftest PASS` ＋ `[docs-autoroute] links selftest PASS`，rc=0。
- **变异自咬（本仓纪律，3 刀全红→还原→绿）**：M1 关 referer 检测、M2 关整批拦截、M3 关围栏跳过——每刀 `--selftest` rc=1（咬住），还原后 rc=0。脚本 `_1482_mutations.py`（工作区根，未入仓）。

## 5. workflow 修改（.github/workflows/docs-autoroute.yml）

| 步骤 | 行号（新文件） | 内容 |
|---|---|---|
| ① 自检 | :61-62 | `python3 tools/docs-autoroute.py --selftest`（R9） |
| ② 链接基线 | :64-65 | `--check-links`，存量如实列出、只读不拦截，**无搬运时也跑** |
| ③ 自动收纳 | :67-68 | `--apply`（脚本内置搬前断链模拟，会新增断链 exit 1，后续步骤全不执行） |
| ④ 提交回 main | :70-89 | 原逻辑不变（`set -euo pipefail`，脚本失败即不提交） |
| ⑤ 推送后复验 | :91-97 | 新 HEAD 上重跑 `--selftest` ＋ `--check-links` ＋ `tools/check-doc-ledger.py --strict`（文档账本一致性门禁，有发现即红）＋ fetch 后打印 HEAD 与 origin/main 对照（R10） |
| 头注释 | :1-25 | 补 1482 行为说明 |

- **GITHUB_TOKEN push 不触发其它 workflow 的解法**：复验就地在同一 workflow 内做（checkout 树即推送后 HEAD），本 workflow 不发任何 dispatch/repository_dispatch 事件 ⇒ 不引入循环触发（原「不成环」性质保持）。
- 未改：触发条件、permissions、concurrency、提交者身份、重试逻辑、任何密钥/发布逻辑。

## 6. 本地验证与 Actions NOT_RUN 原因

本地等价链路（wt-1482，2026-12-31 实跑，全部 rc=0）：

1. `python tools/docs-autoroute.py --selftest` → PASS（如上）
2. `python tools/docs-autoroute.py --check-links` → 1011/556/187/断链 15 基线报告
3. `python tools/docs-autoroute.py --check-links --apply` → 组合路径走通，「无需收纳」
4. `python tools/check-doc-ledger.py --strict` → rc=0（工程文档移出公开仓时优雅跳过，账本回仓后即真实生效）
5. `git diff --check` → rc=0
6. workflow YAML 语法：PyYAML `safe_load` 解析成功，6 步齐全（本机无 actionlint；PyYAML 为本次验证临时 pip 安装，不涉及仓库）
7. 变异 3 刀全咬住、还原绿（见 §4）

**GitHub Actions 在线 run：NOT_RUN**——本单明确禁止 push/merge，无在线触发途径；以上为本地等价步骤与真实输出，workflow YAML 已过语法解析。复审者合并后首个 push 到 main 的 docs 触发即可取得在线 run。

## 7. 未做边界（如实）

- 不修 15 条存量断链（历史截图/附件未随仓，只列不捂）；1235 页签文案式 `href` 未整改。
- 不做大规模链接重写；本批零文档正文改动（除本报告与索引）。
- 不改 Kotlin/Rust/jniLibs/PROVENANCE/版本号/依赖 ⇒ **detekt/lint/单测/水位门禁本批可免**（依据：`git diff --name-only` 仅 tools/*.py 与 .github/*.yml，零 app/ 改动；如实声明未重跑，非伪称）。
- 不做 1483 的许可清单工作；不动其它工作树与私有账本。
- 已知扫描局限见 §1（徽章双层链接/行内代码 span/尖括号空格路径），不冒充全覆盖。
- 本机无 actionlint、无 GitHub 在线 run（见 §6）。

---

**验收备注（蓝总管，2027-01-01）**：合前 `origin/main=93394dc67`（含 1532/1533/1534/1406）；交付树原基线 `d805808f7`，验收 rebase 到 `93394dc67`（零冲突）。链：`ee67c43f8`（fix，rebase 前 `fe4df03d8`）→`13a5ad43e`（docs，rebase 前 `6d1691871`）→本验收 docs 提交另记。README 追加节只有 1 行 1482，验收就地追加后缀。原报告按 `d805808f7` 基线读数、行号留原文，以下为验收终态。

**验收读数（验收终树，纯工具＋workflow，零 Android 代码改动）**：
- `python tools/docs-autoroute.py --selftest` → 两段 PASS：`links selftest PASS`＋`selftest PASS`，rc=0；
- `--check-links` → 扫描文件 1014、链接 556（外部 360／纯锚点 9／空 0）、相对目标 187、断链 15（全部存量，与报告 §3 基线一致），rc=0；
- 干跑（无 `--apply`）→「无需收纳」，rc=0，跑后 `git status` clean（不写盘）；
- `python tools/check-doc-ledger.py --strict` → rc=0（输出「工程文档已移出公开仓…跳过」，当前公开仓无工程文档账本可检；在线 workflow 同口径）；
- PyYAML 解析 `.github/workflows/docs-autoroute.yml` 成功：job `route` 6 步（自检／链接基线／自动收纳／有改动提交回 main／推送后复验）；
- 静态闸 12 项＋`check-entry-coverage --strict`（1342/1307）＋`entry-coverage-ledger --check`＋`wiring-report --check`＋`git diff --check` 全 rc=0；`git status` clean；
- **未跑 Android／Gradle**：本批零 app／Kotlin 改动，按派单「不改 Kotlin 可免」，detekt／lint／全量单测／水位 NOT_RUN（如实记）；
- GitHub Actions 在线 run：作者交付时 NOT_RUN（本单禁 push）；合并后由 push 触发，以合后 CI〔docs-autoroute〕记录为准。

**验收结论**：通过，合入 main；无验收修。

**边界登记**：
1. 存量断链 15 条不修（历史截图/附件未随仓；1235 页签文案式 href 归存量），新断链 0；扫描已知局限：徽章双层链接只解析到内层图目标、行内代码 span 不豁免、尖括号含空格路径不解析、单括号简写引用不解析。
2. workflow 的「GITHUB_TOKEN push 不触发其它 workflow」通过在**同一 workflow 内复验**（`--selftest`＋`--check-links`＋`check-doc-ledger --strict`）解决，未加 dispatch、不成环；本机无 actionlint，YAML 仅做语法解析（PyYAML）。
3. 作者 3 刀变异我未复演（按其报告与 selftest 记录登记）；验收树 `--apply` 无候选移动（「无需收纳」），守卫的 moved-file／referer／同搬放行／存量不拦由 selftest 正负例覆盖。
4. 本批零 Kotlin／Rust／jniLibs／PROVENANCE／依赖／版本号改动；合后 CI 完整流水线复核。
