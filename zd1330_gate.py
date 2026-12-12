# -*- coding: utf-8 -*-
"""1330 源码判据门禁：直接读磁盘文本，不依赖编译。
R1 报告首行 CONSUMER=b · R2 真调用锚 · R6 全仓唯一消费者 · R7 硬规七 · R8 首行 DONE
F1 无人调用⇒红 · F2 两处各取⇒红（喂坏例子证明 R2/R6 有牙）
"""
import os, re, sys

TREE = os.path.dirname(os.path.abspath(__file__))
NOTES = "app/src/main/java/com/example/zhengdao/baopu/calibration/RecognizableNotes.kt"
ASM = "app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationAssembly.kt"
REPORT = "1330-交付-2026-12-13.md"
CALL_ANCHOR = "loaded.sheet.recognizableLines()"
WIRE_ANCHOR = "RecognizableNotes.lines(workspaceProvider?.invoke(), scopeSlug(), roleId())"
MAIN = os.path.join(TREE, "app/src/main/java")

fails = []
def check(name, cond, detail=""):
    tag = "PASS" if cond else "FAIL"
    print(f"[{tag}] {name}" + (f" :: {detail}" if detail else ""))
    if not cond:
        fails.append(name)

def read(rel):
    with open(os.path.join(TREE, rel), encoding="utf-8") as f:
        return f.read()

def strip_comments(src):
    # 剥 // 与 /*...*/（含嵌套），字符串保留内容但引号内不计注释符——够本判据用
    out=[]; i=0; n=len(src)
    while i<n:
        if src[i:i+2]=="//":
            i+=2
            while i<n and src[i]!="\n": out.append(" "); i+=1
        elif src[i:i+2]=="/*":
            i+=2; d=1
            while i<n and d>0:
                if src[i:i+2]=="/*": d+=1; out.append("  "); i+=2
                elif src[i:i+2]=="*/": d-=1; out.append("  "); i+=2
                else:
                    out.append("\n" if src[i]=="\n" else " "); i+=1
        elif src[i]=='"':
            out.append(src[i]); i+=1
            while i<n:
                out.append(src[i])
                if src[i]=="\\" and i+1<n: out.append(src[i+1]); i+=2; continue
                if src[i]=='"': i+=1; break
                i+=1
        else:
            out.append(src[i]); i+=1
    return "".join(out)

def count_calls(sources):
    return sum(len(re.findall(r"\.recognizableLines\(\)", code)) for code in sources.values())

# R1 报告首行 CONSUMER = b
first = read(REPORT).splitlines()[0]
check("R1 首行写明唯一入口 b", "CONSUMER = b" in first, first[:60])

# R8 首行 DONE
check("R8 首行 DONE", first.startswith("DONE"), first[:40])

# R2 生产调用锚恰好一次 + 行号
notes = read(NOTES)
hits = notes.count(CALL_ANCHOR)
line = next((i+1 for i,l in enumerate(notes.splitlines()) if CALL_ANCHOR in l), -1)
check("R2 生产唯一调用锚恰好一次", hits==1, f"hits={hits} line={line} :: {NOTES}:{line}")

# R6 全仓生产消费者恰好 1
sources={}
for root,_,files in os.walk(MAIN):
    for fn in files:
        if fn.endswith(".kt"):
            p=os.path.join(root,fn)
            with open(p,encoding="utf-8") as f:
                sources[os.path.relpath(p,TREE).replace("\\","/")]=strip_comments(f.read())
cc=count_calls(sources)
check("R6 全仓生产消费者恰好 1", cc==1, f"count={cc}")
check("R6 装配层注册锚在册", WIRE_ANCHOR in read(ASM))

# R7 全 internal
code=strip_comments(notes)
check("R7 无 public 顶层", not re.search(r"(?m)^public\s+", code))
check("R7 消费者对象 internal", "internal object RecognizableNotes" in code)

# R3b 透传纯净：消费者函数体只做「三态分支 + 直接返回 recognizableLines」，不重拼/不补值。
# 1197 M1：档名/行头/未落码值不许在 1215 派生层之外出现第二份 ⇒ 函数体禁止任何中文字符串字面量。
body = code[code.find("fun lines("):]
check("R3b 透传直接返回 recognizableLines", "recognizableLines()" in body)
check("R3b 不重拼/不补值(函数体零中文字符串字面量)",
      not re.search(r'"[^"\n]*[\u4e00-\u9fff][^"\n]*"', body),
      f"body 片段={body[:120]!r}")
check("R3b 不拼行(listOf/joinToString)", "listOf(" not in body and "joinToString" not in body)
check("R3b 只认 Loaded", "is SheetLoadResult.Loaded" in code)

# F1 无人调用 ⇒ 计数 0（判据须红）
c0=count_calls({"/x/A.kt":"fun a() = 1"})
check("F1 无人调用判据红(计数0)", c0==0, f"count={c0}")
# F2 两处各取 ⇒ 计数 2（判据须红）
c2=count_calls({"/x/A.kt":"val a = s.recognizableLines()","/x/B.kt":"val b = t.recognizableLines()"})
check("F2 两处各取判据红(计数2)", c2==2, f"count={c2}")
# F1/F2 咬合：真实计数既不是 0 也不是 2，只有 1
check("F1/F2 与真值咬合(真=1)", cc==1 and c0!=cc and c2!=cc)

print("\n=== RESULT ===")
if fails:
    print("FAIL:", ", ".join(fails)); sys.exit(1)
print("ALL PASS")
