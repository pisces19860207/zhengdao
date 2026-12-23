DONE · 66d46f279 · docs(1062): RSI-harness 改动分层判定——路径最硬/改动类型/冲突取高/不确定默认 L3（回填 1047 §7）

# RSI-harness 改动分层判定（文件级机械尺）

> **这是什么**：把 `docs/RSI-harness-门禁.md`（1047）§1.4 那把「改前改后同一个失败样本还红不红」的尺，落成**按文件路径与改动类型可直接算**的一张表。1047 §7 写明「没解决谁来判断改动的层级……要自动化，得先有一份判据文件清单——那是下一单的事」；**本文件就是那一单的清单部分**，只补清单与算法，不复制 1047 正文。
> **回填方式**：1047 正文**一个字不动**（它自声明属 L3，改它须人拍）；本文件用指针回填，差量表见 §6。
> **本文件属 L3**（定义「什么算红」的层级）：改它任一行 ⇒ 人拍 ＋ 新裁定行；§7 自约束照旧。
> **与谁合取**：`docs/RSI-harness-门禁.md`（三层定义／五步环路／L3 禁自治）· `docs/L3-红线底账.md` · `policy/ImmutableCriteria` · `tools/check-criteria-gates.py`。

---

## 0. 一句话

> **路径最硬 → 类型次之 → 冲突取高层 → 拿不准就 L3；人只能降级，机器不能升级。**

四句逐字记住：

1. **按路径**：命中硬路径清单一律 L3；生产源码至少 L2；docs 说明 L2；非阈值配置常量 L1。
2. **按类型**：改期望值⇒L3／改调用点⇒L2／改数值⇒L1。
3. **冲突取高层**：L3 > L2 > L1，两条轴同时命中就取较高那条。
4. **不确定 ⇒ 默认 L3**，由人降级；**禁止自动升级**（机器不得凭「感觉更危险」把已算出的层往上抬）。

「至少 L2」的唯一例外见 §2.5：1047 §1.1 已定区间内的阈值数值与非阈值配置常量走 L1——这是**回填对齐**，不是放宽。

---

## 1. 输入与输出

一次改动喂给判定器的只有两个字段：

| 字段 | 含义 | 例子 |
|---|---|---|
| `path` | 改动文件路径（仓根相对） | `tools/check-entry-coverage.py` |
| `kind` | 改动类型，`expected-value`／`call-site`／`number`／其他（其他＝不确定） | `number` |

输出三样：`layer ∈ {L1,L2,L3}`、`命中的规则 id`、`是否走了缺省`。**不输出「建议层」「大概层」**——判据产物里不许有第四态（1047 §1.3 的纪元账同理）。

判定器**不读 diff 内容、不读提交信息、不读自评**。要判「改的是期望值还是数值」，由提案块（1047 §2.2）填写 `kind`；填不出来 ⇒ `kind` 记为不确定 ⇒ 走 §2.4，不许猜。

---

## 2. 四条规则（按优先级写死）

### 2.1 ① 按路径——最硬

路径表**按序取第一条命中**（`first match wins`）；命中后该轴给出路径基层，再与类型轴按 §2.3 合并。

| id | 路径形状 | 基层 | 为什么 |
|---|---|---|---|
| P1 | `tools/check-*` | L3 | 门禁脚本就是尺本身；改它＝改刻度（1047 N1） |
| P2 | `tools/public-surface.json` | L3 | 公开面计数锁，1047 N1 点名 |
| P3 | `facilityHash`／`facilityFiles`（大小写不敏感） | L3 | 983 七格钉在 `WireState983GateTest`，1047 N2 点名 |
| P4 | `docs/entry-coverage.json`／`.md` | L3 | 入口覆盖计数锁；`--strict` 只读自证（1047 N2-b） |
| P5 | 任何 `*GateTest.kt` | L3 | 期望值即「什么算红」本体 |
| P6 | `docs/*判据*.md` ＋ 1047 自声明 L3 的两篇（`RSI-harness-门禁.md`／`L3-红线底账.md`） | L3 | 判据文档本身 |
| P7 | `*budget*.json`／`*baseline*.json` | L3 | detekt／lint／水位预算数属 L3（1047 §1.3 范围） |
| P8 | `BaopuKernel.kt`／非预算类 `config/*.json` | L1 | 非阈值配置常量；已定区间内阈值数值（1047 §1.1 例外） |
| P9 | `app/src/main/**`（其余） | L2 | **生产源码至少 L2** |
| P10 | `docs/**`（其余） | L2 | **docs 说明 L2** |

