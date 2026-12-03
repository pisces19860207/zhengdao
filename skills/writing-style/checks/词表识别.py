#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""词表识别 · 别名只识别、不输出新档（1101 · 1057 §一）

口径来源：1057 `docs/词表-档位与禁用.md` §〇.2「别名只用于识别，不用于输出；别名不得引入新语义」。
本件读 data/词表.md（从 1057 §一 转录的轴表），把稿里出现的**别名**归并到**正名**；
输出只给正名（别名永不出现在输出层）。

自检（加载即验，坏了直接抛错，不静默放行）：
  · 同一维度里，一个词不能既是正名又是别名（那就是偷偷立了新档）
  · 每个维度正名唯一：别名不得指向两个不同正名

用法：python 词表识别.py --file 稿.md [--json]
"""
import argparse
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import 口径  # noqa: E402

TABLE = os.path.join(口径.DATA, "词表.md")


def load_axes(path=TABLE):
    """解析 `| 维度 | 正名 | 别名 | 来源 |` 表，返回 {维度: {别名: 正名}} 与 {维度: set(正名)}。"""
    alias_map, names = {}, {}
    with open(path, encoding="utf-8") as fh:
        for line in fh:
            if not line.startswith("|"):
                continue
            cells = [c.strip() for c in line.strip().strip("|").split("|")]
            if len(cells) < 3 or cells[0] in ("维度", "---", ":---") or set(cells[1]) <= set("-: "):
                continue
            dim, canon, alias = cells[0], cells[1], cells[2]
            names.setdefault(dim, set()).add(canon)
            for a in [x.strip() for x in alias.replace("，", "、").split("、") if x.strip()]:
                if a in names[dim]:
                    raise ValueError("%s：别名「%s」与正名重名 ⇒ 等于偷立新档（1057 §〇.2）" % (dim, a))
                old = alias_map.setdefault(dim, {}).get(a)
                if old and old != canon:
                    raise ValueError("%s：别名「%s」同时指向「%s」与「%s」" % (dim, a, old, canon))
                alias_map[dim][a] = canon
    if not alias_map:
        raise ValueError("data/词表.md 没解析出任何轴表")
    return alias_map, names


def resolve(text):
    """返回 [(维度, 别名, 正名)]（按稿中出现顺序，同轴同正名只记一次）。"""
    alias_map, _ = load_axes()
    hits, seen = [], set()
    for dim, table in alias_map.items():
        for alias in sorted(table, key=len, reverse=True):
            idx = text.find(alias)
            if idx < 0:
                continue
            canon = table[alias]
            if (dim, canon) in seen:
                continue
            seen.add((dim, canon))
            hits.append((idx, dim, alias, canon))
    return [(dim, alias, canon) for _, dim, alias, canon in sorted(hits)]


def check(text):
    """识别不给 finding（识别本身不是错）；只有"别名被当新档输出"才是错，那在 load_axes 已拦。"""
    return []


def readings(text):
    hits = resolve(text)
    return {
        "命中别名数": len(hits),
        "归并到正名": sorted({"%s=%s" % (dim, canon) for dim, _, canon in hits}),
    }


def main():
    ap = argparse.ArgumentParser(description="档位别名识别（零外部依赖）")
    ap.add_argument("--file")
    ap.add_argument("--json", action="store_true")
    a = ap.parse_args()
    text = 口径.read_text(a.file) if a.file else sys.stdin.read()
    res = readings(text)
    if a.json:
        口径.dump({"check": "词表识别", "rows": check(text), "readings": res})
    else:
        sys.stdout.write("GREEN(同档识别)\n" if res["命中别名数"] else "GREEN\n")
        for x in res["归并到正名"]:
            sys.stdout.write(x + "\n")
    return 0


if __name__ == "__main__":
    sys.exit(main())
