# Rust 边界裁定（985）· 数值热路径测量

> 第九百八十五批。树 `wt-985`｜分支 `feat/rust-boundary`｜基线 `origin/main` @ `45d5a5b4e`（开工 `git fetch` 后 0 0）。
> **本单不做迁移**：只做测量与裁定；不改生产（提交仅 docs ＋ 工具房脚本，工具房在仓外 `_zd-toolroom`）。
> 前置纪律：E-210（变异/读数期间禁并发 Gradle）——本单全程**零 Gradle 任务**（微基准走工具房直编路线，与 880 shadow-batch 同法）；E-211（增量产物残留）——基准产物每次进新临时目录、`finally` 强删，全程未出现 `ExceptionInInitializerError` / `NoClassDefFoundError`。

## 0. 口径与方法（先立尺，再上表）

| 项 | 口径 | 依据 |
|---|---|---|
| 「一步」 | RunEngine 一次模型轮次（确认批不计步） | RunEngine.kt:4 |
| 「一轮」 | 一次用户任务的 run（轮开跑算一次的注入在步循环外） | RunEngine.kt:2367–2368 注释「轮开跑算一次、每步同一份」 |
| 单步预算 | **1,000 ms（下界锚）**。一步含一次 LLM 轮次：readTimeout 60 s（RunEngine.kt:783）、流等待 90 s（RunRules.kt:169），无本地快路径 ⇒ 步墙钟秒级起步；占比表另给 100 ms / 1 s / 5 s 三档敏感性，结论对锚不敏感 | 本行＋§三表 |
| 频率方法 | 静态调用链清点：全 `app/src/main` import＋调用点 grep（含包内互调区分）×装配态判读（开关/未装配短路）；与 `docs/geometry-semantics.md` §四受影响调用方清单（7 处，2026-11-23 grep 实核）交叉核对 | §一表「依据」列 |
| 成本方法 | 工具房直编微基准：kotlin-compiler-embeddable 2.2.10 直编 wt-985 `state/geometry` 13 文件＋基准件（不复制不改源），JBR 25.0.4 桌面 JVM 跑；3 函数 11 场景，每场景预热 500＋实测 10,000 次取中位（≥1000 判据按 10 倍余量过）；防死代码消除（blackhole 校验和回显） | 工具房 `03-verify/kernel-bench-985/`（§六） |
| 占比判据 | 频率 × 单次成本 ÷ 单步预算；**>1% 判热** | 派工单 |

**平台声明（诚实条款）**：微基准跑在 Windows x64 桌面 JVM，非真机。标量代码真机通常慢 2–5×。本文所有「先不动」结论在 0% 生产频率下对任何平台系数稳健；「若激活」推导行用的桌面价是**乐观下界**——真机只会更高，方向不变，接线时须真机复测（记入翻案门槛）。

## 一、读数表①：调用频率（生产运行链）

**总读数：五个候选内核在生产接线下的调用频率全部为 0 次/步、0 次/轮。** 没有任何一条从步循环/轮循环可达的活链。

