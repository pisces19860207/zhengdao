#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""标点格式 · 全半角／引号成对／省略号六点（1101 check #6）

口径来源：1088 §二 L5 `PUNCT`（重复标点、全半角）；三条子规则：
  ① 全半角：汉字紧邻半角 , . ; : ? ! ⇒ 命中（中文正文里该用全角）
  ② 引号成对：「」『』“”‘’ 开合数不相等 ⇒ 命中
  ③ 省略号六点：中文省略号占两个「…」（＝六点）；单个「…」或三个以上连写、或半角 "..." ⇒ 命中

一条 finding 只报第一个命中的子规则（同段不刷屏），类型统一 `PUNCT`（1088 L5 闭集内）。
只查可机判项，不评「标点用得好不好」（R4）。

用法：python 标点格式.py --file 稿.md [--chapter 1] [--json]
"""
import argparse
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import 口径  # noqa: E402

CJK = "\u4e00-\u9fff"
HALF = re.compile("[%s][,.;:?!]|[,.;:?!][%s]" % (CJK, CJK))
DOTS = re.compile(r"\.{3,}")


def _quote_issue(para, pairs):
    for open_q, close_q in pairs:
        o, c = para.count(open_q), para.count(close_q)
        if o != c:
            return "%s 开 %d 个、%s 合 %d 个，不成对" % (open_q, o, close_q, c)
    return None


def _ellipsis_issue(para, ch, units):
    for m in re.finditer(re.escape(ch) + "+", para):
        if len(m.group()) != units:
            return "省略号写成了 %d 个「%s」（应为 %d 个＝六点）" % (len(m.group()), ch, units)
    m = DOTS.search(para)
    if m:
        return "省略号写成了半角「%s」（应为中文「……」六点）" % m.group()
    return None


def scan(para):
    """返回 (子规则名, 证据描述) 或 (None, None)。"""
    cfg = 口径.params()["punctuation"]
    m = HALF.search(para)
    if m:
        return "全半角", "汉字旁用了半角「%s」" % m.group(0)[len(m.group(0)) // 2]
    q = _quote_issue(para, cfg["quotePairs"])
    if q:
        return "引号成对", q
    e = _ellipsis_issue(para, cfg["ellipsisChar"], cfg["ellipsisUnits"])
    if e:
        return "省略号六点", e
    return None, None


def check(text, chapter=1):
    rows = []
    for pno, para in enumerate(口径.split_paragraphs(text), 1):
        rule, why = scan(para)
        if rule:
            rows.append(口径.finding(
                口径.pos(chapter, pno), "L5", "PUNCT",
                "%s %s" % (口径.pos(chapter, pno), why),
                "改成全角与成对写法（%s）" % rule,
                "exact"))
    return rows


def readings(text):
    paras = 口径.split_paragraphs(text)
    cfg = 口径.params()["punctuation"]
    return {
        "段数": len(paras),
        "全半角混用段数": len([1 for p in paras if HALF.search(p)]),
        "引号不成对段数": len([1 for p in paras if _quote_issue(p, cfg["quotePairs"])]),
        "省略号不合规段数": len([1 for p in paras if _ellipsis_issue(p, cfg["ellipsisChar"], cfg["ellipsisUnits"])]),
    }


def main():
    ap = argparse.ArgumentParser(description="标点格式检查（零外部依赖）")
    ap.add_argument("--file")
    ap.add_argument("--chapter", type=int, default=1)
    ap.add_argument("--json", action="store_true")
    a = ap.parse_args()
    text = 口径.read_text(a.file) if a.file else sys.stdin.read()
    rows = check(text, a.chapter)
    if a.json:
        口径.dump({"check": "标点格式", "rows": rows, "readings": readings(text)})
    else:
        sys.stdout.write(口径.table(rows) + "\n")
    return 1 if rows else 0


if __name__ == "__main__":
    sys.exit(main())
