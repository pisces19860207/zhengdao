#!/usr/bin/env python3
# -*- coding: utf-8 -*-
r"""entry-coverage-ledger.py —— 登记表的机器列（1174，2026-12-05）。

为什么有它
----------
373/454 的结论表 `tools/entry-coverage-conclusions.json` 里混着两类东西：
  · **人工判断列**：verdict（接线/不急/该删/唯一实现待消费）、note（谁接/理由）、
    已接线存档的 left_ledger_at／wired_at／fact —— 只有人能定，脚本永不改写；
  · **机器可算列**：声明落在哪个 `file:line`、生产侧有几处引用、在哪几行、测试在哪几行。
手抄第二类必然漂移（1174 的 B/ProseExtractor 就是这么变成陈旧项的：1148 接了线，
登记表还写着「后续接线单」）。故把第二类收进每条的 `auto` 块，只由本脚本写。

auto 块的口径（A/B/已接线存档，键＝顶层符号名）
    scan           A / B / wired / absent —— 当场重扫的归属
    decl           顶层声明处 "file:line"（无声明 ⇒ null）
    prod_refs      生产语料（app/src/main，剥注释）里点本符号的位置，去声明文件，≤8 条 "file:line"
    test_refs      测试语料（app/src/test＋androidTest）里点本符号的位置，≤8 条
    self_file_refs 声明文件内除声明行外的同名词命中数（同文件自用，A/B 桶的证据）
auto 块的口径（C 区，键＝prefs 真实键值）
    scan           C / absent
    read           读点 "file:line"（现扫描不在 C ⇒ null）

同输入同输出
------------
键序固定、引用列表稳定排序、无时间戳、无随机、无环境依赖 ⇒ 同一棵树跑两次 `--sync`，
文件逐字节一致（diff 必为空）。这是硬口径，不是「大概一致」。

用法
----
    python tools/entry-coverage-ledger.py --sync     # 唯一写盘路径：只刷 auto 块
    python tools/entry-coverage-ledger.py --check    # 只读：auto 块与现扫描不一致 ⇒ 退出 1
退出码：0 = 一致/已刷新；1 = --check 有漂移；2 = 用法或仓库不对。

边界
----
* 不判生死、不改 verdict、不删条目、不动 docs/entry-coverage.{md,json}（那两份归
  tools/check-entry-coverage.py）。
* 判据本体（A/B/C 分类、词索引、剥注释）全部复用 check-entry-coverage.py，一个字不复制。
"""

from __future__ import annotations

import argparse
import importlib.util
import json
import re
import sys
from collections import OrderedDict
from pathlib import Path

REGISTRY_REL = "tools/entry-coverage-conclusions.json"
SYMBOL_AREAS = ("A", "B", "已接线存档")
GATE_AREA = "C"
MAX_REFS = 8
AUTO_KEYS_SYMBOL = ("scan", "decl", "prod_refs", "test_refs", "self_file_refs")
AUTO_KEYS_GATE = ("scan", "read")


def repo_root(explicit: str | None) -> Path:
    root = Path(explicit) if explicit else Path(__file__).resolve().parent.parent
    if not (root / "app" / "src" / "main").is_dir():
        raise SystemExit("[ledger] 不像仓库根：%s（找不到 app/src/main）" % root)
    return root


def load_checker():
    """按路径载入 check-entry-coverage.py（文件名带连字符，不能 import）。

    只用它的 Corpus/classify_ab/classify_c/sole_impl_index：分类口径与判据**唯一一份**，
    本脚本不复制、不改写——否则两处口径一分叉，登记表与清单就会背对背漂。
    """
    path = Path(__file__).resolve().parent / "check-entry-coverage.py"
    spec = importlib.util.spec_from_file_location("entry_coverage_checker", path)
    if spec is None or spec.loader is None:  # pragma: no cover - 环境异常
        raise SystemExit("[ledger] 载入 %s 失败" % path)
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


