#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""check-watchset · 回归集状态门禁（1130 建 · 1162 补双向，只读只报）

  R1.state     四态闭集与合法流转表与 watchset_state 一致；历史流转合法且记录齐
  R2.gold      gold tier 每条必须是 confirmed 且带人工确认记录；draft 不得进 gold
  R3.fields    每条有期望（GREEN/RED…）与依据
  R4.duplicate 同一条（同 id 或同正文）不许同时存在 draft 与 confirmed 两份
  R5.golddir   gold ⊆ confirmed（gold 里每条必须是 confirmed）          ┐
  R5.spill     confirmed ∉ silver（成员归属：确认后漏除名，专属认领）    ├ 1162 三向／1175 划界
  R5.silverdir silver ⊆ draft（状态合法性；confirmed 归 spill，不重复报）┘
  R6.idmap     重复 ID（entries 内／同一 tier 内）与孤儿 ID（tier 指向不存在的条目）⇒ 红

R1–R4 是 1130 就有的判据，1162 逐字未动（只在其后追加行）；新增的行各有独立 id，
便于变异按 id 点名——同一行里塞三个方向会让「少了一个方向」查不出来。

用法：python check-watchset.py [--data path] [--json]
"""
import argparse
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import watchset_state as ws  # noqa: E402


def validate(data):
    rows = []
    entries = data.get("entries") or []
    by_id = {}
    for e in entries:
        by_id.setdefault(e.get("id"), []).append(e)

    # R1.state
    bad = []
    if tuple(data.get("states") or ()) != ws.STATES:
        bad.append("表内 states 与状态机闭集不符")
    if [tuple(x) for x in data.get("transitionsAllowed") or []] != list(ws.ALLOWED):
        bad.append("表内 transitionsAllowed 与状态机不符")
    for e in entries:
        for f in ws.findings(e):
            bad.append(f)
    rows.append({"id": "R1.state", "ok": not bad,
                 "detail": "四态＋三条合法流转；问题=%s" % (bad or "无")})

    # R2.gold
    bad = []
    gold = data.get("tiers", {}).get("gold") or []
    for eid in gold:
        es = by_id.get(eid) or []
        if len(es) != 1:
            bad.append("gold %s 找不到唯一条目" % eid)
            continue
        e = es[0]
        if e.get("status") != "confirmed":
            bad.append("gold %s status=%s（应 confirmed）" % (eid, e.get("status")))
        if not ws.record_ok(e.get("confirm")):
            bad.append("gold %s 缺 who/when/basis 人工确认记录" % eid)
    for e in entries:
        if e.get("id") in gold and e.get("status") == "draft":
            bad.append("draft %s 混进 gold" % e.get("id"))
    rows.append({"id": "R2.gold", "ok": not bad,
                 "detail": "gold %d 条逐条人确认；问题=%s" % (len(gold), bad or "无")})

    # R3.fields
    bad = []
    for e in entries:
        eid = e.get("id", "?")
        exp = e.get("expect")
        if not isinstance(exp, str) or not exp.strip() or not exp.startswith(ws.EXPECT_OK):
            bad.append("%s 期望=%r（须 GREEN/RED…）" % (eid, exp))
        if not isinstance(e.get("basis"), str) or not e["basis"].strip():
            bad.append("%s 缺依据" % eid)
    rows.append({"id": "R3.fields", "ok": not bad,
                 "detail": "%d 条均有期望与依据；问题=%s" % (len(entries), bad or "无")})

    # R4.duplicate
    bad = []
    for key_name, key_fn in (("id", lambda e: e.get("id")), ("正文", lambda e: e.get("text"))):
        groups = {}
        for e in entries:
            groups.setdefault(key_fn(e), []).append(e)
        for key, es in groups.items():
            sts = {e.get("status") for e in es}
            if "draft" in sts and "confirmed" in sts:
                bad.append("同%s %r 同时存在 draft 与 confirmed" % (key_name, str(key)[:24]))
    rows.append({"id": "R4.duplicate", "ok": not bad,
                 "detail": "同条双份检查（id＋正文）；问题=%s" % (bad or "无")})

    # R5 三向（1162）：状态与 tier 必须互相锁住，不只是 gold→confirmed 单向。
    dirs = ws.tier_dir_findings(data)
    for aid, key, label in (("R5.golddir", "gold", "gold ⊆ confirmed（状态合法性）"),
                            ("R5.spill", "spill", "confirmed ∉ silver（成员归属，专属）"),
                            ("R5.silverdir", "silver", "silver ⊆ draft（状态合法性；confirmed 归 spill）")):
        rows.append({"id": aid, "ok": not dirs[key],
                     "detail": "%s；问题=%s" % (label, dirs[key] or "无")})

    # R6 重复/孤儿 ID（1162）：tier 与 entries 必须一一对上，否则「跑几条」说不清。
    idbad = ws.tier_id_findings(data)
    rows.append({"id": "R6.idmap", "ok": not idbad,
                 "detail": "重复 ID＋孤儿 ID；问题=%s" % (idbad or "无")})
    return rows


def main():
    ap = argparse.ArgumentParser(description="回归集状态门禁（只读只报）")
    ap.add_argument("--data", default=ws.DEFAULT_DATA)
    ap.add_argument("--json", action="store_true")
    a = ap.parse_args()
    with open(a.data, encoding="utf-8") as fh:
        data = json.load(fh)
    rows = validate(data)
    fails = [r for r in rows if not r["ok"]]
    if a.json:
        print(json.dumps({"checks": rows, "fails": len(fails)}, ensure_ascii=False, indent=2))
    else:
        for r in rows:
            print("%-14s %s  %s" % (r["id"], "PASS" if r["ok"] else "FAIL", r["detail"][:220]))
        print("—— %d 条，FAIL %d ——" % (len(rows), len(fails)))
    return 1 if fails else 0


if __name__ == "__main__":
    sys.exit(main())
