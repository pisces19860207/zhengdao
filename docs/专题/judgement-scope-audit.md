# 判定范围审计（1134）：假绿候选清单

> **只出清单**：不改判据、不改代码、不跑测试。
> 每条给：判据名｜file:行｜扫的范围（带读数）｜风险｜依据｜建议改法。
> 扫描范围：`app/src/test/**/*.kt`（源码门禁测试）＋ `tools/check-*.py`（Python 门禁）。

---

## 一、三类怎么扫的（命令在这儿，可复跑）

```bash
# ① 整行/整文件扫关键词
grep -rn "readText()" app/src/test --include=*.kt | grep -c "contains"        # 79 个文件
grep -rn "lines()\.any\|lineSequence()\.any" app/src/test --include=*.kt      # 14 处
# ② 否定式放行（取反、none、找不到就返回空串）
grep -rn '!\s*[A-Za-z_.]*\.contains(' app/src/test --include=*.kt              # 1652 处（多数是正当禁词）
grep -rn 'return ""' app/src/test --include=*.kt | grep -i "body\|src"        # 空串放行候选
# ③ 判据与目标不同 span（片段窗口）
grep -rn "\.substring(After|Before)\?(" app/src/test --include=*.kt           # 837 处
grep -rn "bodyOf(\|fnBody(\|region(" app/src/test --include=*.kt              # 片段锁工具
```

**总命中 5756 处，逐一过筛后落 14 条**。筛掉的绝大多数是正当用法：
- 禁词检查（"这个文件里不许出现 sk-"）——**全文扫就是它的目的**；
- 运行时输出断言（`report.lines().any { … }`）——扫的是刚生成的字符串，不是源码；
- 负例自检（"注入违规样本后闸必须咬中"）——本来就是验闸有牙。

---

## 二、清单（14 条：高 3 · 中 7 · 低 4）

### 高（3 条）

#### H-1 `N5b_御批批准只经answerChoice_不经answerGroup`
- **file:行**：`app/src/test/java/com/example/zhengdao/baopu/agent/AskQuestionGroupTest.kt:272`
- **扫的范围**：`RunEngine.kt` 全文 **273,308 字符 / 6,430 行**（`code.contains(...)`）
- **依据**：声称的是**两个对象的关系**（"不共锁"），断言只证明**两个 token 同时存在**——真共锁时同样绿。全文 27 万字符里任何位置出现 `choiceLock` 都能顶替。
- **代码**：
```kotlin
assertTrue(
    "引擎里必须有独立的 groupLock/groupResult（不与 choiceLock 共锁）",
    code.contains("private val groupLock = Object()") && code.contains("choiceLock"),
)
```
- **建议改法**：改成断言两个锁的**初始化式互不引用**（或 `assertNotEquals` 两把锁的初始化文本），别用"两个词都在"代关系。

#### H-2 `bodyOf()` 找不到声明时返回空串 ⇒ 调用方的 `assertFalse` 恒真
- **file:行**：`app/src/test/java/com/example/zhengdao/baopu/agent/AmendContractWiringGateTest.kt:37`
- **扫的范围**：被调用方用于 **PlanController.kt 全文 49,693 字符**；`retireContractForAmend` 窗口实测 **367 字符**
- **依据**：`if (at < 0) return ""`。一旦函数改名/挪走，`bodyOf` 返回 `""`，而调用方是 `assertFalse(retire.contains("X"))` —— **空串上恒真**，判据静默失效，测试仍绿。这是"没有就放行"的最硬形态：连"有没有"都不报。
- **代码**：
```kotlin
private fun bodyOf(src: String, decl: String): String {
    val at = src.indexOf(decl)
    if (at < 0) return ""                       // ← 找不到 ⇒ 空串
    val rest = src.substring(at + decl.length)
    val end = rest.indexOf("private fun ").takeIf { it > 0 } ?: rest.length
    return rest.substring(0, end)
}
```
- **建议改法**：找不到就 `error(...)`（或返回 null 让断言编译期就红）；`assertFalse(body.contains())` 前必须 `assertTrue(body.isNotEmpty())`。

