DONE · 000000000 · docs(1050): scopeLimited 落差裁定——三选一选 A（实现缺失·缺口清单·不改代码·三候选逐字举证）

# 1050 · scopeLimited 规格—实现落差裁定（2026-12-03 · WorkBuddy）

> **基线** `origin/main`＝`6739094d3`；**树** `wt-1050`；**分支** `feat/scope-limited`；**纯文档·零构建·零代码改动**。
> **任务**：1040 复核挂起的 `scopeLimited` 落差，三选一（A 实现补齐／B 规格降级／C 判误读销单），结论只选一个，每个候选都给规格原文＋代码原文证据。
> **本文只裁定＋出缺口清单**；即使选 A 也不改代码，实现另立单。

## 0. 裁定结论（先看数）

**只选 A：实现补齐（落差＝实现缺失）。**

- 规格侧：`scopeLimited: [...]` 出现在 742/795/790 三单规格的「判据补」里，措辞是「**必须显式写** `scopeLimited: [...]` 与原因」（C7），是**强制判据**，不是"提概念"。
- 实现侧：三包输出对象（`OpeningVerdict`／`CapacityResult`／`BearingVerdict`）**零字段承载**该语义；`git grep` 实现源码 `scopeLimited` **0 命中**。
- 近似字段（`CapacityFactor.SCOPE`／`OpeningVisibility`／`granularityReason`）逐条核对，**语义全不等价**（见 §2-C）。

按用户边界：**只出缺口清单（§4），不改代码，实现另立单**。B、C 的排除理由见 §3。

**证据分级**：①＝真跑 `git grep`／读盘；②＝`file:行` 逐字引用；③＝推断（只用于"补什么"建议，不作为裁定依据）。本文所有裁定依据均为 ①＋②。

---

## 1. 差落的精确定义（把问题说清楚）

1040 报告 `docs/1040-801复核-交付-2026-12-01.md:83-90` 已把事实钉死：

> `docs/1040-801复核-交付-2026-12-01.md:83`：公开仓 `scopeLimited` 全仓 **0 命中**；`domain: [13区...]` 字面 **0 命中**。
> `docs/1040-801复核-交付-2026-12-01.md:86-87`：801 的「已落」指**规格条款已写入三单**……它没有承诺实现层面已有 `domain`／`scopeLimited` 输出字段。

所以"落差"不是 801 条款缺失（8/8 已逐字定位），而是**强制判据 C7 写进了规格、却没进实现输出**。三选一要裁的就是这处"规格强、实现无"。

---

## 2. 三候选各给证据（规格原文＋代码原文，各 ≤3 段）

### 候选 A · 实现补齐（规格要求的行为代码里没有）

**规格原文（逐字，3 段）**

> ① `_zd-private/docs/派工单-2026-11-19-第七百四十二批-孔位约束.md:86`
> `## 追加 · 目标域必须含下体（13 区全量）（2026-11-22 用户："以后空间这类也要考虑到下体"）`

> ② `_zd-private/docs/派工单-2026-11-19-第七百四十二批-孔位约束.md:94-98`（795:57-61、790:68-72 逐字同）
> `判据补：`
> `① 目标域清单必须写进输出（`domain: [13区...]`），缺下体任一区 ⇒ 提示`
> `② 下体相关判定必须单独一行结论，不得并入"躯干"或"整体"`
> `③ 出现"只看上半身/只算房间"这类范围限缩 ⇒ 必须显式写 `scopeLimited: [...]` 与原因`

> ③ `_zd-private/docs/派工单-第七百九十五批-容量与分配口径.md:60`（790:71 同）
> `③ 出现"只看上半身/只算房间"这类范围限缩 ⇒ 必须显式写 `scopeLimited: [...]` 与原因`

**代码原文（逐字，3 段）**

> ① `app/src/main/java/com/example/zhengdao/baopu/state/geometry/applied/OpeningParams.kt:52-59`
> ```
> internal data class OpeningVerdict(
>     val state: OpeningState,
>     val params: OpeningParams,
>     val stance: Stance,
>     val blockers: List<BlockReason>,
>     val missing: List<String>,
>     val effectiveDiameter: Int?,
>     val note: String = GeometryNotes.NOT_MEASUREMENT,
> ```
> 字段集：`state/params/stance/blockers/missing/effectiveDiameter/note` —— **无 `scopeLimited`、无 `domain` 清单**。

