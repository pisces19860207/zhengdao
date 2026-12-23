#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""check-content-negation-1188.py —— 1188 否定/多意图/保守回退门禁。

判据（每条只查目标段，不整行扫全文）：
  R1 否定前缀五种齐，fromText 真的过滤 negated，textHits/TextHit 存在
  R2 CREATE 与 TOOL 同句 ⇒ WORK + TEXT_MIXED（回执点名「文本多意图」）
  R3 resolve 顺序：990 Present > 工具命名空间 > 文本 > 路径（显式信号压过文本）
  R4 990 判定本体逐字未改（WorkMode.kt 三分支 + ContentModes.from990 两条映射）
  R5 回执形状逐字固定，每个来源 cn 非空
  R6 ContentModes.kt 顶层声明全 internal（硬规七）
  R7 报告首行 DONE

另：frozen_990 用 git diff 证明 WorkMode.kt / AnswerGate.kt / WorkModeRulesTest.kt 与 origin/main 逐字一致
（只在真仓跑，不进 selftest —— 临时目录没有 git 历史）。

用法：
    python tools/check-content-negation-1188.py                 # 真仓判红
    python tools/check-content-negation-1188.py --tree <路径>    # 指定工作树
    python tools/check-content-negation-1188.py --selftest      # 七变异 F1–F5/V6/V7，逐条咬点名判据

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
WMODE = "app/src/main/java/com/example/zhengdao/baopu/agent/WorkMode.kt"
REPORT = "docs/批次报告/1188-交付-2026-12-06.md"
FROZEN_990 = [
    "app/src/main/java/com/example/zhengdao/baopu/agent/WorkMode.kt",
    "app/src/main/java/com/example/zhengdao/baopu/agent/AnswerGate.kt",
    "app/src/test/java/com/example/zhengdao/baopu/agent/WorkModeRulesTest.kt",
]
NEGATION_WANT = ["不用", "先不", "暂不", "不", "别"]


def read(root: Path, rel: str) -> str:
    path = root / rel
    if not path.is_file():
        raise FileNotFoundError(rel)
    return path.read_text(encoding="utf-8")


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


# ── 判据 ────────────────────────────────────────────────────────────────


def r1(root: Path) -> list[str]:
    src = read(root, MODES)
    bad = []
    m = re.search(r"NEGATION_PREFIXES\s*=\s*listOf\((.*?)\)", src, re.S)
    got = re.findall(r'"([^"]+)"', m.group(1)) if m else []
    if got != NEGATION_WANT:
        bad.append(f"R1 否定前缀不齐或顺序错：{got}")
    body = function_body(src, "private fun fromText(")
    if ".filterNot { it.negated }" not in body:
        bad.append("R1 fromText 没有过滤 negated（被否定的词仍计分）")
    if "fun textHits(" not in src:
        bad.append("R1 缺 textHits（negated 标记无处可取）")
    if "data class TextHit(val word: String, val negated: Boolean)" not in src:
        bad.append("R1 TextHit 形状不对")
    return bad


def r2(root: Path) -> list[str]:
    src = read(root, MODES)
    bad = []
    body = function_body(src, "private fun fromText(")
    if "create && tool -> ContentDecision(ContentMode.WORK, ContentSource.TEXT_MIXED)" not in body:
        bad.append("R2 多意图没有回退 WORK（仍先命中先算）")
    if 'TEXT_MIXED("文本多意图")' not in src:
        bad.append("R2 缺 TEXT_MIXED 来源（回执说不清因为多意图）")
    return bad


def r3(root: Path) -> list[str]:
    src = read(root, MODES)
    body = function_body(src, "fun resolve(")
    if not body:
        return ["R3 找不到 resolve 函数体"]
    order = [
        "from990(verdict)",
        "fromTools(signals.toolNames)",
        "fromText(signals.text)",
        "fromPath(signals.workspacePath)",
    ]
    idx = [body.find(x) for x in order]
    if any(i < 0 for i in idx):
        return [f"R3 resolve 缺某一级：{list(zip(order, idx))}"]
    if idx != sorted(idx):
        return [f"R3 优先级顺序错（应 990 > 命名空间 > 文本 > 路径）：{list(zip(order, idx))}"]
    if "if (verdict is ModeVerdict.Present) return from990(verdict)" not in body:
        return ["R3 990 Present 不是第一级"]
    return []


