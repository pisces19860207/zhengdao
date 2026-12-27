#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""evo-eval-report.py —— 1469 返修 · 776 自动提案的 786 判分报告「生产入口」。

为什么需要它
------------
1469 初版 `EvoAutoProposal.consider` 直接读 `<工作区>/记忆/智能闭环/786改前.json`、
`786改后.json`；但全仓没有任何东西产出这两个文件名（只有测试里手写的假报告）——
真机上 consider 恒 null。786 的 `grade.py` 只写 `eval-report.json`，而且 786 README 写明
CI 没有被测系统，判分得由本机的真实预测驱动。

本脚本就是那条真实可走的生产者/消费契约：
  1. 收两份**真实预测** `--base-pred` / `--cand-pred`（`{id, verdict}` JSONL，可来自
     `tools/eval-adapter.py` 的真实写作轮；都由 786 的 `grade.py` 打分）。
  2. 通过 808 的统一入口 `tools/eval-narrative.py` 真跑 786 grader（DRYRUN 会被拦下），
     校验报告 schema / 真值 SHA / `input.sha256` == 预测文件 SHA；改前改后不能是同一份预测。
  3. 把**真 grader 产出的两份 eval-report.json** 原样复制到
     `<工作区>/记忆/智能闭环/786改前.json`、`786改后.json`，并写 `786评分收据.json`：
     - `truthSha256`：真值集 `docs/evals/narrative/items.jsonl` 的 SHA-256（钉死，与 Kotlin
       `EvoTruth786.PINNED_SHA256` 同值；换真值集须同批改两处）
     - `fromValue`：这份改前/改后判分针对的**当前生效参数值**（`--from-value`）
     - `generatedAtMs`：生成时刻（也可 `--now-ms` 指定，用于可重复的测试）
     - `baselineInputSha256` / `candidateInputSha256`：两臂预测文件的 SHA
     - `baselineReportSha256` / `candidateReportSha256`（v2 · 1508）：落盘的 `786改前.json`／
       `786改后.json` **原始文件字节**的 SHA-256；App 消费端重新读该文件 bytes 重算复核。
       旧 v1 收据没有这两把 SHA，消费端一律拒收（不产提案）。
  5. 1509「实际改善」门槛：按两臂报告的整数分子判三态（有实际改善／无改善／有退步），
     最小改善幅度＝accuracy +0.01（多判对 1/100）或幻觉率 -1/18（少幻觉 1/18），
     写入 `786改善门槛.json`（消费端读盘校验，缺失/非法明确拒绝）。
     **无改善直接退出 1、不落任何文件**（预测字节不同但评分等价不算收益）；
     有退步仍落报告/收据/门槛供消费端左相 VETO 留审计，但绝不进人批、不生效。
  4. App 侧 `EvoEvalContract.verify` 读收据并复验：指纹不符 / 收据缺失或旧 v1 缺报告 SHA /
     换档后旧收据（`fromValue` != 当前生效值）/ 早于该参数上一次生效 / 报告缺失、读失败、
     字节 SHA-256 与收据不符 / 报告与收据不符 ⇒ 不产提案。
     提案 id 还带 `generatedAtMs`：同一份旧收据永远得到同一 id，1463 的查重会拒收。
     可信边界：收据与报告同为工作区明文文件；本工具＋消费端封死的是「单方面改报告字段/字节」，
     能同时改写报告与收据的本地对手不在防线内（后续由受信任 App 侧签发收据才可闭合）。

它不做什么（红线）
------------------
· 不判分、不改判分口径：一个指标都不算（数字全部来自 786 grader 报告原件）。
· 不伪造：`eval-narrative.py` 见 DRYRUN 直接退 2；两臂预测 SHA 相同也会被拒。
· 不自动批准：它只落报告/收据，提案仍要过双审并等真人点「批准」。

