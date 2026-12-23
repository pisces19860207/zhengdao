# 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
"""986 交付自检：报告说了什么，必须能被机器核对。

为什么要这个脚本：`DONE` 那一行是给分支用的，报告正文是给人看的——两者都容易在
「差一点」的时候自我感觉良好（"应该可以验证"、"成本大概半小时"、"以后再上"）。
本脚本把 V1/V2/V3/V4/V5/V6/V7/V8 里**能机器判的部分**钉成判据，并用三条变异
（把未验证写成已验证 / 删成本记录 / 结论写模糊）自证"真的会红"。

用法：
    python spike/986/check-report.py docs/批次报告/986-验证工具链-交付-2026-11-30.md
    python spike/986/check-report.py --selftest      # 三条变异必须红

退出码：0 全绿；1 有红；2 用法错。
"""

from __future__ import annotations

import argparse
import os
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
REPORT_REL = os.path.join("docs", "986-验证工具链-交付-2026-11-30.md")

# V4 的五个合法结论（一字不多、一字不少）
CONCLUSIONS = ["采用 Verus", "采用 Creusot", "只用 Kani", "C 更优", "都不用"]

# 工具"真跑通过"的原始输出签名——必须是工具自己打印的那行，不接受转述
PASS_SIGNS = [
    r"Proof succeeded",
    r"Proved goals:\s+\d+\s*/\s*\d+",
    r"VERIFICATION:- SUCCESSFUL",
    r"SUCCESSFUL",
]

# 只说不做的措辞：出现即判 V1 红（"已验证"这三个字本身不算证据）
EMPTY_TALK = ["应该可以", "理论上可以", "理论上应该", "大概可以", "想必"]


def read(path: str) -> str:
    with open(path, encoding="utf-8") as f:
        return f.read()


def fenced_blocks(md: str) -> list[str]:
    return re.findall(r"```[^\n]*\n(.*?)```", md, re.S)


def section(md: str, title_kw: str) -> str:
    """取某个标题的正文（到下一个「同级或更高级」标题为止，子小节算正文）。"""
    m = re.search(r"^(#{2,4})\s+[^\n]*" + re.escape(title_kw) + r"[^\n]*\n", md, re.M)
    if not m:
        return ""
    level = len(m.group(1))
    body = md[m.end():]
    stop = re.search(r"^#{1,%d}\s" % level, body, re.M)
    return body[: stop.start()] if stop else body


def check_v1(md: str) -> str | None:
    blocks = fenced_blocks(md)
    hit = None
    for b in blocks:
        for sig in PASS_SIGNS:
            if re.search(sig, b):
                hit = b
                break
        if hit:
            break
    if not hit:
        return "V1 红：没有任何一段代码块里出现工具的通过输出（Proof succeeded / Proved goals / SUCCESSFUL）"
    for w in EMPTY_TALK:
        if w in md:
            return f"V1 红：报告里出现「{w}」——转述不能当证据"
    return None


def check_v2(md: str) -> str | None:
    must = ["安装耗时", "验证耗时", "nightly", "外部 solver", "安装步骤数"]
    missing = [k for k in must if k not in md]
    if missing:
        return f"V2 红：成本表缺项 {missing}"
    if "@@" in md:
        return "V2 红：报告里还有未回填的占位符 @@…@@"
    # 成本表必须出现至少 3 个带秒/s 的实测数字
    sec_numbers = re.findall(r"\**(\d{2,5})\s*s\b", md)
    if len(sec_numbers) < 3:
        return "V2 红：成本表里带秒数的实测读数少于 3 个"
    return None


def check_v3(md: str) -> str | None:
    sec = section(md, "证不出来")
    if not sec:
        return "V3 红：没有「证不出来的部分与原因」小节"
    cats = ["format!", "String", "外部 crate", "浮点", "unsafe"]
    missing = [c for c in cats if c not in sec]
    if missing:
        return f"V3 红：原因分类缺 {missing}"
    # 必须给「浮点」一句完整的因果，不是只出现词
    if not re.search(r"浮点[^\n]{0,80}(弱项|舍入|NaN|模型)", sec):
        return "V3 红：浮点只出现词，没有说清为什么弱"
    return None


def check_v4(md: str) -> str | None:
    sec = section(md, "五选一结论")
    if not sec:
        return "V4 红：没有「五选一结论」小节"
    picks = [c for c in CONCLUSIONS if c in sec]
    if len(picks) != 1:
        return f"V4 红：结论必须五选一且只选一个，实际命中 {picks}"
    for vague in ["以后再说", "待定", "待回填", "再看", "视情况"]:
        if vague in sec:
            return f"V4 红：结论里有模糊措辞「{vague}」"
    if "理由" not in sec:
        return "V4 红：结论没写理由"
    return None


