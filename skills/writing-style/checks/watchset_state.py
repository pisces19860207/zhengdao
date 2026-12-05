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
  tier_ok(entry, tier)  该条是否允许放在该 tier（gold 另要人确认记录）
  tier_status_ok(entry, tier)  只看状态：该条状态是否属于该 tier（跑前校验用）
  gold_eligible(entry)  进 gold 的机械条件＝状态＋人确认＋期望/依据，三者齐
  tier_sync(tiers, eid, entry) 流转后同步 tiers（纯函数，返回新 tiers 与已做动作）
  tier_dir_findings(data)      三向：gold⊆confirmed／confirmed∉silver／silver⊆draft（边界见下）
  tier_id_findings(data)       重复 ID（entries 内／同一 tier 内）与孤儿 ID（tier 指向不存在的条目）

1162 的病根：状态改了而 tiers 不动 ⇒「已人工确认的条目仍留在 silver 被当候选跑」。
同步与三向体检都在本件做（唯一取值处），`tools/watchset-transition.py` 与
`check-watchset.py` / `run-watchset.py` 只调用，不各写一份等价判定。

1175 的边界划分（谁管状态、谁管成员；一个错只红一条）：
  · R5.spill 管**成员归属**：已 confirmed 的条目不得留在 silver（流转后漏除名）。
    它专属认领「status=confirmed 出现在 silver」这一种错。
  · R5.silverdir 管**状态合法性**：silver 成员状态必须是 draft；confirmed 那种归属错误
    由 spill 认领，故本方向对 confirmed 放行，不重复报。
  ⇒ confirmed@silver 只红 spill；deprecated/rejected/非法态@silver 只红 silverdir。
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


def tier_status_ok(entry, tier):
    """只看状态（不核人确认记录）：跑前校验用。

    与 tier_ok 分开是刻意的：run-watchset 只管「这条状态该不该在这 tier 里跑」，
    人确认记录缺不缺由 check-watchset 的 R2.gold 报——否则同一个缺口会同时咬两条，
    变异就失去单点定位（1130 已踩过一次）。
    """
    return tier in TIER_STATE and entry.get("status") in TIER_STATE[tier]


def gold_eligible(entry):
    """进 gold 的机械条件：状态 confirmed ＋ 人确认 who/when/basis 齐 ＋ 期望/依据齐。

    与 check-watchset 的 R2.gold / R3.fields 用同一批原语（tier_ok／record_ok／EXPECT_OK），
    所以「流转时自动入 gold」与「门禁判 gold」不会漂成两套口径。
    """
    if not tier_ok(entry, "gold"):
        return False
    exp = entry.get("expect")
    if not isinstance(exp, str) or not exp.strip().startswith(EXPECT_OK):
        return False
    basis = entry.get("basis")
    return isinstance(basis, str) and bool(basis.strip())


def tier_sync(tiers, eid, entry):
    """流转后按状态同步 tiers（纯函数）：不匹配即除名；confirmed 且够格才入 gold。

    返回 (新 tiers, 动作列表)。三条路都走这一个函数：
      draft→confirmed     silver 除名；够格则入 gold（入列仍以 check 口径为准）
      confirmed→deprecated gold 除名（silver 本来就不该有它）
      draft→rejected      silver 除名
    """
    src = tiers or {}
    new = {"gold": list(src.get("gold") or []), "silver": list(src.get("silver") or [])}
    acts = []
    for tier in ("gold", "silver"):
        if eid in new[tier] and not tier_status_ok(entry, tier):
            new[tier] = [x for x in new[tier] if x != eid]
            acts.append("从 %s 除名 %s" % (tier, eid))
    if eid not in new["gold"] and gold_eligible(entry):
        new["gold"].append(eid)
        acts.append("入 gold %s" % eid)
    return new, acts


def _by_id(data):
    out = {}
    for e in data.get("entries") or []:
        out.setdefault(e.get("id"), []).append(e)
    return out


def tier_dir_findings(data):
    """三向体检，分方向返回（谁的问题谁背，变异才咬得住单点）：

      gold    gold tier 每条必须 confirmed（状态合法性）
      spill   confirmed 不许留在 silver（成员归属：流转后漏除名，1162 病根）
      silver  silver tier 每条必须 draft（状态合法性；confirmed 归 spill，不重复报）

    边界（1175）：同一个错只红一条——confirmed@silver ⇒ 只红 spill；其余非 draft@silver
    ⇒ 只红 silver。实现上 spill 用 if、silver 用 elif，永不双红。
    孤儿（tier 指向不存在的条目）不在本函数报，由 tier_id_findings 报。
    """
    by_id = _by_id(data)
    tiers = data.get("tiers") or {}
    out = {"gold": [], "spill": [], "silver": []}
    for eid in tiers.get("gold") or []:
        es = by_id.get(eid) or []
        if not es:
            continue
        for e in es:
            if e.get("status") != "confirmed":
                out["gold"].append("gold %s status=%r（应 confirmed）" % (eid, e.get("status")))
    for eid in tiers.get("silver") or []:
        es = by_id.get(eid) or []
        if not es:
            continue
        for e in es:
            st = e.get("status")
            if st == "confirmed":
                # R5.spill 专属认领「成员归属」错：draft→confirmed 流转后漏从 silver 除名。
                # silverdir 下面用 elif 放行 confirmed——同一个错不许同时咬两条，否则变异失去单点定位。
                out["spill"].append("silver %s 已 confirmed（人工确认过的不许当候选跑）" % eid)
            elif st != "draft":
                # R5.silverdir 管「状态合法性」：silver 成员状态须为 draft；
                # confirmed 的归属错误归 spill，这里不重复报（边界见模块 docstring）。
                out["silver"].append("silver %s status=%r（应 draft）" % (eid, st))
    return out


