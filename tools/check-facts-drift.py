#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""facts 两份副本的漂移闸：docs/facts/ 与 app/src/main/assets/facts/ 必须逐字节相同。

## 病根（2026-12-13 立）
事实源在仓里存了两份：
  - `docs/facts/`               —— 人读、进文档链
  - `app/src/main/assets/facts/` —— 随 APK 打包、运行时读
两份**没有任何东西盯着它们相等**。改一份忘了另一份，App 读到的就与文档写的不一致，
而两边各自都「看起来是对的」。2026-12-13 实测：14 份数据文件 sha 全同、`manifest.json`
只在 assets 侧（按设计），**那一刻是齐的** —— 但靠的是人记得，不是闸。

## 口径
- **`manifest.json` 只许在 assets 侧**（它是打包清单，不是事实源本身）。
- **其余文件**：两侧文件名集合必须相等，且逐字节相同。
- 只比 `docs/facts/` 里存在的扩展名（`.json`/`.md`/`.txt`），别把编辑器临时件算进来。

## 用法
```
python tools/check-facts-drift.py            # 本地：差异即红（rc=1）
python tools/check-facts-drift.py --list     # 逐文件打印读数
python tools/check-facts-drift.py --selftest # 用临时目录自证会红
```
退出码：0 = 齐；1 = 有漂移或该有的目录缺失。
"""

from __future__ import annotations

import argparse
import hashlib
import sys
import tempfile
from pathlib import Path

try:  # Windows 控制台 cp936 下中文容易炸，统一按 utf-8 写
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")  # type: ignore[attr-defined]
except Exception:
    pass

REPO = Path(__file__).resolve().parent.parent
DOCS = REPO / "docs" / "facts"
ASSETS = REPO / "app" / "src" / "main" / "assets" / "facts"

# 按设计只出现在 assets 侧的文件
ASSETS_ONLY = {"manifest.json"}
SUFFIXES = {".json", ".md", ".txt"}


def data_files(root: Path) -> dict[str, Path]:
    """{名字: 路径}，只收事实源的扩展名。"""
    if not root.is_dir():
        return {}
    return {
        p.name: p
        for p in sorted(root.iterdir())
        if p.is_file() and p.suffix.lower() in SUFFIXES and p.name not in ASSETS_ONLY
    }


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def compare(docs: Path, assets: Path) -> list[str]:
    """返回差异清单；空 = 齐。"""
    problems: list[str] = []
    if not docs.is_dir():
        return ["docs/facts/ 不存在（事实源）"]
    if not assets.is_dir():
        return ["app/src/main/assets/facts/ 不存在（打包副本）"]
    a, b = data_files(docs), data_files(assets)
    for name in sorted(set(a) - set(b)):
        problems.append(f"只在 docs/facts/ 有：{name}（App 里读不到）")
    for name in sorted(set(b) - set(a)):
        problems.append(f"只在 assets/facts/ 有：{name}（文档里查不到）")
    for name in sorted(set(a) & set(b)):
        if sha(a[name]) != sha(b[name]):
            problems.append(f"两份内容不同：{name}（docs {sha(a[name])[:12]} ≠ assets {sha(b[name])[:12]}）")
    return problems


def main(argv: list[str]) -> int:
    ap = argparse.ArgumentParser(description="facts 两份副本漂移闸")
    ap.add_argument("--list", action="store_true", help="逐文件打印读数")
    ap.add_argument("--selftest", action="store_true", help="用临时目录自证会红")
    args = ap.parse_args(argv)

    if args.selftest:
        with tempfile.TemporaryDirectory() as tmp:
            t = Path(tmp)
            (t / "docs").mkdir()
            (t / "assets").mkdir()
            (t / "docs" / "a.json").write_text('{"x":1}', encoding="utf-8")
            (t / "assets" / "a.json").write_text('{"x":2}', encoding="utf-8")
            bad = compare(t / "docs", t / "assets")
            if not bad:
                print("[facts-drift] ✗ selftest：两份内容不同却没红")
                return 1
            (t / "assets" / "a.json").write_text('{"x":1}', encoding="utf-8")
            if compare(t / "docs", t / "assets"):
                print("[facts-drift] ✗ selftest：修一致后仍红")
                return 1
            (t / "docs" / "b.json").write_text("{}", encoding="utf-8")
            if not compare(t / "docs", t / "assets"):
                print("[facts-drift] ✗ selftest：只在 docs 有却没红")
                return 1
        print("[facts-drift] ✓ selftest（三态都咬：内容不同 / 修一致 / 单边多文件）")
        return 0

    problems = compare(DOCS, ASSETS)
    if args.list:
        docs, assets = data_files(DOCS), data_files(ASSETS)
        for name in sorted(set(docs) | set(assets)):
            d = sha(docs[name])[:12] if name in docs else "—"
            a = sha(assets[name])[:12] if name in assets else "—"
            print(f"  {name:32s} docs {d}  assets {a}")
        print(f"  合计：docs {len(docs)} 份／assets {len(assets)} 份")
    if problems:
        print("[facts-drift] ✗ 两份事实源漂了：")
        for p in problems:
            print("  - " + p)
        print("  修法：以一份为准覆盖另一份（通常 docs/facts/ 是源、assets/ 是打包副本）")
        return 1
    print(f"[facts-drift] ✓ 两侧一致（{len(data_files(DOCS))} 份数据文件逐字节相同）")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
