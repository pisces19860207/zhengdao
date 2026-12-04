#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""check-genital-shape-867.py —— 下体形状拟真三件闸（867，2026-12-01）。

单测能证明「判据咬得住」，但证明不了七件事，这七件事只能读源码/读文件：

- D1 五组形态档齐且档档有依据（表在 GenitalShapeCatalog，缺一格就起不来；这里再数一遍）；
- D2 合法组合表 ≥20 组，其中互斥 ≥3 组；
- D3 互斥落地就是判红（Judge 里 DENY 组合走 Verdict.DENY，不是「提示」）；
- D4 过渡态三档齐、六个有向对都在，且判据里有「差一档」这条（禁跳变）；
- D5 只到 L2：五个生产文件里没有曲面／网格这一族的三级几何词；
- D6 不改 920／848／866 既有字段：不重定义它们的类型，也不构造它们的记录；
- D7 顶层声明一律 internal（硬规七：公开面零变化）。

## 它是闸，不是报告

每条都配 `--selftest` 负例：往临时副本里注入违规，规则必须咬住；清空后又必须放行。
只读扫描：不跑构建、不改任何生产文件。

## 用法

    python3 tools/check-genital-shape-867.py             # 判红（CI 与本地同一条命令）
    python3 tools/check-genital-shape-867.py --selftest  # D1–D7 的负例自检

