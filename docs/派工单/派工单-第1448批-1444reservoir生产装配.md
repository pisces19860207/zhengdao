# 派工单-第1448批-1444 reservoir 生产装配（真实事件 · 会话 carry · 非 absent）

- 状态：**已立单 · P2 · 类脑/SNN**（ChatGPT 2026-12-21 审计，main `d8c800cfe`；开工基线 `origin/main 96225861f`）
- 由来（已核 main）：`ReservoirShadow.install()` / `onRoundEnd()` / `rankCandidates()` 在生产代码没有调用者，`SimStep.snnReservoir()` 只调用 `ReservoirShadow.snapshotLine()` ⇒ 生产态只会回显 `[SNN时序] absent`。1444 的离线/测试/性能已完成，不是计算问题，是生产接线未完成。
- 分支 `feat/reservoir-prod-wiring`｜树 `wt-1448`｜报告 `1448-1444reservoir生产装配-交付-2026-12-21.md`

## 要做什么
```
① 明确生命周期，在生产初始化路径安装一次（install 一次）
② 从真实事件流生产 TemporalEvent 喂入
③ 正确会话边界推进 carry：多会话隔离、重置、并发访问
④ 影子只读、不裁决不改档；默认关/可回滚；不扩规模（不动 1024）
⑤ 不碰 64 ShadowNet / SnnRanker（933/1401/1418）
```

## 判据
```
R1 生产装配点（file:行＋测试）；R2 生产实跑有非 absent 读数；R3 carry 跨轮保留＋会话边界重置有测试；
R4 既有 933/1401/1418 不回归；R5 detekt ≤189；lint 0/0；水位 ≤315；单测 0 失败；R6 硬规七；R7 首行 DONE。
```

## 边界与 12-17 定
```
不改 1444 的固定权重/读出；不新增训练；不参与裁决。
WorldModel 门面可读 ＋ SimStep 可达（至少一条 file:行）。
```

## 一句
**把 1444 已跑通的 1024 共享 reservoir 从离线接进真实收工事件流：初始化装一次、真实事件给源、按会话隔离推进 carry，仍然只是默认关的只读影子。**
