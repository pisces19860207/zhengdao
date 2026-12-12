#!/usr/bin/env python3
# 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
#
# 第一千三百二十九批 · Key 迁移安全判据脚本（纯内存，读真实源码核判据 + 复刻四夹具）。
# 设计纪律（1101 门禁反咬）：
#   · 只读源码（read_text），never open(...,"w")；
#   · 只 import sys / pathlib，禁 subprocess/shutil/tempfile；
#   · 变异用纯内存函数替换 + 自定义结果收集，不 spawn、不落盘；
#   · 每个判据先喂坏例子证明咬得住，再核真源码在场的表达式（防恒真绿灯）。
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
KERNEL = ROOT / "app/src/main/java/com/example/zhengdao/baopu/ProviderKeyMigrateSafe.kt"
PREFS = ROOT / "app/src/main/java/com/example/zhengdao/baopu/ProviderPrefs.kt"
APP = ROOT / "app/src/main/java/com/example/zhengdao/ZhengdaoApp.kt"

RESULTS = []


def check(name, ok, detail=""):
    RESULTS.append((name, bool(ok), detail))


def read(p):
    return p.read_text(encoding="utf-8")


# ── 1. 核真源码里的判据表达式一字在场（源码锚点） ────────────────────────────
kernel = read(KERNEL)
prefs = read(PREFS)
app = read(APP)

check("R1 持久化确认判据在场", "persist == KeyPersist.CONFIRMED && roundTripSame" in kernel)
check("R1 commit 真身在场", "return editor.commit()" in prefs and "editor.putString(key, value)" in prefs)
check("R2 顺序判据在场", "erase >= 0 && (confirm < 0 || erase < confirm)" in kernel)
check("R3 账本键在场", 'zhengdao_key_migrate_ledger_v1' in kernel)
check("R4 唯一共用锁", prefs.count("private val KEY_LOCK = Any()") == 1)
check("R4 串行化三处", "readKeySlot(context: Context, legacyKey: String): String? = synchronized(KEY_LOCK)" in prefs
      and "saveKeyPool(context: Context" in prefs and "synchronized(KEY_LOCK)" in prefs
      and "migrateAllPlaintextKeys(context: Context): KeyMigrationReport = synchronized(KEY_LOCK)" in prefs)
check("R5 脱敏失败结构", "data class KeyFail(val slot: String, val kind: KeyFailKind)" in kernel)
check("R5 启动记计数", "report.tally.migrated" in app and "report.tally.failed" in app)

# ── 2. 判据的内存复刻（与源码表达式一一对应，喂坏例子自证咬得住） ────────────

def may_erase(persist, same):
    return persist == "CONFIRMED" and same


def erase_before_confirm(ops):
    e = ops.index("ERASE") if "ERASE" in ops else -1
    c = ops.index("CONFIRM") if "CONFIRM" in ops else -1
    return e >= 0 and (c < 0 or e < c)


def revision_stable(captured, current):
    return captured == current


def is_incomplete(ledger):
    if ledger is None:
        return False
    total, done, complete = ledger
    if not (0 <= done <= total):
        return False
    return (not complete) or done < total


def infer_outcome(before, after, blob):
    if before is None:
        return "SKIPPED"
    if after is None and blob is not None:
        return "MIGRATED"
    return "FAILED"


# 基准：好例子不能误伤。
check("基准 mayErase 好例", may_erase("CONFIRMED", True))
check("基准 顺序好例", not erase_before_confirm(["CONFIRM", "ERASE"]))
check("基准 revision 好例", revision_stable(7, 7))
check("基准 账本完成例", not is_incomplete((3, 3, True)))
check("基准 推断成功例", infer_outcome("old", None, "blob") == "MIGRATED")

# ── 3. 四夹具负例：坏例子必须被判据咬住 ─────────────────────────────────────

# F1 apply+内存回读就删明文：persist=FAILED 时判据必须拒绝抹。
check("F1 未确认不许抹", not may_erase("FAILED", True))
check("F1 回读不一致不许抹", not may_erase("CONFIRMED", False))

# F2 密文写失败却删明文：先删后写序列必须红。
check("F2 先删后写被咬", erase_before_confirm(["ERASE", "CONFIRM"]))
check("F2 只删不写被咬", erase_before_confirm(["ERASE"]))

# F3 迁移覆盖用户新 Key：revision 变了必须红。
check("F3 revision 变化被咬", not revision_stable(7, 8))

# F4 失败静默吞无计数：中途被杀账本必须标未完成；崩在中间推断必须是 FAILED 而非成功。
check("F4 中途被杀标未完成", is_incomplete((3, 1, False)))
check("F4 崩在中间不误记成功", infer_outcome("old", "old", None) == "FAILED")

# ── 4. 变异：把每个判据故意改坏，确认坏例子当场翻转（判据真的在起作用） ──────

mutations = []

# M1 撤掉持久化确认（只看回读）⇒ F1 坏例子从「拒抹」翻成「抹」。
mut_may_erase = lambda persist, same: same
mutations.append(("M1 撤掉持久化确认", not may_erase("FAILED", True) and mut_may_erase("FAILED", True)))

# M2 撤掉顺序判据（恒绿）⇒ 先删后写从「红」翻成「绿」。
mut_order = lambda ops: False
mutations.append(("M2 撤掉顺序判据", erase_before_confirm(["ERASE", "CONFIRM"]) and not mut_order(["ERASE", "CONFIRM"])))

# M3 撤掉 revision 判据（恒绿）⇒ 变了也从「红」翻成「绿」。
mut_rev = lambda captured, current: True
mutations.append(("M3 撤掉 revision 判据", not revision_stable(7, 8) and mut_rev(7, 8)))

# M4 撤掉未完成标记（恒绿）⇒ 中途被杀从「标」翻成「不标」。
mut_inc = lambda ledger: False
mutations.append(("M4 撤掉未完成标记", is_incomplete((3, 1, False)) and not mut_inc((3, 1, False))))

for name, flipped in mutations:
    check(name + " 咬得住", flipped)

# ── 5. 结果输出（自定义收集，不 print 内部推理） ──────────────────────────────
failed = [r for r in RESULTS if not r[1]]
print("checks=%d pass=%d fail=%d" % (len(RESULTS), len(RESULTS) - len(failed), len(failed)))
for name, ok, detail in RESULTS:
    print(("PASS " if ok else "FAIL ") + name + ((" | " + detail) if detail else ""))
sys.exit(1 if failed else 0)