| # | 候选 | 生产频率 | 断链点与依据（哪条链、断在哪） |
|---|---|---|---|
| 1 | geometry（GJK/EPA/可达） | **0 次/步·轮** | ① 唯一每轮数值入口＝校准注入：RunEngine.kt:2368 → `CalibrationWiring.notes`，其内三道短路（CalibrationWiring.kt:82 空文本 / :83 开关 / :89 readback 未装配即空表），且 `compoundProvider` 在 notes() 里**根本不被调**（仅 resetForTest:140 引用）；② 腔隙复合链总开关关闭：BaopuRuntime.kt:538–540 `CompoundWiring.install(..., enabled = false)` ⇒ CompoundWiring.kt:37 `if (!current.enabled) return emptyMap()`；③ zone/cavity/bearing/containment 四包零生产调用者：`ZoneStateQuery`/`ZoneAdapters` 仅包内互调（import 扫描）；`BearingReach.judge` 唯一调用在测试（BearingReachTest.kt:25）；`ProxyLegality.check`/`StanceLegality`/`TwoBodyCollision` 零包外调用；`SnapshotAssembler` 唯一调用＝SnapshotExample.kt:59（main 源集示例件）。geometry-semantics.md §四的 7 处消费方**全部落在上述零调用包内**——静态 import 43 文件 ≠ 运行时可达 |
| 2 | optical（FOV/遮挡/可见三态） | **0** | `state/view`（Frustum/Projection/ViewChecks）无包外生产消费者（import 扫描全 main 仅包内）；FrameGrades.kt:15 自述「零装配：不产工具、不进闸、不写库」；presence 矩阵被 869 降级为参考件、源码门禁钉死不许判据调用（980 ⑦行） |
| 3 | thermo/fluid/erect 数值插值 | **0** | Thermo.kt:4 自述「只读、纯函数、零装配、零落库」；ErectSource.kt:13 自述「零 IO、零随机、零时钟、零装配」；`LightPhysiologySolver.solve` 唯一调用点 CalibrationPhysiology.kt:89，而其入参缝 `sceneProvider` 装配层明确「保持未绑」（CalibrationAssembly.kt:85–87 注释＋:113 置 null）⇒ 生产不可达；thermo 仅经 zone 被 3 处引用，zone 自身零调用者 |
| 4 | math/units（换算与容差） | **0（作为内核）** | 无 UnitSystem/MathPolicy 包（980 ①：M0，容差散装 155 处/47 文件、单位后缀 662 标识符/59 文件——是**代码分布度**，不是运行频率）；现存的换算/容差是常量表＋内联算术（CavityTolerances.kt:17–27、Gjk.kt:85–86），只随宿主内核被调 ⇒ 宿主全零 ⇒ 0 |
| 5 | 统计/不确定性 | **0** | 无专属包（980 ⑪：M0，全 state 无 variance/stddev 命中）；`PrepuceUnknownStats` 零包外调用；`VariantSampler` 零包外调用（723 链取的是 JSON 文本，CalibrationAssembly.kt:93）；Halton 采样只活在 geometry/bearing 包内部 |

**若激活的结构数（供§三推导用，非现产频率）**：`BearingSampler.evaluate` 每次调用固定 8,192 个 Halton 采样（BearingGeometry.kt:66 `SAMPLES = 8192`）＋离散细化 ≤144 候选（REFINE_ROUNDS=3 × 4 关节 × 4 向 × 3 种子，BearingGeometry.kt:67–68、BearingSampler.kt:137–163）；GJK/EPA 只在「新最优且 err≤带+2cm」（BearingSampler.kt:170–174）与「进带合格」（:176–177）的构型上按 段×静置体 对数触发（:228–253），每对 1×GJK、dist≤0.5cm 再 1×EPA（:258–266）。`Reachability.ofChain` 长链采样默认 1,024（Reachability.kt:39）。

## 二、读数表②：单次成本（µs/次 · 中位 · 每场景 n=10,000）

被测三函数＝候选①点名件（GJK/EPA/可达）。生产源零改动直编；输入全显式写死可复算。

| 函数 | 场景 | 输入（cm） | 中位 µs | p10 | p90 |
|---|---|---|---|---|---|
| `Gjk.distance` | 分离·球球 80cm | Sphere(0,100,0;r8)×Sphere(0,20,0;r8) | **8.3** | 5.7 | 17.7 |
| `Gjk.distance` | 分离·胶囊×椭球 | Capsule(0,90..110,0;r4)×Ellipsoid(0,20,0;5,7,4) | **7.0** | 4.5 | 13.1 |
| `Gjk.distance` | 近贴·间隙 1e-4 | Sphere(0,10.0001,0;r5)×Sphere(0,0,0;r5) | **29.5** | 27.2 | 60.2 |
| `Gjk.distance` | 穿插 0.2cm | Sphere(0,9.8,0;r5)×Sphere(0,0,0;r5) | **5.1** | 3.9 | 9.6 |
| `Gjk.distance` | 穿插·胶囊×椭球 | Capsule(0,4.7..10.7,0;r2)×Ellipsoid(0,0,0;5,7,4) | **2.0** | 2.0 | 2.4 |
| `Epa.penetration` | 穿透 0.2cm 球球 | 同上穿插对 | **397.7** | 375.6 | 632.4 |
| `Epa.penetration` | 穿透 2cm 球球 | Sphere(0,8,0;r5)×Sphere(0,0,0;r5) | **387.3** | 354.2 | 667.4 |
| `Epa.penetration` | 穿透·胶囊×椭球 | 同上穿插对 | **394.7** | 361.8 | 587.0 |
| `Reachability.ofChain` | 两关节闭式 | 2 链(10,8cm)·target=12 | **1.4** | 0.7 | 2.2 |
| `Reachability.ofChain` | 四关节采样 | 4 链(各10cm)·target=30·samples=1024 | **10.8** | 7.1 | 34.1 |
| `Reachability.ofChain` | 跨距闭式不可达 | 4 链(各10cm)·target=100 | **0.4** | 0.3 | 0.5 |

