# 派工单 · 第一千四百零二批 · WorldModel 真实场景输入（WorldSimRuntime 别再用默认场景）

> 本文件逐字记录派工要求与判定口径，供后续单复核。交付论证见工作区根
> `1402-真实场景输入-交付-2026-12-18.md`。

## 来源与基线

- 由来：ChatGPT 2026-12-18 审计第三条（新单 · P0）。1367 已把 `simulate` 接上生产：
  `EngineEvent.Settled → BaopuChatController → TriggerWiring.onRunSettled → WorldSimRuntime → WorldModel.simulate → SimEngine.advance` ✓
- 问题：`WorldSimRuntime.kt:101-102` 用
  `initial = SceneState.start()` ＋ `beats = listOf(SimBeat(pose = PoseTick(joint = 3, com = 3)))`，
  `maxSteps = 1` ⇒ 只是**真实运行期触发**，不是**真实场景输入**（默认场景＋写死一拍）。
- 分支 `feat/worldsim-scene-input`｜树 `wt-1402`｜基线 `origin/main` `9f5053337`（2026-12-18 15:40）
- 开工前 `git fetch`：`origin/main` 未前进，仍是 `9f5053337`。

## 要做什么

1. **把场景事实输入接进来**：人物卡 · 空间关系 · 动作描述 · 环境 · 当前场景状态。
   至少一条真输入链：从真实场景/状态构造 `SceneState`/`SimBeat` → `WorldModel.simulate`。
2. **去掉写死 default 场景量**（`SceneState.start()`/`PoseTick(joint=3,com=3)`）；
   缺输入如实 absent，不造假。
3. **写清**输入来自哪（file:行）＋ 推演结果如何注入。

## 判据（R1–R7）

1. **R1** 至少一条真实场景输入链（file:行）——从真源构造 `SceneState`/`SimBeat` 进门面，生产调用点可点名。
2. **R2** 不再是写死场景/步数上限 1——无 `defaultScene()` 写死量、无 `PoseTick(joint=3,com=3)`、无 `maxSteps=1`。
3. **R3** 缺输入如实——真源缺席/读源抛错 ⇒ `absent`，不冒充 SIM-OK、不造默认档。
4. **R4** `WorldModel` 门面 + `SimStep` 可达——本单仍只走门面 `simulate`，不改 `SimEngine`/`SimStep` 语义。
5. **R5** detekt ≤189；lint 0/0；水位 ≤315；单测 0 失败。
6. **R6** 硬规七——新增声明全 internal、公开面零变化。
7. **R7** 交付报告首行 DONE。

## 真源链（本单采用，见交付报告逐条论证）

- 真源：角色卡作用域（`WorkScopePaths.roleDir`）＋卡同目录《生理读数.json》六维档（带 source/asOf）
  → `PhysioCardSource.scene(root, work, roleId)`（`calibration/PhysioCardSource.kt:70`）
  → `PhysioScene`（`calibration/CalibrationPhysiology.kt:45`）。
- 生产已装配：`CalibrationAssembly.install()`（`BaopuRuntime.kt:560`）在启动时把
  `CalibrationPhysiology.sceneProvider = { physioScene() }`（`CalibrationAssembly.kt:178`）接好；
  收工时 `TriggerWiring.onRunSettled` 已能取真源。
- 翻译：`WorldSimSceneSource.scene()` 读 `CalibrationPhysiology.sceneProvider()` → 用六维档经
  658 求解器得真读数 → 构造一拍真实 `SimBeat(surface=SurfaceTick(physiology=...))`，
  起点从快照/空起点如实给，字数上限用 `SimClock.MAX_STEPS`（不写死 1）。
- 缺卡/缺档/越界/无出处 ⇒ `PhysioCardSource` 给 null ⇒ `WorldSimSceneSource` 出 absent ⇒ 门面不空转。

## 边界

- 不改 892 `SimEngine`/`SimStep`/`SimReplay` 一个字；门面仍在 `baopu/worldmodel/WorldModel.kt`。
- 不建 PR、不占 main，只落支线 + 独立工作树。
- 全 internal，公开面零变化。
- Gradle 定向测试优先；跑不动如实标。