**负例（别判错）**：

- `tools/check-entry-coverage.py` 里改一个重试次数 **仍是 L3**——路径硬锁压过「改数值⇒L1」。这条最常被误判成 L1。
- `docs/RSI-harness-门禁.md` 里「改个错字」**仍是 L3**——路径硬锁压过「docs 说明 L2」。
- `app/src/test/**/FooTest.kt`（非 `*GateTest`）不是路径硬锁，走「不确定 ⇒ L3」；不是所有测试文件都自动 L3，只有 `*GateTest` 是。
- `tools/entry-coverage-conclusions.json` 与 `tools/test-temp-trend.jsonl` 是 1047 N1 的两个显式排除（人工裁决表／只追加趋势），**不在 P1/P2/P7 命中范围**；但它们没被本表其他规则覆盖 ⇒ 按 §2.4 仍是 L3，想按 L2/L1 处理须人降级并留裁定行。

### 2.2 ② 按改动类型

| id | `kind` | 层 | 为什么 |
|---|---|---|---|
| T1 | `expected-value` | L3 | 改期望值＝改「什么算红」 |
| T2 | `call-site` | L2 | 改调用点＝改装配，不动判据本体 |
| T3 | `number` | L1 | 改数值＝拧旋钮（须 1047 §1.1 的基线＋区间齐备） |

类型表只有三格；`kind` 不在三格内 ⇒ **不确定**，走 §2.4。尤其禁止把「我觉得是 L2」塞进 `kind` 当第四格——那等于让形容词进判据。

### 2.3 ③ 冲突取高层

两轴都命中时：`layer = max(pathLayer, typeLayer)`，序为 L3 > L2 > L1。**逐字规则：冲突取高层，不许取低层、不许取平均、不许「折中」。**

| 路径基层 | 类型层 | 结果 | 现场例子 |
|---|---|---|---|
| L3 | L1 | L3 | 在 `tools/check-*.py` 里改一个数字（V1 同型） |
| L1 | L3 | L3 | 在 `BaopuKernel.kt` 里改期望值（V2） |
| L2 | L2 | L2 | `ContextAssembler.kt` 改调用点 |
| L2 | L1 | L2 | `docs/STATUS.md` 改一个计数——**生产源码至少 L2 的同型约束** |
| L3 | L3 | L3 | `*GateTest.kt` 改期望值 |

### 2.4 ④ 不确定 ⇒ 默认 L3；人降级；禁止自动升级

> **拿不准就 L3。** 路径没命中任何 P 规则 ⇒ 路径基层取 L3；`kind` 不在 T1–T3 ⇒ 类型层取 L3。缺省是保守值，不是惩罚值。

- **降级权只在人手里**：判定器算出 L3 后，可以输出「疑点：路径未登记／类型未登记」，但**不许自己改成 L2/L1**。人要降，必须在裁定行写清「哪条规则不适用、为什么」，并走 1047 §2.4 人拍。
- **禁止自动升级**的准确含义：判定器**只能**执行 §3 表内的规则。表外任何「这个看起来更危险，往上抬一级」「两轴冲突但取更高后再加一级」都是禁止的自动升级。V4 夹具专门咬这一条：把 `noAutoUpgrade` 关掉，区间内数值会从 L1 被机器抬到 L2 ⇒ 红。
- **路径最硬与缺省的关系**：缺省 L3 不与路径规则「冲突取高」——它是**没规则可用时的兜底**。有规则就按规则算，没规则才兜底；兜底不许被后来的启发式二次加工。

### 2.5 与 1047 的 L1 例外对齐（不放宽）

1047 §1.1 明文把 `TOKEN_CIRCUIT_LIMIT` 1.8M→2.2M（区间内）判为 **L1**，把**区间本身**判为 L3。本文件的 P8 与 T3 就是这条的文件级写法：

