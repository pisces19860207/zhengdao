#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""check-applied-geometry-989.py —— 989 几何应用题判定器门禁（只读、源码断言、无生产改动）。

## 判据（G1–G6）

- G1 三态齐：CAN_PASS / CANNOT_PASS / INSUFFICIENT 三个常量各恰好一处；
- G2 结论必带前提清单：前提标记只在唯一出口声明一次，出口过闸；
- G3 闭式解：五条公式出处齐全，源码零采样/随机 token（不许"跑很多次都行"）；
- G4 边界 ≥4 类且含 L=H / L=W / D≈W / 极大 T（从基准 JSON 表驱动复现，不写死计数）；
- G5 缺参不判：源码有"先收集、先返回"路径；基准里缺参用例期望 INSUFFICIENT；
- G6 基准格式可被 984 直接读：JSON 合法、字段齐、≥10 组、每组标边界类与期望来源。

扫描前剥注释（Kotlin 可嵌套块注释），保留字符串字面量：KDoc 里解释"不许用蒙特卡洛"不算命中。

## 用法

    python3 tools/check-applied-geometry-989.py            # 判红（真仓只读扫描）
    python3 tools/check-applied-geometry-989.py --selftest # F1–F5 夹具 + V1–V3 变异，全在临时目录

退出码：0 全绿；1 有红；2 基建缺失（源文件/基准不在，删文件不许变绿）。
"""
from __future__ import annotations

import argparse
import json
import re
import sys
import tempfile
from pathlib import Path
from typing import Dict, List, Sequence

try:
    sys.stdout.reconfigure(errors="replace")
except Exception:  # noqa: BLE001
    pass

ROOT = Path(__file__).resolve().parent.parent
PKG_REL = "app/src/main/java/com/example/zhengdao/baopu/geometry/applied"
BASELINE_REL = "docs/geometry/applied-gate-baseline-989.json"
SRC_FILES = ("AppliedParams.kt", "AppliedJudge.kt", "AppliedGuard.kt", "AppliedSheet.kt")

E_OK, E_RED, E_INFRA = 0, 1, 2

SIM_TOKENS = (
    "Random", "random", "nextDouble", "nextFloat", "Math.random",
    "Monte" + "Carlo", "monte" + "carlo", "sample", "shuffle",
)
SCOPE_TOKENS = ("Flexible", "Fluid", "elastic", "bendable", "deformable")
VERDICTS = {"CAN_PASS", "CANNOT_PASS", "INSUFFICIENT"}
BOUNDARY_MUST = ("L=H", "L=W", "D≈W", "极大 T")


def strip_comments(src: str) -> str:
    """剥 // 与 /* */（含嵌套），保留字符串字面量与换行。"""
    out: List[str] = []
    i, n = 0, len(src)
    depth = 0
    in_str = False
    while i < n:
        ch = src[i]
        nxt = src[i + 1] if i + 1 < n else ""
        if in_str:
            out.append(ch)
            if ch == "\\" and i + 1 < n:
                out.append(nxt); i += 2; continue
            if ch == '"':
                in_str = False
            i += 1; continue
        if depth:
            if ch == "/" and nxt == "*":
                depth += 1; i += 2; continue
            if ch == "*" and nxt == "/":
                depth -= 1; i += 2; continue
            out.append("\n" if ch == "\n" else " ")
            i += 1; continue
        if ch == '"':
            in_str = True; out.append(ch); i += 1; continue
        if ch == "/" and nxt == "*":
            depth = 1; i += 2; continue
        if ch == "/" and nxt == "/":
            j = src.find("\n", i)
            i = n if j < 0 else j
            continue
        out.append(ch)
        i += 1
    return "".join(out)


def count(text: str, needle: str) -> int:
    return text.count(needle)


def load_sources(root: Path) -> Dict[str, str]:
    out: Dict[str, str] = {}
    for name in SRC_FILES:
        p = root / PKG_REL / name
        if p.is_file():
            out[name] = p.read_text(encoding="utf-8")
    return out


def load_baseline(root: Path):
    p = root / BASELINE_REL
    if not p.is_file():
        return None
    return json.loads(p.read_text(encoding="utf-8"))