#### H-3 `壳层只读白名单里的设置文件`
- **file:行**：`app/src/test/java/com/example/zhengdao/backup/BackupSourceGateTest.kt:55`
- **扫的范围**：`BackupShell.kt` 全文 **13,186 字符 / 334 行**
- **依据**：声称"读取**必须经**白名单"，断言只查白名单标识符**存在**。绕过白名单直接 `getSharedPreferences(...)` 的代码加在同一文件里，判据照样绿（同测试第 60 行 `providerLeak(shell)` 只堵了 provider 那一个文件名，堵不到别的）。
- **代码**：
```kotlin
val body = stripComments(shell)
assertTrue("必须经白名单读设置", body.contains("SETTING_FILES"))
assertTrue("白名单里必须有 AppPrefs.FILE_NAME", body.contains("AppPrefs.FILE_NAME"))
```
- **建议改法**：改成"逐处读取都必须在白名单调用点之下"——按 `getSharedPreferences(` 出现次数与白名单调用次数对齐，或锁到读设置那个函数体内。

### 中（7 条）

#### M-1 `sweepApprovedProposals 必须调 ProofReading.pick`
- **file:行**：`app/src/test/java/com/example/zhengdao/baopu/evolution/EvolutionWiringGateTest.kt:170`
- **扫的范围**：`EvolutionWiring.kt` 全文 **27,419 字符 / 666 行**
- **依据**：声称"**某函数**必须调"，扫的是整个文件。函数体实测只有千余字，全文是它的 **20 倍以上**；别处（另一个函数、甚至 `if (false)` 分支）出现即过。
- **代码**：
```kotlin
val src = strip(read("src/main/java/com/example/zhengdao/baopu/evolution/EvolutionWiring.kt"))
assertTrue(
    "sweepApprovedProposals 必须调 ProofReading.pick（真验证臂：读数与新表从收件箱来）",
    src.contains("ProofReading.pick("),
)
```
- **建议改法**：`bodyOf(src, "private fun sweepApprovedProposals")` 里查，别查全文。

#### M-2 `sweep 必须问取数层要分流结果`（gapFor）
- **file:行**：`app/src/test/java/com/example/zhengdao/baopu/evolution/EvolutionWiringGateTest.kt:189`
- **扫的范围**：同上，全文 27,419 字符
- **依据**：同 M-1，声称"`sweep` 必须调"，扫全文。
- **代码**：
```kotlin
assertTrue(
    "sweep 必须调 ProofReading.gapFor——「没送到」与「不合格」不许混成同一个 null",
    src.contains("ProofReading.gapFor("),
)
```
- **建议改法**：锁 `sweepApprovedProposals` 函数体。

#### M-3 `判据④_体检单必须有进化读数通道一格`
- **file:行**：`EvolutionWiringGateTest.kt:178`
- **扫的范围**：`app/src/main/java/com/example/zhengdao/baopu/inspect/HealthRun.kt`（**14,207 字符 / 333 行**），整行扫（`lineSequence().any`）
- **依据**：变量名叫 `callLine`，实际是 `Boolean` —— 名字暗示"拿到了那一行"，其实只拿到"存在"。整行扫只保证某一行含该串，不保证在拼装读数的那一段。
- **代码**：
```kotlin
val callLine = src.lineSequence().any { it.contains("ProofReading.channelLine(") }
assertTrue("HealthRun 必须把 ProofReading.channelLine 拼进体检单…", callLine)
```
- **建议改法**：改成 `firstOrNull` 拿到行号，再断言行号落在 `sheetLines` 那一段内（或用 `bodyOf` 锁段）。

#### M-4 `判据④_体检单必须接进化结论三态那一格`
- **file:行**：`EvolutionWiringGateTest.kt:227`
- **扫的范围**：`HealthRun.kt`（**14,207 字符 / 333 行**），整行扫
- **依据**：同 M-3（`sheetLines()` 的调用只查"存在"）。
- **代码**：
```kotlin
val callLine = src.lineSequence().any { it.contains("EvolutionWiring.sheetLines()") }
assertTrue("HealthRun 必须把 EvolutionWiring.sheetLines 拼进读数格…", callLine)
```
- **建议改法**：同 M-3。

#### M-5 `启动会扫导入目录且只提示不合并`
- **file:行**：`app/src/test/java/com/example/zhengdao/backup/BackupSourceGateTest.kt:156`
- **扫的范围**：`ZhengdaoApp.kt` 全文 **13,434 字符 / 305 行** ＋ `BackupWiring.kt` 全文 **1,275 字符 / 38 行**
- **依据**：声称"Application **起来**必须扫一次"，断言只查 `BackupWiring.install(this)` 这个串在 **13,434 字符**里（不在 `onCreate` 内）。挪进 `if (BuildConfig.DEBUG)` 或一个永不调用的函数里，照样绿。
- **代码**：
```kotlin
assertTrue("Application 起来必须扫一次导入目录", stripComments(app).contains("BackupWiring.install(this)"))
val wiring = stripComments(projectFile(".../backup/BackupWiring.kt").readText())
assertTrue("扫描入口是 BackupInbox.refresh", wiring.contains("BackupInbox.refresh("))
```
- **建议改法**：锁 `ZhengdaoApp.onCreate` 函数体（或 Application 类体），再查 install 在 onCreate 内。