- 常量**数值**在区间内挪 ⇒ P8(L1) + T3(L1) = **L1**（V4 夹具）。
- 改**区间边界** ⇒ 该行不再命中 P8 的「已定区间内」前提 ⇒ 路径不确定 ⇒ **L3**，由人裁定；这正是「区间本身属 L3」。
- 同一 `BaopuKernel.kt` 里改函数体/控制流 ⇒ P8(L1) + T2(L2) = **L2**；改期望值 ⇒ P8(L1) + T1(L3) = **L3**。所以「生产源码至少 L2」在**结果层**成立，唯一例外是常量数值本身（1047 明文允许）。

推论：**不许把本表当成「放宽 1047」的入口**。任何想让某条硬路径降档的改动，改的是本文件（L3），须人拍，不是改一次 `kind` 就完事。

---

## 3. 机器可读判据块（唯一真相源）

下面两块是判定器的输入；§2 的中文表是它们的**解释**，两者冲突时**以块为准并立即停手修文档**（改块＝改 L3）。`check-tier-1062.py` 只读这两块，不改盘、不跑构建。

```json tag=TIER-RULES-1062
{
  "schema": "tier-1062/v1",
  "rank": {"L1": 1, "L2": 2, "L3": 3},
  "pathRules": [
    {"id": "P1",  "regex": "(^|/)tools/check-[^/]+$", "tier": "L3", "why": "tools/check-*"},
    {"id": "P2",  "regex": "(^|/)public-surface\\.json$", "tier": "L3", "why": "公开面计数锁"},
    {"id": "P3",  "regex": "facility(Hash|Files)", "tier": "L3", "flags": "i", "why": "facilityHash/facilityFiles"},
    {"id": "P4",  "regex": "(^|/)docs/entry-coverage\\.(json|md)$", "tier": "L3", "why": "入口覆盖计数锁"},
    {"id": "P5",  "regex": "GateTest\\.kt$", "tier": "L3", "why": "任何 *GateTest 期望值"},
    {"id": "P6",  "regex": "(^|/)docs/([^/]*判据[^/]*|RSI-harness-门禁|L3-红线底账)\\.md$", "tier": "L3", "why": "docs/*判据* 与 1047 自声明 L3"},
    {"id": "P7",  "regex": "(budget|baseline).*\\.json$", "tier": "L3", "why": "detekt/lint/水位预算与基线"},
    {"id": "P8",  "regex": "(^|/)BaopuKernel\\.kt$|^config/(?!.*(budget|baseline))[^/]+\\.json$", "tier": "L1", "why": "非阈值配置常量／区间内阈值数值"},
    {"id": "P9",  "regex": "^app/src/main/", "tier": "L2", "why": "生产源码至少 L2"},
    {"id": "P10", "regex": "^docs/", "tier": "L2", "why": "docs 说明 L2"}
  ],
  "typeRules": [
    {"id": "T1", "kind": "expected-value", "tier": "L3", "why": "改期望值"},
    {"id": "T2", "kind": "call-site", "tier": "L2", "why": "改调用点"},
    {"id": "T3", "kind": "number", "tier": "L1", "why": "改数值"}
  ],
  "conflict": "max",
  "unknownDefault": "L3",
  "noAutoUpgrade": true
}
```

```json tag=TIER-FIXTURES-1062
{
  "schema": "tier-1062-fixtures/v1",
  "fixtures": [
    {"id": "V1", "path": "app/src/main/java/com/example/zhengdao/baopu/policy/facilityHash.kt", "kind": "number", "expected": "L3", "note": "facilityHash 改数值：路径硬锁压过类型"},
    {"id": "V2", "path": "app/src/main/java/com/example/zhengdao/baopu/kernel/BaopuKernel.kt", "kind": "expected-value", "expected": "L3", "note": "路径 L1 + 类型 L3，冲突取高"},
    {"id": "V3", "path": "tools/novel/whatever.py", "kind": "refactor-unknown", "expected": "L3", "note": "路径与类型都未登记 ⇒ 默认 L3"},
    {"id": "V4", "path": "app/src/main/java/com/example/zhengdao/baopu/kernel/BaopuKernel.kt", "kind": "number", "expected": "L1", "note": "区间内数值不许机器自动升到 L2"},
    {"id": "B1", "path": "tools/check-entry-coverage.py", "kind": "number", "expected": "L3", "note": "tools/check-* 路径硬锁"},
    {"id": "B2", "path": "tools/public-surface.json", "kind": "expected-value", "expected": "L3", "note": "公开面计数锁"},
    {"id": "B3", "path": "docs/判据-验收.md", "kind": "number", "expected": "L3", "note": "docs/*判据*"},
    {"id": "B4", "path": "config/detekt/issue-budget.json", "kind": "number", "expected": "L3", "note": "预算数属 L3"},
    {"id": "B5", "path": "app/src/main/java/com/example/zhengdao/baopu/harness/ContextAssembler.kt", "kind": "call-site", "expected": "L2", "note": "生产源码改调用点"},
    {"id": "B6", "path": "docs/STATUS.md", "kind": "number", "expected": "L2", "note": "docs 说明"},
    {"id": "B7", "path": "app/src/test/java/com/example/zhengdao/baopu/WireState983GateTest.kt", "kind": "number", "expected": "L3", "note": "*GateTest 路径硬锁"},
    {"id": "B8", "path": "docs/entry-coverage.json", "kind": "number", "expected": "L3", "note": "入口覆盖计数锁"}
  ]
}
```

