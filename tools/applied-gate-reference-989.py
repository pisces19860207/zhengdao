#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""reference-only —— 989 几何应用题判定器的独立参考实现（Python / 解析几何手算）。

用途：给 M5 基准做独立对拍——期望值不取自 Kotlin 主实现，而按闭式解公式在另一种语言里
独立重算，逐位比对（963 §2② 期望值来源独立）。不进交付包、不进 APK、不接 Gradle 水位。

用法：
    python3 tools/applied-gate-reference-989.py docs/geometry/applied-gate-baseline-989.json
退出码：0 全部逐位一致；1 有差异（逐条打印 组号/字段/主期望/参考值）。
"""
from __future__ import annotations

import json
import math
import sys
from pathlib import Path
from typing import Tuple


def solve(gate: dict, pole: dict, space: dict) -> Tuple[str, str]:
    """闭式解。与 Kotlin 主实现不同源：这里按 F1–F5 直接手算，不 import 任何主实现。"""
    h, w, t = gate.get("h"), gate.get("w"), gate.get("t")
    l, d, rigid = pole.get("l"), pole.get("d"), pole.get("rigid")
    clear, turn = space.get("outsideClearance"), space.get("turnRadius")

    if any(v is None for v in (h, w, t, l, d, rigid, clear, turn)):
        return "INSUFFICIENT", "ABSENT_PARAMETERS"
    if any(v is None or not math.isfinite(v) or v <= 0 for v in (h, w, t, l)):
        return "INSUFFICIENT", "ABSENT_PARAMETERS"
    if d is None or not math.isfinite(d) or d < 0:
        return "INSUFFICIENT", "ABSENT_PARAMETERS"
    if not rigid:
        return "INSUFFICIENT", "ABSENT_NON_RIGID"

    short = min(h, w)
    if d > short:                      # F2
        return "CANNOT_PASS", "SECTION_TOO_THICK"
    if clear >= l:                     # F1 + F3
        return "CAN_PASS", "AXIAL_CLEAR"
    diag = math.hypot(h, w) if d == 0 else math.hypot(h - d, w - d)  # F4 / F5
    if l <= diag:
        return "CAN_PASS", "IN_PLANE_DIAGONAL"
    return "CANNOT_PASS", "NO_ROOM_AND_TOO_LONG"


def main() -> int:
    if len(sys.argv) < 2:
        print("用法：python3 applied-gate-reference-989.py <baseline.json>")
        return 2
    data = json.loads(Path(sys.argv[1]).read_text(encoding="utf-8"))
    bad = []
    for c in data["cases"]:
        got = solve(c["gate"], c["pole"], c["space"])
        exp = (c["expect"]["verdict"], c["expect"]["code"])
        if got != exp:
            bad.append((c["id"], exp, got))
            print("差异 %s: 基准期望=%s 参考实现=%s" % (c["id"], exp, got))
    print("applied-gate-reference-989：%d/%d 逐位一致；差异 %d" % (
        len(data["cases"]) - len(bad), len(data["cases"]), len(bad)))
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
