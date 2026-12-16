#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""1351 批 · allProven 空输入判据（纯内存，读真实源码核判据 + 复刻两夹具）。

纪律：只读源码（read_text），不落盘、不 spawn。
R1 空集合不再返回 true（用例）· R2 KDoc 写明「无读数 ≠ 已证明」
R3 既有三组用例仍绿 · R4 不改 NOT_PROVEN 产生条件 · R5 硬规七（公开面零变）
R6 报告首行 DONE。
夹具：F1 恢复 vacuous truth ⇒ 仅 R1 红；F2 删空集合 KDoc ⇒ 仅 R2 红。
"""

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PROD = ROOT / "app/src/main/java/com/example/zhengdao/baopu/state/cavity/ProxyLegality.kt"
TEST = ROOT / "app/src/test/java/com/example/zhengdao/baopu/state/cavity/ProxyLegalityTest.kt"
REACH = ROOT / "app/src/main/java/com/example/zhengdao/baopu/state/geometry/Reachability.kt"
REPORT = ROOT / "docs/批次报告/1351-交付-2026-12-16.md"

RESULTS = []


def check(name, ok, detail=""):
    RESULTS.append((name, bool(ok), detail))


def read(p):
    return p.read_text(encoding="utf-8")


def member_slice(code, sig):
    """取 object 成员函数整段（含紧邻 KDoc、表达式体），到下一个成员/对象末尾为止。"""
    i = code.find(sig)
    if i < 0:
        return ""
    start = code.rfind("\n", 0, i) + 1
    lines = code.splitlines(keepends=True)
    offsets = []
    acc = 0
    for ln in lines:
        offsets.append(acc)
        acc += len(ln)
    li = next((n for n, o in enumerate(offsets) if o == start), -1)
    while li > 0:
        prev = lines[li - 1].strip()
        if prev.startswith("*") or prev.startswith("/*"):
            li -= 1
            start = offsets[li]
        else:
            break
    ends = []
    for marker in ("\n    fun ", "\n    private fun ", "\n    val ", "\n}"):
        j = code.find(marker, i)
        if j >= 0:
            ends.append(j)
    return code[start:min(ends) if ends else len(code)]


# ── 判据函数（纯文本，供真实源码与内存变异共用） ─────────────────────────────
def r1_ok(p, t):
    ap = member_slice(p, "fun allProven(")
    body_ok = "readings.isNotEmpty()" in ap and "readings.all" in ap and "LegalityState.LEGAL" in ap
    test_ok = (
        "空读数不算已证明_allProven对空集合返false" in t
        and "ProxyLegality.allProven(empty)" in t
        and "assertFalse" in t
    )
    return body_ok and test_ok


def r2_ok(p):
    ap = member_slice(p, "fun allProven(")
    return "空读数 ⇒ false" in ap and "无读数 ≠ 已证明" in ap


def r3_ok(t):
    return all(x in t for x in [
        'true to true, ProxyLegality.noIllegal(allGreen) to ProxyLegality.allProven(allGreen)',
        'true to false, ProxyLegality.noIllegal(withNotProven) to ProxyLegality.allProven(withNotProven)',
        'false to false, ProxyLegality.noIllegal(withIllegal) to ProxyLegality.allProven(withIllegal)',
    ])


def r4_ok(p, r):
    return (
        "enum class LegalityState { LEGAL, ILLEGAL, NOT_PROVEN }" in p
        and "Reachability.State.UNKNOWN -> LegalityState.NOT_PROVEN" in p
        and "Reachability.ofChain(chain, targetCm, CavityTolerances.REACH_TOL_CM, CavityTolerances.REACH_SAMPLES)" in p
        and "return ReachResult(State.UNKNOWN, best, samples, SAMPLED)" in r
        and 'ReachResult(State.UNKNOWN, Double.NaN, samplesTried, "可达性不可判：$reason")' in r
        and p.count("LegalityState.NOT_PROVEN") == 1
    )


def r5_ok(p):
    decls = [
        "enum class LegalityItem { LIMIT, REACH, SELF_COLLISION, GROUND }",
        "enum class LegalityState { LEGAL, ILLEGAL, NOT_PROVEN }",
        "data class LegalityReading(",
        "object ProxyLegality {",
    ]
    if not all(d in p for d in decls):
        return False
    for sig in ("fun noIllegal(", "fun allProven("):
        idx = p.find(sig)
        if not (idx > 0 and p[idx - 4:idx] == "    "):
            return False
    return True


prod = read(PROD)
test = read(TEST)
reach = read(REACH)

# ── 真实源码判据 ────────────────────────────────────────────────────────────
check("R1.allProven 拒绝空集合（isNotEmpty 守卫）且空集合负例在场", r1_ok(prod, test))
check("R2.KDoc 写明空集合语义「无读数 ≠ 已证明」", r2_ok(prod))
check("R3.既有三组读数断言原样在场", r3_ok(test))
check("R4.NOT_PROVEN 产生条件未动", r4_ok(prod, reach))
check("R5.硬规七：顶层声明集合不变、两函数仍是 object 成员", r5_ok(prod))

if REPORT.exists():
    lines = read(REPORT).splitlines()
    first = lines[0].strip() if lines else ""
    check("R6.报告首行 DONE", first.startswith("DONE"), first)
else:
    check("R6.报告首行 DONE", False, "报告未生成：" + str(REPORT))


# ── 夹具：纯内存变异，断言红在指定判据、其余锁保持绿 ───────────────────────
def eval_variant(p, t):
    return {
        "R1": r1_ok(p, t),
        "R2": r2_ok(p),
        "R3": r3_ok(t),
        "R4": r4_ok(p, reach),
        "R5": r5_ok(p),
    }


fixtures = []

# F1：allProven 恢复 Kotlin all 的 vacuous truth（去掉 isNotEmpty）⇒ 仅 R1 红
fixed_body = "readings.isNotEmpty() && readings.all { it.state == LegalityState.LEGAL }"
buggy_body = "readings.all { it.state == LegalityState.LEGAL }"
assert fixed_body in prod, "F1 锚点未命中：夹具驱动崩溃"
f1 = prod.replace(fixed_body, buggy_body, 1)
v1 = eval_variant(f1, test)
fixtures.append(("F1 allProven(emptyList()) == true", "R1",
                 v1["R1"] is False and all(v1[k] for k in ("R2", "R3", "R4", "R5")), v1))

# F2：删掉 KDoc 里的空集合语义 ⇒ 仅 R2 红
empty_doc = (
    "     * 空读数 ⇒ false：无读数 ≠ 已证明；Kotlin 的 all 对空集合返回 true 是真空真，\n"
    "     * 不能把「没有代理体/没有读数」当成全部证明合法。\n"
)
assert empty_doc in prod, "F2 锚点未命中：夹具驱动崩溃"
f2 = prod.replace(empty_doc, "", 1)
v2 = eval_variant(f2, test)
fixtures.append(("F2 没写空集合语义", "R2",
                 v2["R2"] is False and all(v2[k] for k in ("R1", "R3", "R4", "R5")), v2))

for label, target, ok, detail in fixtures:
    check("夹具 %s ⇒ %s 红" % (label, target), ok, str(detail))


if __name__ == "__main__":
    failed = 0
    for name, ok, detail in RESULTS:
        print("%s %s%s" % ("PASS" if ok else "FAIL", name, (" | " + detail) if detail else ""))
        if not ok:
            failed += 1
    print("TOTAL %d/%d" % (len(RESULTS) - failed, len(RESULTS)))
    sys.exit(1 if failed else 0)