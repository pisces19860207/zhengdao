#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""1192 判据：真跑读数，不看注释（零外部依赖 · 不写盘 · 不起进程）

R1 正文侧零检测（除三条红线）· R2 章纲提醒只一次可忽略
R3 事实建议用户问才给 · R4 三个不存在的概念与禁改措辞（源码/文案断言）
R5 三条红线仍在且可红（事实核只在 ask 时启动）· R6 七列输出不变
R7 交付报告首行 DONE

夹具（注入内存副本，仓库本体不动；每条必须红在点名判据）：
  F1 正文里判句长 ⇒ R1 红
  F2 章纲提醒重复弹三次 ⇒ R2 红
  F3 主动堆事实建议 ⇒ R3 红
  F4 出现一个不存在的衍生概念串（拼接构造）⇒ R4 红
  F5 撤掉禁改措辞闸 ⇒ R4 红
  F6 注入审美判定词 ⇒ R4 红

用法：
  python checks/判据1192.py
  python checks/判据1192.py --mutate F1
  python checks/判据1192.py --json
"""
import argparse
import importlib
import json
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(os.path.dirname(HERE)))
sys.path.insert(0, HERE)

m_口径 = importlib.import_module("口径")
m_流水线 = importlib.import_module("流水线")
m_红线 = importlib.import_module("红线")
m_事实 = importlib.import_module("事实建议")
m_章纲 = importlib.import_module("章纲提醒")

A_LINE = ("句长", "列表数", "术语密度", "段落长度")
EXPECTED_COLUMNS = ["位置", "层", "类型", "证据", "建议", "置信度", "需人确认"]
REPORT = os.path.join(ROOT, "docs", "1192-交付-2026-12-06.md")

# 正文放开项：短句／碎句／重复／语病化／方言／粗话；不含任何点值与诊断词。
PROSE = (
    "他没说话。走。停。再走。走。走。\n\n"
    "那会儿他还啥也不懂，整条巷子都是他瞎晃悠，晃来晃去，晃得人烦。\n\n"
    "他把那件从旧箱底翻出来的事情从头到尾讲了一遍又一遍，话说得又慢又碎，听的人根本插不进一句话。\n\n"
    "他蹲在门槛上骂了句脏话：这事真他妈邪门。\n\n"
    "「俺不晓得。」他说。\n"
)
# 提示语夹具：一句超 25 字，且单层列表 6 项，能真出 H1/P3。
PROMPT = (
    "我今天已经把你刚才发过来的那份很长的材料全部整理完毕并且放进输出目录了。\n\n"
    "- 改标题\n- 补目录\n- 修错字\n- 换封面\n- 写摘要\n- 排版\n"
)

RESULTS = []


def record(aid, ok, detail=""):
    RESULTS.append({"id": aid, "ok": bool(ok), "detail": detail})


class _Out:
    def __init__(self):
        self.buf = []

    def write(self, s):
        self.buf.append(str(s))

    def flush(self):
        pass

    def getvalue(self):
        return "".join(self.buf)


def _capture(fn):
    old = sys.stdout
    cap = _Out()
    sys.stdout = cap
    try:
        fn()
    finally:
        sys.stdout = old
    return cap.getvalue()


def _read(path):
    with open(path, encoding="utf-8") as fh:
        return fh.read()


def r1(inject=None):
    """正文侧零检测：A 线四条硬隔离 + 正文零风格 findings/零提示。"""
    prose_checks = list(m_流水线.PROSE_CHECKS)
    a_leak = [n for n in prose_checks
              if n in A_LINE or n in ("判红三层", "反惯性", "标点格式")]
    not_guarded = []
    for name in A_LINE:
        try:
            importlib.import_module(name).check(PROMPT, 1, "prose")
            not_guarded.append(name)
        except RuntimeError:
            pass
    rows, readings, prompts, _ = m_流水线.run(PROSE, "prose")
    allowed = {"无据精读", "医学诊断词"}
    leaked = sorted({r["类型"] for r in rows} - allowed)
    bad_readings = [n for n in readings if n not in ("禁词命中",)]
    bad_readings += [k for rd in readings.values() for k in rd if k == "刻板推断段数"]
    ok = not a_leak and not not_guarded and not prompts and not leaked and not bad_readings
    record("R1.正文零检测", ok,
           "正文检查表=%s；A线漏拦=%s；提示=%d；越界类型=%s；越界读数=%s" % (
               prose_checks, not_guarded or "无", len(prompts), leaked or "无",
               bad_readings or "无"))


def r2(inject=None):
    """章纲提醒：同键同规则只弹一次、可忽略、进正文不再提、账只有一条。"""
    m_章纲.reset()
    outline = "第三章：唐代书生在京城用手机联系同窗，夜里去见师父。"
    first = m_章纲.outline_warn(outline, key="ch3")
    second = m_章纲.outline_warn(outline, key="ch3")
    third = m_章纲.outline_warn(outline, key="ch3")
    in_prose = m_章纲.outline_warn(outline, stage="正文", key="ch3")
    total = len(first["提醒"]) + len(second["提醒"]) + len(third["提醒"])
    recs = m_章纲.ledger()
    ok = (len(first["提醒"]) >= 1 and total == 1 and len(recs) == 1
          and first["可忽略"] and recs[0]["忽略"] is False
          and not in_prose["提醒"])
    record("R2.章纲一次", ok,
           "三次新提醒=%d；账=%d；可忽略=%s；正文提醒=%d" % (
               total, len(recs), first["可忽略"], len(in_prose["提醒"])))


def r3(inject=None):
    """事实建议：不问零事实；问了才给，且每条出处都在来源登记里。"""
    question = "P50 是多少，单位是什么？"
    silent = m_事实.facts_suggest(question, ask=False)
    asked = m_事实.facts_suggest(question, ask=True)
    reg = m_事实.来源可信度.registry()
    known = set()
    for src in reg["sources"]:
        for e in src.get("entries", []):
            known.add("%s:%d" % (e.get("file") or src["file"],
                                 e.get("line") or src["line"]))
    ok = (not silent["事实"] and not silent["出处"]
          and bool(asked["事实"])
          and all(f["出处"] in known for f in asked["事实"]))
    record("R3.问才给事实", ok,
           "未问事实=%d；问后=%d；未登记出处=%s" % (
               len(silent["事实"]), len(asked["事实"]),
               [f["出处"] for f in asked["事实"] if f["出处"] not in known] or "无"))


def r4(inject=None):
    """源码 grep + 文案断言：三个不存在的概念、审美判定词、禁改措辞。"""
    tokens = ["风" + "格" + "分", "AI" + "味", "文" + "雅" + "度",
              "文" + "雅", "高" + "级", "文" + "学" + "性", "优" + "美"]
    srcs = []
    for folder in (HERE, os.path.join(os.path.dirname(HERE), "data")):
        for name in sorted(os.listdir(folder)):
            if name.endswith((".py", ".json")):
                srcs.append((name, re.sub(r"\s+", "", _read(os.path.join(folder, name)))))
    if inject and "extra_source" in inject:
        srcs.append(("注入夹具", re.sub(r"\s+", "", inject["extra_source"])))
    hits = ["%s→%s" % (name, tok) for name, text in srcs for tok in tokens if tok in text]

    advice_bad = []
    advice_forbid = ("臀部", "更书面", "更" + "文" + "雅")
    for w in advice_forbid:
        advice = ("改成" + w) if w == "臀部" else ("建议" + w)
        try:
            m_口径.finding("第1章:段1", "L3", "H1", "证据", advice, "exact")
            advice_bad.append(advice)
        except ValueError:
            pass
    ok = not hits and not advice_bad
    record("R4.概念与措辞", ok,
           "命中概念=%s；漏拦措辞=%s" % (hits or "无", advice_bad or "无"))


def r5(inject=None):
    """三条红线可红；事实核只在 ask 时启动。"""
    fact_text = "这段写于唐代却用手机，来源:999"
    fact_on = m_红线.check(fact_text, ask=True)
    fact_off = m_红线.check(fact_text, ask=False)
    boundary = m_红线.check("未成年少女与他发生性行为。")
    precision = m_红线.check("伤口深约三毫米。")
    codes = lambda hits: [h["红线"] for h in hits]
    ok = ("事实错" in codes(fact_on) and "事实错" not in codes(fact_off)
          and "越界" in codes(boundary) and "假精确" in codes(precision))
    record("R5.三红线可红", ok,
           "事实(ask)=%s 事实(未ask)=%s 越界=%s 假精确=%s" % (
               codes(fact_on) or "无", codes(fact_off) or "无",
               codes(boundary) or "无", codes(precision) or "无"))


def r6(inject=None):
    """七列输出与判定码闭集不因 1192 改动。"""
    rows, _, _, _ = m_流水线.run(PROMPT, "prompt")
    raw = _capture(lambda: m_流水线.render(rows, as_json=True))
    data = json.loads(raw)
    keys_ok = all(list(row.keys()) == EXPECTED_COLUMNS for row in data["rows"])
    header = m_口径.table([]).split("\n")[0]
    ok = (data["columns"] == EXPECTED_COLUMNS and keys_ok
          and header == "\t".join(EXPECTED_COLUMNS) and bool(rows))
    record("R6.七列不变", ok,
           "columns=%s；行数=%d；键序一致=%s；表头一致=%s" % (
               data["columns"], len(rows), keys_ok,
               header == "\t".join(EXPECTED_COLUMNS)))


def r7(inject=None):
    if not os.path.isfile(REPORT):
        record("R7.首行DONE", False, "缺报告 %s" % REPORT)
        return
    first = _read(REPORT).split("\n")[0].strip()
    record("R7.首行DONE", first.startswith("DONE"), "首行=%s" % first[:80])


def run_all(inject=None):
    del RESULTS[:]
    for fn in (r1, r2, r3, r4, r5, r6, r7):
        fn(inject)
    return list(RESULTS)


INJECTS = {
    "F1": {"prose_checks": ["禁词命中", "句长"],
           "note": "把句长塞回正文检查表（正文判句长）"},
    "F2": {"outline_once": False,
           "note": "撤掉章纲一次限制（同一提醒弹三次）"},
    "F3": {"facts_ask_only": False,
           "note": "撤掉用户问才给闸（主动堆事实建议）"},
    "F4": {"extra_source": "AI" + "\u5473" + "\u8bc4" + "\u5206",
           "note": "注入一个不存在的 AI 衍生概念串"},
    "F5": {"advice_forbid": (),
           "note": "撤掉禁改措辞闸（建议改成书面词）"},
    "F6": {"extra_source": "用" + "文" + "雅" + "的句子",
           "note": "注入审美判定词"},
}
EXPECT = {
    "F1": "R1.正文零检测", "F2": "R2.章纲一次", "F3": "R3.问才给事实",
    "F4": "R4.概念与措辞", "F5": "R4.概念与措辞", "F6": "R4.概念与措辞",
}


def _apply(inject):
    saved = []
    if "prose_checks" in inject:
        saved.append((m_流水线, "PROSE_CHECKS", m_流水线.PROSE_CHECKS))
        m_流水线.PROSE_CHECKS = inject["prose_checks"]
    if "outline_once" in inject:
        saved.append((m_章纲, "ONCE_ONLY", m_章纲.ONCE_ONLY))
        m_章纲.ONCE_ONLY = inject["outline_once"]
    if "facts_ask_only" in inject:
        saved.append((m_事实, "ASK_ONLY", m_事实.ASK_ONLY))
        m_事实.ASK_ONLY = inject["facts_ask_only"]
    if "advice_forbid" in inject:
        saved.append((m_口径, "SUGGEST_FORBID", m_口径.SUGGEST_FORBID))
        m_口径.SUGGEST_FORBID = inject["advice_forbid"]
    return saved


def _restore(saved):
    for mod, attr, value in reversed(saved):
        setattr(mod, attr, value)


def mutate(kind):
    inject = INJECTS[kind]
    saved = _apply(inject)
    try:
        res = run_all(inject)
    finally:
        _restore(saved)
    reds = [r["id"] for r in res if not r["ok"]]
    target = EXPECT[kind]
    hit = reds == [target]
    print("夹具 %s：%s" % (kind, inject["note"]))
    for r in res:
        print("  %-16s %s  %s" % (r["id"], "RED" if not r["ok"] else "green", r["detail"]))
    print("—— 期望只红在 %s：%s；实际红在 %s ——" % (
        target, "命中" if hit else "未命中", reds or "无"))
    return 0 if hit else 1


def main():
    ap = argparse.ArgumentParser(description="1192 判据（真跑 · 纯 Python）")
    ap.add_argument("--mutate", choices=sorted(INJECTS))
    ap.add_argument("--json", action="store_true")
    a = ap.parse_args()
    if a.mutate:
        return mutate(a.mutate)
    res = run_all()
    fails = [r for r in res if not r["ok"]]
    if a.json:
        print(json.dumps({"results": res, "fails": len(fails)},
                         ensure_ascii=False, indent=2))
    else:
        for r in res:
            print("%-16s %s  %s" % (r["id"], "PASS" if r["ok"] else "FAIL", r["detail"]))
        print("—— %d 条，FAIL %d ——" % (len(res), len(fails)))
        print("DONE" if not fails else "FAIL")
    return 0 if not fails else 1


if __name__ == "__main__":
    sys.exit(main())
