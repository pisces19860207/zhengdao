# 裁定 · 989 闭式几何应用题判定器不接入生产链（1488）

- 批次：1488（`feat/applied-wiring-decision`｜树 `wt-1488`）
- 裁定对象：`app/src/main/java/com/example/zhengdao/baopu/geometry/applied/` 四件（`AppliedJudge`／`AppliedParams`／`AppliedSheet`／`AppliedGuard`，含 `AppliedFormulas`）
- 裁定结论：**裁定不接**（B 档），不立装配单
- 由来：998 报告 `docs/批次报告/998-989复查-交付-2026-12-21.md` §八「12-17 接入判据未达成，需另立装配单（WorldModel 门面加读取口）或在 DSH 验收时裁定」——本文件就是该二选一中的「裁定」，取代「另立装配单」选项。
- 机器钉子：`app/src/test/java/com/example/zhengdao/baopu/geometry/applied/AppliedNotWiredDecisionTest.kt`（生产源码出现本包引用即红；要接线先改本裁定并同步钉子）。

## 一、事实（R1 · 三步查，2027-01-01 实测于 `origin/main b94a6b3e5`）

| 步骤 | 查法 | 结果 |
|---|---|---|
| ① 类名/对象名 | `git grep -n -E "AppliedJudge\|AppliedResult\|AppliedSheet" -- app/src/main/java` | 仅命中本包 4 文件自身（object/data class 声明与包内互引） |
| ② 公开方法名 | `git grep -n "Applied"` 全 main 区分大小写；`AppliedGuard.(absoluteHit\|simulationHit\|rejectNoPremise\|rejectAll\|noteHit)`、`AppliedJudge.check`、`AppliedSheet.of` | 包外零命中；唯一包外级调用是 `AppliedSheet.kt:47/56`（包内） |
| ③ 薄封装/门面 | `git grep -n "geometry\.applied"`（import 扫描）；`WorldModel.kt`／`SimStep.kt` 定向 grep | import 仅本包 4 文件的 package 行；`WorldModel`／`SimStep` 零引用。注意 `baopu.state.geometry.applied`（Entry/Opening/Incarceration，779/742/1072）是**另一个包**，其接线路径（`SceneJudge.kt:25-26`、`SceneNode.kt:14`）与本裁定对象无关 |
| ④ 全仓补充 | `git grep -l -E "AppliedJudge\|…\|baopu\.geometry\.applied"` 全仓 | `core` 等其它模块源码零命中；命中仅：本包 main、6 个测试文件、docs/tools |

结论复述：998 §八「零生产调用点」在 `b94a6b3e5` 仍成立，本包在 main 是纯存量。

## 二、为什么裁定不接（可验收理由）

1. **它不属拍内生理链**。判定器是「刚体直杆 × 矩形直通孔 × 标量门外净空/转向半径」的闭式解析问答（`AppliedSheet.kt:13-31` 模型边界），零采样零迭代，判的是一次性几何应用题。`SimStep` 八阶段是生理状态推演，没有「杆能不能穿门」这一问；硬塞进生理八阶段＝为凑接线改变模型口径，998/派工单均明令禁止。
2. **生产侧没有参数真源**。`Gate(H,W,T)`／`Pole(L,D,rigid)`／`Space(outsideClearance,turnRadius)` 是厘米级原始测量值；生产卡与场景数据没有这一层数据（场景链同类问题走的是 742 批 `OpeningJudge` 的**档位制**三参数：孔心高度档/内径档/壁厚档，由场景卡供参、已接 `SceneJudge`）。接 WorldModel 门面只能靠默认值或猜测造参——违反「缺参不判、不扩大输入」铁律，等于虚构能力。
3. **双判定器并存是刻意分工，不是欠账**。922 审计（`docs/专题/审计-基础科学能力矩阵-2026-12-16.md:152-153`）已记录：同一「穿孔/通过」应用问题存在 779/742/1072 三件档位化（生产链）与 989 解析闭式（离线）两族。989 的现存价值是 984 M5 判据里的**第二独立算法路线**（解析闭式 vs GJK/EPA 数值迭代，对拍防同源盲区，见 `docs/M5样板-几何.md` §1）与 989/998 基准回放——它是验证基准设施，不是运行时能力。把它当「可用生产能力」接线反而会破坏这一定位。
4. **仓库既有口径**：离线判定表的消费欠账按「谁要读，先在欠账上登记」记账（`docs/entry-coverage.md` B 区各条同款）；没有任何生产模块登记过要读 AppliedSheet。

## 三、消费状态变更记录

| 记录处 | 原状态 | 现状态 |
|---|---|---|
| 998 报告 §八「12-17 接入判据未达成…需另立装配单或裁定」 | NOT_WIRED 档存量、待装配单或裁定 | **本文件裁定：不接**（998 报告原文不动，属历史结论） |
| 922 审计矩阵 :153「989 闭式几何应用题 NOT_WIRED」 | NOT_WIRED（时点快照 2026-12-16，不回改） | 该快照行的「NOT_WIRED」自此由**本裁定**定性为「裁定不接」而非「欠装待接」；以后引用该行须按本裁定校准 |
| `docs/M5样板-几何.md` | 989 旧期望未标注 | 1488 已加 998 `errata_998` 校准注记（R4，最小补注） |

## 四、若未来要接，需要什么（解除条件，三条件缺一不接）

1. **真实输入源**：先有能产出 `Gate/Pole/Space` 八个原始数值的真源（例如用户卡片/测量工具输入的连续量），且不脑补默认值；档位制场景卡不是这个真源。
2. **明确消费场景**：一个真实调用方（候选形态：agent 工具「几何应用问答」，走 GuardPipeline 口径闸＋`AppliedGuard` 绝对化禁令，出口 `AppliedResult.line()`）——不是生理八阶段、不是 SimStep 拍内读数。
3. **走装配单**：按 12-17 判据给 WorldModel 门面（或工具注册表）真实调用点 file:行＋测试；接线批次须更新本裁定第三节、删除或改写钉子测试 `AppliedNotWiredDecisionTest`（该测试红＝裁定仍然有效）。

三态/缺参不判/几何数值与边界语义在裁定前后**一字不改**：`AppliedJudge`/`AppliedSheet` 本体 989/998 口径冻结，既有基准 `docs/geometry/applied-gate-baseline-989.json`（含 `errata_998`）与 `applied-param-recheck-baseline-998.json` 不动。
