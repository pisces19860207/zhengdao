#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""1265 CI「全量单测本轮真跑」判据：数 test-results/*.xml 的文件数与 mtime（mtime 必须在本轮标记之后）。

选①为正判据（有阳性证据），③「日志里有没有 UP-TO-DATE/FROM-CACHE/SKIPPED」作为①的零成本交叉校验；
不采用②--rerun-tasks（贵，成本读数另给，交用户拍板）。本脚本只读、不改缓存策略、不改测试内容。

用法：
  python3 tools/check-test-ran-1265.py --marker <标记文件> --log <gradle 日志> \
      --results app/build/test-results/testDebugUnitTest
  python3 tools/check-test-ran-1265.py --selftest

退出码：0 GREEN（本轮真跑）／1 RED（只是「BUILD SUCCESSFUL」或 UP-TO-DATE 冒充全量）／2 基建缺失。
夹具：F1 只有 BUILD SUCCESSFUL、零 XML ⇒ 红（R1.count）；F2 日志 UP-TO-DATE + XML mtime 早于标记 ⇒ 红（R2.fresh ＋ R3.log）。
"""

from __future__ import annotations

import argparse
import re
import time
from dataclasses import dataclass
from pathlib import Path

RESULTS_DEFAULT = "app/build/test-results/testDebugUnitTest"
TEST_TASK = "testDebugUnitTest"

# 只认「任务 :app:testDebugUnitTest 的结果是 UP-TO-DATE / FROM-CACHE / SKIPPED」；
# 别的任务（如 :app:processDebugResources）UP-TO-DATE 是正常加速，不许误杀。
SKIP_RE = re.compile(
    r"Task\s+\S*" + TEST_TASK + r"\S*\s+(UP-TO-DATE|FROM-CACHE|SKIPPED)\b",
    re.IGNORECASE,
)
TESTS_RE = re.compile(r"\btests=\"(\d+)\"")
BUILD_OK_RE = re.compile(r"BUILD\s+SUCCESSFUL", re.IGNORECASE)


@dataclass(frozen=True)
class XmlStamp:
    """一个 TEST-*.xml 的可核证据：文件名、mtime、用例数。"""
    name: str
    mtime: float
    tests: int


def verdict(log: str, stamps: list[XmlStamp], marker: float, now: float) -> tuple[bool, list[str]]:
    """纯函数判据。返回 (green, findings)。所有规则只查自己的目标，不整行扫全文。"""
    findings: list[str] = []

    # R1.count：本轮 XML 必须真的存在。只打 BUILD SUCCESSFUL 的日志在此红（F1）。
    if not stamps:
        findings.append("R1.count: TEST-*.xml 文件数=0（只有构建成功，不等于本轮跑过测试）")

    # R2.fresh：每个 XML 的 mtime 必须落在本轮标记之后、且不晚于当前时刻。
    stale = sorted(s.name for s in stamps if s.mtime < marker)
    if stale:
        findings.append(
            "R2.fresh: %d 个 XML 的 mtime 早于本轮标记 ⇒ 是上一轮/缓存里的旧结果：%s"
            % (len(stale), ", ".join(stale[:5]))
        )
    future = sorted(s.name for s in stamps if s.mtime > now + 1.0)
    if future:
        findings.append(
            "R2.future: %d 个 XML 的 mtime 晚于当前时刻（时钟/复制异常）：%s"
            % (len(future), ", ".join(future[:5]))
        )

    # R3.log：交叉校验——若 Gradle 明说测试任务被跳过，fresh 的阳性证据自相矛盾（F2）。
    skips = sorted(set(SKIP_RE.findall(log)))
    if skips:
        findings.append(
            "R3.log: 日志出现 :app:" + TEST_TASK + " " + "/".join(skips)
            + "（本轮并未真正执行测试任务）"
        )

    # R4.cases：有 XML 也得有用例，空壳 XML（tests=0）不算跑过。
    empty = sorted(s.name for s in stamps if s.tests <= 0)
    if empty:
        findings.append("R4.cases: %d 个 XML 的 tests=0：%s" % (len(empty), ", ".join(empty[:5])))

    return (not findings), findings


def read_stamps(results: Path) -> list[XmlStamp]:
    """只读收集 results 目录下 TEST-*.xml 的 (名字, mtime, tests)。"""
    out: list[XmlStamp] = []
    if not results.is_dir():
        return out
    for path in sorted(results.glob("TEST-*.xml")):
        head = path.read_text(encoding="utf-8", errors="replace")[:4096]
        match = TESTS_RE.search(head)
        tests = int(match.group(1)) if match else 0
        out.append(XmlStamp(path.name, path.stat().st_mtime, tests))
    return out


def fmt(green: bool, findings: list[str], stamps: list[XmlStamp], log: str) -> str:
    """CI 日志里能看见的『本轮真跑』证据行。"""
    cases = sum(s.tests for s in stamps)
    skips = sorted(set(SKIP_RE.findall(log)))
    lines = [
        "TEST-RAN-1265 本轮真跑判据（主判据①：XML 数 + mtime；③日志交叉校验）",
        "  XML 文件数                  = %d" % len(stamps),
        "  用例总数                    = %d" % cases,
        "  日志 BUILD SUCCESSFUL       = %s" % ("是" if BUILD_OK_RE.search(log) else "否"),
        "  日志 testDebugUnitTest 跳过 = %s" % (",".join(skips) if skips else "无"),
        "  判定                        = %s" % ("GREEN（本轮真跑）" if green else "RED（不能证明本轮真跑）"),
    ]
    for f in findings:
        lines.append("  ::error title=本轮真跑判据::" + f)
    return "\n".join(lines)


def selftest() -> int:
    """纯内存夹具：正例绿，F1/F2 两条指定夹具红，另加三条边界负例。"""
    marker = 1_000.0
    now = 1_800.0
    fresh = [
        XmlStamp("TEST-A.xml", marker + 10, 12),
        XmlStamp("TEST-B.xml", marker + 20, 30),
        XmlStamp("TEST-C.xml", marker + 30, 8),
    ]
    stale = [
        XmlStamp("TEST-A.xml", marker - 100, 12),
        XmlStamp("TEST-B.xml", marker - 200, 30),
    ]
    ok_log = "> Task :app:compileDebugKotlin\nBUILD SUCCESSFUL in 10m 4s\n"
    up_log = (
        "> Task :app:testDebugUnitTest UP-TO-DATE\n"
        "BUILD SUCCESSFUL in 2s\n"
    )
    cache_log = "> Task :app:testDebugUnitTest FROM-CACHE\nBUILD SUCCESSFUL in 3s\n"

    cases = [
        ("P  正例：3 个本轮 XML + 无跳过", ok_log, fresh, True, None),
        ("F1 只打 BUILD SUCCESSFUL、零 XML", ok_log, [], False, "R1.count"),
        ("F2 UP-TO-DATE + 旧 mtime 冒充全量", up_log, stale, False, "R2.fresh"),
        ("F2 同例还要红在 R3.log", up_log, stale, False, "R3.log"),
        ("N1 FROM-CACHE 也判红", cache_log, fresh, False, "R3.log"),
        ("N2 XML 有但 tests=0 判红", ok_log, [XmlStamp("TEST-empty.xml", marker + 1, 0)], False, "R4.cases"),
        ("N3 mtime 晚于当前时刻判红", ok_log, [XmlStamp("TEST-future.xml", now + 50, 3)], False, "R2.future"),
        ("N4 别的任务 UP-TO-DATE 不误杀", "> Task :app:processDebugResources UP-TO-DATE\nBUILD SUCCESSFUL\n", fresh, True, None),
    ]

    failed = 0
    for name, log, stamps, want_green, must_hit in cases:
        green, findings = verdict(log, stamps, marker, now)
        hit = any(f.startswith(must_hit) for f in findings) if must_hit else True
        ok = (green == want_green) and hit
        print("SELFTEST %-46s %s  判定=%s 命中=%s" % (
            name, "PASS" if ok else "FAIL", "GREEN" if green else "RED", must_hit or "—"))
        if not ok:
            failed += 1
            print("        实测 findings=%r" % findings)
    print("SELFTEST 合计 %d 例，FAIL %d" % (len(cases), failed))
    return 1 if failed else 0


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--marker", help="本轮开始时间戳载体（mktemp 建的空文件）")
    parser.add_argument("--log", help="gradle 输出重定向的日志文件")
    parser.add_argument("--results", default=RESULTS_DEFAULT, help="JUnit XML 目录")
    parser.add_argument("--selftest", action="store_true")
    args = parser.parse_args()

    if args.selftest:
        return selftest()

    if not args.marker or not args.log:
        print("::error title=本轮真跑判据::缺 --marker 或 --log（判据无法成立，不许当绿）")
        return 2
    marker_path = Path(args.marker)
    log_path = Path(args.log)
    if not marker_path.is_file() or not log_path.is_file():
        print("::error title=本轮真跑判据::标记文件或日志文件不存在（基建缺失）")
        return 2

    marker = marker_path.stat().st_mtime
    now = time.time()
    log = log_path.read_text(encoding="utf-8", errors="replace")
    stamps = read_stamps(Path(args.results))
    green, findings = verdict(log, stamps, marker, now)
    print(fmt(green, findings, stamps, log))
    return 0 if green else 1


if __name__ == "__main__":
    raise SystemExit(main())