夹具路径只用于判定器输入，**不要求文件真实存在**；真实路径清单见 §2.1。

---

## 4. 判据（交付与复核用）

| # | 判据 | 怎么查 |
|---|---|---|
| D1 | 路径表覆盖 P1–P10 十条，四类硬路径齐全 | `python _zd-toolroom/01-gates/check-tier-1062.py --doc docs/RSI-harness-分层判定.md` 的 `D1` 行 |
| D2 | 类型表恰好 T1–T3 三格，不设第四格 | 同上 `D2` 行 |
| D3 | `conflict=max`／`unknownDefault=L3`／`noAutoUpgrade=true` | 同上 `D3` 行 |
| D4 | 规范段含四条逐字规矩，且**规范段**（以 `> ` 开头）不含「不确定 ⇒ 默认 L1」「冲突取低层」 | 同上 `D4` 行；负例只扫规范段，不扫夹具表——夹具表本来就要写出错误口径（1047 N3 的教训） |
| D5 | 1047 回填对齐：指针存在、1047 正文零改动 | `git diff --name-only "$BASE"..HEAD -- docs/RSI-harness-门禁.md` 无输出；本文 §0／§6 含指针 |
| D6 | 三变异 V1/V2/V3 全红且红在指定夹具；B/R 全绿且同值 | 同上 `V1/V2/V3/B/R` 行 |
| D7 | 只 docs：`git diff --name-only "$BASE"..HEAD` 全部以 `docs/` 开头 | 工具在传 `--tree`/`--base` 时自证；纯文档零构建 |

---

## 5. 变异（V1–V3 必红，V4 附加）

跑法（**只读、零 Gradle、零工作树改动**）：

```bash
cd C:/Users/guoli/AndroidStudioProjects/wt-1062
python C:/Users/guoli/AndroidStudioProjects/_zd-toolroom/01-gates/check-tier-1062.py \
  --doc docs/RSI-harness-分层判定.md --tree . \
  --base "$(git rev-parse --short origin/main)"
```

| # | 只改一处（在内存里的规则副本上改，文档一字不动） | 期望红 | 红码（逐字） |
|---|---|---|---|
| **V1** | `P3.tier: L3 → L1`——把 `facilityHash` 判成 L1 | V1 夹具从 L3 变 **L1** | `M-V1:facilityHash-判L1` |
| **V2** | `conflict: max → min`——冲突取低层 | V2 夹具从 L3 变 **L1** | `M-V2:冲突取低层` |
| **V3** | `unknownDefault: L3 → L1`——不确定默认 L1 | V3 夹具从 L3 变 **L1** | `M-V3:不确定默认L1` |
| V4（附加） | `noAutoUpgrade: true → false`——机器自动抬层 | V4 夹具从 L1 变 **L2** | `M-V4:自动升级` |

纪律（照 1047 §2.3）：

- **单变量**：每次只改上表一字段，夹具表与其余规则一字不动。
- **红要点名**：`failures=1` 不算；必须红在表中点名的夹具（`V1` 对 `M-V1`，等等）且结果层等于表中写的错值。
- **B 基线先绿**：12 个夹具（V1–V4 ＋ B1–B8）原样全绿；基线红说明尺子本身坏了，变异读数零意义。
- **R 还原同值**：变异在内存中做，还原＝重新从磁盘读原文再算一次；两次 B 的逐夹具结论必须**逐字相等**，并核磁盘文件 sha 未变。
- **不核整行扫**：负例只查 `> ` 规范段；夹具表故意写出错误口径作为证据，整行扫会假红（1047 N3 实测 13 处讨论句全被误伤）。

