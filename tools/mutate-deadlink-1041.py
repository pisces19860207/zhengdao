#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""1041 变异驱动：V1 删证据 / V2 编分支名 / V3 动代码，三条必须红。

全部在 C:/tmp/zd1041/mut/ 的副本上做，交付树不动；每条断言红在指定判据上
（不只断言「有红」）。真件复跑必须 GREEN。

用法：python tools/mutate-deadlink-1041.py [--repo DIR]
"""
from __future__ import annotations

import argparse
import shutil
import subprocess
import sys
from pathlib import Path

MUT = Path("C:/tmp/zd1041/mut")
DOC_REL = Path("docs/1041-261销单裁定.md")
CHECK_REL = Path("tools/check-deadlink-1041.py")


def run_check(repo: Path, doc: Path) -> tuple[int, str]:
    p = subprocess.run(
        [sys.executable, str(repo / CHECK_REL), "--repo", str(repo), "--doc", str(doc)],
        capture_output=True, text=True, errors="replace",
    )
    return p.returncode, p.stdout + p.stderr


def expect_red(label: str, must_hit: str, repo: Path, doc: Path) -> bool:
    rc, out = run_check(repo, doc)
    hit = must_hit in out
    ok = rc != 0 and hit
    print(f"[{'PASS' if ok else 'FAIL'}] {label}: exit={rc} expect-code={must_hit}")
    for line in out.splitlines():
        if line.startswith("FAIL "):
            print("    " + line)
    return ok


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--repo", default=str(Path(__file__).resolve().parent.parent))
    a = ap.parse_args()
    repo = Path(a.repo).resolve()
    MUT.mkdir(parents=True, exist_ok=True)

    src = repo / DOC_REL
    original = src.read_text(encoding="utf-8")
    results: list[bool] = []

    # V1 删证据：把 E4 的三条 grep 读数改成空 ⇒ T1:GREP_* 必红
    v1 = original
    for key in ("GREP_OPEN=0", "GREP_START=0", "GREP_VIEW=0"):
        v1 = v1.replace(key, key.split("=")[0] + "=")
    p1 = MUT / "V1-删证据.md"
    p1.write_text(v1, encoding="utf-8")
    results.append(expect_red("V1 删证据", "T1:GREP_OPEN:missing-evidence", repo, p1))

    # V2 编分支名：换成 git 里不存在的假分支 ⇒ V2 必红
    v2 = original.replace("BRANCH=chore/terminal-stubs", "BRANCH=feat/261-not-real")
    p2 = MUT / "V2-编分支名.md"
    p2.write_text(v2, encoding="utf-8")
    results.append(expect_red("V2 编分支名", "V2:branch-name-not-found-at-cited-line", repo, p2))

    # V3 动代码：在 app/src 落一个假文件 ⇒ V3 必红（用完即删）
    fake = repo / "app/src/main/java/com/example/zhengdao/Zd1041V3Mutation.kt"
    fake.parent.mkdir(parents=True, exist_ok=True)
    fake.write_text("// V3 mutation probe\n", encoding="utf-8")
    try:
        results.append(expect_red("V3 动代码", "V3:code-or-out-of-scope:app/src", repo, src))
    finally:
        fake.unlink(missing_ok=True)

    # 真件复绿
    rc, out = run_check(repo, src)
    green = rc == 0 and "RESULT: GREEN" in out
    print(f"[{'PASS' if green else 'FAIL'}] 真件复绿: exit={rc}")
    if not green:
        print(out)
    results.append(green)

    print("MUTATION RESULT: " + ("ALL-RED-AND-REAL-GREEN" if all(results) else "FAILED"))
    return 0 if all(results) else 1


if __name__ == "__main__":
    sys.exit(main())
