#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""check-inflight.py —— 读 docs/在飞.md，做跨会话占用（文件租约）相交机检。

为什么要有它
    同仓库多会话并行，最近三次真实相撞：RunEngine 改动被换回、两份都叫「第四十九批」、
    55/56 抢 BrowserScreen。根因不是 git，是没有「谁在改哪些文件」的租约。
    本脚本做两件事：①租约表占用相交（默认/--paths，只读）②账本行首状态 vs git（--check 只读、
    --write 显式 --yes 才改状态词；1311 追加，1312 从工具房合回项目内）。

用法（纯标准库；不联网、不写文件；`zd.py preflight` 第 5 段会自动调用它）
    python tools/check-inflight.py                  # 表内活动行两两核对
    python tools/check-inflight.py --paths a,b      # 给定路径是否与表中活动行相交（手工开工用）
    python tools/check-inflight.py --table X.md     # 换一张表（默认 docs/在飞.md；测试用）
    python tools/check-inflight.py --selftest       # 跑内置判据自测（385 批），不读在飞表

1311 追加：账本状态 vs git 对账（`--check` 只读，永不写盘；判据只咬 git，不看文件名/目录/报告名）
    python tools/check-inflight.py --check          # 每行行首单号去 origin/main 查有无该号提交
    python tools/check-inflight.py --check --all    # 同上，不一致明细不截断
    python tools/check-inflight.py --check --repo D:\\path\\zhengdao --table X.md
    python tools/check-inflight.py --write --dry-run         # 只打印 before/after + 逐字断言，不落盘
    python tools/check-inflight.py --write --dry-run --only 505,510
    python tools/check-inflight.py --write --yes             # 真写（留 在飞.md.bak，写后复核）
    只改「状态位」上的状态词（行首/加粗/破折号后）+ 行尾追加对账标记；行文中段的历史叙述
    （「三件已交」）与复合标记（「待派·必做」）一律拦下不改。销账判断不在本脚本（权在验收会话）。

1313：「已裁定保留」白名单（tools/inflight-allowlist.json，理由必填）
    python tools/check-inflight.py --check --allowlist tools/inflight-allowlist.json
    白名单内且理由非空 ⇒ 单列「已裁定保留」一节、不计入待改、--write 永不改；
    理由为空 = 无效，仍按待改算（白名单不是免罪符）。

三态（1328；每份输出末尾固定一行 `[在飞] 状态=X｜…`，机器可 grep、人一眼可分）
    OK           账本可用、读完了、没有漂移（无相交／--check 无不一致）
    MISMATCH     账本可用、读完了、有漂移（有相交／有「git 已合但账上仍写在办」的行）
    UNAVAILABLE  账本不可用（私有侧读不到、只读到公开仓占位表、仓库或 origin/main 查不到）
                 —— **这一条不是「没有冲突」**：一行租约都没读到，说什么都不能算绿。

退出码
    0 = OK（无相交／--check 账与 git 无不一致/--write 正常完成）
    1 = MISMATCH（有相交／有「git 已合但账上仍写在办」的行／表被销行脚本打断）
    2 = UNAVAILABLE（账本不可用、仓库或 origin/main 查不到、--write 自检未过而未写盘）
    3 = 用法错误（--dry-run 与 --yes 同给、--write 没先 dry-run 也没 --yes）

相交判断（按 / 分段做**目录前缀**判断，不是字符串 startsWith：ui/a 不会误判 ui/ab）
    比较前先归一（2026-11-02 · 385 批）：去包裹符与 *强调*、截掉（注解尾巴、反斜杠→/、
    折叠 //、丢 ./ 与 . 段、去前导仓库名（zhengdao/、zhengdao-term/）、去尾随 /。
    修掉盲区：一行写 zhengdao/tools/a.py、另一行写 tools/a.py，此前判「不相交」＝假绿
    （352 那行的 zhengdao/tools/ 就是这么看不见的）。比较用归一键，**报告仍显原文**。
    完全相同 ／ 一方是另一方的目录前缀 ／ 文件落在目录下 ⇒ 相交；相邻（ui/a vs ui/ab）不相交。

表规约（docs/在飞.md）
    表头：| 批次 | 承接会话 | 占用文件或目录 | 基线 commit | 开工时间 | 状态 |（至少 6 列）
    状态不含「已收」且不含「已销账」＝活动行；含「已收」或「已销账」＝已销账，不参与核对。
    占用一格可写多个路径（空格/逗号/顿号/分号分隔，可用反引号包路径），支持目录前缀。
