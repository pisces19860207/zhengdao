#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""文风卡 · MD 原卡五要素解析与真源加载（1127 · 1087 §三.3）

权威形态是 MD（人写的、可读可改），JSON 只是投影：
  · `parse_md(text)`    按 1087 §三.3 解析五要素：来源章号／提取时间／特征值／用户覆盖项／版本；
                        任一缺项或格式错误 ⇒ CardError，**带行号与字段名**。
  · `load_card(md, proj)` 读 MD 为真源；同目录 JSON 仅用于比对，不一致只给「投影已过期」提示，
                        绝不回退到 JSON。失败即抛错，不静默降级。
  · `read_projection(p)` 只读投影（供比对与显式调用，不参与真源判定）。

覆盖项优先级沿用 1087 §四.3：用户覆盖项 > 提取值 > 默认档位。本件只负责把 MD
里的覆盖项**原样交给** `对齐.align`（1101 既有判定逻辑一件未改），不在本件内判好坏。

用法：
  python 文风卡.py --file 卡.md [--raw] [--json]
"""
import argparse
import json
import os
import re
import sys

REQUIRED_FIELDS = ("版本", "提取时间", "来源")
FACETS = ("短句占比%", "中句占比%", "长句占比%", "中位句长")

# 区间带 → 句长四facet。别名只识别，不新写口径（1087 §三.2／1101 F1）。
_BAND_PATTERNS = (
    ("短句占比%", re.compile(r"短(?:句)?(?:占比)?\s*(\d+(?:\.\d+)?)\s*[-–—~～至]\s*(\d+(?:\.\d+)?)\s*%?")),
    ("中句占比%", re.compile(r"中(?:句)?(?:占比)?\s*(\d+(?:\.\d+)?)\s*[-–—~～至]\s*(\d+(?:\.\d+)?)\s*%?")),
    ("长句占比%", re.compile(r"长(?:句)?(?:占比)?\s*(\d+(?:\.\d+)?)\s*[-–—~～至]\s*(\d+(?:\.\d+)?)\s*%?")),
    ("中位句长", re.compile(r"中位(?:句长)?\s*(\d+(?:\.\d+)?)\s*[-–—~～至]\s*(\d+(?:\.\d+)?)\s*字?")),
)
_GENERIC_RANGE = re.compile(r"(\d+(?:\.\d+)?)\s*[-–—~～至]\s*(\d+(?:\.\d+)?)")
_OVERRIDE = re.compile(
    r"^(短句占比%|中句占比%|长句占比%|中位句长|短句|中句|长句|中位)\s*"
    r"(≥|<=|>=|≤|>|<|=)?\s*(\d+(?:\.\d+)?)\s*(%|字)?\s*$"
)
_OVERRIDE_RANGE = re.compile(
    r"^(短句占比%|中句占比%|长句占比%|中位句长|短句|中句|长句|中位)\s*"
    r"(\d+(?:\.\d+)?)\s*[-–—~～至]\s*(\d+(?:\.\d+)?)\s*(%|字)?\s*$"
)
_ALIAS = {"短句": "短句占比%", "中句": "中句占比%", "长句": "长句占比%", "中位": "中位句长"}
_OP = {"≥": ">=", ">=": ">=", "≤": "<=", "<=": "<=", ">": ">", "<": "<", "=": "=", None: ">="}


class CardError(Exception):
    """解析失败：必须同时给出行号与字段名，供调用方原样上报。"""

    def __init__(self, line, field, detail):
        self.line = int(line)
        self.field = field
        self.detail = detail
        Exception.__init__(self, self.render())

    def render(self):
        return "第%d行 字段「%s」：%s" % (self.line, self.field, self.detail)

    def __str__(self):
        return self.render()


def _read(path):
    with open(path, encoding="utf-8") as fh:
        return fh.read().replace("\r\n", "\n")


def _num(s):
    x = float(s)
    return int(x) if x.is_integer() else x


def _cells(line):
    s = line.strip()
    return [c.strip() for c in s.strip("|").split("|")] if s.startswith("|") else None


def _col(cells, key, line_no):
    for i, cell in enumerate(cells):
        if key in cell:
            return i
    raise CardError(line_no, "表头:" + key, "表头缺该列：%s" % "／".join(cells))


def _is_separator(cells):
    return bool(cells) and all(re.fullmatch(r":?-{3,}:?", c.replace(" ", "")) for c in cells)


def _table(lines, head_idx, section, allow_empty=False):
    """取小节内第一张 Markdown 表：(表头行号, 表头, [(数据行号, cells)])。"""
    i = head_idx + 1
    while i < len(lines) and not lines[i].strip():
        i += 1
    if i >= len(lines) or _cells(lines[i]) is None:
        raise CardError(i + 1, section + "表格", "小节后缺表格表头")
    head_line, head = i + 1, _cells(lines[i])
    i += 1
    if i >= len(lines) or not _is_separator(_cells(lines[i])):
        raise CardError(i + 1, section + "表格分隔行", "表头下一行不是 |---| 分隔行")
    i += 1
    rows = []
    while i < len(lines):
        stripped = lines[i].strip()
        if stripped.startswith("## "):
            break
        cells = _cells(lines[i])
        if cells is None:
            if not stripped:
                break
            raise CardError(i + 1, section + "表格数据行", "表格内出现非 | 开头行：%s" % stripped[:24])
        if not _is_separator(cells):
            rows.append((i + 1, cells))
        i += 1
    if not rows and not allow_empty:
        raise CardError(head_line, section + "表格数据行", "表下无数据行")
    return head_line, head, rows


def _front_matter(lines):
    if not lines or lines[0].strip() != "---":
        raise CardError(1, "front matter", "首行不是 ---")
    end = None
    for i in range(1, len(lines)):
        if lines[i].strip() == "---":
            end = i
            break
    if end is None:
        raise CardError(len(lines), "front matter 结束标记 ---", "缺结束标记")
    values, linenos = {}, {}
    for name in REQUIRED_FIELDS:
        hit = None
        for i in range(1, end):
            m = re.match(r"^%s\s*[:：]\s*(.+?)\s*$" % name, lines[i])
            if m:
                hit = (i + 1, m.group(1))
                break
        if hit is None:
            raise CardError(end + 1, name, "front matter 内缺该字段")
        linenos[name], values[name] = hit
    if not re.fullmatch(r"v\d+(?:\.\d+)*", values["版本"]):
        raise CardError(linenos["版本"], "版本", "格式应为 vN，实为 %r" % values["版本"])
    if not re.fullmatch(r"\d{4}-\d{2}-\d{2}(?:[ T]\d{2}:\d{2})?", values["提取时间"]):
        raise CardError(linenos["提取时间"], "提取时间", "格式应为 YYYY-MM-DD HH:MM，实为 %r" % values["提取时间"])
    chapters = [c for c in re.split(r"[,，、\s]+", values["来源"]) if c]
    for c in chapters:
        if not re.fullmatch(r"\d{2}", c):
            raise CardError(linenos["来源"], "来源", "章号应为两位数 NN，实为 %r" % c)
    return values, linenos, chapters


def _band(cell, line_no):
    """解析区间带单元格；返回 facet→[lo,hi]，无法解析即报行号与字段名。"""
    out = {}
    for facet, pat in _BAND_PATTERNS:
        for m in pat.finditer(cell):
            out[facet] = [_num(m.group(1)), _num(m.group(2))]
    if out:
        return out
    m = _GENERIC_RANGE.search(cell)
    if m:
        return {"_通用": [_num(m.group(1)), _num(m.group(2))]}
    raise CardError(line_no, "区间带", "无法解析：%r" % cell)


def _value(cell):
    """提取值只登记事实，不判好坏；解析不出 facet 就保留原文。"""
    out = {}
    for facet, pat in (("短句占比%", r"短\s*(\d+(?:\.\d+)?)\s*%"),
                       ("中句占比%", r"中\s*(\d+(?:\.\d+)?)\s*%"),
                       ("长句占比%", r"长\s*(\d+(?:\.\d+)?)\s*%"),
                       ("中位句长", r"中位\s*(\d+(?:\.\d+)?)\s*字")):
        m = re.search(pat, cell)
        if m:
            out[facet] = _num(m.group(1))
    return out


def _override(cell, line_no):
    """覆盖单元格 → 对齐线可直接吃的表达式（>=30 / <=45 / 30-45）。"""
    expr = cell.replace("＞", ">").replace("＜", "<").replace("＝", "=")
    m = _OVERRIDE.match(expr)
    if m:
        facet = _ALIAS.get(m.group(1), m.group(1))
        op, val = _OP[m.group(2)], _num(m.group(3))
        if op is None or op == "=":
            return facet, "%s-%s" % (val, val)
        return facet, "%s%s" % (op, val)
    m = _OVERRIDE_RANGE.match(expr)
    if m:
        facet = _ALIAS.get(m.group(1), m.group(1))
        return facet, "%s-%s" % (_num(m.group(2)), _num(m.group(3)))
    raise CardError(line_no, "覆盖值", "无法解析：%r" % cell)


def parse_md(text):
    """按 1087 §三.3 解析 MD 原卡；缺任一要素即抛 CardError（带行号）。"""
    lines = text.replace("\r\n", "\n").split("\n")
    values, linenos, chapters = _front_matter(lines)

    heads = {}
    for i, line in enumerate(lines):
        m = re.match(r"^##\s+(特征值|用户覆盖项)", line.strip())
        if m and m.group(1) not in heads:
            heads[m.group(1)] = i
    for name in ("特征值", "用户覆盖项"):
        if name not in heads:
            raise CardError(max(1, len(lines)), name + "小节", "缺 ## %s 小节" % name)

    head_line, head, rows = _table(lines, heads["特征值"], "特征值")
    i_feat, i_raw, i_band, i_ev = (_col(head, k, head_line)
                                  for k in ("特征", "提取值", "区间带", "evidence"))
    features, bands = [], {}
    for line_no, cells in rows:
        if max(i_feat, i_raw, i_band, i_ev) >= len(cells):
            raise CardError(line_no, "特征值表格", "列数不足：%s" % cells)
        parsed = _band(cells[i_band], line_no)
        if "_通用" in parsed:
            parsed = {cells[i_feat]: parsed["_通用"]}
        bands.update(parsed)
        features.append({"特征": cells[i_feat], "提取值": cells[i_raw],
                         "提取读数": _value(cells[i_raw]), "区间带": cells[i_band],
                         "evidence": cells[i_ev], "行号": line_no})

    head_line, head, rows = _table(lines, heads["用户覆盖项"], "用户覆盖项", allow_empty=True)
    i_feat, i_over = _col(head, "特征", head_line), _col(head, "覆盖值", head_line)
    i_note = _col(head, "说明", head_line) if any("说明" in c for c in head) else None
    overrides, notes = [], {}
    for line_no, cells in rows:
        if max(i_feat, i_over) >= len(cells):
            raise CardError(line_no, "用户覆盖项表格", "列数不足：%s" % cells)
        facet, expr = _override(cells[i_over], line_no)
        overrides.append({"特征": cells[i_feat], "覆盖值": cells[i_over],
                          "落点": facet, "表达式": expr, "行号": line_no})
        notes[facet] = cells[i_note] if i_note is not None and i_note < len(cells) else ""

    return {
        "版本": values["版本"], "提取时间": values["提取时间"], "来源": chapters,
        "特征值": features, "用户覆盖项": overrides,
        "带": bands, "覆盖项": {n["落点"]: n["表达式"] for n in overrides},
        "覆盖说明": notes,
        "行号": {"版本": linenos["版本"], "提取时间": linenos["提取时间"], "来源": linenos["来源"],
                 "特征值": features[0]["行号"],
                 "用户覆盖项": overrides[0]["行号"] if overrides else head_line},
        "提示": [],
    }


def read_projection(path):
    """只读投影文件；不存在或损坏 ⇒ None（绝不参与真源判定）。"""
    if not path or not os.path.isfile(path):
        return None
    try:
        with open(path, encoding="utf-8") as fh:
            data = json.load(fh)
    except Exception:
        return None
    return data if isinstance(data, dict) else None


def _norm_band(v):
    if isinstance(v, (list, tuple)) and len(v) == 2:
        try:
            return (float(v[0]), float(v[1]))
        except (TypeError, ValueError):
            pass
    return None


def compare(card, proj):
    """比对真源与投影，只回字段名，不回值（提示里不评好坏）。"""
    diffs = []
    for key in ("版本", "提取时间", "来源", "带", "覆盖项"):
        if key not in proj:
            continue
        a, b = card.get(key), proj.get(key)
        if key == "带":
            ka = sorted((k, _norm_band(v)) for k, v in (a or {}).items() if _norm_band(v))
            kb = sorted((k, _norm_band(v)) for k, v in (b or {}).items() if _norm_band(v))
            if ka != kb:
                diffs.append(key)
        elif key == "来源":
            if list(a or []) != list(b or []):
                diffs.append(key)
        elif key == "覆盖项":
            na = {k: str(v) for k, v in (a or {}).items()}
            nb = {k: str(v) for k, v in (b or {}).items()}
            if na != nb:
                diffs.append(key)
        elif str(a) != str(b):
            diffs.append(key)
    return diffs


def load_card(md, projection_path=None):
    """MD 为真源；JSON 投影只给「投影已过期」提示。缺 MD 或解析失败即抛错，不回退。"""
    proj_path = projection_path or (md[:-3] + ".json" if md.endswith(".md") else None)
    proj = read_projection(proj_path)
    if not os.path.isfile(md):
        raise CardError(1, "MD原卡", "文件不存在：%s（不许回退到投影）" % md)
    text = _read(md)
    card = parse_md(text)
    card.setdefault("提示", [])
    if proj is not None:
        diff = compare(card, proj)
        if diff:
            card["提示"].append("投影已过期：JSON 投影与 MD 原卡不一致（%s），以 MD 为准" % "、".join(diff))
    elif proj_path and os.path.isfile(proj_path):
        card["提示"].append("投影不可读：以 MD 为准（%s）" % proj_path)
    # 真源出口：MD 覆盖投影，任何冲突只进提示不改卡
    return card


def main():
    ap = argparse.ArgumentParser(description="文风卡 MD 原卡解析（零外部依赖 · 只读）")
    ap.add_argument("--file", required=True)
    ap.add_argument("--raw", action="store_true", help="只解析 MD，不读投影")
    ap.add_argument("--json", action="store_true")
    a = ap.parse_args()
    try:
        card = parse_md(_read(a.file)) if a.raw else load_card(a.file)
    except CardError as exc:
        sys.stderr.write(str(exc) + "\n")
        return 2
    if a.json:
        sys.stdout.write(json.dumps(card, ensure_ascii=False, indent=2) + "\n")
    else:
        for key in ("版本", "提取时间", "来源"):
            sys.stdout.write("%s\t%s\n" % (key, card[key]))
        for row in card["特征值"] + card["用户覆盖项"]:
            sys.stdout.write("第%d行\t%s\t%s\n" % (row["行号"], row["特征"],
                                                  row.get("区间带") or row.get("覆盖值")))
        for hint in card["提示"]:
            sys.stdout.write(hint + "\n")
    return 0


if __name__ == "__main__":
    sys.exit(main())
