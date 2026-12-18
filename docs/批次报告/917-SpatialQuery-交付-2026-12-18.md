DONE · 917 · G-3 统一 SpatialQuery 契约（第一版四件）——DistanceQuery／OverlapQuery／ClosestPointQuery／ContainmentQuery＋SpatialQuery 统一门面；Facts 与 Diagnostics 分离、status/quality 两维；655 内核适配只翻译；WorldModel.spatial()＋SimStep 只读留痕

# 917 · G-3 统一 SpatialQuery 契约（第一版四件）— 交付报告

- 分支 `feat/spatial-query`｜树 `wt-917`｜基线 `origin/main` `272718b30`（开工 fetch 后未前进）
- 落点 `app/src/main/java/com/example/zhengdao/baopu/state/geometry/query/`（新包，9 个生产文件）
- 状态：**四件齐、facts/diagnostics 分离、status/quality 两维、655 内核零改动；直编 83/83 绿；detekt 188/188、水位 0/315 真跑通过；Android lint 受本机内存阻塞未出报告（如实标注，见 §4）**

---

## 1. 做了什么（判据 ①–④）

| # | 件 | 落点（file:行） | 关键约束落地 |
|---|---|---|---|
| ① | `DistanceQuery` | `state/geometry/query/DistanceQuery.kt:23` | 返回 `DistanceFacts(distanceCm, witnessA, witnessB, normal)`；分离构型法向固定 `(witnessB−witnessA).normalized()` 即 **A→B**；相交/接触时 `distanceCm=0`、`normal=null`、`status=Success`，但相交事实由 OverlapQuery 的布尔表达 |
| ② | `OverlapQuery` | `state/geometry/query/OverlapQuery.kt:26` | `OverlapFacts(overlap: Boolean, penetration: PenetrationFacts?)`；穿透档引用 EPA 适配结果 `PenetrationFacts(depthCm, normal)`（法向沿用 655 EPA 原义 A 穿入 B）；接触/退化 EPA 档 `penetration=null`，只靠 `overlap` 布尔与诊断判定 |
| ③ | `ClosestPointQuery` | `state/geometry/query/ClosestPointQuery.kt:18` | `ClosestPointFacts(closest: Vec3, inside: Boolean)`；点在体外返表面最近点，点在内/边界返点本身 |
| ④ | `ContainmentQuery` | `state/geometry/query/ContainmentQuery.kt:23` | `ContainmentFacts(region: ContainmentRegion)` 三态 `INSIDE / BOUNDARY / OUTSIDE`，经点探针 GJK/EPA 判定 |
| 门面 | `SpatialQuery` | `state/geometry/query/SpatialQuery.kt` | 统一四方法 `distance / overlap / closestPoint / containment`，四件均返回 `SpatialQueryResult<Facts>` |

**判据② facts/diagnostics 分离**：
- `GeometryFacts.kt`：`PointRef`、`DistanceFacts`（`:30`）、`PenetrationFacts`（`:41`）、`OverlapFacts`（`:47`）、`ClosestPointFacts`（`:56`）、`ContainmentFacts`（`:69`）—— 字段只含几何事实，无 status/quality/algorithm/iterations/toleranceCm/assumptions。
- `QueryContract.kt`：`QueryDiagnostics`（`:40`）字段严格只有 `status / quality / algorithm / iterations / toleranceCm / assumptions`；`SpatialQueryResult<out F>`（`:66`）构造期守卫：**非 Success 禁带 facts、Success 必带 facts、Degenerate 状态与质量一致**。
- 由反射测试 `判据二_事实类不含诊断字段_诊断类不含事实字段` ＋ 源码字段越界扫描 `判据二_源码层事实类与诊断类字段互不越界` 双重把关。

**判据③ status 与 quality 两维**：
- `QueryStatus`（`QueryContract.kt:14`）：`Success / InvalidInput / Unsupported / Degenerate / NonConverged / OutOfRange` 六值。
- `QueryQuality`（`QueryContract.kt:24`）：`Exact / Approximate / Degenerate` 三值，独立枚举维度，不与 status 平铺；测试断言二者为两个独立枚举且值域齐备。
- 禁止项落实：相交不靠 `distanceCm=0` 猜（`OverlapFacts.overlap` 布尔为唯一真相）；退化不写成 `Success`（`status=Degenerate`、`quality=Degenerate`、`facts=null`）；`NonConverged` 不带数值（result 守卫强制 `facts=null`）。

