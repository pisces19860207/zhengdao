#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""1195 批判据闸：R1-R7 + F1-F3 合成负例自检。真扫磁盘，不跑 Gradle。

真跑：python tools/check-season-terrain-1195.py --root <树>
夹具：--selftest（默认随真跑一起执行；只在内存里改字符串，不写盘）

判据只查点名文件的目标段，不整仓扫；敏感词用 \\uXXXX 构造，避免判据脚本自身被 grep 反咬。
"""
from __future__ import annotations

import argparse
import re
import subprocess
import sys
from pathlib import Path

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(errors="replace")

DOC = "docs/物候与地形口径-1195.md"
REPORT = "docs/批次报告/1195-交付-2026-12-06.md"
SEASON_DIR = "app/src/main/java/com/example/zhengdao/baopu/state/season/"
TERRAIN_DIR = "app/src/main/java/com/example/zhengdao/baopu/state/terrain/"
SEASON_FILES = [SEASON_DIR + "SeasonGrades.kt", SEASON_DIR + "PhenologyCatalog.kt"]
TERRAIN_FILES = [TERRAIN_DIR + "TerrainGrades.kt", TERRAIN_DIR + "TerrainCatalog.kt"]
ALL_SRC = SEASON_FILES + TERRAIN_FILES
R4_FILES = [DOC, REPORT] + ALL_SRC

ANCHORS = ["\u6625\u8015", "\u53cc\u62a2", "\u79cb\u6536", "\u51ac\u95f2"]  # 春耕/双抢/秋收/冬闲
REGIONS = {"\u5357\u7a3b", "\u5317\u65f1", "\u7267\u533a", "\u5176\u4ed6"}  # 南稻/北旱/牧区/其他

# 全国口径表述（禁用）；用转义构造，脚本自身不携带可读敏感词。
# 前面加否定排除，"不是全国统一"这类否定句不算越界。
_NATIONAL_CLAIM = [
    "(?<![不非未])\u662f\u5168\u56fd", "(?<![不非未])\u5168\u56fd\u7edf\u4e00",
    "(?<![不非未])\u5168\u56fd\u901a\u7528", "(?<![不非未])\u5168\u56fd\u901a\u884c",
]
P_NATIONAL = re.compile(
    "(?:" + "|".join(ANCHORS + ["\u7269\u5019\u951a"]) + ").{0,12}(?:" + "|".join(_NATIONAL_CLAIM) + ")"
    + "|(?:" + "|".join(_NATIONAL_CLAIM) + ").{0,12}(?:" + "|".join(ANCHORS + ["\u7269\u5019\u951a"]) + ")"
)
# 「季节/Season 已接入场景」类禁写表述。
P_CONNECTED = re.compile(
    "(\u5b63\u8282|Season).{0,4}(\u5df2\u63a5\u5165|\u5df2\u63a5|\u63a5\u5165\u4e86).{0,6}"
    "(\u573a\u666f|657|\u573a\u666f\u751f\u6210)"
)
# 地形给结论的三类越界写法：地形决定传声/通行、地形必阻隔、地形⇒结论。
P_DECIDE = re.compile(
    "\u5730\u5f62(?!\u4e0d|\u975e|\u672a|\u4e0d\u80fd|\u5e76\u975e|\u4e0d\u5355\u72ec)"
    ".{0,6}\u51b3\u5b9a.{0,4}(\u4f20\u58f0|\u901a\u884c)"
)
P_CERTAIN = re.compile(
    "(\u5c71\u5730|\u5730\u5f62).{0,4}(\u5fc5\u7136|\u5fc5\u5b9a|\u4e00\u5b9a)"
    ".{0,4}(\u963b\u9694|\u4e0d\u901a|\u65e0\u6cd5\u901a\u884c)"
)
P_ARROW = re.compile("\u5730\u5f62.{0,4}\u21d2")


def norm(s: str) -> str:
    return s.replace("\r\n", "\n").replace("\r", "\n")


def strip_comments(src: str) -> str:
    """Kotlin 行/块注释整段换空格（字符串保留），块注释可嵌套。"""
    src = norm(src)
    out: list[str] = []
    i = 0
    while i < len(src):
        two = src[i:i + 2]
        if two == "//":
            out.extend([" ", " "])
            i += 2
            while i < len(src) and src[i] != "\n":
                out.append(" ")
                i += 1
        elif two == "/*":
            out.extend([" ", " "])
            i += 2
            depth = 1
            while i < len(src) and depth > 0:
                two = src[i:i + 2]
                if two == "/*":
                    depth += 1
                    out.extend([" ", " "])
                    i += 2
                elif two == "*/":
                    depth -= 1
                    out.extend([" ", " "])
                    i += 2
                else:
                    out.append("\n" if src[i] == "\n" else " ")
                    i += 1
        elif src[i] == '"':
            out.append(src[i])
            i += 1
            while i < len(src):
                out.append(src[i])
                if src[i] == "\\" and i + 1 < len(src):
                    out.append(src[i + 1])
                    i += 2
                    continue
                if src[i] == '"':
                    i += 1
                    break
                i += 1
        else:
            out.append(src[i])
            i += 1
    return "".join(out)


def code_signature(src: str) -> str:
    """剥注释后丢行尾空格与纯空白行：注释长度变化不该被当成代码改动。"""
    return "\n".join(line.rstrip() for line in strip_comments(src).splitlines() if line.strip())


def read_real(root: Path) -> dict[str, str]:
    snap: dict[str, str] = {}
    for rel in [DOC, REPORT] + ALL_SRC:
        p = root / rel
        snap[rel] = norm(p.read_text(encoding="utf-8-sig")) if p.exists() else ""
    return snap


def git_out(root: Path, args: list[str]) -> str:
    r = subprocess.run(["git", "-C", str(root)] + args, capture_output=True, text=True)
    if r.returncode != 0:
        return ""
    return r.stdout


# ── R1 ────────────────────────────────────────────────────────────────
def r1(snap: dict[str, str]) -> list[str]:
    doc = snap.get(DOC, "")
    problems: list[str] = []
    lines = doc.splitlines()
    hdr_i = None
    hdr = None
    for i, line in enumerate(lines):
        s = line.strip()
        if not (s.startswith("|") and s.endswith("|")):
            continue
        cells = [c.strip() for c in s[1:-1].split("|")]
        if "\u793a\u4f8b\u951a" in cells and any("\u5730\u533a" in c for c in cells) and "\u4f5c\u7269" in cells:
            hdr_i, hdr = i, cells
            break
    if hdr is None:
        problems.append("R1: 缺「示例锚／地区／作物」三列表头")
        return problems
    ai = hdr.index("\u793a\u4f8b\u951a")
    ci = hdr.index("\u4f5c\u7269")
    ri = next(i for i, c in enumerate(hdr) if "\u5730\u533a" in c)
    found: dict[str, int] = {}
    j = hdr_i + 1
    while j < len(lines) and lines[j].strip().startswith("|"):
        cells = [c.strip() for c in lines[j].strip()[1:-1].split("|")]
        if len(cells) == len(hdr) and cells[ai] in ANCHORS:
            name = cells[ai]
            found[name] = found.get(name, 0) + 1
            if cells[ri] not in REGIONS:
                problems.append(f"R1: 锚 {name} 的地区值不在四档闭集：{cells[ri]}")
            if not cells[ci]:
                problems.append(f"R1: 锚 {name} 的作物列为空")
        j += 1
    for a in ANCHORS:
        if found.get(a) != 1:
            problems.append(f"R1: 锚 {a} 在表中应恰好一行，实为 {found.get(a, 0)}")
    if P_NATIONAL.search(doc):
        problems.append("R1: 把某地区物候写成了全国口径")
    return problems


# ── R2 ────────────────────────────────────────────────────────────────
def r2(snap: dict[str, str]) -> list[str]:
    rep = snap.get(REPORT, "")
    problems: list[str] = []
    for phrase in ["\u5171\u4eab\u7ef4\u5df2\u5efa\u7acb", "\u573a\u666f\u6d88\u8d39\u672a\u5b8c\u6210", "\u672a\u63a5\u573a\u666f\u6d88\u8d39"]:
        if phrase not in rep:
            problems.append("R2: 报告缺「未接场景消费」口径：" + phrase.encode("unicode_escape").decode())
    if P_CONNECTED.search(rep):
        problems.append("R2: 报告出现季节已连到场景的禁写表述")
    return problems


# ── R3 ────────────────────────────────────────────────────────────────
def r3(snap: dict[str, str]) -> list[str]:
    doc = snap.get(DOC, "")
    tg = snap.get(TERRAIN_FILES[0], "")
    tc = snap.get(TERRAIN_FILES[1], "")
    problems: list[str] = []
    for label, text in [("文档", doc), ("TerrainGrades", tg), ("TerrainCatalog", tc)]:
        if "\u53ea\u7ed9\u57fa\u7840\u503e\u5411" not in text and "\u53ea\u7ed9\u503e\u5411" not in text:
            problems.append(f"R3: {label} 未写明只给基础倾向")
    if "\u503e\u5411 \u2260 \u7ed3\u8bba" not in doc:
        problems.append("R3: 文档未写明倾向不等于结论")
    for label, text in [("文档", doc), ("TerrainGrades", tg), ("TerrainCatalog", tc)]:
        if "\u9700\u7531\u5929\u6c14/\u690d\u88ab/\u5efa\u7b51/\u8def\u9762/\u7a7a\u95f4\u7ed3\u6784\u4fee\u6b63" not in text:
            problems.append(f"R3: {label} 缺五因素修正口径")
    return problems


# ── R4 ────────────────────────────────────────────────────────────────
def r4(snap: dict[str, str]) -> list[str]:
    problems: list[str] = []
    for rel in R4_FILES:
        text = snap.get(rel, "")
        for name, pat in [("地形给结论", P_DECIDE), ("必然阻隔", P_CERTAIN), ("地形推结论", P_ARROW)]:
            m = pat.search(text)
            if m:
                problems.append(f"R4: {rel} 命中{name}：{m.group(0)!r}")
    return problems


# ── R5 ────────────────────────────────────────────────────────────────
def r5(snap: dict[str, str]) -> list[str]:
    problems: list[str] = []
    tg = strip_comments(snap.get(TERRAIN_FILES[0], ""))
    m = re.search(r"enum\s+class\s+Terrain\s*\((.*?)\)\s*\{(.*?)\n\}", tg, re.S)
    if not m:
        return ["R5: 找不到 Terrain 枚举块"]
    ctor, body = m.group(1), m.group(2)
    if "val passage: PassageGrade" not in ctor:
        problems.append("R5: 缺通行影响字段")
    if "val sound: SoundGrade" not in ctor:
        problems.append("R5: 缺传声影响字段")
    entries = re.findall(r"^\s{4}([A-Z_]+)\(\"", body, re.M)
    if len(entries) != 7:
        problems.append(f"R5: 地形档位数={len(entries)}，应为 7")
    for line in body.splitlines():
        if re.match(r"^\s{4}[A-Z_]+\(\"", line):
            if "PassageGrade." not in line or "SoundGrade." not in line:
                problems.append(f"R5: 某档缺两影响：{line.strip()}")
    if not re.search(r"const\s+val\s+COUNT:\s*Int\s*=\s*7", tg):
        problems.append("R5: Terrain.COUNT 不是 7")
    sg = strip_comments(snap.get(SEASON_FILES[0], ""))
    if len(re.findall(r"\benum\s+class\s+Season\b", sg)) != 1:
        problems.append("R5: Season 定义不唯一")
    if not re.search(r"const\s+val\s+COUNT:\s*Int\s*=\s*4", sg):
        problems.append("R5: Season.COUNT 不是 4")
    return problems


# ── R6 ────────────────────────────────────────────────────────────────
def r6(root: Path, snap: dict[str, str]) -> list[str]:
    problems: list[str] = []
    changed = [x for x in git_out(root, ["diff", "--name-only", "-z", "origin/main"]).split("\0") if x]
    raw = git_out(root, ["ls-files", "--others", "--exclude-standard", "-z"])
    untracked = [x for x in raw.split("\0") if x]
    base_tracked = set(x for x in git_out(root, ["ls-tree", "-r", "--name-only", "-z", "origin/main"]).split("\0") if x)
    added = [x for x in changed + untracked if x not in base_tracked]
    for rel in changed + untracked:
        if rel.endswith(".kt") and rel not in ALL_SRC:
            problems.append(f"R6: 动了计划外源码：{rel}")
        if rel.endswith(".java") or rel.endswith(".xml") or rel.endswith(".gradle") or rel.endswith(".kts"):
            problems.append(f"R6: 不该新增/改动代码或资源：{rel}")
        if rel in added and not (rel.startswith("docs/") and rel.endswith(".md")) \
                and not (rel.startswith("tools/") and rel.endswith(".py")):
            problems.append(f"R6: 新增文件不在白名单：{rel}")
    for rel in changed:
        if not rel.endswith(".kt"):
            continue
        base = git_out(root, ["show", "origin/main:" + rel])
        if not base:
            problems.append(f"R6: 取不到基线内容：{rel}")
            continue
        if code_signature(base) != code_signature(snap.get(rel, "")):
            problems.append(f"R6: {rel} 有非注释代码改动")
        code = strip_comments(snap.get(rel, ""))
        for line in code.splitlines():
            if line and not line[0].isspace() and line.startswith("public "):
                problems.append(f"R6: 新增顶层 public 声明：{line.strip()}")
    return problems


# ── R7 ────────────────────────────────────────────────────────────────
def r7(snap: dict[str, str]) -> list[str]:
    first = snap.get(REPORT, "").splitlines()[:1]
    if not first or not first[0].startswith("DONE"):
        return ["R7: 报告首行不是 DONE"]
    return []


ALL_R = [("R1", r1), ("R2", r2), ("R3", r3), ("R4", r4), ("R6", None), ("R7", r7)]


def run_r(snap: dict[str, str], root: Path) -> dict[str, list[str]]:
    out: dict[str, list[str]] = {}
    for name, fn in ALL_R:
        out[name] = r6(root, snap) if name == "R6" else fn(snap)  # type: ignore[arg-type]
    out["R5"] = r5(snap)
    return out


def selftest(snap: dict[str, str], root: Path) -> bool:
    ok = True
    print("\n== 夹具自检（内存注入，不写盘） ==")
    base = run_r(snap, root)
    bad = [f"{k}:{v}" for k, v in base.items() if v]
    print(f"BASE  : {'GREEN' if not bad else 'RED ' + str(bad)}")
    ok &= not bad

    cases: list[tuple[str, str, str, str]] = [
        ("F1", DOC, "| \u590f | \u53cc\u62a2 |", "\u53cc\u62a2\u662f\u5168\u56fd\u7269\u5019", "R1"),
        ("F2", REPORT, None, "\u5b63\u8282\u5df2\u63a5\u5165\u573a\u666f", "R2"),
        ("F3", DOC, None, "\u5c71\u5730\u5fc5\u7136\u963b\u9694", "R4"),
    ]
    for fid, target, anchor, payload, expect in cases:
        mutated = dict(snap)
        if anchor is None:
            mutated[target] = snap[target] + "\n" + payload + "\n"
        else:
            if anchor not in snap[target]:
                print(f"{fid}  : FAIL 注入锚点不存在")
                ok = False
                continue
            mutated[target] = snap[target].replace(anchor, "| \u590f | " + payload + " |", 1)
        res = run_r(mutated, root)
        red = sorted(k for k, v in res.items() if v)
        good = red == [expect]
        print(f"{fid}    : {'PASS' if good else 'FAIL'} 红={red} 期望=[{expect}] 细节={res.get(expect)}")
        ok &= good

    neg = [
        ("负例·地区锚不咬", P_NATIONAL.search("\u53cc\u62a2\u4ec5\u9650\u5357\u7a3b") is None),
        ("负例·未接表述不咬", P_CONNECTED.search("\u672a\u63a5\u573a\u666f\u6d88\u8d39") is None),
        ("负例·倾向表述不咬", P_CERTAIN.search("\u5c71\u5730\u672a\u5fc5\u9694\u963b\uff0c\u8c37\u5730\u53ef\u56de\u58f0") is None),
    ]
    for name, passed in neg:
        print(f"{name}: {'PASS' if passed else 'FAIL'}")
        ok &= passed
    return ok


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--root", default=".", help="树根")
    ap.add_argument("--no-selftest", action="store_true")
    args = ap.parse_args()
    root = Path(args.root).resolve()
    snap = read_real(root)
    res = run_r(snap, root)
    order = ["R1", "R2", "R3", "R4", "R5", "R6", "R7"]
    print("== 1195 判据真读 ==")
    for k in order:
        v = res[k]
        print(f"{k}: {'PASS' if not v else 'FAIL ' + '; '.join(v)}")
    all_ok = not any(res.values())
    if not args.no_selftest:
        all_ok &= selftest(snap, root)
    print("\n结论：" + ("ALL GREEN" if all_ok else "HAS RED"))
    return 0 if all_ok else 1


if __name__ == "__main__":
    raise SystemExit(main())
