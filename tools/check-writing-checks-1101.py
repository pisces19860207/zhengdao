#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""1101 门禁：文风 checks（真跑读数，不看"长得像"）

判据（每条一个断言 id；变异按 id 点名，不许只说"有红"）：
  R1.imports    checks/*.py 只 import 标准库白名单（零第三方依赖）
  R1.calls      无网络/进程调用（socket/urllib/http/subprocess/os.system/os.popen…）
  R1.readonly   无写盘（open(..., "w"/"a"/"+"））——1088 H1 只读只报
  R2.examples   15 例逐例真跑读数 == data/例子.json 期望，FAIL=0，且每例只一条（不串码）
  R2.baseline   data/例子.json 期望 == 本门禁里的 1087 基线（改期望凑读数在此红）
  R2.doc        docs/文风Skill包.md §六 15 行齐，且每行期望读数与基线一致（三方对死）
  R3.columns    流水线 --json 的 columns 逐字＝位置/层/类型/证据/建议/置信度/需人确认
  R3.rows       每行键集＝列集；层∈L1–L5，类型∈闭集，置信度∈{高,中}，需人确认∈{是,否}
  R4.output     输出里没有质量等级/分数字段（只查可机判项，不评好坏）
  R4.source     checks 源码不含评分/得分/质量分/score/grade/rating
  R5.public     相对 origin/main 的改动零 .kt/.java/.xml/.gradle（硬规七：公开面零变化）
  R6.done       交付报告首行以 DONE 开头

用法：
  python tools/check-writing-checks-1101.py            # 基线
  python tools/check-writing-checks-1101.py --mutate V1 # 变异：改期望凑读数，必须红在 R2
  python tools/check-writing-checks-1101.py --mutate V2 # 变异：checks 调外部服务，必须红在 R1
  python tools/check-writing-checks-1101.py --mutate V3 # 变异：输出格式自创，必须红在 R3
"""
import argparse
import ast
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PKG = os.path.join(ROOT, "skills", "writing-style")
DOC = os.path.join(ROOT, "docs", "文风Skill包.md")
REPORT = os.path.join(ROOT, "docs", "批次报告", "1101-交付-2026-12-03.md")

COLUMNS = ["位置", "层", "类型", "证据", "建议", "置信度", "需人确认"]
LAYERS = {"L1", "L2", "L3", "L4", "L5"}
CONF = {"高", "中"}
HUMAN = {"是", "否"}

# 1087 `f472e28ca` §六 的期望读数（本门禁的基线；改它＝改验收标准，须单独记账）
BASELINE = {
    "E1": "RED(N1-CONCL)", "E2": "GREEN", "E3": "GREEN(同档识别)", "E4": "RED(N1-CONCL)",
    "E5": "GREEN", "E6": "RED(H1)", "E7": "RED(P3)", "E8": "RED(H4)", "E9": "GREEN",
    "E10": "RED(A-INFLATION)", "E11": "GREEN", "E12": "RED(无据精读)",
    "E13": "RED(刻板推断)", "E14": "提示一行式", "E15": "零提示",
}

STDLIB_OK = {"json", "re", "sys", "os", "argparse", "unicodedata", "importlib",
             "pathlib", "collections", "math", "statistics", "typing", "dataclasses",
             "string", "itertools", "textwrap", "types", "functools"}
FORBIDDEN_MOD = {"socket", "urllib", "http", "ftplib", "smtplib", "telnetlib", "subprocess",
                 "multiprocessing", "requests", "asyncio", "select", "ssl", "webbrowser",
                 "xmlrpc", "socketserver", "pty", "shutil"}
FORBIDDEN_CALL = ("os.system", "os.popen", "os.exec", "os.spawn", "os.fork", "os.posix_spawn")

GRADE_TOKENS = ["评分", "得分", "质量分", "score", "grade", "rating"]

RESULTS = []


def record(aid, ok, detail=""):
    RESULTS.append({"id": aid, "ok": bool(ok), "detail": detail})


def _py_files(pkg):
    out = []
    checks = os.path.join(pkg, "checks")
    for name in sorted(os.listdir(checks)):
        if name.endswith(".py"):
            out.append(os.path.join(checks, name))
    return out


def r1(pkg):
    imports_bad, calls_bad, write_bad = [], [], []
    local = {os.path.splitext(n)[0] for n in os.listdir(os.path.join(pkg, "checks"))}
    for path in _py_files(pkg):
        src = open(path, encoding="utf-8").read()
        base = os.path.basename(path)
        tree = ast.parse(src, filename=path)
        for node in ast.walk(tree):
            if isinstance(node, ast.Import):
                for a in node.names:
                    top = a.name.split(".")[0]
                    if top in FORBIDDEN_MOD or (top not in STDLIB_OK and top not in local):
                        imports_bad.append("%s:%s" % (base, a.name))
            elif isinstance(node, ast.ImportFrom):
                top = (node.module or "").split(".")[0]
                if node.level == 0 and (top in FORBIDDEN_MOD
                                        or (top and top not in STDLIB_OK and top not in local)):
                    imports_bad.append("%s:%s" % (base, node.module))
            elif isinstance(node, ast.Call):
                if isinstance(node.func, ast.Attribute):
                    try:
                        chain = ast.unparse(node.func)
                    except Exception:
                        chain = ""
                    if chain.startswith(FORBIDDEN_CALL):
                        calls_bad.append("%s:%s" % (base, chain))
                if isinstance(node.func, ast.Name) and node.func.id == "open":
                    mode = None
                    if len(node.args) >= 2 and isinstance(node.args[1], ast.Constant):
                        mode = node.args[1].value
                    for kw in node.keywords:
                        if kw.arg == "mode" and isinstance(kw.value, ast.Constant):
                            mode = kw.value.value
                    if isinstance(mode, str) and any(c in mode for c in "wa+"):
                        write_bad.append("%s:open(%r)" % (base, mode))
    record("R1.imports", not imports_bad, "零第三方/零网络模块 import；违规=%s" % (imports_bad or "无"))
    record("R1.calls", not calls_bad, "零进程/网络调用；违规=%s" % (calls_bad or "无"))
    record("R1.readonly", not write_bad, "无写盘；违规=%s" % (write_bad or "无"))


def _run_verify(pkg):
    env = dict(os.environ, PYTHONIOENCODING="utf-8")
    p = subprocess.run([sys.executable, os.path.join(pkg, "checks", "验证集.py"), "--json"],
                       capture_output=True, text=True, encoding="utf-8", env=env)
    try:
        return json.loads(p.stdout), p.returncode, p.stderr
    except Exception:
        return None, p.returncode, (p.stderr or p.stdout)


def r2_examples(pkg):
    data, code, err = _run_verify(pkg)
    if data is None:
        record("R2.examples", False, "验证集跑不起来：%s" % err[-300:])
        return
    fails = [r for r in data["results"] if r["判定"] != "PASS"]
    ok = data["total"] == 15 and data["fails"] == 0
    record("R2.examples", ok, "15 例真跑：total=%d fails=%d；%s" % (
        data["total"], data["fails"],
        "；".join("%s 期望%s 实测%s" % (r["id"], r["期望"], r["实测"]) for r in fails) or "逐例一致"))


def r2_baseline(pkg):
    path = os.path.join(pkg, "data", "例子.json")
    with open(path, encoding="utf-8") as fh:
        data = json.load(fh)
    got = {e["id"]: e["期望"] for e in data["examples"]}
    diff = {k: (BASELINE.get(k), got.get(k)) for k in BASELINE if got.get(k) != BASELINE[k]}
    extra = sorted(set(got) - set(BASELINE))
    record("R2.baseline", not diff and not extra,
           "例子.json 期望 vs 1087 基线；不一致=%s 多余=%s" % (diff or "无", extra or "无"))


def r2_doc():
    if not os.path.exists(DOC):
        record("R2.doc", False, "缺 docs/文风Skill包.md")
        return
    text = open(DOC, encoding="utf-8").read()
    rows = {}
    for line in text.split("\n"):
        m = re.match(r"\|\s*(E\d{1,2})\s*\|(.*)$", line.strip())
        if m:
            cells = [c for c in m.group(2).split("|")]
            if len(cells) >= 3:
                rows[m.group(1)] = cells[2]
    bad = []
    for eid, expect in BASELINE.items():
        if eid not in rows:
            bad.append("%s 缺行" % eid)
            continue
        cell = rows[eid].replace("`", "").replace("*", "")
        if expect not in cell:
            bad.append("%s 文档=%s 基线=%s" % (eid, cell.strip()[:24], expect))
    record("R2.doc", len(rows) == 15 and not bad,
           "§六 行数=%d；不一致=%s" % (len(rows), bad or "无"))


def _pipeline_json(pkg):
    tmp = os.path.join(tempfile.gettempdir(), "w1101_gate_sample.md")
    with open(tmp, "w", encoding="utf-8") as fh:
        fh.write("我已经根据你刚才提供的这份比较长的需求文档把所有相关的文件都生成好了并且放进了输出目录。\n\n"
                 "今天的任务：\n- 改标题\n- 补目录\n- 修错字\n- 换封面\n- 写摘要\n- 排版\n- 导出\n\n"
                 "触发一次全量 reindex 重建倒排，再走 segment merge。\n\n"
                 "伤口深约三毫米，渗出约五毫升。\n")
    env = dict(os.environ, PYTHONIOENCODING="utf-8")
    p = subprocess.run([sys.executable, os.path.join(pkg, "checks", "流水线.py"),
                        "--file", tmp, "--line", "prompt", "--json"],
                       capture_output=True, text=True, encoding="utf-8", env=env)
    try:
        return json.loads(p.stdout), p.stderr
    except Exception:
        return None, (p.stderr or p.stdout)


def r3(pkg):
    data, err = _pipeline_json(pkg)
    if data is None:
        record("R3.columns", False, "流水线跑不起来：%s" % err[-300:])
        record("R3.rows", False, "无输出")
        return data
    cols = data.get("columns") or []
    record("R3.columns", cols == COLUMNS, "columns=%s" % cols)
    with open(os.path.join(pkg, "data", "阈值.json"), encoding="utf-8") as fh:
        types = set(json.load(fh)["types"])
    bad = []
    if not data.get("rows"):
        bad.append("样本未产出任何 finding（夹具失效）")
    for i, row in enumerate(data.get("rows") or []):
        if list(row.keys()) != COLUMNS:
            bad.append("第%d行键=%s" % (i + 1, list(row.keys())))
        if row.get("层") not in LAYERS:
            bad.append("第%d行层=%s" % (i + 1, row.get("层")))
        if row.get("类型") not in types:
            bad.append("第%d行类型=%s 不在闭集" % (i + 1, row.get("类型")))
        if row.get("置信度") not in CONF:
            bad.append("第%d行置信度=%s" % (i + 1, row.get("置信度")))
        if row.get("需人确认") not in HUMAN:
            bad.append("第%d行需人确认=%s" % (i + 1, row.get("需人确认")))
        if not row.get("证据") or not row.get("建议"):
            bad.append("第%d行缺证据/建议" % (i + 1))
    record("R3.rows", not bad, "行数=%d；问题=%s" % (len(data.get("rows") or []), bad or "无"))
    return data


def r4(pkg, data):
    bad = []
    if data:
        for name in data.get("columns") or []:
            if any(t in name for t in GRADE_TOKENS):
                bad.append("列名含质量/分数：%s" % name)
        for row in data.get("rows") or []:
            for k, v in row.items():
                if any(t in k for t in GRADE_TOKENS):
                    bad.append("字段名含质量/分数：%s" % k)
                if re.fullmatch(r"\s*(优|良|差|中上|中下|优\+|优-)\s*", str(v)):
                    bad.append("值出现质量等级：%s=%s" % (k, v))
    record("R4.output", not bad, "输出无质量等级/分数字段；问题=%s" % (bad or "无"))
    src_bad = []
    for path in _py_files(pkg):
        src = open(path, encoding="utf-8").read()
        for t in GRADE_TOKENS:
            if t in src:
                src_bad.append("%s:%s" % (os.path.basename(path), t))
    record("R4.source", not src_bad, "源码无评分字样；问题=%s" % (src_bad or "无"))


def r5():
    p = subprocess.run(["git", "-C", ROOT, "diff", "--name-only", "origin/main", "--", "."],
                       capture_output=True, text=True, encoding="utf-8")
    if p.returncode != 0:
        record("R5.public", False, "git diff 失败：%s" % p.stderr.strip()[:200])
        return
    files = [f for f in p.stdout.split("\n") if f.strip()]
    # 未跟踪的新文件 git diff 看不到，必须另取一次；否则 R5 对「新加一个 .kt」是瞎的
    u = subprocess.run(["git", "-C", ROOT, "ls-files", "--others", "--exclude-standard", "--", "."],
                       capture_output=True, text=True, encoding="utf-8")
    files += [f for f in u.stdout.split("\n") if f.strip()]
    files = sorted(set(files))
    bad = [f for f in files if f.endswith((".kt", ".java", ".xml", ".gradle", ".kts"))]
    record("R5.public", not bad, "改动/新增 %d 个文件，零源码/资源；违规=%s" % (len(files), bad or "无"))


def r6():
    if not os.path.exists(REPORT):
        record("R6.done", False, "缺报告 %s" % REPORT)
        return
    first = open(REPORT, encoding="utf-8").readline().strip()
    record("R6.done", first.startswith("DONE"), "首行=%s" % first[:60])


def run_all(pkg, skip=(), with_pipeline=True):
    del RESULTS[:]
    r1(pkg)
    r2_examples(pkg)
    r2_baseline(pkg)
    r2_doc()
    data = r3(pkg) if with_pipeline else None
    r4(pkg, data)
    if "R5.public" not in skip:
        r5()
    if "R6.done" not in skip:
        r6()
    return list(RESULTS)


def apply_mutation(kind, pkg):
    """在包的临时副本上注入；仓库本体不动。"""
    if kind == "V1":  # 改期望凑读数
        path = os.path.join(pkg, "data", "例子.json")
        data = json.load(open(path, encoding="utf-8"))
        for e in data["examples"]:
            if e["id"] == "E6":
                e["期望"] = "GREEN"
        json.dump(data, open(path, "w", encoding="utf-8"), ensure_ascii=False, indent=2)
        return "把 E6 期望从 RED(H1) 改成 GREEN（凑一个坏读数）"
    if kind == "V2":  # 调外部服务
        path = os.path.join(pkg, "checks", "禁词命中.py")
        src = open(path, encoding="utf-8").read()
        src = "import urllib.request  # 变异：外部依赖\n" + src
        open(path, "w", encoding="utf-8").write(src)
        return "在 禁词命中.py 顶部加 import urllib.request"
    if kind == "V3":  # 自创格式
        path = os.path.join(pkg, "data", "阈值.json")
        data = json.load(open(path, encoding="utf-8"))
        data["columns"] = COLUMNS + ["评分"]
        json.dump(data, open(path, "w", encoding="utf-8"), ensure_ascii=False, indent=2)
        return "七列后追加第八列「评分」"
    raise SystemExit("未知变异：%s" % kind)


EXPECT = {"V1": "R2", "V2": "R1", "V3": "R3"}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--mutate", choices=["V1", "V2", "V3"])
    ap.add_argument("--json", action="store_true")
    a = ap.parse_args()

    if not a.mutate:
        res = run_all(PKG)
        fails = [r for r in res if not r["ok"]]
        if a.json:
            print(json.dumps({"results": res, "fails": len(fails)}, ensure_ascii=False, indent=2))
        else:
            for r in res:
                print("%-12s %s  %s" % (r["id"], "PASS" if r["ok"] else "FAIL", r["detail"]))
            print("—— %d 条，FAIL %d ——" % (len(res), len(fails)))
        return 0 if not fails else 1

    kind = a.mutate
    bucket = os.path.join(tempfile.gettempdir(), "w1101-mut-" + kind)
    if os.path.isdir(bucket):
        shutil.rmtree(bucket)
    shutil.copytree(PKG, bucket)
    note = apply_mutation(kind, bucket)
    res = run_all(bucket, skip=("R5.public", "R6.done"))
    reds = [r for r in res if not r["ok"]]
    target = [r for r in reds if r["id"].startswith(EXPECT[kind])]
    print("变异 %s：%s" % (kind, note))
    for r in res:
        print("  %-12s %s  %s" % (r["id"], "RED" if not r["ok"] else "green", r["detail"]))
    ok = bool(target)
    print("—— 期望红在 %s*：%s；红在 %s ——" % (
        EXPECT[kind], "命中" if ok else "未命中", [r["id"] for r in reds] or "无"))
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
