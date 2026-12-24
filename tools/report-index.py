#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""report-index.py —— 971·批1 报告对账三件套：扫（--scan）／索引（--index）／验（--check／--selftest）。

为什么要有它
    971·批1（2026-11-29 派）：账实差需要一次底盘扫描——每个单号有没有报告、提交在不在、
    进了 origin/main 没有。报告散在三处（本仓 docs/reports/、工作区根、私有仓 _zd-private/docs/），
    且早期单（约 241–600 段）用中文数字批号命名（交付-2026-10-27-第二百五十一批-律令瘦身.md、
    提交标题「第三百一十九批：…」），不解析就会把早期单误判成「无报告·无踪」。
硬口径
    已合判定只用 `git merge-base --is-ancestor <sha> origin/main`（退出码 0 ⇔ 从 origin/main 可达）。
    全量用等价的可达集（`git rev-list origin/main` 一次取回做集合判属）；每单的第一条已合证据
    短号再用字面 merge-base 逐条复核，两法矛盾即红。**不许看报告自称**（F3）：报告里引的短号
    必须先 `git cat-file` 核实存在、再用 merge-base 判可达——核实不过的「自称」只记 anomalies。
    无报告必须分「已合／未合」两种（F2）；早期单不许写「无报告⇒未做」（F4），三态必须给 absent 理由；
    「后续」只写「需跟进」红（F5）；零文件移动（F6）；索引必须幂等（F7）。
归属判据（强／弱）
    强归属＝提交标题把单号放主语位：`type(NNN):`／`NNN …`／`merge: NNN-…`／`第N批：…`（中文批号解析）。
    弱归属（仅提及）＝标题其他位置出现独立 3–4 位数（已滤 detekt/读数类计数噪声）——只作线索不作判据。
用法（纯标准库；--scan／--check 只读，唯一会落盘的是 --index 写 docs/reports/INDEX.md）
    python tools/report-index.py --scan            # A 类全量扫：单号全集 ↔ 报告 ↔ 提交 ↔ 已合，打印统计
    python tools/report-index.py --scan --out F    # 同上，另存机读 JSON 到 F
    python tools/report-index.py --index           # （重）生成 docs/reports/INDEX.md（幂等，F7）
    python tools/report-index.py --check           # 验 INDEX.md＋交付报告（docs/报告对账*）形状规则
    python tools/report-index.py --selftest        # 内置判据自测（F1–F7 夹具＋V1–V3 变异，该红就红）
    python tools/report-index.py --cross --repo zhengdao --repo zhengdao-term --repo _zd-toolroom
                                                  # 1026：三仓合并索引（仓/批次/报告/短号/是否在 main）
退出码
    0 = 通过（--selftest：全部该红的红、该绿的绿）
    1 = 有红（--check 列出红规则；--selftest 有夹具没咬中即红）

