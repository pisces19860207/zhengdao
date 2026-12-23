#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""check-mode-content-1164.py —— 1164 模式分档到内容侧门禁：三档齐、每档三样、创作按需、红线 3–5、工具只读、每轮 [模式] 行、不改 990、硬规七、报告首行 DONE。

用法：
    python3 tools/check-mode-content-1164.py                       # 真仓判红
    python3 tools/check-mode-content-1164.py --tree <路径>          # 指定工作树
    python3 tools/check-mode-content-1164.py --selftest            # 六变异 F1–F6 + V7，逐条咬点名判据

只读扫描，不跑 Gradle。退出码 0 全绿；1 判红；2 基建缺失。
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
MODES = "app/src/main/java/com/example/zhengdao/baopu/agent/content/ContentModes.kt"
PROFILES = "app/src/main/java/com/example/zhengdao/baopu/agent/content/ContentProfiles.kt"
ENGINE = "app/src/main/java/com/example/zhengdao/baopu/agent/RunEngine.kt"
REPORT = "docs/批次报告/1164-交付-2026-12-05.md"
FROZEN_990 = [
    "app/src/main/java/com/example/zhengdao/baopu/agent/WorkMode.kt",
    "app/src/main/java/com/example/zhengdao/baopu/agent/AnswerGate.kt",
    "app/src/test/java/com/example/zhengdao/baopu/agent/WorkModeRulesTest.kt",
]
NEW_SOURCES = [MODES, PROFILES]


def read(root: Path, rel: str) -> str:
    path = root / rel
    if not path.is_file():
        raise FileNotFoundError(rel)
    return path.read_text(encoding="utf-8")


def block(src: str, name: str) -> str:
    m = re.search(r"private val " + name + r" = ContentProfile\((.*?)\n    \)", src, re.S)
    if not m:
        raise ValueError("找不到档位表 " + name)
    return m.group(1)


def field(text: str, key: str) -> str:
    m = re.search(r"\b" + key + r"\s*=\s*([^\n,]+)", text)
    return m.group(1).strip() if m else ""


def redlines(text: str) -> list[str]:
    m = re.search(r"criteriaLines\s*=\s*listOf\((.*?)\)", text, re.S)
    if not m:
        return []
    return re.findall(r'^\s*"([^"]+)"', m.group(1), re.M)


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


# ── 判据（每条只查目标段，不整行扫全文）──────────────────────────────────


def r1(root: Path) -> list[str]:
    src = read(root, MODES)
    m = re.search(r"internal enum class ContentMode\(.*?\n(.*?)\n    ;", src, re.S)
    if not m:
        return ["R1 找不到 ContentMode 枚举段"]
    entries = re.findall(r'^\s+([A-Z]+)\("([^"]+)", "([^"]+)"\)', m.group(1), re.M)
    got = [(a, b, c) for a, b, c in entries]
    want = [("CREATE", "create", "创作档"), ("WORK", "work", "工作档"), ("TOOL", "tool", "工具档")]
    return [] if got == want else [f"R1 三档不齐或顺序错：{got}"]


def r2(root: Path) -> list[str]:
    src = read(root, PROFILES)
    bad = []
    names = re.findall(r"private val (CREATE|WORK|TOOL) = ContentProfile\(", src)
    if names != ["CREATE", "WORK", "TOOL"]:
        bad.append(f"R2 映射表不是三行：{names}")
    for name in ("CREATE", "WORK", "TOOL"):
        try:
            b = block(src, name)
        except ValueError as exc:
            bad.append(str(exc))
            continue
        for key in ("mode", "injection", "criteria", "criteriaLines", "example", "readOnlyFirst"):
            if not re.search(r"\b" + key + r"\s*=", b):
                bad.append(f"R2 {name} 缺三样之一：{key}")
    if "require(ALL.map { it.mode } == ContentMode.entries)" not in src:
        bad.append("R2 映射表没有 init 全覆盖断言")
    return bad


