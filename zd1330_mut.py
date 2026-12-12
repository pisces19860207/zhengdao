# -*- coding: utf-8 -*-
"""1330 变异脚本：对生产源码做 4 个坏变异，逐一跑 zd1330_gate.py，
断言每个变异都红在指定判据上，再还原并核 sha。
纪律：归一换行匹配、原行尾写回、字节还原、断言红在哪条（不只断言"有红"）。
"""
import os, sys, subprocess, hashlib

TREE = os.path.dirname(os.path.abspath(__file__))
NOTES = os.path.join(TREE, "app/src/main/java/com/example/zhengdao/baopu/calibration/RecognizableNotes.kt")
EXTRA = os.path.join(TREE, "app/src/main/java/com/example/zhengdao/baopu/calibration/RecognizableMutProbe.kt")

def sha(p):
    with open(p,"rb") as f: return hashlib.sha256(f.read()).hexdigest()

def read_norm(p):
    b=open(p,"rb").read()
    crlf = b"\r\n" in b
    return b.decode("utf-8").replace("\r\n","\n"), crlf

def write_back(p, text, crlf):
    data = text.replace("\n","\r\n") if crlf else text
    with open(p,"wb") as f: f.write(data.encode("utf-8"))

def run_gate():
    r = subprocess.run([sys.executable, os.path.join(TREE,"zd1330_gate.py")],
                       cwd=TREE, capture_output=True, text=True, encoding="utf-8", errors="replace")
    return r.stdout + r.stderr

orig, crlf = read_norm(NOTES)
orig_sha = sha(NOTES)

MUTS = [
    # (name, transform(notes_text)->text, 期望红的判据关键词)
    ("F1 无人调用",
     lambda t: t.replace("is SheetLoadResult.Loaded -> loaded.sheet.recognizableLines()",
                         "is SheetLoadResult.Loaded -> emptyList<String>()"),
     "R2 生产唯一调用锚"),
    ("F2 两处各取",
     lambda t: t,  # 特殊：另建一个生产文件加第二处调用
     "R6 全仓生产消费者恰好 1"),
    ("F3 重拼行头(常态档混进)",
     lambda t: t.replace("is SheetLoadResult.Loaded -> loaded.sheet.recognizableLines()",
                         'is SheetLoadResult.Loaded -> listOf("[角色卡] 鼻=适中")'),
     "R3b 不重拼/不补值"),
    ("F4 编未落码值",
     lambda t: t.replace("is SheetLoadResult.Loaded -> loaded.sheet.recognizableLines()",
                         'is SheetLoadResult.Loaded -> loaded.sheet.recognizableLines() + listOf("音高=低沉")'),
     "R3b 不重拼/不补值"),
]

results=[]
try:
    for name, tf, redkey in MUTS:
        # 还原基线
        write_back(NOTES, orig, crlf)
        if os.path.exists(EXTRA): os.remove(EXTRA)
        base = run_gate()
        assert "ALL PASS" in base, f"基线必须先绿：{name}"

        if name.startswith("F2"):
            # 在另一个生产 .kt 加第二处消费者
            with open(EXTRA,"w",encoding="utf-8") as f:
                f.write("package com.example.zhengdao.baopu.calibration\n"
                        "internal object RecognizableMutProbe {\n"
                        "  fun extra(s: com.example.zhengdao.baopu.state.cardsheet.CharacterSheet) = s.recognizableLines()\n"
                        "}\n")
        else:
            mutated = tf(orig)
            assert mutated != orig, f"变异没生效：{name}"
            write_back(NOTES, mutated, crlf)

        out = run_gate()
        line = [l for l in out.splitlines() if redkey in l]
        red = any(l.startswith("[FAIL]") for l in line)
        results.append((name, red, line[0].strip() if line else "(未命中判据行)"))
        print(f"{'红' if red else 'GREEN-BUG'} | {name} | {line[0].strip() if line else '(未命中)'}")
finally:
    # 无条件还原
    write_back(NOTES, orig, crlf)
    if os.path.exists(EXTRA): os.remove(EXTRA)

assert sha(NOTES)==orig_sha, "还原后 sha 不符！"
print("\n还原 sha 校验通过:", orig_sha[:16])
bad = [n for n,red,_ in results if not red]
if bad:
    print("变异未咬住（判据可能恒绿）:", bad); sys.exit(1)
print("F1-F4 全部红在指定判据，判据有牙")