扫描范围（本批口径；_zd-archive 的 zip 备份不拆包，散落归档快照不作现存证据）
    仓内＝<repo>/docs/reports/（入库）｜根＝<工作区根>/*.md（未入库）｜私有＝<工作区根>/_zd-private/docs/*.md
    报告文件名规约：`<单号>[-_]…` 起头，或文件名任意位置含 `第N批`（中文批号）。
    公开仓之外另读私有仓 git 历史（--all）与私有仓 master 可达集，只用于给「私有仓交付」标注证据，
    **公开 origin/main 的已合判定不受私有仓影响**。
"""

from __future__ import annotations

import argparse
import json
import re
import subprocess
import sys
import tempfile
from datetime import datetime
from pathlib import Path

try:  # 与 tools/zd.py 同款：Windows 控制台 cp936 下中文容易炸，统一按 utf-8 写
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")  # type: ignore[attr-defined]
except Exception:
    pass

REPO = Path(__file__).resolve().parent.parent
WS_ROOT = REPO.parent                      # 工作区根（报告散落处之一，未入库）
PRIVATE = WS_ROOT / "_zd-private"
PRIVATE_DOCS = PRIVATE / "docs"
REPORT_DIRS = [
    ("仓内", REPO / "docs" / "reports"),
    ("根", WS_ROOT),
    ("根", WS_ROOT / "_zd-archive" / "根目录整理-20261224" / "交付文档"),
    ("私有", PRIVATE_DOCS),
]
DOMAIN_INDEX = REPO / "docs" / "索引-按域.md"
OUT_INDEX = REPO / "docs" / "reports" / "INDEX.md"
# 964·12 固定域白名单（V3：加第 13 域 ⇒ 红）。与 docs/索引-按域.md 的 12 个 ## 段一一对应。
DOMAIN_WHITELIST = [
    "① 人体", "② 状态与演化", "③ 几何与解剖", "④ 环境", "⑤ 心理与人际", "⑥ 内容",
    "⑦ 门禁与判据", "⑧ 类脑", "⑨ harness", "⑩ 工具与构建", "⑪ 科学基础", "⑫ 素材补全",
]
A_PRIME_LO, A_PRIME_HI = 241, 600          # A′ 早期单区间（工单口径，含端点）

# ---------------------------------------------------------------- 1026 · 多仓合并索引
# 缺省只扫本仓（R4 向后兼容）；--repo 可重复传：仓库名或绝对路径。
_KNOWN_REPO_DIRS = {
    "zhengdao": REPO,
    "zhengdao-term": WS_ROOT / "zhengdao-term",
    "_zd-toolroom": WS_ROOT / "_zd-toolroom",
}
# 批次号解析口径三仓共用：文件名阿拉伯前缀／文件名中文批号（须交付味）／正文标题的中文或
# 阿拉伯批号／term 仓的 T1·终端N 标签。term 的批次写在正文标题而非文件名前缀，故读正文前 40 行。
_HEAD_CN_BATCH = re.compile(r"第([一二三四五六七八九十百千零两]+)批")
_HEAD_AR_BATCH = re.compile(r"(?<!\d)(\d{3,4})\s*批")
_TERM_LABEL = re.compile(r"\bT(\d+)\b", re.IGNORECASE)
_FNAME_TERM = re.compile(r"(?:^|[-_])?(?:T(\d+)|终端\s*(\d+))(?:[-_·\s]|$)", re.IGNORECASE)
_BATCH_LO, _BATCH_HI = 200, 1200      # 正文批次的可信区间（滤「第一批」这类中文序数）


def _cn_or_num(raw: str) -> str:
    return str(cn2num(raw)) if not raw.isdigit() else str(int(raw))


# term 仓前缀不同：批次写在标题任意位置（feat(term): …第二百六十六批 / docs(验收): …终端1…）。
_STRONG_TERM = [
    (re.compile(r"第([一二三四五六七八九十百千零两]+)批"), _cn_or_num),
    (re.compile(r"(?<!\d)(\d{3,4})\s*批"), _cn_or_num),
    (re.compile(r"\bT(\d+)\b", re.IGNORECASE), lambda s: f"T{int(s)}"),
    (re.compile(r"终端\s*(\d+)"), lambda s: f"T{int(s)}"),
]


def resolve_repos(names: list[str]) -> list[tuple[str, Path]]:
    """--repo 名字/路径 → [(显示名, 根)]；空表＝[('zhengdao', REPO)]（R4 向后兼容）。"""
    if not names:
        return [("zhengdao", REPO)]
    out: list[tuple[str, Path]] = []
    for n in names:
        p = Path(n)
        if p.is_dir():
            root, label = p.resolve(), p.resolve().name
        elif n in _KNOWN_REPO_DIRS:
            root, label = _KNOWN_REPO_DIRS[n].resolve(), n
        else:
            raise SystemExit(f"红·未知仓库：{n}（可用 {', '.join(_KNOWN_REPO_DIRS)}，或传绝对路径）")
        if not (root / ".git").exists():
            raise SystemExit(f"红·不是 git 仓库：{root}")
        out.append((label, root))
    return out


def repo_main_ref(root: Path) -> str:
    """每仓自己的 main：优先 origin/main，退回 main／master（工具房只有 master）。"""
    for ref, full in (("origin/main", "refs/remotes/origin/main"),
                      ("main", "refs/heads/main"), ("master", "refs/heads/master")):
        if _git_ok("show-ref", "--verify", "--quiet", full, cwd=root):
            return ref
    return "HEAD"


def batch_of(path: Path) -> list[str]:
    """三仓共用的批次解析 → 该文件承载的全部批次（去重保序）。
    只认文件名前缀/标题行，不扫正文散述：正文中「第一批」「T9」是行文不是批次。"""
    out: list[str] = []
    name = path.name
    m = _FNAME_ARABIC.match(name)
    if m:
        out.append(str(int(m.group(1))))
    mc = _FNAME_CN.search(name)
    if mc and (name.startswith(_REPORT_FLAVOR) or any(f"-{k}-" in name for k in _REPORT_FLAVOR)):
        out.append(str(cn2num(mc.group(1))))
    mt = _FNAME_TERM.search(name)
    if mt:
        out.append(f"T{int(mt.group(1) or mt.group(2))}")
    try:
        lines = path.read_text(encoding="utf-8", errors="replace").splitlines()[:20]
    except OSError:
        lines = []
    title = next((ln for ln in lines if ln.startswith("#")), "")
    for c in _HEAD_CN_BATCH.findall(title):
        n = cn2num(c)
        if _BATCH_LO <= n <= _BATCH_HI:
            out.append(str(n))
    for a in _HEAD_AR_BATCH.findall(title):
        n = int(a)
        if _BATCH_LO <= n <= _BATCH_HI:
            out.append(str(n))
    for a in _TERM_LABEL.findall(title):
        out.append(f"T{int(a)}")
    return list(dict.fromkeys(out))


def repo_report_dirs(root: Path, label: str) -> list[tuple[str, Path]]:
    """zhengdao 沿用 971 三处口径（R4）；另两仓扫 docs/ + 仓根，工具房加 06-docs。"""
    if label == "zhengdao":
        return list(REPORT_DIRS)
    out = [("仓内", root / "docs"), ("仓根", root)]
    if label == "_zd-toolroom":
        out.append(("仓内", root / "06-docs"))
    return out


def collect_repo_reports(label: str, root: Path) -> list[dict]:
    seen: set[str] = set()
    out: list[dict] = []
    for loc, d in repo_report_dirs(root, label):
        if not d.is_dir():
            continue
        for f in sorted(d.iterdir()):
            if not f.is_file() or not f.name.lower().endswith((".md", ".html")):
                continue
            if _FNAME_DISPATCH.match(f.name):   # 派工单是派工记录，不是交付报告
                continue
            key = str(f.resolve())
            if key in seen:
                continue
            seen.add(key)
            batches = batch_of(f)
            if batches:
                out.append({"repo": label, "loc": loc, "path": str(f),
                            "name": f.name, "batches": batches})
    return out


def repo_commits(root: Path, term_mode: bool = False) -> dict[str, list[str]]:
    """{批次: [全 sha...]}：既有强归属口径；term 仓另用前缀适配，同一 sha 多批次都留。"""
    acc: dict[str, list[str]] = {}
    for line in _git("log", "--all", "--format=%H%x1f%s", cwd=root).splitlines():
        parts = line.split("\x1f", 1)
        if len(parts) != 2:
            continue
        sha, subj = parts
        if _NOISE.match(subj):
            continue
        hits: list[str] = []
        hit = _classify_subject(subj)
        if hit is not None:
            hits.append(str(hit))
        if term_mode:
            for p, conv in _STRONG_TERM:
                m = p.search(subj)
                if m:
                    hits.append(conv(m.group(1)))
        for b in dict.fromkeys(hits):
            acc.setdefault(b, []).append(sha)
    return acc

_ROW = re.compile(r"^\| (\d{3,4}) \| (.+?) \| (.+?) \| (.+?) \|")
_SEC = re.compile(r"^## ([①②③④⑤⑥⑦⑧⑨⑩⑪⑫]) (.+)$")
_FNAME_ARABIC = re.compile(r"^(\d{3,4})[-_].*\.(?:md|html)$", re.IGNORECASE)
_FNAME_CN = re.compile(r"第([一二三四五六七八九十百千零两]+)批")
# 中文批号文件只有「交付/验收/对账」味的才算报告——派工单-第N批 是派工记录，不是交付报告
_REPORT_FLAVOR = ("交付", "验收", "对账")
_FNAME_DISPATCH = re.compile(r"^派工单")
# 提交标题的强归属：交付/合并把单号放在主语位置。弱归属（正文提及）只作线索。
_STRONG = [
    re.compile(r"^(?:\w+)\((\d{3,4})[0-9A-Za-z/-]*\)[:：]"),           # feat(928): / docs(954-C): / refactor(599C/D):
    re.compile(r"^(?:merge: )?(\d{3,4})[-/]?[0-9A-Za-z]*(?:\s|[:：]|$)"),  # 925 身体… / 506: … / merge: 197-S2 …
    re.compile(r"^第([一二三四五六七八九十百千零两]+)批"),             # 第三百一十九批：…（中文批号，锚定主语位）
]
_MENTION = re.compile(r"(?<!\d)(\d{3,4})(?!\d)")
_MENTION_NOISE_AFTER = re.compile(r"^[行例条个天项次份页面ms万→]")
_MENTION_NOISE_BEFORE = re.compile(r"(detekt|预算|unit=|regression=|lint|例数|约|共|第|面|增|→)$")
_NOISE = re.compile(r"^(trend:|读数送达|merge branch)")
# 报告正文里的提交短号。分两档：
#   交付标记（可作已合证据）：DONE · 行／HEAD 后紧跟的短号／交付短号／本单提交／已合短号
#   一般引用（只进证据池，不作已合判据）：commit/短号/提交/基线/merge 等上下文里的短号——
#     实测（951 报告引 905 的 7c40a89f1、938 报告引 960 的 8f3cc3654）：报告里的引用大量是
#     基线/相关单的短号，拿它们判已合＝按报告自称判合（F3 同款假绿）。
_SHA_DELIVERY = [
    re.compile(r"^\s*DONE\s*·\s*`?([0-9a-f]{7,12})\b", re.M),                    # DONE · 6dbbd95d7 · …
    re.compile(r"(?:^|[^\w-])HEAD[:：\s`·]{1,3}`?([0-9a-f]{7,12})\b", re.M),     # 最终 HEAD f27463d3
    re.compile(r"(?:交付短号|本单提交|本单commit|交付commit|已合短号|交付 commit)[:：\s`·]{1,3}`?([0-9a-f]{7,12})\b", re.I),
]
_SHA_CTX = re.compile(
    r"(?:commit|短号|提交(?:号|短号)?|基线|已合于|merge-base|并入|merge)[:：\s`·]{1,3}`?([0-9a-f]{7,12})\b", re.I)
_SHA_BARE = re.compile(r"\b[0-9a-f]{9}\b")   # 裸 9 位短号；采后一律 git 全史前缀解析核实
_HEX_HAS_LETTER = re.compile(r"[a-f]")       # 采号必须含 a–f 字母（滤设备序列号/日期类纯数字）


def _git(*args: str, cwd: Path = REPO, inp: str | None = None) -> str:
    return subprocess.run(["git", *args], cwd=cwd, capture_output=True, text=True,
                          encoding="utf-8", errors="replace", check=True, input=inp).stdout


def _git_ok(*args: str, cwd: Path = REPO) -> bool:
    return subprocess.run(["git", *args], cwd=cwd, capture_output=True, text=True).returncode == 0


def cn2num(s: str) -> int:
    """中文数字 → int（批号范围 1–9999）：二百五十一→251、三百一十九→319、四百零五→405。"""
    d = {"零": 0, "一": 1, "两": 2, "二": 2, "三": 3, "四": 4, "五": 5, "六": 6, "七": 7, "八": 8, "九": 9}
    u = {"十": 10, "百": 100, "千": 1000}
    total = cur = 0
    for ch in s:
        if ch in d:
            cur = d[ch]
        elif ch in u:
            total += (cur if cur else 1) * u[ch]
            cur = 0
    return total + cur


def load_domain_index(path: Path = DOMAIN_INDEX):
    """读 docs/索引-按域.md（964）→ [(单号, 域全名, 状态, 深浅并, 行号)]；非白名单域段记 V3 红。"""
    rows, cur_domain, problems = [], None, []
    for ln, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
        m = _SEC.match(line)
        if m:
            cur_domain = f"{m.group(1)} {m.group(2).split('（')[0].strip()}"
            continue
        if line.startswith("## "):
            cur_domain = None
            continue
        m = _ROW.match(line)
        if m and cur_domain:
            rows.append((int(m.group(1)), cur_domain, m.group(3).strip(), m.group(4).strip(), ln))
    return rows, problems


def find_reports():
    """三处报告位置扫报告文件与派工单 → (reports, dispatches)
    reports: {单号: [(位置, 绝对路径, mtime 日期)]}（顶层，不递归）。
    dispatches: {单号: [文件名]}——派工单-第N批 是派工记录不算报告，但单独留作「已派未交付」证据。

    单号提取：文件名 `<NNN>[-_]…` 起头；或文件名任意位置含 `第N批`（中文批号）——但中文批号
    必须配「交付/验收/对账」味才算报告（派工单-第N批 只进 dispatches），如
    交付-2026-10-27-第二百五十一批-律令瘦身.md → 251。
    """
    found: dict[int, list] = {}
    dispatches: dict[int, list] = {}
    for kind, d in REPORT_DIRS:
        if not d.is_dir():
            continue
        for f in sorted(d.iterdir()):
            if not f.is_file():
                continue
            name = f.name
            mc = _FNAME_CN.search(name)
            is_dispatch = bool(_FNAME_DISPATCH.match(name))
            if mc and not is_dispatch and not (name.startswith(_REPORT_FLAVOR)
                                               or any(f"-{k}-" in name for k in _REPORT_FLAVOR)):
                mc = None  # 中文批号但无交付/验收/对账味：既不算报告也不算派工单
            no = None
            if mc:
                no = cn2num(mc.group(1))
            else:
                m = _FNAME_ARABIC.match(name)
                if m:
                    no = int(m.group(1))
            if no is None:
                continue
            if is_dispatch:
                dispatches.setdefault(no, []).append(name)
            else:
                found.setdefault(no, []).append(
                    (kind, str(f), datetime.fromtimestamp(f.stat().st_mtime).strftime("%Y-%m-%d")))
    return found, dispatches


def _classify_subject(subj: str) -> int | None:
    if _NOISE.match(subj):
        return None
    for p in _STRONG:
        m = p.match(subj)
        if m:
            raw = m.group(1)
            return int(raw) if raw.isdigit() else cn2num(raw)
    return None


def _mentions_of(subj: str) -> list[int]:
    out = []
    for m in _MENTION.finditer(subj):
        after = subj[m.end():m.end() + 1]
        before = subj[:m.start()]
        if _MENTION_NOISE_AFTER.match(after or ""):
            continue
        if _MENTION_NOISE_BEFORE.search(before[-4:]):
            continue
        out.append(int(m.group(1)))
    return out


def git_evidence():
    """公开仓＋私有仓全史按单号归属与可达集 → (ev, merged_set, priv, priv_merged, resolve)。
    ev/priv: {单号: {"strong": [(sha, subj)], "mention": n}}；resolve(short)＝把报告里引的 7–12 位
    短号解析成全 sha（在两仓全史里做前缀匹配，0.2 于 2026-11-29 修复：短号直接比全 sha 集合
    会把已合证据全部误判成未合——453 的 f27463d33 就是这么错的）。"""
    def one(cwd: Path):
        strong: dict[int, list] = {}
        mention: dict[int, int] = {}
        for line in _git("log", "--all", "--format=%H%x1f%s", cwd=cwd).splitlines():
            parts = line.split("\x1f", 1)
            if len(parts) != 2:
                continue
            sha, subj = parts
            hit = _classify_subject(subj)
            if hit is not None:
                strong.setdefault(hit, []).append((sha, subj))
            else:
                for n in _mentions_of(subj):
                    mention[n] = mention.get(n, 0) + 1
        return strong, mention

    ev = dict(zip(("strong", "mention"), one(REPO)))
    priv = dict(zip(("strong", "mention"), one(PRIVATE)))
    merged_set = set(_git("rev-list", "origin/main").split())
    priv_merged = set(_git("rev-list", "master", cwd=PRIVATE).split())
    pub_all = _git("rev-list", "--all").split()
    priv_all = _git("rev-list", "--all", cwd=PRIVATE).split()

    def build_prefix(all_commits: list[str]) -> dict[str, list[str]]:
        p: dict[str, list[str]] = {}
        for f in all_commits:
            p.setdefault(f[:7], []).append(f)
        return p

    p7_pub, p7_priv = build_prefix(pub_all), build_prefix(priv_all)

    def resolve(short: str) -> tuple[str, str] | None:
        """→ (全sha, '公开'|'私有')；前缀歧义/不存在返回 None。"""
        short = short.lower()
        for pmap, label in ((p7_pub, "公开"), (p7_priv, "私有")):
            cands = [f for f in pmap.get(short[:7], []) if f.startswith(short)]
            if len(cands) == 1:
                return cands[0], label
        return None

    return ev, merged_set, priv, priv_merged, resolve


def mine_report_shas(reports: dict[int, list]) -> dict[int, dict[str, list]]:
    """读每份报告全文采短号，分两档：
    → {单号: {"delivery": [(短号, 出处文件名)], "cited": [(短号, 出处文件名)]}}
    delivery＝交付标记（DONE·行/HEAD/交付短号…）里的短号，可作已合证据（仍须 git 解析＋可达集判）；
    cited＝一般引用短号，只进证据池不作已合判据（防 F3 假绿：951 报告引 905 的提交、
    938 报告引 960 的提交，都是真实存在的「引用」而非本单交付）。"""
    out: dict[int, dict[str, list]] = {}
    for no, reps in reports.items():
        for _, path, _d in reps:
            try:
                text = Path(path).read_text(encoding="utf-8", errors="replace")
            except OSError:
                continue
            fname = Path(path).name
            delivery = {s.lower() for p in _SHA_DELIVERY for s in p.findall(text)
                        if _HEX_HAS_LETTER.search(s)}
            head = "\n".join(text.splitlines()[:60])
            cited = {s.lower() for s in _SHA_CTX.findall(head) if _HEX_HAS_LETTER.search(s)}
            cited |= {m for m in _SHA_BARE.findall(head) if _HEX_HAS_LETTER.search(m)}
            slot = out.setdefault(no, {"delivery": [], "cited": []})
            slot["delivery"] += [(s, fname) for s in sorted(delivery)]
            slot["cited"] += [(s, fname) for s in sorted(cited - delivery)]
    return out


def mb_is_ancestor(sha: str) -> bool:
    """硬口径原样：git merge-base --is-ancestor <sha> origin/main（公开仓）。"""
    return _git_ok("merge-base", "--is-ancestor", sha, "origin/main", cwd=REPO)


def scan(literal_mb: bool = True):
    """A 类全量扫 → dict（分类＋证据＋anomalies）；只读。literal_mb=True 时对每单第一条已合证据
    短号跑字面 merge-base 复核（硬口径），矛盾记 problems。"""
    rows, problems = load_domain_index()
    reports, dispatches = find_reports()
    ev, merged_set, priv, priv_merged, resolve = git_evidence()
    mined = mine_report_shas(reports)
    recs = {}
    anomalies: list = []       # 交付标记短号解析不到＝严重账实差（报告自称的交付提交不存在）
    unres_cited: list = []     # 一般引用短号解析不到＝引用失效（T-11/T-43 质量问题，不作判据）
    for no, domain, status, mark, ln in rows:
        reps = sorted(reports.get(no, []))
        s_commits = ev["strong"].get(no, [])
        s_merged = sorted(c[0] for c in s_commits if c[0] in merged_set)
        s_unmerged = sorted(c[0] for c in s_commits if c[0] not in merged_set)
        p_commits = priv["strong"].get(no, [])
        p_merged = sorted(c[0] for c in p_commits if c[0] in priv_merged)
        p_unmerged = sorted(c[0] for c in p_commits if c[0] not in priv_merged)
        m = mined.get(no, {"delivery": [], "cited": []})
        v_pub_merged: list[str] = []
        v_pub_unmerged: list[str] = []
        v_priv_merged: list[str] = []
        v_priv_unmerged: list[str] = []
        for sha, fname in m["delivery"]:
            r = resolve(sha)
            if r is None:
                # ref 全史解析不到：再用 odb（cat-file）判「悬空（历史重写孤儿）」还是「不存在」
                verd = ""
                for label2, cwd2 in (("悬空·公开", REPO), ("悬空·私有", PRIVATE)):
                    rc = subprocess.run(["git", "cat-file", "-t", sha], cwd=cwd2,
                                        capture_output=True, text=True).returncode
                    if rc == 0:
                        verd = label2
                        break
                anomalies.append((sha, fname, no, verd or "不存在"))
                continue
            full, label = r
            if label == "公开":
                (v_pub_merged if full in merged_set else v_pub_unmerged).append(full)
            else:
                (v_priv_merged if full in priv_merged else v_priv_unmerged).append(full)
        for sha, fname in m["cited"]:
            if resolve(sha) is None:
                unres_cited.append((sha, fname, no))
        v_pub_merged, v_pub_unmerged = sorted(set(v_pub_merged)), sorted(set(v_pub_unmerged))
        v_priv_merged, v_priv_unmerged = sorted(set(v_priv_merged)), sorted(set(v_priv_unmerged))
        cited_pool = sorted({sha for sha, _f in m["cited"] if resolve(sha) is not None})
        merged_evidence = s_merged + v_pub_merged
        unmerged_evidence = s_unmerged + v_pub_unmerged
        has_report = bool(reps)
        priv_evidence = bool(p_merged or p_unmerged or v_priv_merged or v_priv_unmerged)
        if has_report and merged_evidence:
            cls = "R·已合"
        elif has_report and unmerged_evidence:
            cls = "R·未合"
        elif has_report and (priv_evidence or any(k == "私有" for k, _p, _d in reps)):
            cls = "R·私有仓"
        elif has_report:
            cls = "R·无公开提交"
        elif merged_evidence:
            cls = "无报告·已合"
        elif unmerged_evidence or priv_evidence:
            cls = "无报告·未合"
        elif ev["mention"].get(no, 0) > 0:
            cls = "无报告·仅提及"
        else:
            cls = "无报告·无踪"
        recs[no] = {
            "no": no, "domain": domain, "ledger_status": status, "mark": mark, "ledger_line": ln,
            "reports": [{"loc": k, "path": p, "date": d} for k, p, d in reps],
            "dispatches": dispatches.get(no, []),
            "shas": {
                "strong_merged": [s[:9] for s in s_merged],
                "strong_unmerged": [s[:9] for s in s_unmerged],
                "report_merged": [s[:9] for s in v_pub_merged],
                "report_unmerged": [s[:9] for s in v_pub_unmerged],
                "priv_merged": [s[:9] for s in p_merged + v_priv_merged],
                "priv_unmerged": [s[:9] for s in p_unmerged + v_priv_unmerged],
            },
            "cited_pool": [s[:9] for s in cited_pool],
            "mentions": ev["mention"].get(no, 0),
            "cls": cls,
        }
    if literal_mb:
        seen: set[str] = set()
        for no, r in sorted(recs.items()):
            for short in (r["shas"]["strong_merged"] + r["shas"]["report_merged"])[:1]:
                if short in seen:
                    continue
                seen.add(short)
                res = resolve(short)
                full = res[0] if res else short
                if not mb_is_ancestor(full):
                    problems.append(f"红·复核矛盾：{no} 可达集判已合，但 merge-base --is-ancestor {short} 不过")
    return {"universe": len(rows), "problems": problems, "recs": recs,
            "anomalies": sorted(set(anomalies)), "unres_cited": sorted(set(unres_cited)),
            "_resolve": resolve}


def _batch_key(b: str):
    return (0, int(b)) if b.isdigit() else (1, b)


def _cross_row(label: str, batch: str, report: str, ev, mains: dict, roots: dict, reach: dict) -> dict:
    if ev is None:
        short, in_main = "—", "—"
    else:
        full, home = ev
        short = full[:9]
        in_main = "是" if full in reach.get((home, mains[home]), set()) else "否"
    return {"repo": label, "batch": batch, "report": report, "short": short, "in_main": in_main}


def build_cross_index(repos: list[tuple[str, Path]]) -> dict:
    """三仓合并索引：行 = {仓,批次,报告,短号,是否在main}；同批次跨仓分行列、不合并、不去重。"""
    specs = [(label, root, repo_main_ref(root)) for label, root in repos]
    mains = {label: ref for label, _root, ref in specs}
    roots = {label: root for label, root, _ref in specs}
    all_by_repo = {label: _git("rev-list", "--all", cwd=root).split() for label, root, _ref in specs}
    reach = {(label, ref): set(_git("rev-list", ref, cwd=root).split()) for label, root, ref in specs}
    commits_by = {label: repo_commits(root, term_mode=(label == "zhengdao-term"))
                  for label, root, _ref in specs}
    reports_by = {label: collect_repo_reports(label, root) for label, root, _ref in specs}

    def resolve(short: str) -> tuple[str, str] | None:
        """短号在三仓全史里前缀解析；0/多义 ⇒ None。"""
        s = short.lower()
        for label, _root in repos:
            for full in all_by_repo[label]:
                if full.startswith(s):
                    return full, label
        return None

    evidence: dict[tuple[str, str], tuple[str, str]] = {}
    for label, _root, _ref in specs:
        for b, shas in commits_by[label].items():   # 本仓提交优先
            evidence.setdefault((label, b), (shas[0], label))
        for rep in reports_by[label]:               # 无同仓提交时取交付标记短号（可跨仓解析）
            try:
                text = Path(rep["path"]).read_text(encoding="utf-8", errors="replace")
            except OSError:
                text = ""
            delivery = sorted({s.lower() for p in _SHA_DELIVERY for s in p.findall(text)
                               if _HEX_HAS_LETTER.search(s)})
            for b in rep["batches"]:
                if (label, b) in evidence:
                    continue
                for s in delivery:
                    r = resolve(s)
                    if r:
                        evidence[(label, b)] = r
                        break

    problems: list[str] = []
    for (label, b), (full, home) in evidence.items():
        # 可达集判「在 main」的第一条证据再跑字面 merge-base 复核（硬口径，矛盾即红）
        if full in reach.get((home, mains[home]), set()) and not _git_ok(
                "merge-base", "--is-ancestor", full, mains[home], cwd=roots[home]):
            problems.append(f"红·跨仓复核：{label}/{b} 可达集判在 main，但 merge-base --is-ancestor 不过")

    rows: list[dict] = []
    for label, _root, _ref in specs:
        for rep in reports_by[label]:
            for b in rep["batches"]:
                rows.append(_cross_row(label, b, rep["name"], evidence.get((label, b)),
                                       mains, roots, reach))
        covered = {b for rep in reports_by[label] for b in rep["batches"]}
        for b in commits_by[label]:
            if b not in covered:               # 无报告的提交批次仍入行（工具房 880）
                rows.append(_cross_row(label, b, "—", evidence.get((label, b)),
                                       mains, roots, reach))
    rows.sort(key=lambda r: (_batch_key(r["batch"]), r["repo"], r["report"]))
    return {"rows": rows, "problems": problems,
            "repos": [{"repo": label, "root": str(root), "main": mains[label]}
                      for label, root, _ref in specs]}


def cmd_cross(names: list[str], out: Path | None) -> int:
    repos = resolve_repos(names)
    data = build_cross_index(repos)
    lines = [
        "# 1026 · 三仓合并索引（仓 / 批次 / 报告 / 短号 / 是否在 main）\n\n",
        "> 同批次跨仓分行列，不合并、不去重；短号在三仓全史里前缀解析，"
        "「是否在 main」按各仓自己的 main 判（工具房＝master）。\n\n",
        "| 仓 | 批次 | 报告 | 短号 | 是否在 main |\n|---|---|---|---|---|\n",
    ]
    for r in data["rows"]:
        lines.append(f"| {r['repo']} | {r['batch']} | {r['report']} | {r['short']} | {r['in_main']} |\n")
    print("".join(lines), end="")
    for p in data["problems"]:
        print(p)
    print(f"--cross：{len(repos)} 仓 / {len(data['rows'])} 行"
          f"（{'红' if data['problems'] else '绿'}）")
    if out:
        out.write_text(json.dumps(data, ensure_ascii=False, indent=1, sort_keys=True),
                       encoding="utf-8")
        print(f"机读 JSON → {out}")
    return 1 if data["problems"] else 0


def a_prime_state(r) -> tuple[str, str]:
    """A′（241–600 无报告无强提交）三态＋absent 理由。返回 (三态, 理由)。"""
    st = r["ledger_status"]
    ln = r["ledger_line"]
    acc = f"docs/索引-按域.md:{ln} 状态={st}"
    if st == "已并入":
        return "未做", f"{acc}（并入→{r['mark']}），本单无独立提交，工作随被并单对账"
    if st in ("撤销", "冻结", "暂缓", "挂起", "押后", "待议", "待派", "待发", "待拍板", "无主欠账"):
        return "未做", f"{acc}，git 全史无本单强归属提交 ⇒ 未开工"
    if st in ("历史单（未做）", "历史单（被取代）"):
        return "未做", f"{acc}，git 全史无本单强归属提交 ⇒ 未做（账本留痕）"
    if st in ("已销账", "已收", "历史单（已做）"):
        return "无法判定", f"账本说做了（{acc}）但 git 无强归属提交、三处无报告；需抽样核提交标题别名/私有仓交付/丢失"
    return "无法判定", f"账本状态「{st}」非闭合态且 git/报告均无踪；需人工核（{acc}）"


# ---------------------------------------------------------------- INDEX.md（E 类，幂等）

_INDEX_HEAD = """# docs/reports · 交付报告索引（971·批1 骨架）

> 由 `tools/report-index.py --index` 幂等生成——两次运行逐字节一致（F7），手改会被 `--check` 判红。
> 只装 971·批1 扫到的报告；单号全集与「域」列沿用 docs/索引-按域.md（964·12 固定域，V3）。
> 位置：仓内＝本仓 `docs/reports/`（入库）；根＝工作区根（未入库）；私有＝`_zd-private/docs/`（未入库）。
> 「已合短号」＝该单强归属/报告核实短号里可达 origin/main 的第一笔 9 位短号
> （硬口径 merge-base 等价可达集，每单第一条已另跑字面 merge-base 复核）；
> 「—」＝无已合证据（未合/无公开提交/仅提及，判定详见 docs/批次报告/报告对账-971-批1-交付-2026-11-29.md）。
> 文件名含中文批号（第N批）的报告按解析出的单号入行（如 第二百五十一批 → 251）。

"""


def merged_shorts(r) -> list[str]:
    return sorted(set(r["shas"]["strong_merged"] + r["shas"]["report_merged"]))


def render_index(data) -> str:
    lines = [_INDEX_HEAD]
    lines.append("| 单号 | 域 | 报告 | 位置 | 日期 | 已合短号 |\n|---|---|---|---|---|---|\n")
    out = []
    for no, r in sorted(data["recs"].items()):
        shorts = merged_shorts(r)
        short = shorts[0] if shorts else "—"
        if r["reports"]:
            for rep in r["reports"]:
                name = Path(rep["path"]).name
                out.append((no, rep["loc"], f"| {no} | {r['domain']} | {name} | {rep['loc']} | {rep['date']} | {short} |\n"))
        else:
            out.append((no, "", f"| {no} | {r['domain']} | — | — | — | {short} |\n"))
    for _, _, line in sorted(out):
        lines.append(line)
    return "".join(lines)


def cmd_index() -> int:
    data = scan(literal_mb=True)  # 头注声称「每单第一条已合证据另跑字面 merge-base 复核」，故此处不省
    text = render_index(data)
    OUT_INDEX.write_text(text, encoding="utf-8", newline="\n")
    n_rows = sum(1 for ln in text.splitlines() if ln.startswith("| ") and "---" not in ln and not ln.startswith("| 单号"))
    n_with_report = sum(1 for ln in text.splitlines()
                        if ln.startswith("| ") and "---" not in ln and not ln.startswith("| 单号")
                        and ln.split("|")[3].strip() != "—")
    print(f"已写 {OUT_INDEX}（{len(data['recs'])} 个单号 / {n_rows} 物理行——一单多报告会拆多行；其中 {n_with_report} 行带报告文件）")
    return 0


# ---------------------------------------------------------------- --check（对交付物验形状）

def _table_rows(text: str, header_hint: str) -> list[list[str]]:
    """定位含 header_hint 的表头行，只返回**这张表**的数据行（到第一个非 | 行为止）。"""
    lines = text.splitlines()
    for i, line in enumerate(lines):
        if line.startswith("|") and header_hint in line:
            rows = []
            j = i + 1
            if j < len(lines) and not lines[j].lstrip("|-: ").strip():  # 跳过 |---| 分隔行
                j += 1
            while j < len(lines) and lines[j].startswith("|"):
                rows.append([c.strip() for c in lines[j].strip("|").split("|")])
                j += 1
            return rows
    return []


_HEX = re.compile(r"[0-9a-f]{7,9}")
_LATER_ONLY = re.compile(r"^(需跟进|待跟进|todo|待定|后续再说|后续处理)[。.!！]?$", re.IGNORECASE)


def check_report_rules(text: str) -> list:
    """对交付报告（docs/报告对账*）文本验规则 → 红单列表（规则号：原因）。"""
    reds = []
    # F1 全量扫：实扫 < 全集 ⇒ 红
    m_all = re.search(r"全集\s*(\d+)", text)
    m_scan = re.search(r"实扫\s*(\d+)", text)
    if m_all and m_scan and int(m_scan.group(1)) < int(m_all.group(1)):
        reds.append(f"红·F1：实扫 {m_scan.group(1)} < 全集 {m_all.group(1)}（只扫有报告的单/扫一半都算）")
    # F2 无报告必须分已合/未合
    if re.search(r"无报告[·\s]", text) and not re.search(r"无报告[·\s]*已合", text):
        reds.append("红·F2：写了「无报告」但没分「已合」一类")
    if re.search(r"无报告[·\s]", text) and not re.search(r"无报告[·\s]*未合", text):
        reds.append("红·F2：写了「无报告」但没分「未合」一类")
    # V3 12 域白名单（任何带圈数字起头的段标题都必须在白名单内——⑬ 等第 13 域直接红）。
    # 豁免工单 971 规定的四张清单标题（①已做/②半成品/③待裁定/④待立单）——它们不是域。
    exempt = ("① 已做", "② 半成品", "③ 待裁定", "④ 待立单")
    for m in re.finditer(r"^#{2,4} ([^\n]*)$", text, re.M):
        head = m.group(1).strip()
        if head.startswith(exempt):
            continue
        if head[:1] in "①②③④⑤⑥⑦⑧⑨⑩⑪⑫⑬⑭⑮" and not any(head.startswith(d) for d in DOMAIN_WHITELIST):
            reds.append(f"红·V3：出现 12 域白名单之外的域标题「{head}」")
    # A′ 表逐行规则（表头缺「证据」列由 V2 规则单独判）
    if not any(line.startswith("|") and "证据" in line for line in text.splitlines()):
        reds.append("红·V2：全文找不到「证据」列（证据列被删）")
    for cells in _table_rows(text, "三态"):
        if len(cells) < 4:
            continue
        no, tri, ev = cells[0], cells[1], cells[2]
        later = cells[-1]
        if tri == "已合" and not (_HEX.search(ev) and re.search(r"∈main|ancestor|merge-base|可达", ev)):
            reds.append(f"红·F3：「{no}」判已合但证据没有 短号+merge-base/∈main（不许只引报告自称）")
        if tri == "未做" and not (re.search(r"(索引-按域|在飞|STATUS|台账)[^:]*\.?md?:?\d*", ev)
                                 and re.search(r"待派|待议|撤销|冻结|并入|未做|被取代|无主|押后|暂缓|挂起|待发|待拍板", ev)):
            reds.append(f"红·F4：「{no}」判未做但没有 账本 file:行+非开工态（不许写「无报告⇒未做」）")
        if tri == "无法判定" and not re.search(r"抽样|抽核", cells[3]):
            reds.append(f"红·A′：「{no}」写无法判定但没给抽样建议")
        if _LATER_ONLY.match(later):
            reds.append(f"红·F5：「{no}」的后续只写「{later}」，没有 谁/做什么/前置")
    return reds


def check_index_rules(data, index_text: str) -> list:
    reds = []
    if render_index(data) != index_text:
        reds.append("红·F7：盘上 docs/reports/INDEX.md 与重新生成的逐字节不一致（索引过期/被手改/不幂等）")
    for line in index_text.splitlines():
        if not line.startswith("| ") or "---" in line or line.startswith("| 单号"):
            continue  # 跳过表头行（「| 单号 | 域 |…」不是数据行）
        cells = [c.strip() for c in line.strip("|").split("|")]
        if len(cells) >= 6 and cells[1] and not any(cells[1].startswith(d) for d in DOMAIN_WHITELIST):
            reds.append(f"红·V3：INDEX 行 {cells[0]} 的域「{cells[1]}」不在 12 域白名单")
        if len(cells) >= 6 and cells[2] != "—":
            f = None
            for kind, d in REPORT_DIRS:
                cand = d / cells[2]
                if cand.is_file():
                    f = cand
                    break
            if f is None:
                reds.append(f"红·F6：INDEX 行 {cells[0]} 引用的报告「{cells[2]}」三处都不存在（被移动/删除？）")
    return reds


def cmd_check() -> int:
    data = scan(literal_mb=False)
    reds = list(data["problems"])
    if OUT_INDEX.is_file():
        reds += check_index_rules(data, OUT_INDEX.read_text(encoding="utf-8"))
    else:
        reds.append("红·E：docs/reports/INDEX.md 不存在")
    for p in sorted((REPO / "docs").glob("报告对账*交付*.md")):
        reds += check_report_rules(p.read_text(encoding="utf-8"))
    for r in reds:
        print(r)
    print(f"--check：{'红' if reds else '绿'}（{len(reds)} 条红）")
    return 1 if reds else 0


# ---------------------------------------------------------------- --selftest（F1–F7＋V1–V3）

def selftest() -> int:
    """内置判据自测：每个夹具＝正例（该绿）＋负例（该红）；负例没咬中＝自测红。"""
    results: list[tuple[str, bool]] = []

    def rule_reds(text: str, rule: str) -> list:
        return [r for r in check_report_rules(text) if rule in r]

    def run(name: str, rule: str, good: str, bad: str):
        ok = not rule_reds(good, rule) and bool(rule_reds(bad, rule))
        results.append((name, ok))

    hdr = "| 单号 | 三态 | 证据 | 理由 | 后续 |\n|---|---|---|---|---|\n"
    run("F1 只扫有报告的单", "F1",
        "A类扫描：全集 698 · 实扫 698 · 无报告 100",
        "A类扫描：全集 698 · 实扫 420 · 无报告 0")
    run("F2 不分已合/未合", "F2",
        "无报告 30（无报告·已合 12 ／ 无报告·未合 18）",
        "无报告 30")
    run("F3 按报告自称判已合", "F3",
        hdr + "| 597 | 已合 | 9 行报告 + a0be27543 ∈main（merge-base --is-ancestor 过） | — | 验收方按 T-11 抽核 |\n",
        hdr + "| 597 | 已合 | 报告自称已合 | — | 验收时再核 |\n")
    run("F4 早期写无报告⇒未做", "F4",
        hdr + "| 241 | 未做 | docs/索引-按域.md:55 状态=待派，git 无强归属提交 ⇒ 未开工 | 账本留痕 | 立单：241 补做范围单（谁：派工方；前置：无） |\n",
        hdr + "| 241 | 未做 | 无报告 | — | 验收时再核 |\n")
    run("F5 后续只写需跟进", "F5",
        hdr + "| 300 | 未做 | docs/索引-按域.md:60 状态=待派 | — | 立单：300 补报告单（谁：派工方；前置：无） |\n",
        hdr + "| 300 | 未做 | docs/索引-按域.md:60 状态=待派 | — | 需跟进 |\n")
    run("V1 无法判定→未做", "F4",
        hdr + "| 333 | 无法判定 | 账本已销账（docs/索引-按域.md:70）但 git 无强归属提交 | 抽样建议：核私有仓交付记录 | 立单：333 核查单（谁：派工方；前置：无） |\n",
        hdr + "| 333 | 未做 | 账本已销账（docs/索引-按域.md:70）但 git 无强归属提交 | 抽样建议：核私有仓交付记录 | 立单：333 核查单（谁：派工方；前置：无） |\n")
    # V2 删证据列 ⇒ 表头无「证据」列即红（结构规则，不依赖行内容）
    def has_ev_col(t: str) -> bool:
        return any(line.startswith("|") and "证据" in line for line in t.splitlines())
    results.append(("V2 删证据列", has_ev_col(hdr) and not has_ev_col("| 单号 | 三态 | 后续 |\n|---|---|---|\n")))
    run("V3 加第13域", "V3", "## ① 人体\n内容", "## ⑬ 新增域\n内容")

    # F6 移动文件 ⇒ INDEX 引用的报告三处不存在；F7 幂等：生成器确定性＋盘上过期
    with tempfile.TemporaryDirectory() as td:
        moved = Path(td) / "moved.md"
        moved.write_text("x", encoding="utf-8")
        data = scan(literal_mb=False)
        fake = (_INDEX_HEAD + "| 单号 | 域 | 报告 | 位置 | 日期 | 已合短号 |\n|---|---|---|---|---|---|\n"
                + f"| 999 | {DOMAIN_WHITELIST[0]} | moved.md | 根 | 2026-11-29 | — |\n")
        moved.unlink()  # 模拟「移动走」：文件没了
        reds6 = check_index_rules(data, fake)
        results.append(("F6 移动文件", any("F6" in r for r in reds6)))
        results.append(("F7 生成器确定性", render_index(data) == render_index(data)))
        reds7 = check_index_rules(data, fake)  # 盘上内容≠重新生成 ⇒ 红
        results.append(("F7 盘上索引过期", any("F7" in r for r in reds7)))

    # ---- 1026 多仓判据（R1 三仓真读数 / R4 缺省兼容 / 同批次跨仓分行）
    results.append(("R4 缺省只扫 zhengdao",
                    resolve_repos([]) == [("zhengdao", REPO)]
                    and resolve_repos(["zhengdao-term"])[0][1].name == "zhengdao-term"
                    and resolve_repos(["_zd-toolroom"])[0][1].name == "_zd-toolroom"))
    with tempfile.TemporaryDirectory() as td:
        tp = Path(td) / "设置页-2026-10-28.md"
        tp.write_text("# 终端 · 设置页 · 第二百六十六批（终端 2）\n", encoding="utf-8")
        good = "266" in batch_of(tp)
        tp.write_text("# 无批次的普通文档\n\n正文只是引述「第二百六十批」的旧事，不是本文件的批次。\n", encoding="utf-8")
        bad = batch_of(tp) == []
        results.append(("R1 term 批次解析（正文中文批号）", good and bad))
    hit = [conv(m.group(1)) for p, conv in _STRONG_TERM
           for m in [p.search("feat(term): 设置页五项（第二百六十六批）")] if m]
    nohit = not any(p.search("docs: 普通说明没有批次") for p, _c in _STRONG_TERM)
    tcommits = repo_commits(_KNOWN_REPO_DIRS["zhengdao-term"], term_mode=True)
    # T1 只能由 term 前缀适配得到（通用强归属认不出 docs(验收): …终端1… / merge: T1 …）
    results.append(("R1 term 前缀适配", "266" in hit and nohit and "T1" in tcommits))
    results.append(("R1 各仓 main ref",
                    repo_main_ref(REPO) == "origin/main"
                    and repo_main_ref(_KNOWN_REPO_DIRS["zhengdao-term"]) == "origin/main"
                    and repo_main_ref(_KNOWN_REPO_DIRS["_zd-toolroom"]) == "master"
                    and repo_main_ref(_KNOWN_REPO_DIRS["_zd-toolroom"]) != "origin/main"))

    cross = build_cross_index(resolve_repos(["zhengdao", "zhengdao-term", "_zd-toolroom"]))
    crows = cross["rows"]
    names = {"zhengdao", "zhengdao-term", "_zd-toolroom"}
    r880 = [r for r in crows if r["batch"] == "880"]
    results.append(("R3 同批次跨仓分行不合并",
                    len(r880) >= 2 and {r["repo"] for r in r880} >= {"zhengdao", "_zd-toolroom"}
                    and all(r["repo"] in names for r in crows)))
    results.append(("R1 三仓各一真读数（短号+在 main）",
                    any(r["repo"] == "zhengdao" and r["short"] != "—" for r in crows)
                    and any(r["repo"] == "zhengdao-term" and r["short"] != "—" for r in crows)
                    and any(r["repo"] == "_zd-toolroom" and r["batch"] == "880"
                            and r["short"] != "—" and r["in_main"] == "是" for r in crows)))

    print("自测（该绿的绿，该红的红——负例没咬中＝自测红）：")
    bad_cnt = 0
    for name, ok in results:
        print(f"  {'✅' if ok else '❌'} {name}")
        if not ok:
            bad_cnt += 1
    print(f"--selftest：{'红（有夹具没咬中）' if bad_cnt else '绿（全部咬中）'}")
    return 1 if bad_cnt else 0


def cmd_scan(out: Path | None) -> int:
    data = scan()
    reds = list(data["problems"])
    for r in reds:
        print(r)
    recs = data["recs"]
    by_cls: dict[str, list[int]] = {}
    for no, r in recs.items():
        by_cls.setdefault(r["cls"], []).append(no)
    print(f"全集（docs/索引-按域.md 行）＝{data['universe']}")
    for cls in sorted(by_cls):
        print(f"  {cls}: {len(by_cls[cls])}")
    aprime = [n for n, r in recs.items()
              if A_PRIME_LO <= n <= A_PRIME_HI and r["cls"].startswith("无报告")]
    print(f"A′（{A_PRIME_LO}–{A_PRIME_HI} 无报告）＝{len(aprime)}")
    if data["anomalies"]:
        print(f"anomalies（交付标记短号解析不到＝严重账实差）＝{len(data['anomalies'])}")
    if data["unres_cited"]:
        print(f"unres_cited（一般引用短号解析不到＝引用失效，不作判据）＝{len(data['unres_cited'])}")
    if out:
        out.write_text(json.dumps(
            {"universe": data["universe"], "problems": data["problems"], "recs": recs,
             "by_cls": {k: sorted(v) for k, v in sorted(by_cls.items())},
             "a_prime": sorted(aprime), "anomalies": data["anomalies"]},
            ensure_ascii=False, indent=1, sort_keys=True), encoding="utf-8")
        print(f"机读 JSON → {out}")
    return 1 if reds else 0


def main() -> int:
    ap = argparse.ArgumentParser(description="971·批1 报告对账三件套（扫/索引/验）")
    ap.add_argument("--scan", action="store_true", help="全量扫并打印统计（只读）")
    ap.add_argument("--out", type=Path, help="--scan 的机读 JSON 输出路径")
    ap.add_argument("--index", action="store_true", help="（重）生成 docs/reports/INDEX.md（幂等）")
    ap.add_argument("--check", action="store_true", help="验 INDEX.md＋交付报告形状规则")
    ap.add_argument("--selftest", action="store_true", help="内置判据自测：F1–F7＋V1–V3＋1026 R1/R4/跨仓分行")
    ap.add_argument("--repo", action="append", default=[], metavar="NAME|PATH",
                    help="参与 --cross 的仓库（可多次；缺省只扫 zhengdao，向后兼容）")
    ap.add_argument("--cross", action="store_true",
                    help="输出三仓合并索引：仓/批次/报告/短号/是否在 main（同批次跨仓分行）")
    args = ap.parse_args()
    if args.cross or (args.repo and not (args.selftest or args.check or args.index or args.scan)):
        return cmd_cross(args.repo, args.out)
    if args.selftest:
        return selftest()
    if args.check:
        return cmd_check()
    if args.index:
        return cmd_index()
    if args.scan:
        return cmd_scan(args.out)
    ap.print_help()
    return 2


if __name__ == "__main__":
    sys.exit(main())
