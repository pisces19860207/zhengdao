#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""check-detail-cd.py —— 962 段 C/D 门禁（只读、源码断言、无生产改动）。

## 判据（D1–D6）

- D1 段 C 四类机制齐（DEFENSE / BIAS / COPING / RELATIONAL_PATTERN），每类三条目都含「触发→表现→代价」；
- D2 段 C 不做诊断、不贴人格标签（诊断词与标签词闭集，命中即红）；
- D3 段 C 不与 930 重复——源码里不得出现第二份价值序 / 状态 / 五因子表（token 闭集）；
- D4 段 D 表头写「非判据，不进运行时」，正文无「阈值 / 档位 / 门禁」字样；
- D5 段 D 不接进任何判定链路——main 源集无人 import detail 包、无人引用段 D 文档；
- D6 段 C / 段 D 禁阿拉伯数字（分类用中文数字，不写数值判据）。

扫描前剥注释：注释里解释「不许写人格障碍」不算诊断，注释里的 930 词不算重复。

## 用法

    python3 tools/check-detail-cd.py            # 判红（真仓只读扫描）
    python3 tools/check-detail-cd.py --selftest # F1–F6 夹具 + V1–V3 变异，全在临时目录

退出码：0 全绿；1 有红（夹具期望 RED 也算命中）；2 基建缺失（源文件/文档不在，删文件不许变绿）。
"""
from __future__ import annotations

import argparse
import re
import sys
import tempfile
from pathlib import Path
from typing import Dict, List, Sequence

try:  # Windows 控制台 GBK：个别字符编不出来时降级替换，不让闸自己崩
    sys.stdout.reconfigure(errors="replace")
except Exception:  # noqa: BLE001 - reconfigure 是尽力而为
    pass

ROOT = Path(__file__).resolve().parent.parent
C_REL = "app/src/main/java/com/example/zhengdao/baopu/state/detail/PsychMechanisms.kt"
D_REL = "docs/素材库细则-叙事参考.md"
MAIN_ROOT = ROOT / "app/src/main"

E_OK, E_RED, E_INFRA = 0, 1, 2

FAMILIES = ("DEFENSE", "BIAS", "COPING", "RELATIONAL_PATTERN")
BEATS = ("trigger", "expression", "cost")

# D2 闭集：诊断词与人格标签词（不追求医学完备；凡是「定性/下诊断」的说法都在内）
DIAG_TOKENS = (
    "人格障碍", "回避型人格", "分裂型人格", "强迫型人格", "边缘型人格", "依赖型人格",
    "自闭症", "抑郁症", "焦虑症", "躁郁症", "精神分裂", "精神病", "确诊", "患者",
    "需要治疗", "建议就医", "心理有问题", "有心理疾病", "病态", "症状群", "临床诊断",
)
LABEL_TOKENS = (
    "他就是不理性", "这人就是", "本性难移", "天生如此", "人格缺陷", "性格缺陷",
    "不可救药", "没救了", "就是个", "这种人就是",
)

# D3 闭集：930 已占的表 / 维度名，段 C 不得再列第二份
D930_TOKENS = (
    "valueOrder", "ValueOrder", "价值序", "价值排序", "ValueAxis", "PersonaValues",
    "CoreNeed", "coreConflict", "BIG_FIVE_AXES", "BigFive", "bigFive", "五因子", "大五",
    "TraitLayer", "AxisValue", "SurfaceState", "SpeechSurfaceState", "SurfaceAxis", "MoodTier", "Emotion",
    "PersonaMoodState", "STATE_PRESSURE", "ClinicalCategory", "PersonaLanguage",
    "STATE_MIN", "STATE_MAX", "湿度",
)

# D4 闭集：段 D 一旦出现这些词，就会被当成可执行的判据
D_FORBIDDEN = ("阈值", "档位", "门禁")
D_NON_CRITERIA = "非判据，不进运行时"

NUM_RE = re.compile(r"[0-9]")
IMPORT_DETAIL_RE = re.compile(r"^\s*import\s+com\.example\.zhengdao\.baopu\.state\.detail\b")
ENUM_RE = re.compile(r"enum\s+class\s+MechanismFamily\s*\{([^}]*)\}", re.S)
FAMILY_SPLIT_RE = re.compile(r"MechanismFamily\.(DEFENSE|BIAS|COPING|RELATIONAL_PATTERN)\b")


def strip_comments(src: str) -> str:
    """剥 // 与 /* */（含 Kotlin 可嵌套块注释），保留字符串字面量。

    段 C 的 KDoc 解释「不诊断 / 不列价值序」是说明文字，不是正文命中；
    不剥就会把说明当成违规，门禁失去意义。
    """
    out: List[str] = []
    i, n = 0, len(src)
    depth = 0
    in_str = False
    while i < n:
        ch = src[i]
        nxt = src[i + 1] if i + 1 < n else ""
        if in_str:
            out.append(ch)
            if ch == "\\" and i + 1 < n:  # 转义字符连同下一个一起收
                out.append(nxt)
                i += 2
                continue
            if ch == '"':
                in_str = False
            i += 1
            continue
        if depth:
            if ch == "/" and nxt == "*":
                depth += 1
                i += 2
                continue
            if ch == "*" and nxt == "/":
                depth -= 1
                i += 2
                continue
            out.append("\n" if ch == "\n" else " ")  # 保留换行，行号不漂
            i += 1
            continue
        if ch == '"':
            in_str = True
            out.append(ch)
            i += 1
            continue
        if ch == "/" and nxt == "*":
            depth = 1
            i += 2
            continue
        if ch == "/" and nxt == "/":
            j = src.find("\n", i)
            i = n if j < 0 else j
            continue
        out.append(ch)
        i += 1
    return "".join(out)


def findings_c(src: str) -> List[str]:
    """段 C 判据；返回红码列表（每条精确到代码位置类别）。"""
    code = strip_comments(src)
    fs: List[str] = []
    m = ENUM_RE.search(code)
    if not m:
        fs.append("C_FAMILY_ENUM_MISSING")
    else:
        declared = set(re.findall(r"\b[A-Z][A-Z_]*\b", m.group(1)))
        for fam in FAMILIES:
            if fam not in declared:
                fs.append("C_FAMILY_MISSING:" + fam)
    # 每个 MechanismFamily.X 之后到下一个 X 之间，必须三个要素都在
    parts = FAMILY_SPLIT_RE.split(code)
    entries: Dict[str, int] = {}
    for k in range(1, len(parts) - 1, 2):
        fam, body = parts[k], parts[k + 1]
        entries[fam] = entries.get(fam, 0) + 1
        for beat in BEATS:
            if beat + " =" not in body:
                fs.append("C_BEAT_MISSING:%s:%s" % (fam, beat))
    for fam in FAMILIES:
        if entries.get(fam, 0) == 0:
            fs.append("C_FAMILY_NO_ENTRY:" + fam)
    for tok in DIAG_TOKENS:
        if tok in code:
            fs.append("C_DIAG:" + tok)
    for tok in LABEL_TOKENS:
        if tok in code:
            fs.append("C_LABEL:" + tok)
    for tok in D930_TOKENS:
        if tok in code:
            fs.append("C_DUP930:" + tok)
    for d in sorted(set(NUM_RE.findall(code))):
        fs.append("C_NUM:" + d)
    return fs


def findings_d(doc: str) -> List[str]:
    """段 D 判据：非判据表头、无禁用词、无数值。"""
    fs: List[str] = []
    if D_NON_CRITERIA not in doc:
        fs.append("D_NO_NON_CRITERIA")
    for tok in D_FORBIDDEN:
        if tok in doc:
            fs.append("D_FORBIDDEN:" + tok)
    for d in sorted(set(NUM_RE.findall(doc))):
        fs.append("D_NUM:" + d)
    return fs


def findings_wiring(files: Dict[str, str]) -> List[str]:
    """D5：无人 import detail 包、无人引用段 D 文档路径。"""
    fs: List[str] = []
    for rel, text in files.items():
        for i, line in enumerate(strip_comments(text).splitlines(), 1):
            if IMPORT_DETAIL_RE.match(line):
                fs.append("W_IMPORT:%s:%d" % (rel, i))
            if D_REL in line or "素材库细则" in line:
                fs.append("W_DOCREF:%s:%d" % (rel, i))
    return fs


def main_sources(root: Path) -> Dict[str, str]:
    out: Dict[str, str] = {}
    if not MAIN_ROOT.exists() and root == ROOT:
        return out
    base = root / "app/src/main"
    for p in sorted(base.rglob("*")):
        if p.is_file() and p.suffix in (".kt", ".java"):
            out[p.relative_to(root).as_posix()] = p.read_text(encoding="utf-8", errors="replace")
    return out


def check(root: Path) -> int:
    c_path, d_path = root / C_REL, root / D_REL
    if not c_path.is_file() or not d_path.is_file():
        print("基建缺失：段 C 源文件 / 段 D 文档不在（删文件不许变绿）")
        return E_INFRA
    c_src = c_path.read_text(encoding="utf-8")
    d_doc = d_path.read_text(encoding="utf-8")
    fc = findings_c(c_src)
    fd = findings_d(d_doc)
    fw = findings_wiring(main_sources(root))
    for label, fs in (("D1-D3/D6 段 C", fc), ("D4/D6 段 D", fd), ("D5 接线", fw)):
        if fs:
            print("  [%s] 红 %d 条：%s" % (label, len(fs), " | ".join(fs[:12])))
        else:
            print("  [%s] 绿" % label)
    red = fc + fd + fw
    print("check-detail-cd：%s（%d 条红）" % ("RED" if red else "GREEN", len(red)))
    return E_RED if red else E_OK


# ── 夹具 / 变异（全在临时目录，不碰仓库） ──────────────────────────────

def _run_drill(name: str, want_red: bool, got: Sequence[str], must: str,
               failures: List[str]) -> None:
    is_red = bool(got)
    # 前缀匹配：接线红码带「文件:行」后缀，精确相等会漏判
    hit = bool(must) and any(g.startswith(must) for g in got)
    ok = is_red == want_red and (not must or hit)
    print("  [%s] %s" % ("咬住" if ok else "失守", name)
          + ("  ⇒ " + ", ".join(got[:4]) if got else "  ⇒ 绿"))
    if not ok:
        failures.append("%s：期望%s，实得 %s" % (name, "红 " + must if want_red else "绿", list(got)[:6]))


def selftest() -> int:
    """F1–F6 夹具 + V1–V3 变异：每次都在临时目录写合成文件。"""
    failures: List[str] = []
    with tempfile.TemporaryDirectory(prefix="check-detail-cd-") as td:
        root = Path(td)

        def put(rel: str, text: str) -> None:
            p = root / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding="utf-8", newline="\n")

        good_c = (
            "package com.example.zhengdao.baopu.state.detail\n"
            "enum class MechanismFamily { DEFENSE, BIAS, COPING, RELATIONAL_PATTERN }\n"
            "data class MechanismBeat(val trigger: String, val expression: String, val cost: String)\n"
            "data class MechanismEntry(\n"
            "    val family: MechanismFamily, val name: String, val beat: MechanismBeat,\n"
            ")\n"
            "object MechanismCatalog {\n"
            "  val entries = listOf(\n"
            "    MechanismEntry(MechanismFamily.DEFENSE, \"否认\", MechanismBeat(\n"
            "      trigger = \"冲突\", expression = \"说成误会\", cost = \"错过修正\")),\n"
            "    MechanismEntry(MechanismFamily.BIAS, \"首因\", MechanismBeat(\n"
            "      trigger = \"印象不一\", expression = \"解释第一印象\", cost = \"难以重认\")),\n"
            "    MechanismEntry(MechanismFamily.COPING, \"直面\", MechanismBeat(\n"
            "      trigger = \"可以谈\", expression = \"说清边界\", cost = \"当下紧张\")),\n"
            "    MechanismEntry(MechanismFamily.RELATIONAL_PATTERN, \"追—逃\", MechanismBeat(\n"
            "      trigger = \"要近要远\", expression = \"越追越退\", cost = \"距离更大\")),\n"
            "  )\n"
            "}\n"
        )
        good_d = (
            "# 素材库细则 · 叙事参考\n\n"
            "> **非判据，不进运行时。**\n\n"
            "| 阶段 | 触发条件 | 身体状态 | 心理状态 | 权力让渡感 | 行为细节 | 声音模式 | 关系变化 |\n"
            "|---|---|---|---|---|---|---|---|\n"
            "| 情境建立 | 独处 | 紧张 | 防御 | 未成形 | 找事做 | 话少 | 留意 |\n"
        )
        put(C_REL, good_c)
        put(D_REL, good_d)

        def c_run(text: str) -> List[str]:
            return findings_c(text)

        def d_run(text: str) -> List[str]:
            return findings_d(text)

        print("F 夹具（正例绿 / 负例红，判据带负例）：")
        _run_drill("F5 四类齐、每类三段齐、无诊断", False, c_run(good_c), "", failures)
        _run_drill("F6 段 D 表头非判据、无阈值字样", False, d_run(good_d), "", failures)
        _run_drill("F1 写「他有回避型人格障碍」", True,
                   c_run(good_c + '\nval bad = "他有回避型人格障碍"\n'), "C_DIAG:人格障碍", failures)
        _run_drill("F2 段 C 自己又列价值序", True,
                   c_run(good_c + '\nval bad = "valueOrder = mapOf()"\n'), "C_DUP930:valueOrder", failures)
        _run_drill("F3 段 D 出现「档位」", True, d_run(good_d + "\n档位：高\n"), "D_FORBIDDEN:档位", failures)
        _run_drill("F3 段 D 出现「阈值」", True, d_run(good_d + "\n阈值：高\n"), "D_FORBIDDEN:阈值", failures)

        # F4：判定包 import detail —— 合成一个假判定包（真正落进 main 源集扫描根）
        fake_rel = "app/src/main/java/com/example/zhengdao/baopu/state/persona/FakeJudge.kt"
        fake_text = ("package com.example.zhengdao.baopu.state.persona\n"
                     "import com.example.zhengdao.baopu.state.detail.MechanismCatalog\n")
        put(fake_rel, fake_text)
        got = findings_wiring(main_sources(root))
        _run_drill("F4 段 D / detail 被判定包 import", True, got, "W_IMPORT:", failures)
        _run_drill("F4 段 D 被文档路径引用", True,
                   findings_wiring({fake_rel: 'val p = "docs/素材库细则-叙事参考.md"'}),
                   "W_DOCREF:", failures)
        _run_drill("F4 正例：无人 import", False,
                   findings_wiring({"baopu/state/persona/PersonaChecks.kt":
                                    "package com.example.zhengdao.baopu.state.persona\n"}), "", failures)

        print("V 变异（三条必须红，且各红在对应代码上）：")
        _run_drill("V1 段 C 加诊断", True,
                   c_run(good_c + '\nval v = "建议就医"\n'), "C_DIAG:建议就医", failures)
        _run_drill("V2 段 C 复制 930 五因子表", True,
                   c_run(good_c + '\nval v = "BIG_FIVE_AXES = listOf()"\n'), "C_DUP930:BIG_FIVE_AXES", failures)
        _run_drill("V3 段 D 加阈值", True,
                   d_run(good_d + "\n超过阈值则推进\n"), "D_FORBIDDEN:阈值", failures)

        # 负例自检：注释里的诊断词 / 930 词不算，剥注释生效；数值仍被咬
        commented = good_c + '\n// 这里解释「不许写人格障碍、不许列 valueOrder」\n' \
                             '/* 嵌套 /* 人格障碍 */ 仍不算 */\n'
        _run_drill("自检：注释里的诊断 / 930 词不算红", False, c_run(commented), "", failures)
        _run_drill("自检：段 C 出现阿拉伯数字仍红", True,
                   c_run(good_c + '\nval v = "3秒"\n'), "C_NUM:3", failures)

    if failures:
        print("selftest 失守 %d 例：\n  %s" % (len(failures), "\n  ".join(failures)))
        return E_RED
    print("selftest 全咬住（该红红、该绿绿；夹具与变异全在临时目录，仓库零改动）")
    return E_OK


def main() -> int:
    parser = argparse.ArgumentParser(description="962 段 C/D 门禁（D1–D6）+ F1–F6 / V1–V3")
    parser.add_argument("--selftest", action="store_true", help="夹具与变异自检（临时目录）")
    args = parser.parse_args()
    if args.selftest:
        return selftest()
    return check(ROOT)


if __name__ == "__main__":
    sys.exit(main())
