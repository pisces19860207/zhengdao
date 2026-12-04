#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""watchset-transition · 唯一允许改回归集状态的入口（1130）

用法：
  python tools/watchset-transition.py --data skills/writing-style/data/watchset-1130.json \
      --id S1 --to confirmed --who "蓝总管（会话 1130）" \
      --when 2026-12-04T18:00:00+08:00 --basis "R2／真跑读数"

非法流转、缺 who/when/basis、目标条不存在 ⇒ 拒写并退出 1。
写入前整表备份到同目录 .bak（一次一份），便于回滚。
"""
import argparse
import importlib.util
import json
import os
import shutil
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
CHECKS = os.path.join(ROOT, "skills", "writing-style", "checks")


def _load_state():
    p = os.path.join(CHECKS, "watchset_state.py")
    spec = importlib.util.spec_from_file_location("watchset_state", p)
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


def main():
    ap = argparse.ArgumentParser(description="回归集状态流转（写入唯一入口）")
    ap.add_argument("--data", required=True)
    ap.add_argument("--id", required=True)
    ap.add_argument("--to", required=True)
    ap.add_argument("--who", required=True)
    ap.add_argument("--when", required=True)
    ap.add_argument("--basis", required=True)
    a = ap.parse_args()

    ws = _load_state()
    with open(a.data, encoding="utf-8") as fh:
        data = json.load(fh)
    target = next((e for e in data.get("entries", []) if e.get("id") == a.id), None)
    if target is None:
        print("拒绝：无此条 %s" % a.id)
        return 1
    rec = {"who": a.who, "when": a.when, "basis": a.basis}
    new, err = ws.apply(target, a.to, rec)
    if err:
        print("拒绝：%s" % err)
        return 1
    # 只有 confirmed 才允许进 gold tier（机械约束，别处不许直接改 tiers）
    if a.to == "confirmed" and a.id not in data["tiers"].get("silver", []):
        print("提示：该条原不在 silver，已按 confirmed 处理；gold 入列仍需 check-watchset 通过")
    data["entries"] = [new if e.get("id") == a.id else e for e in data["entries"]]
    shutil.copy2(a.data, a.data + ".bak")
    with open(a.data, "w", encoding="utf-8") as fh:
        json.dump(data, fh, ensure_ascii=False, indent=2)
    print("已流转 %s → %s（who=%s；when=%s；basis=%s）" %
          (a.id, a.to, a.who, a.when, a.basis))
    return 0


if __name__ == "__main__":
    sys.exit(main())
