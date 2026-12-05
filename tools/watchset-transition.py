#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""watchset-transition · 唯一允许改回归集状态的入口（1130 建 · 1162 同步 tiers＋原子替换 · 1175 并发封口）

用法：
  python tools/watchset-transition.py --data skills/writing-style/data/watchset-1130.json \
      --id S1 --to confirmed --who "蓝总管（会话 1130）" \
      --when 2026-12-04T18:00:00+08:00 --basis "R2／真跑读数"

非法流转、缺 who/when/basis、目标条不存在 ⇒ 拒写并退出 1。

1162 修的两个坑：
  1. **状态改了 tiers 不动**——旧版只在「原不在 silver」时打印一句提示，既不除名也不入列，
     于是「已人工确认的样例」仍留在 silver 被当候选跑。现改为流转后同步 tiers：
       draft→confirmed      silver 除名；够格（状态＋人确认＋期望/依据齐）才入 gold
       confirmed→deprecated gold 除名
       draft→rejected       silver 除名
     同步判定只在 `skills/writing-style/checks/watchset_state.py` 的 tier_sync 里写一份。
  2. **中途异常留半截**——旧版直接 open(data,"w") 就地写。现改为写 `<data>.tmp` →
     回读校验（JSON 可解析、本条状态已落、tiers 与状态互锁、无重复/孤儿 ID）→ 才
     `os.replace` 原子替换；任一步失败则清掉临时件、原表一个字节都不动。

1175 修的第三个坑：**并发写争用**。旧版固定 `<data>.tmp`，两个进程同时流转会：
  ① 共用同一个临时件——A 写一半 B 又写，A 回读到的可能是 B 的内容；
  ② 都基于同一份旧 data 计算——后 `os.replace` 的把先落的更新整批吞掉（丢更新）。
现改为双保险：
  · 唯一临时名 `<data>.<nonce>.tmp`（nonce＝uuid4 前 12 位），两进程不再共用一个临时件；
  · 单写者锁 `<data>.lock`，用 `os.open(O_CREAT|O_EXCL|O_WRONLY)` 原子抢占，抢不到立即
    退出 4 并点名锁文件——一成一败，明确拒绝而不是静默丢更新；
  · 整段「读→改→写→回读校验→备份→替换」都在锁内；退出（含异常）必释放锁、清临时件。
  锁文件被强杀残留时不自动超时接管（避免把正常慢进程误判为过期），报错给出手工清理路径。

写入前整表备份到同目录 .bak（一次一份，覆盖上一份），便于回滚。
退出码：0 成功；1 非法流转/校验不过/写入失败；4 另一写入者持锁（并发拒写）。
"""
import argparse
import importlib.util
import json
import os
import shutil
import sys
import uuid

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
CHECKS = os.path.join(ROOT, "skills", "writing-style", "checks")


def _load_state():
    p = os.path.join(CHECKS, "watchset_state.py")
    spec = importlib.util.spec_from_file_location("watchset_state", p)
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


def _verify(ws, back, eid, to):
    """临时件回读校验：能读出来、本条落对了、tiers 与状态互锁、ID 表没坏。"""
    probs = []
    es = [e for e in back.get("entries") or [] if e.get("id") == eid]
    if len(es) != 1:
        probs.append("%s 在 entries 里有 %d 份（应恰好 1 份）" % (eid, len(es)))
        return probs
    entry = es[0]
    if entry.get("status") != to:
        probs.append("%s status=%r，应 %s" % (eid, entry.get("status"), to))
    tiers = back.get("tiers") or {}
    for tier in ("gold", "silver"):
        if eid in (tiers.get(tier) or []) and not ws.tier_status_ok(entry, tier):
            probs.append("%s 仍在 %s，但状态 %r 不属于该 tier（tier 未同步）" %
                         (eid, tier, entry.get("status")))
    probs.extend(ws.tier_id_findings(back))
    return probs


def _acquire_lock(data_path):
    """原子抢占单写者锁：返回 (锁路径, fd)；抢不到返回 (None, None)。"""
    lock = data_path + ".lock"
    try:
        fd = os.open(lock, os.O_CREAT | os.O_EXCL | os.O_WRONLY)
        return lock, fd
    except OSError:  # FileExistsError（被占）与权限错都按「拿不到锁」处理
        return None, None


def _release_lock(lock_path, fd):
    """释放锁：先关 fd 再删锁文件；删不到也不能把异常抛给调用方。"""
    try:
        os.close(fd)
    except (OSError, TypeError):
        pass
    try:
        os.remove(lock_path)
    except (OSError, TypeError):
        pass


def main():
    ap = argparse.ArgumentParser(description="回归集状态流转（写入唯一入口）")
    ap.add_argument("--data", required=True)
    ap.add_argument("--id", required=True)
    ap.add_argument("--to", required=True)
    ap.add_argument("--who", required=True)
    ap.add_argument("--when", required=True)
    ap.add_argument("--basis", required=True)
    a = ap.parse_args()

    lock_path, lock_fd = _acquire_lock(a.data)
    if lock_path is None:
        print("拒绝：另一写入者正在操作（锁 %s 存在），一条未写；请稍后重试，"
              "确认无进程后可手工删除该锁" % (a.data + ".lock"))
        return 4

    # 唯一临时名：两进程不再共用 <data>.tmp（1175）；os.replace 那行仍保持原样，
    # 1162 门禁 R5.atomic / M6 的源码锚点继续有效。
    tmp = "%s.%s.tmp" % (a.data, uuid.uuid4().hex[:12])
    try:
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

        tiers, acts = ws.tier_sync(data.get("tiers") or {}, a.id, new)
        out = dict(data)
        out["entries"] = [new if e.get("id") == a.id else e for e in data["entries"]]
        out["tiers"] = tiers

        with open(tmp, "w", encoding="utf-8") as fh:
            json.dump(out, fh, ensure_ascii=False, indent=2)
            fh.flush()
            os.fsync(fh.fileno())
        with open(tmp, encoding="utf-8") as fh:
            back = json.load(fh)
        probs = _verify(ws, back, a.id, a.to)
        if probs:
            print("拒绝：临时件校验不过，原表未动；问题=%s" % probs)
            return 1
        shutil.copy2(a.data, a.data + ".bak")
        os.replace(tmp, a.data)
    except Exception as exc:  # 就地写会留半截；这里失败即清临时件、原表不动
        print("拒绝：写入失败，原表未动（%s）" % exc)
        return 1
    finally:
        if os.path.exists(tmp):
            try:
                os.remove(tmp)
            except OSError:
                pass
        _release_lock(lock_path, lock_fd)

    print("已流转 %s → %s（who=%s；when=%s；basis=%s）" %
          (a.id, a.to, a.who, a.when, a.basis))
    print("tier 同步：%s" % ("；".join(acts) if acts else "无变化"))
    return 0


if __name__ == "__main__":
    sys.exit(main())
