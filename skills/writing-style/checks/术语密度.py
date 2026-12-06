#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""术语密度 · 连续术语无大白话解释（1101 check #3）

口径来源：1070 H4「术语首次出现后紧跟一句 ≤25 字大白话；**连续 2 个以上术语无解释** ⇒ 违规」。
术语闭集与 ascii 门槛（≥4 字符）在 data/阈值.json term 块（文档未给闭集，标 assumption）。

判法（可机判的唯一解释）：
  1. 从左到右最长匹配取术语（中文表优先长词，ascii 标识符 ≥4 字符），**不重叠**；
  2. 一个术语「有解释」＝紧跟「（…）」且括号内汉字 ≤25，或紧跟「也就是/即/意思是/就是说」+ ≤25 汉字；
  3. 两句号/问号/叹号之间的一串术语＝一个「连续段」；连续段 ≥2 且**最后一个术语无解释** ⇒ finding `H4`。

用法：python 术语密度.py --file 稿.md [--line prompt] [--chapter 1] [--json]
1192：正文线禁用（机器断言），只服务提示语。
"""
import argparse
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import 口径  # noqa: E402

ASCII = re.compile(r"[A-Za-z][A-Za-z0-9_\-]{3,}")
PAREN = re.compile(r"[ \t]*[（(]([^（()）]{1,60})[）)]")
GLOSS = re.compile(r"[ \t]*[，,]?[ \t]*(?:也就是|即|意思是|就是说)[^。！？\n]{1,40}")


def _terms(text):
    cfg = 口径.params()["term"]
    zh = sorted(cfg["zhTerms"], key=len, reverse=True)
    hits, i = [], 0
    while i < len(text):
        picked = None
        for t in zh:
            if text.startswith(t, i):
                picked = (i, i + len(t), t)
                break
        if picked is None:
            m = ASCII.match(text, i)
            if m:
                picked = (m.start(), m.end(), m.group())
        if picked:
            hits.append(picked)
            i = picked[1]
        else:
            i += 1
    return hits


def _explained(text, end, cfg):
    m = PAREN.match(text, end)
    if m and 口径.han_count(m.group(1)) <= cfg["explainMaxHan"]:
        return True
    g = GLOSS.match(text, end)
    if g and 口径.han_count(g.group()) <= cfg["explainMaxHan"]:
        return True
    return False


def check(text, chapter=1, line="prompt"):
    口径.guard_prompt_line(line)
    cfg = 口径.params()["term"]
    hits = _terms(text)
    rows, runs = [], []
    cur = []
    for idx, (start, end, word) in enumerate(hits):
        if cur:
            prev_end = cur[-1][1]
            gap = text[prev_end:start]
            if re.search(r"[。！？\n]", gap) or _explained(text, prev_end, cfg):
                runs.append(cur)
                cur = []
        cur.append((start, end, word))
    if cur:
        runs.append(cur)
    for run in runs:
        if len(run) < cfg["runMin"]:
            continue
        if _explained(text, run[-1][1], cfg):
            continue
        base = text.rfind("\n", 0, run[0][0])
        base = 0 if base < 0 else base + 1
        para = len(口径.split_paragraphs(text[:base])) + 1
        rows.append(口径.finding(
            口径.pos(chapter, para), "L3", "H4",
            "%s 连续 %d 个术语无解释：%s" % (口径.pos(chapter, para), len(run), "／".join(w for _, _, w in run)),
            "每个术语首次出现后跟 ≤%d 字大白话（1070 H4）" % cfg["explainMaxHan"],
            "pattern"))
    return rows


def readings(text):
    hits = _terms(text)
    n = len(hits)
    chars = max(1, len(text))
    return {"术语出现次数": n, "每千字术语数": round(1000.0 * n / chars, 2)}


def main():
    ap = argparse.ArgumentParser(description="术语密度检查（零外部依赖）")
    ap.add_argument("--file")
    ap.add_argument("--line", choices=["prompt", "prose"], default="prompt")
    ap.add_argument("--chapter", type=int, default=1)
    ap.add_argument("--json", action="store_true")
    a = ap.parse_args()
    text = 口径.read_text(a.file) if a.file else sys.stdin.read()
    rows = check(text, a.chapter, a.line)
    if a.json:
        口径.dump({"check": "术语密度", "rows": rows, "readings": readings(text)})
    else:
        sys.stdout.write(口径.table(rows) + "\n")
    return 1 if rows else 0


if __name__ == "__main__":
    sys.exit(main())