用法
----
    python tools/evo-eval-report.py --ws <工作区根> \\
        --base-pred <改前预测.jsonl> --cand-pred <改后预测.jsonl> \\
        --from-value 0.20
    # 可选：--param UNKNOWN_RATIO_LIMIT（默认）｜--now-ms <毫秒>

退出码
------
    0 = 两份 786 报告＋门槛＋收据已落到工作区（结论为有实际改善或有退步）；
    1 = 输入/判分有错或结论为无实际改善（不写半份）；2 = 用法错误。
"""
from __future__ import annotations

import argparse
import hashlib
import json
import shutil
import subprocess
import sys
import tempfile
import time
from pathlib import Path

try:  # Windows 控制台默认 GBK：个别字符编不出来时降级替换，别让入口自己崩
    # 输出被测试/别的主进程按 UTF-8 读：Windows 管道默认 GBK 会把中文结论变乱码。
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    sys.stderr.reconfigure(encoding="utf-8", errors="replace")
except Exception:  # noqa: BLE001 - reconfigure 是尽力而为
    pass

REPO_ROOT = Path(__file__).resolve().parent.parent
ITEMS = REPO_ROOT / "docs/evals/narrative/items.jsonl"
EVAL_ENTRY = REPO_ROOT / "tools/eval-narrative.py"
GRADER = REPO_ROOT / "docs/evals/narrative/grader/grade.py"
SCHEMA = "narrative-eval-report/1"

# 与 app 的 EvoTruth786.PINNED_SHA256 逐字同值（单测会核这两处一致）。
PINNED_TRUTH_SHA256 = "08f8ec36dca4565e26f02fd13c1cd515a28e44255f50b134e42bfc16c34f8dd9"
# Windows 的 autocrlf 会把同一份 git blob 检出为 CRLF；这是同内容的等价指纹，只用于兼容本机。
PINNED_TRUTH_CRLF_SHA256 = "44d17ecc595406a783a71a1aca7f39b2e7d5c4d965d04b8565aec82346af43a7"
GRADER_WIRE = "786-narrative-eval"
BASELINE_REPORT = "786改前.json"
CANDIDATE_REPORT = "786改后.json"
RECEIPT = "786评分收据.json"
THRESHOLD = "786改善门槛.json"
THRESHOLD_VERSION = 1
LEDGER_PARTS = ("记忆", "智能闭环")
PARAMS = ("UNKNOWN_RATIO_LIMIT", "FIVE_APPROVALS_N", "CONFLICT_SURFACE_MIN")

# 1509 最小改善幅度契约（与 Kotlin EvoImprovementThreshold.DEFAULT 逐字同值）：
# 786 判分器分母固定 100（判对条数）/18（幻觉条数），最小可分辨步进就是 1 个真实条目：
#   accuracy 至少 +0.01（多判对 1 条），或 hallucination_rate 至少 -1/18（少幻觉 1 条）；
# 不得用 1e-9 这类浮点噪声当门槛，否则同分/舍入浮动会反复触发自进化。
ACCURACY_DENOMINATOR = 100
HALLUCINATION_DENOMINATOR = 18
MIN_ACCURACY_GAIN = 1.0 / ACCURACY_DENOMINATOR
MIN_HALLUCINATION_REDUCTION = 1.0 / HALLUCINATION_DENOMINATOR

VERDICT_IMPROVED = "ACTUAL_IMPROVEMENT"
VERDICT_FLAT = "NO_IMPROVEMENT"
VERDICT_REGRESSION = "REGRESSION"


class ProduceError(Exception):
    """输入/判分有错 —— 不写报告、不写收据。"""


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as fh:
        for chunk in iter(lambda: fh.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def _read_report(path: Path) -> dict:
    try:
        return json.loads(path.read_text(encoding="utf-8"))
    except Exception as exc:  # noqa: BLE001 - 读不出就是错
        raise ProduceError("读不出 786 判分报告 %s：%s" % (path, exc))


def _run_grade(pred: Path, out_dir: Path) -> dict:
    out_dir.mkdir(parents=True, exist_ok=True)
    proc = subprocess.run(
        [sys.executable, str(EVAL_ENTRY), "--pred", str(pred), "--out", str(out_dir)],
        cwd=str(REPO_ROOT), capture_output=True, text=True, encoding="utf-8", errors="replace",
    )
    if proc.returncode != 0:
        raise ProduceError(
            "786 判分退出码 %d（%s）：\n%s\n%s"
            % (proc.returncode, pred.name, proc.stdout.strip()[-2000:], proc.stderr.strip()[-2000:])
        )
    return _read_report(out_dir / "eval-report.json")


def _verify_report(report: dict, pred: Path, where: str) -> str:
    """复核 786 grader 报告原件；返回该臂预测的 SHA（input.sha256）。"""
    if report.get("schema") != SCHEMA:
        raise ProduceError("%s 报告 schema 不是 %s" % (where, SCHEMA))
    truth = report.get("truth") or {}
    if str(truth.get("sha256", "")).lower() not in (PINNED_TRUTH_SHA256, PINNED_TRUTH_CRLF_SHA256):
        raise ProduceError("%s 报告真值 SHA 与钉死指纹不符：%r" % (where, truth.get("sha256")))
    if truth.get("total") != 100:
        raise ProduceError("%s 报告真值条数不是 100：%r" % (where, truth.get("total")))
    inp = report.get("input") or {}
    actual = sha256_file(pred).lower()
    if str(inp.get("sha256", "")).lower() != actual:
        raise ProduceError("%s 报告 input.sha256 与预测文件 SHA 不符" % where)
    metrics = report.get("metrics") or {}
    for key in ("overall_accuracy", "hallucination_rate"):
        if not isinstance(metrics.get(key), dict):
            raise ProduceError("%s 报告缺 metrics.%s" % (where, key))
    return actual


def validate_threshold(min_acc_gain: float, min_hall_reduction: float) -> None:
    """门槛必须对齐 786 分母的整数步进且 ≥ 1 条；非法直接拒（不静默放宽）。"""
    for name, value, denom in (
        ("minAccuracyGain", min_acc_gain, ACCURACY_DENOMINATOR),
        ("minHallucinationReduction", min_hall_reduction, HALLUCINATION_DENOMINATOR),
    ):
        if not isinstance(value, (int, float)) or isinstance(value, bool) or not (0.0 < float(value) <= 1.0):
            raise ProduceError("门槛非法：%s 必须是 (0,1] 内有限数" % name)
        steps = float(value) * denom
        nearest = round(steps)
        if nearest < 1:
            raise ProduceError("门槛非法：%s 小于单条粒度 1/%d（浮点噪声不得当门槛）" % (name, denom))
        if abs(steps - nearest) > 1e-6:
            raise ProduceError("门槛非法：%s 未对齐 1/%d 的整数步进" % (name, denom))


def _numerator(report: dict, key: str, denom: int) -> int:
    m = (report.get("metrics") or {}).get(key)
    if not isinstance(m, dict) or m.get("denominator") != denom:
        raise ProduceError("报告缺合法 metrics.%s（分母应为 %d）" % (key, denom))
    n = m.get("numerator")
    if not isinstance(n, int) or isinstance(n, bool) or n < 0:
        raise ProduceError("报告 metrics.%s.numerator 非法：%r" % (key, n))
    return n


def classify(
    base_report: dict, cand_report: dict,
    min_acc_gain: float = MIN_ACCURACY_GAIN,
    min_hall_reduction: float = MIN_HALLUCINATION_REDUCTION,
) -> str:
    """三态评测结论：有实际改善／无改善／有退步（按整数分子判，不受 rate 舍入影响）。"""
    validate_threshold(min_acc_gain, min_hall_reduction)
    base_acc = _numerator(base_report, "overall_accuracy", ACCURACY_DENOMINATOR)
    cand_acc = _numerator(cand_report, "overall_accuracy", ACCURACY_DENOMINATOR)
    base_hall = _numerator(base_report, "hallucination_rate", HALLUCINATION_DENOMINATOR)
    cand_hall = _numerator(cand_report, "hallucination_rate", HALLUCINATION_DENOMINATOR)
    acc_gain = cand_acc - base_acc
    hall_reduction = base_hall - cand_hall
    if acc_gain < 0 or hall_reduction < 0:
        return VERDICT_REGRESSION
    if acc_gain >= round(min_acc_gain * ACCURACY_DENOMINATOR) or \
            hall_reduction >= round(min_hall_reduction * HALLUCINATION_DENOMINATOR):
        return VERDICT_IMPROVED
    return VERDICT_FLAT


def produce(ws: Path, base_pred: Path, cand_pred: Path, from_value: float,
            param: str = "UNKNOWN_RATIO_LIMIT", now_ms: int | None = None) -> Path:
    """真跑 786 grader 两次 → 把报告原件＋收据落到 <ws>/记忆/智能闭环；返回收据路径。"""
    if not ITEMS.is_file():
        raise ProduceError("找不到 786 真值集：%s" % ITEMS)
    if not EVAL_ENTRY.is_file() or not GRADER.is_file():
        raise ProduceError("找不到 786 判分入口（eval-narrative.py / grade.py）")
    items_sha = sha256_file(ITEMS)
    if items_sha == PINNED_TRUTH_CRLF_SHA256:
        items_sha = PINNED_TRUTH_SHA256
    if items_sha != PINNED_TRUTH_SHA256:
        raise ProduceError("真值集 SHA 已变（%s），与钉死指纹不符；换真值须同批改两处" % items_sha)
    for label, pred in (("改前", base_pred), ("改后", cand_pred)):
        if not pred.is_file():
            raise ProduceError("%s预测文件不存在：%s" % (label, pred))
    base_in = sha256_file(base_pred).lower()
    cand_in = sha256_file(cand_pred).lower()
    if base_in == cand_in:
        raise ProduceError("改前改后是同一份预测（SHA 相同）——没有两臂对比，不产报告")
    if param not in PARAMS:
        raise ProduceError("未知参数：%s（只认 %s）" % (param, "/".join(PARAMS)))

    tmp = Path(tempfile.mkdtemp(prefix="evo-eval-report-"))
    try:
        base_out = tmp / "base-out"
        cand_out = tmp / "cand-out"
        base_report = _run_grade(base_pred, base_out)
        cand_report = _run_grade(cand_pred, cand_out)
        b_sha = _verify_report(base_report, base_pred, "改前")
        c_sha = _verify_report(cand_report, cand_pred, "改后")
        if b_sha == c_sha:
            raise ProduceError("两臂报告的 input.sha256 相同——不是两臂对比")
        verdict = classify(base_report, cand_report)
        if verdict == VERDICT_FLAT:
            raise ProduceError(
                "评测结论=无实际改善（accuracy 未增≥%s 且幻觉率未降≥%s；预测字节不同但评分等价不算收益）"
                "——不落报告、门槛与收据" % (MIN_ACCURACY_GAIN, round(MIN_HALLUCINATION_REDUCTION, 6))
            )

        ledger_dir = ws.joinpath(*LEDGER_PARTS)
        ledger_dir.mkdir(parents=True, exist_ok=True)
        base_src = base_out / "eval-report.json"
        cand_src = cand_out / "eval-report.json"
        base_dst = ledger_dir / BASELINE_REPORT
        cand_dst = ledger_dir / CANDIDATE_REPORT
        shutil.copyfile(base_src, base_dst)
        shutil.copyfile(cand_src, cand_dst)
        # 1508：收据绑定的是**落盘报告文件**的原始字节 SHA-256；复制后复核字节未被改动/截断。
        base_report_sha = sha256_file(base_dst)
        cand_report_sha = sha256_file(cand_dst)
        if base_report_sha != sha256_file(base_src) or cand_report_sha != sha256_file(cand_src):
            raise ProduceError("报告落盘后字节 SHA 与 786 grader 原件不符——不写收据")
        if base_report_sha == cand_report_sha:
            raise ProduceError("改前改后报告文件字节相同——不是两臂对比")
        stamp = int(now_ms) if now_ms is not None else int(time.time() * 1000)
        receipt = {
            "v": 2,
            "grader": GRADER_WIRE,
            "truthSha256": PINNED_TRUTH_SHA256,
            "param": param,
            "fromValue": float(from_value),
            "generatedAtMs": stamp,
            "baselineInputSha256": b_sha,
            "candidateInputSha256": c_sha,
            "baselineReportSha256": base_report_sha,
            "candidateReportSha256": cand_report_sha,
        }
        target = ledger_dir / RECEIPT
        target.write_text(json.dumps(receipt, ensure_ascii=False, indent=2) + "\n",
                          encoding="utf-8", newline="\n")
        threshold_doc = {
            "v": THRESHOLD_VERSION,
            "accuracyDenominator": ACCURACY_DENOMINATOR,
            "hallucinationDenominator": HALLUCINATION_DENOMINATOR,
            "minAccuracyGain": MIN_ACCURACY_GAIN,
            "minHallucinationReduction": MIN_HALLUCINATION_REDUCTION,
        }
        (ledger_dir / THRESHOLD).write_text(
            json.dumps(threshold_doc, ensure_ascii=False, indent=2) + "\n",
            encoding="utf-8", newline="\n",
        )
        print("[evo-eval-report] 评测结论=%s（accuracy %d/100→%d/100，幻觉 %d/18→%d/18）"
              % (verdict, _numerator(base_report, "overall_accuracy", ACCURACY_DENOMINATOR),
                 _numerator(cand_report, "overall_accuracy", ACCURACY_DENOMINATOR),
                 _numerator(base_report, "hallucination_rate", HALLUCINATION_DENOMINATOR),
                 _numerator(cand_report, "hallucination_rate", HALLUCINATION_DENOMINATOR)))
        return target
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(
        prog="evo-eval-report.py",
        description="1469 返修：真跑 786 grader，把改前/改后报告＋收据落到工作区（自动提案的唯一合法来源）")
    ap.add_argument("--ws", required=True, help="工作区根（报告落 <ws>/记忆/智能闭环/）")
    ap.add_argument("--base-pred", required=True, help="改前预测 JSONL（{id, verdict}）")
    ap.add_argument("--cand-pred", required=True, help="改后预测 JSONL（{id, verdict}）")
    ap.add_argument("--from-value", required=True, type=float,
                    help="当前生效参数值（如 0.20）；换档后旧收据会因 fromValue 不符而失效")
    ap.add_argument("--param", default="UNKNOWN_RATIO_LIMIT", choices=PARAMS)
    ap.add_argument("--now-ms", type=int, default=None, help="收据 generatedAtMs（测试可钉；默认 now）")
    args = ap.parse_args(argv)
    try:
        receipt = produce(Path(args.ws), Path(args.base_pred), Path(args.cand_pred),
                          args.from_value, args.param, args.now_ms)
    except ProduceError as exc:
        print("[evo-eval-report] ✗ %s" % exc, file=sys.stderr)
        return 1
    print("[evo-eval-report] ✓ 786 改前/改后报告＋收据已落盘：%s" % receipt)
    print("[evo-eval-report]   真值 SHA=%s …  fromValue=%s  param=%s"
          % (PINNED_TRUTH_SHA256[:12], args.from_value, args.param))
    return 0


if __name__ == "__main__":
    sys.exit(main())
