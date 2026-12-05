#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""watchset-concurrency-fixture · 1175 并发写复现夹具（纯 Python，不跑 Gradle）

复现场景：两进程同时对**同一份** watchset 表做不同流转（S1 draft→confirmed、
S2 draft→rejected）。旧版固定 `<data>.tmp` ⇒ 共用临时件＋后写覆盖先写（丢更新）；
1175 版唯一临时名＋单写者锁 ⇒ 一成一败（rc 0 / rc 4），或排队都成。

判据（任一不满足即 FAIL）：
  · 两进程 rc 只能是 0（成功）或 4（另一写入者持锁，明确拒绝）；
  · 表仍是合法 JSON，且 rc=0 的每条更新都在最终表里（无静默丢更新）；
  · 无 `<data>.*.tmp` 临时件、无 `<data>.lock` 残留（异常退出也必清理）。

用法：
  python tools/watchset-concurrency-fixture.py [--tree <仓库根>] [--rounds 8]
输出：每轮 rc 对＋是否撞锁；末尾 PASS/FAIL 与撞锁轮数。
"""
import argparse
import json
import os
import shutil
import subprocess
import sys
import threading

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
DATA = os.path.join("skills", "writing-style", "data", "watchset-1130.json")
TRANS = os.path.join("tools", "watchset-transition.py")
JOBS = (("S1", "confirmed"), ("S2", "rejected"))


def one_round(tree, r):
    bucket = "C:/tmp/zd1175-conc-%02d" % r
    if os.path.isdir(bucket):
        shutil.rmtree(bucket)
    os.makedirs(bucket)
    dp = os.path.join(bucket, "watchset.json")
    shutil.copy2(os.path.join(tree, DATA), dp)

    gate = threading.Barrier(len(JOBS))
    results = [None] * len(JOBS)

    def worker(i, eid, to):
        cmd = [sys.executable, os.path.join(tree, TRANS), "--data", dp,
               "--id", eid, "--to", to, "--who", "1175 并发夹具",
               "--when", "2026-12-05T23:00:00+08:00", "--basis", "1175 F3"]
        gate.wait()  # 两进程尽量同时起跑，制造真实争用
        p = subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8")
        results[i] = (p.returncode, p.stdout.strip())

    ts = [threading.Thread(target=worker, args=(i, eid, to))
          for i, (eid, to) in enumerate(JOBS)]
    for t in ts:
        t.start()
    for t in ts:
        t.join()

    probs = []
    for (eid, to), (rc, out) in zip(JOBS, results):
        if rc not in (0, 4):
            probs.append("%s rc=%d（应 0 或 4）：%s" % (eid, rc, out[:80]))
    try:
        with open(dp, encoding="utf-8") as fh:
            final = json.load(fh)
        for (eid, to), (rc, out) in zip(JOBS, results):
            if rc == 0:
                e = next(x for x in final.get("entries", []) if x.get("id") == eid)
                if e.get("status") != to:
                    probs.append("丢更新：rc=0 的 %s 最终 status=%r（应 %s）" %
                                 (eid, e.get("status"), to))
    except Exception as exc:
        probs.append("JSON 损坏/读不回：%s" % exc)

    leftovers = [x for x in os.listdir(bucket)
                 if x.endswith(".tmp") or x.endswith(".lock")]
    if leftovers:
        probs.append("残留临时件/锁：%s" % leftovers)

    rcs = tuple(r[0] for r in results)
    return rcs, any(rc == 4 for rc in rcs), probs


def main():
    ap = argparse.ArgumentParser(description="1175 并发写复现夹具")
    ap.add_argument("--tree", default=ROOT)
    ap.add_argument("--rounds", type=int, default=8)
    a = ap.parse_args()
    tree = os.path.abspath(a.tree)

    bad, collided = [], 0
    for r in range(1, a.rounds + 1):
        rcs, hit, probs = one_round(tree, r)
        collided += 1 if hit else 0
        print("轮 %02d rc=%s 撞锁=%s %s" %
              (r, rcs, "是" if hit else "否", "OK" if not probs else "FAIL: " + "；".join(probs)))
        bad.extend("轮%d %s" % (r, x) for x in probs)

    print("—— %d 轮，撞锁 %d 轮，问题 %d 条，%s ——" %
          (a.rounds, collided, len(bad), "PASS" if not bad else "FAIL"))
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
