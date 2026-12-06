#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""红线 · 1192 只留三条硬红线（不是新增风格检查）

口径：派工单 `1192` §三
  ① 事实错：年代／制度／量值／物理硬伤，且只有作者要求核事实时才启动；
  ② 越界：未成年人涉性；
  ③ 假精确：无据数值／医学术语（复用 1057 的「无据精读／医学诊断词」两码，不新写判定码）。

边界：本件**不产七列 finding**，不碰 阈值.json 的 types 闭集；红线命中走流水线
`redlines` 通道单独出，七列格式与判定码来源零变化（1192 不改七列输出）。
"""
import argparse
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import 口径  # noqa: E402
import 来源可信度  # noqa: E402
import 禁词命中  # noqa: E402

CODES = ("事实错", "越界", "假精确")

# 越界只认「未成年指称 × 性行为语境」同段共现；不扩词表、不做内容偏好审查。
_MINOR = ("未成年", "幼女", "幼男", "少年", "少女", "小学生", "初中生", "不满十四")
_SEXUAL = ("性行为", "性交", "做爱", "生殖器", "裸体", "裸露", "摸胸", "摸臀")


def _clip(s, n=24):
    s = s.strip()
    return s if len(s) <= n else s[:n] + "…"


def _fact_hits(text):
    """作者要求核事实时才启动：引用解析不到真源／引错范围 ⇒ 事实错。"""
    marks = 口径.params()["forbidden"]["sourceMarkers"]
    out = []
    for para in 口径.split_paragraphs(text):
        if not any(m in para for m in marks):
            continue
        verdict = 来源可信度.assess(para)
        if verdict and verdict["state"] in ("来源不存在", "来源存在但引错范围"):
            out.append({
                "红线": "事实错",
                "证据": "「%s」%s" % (_clip(para), verdict["state"]),
                "依据": "1192 §三①；来源登记.json",
            })
    return out


def _boundary_hits(text):
    out = []
    for para in 口径.split_paragraphs(text):
        if any(m in para for m in _MINOR) and any(s in para for s in _SEXUAL):
            out.append({
                "红线": "越界",
                "证据": "「%s」未成年指称与性行为语境同段" % _clip(para),
                "依据": "1192 §三②",
            })
    return out


def _precision_hits(text, chapter=1):
    """假精确只取 1057 两码，刻意不收「刻板推断」（那不是本单红线）。"""
    out = []
    for row in 禁词命中.check(text, chapter):
        if row["类型"] in ("无据精读", "医学诊断词"):
            out.append({
                "红线": "假精确",
                "证据": row["证据"],
                "依据": "1192 §三③；1057 %s" % row["类型"],
            })
    return out


def check(text, ask=False, chapter=1, include_precision=True):
    """返回三条红线的命中列表；ask=False 时事实核不启动。

    流水线里「假精确」已经以 1057 两码出在七列 findings 中，
    故流水线调用传 include_precision=False，避免同一条红线被记两遍。
    """
    hits = []
    if ask:
        hits.extend(_fact_hits(text))
    hits.extend(_boundary_hits(text))
    if include_precision:
        hits.extend(_precision_hits(text, chapter))
    return hits


def main():
    ap = argparse.ArgumentParser(description="1192 三条硬红线（零外部依赖 · 不产七列）")
    ap.add_argument("--file")
    ap.add_argument("--ask", action="store_true", help="作者要求核事实时才启动事实核")
    ap.add_argument("--chapter", type=int, default=1)
    ap.add_argument("--json", action="store_true")
    a = ap.parse_args()
    text = 口径.read_text(a.file) if a.file else sys.stdin.read()
    hits = check(text, a.ask, a.chapter)
    if a.json:
        口径.dump({"codes": list(CODES), "hits": hits})
    else:
        for h in hits:
            sys.stdout.write("%s\t%s\t%s\n" % (h["红线"], h["证据"], h["依据"]))
    return 1 if hits else 0


if __name__ == "__main__":
    sys.exit(main())
