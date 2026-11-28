#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""check-dep-direction.py —— 依赖方向闸（954-C，2026-11-28）：state 不进 UI/agent/bridge/browser、state 不摸 android.* 的 UI/Context 类（例外逐条进 docs 白名单）、:policy/:core 不反向 import baopu.*；存量基线只许减少。

## 它是闸，不是报告

954-A（搬 :worldmodel 成真模块）与在飞的 947/948/925/926/928/931/894 全部同域，现在搬包必撞——
所以先不动包，把「谁不许 import 谁」钉成机检（规则表在 docs/dep-direction.md，rules_hash 钉死），
搬包动手之前先有尺子。只读扫描：不跑构建、不改任何生产 import（954-C 判据 G5 零生产改动）。

## 三条断言（规则表为真源，脚本只是执行器）

- R1：:app 的 baopu/state/** 不许 import ui / baopu.agent / bridge / browser；
- R2：baopu/state/** 不许 import android.* 的 UI/Context 类——例外**逐条**登记进
  docs/dep-direction.md 的白名单表（文件:行 + 为什么允许），不登记＝红；
- R3：:policy / :core 不许 import 任何 com.example.zhengdao.baopu.*。注意 :policy 自己的源码
  就放在 com.example.zhengdao.baopu 包里（293 抽匣没改包名），同包引用不需要 import；
  显式写出来的自 import 一律按违规算——与 PolicyBoundaryGateTest 的闭集口径一致。

## 用法

    python3 tools/check-dep-direction.py                    # 判红（CI 与本地同一条命令）
    python3 tools/check-dep-direction.py --update-baseline  # 建档/收账（只许减少，新增即拒）
    python3 tools/check-dep-direction.py --selftest         # F1–F5＋V1–V3 合成夹具，全在临时目录

## 四类红（退出码 1）＋ 一类退出码 2

1. 新增违规：不在基线、也不在白名单 ⇒ 红（夹具 F1；R2 命中未登记同此，F2/V2）；
2. 基线该减：import 改掉/删掉后基线里那条没了对应 ⇒ 红——还债是好事，但必须
   --update-baseline 显式收账（F3/V3），顺手改 import 想溜过去不行；
3. 白名单过期：登记的条目已经没有对应命中 ⇒ 红（docs 该删那条了）；
4. 规则被钉死：规则表被改（rules_hash 不符）/规则被关（基线里钉着、这次没跑它）/
   扫描面缩水（该扫的文件比基线下限还少）⇒ 红（V1）。
退出码 2＝基建没了：基线文件或 docs 两张表缺失/损坏——删表不许变绿。

## 基线（tools/dep-direction-baseline.json）只许减少

- debt 只删不增：--update-baseline 遇到新签名直接拒绝（新增违规必须修掉，不许沉进基线）；
- R2 的例外不许沉基线：只能走 docs 白名单（G2 逐条登记）；
- 规则表改动必须连 rules_hash 一起动（手删字段重算＝评审可见的显式动作）。

## 口径（别猜）

- 只扫各模块 main 源集（docs 规则表里三处扫描根），测试源码不扫；只认 .kt/.java；
- 只认去注释后的 import 行；`import x.y.*` 通配按前缀命中；`as` 别名剥掉再判；
- 目标以 `.*` 结尾＝前缀（整包含子包）；不带＝精确类名全等；
- R2 的「UI/Context 类」＝ docs 表里的闭集＋UI 整包（android.view/android.widget/android.webkit）；
  androidx 不在本闸范围：state 现存的 androidx.core.content.edit 是 SharedPreferences 扩展，
  属存储不算 UI/Context（审过）；
- 白名单按（规则,文件,import 目标）三元组匹配；docs 里的行号是审阅指针，漂移不红，
  三元组对不上才红；
- 基线 debt 里的存量是「认了账的现状」：正常跑只列出、退出 0（G3 首次全列出不修）；
  「有违规退非 0」指的是四类红。
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import sys
import tempfile
from dataclasses import dataclass
from datetime import date
from pathlib import Path
from typing import Dict, List, Optional, Sequence, Set, Tuple

try:  # Windows 控制台默认 GBK：个别字符编不出来时降级替换，不让闸自己崩
    sys.stdout.reconfigure(errors="replace")
except Exception:  # noqa: BLE001 - reconfigure 是尽力而为
    pass

ROOT = Path(__file__).resolve().parent.parent
DOCS = ROOT / "docs/dep-direction.md"
BASELINE = ROOT / "tools/dep-direction-baseline.json"

RULES_BEGIN = "<!-- dep-rules:start -->"
RULES_END = "<!-- dep-rules:end -->"
WL_BEGIN = "<!-- dep-whitelist:start -->"
WL_END = "<!-- dep-whitelist:end -->"

MODULE_BY_PREFIX = (
    ("app/src/main/", ":app"),
    ("policy/src/main/", ":policy"),
    ("core/src/main/", ":core"),
)

IMPORT_RE = re.compile(r"^\s*import\s+(\S+)\s*$")
ALIAS_RE = re.compile(r"\s+as\s+\w+$")
SEP_CELL_RE = re.compile(r"^[-: ]*$")

E_OK, E_RED, E_INFRA = 0, 1, 2


@dataclass(frozen=True)
class Rule:
    """一条方向断言：在这些扫描根里，这些禁止目标命中即违规。"""

    rid: str
    roots: Tuple[str, ...]
    targets: Tuple[str, ...]


@dataclass(frozen=True)
class Hit:
    rule: str
    file: str
    line: int
    target: str
    module: str


# ── docs 解析（规则表＋白名单表都是机读的） ──────────────────────────────


def _between(text: str, begin: str, end: str, what: str) -> str:
    i, j = text.find(begin), text.find(end)
    if i < 0 or j < 0 or j < i:
        raise ValueError("找不到 %s（%s … %s）" % (what, begin, end))
    return text[i + len(begin): j]


def _rows(cell_text: str, ncols: int) -> List[List[str]]:
    rows: List[List[str]] = []
    for raw in cell_text.splitlines():
        line = raw.strip()
        if not line.startswith("|"):
            continue
        cells = [c.strip() for c in line.strip("|").split("|")]
        if all(SEP_CELL_RE.match(c) for c in cells):
            continue
        if len(cells) != ncols:
            raise ValueError("表格行 %d 列（应为 %d）：%s" % (len(cells), ncols, line))
        rows.append(cells)
    return rows


def parse_rules(docs_text: str) -> List[Rule]:
    """规则表：| 规则 | 扫描根（+ 分隔多个） | 禁止 import 目标（ / 分隔多个） |"""
    out: List[Rule] = []
    for cells in _rows(_between(docs_text, RULES_BEGIN, RULES_END, "规则表"), 3):
        rid, roots_cell, targets_cell = cells
        if rid == "规则":
            continue
        roots = tuple(r.strip() for r in roots_cell.split("+") if r.strip())
        targets = tuple(t.strip() for t in targets_cell.split("/") if t.strip())
        if not rid or not roots or not targets:
            raise ValueError("规则行不完整（三样都得有）：%s" % cells)
        out.append(Rule(rid, roots, targets))
    if not out:
        raise ValueError("规则表一行都没有——删表不许变绿")
    return out


def parse_whitelist(docs_text: str) -> List[Dict[str, object]]:
    """白名单表：| 规则 | 文件 | 行 | import | 为什么允许 |（逐条登记，五样齐全）"""
    out: List[Dict[str, object]] = []
    for cells in _rows(_between(docs_text, WL_BEGIN, WL_END, "白名单表"), 5):
        if cells[0] == "规则":
            continue
        rid, fname, lineno, target, reason = cells
        if not (rid and fname and target and reason):
            raise ValueError("白名单行缺列（文件:行/import/为什么允许 都必填）：%s" % cells)
        if not lineno.isdigit():
            raise ValueError("白名单行号必须是整数：%s" % cells)
        out.append({"rule": rid, "file": fname.replace("\\", "/"),
                    "line": int(lineno), "target": target, "reason": reason})
    return out


def rules_hash(rules: Sequence[Rule]) -> str:
    """规则表指纹：改任何一格（根/目标/加行/删行）都会变——基线钉的就是它。"""
    norm = "\n".join("%s|%s|%s" % (r.rid, "+".join(r.roots), "/".join(r.targets))
                     for r in rules)
    return hashlib.sha256(norm.encode("utf-8")).hexdigest()[:16]


# ── 扫描（只读） ────────────────────────────────────────────────────────


def strip_comments(src: str) -> str:
    """去掉 // 行注释与 /* */ 块注释（只用于认 import 行，不追求完美词法）。"""
    src = re.sub(r"/\*.*?\*/", "", src, flags=re.S)
    return re.sub(r"//[^\n]*", "", src)


def imports_of(path: Path) -> List[Tuple[int, str]]:
    """一个源文件 ⇒ [(行号, import 目标)]；目标保留 `x.y.*` 通配，`as` 别名剥掉。"""
    out: List[Tuple[int, str]] = []
    text = strip_comments(path.read_text(encoding="utf-8", errors="replace"))
    for idx, raw in enumerate(text.splitlines(), 1):
        m = IMPORT_RE.match(raw)
        if not m:
            continue
        tok = ALIAS_RE.sub("", m.group(1).strip())
        if tok:
            out.append((idx, tok))
    return out


def target_hit(entry: str, fqn: str) -> bool:
    if entry.endswith(".*"):
        pkg = entry[:-2]
        return fqn == pkg or fqn.startswith(pkg + ".")
    return fqn == entry


def module_of(rel: str) -> str:
    for prefix, module in MODULE_BY_PREFIX:
        if rel.startswith(prefix):
            return module
    return "?(未登记源集)"


def scan_hits(root: Path, rules: Sequence[Rule]) -> Tuple[List[Hit], Dict[str, int]]:
    """按规则逐根扫描 ⇒ (命中清单, 每条规则扫过的文件数)。只读，不写任何文件。"""
    hits: List[Hit] = []
    scanned: Dict[str, int] = {}
    for rule in rules:
        files: List[Path] = []
        for sub in rule.roots:
            base = root / sub
            if base.is_dir():
                files += [p for p in sorted(base.rglob("*"))
                          if p.suffix in (".kt", ".java")]
        scanned[rule.rid] = len(files)
        for path in files:
            rel = path.relative_to(root).as_posix()
            for lineno, fqn in imports_of(path):
                if any(target_hit(t, fqn) for t in rule.targets):
                    hits.append(Hit(rule.rid, rel, lineno, fqn, module_of(rel)))
    hits.sort(key=lambda h: (h.module, h.file, h.line))
    return hits, scanned


# ── 基线 ────────────────────────────────────────────────────────────────


def load_baseline(path: Path) -> Dict[str, object]:
    if not path.is_file():
        raise FileNotFoundError("基线不在库")
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
    except Exception as exc:  # noqa: BLE001 - 损坏的基线必须红，不能当绿
        raise ValueError("基线读不出来/损坏：%s" % exc)
    for key in ("rules", "rules_hash", "min_scanned", "debt"):
        if key not in data:
            raise ValueError("基线缺字段 %s" % key)
    return data


def sig_of(hit: Hit) -> Tuple[str, str, str]:
    return (hit.rule, hit.file, hit.target)


def debt_of(hits: Sequence[Hit], wl_keys: Set[Tuple[str, str, str]]) -> List[Dict[str, str]]:
    """未获白名单批准的命中 ⇒ 基线 debt 形状（不含行号：行号漂移不该打断账本）。"""
    return [{"rule": h.rule, "file": h.file, "target": h.target}
            for h in hits if sig_of(h) not in wl_keys]


def read_docs(root: Path) -> Tuple[List[Rule], List[Dict[str, object]]]:
    docs_path = root / "docs/dep-direction.md"
    if not docs_path.is_file():
        raise ValueError("docs/dep-direction.md 不在——闸没了真源")
    text = docs_path.read_text(encoding="utf-8", errors="replace")
    return parse_rules(text), parse_whitelist(text)


def wl_keys_of(wl: Sequence[Dict[str, object]]) -> Set[Tuple[str, str, str]]:
    return {(str(w["rule"]), str(w["file"]), str(w["target"])) for w in wl}


# ── 判红 ────────────────────────────────────────────────────────────────


def check(root: Path, enforced: Optional[Sequence[str]] = None,
          emit=print) -> int:
    """主判红：0＝现状与基线+白名单一致；1＝四类红；2＝基建缺失/损坏。"""
    reds: List[str] = []
    try:
        rules, wl = read_docs(root)
    except ValueError as exc:
        emit("[exit2] %s——删表不许变绿" % exc)
        return E_INFRA
    if enforced is None:
        enforced = [r.rid for r in rules]
    active = [r for r in rules if r.rid in enforced]
    try:
        base = load_baseline(root / "tools/dep-direction-baseline.json")
    except FileNotFoundError:
        emit("[exit2] 基线不在库——先 --update-baseline 建档并入库")
        return E_INFRA
    except ValueError as exc:
        emit("[exit2] %s" % exc)
        return E_INFRA

    hits, scanned = scan_hits(root, active)
    hash_now = rules_hash(rules)
    if hash_now != base["rules_hash"]:
        reds.append("[红·规则被改] rules_hash 不符（基线 %s ≠ docs %s）——改规则表必须"
                    "连基线的 rules_hash 一起动" % (base["rules_hash"], hash_now))
    for rid in base["rules"]:
        if rid not in scanned:
            reds.append("[红·规则被关] 基线钉着 %s，这次没跑它（V1 形状）" % rid)
        elif scanned[rid] < base["min_scanned"].get(rid, 0):
            reds.append("[红·扫描面缩水] %s 只扫 %d 个文件，基线下限 %d"
                        % (rid, scanned[rid], base["min_scanned"][rid]))

    keys = wl_keys_of(wl)
    live = {sig_of(h): h for h in hits}
    debt_sigs = {(str(d["rule"]), str(d["file"]), str(d["target"]))
                 for d in base["debt"]}
    for d in base["debt"]:
        if d["rule"] == "R2":
            reds.append("[红·基线夹带] %s：规则②的例外不许沉基线，只能走 docs 白名单"
                        % d["file"])
    n_new = n_debt = n_wl = 0
    for h in hits:
        if sig_of(h) in keys:
            emit("[白名单·已登记] %s | %s | %s:%d" % (h.module, h.target, h.file, h.line))
            n_wl += 1
        elif sig_of(h) in debt_sigs:
            emit("[基线·存量] %s | %s | %s:%d" % (h.module, h.target, h.file, h.line))
            n_debt += 1
        elif h.rule == "R2":
            reds.append("[红·白名单未登记] %s | %s | %s:%d —— android UI/Context 的例外"
                        "必须逐条进 docs/dep-direction.md（文件:行＋为什么允许）"
                        % (h.module, h.target, h.file, h.line))
            n_new += 1
        else:
            reds.append("[红·新增] %s | %s | %s:%d" % (h.module, h.target, h.file, h.line))
            n_new += 1
    for d in base["debt"]:
        s = (d["rule"], d["file"], d["target"])
        if s not in live:
            reds.append("[红·基线该减] %s | %s | %s —— import 已经不在，跑"
                        " --update-baseline 收账" % (d["rule"], d["target"], d["file"]))
    for key in sorted(keys - set(live)):
        reds.append("[红·白名单过期] %s | %s | %s —— 命中已经不在，docs 该删这条"
                    % (key[0], key[2], key[1]))
    _summary(emit, scanned, base, n_new, n_debt, n_wl, len(reds))
    for line in reds:
        emit(line)
    return E_RED if reds else E_OK


def _summary(emit, scanned: Dict[str, int], base: Dict[str, object],
             n_new: int, n_debt: int, n_wl: int, n_red: int) -> None:
    floors = ", ".join("%s=%s/下限%s" % (rid, scanned.get(rid, "未跑"),
                                        base["min_scanned"].get(rid, "?"))
                       for rid in sorted(set(scanned) | set(base["rules"])))
    emit("== 依赖方向闸（954-C）扫描面：%s" % floors)
    emit("== 汇总：新增 %d · 存量基线 %d · 白名单 %d · 红 %d 处 ⇒ 退出码 %d"
         % (n_new, n_debt, n_wl, n_red, E_RED if n_red else E_OK))


# ── 建档/收账（只许减少） ────────────────────────────────────────────────


def update_baseline(root: Path, emit=print) -> int:
    try:
        rules, wl = read_docs(root)
    except ValueError as exc:
        emit("[exit2] %s" % exc)
        return E_INFRA
    hits, scanned = scan_hits(root, rules)
    keys = wl_keys_of(wl)
    debt = debt_of(hits, keys)
    r2_leak = [d for d in debt if d["rule"] == "R2"]
    if r2_leak:
        emit("[拒绝] 规则②命中必须先逐条登记 docs 白名单，不许沉进基线：")
        for d in r2_leak:
            emit("  %s | %s" % (d["file"], d["target"]))
        return E_RED
    path = root / "tools/dep-direction-baseline.json"
    if not path.is_file():
        _write_baseline(path, rules, scanned, debt)
        emit("[建档] 首次基线——当前全部命中逐条列出（G3 只列不修）：%d 条进 debt"
             % len(debt))
        for h in hits:
            emit("  %s | %s | %s | %s:%d" % (h.rule, h.module, h.target, h.file, h.line))
        emit("[建档] 扫描面下限 %s；白名单 %d 条在 docs" % (scanned, len(keys)))
        return E_OK
    try:
        old = load_baseline(path)
    except ValueError as exc:
        emit("[exit2] %s" % exc)
        return E_INFRA
    if rules_hash(rules) != old["rules_hash"]:
        emit("[拒绝] 规则表被改（rules_hash 不符）——收账被拒：先改回 docs，或写明"
             "为什么后手删基线的 rules_hash 字段重算")
        return E_RED
    if not set(old["rules"]) <= {r.rid for r in rules}:
        emit("[拒绝] 规则被关不许收账（基线：%s）" % old["rules"])
        return E_RED
    old_sigs = {(d["rule"], d["file"], d["target"]) for d in old["debt"]}
    grown = [d for d in debt if (d["rule"], d["file"], d["target"]) not in old_sigs]
    if grown:
        emit("[拒绝] 基线只许减少——这些是基线里没有的新违规，必须修掉，不许沉进基线：")
        for d in grown[:20]:
            emit("  %s | %s | %s" % (d["rule"], d["file"], d["target"]))
        return E_RED
    kept = [d for d in debt if (d["rule"], d["file"], d["target"]) in old_sigs]
    _write_baseline(path, rules, scanned, kept,
                    base_commit=str(old.get("base_commit", "81656bb16")))
    emit("[收账] debt %d → %d（只许减少）；扫描面下限刷新为 %s"
         % (len(old["debt"]), len(kept), scanned))
    return E_OK


def _write_baseline(path: Path, rules: Sequence[Rule], scanned: Dict[str, int],
                    debt: List[Dict[str, str]], base_commit: str = "81656bb16") -> None:
    doc = {
        "_说明": "依赖方向闸存量账（954-C）：debt 只删不增；规则②例外走 docs 白名单；"
                 "改规则表必须连 rules_hash 一起动。收账：--update-baseline。",
        "base_commit": base_commit,
        "generated": date.today().isoformat(),
        "rules": [r.rid for r in rules],
        "rules_hash": rules_hash(rules),
        "min_scanned": dict(scanned),
        "debt": sorted(debt, key=lambda d: (d["rule"], d["file"], d["target"])),
    }
    path.write_text(json.dumps(doc, ensure_ascii=False, indent=2) + "\n",
                    encoding="utf-8", newline="\n")


# ── 自测：F1–F5 夹具 + V1–V3 变异（全在临时目录，不碰仓库） ─────────────

_FICTION = "app/src/main/java/com/example/zhengdao/baopu/state/fiction/FictionMode.kt"
_THERMO = "app/src/main/java/com/example/zhengdao/baopu/state/thermo/Thermo.kt"
_WL_ROW = ("| R2 | %s | 15 | android.content.Context | 649 房型：唯一读写口只摸"
           " SharedPreferences，不碰 View/Activity |" % _FICTION)


def _fixture_docs(wl_rows: List[str], rules_text: Optional[str] = None) -> str:
    """夹具 docs：规则表默认抄真仓那份（顺带把真表解析也钉进自测）。"""
    if rules_text is None:
        rules_text = "\n".join(
            "| %s | %s | %s |" % (r.rid, " + ".join(r.roots), " / ".join(r.targets))
            for r in parse_rules(DOCS.read_text(encoding="utf-8", errors="replace")))
    wl = "\n".join(wl_rows) if wl_rows else "（空：当前没有登记任何例外）"
    return ("# 依赖方向闸（selftest 夹具）\n\n<!-- dep-rules:start -->\n| 规则 | 扫描根 |"
            " 禁止 import 目标 |\n| --- | --- | --- |\n%s\n<!-- dep-rules:end -->\n\n"
            "<!-- dep-whitelist:start -->\n| 规则 | 文件 | 行 | import | 为什么允许 |\n"
            "| --- | --- | --- | --- | --- |\n%s\n<!-- dep-whitelist:end -->\n"
            % (rules_text, wl))


def _build_repo(root: Path, *, wl_rows: Optional[List[str]] = None,
                rules_text: Optional[str] = None, fiction_import: bool = True,
                thermo_imports: Tuple[str, ...] = (),
                debt: Optional[List[Dict[str, str]]] = None) -> None:
    """搭一个最小假仓（形状与真仓一致，只扫 import）。baseline 按 docs+源码现算。"""
    (root / "docs").mkdir(parents=True, exist_ok=True)
    (root / "tools").mkdir(parents=True, exist_ok=True)
    (root / "docs/dep-direction.md").write_text(
        _fixture_docs(wl_rows if wl_rows is not None else [_WL_ROW], rules_text),
        encoding="utf-8", newline="\n")
    sources = {
        _FICTION: ("package com.example.zhengdao.baopu.state.fiction\n\n"
                   + ("import android.content.Context\n\n" if fiction_import else "")
                   + "class FictionModeGate\n"),
        _THERMO: "package com.example.zhengdao.baopu.state.thermo\n\n"
                 + "".join("import %s\n" % t for t in thermo_imports)
                 + "class Thermo\n",
        "policy/src/main/java/com/example/zhengdao/baopu/Mediator.kt":
            "package com.example.zhengdao.baopu\n\nclass Mediator\n",
        "core/src/main/java/com/example/zhengdao/core/RunLog.kt":
            "package com.example.zhengdao.core\n\nclass RunLog\n",
    }
    for rel, text in sources.items():
        p = root / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(text, encoding="utf-8", newline="\n")
    docs_text = (root / "docs/dep-direction.md").read_text(encoding="utf-8")
    rules = parse_rules(docs_text)
    wl_keys = wl_keys_of(parse_whitelist(docs_text))
    hits, scanned = scan_hits(root, rules)
    # 夹具的自动 debt 与真仓同一纪律：R2 的例外只能走白名单，不许自动沉基线——
    # 否则 F2/V2 的「未登记」就被夹具自己洗成了「存量」，负例洗白。
    auto = [d for d in debt_of(hits, wl_keys) if d["rule"] != "R2"]
    baseline = {"_说明": "selftest 存量账", "base_commit": "fixture",
                "generated": "2026-11-28", "rules": [r.rid for r in rules],
                "rules_hash": rules_hash(rules), "min_scanned": scanned,
                "debt": debt if debt is not None else auto}
    (root / "tools/dep-direction-baseline.json").write_text(
        json.dumps(baseline, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8", newline="\n")


def _run_drill(name: str, expect: int, fn, failures: List[str],
               tag: Optional[str] = None) -> None:
    """跑一例：退出码要对；给了 tag 就还要红对地方（防「红但红得莫名其妙」）。"""
    out: List[str] = []
    code = fn(out)
    ok = code == expect and (tag is None or tag in "\n".join(out))
    if not ok:
        failures.append("%s ⇒ 退出 %d（期望 %d）%s"
                        % (name, code, expect,
                           "" if tag is None else "；输出里没见到 %s" % tag))
    print("  [%s] %s ⇒ 退出 %d（期望 %d）" % ("咬住" if ok else "失守", name, code, expect))


def selftest() -> int:
    """F1–F5＋V1–V3 全跑一遍：该红的红、该绿的绿、收账只减。全在临时目录。"""
    failures: List[str] = []
    with tempfile.TemporaryDirectory() as tmp:
        def chk(root: Path, **kw):
            return lambda o: check(root, emit=o.append, **kw)

        def upd(root: Path):
            return lambda o: update_baseline(root, emit=o.append)

        def new(name: str, **kw) -> Path:
            path = Path(tmp) / name
            _build_repo(path, **kw)
            return path

        base = new("f5-base")
        _run_drill("F5 全在白名单 ⇒ exit 0", E_OK, chk(base), failures,
                   tag="[白名单·已登记]")
        f1 = new("f1-new-ui-import")
        (f1 / _THERMO).write_text(
            "package com.example.zhengdao.baopu.state.thermo\n\n"
            "import com.example.zhengdao.ui.Foo\n\nclass Thermo\n",
            encoding="utf-8", newline="\n")
        _run_drill("F1 state/thermo 加一行 import ui.", E_RED, chk(f1), failures,
                   tag="[红·新增]")
        f2 = new("f2-wl-missing", wl_rows=[])
        _run_drill("F2 白名单未登记", E_RED, chk(f2), failures,
                   tag="[红·白名单未登记]")
        f3 = new("f3-import-changed", fiction_import=False)
        _run_drill("F3 顺手改 import（白名单过期）", E_RED, chk(f3), failures,
                   tag="[红·白名单过期]")
        f4 = new("f4-no-baseline")
        (f4 / "tools/dep-direction-baseline.json").unlink()
        _run_drill("F4a 基线不在库（缺「只许减少」的账本）", E_INFRA, chk(f4), failures)
        f4b = new("f4-refuse-grow")
        (f4b / _THERMO).write_text(
            "package com.example.zhengdao.baopu.state.thermo\n\n"
            "import com.example.zhengdao.ui.New\n\nclass Thermo\n",
            encoding="utf-8", newline="\n")
        _run_drill("F4b 收账想把新违规沉进基线 ⇒ 拒", E_RED, upd(f4b), failures,
                   tag="[拒绝]")
        eh = new("eh-rules-changed")
        tampered = (eh / "docs/dep-direction.md").read_text(encoding="utf-8").replace(
            "android.webkit.* /", "android.webkit.* / android.graphics.* /", 1)
        (eh / "docs/dep-direction.md").write_text(tampered, encoding="utf-8",
                                                  newline="\n")
        _run_drill("规则表被改（rules_hash 钉死）", E_RED, chk(eh), failures,
                   tag="[红·规则被改]")
        v1 = new("v1-rule-off")
        _run_drill("V1 关规则①（基线钉着、这次没跑）", E_RED, chk(v1, enforced=("R2", "R3")),
                   failures, tag="[红·规则被关]")
        v2 = new("v2-wl-not-registered",
                 wl_rows=[_WL_ROW.replace("android.content.Context |",
                                          "android.content.Context2 |", 1)])
        _run_drill("V2 白名单不登记（target 对不上）", E_RED, chk(v2), failures,
                   tag="[红·白名单未登记]")
        debt_row = [{"rule": "R1", "file": _THERMO,
                     "target": "com.example.zhengdao.ui.Old"}]
        v3g = new("v3-debt-live", thermo_imports=("com.example.zhengdao.ui.Old",),
                  debt=[dict(d) for d in debt_row])
        _run_drill("V3 前置：存量基线认账 ⇒ exit 0", E_OK, chk(v3g), failures,
                   tag="[基线·存量]")
        v3r = new("v3-debt-stale", debt=[dict(d) for d in debt_row])
        _run_drill("V3 改 import 让基线变小 ⇒ 红", E_RED, chk(v3r), failures,
                   tag="[红·基线该减]")
        _run_drill("收账只减（把过期那条收掉）", E_OK, upd(v3r), failures,
                   tag="[收账]")
        n_debt = len(json.loads(
            (v3r / "tools/dep-direction-baseline.json").read_text(encoding="utf-8"))["debt"])
        if n_debt != 0:
            failures.append("收账后 debt 剩 %d 条（期望 0）" % n_debt)
        print("  [%s] 收账后 debt 清零 ⇒ %d 条（期望 0）"
              % ("咬住" if n_debt == 0 else "失守", n_debt))
    if failures:
        print("selftest 失守 %d 例：\n  %s" % (len(failures), "\n  ".join(failures)))
        return E_RED
    print("selftest 全咬住（该红红、该绿绿、收账只减；夹具全在临时目录）")
    return E_OK


def main() -> int:
    parser = argparse.ArgumentParser(description="依赖方向闸（954-C）——只读扫描判红")
    parser.add_argument("--update-baseline", action="store_true",
                        help="建档/收账：只许减少，新增违规直接拒绝")
    parser.add_argument("--selftest", action="store_true",
                        help="F1–F5＋V1–V3 合成夹具自测（全在临时目录）")
    args = parser.parse_args()
    if args.selftest:
        return selftest()
    if args.update_baseline:
        return update_baseline(ROOT)
    return check(ROOT)


if __name__ == "__main__":
    sys.exit(main())
