#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""1024 变异对拍：V1 删注记 / V2 重算一处 / V3 改结论，三条必须红且红在指定判据。

变异在 C:/tmp/1024-mut 副本上做，绝不污染工作区根的历史报告。
"""
from __future__ import annotations

import shutil
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1] / "_zd-archive" / "根目录整理-20261224" / "交付文档"   # 2026-12-24 起报告原件归档于此
MUT = Path("C:/tmp/1024-mut")
CHECK = HERE / "check-report-grades-1024.py"

FILES = [
    "907-分离清单-交付-2026-11-25.md",
    "926-无性欲勃起-交付-2026-11-28.md",
    "928-服装四态-交付-2026-11-28.md",
]


def run() -> tuple[int, str]:
    p = subprocess.run([sys.executable, str(CHECK), "--root", str(MUT)],
                       capture_output=True, text=True, encoding="utf-8")
    return p.returncode, (p.stdout + p.stderr)


def restore() -> None:
    if MUT.exists():
        shutil.rmtree(MUT)
    MUT.mkdir(parents=True)
    for fn in FILES:
        shutil.copy2(ROOT / fn, MUT / fn)


def apply(fn: str, old: str, new: str) -> None:
    p = MUT / fn
    text = p.read_text(encoding="utf-8")
    assert text.count(old) == 1, f"变异锚点不唯一：{fn} :: {old} :: {text.count(old)}"
    p.write_text(text.replace(old, new, 1), encoding="utf-8")


def main() -> int:
    restore()
    rc, out = run()
    print("BASELINE rc=%d :: %s" % (rc, out.strip().splitlines()[-1]))
    assert rc == 0, f"副本基线不绿：{out}"

    variants = [
        ("V1 删注记",
         "926-无性欲勃起-交付-2026-11-28.md",
         "> 勘误（1024）：原标 ①（旧总量 189/189 当作本轮实测），改判 A2（沿用旧读数），理由：本轮仅扫本包，189/189 系旧预算总量沿用，未重算、不作本轮实测读数。\n",
         "",
         "FAIL T2:H1:"),
        ("V2 重算一处",
         "907-分离清单-交付-2026-11-25.md",
         "| 水位 ≤315 | 0/315（PASS） |",
         "| 水位 ≤315 | 1/315（PASS） |",
         "FAIL T3:H3:"),
        ("V3 改结论",
         "928-服装四态-交付-2026-11-28.md",
         "不冒充跑完全量后的水位",
         "冒充跑完全量后的水位",
         "FAIL T4:H5:"),
    ]

    for name, fn, old, new, want in variants:
        restore()
        apply(fn, old, new)
        rc, out = run()
        lines = [ln for ln in out.splitlines() if ln.startswith("FAIL ")]
        ok = rc != 0 and any(ln.startswith(want) for ln in lines)
        print("%s rc=%d :: %s" % (name, rc, " | ".join(lines) if lines else out.strip()))
        assert ok, f"{name} 未红在 {want}：{out}"

    restore()
    rc, out = run()
    print("RESTORE rc=%d :: %s" % (rc, out.strip().splitlines()[-1]))
    assert rc == 0, f"还原后不绿：{out}"
    print("MUTATION RESULT V1=T2-RED V2=T3-RED V3=T4-RED ALL-RED PASS")
    return 0


if __name__ == "__main__":
    sys.exit(main())
