#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""docs-autoroute.py —— 文档自动收纳 + 相对链接完整性守卫（1482 批次起）。

谁在跑
    .github/workflows/docs-autoroute.yml 在每次推送到 main（改到 docs/** 或根级 .md/.html）后执行：
      ① --selftest（夹具自测，不碰仓库）
      ② --check-links（链接基线报告，存量断链如实列出）
      ③ --apply（真搬；搬前做「移动前 vs 移动后」链接模拟，会引入新断链的移动整批拦截，exit 1）
      ④ 提交回 main 后在同一 workflow 内复验：--selftest + --check-links + 文档账本门禁
        （GITHUB_TOKEN 的 push 不触发其它 workflow ⇒ 复验必须就地做，不引入循环触发）。

自动收纳（只搬「一眼能定类」的：src = docs/ 根的直接子文件 + 仓根的直接子文件；子目录不管）：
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

链接完整性（1482 新增，纯标准库）：
    扫描范围：docs/** 的 .md/.html ＋ 仓根直接子级的 .md/.html。
    识别形态：Markdown 行内链接 `[t](u)`、图片 `![alt](u)`、引用式「定义行 `[l]: u` ＋
    显式两段式使用 `[t][l]`」、HTML `href="…"` / `src="…"`。
    跳过规则：`http(s)://` 等含 `://` 的外部 URL、`mailto:`/`tel:`/`data:`、以 `#` 开头的
    纯锚点、空目标——都计进报告的跳过计数，不算断链。
    解析规则：目标先剥掉 `#fragment` / `?query`；以 `/` 开头按仓根解析，否则按所在文件
    目录解析（`..` 用 normpath 归一）；解析后目标不存在＝断链。
    已知不扫：``` / ~~~ 围栏代码块内的示例链接（防报告正文里的写法示范误报）；
    `[label]` 单括号简写引用（防脚注/TODO 误报）；尖括号裸自动链接。
    已知局限（如实记录，不冒充全覆盖）：`[![徽章](图)](链)` 只解析到内层图目标；
    行内代码 span 里的链接不豁免；尖括号包裹的含空格路径不解析。

    移动模拟（fail-closed）：对每个候选移动计算「移动前 vs 移动后」的解析结果——
      - 被搬文件自己的相对链接：基准目录变了，搬后解析不到＝新断链（cause=moved-file）；
      - 其它文件的链接解析到被搬走的旧路径：搬后就没了＝新断链（cause=referer）；
      - 搬前就断的链接＝存量断链，只进基线清单，不拦截、不整改、不掩盖。
    只要有任一移动会引入新断链：本次搬运**整批拦截**（一个都不搬），打印每条
    「源文件:行、链接、原目标、搬后目标」，--apply 时另发 ::error 并 exit 1。
    本脚本绝不重写文档链接；个别移动如需最小链接修正由人工按打印明细处理。

用法：
    python3 tools/docs-autoroute.py                        # 干跑：只打印「将搬」＋会拦的断链
    python3 tools/docs-autoroute.py --apply                # 真搬（搬前断链模拟；有新断链 exit 1 不搬）
    python3 tools/docs-autoroute.py --check-links          # 只扫链接：存量断链基线清单＋计数（只读，exit 0）
    python3 tools/docs-autoroute.py --check-links --apply  # 基线报告 ＋ 搬前模拟 ＋ 真搬
    python3 tools/docs-autoroute.py --selftest             # 内置夹具自测（临时目录，不碰仓库）

dry-run（不带 --apply）只读不写：不改任何文件、不建任何目录。
"""
from __future__ import annotations

import argparse
import os
import re
import subprocess
import sys
import tempfile
from pathlib import Path
from typing import NamedTuple

ROOT = Path(__file__).resolve().parent.parent
KEEP_REL = "tools/docs-autoroute-keep.txt"
REF_ROOTS = ["app", "tools", ".github", "README.md", "AGENTS.md", "CLAUDE.md",
             "CONTRIBUTING.md", "PROVENANCE.md"]
# 这些名字形态是指南/索引，不是报告，永远不按「含交付/对账/回改」来收。
NOT_REPORTS = {"README.md", "交付自查三步.md"}
FACT_NAME = {"farmwork-hours.md", "strength-budget.md"}
REPORT_RE = re.compile(r"交付|对账|回改")

# ---------- 1482 新增：相对链接扫描 ----------

DOC_SUFFIXES = {".md", ".html"}
# 行内链接与图片：[text](target) / ![alt](target)（title 一起吞掉）
INLINE_LINK_RE = re.compile(r"\[([^\]]*)\]\(\s*<?([^)\s>]*)>?[^)]*\)")
# 引用式定义行：`[label]: target`（只认行首至多 3 空格的真正义行）
REF_DEF_RE = re.compile(r"^\s{0,3}\[([^\]]+)\]:\s*<?([^\s>]+)>?")
# 引用式显式两段式使用：`[text][label]` / `[label][]`（首段禁 ^ 防脚注）
REF_USE_RE = re.compile(r"\[([^\]^]+)\]\[([^\]]*)\]")
# HTML 链接/资源
HTML_LINK_RE = re.compile(r"(?:href|src)\s*=\s*[\"']([^\"']+)[\"']", re.I)
# 围栏代码块边界（``` 或 ~~~ 开头）：块内示例链接不扫
FENCE_RE = re.compile(r"^\s{0,3}(?:```|~~~)")


class LinkFinding(NamedTuple):
    """一条链接识别结果。file 以仓根为基准的绝对路径；resolved 为 None 表示非相对目标。"""
    file: Path
    line: int
    raw: str      # 链接目标原文（未剥 fragment）
    form: str     # inline | image | ref | html
    kind: str     # relative | external | anchor | empty
    resolved: Path | None
    broken: bool


def classify_target(target: str) -> str:
    """链接目标分类：external / anchor / empty / relative。"""
    t = target.strip()
    if not t:
        return "empty"
    if t.startswith("#"):
        return "anchor"
    low = t.lower()
    if "://" in t or low.startswith(("mailto:", "tel:", "data:")):
        return "external"
    return "relative"


def link_path_of(target: str) -> str | None:
    """相对目标剥掉 #fragment / ?query 后的路径部分；剥完为空（纯锚点）返回 None。"""
    t = target.strip().split("#", 1)[0].split("?", 1)[0].strip()
    return t or None


def resolve_link(src: Path, target: str, root: Path) -> Path | None:
    """按所在文件目录解析相对目标（以 / 开头按仓根）；normpath 归一 `..`。非相对目标返回 None。"""
    if classify_target(target) != "relative":
        return None
    p = link_path_of(target)
    if p is None:
        return None
    if p.startswith("/"):
        base, p = root, p.lstrip("/")
    else:
        base = src.parent
    return Path(os.path.normpath(str(base / p)))


def doc_files(root: Path) -> list[Path]:
    """扫描范围：docs/** 的 .md/.html ＋ 仓根直接子级 .md/.html。"""
    out: list[Path] = []
    docs = root / "docs"
    if docs.is_dir():
        out.extend(p for p in sorted(docs.rglob("*"))
                   if p.is_file() and p.suffix.lower() in DOC_SUFFIXES)
    if root.is_dir():
        out.extend(p for p in sorted(root.iterdir())
                   if p.is_file() and p.suffix.lower() in DOC_SUFFIXES)
    return out


def scan_links(root: Path) -> tuple[list[LinkFinding], dict[str, int]]:
    """扫描全部受管文档的链接。只读，不写盘。返回 (findings, counts)。"""
    findings: list[LinkFinding] = []
    counts = {"files": 0, "unreadable": 0, "total": 0, "external": 0,
              "anchor": 0, "empty": 0, "relative": 0, "broken": 0}
    for f in doc_files(root):
        counts["files"] += 1
        try:
            text = f.read_text(encoding="utf-8", errors="replace")
        except OSError:
            counts["unreadable"] += 1
            continue
        ref_defs: dict[str, str] = {}
        in_fence = False

        def emit(form: str, target: str) -> None:
            nonlocal findings
            counts["total"] += 1
            kind = classify_target(target)
            if kind != "relative":
                counts[kind] += 1
                return
            counts["relative"] += 1
            resolved = resolve_link(f, target, root)
            broken = resolved is None or not resolved.exists()
            if broken:
                counts["broken"] += 1
            findings.append(LinkFinding(f, emit_line, target, form, kind, resolved, broken))

        for lineno, line in enumerate(text.splitlines(), 1):
            if FENCE_RE.match(line):
                in_fence = not in_fence
                continue
            if in_fence:
                continue
            md = REF_DEF_RE.match(line)
            if md:
                ref_defs[md.group(1).strip().lower()] = md.group(2)
            emit_line = lineno  # emit 需要当前行号
            for hm in HTML_LINK_RE.finditer(line):
                emit("html", hm.group(1))
            for lm in INLINE_LINK_RE.finditer(line):
                form = "image" if lm.start() > 0 and line[lm.start() - 1] == "!" else "inline"
                emit(form, lm.group(2))
            for um in REF_USE_RE.finditer(line):
                label = (um.group(2) or um.group(1)).strip().lower()
                if label in ref_defs:
                    emit("ref", ref_defs[label])
    return findings, counts


def map_through_moves(p: Path, moved: dict[Path, Path]) -> Path:
    """p 若是被搬走的源路径，映射到其目的路径（链式兜底，防环上限 16）。"""
    for _ in range(16):
        nxt = moved.get(p)
        if nxt is None:
            return p
        p = nxt
    return p


def simulate_moves(root: Path, moves, findings: list[LinkFinding]):
    """对候选移动集合做「移动前 vs 移动后」解析模拟。纯计算，不改盘。

    返回 (new_breaks, baseline)：
      new_breaks —— 本次移动造成的新断链，每条 (finding, before:Path, after:Path|None, cause)；
                    cause = moved-file（被搬文件自己的相对链接基准变了）| referer（其它文件
                    链接解析到了被搬走的旧路径）。
      baseline   —— 搬前就断的存量断链（LinkFinding 列表），只报告不拦截。
    """
    moved = {src.resolve(): dst.resolve() for src, dst, _ in moves}
    moved_dsts = set(moved.values())
    new_breaks = []
    for fd in findings:
        if fd.kind != "relative" or fd.resolved is None:
            continue
        before_ok = fd.resolved.exists()
        after: Path | None
        if fd.file in moved:
            # 被搬文件自己的链接：基准目录换成目的目录再解析；解析结果落在同批其它
            # 被搬源上时映射到其目的路径（那一批确实会一起搬过去）。
            after = resolve_link(moved[fd.file], fd.raw, root)
            if after is not None:
                after = map_through_moves(after, moved)
            after_ok = after is not None and (after.exists() or after in moved_dsts)
        else:
            # 未搬文件的链接：基准不变；目标正是被搬走的旧路径 ⇒ 搬后就没了。
            if fd.resolved in moved:
                after, after_ok = moved[fd.resolved], False
            else:
                after, after_ok = fd.resolved, before_ok
        if before_ok and not after_ok:
            cause = "moved-file" if fd.file in moved else "referer"
            new_breaks.append((fd, fd.resolved, after, cause))
    baseline = [fd for fd in findings if fd.broken]
    return new_breaks, baseline


def plan_with_link_guard(root: Path, moves):
    """搬前断链守卫：任一移动会引入新断链 ⇒ 整批拦截（fail-closed）。

    返回 (safe_moves, blocked_moves, new_breaks)；不改盘。"""
    if not moves:
        return list(moves), [], []
    findings, _ = scan_links(root)
    new_breaks, _baseline = simulate_moves(root, moves, findings)
    if new_breaks:
        return [], list(moves), new_breaks
    return list(moves), [], []


def print_links_report(root: Path, findings, counts, title: str) -> None:
    print("[docs-autoroute] %s：扫描文件 %d（读不了 %d），链接共 %d"
          "（外部跳过 %d、纯锚点 %d、空 %d），相对目标 %d，断链 %d"
          % (title, counts["files"], counts["unreadable"], counts["total"],
             counts["external"], counts["anchor"], counts["empty"],
             counts["relative"], counts["broken"]))
    if counts["broken"]:
        for fd in findings:
            if fd.broken and fd.resolved is not None:
                print("[docs-autoroute]   存量断链 %s:%d [%s] (%s) → %s 不存在"
                      % (fd.file.relative_to(root).as_posix(), fd.line, fd.form,
                         fd.raw, fd.resolved.as_posix()))


# ---------- 自动收纳（原有逻辑，未改动语义） ----------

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


# ---------- 自测（纯临时目录，不碰仓库） ----------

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
    rc = selftest_links()
    if rc:
        return rc
    print("[docs-autoroute] selftest PASS")
    return 0


def selftest_links() -> int:
    """1482 新增：链接扫描与移动断链守卫的行为自测（临时目录，不碰仓库）。"""
    # ---- 夹具一：链接解析（能解析 / 坏链 / 外部锚点跳过 / 图片 / 引用式 / HTML / 围栏） ----
    with tempfile.TemporaryDirectory(prefix="zd-autoroute-links-") as td:
        root = Path(td)
        (root / "docs/img").mkdir(parents=True)
        (root / "docs/b.md").write_text("ok\n", encoding="utf-8")
        (root / "docs/img/p.png").write_bytes(b"png")
        (root / "docs/A.md").write_text(
            "[t](b.md)\n"
            "![i](img/p.png)\n"
            "[e](https://a.b/c)\n"
            "[a](#sec)\n"
            "[m](mailto:x@y.z)\n"
            "[r2](/docs/b.md)\n"
            "[d2]: b.md\n"
            "[u2][d2]\n"
            "[bad](missing.md)\n"
            "```markdown 示例（围栏内不算）：\n"
            "[fenced-bad](no-such-fenced.md)\n"
            "```\n",
            encoding="utf-8")
        (root / "docs/page.html").write_text(
            '<a href="b.md">x</a>\n'
            '<img src="img/p.png">\n'
            '<a href="https://ext.example/">e</a>\n'
            '<a href="#top">a</a>\n'
            '<a href="gone.md">g</a>\n',
            encoding="utf-8")
        findings, counts = scan_links(root)
        broken = {(fd.file.name, fd.line, fd.raw) for fd in findings if fd.broken}
        expect_broken = {("A.md", 9, "missing.md"), ("page.html", 5, "gone.md")}
        if broken != expect_broken:
            print("FAIL: links broken mismatch")
            print("  got   ", sorted(broken))
            print("  expect", sorted(expect_broken))
            return 1
        if counts["external"] != 3 or counts["anchor"] != 2 or counts["empty"] != 0:
            print("FAIL: skip counts", counts)
            return 1
        if counts["total"] != 13 or counts["relative"] != 8:
            print("FAIL: total counts", counts)
            return 1
        forms = {fd.form for fd in findings}
        if forms != {"inline", "image", "ref", "html"}:
            print("FAIL: forms", forms)
            return 1
        # 引用式使用解析到定义目标 b.md；根相对 /docs/b.md 也解析到同一文件
        ref_ok = any(fd.form == "ref" and fd.resolved is not None
                     and fd.resolved.name == "b.md" and not fd.broken for fd in findings)
        rootrel_ok = any(fd.raw == "/docs/b.md" and fd.resolved is not None
                         and fd.resolved == (root / "docs" / "b.md") for fd in findings)
        if not (ref_ok and rootrel_ok):
            print("FAIL: ref/root-relative resolution", ref_ok, rootrel_ok)
            return 1
        if any(fd.raw == "no-such-fenced.md" for fd in findings):
            print("FAIL: fenced example was scanned")
            return 1
    # ---- 夹具二：移动断链守卫（正例拦截 / 反例放行 / 存量不拦） ----
    with tempfile.TemporaryDirectory(prefix="zd-autoroute-guard-") as td:
        root = Path(td)
        (root / "docs/批次报告").mkdir(parents=True)
        (root / "docs/sibling.md").write_text("s\n", encoding="utf-8")
        (root / "docs/X-交付-2027-01-01.md").write_text(
            "[s](sibling.md)\n", encoding="utf-8")
        (root / "docs/批次报告/R-ref.md").write_text(
            "[x](../X-交付-2027-01-01.md)\n", encoding="utf-8")
        (root / "docs/Z1-交付-2027-01-03.md").write_text(
            "[z](Z2-交付-2027-01-02.md)\n", encoding="utf-8")
        (root / "docs/Z2-交付-2027-01-02.md").write_text("z\n", encoding="utf-8")
        (root / "docs/K-普通.md").write_text("[k](missing-baseline.md)\n", encoding="utf-8")
        keep: set[str] = set()
        is_ref = lambda n: False
        moves, _skips = build_plan(root, keep=keep, is_ref=is_ref)
        got_names = sorted(s.name for s, _, _ in moves)
        if got_names != sorted(["X-交付-2027-01-01.md", "Z1-交付-2027-01-03.md",
                                "Z2-交付-2027-01-02.md"]):
            print("FAIL: guard candidates", got_names)
            return 1
        safe, blocked, new_breaks = plan_with_link_guard(root, moves)
        # 正例：X 被搬后自己的 [s](sibling.md) 断（moved-file），R-ref.md 的 ../X-… 也断（referer）
        # ⇒ 整批 fail-closed：blocked = 全部候选（X/Z1/Z2），safe 为空，一个都不搬。
        if safe or not blocked or [s.name for s, _, _ in blocked] != [
                "X-交付-2027-01-01.md", "Z1-交付-2027-01-03.md", "Z2-交付-2027-01-02.md"]:
            print("FAIL: guard did not block all",
                  [s.name for s, _, _ in blocked], [s.name for s, _, _ in safe])
            return 1
        causes = sorted(c for _, _, _, c in new_breaks)
        if causes != ["moved-file", "referer"]:
            print("FAIL: break causes", causes)
            return 1
        mv = [e for e in new_breaks if e[3] == "moved-file"]
        rf = [e for e in new_breaks if e[3] == "referer"]
        if not (len(mv) == 1 and len(rf) == 1):
            print("FAIL: break count", len(mv), len(rf))
            return 1
        fd0, before0, after0, _ = mv[0]
        if not (fd0.file.name == "X-交付-2027-01-01.md" and fd0.line == 1
                and fd0.raw == "sibling.md" and before0.name == "sibling.md"
                and after0 is not None and after0.as_posix().endswith("批次报告/sibling.md")):
            print("FAIL: moved-file break detail", fd0, before0, after0)
            return 1
        fd1, _before1, after1, _ = rf[0]
        if not (fd1.file.name == "R-ref.md" and fd1.line == 1
                and fd1.raw == "../X-交付-2027-01-01.md"
                and after1 is not None and after1.as_posix().endswith("批次报告/X-交付-2027-01-01.md")):
            print("FAIL: referer break detail", fd1, after1)
            return 1
        if not (root / "docs/X-交付-2027-01-01.md").is_file():
            print("FAIL: guard wrote to disk")
            return 1
        # 反例：只搬 Z1+Z2（相对链接跟着一起搬进同一目录）⇒ 不新增断链，放行。
        z_moves = [(s, d, c) for s, d, c in moves if s.name.startswith("Z")]
        z_findings, _ = scan_links(root)
        z_breaks, z_baseline = simulate_moves(root, z_moves, z_findings)
        if z_breaks:
            print("FAIL: co-move broke links", [(f.raw, f.line) for f, _, _, _ in z_breaks])
            return 1
        # 存量断链（K-普通.md → missing-baseline.md）只进基线，不拦截。
        if [f.raw for f in z_baseline] != ["missing-baseline.md"]:
            print("FAIL: baseline list", [f.raw for f in z_baseline])
            return 1
        # 存量断链不拦截：把 X 也排除后（只当 Z 对候选），guard 放行。
        safe2, blocked2, nb2 = plan_with_link_guard(root, z_moves)
        if not safe2 or blocked2 or nb2:
            print("FAIL: baseline broke the guard", blocked2, nb2)
            return 1
    print("[docs-autoroute] links selftest PASS（解析/坏链/外部锚点/图片/引用式/HTML/围栏/"
          "moved-file+referer 拦截/同搬放行/存量不拦）")
    return 0


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--apply", action="store_true", help="真搬（默认干跑；搬前做断链模拟）")
    ap.add_argument("--selftest", action="store_true")
    ap.add_argument("--check-links", action="store_true",
                    help="扫描相对链接并报告存量断链基线（只读，exit 0；与 --apply 同用时先报告再模拟）")
    args = ap.parse_args()
    if args.selftest:
        return selftest()
    if args.check_links:
        findings, counts = scan_links(ROOT)
        print_links_report(ROOT, findings, counts, "链接基线（现状/搬前）")
    moves, skips = build_plan(ROOT)
    blocked = []
    if moves:
        moves, blocked, new_breaks = plan_with_link_guard(ROOT, moves)
        for fd, before, after, cause in new_breaks:
            msg = ("断链拦截[%s] %s:%d 链接(%s) 原目标 %s → 搬后 %s 不存在"
                   % (cause, fd.file.relative_to(ROOT).as_posix(), fd.line, fd.raw,
                      before.as_posix(), after.as_posix() if after is not None else "?"))
            print("[docs-autoroute] " + msg)
            if args.apply:
                print("::error title=docs-autoroute 新断链拦截::%s" % msg)
        if blocked:
            print("[docs-autoroute] 有 %d 条移动会引入新断链 ⇒ 本次%s整批拦截（fail-closed，未搬任何文件）"
                  % (len(blocked), "搬运" if args.apply else "干跑"))
    for src, dst, _ in moves:
        rel = src.relative_to(ROOT).as_posix()
        print("[docs-autoroute] %s %s -> %s" % ("搬" if args.apply else "将搬", rel,
                                              dst.relative_to(ROOT).as_posix()))
    for src, why in skips:
        if args.apply and why == "target-exists":
            print("::warning title=docs-autoroute 目标已存在::%s 未搬：%s 已有同名文件（不覆盖，请人工处理）"
                  % (src.relative_to(ROOT).as_posix(), why))
    if args.apply and blocked:
        return 1
    if args.apply and moves:
        apply_moves(moves)
    if not moves and not blocked:
        print("[docs-autoroute] 无需收纳")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