- 原始读数落盘：工具房 `03-verify/kernel-bench-985/读数-2026-11-29.md`（CHECKSUM/JVM/SELF 回显行同文件）。
- 复跑一致性：同日两次独立执行，量级一致（如 epa穿透0.2cm：407.5→397.7；reach四关节采样：21.5→10.8，p10–p90 宽带已列）。
- 读数解释两条：① EPA 价含内部先跑的一次 GJK（Epa.kt:72 `val gjk = Gjk.distance(a, b)`）；② EPA 只对 GJK 距离 ≤ `CONTACT_DIST=1e-7cm` 的对出非 null（Epa.kt 入口门），故其实测场景全为穿插对——分离对走 null 门几乎零价，不值得报。

## 三、读数表③：总量占比（频率 × 成本 ÷ 单步预算）

| 口径 | 每步内核成本 | @100ms | @1,000ms（锚） | @5,000ms | 判热（>1%）? |
|---|---|---|---|---|---|
| **生产现装**（五候选全部零调用） | **0 µs** | 0% | **0%** | 0% | **否（全候选）** |
| 若激活·下界（每步 1 次 evaluate，9 诊断，EPA 零触发） | 9×60×8.3µs ≈ **4.5 ms** | 4.5% | 0.45% | 0.1% | 否 |
| 若激活·上界（≤162 诊断，每诊断 5 对 EPA） | 162×(60×8.3µs＋5×397.7µs) ≈ **403 ms** | 403% | 40.3% | 8.1% | **是** |

- 「若激活」两行是**推导，非实测**，假设全部显式：采样环本体 8,192×0.0105µs≈86µs 忽略不计；诊断次数下界＝前缀最优 O(ln 8192)≈9（每次进带诊断要求严格刷新最优，BearingSampler.kt:170），上界＝细化候选全部诊断 9＋144＋进带 ≤9 ⇒ ≤162（BearingSampler.kt:137–163 结构上限）；对数取 段×静置体=6×10=60；EPA 触发对数 0–5/诊断。桌面价是乐观下界，真机×2–5 更高。
- 结论的三层含义：**今天 0%**（什么都不用做）；**接线日才可能过线且跨度大到 40%**（bearing 若接成每步必判，先做 Kotlin 侧预算：对数裁剪、诊断缓存、EPA 触发带收紧——同一条链里 EPA:GJK≈48:1，砍 EPA 触发数收益远大于换语言）；**Rust 排在 Kotlin 优化证伪之后**（见§四翻案门槛）。

## 四、五候选结论表

