#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""outline_warn · 章纲提醒一次、可忽略、记录在案（1192 轻入口二）

口径：派工单 `1192` 终极口径 §② —— 章纲阶段查「与设定谱／年代冲突」，
**一次提醒**，作者可忽略；进正文后不再提。本件只在章纲阶段说话，
正文侧零提示（三条红线另走 红线.py）。

记录在案＝模块内 ledger（纯内存，不写盘，符合 checks 只读只报）；
需要落盘的调用方自己拿 ledger() 去存，本包不替作者写文件。
"""
import argparse
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import 口径  # noqa: E402

ONCE_ONLY = True
_LEDGER = []
_SEEN = set()

# 年代冲突只列「朝代 × 明确现代器物」的闭集；不推断、不给等级、不排名。
_ERA = (
    ("唐", ("手机", "电脑", "电梯", "汽车", "塑料", "冰箱")),
    ("宋", ("手机", "电脑", "电梯", "汽车", "塑料", "冰箱")),
    ("明", ("手机", "电脑", "电梯", "汽车", "塑料", "冰箱")),
    ("清", ("手机", "电脑", "电梯", "汽车", "塑料", "冰箱")),
)


def reset():
    """只给判据/夹具用：清内存账，不碰磁盘。"""
    _LEDGER[:] = []
    _SEEN.clear()


def ledger():
    return list(_LEDGER)


def _conflicts(outline, settings):
    out = []
    for era, moderns in _ERA:
        if era in outline:
            for item in moderns:
                if item in outline:
                    out.append(("年代冲突", era + "＋" + item))
    for token in (settings or {}).get("禁用设定", []):
        if token and token in outline:
            out.append(("设定谱冲突", token))
    return out


def outline_warn(outline, settings=None, stage="章纲", key="", ignorable=True, ack=False):
    """章纲阶段返回一次提醒；同键同规则不重复弹；正文阶段恒零。"""
    result = {"提醒": [], "可忽略": bool(ignorable), "记录": ledger()}
    if stage != "章纲":
        return result
    slug = key or (outline or "")[:40]
    for rule, ev in _conflicts(outline or "", settings):
        uid = (slug, rule, ev)
        if ONCE_ONLY and uid in _SEEN:
            continue
        _SEEN.add(uid)
        rec = {"键": slug, "提醒": "%s：%s（可忽略）" % (rule, ev),
               "忽略": bool(ack), "阶段": stage}
        _LEDGER.append(rec)
        result["提醒"].append(rec["提醒"])
    result["记录"] = ledger()
    return result


def main():
    ap = argparse.ArgumentParser(description="outline_warn（1192 · 章纲一次提醒）")
    ap.add_argument("--file")
    ap.add_argument("--stage", default="章纲")
    ap.add_argument("--key", default="")
    ap.add_argument("--json", action="store_true")
    a = ap.parse_args()
    text = 口径.read_text(a.file) if a.file else sys.stdin.read()
    out = outline_warn(text, stage=a.stage, key=a.key)
    if a.json:
        口径.dump(out)
    else:
        for line in out["提醒"]:
            sys.stdout.write("提醒\t%s\n" % line)
    return 0


if __name__ == "__main__":
    sys.exit(main())