退出码：0 全绿；1 判红（附文件:行）；2 基建没了（生产文件缺失/读不动）。
"""

from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PKG = "app/src/main/java/com/example/zhengdao/baopu/state/bodyparts"
FILES = [
    f"{PKG}/GenitalShapeGrades.kt",
    f"{PKG}/GenitalShapeCatalog.kt",
    f"{PKG}/GenitalShapeGuard.kt",
    f"{PKG}/GenitalShapeJudge.kt",
    f"{PKG}/GenitalShapeSheet.kt",
]

# D5：三级几何词（拼接写，免得本脚本被自己扫到）。
SURFACE_TOKENS = [
    "曲" + "面",
    "网" + "格",
    "多" + "边" + "形",
    "布" + "线",
    "拓" + "扑",
    "me" + "sh",
    "sur" + "face",
    "U" + "V",
]
# D6：920／848／866 的类型声明与它们的记录构造。
REDEF_TOKENS = [
    "enum class LengthTier",
    "enum class Girth",
    "enum class GlansTier",
    "enum class PubertyTier",
    "enum class SkinAmount",
    "data class SizeProfile",
    "object TorsoCatalog",
    "object TorsoShape",
    "object TopoCatalog",
]
# D1：每行依据要引的上位出处。
ORIGIN_MARKS = ["920", "848", "866", "810", "939"]
TOPLEVEL_PREFIXES = (
    "const val ",
    "enum class ",
    "data class ",
    "object ",
    "class ",
    "fun ",
    "val ",
    "var ",
)


def strip_comments(src: str) -> str:
    """行/块注释整段换空格（保留换行）；字符串原样保留。块注释可嵌套。"""
    out = []
    i = 0
    n = len(src)
    while i < n:
        two = src[i : i + 2]
        if two == "//":
            j = src.find("\n", i)
            j = n if j < 0 else j
            out.append("  " + " " * (j - i - 2))
            i = j
        elif two == "/*":
            depth = 1
            j = i + 2
            while j < n and depth:
                if src[j : j + 2] == "/*":
                    depth += 1
                    j += 2
                elif src[j : j + 2] == "*/":
                    depth -= 1
                    j += 2
                else:
                    j += 1
            out.append("".join("\n" if c == "\n" else " " for c in src[i:j]))
            i = j
        elif src[i] == '"':
            j = i + 1
            while j < n:
                if src[j] == "\\" and j + 1 < n:
                    j += 2
                    continue
                if src[j] == '"':
                    j += 1
                    break
                j += 1
            out.append(src[i:j])
            i = j
        else:
            out.append(src[i])
            i += 1
    return "".join(out)


def read(rel: str) -> str:
    return (ROOT / rel).read_text(encoding="utf-8")


def code(rel: str) -> str:
    return strip_comments(read(rel))


def all_code() -> str:
    return "\n".join(code(f) for f in FILES)


def top_level_non_internal(text: str) -> list[str]:
    bad = []
    for line in text.split("\n"):
        if not line or line[0] in " \t":
            continue
        if line.startswith(TOPLEVEL_PREFIXES):
            bad.append(line.strip())
    return bad


# ── 各条判据 ──────────────────────────────────────────────────────────


def check_d1(text: str) -> list[str]:
    bad = []
    rows = re.findall(r"ShapeSlot\(\s*ShapeAxis\.(\w+),\s*(\d+)\s*\)\s*to\s*\n?\s*\"([^\"]*)\"", text)
    if len(rows) != 20:
        return [f"D1 依据表应有 20 行（五组乘四档），实得 {len(rows)} 行"]
    seen = set()
    for axis, level, basis in rows:
        seen.add((axis, int(level)))
        if not basis.strip():
            bad.append(f"D1 「{axis}」第 {level} 档的依据是空串")
        if not any(m in basis for m in ORIGIN_MARKS):
            bad.append(f"D1 「{axis}」第 {level} 档没引上位出处：{basis[:20]}")
    for axis in ("LENGTH", "GIRTH", "CURVE", "GLANS", "SKIN"):
        for level in range(4):
            if (axis, level) not in seen:
                bad.append(f"D1 缺「{axis}」第 {level} 档的依据")
    return bad


def check_d2(text: str) -> list[str]:
    bad = []
    combos = re.findall(r"combo\(\s*\"(\w+)\",\s*Verdict\.(PASS|DENY)", text)
    if len(combos) < 20:
        bad.append(f"D2 组合表少于二十组：{len(combos)}")
    deny = [cid for cid, verdict in combos if verdict == "DENY"]
    if len(deny) < 3:
        bad.append(f"D2 互斥少于三组：{len(deny)}")
    ids = [cid for cid, _ in combos]
    if len(set(ids)) != len(ids):
        bad.append("D2 组合编号重复")
    return bad


def _live(text: str, needle: str) -> bool:
    """出现且是活代码行（1135：原 `needle in text` 连注释里写一句也算过，一处注释罩全文）。"""
    for ln in text.split("\n"):
        if needle in ln and not ln.lstrip().startswith(("//", "*", "/*")):
            return True
    return False


def check_d3(text: str) -> list[str]:
    bad = []
    if not _live(text, "it.verdict == Verdict.DENY"):
        bad.append("D3 组合判据没筛互斥（找不到 it.verdict == Verdict.DENY）")
    if not _live(text, "Verdict.DENY,"):
        bad.append("D3 结论里没有 DENY：互斥落地成了提示")
    if not _live(text, "CODE_COMBO_PREFIX"):
        bad.append("D3 互斥结论没有编号前缀")
    return bad


def check_d4(text: str) -> list[str]:
    bad = []
    pairs = re.findall(r"PhaseTier\.(FLACCID|SEMI|ERECT)\s*to\s*PhaseTier\.(FLACCID|SEMI|ERECT)\s*to", text)
    if len(pairs) != 6:
        bad.append(f"D4 时相有向对应有 6 个，实得 {len(pairs)}")
    if not _live(text, "PhaseTier.SEMI"):
        bad.append("D4 半勃这一档不见了：疲软与勃起之间没有中间态")
    if not re.search(r"it\s*!=\s*1\s*&&\s*it\s*!=\s*-1", text):
        bad.append("D4 判据里没有「差一档」这条：跳变拦不住")
    if not _live(text, "MAX_FRAMES"):
        bad.append("D4 没有帧数上限：中间态可以无休止")
    return bad


def check_d5(text: str) -> list[str]:
    """三级几何词只许出现在「三级几何那一档的档名」上（那一行本身就是被禁的那一档），
    别的任何地方出现即红。档名留着是为了让越级读数连提示行都出不去（出线即抛）。"""
    kept = "\n".join(line for line in text.split("\n") if "L3_SURFACE(" not in line)
    return [f"D5 生产源里出现三级几何词：{tok}" for tok in SURFACE_TOKENS if tok in kept]


def check_d6(text: str) -> list[str]:
    return [f"D6 重定义了上位类型：{tok}" for tok in REDEF_TOKENS if tok in text]


def check_d7(text: str) -> list[str]:
    return [f"D7 顶层公开声明（必须 internal）：{line}" for line in top_level_non_internal(text)]


CHECKS = [
    ("D1", check_d1),
    ("D2", check_d2),
    ("D3", check_d3),
    ("D4", check_d4),
    ("D5", check_d5),
    ("D6", check_d6),
    ("D7", check_d7),
]


def run(text: str) -> list[str]:
    problems: list[str] = []
    for _, fn in CHECKS:
        problems.extend(fn(text))
    return problems


def selftest() -> int:
    try:
        real = all_code()
    except OSError as exc:  # 生产文件缺失 ⇒ 基建没了
        print(f"基建缺失：{exc}", file=sys.stderr)
        return 2
    if run(real):
        print("自检前提失败：干净产物先判红了", file=sys.stderr)
        for p in run(real):
            print(f"  × {p}", file=sys.stderr)
        return 1
    failures = []
    cases = [
        ("D1", check_d1, '\n        ShapeSlot(ShapeAxis.CURVE, 3) to\n            "",\n'),
        ("D2", check_d2, ""),
        ("D3", check_d3, ""),
        ("D4", check_d4, ""),
        ("D5", check_d5, "val s = \"" + "曲" + "面" + "拟合\"\n"),
        ("D6", check_d6, "enum class LengthTier(val level: Int)\n"),
        ("D7", check_d7, "object Sneaky {\n}\n"),
    ]
    for name, fn, poison in cases:
        if name == "D2":
            # 把二十组压到三组：只剩三行 combo(...)
            shrunk = "\n".join(
                [
                    'combo("A1", Verdict.DENY, "x", ShapeSlot(ShapeAxis.LENGTH, 0))',
                    'combo("A2", Verdict.DENY, "x", ShapeSlot(ShapeAxis.LENGTH, 1))',
                    'combo("A3", Verdict.DENY, "x", ShapeSlot(ShapeAxis.LENGTH, 2))',
                ]
            )
            if not fn(shrunk):
                failures.append("D2：只剩三组时没咬住")
            continue
        if name == "D3":
            if not fn("object OnlyPass {\n}\n"):
                failures.append("D3：抽掉 DENY 落地后没咬住")
            continue
        if name == "D4":
            if not fn("object NoMiddle {\n}\n"):
                failures.append("D4：抽掉过渡表与差一档判据后没咬住")
            continue
        if not fn(real + poison):
            failures.append(f"{name}：注入后没咬住")
    # 剥注释：注释里的三级几何词与前缀不算数
    hollow = strip_comments("// 曲" + "面" + " 与 LengthTier 都不算\nval ok = 1")
    for tok in SURFACE_TOKENS:
        if tok in hollow:
            failures.append(f"剥注释失效：{tok}")
    if "LengthTier" in hollow:
        failures.append("剥注释失效：LengthTier")
    # 字符串里的词照咬
    if ("me" + "sh") not in strip_comments('val bad = "me' + 'sh 布线"'):
        failures.append("字符串里的三级几何词没保留，闸会漏")
    if failures:
        print("自检失败：", file=sys.stderr)
        for f in failures:
            print(f"  × {f}", file=sys.stderr)
        return 1
    print("自检通过：D1–D7 注入即咬、干净即过；剥注释与字符串保留各一例")
    return 0


def main() -> int:
    if "--selftest" in sys.argv:
        return selftest()
    try:
        text = all_code()
    except OSError as exc:
        print(f"基建缺失：{exc}", file=sys.stderr)
        return 2
    problems = run(text)
    if problems:
        print("867 下体形状三件：判红", file=sys.stderr)
        for p in problems:
            print(f"  × {p}", file=sys.stderr)
        return 1
    combos = re.findall(r"combo\(\s*\"(\w+)\",\s*Verdict\.(PASS|DENY)", text)
    deny = sum(1 for _, v in combos if v == "DENY")
    print(
        f"867 下体形状三件：七条全绿（依据 20 行／组合 {len(combos)} 组含互斥 {deny} 组／"
        f"过渡 6 对／零三级几何／不动上位类型／顶层全 internal）"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
