#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""1041 · 261 终端死链收尾销单门禁（纯文档，零构建）。

判据（机器可复算，不认「看起来」）：
  T1 每条结论都有证据：裁定块字段齐全；COVER_SHA / WORK_SHA 是活提交且
     merge-base 在 origin/main 链上；grep 读数按派工单原命令现场重跑对拍；
     分支名必须能在所引报告的指定行逐字找到（防编名）。
  T2 不许空口「已覆盖」：判① 时 COVER_SHA / COVER_TITLE / MERGE_SHA / WORK_SHA /
     GREP_* / ADJUD_SRC 全部必填，且标题与 git 提交原文逐字相等。
  T3 判「确未合」(②) 时必给分支名 + 9 位短号 + 合并风险；判① 不适用。
  T5 交付报告首行 = DONE · <9位短号> · <HEAD 提交标题原文>。

  V1 删证据（任一字段缺失/读数对不上）→ RED
  V2 编分支名（BRANCH 不在 BRANCH_SRC 指定行里）→ RED
  V3 动代码（出现非 docs/ 非本批 tools 脚本的改动）→ RED

用法：
  python tools/check-deadlink-1041.py [--repo DIR] [--doc PATH] [--report PATH]

失败码前缀精确：T0 / T1:<key> / T2:<key> / T3:<key> / T5 / V2 / V3 / GREP:<sym>
"""
from __future__ import annotations

import argparse
import re
import subprocess
import sys
from pathlib import Path

BLOCK_RE = re.compile(
    r"<!--\s*1041-VERDICT-BEGIN\s*-->(.*?)<!--\s*1041-VERDICT-END\s*-->", re.S
)
REQUIRED = [
    "VERDICT", "COVER_SHA", "COVER_TITLE", "MERGE_SHA", "WORK_SHA",
    "GREP_SCOPE", "GREP_OPEN", "GREP_START", "GREP_VIEW",
    "BRANCH", "BRANCH_SRC", "ADJUD_SRC",
]
SYMS = [("openTerminal", "GREP_OPEN"), ("startInTerminal", "GREP_START"),
        ("TerminalView", "GREP_VIEW")]
ALLOWED_PATHS = {
    "docs/1041-261销单裁定.md",
    "tools/check-deadlink-1041.py",
    "tools/mutate-deadlink-1041.py",
}


def git(repo: Path, *args: str):
    # core.quotepath=false：中文路径在 porcelain 输出里不能被转义成
    # "\351\224..."，否则 docs/ 白名单判不出来（假红）。
    p = subprocess.run(["git", "-C", str(repo), "-c", "core.quotepath=false", *args],
                       capture_output=True, text=True, errors="replace")
    return p.returncode, p.stdout.strip(), p.stderr.strip()


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--repo", default=str(Path(__file__).resolve().parent.parent))
    ap.add_argument("--doc", default=None)
    ap.add_argument("--report", default=None)
    a = ap.parse_args()
    repo = Path(a.repo).resolve()
    doc = Path(a.doc).resolve() if a.doc else repo / "docs" / "1041-261销单裁定.md"
    report = Path(a.report).resolve() if a.report else repo.parent / "zhengdao" / "证道设计报告" / "1041-261收尾-交付-2026-12-01.md"

    fails: list[str] = []
    ok: list[str] = []

    def bad(code: str) -> None:
        fails.append(code)

    # ---- T0 裁定块 ----
    text = doc.read_text(encoding="utf-8") if doc.exists() else ""
    m = BLOCK_RE.search(text)
    if not m:
        bad("T0:no-verdict-block")
        return report_out(fails, ok)
    f: dict[str, str] = {}
    for line in m.group(1).splitlines():
        line = line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        k, v = line.split("=", 1)
        f[k.strip()] = v.strip()

    # ---- T1 字段齐全 ----
    for k in REQUIRED:
        if not f.get(k):
            bad(f"T1:{k}:missing-evidence")
    if f.get("VERDICT") not in {"①", "②", "③"}:
        bad("T1:VERDICT:not-in-{①②③}")
    if fails:
        return report_out(fails, ok)
    ok.append("T1:fields=" + str(len(REQUIRED)))

    verdict = f["VERDICT"]

    # ---- V3 范围：只 docs / 本批 tools 脚本 ----
    rc, changed, _ = git(repo, "status", "--porcelain")
    rc2, committed, _ = git(repo, "diff", "--name-only", "origin/main...HEAD")
    paths = set()
    for line in changed.splitlines():
        # porcelain 两列状态（如 " M x"、"?? x"）；git() 的 strip 会吃掉首列空格，
        # 故按「跳过前两个状态字符再 lstrip」取路径，兼容两种形态。
        if len(line) > 2:
            paths.add(line[2:].lstrip())
    paths.update(x for x in committed.splitlines() if x.strip())
    for p in sorted(paths):
        if p not in ALLOWED_PATHS:
            bad("V3:code-or-out-of-scope:" + p)
    if not any(x.startswith("V3:") for x in fails):
        ok.append("V3:changed=" + ",".join(sorted(paths)) if paths else "V3:clean")

    # ---- SHA 真实性 + 祖先链 ----
    for key in ("COVER_SHA", "WORK_SHA", "MERGE_SHA"):
        sha = f.get(key, "")
        if not re.fullmatch(r"[0-9a-f]{9,40}", sha):
            bad(f"T1:{key}:not-a-short-sha")
            continue
        c, _, _ = git(repo, "cat-file", "-e", sha + "^{commit}")
        if c != 0:
            bad(f"T1:{key}:object-not-commit")
            continue
        c, _, _ = git(repo, "merge-base", "--is-ancestor", sha, "origin/main")
        if c != 0:
            bad(f"T1:{key}:not-ancestor-of-origin/main")

    # ---- T2 判① 必须硬证据，不认空口「看起来已覆盖」 ----
    if verdict == "①":
        c, title, _ = git(repo, "show", "-s", "--format=%s", f["COVER_SHA"])
        if c != 0 or title != f["COVER_TITLE"]:
            bad("T2:COVER_TITLE:mismatch-with-git")
        scope = f["GREP_SCOPE"]
        for sym, key in SYMS:
            c, out, _ = git(repo, "grep", "-o", sym, "origin/main", "--", scope)
            n = len(out.splitlines()) if c == 0 else 0
            if str(n) != f[key]:
                bad(f"GREP:{sym}:claim={f[key]}:actual={n}")
        src, line_no = split_src(f["ADJUD_SRC"])
        body = read_src_line(repo, src, line_no)
        if "261" not in body or "已合入 main" not in body:
            bad("T2:ADJUD_SRC:line-does-not-carry-261-verdict")

    # ---- T3 判② 必给分支名 + 短号 + 合并风险 ----
    if verdict == "②":
        for key in ("BRANCH", "WORK_SHA", "MERGE_RISK"):
            if not f.get(key):
                bad(f"T3:{key}:required-for-verdict-2")
    elif verdict == "①":
        # 判① 分支名仍须可溯源（V2 防线）
        pass

    # ---- V2 分支名必须逐字在所引报告指定行 ----
    src, line_no = split_src(f.get("BRANCH_SRC", ""))
    body = read_src_line(repo, src, line_no)
    if not body or f["BRANCH"] not in body:
        bad("V2:branch-name-not-found-at-cited-line")

    # ---- T5 报告首行 ----
    if not report.exists():
        bad("T5:report-missing")
    else:
        first = report.read_text(encoding="utf-8").splitlines()[0] if report.read_text(encoding="utf-8").splitlines() else ""
        c, head_sha, _ = git(repo, "rev-parse", "--short=9", "HEAD")
        c2, head_title, _ = git(repo, "show", "-s", "--format=%s", "HEAD")
        expect = f"DONE · {head_sha} · {head_title}"
        if first != expect:
            bad("T5:first-line-mismatch")
        else:
            ok.append("T5:first-line=HEAD")

    if not fails:
        ok.append("T1/T2/T3:verdict=" + verdict)
    return report_out(fails, ok)


def split_src(s: str):
    if ":" in s:
        p, n = s.rsplit(":", 1)
        if n.isdigit():
            return p, int(n)
    return s, 0


def read_src_line(repo: Path, src: str, n: int) -> str:
    """读证据行。允许本树内相对路径，或 ../zhengdao/... 指向主仓的只读报告。
    一律拒绝越出工作区根的路径。"""
    if not src or n <= 0:
        return ""
    root = repo.parent  # 工作区根：AndroidStudioProjects
    p = (repo / src).resolve()
    if not p.exists() or root not in p.parents:
        return ""
    lines = p.read_text(encoding="utf-8", errors="replace").splitlines()
    return lines[n - 1] if n <= len(lines) else ""


def report_out(fails: list[str], ok: list[str]) -> int:
    for x in ok:
        print("PASS " + x)
    for x in fails:
        print("FAIL " + x)
    print(f"RESULT: {'GREEN' if not fails else 'RED'}  pass={len(ok)} fail={len(fails)}")
    return 0 if not fails else 1


if __name__ == "__main__":
    sys.exit(main())