#### M-6 `导入后热加载真接在壳层里`
- **file:行**：`BackupSourceGateTest.kt:174`
- **扫的范围**：`BackupShell.kt` 全文 13,186 字符（4 条断言全扫全文）
- **依据**：声称"导入完**必须调**"，四条都只查标识符存在；四条之间没有"必须在同一个导入回调里"的约束。
- **代码**：
```kotlin
val body = stripComments(shell)
assertTrue("导入完必须调热加载", body.contains("BackupHotReload.afterImport("))
assertTrue("记忆索引走真 MemoryStore", body.contains("MemoryReloadPort("))
assertTrue("检索索引走真 PhoneSearch 增量同步", body.contains("PhoneSearch.scan("))
assertTrue("没有索引库时不许替用户建库（先判 dbExists）", body.contains("PhoneSearch.dbExists("))
```
- **建议改法**：锁导入回调函数体，四条改成同一个 `body` 内的顺序断言。

#### M-7 `check-genital-shape-867.py` 的 D6 重定义检查
- **file:行**：`tools/check-genital-shape-867.py:185`（同类 187/189/199/203/216）
- **扫的范围**：被检 `.kt`（`GenitalShapeGrades.kt` 等三件）全文，单件 1–3 万字符（`if "…" not in text`）
- **依据**：`not in text` 只证明字符串**没出现**，不证明"被正确使用"；而同一脚本里另一些检查（216 行 `REDEF_TOKENS`）是批量禁词——同类里"禁词"正当、"必须存在"偏弱，混在一处容易被一起当成强判据。
- **代码**：
```python
if "it.verdict == Verdict.DENY" not in text:
    ...
if "CODE_COMBO_PREFIX" not in text:
    ...
return [f"D6 重定义了上位类型：{tok}" for tok in REDEF_TOKENS if tok in text]
```
- **建议改法**：`not in text` 这类保留（禁词正当），但"必须存在"的几条改成断言出现次数或所在函数段。

### 低（4 条）

#### L-1 `bodyOf` 的右边界只认 `private fun`
- **file:行**：`AmendContractWiringGateTest.kt:40`
- **扫的范围**：`PlanController.kt`（**49,693 字符**）内已锁片段，边界判断 `rest.indexOf("private fun ")`
- **依据**：`retireContractForAmend` 到下一个 `private fun` 是 **367 字符**；到下一个**任意** `fun`（含 internal/public/@Composable）是 **1,047 字符**——差 **2.8 倍**。中间插一个 internal 函数，窗口静默变大。
- **代码**：
```kotlin
val end = rest.indexOf("private fun ").takeIf { it > 0 } ?: rest.length
return rest.substring(0, end)
```
- **建议改法**：边界正则改成 `\n\s*(?:private|internal|public|protected)?\s*(?:@\w+\s*)?fun\s`，认所有可见性。

#### L-2 `fnBody(code, "fun answerGroup(", "fun stop(")` 窗口 10,817 字符
- **file:行**：`AskQuestionGroupTest.kt:279`
- **扫的范围**：`RunEngine.kt` 内两锚点之间，实测 **10,817 字符**（全文 273,308）
- **依据**：已锁片段（比全文好），但 1 万字窗口远超"一个函数体"；`answerGroup` 之后如果插了新函数，断言范围跟着变大。
- **代码**：
```kotlin
val answerGroup = fnBody(code, "fun answerGroup(", "fun stop(")
assertFalse("answerGroup 不许碰 choiceResult（御批通道）", answerGroup.contains("choiceResult"))
```
- **建议改法**：右锚点改成"同缩进的下一个 `fun`"，或直接按括号配平取函数体。

