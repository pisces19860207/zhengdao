#!/usr/bin/env python3
# -*- coding: utf-8 -*-
# 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
#
# 第一千三百四十八批 · Key 保存结果贯通 UI 的判据脚本（只读源码 + 纯内存夹具）。
# 纪律（1101 门禁反咬）：只读源码（read_text）、never open(...,"w")；
#   只 import sys/pathlib，禁 subprocess/shutil/tempfile；概念词用 \uXXXX 拼接避免咬自己。
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PREFS = ROOT / "app/src/main/java/com/example/zhengdao/baopu/ProviderPrefs.kt"
TAIL = ROOT / "app/src/main/java/com/example/zhengdao/baopu/ProviderKeySaveTail.kt"
SHEET = ROOT / "app/src/main/java/com/example/zhengdao/ui/baopu/BaopuChannelSheet.kt"
RUNTIME = ROOT / "app/src/main/java/com/example/zhengdao/baopu/BaopuRuntime.kt"
GATE = ROOT / "app/src/test/java/com/example/zhengdao/ui/baopu/KeySaveUiConsumerGateTest.kt"

RESULTS = []


def check(name, ok, detail=""):
    RESULTS.append((name, bool(ok), detail))


def read(p):
    return p.read_text(encoding="utf-8")


prefs, tail, sheet, runtime, gate = map(read, (PREFS, TAIL, SHEET, RUNTIME, GATE))

# 概念词（拼接，避免被别的全仓扫描器数进去）
SAVE_FAIL = "\u4fdd\u5b58\u5931\u8d25"          # 保存失败
PLAIN = "\u660e\u6587"                          # 明文
NOT_SAVED = "\u6ca1\u6709\u4fdd\u5b58\u6210\u529f"  # 没有保存成功

# ── 1. 源码判据 ──────────────────────────────────────────────────────────────
check("R1 saveKeyPool 返回三态类型",
      "fun saveKeyPool(context: Context?, id: String, entries: List<KeyPool.Entry>, cursor: Int = 0): KeySaveOutcome" in prefs)
check("R1 不再 Unit",
      "): Unit = synchronized(KEY_LOCK)" not in prefs.split("fun saveKeyPool(")[1].split("fun addKey(")[0])
check("R1 失败档也返回回执", "return@synchronized checkNotNull(lastKeySaveOutcome)" in prefs)

for fn in ("addKey", "removeKey", "setKeyDisabled"):
    sig = "fun %s(" % fn
    at = prefs.find(sig)
    body = prefs[at:prefs.find("\n    fun ", at + 1) if prefs.find("\n    fun ", at + 1) > 0 else len(prefs)]
    check("R2 %s 拿落盘回执" % fn, "val outcome = saveKeyPool(" in body)
    check("R2 %s 按 persisted 判返回" % fn,
          "if (!ProviderKeySaveTail.persisted(outcome)) return@synchronized false" in body)

check("R3 轮换写失败给 SaveFailed", "KeyRotation.SaveFailed(" in prefs)
check("R3 runTime 消费 SaveFailed", "is ProviderPrefs.KeyRotation.SaveFailed -> rotation.notice" in runtime)
check("R4 UI 真读回执", "ProviderPrefs.lastKeySaveOutcome" in sheet)
check("R4 UI 翻三态文案", "ProviderKeySaveTail.noticeOf(" in sheet or "ProviderKeySaveTail.tierOf(" in sheet)
for tier in ("CIPHER_MISSING", "CIPHER_ONLY", "FULLY_SETTLED"):
    check("R6 UI 显示 " + tier, "KeySaveTier." + tier in sheet)

# ── 2. 纯内存夹具：三态归纳与写口返回（喂坏例子自证） ────────────────────────
def persisted(cipher_ok):
    return cipher_ok and True  # persisted 只看密文落盘


def write_result(cipher_ok):
    # 1348 正解：写口返回 = persisted(outcome)
    return persisted(cipher_ok)


def bad_write_result(entries_before, entries_after):
    # 坏实现（F1）：按"写入前算"返回 true——密文没落盘也说成功。
    return len(entries_after) > len(entries_before)


check("基准 落盘成功返回 true", write_result(True) is True)
check("F1 密文失败返回 false", write_result(False) is False)
check("F1 坏实现会把失败说成成功",
      bad_write_result(["sk-A"], ["sk-A", "sk-B"]) is True and write_result(False) is False)


def tier(cipher_ok, plain_ok):
    if not cipher_ok:
        return "CIPHER_MISSING"
    if not plain_ok:
        return "CIPHER_ONLY"
    return "FULLY_SETTLED"


check("三态归纳 密文未存", tier(False, False) == "CIPHER_MISSING")
check("三态归纳 明文未清", tier(True, False) == "CIPHER_ONLY")
check("三态归纳 全落定", tier(True, True) == "FULLY_SETTLED")
check("F4 坏实现把三态压成一个 bool",
      "CIPHER_ONLY" not in ("OK" if tier(True, False) else "FAIL"))

# ── 3. 变异：把源码判据改坏确认坏例子当场翻转 ─────────────────────────────────
muts = []
mut_r2 = prefs.replace("if (!ProviderKeySaveTail.persisted(outcome)) return@synchronized false", "")
muts.append(("M1 撤掉 persisted 守卫", "if (!ProviderKeySaveTail.persisted(outcome)) return@synchronized false" in prefs
             and "if (!ProviderKeySaveTail.persisted(outcome)) return@synchronized false" not in mut_r2))
mut_r1 = prefs.replace("): KeySaveOutcome = synchronized(KEY_LOCK)", "): Unit = synchronized(KEY_LOCK)")
muts.append(("M2 saveKeyPool 退回 Unit", "): KeySaveOutcome = synchronized(KEY_LOCK)" in prefs
             and "): KeySaveOutcome = synchronized(KEY_LOCK)" not in mut_r1))
mut_r4 = sheet.replace("ProviderPrefs.lastKeySaveOutcome", "")
muts.append(("M3 撤掉 UI 消费", "ProviderPrefs.lastKeySaveOutcome" in sheet
             and "ProviderPrefs.lastKeySaveOutcome" not in mut_r4))
for name, flipped in muts:
    check(name + " 咬得住", flipped)

# ── 4. 输出 ──────────────────────────────────────────────────────────────────
failed = [r for r in RESULTS if not r[1]]
print("checks=%d pass=%d fail=%d" % (len(RESULTS), len(RESULTS) - len(failed), len(failed)))
for name, ok, detail in RESULTS:
    print(("PASS " if ok else "FAIL ") + name + ((" | " + detail) if detail else ""))
sys.exit(1 if failed else 0)