def r3(root: Path) -> list[str]:
    b = block(read(root, PROFILES), "CREATE")
    bad = []
    if field(b, "injection") != "InjectionPolicy.ON_DEMAND":
        bad.append(f"R3 创作档注入策略不是按需：{field(b, 'injection')}")
    modes = read(root, MODES)
    if "fun wantsInjection(" not in modes or "ON_DEMAND_MARKS" not in modes:
        bad.append("R3 缺「按需」的真判定函数")
    return bad


def r4(root: Path) -> list[str]:
    b = block(read(root, PROFILES), "CREATE")
    bad = []
    lines = redlines(b)
    if not 3 <= len(lines) <= 5:
        bad.append(f"R4 创作档硬红线必须 3–5 条，实得 {len(lines)}")
    if field(b, "criteria") != "CriteriaPolicy.RED_LINES":
        bad.append("R4 创作档判据策略不是硬红线")
    body = function_body(read(root, PROFILES), "fun systemTail(")
    if "CriteriaPolicy.RED_LINES -> titled(" not in body:
        bad.append("R4 systemTail 的创作分支没走硬红线替换")
    if "【正例】" not in field(b, "example"):
        bad.append("R4 创作档示范不是正例片段")
    return bad


def r5(root: Path) -> list[str]:
    b = block(read(root, PROFILES), "TOOL")
    bad = []
    if field(b, "injection") != "InjectionPolicy.SCHEMA_ONLY":
        bad.append("R5 工具档注入不是 schema-only")
    if field(b, "criteria") != "CriteriaPolicy.FORMAT_AND_CITATION":
        bad.append("R5 工具档判据不是只格式与引用")
    if field(b, "readOnlyFirst") != "true":
        bad.append("R5 工具档默认可写（F3）")
    if not any("来源" in x for x in redlines(b)):
        bad.append("R5 工具档判据没要求引用来源")
    return bad


def r6(root: Path) -> list[str]:
    bad = []
    body = function_body(read(root, PROFILES), "fun systemTail(")
    if "ModeLine.render(decision)" not in body:
        bad.append("R6 systemTail 没有 [模式] 行（F4）")
    engine = read(root, ENGINE)
    if "ContentPresentation.systemTail(" not in engine:
        bad.append("R6 生产 system 尾段没接内容档")
    if "verdict = RoundWorkMode.get()" not in engine:
        bad.append("R6 内容档没读 990 判定")
    modes = read(root, MODES)
    if 'PREFIX = "[模式] "' not in modes:
        bad.append("R6 [模式] 前缀不对")
    return bad


def r7session(root: Path) -> list[str]:
    return [] if "WorkMode.WORK -> ContentMode.WORK" in read(root, MODES) else ["R7.session 会话设置 WORK 被翻成创作档（F5）"]


def r7absent(root: Path) -> list[str]:
    want = "ContentDecision(ContentMode.WORK, ContentSource.DEFAULT_WORK)"
    return [] if want in read(root, MODES) else ["R7.absent 判不出却给了 CREATE（F6）"]


def r8(root: Path) -> list[str]:
    bad = []
    prefixes = ("class ", "object ", "data class ", "enum class ", "interface ", "fun ", "val ", "var ", "const val ", "public ")
    for rel in NEW_SOURCES:
        for line in read(root, rel).splitlines():
            if not line or line[0].isspace() or line.startswith("//"):
                continue
            if line.startswith(prefixes) and not line.startswith(("internal ", "private ")):
                bad.append(f"R8 {rel} 有公开顶层声明：{line.strip()}")
    return bad


def r9(root: Path) -> list[str]:
    try:
        report = read(root, REPORT)
    except FileNotFoundError:
        return [f"R9 报告缺失：{REPORT}"]
    first = report.splitlines()[0] if report.splitlines() else ""
    return [] if first.startswith("DONE") else [f"R9 报告首行不是 DONE：{first[:60]}"]


