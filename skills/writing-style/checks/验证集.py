#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""验证集 · 1087 §六 十五例逐例对读数（1101 的验收执行器）

纪律：
  · 期望值**只从 data/例子.json 读**，代码里不另写一份；例子.json 的期望逐字来自
    `docs/文风Skill包.md` §六（1087）。**不许为了让读数对上而改期望**——门禁
    `tools/check-writing-checks-1101.py` 会把例子.json、文档 §六、1087 基线三方对死。
  · 每例先按「走哪条」分派，再断言两件事：
      ① 读数与期望一致；
      ② 不串码：RED 例必须只出一条，且它的 `类型` 就是期望码（防"红了但红在别的判据上"）。
  · GREEN 例必须零 finding（不是"没看到"）。

用法：python 验证集.py [--json] [--only E6]
"""
import argparse
import importlib
import json
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import 口径  # noqa: E402

EXAMPLES = os.path.join(口径.DATA, "例子.json")
CODES = ("n1", "alias", "h1", "p3", "h4", "anti", "forbid", "align")
DISPATCH = {
    "n1": ("判红三层", "check"),
    "h1": ("句长", "prompt"),
    "p3": ("列表数", "check"),
    "h4": ("术语密度", "prompt"),
    "anti": ("反惯性", "check"),
    "forbid": ("禁词命中", "check"),
}


def _check(name, text, mode):
    mod = importlib.import_module(name)
    if mode == "prompt":
        return mod.check(text, 1, "prompt")
    return mod.check(text, 1)


def run_one(ex):
    d = ex["dispatch"]
    if d not in CODES:
        raise SystemExit("未知 dispatch：%r（%s）" % (d, ex["id"]))
    if d == "align":
        prompts = importlib.import_module("对齐").align(ex["文本"], ex.get("card") or {})
        if not prompts:
            return "零提示", 0, True
        if len(prompts) == 1:
            return "提示一行式", 0, True
        return "提示多行(%d)" % len(prompts), 0, False
    if d == "alias":
        hits = importlib.import_module("词表识别").resolve(ex["文本"])
        return ("GREEN(同档识别)" if hits else "GREEN"), 0, True
    name, mode = DISPATCH[d]
    rows = _check(name, ex["文本"], mode)
    if not rows:
        return "GREEN", 0, True
    reading = "RED(%s)" % rows[0]["类型"]
    unique = len({r["类型"] for r in rows})
    return reading, len(rows), unique == 1


def main():
    ap = argparse.ArgumentParser(description="十五例验收集（零外部依赖）")
    ap.add_argument("--json", action="store_true")
    ap.add_argument("--only")
    a = ap.parse_args()
    with open(EXAMPLES, encoding="utf-8") as fh:
        data = json.load(fh)
    exs = data["examples"]
    if a.only:
        exs = [e for e in exs if e["id"] == a.only]
    results, fails = [], 0
    for ex in exs:
        reading, n, single = run_one(ex)
        ok = (reading == ex["期望"]) and single and (n <= 1)
        if not ok:
            fails += 1
        results.append({"id": ex["id"], "走哪条": ex["走哪条"], "期望": ex["期望"],
                        "实测": reading, "条数": n, "不串码": single, "判定": "PASS" if ok else "FAIL"})
    if a.json:
        sys.stdout.write(json.dumps({"total": len(results), "fails": fails, "results": results},
                                    ensure_ascii=False, indent=2) + "\n")
    else:
        sys.stdout.write("编号\t走哪条\t期望\t实测\t条数\t判定\n")
        for r in results:
            sys.stdout.write("%(id)s\t%(走哪条)s\t%(期望)s\t%(实测)s\t%(条数)d\t%(判定)s\n" % r)
        sys.stdout.write("—— 共 %d 例，FAIL %d ——\n" % (len(results), fails))
    return 1 if fails else 0


if __name__ == "__main__":
    sys.exit(main())