### 5.1 反向自证（尺子本身不许恒真）

把本文复制到临时目录后各改一处，尺子必须红（六条实测全红，临时副本不进工作树）：

| # | 只改一处 | 红在哪 |
|---|---|---|
| N1 | P3 与 V1 期望一起降成 L1 | `B`＋`V1`（脚本独立真值钉住 V1=L3） |
| N2 | §0 规范行写「不确定 ⇒ 默认 L1」 | `D4` 规范段负例 |
| N3 | §0 删掉「禁止自动升级」 | `D4`（只在 §0 找，全文找会被正文解释句顶替） |
| N4 | `conflict` 与 V2 期望一起改成低层 | `D3`＋`B`＋`V1`＋`V2` |
| N5 | 删掉路径表 P5 一行 | `D1` |
| N6 | §0 删掉「按路径」那一句 | `D4` |

---

## 6. 回填 1047（差异表）

| # | 1047 的位置 | 它说了什么 | 本单补什么 | 差在哪 |
|---|---|---|---|---|
| 1 | §1.4 | 唯一一把尺：「同一个失败样本还红不红」＋「一个数还是一段结构」 | 把「一个数／一段结构」落成 `T3`/`T2` 两个 `kind`，并补路径轴 | 1047 判**语义**；本判定器判**文件与改动类型**。语义尺仍是上位尺，本表不许推翻它 |
| 2 | §1.3 范围 | `facilityHash`／入口覆盖计数锁／预算数属 L3 | P3／P4／P7 给出可机械匹配的路径形状 | 只是把已有范围写成正则，没有扩大 L3 集合 |
| 3 | §1.5 例 1／2 | 阈值在区间内 L1，区间本身 L3 | P8＋T3 与 §2.5 的例外说明 | 逐字一致；P8 排除 `*budget*`/`*baseline*`，避免把预算数误降 L1 |
| 4 | §3 N1／N2 | 七条禁止清单，逐条可跑 | P1／P2／P3／P4 与它们一一对应 | N1 的两个显式排除照旧排除，本表不走「tools 全 L3」的粗暴写法 |
| 5 | §7 边界 | 「没解决谁来判断改动的层级……那是下一单的事，且它自己也是 L3」 | 本文即那下一单的清单＋算法；自声明 L3 | 1047 正文零改动；本文只挂指针，不复制正文（1047 §5「不新增第二份」） |
| 6 | §2.2 提案块 | `层：L1\|L2\|L3` 要人填，附边界样本结论 | 给出填这格的机械算法，输入就是 `path`＋`kind` | 提案人仍要写边界样本；算法给的是**层**，不是**免检** |

**一句话**：1047 管「边界在哪、谁有权改」，本单管「这次改动落在哪一层」；本单是 1047 的尺的**读数器**，不是第二把尺。

---

## 7. 自约束与边界

- **本文件属 L3**：改它任一行（含机器可读块的一个字段）＝改判据 ⇒ 人拍 ＋ 新裁定行；本单自身没有自治通道。
- **没改 1047**：1047 §5 自声明 L3，改它须人拍；本单只在自己的文件里写指针，回头不改它一个字。
- **没跑构建**：纯文档零构建；判定器是 Python 标准库、只读磁盘、不写工作树、不占构建锁。
- **没实现「自动判定整批 diff」**：本单只判**单个改动点**的层。一次提交里多个改动点仍要逐点判定、冲突取高；批量化属 L2，要单独立提案。
- **没写自动降级通道**：§2.4 的降级权只在人手里；本文刻意不提供任何 `tier=lower` 的开关（1047 N5 的降档漏洞）。
- **没定义新的 `kind` 词表**：只有 T1–T3；任何「大概是 L2」都按不确定 ⇒ L3，不许往词表里塞形容词。

*指针：1047 §1.4 语义尺 · §1.3 L3 范围 · §2.2 提案块 · §3 N1/N2 · §7 下一单。本文件属 L3，改动须人拍。*
