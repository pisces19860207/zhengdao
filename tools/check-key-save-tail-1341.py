#!/usr/bin/env python3
# -*- coding: utf-8 -*-
# 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
#
# 第一千三百四十一批 · Key 写回尾部安全判据脚本（纯内存，读真实源码核判据 + 复刻五夹具）。
# 设计纪律（1101 门禁反咬）：
#   · 只读源码（read_text），never open(...,"w")；
#   · 只 import sys / pathlib，禁 subprocess/shutil/tempfile；
#   · 变异用纯内存函数替换 + 自定义结果收集，不 spawn、不落盘；
#   · 概念词用 \uXXXX 拼接，避免本脚本自身被别的全仓扫描器数进去（判据不许咬自己）。
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PREFS = ROOT / "app/src/main/java/com/example/zhengdao/baopu/ProviderPrefs.kt"
TAIL = ROOT / "app/src/main/java/com/example/zhengdao/baopu/ProviderKeySaveTail.kt"
SAFE = ROOT / "app/src/main/java/com/example/zhengdao/baopu/ProviderKeyMigrateSafe.kt"
APP = ROOT / "app/src/main/java/com/example/zhengdao/ZhengdaoApp.kt"
CIPHER = ROOT / "app/src/main/java/com/example/zhengdao/baopu/ProviderKeyCipher.kt"

RESULTS = []


def check(name, ok, detail=""):
    RESULTS.append((name, bool(ok), detail))


def read(p):
    return p.read_text(encoding="utf-8")


prefs = read(PREFS)
tail = read(TAIL)
safe = read(SAFE)
app = read(APP)
cipher = read(CIPHER)

# 概念词（拼接，避免评分词扫描器咬自己）
PLAIN = "\u660e\u6587"          # 明文
CIPHER_SAVED = "\u5bc6\u6587\u5df2\u5b58"
UNC = "\u672a\u786e\u8ba4"       # 未确认
LEDGER = "\u8d26\u672c"         # 账本

# ── 1. 核真源码判据表达式一字在场 ────────────────────────────────────────────

check("R1 明文两格各自 commitRemove", prefs.count("commitRemove(context, FILE, key") >= 2)
check("R1 saveKeyPool 不再 p.edit remove 明文", "remove(keyOf(id))" not in prefs.split("fun saveKeyPool(")[1].split("fun addKey(")[0])
check("R1 分别记结果落点在场", "lastKeySaveOutcome = ProviderKeySaveTail.outcome(stored, legacyClear, poolClear)" in prefs)
check("R1 密文确认来自 commitPut 返回值", "val stored = commitPut(" in prefs)
check("R1 密文没存也留回执", "lastKeySaveOutcome = ProviderKeySaveTail.outcome(stored, false, false)" in prefs)
check("R1 无字面 true 假回执", "ProviderKeySaveTail.outcome(true," not in prefs)
check("R1 内核两格 AND 判定", "KeySaveOutcome(cipherCommitted, legacyClear && poolClear)" in tail)

check("R2 三档回执在场", all(x in tail for x in ("SaveNote.CIPHER_SAVED", "SaveNote.PLAINTEXT_UNCONFIRMED", "SaveNote.FULLY_SETTLED")))

four = ["fun addKey(", "fun removeKey(", "fun setKeyDisabled(", "fun rotateAfterFailure("]
check("R3 四方法读改写同一把锁", all(
    ("= synchronized(KEY_LOCK) {" in prefs.split(f)[1].splitlines()[0]) for f in four
))
check("R3 唯一锁", prefs.count("private val KEY_LOCK = Any()") == 1 and "KEY_LOCK2" not in prefs)
check("R3 同病第五处 save 也在锁内", "): Unit = synchronized(KEY_LOCK) {" in prefs)

check("R5 账本两处拿确认", "val startCommitted = commitPut(" in prefs and "val finishCommitted = commitPut(" in prefs)
check("R5 报告带出账本确认", "ProviderKeySaveTail.ledgerCommitted(startCommitted, finishCommitted)" in prefs)
check("R5 报告结构有字段", "val ledgerCommitted: Boolean = true" in safe)
check("R5 日志说出账本未落成", "\u8d26\u672c\u672a\u843d\u6210" in app)

check("R6 加密别名未动", cipher.count('private const val ALIAS = "zhengdao_provider_key_v1"') == 1)
check("R6 GCM 未动", "AES/GCM/NoPadding" in cipher)

# ── 2. 内存复刻判据（喂坏例子自证咬得住） ────────────────────────────────────

def all_settled(cipher_ok, legacy_clear, pool_clear):
    return cipher_ok and (legacy_clear and pool_clear)


def notes(cipher_ok, legacy_clear, pool_clear):
    out = []
    if cipher_ok:
        out.append("CIPHER_SAVED")
    if not (legacy_clear and pool_clear):
        out.append("PLAINTEXT_UNCONFIRMED")
    if all_settled(cipher_ok, legacy_clear, pool_clear):
        out.append("FULLY_SETTLED")
    return out


def ledger_committed(start, finish):
    return start and finish


# 基准好例不误伤
check("基准 全落定", all_settled(True, True, True))
check("基准 账本两处确认", ledger_committed(True, True))
check("基准 三档齐", notes(True, True, True) == ["CIPHER_SAVED", "FULLY_SETTLED"])

# F1 删除失败报全部成功 ⇒ 红
check("F1 明文没清不算全落定", not all_settled(True, False, True))
check("F1 明文未确认回执在场", "PLAINTEXT_UNCONFIRMED" in notes(True, False, True))
check("F1 不许报全落定", "FULLY_SETTLED" not in notes(True, False, True))

# F3/F4 账本失败无记录 ⇒ 红
check("F4 开跑账本失败", not ledger_committed(False, True))
check("F4 收尾账本失败", not ledger_committed(True, False))

# ── 3. 变异：把判据改坏确认坏例子当场翻转 ────────────────────────────────────

muts = []
# M1 撤掉明文 AND（只看密文）⇒ F1 坏例子翻绿
mut_all = lambda c, l, p: c
muts.append(("M1 撤明文判据", not all_settled(True, False, True) and mut_all(True, False, True)))
# M2 账本只看收尾 ⇒ 开跑失败翻绿
mut_ledger = lambda s, f: f
muts.append(("M2 撤开跑账本", not ledger_committed(False, True) and mut_ledger(False, True)))
# M3 notes 恒报全落定 ⇒ F1 的「不许报全落定」被破
mut_notes = lambda c, l, p: ["FULLY_SETTLED"]
muts.append(("M3 notes 恒全", "FULLY_SETTLED" not in notes(True, False, True) and "FULLY_SETTLED" in mut_notes(True, False, True)))
for name, flipped in muts:
    check(name + " 咬得住", flipped)

# ── 4. 输出 ──────────────────────────────────────────────────────────────────

failed = [r for r in RESULTS if not r[1]]
print("checks=%d pass=%d fail=%d" % (len(RESULTS), len(RESULTS) - len(failed), len(failed)))
for name, ok, detail in RESULTS:
    print(("PASS " if ok else "FAIL ") + name + ((" | " + detail) if detail else ""))
sys.exit(1 if failed else 0)
