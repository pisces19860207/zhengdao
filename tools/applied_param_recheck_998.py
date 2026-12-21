#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""reference-only：998 · 989 参数复查（墙厚 T / 转向半径 turnRadius）的独立参考实现。

验证用参考实现，非运行时依赖，不进交付包（963 §7 R6）。
独立来源（963 §2① / R1）：不同语言（Kotlin ↔ Python）＋不同算法路线——
主实现用「平面投影 / 墙厚偏移」闭式代数式；本文件按「可行倾角区间」独立推导：
  θ_lo   = arccos(clear / L)              （门外浅净空逼出的最小倾角）
  θ_plane= π/2（L ≤ d_plane）否则 asin(d_plane / L)   （平面投影放得下的最大倾角）
  θ_wall = π/2（T = 0）否则 atan(span / T)            （进出口错位 T·tanθ 放得下的最大倾角）
  可行 ⇔ θ_lo ≤ min(θ_plane, θ_wall)
期望值来自解析几何手算（黄金数据见 docs/geometry/applied-param-recheck-baseline-998.json），
不从 Kotlin 主实现输出抄写。

用法：
    python3 tools/applied_param_recheck_998.py <baseline.json>
退出码：0 全部逐位一致；1 有差异；2 用法/基建错误。
"""
from __future__ import annotations

import json
import math
import sys
from pathlib import Path
from typing import Dict, Optional, Tuple

# 与主实现同口径的输入有效性（G5：缺参/非法不判）
def _valid_len(v) -> bool:
    return isinstance(v, (int, float)) and math.isfinite(v) and v > 0


def _valid_t(v) -> bool:
    return isinstance(v, (int, float)) and math.isfinite(v) and v >= 0


def _valid_d(v) -> bool:
    return isinstance(v, (int, float)) and math.isfinite(v) and v >= 0


def _valid_space(v) -> bool:
    return isinstance(v, (int, float)) and not math.isnan(v) and v >= 0


def judge(gate: Dict, pole: Dict, space: Dict) -> Tuple[str, str]:
    """按判据独立计算三态与代码。返回 (verdict, code)。"""
    h, w, t = gate.get("h"), gate.get("w"), gate.get("t")
    l, d, rigid = pole.get("l"), pole.get("d"), pole.get("rigid")
    clear, turn = space.get("outsideClearance"), space.get("turnRadius")

    # G5：先缺参，再非法，再判定
    if any(v is None for v in (h, w, t, l, d, rigid, clear, turn)):
        return "INSUFFICIENT", "ABSENT_PARAMETERS"
    if not (_valid_len(h) and _valid_len(w) and _valid_len(l)):
        return "INSUFFICIENT", "ABSENT_PARAMETERS"
    if not _valid_t(t):
        return "INSUFFICIENT", "ABSENT_PARAMETERS"
    if not _valid_d(d):
        return "INSUFFICIENT", "ABSENT_GEOMETRY"
    if not (_valid_space(clear) and _valid_space(turn)):
        return "INSUFFICIENT", "ABSENT_SPACE"
    if not rigid:
        return "INSUFFICIENT", "ABSENT_NON_RIGID"

    short = min(h, w)
    if d > short:                       # F2 截面包含
        return "CANNOT_PASS", "SECTION_TOO_THICK"

    if clear >= l:                      # F1+F3 轴向直推；F7 转向可行性闸
        if turn < l / 2.0:
            return "CANNOT_PASS", "TURN_RADIUS_TOO_SMALL"
        return "CAN_PASS", "AXIAL_CLEAR"

    # 净空 < L：斜放分支。可用矩形（粗杆减 D）与可行倾角区间
    side_h = h - d
    side_w = w - d
    diag = math.hypot(h, w) if d == 0 else math.hypot(side_h, side_w)
    span = max(side_h, side_w)

    theta_lo = math.pi / 2 if clear == 0 else math.acos(clear / l)
    theta_plane = math.pi / 2 if l <= diag else math.asin(diag / l)
    theta_wall = math.pi / 2 if t == 0 else math.atan(span / t)

    if theta_lo <= theta_plane and theta_lo <= theta_wall:
        return "CAN_PASS", "IN_PLANE_DIAGONAL"
    if theta_lo <= theta_plane:
        return "CANNOT_PASS", "WALL_BLOCKED_DIAGONAL"
    return "CANNOT_PASS", "NO_ROOM_AND_TOO_LONG"


def check_baseline(path: Path) -> Tuple[int, int, list]:
    data = json.loads(path.read_text(encoding="utf-8"))
    cases = data["cases"]
    bad = []
    for c in cases:
        got = judge(c["gate"], c["pole"], c["space"])
        exp = (c["expect"]["verdict"], c["expect"]["code"])
        if got != exp:
            bad.append((c["id"], exp, got))
    return len(cases) - len(bad), len(cases), bad


def main() -> int:
    if len(sys.argv) < 2:
        print("用法：python3 tools/applied_param_recheck_998.py <baseline.json>")
        return 2
    path = Path(sys.argv[1])
    if not path.is_file():
        print("基建缺失：找不到基准文件 %s" % path)
        return 2
    ok, total, bad = check_baseline(path)
    for cid, exp, got in bad:
        print("差异 %s: 基准期望=%s 参考实现=%s" % (cid, exp, got))
    print("applied-param-recheck-998：%d/%d 逐位一致；差异 %d" % (ok, total, len(bad)))
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