"""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
from pathlib import Path

try:  # 与 tools/zd.py 同款：Windows 控制台 cp936 下中文容易炸，统一按 utf-8 写
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")  # type: ignore[attr-defined]
except Exception:
    pass

_REPO = Path(__file__).resolve().parent.parent
# 2026-10-28：租约表已移到私有侧（在途批次名与文件级租约不公开）。
# 优先读私有侧；不存在（CI / 他人克隆）再回落到公开仓占位。
_PRIVATE = _REPO.parent / "_zd-private" / "docs" / "在飞.md"
DEFAULT_TABLE = _PRIVATE if _PRIVATE.is_file() else _REPO / "docs" / "在飞.md"


def _in_ci() -> bool:
    """CI 里私有侧本来就取不到（另一个不公开的仓）⇒ 占位表回落是**预期行为**，不判错。"""
    return bool(os.environ.get("CI") or os.environ.get("GITHUB_ACTIONS"))


_PLACEHOLDER_MARK = "在飞表（占位）"  # 公开仓那 15 行占位表的抬头（按内容判，不按文件名）


def is_placeholder_text(head: str) -> bool:
    """纯判据：这 400 字是不是公开仓占位表的抬头（selftest 免落盘复用）。"""
    return _PLACEHOLDER_MARK in head


def _is_placeholder(path: Path) -> bool:
    """这张表是不是公开仓那 15 行占位 —— 按内容判，不按文件名。"""
    try:
        head = path.read_text(encoding="utf-8", errors="replace")[:400]
    except OSError:
        return True
    return is_placeholder_text(head)

_CELL_SPLIT = re.compile(r"[`'\",，、;；\s]+")  # 占用一格内的多个路径分隔符
_SEP_CELL = re.compile(r":?-{2,}:?")           # 表格分隔行 |---|---|
_REPO_NAMES = {"zhengdao", "zhengdao-term"}    # 前导仓库名（385 批）：zhengdao/tools/x ≡ tools/x


# ─────────────── 1328：三态（OK ／ MISMATCH ／ UNAVAILABLE） ───────────────
# 病根（1316 实测）：树建在 `AndroidStudioProjects` 之外时 `_REPO.parent` 不再是工作区根，
# 私有账本解析不到 ⇒ 回落到公开仓占位表 ⇒ 对着一张 0 行租约的表说「无不一致」，报出一个很干净的假绿。
# 硬口径：①「读不到账本」和「账本没有冲突」必须两种颜色 ②只改状态表达与定性，不改对账算法
# ③公开占位表可以留着给人看，但**不许参与「绿」的判定**。
STATE_OK = "OK"
STATE_MISMATCH = "MISMATCH"
STATE_UNAVAILABLE = "UNAVAILABLE"
_STATE_GLOSS = {
    STATE_OK: "账本可用、读完了、没有漂移",
    STATE_MISMATCH: "账本可用、读完了、有漂移（明细见上）",
    STATE_UNAVAILABLE: "账本不可用 —— 这一条**不是**「没有冲突」",
}


def emit_state(state: str, note: str = "") -> None:
    """每份输出末尾固定一行，三态机器可 grep；UNAVAILABLE 一律写明为什么读不到。"""
    line = f"[在飞] 状态={state}｜{_STATE_GLOSS[state]}"
    if note:
        line += f"｜{note}"
    print(line)


def emit_unavailable(table: Path, why: str) -> None:
    """账本不可用：说清读到的是哪张表、真表该在哪、为什么这一趟不算绿。"""
    print(f"[在飞] ✗ 账本不可用（UNAVAILABLE）：{table}")
    print(f"       原因：{why}")
    print(f"       本树该读的真表：{_PRIVATE}")
    print("       绕过：确知自己在干什么时，显式 `--table <真表>`。")
    print("       **不要**把「没读到冲突」当成「没有冲突」——账本没到手，租约/对账结论一律不成立。")
    emit_state(STATE_UNAVAILABLE, "本次没有核对，租约/对账结论一律不成立")


def norm(path: str) -> list[str]:
    """路径归一＝比较键（报告仍显原文）：去包裹符与 *强调*、截掉（注解尾巴、反斜杠→/、
    折叠 //、丢 ./ 与 . 段、去前导仓库名段、空段不留（＝去尾随 /）。
    385 批注记：中文括号紧贴路径（tools/x.py（只许加…））曾整段成一个不可分前缀、
    目录整片拦不住（在飞表 2026-10-22 注记），故把（…）当注解尾巴截掉；
    注解碎片归一成空 ⇒ 不参与比较（也不会被当成整仓租约）。"""
    p = path.strip().strip("`'\"*").replace("\\", "/")
    p = p.split("（", 1)[0]
    p = re.sub(r"/{2,}", "/", p)
    segs = [seg for seg in p.split("/") if seg and seg != "."]
    while segs and segs[0] in _REPO_NAMES:
        segs.pop(0)
    return segs


def intersects(a: list[str], b: list[str]) -> bool:
    """按段前缀：相等 / 一方是另一方的前缀（目录含文件或目录套目录）⇒ 相交。"""
    if not a or not b:
        return False
    shorter, longer = (a, b) if len(a) <= len(b) else (b, a)
    return longer[: len(shorter)] == shorter


def parse_lines(lines: list[str]) -> list[dict]:
    """解析在飞表 markdown 行 → [{batch, session, paths, status}]（selftest 免落盘复用）。"""
    rows: list[dict] = []
    for raw in lines:
        line = raw.strip()
        if not line.startswith("|"):
            continue
        cells = [c.strip() for c in line.strip("|").split("|")]
        if len(cells) < 6:
            continue
        nonempty = [c for c in cells if c]
        if nonempty and all(_SEP_CELL.fullmatch(c) for c in nonempty):
            continue  # |---|---| 分隔行
        if cells[0] == "批次":
            continue  # 表头行
        rows.append(
            {
                "batch": cells[0] or "(未写批次)",
                "session": cells[1] or "(未写会话)",
                "paths": [t for t in _CELL_SPLIT.split(cells[2]) if t],
                "status": cells[5],
            }
        )
    return rows


def parse_table(md: Path) -> list[dict]:
    if not md.is_file():
        return []
    return parse_lines(md.read_text(encoding="utf-8-sig", errors="replace").splitlines())


def stray_bullets(lines: list[str]) -> list[int]:
    """夹在表格两行之间的 `- ` 列表行（1 起行号）——销行脚本按「第一处含批次的行」替换时，
    会把表格行误替成列表行塞进表里；表因此少一行、列表多一行，事后无从对账。"""
    out: list[int] = []
    for i, raw in enumerate(lines):
        if not raw.startswith("- "):
            continue
        if 0 < i < len(lines) - 1 and lines[i - 1].startswith("|") and lines[i + 1].startswith("|"):
            out.append(i + 1)
    return out


def active_rows(rows: list[dict]) -> list[dict]:
    return [r for r in rows if "已收" not in r["status"] and "已销账" not in r["status"]]


def _common(a: list[str], b: list[str]) -> str:
    """相交路径：两者中较短的一方；若它是另一方的真前缀（目录），补一个尾斜杠示意。"""
    shorter, longer = (a, b) if len(a) <= len(b) else (b, a)
    s = "/".join(shorter)
    return s + "/" if len(shorter) < len(longer) else s


def find_conflicts(act: list[dict]) -> list[tuple]:
    """活动行两两求相交（比较用归一键；冲突元组保留两行原文 ⇒ 报告显原文）。"""
    conflicts: list[tuple] = []
    for i in range(len(act)):
        for j in range(i + 1, len(act)):
            ra, rb = act[i], act[j]
            for pa in ra["paths"]:
                ca = norm(pa)
                for pb in rb["paths"]:
                    cb = norm(pb)
                    if intersects(ca, cb):
                        conflicts.append((ra["batch"], ra["session"], pa, rb["batch"], rb["session"], pb, _common(ca, cb)))
    return conflicts


def check_table(rows: list[dict], table: Path) -> int:
    act = active_rows(rows)
    if not act:
        print(f"✓ 在飞表 {table} 无活动行（空表或已全部销账），无需核对")
        emit_state(STATE_OK, f"活动行 0｜表 {table.name}")
        return 0
    conflicts = find_conflicts(act)
    if not conflicts:
        print(f"✓ 在飞表 {len(act)} 行活动记录，两两占用无相交")
        emit_state(STATE_OK, f"活动行 {len(act)}｜两两占用无相交")
        return 0
    print(f"✗ 在飞表存在占用相交，共 {len(conflicts)} 处；相交范围不许同时开工：")
    for c in conflicts:
        print(f"  - [{c[0]}｜{c[1]}] {c[2]}  ×  [{c[3]}｜{c[4]}] {c[5]}  → 相交于 {c[6]}")
    emit_state(STATE_MISMATCH, f"活动行 {len(act)}｜占用相交 {len(conflicts)} 处")
    return 1


def check_paths(rows: list[dict], given: list[str], table: Path) -> int:
    act = active_rows(rows)
    conflicts: list[tuple] = []
    for g in given:
        cg = norm(g)
        for r in act:
            for p in r["paths"]:
                cp = norm(p)
                if intersects(cg, cp):
                    conflicts.append((r["batch"], r["session"], p, "（本次要动的）", "手工给定", g, _common(cp, cg)))
    if not act:
        print(f"✓ 在飞表 {table} 无活动行（空表或已全部销账），无需核对")
        emit_state(STATE_OK, f"给定 {len(given)} 个路径｜活动行 0")
        return 0
    if not conflicts:
        print(f"✓ 给定 {len(given)} 个路径与在飞表 {len(act)} 行活动记录无相交")
        emit_state(STATE_OK, f"给定 {len(given)} 个路径｜活动行 {len(act)}｜无相交")
        return 0
    print(f"✗ 给定路径与在飞表存在占用相交，共 {len(conflicts)} 处；相交范围不许同时开工：")
    for c in conflicts:
        print(f"  - [{c[0]}｜{c[1]}] {c[2]}  ×  [{c[3]}｜{c[4]}] {c[5]}  → 相交于 {c[6]}")
    emit_state(STATE_MISMATCH, f"给定 {len(given)} 个路径｜占用相交 {len(conflicts)} 处")
    return 1


# ─────────────── 1311：账本状态 vs git 对账（--check，只读） ───────────────
# 由来：代码合进 main 后行首状态常忘了改，于是每隔一阵就要派人「清算」一次（1254/1278/1309/1310）。
# 治本：把「已合/未合」这一列交给 git，人只负责写状态词。
# 硬口径：① --check 永不写盘 ② 判据只咬 git，不咬文件名/目录名 ③ 不判断「该不该销账」。
_GIT_REPO = _REPO  # 1312 合一：本脚本就在 zhengdao/tools/，仓库根即 _REPO（工具房版是 _REPO.parent/"zhengdao"）

# 账本里实际出现过的状态词。「终态」= 已经记到收口，不再建议改「已合」。
_LEDGER_CLOSED = ("已合", "已销账", "已收", "已验收")
_LEDGER_OPEN = ("待派", "在飞", "已交", "待验", "已立单", "待转交", "已执行锚", "冻结", "在干", "待合")
# 长的排前面，避免「已收」抢在「已销账」之前
_LEDGER_STATES = tuple(sorted(_LEDGER_CLOSED + _LEDGER_OPEN, key=len, reverse=True))
_TOK = "|".join(re.escape(t) for t in _LEDGER_STATES)
# 位置门（行首/加粗/破折号后）只排除「在飞表」「冻结期」这类修饰语，不要求后面跟标点
_NOT_COMPOUND = r"(?!表|期|队列|报告|单)"
# 行文中段（弱匹配）必须紧跟标点/空白，避免「待验队列」「已收尾」误判
_TERM = r"(?=[（(·：:，,。、；;\s*｜|]|$)"
_P_HEAD = re.compile(r"^[\s｜|·\-—*]*\**\s*(" + _TOK + ")" + _NOT_COMPOUND)
_P_BOLD = re.compile(r"\*\*\s*(" + _TOK + ")" + _NOT_COMPOUND)
_P_TAIL = re.compile(r"——\s*\**\s*(" + _TOK + ")" + _NOT_COMPOUND)
_P_WEAK = re.compile(r"(" + _TOK + ")" + _TERM)

_ENTRY_RE = re.compile(r"^\s*[-*]\s+(.+)$")
# 单号：普通号 1287 / 紧贴后缀 962cd / 横线后缀 346-B、436-A / 组合 527+530
_SEG = r"\d{2,4}(?:[a-zA-Z]{1,3}|[-–_][a-zA-Z]{1,3})?"
_HEAD_NUM_RE = re.compile(r"^(" + _SEG + r"(?:[\s]*[+＋][\s]*" + _SEG + r")*)")
# 拆成 (基号, 后缀)；后缀前的 -/–/_ 只是书写分隔，不算后缀内容
_PART_RE = re.compile(r"(\d{2,4})[-–_]?([a-zA-Z]{0,3})")


def ledger_status(rest: str):
    """从单号之后的正文里取状态词 → (词, 位置种类, 偏移)。取不到 → (None, None, None)。

    偏移取 **状态词本身** 的起点（group 1），不是正则整体起点——行首/破折号档的正则
    前面还吃掉 `**`、`｜`、空格，用整体起点会把改写落到那些符号上。
    """
    for pat, kind in ((_P_HEAD, "head"), (_P_BOLD, "bold"), (_P_TAIL, "dash"), (_P_WEAK, "weak")):
        m = pat.search(rest)
        if m:
            return m.group(1), kind, m.start(1)
    return None, None, None


def parse_ledger(md: Path):
    """逐行解析账本 → (条目列表, 跳过数, 文件总行数)。

    条目 = 以 - / * 开头且行首能解析出单号的行；单号覆盖 `962cd` / `527+530` / `527＋530` / 普通号。
    解析不出单号的列表行计入「跳过数」；标题、正文、空行不算条目也不计跳过（另有 total 兜底）。
    """
    lines = md.read_text(encoding="utf-8-sig", errors="replace").splitlines()
    entries: list[dict] = []
    skipped = 0
    for lineno, raw in enumerate(lines, 1):
        m = _ENTRY_RE.match(raw)
        if not m:
            continue
        body = m.group(1)
        nm = _HEAD_NUM_RE.match(body)
        if not nm:
            skipped += 1
            continue
        rest = body[nm.end():]
        status, how, pos = ledger_status(rest)
        entries.append(
            {
                "line": lineno,
                "num": nm.group(1),
                "parts": _PART_RE.findall(nm.group(1)),
                "status": status,
                "how": how,
                "pos": pos,
                "abs": (m.start(1) + nm.end() + pos) if pos is not None else None,
                "raw": raw,
                "head": rest.strip()[:60],
            }
        )
    return entries, skipped, len(lines)


def load_commits(repo: Path) -> list[tuple[str, str]]:
    """一次性取 origin/main 全部提交标题（短号 + 标题）。比逐号起 1300 次 git 快两个数量级。"""
    out = subprocess.run(
        ["git", "-C", str(repo), "log", "--format=%h%x09%s", "origin/main"],
        capture_output=True, text=True, encoding="utf-8", errors="replace",
    )
    if out.returncode != 0:
        raise SystemExit(f"✗ git log 失败（{repo}）：{(out.stderr or '').strip()}")
    commits: list[tuple[str, str]] = []
    for ln in out.stdout.splitlines():
        if "\t" in ln:
            h, s = ln.split("\t", 1)
            commits.append((h, s))
    return commits


def match_commit(commits: list[tuple[str, str]], base: str, suf: str):
    """在提交标题里找该号的「批次标记」→ (短号, 标题) 或 (None, None)。

    只认两种位置，避免「docs(976)：… 960/963/949 …」这种清单式标题把一堆号全判成已合：
      · 标题行首       `1287 叫停记录原子化：…`
      · 括号内         `fix(1302): …` / `test(962-CD): …` / `feat(436-A)`
    带字母后缀的号（962cd / 436-A）先按「基号+后缀」找，找不到再退回基号。

    同号多笔时的取法（只影响「给哪一笔当证据」，不影响已合/未合）：
      docs/chore/test 类垫底、「报告」类垫底、feat < fix < refactor < 其它。
      ⇒ 505 取 `feat(505)` 而不是同日的 `refactor(505)`；542 取板面那笔而不是「542 报告：…」。
    """
    tail = (r"\s*[-–_]?\s*" + re.escape(suf)) if suf else ""
    pats = [
        re.compile(r"^\s*" + base + tail + r"(?![0-9a-zA-Z])", re.I),
        re.compile(r"[(（]\s*" + base + tail + r"(?![0-9a-zA-Z])\s*[)）,，/／、]", re.I),
    ]
    rank = {"feat": 0, "fix": 1, "refactor": 2}
    best, best_key = (None, None), None
    for i, (h, s) in enumerate(commits):
        if not any(p.search(s) for p in pats):
            continue
        head = re.match(r"^([a-zA-Z]+)", s)
        word = head.group(1).lower() if head else ""
        key = (
            1 if word in ("docs", "chore", "test", "style") else 0,
            1 if "报告" in s else 0,
            rank.get(word, 3),
            i,
        )
        if best_key is None or key < best_key:
            best, best_key = (h, s), key
    return best


def _sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def _porcelain(repo: Path) -> str:
    out = subprocess.run(["git", "-C", str(repo), "status", "--porcelain"],
                         capture_output=True, text=True, encoding="utf-8", errors="replace")
    return out.stdout.strip()


def _width(text: str) -> int:
    """显示宽度：中日韩字符按 2 格算，其余 1 格。"""
    return sum(2 if ord(ch) > 0x2E80 else 1 for ch in text)


def _pad(text: str, width: int) -> str:
    return text + " " * max(0, width - _width(text))


def _w(header: str, values: list[str]) -> int:
    return max([_width(header)] + [_width(v) for v in values])


# ─────────────── 1313：「已裁定保留」白名单（理由必填，空理由=无效） ───────────────
# 只治「狼来了」：346-B / 1096 / 844 是 1311 明确裁定不改的三行，天天冒「建议改已合」会让人
# 对这条提醒脱敏。硬口径：① 理由必填且可复核 ② 只落这三条、不新增 ③ --write 双保险也不碰。
_DEFAULT_ALLOWLIST = Path(__file__).resolve().parent / "inflight-allowlist.json"


def load_allowlist(path: Path) -> dict[str, str]:
    """读白名单 → {单号小写: 理由}；理由为空的条目照样返回，由调用方按「无效」处理。

    文件不存在 ⇒ 空表（可选件；缺了只是回到「全按待改」，不报错）。
    JSON 坏/不是对象 ⇒ SystemExit：不静默当空表，否则会突然多出一堆待改，难查。
    """
    if not path.is_file():
        return {}
    try:
        raw = json.loads(path.read_text(encoding="utf-8-sig"))
    except Exception as exc:
        raise SystemExit(f"✗ 白名单读不了（{path}）：{exc}")
    if not isinstance(raw, dict):
        raise SystemExit(f"✗ 白名单必须是「单号: 理由」的 JSON 对象：{path}")
    return {str(k).strip().lower(): str(v).strip() for k, v in raw.items()}


def allow_reason(e: dict, allow: dict[str, str]) -> str | None:
    """命中白名单且理由非空 → 理由；否则 None（空理由＝无效，仍按待改算）。

    单号按三种写法都认：行首原样（346-B）、基号+后缀、纯基号。
    """
    labels = [e["num"].lower()] + [b + s for b, s in e["parts"]] + [b for b, _ in e["parts"]]
    for lb in labels:
        if lb in allow and allow[lb]:
            return allow[lb]
    return None


def check_ledger(table: Path, repo: Path, show_all: bool = False, with_line: bool = False,
                 allowlist_path: Path | None = None) -> int:
    """--check 主流程：只读对账。返回退出码（0 无待改 / 1 有待改 / 2 环境错）。

    1313：「已裁定保留」白名单（理由非空）的行单列一节、**不计入待改**；理由为空＝无效，仍报待改。
    """
    if not table.is_file():
        print(f"✗ 账本不存在：{table}")
        emit_unavailable(table, "文件不在（私有侧没同步过来，或 --table 指错了）")
        return 2
    if not (repo / ".git").exists():
        print(f"✗ 仓库不存在或不是 git 仓：{repo}")
        emit_state(STATE_UNAVAILABLE, f"仓库不可用：{repo}｜这次没有对账")
        return 2

    head = subprocess.run(["git", "-C", str(repo), "rev-parse", "origin/main"],
                          capture_output=True, text=True, encoding="utf-8", errors="replace")
    if head.returncode != 0:
        print(f"✗ 查不到 origin/main（{repo}）：{(head.stderr or '').strip()}")
        emit_state(STATE_UNAVAILABLE, "查不到 origin/main ⇒ 判不了「已合/未合」，这次没有对账")
        return 2

    md_before = _sha256(table)
    porcelain_before = _porcelain(repo)

    entries, skipped, total_lines = parse_ledger(table)
    commits = load_commits(repo)

    cache: dict[tuple[str, str], tuple] = {}
    for e in entries:
        hits = []
        for base, suf in e["parts"]:
            key = (base, suf.lower())
            if key not in cache:
                cache[key] = match_commit(commits, base, suf)
            sha, subj = cache[key]
            hits.append({"part": base + suf, "sha": sha, "subject": subj})
        e["hits"] = hits
        e["merged"] = bool(hits) and all(h["sha"] for h in hits)

    merged = [e for e in entries if e["merged"]]
    unmerged = [e for e in entries if not e["merged"]]
    to_fix_all = [e for e in merged if e["status"] in _LEDGER_OPEN]
    no_state = [e for e in merged if e["status"] is None]
    reverse = [e for e in unmerged if e["status"] in _LEDGER_CLOSED]

    allow_path = allowlist_path or _DEFAULT_ALLOWLIST
    allow = load_allowlist(allow_path)
    kept = [e for e in to_fix_all if allow_reason(e, allow)]
    to_fix = [e for e in to_fix_all if not allow_reason(e, allow)]

    print("=" * 78)
    print("1311 账本对账（只读）—— 行首状态 vs origin/main")
    print(f"账本：{table}")
    print(f"仓库：{repo}｜origin/main @ {head.stdout.strip()[:9]}｜提交 {len(commits)} 条")
    print(f"白名单：{allow_path if allow else '（无）'}"
          f"{'' if not allow else f'｜{len(allow)} 条（理由非空 {sum(1 for v in allow.values() if v)} 条）'}")
    print("=" * 78)
    for k, v in sorted(allow.items()):
        if not v:
            print(f"！白名单条目「{k.upper()}」理由为空 ⇒ 无效，仍按待改计（白名单不是免罪符）")

    def git_label(e) -> str:
        if len(e["hits"]) == 1:
            return f"有 {e['hits'][0]['sha']}" if e["hits"][0]["sha"] else "无"
        parts = [h["sha"] or "—" for h in e["hits"]]
        return ("有 " if all(h["sha"] for h in e["hits"]) else "部分 ") + "/".join(parts)

    def rows_of(bucket, suggestion):
        out = []
        for e in bucket:
            shown = e["status"] or "（无状态词）"
            if e["how"] == "weak":
                shown += "~"
            out.append((str(e["line"]), e["num"], shown, git_label(e), suggestion))
        return out

    sections = [
        ("git 已合、账上仍写在办 → 建议改「已合」", to_fix, "改已合"),
        ("git 已合、账上无状态词 → 不能自动改（没有可替换的状态词）", no_state, "保留·需人工"),
        ("账上写终态、git 标题里没见到该号 → 只列事实，不下结论", reverse, "保留"),
    ]

    # 1313：白名单命中的行单列一节（--all 时全列），理由一并打出来供复核
    if kept:
        print()
        print(f"— 已裁定保留（白名单，理由非空 → 不计入待改）（{len(kept)} 行）—")
        limit = len(kept) if show_all else min(len(kept), 12)
        krows = [(str(e["line"]), e["num"], e["status"] or "（无状态词）", git_label(e),
                  allow_reason(e, allow) or "") for e in kept[:limit]]
        kcols = [("行", [r[0] for r in krows]), ("号", [r[1] for r in krows]),
                 ("现状态", [r[2] for r in krows]), ("git 有合并？", [r[3] for r in krows]),
                 ("理由", [r[4] for r in krows])]
        show = kcols if with_line else kcols[1:]
        widths = [_w(c, vals) for c, vals in show]
        print("  " + "  ".join(_pad(c, w) for (c, _), w in zip(show, widths)) + "  建议")
        for r in krows:
            cells = r if with_line else r[1:]
            print("  " + "  ".join(_pad(v, w) for v, w in zip(cells, widths)) + "  保留（裁定）")
        if limit < len(kept):
            print(f"  …其余 {len(kept) - limit} 行，加 --all 看全表")

    for title, bucket, suggestion in sections:
        print()
        print(f"— {title}（{len(bucket)} 行）—")
        if not bucket:
            print("  （无）")
            continue
        limit = len(bucket) if show_all else (len(bucket) if len(bucket) <= 12 else 12)
        rows = rows_of(bucket[:limit], suggestion)
        cols = [("行", [r[0] for r in rows]), ("号", [r[1] for r in rows]),
                ("现状态", [r[2] for r in rows]), ("git 有合并？", [r[3] for r in rows])]
        if with_line:
            widths = [_w(c, vals) for c, vals in cols]
            header = "  ".join(_pad(c, w) for (c, _), w in zip(cols, widths))
            print("  " + header + "  建议")
            for r in rows:
                print("  " + "  ".join(_pad(v, w) for v, w in zip(r[:4], widths)) + "  " + r[4])
        else:
            cols = cols[1:]
            widths = [_w(c, vals) for c, vals in cols]
            print("  " + "  ".join(_pad(c, w) for (c, _), w in zip(cols, widths)) + "  建议")
            for r in rows:
                print("  " + "  ".join(_pad(v, w) for v, w in zip(r[1:4], widths)) + "  " + r[4])
        if limit < len(bucket):
            print(f"  …其余 {len(bucket) - limit} 行，加 --all 看全表；行号可加 --with-line")

    # 四个数（口径写在括号里）
    print()
    print("=" * 78)
    print(f"总行数 {total_lines} ｜ 能解析单号 {len(entries)} ｜ git 已合 {len(merged)} ｜ git 未合 {len(unmerged)}")
    print(f"（跳过 {skipped} 行：列表行但行首解析不出单号；非列表行 {total_lines - len(entries) - skipped} 行不计入）")

    # 解析样例自证（R4）：后缀号 / 组合号 / 普通号各一
    samples = []
    for want in ("962cd", "527+530", "742"):
        hit = next((e for e in entries if e["num"].replace("＋", "+") == want), None)
        if hit is None:
            hit = next((e for e in entries if e["num"].replace("＋", "+").startswith(want.split("+")[0])), None)
        if hit:
            parts = "+".join(p + s for p, s in hit["parts"])
            gits = "/".join((h["sha"] or "未合") for h in hit["hits"])
            samples.append(f"{hit['num']} → {parts}（git {gits}）")
    if samples:
        print("样例解析：" + " ｜ ".join(samples))

    if not show_all:
        print("图例：状态词后的 ~ 表示它出现在行文中段（不是行首/加粗位），仅供参考。")

    # 只读自证（R2）：账本字节没动、仓库工作区没动
    md_after = _sha256(table)
    porcelain_after = _porcelain(repo)
    same_md = md_before == md_after
    same_repo = porcelain_before == porcelain_after
    print()
    print(f"只读自证：账本 sha256 {'未变' if same_md else '变了！'}（{md_after[:12]}）"
          f"｜git status --porcelain {'前后一致' if same_repo else '变了！'}"
          f"（{'空' if not porcelain_after else porcelain_after.splitlines()[0]}）")
    if not (same_md and same_repo):
        print("✗ 只读自证失败：--check 期间有文件被改动，工具不可进 CI")
        return 2

    if to_fix:
        print(f"→ 待改「已合」{len(to_fix)} 行（第二段 --write 才动；本段只报）")
        if kept:
            print(f"  另：已裁定保留 {len(kept)} 行（白名单理由非空，不计入待改）")
        emit_state(STATE_MISMATCH, f"待改「已合」{len(to_fix)} 行｜已裁定保留 {len(kept)} 行")
        return 1
    print("✓ 账与 git 无不一致（在办行都已能在 git 里对上）")
    print(f"→ 待改「已合」0 行｜已裁定保留 {len(kept)} 行（白名单理由非空，不计入）")
    emit_state(STATE_OK, f"待改「已合」0 行｜已裁定保留 {len(kept)} 行｜提交 {len(commits)} 条")
    return 0


# ─────────────── 第二段：--write（改状态词＋留 .bak，默认必须先 dry-run） ───────────────
_AUTO_TAIL = "（自动对账 2026-12-11 {sha}）"
# 改了状态词后，行内仍与「已合」矛盾的字样——只提示，不动（硬口径③：只改状态词）
_RESIDUE_MARKS = ("ahead=", "脏=", "未提交", "先不并", "待验收", "待她点头", "待真机")


def build_write_plan(entries: list[dict], only: set[str] | None = None,
                     allow: dict[str, str] | None = None):
    """把「该改」的行分成 可改 / 不能改（附原因）。

    只有状态词占着「状态位」（行首 / 加粗 / 破折号后）才可改：
      · 行文中段的词（346-B 的「三件已交」、844 的「批次1 已交」）是**历史叙述**，改了就是篡改记录；
      · 后接「·」的是复合标记（1096 的「待派·必做」），换掉会读成「已合·必做」。
    1313 双保险：白名单命中且理由非空的号，即使 --only 点名也一律拦下。
    """
    plan, blocked = [], []
    for e in entries:
        if not e["merged"] or e["status"] not in _LEDGER_OPEN:
            continue
        if only is not None:
            labels = {e["num"].lower()} | {b + s for b, s in e["parts"]} | {b for b, _ in e["parts"]}
            if not (labels & only):
                continue
        reason = allow_reason(e, allow or {})
        if reason:
            blocked.append((e, f"白名单已裁定保留（{reason}）"))
            continue
        tok, how = e["status"], e["how"]
        if how == "weak":
            blocked.append((e, "状态词在行文中段，属历史叙述（如「三件已交」「批次1 已交」），不是状态位"))
            continue
        raw = e["raw"]
        p = e["abs"]
        nxt = raw[p + len(tok): p + len(tok) + 1]
        if nxt == "·":
            blocked.append((e, "状态词后接「·」，是复合标记（如「待派·必做」），换掉会读成「已合·必做」"))
            continue
        plan.append(e)
    return plan, blocked


def _row_label(e: dict) -> str:
    return f"[行{e['line']}] {e['num']}"


def write_ledger(table: Path, repo: Path, dry_run: bool, only: set[str] | None = None,
                 allowlist_path: Path | None = None) -> int:
    """--write：改状态词为「已合」+ 行尾追加对账标记；写前留 .bak，写后逐字断言。

    dry_run=True 只打印 before/after 与断言结果，一个字节都不落盘。
    1313：白名单（理由非空）内的行永不改——即使 --only 点名。
    """
    if not table.is_file():
        print(f"✗ 账本不存在：{table}")
        emit_unavailable(table, "文件不在（私有侧没同步过来，或 --table 指错了）")
        return 2
    if not (repo / ".git").exists():
        print(f"✗ 仓库不存在：{repo}")
        emit_state(STATE_UNAVAILABLE, f"仓库不可用：{repo}｜本次未写盘、未对账")
        return 2

    allow = load_allowlist(allowlist_path or _DEFAULT_ALLOWLIST)
    entries, _skipped, _total = parse_ledger(table)
    commits = load_commits(repo)
    cache: dict[tuple[str, str], tuple] = {}
    for e in entries:
        hits = []
        for base, suf in e["parts"]:
            key = (base, suf.lower())
            if key not in cache:
                cache[key] = match_commit(commits, base, suf)
            sha, subj = cache[key]
            hits.append({"part": base + suf, "sha": sha, "subject": subj})
        e["hits"] = hits
        e["merged"] = bool(hits) and all(h["sha"] for h in hits)

    plan, blocked = build_write_plan(entries, only, allow)

    before_bytes = table.read_bytes()
    before_sha = hashlib.sha256(before_bytes).hexdigest()
    has_bom = before_bytes.startswith(b"\xef\xbb\xbf")
    lines = before_bytes.decode("utf-8-sig").split("\n")

    print("=" * 78)
    print(f"1311 --write {'（dry-run：只打印，不落盘）' if dry_run else '（真写）'}")
    print(f"账本：{table}")
    print(f"写前 sha256 {before_sha[:16]}｜可改 {len(plan)} 行｜拦下 {len(blocked)} 行")
    print("=" * 78)

    new_lines = list(lines)
    expected: dict[int, str] = {}
    all_ok = True
    for e in plan:
        idx = e["line"] - 1
        raw = lines[idx]
        cr = "\r" if raw.endswith("\r") else ""
        body = raw[:-1] if cr else raw
        tok, p = e["status"], e["abs"]
        sha = "/".join(h["sha"] for h in e["hits"])
        tail = _AUTO_TAIL.format(sha=sha)

        if body[p:p + len(tok)] != tok:          # 定位自检：偏移必须正好落在状态词上
            print(f"✗ {_row_label(e)} 状态词定位失败（{body[p:p+len(tok)]!r} ≠ {tok!r}）")
            all_ok = False
            continue

        new_body = body[:p] + "已合" + body[p + len(tok):]
        new_line = new_body + tail + cr

        # ① 只动了状态词：两侧逐字相同
        ok_sides = new_body[:p] == body[:p] and new_body[p + 2:] == body[p + len(tok):]
        # ② 逐字断言：去掉状态词改写、去掉行尾追加 ⇒ 与原行逐字相同
        restored = new_line[:p] + tok + new_line[p + 2: len(new_line) - len(tail) - len(cr)]
        ok_restore = restored == body

        residue = [m for m in _RESIDUE_MARKS if m in new_body]
        print()
        print(f"{_row_label(e)}  {tok} → 已合   提交 {sha}")
        print(f"  before：{body}")
        print(f"  after ：{new_body}{tail}")
        print(f"  断言①两侧逐字未动：{'✓' if ok_sides else '✗'}   "
              f"断言②去掉两处改动即原行：{'✓' if ok_restore else '✗'}")
        if residue:
            print(f"  ⚠ 行内仍有与「已合」矛盾的字样：{'、'.join(residue)}（按规矩不动别处，需人工另改）")
        if not (ok_sides and ok_restore):
            all_ok = False
            continue
        new_lines[idx] = new_line
        expected[idx] = new_line

    if blocked:
        print()
        print(f"— 拦下不改（{len(blocked)} 行）—")
        for e, why in blocked:
            print(f"  {_row_label(e)} 现状态 {e['status']}：{why}")

    if not all_ok:
        print()
        print("✗ 有行的逐字断言未通过，已中止，未写盘")
        emit_state(STATE_UNAVAILABLE, "写入自检未过（账本与预期不符）｜0 字节落盘")
        return 2

    if dry_run:
        print()
        print(f"dry-run 结束：0 字节落盘（sha256 仍 {_sha256(table)[:16]}）")
        emit_state(STATE_OK, f"dry-run：可改 {len(plan)} 行、拦下 {len(blocked)} 行｜0 字节落盘")
        return 0

    if not plan:
        print()
        print("没有可改的行，未写盘")
        emit_state(STATE_OK, "可改 0 行｜未写盘")
        return 0

    bak = table.with_name(table.name + ".bak")
    shutil.copy2(table, bak)
    if _sha256(bak) != before_sha:
        print(f"✗ .bak 校验失败（{bak}），已中止，未写盘")
        emit_state(STATE_UNAVAILABLE, ".bak 校验失败｜未写盘")
        return 2

    tmp = table.with_name(table.name + ".tmp1311")
    tmp.write_bytes((("\ufeff" if has_bom else "") + "\n".join(new_lines)).encode("utf-8"))
    os.replace(tmp, table)

    # 写后复核：行数不变、只有计划内的行变了、且改后内容与 dry-run 预测逐字一致
    after_bytes = table.read_bytes()
    after_lines = after_bytes.decode("utf-8-sig").split("\n")
    changed = [i for i in range(min(len(lines), len(after_lines))) if lines[i] != after_lines[i]]
    expect = sorted(e["line"] for e in plan)
    ok_lines = len(lines) == len(after_lines)
    ok_changed = sorted(i + 1 for i in changed) == expect
    ok_content = all(after_lines[i] == expected[i] for i in expected)

    print()
    print(f".bak：{bak}（sha256 {_sha256(bak)[:16]}，与写前一致）")
    print(f"写后复核：行数 {len(lines)}→{len(after_lines)}（{'未变' if ok_lines else '变了！'}）"
          f"｜实际改动 {len(changed)} 行，与计划 {len(expect)} 行{'一致' if ok_changed else '不一致！'}")
    if not (ok_lines and ok_changed and ok_content):
        print("✗ 写后复核未通过：用 .bak 回滚（copy .bak 覆盖原文件）")
        emit_state(STATE_UNAVAILABLE, "写后复核未通过（账本已不可信）｜按 .bak 回滚")
        return 2
    print(f"✓ 已写入 {len(plan)} 行；账本 sha256 {before_sha[:16]} → {_sha256(table)[:16]}")
    emit_state(STATE_OK, f"已写 {len(plan)} 行（状态词 →「已合」）｜写后复核通过")
    return 0


def selftest() -> int:
    """385 批判据自测（纯内存、不读表不落盘）：归一后比较，报告仍显原文。"""
    ok = True

    def expect(cond: bool, msg: str) -> None:
        nonlocal ok
        ok = ok and bool(cond)
        print(f"  {'✓' if cond else '✗'} {msg}")

    print("自测（385 批：在飞表路径归一）")
    # 判据①②：一行带前导仓库名、一行不带 ⇒ 必须判相交（此前是假绿）
    expect(intersects(norm("zhengdao/tools/a.py"), norm("tools/a.py")), "zhengdao/tools/a.py × tools/a.py ⇒ 相交")
    expect(intersects(norm("zhengdao/app/x.kt"), norm("app/x.kt")), "zhengdao/app/x.kt × app/x.kt ⇒ 相交")
    expect(intersects(norm("zhengdao-term/x.py"), norm("x.py")), "zhengdao-term/x.py × x.py ⇒ 相交")
    # 判据③：真不同文件不误报；相邻名不误判（老规矩不回退）
    expect(not intersects(norm("zhengdao/tools/a.py"), norm("tools/b.py")), "zhengdao/tools/a.py × tools/b.py ⇒ 不相交")
    expect(not intersects(norm("tools/a.py"), norm("tools/ab.py")), "tools/a.py × tools/ab.py ⇒ 不相交")
    expect(not intersects(norm("ui/a"), norm("ui/ab")), "ui/a × ui/ab ⇒ 不相交")
    # 归一细节：./、重复斜杠、尾随 /、反斜杠、包裹符、*强调*、（注解尾巴 ⇒ 归一后同键
    for raw in ("./tools/a.py", "tools//a.py", "tools/a.py/", "tools\\a.py", "`tools/a.py`", "**tools/a.py", "tools/a.py（只改输入）"):
        expect(norm(raw) == norm("tools/a.py"), f"{raw} ≡ tools/a.py")
    # 注解尾巴杂物不得被当成整仓租约
    expect(not intersects(norm("（config/detekt/"), norm("config/detekt/detekt.yml")), "（注解杂物 ⇒ 不相交（不得当整仓）")
    # 表级（判据④⑤内存版）：一行 zhengdao/tools/ 一行 tools/… ⇒ 判相交，且冲突行保留两行原文
    rows = parse_lines([
        "| 批次 | 承接会话 | 占用文件或目录 | 基线 commit | 开工时间 | 状态 |",
        "|---|---|---|---|---|---|",
        "| 352 | zcode 丁 | zhengdao/tools/ | 89d3db4a | 2026-11-01 | 在飞 |",
        "| 364 | qoder 戊 | tools/check-criteria-gates.py | 09d0359c | 2026-11-02 | 在飞 |",
        "| 385 | zcode 癸 | zhengdao/tools/check-inflight.py | 09d0359c | 2026-11-02 | 在飞 |",
    ])
    conflicts = find_conflicts(active_rows(rows))
    triples = {(c[0], c[2], c[5]) for c in conflicts}
    expect(("352", "zhengdao/tools/", "tools/check-criteria-gates.py") in triples,
           "表级：352（zhengdao/tools/）× 364（tools/…）判相交——352 那行看得见")
    expect(("352", "zhengdao/tools/", "zhengdao/tools/check-inflight.py") in triples,
           "表级：352 × 385（zhengdao/tools/check-inflight.py）判相交")
    expect(len(conflicts) == 2, f"表级：恰好 2 处冲突（实测 {len(conflicts)}）")
    # 1328 三态：占位表认得出（它永远不许进「绿」那一支）＋ 每份输出都有状态行
    expect(is_placeholder_text("# 在飞表（占位）\n\n> 实际租约表已移到私有侧"), "占位表抬头 ⇒ 认得出（UNAVAILABLE）")
    expect(not is_placeholder_text("# 在飞表\n\n| 批次 | 承接会话 | 占用文件或目录 | 基线 commit | 开工时间 | 状态 |"),
           "真表抬头 ⇒ 不当占位")
    expect({STATE_OK, STATE_MISMATCH, STATE_UNAVAILABLE} == set(_STATE_GLOSS), "三态齐全，且只有三态")
    import io
    from contextlib import redirect_stdout
    buf = io.StringIO()
    with redirect_stdout(buf):
        emit_state(STATE_UNAVAILABLE, "夹具")
    line = buf.getvalue().strip()
    expect(line.startswith("[在飞] 状态=UNAVAILABLE｜") and "不是" in line,
           f"状态行可 grep 且 UNAVAILABLE 自带否证：{line[:46]}…")
    print("自测" + ("：全部通过" if ok else "：存在失败"))
    return 0 if ok else 1


def main(argv: list[str]) -> int:
    ap = argparse.ArgumentParser(description="在飞表占用相交核对 + 账本状态 vs git 对账（纯标准库）")
    ap.add_argument("--paths", action="append", default=[], metavar="A,B",
                    help="给定路径（逗号分隔，可多次给出）：检查它们是否与表中活动行相交")
    ap.add_argument("--table", default=None, metavar="FILE",
                    help="在飞表文件（默认私有侧 docs/在飞.md；读不到私有侧一律判 UNAVAILABLE，不拿占位表凑绿）")
    ap.add_argument("--selftest", action="store_true", help="跑内置判据自测（385 批），不读在飞表")
    ap.add_argument("--check", action="store_true",
                    help="账本状态 vs git 对账：每行单号查 origin/main 是否已有该号提交（只读）")
    ap.add_argument("--repo", default=None, metavar="DIR", help="git 仓库（默认本仓库根）")
    ap.add_argument("--all", action="store_true", help="--check 时打印全表（默认每节最多 12 行）")
    ap.add_argument("--with-line", action="store_true", help="--check 时表里加一列账本行号")
    ap.add_argument("--write", action="store_true",
                    help="改状态词为「已合」＋行尾追加对账标记（必须先 dry-run 或显式 --yes）")
    ap.add_argument("--dry-run", action="store_true", help="配合 --write：只打印 before/after，不落盘")
    ap.add_argument("--yes", action="store_true", help="配合 --write：确认真写（会留 .bak）")
    ap.add_argument("--only", default="", metavar="505,510",
                    help="配合 --write：只改这些单号（逗号分隔，按行首原样匹配）")
    ap.add_argument("--allowlist", default=None, metavar="FILE",
                    help="「已裁定保留」白名单 JSON（默认同目录 inflight-allowlist.json）")
    args = ap.parse_args(argv)

    if args.selftest:
        return selftest()

    table = Path(args.table).resolve() if args.table else DEFAULT_TABLE
    repo = Path(args.repo).resolve() if args.repo else _GIT_REPO

    # 1328：**占位表不许参与「绿」的判定**（1316 发现的假绿）。
    # 私有侧 `..\_zd-private\docs\在飞.md` 找不到时，旧行为是静默回落到公开仓的
    # 15 行占位表 —— 那张表没有任何租约行，于是「不相交／没有冲突」恒为真。
    # 工作树若建在 `AndroidStudioProjects` 之外（例：`%TEMP%` 下），`_REPO.parent`
    # 就不再是工作区根，这条回落会**静默**发生、报出一个看起来很干净的绿。
    # 现在：只要读到的是占位表（不管默认回落还是 --table 显式指过去）⇒ 一律 UNAVAILABLE，
    # 不打 ✓、不报「无相交」。CI 是唯一例外（私有仓本来就不在 CI 里）：照实打 UNAVAILABLE，
    # 但退码不拦 CI（既定设计）⇒ 退 0 而不是 2；颜色/状态仍由 `[在飞] 状态=` 那行承担。
    if _is_placeholder(table):
        emit_unavailable(
            table,
            "私有侧 `..\\_zd-private\\docs\\在飞.md` 没找到，回落到了公开仓占位表"
            if not args.table else "显式 `--table` 指到的仍是公开仓占位表（0 行租约）",
        )
        if _in_ci() and not args.table:
            print("[在飞] CI：私有账本本来就不在 CI 里（另一仓、不公开）⇒ 按既定设计退 0；"
                  "状态仍是 UNAVAILABLE，别拿这一趟当租约证据。")
            return 0
        return 2
    allow_path = Path(args.allowlist).resolve() if args.allowlist else None

    if args.write:
        only = {t.strip().lower() for t in re.split(r"[,，;；\s]+", args.only) if t.strip()} or None
        if args.dry_run and args.yes:
            print("✗ --dry-run 与 --yes 只能给一个")
            return 3
        if not (args.dry_run or args.yes):
            print("✗ --write 需要先 --dry-run 看 before/after，或显式 --yes 才真写（真写会留 .bak）")
            return 3
        return write_ledger(table, repo, dry_run=args.dry_run, only=only, allowlist_path=allow_path)

    if args.check:
        return check_ledger(table, repo, show_all=args.all, with_line=args.with_line,
                            allowlist_path=allow_path)

    rows = parse_table(table)

    if table.is_file():
        raw_lines = table.read_text(encoding="utf-8-sig", errors="replace").splitlines()
        stray = stray_bullets(raw_lines)
        if stray:
            print(f"✗ 在飞表里夹着 {len(stray)} 条列表行（表格结构被销行脚本打断）：行号 {stray}")
            print("  多半是「按第一处含批次的行」替换所致；请把表格行恢复、列表行另置。")
            emit_state(STATE_MISMATCH, f"表结构被打断：{len(stray)} 条列表行夹在表格里")
            return 1

    paths: list[str] = []
    for chunk in args.paths:
        paths.extend(t for t in re.split(r"[,，;；\s]+", chunk) if t)

    if paths:
        return check_paths(rows, paths, table)
    return check_table(rows, table)


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
