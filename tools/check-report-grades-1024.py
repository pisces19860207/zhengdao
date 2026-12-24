#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""1024 · 972 高报六处改判门禁（纯文档，零构建）。

判据：
  T1 六处齐    —— 三份报告各 2 行，每行恰带一枚【1024 改判：Y】标记
  T2 每处注记  —— 每处一行「勘误（1024）：原标 X，改判 Y，理由：…」
  T3 不重算    —— 读数格逐字不变；禁止新造/改写任何数值
  T4 不改结论  —— 结论/证据格的关键语句逐字保留

用法：
  python tools/check-report-grades-1024.py [--root DIR]
  python tools/check-report-grades-1024.py --selftest

默认 root＝工作区根（历史报告按 972 D-3 约定落工作区根、不入库）。
失败码前缀精确：T1:<id>:… / T2:<id>:… / T3:<id>:… / T4:<id>:…
"""
from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

MARK = "【1024 改判：{}】"
ERRATA = "勘误（1024）："

# 一条 = 972 §六高报清单 H1–H6；reading 为该行「读数」格原文（逐字钉死，防重算）；
# conclusion 为证据/结论格里的原句（逐字钉死，防改结论）。
CASES = [
    dict(id="H1", file="926-无性欲勃起-交付-2026-11-28.md", anchor="| detekt |",
         grade="A2（沿用旧读数）",
         reading="**0 违规**（12 文件分析、0 code smells；mcc 134 在阈值内）",
         conclusion=["本包零新增", "本机真扫本包"],
         nums={"189/189"}, num_hint="189/189"),
    dict(id="H2", file="928-服装四态-交付-2026-11-28.md", anchor="| detekt |",
         grade="A2（沿用旧读数）",
         reading="**0 违规**（5 文件、0 code smells；CyclomaticComplexMethod 全部 ≤15）",
         conclusion=["本包零新增", "真扫本包"],
         nums={"189/189"}, num_hint="189/189"),
    dict(id="H3", file="907-分离清单-交付-2026-11-25.md", anchor="| 水位 ≤315 |",
         grade="PASS（非测量）",
         reading="0/315（PASS）",
         conclusion=["不能冒充跑完全量后的水位", "真跑"],
         nums={"0/315"}, num_hint=""),
    dict(id="H4", file="926-无性欲勃起-交付-2026-11-28.md", anchor="| 水位 |",
         grade="PASS（非测量）",
         reading="**0 / 315（PASS，跳过判红）**",
         conclusion=["不冒充跑完全量后的水位", "未构建"],
         nums=set(), num_hint=""),
    dict(id="H5", file="928-服装四态-交付-2026-11-28.md", anchor="| 水位 |",
         grade="PASS（非测量）",
         reading="**0 / 315（PASS，跳过判红）**",
         conclusion=["不冒充跑完全量后的水位", "未构建"],
         nums=set(), num_hint=""),
    dict(id="H6", file="907-分离清单-交付-2026-11-25.md", anchor="| lint 0/0 |",
         grade="B（推断依据：本单零改生产源码/资源/manifest，无独立 lint 可执行）",
         reading="未重跑（推断：0/0）",
         conclusion=["不是本轮真跑读数", "无独立 lint 可执行"],
         nums={"0/0"}, num_hint=""),
]

FILES = sorted({c["file"] for c in CASES})


def cells(line: str) -> list[str]:
    s = line.strip()
    if not s.startswith("|"):
        return []
    return [p.strip() for p in s.strip("|").split("|")]


def find_row(lines: list[str], case: dict) -> str | None:
    hits = [ln for ln in lines if case["anchor"] in ln and case["reading"] in ln]
    # 读数被改（V2）时 reading 不再匹配：退化为只按锚点找行，T3 才能报读数漂移。
    if not hits:
        hits = [ln for ln in lines if case["anchor"] in ln]
    return hits[0] if len(hits) == 1 else None


def audit_texts(texts: dict[str, str]) -> list[str]:
    """纯函数：输入 {文件名: 全文}，输出失败码列表；空列表＝绿。"""
    bad: list[str] = []
    all_marks = 0
    all_errata = 0

    for fn in FILES:
        text = texts.get(fn, "")
        lines = text.splitlines()
        marks = sum(MARK.format(c["grade"]) in text for c in CASES if c["file"] == fn)
        all_marks += text.count("【1024 改判：")
        errs = [ln for ln in lines if ERRATA in ln]
        all_errata += len(errs)
        if marks != 2:
            bad.append(f"T1:{fn}:MARK-COUNT={marks}/2")
        if len(errs) != 2:
            bad.append(f"T2:{fn}:ERRATA-COUNT={len(errs)}/2")

    for c in CASES:
        fn, cid = c["file"], c["id"]
        lines = texts.get(fn, "").splitlines()
        row = find_row(lines, c)
        if row is None:
            bad.append(f"T1:{cid}:ROW-NOT-UNIQUE")
            continue

        # T1 改判标记落在该行且只落一次
        marker = MARK.format(c["grade"])
        if marker not in row:
            bad.append(f"T1:{cid}:NO-GRADE-{c['grade']}")
        if row.count("【1024 改判：") != 1:
            bad.append(f"T1:{cid}:MARK-DUP-IN-ROW")

        # T2 该处一行勘误注记，原标/改判/理由三段齐
        want = f"改判 {c['grade']}"
        hit = [ln for ln in lines if ERRATA in ln and want in ln and "原标 " in ln and "理由：" in ln]
        if len(hit) != 1:
            bad.append(f"T2:{cid}:ERRATA-NOT-UNIQUE={len(hit)}")

        # T3 读数格逐字不变，且整行不出现新的 x/y 型读数
        cs = cells(row)
        got_reading = cs[1] if len(cs) >= 2 else ""
        if got_reading != c["reading"]:
            bad.append(f"T3:{cid}:READING-DRIFT={got_reading!r}")
        got_nums = set(re.findall(r"\d+/\d+", row))
        if got_nums != c["nums"]:
            bad.append(f"T3:{cid}:NEW-READING={sorted(got_nums ^ c['nums'])}")

        # T4 结论/证据原句逐字保留
        for token in c["conclusion"]:
            if token not in row:
                bad.append(f"T4:{cid}:CONCLUSION-LOST={token}")

    if all_marks != 6:
        bad.append(f"T1:ALL:MARK-TOTAL={all_marks}/6")
    if all_errata != 6:
        bad.append(f"T2:ALL:ERRATA-TOTAL={all_errata}/6")
    return bad


def read_texts(root: Path) -> dict[str, str]:
    return {fn: (root / fn).read_text(encoding="utf-8") for fn in FILES}


def selftest() -> int:
    """负例自检：三种变异各必须红在指定判据上，且不得靠恒真字面量过关。"""
    base = {fn: ("MOCK-" + fn) for fn in FILES}
    # 构造最小可用夹具：每文件两行 + 两条勘误 + 计数标记。
    mock: dict[str, str] = {}
    for fn in FILES:
        rows, errs = [], []
        for c in CASES:
            if c["file"] != fn:
                continue
            rows.append(f"| 闸 | 读数 | 证据 |{chr(10)}| {c['anchor'].strip('| ')} | {c['reading']} | "
                        f"{' '.join(c['conclusion'])} {c['num_hint']} {MARK.format(c['grade'])} |")
            errs.append(f"> {ERRATA}原标 OLD，改判 {c['grade']}，理由：BECAUSE")
        mock[fn] = chr(10).join(rows + errs)
    assert audit_texts(mock) == [], f"夹具自身不绿：{audit_texts(mock)}"

    # 负例 A：删一条勘误 -> T2 红
    v1 = dict(mock)
    fn = CASES[0]["file"]
    v1[fn] = v1[fn].replace(f"> {ERRATA}原标 OLD，改判 {CASES[0]['grade']}，理由：BECAUSE", "", 1)
    b1 = audit_texts(v1)
    assert any(x.startswith("T2:H1:") for x in b1), f"V1 未红在 T2：{b1}"

    # 负例 B：重算一处读数 -> T3 红
    v2 = dict(mock)
    fn = CASES[1]["file"]
    v2[fn] = v2[fn].replace("**0 违规**", "**1 违规**", 1)
    b2 = audit_texts(v2)
    assert any(x.startswith("T3:H2:") for x in b2), f"V2 未红在 T3：{b2}"

    # 负例 C：改一处结论 -> T4 红
    v3 = dict(mock)
    fn = CASES[3]["file"]
    v3[fn] = v3[fn].replace("不冒充跑完全量后的水位", "冒充跑完全量后的水位", 1)
    b3 = audit_texts(v3)
    assert any(x.startswith("T4:H4:") for x in b3), f"V3 未红在 T4：{b3}"

    print("SELFTEST V1=T2-RED V2=T3-RED V3=T4-RED PASS")
    return 0


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--root", default=str(Path(__file__).resolve().parents[2] / "_zd-archive"
                                        / "根目录整理-20261224" / "交付文档"))
    ap.add_argument("--selftest", action="store_true")
    args = ap.parse_args()
    if args.selftest:
        return selftest()
    root = Path(args.root)
    missing = [fn for fn in FILES if not (root / fn).is_file()]
    if missing:
        print("FAIL NO-FILE " + ",".join(missing))
        return 2
    bad = audit_texts(read_texts(root))
    if bad:
        for code in bad:
            print("FAIL " + code)
        print(f"RESULT RED {len(bad)}")
        return 1
    print("RESULT GREEN T1=6/6 T2=6/6 T3=6/6 T4=6/6")
    return 0


if __name__ == "__main__":
    sys.exit(main())
