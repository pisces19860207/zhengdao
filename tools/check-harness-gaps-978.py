#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""check-harness-gaps-978.py —— 978 harness 六缺口源码门禁（只读、不跑 Gradle）。

判据（H1–H6 + F1–F5 + V1–V3）：
- H1 三批各两项、行为可观察（纯判据+测试）、可关闭（开关默认写明）：查六件判据 + 六开关 + 三测试类；
- H2 #14 红必须停：AcceptanceGate.judge 有 mustStop 且红样例必须拦；RunEngine 消费 mustStop 落 ABORTED；
- H3 #15 done 需证据：DoneJudge.judge 无证据 ⇒ NotDone + missing；RunEngine 消费 NotDone 不 settle DONE；
- H4 #2/#3 阈值进 kernel 并写来源：BaopuKernel.Harness 五个阈值 + FailurePolicy/ModelRetry/TokenCircuit 委托；
- H5 缺参 absent：TokenCircuit.read(null,null)=Absent + AppendArbiter 缺尺子 ABSENT（不按 0）；
- H6 新增顶层声明：新包全 internal（公开面不变）+ 入口覆盖 count lock 4/4（另跑 check-entry-coverage --strict）。

F1 红样例仍放行 ⇒ RED；F2 无证据也 done ⇒ RED；F3 阈值写死调用处 ⇒ RED；
F4 token 拿不到按 0 ⇒ RED；F5 全齐 ⇒ GREEN。
V1 关 #14 拦 / V2 done 无条件过 / V3 阈值移回调用处 ⇒ 三条必须红。

用法：
    python3 tools/check-harness-gaps-978.py             # 判红（真仓只读扫描）
    python3 tools/check-harness-gaps-978.py --selftest  # F1–F5 + V1–V3 临时目录夹具
退出码：0 全绿；1 有红；2 基建缺失。
"""
from __future__ import annotations

import argparse
import re
import sys
import tempfile
from pathlib import Path

try:
    sys.stdout.reconfigure(errors="replace")
except Exception:  # noqa: BLE001
    pass

E_OK, E_RED, E_INFRA = 0, 1, 2

HARNESS = Path("app/src/main/java/com/example/zhengdao/baopu/harness")
TESTDIR = Path("app/src/test/java/com/example/zhengdao/baopu/harness")
KERNEL = Path("app/src/main/java/com/example/zhengdao/baopu/kernel/BaopuKernel.kt")
ENGINE = Path("app/src/main/java/com/example/zhengdao/baopu/agent/RunEngine.kt")
FP = Path("app/src/main/java/com/example/zhengdao/baopu/agent/FailurePolicy.kt")
ASM = Path("app/src/main/java/com/example/zhengdao/baopu/ContextAssembler.kt")

FILES = {
    "switch": HARNESS / "HarnessSwitches.kt",
    "retry": HARNESS / "ModelRetry.kt",
    "token": HARNESS / "TokenCircuit.kt",
    "env": HARNESS / "EnvBaseline.kt",
    "append": HARNESS / "AppendArbiter.kt",
    "accept": HARNESS / "AcceptanceGate.kt",
    "done": HARNESS / "DoneJudge.kt",
    "tloop": TESTDIR / "HarnessLoopTest.kt",
    "tctx": TESTDIR / "HarnessContextTest.kt",
    "tcomp": TESTDIR / "HarnessCompletionTest.kt",
    "kernel": KERNEL,
    "engine": ENGINE,
    "fp": FP,
    "asm": ASM,
}


def strip_comments(src: str) -> str:
    """剥 // 与嵌套 /* */，保留字符串字面量（KDoc 里的词不算命中）。"""
    out: list[str] = []
    i, n = 0, len(src)
    depth = 0
    in_str = False
    esc = False
    while i < n:
        c = src[i]
        if in_str:
            out.append(c)
            if esc:
                esc = False
            elif c == '\\':
                esc = True
            elif c == '"':
                in_str = False
            i += 1
            continue
        if depth:
            if c == '/' and i + 1 < n and src[i + 1] == '*':
                depth += 1
                out.append('  ')
                i += 2
                continue
            if c == '*' and i + 1 < n and src[i + 1] == '/':
                depth -= 1
                out.append('  ')
                i += 2
                continue
            out.append('\n' if c == '\n' else ' ')
            i += 1
            continue
        if c == '"':
            in_str = True
            out.append(c)
            i += 1
            continue
        if c == '/' and i + 1 < n and src[i + 1] == '/':
            while i < n and src[i] != '\n':
                out.append(' ')
                i += 1
            continue
        if c == '/' and i + 1 < n and src[i + 1] == '*':
            depth = 1
            out.append('  ')
            i += 2
            continue
        out.append(c)
        i += 1
    return ''.join(out)


