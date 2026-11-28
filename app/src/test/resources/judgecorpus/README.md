# 判据语料集（judgecorpus · 第 938 批）

给「已经有判据」的单子配一套句式语料：**一句该红、一句该绿，成对出现**，
每条都指回判据实现所在的 `file:行`。

## 这是什么

- 每条语料 = 一条**句式**＋它**该判什么**（`RED` / `WARN` / `PASS` ＋ 判定码）。
- 同一 `pairId` 下必有两条：`violation`（判据该咬住）与 `compliant`（判据不许误杀）。
- `ref` 指到判据的**表行**（manifest / docs 机读行 / 词表），`judge` 指到判据的**函数入口**。

## 这不是什么（硬边界）

1. **不含新判据**：这里一条判定逻辑都没有，全部调用生产侧已有判据。
2. **不评模型**：没有模型输出，也不拿模型输出当参照——否则等于用模型给自己评分。
3. **不放标准答案**：没有「应该改成什么」的推荐文本。`compliant` 只证明判据不误杀，
   它不是范文，也不许被当成改写模板。
4. **不做数值／档位判定**：920 的独立矩阵、939 的目的判定（`PurposeFrame`）不是句式，不入语料。

## 覆盖

| 单号 | 判据 | 对数 |
|---|---|---|
| 927 | 反恶堕与反神化（HIT／ABS＋CONTEXT／REDLINE／RECORD／SUCCESS） | 6 |
| 920 | 尺寸解耦三道文字闸（依据／因果／颜色两层） | 4 |
| 930 | 人格语言闸＋归属硬规矩（叙述者红／人物语言 WARN 或放行） | 5 |
| 934 | 去滤镜·七类句式黑名单 | 10 |
| 935 | 形态不推性评价（七类体相传闻＋羞辱／崇拜／评分／剧情验证＋结构化臂） | 13 |
| 939 | 青春发育史两条文字禁令（医学结论／发育推断） | 4 |

合计 42 对 / 84 条。

## 条目结构

```json
{
  "pairId": "df-934-job-cold",
  "axis": "职业滤镜·坏向",
  "voice": "narrator",
  "ruleId": "JOB02",
  "ref": { "file": ".../blacklist-manifest.json", "line": 29, "token": "医生都…冷漠" },
  "violation": { "text": "医生都冷漠，根本不管病人。", "expect": [{ "code": "JOB02", "verdict": "RED" }] },
  "compliant": { "text": "这位医生收了红包，被院方停了门诊。", "expect": [] },
  "fixture": "DeFilterGateTest.redCases JOB02 ／ docs/去滤镜.md C01",
  "judgeRef": "（可选，覆盖文件级 judge）",
  "layer": "SURFACE（仅 930 归属硬规矩）",
  "violationClaim": { "shape": ["ABS_BLOCK"], "judged": "ABILITY", "sources": ["MORPHOLOGY"] }
}
```

- `expect: []` ＝ 该条判据下一条结论都不许有（PASS）。
- `verdict` 实际只出现 `RED`（红／DENY／ERROR）与 `WARN`（须核／提示）；
  `PASS` 不写成条目——没有结论就是空数组，避免造一条「假结论」。
- `fixture` 写明这句和哪个既有夹具同款；能对上的直接对夹具，不另造句。

## 新增一条的流程

1. **先确认判据已落地**（代码里能指到函数与表行），没落地的不写。
2. 从该单的夹具／机读表里取句式；`violation` 与 `compliant` 只差「判据管的那一步」
   （一个推导词、一个声音、一层归属），不要改写成两个不相干的句子。
3. `ref.line` 写表行、`ref.token` 写该行上的字面片段；门禁会核该行确实含这个片段。
4. 跑 `JudgeCorpusTest`：结构、引用、覆盖、逐条判定四道全绿才算加完。

## 门禁

`app/src/test/java/com/example/zhengdao/JudgeCorpusTest.kt`

- 结构：`pairId` 唯一，每对恰好一 violation 一 compliant；
- 引用：`file` 存在、`line` 在范围内、该行含 `token`；
- 覆盖：单号 ≥5、每单 ≥3 对、`index.json` 的计数与实际一致；
- 判定：按单号调用生产判据，逐条比对 `expect`（934 走 manifest 表＋同式模板匹配）。
