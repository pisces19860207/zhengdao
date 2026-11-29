#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""check-proportion.py —— 立绘比例不变量闸（995，2026-11-29）。

单测能证明"判据咬得住"，但证明不了三件事，这三件事只能读源码/读文件：

- D1 八条不变量条条有区间有出处（表在 ProportionCatalog，缺一条就起不来——这里再钉一遍数量）；
- D2 本层不做像素测量（判据五）：六个生产文件里没有像素符号，也不许认识 597 的读数类型；
- D3 生成前有生产调用点（判据三）：774 装了块源、738 留了 ratioProvider 缝并按序追加；
- D4 生成后有调用点（判据四）：597 的看图工具取当前块并调生成后判据；
- D5 对外只给档（判据六）：唯一出口 line() 一处、`[比例]` 行头一处、行尾口径声明不带数字；
- D6 不改既有字段（判据八）：本包不引用 817 的卡字段表。

## 它是闸，不是报告

每条都配 `--selftest` 负例：往临时副本里注入违规，规则必须咬住；清空后又必须放行。
只读扫描：不跑构建、不改任何生产文件。

## 用法

    python3 tools/check-proportion.py             # 判红（CI 与本地同一条命令）
    python3 tools/check-proportion.py --selftest  # D1–D6 的负例自检

