#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""口径 · 六个基本单位的唯一实现处（1101 · 零外部依赖）

为什么单独一件：961 N1 §〇 要求「句/段/句长/证据/视点」这类单位**只在一处定义**，
别处不许再定义。六件 checks 若各自写一份切句，口径就会漂。故本件是 checks 目录的
公共单位层，只依赖 Python 标准库（json/re/sys/os/unicodedata）。

对外 API：
  params()            读 data/阈值.json（唯一机器参数表）
  split_paragraphs(t) 段＝空行分隔（N1 §〇.1）
  split_sentences(p)  句＝。！？… 收尾；引号内台词整段算一句（N1 §〇.1）
  char_count(s)       句长＝去标点与空白的字符数（N1 §〇.1）
  han_count(s)        汉字数（1070 P10/H1 的「汉字」口径）
  dialogue_spans(p)   台词区间（N1 §三.3 豁免一）
  finding(...)        造一条七列 finding
  table(rows)         七列渲染（列名与顺序取 阈值.json columns）
"""
import json
import os
import re
import sys
import unicodedata

HERE = os.path.dirname(os.path.abspath(__file__))
DATA = os.path.join(os.path.dirname(HERE), "data")

_CACHE = {}


# 1192：A 线四条（句长/列表/术语/段长）绝不用于小说正文。
# 从注释升级为运行时硬闸：谁把 line="prose" 传进来，谁当场抛错，不许静默放行。
def guard_prompt_line(line):
    if line == "prose":
        raise RuntimeError("1192 A线隔离：句长/列表/术语/段长绝不用于小说正文")
    return True


# 1192：不许替作者改措辞。命中即在造 finding 时抛错，文案层留不住。
SUGGEST_FORBID = ("臀部", "更书面", "更" + "文" + "雅")


def params():
    """读 data/阈值.json；缺表即报错，不许代码里凑默认值。"""
    if "p" not in _CACHE:
        path = os.path.join(DATA, "阈值.json")
        with open(path, encoding="utf-8") as fh:
            _CACHE["p"] = json.load(fh)
    return _CACHE["p"]


def read_text(path):
    with open(path, encoding="utf-8") as fh:
        return fh.read()


def split_paragraphs(text):
    """段＝以空行分隔的连续文本块（单换行不算分段）。"""
    blocks = re.split(r"\n[ \t]*\n", text.replace("\r\n", "\n"))
    return [b.strip("\n") for b in blocks if b.strip()]


def _is_punct(ch):
    return unicodedata.category(ch).startswith("P")


def char_count(s):
    """句长：去掉全部标点与空白的字符数（中文按字计，数字与英文按字符计）。"""
    return sum(1 for ch in s if not _is_punct(ch) and not ch.isspace())


def han_count(s):
    """汉字数：只数 CJK 统一表意字（1070 的「汉字」口径）。"""
    return sum(1 for ch in s if "\u4e00" <= ch <= "\u9fff")


_OPEN = {"「": "」", "『": "』", "“": "”", "‘": "’"}
_CLOSE = {v: k for k, v in _OPEN.items()}
_ENDERS = "。！？"


def split_sentences(para):
    """句＝以 。！？… 收尾的串；引号内的台词整段算一句（不按台词内部标点切）。"""
    out, buf, depth = [], [], 0
    i = 0
    while i < len(para):
        ch = para[i]
        buf.append(ch)
        if ch in _OPEN:
            depth += 1
        elif ch in _CLOSE and depth > 0:
            depth -= 1
        elif ch == "\n":
            # 段内单换行：视为可切边界（列表项等），不吞进同一句
            if depth == 0:
                seg = "".join(buf).strip()
                if seg:
                    out.append(seg)
                buf = []
        elif depth == 0 and ch in _ENDERS:
            j = i + 1
            while j < len(para) and (para[j] in _ENDERS or para[j] in _CLOSE):
                buf.append(para[j])
                j += 1
            out.append("".join(buf).strip())
            buf = []
            i = j
            continue
        elif depth == 0 and ch == "…":
            # 省略号成对「……」才收句；单个「…」由标点 check 报，不在此切
            if i + 1 < len(para) and para[i + 1] == "…":
                buf.append("…")
                out.append("".join(buf).strip())
                buf = []
                i += 2
                continue
        i += 1
    tail = "".join(buf).strip()
    if tail:
        out.append(tail)
    return [s for s in out if s]


def dialogue_spans(para):
    """台词区间 [(start, end)]：引号内的部分（N1 §三.3 豁免一只对台词内成立）。"""
    spans, start, depth = [], None, 0
    for idx, ch in enumerate(para):
        if ch in _OPEN:
            if depth == 0:
                start = idx
            depth += 1
        elif ch in _CLOSE and depth > 0:
            depth -= 1
            if depth == 0 and start is not None:
                spans.append((start, idx))
                start = None
    return spans


def in_dialogue(para, pos):
    return any(a <= pos <= b for a, b in dialogue_spans(para))


def locate(paragraphs, needle):
    """给一段原文找 段号（1 起）；找不到返回 1。"""
    for idx, p in enumerate(paragraphs, 1):
        if needle and needle in p:
            return idx
    return 1


def pos(chapter, para_no):
    return "第%d章:段%d" % (chapter, para_no)


def finding(loc, layer, kind, evidence, advice, mode):
    """造七列一行。mode: exact ⇒ 高/否；pattern ⇒ 中/是（见 阈值.json confidence）。"""
    bad = [w for w in SUGGEST_FORBID if w in advice]
    if bad:
        raise ValueError("1192 禁改措辞：建议里不许出现 %s" % "/".join(bad))
    conf = params()["confidence"][mode]
    return {
        "位置": loc,
        "层": layer,
        "类型": kind,
        "证据": evidence,
        "建议": advice,
        "置信度": conf["置信度"],
        "需人确认": conf["需人确认"],
    }


def table(rows):
    cols = params()["columns"]
    lines = ["\t".join(cols)]
    for r in rows:
        lines.append("\t".join(str(r.get(c, "")) for c in cols))
    return "\n".join(lines)


def clip(s, n=12):
    s = s.strip()
    return s if len(s) <= n else s[:n] + "…"


def dump(payload):
    """单件独立运行时的统一输出：JSON 读数（不写盘、不联网、不起进程）。"""
    sys.stdout.write(json.dumps(payload, ensure_ascii=False, indent=2) + "\n")
