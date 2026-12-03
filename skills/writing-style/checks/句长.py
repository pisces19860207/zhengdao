#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""句长 · 超阈值句数（1101 check #1）

口径来源（不新写规则）：
  · 切句＝961 N1 §〇.1（。！？… 收尾；引号内台词整段算一句）
  · 三档＝961 N1 §〇.2 TH-2/3/4（短 ≤10／中 11–25／长 ≥26）
  · 提示语线 ≤25 字＝1070 H1

两种线，产出不同，别混：
  --line prompt  提示语/对话输出：单句 > 25 字 ⇒ finding `H1`
  --line prose   小说正文：只出读数（三档占比 + 超阈值句数 + 中位句长），**不判红**
                 ——正文长句是合法写法（961 S7-01 判的是「连续同档 ≥5 段」，不是单句）

用法：
  python 句长.py --file 稿.md --line prompt [--chapter 1] [--json]
"""
import argparse
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import 口径  # noqa: E402


def measure(text):
    """全文句长读数（对齐线 F1 也用它，口径同一处）。"""
    thr = 口径.params()["sentence"]
    lengths = []
    for para in 口径.split_paragraphs(text):
        for sent in 口径.split_sentences(para):
            lengths.append(口径.char_count(sent))
    total = len(lengths)
    short = [n for n in lengths if n <= thr["shortMax"]]
    long_ = [n for n in lengths if n >= thr["longMin"]]
    medium = [n for n in lengths if thr["shortMax"] < n < thr["longMin"]]
    ordered = sorted(lengths)
    median = ordered[len(ordered) // 2] if ordered else 0
    pct = (lambda k: round(100.0 * k / total, 1)) if total else (lambda k: 0.0)
    return {
        "句数": total,
        "短句数": len(short),
        "中句数": len(medium),
        "长句数": len(long_),
        "短句占比%": pct(len(short)),
        "中句占比%": pct(len(medium)),
        "长句占比%": pct(len(long_)),
        "超阈值句数(≥%d字)" % thr["longMin"]: len(long_),
        "中位句长": median,
    }


def check_prompt(text, chapter=1):
    """提示语线：逐句超 25 字即 H1（1070 H1）。"""
    thr = 口径.params()["sentence"]
    rows, paras = [], 口径.split_paragraphs(text)
    for pno, para in enumerate(paras, 1):
        for sent in 口径.split_sentences(para):
            n = 口径.char_count(sent)
            if n > thr["promptMax"]:
                rows.append(口径.finding(
                    口径.pos(chapter, pno), "L3", "H1",
                    "%s「%s」%d 字 > %d" % (口径.pos(chapter, pno), 口径.clip(sent, 14), n, thr["promptMax"]),
                    "拆成两句；一句一个意思（1070 H1/P1）",
                    "exact"))
    return rows


def check_prose(text, chapter=1):
    """正文线：只出读数，零 finding（R4 不评好坏）。"""
    return []


def check(text, chapter=1, line="prompt"):
    """分派：prompt 走 H1，prose 只读数。"""
    return check_prompt(text, chapter) if line == "prompt" else check_prose(text, chapter)


def main():
    ap = argparse.ArgumentParser(description="句长检查（零外部依赖）")
    ap.add_argument("--file", required=False, help="待检文本（UTF-8）")
    ap.add_argument("--line", choices=["prompt", "prose"], default="prompt")
    ap.add_argument("--chapter", type=int, default=1)
    ap.add_argument("--json", action="store_true")
    a = ap.parse_args()
    text = 口径.read_text(a.file) if a.file else sys.stdin.read()
    if a.line == "prompt":
        rows = check_prompt(text, a.chapter)
        if a.json:
            口径.dump({"check": "句长", "line": "prompt", "rows": rows, "readings": measure(text)})
        else:
            sys.stdout.write(口径.table(rows) + "\n")
        return 1 if rows else 0
    readings = measure(text)
    if a.json:
        口径.dump({"check": "句长", "line": "prose", "rows": [], "readings": readings})
    else:
        for k, v in readings.items():
            sys.stdout.write("%s\t%s\n" % (k, v))
    return 0


if __name__ == "__main__":
    sys.exit(main())
