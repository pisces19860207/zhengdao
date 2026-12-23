#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""1127 门禁：文风卡 MD 原卡为真源（真跑读数，不看"长得像"）

判据（每条一个断言 id；变异按 id 点名，不许只说"有红"）：
  R1.五要素      MD 原卡可解析五要素（版本/提取时间/来源/特征值/用户覆盖项），行号齐
  R2.MD真源      投影冲突时 prompts 走 MD 的带，并给「投影已过期」提示
  R3.覆盖优先    覆盖项压过提取带：16.7% 落在提取带内却违反覆盖值 ⇒ 仍出覆盖提示
  R4.行号与字段  缺字段/写错字段即 stderr 报「第N行 字段「X」」，且 stdout 零输出（不回退）
  R5.1101复跑    15 例 15 PASS 且 1101 门禁 12 条全 PASS（检查逻辑零改动）
  R6.公开面      相对 origin/main 零 .kt/.java/.xml/.gradle/.kts（硬规七）
  R7.首行DONE    交付报告首行 DONE

变异（在临时副本注入，仓库本体不动；四条必须红在点名判据）：
  V1 只改 MD 不生效（load_card 改读投影）  ⇒ R2.MD真源 红
  V2 冲突取 JSON（真源出口把带换成投影）  ⇒ R2.MD真源 红
  V3 覆盖项被提取值压过（parse_md 丢覆盖项）⇒ R3.覆盖优先 红
  V4 静默回退（CardError 后用投影顶上）   ⇒ R4.行号与字段 红

用法：
  python tools/check-writing-card-md-1127.py
  python tools/check-writing-card-md-1127.py --mutate V1|V2|V3|V4
  python tools/check-writing-card-md-1127.py --json