> ② `app/src/main/java/com/example/zhengdao/baopu/state/capacity/CapacityModel.kt:69-74`
> ```
> data class CapacityResult(
>     val verdict: CapacityVerdict,
>     val missing: List<CapacityFactor>,
>     val excludedAlternatives: List<String>,
>     val reason: String,
> ) {
> ```
> 字段集：`verdict/missing/excludedAlternatives/reason` —— **无 `scopeLimited`**。

> ③ `app/src/main/java/com/example/zhengdao/baopu/state/bearing/BearingTypes.kt:90-110`
> ```
> data class BearingVerdict(
>     val zoneId: String,
>     val zoneInstance: String,
>     ...
>     val granularityReason: String,
>     val baselineReason: String,
>     val notThisOrder: List<NotThisOrder>,
>     ...
> )
> ```
> 字段集：单 `zoneId`＋粒度/底盘/notThisOrder 等原因 —— **无 `scopeLimited`、无 13 区 `domain` 清单**。

**①真跑复核**：`git -C zhengdao grep -n -i "scopeLimited" -- app/src` → exit 1（0 命中，见 §5 取证口径）。

**判定**：规格强制要求"限缩时显式写范围＋原因"，三个承载包的结论对象都没有该字段 ⇒ **A 成立**。

---

### 候选 B · 规格显式降级（规格写得比实现强，把规格改成与实现一致）

**规格原文（逐字，3 段）**

> ① `_zd-private/docs/派工单-2026-11-19-第七百四十二批-孔位约束.md:97`
> `③ 出现"只看上半身/只算房间"这类范围限缩 ⇒ 必须显式写 `scopeLimited: [...]` 与原因`

> ② 同上 `:94`
> `判据补：` ← C7 位于"判据补"小节，是验收判据，不是背景描述。

> ③ `docs/1040-801复核-交付-2026-12-01.md:86-87`
> `801 的「已落」指规格条款已写入三单……它没有承诺实现层面已有 domain／scopeLimited 输出字段。`

**代码原文（逐字，3 段）**

> ① `docs/1040-801复核-交付-2026-12-01.md:83`
> `- 公开仓 `scopeLimited` 全仓 **0 命中**；`domain: [13区...]` 字面 **0 命中**；`

> ② `app/src/main/java/com/example/zhengdao/baopu/state/capacity/CapacityModel.kt:69-74`
> `data class CapacityResult( ... val reason: String, )` —— 实现只有一个通用 `reason`，没有"限缩范围"字段。

> ③ `app/src/main/java/com/example/zhengdao/baopu/state/bearing/BearingTypes.kt:90-110`
> `data class BearingVerdict( ... val zoneId: String, ... )` —— 单区判定，无全量目标域清单。

**判定**：B 要求"规格只是提概念、没有强制要求"。但 C7 原文是「**必须显式写**」，排在「判据补」里，属于验收判据；1040 的"没承诺实现已有字段"说的是**801 账本口径**（条款落在规格里），**不是**允许把强制判据改弱。把"必须"降级成"本版不实现"会架空 801 防"只看上半身/只算房间"穿帮的意图 ⇒ **B 不成立**。

---

### 候选 C · 判误读销单（落差其实是读错规格，语义已由别的字段承载）

**规格原文（逐字，3 段）**

> ① `_zd-private/docs/派工单-2026-11-19-第七百四十二批-孔位约束.md:97`
> `③ 出现"只看上半身/只算房间"这类范围限缩 ⇒ 必须显式写 `scopeLimited: [...]` 与原因`

> ② 同上 `:88`
> `**默认错误**：一谈"空间/容纳/孔位/姿态"，只想到躯干四肢，把阴茎/阴囊/龟头排除在外`

> ③ 同上 `:99`
> `⇒ 一句：**空间判定最容易被默认成"能不能进去"，却忘了"里面那一块也在空间里"。**`

