#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""check-1337-goal-resume.py —— 目标与续跑的结构判据机（第一千三百三十七批，2026-12-14）。

判什么（逐条对应派工单 §判据）
------------------------------
R1 目标对象落盘且可读回：账名/落点/写读两路/人可改的「读法」都在源码里
R2 每轮判三态：三态枚举齐、判读硬序（阻塞 → 未达成 → 达成）在 `judge` 里
R3 重启只显示「第几步·下一步」：续跑层有读回与渲染，两个中文片段在场
R4 续跑不改正文：续跑源文件里**零**写/删/改名调用（[GoalResumeAudit] 的同一张词表）
R5 与在飞表不冲突：目标层源码不认识在飞账（不出现 `在飞` / `_zd-private`）
R7 报告首行 DONE：按批次号找报告，首行必须是 `DONE` 或 `DONE ` 起头

每条打印 `PASS`/`FAIL` 与一行读数；全绿退 0，任一条红退 1。

用法
----
    python3 tools/check-1337-goal-resume.py
    python3 tools/check-1337-goal-resume.py --report ../1337-交付-2026-12-14.md
"""

from __future__ import annotations

import argparse
import os
import re
import sys

try:
    sys.stdout.reconfigure(errors="replace")
except Exception:  # noqa: BLE001 - 控制台编码只是尽力而为
    pass

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
GOAL = os.path.join(ROOT, "app", "src", "main", "java", "com", "example", "zhengdao", "baopu", "goal")

# R4 的同一张词表（与 GoalResumeAudit.FORBIDDEN 逐条对齐；改一处必须改两处）
FORBIDDEN = [
    "writeText(", "appendText(", "writeBytes(", "writeLines(",
    "FileOutputStream(", "FileWriter(", "PrintWriter(", "RandomAccessFile(",
    "createNewFile(", "mkdirs(", "mkdir(", "renameTo(", "deleteRecursively(",
    "deleteOnExit(", "WritingGoalStore.write(", "GoalStore.write(", "FileOps.write(",
]


def read(path: str) -> str:
    with open(path, "r", encoding="utf-8") as fh:
        return fh.read()


def find_report(explicit: str | None) -> str | None:
    if explicit:
        return explicit if os.path.isfile(explicit) else None
    # 批次号定位：文件名里的主题/日期都算可变部分（同 ReportFixtures 口径）
    archive_dir = os.path.join(os.path.dirname(ROOT), "_zd-archive", "根目录整理-20261224", "交付文档")
    for base in (os.path.join(ROOT, "docs", "批次报告"), os.path.join(ROOT, "docs"), os.path.dirname(ROOT), archive_dir):
        if not os.path.isdir(base):
            continue
        for name in sorted(os.listdir(base)):
            if re.match(r"^1337-.*-?交付-.+\.md$", name) and os.path.isfile(os.path.join(base, name)):
                return os.path.join(base, name)
    return None


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--report", default=None, help="交付报告路径（默认按批次号自动找）")
    args = ap.parse_args()

    rows: list[tuple[str, bool, str]] = []

    goal_path = os.path.join(GOAL, "WritingGoal.kt")
    driver_path = os.path.join(GOAL, "GoalRoundDriver.kt")
    resume_path = os.path.join(GOAL, "GoalResume.kt")
    for p in (goal_path, driver_path, resume_path):
        if not os.path.isfile(p):
            rows.append(("R1", False, "缺文件：" + os.path.relpath(p, ROOT)))
    if rows:
        for key, ok, note in rows:
            print(f"[1337] {key} {'PASS' if ok else 'FAIL'} | {note}")
        return 1

    goal_src, driver_src, resume_src = read(goal_path), read(driver_path), read(resume_path)

    # ── R1 目标对象落盘且可读回 ────────────────────────────────────────────
    r1 = {
        "file_name": 'FILE_NAME: String = ".writing-goal.json"' in goal_src,
        "dot_prefix": '".writing-goal.json"' in goal_src,
        "encode": "fun encode(goal: Goal): String" in goal_src,
        "decode": "fun decode(text: String): Goal?" in goal_src,
        "atomic": ".tmp" in goal_src and "renameTo(" in goal_src,
        "human_note": "读法" in goal_src,
    }
    rows.append(("R1", all(r1.values()), ",".join(f"{k}={int(v)}" for k, v in r1.items())))

    # ── R2 每轮判三态（三态齐 + 判读硬序）────────────────────────────────────
    verdicts = all(f'Verdict.{v}' in driver_src for v in ("ACHIEVED", "MISSED", "BLOCKED"))
    order_marks = [
        "if (blockers.isNotEmpty())",
        "if (goal.criteria.isEmpty())",
        "val missed = results.filter { !it.met }",
        "return RoundResult(Verdict.ACHIEVED",
    ]
    pos = [driver_src.find(m) for m in order_marks]
    hard_order = all(p >= 0 for p in pos) and pos == sorted(pos)
    no_criteria_guard = "没有完成判据：判不了（不冒充达成）" in driver_src
    r2 = {
        "verdicts": verdicts,
        "hard_order": hard_order,
        "no_criteria": no_criteria_guard,
        "write_goal_only": "WritingGoalStore.write(" in driver_src,
    }
    rows.append(("R2", all(r2.values()), ",".join(f"{k}={int(v)}" for k, v in r2.items())))

    # ── R3 重启只显示「第几步·下一步」───────────────────────────────────────
    r3 = {
        "read_back": "fun readBack(workspace: File): View" in resume_src,
        "render": "fun render(view: View): String" in resume_src,
        "step_phrase": "做到第 " in resume_src,
        "next_phrase": "下一步：" in resume_src,
        "missing_loud": "目标丢了" in resume_src,
    }
    rows.append(("R3", all(r3.values()), ",".join(f"{k}={int(v)}" for k, v in r3.items())))

    # ── R4 续跑不改正文（零写调用）──────────────────────────────────────────
    hits = [w for w in FORBIDDEN if w in resume_src]
    rows.append(("R4", not hits, f"resume_writes={len(hits)}|hits={','.join(hits) or '-'}"))

    # ── R5 与在飞表不冲突（目标层不认识那本账）──────────────────────────────
    sources = []
    for name in sorted(os.listdir(GOAL)):
        if name.endswith(".kt"):
            sources.append((name, read(os.path.join(GOAL, name))))
    refs = [name for name, src in sources if "在飞" in src or "_zd-private" in src]
    rows.append(("R5", not refs, f"goal_sources={len(sources)}|ref_ledger={len(refs)}|files={','.join(refs) or '-'}"))

    # ── 生产挂点（R2/R3 真调用点；不接线就只是库）────────────────────────────
    wiring = []
    ew = os.path.join(ROOT, "app", "src", "main", "java", "com", "example", "zhengdao", "baopu",
                      "evolution", "EvolutionWiring.kt")
    re_ = os.path.join(ROOT, "app", "src", "main", "java", "com", "example", "zhengdao", "baopu",
                       "agent", "RunEngine.kt")
    wiring.append("WritingGoalRound.onSettle(" in read(ew))
    wiring.append("WritingGoalRound.onResume(" in read(re_))
    rows.append(("WIRE", all(wiring), f"onSettle={int(wiring[0])}|onResume={int(wiring[1])}"))

    # ── R7 报告首行 DONE ────────────────────────────────────────────────────
    report = find_report(args.report)
    if report is None:
        rows.append(("R7", False, "报告没找到"))
    else:
        first = read(report).splitlines()[0].strip() if read(report) else ""
        ok = first == "DONE" or first.startswith("DONE ")
        rows.append(("R7", ok, f"report={os.path.relpath(report, ROOT)}|first={first[:24]}"))

    for key, ok, note in rows:
        print(f"[1337] {key} {'PASS' if ok else 'FAIL'} | {note}")
    passed = sum(1 for _, ok, _ in rows if ok)
    print(f"[1337] 合计 {passed}/{len(rows)} PASS")
    return 0 if passed == len(rows) else 1


if __name__ == "__main__":
    sys.exit(main())
