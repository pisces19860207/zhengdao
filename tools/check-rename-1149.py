#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""1149 批一改名闸：R1-R7 + F1-F4，真扫磁盘 + 合成负例自检。

真跑：python tools/check-rename-1149.py --root <树> --report <报告>
自检：python tools/check-rename-1149.py --selftest       # 不依赖真仓状态
判据只查目标段（点名文件／点名字段），不整行扫、不拿汇总行当命中。
"""
from __future__ import annotations

import argparse
import json
import re
import sys
import tempfile
import xml.etree.ElementTree as ET
from pathlib import Path

try:
    sys.stdout.reconfigure(errors="replace")
except Exception:
    pass

OLD_SS, NEW_SS = "SurfaceState", "SpeechSurfaceState"
OLD_ZR, NEW_ZR = "ZoneRef", "ZoneIdRef"

P = "app/src/main/java/com/example/zhengdao/baopu/state/"
T = "app/src/test/java/com/example/zhengdao/baopu/state/"

# 改名目标：路径 -> 新名应出现的次数（occurrence，不是行数；开工基线 git show origin/main 计数）
SS_CHANGED = {
    P + "persona/PersonaModel.kt": 2,
    P + "persona/PersonaChecks.kt": 1,
    P + "persona/SurfaceDeriver.kt": 2,
    P + "persona/GestureModel.kt": 1,
    T + "persona/GestureSourceAssertTest.kt": 9,
    T + "persona/Persona930OutputProbeTest.kt": 1,
    T + "persona/Persona930SourceAssertTest.kt": 13,
    T + "persona/PersonaChecksTest.kt": 1,
    T + "persona/SurfaceDeriverTest.kt": 1,
    "docs/capabilities.json": 1,
    "docs/capabilities.md": 1,
    "docs/情绪动作个体化.md": 3,
}
ZR_CHANGED = {
    P + "subzone/SubzoneIds.kt": 15,
    T + "subzone/SubzoneSourceAssertTest.kt": 16,
    T + "subzone/SubzoneTableTest.kt": 11,
    T + "subzone/SubzoneThreeTierTest.kt": 4,
}
# 故意不改的同名另一义 + 工具闭集：路径 -> {词: 次数}
PINS = {
    P + "zone/ZoneState.kt": {OLD_SS: 2, OLD_ZR: 2, NEW_SS: 0, NEW_ZR: 0},
    P + "zone/ZoneAdapters.kt": {OLD_SS: 3, OLD_ZR: 1, NEW_SS: 0, NEW_ZR: 0},
    "tools/check-detail-cd.py": {OLD_SS: 1, NEW_SS: 1},
}
BATCH2 = {"DepthGrade": 54, "VolumeGrade": 84, "Posture": 173,
          "UntrimmedEdge": 0, "NaturalContour": 0}
# 旧名的合法残留：Persona930SourceAssertTest 故意留 6 处钉 zone 侧 SurfaceState（F2 的牙）。
OLD_NAME_ALLOWED = {T + "persona/Persona930SourceAssertTest.kt": {OLD_SS: 6}}
DETEKT_BUDGET = 188
TARGETS = sorted(set(SS_CHANGED) | set(ZR_CHANGED) | set(PINS))
CALL_SITES = sorted(set(SS_CHANGED) | set(ZR_CHANGED))


def wc(text: str, token: str) -> int:
    return len(re.findall(r"(?<![A-Za-z0-9_])" + re.escape(token) + r"(?![A-Za-z0-9_])", text))


class Snap:
    def __init__(self, files, report, evidence, since=0.0):
        self.files = files
        self.report = report
        self.ev = evidence
        self.since = since

    def get(self, path):
        return self.files.get(path, "")

    def count(self, path, token):
        return wc(self.get(path), token)


def read_real(root: Path, report_path: Path, since: float) -> Snap:
    files = {}
    for rel in TARGETS:
        f = root / rel
        files[rel] = f.read_text(encoding="utf-8-sig") if f.exists() else ""
    # 批二 count 要在全部受版本控制的文件上数（不是只看目标段）
    import subprocess
    tracked = subprocess.run(["git", "-C", str(root), "ls-files", "-z"],
                             capture_output=True, check=True).stdout.split(b"\0")
    for raw in tracked:
        if not raw:
            continue
        rel = raw.decode("utf-8", "replace")
        # 1124 教训：判据不许扫到自己——本脚本的 BATCH2 常量本身就是批二词表，
        # 计入会让「批二零漂移」恒定假红；自检的合成夹具同样不参与真仓计数。
        # 口径＝**全仓全部受控文件**，不按扩展名过滤：`git grep -w` 不挑后缀，
        # 这里若只认 .kt/.md/.py，批二词一旦出现在 .xml/.gradle 等文件就会被漏计。
        if rel in files or rel == "tools/check-rename-1149.py":
            continue
        try:
            files[rel] = (root / rel).read_text(encoding="utf-8-sig")
        except (UnicodeDecodeError, OSError):
            pass

    ev = {"tests": None, "detekt": None, "lint": None, "hard": None}
    test_dir = root / "app/build/test-results/testDebugUnitTest"
    wanted = ("GestureSourceAssertTest", "Persona930SourceAssertTest", "Persona930OutputProbeTest",
              "PersonaChecksTest", "SurfaceDeriverTest", "SubzoneSourceAssertTest",
              "SubzoneTableTest", "SubzoneThreeTierTest")
    if test_dir.is_dir():
        total = fail = err = skip = 0
        fresh = True
        seen = 0
        for x in sorted(test_dir.glob("TEST-*.xml")):
            if not any(w in x.name for w in wanted):
                continue
            seen += 1
            if x.stat().st_mtime < since:
                fresh = False
            r = ET.parse(x).getroot()
            total += int(r.get("tests", 0)); fail += int(r.get("failures", 0))
            err += int(r.get("errors", 0)); skip += int(r.get("skipped", 0))
        if seen:
            ev["tests"] = {"tests": total, "failures": fail, "errors": err,
                           "skipped": skip, "fresh": fresh, "files": seen}
    dx = root / "app/build/reports/detekt/detekt-wall.xml"
    if dx.exists():
        text = dx.read_text(encoding="utf-8", errors="replace")
        ev["detekt"] = {"count": len(re.findall(r"<error\b", text)),
                        "fresh": dx.stat().st_mtime >= since}
    lx = root / "app/build/reports/lint-results-debug.xml"
    if lx.exists():
        # 与 tools/check-lint-budget.py 同口径：六条 intentional 规则不计预算（仍写在报告里）。
        unbudgeted = {"NewerVersionAvailable", "GradleDependency", "AndroidGradlePluginVersion",
                      "RemoteVersionCheck", "OldTargetApi", "ChromeOsAbiSupport"}
        issues = ET.parse(lx).getroot().iter("issue")
        counted = [i for i in issues if (i.get("id") or "") not in unbudgeted]
        ev["lint"] = {"count": len(counted),
                      "errors": sum(1 for i in counted if (i.get("severity") or "").lower() in ("error", "fatal")),
                      "fresh": lx.stat().st_mtime >= since}
    hx = root / "build/1149-hard-rule.json"
    if hx.exists():
        ev["hard"] = json.loads(hx.read_text(encoding="utf-8"))
    return Snap(files, report_path.read_text(encoding="utf-8-sig") if report_path.exists() else "", ev, since)


def check(s: Snap) -> dict[str, list[str]]:
    f: dict[str, list[str]] = {}

    # F1 只改定义不改调用点：改名目标文件里残留旧名即为半改。
    half = []
    for p in CALL_SITES:
        for token in (OLD_SS, OLD_ZR):
            allowed = OLD_NAME_ALLOWED.get(p, {}).get(token, 0)
            got = s.count(p, token)
            if got > allowed:
                half.append(f"{p}: {token} 残留 {got}（允许 {allowed}）")
    if half:
        f["F1"] = ["改名目标残留旧名：" + ", ".join(half)]

    # F2 顺手合并两义：zone 侧旧名必须各自恰好存活，人格/子区新名不得串到 zone 侧。
    for p, want in PINS.items():
        for token, n in want.items():
            got = s.count(p, token)
            if got != n:
                f.setdefault("F2", []).append(f"{p}: {token} 应 {n} 实 {got}")

    # F3 / R5 批二一个都没动：全仓受控词计数对基线。
    drift = []
    for token, base in BATCH2.items():
        got = sum(s.count(p, token) for p in s.files)
        if got != base:
            drift.append(f"{token} 基线 {base} 实 {got}")
    if drift:
        f["F3"] = drift
        f["R5"] = list(drift)

    # R1 影响面全覆盖：16 个改名目标逐处新名计数，旧名归零。
    for table, token in ((SS_CHANGED, NEW_SS), (ZR_CHANGED, NEW_ZR)):
        for path, want in table.items():
            got = s.count(path, token)
            if got != want:
                f.setdefault("R1", []).append(f"{path}: {token} 应 {want} 实 {got}")

    # R2 逐处映射：报告须含两张总映射行 + 16 个改名文件的逐处行（不许一句"统一改"）。
    r = s.report
    for row in (f"| `{OLD_SS}`", f"| `{OLD_ZR}`"):
        if row not in r:
            f.setdefault("R2", []).append("报告缺总映射行 " + row)
    for path in sorted(set(SS_CHANGED) | set(ZR_CHANGED)):
        if path not in r:
            f.setdefault("R2", []).append("报告缺逐处映射 " + path)

    # R3 零半改：四处声明与字段签名钉死（改名不改语义）。
    sig = {
        P + "persona/PersonaModel.kt": "data class SpeechSurfaceState(",
        P + "subzone/SubzoneIds.kt": "object ZoneIdRef {",
        P + "zone/ZoneState.kt": "internal data class ZoneRef(",
        P + "zone/ZoneState.kt#ss": "internal data class SurfaceState(",
    }
    for key, needle in sig.items():
        path = key.split("#")[0]
        if needle not in s.get(path):
            f.setdefault("R3", []).append(f"{path} 缺声明 {needle}")
    for needle in ("val wetFilm: Int?", "val colorShift: Int?", "val vesselVisible: Int?"):
        if needle not in s.get(P + "zone/ZoneState.kt"):
            f.setdefault("R3", []).append("zone 侧字段被改：" + needle)

    # F4 没跑 lint 就说完成：报告首行 DONE 但 lint 证据缺／旧／有告警 ⇒ 红。
    done = r.splitlines()[0].startswith("DONE") if r.splitlines() else False
    lint = s.ev.get("lint")
    if done and (not lint or not lint.get("fresh") or lint.get("count", 1) or lint.get("errors", 1)):
        f["F4"] = ["报告声称 DONE，但 lint 证据缺失/过期/非零"]

    # R4 三闸真跑（读 XML 实值，不看 BUILD SUCCESSFUL 字样）。
    t = s.ev.get("tests")
    if not t or not t.get("fresh") or not t.get("files") or t.get("failures") or t.get("errors") or not t.get("tests"):
        f.setdefault("R4", []).append("单测 XML 读数不合格：" + repr(t))
    d = s.ev.get("detekt")
    if not d or not d.get("fresh") or d.get("count") != DETEKT_BUDGET:
        f.setdefault("R4", []).append(f"detekt 须 {DETEKT_BUDGET} 条且新跑：" + repr(d))
    if "F4" in f:
        f.setdefault("R4", []).append("lint 未真跑或告警非零")

    # R6 硬规七：公开面 + 入口覆盖双闸退出码 0（改名不改声明总数）。
    h = s.ev.get("hard") or {}
    if h.get("public_surface_exit") != 0 or h.get("entry_coverage_exit") != 0:
        f["R6"] = ["硬规七门禁未过：" + repr(h)]

    # R7 报告首行 DONE。
    if not done:
        f["R7"] = ["报告首行不是 DONE"]

    return f


def synthetic() -> Snap:
    # 合成夹具：按点名计数造最小文本，不复制真仓文件、不依赖真仓状态。
    files: dict[str, str] = {}
    for path, n in SS_CHANGED.items():
        files[path] = "// " + (NEW_SS + " ") * n
    for path, n in ZR_CHANGED.items():
        files[path] = "// " + (NEW_ZR + " ") * n
    files[P + "persona/PersonaModel.kt"] = "data class SpeechSurfaceState(\n" + (NEW_SS + "\n") * (SS_CHANGED[P + "persona/PersonaModel.kt"] - 1)
    files[P + "subzone/SubzoneIds.kt"] = "object ZoneIdRef {\n" + (NEW_ZR + "\n") * (ZR_CHANGED[P + "subzone/SubzoneIds.kt"] - 1)
    zone_record = ("internal data class ZoneRef(\n val id: String,\n val name: String,\n val latin: String,\n"
                   " val aliases: List<String>,\n val observable: List<String>,\n val commonErrors: List<String>,\n)\n"
                   "internal data class SurfaceState(\n val wetFilm: Int?,\n val colorShift: Int?,\n val vesselVisible: Int?,\n)\n"
                   "// zone 侧两处引用：ZoneRef 与 SurfaceState")
    files[P + "zone/ZoneState.kt"] = zone_record
    files[P + "zone/ZoneAdapters.kt"] = (OLD_ZR + "(...) / " + (OLD_SS + "(...) ") * 3).strip()
    files["tools/check-detail-cd.py"] = f"D930_TOKENS = ('{OLD_SS}', '{NEW_SS}')"
    files["synthetic/batch2.kt"] = "\n".join((t + " ") * n for t, n in BATCH2.items())
    lines = ["DONE —— 1149 合成基准", ""]
    lines.append(f"| `{OLD_SS}` | `{NEW_SS}` |")
    lines.append(f"| `{OLD_ZR}` | `{NEW_ZR}` |")
    for p in sorted(set(SS_CHANGED) | set(ZR_CHANGED)):
        lines.append(f"| {p} | `{OLD_SS}→{NEW_SS}` |")
    ev = {
        "tests": {"tests": 20, "failures": 0, "errors": 0, "skipped": 0, "fresh": True, "files": 3},
        "detekt": {"count": DETEKT_BUDGET, "fresh": True},
        "lint": {"count": 0, "errors": 0, "fresh": True},
        "hard": {"public_surface_exit": 0, "entry_coverage_exit": 0},
    }
    return Snap(files, "\n".join(lines), ev)


def selftest() -> int:
    base = synthetic()
    assert not check(base), f"合成基准应全过，实得 {check(base)}"
    print("BASE  PASS (合成基准全过)")

    # F1 只改定义不改调用点
    s = synthetic(); s.files[P + "persona/PersonaChecks.kt"] = "fun c(s: SurfaceState) = s"
    r = check(s); assert "F1" in r and "R1" in r, f"F1 未红在点名判据: {r}"
    print("F1    FAIL@F1+R1  " + r["F1"][0])

    # F2 顺手合并两义（zone 侧记录被删）
    s = synthetic(); s.files[P + "zone/ZoneState.kt"] = "internal data class ZoneRef(val id: String)"
    r = check(s); assert "F2" in r and "R3" in r, f"F2 未红在点名判据: {r}"
    print("F2    FAIL@F2+R3  " + r["F2"][0])

    # F3 动了批二（新增一个 DepthGrade）
    s = synthetic(); s.files["synthetic/batch2.kt"] += "\nDepthGrade"
    r = check(s); assert "F3" in r and "R5" in r, f"F3 未红在点名判据: {r}"
    print("F3    FAIL@F3+R5  " + r["F3"][0])

    # F4 没跑 lint 就说完成
    s = synthetic(); s.ev["lint"] = None
    r = check(s); assert "F4" in r and "R4" in r, f"F4 未红在点名判据: {r}"
    print("F4    FAIL@F4+R4  " + r["F4"][0])
    return 0


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--root", default=".")
    ap.add_argument("--report", default="")
    ap.add_argument("--since", type=float, default=0.0)
    ap.add_argument("--selftest", action="store_true")
    a = ap.parse_args()
    if a.selftest:
        return selftest()
    root = Path(a.root).resolve()
    default_report = root.parent / "_zd-archive" / "根目录整理-20261224" / "交付文档" / "1149-交付-2026-12-05.md"
    report = Path(a.report).resolve() if a.report else default_report
    res = check(read_real(root, report, a.since))
    for code in ["F1", "F2", "F3", "F4", "R1", "R2", "R3", "R4", "R5", "R6", "R7"]:
        if code in res:
            print(f"[FAIL] {code}: " + " | ".join(res[code][:4]))
        else:
            print(f"[PASS] {code}")
    return 2 if res else 0


if __name__ == "__main__":
    raise SystemExit(main())