**代码原文（逐字，3 段——逐个排除"已有等价字段"）**

> ① `app/src/main/java/com/example/zhengdao/baopu/state/capacity/CapacityModel.kt:12,18-25,68`
> `SCOPE("范围"),` / `enum class Place { ROOM("房间"), ... }` / `if (claim.scope.isNullOrEmpty()) out += CapacityFactor.SCOPE`
> —— `SCOPE` 是容量**四要素之一（范围要素）**，`scope={ROOM}` 被当作要素**已齐**，不触发任何"限缩标注"；语义是"范围填没填"，**不是**"范围被限缩到上半身/房间需显式标注"。

> ② `app/src/main/java/com/example/zhengdao/baopu/state/geometry/applied/OpeningSheet.kt:37-44`
> `internal data class OpeningVisibility(val stance: Stance, val fov: FovTier, val band: Visibility, val blockedBy: Int)`
> —— 这是**镜头可见范围**（站位×视锥→可见三态＋遮挡条数），不是判定目标域被限缩；`fov/stance` 与"只看上半身"无关。

> ③ `app/src/main/java/com/example/zhengdao/baopu/state/bearing/BearingTypes.kt:100-102`
> `val granularityReason: String,` / `val baseline: BearingBaseline,` / `val baselineReason: String,`
> —— `granularityReason` 解释"判到区级/子区级"，`baselineReason` 解释"用哪个底盘"，都不是"目标域限缩到上半身/房间"的原因。

**判定**：C 要求给"已有字段"的 `file:行` 且**语义等价**。三个最接近的字段逐个排除，均不等价；800 全仓也找不到等价承载 ⇒ **C 不成立**（对应夹具 F3：判误读却不给等价字段 ⇒ 红）。

---

## 3. 结论：只选 A —— 为什么不选 B、C

| 候选 | 判定 | 一句话理由（对应证据节） |
|---|---|---|
| A 实现补齐 | **✅ 入选** | 规格「必须显式写」是强制判据，三包结论对象零字段承载，近似字段语义全不等价（§2-A） |
| B 规格降级 | ❌ 排除 | C7 排在「判据补」、措辞「必须」，是验收判据不是概念；1040 的"没承诺"是账本口径，不是降级许可（§2-B） |
| C 判误读销单 | ❌ 排除 | 给不出语义等价的已有字段；`SCOPE`/`OpeningVisibility`/`granularityReason` 逐个不等价（§2-C） |

**三选一唯一性**：A 是唯一同时满足「规格强制＋实现零承载＋近似不等价」的裁定。B 会篡改强制判据的语义，C 在事实层面拿不出等价字段——两条路都无证据支撑。按派工单 R1/R2（给判定依据＋只选一个并说明排除理由）与开工令 R2，**结论唯一为 A**。

**边界遵守**：选 A 也**不改代码**（开工令 R4）、**只动 docs**（R5）、**首行 DONE**（R6）、**不新增第二套命名**（派工单 R2：缺口清单用实现侧既有命名优先）。

---

## 4. 缺口清单（选 A · 只列缺口，不改代码，实现另立单）

> 范围只锁 C7（`scopeLimited` 限缩标注）。C5（`domain` 全量清单）／C6（下体结论独立成行）属 **1052 空间域条款落地核验单**，本文标关联不展开，不扩范围。

| # | 条款 | 规格落点（逐字） | 缺口位置（`file:行`） | 补什么（建议，③推断） |
|---|---|---|---|---|
| G1 | C7 限缩标注 | 742:97／795:60／790:71 | `state/geometry/applied/OpeningParams.kt:52` `OpeningVerdict` | 结论对象增"限缩范围＋原因"二元组；命名优先复用实现侧既有 `reason`/`note` 口径，不新造第二套命名 |
| G2 | C7 限缩标注 | 同上 | `state/capacity/CapacityModel.kt:69` `CapacityResult` | 同上；注意与既有 `CapacityFactor.SCOPE("范围")`（:12）区分——SCOPE 是四要素齐全，C7 是"范围被限缩"的显式标注，语义不同，不可复用其名 |
| G3 | C7 限缩标注 | 同上 | `state/bearing/BearingTypes.kt:90` `BearingVerdict` | 同上；与既有 `granularityReason`/`baselineReason`（:100-102）并列而非顶替 |
| G4 | C7 触发面 | 742:97／795:71／790:71 | 三包唯一出口 `OpeningGuard.kt`／`CapacityResult.line()`（:84）／`BearingOutcome`（:121） | 限缩发生时在 `line()` 输出里显式带出范围＋原因，否则输出层仍"默默限缩" |

