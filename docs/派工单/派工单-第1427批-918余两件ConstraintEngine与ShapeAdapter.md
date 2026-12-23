# 派工单-第1427批-918 余两件：ConstraintEngine ＋ ShapeAdapter 实现

- 状态：**已立单 · P2 · 解剖 918 补全**
- 由来：ChatGPT 2026-12-19 审计 —— 918 三件里 TopologyGraph 已在 1376 落地；ConstraintEngine / ShapeAdapter 仍只有接口、无实现

## 查过（origin/main b71b9ae52）
```
· state/anatomy/ConstraintEngine.kt:25  interface ConstraintEngine  —— 只有接口
· state/anatomy/ShapeAdapter.kt:13  interface ShapeAdapter          —— 只有接口
· 1376 只落了 TopologyGraph（DeclaredTopologyGraph）
```

## 要做什么
```
① 实现 ConstraintEngine（按 918 的接口与语义）
② 实现 ShapeAdapter
③ 接 WorldModel 门面 + SimStep 可达
④ 不明处按 918 报告「§五 接手口径」；不发明新契约
```

## 判据
```
R1 两个接口各有实现（file:行＋测试）；R2 不改 918 接口语义；R3 detekt ≤189；lint 0/0；水位 ≤315；单测 0 失败；R4 硬规七；R5 首行 DONE。
```

## 一句
**918 三件只落了 TopologyGraph 一件 —— 另外两件还只有接口，补上。**

## 追加（1376 报告 §六）
```
· 1376 报告：adjacency / transitions 的边是按 918 显式区表做的最小工程映射（7+2 条），**不是解剖学权威连接断言**；
  边的领域正确性留给解剖/几何单复核
⇒ 本单做 ConstraintEngine / ShapeAdapter 时与 1376 的 relations 对齐；边的权威性另由解剖单复核
```