def findings_g(src: Dict[str, str], baseline) -> List[str]:
    """G1–G6；返回红码列表（每条精确到判据位置类别）。"""
    fs: List[str] = []
    if len(src) != len(SRC_FILES):
        fs.append("G_INFRA_SRC:%d/%d" % (len(src), len(SRC_FILES)))
        return fs
    code = "\n".join(strip_comments(v) for v in src.values())

    # G1 三态齐（各恰好一处声明）
    for v in ("CAN_PASS(\"能通过\")", "CANNOT_PASS(\"不能通过\")", "INSUFFICIENT(\"条件不足\")"):
        c = count(code, v)
        if c != 1:
            fs.append("G1_VERDICT:%s:%d" % (v.split("(")[0], c))

    # G2 结论必带前提：前提标记只在出口声明一次，出口过闸
    if count(code, '"前提=["') != 1:
        fs.append("G2_PREMISE_MARK:%d" % count(code, '"前提=["'))
    if count(code, "fun line(): String") != 1:
        fs.append("G2_SINGLE_OUTLET:%d" % count(code, "fun line(): String"))
    if "AppliedGuard.rejectAll(text)" not in code:
        fs.append("G2_GUARD_AT_OUTLET")

    # G3 闭式解：公式五条齐 + 零采样 token
    for i in range(1, 6):
        if not re.search(r"F%d\s" % i, code):
            fs.append("G3_FORMULA_MISSING:F%d" % i)
    for tok in SIM_TOKENS:
        if tok in code:
            fs.append("G3_SIM:" + tok)
    for tok in SCOPE_TOKENS:
        if tok in code:
            fs.append("G3_SCOPE:" + tok)

    # G5 缺参不判：源码路径
    if "collectMissing" not in code:
        fs.append("G5_NO_COLLECT")
    if "if (missing.isNotEmpty()) return insufficient(missing)" not in code:
        fs.append("G5_NO_EARLY_RETURN")

    # G4/G6 基准
    if baseline is None:
        fs.append("G_INFRA_BASELINE")
        return fs
    cases = baseline.get("cases")
    if not isinstance(cases, list):
        fs.append("G6_NO_CASES")
        return fs
    if baseline.get("schema") != "zd-applied-gate/1":
        fs.append("G6_SCHEMA")
    if len(cases) < 10:
        fs.append("G6_TOO_FEW:%d" % len(cases))
    required_top = {"id", "boundary", "gate", "pole", "space", "expect", "source"}
    required_expect = {"verdict", "code"}
    for idx, c in enumerate(cases):
        if not required_top.issubset(c):
            fs.append("G6_FIELDS:case%d" % idx)
            continue
        if not required_expect.issubset(c["expect"]):
            fs.append("G6_EXPECT_FIELDS:%s" % c.get("id"))
        if c["expect"].get("verdict") not in VERDICTS:
            fs.append("G6_VERDICT:%s" % c.get("id"))
        if not c.get("source"):
            fs.append("G6_NO_SOURCE:%s" % c.get("id"))
    # G4 边界：表驱动复现，≥4 类且含四条指定边界
    kinds = {c.get("boundary", "") for c in cases}
    if len(kinds) < 4:
        fs.append("G4_TOO_FEW_KINDS:%d" % len(kinds))
    for must in BOUNDARY_MUST:
        if not any(must in k for k in kinds):
            fs.append("G4_MISSING_KIND:" + must)
    # G5 基准侧：缺参/负/非刚体用例期望 INSUFFICIENT
    for c in cases:
        bad_input = (
            c["gate"].get("w") is None
            or (isinstance(c["gate"].get("w"), (int, float)) and c["gate"]["w"] < 0)
            or c["pole"].get("rigid") is False
        )
        if bad_input and c["expect"].get("verdict") != "INSUFFICIENT":
            fs.append("G5_BAD_EXPECT:" + str(c.get("id")))
    # G1 基准侧三态齐
    seen = {c["expect"].get("verdict") for c in cases}
    if seen != VERDICTS:
        fs.append("G1_BASELINE_VERDICTS:" + ",".join(sorted(str(x) for x in seen)))
    return fs


