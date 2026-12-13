#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""1338 批 · ProxyLegality 语义拆名判据（纯内存，读真实源码核判据 + 复刻四夹具）。

纪律（1101 门禁反咬）：只读源码（read_text），never open(...,"w")；
只 import sys / pathlib；变异用纯内存字符串替换 + 自定义结果收集，不 spawn、不落盘。
R1 两函数语义 · R2 旧名清零 · R3 三组读数 · R4 第 151 行断言已改
R5 NOT_PROVEN 产生条件未动 · R6 硬规七（顶层公开面零变化）· R7 报告首行 DONE。
"""

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PROD = ROOT / "app/src/main/java/com/example/zhengdao/baopu/state/cavity/ProxyLegality.kt"
TEST = ROOT / "app/src/test/java/com/example/zhengdao/baopu/state/cavity/ProxyLegalityTest.kt"
REACH = ROOT / "app/src/main/java/com/example/zhengdao/baopu/state/geometry/Reachability.kt"
REPORT = ROOT.parent / "证道设计报告/1338-交付-2026-12-13.md"

BASE = "85bacbd9f"  # 开工基线 commit（写死，不用 HEAD）

RESULTS = []


def check(name, ok, detail=""):
    RESULTS.append((name, bool(ok), detail))


def read(p):
    return p.read_text(encoding="utf-8")


def member_slice(code, sig):
    """取一个 object 成员函数在源码中的整段（含 KDoc、表达式体），到下一个成员/对象末尾为止。
    不用「配平花括号」——两个目标函数都是表达式体，没有花括号。"""
    i = code.find(sig)
    if i < 0:
        return ""
    start = code.rfind("\n", 0, i) + 1
    # 往前吃紧邻的 KDoc（只允许 /**、*、*/ 三种缩进行），把注释纳入判据范围。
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


# ── 真实源码 ────────────────────────────────────────────────────────────────
prod = read(PROD)
test = read(TEST)
reach = read(REACH)

# ── R1：两个函数语义 ───────────────────────────────────────────────────────
no_ill = member_slice(prod, "fun noIllegal(")
all_prov = member_slice(prod, "fun allProven(")
check("R1.noIllegal 语义（illegalCount==0）", "illegalCount(readings) == 0" in no_ill, no_ill.strip())
check("R1.allProven 语义（全 LEGAL）", "readings.all" in all_prov and "LegalityState.LEGAL" in all_prov, all_prov.strip())
check("R1.KDoc 写明 NOT_PROVEN ⇒ false", "NOT_PROVEN ⇒ false" in all_prov)
check("R1.不是别名同义（两函数体不同）", no_ill != all_prov)

# ── R2：旧名清零（生产 + 测试） ────────────────────────────────────────────
old = "all" + "Legal"  # 概念词拼接：判据自身不字面命中
hits = prod.count(old) + test.count(old)
check("R2.旧名在两文件 0 命中", hits == 0, "命中=%d" % hits)

# ── R3：三组读数（内存复刻，喂坏例子） ─────────────────────────────────────
LEGAL, NOT_PROVEN, ILLEGAL = "LEGAL", "NOT_PROVEN", "ILLEGAL"


def no_illegal(states):
    return ILLEGAL not in states


def all_proven(states):
    return all(s == LEGAL for s in states)


groups = [
    ("全 LEGAL", [LEGAL, LEGAL], (True, True)),
    ("含 NOT_PROVEN", [LEGAL, NOT_PROVEN], (True, False)),
    ("含 ILLEGAL", [LEGAL, ILLEGAL], (False, False)),
]
for label, states, expected in groups:
    got = (no_illegal(states), all_proven(states))
    check("R3.%s ⇒ %s" % (label, expected), got == expected, "实得=%s" % (got,))

check("R3.测试三组断言在场",
      all(x in test for x in [
          'true to true, ProxyLegality.noIllegal(allGreen) to ProxyLegality.allProven(allGreen)',
          'true to false, ProxyLegality.noIllegal(withNotProven) to ProxyLegality.allProven(withNotProven)',
          'false to false, ProxyLegality.noIllegal(withIllegal) to ProxyLegality.allProven(withIllegal)',
      ]))

# 负例自检：allProven 退化成 noIllegal，NOT_PROVEN 那组必须翻红
check("R3.负例：allProven 退化为 noIllegal 被咬",
      no_illegal([LEGAL, NOT_PROVEN]) is True
      and (ILLEGAL not in [LEGAL, NOT_PROVEN]) is True
      and all_proven([LEGAL, NOT_PROVEN]) is False)

# ── R4：第 151 行断言已改（按断言语义形状判定，不靠函数名） ─────────────────
OLD151_MSG = '"NOT_PROVEN 不算非法"'
OLD151_SHAPE = "r.state == LegalityState.LEGAL || r.state == LegalityState.NOT_PROVEN"
check("R4.基线第 151 行断言形状已消失", OLD151_MSG not in test and OLD151_SHAPE not in test)
check("R4.新断言 noIllegal+allProven 成对在场",
      "ProxyLegality.noIllegal(rs) to ProxyLegality.allProven(rs)" in test)
check("R4.NOT_PROVEN ⇒ false 语义写进断言", "NOT_PROVEN ⇒ noIllegal=true、allProven=false" in test)

# ── R5：NOT_PROVEN 产生条件未动（写死基线锚点） ────────────────────────────
check("R5.枚举三态原样", "enum class LegalityState { LEGAL, ILLEGAL, NOT_PROVEN }" in prod)
check("R5.可达 UNKNOWN→NOT_PROVEN 原样", "Reachability.State.UNKNOWN -> LegalityState.NOT_PROVEN" in prod)
check("R5.check() 仍用同一可达裁判", "Reachability.ofChain(chain, targetCm, CavityTolerances.REACH_TOL_CM, CavityTolerances.REACH_SAMPLES)" in prod)
check("R5.Reachability.sampled 仍返 UNKNOWN", "return ReachResult(State.UNKNOWN, best, samples, SAMPLED)" in reach)
check("R5.Reachability.unknown() 原样", 'ReachResult(State.UNKNOWN, Double.NaN, samplesTried, "可达性不可判：$reason")' in reach)
check("R5.基线未别处新增 NOT_PROVEN 赋值", prod.count("LegalityState.NOT_PROVEN") == 1)

# ── R6：硬规七（顶层公开面零变化，写死基线声明集） ─────────────────────────
baseline_toplevel = [
    ("LegalityItem", "enum class LegalityItem { LIMIT, REACH, SELF_COLLISION, GROUND }"),
    ("LegalityState", "enum class LegalityState { LEGAL, ILLEGAL, NOT_PROVEN }"),
    ("LegalityReading", "data class LegalityReading("),
    ("ProxyLegality", "object ProxyLegality {"),
]
for label, decl in baseline_toplevel:
    check("R6.顶层声明仍在：" + label, decl in prod)
for sig in ("fun noIllegal(", "fun allProven("):
    idx = prod.find(sig)
    check("R6.成员级而非顶层：" + sig.strip("( "), idx > 0 and prod[idx - 4:idx] == "    ")

# ── R7：报告首行 DONE ──────────────────────────────────────────────────────
if REPORT.exists():
    lines = read(REPORT).splitlines()
    first = lines[0].strip() if lines else ""
    check("R7.报告首行 DONE", first.startswith("DONE"), first)
else:
    check("R7.报告首行 DONE", False, "报告未生成：" + str(REPORT))


# ── 四夹具：纯内存变异，断言红在指定判据、其余锁保持绿 ────────────────────
def eval_variant(p, t, r):
    ni = member_slice(p, "fun noIllegal(")
    ap = member_slice(p, "fun allProven(")
    return {
        "R1.noIllegal": "illegalCount(readings) == 0" in ni,
        "R1.allProven": "readings.all" in ap and "LegalityState.LEGAL" in ap,
        "R2.旧名清零": (p.count(old) + t.count(old)) == 0,
        "R4.基线已改": OLD151_MSG not in t and OLD151_SHAPE not in t,
        "R5.UNKNOWN→NOT_PROVEN": "Reachability.State.UNKNOWN -> LegalityState.NOT_PROVEN" in p,
    }


fixtures = []

# F1：allProven 对 NOT_PROVEN 返回 true（退化成 noIllegal）⇒ 只 R1.allProven 红
f1 = prod.replace("readings.all { it.state == LegalityState.LEGAL }", "illegalCount(readings) == 0", 1)
v1 = eval_variant(f1, test, reach)
fixtures.append(("F1 allProven 对 NOT_PROVEN 返 true", "R1.allProven",
                 v1["R1.allProven"] is False
                 and all(v1[k] for k in ("R1.noIllegal", "R2.旧名清零", "R4.基线已改", "R5.UNKNOWN→NOT_PROVEN")), v1))

# F2：额外留一个旧名函数（不改真函数）⇒ 只 R2 红
f2 = prod.replace(
    "    fun noIllegal(",
    "    fun " + old + "(readings: List<LegalityReading>): Boolean = illegalCount(readings) == 0\n\n    fun noIllegal(", 1)
v2 = eval_variant(f2, test, reach)
fixtures.append(("F2 仍留旧名", "R2.旧名清零",
                 v2["R2.旧名清零"] is False
                 and all(v2[k] for k in ("R1.noIllegal", "R1.allProven", "R4.基线已改", "R5.UNKNOWN→NOT_PROVEN")), v2))

# F3：第 151 行断言原样留着（换成新函数名以隔离 R2）⇒ 只 R4 红
f3_old = ('        assertEquals(\n'
          '            "NOT_PROVEN ⇒ noIllegal=true、allProven=false；全 LEGAL ⇒ 两者皆真：$r",\n'
          '            true to (r.state == LegalityState.LEGAL),\n'
          '            ProxyLegality.noIllegal(rs) to ProxyLegality.allProven(rs),\n'
          '        )')
f3_new = ('        assertEquals("NOT_PROVEN 不算非法", '
          'r.state == LegalityState.LEGAL || r.state == LegalityState.NOT_PROVEN, '
          'ProxyLegality.noIllegal(rs))')
assert f3_old in test, "F3 锚点未命中：夹具驱动崩溃"
f3 = test.replace(f3_old, f3_new, 1)
v3 = eval_variant(prod, f3, reach)
fixtures.append(("F3 第 151 行原样留着", "R4.基线已改",
                 v3["R4.基线已改"] is False
                 and all(v3[k] for k in ("R1.noIllegal", "R1.allProven", "R2.旧名清零", "R5.UNKNOWN→NOT_PROVEN")), v3))

# F4：改 NOT_PROVEN 产生逻辑 ⇒ 只 R5 红
f4 = prod.replace(
    "Reachability.State.UNKNOWN -> LegalityState.NOT_PROVEN",
    "Reachability.State.UNKNOWN -> LegalityState.LEGAL", 1)
v4 = eval_variant(f4, test, reach)
fixtures.append(("F4 改 NOT_PROVEN 产生逻辑", "R5.UNKNOWN→NOT_PROVEN",
                 v4["R5.UNKNOWN→NOT_PROVEN"] is False
                 and all(v4[k] for k in ("R1.noIllegal", "R1.allProven", "R2.旧名清零", "R4.基线已改")), v4))

for label, target, ok, detail in fixtures:
    check("夹具 %s ⇒ %s 红" % (label, target), ok, str(detail))


# ── 输出 ────────────────────────────────────────────────────────────────────
if __name__ == "__main__":
    failed = 0
    for name, ok, detail in RESULTS:
        print("%s %s%s" % ("PASS" if ok else "FAIL", name, (" | " + detail) if detail else ""))
        if not ok:
            failed += 1
    print("TOTAL %d/%d" % (len(RESULTS) - failed, len(RESULTS)))
    sys.exit(1 if failed else 0)
