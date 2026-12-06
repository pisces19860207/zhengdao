#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""流水线 · 七列输出（1101 总装）

七列契约（与 1088 校正流水线同构）：
  位置 | 层 | 类型 | 证据 | 建议 | 置信度 | 需人确认
  1088 §三 是「章节｜段号｜层｜类型｜证据｜建议｜置信度」（七列）；本单把「章节+段号」合为
  **位置**（仍写 `第N章:段M`，可定位回到 1088 的两列），第 7 列按 1101 施工单换成 **需人确认**。
  列名与顺序的唯一取值处＝data/阈值.json `columns`，不在此另写。

两条线（1192 终极口径：正文侧零检测，除三条硬红线）：
  --line prompt  提示语/对话输出 ⇒ 句长H1／列表P3／术语H4／段落P10／标点／三类禁词
  --line prose   小说正文      ⇒ 零风格 findings／零提示；只走三条红线中的「假精确」
                                 （无据精读／医学诊断词），红线命中另走 redlines 通道
  对齐线（--card）只服务 prompt；正文阶段不提示风格（1087 §三.4 在 1192 下收窄）。
  A 线四条经 口径.guard_prompt_line 写死隔离，传 line=prose 当场抛错。

排序（1088 §三.1 可修性）：可修性分降序 → 层号升序 → 段号升序 → 类型字典序。

用法：
  python 流水线.py --file 稿.md --line prompt
  python 流水线.py --file 稿.md --line prose --card 卡.json --json
"""
import argparse
import importlib
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import 口径  # noqa: E402

PROMPT_CHECKS = ["句长", "列表数", "术语密度", "段落长度", "标点格式", "禁词命中"]
# 1192：正文侧只留三条红线中的「假精确」；其余判红三层/反惯性/标点/风格读数全撤。
PROSE_CHECKS = ["禁词命中"]
A_LINE = ("句长", "列表数", "术语密度", "段落长度")


def _mod(name):
    return importlib.import_module(name)


def repair_rank(row):
    """可修性分（1088 §三.1）：有「原文片段」+ 章:段 ⇒ 3；只有章:段 ⇒ 2；否则 1。"""
    ev = row.get("证据", "")
    if "「" in ev and "」" in ev:
        return 3
    if re.search(r"第\d+章:段\d+", row.get("位置", "")):
        return 2
    return 1


def _layer_no(row):
    return int(row.get("层", "L5")[1:])


def _para_no(row):
    m = re.search(r"段(\d+)", row.get("位置", ""))
    return int(m.group(1)) if m else 0


def sort_rows(rows):
    return sorted(rows, key=lambda r: (-repair_rank(r), _layer_no(r), _para_no(r), r.get("类型", "")))


def run(text, line="prompt", card=None, chapter=1):
    names = PROMPT_CHECKS if line == "prompt" else PROSE_CHECKS
    rows, readings = [], {}
    for name in names:
        mod = _mod(name)
        # A 线只服务提示语：即便变异把 A 线塞进 PROSE_CHECKS，也按 prompt 口径跑，
        # 好让「正文判句长」真的产出 H1 finding 被 R1 咬住，而不是抛异常掩盖问题。
        rows.extend(mod.check(text, chapter, "prompt") if name in A_LINE else mod.check(text, chapter))
        if hasattr(mod, "readings"):
            readings[name] = mod.readings(text)
    prompts, redlines = [], []
    if line == "prompt":
        if card:
            prompts = _mod("对齐").align(text, card)
    else:
        # 正文只露红线相关读数；「刻板推断」不是三条红线，连读数也不给。
        for name in list(readings):
            readings[name] = {k: v for k, v in readings[name].items()
                              if k != "刻板推断段数"}
        redlines = _mod("红线").check(text, include_precision=False)
    return sort_rows(rows), readings, prompts, redlines


def render(rows, readings=None, prompts=None, as_json=False, redlines=None):
    cols = 口径.params()["columns"]
    if as_json:
        import json
        sys.stdout.write(json.dumps({
            "columns": cols,
            "rows": rows,
            "readings": readings or {},
            "prompts": prompts or [],
            # 1192：红线命中不进七列，单独成通道；七列格式与判定码闭集零变化。
            "redlines": redlines or [],
        }, ensure_ascii=False, indent=2) + "\n")
        return
    sys.stdout.write(口径.table(rows) + "\n")
    for line in prompts or []:
        sys.stdout.write("提示\t" + line + "\n")
    for hit in redlines or []:
        sys.stdout.write("#红线\t%s\t%s\n" % (hit["红线"], hit["证据"]))
    if readings:
        for k, v in readings.items():
            sys.stdout.write("#读数\t%s\t%s\n" % (k, json_one_line(v)))


def json_one_line(v):
    import json
    return json.dumps(v, ensure_ascii=False, sort_keys=True)


def main():
    ap = argparse.ArgumentParser(description="文风 checks 流水线（零外部依赖 · 只读只报）")
    ap.add_argument("--file")
    ap.add_argument("--line", choices=["prompt", "prose"], default="prompt")
    ap.add_argument("--chapter", type=int, default=1)
    ap.add_argument("--card", help="文风卡 JSON（C 线，可选）")
    ap.add_argument("--json", action="store_true")
    a = ap.parse_args()
    text = 口径.read_text(a.file) if a.file else sys.stdin.read()
    card = None
    if a.card:
        import json
        with open(a.card, encoding="utf-8") as fh:
            card = json.load(fh)
    rows, readings, prompts, redlines = run(text, a.line, card, a.chapter)
    render(rows, readings, prompts, a.json, redlines)
    return 1 if (rows or redlines) else 0


if __name__ == "__main__":
    sys.exit(main())
