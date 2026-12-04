#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""禁词命中 · 只有 1057 的三类（1101 check #4）

口径来源：1057 §二（含 02:30/02:35/02:40 三次补裁定）——**只三类，全是"质量问题"**：
  ① 医学/诊断词  错在把「判定」变成「诊断」
  ② 刻板推断词   错在错误推论（体毛浓⇒强、尺寸⇒能力、害羞⇒顺从、一看就…）
  ③ 无据精读     错在假精确（毫米/毫升/秒的点值，且同段无来源）
**第四类（内容偏好）永不进表**：不因露骨/敏感/不雅/负面而禁（1057 边界）。

③ 的豁免（1129 收紧）：同段出现来源标记后，再过一层「来源可信度」——
  来源可核（真源 file:行 ＋ 点值落在该源覆盖内）⇒ 放行；
  来源不存在／来源存在但引错范围 ⇒ 仍记无据精读。
  只加这一层；1057 三类判据与 739 反惯性口径零改动。
三条判定顺序固定 ①→②→③，一个段每类最多记一条（避免同段刷屏）。

用法：python 禁词命中.py --file 稿.md [--chapter 1] [--json]
"""
import argparse
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import 口径  # noqa: E402
import 来源可信度  # noqa: E402

ADVICE = {
    "医学诊断词": "删病名/诊疗词，改写成可观察的状态档，不给诊断（1057 ①）",
    "刻板推断": "各维各自给档，不跨维推断人格与能力（1057 ②）",
    "无据精读": "改用档位句（长度档=长／量档=微／时段=短），或标来源（1057 ③）",
}


def _hit_medical(para, cfg):
    for w in cfg["medicalWords"]:
        idx = para.find(w)
        if idx >= 0:
            return w, idx
    return None, -1


def _hit_pattern(para, patterns):
    best = None
    for pat in patterns:
        m = re.search(pat, para)
        if m and (best is None or m.start() < best.start()):
            best = m
    return best


def _has_source(para, markers):
    return any(m in para for m in markers)


def _source_ok(para, cfg):
    """真来源才豁免：解析到 file:行且点值落在该源覆盖内。"""
    if not _has_source(para, cfg["sourceMarkers"]):
        return False
    v = 来源可信度.assess(para)
    return bool(v and v["state"] == "来源可核")


def check(text, chapter=1):
    cfg = 口径.params()["forbidden"]
    rows = []
    for pno, para in enumerate(口径.split_paragraphs(text), 1):
        loc = 口径.pos(chapter, pno)
        word, idx = _hit_medical(para, cfg)
        if word:
            rows.append(口径.finding(
                loc, "L3", "医学诊断词",
                "%s「%s」含诊断词「%s」" % (loc, 口径.clip(para[max(0, idx - 6): idx + 8], 16), word),
                ADVICE["医学诊断词"], "pattern"))
            continue
        m = _hit_pattern(para, cfg["stereotypePatterns"])
        if m:
            rows.append(口径.finding(
                loc, "L3", "刻板推断",
                "%s「%s」" % (loc, 口径.clip(m.group(), 22)),
                ADVICE["刻板推断"], "pattern"))
            continue
        m = _hit_pattern(para, cfg["falsePrecisionPatterns"])
        if not m:
            continue
        if _has_source(para, cfg["sourceMarkers"]):
            verdict = 来源可信度.assess(para)
            if verdict and verdict["state"] == "来源可核":
                continue
            if verdict:
                rows.append(口径.finding(
                    loc, "L3", "无据精读",
                    "%s「%s」来源%s（%s）" % (
                        loc, 口径.clip(m.group(), 18), verdict["state"],
                        verdict["file"] or verdict["detail"][:40]),
                    ADVICE["无据精读"] + "；该源覆盖：" + verdict["covers"], "pattern"))
                continue
        rows.append(口径.finding(
            loc, "L3", "无据精读",
            "%s「%s」点值无来源" % (loc, 口径.clip(m.group(), 18)),
            ADVICE["无据精读"], "pattern"))
    return rows


def readings(text):
    cfg = 口径.params()["forbidden"]
    paras = 口径.split_paragraphs(text)
    return {
        "段数": len(paras),
        "医学词段数": len([1 for p in paras if _hit_medical(p, cfg)[0]]),
        "刻板推断段数": len([1 for p in paras if _hit_pattern(p, cfg["stereotypePatterns"])]),
        "无据精读段数": len([1 for p in paras if _hit_pattern(p, cfg["falsePrecisionPatterns"])
                        and not _source_ok(p, cfg)]),
    }


def main():
    ap = argparse.ArgumentParser(description="三类禁词检查（零外部依赖 · 只 1057 三类）")
    ap.add_argument("--file")
    ap.add_argument("--chapter", type=int, default=1)
    ap.add_argument("--json", action="store_true")
    a = ap.parse_args()
    text = 口径.read_text(a.file) if a.file else sys.stdin.read()
    rows = check(text, a.chapter)
    if a.json:
        口径.dump({"check": "禁词命中", "rows": rows, "readings": readings(text)})
    else:
        sys.stdout.write(口径.table(rows) + "\n")
    return 1 if rows else 0


if __name__ == "__main__":
    sys.exit(main())