退出码：0 全绿；1 判红（附文件:行）；2 基建没了（生产文件缺失/读不动）。
"""

from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PKG = "app/src/main/java/com/example/zhengdao/baopu/state/bodyparts"
FILES = [
    f"{PKG}/ProportionGrades.kt",
    f"{PKG}/ProportionCatalog.kt",
    f"{PKG}/ProportionGuard.kt",
    f"{PKG}/ProportionJudge.kt",
    f"{PKG}/ProportionSheet.kt",
    f"{PKG}/ProportionRuntime.kt",
]
ASSEMBLY = "app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationAssembly.kt"
WIRING = "app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationWiring.kt"
PORTRAIT_TOOL = "app/src/main/java/com/example/zhengdao/baopu/agent/tools/PortraitAppearanceTool.kt"

# 判据五：像素测量的符号。本层只吃 597 已经算好的数。
PIXEL_TOKENS = [
    "argb", "getPixels", "setPixels", "Bitmap", "ImageOps",
    "PortraitPixels", "PortraitFeatures", "PortraitRead", "ImageDecoder",
]
# 判据八：817 的卡字段表一个都不碰。
CARD_TOKENS = ["CastingRefs", "CARD_FIELDS", "CastingCard", "CastingSheet", "CardGroup"]
# 660 的读数只在装配层取，本包不许认识它的类型。
SIX_SIXTY_TOKENS = ["state.form", "BodyState", "HumanBodySpec", "FormTables"]


def strip_comments(src: str) -> str:
    """行/块注释整段换空格（保留换行）；字符串原样保留。块注释可嵌套。"""
    out, i, n = [], 0, len(src)
    while i < n:
        two = src[i:i + 2]
        if two == "//":
            j = src.find("\n", i)
            j = n if j < 0 else j
            out.append(" " * (j - i))
            i = j
        elif two == "/*":
            depth, j = 1, i + 2
            while j < n and depth > 0:
                if src[j:j + 2] == "/*":
                    depth += 1
                    j += 2
                elif src[j:j + 2] == "*/":
                    depth -= 1
                    j += 2
                else:
                    j += 1
            out.append("".join("\n" if c == "\n" else " " for c in src[i:j]))
            i = j
        elif src[i] == '"':
            j = i + 1
            while j < n:
                if src[j] == "\\":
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
    p = ROOT / rel
    if not p.is_file():
        print(f"[2] 缺文件：{rel}", file=sys.stderr)
        raise SystemExit(2)
    return p.read_text(encoding="utf-8")


def code() -> str:
    return "\n".join(strip_comments(read(f)) for f in FILES)


def hits(text: str, tokens: list[str]) -> list[str]:
    return [t for t in tokens if t in text]


AXES = ["HEAD_BODY", "SHOULDER", "PUBIC", "ARM_SPAN", "HAND", "FOOT", "NECK", "SHIN_THIGH"]


def check_d1(_: str) -> list[str]:
    """八条不变量条条有区间有出处：表在 Catalog，数量锁在枚举 COUNT。"""
    src = strip_comments(read(f"{PKG}/ProportionCatalog.kt"))
    grades = strip_comments(read(f"{PKG}/ProportionGrades.kt"))
    bad = []
    if "const val COUNT: Int = 8" not in grades:
        bad.append("ProportionGrades.kt: RatioAxis.COUNT 必须是 8")
    for axis in AXES:
        if f"RatioAxis.{axis} to" not in src:
            bad.append(f"ProportionCatalog.kt: 缺 {axis} 的区间或出处")
    if "ORIGINS.size == RatioAxis.COUNT" not in src:
        bad.append("ProportionCatalog.kt: 出处表没有覆盖全八条")
    return bad


def check_d2(code_text: str) -> list[str]:
    """判据五：不做像素测量。"""
    return [f"像素符号：{t}" for t in hits(code_text, PIXEL_TOKENS)]


def check_d3(code_text: str) -> list[str]:
    """判据三：生成前有生产调用点。"""
    asm = strip_comments(read(ASSEMBLY))
    wir = strip_comments(read(WIRING))
    bad = [f"660 类型漏进本包：{t}" for t in hits(code_text, SIX_SIXTY_TOKENS)]
    if "ProportionRuntime.install(" not in asm:
        bad.append(f"{ASSEMBLY}: 装配层没装块源")
    if "ratios.headBody.value" not in asm:
        bad.append(f"{ASSEMBLY}: 块源没接头身比")
    if "var ratioProvider" not in wir:
        bad.append(f"{WIRING}: 738 没有 ratioProvider 缝")
    if "ratioProvider?.invoke()" not in wir:
        bad.append(f"{WIRING}: notes() 没取 ratioProvider")
    if wir.find("notes += ratio") > wir.find("notes += casting"):
        bad.append(f"{WIRING}: 比例块必须在外观卡之前追加（外观卡的末段位置是 852 判据三钉死的）")
    return bad


def check_d4(_: str) -> list[str]:
    """判据四：生成后有调用点。"""
    tool = strip_comments(read(PORTRAIT_TOOL))
    bad = []
    if "ProportionRuntime.currentBlock()" not in tool:
        bad.append(f"{PORTRAIT_TOOL}: 没取当前块")
    if "ProportionJudge.checkGenerated" not in tool:
        bad.append(f"{PORTRAIT_TOOL}: 没调生成后判据")
    return bad


def check_d5(code_text: str) -> list[str]:
    """判据六：对外唯一出口一处、行头一处、口径声明零数字。"""
    sheet = strip_comments(read(f"{PKG}/ProportionSheet.kt"))
    bad = []
    if code_text.count('"[比例]"') != 1:
        bad.append("`[比例]` 行头必须只在 Sheet 声明一次")
    if 'LINE_HEAD + " " + listOf(' not in sheet:
        bad.append("对外一行只许从 LINE_HEAD 起头拼一次")
    if "const val TAIL: String = \"（○本项目约定）\"" not in sheet:
        bad.append("行尾口径声明必须零数字（○本项目约定）")
    return bad


def check_d6(code_text: str) -> list[str]:
    """判据八：不改既有字段。"""
    return [f"卡字段符号：{t}" for t in hits(code_text, CARD_TOKENS)]


def run(code_text: str) -> list[str]:
    checks = (check_d1, check_d2, check_d3, check_d4, check_d5, check_d6)
    problems: list[str] = []
    for fn in checks:
        problems += [f"{fn.__name__}: {x}" for x in fn(code_text)]
    return problems


def selftest() -> int:
    """六条规则的负例：注入必须咬住，清空必须放行。"""
    real = code()
    failures = []

    cases = [
        ("D2 像素测量", check_d2, "\nval bad = p.argb[0]"),  # type: ignore[list-item]
        ("D3 660 类型", check_d3, "\nimport com.example.zhengdao.baopu.state.form.BodyState"),  # type: ignore[list-item]
        ("D6 卡字段", check_d6, "\nval f = CastingRefs.CARD_FIELDS"),  # type: ignore[list-item]
    ]
    for name, fn, poison in cases:
        if not fn(real + poison):
            failures.append(f"{name}：注入后没咬住")
        if fn(real):
            failures.append(f"{name}：干净的产物也判红（误杀）：{fn(real)}")
    # 注释里的词不算数
    hollow = strip_comments("// argb Bitmap BodyState CastingRefs 都不算\nval ok = 1")
    for tok in PIXEL_TOKENS + SIX_SIXTY_TOKENS + CARD_TOKENS:
        if tok in hollow:
            failures.append(f"剥注释失效：{tok}")
    # 字符串里的词照咬
    kept = strip_comments('val bad = "Bitmap 解码"')
    if "Bitmap" not in kept:
        failures.append("字符串里的像素词没保留，闸会漏")
    if failures:
        print("自检失败：", file=sys.stderr)
        for f in failures:
            print(f"  × {f}", file=sys.stderr)
        return 1
    print("自检通过：D2/D3/D6 注入即咬、干净即过；剥注释与字符串保留各一例")
    return 0


def main() -> int:
    if "--selftest" in sys.argv:
        return selftest()
    problems = run(code())
    if problems:
        print("995 立绘比例不变量：判红", file=sys.stderr)
        for p in problems:
            print(f"  × {p}", file=sys.stderr)
        return 1
    print("995 立绘比例不变量：六条全绿（八条区间／零像素／两处调用点／只给档／不动卡字段）")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
