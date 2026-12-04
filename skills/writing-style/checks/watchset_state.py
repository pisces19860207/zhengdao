#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""watchset_state · 回归集条目状态机（1130 · 纯 Python，只读只报）

四态与合法流转（唯一取值处，别处不许再写一份）：
  draft → confirmed → deprecated
  draft → rejected
其余流转（含自环、rejected→confirmed、deprecated→confirmed 等）一律拒绝。

每次流转必记三样：who（人名/会话号）· when（时间）· basis（判据号或 file:行）。
只有 confirmed 可进 gold tier；draft 只进 silver tier（回归用）。
金标例子.json 由 1101 门禁逐字钉死，本件不动它——「进金标」＝进 gold tier。

对外 API：
  legal(src, dst)       合法流转判定
  record_ok(rec)        流转记录三件齐
  apply(entry, to, rec) 纯函数流转，返回 (新条目, 错误信息)
  findings(entry)       单条体检
  tier_ok(entry, tier)  该条是否允许放在该 tier
"""
import argparse
import json
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
DATA = os.path.join(os.path.dirname(HERE), "data")
DEFAULT_DATA = os.path.join(DATA, "watchset-1130.json")

STATES = ("draft", "confirmed", "deprecated", "rejected")
ALLOWED = (("draft", "confirmed"), ("confirmed", "deprecated"), ("draft", "rejected"))
REQUIRED = ("who", "when", "basis")
TIER_STATE = {"gold": ("confirmed",), "silver": ("draft",)}
EXPECT_OK = ("GREEN", "RED")


def legal(src, dst):
    return (src, dst) in ALLOWED


def record_ok(rec):
    if not isinstance(rec, dict):
        return False
    return all(isinstance(rec.get(k), str) and bool(rec[k].strip()) for k in REQUIRED)


def apply(entry, to, rec):
    """纯函数：非法流转或记录不全 ⇒ (None, 原因)；否则 (新条目, None)。"""
    src = entry.get("status")
    if src not in STATES:
        return None, "源态 %r 不在闭集" % src
    if to not in STATES:
        return None, "目标态 %r 不在闭集" % to
    if not legal(src, to):
        return None, "非法流转 %s→%s" % (src, to)
    if not record_ok(rec):
        return None, "流转记录缺 %s" % "/".join(REQUIRED)
    new = dict(entry)
    new["status"] = to
    clean = {k: rec[k].strip() for k in REQUIRED}
    if to == "confirmed":
        new["confirm"] = dict(clean)
    new["history"] = list(entry.get("history") or []) + [{"from": src, "to": to, **clean}]
    return new, None


def findings(entry):
    out = []
    eid = entry.get("id", "?")
    if entry.get("status") not in STATES:
        out.append("%s status=%r 不在闭集" % (eid, entry.get("status")))
    for h in entry.get("history") or []:
        if not legal(h.get("from"), h.get("to")):
            out.append("%s 历史含非法流转 %s→%s" % (eid, h.get("from"), h.get("to")))
        if not record_ok(h):
            out.append("%s 历史流转缺 who/when/basis" % eid)
    # confirmed 的人工确认记录由 R2.gold / tier_ok 管，不在此重复——
    # 否则「无人确认进金标」会同时咬 R1 与 R2，变异失去单点定位。
    return out


def tier_ok(entry, tier):
    if tier not in TIER_STATE:
        return False
    if entry.get("status") not in TIER_STATE[tier]:
        return False
    if tier == "gold" and not record_ok(entry.get("confirm")):
        return False
    return True


def load(path=None):
    with open(path or DEFAULT_DATA, encoding="utf-8") as fh:
        return json.load(fh)


def selftest():
    """合法三条通、非法与缺记录必须拒——给门禁真跑用。"""
    checks = []
    entry = {"id": "T", "status": "draft", "expect": "GREEN", "basis": "T"}
    rec = {"who": "测试人", "when": "2026-12-04T00:00:00+08:00", "basis": "R1"}
    for src, dst in ALLOWED:
        e = dict(entry, status=src)
        _, err = apply(e, dst, rec)
        checks.append(("legal:%s→%s" % (src, dst), err is None))
    for src, dst in (("draft", "deprecated"), ("draft", "draft"),
                     ("rejected", "confirmed"), ("deprecated", "confirmed"),
                     ("confirmed", "rejected")):
        e = dict(entry, status=src)
        _, err = apply(e, dst, rec)
        checks.append(("illegal:%s→%s" % (src, dst), err is not None))
    _, err = apply(entry, "confirmed", {"who": "测试人", "when": "x"})
    checks.append(("record-incomplete", err is not None))
    checks.append(("gold-needs-confirm", not tier_ok(dict(entry, status="confirmed"), "gold")))
    checks.append(("draft-not-gold", not tier_ok(entry, "gold")))
    checks.append(("draft-in-silver", tier_ok(entry, "silver")))
    return [{"case": c, "ok": bool(v)} for c, v in checks]


def main():
    ap = argparse.ArgumentParser(description="回归集状态机（只读只报）")
    ap.add_argument("--selftest", action="store_true")
    a = ap.parse_args()
    rows = selftest() if a.selftest else [{"state": s} for s in STATES]
    print(json.dumps({"checks": rows, "fails": len([r for r in rows if not r["ok"]])},
                     ensure_ascii=False, indent=2))
    return 0 if all(r["ok"] for r in rows) else 1


if __name__ == "__main__":
    sys.exit(main())
