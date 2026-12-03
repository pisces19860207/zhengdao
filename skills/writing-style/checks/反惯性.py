#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""反惯性 · 夸大无来源（1101 · 739 a 段）

口径来源：739 `docs/facts/anti-slop-baseline.json` 的 a 段（BLOCK）：
  出现夸大体量标记（18cm／巨／巨大／粗长／异常巨大…）⇒ **必须同时带稀有度标记与来源 id**；
  缺任一 ⇒ `A-INFLATION`。稀有度与来源标记表逐字抄自该 json，见 data/阈值.json antiSlop 块。

只做 a 段（本单只服务 E10/E11）；b/c 段（hedge、黑名单、四字格）不在 1101 范围，别在这儿顺带加。

用法：python 反惯性.py --file 稿.md [--chapter 1] [--json]
"""
import argparse
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import 口径  # noqa: E402


def check(text, chapter=1):
    cfg = 口径.params()["antiSlop"]
    rows = []
    for pno, para in enumerate(口径.split_paragraphs(text), 1):
        hit = sorted([w for w in cfg["inflationMarkers"] if w in para], key=len, reverse=True)
        if not hit:
            continue
        rare = [w for w in cfg["rarityMarkers"] if w in para]
        src = [w for w in cfg["sourceMarkers"] if w in para]
        if rare and src:
            continue
        lack = []
        if not rare:
            lack.append("稀有度标记")
        if not src:
            lack.append("来源 id")
        rows.append(口径.finding(
            口径.pos(chapter, pno), "L3", "A-INFLATION",
            "%s「%s」夸大「%s」但缺%s" % (口径.pos(chapter, pno), 口径.clip(para, 16), hit[0], "与".join(lack)),
            "补稀有度标记与来源 id；默认值取 665 区间 P50（739 a 段）",
            "pattern"))
    return rows


def readings(text):
    cfg = 口径.params()["antiSlop"]
    paras = 口径.split_paragraphs(text)
    infl = len([1 for p in paras if any(w in p for w in cfg["inflationMarkers"])])
    return {"段数": len(paras), "夸大体量段数": infl}


def main():
    ap = argparse.ArgumentParser(description="反惯性 a 段（零外部依赖）")
    ap.add_argument("--file")
    ap.add_argument("--chapter", type=int, default=1)
    ap.add_argument("--json", action="store_true")
    a = ap.parse_args()
    text = 口径.read_text(a.file) if a.file else sys.stdin.read()
    rows = check(text, a.chapter)
    if a.json:
        口径.dump({"check": "反惯性", "rows": rows, "readings": readings(text)})
    else:
        sys.stdout.write(口径.table(rows) + "\n")
    return 1 if rows else 0


if __name__ == "__main__":
    sys.exit(main())