"""
import argparse
import json
import os
import shutil
import subprocess
import sys
import tempfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PKG = os.path.join(ROOT, "skills", "writing-style")
CHECKS = os.path.join(PKG, "checks")
DATA = os.path.join(PKG, "data")
REPORT = os.path.join(ROOT, "docs", "批次报告", "1127-交付-2026-12-04.md")
GATE_1101 = os.path.join(ROOT, "tools", "check-writing-checks-1101.py")

# 短句 83.3% / 长句 16.7% / 中位 4 —— R2 出带、R3 落提取带内但违反覆盖值。
TEXT = ("他推开门。\n走廊没人。\n灯是亮的。\n他没动。\n水声停了。\n"
        "楼下有人。\n他往下走。\n楼梯很凉。\n铁门响了。\n风里有土。\n"
        "他把手里的杯子放在桌沿停了一下又慢慢收回来窗外那棵老槐树的影子压在墙上。\n"
        "他沿着走廊一直往里走听见楼上的水管在墙里响像有人在很远的地方敲着一根空心的铁管。\n")
FACETS = ("短句占比%", "中句占比%", "长句占比%", "中位句长")

RESULTS = []


def record(aid, ok, detail=""):
    RESULTS.append({"id": aid, "ok": bool(ok), "detail": detail})


def _read(path):
    with open(path, encoding="utf-8") as fh:
        return fh.read()


def _py(script, *args, cwd=None):
    env = dict(os.environ, PYTHONIOENCODING="utf-8")
    return subprocess.run([sys.executable, script] + list(args),
                          capture_output=True, text=True, encoding="utf-8", env=env, cwd=cwd)


def _sample(pkg, name):
    return os.path.join(pkg, "data", name)


def _fixture(tag, md_text, proj):
    """在临时目录造一卡一投影一稿；返回路径三元组。"""
    d = os.path.join(tempfile.gettempdir(), "w1127-" + tag)
    os.makedirs(d, exist_ok=True)
    md, js, doc = os.path.join(d, "卡.md"), os.path.join(d, "卡.json"), os.path.join(d, "稿.md")
    with open(md, "w", encoding="utf-8") as fh:
        fh.write(md_text)
    with open(js, "w", encoding="utf-8") as fh:
        json.dump(proj, fh, ensure_ascii=False, indent=2)
    with open(doc, "w", encoding="utf-8") as fh:
        fh.write(TEXT)
    return md, js, doc


def _align(pkg, md, doc):
    return _py(os.path.join(pkg, "checks", "文风卡对齐.py"), "--file", doc, "--card", md, "--json")


def r1(pkg):
    p = _py(os.path.join(pkg, "checks", "文风卡.py"),
            "--file", _sample(pkg, "文风卡-样例.md"), "--raw", "--json")
    data = None
    if p.returncode == 0:
        try:
            data = json.loads(p.stdout)
        except Exception:
            pass
    if data is None:
        record("R1.五要素", False, "MD 解析跑不起来：%s" % (p.stderr or p.stdout)[-240:])
        return
    need = ("版本", "提取时间", "来源", "特征值", "用户覆盖项", "带", "覆盖项", "行号")
    missing = [k for k in need if k not in data]
    lines = data.get("行号") or {}
    bad_line = [k for k in ("版本", "提取时间", "来源", "特征值", "用户覆盖项")
                if not isinstance(lines.get(k), int) or lines[k] <= 0]
    no_facet = [f for f in FACETS if f not in (data.get("带") or {})]
    ok = (not missing and not bad_line and not no_facet
          and len(data.get("特征值") or []) >= 1 and len(data.get("用户覆盖项") or []) >= 1)
    record("R1.五要素", ok, "缺字段=%s 行号异常=%s 缺facet=%s 特征值=%d 覆盖项=%d" % (
        missing or "无", bad_line or "无", no_facet or "无",
        len(data.get("特征值") or []), len(data.get("用户覆盖项") or [])))


def r2(pkg):
    base = _read(_sample(pkg, "文风卡-样例.md"))
    override_row = "| 句长分布 | 长句≥30% | 后几章故意放慢节奏 |\n"
    md_text = base.replace("短30–45%", "短10–20%", 1).replace(override_row, "", 1)
    if md_text == base or override_row in md_text:
        record("R2.MD真源", False, "夹具注入落空：找不到短30–45%或覆盖行")
        return
    # 本例不带覆盖项：1101 §三.4.4 规定 F1 有覆盖项时整组退出带比对，
    # 带冲突就看不见了。这是夹具自洽要求，不是放宽判据。
    proj = {
        "版本": "v3", "提取时间": "2026-12-04 09:50", "来源": ["01", "02", "03", "07"],
        "带": {"短句占比%": [70, 90], "中句占比%": [40, 55],
               "长句占比%": [10, 25], "中位句长": [12, 18]},
        "覆盖项": {},
    }
    md, _, doc = _fixture("r2", md_text, proj)
    p = _align(pkg, md, doc)
    data = None
    if p.returncode == 0:
        try:
            data = json.loads(p.stdout)
        except Exception:
            pass
    if data is None:
        record("R2.MD真源", False, "对齐跑不起来：%s" % (p.stderr or p.stdout)[-240:])
        return
    prompts = data.get("prompts") or []
    hints = data.get("提示") or []
    hit_band = [s for s in prompts if "短句占比%" in s and "10–20" in s]
    hit_stale = [s for s in hints if "投影已过期" in s]
    json_band = [s for s in prompts if "短句占比%" in s and "70–90" in s]
    ok = bool(hit_band and hit_stale) and not json_band
    record("R2.MD真源", ok, "走MD带=%s 投影提示=%s 误走投影=%s" % (
        hit_band or "无", hit_stale or "无", json_band or "无"))


def r3(pkg):
    md = _sample(pkg, "文风卡-样例.md")
    js = _sample(pkg, "文风卡-样例投影.json")
    _, _, doc = _fixture("r3", _read(md), json.loads(_read(js)))
    # 显式走同名投影路径；MD 与投影一致，故无「过期」噪音。
    p = _py(os.path.join(pkg, "checks", "文风卡对齐.py"),
            "--file", doc, "--card", md, "--projection", js, "--json")
    data = None
    if p.returncode == 0:
        try:
            data = json.loads(p.stdout)
        except Exception:
            pass
    if data is None:
        record("R3.覆盖优先", False, "对齐跑不起来：%s" % (p.stderr or p.stdout)[-240:])
        return
    prompts = data.get("prompts") or []
    hit = [s for s in prompts if "长句占比%" in s and "覆盖值" in s]
    band_leak = [s for s in prompts if "带 " in s]
    measurements = data.get("readings") or {}
    extracted_hit = 10 <= measurements.get("长句占比%", -1) <= 25
    ok = bool(hit) and not band_leak and extracted_hit
    record("R3.覆盖优先", ok, "实测长句=%s 落在提取带=%s 覆盖提示=%s 提取带泄漏=%s" % (
        measurements.get("长句占比%"), extracted_hit, hit or "无", band_leak or "无"))


def r4(pkg):
    base = _read(_sample(pkg, "文风卡-样例.md"))
    proj = json.loads(_read(_sample(pkg, "文风卡-样例投影.json")))
    bad1 = base.replace("版本: v3\n", "", 1)
    bad2 = base.replace("长句≥30%", "长句大约比较多", 1)
    if bad1 == base or bad2 == base:
        record("R4.行号与字段", False, "夹具注入落空：找不到版本行或覆盖值行")
        return
    cases = (("r4a", bad1, ("第4行", "版本")), ("r4b", bad2, ("第13行", "覆盖值")))
    detail, oks = [], []
    for tag, md_text, tokens in cases:
        md, _, doc = _fixture(tag, md_text, proj)
        p = _align(pkg, md, doc)  # 同名 JSON 存在：若静默回退就能"绿"
        err = p.stderr or ""
        hit = [t for t in tokens if t in err]
        no_fallback = not (p.stdout or "").strip()
        ok = p.returncode != 0 and len(hit) == len(tokens) and no_fallback
        oks.append(ok)
        detail.append("%s:exit%d 命中%s 零输出=%s" % (tag, p.returncode, hit, no_fallback))
    record("R4.行号与字段", all(oks), "；".join(detail))


def r5():
    p1 = _py(os.path.join(CHECKS, "验证集.py"), "--json", cwd=ROOT)
    p2 = _py(GATE_1101, "--json", cwd=ROOT)
    data, gate = None, None
    try:
        data = json.loads(p1.stdout)
    except Exception:
        pass
    try:
        gate = json.loads(p2.stdout)
    except Exception:
        pass
    ok = bool(data and gate and data.get("total") == 15 and data.get("fails") == 0
              and len(gate.get("results") or []) == 12 and gate.get("fails") == 0)
    record("R5.1101复跑", ok, "15例=%s 1101门禁=%s%s" % (
        (data and "total=%s fails=%s" % (data.get("total"), data.get("fails"))) or "跑不起来",
        (gate and "12条 fails=%s" % gate.get("fails")) or "跑不起来",
        "" if ok else "；%s" % (p1.stderr or p2.stderr)[-160:]))


def r6():
    args = [["git", "-C", ROOT, "-c", "core.quotepath=false", "diff", "--name-only", "origin/main", "--", "."],
            ["git", "-C", ROOT, "-c", "core.quotepath=false", "ls-files", "--others", "--exclude-standard", "--", "."]]
    files = []
    for cmd in args:
        p = subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8")
        if p.returncode != 0:
            record("R6.公开面", False, "git 失败：%s" % p.stderr.strip()[:160])
            return
        files += [f for f in p.stdout.split("\n") if f.strip()]
    files = sorted(set(files))
    bad = [f for f in files if f.lower().endswith((".kt", ".java", ".xml", ".gradle", ".kts"))]
    record("R6.公开面", not bad, "改动/新增 %d 件，源码资源违规=%s" % (len(files), bad or "无"))


def r7():
    if not os.path.isfile(REPORT):
        record("R7.首行DONE", False, "缺报告 %s" % REPORT)
        return
    first = _read(REPORT).split("\n")[0].strip()
    record("R7.首行DONE", first.startswith("DONE"), "首行=%s" % first[:72])


def run_all(pkg=PKG, skip=()):
    del RESULTS[:]
    r1(pkg)
    r2(pkg)
    r3(pkg)
    r4(pkg)
    if "R5.1101复跑" not in skip:
        r5()
    if "R6.公开面" not in skip:
        r6()
    if "R7.首行DONE" not in skip:
        r7()
    return list(RESULTS)


PATCHES = {
    "V1": ("文风卡.py",
           "    card = parse_md(text)\n",
           "    card = read_projection(proj_path) or parse_md(text)  # 变异 V1：只读投影\n"),
    "V2": ("文风卡.py",
           "    # 真源出口：MD 覆盖投影，任何冲突只进提示不改卡\n    return card\n",
           "    # 变异 V2：冲突取 JSON\n    card[\"带\"] = (proj or {}).get(\"带\", card[\"带\"])\n    return card\n"),
    "V3": ("文风卡.py",
           "\"带\": bands, \"覆盖项\": {n[\"落点\"]: n[\"表达式\"] for n in overrides},",
           "\"带\": bands, \"覆盖项\": {},  # 变异 V3：覆盖项被压过"),
    "V4": ("文风卡对齐.py",
           "        sys.stderr.write(str(exc) + \"\\n\")\n        return 2\n",
           "        card = 文风卡.read_projection(proj) or {}\n"
           "        card.setdefault(\"提示\", [])  # 变异 V4：静默回退\n"),
}
EXPECT = {"V1": "R2.MD真源", "V2": "R2.MD真源", "V3": "R3.覆盖优先", "V4": "R4.行号与字段"}
NOTE = {
    "V1": "load_card 改读投影（MD 改了不生效）",
    "V2": "真源出口把带换成投影（冲突取 JSON）",
    "V3": "parse_md 丢掉用户覆盖项（被提取值压过）",
    "V4": "CardError 后用投影顶上（静默回退）",
}


def mutate(kind):
    bucket = os.path.join(tempfile.gettempdir(), "w1127-mut-" + kind)
    if os.path.isdir(bucket):
        shutil.rmtree(bucket)
    shutil.copytree(PKG, bucket)
    name, old, new = PATCHES[kind]
    path = os.path.join(bucket, "checks", name)
    src = _read(path)
    n = src.count(old)
    if n != 1:
        raise SystemExit("变异 %s 注入锚点不唯一（%d 处），本次变异无效" % (kind, n))
    with open(path, "w", encoding="utf-8") as fh:
        fh.write(src.replace(old, new, 1))
    res = run_all(bucket, skip=("R5.1101复跑", "R6.公开面", "R7.首行DONE"))
    reds = [r for r in res if not r["ok"]]
    target = [r for r in res if r["id"] == EXPECT[kind]]
    print("变异 %s：%s" % (kind, NOTE[kind]))
    for r in res:
        print("  %-14s %s  %s" % (r["id"], "RED" if not r["ok"] else "green", r["detail"]))
    ok = bool(target) and not target[0]["ok"]
    print("—— 期望红在 %s：%s；实际红在 %s ——" % (
        EXPECT[kind], "命中" if ok else "未命中", [r["id"] for r in reds] or "无"))
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--mutate", choices=sorted(PATCHES))
    ap.add_argument("--json", action="store_true")
    a = ap.parse_args()
    if a.mutate:
        return mutate(a.mutate)
    res = run_all()
    fails = [r for r in res if not r["ok"]]
    if a.json:
        print(json.dumps({"results": res, "fails": len(fails)}, ensure_ascii=False, indent=2))
    else:
        for r in res:
            print("%-14s %s  %s" % (r["id"], "PASS" if r["ok"] else "FAIL", r["detail"]))
        print("—— %d 条，FAIL %d ——" % (len(res), len(fails)))
    return 0 if not fails else 1


if __name__ == "__main__":
    sys.exit(main())
