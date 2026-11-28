# 依赖方向闸（954-C · 2026-11-28）

> 闸脚本：`tools/check-dep-direction.py`（只读扫描，不跑构建，不搬包）
> 存量账：`tools/dep-direction-baseline.json`（只许减少）｜用法：`python3 tools/check-dep-direction.py --help`

## 为什么先立闸（为什么先只做 C）

954-A（搬 `:worldmodel` 成真模块）与在飞的 947/948/925/926/928/931/894 **全部同域**，现在搬包必撞。
所以本单不动包、不改任何 import（零生产改动），先把「谁不许 import 谁」**钉成机检**：
下面这张规则表就是真源（`<!-- dep-rules -->` 括起的机读表），脚本解析后取 sha256 存进基线的
`rules_hash` —— **改规则表必须连基线一起动**，改了不认＝红。

## 三条断言（规则表为真源，脚本只是执行器）

| 规则 | 一句话 | 现状（首次基线 2026-11-28 @ 81656bb16） |
| --- | --- | --- |
| R1 | `:app` 的 `baopu/state/**` 不许 import `ui/`、`baopu/agent/`、`bridge/`、`browser/` | 0 违规 |
| R2 | `baopu/state/**` 不许 import `android.*` 的 UI/Context 类（例外逐条白名单） | 1 处 → 已登记白名单 |
| R3 | `:policy` / `:core` 不许 import 任何 `com.example.zhengdao.baopu.*` | 0 违规 |

<!-- dep-rules:start -->
| 规则 | 扫描根 | 禁止 import 目标 |
| --- | --- | --- |
| R1 | app/src/main/java/com/example/zhengdao/baopu/state | com.example.zhengdao.ui.* / com.example.zhengdao.baopu.agent.* / com.example.zhengdao.bridge.* / com.example.zhengdao.browser.* |
| R2 | app/src/main/java/com/example/zhengdao/baopu/state | android.view.* / android.widget.* / android.webkit.* / android.content.Context / android.content.ContextWrapper / android.content.ContextThemeWrapper / android.app.Activity / android.app.Application / android.app.Dialog / android.app.Fragment |
| R3 | policy/src/main/java + core/src/main/java | com.example.zhengdao.baopu.* |
<!-- dep-rules:end -->

## 匹配口径（别猜）

- 只扫上表三处 **main 源集**，测试源码不扫；只认 `.kt` / `.java`；
- 只认去注释后的 `import` 行；`import x.y.*` 通配按前缀命中；`as` 别名剥掉再判；
- 目标以 `.*` 结尾＝前缀（整包含子包）；不带＝精确类名全等；
- R2 的「UI/Context 类」＝上表闭集＋三个 UI 整包。**androidx 不在本闸范围**：state 现存的
  `androidx.core.content.edit`（FictionMode.kt）是 SharedPreferences 的扩展函数，属存储、
  不算 UI/Context（已审）；要扩这个闭集＝改规则表，得连基线 `rules_hash` 一起动；
- R3 的包名注记：`:policy` 自己的源码就放在 `com.example.zhengdao.baopu` 包里（293 抽匣没改
  包名），同包引用不需要 import；**显式写出来的 `import com.example.zhengdao.baopu.…` 一律按
  R3 违规算**（与 `PolicyBoundaryGateTest` 的闭集口径一致，不许用显式 import 打进 :app 的 baopu 类）；
- 白名单按（规则, 文件, import 目标）三元组匹配；下面表里的「行」是审阅指针，
  行号漂了不红，三元组对不上才红；
- 基线 `debt` 里的存量是「认了账的现状」：正常跑只列出、退出 0（G3 首次全列出不修）；
  「有违规退非 0」指的是四类红：新增 / 基线该减 / 白名单未登记或过期 / 规则被改·被关·扫描面缩水。

## 白名单（逐条登记：文件:行 + 为什么允许）

<!-- dep-whitelist:start -->
| 规则 | 文件 | 行 | import | 为什么允许 |
| --- | --- | --- | --- | --- |
| R2 | app/src/main/java/com/example/zhengdao/baopu/state/fiction/FictionMode.kt | 15 | android.content.Context | 759 批虚构题材开关，照 649 房型：闸门与设置页读同一个键，`FictionModeGate` 是唯一读写口；`Context` 只用来摸 `SharedPreferences`（MODE_PRIVATE 读布尔），不碰任何 View/Activity/Dialog；关着时零注入、与「没有本单」逐字节一致。954-C 首次基线登记。 |
<!-- dep-whitelist:end -->

## 存量基线：`tools/dep-direction-baseline.json`（只许减少）

- **首次基线（2026-11-28 @ 81656bb16）**：全量命中 1 处＝R2 的 `FictionMode.kt:15`
  （上表，已登记白名单）；R1=0、R3=0，`debt` 为空。
  扫描面下限：R1=302、R2=302、R3=29（各 main 源集文件数，脚本建档时现算）。
- **还债流程**：修掉一条 → `python3 tools/check-dep-direction.py --update-baseline` 收账
  （`debt` 删那条、扫描面下限刷新）→ 基线变小，入库。**这是基线唯一允许的变化方向。**
- **不许做**：把新违规沉进基线（`--update-baseline` 直接拒，新增违规必须修掉）；
  把 R2 命中沉进基线（只能走白名单，G2 逐条登记）；关规则 / 砍扫描面 / 偷改规则表
  （规则被关、扫描面缩水、`rules_hash` 不符都红）。
- 退出码：0＝现状与基线+白名单一致；1＝四类红；2＝基线/表格缺失损坏（删表不许变绿）。

## 夹具与变异（`--selftest` 全覆盖，全在临时目录，不碰仓库）

| 例 | 动作 | 期望 |
| --- | --- | --- |
| F1 | state/thermo 加一行 `import …ui.…` | 红·新增，非 0 |
| F2 | R2 命中但白名单没登记 | 红·白名单未登记 |
| F3 | 顺手改 import（命中消失） | 红·白名单过期 / 基线该减 |
| F4 | 基线不在库 / 收账想把新违规沉进基线 | 红（2 / 1）——「只许减少」缺了就红 |
| F5 | 命中全在白名单 | exit 0 |
| V1 | 关规则①（基线钉着、这次没跑） | 红·规则被关 |
| V2 | 白名单条目与实际 import 对不上 | 红·白名单未登记 |
| V3 | 改 import 让基线变小 | 红·基线该减；收账后 debt 只减 |
