#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""判红三层 · B 线（1101 · 只做可机判部分，不新写规则）

口径来源：961 `docs/写法令/写法令细则-N1.md` §二（判红三层）、§三.1/§三.2（E 类 37 词／R 类 21 词）、
§四（配对判 P1–P4）、§四.2（证据闭集）。词表与判定词逐字抄自该文，见 data/阈值.json n1 块。

三层顺序固定 L-A → L-B → L-C，一处只记最先命中层（不叠加计数）：
  L-A 直断：`感到/觉得/变得/心里一阵` + 12 字内 E 或 R 词，或「是…的」且省略处为 E/R 词 ⇒ 恒红
          （配对证据救不了——P3）
  L-B 裸词：E/R 词出现但非 L-A ⇒ 同段有 §四.2 证据 ⇒ 绿；否则红（P1/P2）
  L-C 有证据：无黑名单词 ⇒ 绿，不进计数
台词内不判（§三.3 豁免一）。

用法：python 判红三层.py --file 稿.md [--chapter 1] [--json]
"""
import argparse
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import 口径  # noqa: E402

STOP = "。！？；\n，,"


def _window(para, idx):
    """判定词之后、同一分句内的窗口（遇标点即停）。"""
    j = idx
    while j < len(para) and para[j] not in STOP:
        j += 1
    return para[idx:j]


def _outside_dialogue(para, word):
    """返回 word 在段内的位置（跳过台词内），找不到返回 -1。"""
    start = 0
    while True:
        idx = para.find(word, start)
        if idx < 0:
            return -1
        if not 口径.in_dialogue(para, idx):
            return idx
        start = idx + 1


def judge(para):
    """返回 (层, 码, 命中词) 或 (None, None, None)。"""
    cfg = 口径.params()["n1"]
    e_set, r_set = set(cfg["eWords"]), set(cfg["rWords"])
    for kw in cfg["conclusionWords"]:
        idx = _outside_dialogue(para, kw)
        if idx < 0:
            continue
        tail = _window(para, idx + len(kw))
        for w in cfg["eWords"]:
            if w in tail:
                return "L-A", "N1-CONCL", kw + w
        for w in cfg["rWords"]:
            if w in tail:
                return "L-A", "N1-REL", kw + w
    m = re.search(r"是([^。！？，,\n]{1,8})的", para)
    if m and not 口径.in_dialogue(para, m.start()):
        if m.group(1) in e_set or m.group(1) in r_set:
            return "L-A", "N1-CONCL", m.group(0)
    ev = [w for w in cfg["evidenceWords"] if w in para and not 口径.in_dialogue(para, para.find(w))]
    for w in cfg["eWords"]:
        idx = _outside_dialogue(para, w)
        if idx >= 0:
            if ev:
                return "L-C", None, w
            return "L-B", "N1-PAIR-MISSING", w
    for w in cfg["rWords"]:
        idx = _outside_dialogue(para, w)
        if idx >= 0:
            if ev:
                return "L-C", None, w
            return "L-B", "N1-RELPAIR-MISSING", w
    return None, None, None


ADVICE = {
    "N1-CONCL": "删判定词，只写身体反应（961 N1 §二 L-A；配对证据也不豁免）",
    "N1-REL": "关系结论改写成双人互动细节（961 N1 §二 L-A）",
    "N1-PAIR-MISSING": "同段补 ≥1 条身体证据，或删情绪名词（961 N1 P1）",
    "N1-RELPAIR-MISSING": "同段补双人互动细节，或删关系结论（961 N1 P2）",
}


def check(text, chapter=1):
    rows = []
    for pno, para in enumerate(口径.split_paragraphs(text), 1):
        layer, code, word = judge(para)
        if not code:
            continue
        rows.append(口径.finding(
            口径.pos(chapter, pno), "L3", code,
            "%s「%s」%s" % (口径.pos(chapter, pno), 口径.clip(para, 18), layer + "：" + word),
            ADVICE[code],
            "exact" if layer == "L-A" else "pattern"))
    return rows


def readings(text):
    layers = {"L-A": 0, "L-B": 0, "L-C": 0}
    for para in 口径.split_paragraphs(text):
        layer, code, _ = judge(para)
        if layer:
            layers[layer] += 1
    return {"段数": len(口径.split_paragraphs(text)), "L-A直断": layers["L-A"],
            "L-B裸词": layers["L-B"], "L-C有证据": layers["L-C"]}


def main():
    ap = argparse.ArgumentParser(description="判红三层（961 N1 · 零外部依赖）")
    ap.add_argument("--file")
    ap.add_argument("--chapter", type=int, default=1)
    ap.add_argument("--json", action="store_true")
    a = ap.parse_args()
    text = 口径.read_text(a.file) if a.file else sys.stdin.read()
    rows = check(text, a.chapter)
    if a.json:
        口径.dump({"check": "判红三层", "rows": rows, "readings": readings(text)})
    else:
        sys.stdout.write(口径.table(rows) + "\n")
    return 1 if rows else 0


if __name__ == "__main__":
    sys.exit(main())
