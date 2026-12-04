#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""文风卡对齐 · 以 MD 原卡为真源的 C 线入口（1127）

1101 的 `对齐.align(text, card)` 判定逻辑一件未改：本件只加「卡从哪来」这一段。
  · `--card 卡.md`   ⇒ 解析 MD 原卡，同名 .json 只当投影（不一致给「投影已过期」提示）
  · `--card 卡.json` ⇒ 自动找同名 .md 当真源；找不到即明确报错，**不静默用投影**
  · 解析失败 ⇒ stderr 给「第N行 字段「X」：...」，exit 2，绝不降级到 JSON

覆盖项优先由 `对齐.align` 既有逻辑执行（1087 §三.4.4），本件不重复实现、不评好坏。

用法：python 文风卡对齐.py --file 稿.md --card 卡.md [--projection 卡.json] [--json]
"""
import argparse
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import 口径  # noqa: E402
import 句长  # noqa: E402
import 对齐  # noqa: E402
import 文风卡  # noqa: E402


def resolve_paths(card, projection=None):
    """返回 (MD 真源路径, 投影路径)；'.json' 入参也要先找到 MD 真源。"""
    if card.endswith(".md"):
        md = card
        proj = projection or (card[:-3] + ".json")
    elif card.endswith(".json"):
        proj = card
        md = projection or (card[:-5] + ".md")
    else:
        raise 文风卡.CardError(1, "--card", "只接受 .md 或 .json 路径，实为 %r" % card)
    return md, proj


def main():
    ap = argparse.ArgumentParser(description="文风卡对齐（MD 真源 · 只提示）")
    ap.add_argument("--file", help="待检文本（UTF-8）；缺省读 stdin")
    ap.add_argument("--card", required=True, help="文风卡 MD 原卡（或 JSON 投影，会自动找 MD）")
    ap.add_argument("--projection", help="显式指定投影路径（缺省取同名 .json）")
    ap.add_argument("--json", action="store_true")
    a = ap.parse_args()
    text = 口径.read_text(a.file) if a.file else sys.stdin.read()
    proj = None
    try:
        md, proj = resolve_paths(a.card, a.projection)
        card = 文风卡.load_card(md, proj)
    except 文风卡.CardError as exc:
        sys.stderr.write(str(exc) + "\n")
        return 2
    prompts = 对齐.align(text, card)
    hints = card.get("提示", [])
    if a.json:
        口径.dump({
            "check": "文风卡对齐",
            "提示": hints,
            "prompts": prompts,
            "readings": 句长.measure(text),
            "卡": {"版本": card.get("版本"), "提取时间": card.get("提取时间"),
                   "来源": card.get("来源"), "带": card.get("带"),
                   "覆盖项": card.get("覆盖项"), "行号": card.get("行号")},
        })
    else:
        for hint in hints:
            sys.stdout.write(hint + "\n")
        for line in prompts:
            sys.stdout.write(line + "\n")
        if not prompts:
            sys.stdout.write("（零提示）\n")
    return 0


if __name__ == "__main__":
    sys.exit(main())
