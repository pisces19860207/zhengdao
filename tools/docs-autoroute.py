#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""docs-autoroute.py —— 文档自动收纳：把放错位置的文档搬回既定分类（2026-12-23 收纳后的守卫）。

谁在跑
    .github/workflows/docs-autoroute.yml 在每次推送到 main（改到 docs/** 或根级 .md/.html）后执行
    `python3 tools/docs-autoroute.py --apply`，有搬运就以 github-actions[bot] 提交回 main。

只搬「一眼能定类」的（src = docs/ 根的直接子文件 + 仓根的直接子文件；子目录不管）：
    交付/对账/回改报告（*交付* / *对账* / *回改*） → docs/批次报告/
    派工单-*.md                                    → docs/派工单/
    写法令细则-*.md                                → docs/写法令/
    *-facts.md、制度事实表*、事实账索引*、farmwork-hours.md、strength-budget.md → docs/事实账/
    UI*、*高保真*.html                             → docs/ui/
    交付自查三步.md / README.md 等指南不搬（显式排除）。

不搬「被钉住」的：
  - 名字在 app/ tools/ .github/ README.md/ AGENTS.md/ CLAUDE.md/ CONTRIBUTING.md/ PROVENANCE.md 里
    以 `docs/<名>` 出现过（机检锚点、被测试字面引用的文档）；或
  - 列在 tools/docs-autoroute-keep.txt（动态拼路径、grep 不到的旧名标本，如 1222-交付-2026-12-07.md）。
目标已有同名文件：不覆盖，跳过并打印警告（交给人处理；绝不吞内容）。

用法：
    python3 tools/docs-autoroute.py            # 干跑：只打印「将搬」
    python3 tools/docs-autoroute.py --apply    # 真搬（改名；由调用方 git add/commit）
    python3 tools/docs-autoroute.py --selftest # 内置夹具自测（临时目录，不碰仓库）
"""
from __future__ import annotations

import argparse
import re
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
KEEP_REL = "tools/docs-autoroute-keep.txt"
REF_ROOTS = ["app", "tools", ".github", "README.md", "AGENTS.md", "CLAUDE.md",
             "CONTRIBUTING.md", "PROVENANCE.md"]
# 这些名字形态是指南/索引，不是报告，永远不按「含交付/对账/回改」来收。
NOT_REPORTS = {"README.md", "交付自查三步.md"}
FACT_NAME = {"farmwork-hours.md", "strength-budget.md"}
REPORT_RE = re.compile(r"交付|对账|回改")


def classify(name: str) -> str | None:
    """按文件名定类，返回目标目录（相对仓根），不可定类返回 None。"""
    if name in NOT_REPORTS:
        return None
    if not (name.endswith(".md") or name.endswith(".html")):
        return None
    if name.startswith("派工单-"):
        return "docs/派工单"
    if name.startswith("写法令细则"):
        return "docs/写法令"
    if (name.endswith("-facts.md") or name.startswith("制度事实表")
            or name.startswith("事实账索引") or name in FACT_NAME):
        return "docs/事实账"
    if name.startswith("UI") or ("高保真" in name and name.endswith(".html")):
        return "docs/ui"
    if REPORT_RE.search(name):
        return "docs/批次报告"
    return None


def load_keep(root: Path) -> set[str]:
    p = root / KEEP_REL
    out: set[str] = set()
    if not p.is_file():
        return out
    for line in p.read_text(encoding="utf-8").splitlines():
        s = line.strip()
        if s and not s.startswith("#"):
            out.add(s)
    return out


def referenced(root: Path, name: str) -> bool:
    """仓库里非 docs 的受管文本有没有字面写过 docs/<name>（用了就是锚点，别搬）。"""
    r = subprocess.run(
        ["git", "grep", "-q", "-F", "docs/" + name, "--", *REF_ROOTS],
        cwd=str(root), capture_output=True,
    )
    return r.returncode == 0


def candidates(root: Path):
    """(源文件, 目的文件, 类别目录) 列表。只看 docs/ 根与仓根的直接子文件。"""
    out = []
    for base in (root / "docs", root):
        if not base.is_dir():
            continue
        for p in sorted(base.iterdir()):
            if not p.is_file():
                continue
            cat = classify(p.name)
            if cat is None:
                continue
            out.append((p, root / cat / p.name, cat))
    return out


def build_plan(root: Path, keep: set[str] | None = None, is_ref=None):
    """返回 (moves, skips)；不写盘。is_ref 可注入（自测用）。"""
    if keep is None:
        keep = load_keep(root)
    if is_ref is None:
        is_ref = lambda n: referenced(root, n)
    moves, skips = [], []
    for src, dst, cat in candidates(root):
        if src.name in keep:
            skips.append((src, "keep"))
        elif is_ref(src.name):
            skips.append((src, "referenced"))
        elif dst.exists():
            skips.append((src, "target-exists"))
        else:
            moves.append((src, dst, cat))
    return moves, skips


def apply_moves(moves) -> None:
    for src, dst, _ in moves:
        dst.parent.mkdir(parents=True, exist_ok=True)
        src.rename(dst)


def selftest() -> int:
    with tempfile.TemporaryDirectory(prefix="zd-autoroute-") as td:
        root = Path(td)
        (root / "docs").mkdir()
        names = {
            "docs/9001-测试-交付-2026-12-23.md": "docs/批次报告",
            "docs/派工单-9001-测试.md": "docs/派工单",
            "docs/写法令细则-N9.md": "docs/写法令",
            "docs/测试-facts.md": "docs/事实账",
            "docs/制度事实表-测试.md": "docs/事实账",
            "docs/UI测试规范.md": "docs/ui",
            "docs/9002-悬浮卡-高保真-2026-12-23.html": "docs/ui",
            "9003-仓根-交付-2026-12-23.md": "docs/批次报告",
        }
        for rel, _ in names.items():
            (root / rel).write_text("x\n", encoding="utf-8")
        # 不搬的：锚点 / keep / 已存在同名 / 指南
        (root / "docs/锚点.md").write_text("x\n", encoding="utf-8")
        (root / "docs/1222-交付-2026-12-07.md").write_text("x\n", encoding="utf-8")
        (root / "docs/批次报告/999-交付-2026-01-01.md").parent.mkdir(parents=True)
        (root / "docs/批次报告/999-交付-2026-01-01.md").write_text("old\n", encoding="utf-8")
        (root / "docs/999-交付-2026-01-01.md").write_text("new\n", encoding="utf-8")
        (root / "docs/交付自查三步.md").write_text("x\n", encoding="utf-8")
        (root / "docs/README.md").write_text("x\n", encoding="utf-8")
        keep = {"1222-交付-2026-12-07.md"}
        moves, skips = build_plan(root, keep=keep, is_ref=lambda n: n == "锚点.md")
        got = {str(s.relative_to(root).as_posix()): str(d.relative_to(root).as_posix()) for s, d, _ in moves}
        expect = {k: v + "/" + Path(k).name for k, v in names.items()}
        if got != expect:
            print("FAIL: moved mismatch")
            print(" got   ", sorted(got.items()))
            print(" expect", sorted(expect.items()))
            return 1
        # skips 只记录「本来会被搬、但被拦下」的：keep 的 1222 与目标碰撞的 999；
        # 锚点.md/README.md/交付自查三步.md 是 classify=None（不算候选），只验证没被搬。
        skip_names = sorted(s.name for s, _ in skips)
        if skip_names != sorted(["1222-交付-2026-12-07.md", "999-交付-2026-01-01.md"]):
            print("FAIL: skips", skip_names)
            return 1
        for n in ("锚点.md", "README.md", "交付自查三步.md"):
            if not (root / "docs" / n).is_file():
                print("FAIL: 不该搬的没了", n)
                return 1
        apply_moves(moves)
        # 目的存在；碰撞那份源还在、目的没被改
        if not (root / "docs/批次报告/9001-测试-交付-2026-12-23.md").is_file():
            print("FAIL: not moved")
            return 1
        if (root / "docs/批次报告/999-交付-2026-01-01.md").read_text(encoding="utf-8") != "old\n":
            print("FAIL: collision overwrote target")
            return 1
        if not (root / "docs/999-交付-2026-01-01.md").is_file():
            print("FAIL: collision source removed")
            return 1
        # 幂等：第二遍没有可搬的
        moves2, _ = build_plan(root, keep=keep, is_ref=lambda n: n == "锚点.md")
        if moves2:
            print("FAIL: not idempotent", [s.name for s, _, _ in moves2])
            return 1
    print("[docs-autoroute] selftest PASS")
    return 0


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--apply", action="store_true", help="真搬（默认干跑）")
    ap.add_argument("--selftest", action="store_true")
    args = ap.parse_args()
    if args.selftest:
        return selftest()
    moves, skips = build_plan(ROOT)
    for src, dst, _ in moves:
        rel = src.relative_to(ROOT).as_posix()
        print("[docs-autoroute] %s %s -> %s" % ("搬" if args.apply else "将搬", rel,
                                              dst.relative_to(ROOT).as_posix()))
    for src, why in skips:
        if args.apply and why == "target-exists":
            print("::warning title=docs-autoroute 目标已存在::%s 未搬：%s 已有同名文件（不覆盖，请人工处理）"
                  % (src.relative_to(ROOT).as_posix(), why))
    if args.apply and moves:
        apply_moves(moves)
    if not moves:
        print("[docs-autoroute] 无需收纳")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
