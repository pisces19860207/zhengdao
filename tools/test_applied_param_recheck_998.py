#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""reference-only：998 独立参考实现的自带测试（963 R5，独立 runner，不接 Gradle 水位）。

运行：python3 -m unittest discover -s tools -p "test_applied_param_recheck_998.py"
"""
from __future__ import annotations

import json
import math
import sys
import unittest
from pathlib import Path

TOOLS = Path(__file__).resolve().parent
ROOT = TOOLS.parent
sys.path.insert(0, str(TOOLS))
import applied_param_recheck_998 as ref  # noqa: E402

GOLDEN = ROOT / "docs" / "geometry" / "applied-param-recheck-baseline-998.json"
REF_SCRIPT = TOOLS / "applied_param_recheck_998.py"


def case(h, w, t, l, d, clear, turn, rigid=True):
    return ({"h": h, "w": w, "t": t},
            {"l": l, "d": d, "rigid": rigid},
            {"outsideClearance": clear, "turnRadius": turn})


def independent_route(src: str) -> bool:
    """参考实现的独立算法指纹：可行倾角区间（acos/atan）且不含 Kotlin 的投影代数式。"""
    return ("math.acos(clear / l)" in src and "math.atan(span / t)" in src
            and "l * l - clear * clear" not in src)


class ReferenceSelfTest(unittest.TestCase):

    def test_marker_reference_only(self):
        head = (TOOLS / "applied_param_recheck_998.py").read_text(encoding="utf-8")[:200]
        self.assertIn("reference-only", head)

    def test_golden_30_cases_bitwise(self):
        data = json.loads(GOLDEN.read_text(encoding="utf-8"))
        self.assertGreaterEqual(len(data["cases"]), 20)
        for c in data["cases"]:
            self.assertEqual(
                ref.judge(c["gate"], c["pole"], c["space"]),
                (c["expect"]["verdict"], c["expect"]["code"]),
                c["id"],
            )

    def test_f1_wall_reason_not_in_reference_but_verdict(self):
        g, p, s = case(2.0, 0.8, 2.0, 2.6, 0.0, 1.0, 10.0)
        self.assertEqual(ref.judge(g, p, s), ("CANNOT_PASS", "NO_ROOM_AND_TOO_LONG"))

    def test_f2_tiny_turn(self):
        g, p, s = case(2.0, 0.8, 0.5, 2.0, 0.0, 3.0, 0.3)
        self.assertEqual(ref.judge(g, p, s), ("CANNOT_PASS", "TURN_RADIUS_TOO_SMALL"))

    def test_f3_t_threshold_two_sides(self):
        # 独立手算阈值：T·sqrt(L²−clear²)/clear ≤ max(H,W) ⇒ T ≤ 2.0/(sqrt(4.29)=2.07123)=0.9656
        threshold = 2.0 / math.sqrt(2.3 * 2.3 - 1.0)
        self.assertTrue(0.96 < threshold < 0.97)
        g, p, s = case(2.0, 0.8, 0.96, 2.3, 0.0, 1.0, 10.0)
        self.assertEqual(ref.judge(g, p, s), ("CAN_PASS", "IN_PLANE_DIAGONAL"))
        g, p, s = case(2.0, 0.8, 0.97, 2.3, 0.0, 1.0, 10.0)
        self.assertEqual(ref.judge(g, p, s), ("CANNOT_PASS", "WALL_BLOCKED_DIAGONAL"))

    def test_thin_wall_and_zero_clearance_limits(self):
        g, p, s = case(3.0, 4.0, 0.0, 5.0, 0.0, 0.0, 0.0)   # T=0, clear=0：薄门极限仍可斜放
        self.assertEqual(ref.judge(g, p, s), ("CAN_PASS", "IN_PLANE_DIAGONAL"))
        g, p, s = case(3.0, 4.0, 1e-9, 5.0, 0.0, 0.0, 0.0)  # 任意正墙厚：θ_min=90°，偏移∞
        self.assertEqual(ref.judge(g, p, s), ("CANNOT_PASS", "WALL_BLOCKED_DIAGONAL"))

    def test_turn_two_sides(self):
        g, p, s = case(4.0, 3.0, 24.0, 10.0, 0.0, 12.0, 5.0)
        self.assertEqual(ref.judge(g, p, s), ("CAN_PASS", "AXIAL_CLEAR"))
        g, p, s = case(4.0, 3.0, 24.0, 10.0, 0.0, 12.0, 4.999)
        self.assertEqual(ref.judge(g, p, s), ("CANNOT_PASS", "TURN_RADIUS_TOO_SMALL"))

    def test_validation_missing_and_negative(self):
        g, p, s = case(4.0, 3.0, 24.0, 10.0, 0.0, 12.0, None)
        self.assertEqual(ref.judge(g, p, s), ("INSUFFICIENT", "ABSENT_PARAMETERS"))
        g, p, s = case(4.0, -3.0, 24.0, 10.0, 0.0, 12.0, 10.0)
        self.assertEqual(ref.judge(g, p, s), ("INSUFFICIENT", "ABSENT_PARAMETERS"))
        g, p, s = case(4.0, 3.0, 24.0, 10.0, 0.0, 12.0, 10.0, rigid=False)
        self.assertEqual(ref.judge(g, p, s), ("INSUFFICIENT", "ABSENT_NON_RIGID"))

    def test_independent_algorithm_route_not_kotlin_copy(self):
        """963 R1：参考实现必须与 Kotlin 主实现不同算法路线（区间法 ≠ 投影代数）；抄 Kotlin 即红。"""
        src = REF_SCRIPT.read_text(encoding="utf-8")
        self.assertTrue(independent_route(src), "参考实现必须走 acos/atan 可行倾角区间路线")
        kotlin_copy = "proj = sqrt(l * l - clear * clear); offset = t * proj / clear <= span"
        self.assertFalse(independent_route(kotlin_copy), "抄 Kotlin 投影代数式必须被判同源")

    def test_old_thin_wall_oracle_would_fail_three_errata_cases(self):
        # 阴性自检：把 989 旧口径（忽略 T/turn）拿来跑黄金数据，必须被 3 条改后用例咬住
        def old_oracle(g, p, s):
            h, w, l, d = g["h"], g["w"], p["l"], p["d"]
            short = min(h, w)
            if d > short:
                return "CANNOT_PASS", "SECTION_TOO_THICK"
            if s["outsideClearance"] >= l:
                return "CAN_PASS", "AXIAL_CLEAR"
            diag = math.hypot(h, w) if d == 0 else math.hypot(h - d, w - d)
            if l <= diag:
                return "CAN_PASS", "IN_PLANE_DIAGONAL"
            return "CANNOT_PASS", "NO_ROOM_AND_TOO_LONG"
        data = json.loads(GOLDEN.read_text(encoding="utf-8"))
        diffs = [c["id"] for c in data["cases"]
                 if old_oracle(c["gate"], c["pole"], c["space"]) != (c["expect"]["verdict"], c["expect"]["code"])]
        for cid in ("P04", "P05", "P07", "P08", "P09", "P11", "P15", "P20", "P30"):
            self.assertIn(cid, diffs, "旧口径必须被这条咬住")
        # 旧口径在 989 基准的改后三条（B07/B09/B15）也会失守
        old_989 = json.loads((ROOT / "docs" / "geometry" / "applied-gate-baseline-989.json").read_text(encoding="utf-8"))
        miss = [c["id"] for c in old_989["cases"]
                if "expect_989_legacy" in c and old_oracle(c["gate"], c["pole"], c["space"]) != (c["expect"]["verdict"], c["expect"]["code"])]
        self.assertEqual(miss, ["B07", "B09", "B15"])


if __name__ == "__main__":
    unittest.main()
