# 派工单-第1447批-CONFLICT_SURFACE_MIN 死参数（真接生效值，或从注册表移除）

- 状态：**新单 · P1 · 776 可靠性**（ChatGPT 2026-12-21 审计，main d8c800c）
- 由来（已核，grep 原文）：
```
EvoParams.kt:10 EvoParamKey.CONFLICT_SURFACE_MIN（「未消解冲突上浮条数」）
EvoParams.kt:37-38 spec 可选 1.0 / 2.0 / 3.0
但 LoopEscalation.kt:57 仍写死：if (tally.unresolvedConflicts >= 1) out += ...
app/src/main 里除 EvoParams 外没有别处引用 CONFLICT_SURFACE_MIN
⇒ 经过提案、双审、人批、进生效参数.jsonl，实际门槛仍是 1（死参数）
```

## 要做什么（二选一）
```
A）真接：LoopEscalation 读生效值并消费（生效档 2/3 时 1 条冲突不上浮）
B）从可进化参数注册表移除它，写清理由
```

## 判据
```
R1 二选一落地（接入 file:行 或 移除证据）；R2 接入的话：改 2/3 档 → 上浮行为真的变（测试）；R3 默认 1 行为不变；R4 detekt ≤189；lint 0/0；水位 ≤315；单测 0 失败；R5 硬规七；R6 首行 DONE。
```

## 边界
```
不扩充可进化参数；不改 786。
```

## 用户 12-17 定
```
都要接入推演引擎和世界模型：WorldModel 门面可读 ＋ SimStep 可达（至少一条 file:行）。
```

## 本机环境（2026-12-18 起）
```
Android Studio Rabbit 3（2026.2.3），装 D:/Program Files/Android/Android Studio1；
JDK = 该目录 jbr；旧路径已卸，进程里若残留旧 JAVA_HOME 须显式改新路径。
Gradle 定向测试别全量；跑不动如实标。
```

## 交付回填（本单选择）
**选 A 真接**：判定门槛与「真往决策中心塞卡」共用同一份生效值；WorldModel 门面与 SimStep 只读口可达。逐项 file:行、读数与证据等级见交付报告。
