#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""check-create-readout-1199.py —— 1199 CREATE 默认放行读数行门禁。

判据：R1 默认带读数≥6 · R2 事实包仍按需 · R3 不改 WORK/TOOL · R4 四词口令仍可用
      · R5 既有用例不红 · R6 硬规七 · R7 报告首行 DONE。
夹具：F1 仍 0 条⇒红（白名单被清空）／F2 事实包全塞⇒红（filter 被撤）／F3 WORK 行为变了⇒红。

只读扫描，不跑 Gradle。退出码 0 全绿；1 判红；2 基建缺失。
每个判据只查目标段，不整行扫全文；变异逐条核「红在哪条判据」，不许只核「有红」。
"""

from __future__ import annotations

import argparse
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

DEFAULT_TREE = Path(__file__).resolve().parent.parent
PROFILES = "app/src/main/java/com/example/zhengdao/baopu/agent/content/ContentProfiles.kt"
MODES = "app/src/main/java/com/example/zhengdao/baopu/agent/content/ContentModes.kt"
GATE_TEST = "app/src/test/java/com/example/zhengdao/baopu/agent/content/CreateReadoutGateTest.kt"
OLD_TEST = "app/src/test/java/com/example/zhengdao/baopu/agent/content/ContentModeRulesTest.kt"
REPORT_NAME = "1199-交付-2026-12-06.md"

HEADS = ["[身体]", "[状态]", "[词档]", "[比例]", "[下体形状]", "[体毛]", "[外观读数]", "[外观]"]
MARKS = ["按设定", "带设定", "注入设定", "校准注入"]
FACTS = ["[校准·", "[事实]"]


def read(root: Path, rel: str) -> str:
    path = root / rel
    if not path.is_file():
        raise FileNotFoundError(rel)
    return path.read_text(encoding="utf-8")


def git_show(root: Path, rel: str) -> str:
    cp = subprocess.run(
        ["git", "show", "origin/main:" + rel],
        cwd=root, capture_output=True, text=True, encoding="utf-8",
    )
    if cp.returncode != 0:
        raise FileNotFoundError("origin/main:" + rel)
    return cp.stdout


def function_body(src: str, signature: str) -> str:
    start = src.find(signature)
    if start < 0:
        return ""
    b = src.find("{", start)
    if b < 0:
        return ""
    depth = 0
    for i in range(b, len(src)):
        if src[i] == "{":
            depth += 1
        elif src[i] == "}":
            depth -= 1
            if depth == 0:
                return src[b : i + 1]
    return ""


def heads_block(src: str) -> str:
    m = re.search(r"private val CREATE_READOUT_HEADS = listOf\((.*?)\)", src, re.S)
    return m.group(1) if m else ""


def profile_block(src: str, name: str) -> str:
    m = re.search(r"private val " + name + r" = ContentProfile\((.*?)\n    \)", src, re.S)
    return m.group(1) if m else ""


def literal_strings(block: str) -> list[str]:
    return re.findall(r'"([^"]+)"', block)


def find_report(root: Path) -> Path | None:
    bases = (root, root.parent,
             root.parent / "_zd-archive" / "根目录整理-20261224" / "交付文档")
    for base in bases:
        p = base / REPORT_NAME
        if p.is_file():
            return p
    return None


# ── 判据（每条只查目标段）───────────────────────────────────────────────────

def r1(root: Path) -> list[str]:
    """CREATE 默认带读数行：八行头白名单齐 + 测试断言 ≥6。"""
    src = read(root, PROFILES)
    got = literal_strings(heads_block(src))
    bad = []
    if got != HEADS:
        bad.append(f"R1 八行头白名单缺或顺序错：{got}")
    t = read(root, GATE_TEST)
    if "got.size >= 6" not in t:
        bad.append("R1 靶心测试没有 ≥6 断言")
    if "assertEquals(8, got.size)" not in t:
        bad.append("R1 靶心测试没有把八行头钉死")
    return bad


def r2(root: Path) -> list[str]:
    """事实包仍按需：白名单不含事实行头；ON_DEMAND 未命中只放行白名单。"""
    src = read(root, PROFILES)
    heads = literal_strings(heads_block(src))
    bad = [f"R2 事实行头被放进白名单：{h}" for h in FACTS if h in heads]
    body = function_body(src, "fun injection(")
    if "InjectionPolicy.ON_DEMAND ->" not in body:
        bad.append("R2 找不到 ON_DEMAND 分支")
    # 未命中口令时必须走 filter；只许含白名单引用，不许直接返回 notes。
    if not re.search(r"if \(onDemand\) notes else notes\.filter\s*\{[^}]*CREATE_READOUT_HEADS", body):
        bad.append("R2 ON_DEMAND 未命中没有按白名单 filter（事实包会全塞）")
    t = read(root, GATE_TEST)
    if 'it.startsWith("[校准·")' not in t or 'assertEquals(3,' not in t:
        bad.append("R2 缺事实包按需的测试断言")
    return bad


def r3(root: Path) -> list[str]:
    """不改 WORK/TOOL：两档定义块逐字同 origin/main；两分支出口不变。"""
    bad = []
    cur = read(root, PROFILES)
    base = git_show(root, PROFILES)
    for name in ("WORK", "TOOL"):
        if profile_block(cur, name) != profile_block(base, name):
            bad.append(f"R3 WORK/TOOL 中的 {name} 档定义被改")
    body = function_body(cur, "fun injection(")
    if "InjectionPolicy.FULL -> notes" not in body:
        bad.append("R3 WORK 分支不再全量")
    if "InjectionPolicy.SCHEMA_ONLY -> emptyList()" not in body:
        bad.append("R3 TOOL 分支不再是空表")
    t = read(root, GATE_TEST)
    if "R3_WORK仍全量_TOOL仍空表" not in t:
        bad.append("R3 缺 WORK/TOOL 行为不变的测试")
    return bad


def r4(root: Path) -> list[str]:
    """四词口令仍可用：逐字比对 origin/main 的 ON_DEMAND_MARKS。"""
    cur = read(root, MODES)
    base = git_show(root, MODES)
    pat = r"ON_DEMAND_MARKS = listOf\((.*?)\)"
    a = re.search(pat, cur, re.S)
    b = re.search(pat, base, re.S)
    got = literal_strings(a.group(1)) if a else []
    want = literal_strings(b.group(1)) if b else []
    if got != MARKS or got != want:
        return [f"R4 四词口令被改：{got}（基线 {want}）"]
    return []


def r5(root: Path) -> list[str]:
    """既有用例不红：ContentModeRulesTest 与 origin/main 逐字一致。"""
    cur = read(root, OLD_TEST)
    base = git_show(root, OLD_TEST)
    bad = []
    if cur != base:
        bad.append("R5 既有用例 ContentModeRulesTest 被改（不许松判据）")
    if "R3_F1_创作档没明说就不注入_明说才给" not in cur:
        bad.append("R5 既有 R3_F1 用例不在")
    return bad


def r6(root: Path) -> list[str]:
    """硬规七：本次动过的生产文件顶层声明仍全 internal/private。"""
    bad = []
    prefixes = ("class ", "object ", "data class ", "enum class ", "interface ", "fun ", "val ", "var ", "const val ", "public ")
    for rel in (PROFILES, MODES):
        for line in read(root, rel).splitlines():
            if not line or line[0].isspace() or line.startswith("//"):
                continue
            if line.startswith(prefixes) and not line.startswith(("internal ", "private ")):
                bad.append(f"R6 {rel} 有公开顶层声明：{line.strip()}")
    return bad


def r7(root: Path) -> list[str]:
    p = find_report(root)
    if p is None:
        return [f"R7 报告缺失：{REPORT_NAME}"]
    lines = p.read_text(encoding="utf-8").splitlines()
    first = lines[0] if lines else ""
    return [] if first.startswith("DONE") else [f"R7 报告首行不是 DONE：{first[:60]}"]


CHECKS = [("R1", r1), ("R2", r2), ("R3", r3), ("R4", r4), ("R5", r5), ("R6", r6), ("R7", r7)]


def run(root: Path) -> dict[str, list[str]]:
    out: dict[str, list[str]] = {}
    for name, fn in CHECKS:
        try:
            out[name] = fn(root)
        except (OSError, ValueError) as exc:
            out[name] = [f"{name} 基建/解析失败：{exc}"]
    return out


def red_set(result: dict[str, list[str]]) -> list[str]:
    return sorted(name for name, problems in result.items() if problems)


def copy_fixture(root: Path, dst: Path) -> None:
    # 临时目录自成 git 仓库：origin/main 必须指向「基线」，工作树放「变异后」，
    # 否则 r3/r5 的 git show 会读到变异体，变异自检变成恒真。
    subprocess.run(["git", "init", "-q"], cwd=dst, capture_output=True)
    for rel in (PROFILES, MODES, OLD_TEST):
        target = dst / rel
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(git_show(root, rel), encoding="utf-8")
    subprocess.run(["git", "add", "-A"], cwd=dst, capture_output=True)
    subprocess.run(
        ["git", "-c", "user.email=a@b", "-c", "user.name=t", "commit", "-qm", "base"],
        cwd=dst, capture_output=True, text=True,
    )
    sha = subprocess.run(["git", "rev-parse", "HEAD"], cwd=dst, capture_output=True, text=True).stdout.strip()
    env_ref = dst / ".git" / "refs" / "remotes" / "origin"
    env_ref.mkdir(parents=True, exist_ok=True)
    (env_ref / "main").write_text(sha + "\n", encoding="utf-8")
    # 基线 commit 落好之后，才把当前工作树四件覆盖上去（mutate 随后再改 PROFILES）。
    for rel in (PROFILES, MODES, GATE_TEST, OLD_TEST):
        shutil.copyfile(root / rel, dst / rel)
    report = find_report(root)
    if report is not None:
        shutil.copyfile(report, dst / REPORT_NAME)


def mutate(root: Path, dst: Path, kind: str) -> None:
    copy_fixture(root, dst)
    p = dst / PROFILES
    src = p.read_text(encoding="utf-8")
    if kind == "F1":
        old = heads_block(src)
        if not old:
            raise ValueError("F1 锚点没命中")
        src = src.replace(
            "private val CREATE_READOUT_HEADS = listOf(" + old + ")",
            "private val CREATE_READOUT_HEADS = emptyList()",
            1,
        )
    elif kind == "F2":
        old = "if (onDemand) notes else notes.filter { note -> CREATE_READOUT_HEADS.any(note::startsWith) }"
        if old not in src:
            raise ValueError("F2 锚点没命中")
        src = src.replace(old, "if (onDemand) notes else notes", 1)
    elif kind == "F3":
        old = "InjectionPolicy.FULL -> notes"
        if old not in src:
            raise ValueError("F3 锚点没命中")
        src = src.replace(old, "InjectionPolicy.FULL -> emptyList()", 1)
    else:
        raise ValueError("未知变异 " + kind)
    p.write_text(src, encoding="utf-8")


EXPECT = {"F1": ["R1"], "F2": ["R2"], "F3": ["R3"]}


def selftest(root: Path) -> int:
    clean = red_set(run(root))
    if clean:
        print("自检前提失败：干净产物先判红 " + str(clean), file=sys.stderr)
        return 1
    failures = []
    for kind, want in EXPECT.items():
        with tempfile.TemporaryDirectory(prefix="zd1199-mut-", dir="C:/tmp") as tmp:
            dst = Path(tmp)
            try:
                mutate(root, dst, kind)
            except (ValueError, OSError) as exc:
                failures.append(f"{kind} 注入失败：{exc}")
                continue
            got = red_set(run(dst))
            if got != want:
                failures.append(f"{kind} 期望红 {want}，实测 {got}")
    if failures:
        print("自检失败：", file=sys.stderr)
        for f in failures:
            print("  × " + f, file=sys.stderr)
        return 1
    print("自检通过：F1–F3 各红在点名判据且零冗余；干净产物 7 条全绿")
    return 0


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--tree", default=str(DEFAULT_TREE))
    ap.add_argument("--selftest", action="store_true")
    args = ap.parse_args()
    root = Path(args.tree).resolve()
    try:
        result = run(root)
    except OSError as exc:
        print(f"基建缺失：{exc}", file=sys.stderr)
        return 2
    if args.selftest:
        return selftest(root)
    problems = [p for ps in result.values() for p in ps]
    if problems:
        print("1199 CREATE 读数放行：判红", file=sys.stderr)
        for p in problems:
            print("  × " + p, file=sys.stderr)
        return 1
    print("1199 CREATE 读数放行：R1/R2/R3/R4/R5/R6/R7 七绿")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