def tier_id_findings(data):
    """重复 ID 与孤儿 ID——两者都会让「跑几条」和「报几条」对不上，一律红。"""
    out = []
    by_id = _by_id(data)
    for eid, es in by_id.items():
        if len(es) > 1:
            out.append("entries 里 %r 重复 %d 份" % (str(eid), len(es)))
    tiers = data.get("tiers") or {}
    for tier in ("gold", "silver"):
        ids = tiers.get(tier) or []
        seen = {}
        for eid in ids:
            seen[eid] = seen.get(eid, 0) + 1
        for eid, n in seen.items():
            if n > 1:
                out.append("%s tier 里 %r 重复 %d 次" % (tier, str(eid), n))
            if eid not in by_id:
                out.append("%s tier 里 %r 无对应条目（孤儿）" % (tier, str(eid)))
    return out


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

    # 1162：tiers 同步三路＋三向体检＋重复/孤儿 ID。正例与负例成对写，
    # 只写正例的判据是恒真的（730/905 教训），这里每条都要有一条能翻红的反例。
    conf, _ = apply(entry, "confirmed", rec)
    t1, a1 = tier_sync({"gold": [], "silver": ["T"]}, "T", conf)
    checks.append(("sync-confirm-out-of-silver", t1["silver"] == []))
    checks.append(("sync-confirm-into-gold", t1["gold"] == ["T"]))
    checks.append(("sync-confirm-two-acts", len(a1) == 2))

    thin, _ = apply(dict(entry, basis="   "), "confirmed", rec)  # 缺依据：状态够格但不够进 gold
    t2, _ = tier_sync({"gold": [], "silver": ["T"]}, "T", thin)
    checks.append(("sync-no-basis-not-gold", t2["gold"] == [] and t2["silver"] == []))

    conf_e = {"id": "T", "status": "confirmed", "expect": "GREEN", "basis": "T", "confirm": dict(rec)}
    dep, err_d = apply(conf_e, "deprecated", rec)
    t3, _ = tier_sync({"gold": ["T"], "silver": []}, "T", dep)
    checks.append(("sync-deprecated-out-of-gold", err_d is None and t3["gold"] == []))
    rej, _ = apply(entry, "rejected", rec)
    t4, _ = tier_sync({"gold": [], "silver": ["T"]}, "T", rej)
    checks.append(("sync-rejected-out-of-silver", t4["silver"] == []))

    dirty = {"tiers": {"gold": ["A"], "silver": ["B"]},
             "entries": [{"id": "A", "status": "draft"}, {"id": "B", "status": "confirmed"}]}
    fd = tier_dir_findings(dirty)
    checks.append(("dir-gold-not-confirmed", bool(fd["gold"])))
    checks.append(("dir-confirmed-in-silver", bool(fd["spill"])))
    # 1175 边界：confirmed@silver 归 spill 专属，silverdir 放行——
    # 这两个负例咬住「elif 改回独立 if」的退化（同一个错双红）。
    checks.append(("boundary-confirmed-only-spill",
                   bool(fd["spill"]) and not fd["silver"]))
    # 银层方向另用 deprecated 夹具咬：它不属于 spill 认领范围，必须只红 silverdir。
    dep_silver = {"tiers": {"gold": [], "silver": ["D"]},
                  "entries": [{"id": "D", "status": "deprecated"}]}
    fd_dep = tier_dir_findings(dep_silver)
    checks.append(("dir-silver-not-draft", bool(fd_dep["silver"])))
    checks.append(("boundary-deprecated-only-silver",
                   bool(fd_dep["silver"]) and not fd_dep["spill"]))
    clean = {"tiers": {"gold": ["A"], "silver": ["B"]},
             "entries": [{"id": "A", "status": "confirmed", "expect": "GREEN", "basis": "x",
                          "confirm": dict(rec)}, {"id": "B", "status": "draft"}]}
    fc = tier_dir_findings(clean)
    checks.append(("dir-clean-empty", not (fc["gold"] or fc["spill"] or fc["silver"])))

    dup = {"tiers": {"gold": [], "silver": ["A", "A", "ZZ"]}, "entries": [{"id": "A"}]}
    fi = tier_id_findings(dup)
    checks.append(("id-dup-in-tier", any("重复 2 次" in x for x in fi)))
    checks.append(("id-orphan", any("孤儿" in x and "ZZ" in x for x in fi)))
    checks.append(("id-clean-empty", not tier_id_findings(clean)))

    checks.append(("status-ok-silver-needs-draft", tier_status_ok({"status": "draft"}, "silver")))
    checks.append(("status-bad-silver-has-confirmed", not tier_status_ok({"status": "confirmed"}, "silver")))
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
