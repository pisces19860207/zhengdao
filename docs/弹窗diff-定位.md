# 994 · 高风险采集确认弹窗 diff 错位定位（纯静态核，零代码改动）

- 单号：994（缺陷 618，源自 569 验机轮二第⑤条：「高风险采纳弹窗『采纳前』diff 疑似错位——显示的不是变化的那段」）
- 基线：`origin/main @ 9e0c74522`｜分支 `feat/popup-diff`｜树 `wt-994`
- 依据：裁定 2026-11-20「定位前不立修复单」；本文只定位，**不写修复**（修复另立单）
- 证据等级：全部为 ②`文件:行号`（读的是 wt-994 工作树源码，未真跑）——③推断处已逐条标明

---

## 一、取值来源链（5 段，每段 file:行）

被定位的弹窗＝**高风险建议采纳的二次确认 AlertDialog**（BaopuScreen，标题「采纳前/采纳后（将写入）」，
`values/strings.xml:1157-1158`），不是「这次学到」学习卡（BaopuLearnCard 只是同区邻居）。

| # | 段 | 位置 | 内容 |
|---|---|---|---|
| 1 | 数据源 | `BaopuChatController.kt:5588-5593` → `:5670-5684` | 引擎判定：候选 ← `ProposalCandidateStore.listPending()`（:5590-5593），经 `EvolutionDecisionPort.decidePending` 判出 `riskClass`，组装成 `EvolutionSuggestion(kind/target/payload/…)`（:5670-5684）。字段定义 `:254-267`——注释自己写明「payload 只是一段**待追加的正文**，这里只是 UI 状态」 |
| 2 | 门禁/路由 | `BaopuChatController.kt:2134-2145` → `DecisionCardRules.kt:273` | 用户点「采纳」⇒ `adoptNeedsConfirm(s.riskClass)`（`DecisionCardRules.kt:273`，HIGH ⇒ true）⇒ `openAdoptConfirm(s)`（:2142-2145） |
| 3 | 取值层 | `BaopuChatController.kt:2070-2102`、`:2053`；算法在 `AdoptPreviewRules.kt:19-74` | `openAdoptConfirm` 先置 `pendingAdoptDiff = null`（:2072）再异步 IO 算「前/后」：SKILL_BODY 分支「前」＝`AdoptPreviewRules.skillTargetFile(projectRoot, s.target)` 现读盘（:2080-2081）、「后」＝`AdoptPreviewRules.skillBody(previous, SkillRefine.skillBodyFor(learnProposalOf(s)))`（:2082-2086）；PERSONA_APPEND/TOOL_RULE 分支「前/后」＝`AdoptPreviewRules.personaAppend(C 层现读正文, s.payload)`（:2093-2097）。结果写进 `pendingAdoptDiff`（:2053） |
| 4 | 渲染层 | `BaopuScreen.kt:1640-1693` | AlertDialog：before＝`pendingAdoptDiff?.before`（:1657-1659，空⇒「（还没有这一技能——这是首写）」），after＝`pendingAdoptDiff?.after`（:1672-1673）。两栏都是全量 `Text`，**无截断、无重排、无字段加工** |
| 5 | 写盘层（对照面：真会写进去的那份） | `BaopuChatController.kt:2175-2226` → `:3301-3367`／`:2246-2263` → `SkillStore.kt:188-264` | 确认后 `applySuggestionAdopt`：SKILL_BODY 走 `writeLearnedSkill(learnProposalOf(s))`（:2190，→ :3301：`name = SkillRefine.nameOf(p)` :3308、`body = SkillRefine.skillBodyFor(p)` :3312、`SkillStore.plan/apply` :3316-3327）；PERSONA/TOOL_RULE 走 `appendSuggestionPersona`（:2196，→ :2246-2263：`proposed = AdoptPreviewRules.personaAppend(current, s.payload).after` :2251，与弹窗同一函数）。**真正落盘的字节**＝`SkillStore.apply` 的 `file.writeText(withDraftHeader(plan.proposal))`（`SkillStore.kt:223`），草稿时＝`<!-- status=draft uses=0 -->\n` ＋ body（`SkillStore.kt:339-344`） |

契约基准：`AdoptPreviewRules.kt:27-28` 自己写死——「`before` ＝ 此刻读到的正文，`after` ＝ **这次会写进去的正文**，不许拿增量冒充之后」。弹窗文案也逐字承诺「采纳后（将写入）」（`values/strings.xml:1158`）。**取值层的对错就以这条契约为尺。**

---

## 二、候选错位层（4 层，各给证据或反证）

### a) 取值层 —— **有实锤（SKILL_BODY 分支两处不同源）**

1. **「后」比实际写盘少一行机器头**：
   - 弹窗「后」＝ `SkillRefine.skillBodyFor(...)` 的输出（`BaopuChatController.kt:2085`，经 `AdoptPreviewRules.skillBody` :59-60 原样放进 `after`）；
   - 实际写盘＝ `SkillStore.apply` 的 `withDraftHeader(plan.proposal)`（`SkillStore.kt:223`）＝ **机器头 `<!-- status=draft uses=0 -->` ＋ 同一个 body**（`SkillStore.kt:343-344`）；
   - 建议采纳路径 draft **恒为 true**：`learnProposalOf` 写死 `suggest = DRAFT`（`BaopuChatController.kt:2241`），`writeLearnedSkill` 取 `draft = p.suggest != FORMAL`（:3314）⇒ 机器头**每次都会出现**；
   - ⇒ 弹窗「后」与「将写入」的正文**差一整行**，直接违反 `AdoptPreviewRules.kt:27-28` 的逐字契约。