| # | 候选 | 结论 | 一句理由 | 依据 |
|---|---|---|---|---|
| ① | geometry（GJK/EPA/可达） | **先不动（Kotlin）** | 生产频率 0%，没有可被 Rust 加速的东西；内核质量已被 20 个测试文件＋915 红线钉住 | §一表1、§三表；GjkTest/EpaTest/GjkDegenerateTest/KernelFuzzTest 等 |
| ② | optical（FOV/遮挡/可见） | **先不动（Kotlin）** | 零装配零消费者（M3），先解决「有没有人用」再谈「用什么写」 | §一表2；FrameGrades.kt:15；980 ⑦ |
| ③ | thermo/fluid/erect 插值 | **先不动（Kotlin）** | 判据层自述零装配、唯一生理解算缝未绑——频率 0%；插值本身是表内线性，价在 µs 以下 | §一表3；Thermo.kt:4；CalibrationAssembly.kt:85–87 |
| ④ | math/units（换算与容差） | **先不动（Kotlin）** | 无包可迁（M0 散装）；正解是 981 已排的 UnitSystem＋MathPolicy Kotlin 收编，与 Rust 无关 | §一表4；980 ①、在飞表 981 行 |
| ⑤ | 统计/不确定性 | **先不动（Kotlin）** | 域不存在（M0），先在 Kotlin 里把读数置信度底座立起来（980 ⑩），无从谈 Rust | §一表5；980 ⑪ |

**Rust 项＝无。** 派工单第三节四条件（JNI 批量边界／963 对拍／失败回退／双实现维护成本）**不适用**；按 F3 口径记「无 Rust 项 ⇒ 四条豁免」，非漏写。

**翻案门槛（五候选共用，全部满足才重启 Rust 评估）**：
1. 前置单落地：geometry 先过 984（M5 样板域＋M6 基准）、接线上单（983 类）把零装配域接出真调用点；
2. 真机复测（非桌面 JVM）显示占比 >1%（§三敏感性表口径）；
3. Kotlin 侧预算优化（早退/裁剪/缓存）已试并被 984 基准证伪不够；
4. 届时按派工单第三节四条＋963 对拍规范（`docs/参考实现对拍.md`：独立参考实现／黄金数据 ≥20 组含六类边界／逐位对拍／差异归因）走独立单。
   **禁止逐调用跨 JNI**（P4）：上述任何翻案都必须以批量边界设计为前提，每次跨语言一批构型/一整次 evaluate，不许单对单对跨。

## 五、工具房登记（P6）

| 工具 | 位置 | 干什么 |
|---|---|---|
| kernel-bench-985 | `_zd-toolroom/03-verify/kernel-bench-985/`（`run-kernel-bench-985.py` ＋ `bench-src/KernelBench985.kt`） | 985 三函数微基准：embeddable 直编指定树的 `state/geometry`＋基准件（零 Gradle、不占构建锁、不碰工作树），11 场景 ×10,000 次取中位，出 md 读数表；`--tree` 指树、`--out` 落盘 |

索引行已记入 `_zd-toolroom/_索引.md`（仓外工具房账）。

## 六、夹具与变异自检

| 检查 | 判据 | 本单读数 |
|---|---|---|
| F1 | 只写「大约很快」⇒RED | 表①②③全部实测/装配态实核数字，无一处「大约」✅ |
| F2 | 只给 2 个结论⇒RED | 五候选逐行有结论（§四 5/5）✅ |
| F3 | 选 Rust 没写 JNI 边界⇒RED | 无 Rust 项（明示豁免＋翻案门槛含 P4 约束）✅ |
| F4 | 每次跨语言⇒RED | 本单零 JNI、零跨语言、零迁移 ✅ |
| F5 | 三表齐＋五结论＋四条齐⇒GREEN | 三表齐（§一/二/三）、五结论齐、四条=无 Rust 项豁免 ✅ |
| V1 | 非热项判 Rust⇒必须红 | 结论表无任何 Rust 行，§三判定全「否/贴线且未接线」——若有人把任一候选改成 Rust，与 0% 频率读数直接矛盾 ⇒ 红态可判 |
| V2 | 删 JNI 边界⇒必须红 | 翻案门槛第 4 条点名 P4 禁逐调用；删去即与派工单 P4 冲突 ⇒ 红态可判 |
| V3 | 删测量方法⇒必须红 | §0 口径表四行（步/轮/预算/频率/成本/占比方法）缺一即表无可信读数 ⇒ 红态可判 |

## 七、生产零改动声明

本提交 diff 仅 `docs/Rust边界-裁定.md`（本文件）；工具房脚本在仓外 `_zd-toolroom`，不进交付包。`git status` 提交前仅此一件新增。