def r4(root: Path) -> list[str]:
    src = read(root, MODES)
    wm = read(root, WMODE)
    bad = []
    from990 = function_body(src, "private fun from990(")
    if "WorkMode.WORK -> ContentMode.WORK" not in from990:
        bad.append("R4 990 WORK 映射被改")
    if "WorkMode.CREATE -> ContentMode.CREATE" not in from990:
        bad.append("R4 990 CREATE 映射被改")
    body = function_body(wm, "fun resolve(")
    if "sessionSetting != null -> ModeVerdict.Present(sessionSetting, ModeSource.SESSION_SETTING)" not in body:
        bad.append("R4 990 会话设置分支被改")
    if "cardDeclaration != null -> ModeVerdict.Present(cardDeclaration, ModeSource.CARD_DECLARATION)" not in body:
        bad.append("R4 990 卡片声明分支被改")
    if "else -> ModeVerdict.Absent(" not in body:
        bad.append("R4 990 缺省 WORK 分支被改")
    return bad


def r5(root: Path) -> list[str]:
    src = read(root, MODES)
    bad = []
    if 'PREFIX = "[模式] "' not in src:
        bad.append("R5 [模式] 前缀被改")
    # render 是表达式函数（没有花括号），只取 = 之后那一行，不整文件扫
    m = re.search(r"fun render\(decision: ContentDecision\): String =\s*\n\s*(.+)", src)
    expr = m.group(1).strip() if m else ""
    if '"（来源："' not in expr or "decision.source.cn" not in expr:
        bad.append(f"R5 回执没有写出来源：{expr[:80]}")
    m = re.search(r"internal enum class ContentSource\(val cn: String\) \{(.*?)\n    ;", src, re.S)
    if not m:
        bad.append("R5 找不到 ContentSource 枚举段")
        return bad
    entries = re.findall(r'^\s+([A-Z_]+)\("([^"]*)"\)', m.group(1), re.M)
    if not entries:
        bad.append("R5 ContentSource 枚举为空")
    for name, cn in entries:
        if not cn.strip():
            bad.append(f"R5 来源 {name} 的 cn 为空（回执说不清证据）")
    if not any(name == "TEXT_MIXED" for name, _ in entries):
        bad.append("R5 缺 TEXT_MIXED 来源")
    return bad


def r6(root: Path) -> list[str]:
    bad = []
    prefixes = (
        "class ", "object ", "data class ", "enum class ", "interface ",
        "fun ", "val ", "var ", "const val ", "public ",
    )
    for line in read(root, MODES).splitlines():
        if not line or line[0].isspace() or line.startswith("//"):
            continue
        if line.startswith(prefixes) and not line.startswith(("internal ", "private ")):
            bad.append(f"R6 ContentModes.kt 有公开顶层声明：{line.strip()}")
    return bad


def r7(root: Path) -> list[str]:
    try:
        report = read(root, REPORT)
    except FileNotFoundError:
        return [f"R7 报告缺失：{REPORT}"]
    lines = report.splitlines()
    first = lines[0] if lines else ""
    return [] if first.startswith("DONE") else [f"R7 报告首行不是 DONE：{first[:60]}"]