2. **「前」的首行不是内容而是旧机器注**：`previous` 是盘上原文（`BaopuChatController.kt:2081`）；而盘上现存草稿的首行就是上一次写入的机器头（凡建议/学习卡写入的都先成为草稿）⇒ 弹窗「采纳前」一栏开头显示的是 `<!-- status=draft uses=N -->`，不是变化的那段。这与 569 验机的现象「显示的不是变化的那段」逐字吻合（此句为推断衔接：现象原话来自 `_zd-private/docs/派工单-2026-11-12-569缺陷批-615至619.md` §618，机器头是否就是用户看到的那个「错位」需真机确认，见 §三最小实验）。

### b) 映射层 —— 反证成立（名字链核对无错位）

弹窗「前」的落点＝ `AdoptPreviewRules.skillTargetFile(projectRoot, s.target)`（`BaopuChatController.kt:2080`；实现 `AdoptPreviewRules.kt:70-73`＝ `projectSkillDir/sanitizeName(s.target)/SKILL.md`）。写盘落点＝ `SkillStore.plan` 的 `sanitizeName(proposal.name)`（`SkillStore.kt:122-128`），而 `proposal.name = SkillRefine.nameOf(p)`（`BaopuChatController.kt:3308`）＝ `id.substringAfter('-')`（`SkillRefine.kt:224`），id ＝ `"suggestion-${s.target}"`（:2238）⇒ nameOf ＝ s.target 整段 ⇒ 写盘名 ＝ `sanitizeName(s.target)`。**两处过同一把 `sanitizeName`**（`SkillStore.kt:97-103`），落点一致，映射层无错位。

### c) 渲染层 —— 反证成立

`BaopuScreen.kt:1640-1693`：before/after 都是全量 `Text`，无 `maxLines`、无截断、无顺序调换、无字段拼接；唯一的加工是 `?.ifEmpty { … } ?: …` 的空态兜底（:1657-1659）。三行折叠（`BODY_COLLAPSE_THRESHOLD`，`DecisionCard.kt:129-132`）只用于决策卡 body，**不在这个 AlertDialog 里**。渲染层不可能是「显示错段」的来源。

### d) 时序层 —— 有真缺口，但缺口形状是「空白」不是「错位」

`openAdoptConfirm` 先置 `pendingAdoptConfirm = s`（`BaopuChatController.kt:2071`，弹窗**立即出现**）、再置 `pendingAdoptDiff = null`（:2072）、IO 现算（:2073-2101）。窗口期内两栏都显示「（还没有这一技能——这是首写）」（`BaopuScreen.kt:1657-1659`、`:1672-1673`），而「确认采纳」按钮**不禁用**（:1679-1685）⇒ 用户可以在 diff 没算出来时确认。另外预览读 C 层正文（:2094）与写盘再读（:2248）是两次独立读盘，中间若被改则预览过期（TOCTOU，低概率）。⇒ 时序层是真缺陷，但它产生的是「两栏空白」或「预览过期」，不是「显示的不是变化的那段」，**不能解释本案现象**。

---

## 三、定位结论

**错位最可能在取值层，具体是 SKILL_BODY 分支：「弹窗『后』」与「真会写进去的正文」不同源——写盘走 `SkillStore.withDraftHeader` 多一行草稿机器头，弹窗走 `skillBodyFor` 没有这一行**（证据：`BaopuChatController.kt:2085` vs `SkillStore.kt:223`＋`:343-344`，draft 恒 true 见 `BaopuChatController.kt:2241`＋`:3314`）；同时「前」按盘原文展示、首行是旧机器头而非变化内容（`BaopuChatController.kt:2081`）。PERSONA_APPEND/TOOL_RULE 分支预览与写盘同源（同函数同常量，`BaopuChatController.kt:2251` ＝ 弹窗 `:2093-2097`），静态核未见错位。

**印证用最小实验（一条，真机/单测皆可）**：造夹具——项目技能目录已有一份同名旧草稿（首行 `<!-- status=draft uses=1 -->`），让引擎产一条 HIGH 风险 SKILL_BODY 建议并打开确认弹窗，逐字断言三点：
1. 弹窗「后」首行是否为 `<!-- status=draft uses=0 -->`（按 `AdoptPreviewRules.kt:27-28` 契约**应含**，按现代码**必不含**——若真机现象随之消失即闭环）；
2. 弹窗「前」首行是旧机器头还是正文标题；
3. 确认采纳后，盘上文件与弹窗「后」做逐字 diff，预期**只差机器头一行**。

若实验③的 diff 不止机器头一行，则取值层还有第二处不同源，修复单立项时一并查。

---

## 四、边界声明

- 本文零代码改动（`git diff` 只有本文件与交付报告）；未运行任何构建/测试。
- 「应该显示什么」是产品口径（弹窗该不该带机器头、要不要剥掉「前」的首行注），本文不替用户决定——只指出**现状违反 `AdoptPreviewRules.kt:27-28` 自己立的契约**。
- 修复不在此单：定位成立后另立修复单（修法方向预告：让 SKILL_BODY 的「后」过同一个 `withDraftHeader`，或把机器头从「正文契约」里豁免——二选一由修复单裁定）。