**"补什么"总原则（③）**：字段名用实现侧既有命名优先（`reason`／`note` 这类原因字段的口径），**不新增第二套命名**；三个承载包各自在结论对象里加"限缩范围＋原因"，并在 `line()` 出口回显。具体字段定名与语义对照表由**实现单**给出（本文按边界不改代码）。

---

## 5. 取证口径（可重跑）

```bash
# ① 实现源码 scopeLimited 0 命中（排除 docs 报告本身的字面）
cd C:/Users/guoli/AndroidStudioProjects/zhengdao
git grep -n -i "scopeLimited" -- app/src        # → exit 1，0 命中
git grep -n -F "domain: [13区...]" -- app/src    # → exit 1，0 命中

# ② 规格 C7 三单逐字命中
cd C:/Users/guoli/AndroidStudioProjects/_zd-private
git grep -n -F '③ 出现"只看上半身/只算房间"这类范围限缩 ⇒ 必须显式写 `scopeLimited: [...]` 与原因'
# → 742:97 / 795:60 / 790:71

# ③ 三包输出对象字段（读盘核字段集）
sed -n '52,59p'  app/src/main/java/com/example/zhengdao/baopu/state/geometry/applied/OpeningParams.kt
sed -n '69,74p'  app/src/main/java/com/example/zhengdao/baopu/state/capacity/CapacityModel.kt
sed -n '90,110p' app/src/main/java/com/example/zhengdao/baopu/state/bearing/BearingTypes.kt
```

---

## 6. 夹具与变异（脚本 `C:/tmp/zd1050_gate.py`，不进仓）

门禁从**磁盘**读规格真值、代码真值与裁定文档，逐候选核对"规格引用＋代码引用＋唯一结论＋排除理由"，并用 `git status --porcelain` 核 only-docs。

| 夹具／变异 | 做法 | 期望 | 实测 |
|---|---|---|---|
| F1 | 只给 A 一个候选的证据（删 B/C 节） | RED（T1 三候选不齐） | 见交付报告 §6 |
| F2 | 候选只引规格、删掉代码原文引用 | RED（T2 代码证据缺失） | 见交付报告 §6 |
| F3 | 判 C 却不给等价字段 file:行 | RED（T2-C 无等价证据） | 见交付报告 §6 |
| F4 | 三候选齐＋证据齐＋唯一结论＋排除理由 | GREEN | 见交付报告 §6 |
| V1 | 和稀泥：写"三选都可能成立"、不选唯一 | RED（T3 唯一结论破坏） | 见交付报告 §6 |
| V2 | 只引规格不引代码（三候选全删代码段） | RED（T2 代码证据缺失） | 见交付报告 §6 |
| V3 | 直接改实现（工作树落临时 `.kt`） | RED（T5 only-docs 被破） | 见交付报告 §6 |

**自检反向证明**：若把 T2 改成"只看有没有 `file:行` 字面"，F2/V2 会假绿；门禁改为**逐候选核对规格真值串与代码真值串均命中**，故 F2/V2 真红。若把 T5 改成"文件存在即可"，V3 会假绿；门禁读 `git status --porcelain`，故 V3 真红。

---

## 7. 边界

- 不改任何代码、不跑 Gradle；工作树仅新增 `docs/scopeLimited-落差裁定.md` 与 `docs/1050-交付-2026-12-03.md`。
- 不改 801 判定口径、不重命名既有字段、不做视觉/UI。
- 选 A 只出缺口清单，实现另立单；C5/C6 归 1052，本文不展开。