def scan(root: Path) -> tuple[dict, dict, dict]:
    """返回 (scan_symbol→info, scan_gate→info, meta)。info 已按 auto 口径成型。"""
    ec = load_checker()
    corp = ec.Corpus(root)
    prod_index = corp.index(sorted(set(corp.prod_rel) | set(corp.extra_prod)))
    full_index = corp.index(sorted(set(corp.prod_rel) | set(corp.extra_prod) | set(corp.debug_rel)
                                   | set(corp.test_rel) | set(corp.proguard_rel)))
    test_index = corp.index(sorted(corp.test_rel))
    debug_index = corp.index(sorted(corp.debug_rel))
    pg_index = corp.index(sorted(corp.proguard_rel))
    ab, wired = ec.classify_ab(corp, prod_index, full_index, test_index, debug_index, pg_index)
    c_list, gates_with_write = ec.classify_c(corp)
    decls = ec.sole_impl_index(corp)

    where = {}
    for f in ab:
        where[f["symbol"]] = f["list"]

    symbols: dict = {}
    for sym in sorted(set(decls) | set(where)):
        hits_decl = sorted(decls.get(sym, []))
        decl = "%s:%d" % (hits_decl[0][0], hits_decl[0][1]) if hits_decl else None
        decl_file = hits_decl[0][0] if hits_decl else None
        prod_refs = []
        if decl_file:
            for (r, ln, _o) in sorted(corp.hits(sym, prod_index, exclude_file=decl_file)):
                prod_refs.append("%s:%d" % (r, ln))
        test_refs = ["%s:%d" % (r, ln) for (r, ln, _o) in sorted(corp.hits(sym, test_index))]
        self_file_refs = 0
        if decl_file and decl_file in corp.files:
            stripped = corp.files[decl_file][1]
            self_file_refs = max(len(re.findall(r"\b%s\b" % re.escape(sym), stripped)) - 1, 0)
        if sym in where:
            bucket = where[sym]
        elif prod_refs or self_file_refs:
            bucket = "wired"
        elif decl_file:
            bucket = "unresolved"       # 有声明、零生产引用、零测试引用 ⇒ 应进 A；走到这里说明扫描变了
        else:
            bucket = "absent"
        symbols[sym] = {
            "scan": bucket,
            "decl": decl,
            "prod_refs": prod_refs[:MAX_REFS],
            "test_refs": test_refs[:MAX_REFS],
            "self_file_refs": self_file_refs,
        }

    gates = {f["key"]: {"scan": "C", "read": "%s:%d" % (f["read_file"], f["read_line"])}
             for f in c_list}
    meta = {
        "top_level_public": len({f["symbol"] for f in ab}) + wired,
        "wired": wired,
        "A": sum(1 for f in ab if f["list"] == "A"),
        "B": sum(1 for f in ab if f["list"] == "B"),
        "C": len(c_list),
        "gates_with_write_path": gates_with_write,
    }
    return symbols, gates, meta


def auto_block(area: str, key: str, symbols: dict, gates: dict) -> OrderedDict:
    if area == GATE_AREA:
        info = gates.get(key) or {"scan": "absent", "read": None}
        return OrderedDict((k, info[k]) for k in AUTO_KEYS_GATE)
    info = symbols.get(key) or {
        "scan": "absent", "decl": None, "prod_refs": [], "test_refs": [], "self_file_refs": 0,
    }
    return OrderedDict((k, info[k]) for k in AUTO_KEYS_SYMBOL)


def load_registry(path: Path) -> OrderedDict:
    return json.loads(path.read_text(encoding="utf-8"), object_pairs_hook=OrderedDict)


def dump_registry(path: Path, reg: OrderedDict) -> None:
    """与既有文件逐字节同款：2 空格缩进、CRLF、尾换行（工作树口径）。"""
    text = json.dumps(reg, ensure_ascii=False, indent=2).replace("\n", "\r\n") + "\r\n"
    path.write_bytes(text.encode("utf-8"))


def sync(root: Path) -> int:
    reg_path = root / REGISTRY_REL
    reg = load_registry(reg_path)
    symbols, gates, meta = scan(root)
    changed = 0
    for area in SYMBOL_AREAS + (GATE_AREA,):
        part = reg.get(area) or {}
        for key in list(part):
            want = auto_block(area, key, symbols, gates)
            if part[key].get("auto") != want:
                changed += 1
            part[key]["auto"] = want
    dump_registry(reg_path, reg)
    print("[ledger] 扫描：顶层公开面 %d ／ 生产可达 %d ｜ A %d ／ B %d ／ C %d ｜ 有活写口闸 %d"
          % (meta["top_level_public"], meta["wired"], meta["A"], meta["B"], meta["C"],
             meta["gates_with_write_path"]))
    print("[ledger] --sync：auto 块刷新 %d 条（人工列一字未改）；登记表共 %d 条"
          % (changed, sum(len(reg.get(a) or {}) for a in SYMBOL_AREAS + (GATE_AREA,))))
    return 0


def check(root: Path) -> int:
    reg_path = root / REGISTRY_REL
    reg = load_registry(reg_path)
    symbols, gates, meta = scan(root)
    drifted: list[str] = []
    for area in SYMBOL_AREAS + (GATE_AREA,):
        part = reg.get(area) or {}
        for key in list(part):
            want = auto_block(area, key, symbols, gates)
            have = part[key].get("auto")
            if have == want:
                continue
            if have is None:
                drifted.append("%s/%s auto 块缺失" % (area, key))
                continue
            for field in want:
                if have.get(field) != want[field]:
                    drifted.append("%s/%s auto.%s：盘中=%r / 重算=%r"
                                   % (area, key, field, have.get(field), want[field]))
    if drifted:
        print("[ledger] --check：%d 处漂移（跑 python tools/entry-coverage-ledger.py --sync 刷新）"
              % len(drifted))
        for line in drifted:
            print("[ledger] 漂移：%s" % line)
        return 1
    print("[ledger] --check：绿（auto 块与现扫描一致；顶层公开面 %d ／ 生产可达 %d）"
          % (meta["top_level_public"], meta["wired"]))
    return 0


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("root", nargs="?", default=None)
    ap.add_argument("--sync", action="store_true", help="刷新 auto 块（唯一写盘路径）")
    ap.add_argument("--check", action="store_true", help="只读：auto 块与现扫描不一致即退出 1")
    args = ap.parse_args()
    if args.sync == args.check:
        print("[ledger] 用法：--sync 或 --check（二选一）")
        return 2
    root = repo_root(args.root)
    return sync(root) if args.sync else check(root)


if __name__ == "__main__":
    sys.exit(main())