def check(root: Path) -> int:
    src = load_sources(root)
    baseline = load_baseline(root)
    if len(src) != len(SRC_FILES) or baseline is None:
        print("基建缺失：4 个生产源文件或基准 JSON 不在（删文件不许变绿）")
        return E_INFRA
    fs = findings_g(src, baseline)
    for label, group in (
        ("G1 三态", [f for f in fs if f.startswith("G1")]),
        ("G2 前提与出口", [f for f in fs if f.startswith("G2")]),
        ("G3 闭式解", [f for f in fs if f.startswith("G3")]),
        ("G4 边界", [f for f in fs if f.startswith("G4")]),
        ("G5 缺参不判", [f for f in fs if f.startswith("G5")]),
        ("G6 基准格式", [f for f in fs if f.startswith("G6")]),
    ):
        print("  [%s] %s%s" % (label, "绿" if not group else "红 %d 条" % len(group),
                               "：" + " | ".join(group[:10]) if group else ""))
    infra = [f for f in fs if f.startswith("G_INFRA")]
    print("check-applied-geometry-989：%s（%d 条红）" % ("RED" if fs else "GREEN", len(fs)))
    return E_RED if fs else E_OK


# ── 夹具 / 变异（全在临时目录，不碰仓库） ──────────────────────────────

def _drill(name: str, want_red: bool, got: Sequence[str], must: str, failures: List[str]) -> None:
    is_red = bool(got)
    hit = bool(must) and any(g.startswith(must) for g in got)
    ok = is_red == want_red and (not must or hit)
    print("  [%s] %s" % ("咬住" if ok else "失守", name)
          + ("  ⇒ " + ", ".join(got[:4]) if got else "  ⇒ 绿"))
    if not ok:
        failures.append("%s：期望%s，实得 %s" % (name, "红 " + must if want_red else "绿", list(got)[:6]))


