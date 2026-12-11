#!/usr/bin/env python3
"""生成/校验 app/src/main/assets/facts/manifest.json（1303 facts 随包内置）。

口径（2026-12-11 定，ci #2496 事故后）：
  · 尺寸与 sha256 一律按**仓库形态**算：先把 CRLF 归一成 LF，再算字节数与哈希。
    为什么：`* text=auto` 下 Linux 检出是 LF、Windows 工作树是 CRLF；清单若按本机字节生成，
    Windows 绿、CI 红（8388 vs 8123）。清单是给 APK 里的 assets 做校验用的，
    而 APK 里的 assets 就是仓库形态（LF）。
  · manifest.json 自己不进清单；清单按文件名排序，版本号取 FactsBundle.VERSION 常量。
  · `--check` 只比对不写（CI 可用）；`--write` 重新生成。
"""
from __future__ import annotations

import hashlib
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "app/src/main/assets/facts"
MANIFEST = ASSETS / "manifest.json"
SCHEMA = "facts-bundle/v1"
SELFTEST_VERSION = 1


def lf_bytes(path: Path) -> bytes:
    raw = path.read_bytes()
    return raw.replace(b"\r\n", b"\n")


def build() -> dict:
    files = []
    for p in sorted(ASSETS.iterdir()):
        if not p.is_file() or p.name == "manifest.json":
            continue
        data = lf_bytes(p)
        files.append(
            {
                "file": p.name,
                "sha256": hashlib.sha256(data).hexdigest(),
                "bytes": len(data),
            }
        )
    return {"schema": SCHEMA, "version": SELFTEST_VERSION, "files": files}


def main(argv: list[str]) -> int:
    mode = argv[1] if len(argv) > 1 else "--check"
    if mode not in ("--check", "--write"):
        print("用法：gen-facts-manifest.py [--check|--write]", file=sys.stderr)
        return 2
    want = build()
    text = json.dumps(want, ensure_ascii=False, indent=2) + "\n"
    if mode == "--write":
        MANIFEST.write_text(text, encoding="utf-8", newline="\n")
        print(f"写入 {MANIFEST.relative_to(ROOT)}：{len(want['files'])} 件")
        return 0
    have = json.loads(MANIFEST.read_text(encoding="utf-8"))
    if have == want:
        print(f"[facts-manifest] 一致：{len(want['files'])} 件（LF 归一）")
        return 0
    print("[facts-manifest] 清单与 assets 不一致——跑 --write 重生成：", file=sys.stderr)
    want_map = {e["file"]: e for e in want["files"]}
    have_map = {e.get("file"): e for e in have.get("files", [])}
    for name in sorted(set(want_map) | set(have_map)):
        if want_map.get(name) != have_map.get(name):
            print(f"  {name}: 清单={have_map.get(name)} 实测={want_map.get(name)}", file=sys.stderr)
    return 1


if __name__ == "__main__":
    sys.exit(main(sys.argv))
