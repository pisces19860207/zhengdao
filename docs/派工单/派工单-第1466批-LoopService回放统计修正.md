# 派工单-第1466批-LoopService replaysAdded 统计修正（P2 · 776）

- 状态：**已立单 · P2 · 776**（ChatGPT 第 2 轮审计，main 51b17a0，2026-12-22）
- 查重：无同项
- 由来（已核）：`LoopService.kt:63-65`
```
val replay = runCatching {
    ReflectHistoryService.settleReplay(wsRoot, nowMs, sim.check, time) is ReplayOutcome.Reported
}.isSuccess
```
`runCatching{…}.isSuccess` 判的是**有没有抛异常**，不是结果是不是 Reported。`settleReplay` 正常返回 `ReplayOutcome.Absent` 时 isSuccess 仍 true ⇒ `SettleOutcome.replaysAdded` 错加 1。
- 要做什么：改成 `runCatching{…}.getOrNull() is ReplayOutcome.Reported`（或等价）；测试：Absent → replaysAdded 不加；Reported → 加 1；异常不算成功。
- 判据：R1 统计按 Reported 计（file:行）；R2 Absent 不加、Reported 加 1 的测试；R3 既有 776 段 A 语义不回归；R4 detekt ≤189；lint 0/0；水位 ≤315；单测 0 失败；R5 硬规七；R6 首行 DONE。
- 边界：只改统计口径；不改回放本体/账本。
