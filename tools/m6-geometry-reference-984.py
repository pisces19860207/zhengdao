#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""reference-only：验证用参考实现，非运行时依赖，不进交付包。

984 · GJK/EPA 内核 M6 基准的独立参考侧（Python / 解析公式直接重算）。
与主实现不同源（963 §2①）：主实现是 Kotlin GJK/EPA 迭代逼近；这里按
「球球=|Δc|−rA−rB、线段-线段=公垂线闭式、盒=clamp/AABB 间隙」逐组用
解析公式直接算出期望值，再与手算表 JSON 比对——验证的是基准表本身
没算错，不是验证主实现（主实现侧由 M6AnalyticBenchmarkTest 回放）。

用法：python3 tools/m6-geometry-reference-984.py docs/geometry/m6-analytic-benchmark-984.json
退出码：0 全部逐组一致；1 有差异（逐条打印 组号/字段/表值/参考值）。
"""
from __future__ import annotations

import json
import math
import sys
from pathlib import Path


def sub(a, b):
    return [a[0] - b[0], a[1] - b[1], a[2] - b[2]]


def dot(a, b):
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]


def cross(a, b):
    return [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]]


def norm(a):
    return math.sqrt(dot(a, a))


def closest_segment_segment(p1, q1, p2, q2):
    """闭式：两线段最近点对（Ericson《Real-Time Collision Detection》4.8 公开公式，
    解析路线，非 GJK 迭代）。返回最近距离。"""
    d1 = sub(q1, p1)
    d2 = sub(q2, p2)
    r = sub(p1, p2)
    a = dot(d1, d1)
    e = dot(d2, d2)
    f = dot(d2, r)
    if a <= 0.0 and e <= 0.0:
        return norm(r)
    if a <= 0.0:
        s = 0.0
        t = min(max(f / e, 0.0), 1.0)
    else:
        c = dot(d1, r)
        if e <= 0.0:
            t = 0.0
            s = min(max(-c / a, 0.0), 1.0)
        else:
            b = dot(d1, d2)
            denom = a * e - b * b
            s = min(max((b * f - c * e) / denom, 0.0), 1.0) if denom != 0.0 else 0.0
            t = (b * s + f) / e
            if t < 0.0:
                t = 0.0
                s = min(max(-c / a, 0.0), 1.0)
            elif t > 1.0:
                t = 1.0
                s = min(max((b - c) / a, 0.0), 1.0)
    c1 = [p1[i] + d1[i] * s for i in range(3)]
    c2 = [p2[i] + d2[i] * t for i in range(3)]
    return norm(sub(c1, c2))


def shape_gap(a, b):
    """解析最近距离（分离为正、相交为 0/负由调用方按查询处理）。"""
    if a["type"] == "sphere" and b["type"] == "sphere":
        return norm(sub(a["center"], b["center"])) - a["radius"] - b["radius"], None
    if a["type"] == "capsule" and b["type"] == "capsule":
        return closest_segment_segment(a["a"], a["b"], b["a"], b["b"]) - a["radius"] - b["radius"], None
    if {a["type"], b["type"]} == {"box", "sphere"}:
        box, sph = (a, b) if a["type"] == "box" else (b, a)
        c = sph["center"]
        cl = [min(max(c[i] - box["center"][i], -box["half"][i]), box["half"][i]) + box["center"][i]
              for i in range(3)]
        return norm(sub(c, cl)) - sph["radius"], None
    if a["type"] == "box" and b["type"] == "box":
        d = [max(0.0, abs(a["center"][i] - b["center"][i]) - a["half"][i] - b["half"][i])
             for i in range(3)]
        return norm(d), None
    if {a["type"], b["type"]} == {"ellipsoid", "sphere"}:
        ell, sph = (a, b) if a["type"] == "ellipsoid" else (b, a)
        v = sub(sph["center"], ell["center"])
        # 本基准椭球组球心在长轴上：支撑点=半轴端点，闭式直接给
        k = max(range(3), key=lambda i: ell["radii"][i])
        if all(abs(v[i]) < 1e-12 for i in range(3) if i != k):
            return abs(v[k]) - ell["radii"][k] - sph["radius"], None
        raise ValueError("参考实现只覆盖基准表内的退化构型")
    raise ValueError("基准表出现参考侧未覆盖的形状对: %s/%s" % (a["type"], b["type"]))


def solve(case):
    a, b = case["a"], case["b"]
    q = case["query"]
    if q == "construct":
        if min(a["radius"], b["radius"]) < 0:
            return {"status": "Rejected"}
        raise ValueError("construct 组必须含负半径")
    if q == "distance":
        if a["type"] == "sphere" and a["radius"] == 0:
            status = "Degenerate"
        elif b["type"] == "sphere" and b.get("radius") == 0:
            status = "Degenerate"
        else:
            status = "Success"
        gap = shape_gap(a, b)[0]
        if gap <= 1e-8:  # 655 接触带：绝对间隙 ≤1e-8 cm 一律报接触
            return {"distanceCm": 0.0, "intersecting": True, "status": status}
        return {"distanceCm": gap, "intersecting": False, "status": status}
    if q == "penetration":
        if a["type"] == "sphere" and b["type"] == "sphere":
            cen = norm(sub(a["center"], b["center"]))
            if cen == 0.0 and a["radius"] == b["radius"]:
                return {"depthCm": 0.0, "status": "Degenerate"}
            depth = a["radius"] + b["radius"] - cen
            v = sub(b["center"], a["center"])
            n = [x / cen for x in v]
            return {"depthCm": depth, "normal": n, "status": "Success"}
        if a["type"] == "sphere" and a["radius"] == 0 and b["type"] == "box":
            depth = min(b["half"][i] - abs(a["center"][i] - b["center"][i]) for i in range(3))
            return {"depthCm": depth, "status": "Degenerate"}
        raise ValueError("penetration 组超出参考覆盖")
    raise ValueError("未知 query: %s" % q)


def main() -> int:
    if len(sys.argv) < 2:
        print("用法：python3 m6-geometry-reference-984.py <benchmark.json>")
        return 2
    data = json.loads(Path(sys.argv[1]).read_text(encoding="utf-8"))
    # 表结构门（963 R2 口径的机检）：每组必须有 边界类/容差/来源，来源必须是解析式或契约
    for c in data["cases"]:
        for field in ("boundary", "tol", "source"):
            if field not in c or c[field] is None or c[field] == "":
                print("结构红 %s：缺 %s 字段" % (c["id"], field))
                return 1
        if not any(k in c["source"] for k in ("解析", "契约", "公式")):
            print("结构红 %s：来源未标解析公式/契约（V2 删来源即此红）" % c["id"])
            return 1
    bad_fields = 0
    bad_groups = set()
    for c in data["cases"]:
        got = solve(c)
        exp = c["expect"]
        tol = float(c["tol"])
        for field, want in exp.items():
            have = got.get(field)
            if field == "normal":
                ntol = float(c.get("normalTol", tol))
                ok = have is not None and max(abs(have[i] - want[i]) for i in range(3)) <= ntol
            elif isinstance(want, bool) or isinstance(want, str):
                ok = have == want
            else:
                ok = have is not None and abs(have - float(want)) <= max(tol, 1e-12)
            if not ok:
                bad_fields += 1
                bad_groups.add(c["id"])
                print("差异 %s.%s: 表值=%s 参考值=%s (tol=%g)" % (c["id"], field, want, have, tol))
        print("组 %s [%s] 参考重算=%s" % (c["id"], c["boundary"], got))
    n = len(data["cases"])
    print("m6-geometry-reference-984：%d/%d 组一致；差异组 %d 个、差异字段 %d 条" % (
        n - len(bad_groups), n, len(bad_groups), bad_fields))
    return 1 if bad_fields else 0


if __name__ == "__main__":
    sys.exit(main())
