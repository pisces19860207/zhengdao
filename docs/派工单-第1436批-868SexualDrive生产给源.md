# 派工单-第1436批-1426 上游：868 SexualDrive 的生产给源（谁给的血流驱动）

- 状态：**已立单 · P2 · 1426 上游**（ChatGPT 2026-12-20 审计；我核过）
- 由来：1426 接通了 `HemodynamicSource.inputFrom(SexualDrive?)`，但 **SexualDrive 仍由调用方提供** —— 没从当前场景 / 刺激事件 / 人物卡自动生成

## 查过（ChatGPT 审计 8dd78afc1；1426 报告）
```
· 1426：868 性刺激驱动 SexualDrive → HemodynamicSource.inflowOf → HemodynamicInput → ErectHemodynamics → SimStep ⑤ 段 trace（read/note）
· 缺口：SexualDrive 的来源仍是调用方（外部）；没有「场景/刺激事件/人物卡 → 868 档」的生产生成
· 另：血流结果只进本拍 read/note，不进 SimLevel，也不参与后续状态演化（→ 1437 一并）
```

## 要做什么
```
① 给 868 SexualDrive 建**生产给源**：从当前场景 / 刺激事件 / 人物卡已有的档 → 868 档（按 868 已有定义，不自造新档）
② 接进 SimStep / 生产链；缺输入 → absent，不造默认档
③ 不改 868 的档定义；不改 1426 已经接的通路
④ 与 1432（运动/劳动给源）分开——那是另一种驱动，别混
```

## 判据
```
R1 至少一个 SexualDrive 的生产构造点（file:行）；R2 测试证明真实链走通；R3 缺输入 absent；R4 不改 868 语义；R5 detekt ≤189；lint 0/0；水位 ≤315；单测 0 失败；R6 硬规七；R7 首行 DONE。
```

## 一句
**1426 把水管接上了，可水还靠别人往里倒 —— 给 868 的驱动找个真正的生产给源。**
