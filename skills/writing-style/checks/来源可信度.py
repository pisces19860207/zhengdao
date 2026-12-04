#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""来源可信度 · 只加在 1057 ③的来源豁免口（1129）

问题：旧实现「文本里出现来源标记 ⇒ 放行」，写个假来源也过。
本件把豁免口换成三态互斥判定：

  来源可核              ⇒ 放行（解析到真源 file:行，且点值落在该源覆盖内）
  来源不存在            ⇒ 红（ID 解析不到真源 file:行）
  来源存在但引错范围    ⇒ 红（量纲/数值不在该源实际覆盖内）

两条边界（1129 派工单）：不改 1057 三类判据；不改 739 反惯性。
本件只管「来源对不对得上」，不评内容好坏。

对外 API：
  assess(para)  → None（本段无来源标记）或 dict{state,file,covers,detail,ids}
  registry()    → 来源登记.json（唯一机器表）
"""
import argparse
import json
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import 口径  # noqa: E402

REG_PATH = os.path.join(口径.DATA, "来源登记.json")
_CACHE = {}

_STATES = ("来源可核", "来源不存在", "来源存在但引错范围")


def registry():
    """唯一机器表；缺表即报错，不许代码里凑默认值。"""
    if "r" not in _CACHE:
        with open(REG_PATH, encoding="utf-8") as fh:
            _CACHE["r"] = json.load(fh)
    return _CACHE["r"]


def _markers():
    return 口径.params()["forbidden"]["sourceMarkers"]


def _first_mark(para):
    """第一个来源标记的起点；没有返回 len(para)。"""
    marks = sorted(_markers(), key=len, reverse=True)
    idxs = [para.find(m) for m in marks if para.find(m) >= 0]
    return min(idxs) if idxs else len(para)


def _ref_text(para):
    """取第一个来源标记之后的串（多来源同括号时也一并取到）。"""
    start = _first_mark(para)
    if start >= len(para):
        return ""
    marks = sorted(_markers(), key=len, reverse=True)
    tail = para[start:]
    ends = [tail.find(m) for m in marks if tail.find(m) > 0]
    if ends:
        tail = tail[:min(ends)]
    return tail[:120]


def _prose_text(para):
    """来源标记之前的正文：只有这里的点值是『被支撑的断言』。

    来源串自身写的 `P50=13.1cm`／`125–140mm` 是证据读数，不是断言；
    若把它们当断言，W7（15.9 引 P50=13.1）与 W8（体温引长度带）会假绿。
    """
    return para[:_first_mark(para)]


def _clean_ref(ref):
    """抹掉点值/区间/分位记号，避免把 13、125 当成 ID。"""
    s = re.sub(r"\d+(?:\.\d+)?\s*[–\-~至]\s*\d+(?:\.\d+)?\s*(?:cm|mm|ml|℃|厘米|毫米|公分|毫升)?", " ", ref)
    s = re.sub(r"[一二三四五六七八九十两半]+(?:\s*点[一二三四五六七八九])?\s*(?:毫米|厘米|公分|毫升|秒|分钟)", " ", s)
    s = re.sub(r"\d+(?:\.\d+)?\s*(?:毫米|厘米|公分|毫升|毫克|秒|分钟|℃|cm|mm|ml|kg)", " ", s)
    s = re.sub(r"P\s*\d+", " ", s, flags=re.I)
    s = re.sub(r"\d{2,5}\s*/\s*台账\s*#\s*\d+", " ", s)
    return s


def _extract_ids(ref):
    """数字 ID、台账行 ID、文字符号 ID 三类；顺序稳定、去重。"""
    reg = registry()
    out = []
    for m in re.finditer(r"(\d{2,5})\s*/\s*台账\s*#\s*(\d+)", ref):
        out.append("%s/台账#%s" % (m.group(1), m.group(2)))
    cleaned = _clean_ref(ref)
    for m in re.finditer(r"(?<![\dA-Za-z.])\d{2,5}(?![\d.A-Za-z℃])", cleaned):
        if m.group() not in out:
            out.append(m.group())
    for src in reg["sources"]:
        sid = src["id"]
        if not sid.isdigit() and "/" not in sid and sid in ref and sid not in out:
            out.append(sid)
    return out


def _claims(para):
    """从段落里取点值 → (数值, 原单位, 量纲)。同一段多个点值全取。"""
    reg = registry()
    up = reg["unitPolicy"]
    dims = up["dimensionByUnit"]
    digits = up["cnDigit"]
    units = sorted(set(list(dims.keys())), key=len, reverse=True)
    out, seen = [], set()
    for pat in 口径.params()["forbidden"]["falsePrecisionPatterns"]:
        for m in re.finditer(pat, para):
            raw = m.group()
            num = re.search(r"\d+(?:\.\d+)?", raw)
            if num:
                value = float(num.group())
            else:
                value = None
                for ch in raw:
                    if ch in digits:
                        value = digits[ch] if value is None else value * 10 + digits[ch]
                    elif ch == "点":
                        value = float(value) + digits.get(raw[raw.index("点") + 1], 0) / 10.0
                        break
                if value is None:
                    continue
            unit = next((u for u in units if u in raw), None)
            if not unit:
                continue
            key = (round(float(value), 4), unit)
            if key in seen:
                continue
            seen.add(key)
            out.append({"value": float(value), "unit": unit, "dimension": dims[unit]})
    return out


def _to_cm(value, unit):
    return value * registry()["unitPolicy"]["lengthToCm"].get(unit, 1.0)


def covers(entry, claim):
    """该源条目是否覆盖这个点值：量纲先对齐，再看数值/带。"""
    if entry.get("kind") in ("lexicon", "contract"):
        return False
    if entry.get("dimension") != claim["dimension"]:
        return False
    dim = claim["dimension"]
    if dim == "长度cm":
        factor = registry()["unitPolicy"]["lengthToCm"].get(entry.get("unit", "cm"), 1.0)
        got = _to_cm(claim["value"], claim["unit"])
        if "value" in entry:
            tol = registry().get("pointToleranceCm", 0.15)
            return abs(got - entry["value"] * factor) <= tol
        return entry["lo"] * factor - 1e-9 <= got <= entry["hi"] * factor + 1e-9
    if "lo" in entry and "hi" in entry:
        return entry["lo"] - 1e-9 <= claim["value"] <= entry["hi"] + 1e-9
    if "value" in entry:
        return abs(claim["value"] - entry["value"]) <= 1e-9
    return False


def _loc(entry):
    return "%s:%s" % (entry.get("file", "?"), entry.get("line", "?"))


def assess(para):
    """三段互斥判定。无来源标记返回 None；否则 state 必为三态之一。"""
    if not any(m in para for m in _markers()):
        return None
    reg = registry()
    ref = _ref_text(para)
    ids = _extract_ids(ref)
    claims = _claims(_prose_text(para))
    unres = {u["id"]: u for u in reg["unresolvable"]}
    by_id = {s["id"]: s for s in reg["sources"]}

    resolved, reasons = [], []
    for sid in ids:
        if sid in unres:
            reasons.append("%s：%s" % (sid, unres[sid]["reason"]))
        elif sid not in by_id:
            reasons.append("%s：未登记编号" % sid)
        else:
            resolved.append(by_id[sid])

    if not resolved:
        detail = "；".join(reasons) if reasons else "来源标记后无可解析 ID，不能对账"
        return {"state": "来源不存在", "file": "", "covers": "", "detail": detail, "ids": ids}

    entries = []
    for src in resolved:
        hits = [e for e in src["entries"] if any(tok in ref for tok in e["match"])]
        entries.extend(hits or [])
        if not hits:
            reasons.append("%s：%s 中无可用条目" % (src["id"], src["covers"]))

    if not entries:
        e = resolved[0]["entries"][0]
        return {"state": "来源存在但引错范围", "file": _loc(e), "covers": e["covers"],
                "detail": "解析到来源但未落到覆盖条目；%s 覆盖＝%s" % (e["ref"], e["covers"]), "ids": ids}

    for e in entries:
        if any(covers(e, c) for c in claims):
            return {"state": "来源可核", "file": _loc(e), "covers": e["covers"],
                    "detail": "%s 解析到 %s；覆盖＝%s" % (ids, _loc(e), e["covers"]), "ids": ids}

    e = entries[0]
    return {"state": "来源存在但引错范围", "file": _loc(e), "covers": e["covers"],
            "detail": "%s 覆盖不了本段点值；%s 覆盖＝%s" % (e["ref"], _loc(e), e["covers"]), "ids": ids}


def main():
    ap = argparse.ArgumentParser(description="来源可信度三态判定（只读只报）")
    ap.add_argument("--file")
    a = ap.parse_args()
    text = 口径.read_text(a.file) if a.file else sys.stdin.read()
    for pno, para in enumerate(口径.split_paragraphs(text), 1):
        v = assess(para)
        if v:
            口径.dump({"段": pno, "态": v["state"], "file": v["file"],
                       "covers": v["covers"], "detail": v["detail"], "ids": v["ids"]})
    return 0


if __name__ == "__main__":
    sys.exit(main())