def check_v5() -> str | None:
    """生产源码里的契约必须 feature-gate：行内出现 ensures( 却没带 cfg_attr 就是裸契约。"""
    src = os.path.join(ROOT, "rust", "core", "src")
    for dirpath, _dirs, files in os.walk(src):
        for fn in files:
            if not fn.endswith(".rs"):
                continue
            p = os.path.join(dirpath, fn)
            for i, line in enumerate(read(p).splitlines(), 1):
                if "ensures(" not in line and "requires(" not in line:
                    continue
                if 'cfg_attr(feature = "verify"' in line:
                    continue
                return f"V5 红：{os.path.relpath(p, ROOT)}:{i} 有未 feature-gate 的契约"
    return None


def check_v6(md: str) -> str | None:
    sec = section(md, "Frama-C")
    if not sec:
        return "V6 红：没有 Frama-C 小节"
    if "frama-c" not in sec.lower():
        return "V6 红：Frama-C 小节没贴工具名/输出"
    if "Proved goals" not in sec and "不跑" not in sec:
        return "V6 红：C 分支既没真跑（Proved goals），也没写「不跑」的理由"
    return None


def check_v7(md: str) -> str | None:
    # 至少两个六位字节数（形如 434,896 / 963,128）
    nums = set(re.findall(r"\b(\d{3},\d{3})\b", md))
    if len(nums) < 2:
        return f"V7 红：真实字节数不足两个（找到 {sorted(nums)}）"
    return None


def check_v8() -> str | None:
    """入库 .so 与 origin/main 必须无差异。"""
    try:
        out = subprocess.run(
            ["git", "diff", "--name-only", "origin/main", "--", "native-core/src/main/jniLibs"],
            cwd=ROOT, capture_output=True, text=True, timeout=120,
        )
    except Exception as e:  # noqa: BLE001
        return f"V8 红：无法核对 .so 差异（{e}）"
    if out.returncode != 0:
        return f"V8 红：git diff 失败 {out.stderr.strip()[:200]}"
    if out.stdout.strip():
        return f"V8 红：入库 .so 相对 origin/main 有改动 {out.stdout.strip()}"
    return None


CHECKS = [
    ("V1", lambda md: check_v1(md)),
    ("V2", lambda md: check_v2(md)),
    ("V3", lambda md: check_v3(md)),
    ("V4", lambda md: check_v4(md)),
    ("V5", lambda md: check_v5()),
    ("V6", lambda md: check_v6(md)),
    ("V7", lambda md: check_v7(md)),
    ("V8", lambda md: check_v8()),
]


def run(md_path: str, quiet: bool = False) -> int:
    md = read(md_path)
    bad = 0
    for name, fn in CHECKS:
        err = fn(md)
        if err:
            bad += 1
            print(f"  RED  {err}")
        elif not quiet:
            print(f"  ok   {name} 通过")
    if bad:
        print(f"\n{bad} 项红")
        return 1
    print("\n8/8 全绿")
    return 0


# ── 变异自证 ───────────────────────────────────────────────────────────────
def mutate(md: str, kind: str) -> str:
    if kind == "M1_未验证写成已验证":
        # 把工具输出整段换成一句"已验证"的空话
        return re.sub(r"```[^\n]*\n(?:.*?(?:Proof succeeded|Proved goals|SUCCESSFUL).*?)```",
                      "```\n已验证\n```", md, flags=re.S)
    if kind == "M2_删成本记录":
        # 删掉整张成本表（表头含"安装耗时"的行起，到空行止）
        return re.sub(r"^\|[^\n]*安装耗时[^\n]*\n(?:\|[^\n]*\n)+", "", md, flags=re.M)
    if kind == "M3_结论写模糊":
        return re.sub(r"(##\s+6\.[^\n]*\n)(.*?)(?=\n##\s)", r"\1\n**结论**：以后再说，视情况再评估。\n", md, flags=re.S)
    raise SystemExit(f"未知变异 {kind}")


def selftest(md_path: str) -> int:
    src = read(md_path)
    base = run(md_path, quiet=True)
    if base != 0:
        print("原始报告本身没全绿，变异自证无意义")
        return 1
    print("原始报告：8/8 全绿")
    ok = True
    tmpdir = tempfile.mkdtemp(prefix="986check-")
    try:
        for kind in ["M1_未验证写成已验证", "M2_删成本记录", "M3_结论写模糊"]:
            p = os.path.join(tmpdir, kind + ".md")
            with open(p, "w", encoding="utf-8") as f:
                f.write(mutate(src, kind))
            rc = run(p, quiet=True)
            if rc == 0:
                ok = False
                print(f"  ❌ 变异「{kind}」没能让它红——判据是恒真的")
            else:
                print(f"  ✅ 变异「{kind}」红了")
    finally:
        shutil.rmtree(tmpdir, ignore_errors=True)
    print("\n变异自证：" + ("三条全红" if ok else "有漏网"))
    return 0 if ok else 1


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("report", nargs="?", default=os.path.join(ROOT, REPORT_REL))
    ap.add_argument("--selftest", action="store_true")
    a = ap.parse_args()
    if not os.path.exists(a.report):
        print(f"报告不存在：{a.report}")
        return 2
    return selftest(a.report) if a.selftest else run(a.report)


if __name__ == "__main__":
    sys.exit(main())