def load(root: Path, files=FILES) -> dict[str, str] | None:
    src = {}
    for key, rel in files.items():
        p = root / rel
        if not p.is_file():
            print("::error title=harness978::缺文件 %s" % rel)
            return None
        src[key] = strip_comments(p.read_text(encoding="utf-8", errors="replace"))
    # H4「写来源」在 KDoc 里 —— 剥注释后看不到，单独留一份原文给来源判据。
    src["kernel_raw"] = (root / KERNEL).read_text(encoding="utf-8", errors="replace")
    return src


def findings(src: dict[str, str]) -> list[str]:
    """返回红码列表；空 = 绿。"""
    red: list[str] = []

    def need(cond: bool, code: str) -> None:
        if not cond:
            red.append(code)

    # ── H1 六件判据 + 六开关 + 三测试类 ──
    for key, sym in [
        ("retry", "object ModelRetry"), ("token", "object TokenCircuit"),
        ("env", "object EnvBaseline"), ("append", "object AppendArbiter"),
        ("accept", "object AcceptanceGate"), ("done", "object DoneJudge"),
    ]:
        need(sym in src[key], "H1_MISSING_JUDGE:" + key)
    for sw in [
        "MODEL_RETRY_ENABLED_DEFAULT", "TOKEN_CIRCUIT_ENABLED_DEFAULT",
        "ENV_BASELINE_ENABLED_DEFAULT", "APPEND_ARBITRATION_ENABLED_DEFAULT",
        "ACCEPTANCE_GATE_ENABLED_DEFAULT", "DONE_EVIDENCE_ENABLED_DEFAULT",
    ]:
        need(sw in src["switch"] and "true" in src["switch"], "H1_SWITCH:" + sw)
    for key in ("tloop", "tctx", "tcomp"):
        need("@Test" in src[key], "H1_TEST:" + key)

    # ── H4 阈值进 kernel + 写来源 + 委托（F3/V3）──
    for const in [
        "RETRY_MAX_ATTEMPTS", "RETRY_BASE_MS", "RETRY_MAX_MS",
        "TOKEN_CIRCUIT_LIMIT", "ENV_BASELINE_MAX_CHARS", "APPEND_TOKEN_BUDGET",
        "ACCEPT_RED_LIMIT", "DONE_MIN_EVIDENCE",
    ]:
        need("const val " + const in src["kernel"], "H4_KERNEL_CONST:" + const)
    need(src["kernel_raw"].count("来源：") >= 5, "H4_KERNEL_SOURCE")
    need("BaopuKernel.Harness.RETRY_MAX_ATTEMPTS" in src["fp"], "H4_FP_DELEGATE")
    need("BaopuKernel.Harness.RETRY_BASE_MS" in src["fp"], "H4_FP_BASE")
    need("BaopuKernel.Harness.RETRY_MAX_MS" in src["fp"], "H4_FP_MAX")
    need("BaopuKernel.Harness.RETRY_MAX_ATTEMPTS" in src["retry"], "H4_RETRY_DELEGATE")
    need("BaopuKernel.Harness.RETRY_BASE_MS" in src["retry"], "H4_RETRY_BASE")
    need("BaopuKernel.Harness.TOKEN_CIRCUIT_LIMIT" in src["token"], "H4_TOKEN_DELEGATE")
    need("BaopuKernel.Harness.ENV_BASELINE_MAX_CHARS" in src["env"], "H4_ENV_DELEGATE")
    need("BaopuKernel.Harness.APPEND_TOKEN_BUDGET" in src["append"], "H4_APPEND_DELEGATE")
    need("BaopuKernel.Harness.ACCEPT_RED_LIMIT" in src["accept"], "H4_ACCEPT_DELEGATE")
    need("BaopuKernel.Harness.DONE_MIN_EVIDENCE" in src["done"], "H4_DONE_DELEGATE")
    # F3：调用处不许写死阈值字面量（RetrySpec 默认构造、TokenCircuit 默认 limit）
    need(not re.search(r"RetrySpec\(\s*maxAttempts\s*=\s*2\b", src["retry"]), "F3_RETRY_LITERAL")
    need(not re.search(r"limit\s*:\s*Long\s*=\s*1_800_000", src["token"]), "F3_TOKEN_LITERAL")
    need(not re.search(r"backoffBaseMs\s*:\s*Long\s*=\s*500L", src["fp"]), "F3_FP_LITERAL")

    # ── H5 缺参 absent（F4）──
    need("else -> TokenReading.Absent" in src["token"], "H5_TOKEN_ABSENT")
    need("CircuitVerdict.Absent" in src["token"], "H5_CIRCUIT_ABSENT")
    need("require(reason.isNotBlank())" in src["token"], "H5_ABSENT_REASON")
    need("ABSENT" in src["append"] and "usedTokens = -1" in src["append"], "H5_APPEND_ABSENT")

    # ── H2 #14 可拦（F1）──
    need("mustStop" in src["accept"] and "enabled && tier == AcceptanceTier.RED" in src["accept"],
         "H2_MUST_STOP")
    need("mustStop" in src["tcomp"] and "红样例必须拦" in src["tcomp"], "H2_F1_TEST")
    need("acceptance.mustStop" in src["engine"] and 'RunState.ABORTED, "AcceptanceRed"' in src["engine"],
         "H2_ENGINE_BLOCK")
    need("AcceptanceGate.fromContract(roundContractStatus)" in src["engine"], "H2_ENGINE_LAYERS")

    # ── H3 #15 done 需证据（F2）──
    need("DoneVerdict.NotDone" in src["done"] and "missing" in src["done"], "H3_NOT_DONE")
    need("solid && count >= minEvidence" in src["done"], "H3_EVIDENCE_GATE")
    need("if (!enabled) return DoneVerdict.Disabled" in src["done"], "H3_SWITCH_RETURN")
    need("DoneJudge.notice(doneVerdict)" in src["engine"] and 'RunState.ABORTED, "DoneEvidenceMissing"' in src["engine"],
         "H3_ENGINE_GATE")
    need("无证据必须不 done" in src["tcomp"], "H3_F2_TEST")

    # ── H6 新包全 internal（公开面不变）──
    for key in ("switch", "retry", "token", "env", "append", "accept", "done"):
        need("internal " in src[key], "H6_INTERNAL:" + key)

    return red


