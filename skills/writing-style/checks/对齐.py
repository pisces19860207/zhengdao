#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""对齐 · 文风卡偏离提示（1101 · C 线，非红非绿）

口径来源：1087 `docs/文风Skill包.md` §三.4：
  1. 续写稿按 §三.2 同一口径测量，逐特征与卡上带比对；
  2. 全部落带内 ⇒ **零提示**（不评比、不打扰）；
  3. 出带 ⇒ 一行式「特征 X＝实测值，卡上带 a–b，偏 c 方向」，提示语本身受 1070 H1 约束；
  4. **用户覆盖项所在特征只对覆盖值判**，不对提取带判；
  5. 提示不阻断、不改写、不给替代稿。

卡（JSON 投影）：{"带": {"短句占比%": [30,45]}, "覆盖项": {"长句占比%": ">=30"}}
覆盖项落在 F1（句长分布）任一facet 上 ⇒ F1 整组退出带比对，只判覆盖值（这就是 E15 的零提示）。
不产 RED、不产分数、不产质量等级（1087 §四.1）。

用法：python 对齐.py --file 稿.md --card 卡.json [--json]
"""
import argparse
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import 口径  # noqa: E402
import 句长  # noqa: E402

F1 = ("短句占比%", "中句占比%", "长句占比%", "中位句长")


def _pred(value, expr):
    """覆盖值表达式：">=30" / "<=45" / "30-45"（闭区间）。"""
    if isinstance(expr, (list, tuple)):
        lo, hi = expr[0], expr[1]
        return lo <= value <= hi, "%s–%s" % (lo, hi)
    e = str(expr).replace(" ", "")
    if e.startswith(">="):
        return value >= float(e[2:]), "≥" + e[2:]
    if e.startswith(">"):
        return value > float(e[1:]), ">" + e[1:]
    if e.startswith("<="):
        return value <= float(e[2:]), "≤" + e[2:]
    if e.startswith("<"):
        return value < float(e[1:]), "<" + e[1:]
    if "-" in e:
        lo, hi = e.split("-", 1)
        return float(lo) <= value <= float(hi), "%s–%s" % (lo, hi)
    raise ValueError("覆盖项表达式看不懂：%r" % expr)


def align(text, card):
    """返回提示行列表；空列表＝零提示。"""
    m = 句长.measure(text)
    overrides = card.get("覆盖项") or {}
    bands = card.get("带") or {}
    lines = []
    # 覆盖项落在 F1（句长分布）任一 facet ⇒ F1 整组退出带比对（1087 §三.4.4：只对覆盖值判）
    f1_overridden = any(k in F1 for k in overrides)
    for feat, band in bands.items():
        if feat in overrides or (f1_overridden and feat in F1):
            continue
        val = m.get(feat)
        if val is None:
            continue
        lo, hi = band[0], band[1]
        if lo <= val <= hi:
            continue
        lines.append("%s＝%s，带 %s–%s，偏%s" % (feat, val, lo, hi, "多" if val > hi else "少"))
    for feat, expr in overrides.items():
        val = m.get(feat)
        if val is None:
            continue
        ok, shown = _pred(val, expr)
        if not ok:
            lines.append("%s＝%s，覆盖值 %s，偏%s" % (feat, val, shown, "少" if str(expr).startswith(">") else "多"))
    return lines


def main():
    ap = argparse.ArgumentParser(description="文风卡对齐（零外部依赖 · 只提示）")
    ap.add_argument("--file")
    ap.add_argument("--card", required=True)
    ap.add_argument("--json", action="store_true")
    a = ap.parse_args()
    text = 口径.read_text(a.file) if a.file else sys.stdin.read()
    import json
    with open(a.card, encoding="utf-8") as fh:
        card = json.load(fh)
    lines = align(text, card)
    if a.json:
        口径.dump({"check": "对齐", "prompts": lines, "readings": 句长.measure(text)})
    else:
        for line in lines:
            sys.stdout.write(line + "\n")
        if not lines:
            sys.stdout.write("（零提示）\n")
    return 0


if __name__ == "__main__":
    sys.exit(main())
