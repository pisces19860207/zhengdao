#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""段落长度 · 单段汉字数（1101 check #5）

口径来源：1070 P10「单段 ≤120 汉字；超 120 必须分段（与 P1 双阈值：P1 管句数，P10 管字数）」。
段定义取 961 N1 §〇.1（空行分隔）。

1192 后只有一条线：
  --line prompt  提示语：单段 > 120 汉字 ⇒ finding `P10`
  --line prose   小说正文：禁用，经 口径.guard_prompt_line 当场抛错（机器断言）

用法：python 段落长度.py --file 稿.md [--line prompt|prose] [--chapter 1] [--json]
"""
import argparse
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import 口径  # noqa: E402


def lengths(text):
    return [口径.han_count(p) for p in 口径.split_paragraphs(text)]


def check(text, chapter=1, line="prompt"):
    口径.guard_prompt_line(line)
    lim = 口径.params()["paragraph"]["promptMaxHan"]
    rows = []
    for pno, n in enumerate(lengths(text), 1):
        if n > lim:
            rows.append(口径.finding(
                口径.pos(chapter, pno), "L3", "P10",
                "%s %d 汉字 > %d" % (口径.pos(chapter, pno), n, lim),
                "在此处拆段；一段一个意思（1070 P1/P10）",
                "exact"))
    return rows


def readings(text):
    xs = sorted(lengths(text))
    n = len(xs)
    if not n:
        return {"段数": 0, "段长P50": 0, "段长P90": 0, "超120段数": 0}
    lim = 口径.params()["paragraph"]["promptMaxHan"]
    return {
        "段数": n,
        "段长P50": xs[n // 2],
        "段长P90": xs[min(n - 1, int(round(0.9 * (n - 1))))],
        "超%d段数" % lim: len([1 for x in xs if x > lim]),
    }


def main():
    ap = argparse.ArgumentParser(description="段落长度检查（零外部依赖）")
    ap.add_argument("--file")
    ap.add_argument("--line", choices=["prompt", "prose"], default="prompt")
    ap.add_argument("--chapter", type=int, default=1)
    ap.add_argument("--json", action="store_true")
    a = ap.parse_args()
    text = 口径.read_text(a.file) if a.file else sys.stdin.read()
    rows = check(text, a.chapter, a.line)
    if a.json:
        口径.dump({"check": "段落长度", "rows": rows, "readings": readings(text)})
    else:
        sys.stdout.write(口径.table(rows) + "\n")
    return 1 if rows else 0


if __name__ == "__main__":
    sys.exit(main())