def run(root: Path, selftest: bool) -> int:
    src = load(root)
    if src is None:
        return E_INFRA
    red = findings(src)
    if selftest:
        return selftest_main(root, src, red)
    if red:
        for r in red:
            print("::error title=harness978::%s" % r)
        print("harness978 RED: %d 项" % len(red))
        return E_RED
    print("harness978 GREEN: H1–H6 全过（0 红）")
    return E_OK


def drill(name: str, want_red: bool, got: list[str], must: str, failures: list[str]) -> None:
    ok = (len(got) > 0) if want_red else (len(got) == 0)
    if not ok:
        failures.append("%s: got=%s" % (name, got))
        return
    if want_red and must and not any(must in g for g in got):
        failures.append("%s: 没咬在 %s（实际 %s）" % (name, must, got))


def selftest_main(root: Path, base_src: dict[str, str], base_red: list[str]) -> int:
    failures: list[str] = []
    drill("F5_green", False, base_red, "", failures)

    def mut(name: str, key: str, old: str, new: str, want: str):
        if old not in base_src[key]:
            failures.append(name + ": 变异锚点不存在")
            return
        s2 = dict(base_src)
        s2[key] = s2[key].replace(old, new, 1)
        drill(name, True, findings(s2), want, failures)

    # F1：#14 红样例仍放行（去掉 mustStop）⇒ RED
    mut("F1_红样例仍放行", "accept",
        "enabled && tier == AcceptanceTier.RED", "false", "H2_MUST_STOP")
    # F2：#15 无证据也 done（去掉证据门槛）⇒ RED
    mut("F2_无证据也done", "done",
        "solid && count >= minEvidence", "true", "H3_EVIDENCE_GATE")
    # F3：#2 阈值写死在调用处 ⇒ RED
    mut("F3_阈值写死", "retry",
        "maxAttempts = BaopuKernel.Harness.RETRY_MAX_ATTEMPTS", "maxAttempts = 2", "H4_RETRY_DELEGATE")
    # F4：token 拿不到按 0（Absent 改 Present(0)）⇒ RED
    mut("F4_token按0", "token",
        "else -> TokenReading.Absent(\"本轮模型没回 usage（prompt/completion token 两侧都缺）\")",
        "else -> TokenReading.Present(0L)", "H5_TOKEN_ABSENT")
    # V1：关掉 #14 的拦 ⇒ RED
    mut("V1_关拦", "accept",
        "val mustStop = enabled && tier == AcceptanceTier.RED", "val mustStop = false",
        "H2_MUST_STOP")
    # V2：让 done 无条件通过 ⇒ RED
    mut("V2_done无条件", "done",
        "if (!enabled) return DoneVerdict.Disabled", "return DoneVerdict.Done", "H3_SWITCH_RETURN")
    # V3：阈值移回调用处（token limit 写死）⇒ RED
    mut("V3_阈值回调用处", "token",
        "limit: Long = LIMIT", "limit: Long = 1_800_000L", "F3_TOKEN_LITERAL")
    # V3b FailurePolicy 阈值回写死
    mut("V3b_FP阈值回写死", "fp",
        "val backoffBaseMs: Long = BaopuKernel.Harness.RETRY_BASE_MS",
        "val backoffBaseMs: Long = 500L", "F3_FP_LITERAL")

    if failures:
        for f in failures:
            print("::error title=harness978-selftest::%s" % f)
        print("harness978 SELFTEST RED: %d 项失败" % len(failures))
        return E_RED
    print("harness978 SELFTEST GREEN: F1–F5 全咬 + V1–V3 全红（7 变异）")
    return E_OK


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--selftest", action="store_true")
    ap.add_argument("--root", default=".")
    args = ap.parse_args()
    return run(Path(args.root).resolve(), args.selftest)


if __name__ == "__main__":
    raise SystemExit(main())