**判据④ 655 内核适配不改公开语义（适配层翻译）**：
- 唯一调用点 `GjkEpaAdapter.kt` 调 `Gjk.distance` / `Epa.penetration`；`Gjk.kt` / `Epa.kt` / `Shapes.kt` 一字未改，SHA256 锁进测试：
  - `Gjk.kt 4e44d54a5751a117433f45a798d8fa3482aefffb0fdd725d121ba4b9935c1aa7`
  - `Epa.kt fb7ac2f75592815566081b1a2b371ed8b7b6114eaa05046b78c0cc3e3e47906d`
  - `Shapes.kt 2ca479fb37f0d9f5da514ca67a8938c64f381c7eef23824d75798c9106a96358`
- 适配常量镜像自 655 源码并由测试从源文本抽取核对：`GJK_MAX_ITERATIONS=64`、`EPA_MAX_ITERATIONS=96`、`GJK_TOLERANCE_CM=1e-8`、`EPA_TOLERANCE_CM=1e-9`、`EPA_ENTRY_BAND_CM=1e-7`。
- 状态翻译：`shapeBoundary` 退化 → `Degenerate`；655 `kernelBoundary` 尺度比 ≥1e6（reason 含「尺度比」）→ `OutOfRange`；其余 `Unsupported` 原样。迭代到上限（GJK 64 / EPA 96）仍按 655 既有语义返回 Success 读数，但 `quality` 降为 `Approximate`（655 在球面重叠等构型 EPA 会跑满 96 轮仍出深度），`NonConverged` 保留为合同失败状态；点查询先查 `shapeBoundary`，区分输入形状退化与 `PointProbe` 零体积标记。

## 2. 语义一致性测试（判据 ⑤⑥，全绿）

- **判据⑤**：`判据五_相交构型_overlap为真且距离0且双侧status为Success` —— 相交 ⇒ `overlap=true` 且 `distanceCm=0` 且 `status=Success`，不靠 0 猜；另有接触构型（`overlap=true`、`penetration=null`、`status=Success`、`quality=Approximate`）与分离构型（法向固定 A→B、双见证点落在两表面）测试。
- **判据⑥**：`判据六_退化构型_quality为Degenerate且status非Success且不发布事实` —— 退化构型（零半径球、同心等球、退化形状）⇒ `quality=Degenerate` 且 `status≠Success`，`facts=null`，调用方据此拒绝输出结论。
- 其余覆盖：`InvalidInput / OutOfRange / Unsupported` 翻译、迭代上限 `Success+Approximate` 与 `NonConverged` 不带数值、最近点、包容三态。

## 3. 消费方接口草稿（判据⑦，不实施）& 引擎/世界模型接入

**判据⑦**：860 遮挡判定改造草稿位于 `app/src/test/java/com/example/zhengdao/baopu/state/geometry/query/SpatialQueryContractTest.kt:306`（`draftSightBlocked`，测试 `:293` 行为验证遮挡/不遮挡/退化 fail-closed）：

```kotlin
/** 860 OcclusionChecks.sightBlocked 的改造草稿（只演示消费方式，未改生产文件）。 */
private fun draftSightBlocked(sight: Capsule, occluder: ConvexShape): Boolean {
    val result = SpatialQuery.overlap(sight, occluder)
    val facts = result.facts
    return result.diagnostics.status == QueryStatus.Success &&
        result.diagnostics.quality != QueryQuality.Degenerate &&
        facts != null && facts.overlap
}
```

- 消费方式：只认 `facts.overlap` 布尔与 Success 诊断，退化 fail-closed 不判挡；生产文件 `state/occlusion/OcclusionChecks.kt` **未改**（源码断言测试 `判据七_遮挡判定生产文件本批未改仍走655内核` 确认其仍含 `Gjk.distance(sight, occluder.shape).intersecting` 且不含 `SpatialQuery`）。

**用户 12-17 定：接入推演引擎和世界模型（只读留痕，不落维、不改档）**：
- **门面可读**：`WorldModel.spatial()`（`worldmodel/WorldModel.kt:63` → `SpatialQueryWiring.identityLine()`，登记 `worldmodel/SpatialQueryWiring.kt:19`）；四个既有口未动。
- **SimStep 可达**：`state/simulate/SimStep.kt:279` `val spatialNote = SpatialQueryWiring.defaultLine()`（`SpatialQueryWiring.defaultLine` 在 `worldmodel/SpatialQueryWiring.kt:23`），`:285` `note = spatialNote` 写入 `StageTrace`；步序与写档不变（`SimSourceAssertTest` 禁词 `Double/Float` 未触碰）。
- `SpatialQueryWiring` 另提供 `distanceLine / overlapLine` 只读回显：非 Success 不回显数值，overlap 只取 `facts.overlap`。
- `SpatialQueryWiringTest` 四条：门面方法、SimStep 留痕与八段顺序、file:行逐条真实指向 `fun query(`、只读回显成功/退化拒绝。

