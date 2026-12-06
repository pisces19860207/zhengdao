#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""facts_suggest · 用户问才给事实＋出处（1192 轻入口一）

口径：派工单 `1192` 终极口径 §① —— 用户需要事实时才出事实建议；不主动堆。
事实只从 `data/来源登记.json` 逐条取，带 file:行 出处；查不到就说未登记，
不补一个像真的。红线「事实错」的核也只在 ask=True 时启动（见 红线.py）。
"""
import argparse
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import 口径  # noqa: E402
import 来源可信度  # noqa: E402

ASK_ONLY = True


def facts_suggest(question="", ask=False):
    """用户问（ask=True）才给事实；否则零事实、零出处、零建议。"""
    if ASK_ONLY and not ask:
        return {"事实": [], "出处": [], "红线": None, "说明": "用户未问事实，不主动堆"}

    reg = 来源可信度.registry()
    q = re.sub(r"\s+", "", question or "")
    facts, seen = [], set()
    for src in reg["sources"]:
        for entry in src.get("entries", []):
            keys = [entry.get("ref", "")] + list(entry.get("match", []))
            if not any(k and k in q for k in keys):
                continue
            where = "%s:%d" % (entry.get("file") or src["file"],
                               entry.get("line") or src["line"])
            key = (entry.get("covers", ""), where)
            if key in seen:
                continue
            seen.add(key)
            facts.append({
                "事实": entry.get("covers", ""),
                "出处": where,
                "单位": entry.get("unit", ""),
            })

    verdict = None
    marks = 口径.params()["forbidden"]["sourceMarkers"]
    if any(m in question for m in marks):
        verdict = 来源可信度.assess(question)
    red = None
    if verdict and verdict["state"] in ("来源不存在", "来源存在但引错范围"):
        red = "事实错"

    return {
        "事实": facts,
        "出处": [f["出处"] for f in facts],
        "红线": red,
        "说明": "" if facts else "未登记，不给未经核实的事实",
    }


def main():
    ap = argparse.ArgumentParser(description="facts_suggest（1192 · 用户问才给）")
    ap.add_argument("--question", default="")
    ap.add_argument("--ask", action="store_true")
    ap.add_argument("--json", action="store_true")
    a = ap.parse_args()
    out = facts_suggest(a.question, a.ask)
    if a.json:
        口径.dump(out)
    else:
        for f in out["事实"]:
            sys.stdout.write("%s\t%s\t%s\n" % (f["事实"], f["出处"], f["单位"]))
        if out["红线"]:
            sys.stdout.write("红线\t%s\n" % out["红线"])
    return 1 if out["红线"] else 0


if __name__ == "__main__":
    sys.exit(main())
