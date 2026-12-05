#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""run-watchset · 回归入口（1130 建 · 1162 加跑前校验，只读只报）

  --tier gold   只跑 gold tier（必须 confirmed）
  --tier silver 只跑 silver tier（draft，回归用）

跑前校验（1162）：tier 里任何一条的状态与 tier 不符、或是孤儿 ID、或同 tier 重复登记，
**一条都不跑**，直接拒跑并点名是哪几条。1162 的病根就是「已人工确认的样例仍留在 silver
被当候选跑」——只在 check 里报红不够，跑的时候必须先拦住。

输出三数（必有，不许只报「通过」）：
  命中  实测 == 期望（含 GREEN 与 RED 各类）
  漏报  期望 RED 而实测 GREEN（该红没红）
  误报  其余不一致（期望 GREEN 却红，或 RED 码串到别的判据）
三数之和恒等于本 tier 条数。

退出码：0 三数无漏报无误报；1 有漏报/误报；2 无此 tier；3 拒跑（状态与 tier 不符/孤儿/重 ID）。

用法：python run-watchset.py --tier gold|silver [--data path] [--json]
"""
import argparse
import importlib
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import watchset_state as ws  # noqa: E402

DISPATCH = {
    "n1": ("判红三层", "check"),
    "h1": ("句长", "prompt"),
    "p3": ("列表数", "check"),
    "h4": ("术语密度", "prompt"),
    "anti": ("反惯性", "check"),
    "forbid": ("禁词命中", "check"),
}


def run_one(entry):
    d = entry.get("dispatch")
    if d not in DISPATCH:
        return "ERR(dispatch=%r)" % d
    name, mode = DISPATCH[d]
    mod = importlib.import_module(name)
    rows = mod.check(entry["text"], 1, "prompt") if mode == "prompt" else mod.check(entry["text"], 1)
    return ("RED(%s)" % rows[0]["类型"]) if rows else "GREEN"


def precheck(data, tier):
    """跑前校验（纯函数）：返回 (ids, 问题列表)。ids 为 None 表该 tier 不存在。

    只核**状态**（tier_status_ok），不核人确认记录——记录缺口归 check-watchset 的
    R2.gold 报，这里重复核会让同一个缺口咬两条判据，变异没法单点定位。
    """
    ids = (data.get("tiers") or {}).get(tier)
    if not isinstance(ids, list):
        return None, []
    by_id = {}
    for e in data.get("entries") or []:
        by_id.setdefault(e.get("id"), []).append(e)
    probs, seen = [], set()
    for eid in ids:
        if eid in seen:
            probs.append("%s 在本 tier 重复登记（跑几次说不清）" % eid)
            continue
        seen.add(eid)
        es = by_id.get(eid) or []
        if not es:
            probs.append("%s 在 entries 里找不到（孤儿 ID）" % eid)
            continue
        if len(es) > 1:
            probs.append("%s 在 entries 里有 %d 份（重 ID）" % (eid, len(es)))
            continue
        if not ws.tier_status_ok(es[0], tier):
            probs.append("%s status=%s，%s tier 只收 %s" % (
                eid, es[0].get("status"), tier, "/".join(ws.TIER_STATE[tier])))
    return ids, probs


def run(data, tier):
    ids = (data.get("tiers") or {}).get(tier)
    if not isinstance(ids, list):
        return None
    by_id = {e.get("id"): e for e in data.get("entries") or []}
    hit = miss = false_alarm = 0
    detail = []
    for eid in ids:
        e = by_id.get(eid)
        if not e:
            continue
        expect, actual = e.get("expect"), run_one(e)
        if actual == expect:
            hit += 1
            kind = "命中"
        elif str(expect).startswith("RED") and actual == "GREEN":
            miss += 1
            kind = "漏报"
        else:
            false_alarm += 1
            kind = "误报"
        detail.append({"id": eid, "期望": expect, "实测": actual, "判": kind})
    return {"tier": tier, "命中": hit, "漏报": miss, "误报": false_alarm,
            "total": hit + miss + false_alarm, "detail": detail}


def main():
    ap = argparse.ArgumentParser(description="回归集三数入口（只读只报）")
    ap.add_argument("--tier", choices=("gold", "silver"), required=True)
    ap.add_argument("--data", default=ws.DEFAULT_DATA)
    ap.add_argument("--json", action="store_true")
    a = ap.parse_args()
    with open(a.data, encoding="utf-8") as fh:
        data = json.load(fh)
    ids, probs = precheck(data, a.tier)
    if ids is None:
        print("无 tier=%s" % a.tier)
        return 2
    if probs:
        print("拒跑：tier=%s 有 %d 条状态/登记与 tier 不符，一条都没跑" % (a.tier, len(probs)))
        for x in probs:
            print("  - %s" % x)
        return 3
    r = run(data, a.tier)
    if r is None:
        print("无 tier=%s" % a.tier)
        return 2
    if a.json:
        print(json.dumps(r, ensure_ascii=False, indent=2))
    else:
        print("tier=%s 命中=%d 漏报=%d 误报=%d（共 %d）" %
              (r["tier"], r["命中"], r["漏报"], r["误报"], r["total"]))
        for d in r["detail"]:
            print("  %-4s 期望=%-14s 实测=%-14s %s" %
                  (d["id"], d["期望"], d["实测"], d["判"]))
    return 0 if (r["漏报"] == 0 and r["误报"] == 0) else 1


if __name__ == "__main__":
    sys.exit(main())