#### L-3 `495判据⑤_缺读数收尾不碰 376`
- **file:行**：`EvolutionWiringGateTest.kt:203`
- **扫的范围**：`substringAfter("private fun stopWithoutReading(").substringBefore("fun proposals()")`，实测 **1,189 字符**
- **依据**：已锁片段；但 `substringBefore` 的锚点若不存在会**返回整段**（窗口从 1,189 涨到文件余下全部），且没有守卫。
- **代码**：
```kotlin
val body = src.substringAfter("private fun stopWithoutReading(").substringBefore("fun proposals()")
assertFalse("没法验那一支不许换表（apply 只发生在有读数的链上）", body.contains("EvolutionLoop.apply("))
```
- **建议改法**：改成 `bodyOf` 并加 `assertTrue(body.isNotEmpty())`；或锚点用正则 + 断言两锚点都存在。

#### L-4 `坏文件要进日志（只报事实，不改判据）`
- **file:行**：`app/src/test/java/com/example/zhengdao/baopu/MemoryBrokenVisibilityTest.kt:151`
- **扫的范围**：`RunEngine.kt`（**273,308 字符 / 6,430 行**）整行扫（同行合取两个 token）
- **依据**：整行扫 273,308 字符，但要求**同一行**同时含 `log(` 与 `记忆读侧`，约束比单 token 强；仍不保证这行在坏文件分支里（别处一行同时含这两个词也能过）。
- **代码**：
```kotlin
assertTrue("坏文件要进日志（只报事实，不改判据）",
    src.lineSequence().any { it.contains("log(") && it.contains("记忆读侧") })
```
- **建议改法**：先 `bodyOf` 锁坏文件分支，再查该行；或改成 `firstOrNull` 拿行号后断言行号在分支内。

---

## 三、分级依据（尺子先摆出来）

| 档 | 定义（本次采用） | 本例特征 | 读数怎么来的 |
|---|---|---|---|
| **高** | 整文件扫，且断言只证明"存在"（不证明位置／关系／唯一）；**或**找不到目标时静默放行（空串、提前 return） | H-1 关系被换成并存；H-2 空串恒真；H-3 "必须经"只查标识符 | 被扫文件字符数（脚本读数）＋ 断言体形态（贴代码） |
| **中** | 整行扫（`any`／`firstOrNull`），或整文件扫但声称本身就宽（"这个文件里要有"） | M-1～M-7 | 行数／字符数 ＋ 声称范围（函数名可定位） |
| **低** | 已锁片段，但窗口 ≥ 40 字 | L-1～L-4，窗口 367／1,047／1,189／10,817 | 锚点间字符数（脚本实测） |

> 派工单把"高"写成"整文件扫 **＋** 否定词放行"。本清单按**同一实质标准**归并：凡是"只证明存在、不证明位置/关系"的整文件扫都进高（H-1/H-3），凡"找不到就放行"的也进高（H-2）。这一处归并写明在这里，不藏在行文里。

---

## 四、一个总病根，一个总解药

**病根**：这些判据要证明的是**关系**（"只在 A 里调"、"两把锁不共"、"必须经白名单"），断言写的却是**存在**（"文件里有这个串"）。存在性断言天生只多不少：**多一处就该红的时候，它照样绿。**

**解药仓库里已经有**，只是没统一用：

| 工具 | 位置 | 能力 |
|---|---|---|
| `bodyOf(src, decl)` | `AmendContractWiringGateTest.kt:37` | 从声明到下一个 `private fun` |
| `fnBody(src, a, b)` | `AskQuestionGroupTest.kt`（同文件） | 两锚点之间 |
| `region(src, a, b)` | `AdoptPreviewWiringGateTest.kt:42` | 同上 |
| `firstOrNull { it.contains(...) }` | `BackupSourceGateTest.kt:44` | 拿到**命中的那一行**（可再判行号） |

**统一用 `bodyOf` 并堵掉空串，14 条里 11 条能直接消掉**（H-2/H-3、M-1～M-6、L-1～L-3）。剩下的 H-1（关系型）与 M-7（Python `not in text`）要单独改断言形态。

---

## 五、这张清单不做什么

- **不改判据、不改代码**：本文档不动任何 `.kt`／`.py`；改动只有 `docs/`（R4/R5 由 `git status` 验）。
- **不跑测试**：风险依据是**静态读数**（字符数、行数、断言形态）＋ 机制推理；**没有**在变异后跑 Gradle 取证。要变成"① 真跑"，需另开一单：改坏一处 → 跑该测 → 看是否仍绿。那是改代码，本单边界外。
- **不排优先级**：只分风险档，不说"先修哪个"——排序是总管的事。
- **不改 1056/1118/1119 等文档**：与它们无关。
