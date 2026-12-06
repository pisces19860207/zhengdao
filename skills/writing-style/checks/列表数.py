#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""列表数 · 单层列表项数（1101 check #2）

口径来源：1070 P3「单层列表 ≤5 项；第 6 项起必须分组（每组 ≤5）或折叠」。
判据：一个连续列表块，**顶层项数 > 5 且该块没有任何二级分组** ⇒ finding `P3`。
（有分组就由作者自己保证每组 ≤5，本 check 不替他数第二层。）

用法：python 列表数.py --file 稿.md [--line prompt] [--chapter 1] [--json]
1192：正文线禁用（机器断言），只服务提示语。
"""
import argparse
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import 口径  # noqa: E402

ITEM = re.compile(r"^(\s*)([-*+]|\d+[.)])\s+\S")


def blocks(text):
    """把列表行按连续块切开，返回 [(段号, [(缩进宽度, 原文)])]。段号按空行分段（N1 §〇.1）。"""
    out, cur, para, seen = [], [], 1, False
    for raw in text.replace("\r\n", "\n").split("\n"):
        if not raw.strip():
            if cur:
                out.append((para, cur))
                cur = []
            if seen:
                para += 1
                seen = False
            continue
        seen = True
        m = ITEM.match(raw)
        if m:
            cur.append((len(m.group(1).expandtabs(4)), raw.strip()))
        elif cur:
            out.append((para, cur))
            cur = []
    if cur:
        out.append((para, cur))
    return out


def top_count(items):
    if not items:
        return 0
    base = min(w for w, _ in items)
    return len([1 for w, _ in items if w == base])


def check(text, chapter=1, line="prompt"):
    口径.guard_prompt_line(line)
    thr = 口径.params()["list"]["maxItems"]
    rows = []
    for para, items in blocks(text):
        base = min(w for w, _ in items)
        top = [t for w, t in items if w == base]
        nested = any(w > base for w, _ in items)
        if len(top) > thr and not nested:
            rows.append(口径.finding(
                口径.pos(chapter, para), "L3", "P3",
                "%s 单层 %d 项 > %d，无分组" % (口径.pos(chapter, para), len(top), thr),
                "第 %d 项起分组（每组 ≤5）或折叠为「展开其余 N 条」（1070 P3）" % (thr + 1),
                "exact"))
    return rows


def readings(text):
    bl = blocks(text)
    return {"列表块数": len(bl), "最大单层项数": max([top_count(it) for _, it in bl] or [0])}


def main():
    ap = argparse.ArgumentParser(description="列表项数检查（零外部依赖）")
    ap.add_argument("--file")
    ap.add_argument("--line", choices=["prompt", "prose"], default="prompt")
    ap.add_argument("--chapter", type=int, default=1)
    ap.add_argument("--json", action="store_true")
    a = ap.parse_args()
    text = 口径.read_text(a.file) if a.file else sys.stdin.read()
    rows = check(text, a.chapter, a.line)
    if a.json:
        口径.dump({"check": "列表数", "rows": rows, "readings": readings(text)})
    else:
        sys.stdout.write(口径.table(rows) + "\n")
    return 1 if rows else 0


if __name__ == "__main__":
    sys.exit(main())
