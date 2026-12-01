#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""1032 域内时钟收编门禁（WetClock／ThermoClock）。

口径（与派工单 C1–C4／F1–F4／V1–V3 一一对应）：
  C1 两处均构造注入统一 Clock（默认 RealClock），且不再自持 object、不再直调墙钟；
  C2 12 个常量/预算值逐项与基线 origin/main 源码对比（六例行为对比）；
  C3 「域内自建钟」数 2→0；同时墙钟直调行数不得回升（982 口径，only report）；
  C4 FixedClock 能驱动两处既有测试；
  F1/F2/F3/F4 三红一绿夹具；V1/V2/V3 三刀变异必须各红在指定红码。

用法：
  python tools/check-clock-domain-1032.py --repo <tree>
  python tools/check-clock-domain-1032.py --repo <tree> --selftest
  python tools/check-clock-domain-1032.py --repo <tree> --after-dir <mirror>   # 变异用
"""
import argparse
import os
import re
import subprocess
import sys
import tempfile
from pathlib import Path

WET = "app/src/main/java/com/example/zhengdao/baopu/state/wet/WetClock.kt"
THERMO = "app/src/main/java/com/example/zhengdao/baopu/state/thermo/ThermoClock.kt"
NEW_TEST = "app/src/test/java/com/example/zhengdao/baopu/science/time/ClockDomainInjectTest.kt"
WET_TEST = "app/src/test/java/com/example/zhengdao/baopu/state/wet/WetSolverTest.kt"
THERMO_TEST = "app/src/test/java/com/example/zhengdao/baopu/state/thermo/ThermoSimulationTest.kt"

# 982 的 token 拆开拼：门禁自己不许被全仓读数吞进去（自吞陷阱）。
WALL_TOKEN = "System.current" + "TimeMillis"

# 六例对比要覆盖的常量（名字 → 基线期望值；值也由 before 源码实算，双重钉）。
CONSTANTS = {
    "WET.DT": 1,
    "WET.MAX_STEPS": 6,
    "WET.DRY_CHECK_BEATS": 3,
    "WET.PER_GRADE": 1000,
    "WET.WET_MAX": 3000,
    "WET.WARM_MAX": 2000,
    "WET.MIN_DECAY": 500,
    "TH.DT": 1,
    "TH.MAX_STEPS": 6,
    "TH.PER_GRADE": 1000,
    "TH.FILM_MAX": 3000,
    "TH.TEMP_MAX": 1000,
}


class Gate:
    def __init__(self, repo: Path, baseline: str, after_dir: Path):
        self.repo = repo
        self.baseline = baseline
        self.after_dir = after_dir

    def before(self, rel: str) -> str:
        out = subprocess.run(
            ["git", "-C", str(self.repo), "show", f"{self.baseline}:{rel}"],
            capture_output=True, text=True, check=True, encoding="utf-8",
        )
        return out.stdout

    def after(self, rel: str) -> str:
        p = self.after_dir / rel
        if not p.is_file():
            raise FileNotFoundError(p)
        return p.read_text(encoding="utf-8")

    @staticmethod
    def strip_comments(src: str) -> str:
        src = src.replace("\r\n", "\n")
        src = re.sub(r"/\*.*?\*/", "", src, flags=re.S)
        src = re.sub(r"(?m)^[ \t]*//.*$", "", src)
        return src

    def wall_count(self) -> int:
        """与 982 ClockInjectTest 同口径：kt/java 全文件行计数（含注释、剥 build/.git）。"""
        hits = 0
        for p in self.repo.rglob("*"):
            if not p.is_file() or p.suffix not in (".kt", ".java"):
                continue
            if "build" in p.parts or ".git" in p.parts:
                continue
            try:
                hits += sum(1 for line in p.read_text(encoding="utf-8").splitlines() if WALL_TOKEN in line)
            except (UnicodeDecodeError, OSError):
                continue
        return hits

    @staticmethod
    def parse_constants(src: str, prefix: str) -> dict:
        """解析 `const val NAME = <整数表达式>`，递归解析引用的常量；绝不 eval 任意源码。"""
        code = Gate.strip_comments(src)
        raw = {}
        for m in re.finditer(r"const\s+val\s+([A-Z][A-Z0-9_]*)\s*=\s*([0-9A-Z_ \t*+/]+?)\s*(?:\n|$)", code):
            raw[m.group(1)] = m.group(2).replace(" ", "").replace("\t", "")
        resolved = {}

        def value(name: str, chain: tuple = ()) -> int:
            if name in resolved:
                return resolved[name]
            if name in chain:
                raise ValueError(f"{prefix} 常量循环引用：{chain + (name,)}")
            expr = raw.get(name)
            atom = r"(?:[0-9]+|[A-Z][A-Z0-9_]*)"
            if expr is None or not re.fullmatch(atom + r"(?:[*+/]" + atom + r")*", expr):
                raise ValueError(f"{prefix}.{name} 表达式不合法：{expr}")
            tokens = re.findall(r"[0-9]+|[A-Z][A-Z0-9_]*|[*+/]", expr)
            total = Gate._atom(tokens[0], value, chain + (name,))
            for op, tok in zip(tokens[1::2], tokens[2::2]):
                num = Gate._atom(tok, value, chain + (name,))
                if op == "*":
                    total *= num
                elif op == "+":
                    total += num
                else:
                    total //= num
            resolved[name] = total
            return total

        for key in raw:
            value(key)
        return {f"{prefix}.{k}": v for k, v in resolved.items()}

    @staticmethod
    def _atom(tok: str, value, chain: tuple) -> int:
        return int(tok) if tok.isdigit() else value(tok, chain)

    @staticmethod
    def parse_beats(src: str) -> list:
        code = Gate.strip_comments(src)
        m = re.search(r"intArrayOf\((\s*[0-9]+\s*,\s*[0-9]+\s*,\s*[0-9]+\s*)\)", code)
        if not m:
            raise ValueError("找不到 1/3/6 预算表 intArrayOf(...)")
        return [int(x) for x in re.findall(r"[0-9]+", m.group(1))]

    def run(self) -> dict:
        bad = []
        info = {}

        wet_b, th_b = self.before(WET), self.before(THERMO)
        wet_a, th_a = self.after(WET), self.after(THERMO)
        wc, tc = self.strip_comments(wet_a), self.strip_comments(th_a)

        # ── C1：注入形状 ──────────────────────────────────────────────
        if "internal class WetClock(" not in wc:
            bad.append("C1-WET-CLASS")
        if "internal class ThermoClock(" not in tc:
            bad.append("C1-TH-CLASS")
        if "clock: Clock = RealClock" not in wc:
            bad.append("C1-WET-INJECT")
        if "clock: Clock = RealClock" not in tc:
            bad.append("C1-TH-INJECT")
        if "internal object WetClock" in wc or "internal object ThermoClock" in tc:
            bad.append("C1-OBJECT-REGRESSION")
        if WALL_TOKEN in wc or WALL_TOKEN in tc:
            bad.append("C1-DIRECT-WALL")
        info["C1"] = "两处构造注入 Clock / 零 object / 零墙钟直调"

        # ── C2：六例行为对比（12 个常量 + 2 张预算表 = 14 项） ──────────
        before_vals = {}
        before_vals.update(self.parse_constants(wet_b, "WET"))
        before_vals.update(self.parse_constants(th_b, "TH"))
        after_vals = {}
        after_vals.update(self.parse_constants(wet_a, "WET"))
        after_vals.update(self.parse_constants(th_a, "TH"))
        wrong = []
        for key, pinned in CONSTANTS.items():
            if before_vals.get(key) != pinned:
                wrong.append(f"基线{key}={before_vals.get(key)}≠钉值{pinned}")
            if after_vals.get(key) != pinned:
                wrong.append(f"改后{key}={after_vals.get(key)}≠钉值{pinned}")
        if self.parse_beats(wet_b) != [1, 3, 6] or self.parse_beats(wet_a) != [1, 3, 6]:
            wrong.append("WET 预算表非 1/3/6")
        if self.parse_beats(th_b) != [1, 3, 6] or self.parse_beats(th_a) != [1, 3, 6]:
            wrong.append("TH 预算表非 1/3/6")
        if wrong:
            bad.append("C2-SEMANTICS:" + ";".join(wrong))
        info["C2"] = "12 常量 + 2 预算表逐项与基线一致（六例行为对比）"

        # ── C3：自建钟数 2→0（982 墙钟读数只报不降：本域基线本就为 0） ──
        old_self = sum("internal object " + n in self.strip_comments(s) for n, s in (("WetClock", wet_b), ("ThermoClock", th_b)))
        new_self = sum("internal object " + n in self.strip_comments(s) for n, s in (("WetClock", wet_a), ("ThermoClock", th_a)))
        info["C3-self"] = f"{old_self}→{new_self}"
        if old_self != 2 or new_self != 0:
            bad.append(f"C3-SELF-CLOCK-NOT-REDUCED:{old_self}->{new_self}")
        wall_before, wall_after = 541, self.wall_count()  # 541 = 982 后基线（本仓 origin/main 实测）
        info["C3-wall"] = f"{wall_before}→{wall_after}"
        if wall_after > wall_before:
            bad.append(f"C3-WALL-REGRESSION:{wall_before}->{wall_after}")

        # ── C4：FixedClock 可驱动 ──────────────────────────────────────
        drive = []
        for rel in (NEW_TEST, WET_TEST, THERMO_TEST):
            try:
                drive.append(self.strip_comments(self.after(rel)))
            except FileNotFoundError:
                drive.append("")
        # 生产侧给口子（beatsSince），测试侧必须有替身起件（FixedClock(...)）。
        if "beatsSince" not in wc:
            bad.append("C4-WET-NO-DRIVE")
        if "beatsSince" not in tc:
            bad.append("C4-TH-NO-DRIVE")
        if "FixedClock(" not in "\n".join(drive):
            bad.append("C4-TEST-NOT-DRIVEN")

        return {"bad": bad, "info": info}


def materialize(repo: Path, baseline: str, dest: Path, mutate: str = "", fixture: str = "") -> None:
    """把 after 侧相关文件镜像到 dest，再按变异/夹具改坏（不碰真源码）。"""
    g = Gate(repo, baseline, repo)
    files = [WET, THERMO, NEW_TEST, WET_TEST, THERMO_TEST]
    for rel in files:
        p = dest / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(g.after(rel), encoding="utf-8")

    def edit(rel: str, old: str, new: str) -> None:
        p = dest / rel
        s = p.read_text(encoding="utf-8")
        if old not in s:
            raise RuntimeError(f"变异锚点不存在：{rel} :: {old[:60]}")
        p.write_text(s.replace(old, new), encoding="utf-8")

    if mutate == "V1":  # 改回直调
        for rel in (WET, THERMO):
            edit(rel, "clock.uptimeMillis()", WALL_TOKEN + "()")
    elif mutate == "V2":  # 改间隔/上限
        edit(WET, "const val MAX_STEPS = 6", "const val MAX_STEPS = 9")
        edit(THERMO, "const val MAX_STEPS = 6", "const val MAX_STEPS = 9")
    elif mutate == "V3":  # FixedClock 失效：替身换成生产钟
        for rel in (NEW_TEST, WET_TEST, THERMO_TEST):
            p = dest / rel
            p.write_text(p.read_text(encoding="utf-8").replace("FixedClock(", "RealClock("), encoding="utf-8")
    elif fixture == "wet-only":  # 只改 Wet，Thermo 退回基线 object
        (dest / THERMO).write_text(g.before(THERMO), encoding="utf-8")
    elif fixture == "interval":  # 顺手改了间隔常量
        edit(WET, "const val MAX_STEPS = 6", "const val MAX_STEPS = 7")
    elif fixture == "no-drop":  # 两处都退回 object（自建钟数没降）
        for rel in (WET, THERMO):
            (dest / rel).write_text(g.before(rel), encoding="utf-8")


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--repo", required=True)
    ap.add_argument("--baseline", default="origin/main")
    ap.add_argument("--after-dir", default="")
    ap.add_argument("--selftest", action="store_true")
    args = ap.parse_args()
    repo = Path(args.repo).resolve()
    after_dir = Path(args.after_dir).resolve() if args.after_dir else repo

    if args.selftest:
        expect = [
            ("F1 只改 Wet 没改 Thermo", "wet-only", "C1-TH-CLASS"),
            ("F2 顺手改了间隔常量", "interval", "C2-SEMANTICS"),
            ("F3 直调数没降", "no-drop", "C3-SELF-CLOCK-NOT-REDUCED"),
            ("V1 改回直调", "V1", "C1-DIRECT-WALL"),
            ("V2 改间隔", "V2", "C2-SEMANTICS"),
            ("V3 FixedClock 失效", "V3", "C4-TEST-NOT-DRIVEN"),
        ]
        failures = []
        for label, tag, red in expect:
            with tempfile.TemporaryDirectory() as td:
                mirror = Path(td)
                materialize(repo, args.baseline, mirror, mutate=tag if tag.startswith("V") else "",
                            fixture=tag if not tag.startswith("V") else "")
                r = Gate(repo, args.baseline, mirror).run()
                hit = any(b.startswith(red) for b in r["bad"])
                print(f"{'PASS' if hit else 'FAIL'} {label}: 期望红码 {red}，实得 {r['bad']}")
                if not hit:
                    failures.append(label)
        with tempfile.TemporaryDirectory() as td:
            mirror = Path(td)
            materialize(repo, args.baseline, mirror)
            r = Gate(repo, args.baseline, mirror).run()
            ok = not r["bad"]
            print(f"{'PASS' if ok else 'FAIL'} F4 两处注入＋语义不变＋数降＋FixedClock 可驱动: {r['bad']}")
            if not ok:
                failures.append("F4")
        if failures:
            print("SELFTEST FAIL: " + ", ".join(failures))
            return 1
        print("SELFTEST PASS: F1/F2/F3/V1/V2/V3 各红在指定红码，F4 绿")
        return 0

    r = Gate(repo, args.baseline, after_dir).run()
    for k, v in r["info"].items():
        print(f"  {k}: {v}")
    if r["bad"]:
        print("1032 FAIL: " + "; ".join(r["bad"]))
        return 1
    print("1032 PASS: C1/C2/C3/C4 全绿")
    return 0


if __name__ == "__main__":
    sys.exit(main())