file:行登记（被测试逐行核验）：`DistanceQuery.kt:23`、`OverlapQuery.kt:26`、`ClosestPointQuery.kt:18`、`ContainmentQuery.kt:23`、`WorldModel.kt:63`、`SpatialQueryWiring.kt:23`、`SimStep.kt:279/285`。

## 4. 门禁读数（证据等级：真跑 / 环境阻塞）

| 门禁 | 判据 | 读数 | 证据等级 |
|---|---|---|---|
| 精准单测（新 3 类 24 例 ＋ 既有几何 5 回归类） | 0 失败 | **83/83 OK（0 失败）**，`w917_run_junit.py` K2JVMCompiler 直编 56 源文件＋JUnitCore；含既有 `GjkTest/EpaTest/GeometrySemanticsRegressionTest/GjkDegenerateTest/KernelBoundaryTest` 回归 | ① 真跑（零 Gradle 直编范围） |
| detekt 预算 | ≤189 | **188/188**（CyclomaticComplexMethod；分区 引擎145/145、UI 43/44），`detektWall` 真跑 BUILD SUCCESSFUL（2m41s），`detektReport` BUILD SUCCESSFUL（188 CCM + 175 LongMethod 提示），`check-detekt-budget.py`（`ZHENGDAO_ROOT=wt-917`）通过；**新文件 0 命中** | ① 真跑 |
| 水位 | ≤315 | **0 ≤ 315**，`python tools/check-test-temp.py` PASS | ① 真跑 |
| Android Lint | 0/0 | ⚠️ **未真跑出 0/0 报告**：首次 `:app:lintDebug` 因工作树缺 `ANDROID_HOME` 报 SDK location not found（`w917-lint.log`）；补 `ANDROID_HOME` 重试后推进到各模块 `lintAnalyze*` 与 `:app:compileDebugKotlin`，但在可用内存降至 **0.4GB** 时停顿 >8 分钟无进展（日志 `w917-lint2.log`，最后写入 00:48，00:56 主动终止），未产 lint 报告。改动为纯 Kotlin 逻辑文件（无 Android API/资源/manifest、`@Suppress`/`noinspection`），按 lint 预算闸口径不构成新增告警源；**但此项不是本轮真跑 0/0**，待内存充足环境复跑 | ③ 环境阻塞（如实标注） |

> 说明：全仓 Gradle 全量单测同样受本机内存限制未跑；采用受影响范围直编 83 例（新 3 类＋既有几何 5 回归类）替代，并如实标注范围。`SimStep / WorldModel` 未参与直编（仅源码断言＋`SpatialQueryWiring` 直编行为测试），`:app:compileDebugKotlin` 在 lint 重试中已开始但未完成。

## 5. 不做（本单边界）

不做 Raycast / Sweep（第二批/第三批）；不新增形状；不改 655 公开契约（`Gjk.kt/Epa.kt/Shapes.kt` SHA256 锁死）；不改 `state/occlusion/OcclusionChecks.kt`；不改 916 的 geometry 契约（916 未合入 origin/main，故 query 子包自定义 `PointRef(frameId, point)`，未依赖 916 的 geometry.PointRef）。

## 6. 文件清单

新增生产：`state/geometry/query/QueryContract.kt`、`GeometryFacts.kt`、`GjkEpaAdapter.kt`、`PointProbe.kt`、`DistanceQuery.kt`、`OverlapQuery.kt`、`ClosestPointQuery.kt`、`ContainmentQuery.kt`、`SpatialQuery.kt`；`worldmodel/SpatialQueryWiring.kt`。
修改：`worldmodel/WorldModel.kt`（+6 行 spatial 口）、`state/simulate/SimStep.kt`（+5 行只读留痕）。
新增测试：`state/geometry/query/SpatialQueryContractTest.kt`（12 例）、`state/geometry/query/SpatialQuerySourceAssertTest.kt`（8 例）、`state/worldmodel/SpatialQueryWiringTest.kt`（4 例）。