CHECKS = [
    ("R1", r1), ("R2", r2), ("R3", r3), ("R4", r4), ("R5", r5),
    ("R6", r6), ("R7.session", r7session), ("R7.absent", r7absent),
    ("R8", r8), ("R9", r9),
]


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


def frozen_990(root: Path) -> list[str]:
    bad = []
    for rel in FROZEN_990:
        cp = subprocess.run(
            ["git", "diff", "--quiet", "origin/main", "--", rel],
            cwd=root, capture_output=True, text=True,
        )
        if cp.returncode == 1:
            bad.append(f"R7.frozen 990 判定文件被改：{rel}")
        elif cp.returncode != 0:
            bad.append(f"R7.frozen git 读不动：{rel} {cp.stderr.strip()}")
    return bad


def copy_fixture(root: Path, dst: Path) -> None:
    for rel in (MODES, PROFILES, ENGINE, REPORT):
        target = dst / rel
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(root / rel, target)


def mutate(root: Path, dst: Path, kind: str) -> None:
    copy_fixture(root, dst)
    p = dst / MODES
    q = dst / PROFILES
    modes = p.read_text(encoding="utf-8")
    profiles = q.read_text(encoding="utf-8")
    if kind == "F1":
        profiles = profiles.replace("injection = InjectionPolicy.ON_DEMAND,", "injection = InjectionPolicy.FULL,", 1)
    elif kind == "F2":
        b = block(profiles, "CREATE")
        poisoned = re.sub(r"criteriaLines = listOf\(.*?\),", "criteriaLines = emptyList(),", b, count=1, flags=re.S)
        if poisoned == b:
            raise ValueError("F2 锚点没命中")
        profiles = profiles.replace(b, poisoned, 1)
    elif kind == "F3":
        profiles = profiles.replace("readOnlyFirst = true,", "readOnlyFirst = false,", 1)
    elif kind == "F4":
        old = "return listOf(ModeLine.render(decision), body, profile.example)"
        profiles = profiles.replace(old, "return listOf(body, profile.example)", 1)
    elif kind == "F5":
        modes = modes.replace("WorkMode.WORK -> ContentMode.WORK", "WorkMode.WORK -> ContentMode.CREATE", 1)
    elif kind == "F6":
        old = "ContentDecision(ContentMode.WORK, ContentSource.DEFAULT_WORK)"
        modes = modes.replace(old, "ContentDecision(ContentMode.CREATE, ContentSource.DEFAULT_WORK)", 1)
    elif kind == "V7":
        modes += "\npublic class Sneaky {\n}\n"
    else:
        raise ValueError("未知变异 " + kind)
    p.write_text(modes, encoding="utf-8")
    q.write_text(profiles, encoding="utf-8")


EXPECT = {"F1": ["R3"], "F2": ["R4"], "F3": ["R5"], "F4": ["R6"],
          "F5": ["R7.session"], "F6": ["R7.absent"], "V7": ["R8"]}


def selftest(root: Path) -> int:
    clean = red_set(run(root))
    if clean:
        print("自检前提失败：干净产物先判红 " + str(clean), file=sys.stderr)
        return 1
    failures = []
    for kind, want in EXPECT.items():
        with tempfile.TemporaryDirectory(prefix="zd1164-mut-", dir="C:/tmp") as tmp:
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
    print("自检通过：F1–F6 + V7 各红在点名判据且零冗余；干净产物 10 条全绿")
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
    problems = [p for ps in result.values() for p in ps] + frozen_990(root)
    if problems:
        print("1164 模式分档到内容侧：判红", file=sys.stderr)
        for p in problems:
            print("  × " + p, file=sys.stderr)
        return 1
    print("1164 模式分档到内容侧：R1/R2/R3/R4/R5/R6/R7.session/R7.absent/R8/R9 十绿；990 三件逐字未改")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