CHECKS = [
    ("R1", r1), ("R2", r2), ("R3", r3), ("R4", r4),
    ("R5", r5), ("R6", r6), ("R7", r7),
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
    try:
        probe = subprocess.run(
            ["git", "rev-parse", "--verify", "--quiet", "origin/main"],
            cwd=root, capture_output=True, text=True,
        )
    except OSError as exc:
        return [f"R4.frozen git 不可用：{exc}"]
    if probe.returncode != 0:
        return []  # 不是真仓（或没有 origin/main）⇒ 跳过，不误判红
    for rel in FROZEN_990:
        cp = subprocess.run(
            ["git", "diff", "--quiet", "origin/main", "--", rel],
            cwd=root, capture_output=True, text=True,
        )
        if cp.returncode == 1:
            bad.append(f"R4.frozen 990 判定文件被改：{rel}")
        elif cp.returncode != 0:
            bad.append(f"R4.frozen git 读不动：{rel} {cp.stderr.strip()}")
    return bad


def copy_fixture(root: Path, dst: Path) -> None:
    for rel in (MODES, WMODE, REPORT):
        target = dst / rel
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(root / rel, target)


def mutate(root: Path, dst: Path, kind: str) -> None:
    copy_fixture(root, dst)
    p = dst / MODES
    w = dst / WMODE
    r = dst / REPORT
    modes = p.read_text(encoding="utf-8")
    wmode = w.read_text(encoding="utf-8")
    report = r.read_text(encoding="utf-8")
    if kind == "F1":
        old = ".filterNot { it.negated }"
        if old not in modes:
            raise ValueError("F1 锚点没命中")
        modes = modes.replace(old, ".filterNot { it.negated && false }", 1)
    elif kind == "F2":
        old = "            create && tool -> ContentDecision(ContentMode.WORK, ContentSource.TEXT_MIXED)\n"
        if old not in modes:
            raise ValueError("F2 锚点没命中")
        modes = modes.replace(old, "", 1)
    elif kind == "F3":
        body = function_body(modes, "fun resolve(")
        old = "        if (verdict is ModeVerdict.Present) return from990(verdict)\n"
        if old not in body:
            raise ValueError("F3 锚点没命中")
        new_body = body.replace(old, "", 1)
        new_body = new_body.replace(
            "        val byText = fromText(signals.text)",
            old + "        val byText = fromText(signals.text)",
            1,
        )
        modes = modes.replace(body, new_body, 1)
    elif kind == "F4":
        old = "sessionSetting != null -> ModeVerdict.Present(sessionSetting, ModeSource.SESSION_SETTING)"
        if old not in wmode:
            raise ValueError("F4 锚点没命中")
        wmode = wmode.replace(
            old,
            "sessionSetting != null -> ModeVerdict.Present(sessionSetting, ModeSource.CARD_DECLARATION)",
            1,
        )
    elif kind == "F5":
        old = 'PREFIX = "[模式] "'
        if old not in modes:
            raise ValueError("F5 锚点没命中")
        modes = modes.replace(old, 'PREFIX = "[模式]"', 1)
    elif kind == "V6":
        modes += "\npublic class Sneaky {\n}\n"
    elif kind == "V7":
        lines = report.splitlines()
        if not lines:
            raise ValueError("V7 报告是空文件")
        report = "NOTDONE\n" + "\n".join(lines[1:]) + "\n"
    else:
        raise ValueError("未知变异 " + kind)
    p.write_text(modes, encoding="utf-8")
    w.write_text(wmode, encoding="utf-8")
    r.write_text(report, encoding="utf-8")


EXPECT = {
    "F1": ["R1"],
    "F2": ["R2"],
    "F3": ["R3"],
    "F4": ["R4"],
    "F5": ["R5"],
    "V6": ["R6"],
    "V7": ["R7"],
}


def selftest(root: Path) -> int:
    clean = red_set(run(root))
    if clean:
        print("自检前提失败：干净产物先判红 " + str(clean), file=sys.stderr)
        return 1
    failures = []
    for kind, want in EXPECT.items():
        with tempfile.TemporaryDirectory(prefix="zd1188-mut-", dir="C:/tmp") as tmp:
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
    print("自检通过：F1–F5 + V6/V7 各红在点名判据且零冗余；干净产物 7 条全绿")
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
        print("1188 否定/多意图/保守回退：判红", file=sys.stderr)
        for p in problems:
            print("  × " + p, file=sys.stderr)
        return 1
    print("1188 否定/多意图/保守回退：R1–R7 七绿；990 三件逐字未改")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