def selftest() -> int:
    failures: List[str] = []
    with tempfile.TemporaryDirectory(prefix="check-applied-989-") as td:
        root = Path(td)

        def put(rel: str, text: str) -> None:
            p = root / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding="utf-8", newline="\n")

        good_src = {
            "AppliedParams.kt": (
                "package com.example.zhengdao.baopu.geometry.applied\n"
                "data class Gate(val h: Double?, val w: Double?, val t: Double?)\n"
                "data class Pole(val l: Double?, val d: Double?, val rigid: Boolean?)\n"
                "data class Space(val outsideClearance: Double?, val turnRadius: Double?)\n"
            ),
            "AppliedJudge.kt": (
                "package com.example.zhengdao.baopu.geometry.applied\n"
                "enum class AppliedVerdict {\n"
                "  CAN_PASS(\"能通过\"), CANNOT_PASS(\"不能通过\"), INSUFFICIENT(\"条件不足\");\n"
                "}\n"
                "object AppliedFormulas {\n"
                "  const val F1 = \"F1 ...\"; const val F2 = \"F2 ...\"; const val F3 = \"F3 ...\"\n"
                "  const val F4 = \"F4 ...\"; const val F5 = \"F5 ...\"\n"
                "}\n"
                "object AppliedJudge {\n"
                "  fun check() { if (missing.isNotEmpty()) return insufficient(missing) }\n"
                "  private fun collectMissing() {}\n"
                "}\n"
            ),
            "AppliedGuard.kt": (
                "package com.example.zhengdao.baopu.geometry.applied\n"
                "object AppliedGuard { fun rejectAll(text: String) {} }\n"
            ),
            "AppliedSheet.kt": (
                "package com.example.zhengdao.baopu.geometry.applied\n"
                "data class AppliedResult {\n"
                "  fun line(): String {\n"
                "    val text = \"前提=[\" \n"
                "    AppliedGuard.rejectAll(text)\n"
                "    return text\n"
                "  }\n"
                "}\n"
            ),
        }
        good_baseline = {
            "schema": "zd-applied-gate/1",
            "cases": [],
        }
        for i in range(12):
            good_baseline["cases"].append({
                "id": "B%02d" % i,
                "boundary": ["原题", "边界 L=H", "边界 L=W", "边界 D≈W", "极大 T"][i % 5],
                "gate": {"h": 400, "w": 300, "t": 24},
                "pole": {"l": 1000, "d": 0, "rigid": True},
                "space": {"outsideClearance": 1200, "turnRadius": 1000},
                "expect": {"verdict": ["CAN_PASS", "CANNOT_PASS", "INSUFFICIENT"][i % 3], "code": "X"},
                "source": "F1 手算",
            })

        def put_good() -> None:
            for name, text in good_src.items():
                put(PKG_REL + "/" + name, text)
            put(BASELINE_REL, json.dumps(good_baseline, ensure_ascii=False))

        def run():
            return findings_g(load_sources(root), load_baseline(root))

        put_good()
        print("F 夹具（正例绿 / 负例红，判据带负例）：")
        _drill("F5 三态齐+前提齐+解析+边界齐", False, run(), "", failures)

        # F1：三态缺一 ⇒ 红
        s = dict(good_src)
        s["AppliedJudge.kt"] = good_src["AppliedJudge.kt"].replace('CAN_PASS("能通过"), ', '')
        put(PKG_REL + "/AppliedJudge.kt", s["AppliedJudge.kt"])
        _drill("F1 三态缺 CAN_PASS", True, findings_g({**good_src, **s}, good_baseline), "G1_VERDICT", failures)
        put_good()

        # F2：缺参用例期望却给 CAN_PASS ⇒ 红
        b = json.loads(json.dumps(good_baseline))
        b["cases"][0]["gate"]["w"] = None
        b["cases"][0]["expect"]["verdict"] = "CAN_PASS"
        put(BASELINE_REL, json.dumps(b, ensure_ascii=False))
        _drill("F2 缺参仍给结论", True, findings_g(load_sources(root), b), "G5_BAD_EXPECT", failures)
        put_good()

        # F3：源码注入蒙特卡洛 token ⇒ 红
        s = dict(good_src)
        s["AppliedJudge.kt"] = good_src["AppliedJudge.kt"] + '\nval v = "Random"\n'
        _drill("F3 模拟替代解析", True, findings_g({**good_src, **s}, good_baseline), "G3_SIM", failures)

        # F4：边界只测一组 ⇒ 红
        b = json.loads(json.dumps(good_baseline))
        for c in b["cases"]:
            c["boundary"] = "原题"
        _drill("F4 边界只测一组", True, findings_g(load_sources(root), b), "G4_TOO_FEW_KINDS", failures)
        put_good()

        print("V 变异（三条必须红，且各红在对应代码上）：")
        # V1 删前提清单：出口没有 "前提=[" 标记
        s = dict(good_src)
        s["AppliedSheet.kt"] = good_src["AppliedSheet.kt"].replace('"前提=[" ', '"X"')
        _drill("V1 删前提清单", True, findings_g({**good_src, **s}, good_baseline), "G2_PREMISE_MARK", failures)

        # V2 缺参也给结论：删掉早返回
        s = dict(good_src)
        s["AppliedJudge.kt"] = good_src["AppliedJudge.kt"].replace(
            "if (missing.isNotEmpty()) return insufficient(missing)", "")
        _drill("V2 缺参也给结论", True, findings_g({**good_src, **s}, good_baseline), "G5_NO_EARLY_RETURN", failures)

        # V3 改成跑模拟：注入采样
        s = dict(good_src)
        s["AppliedJudge.kt"] = good_src["AppliedJudge.kt"] + '\nval s = sample(1000)\n'
        _drill("V3 改成跑模拟", True, findings_g({**good_src, **s}, good_baseline), "G3_SIM", failures)

        # 自检：剥注释生效——注释里的模拟词不算红，正文里的仍被咬
        s = dict(good_src)
        s["AppliedJudge.kt"] = good_src["AppliedJudge.kt"] + '\n// 解释为什么不用 Random 采样\n/* 嵌套 /* Random */ 仍不算 */\n'
        _drill("自检：注释里的模拟词不算红", False, findings_g({**good_src, **s}, good_baseline), "", failures)

    if failures:
        print("selftest 失守 %d 例：\n  %s" % (len(failures), "\n  ".join(failures)))
        return E_RED
    print("selftest 全咬住（该红红、该绿绿；夹具与变异全在临时目录，仓库零改动）")
    return E_OK


def main() -> int:
    parser = argparse.ArgumentParser(description="989 几何判定器门禁（G1–G6）+ F1–F5 / V1–V3")
    parser.add_argument("--selftest", action="store_true", help="夹具与变异自检（临时目录）")
    args = parser.parse_args()
    return selftest() if args.selftest else check(ROOT)


if __name__ == "__main__":
    sys.exit(main())
