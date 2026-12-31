#!/usr/bin/env python3
# 独立开发声明：本文件为 893 视觉输入现实校准离线工具链，本项目原创，不含第三方源码拷贝。
#
# 契约依据：
#   _zd-private/docs/派工单-第八百九十三批-视觉校准.md
#   _zd-private/docs/裁定记录-2026-11.md（893 立项段）
#   wt-891/app/src/main/java/.../photo/PhotoRequestPolicy.kt（只读参考，未合 main、不依赖它进 main）
#
# 硬边界：
#   1) 离线、无网络、仅 Python 标准库；同批档位数据跑两次得逐字节相同表。
#   2) 原图只在内存用完即弃；本脚本不读图像、不写图像、不存特征、不存人脸。
#   3) 样本只来自本人自拍且显式声明 SELF；他人照片不用于校准。
#   4) 不做人脸比对/生成人脸/医学判断/审美校准；不改任何默认值、切点、定义。
#   5) 真实样本为 0 时真实校准结果标 NOT_RUN，绝不伪造观测。

"""893 视觉输入现实校准 · 离线可复算工具链（标准库，确定性）。"""

import argparse
import hashlib
import json
import math
import re
import sys
from datetime import datetime
from pathlib import Path

HERE = Path(__file__).resolve().parent
BASELINE_FILE = HERE / "assumption_baseline.json"
SCHEMA_FILE = HERE / "sample_schema.json"
EMPTY_SAMPLES_FILE = HERE / "samples.empty.jsonl"

PROTOCOL = "893/v1"
SELF_DECLARATION = "SELF"
REFUSAL_REASONS = ("MINOR", "PUBLIC_FIGURE", "UNAUTHORIZED_SHOT")
ALLOWED_USES = ("TIER_EXTRACT", "SIZE_INFERENCE")
INFERENCE_KINDS = ("TIER", "RANGE")
ERROR_SOURCES = (
    "LENS_DISTORTION",
    "SHOOT_DISTANCE",
    "SHOOT_ANGLE",
    "OCCLUSION",
    "NO_REFERENCE_SCALE",
)
DISTANCE_BANDS = ("近", "中", "远", "未知")
ANGLES = ("正面", "侧面", "俯视", "仰视", "未知")
OCCLUSIONS = ("无", "衣物", "反光", "部分遮挡", "未知")
REFERENCE_SCALES = ("无", "有参照物", "未知")

ROOT_KEYS = frozenset((
    "sample_id", "timestamp", "protocol", "declaration", "refusal_categories",
    "allowed_use", "inference_kind", "error_sources", "original_image_stored",
    "tiers", "self_rating", "capture_meta",
))
CAPTURE_KEYS = frozenset((
    "lens", "distance_band", "angle", "occlusion", "reference_scale",
    "lighting", "session_id",
))
SELF_RATING_KEYS = frozenset(("agree", "overrides"))

IMAGE_EXT_RE = re.compile(r"\.(?:png|jpe?g|webp|gif|bmp|heic|tiff?)\b", re.IGNORECASE)
PATH_RE = re.compile(r"(?:[A-Za-z]:[\\/]|\\\\|/Users/|/home/|[\\/])")
TIMESTAMP_RE = re.compile(
    r"^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}"
    r"(?:\.[0-9]+)?(?:Z|[+-][0-9]{2}:[0-9]{2})$"
)
SAMPLE_ID_RE = re.compile(r"^S-[0-9]{4,8}$")

# capture_meta 短标签长度上限：Python 与 sample_schema.json 的 lens/lighting/session_id 同一口径
CAPTURE_SHORT_LABEL_MAX_LEN = 32

# 禁止字段名（词根级）：任何图像/路径/特征/人脸/医学诊断字段都不允许出现
FORBIDDEN_KEY_TOKENS = (
    "image", "img", "photo", "file", "path", "filename", "uri", "url",
    "bytes", "base64", "blob", "feature", "embed", "face", "bitmap",
    "pixel", "exif", "medical", "diagnos", "measure",
)

# 提议规则阈值（不是工程假设，也不是默认值；只用于生成可执行提议）
RARITY_REVIEW_THRESHOLD_PCT = 20.0
DEFAULT_DEVIATION_REVIEW_PCT = 15.0
DELTA_EPSILON_PP = 0.05


class Config:
    """可在内存变异的自测配置；磁盘基线永不被脚本改动。"""

    def __init__(self, baseline):
        self.baseline = baseline
        self.minimum_for_conclusion = baseline["sampleSize"]["minimumForConclusion"]
        self.insufficient_label = baseline["sampleSize"]["insufficientLabel"]
        self.gate_missing = True
        self.check_original_image = True
        self.deterministic_render = True
        self.rarity_review_threshold_pct = RARITY_REVIEW_THRESHOLD_PCT


def sha256_text(text):
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


def sha256_file(path):
    return hashlib.sha256(Path(path).read_bytes()).hexdigest()


def load_baseline(path=BASELINE_FILE):
    data = json.loads(Path(path).read_text(encoding="utf-8"))
    items = data["items"]
    keys = [it["key"] for it in items]
    if len(keys) != len(set(keys)):
        raise ValueError("基线项 key 重复")
    kinds = {"categorical", "interval", "rarity_flag"}
    for it in items:
        if it["kind"] not in kinds:
            raise ValueError("未知基线类型: " + str(it["kind"]))
        if not it.get("source"):
            raise ValueError("基线项缺 file:行 溯源: " + it["key"])
        if it["kind"] == "interval":
            if "low" not in it["hypothesis"] or "high" not in it["hypothesis"]:
                raise ValueError("区间项缺假设上下界: " + it["key"])
        elif not it.get("levels"):
            raise ValueError("档位项缺闭集: " + it["key"])
    return data


def load_schema(path=SCHEMA_FILE):
    return json.loads(Path(path).read_text(encoding="utf-8"))


def valid_iso_timestamp(value):
    """ISO-8601 形状门槛 + 标准库真实日期时间解析；JSON Schema 只验形状，日历由本函数验。"""
    if not isinstance(value, str) or not TIMESTAMP_RE.fullmatch(value):
        return False
    if value.endswith("Z"):
        iso = value[:-1] + "+00:00"
    else:
        off = value[-6:]
        hh, mm = int(off[1:3]), int(off[4:6])
        if hh > 23 or mm > 59:
            return False
        iso = value
    try:
        datetime.fromisoformat(iso)
    except ValueError:
        return False
    return True


def _forbidden_key(key):
    low = key.lower()
    return any(tok in low for tok in FORBIDDEN_KEY_TOKENS)


def _scan_forbidden_strings(obj, loc, errors):
    """递归扫描任何字符串值中的图像扩展名/路径；只读文本，不读图像文件。"""
    if isinstance(obj, dict):
        for k, v in obj.items():
            if k != "original_image_stored" and _forbidden_key(k):
                errors.append((loc, "ORIGINAL_IMAGE_FORBIDDEN", "禁止字段: " + k))
            if k != "protocol":
                _scan_forbidden_strings(v, loc + "." + str(k), errors)
    elif isinstance(obj, list):
        for idx, v in enumerate(obj):
            _scan_forbidden_strings(v, loc + "[" + str(idx) + "]", errors)
    elif isinstance(obj, str):
        if IMAGE_EXT_RE.search(obj) or PATH_RE.search(obj):
            errors.append((loc, "ORIGINAL_IMAGE_FORBIDDEN", "字符串含图像扩展名或路径"))


def _is_finite_number(value):
    """区间端点须为有限实数：拒绝 bool、非数字以及 NaN/±Infinity。"""
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        return False
    try:
        return math.isfinite(value)
    except OverflowError:
        # 超大整数转 float 溢出：按非有限/不可表示处理，fail-closed
        return False


def validate_value(value, item):
    """按基线闭集校验单条档位或区间；合法返回 True（区间两端须为有限数且下界<上界）。"""
    if value is None:
        return True
    if item["kind"] == "interval":
        return (
            isinstance(value, list) and len(value) == 2
            and all(_is_finite_number(x) for x in value)
            and value[0] < value[1]
        )
    return isinstance(value, str) and value in item["levels"]


def validate_records(records_with_loc, baseline, cfg=None):
    """严格校验整批样本；返回 (records, errors)。任一错误即整批不可用。"""
    cfg = cfg or Config(baseline)
    items = baseline["items"]
    by_key = {it["key"]: it for it in items}
    tier_keys = frozenset(by_key)
    errors = []
    records = []
    seen_ids = set()

    for loc, rec in records_with_loc:
        err_before = len(errors)
        if not isinstance(rec, dict):
            errors.append((loc, "BAD_RECORD", "样本不是 JSON 对象"))
            continue
        extra = set(rec) - ROOT_KEYS
        missing = ROOT_KEYS - set(rec)
        if extra:
            errors.append((loc, "SCHEMA_EXTRA_KEY", "根多余字段: " + ",".join(sorted(extra))))
        if missing:
            errors.append((loc, "SCHEMA_MISSING_KEY", "根缺字段: " + ",".join(sorted(missing))))
        if cfg.check_original_image:
            _scan_forbidden_strings(rec, loc, errors)

        sid = rec.get("sample_id")
        if not isinstance(sid, str) or not SAMPLE_ID_RE.match(sid):
            errors.append((loc, "BAD_SAMPLE_ID", "样本编号格式应为 S-0001"))
        elif sid in seen_ids:
            errors.append((loc, "DUPLICATE_SAMPLE_ID", "样本编号重复: " + sid))
        else:
            seen_ids.add(sid)

        ts = rec.get("timestamp")
        if not valid_iso_timestamp(ts):
            errors.append((loc, "BAD_TIMESTAMP", "时间戳须为 ISO-8601 真实日期时间"))

        if rec.get("protocol") != PROTOCOL:
            errors.append((loc, "BAD_PROTOCOL", "协议版本须为 " + PROTOCOL))
        if rec.get("declaration") != SELF_DECLARATION:
            errors.append((loc, "DECLARATION_REQUIRED", "只允许本人自拍 SELF 声明"))
        if rec.get("refusal_categories") != []:
            errors.append((loc, "REFUSAL_PRESENT", "三类拒绝命中，不得抽取"))
        if rec.get("allowed_use") not in ALLOWED_USES:
            errors.append((loc, "BAD_ALLOWED_USE", "允许用途仅 TIER_EXTRACT/SIZE_INFERENCE"))
        if rec.get("inference_kind") not in INFERENCE_KINDS:
            errors.append((loc, "BAD_INFERENCE_KIND", "校准仅允许 TIER/RANGE，禁止点值"))
        es = rec.get("error_sources")
        if not isinstance(es, list) or not es or any(e not in ERROR_SOURCES for e in es):
            errors.append((loc, "BAD_ERROR_SOURCES", "误差来源须为 891 五项非空子集"))
        if rec.get("original_image_stored") is not False:
            errors.append((loc, "ORIGINAL_IMAGE_FORBIDDEN", "original_image_stored 必须为 false"))

        tiers = rec.get("tiers")
        if not isinstance(tiers, dict) or set(tiers) != tier_keys:
            errors.append((loc, "TIERS_KEYSET", "tiers 键须与基线项完全一致"))
        else:
            for k, v in tiers.items():
                if not validate_value(v, by_key[k]):
                    detail = k + " 值不在闭集或区间不合法"
                    if by_key[k]["kind"] == "interval":
                        detail += "（区间两端须为有限数且下界小于上界）"
                    errors.append((loc, "BAD_TIER_VALUE", detail))
                if (by_key[k]["kind"] == "interval" and isinstance(v, list)
                        and len(v) == 2 and v[0] == v[1]):
                    errors.append((loc, "POINT_VALUE_FORBIDDEN", k + " 区间宽度为 0 等同点值"))

        sr = rec.get("self_rating")
        if not isinstance(sr, dict) or set(sr) != SELF_RATING_KEYS:
            errors.append((loc, "BAD_SELF_RATING", "self_rating 须含 agree 与 overrides"))
        else:
            if not isinstance(sr.get("agree"), bool):
                errors.append((loc, "BAD_SELF_RATING", "agree 须为布尔"))
            ov = sr.get("overrides")
            if not isinstance(ov, dict) or set(ov) != tier_keys:
                errors.append((loc, "BAD_OVERRIDES", "overrides 键须与基线项完全一致"))
            else:
                for k, v in ov.items():
                    if not validate_value(v, by_key[k]):
                        detail = k + " 改档不在闭集"
                        if by_key[k]["kind"] == "interval":
                            detail += "（区间两端须为有限数且下界小于上界）"
                        errors.append((loc, "BAD_OVERRIDE_VALUE", detail))
                    if (by_key[k]["kind"] == "interval" and isinstance(v, list)
                            and len(v) == 2 and v[0] == v[1]):
                        errors.append((loc, "POINT_VALUE_FORBIDDEN", k + " 改档区间宽度为 0"))

        cm = rec.get("capture_meta")
        if not isinstance(cm, dict) or set(cm) != CAPTURE_KEYS:
            errors.append((loc, "BAD_CAPTURE_META", "capture_meta 键须完整"))
        else:
            for k, allowed in (
                ("distance_band", DISTANCE_BANDS),
                ("angle", ANGLES),
                ("occlusion", OCCLUSIONS),
                ("reference_scale", REFERENCE_SCALES),
            ):
                if cm.get(k) not in allowed:
                    errors.append((loc, "BAD_CAPTURE_META", k + " 不在枚举内"))
            for k in ("lens", "lighting", "session_id"):
                v = cm.get(k)
                if not isinstance(v, str) or not v.strip() or len(v) > CAPTURE_SHORT_LABEL_MAX_LEN:
                    errors.append((loc, "CAPTURE_META_INCOMPLETE", k + " 须为非空短标签"))

        if len(errors) == err_before:
            records.append(rec)
    return records, errors


def _reject_non_finite_constant(token):
    """json.loads 的 parse_constant：NaN/Infinity/-Infinity 字面量一律 fail-closed。"""
    raise ValueError("非有限数值常量不允许: " + token)


def parse_samples_text(text, baseline, cfg=None):
    pairs = []
    for idx, line in enumerate(text.splitlines(), 1):
        s = line.strip()
        if not s:
            continue
        try:
            pairs.append((
                "第" + str(idx) + "行",
                json.loads(s, parse_constant=_reject_non_finite_constant),
            ))
        except json.JSONDecodeError as exc:
            return [], [("第" + str(idx) + "行", "BAD_JSON", str(exc))]
        except ValueError as exc:
            return [], [("第" + str(idx) + "行", "NON_FINITE_NUMBER", str(exc))]
    return validate_records(pairs, baseline, cfg)


def _pct(part, whole):
    return 0.0 if whole == 0 else round(100.0 * part / whole, 1)


def _median(vals):
    if not vals:
        return None
    s = sorted(vals)
    m = len(s) // 2
    return s[m] if len(s) % 2 == 1 else round((s[m - 1] + s[m]) / 2.0, 1)


def _direction(delta):
    if delta > DELTA_EPSILON_PP:
        return "上升"
    if delta < -DELTA_EPSILON_PP:
        return "下降"
    return "持平"


def effective_value(rec, key):
    ov = rec["self_rating"]["overrides"].get(key)
    return ov if ov is not None else rec["tiers"].get(key)


def _hypothesis_cell(item):
    h = item["hypothesis"]
    if item["kind"] == "interval":
        return "%.1f–%.1f %s" % (h["low"], h["high"], h["unit"])
    if h.get("distribution"):
        parts = [lv + " " + ("%.1f" % h["distribution"][lv]) + "%" for lv in item["levels"]]
        return "；".join(parts)
    if h.get("default"):
        return "默认=" + str(h["default"]) + "（无分布假设）"
    return "无默认、无分布假设"


def _compute_item(item, records, cfg):
    key = item["key"]
    n_all = len(records)
    hyp = item["hypothesis"]
    out = {
        "key": key,
        "name": item["name"],
        "kind": item["kind"],
        "source": item["source"],
        "evidence": item["evidence"],
        "hypothesis": _hypothesis_cell(item),
        "missing": True,
        "gate": "RED" if cfg.gate_missing else "GREEN",
        "code": "MISSING_ITEM" if cfg.gate_missing else "",
        "observation": "（缺项）",
        "direction": "不可比（缺项）",
        "magnitude": "—",
        "n": 0,
        "details": {},
    }

    if item["kind"] == "rarity_flag" and key == "low_fat_high_muscle_rarity":
        fat_item = next(i for i in cfg.baseline["items"] if i["key"] == "body_fat_tier")
        mus_item = next(i for i in cfg.baseline["items"] if i["key"] == "muscle_tier")
        pairs = [
            (effective_value(r, "body_fat_tier"), effective_value(r, "muscle_tier"))
            for r in records
        ]
        pairs = [(f, m) for f, m in pairs if f is not None and m is not None]
        n = len(pairs)
        out["n"] = n
        if n == 0:
            return out
        low_fat = "低"
        high_muscle = "多"
        lfh = sum(1 for f, m in pairs if f == low_fat and m == high_muscle)
        pct = _pct(lfh, n)
        out["missing"] = False
        out["gate"] = "GREEN"
        out["code"] = ""
        out["observation"] = "低脂高肌 %d/%d = %.1f%%" % (lfh, n, pct)
        out["details"] = {"lfh_count": lfh, "pairs": n, "pct": pct}
        if pct >= cfg.rarity_review_threshold_pct:
            out["direction"] = "高于少见提议阈值（提议重新评估，非定论）"
            out["magnitude"] = "+%.1f pp 相对 %.1f%% 提议阈值" % (
                round(pct - cfg.rarity_review_threshold_pct, 1),
                cfg.rarity_review_threshold_pct,
            )
        else:
            out["direction"] = "未触提议阈值"
            out["magnitude"] = "%.1f pp vs %.1f%% 提议阈值" % (
                round(pct - cfg.rarity_review_threshold_pct, 1),
                cfg.rarity_review_threshold_pct,
            )
        return out

    vals = [effective_value(r, key) for r in records]
    valid = [v for v in vals if v is not None]
    n = len(valid)
    out["n"] = n
    if n == 0:
        return out
    out["missing"] = False
    out["gate"] = "GREEN"
    out["code"] = ""

    if item["kind"] == "interval":
        lows = [v[0] for v in valid]
        highs = [v[1] for v in valid]
        med_low = _median(lows)
        med_high = _median(highs)
        lo, hi = hyp["low"], hyp["high"]
        covered = sum(1 for v in valid if v[0] >= lo and v[1] <= hi)
        outside_lo = sum(1 for v in valid if v[0] < lo)
        outside_hi = sum(1 for v in valid if v[1] > hi)
        d_lo = round(med_low - lo, 1)
        d_hi = round(med_high - hi, 1)
        out["observation"] = "中位区间 %.1f–%.1f %s；覆盖率 %.1f%%（%d/%d）" % (
            med_low, med_high, hyp["unit"], _pct(covered, n), covered, n
        )
        if outside_lo == 0 and outside_hi == 0 and abs(d_lo) <= DELTA_EPSILON_PP and abs(d_hi) <= DELTA_EPSILON_PP:
            direction = "一致"
        elif outside_lo > 0 and outside_hi == 0:
            direction = "下界越界（偏宽/偏小）"
        elif outside_hi > 0 and outside_lo == 0:
            direction = "上界越界（偏宽/偏大）"
        elif outside_lo > 0 and outside_hi > 0:
            direction = "双侧越界（偏宽）"
        elif d_lo > DELTA_EPSILON_PP and d_hi > DELTA_EPSILON_PP:
            direction = "整体上移"
        elif d_lo < -DELTA_EPSILON_PP and d_hi < -DELTA_EPSILON_PP:
            direction = "整体下移"
        else:
            direction = "区间位置偏移"
        out["direction"] = direction
        out["magnitude"] = "下界 %+.1f %s／上界 %+.1f %s；越界下 %d／上 %d" % (
            d_lo, hyp["unit"], d_hi, hyp["unit"], outside_lo, outside_hi
        )
        out["details"] = {
            "median_low": med_low, "median_high": med_high,
            "coverage_pct": _pct(covered, n), "outside_low": outside_lo,
            "outside_high": outside_hi, "delta_low": d_lo, "delta_high": d_hi,
        }
        return out

    counts = {lv: sum(1 for v in valid if v == lv) for lv in item["levels"]}
    obs_pct = {lv: _pct(counts[lv], n) for lv in item["levels"]}
    obs_text = "；".join(lv + " " + ("%.1f" % obs_pct[lv]) + "%" for lv in item["levels"])
    agree = sum(1 for r in records if r["self_rating"]["agree"] and effective_value(r, key) is not None)
    out["observation"] = obs_text + "（自评认同 %d/%d）" % (agree, n)

    dist = hyp.get("distribution")
    if dist:
        deltas = {lv: round(obs_pct[lv] - dist[lv], 1) for lv in item["levels"]}
        top = max(item["levels"], key=lambda lv: abs(deltas[lv]))
        delta = deltas[top]
        out["direction"] = top + " " + _direction(delta)
        out["magnitude"] = "%+.1f pp（%s：假设 %.1f%% → 观测 %.1f%%）" % (
            delta, top, dist[top], obs_pct[top]
        )
        out["details"] = {"counts": counts, "obs_pct": obs_pct, "hyp_pct": dist,
                          "delta_pp": deltas, "top_deviation": top}
    else:
        default = hyp.get("default")
        top_count = max(counts.values())
        top_levels = [lv for lv in item["levels"] if counts[lv] == top_count]
        tie = len(top_levels) > 1
        top = top_levels[0]
        if default is None:
            out["direction"] = "无默认假设；观测并列最高频=" + "/".join(top_levels) if tie else "无默认假设；观测最高频=" + top
            out["magnitude"] = "最高频 %.1f%%（不设假设分布，仅记录）" % obs_pct[top]
        elif tie and default in top_levels:
            out["direction"] = "默认档与最高频并列"
            out["magnitude"] = "默认档「%s」与 %s 同为 %d 条（%.1f%%）" % (
                default, "/".join(top_levels), top_count, obs_pct[default]
            )
        elif top == default:
            out["direction"] = "默认档仍为最高频"
            out["magnitude"] = "默认档「%s」占比 %.1f%%" % (default, obs_pct[default])
        else:
            out["direction"] = "最高频偏离默认档（%s → %s）" % (default, top)
            out["magnitude"] = "默认档 %.1f%%；最高频 %s %.1f%%" % (
                obs_pct.get(default, 0.0), top, obs_pct[top]
            )
        out["details"] = {"counts": counts, "obs_pct": obs_pct, "default": default,
                          "top_level": top, "tie": tie}
    return out


def _suggestions(rows, records, n, sufficient, cfg):
    out = []
    if n == 0:
        out.append({
            "target": "全部基线项",
            "action": "先按样本协议采本人自拍样本（建议 ≥30 条），再跑对账；本轮不改任何默认/切点/定义",
            "basis": "0 条真实样本，真实校准 NOT_RUN",
            "sufficient": False,
            "requires_new_ticket": True,
            "applied": False,
        })
        return out
    for row in rows:
        item = next(i for i in cfg.baseline["items"] if i["key"] == row["key"])
        targets = "／".join(item.get("suggestionTargets", []))
        if row["missing"]:
            out.append({
                "target": targets,
                "action": "补采该项档位/区间样本；缺项在本次对账中判红，不据空缺提议改动",
                "basis": row["name"] + " 有效观测 0 条",
                "sufficient": sufficient,
                "requires_new_ticket": True,
                "applied": False,
            })
            continue
        if not sufficient:
            continue
        d = row["details"]
        if row["kind"] == "interval":
            if d["outside_low"] + d["outside_high"] > 0:
                out.append({
                    "target": targets,
                    "action": "提议另立单重审示例区间上下界（本轮不挪切点、不改 891 口径）",
                    "basis": row["name"] + " " + row["direction"] + "；" + row["magnitude"],
                    "sufficient": True,
                    "requires_new_ticket": True,
                    "applied": False,
                })
        elif row["key"] == "low_fat_high_muscle_rarity":
            if d["pct"] >= cfg.rarity_review_threshold_pct:
                out.append({
                    "target": targets,
                    "action": "提议把「低脂高肌少见」降级为「常见/一般」并另立单修订 815 判据；本轮不改 815 一行",
                    "basis": "低脂高肌观测 %.1f%% ≥ 提议阈值 %.1f%%（n=%d，单人样本仅作线索）" % (
                        d["pct"], cfg.rarity_review_threshold_pct, row["n"]
                    ),
                    "sufficient": True,
                    "requires_new_ticket": True,
                    "applied": False,
                })
        elif "delta_pp" in d:
            top = d["top_deviation"]
            if abs(d["delta_pp"][top]) >= DEFAULT_DEVIATION_REVIEW_PCT:
                out.append({
                    "target": targets,
                    "action": "提议另立单复核 %s 的假设分布权重（本轮不改假设表）" % row["name"],
                    "basis": "%s %s；%s" % (top, _direction(d["delta_pp"][top]), row["magnitude"]),
                    "sufficient": True,
                    "requires_new_ticket": True,
                    "applied": False,
                })
        elif "default" in d and d["default"] is not None:
            if d["top_level"] != d["default"] and not d["tie"]:
                out.append({
                    "target": targets,
                    "action": "提议另立单重评默认档「%s」→ 观测最高频「%s」（本轮不改默认）" % (
                        d["default"], d["top_level"]
                    ),
                    "basis": row["name"] + " " + row["magnitude"],
                    "sufficient": True,
                    "requires_new_ticket": True,
                    "applied": False,
                })
    return out


def _error_report(records, n):
    src_counts = {s: sum(1 for r in records if s in r["error_sources"]) for s in ERROR_SOURCES}
    cm = [r["capture_meta"] for r in records]
    bias = {
        "single_person_repeat": n > 1,
        "distinct_lens": len(set(c["lens"] for c in cm)),
        "distinct_lighting": len(set(c["lighting"] for c in cm)),
        "distinct_session": len(set(c["session_id"] for c in cm)),
        "angle_counts": {a: sum(1 for c in cm if c["angle"] == a) for a in ANGLES},
        "distance_counts": {a: sum(1 for c in cm if c["distance_band"] == a) for a in DISTANCE_BANDS},
        "occlusion_counts": {a: sum(1 for c in cm if c["occlusion"] == a) for a in OCCLUSIONS},
        "reference_counts": {a: sum(1 for c in cm if c["reference_scale"] == a) for a in REFERENCE_SCALES},
    }
    return {
        "n": n,
        "error_sources_disclosure": src_counts,
        "sample_bias": bias,
        "notes": [
            "镜头畸变／拍摄距离／被摄角度／衣物遮挡／无参照物：891 ErrorSource 五项，逐条必披露。",
            "样本偏倚：本协议样本全部为同一授权本人自拍，n>1 即为单人多样本，不能外推到人群分布。",
            "同镜头／同一光照／同一会话集中度高时，档位稳定只说明采集条件一致，不代表跨条件稳健。",
            "样本自评可改：以 overrides 为观测优先值，原始抽取值与自评认同率同时记录。",
        ],
    }


def compute_report(records, baseline, cfg=None):
    cfg = cfg or Config(baseline)
    n = len(records)
    sufficient = n >= cfg.minimum_for_conclusion
    rows = [_compute_item(it, records, cfg) for it in baseline["items"]]
    missing_rows = [r["key"] for r in rows if r["missing"]]
    if n == 0:
        calibration_status = "NOT_RUN"
    else:
        calibration_status = "RUN" if sufficient else "RUN_INSUFFICIENT"
    result = {
        "protocol": PROTOCOL,
        "calibration_status": calibration_status,
        "n": n,
        "minimum_for_conclusion": cfg.minimum_for_conclusion,
        "sufficient": sufficient,
        "insufficient_label": cfg.insufficient_label if not sufficient else "",
        "missing_items": missing_rows,
        "gate": "RED" if (missing_rows and cfg.gate_missing) else "GREEN",
        "rows": rows,
        "suggestions": _suggestions(rows, records, n, sufficient, cfg),
        "error_report": _error_report(records, n),
        "baseline_sha256": sha256_file(BASELINE_FILE),
        "default_value_modified": False,
    }
    result["table_sha256"] = sha256_text("\n".join(render_body(result, cfg)))
    return result


def render_body(rep, cfg=None):
    """对账表正文（不含指纹行）；指纹由正文逐字节计算，避免自引用。"""
    cfg = cfg or Config(load_baseline())
    lines = []
    lines.append("# 893 视觉输入现实校准 · 分布对账表")
    lines.append("")
    lines.append("- 协议：" + PROTOCOL + "｜真实校准状态：**" + rep["calibration_status"] + "**")
    lines.append("- 有效样本数 n = " + str(rep["n"]) + "；结论下限 = " + str(rep["minimum_for_conclusion"]))
    if not rep["sufficient"]:
        lines.append("- **" + cfg.insufficient_label + "**（不得作为定论）")
    lines.append("- 缺项判红：" + ("RED" if rep["gate"] == "RED" else "GREEN")
                 + ("（缺项：" + ", ".join(rep["missing_items"]) + "）" if rep["missing_items"] else "（无缺项）"))
    lines.append("- 本轮没有改任何档位默认值／切点／定义；纠偏项均为提议，改动须另立单。")
    lines.append("")
    lines.append("## 一、逐项分布对账（假设｜观测＋偏差方向＋幅度＋样本数 n）")
    lines.append("")
    lines.append("| 校准项 | 假设 | 观测 | 偏差方向 | 幅度 | 样本数 n | 缺项判红 | 溯源 |")
    lines.append("|---|---|---|---|---|---|---|---|")
    for r in rep["rows"]:
        src = "；".join(r["source"])
        lines.append("| " + r["name"] + " | " + r["hypothesis"] + " | " + r["observation"]
                     + " | " + r["direction"] + " | " + r["magnitude"] + " | " + str(r["n"])
                     + " | " + r["gate"] + " | " + src + " |")
    lines.append("")
    lines.append("## 二、纠偏建议（只提议，不改默认值／切点／定义）")
    lines.append("")
    if not rep["suggestions"]:
        lines.append("- 无可执行提议（样本量达标且各项未见超出复核阈值的偏差）。")
    else:
        for idx, s in enumerate(rep["suggestions"], 1):
            lines.append("%d. 目标：%s；动作：%s；依据：%s；样本达标：%s；另立单：%s；本轮已应用：%s" % (
                idx, s["target"], s["action"], s["basis"],
                "是" if s["sufficient"] else "否（样本不足）",
                "是" if s["requires_new_ticket"] else "否",
                "是" if s["applied"] else "否",
            ))
    lines.append("")
    lines.append("## 三、误差报告（891 五项＋样本偏倚）")
    lines.append("")
    er = rep["error_report"]
    lines.append("| 抽取误差来源（891 ErrorSource） | 披露条数 |")
    lines.append("|---|---|")
    for k, v in er["error_sources_disclosure"].items():
        lines.append("| " + k + " | " + str(v) + " |")
    lines.append("")
    b = er["sample_bias"]
    lines.append("- 单人多样本（同一本人自拍）：%s" % ("是" if b["single_person_repeat"] else "否"))
    lines.append("- 唯一镜头标签数：%d；唯一光照标签数：%d；唯一会话标签数：%d" % (
        b["distinct_lens"], b["distinct_lighting"], b["distinct_session"]
    ))
    for label, key in (("角度", "angle_counts"), ("距离", "distance_counts"),
                       ("遮挡", "occlusion_counts"), ("参照物", "reference_counts")):
        lines.append("- " + label + "分布：" + "；".join(
            k + " " + str(v) for k, v in b[key].items() if v > 0
        ))
    for note in er["notes"]:
        lines.append("- " + note)
    lines.append("")
    return lines


def render_markdown(rep, cfg=None):
    """确定性渲染：固定列序、固定小数、不注入当前时间；同数据逐字节同表。"""
    cfg = cfg or Config(load_baseline())
    lines = render_body(rep)
    lines.append("## 四、可复算指纹")
    lines.append("")
    lines.append("- 假设基线 sha256：" + rep["baseline_sha256"])
    lines.append("- 对账表正文 sha256：" + (
        sha256_text("\n".join(lines)) if cfg.deterministic_render else "NON_DETERMINISTIC"
    ))
    lines.append("")
    return "\n".join(lines)


# ── 内存合成数据（仅用于自测，绝不落盘、绝不冒充真实观测） ──────────────────

def synth_records(n, baseline, drop_key=None, inject=None):
    """确定性合成合法样本；合成档位按固定序列循环，仅验证工具链正确性。"""
    keys = [it["key"] for it in baseline["items"]]
    by_key = {it["key"]: it for it in baseline["items"]}
    recs = []
    for i in range(n):
        tiers = {}
        for j, k in enumerate(keys):
            if k == drop_key:
                tiers[k] = None
                continue
            it = by_key[k]
            if it["kind"] == "interval":
                tiers[k] = [39.0 + (i % 3), 45.0 + (i % 2)]
            else:
                tiers[k] = it["levels"][(i + j) % len(it["levels"])]
        rec = {
            "sample_id": "S-%04d" % (i + 1),
            "timestamp": "2026-12-25T10:%02d:00+08:00" % (i % 60),
            "protocol": PROTOCOL,
            "declaration": SELF_DECLARATION,
            "refusal_categories": [],
            "allowed_use": "TIER_EXTRACT" if i % 2 == 0 else "SIZE_INFERENCE",
            "inference_kind": "TIER" if i % 2 == 0 else "RANGE",
            "error_sources": list(ERROR_SOURCES[: 1 + (i % 5)]),
            "original_image_stored": False,
            "tiers": tiers,
            "self_rating": {"agree": i % 4 != 0, "overrides": {k: None for k in keys}},
            "capture_meta": {
                "lens": "合成镜头" + str(i % 2),
                "distance_band": DISTANCE_BANDS[i % 4],
                "angle": ANGLES[i % 5],
                "occlusion": OCCLUSIONS[i % 5],
                "reference_scale": REFERENCE_SCALES[i % 3],
                "lighting": "合成光照" + str(i % 3),
                "session_id": "合成会话" + str(i // 10),
            },
        }
        if inject:
            inject(rec, i)
        recs.append(rec)
    return recs


def _records_to_pairs(recs):
    return [("合成第" + str(i + 1) + "条", r) for i, r in enumerate(recs)]


def selftest():
    """合成数据自测：全部在内存完成，含负例与变异咬合；不写任何样本文件。"""
    baseline = load_baseline()
    schema = load_schema()
    cfg = Config(baseline)
    baseline_sha_before = sha256_file(BASELINE_FILE)
    results = []

    def check(name, cond, detail=""):
        results.append((name, bool(cond), detail))
        return bool(cond)

    schema_keys = set(schema["properties"]["tiers"]["properties"])
    check("T00 schema 与基线键一致", schema_keys == {it["key"] for it in baseline["items"]})

    # T1 确定性：同批合成数据跑两次得逐字节同一张表
    r36a = compute_report(synth_records(36, baseline), baseline, cfg)
    r36b = compute_report(synth_records(36, baseline), baseline, cfg)
    t1 = check("T1 同批数据两次同表", render_markdown(r36a, cfg) == render_markdown(r36b, cfg)
               and r36a["table_sha256"] == r36b["table_sha256"])

    # T2 空样本：NOT_RUN + 全项缺项判红 + 样本不足
    r0 = compute_report([], baseline, cfg)
    t2 = check("T2 空样本 NOT_RUN/全缺项红/样本不足",
               r0["calibration_status"] == "NOT_RUN"
               and len(r0["missing_items"]) == len(baseline["items"])
               and r0["gate"] == "RED" and not r0["sufficient"])

    # T3/T4 样本量下限
    r29 = compute_report(synth_records(29, baseline), baseline, cfg)
    r30 = compute_report(synth_records(30, baseline), baseline, cfg)
    t3 = check("T3 n=29 标样本不足", not r29["sufficient"] and cfg.insufficient_label in render_markdown(r29, cfg))
    t4 = check("T4 n=30 达标可谈结论", r30["sufficient"] and cfg.insufficient_label not in render_markdown(r30, cfg))

    # T5 缺项判红（只红被抽掉的项）
    rdrop = compute_report(synth_records(36, baseline, drop_key="corona_sulcus"), baseline, cfg)
    t5 = check("T5 缺项判红定位唯一", rdrop["missing_items"] == ["corona_sulcus"]
               and next(x for x in rdrop["rows"] if x["key"] == "corona_sulcus")["gate"] == "RED")

    # T6 原图拒收（禁止字段与路径/扩展名）
    def bad_image_field(rec, i):
        if i == 0:
            rec["image_path"] = "C:/tmp/selfie.jpg"
    def bad_image_text(rec, i):
        if i == 0:
            rec["capture_meta"]["lens"] = "selfie.png"
    _, e6a = validate_records(_records_to_pairs(synth_records(5, baseline, inject=bad_image_field)), baseline, cfg)
    _, e6b = validate_records(_records_to_pairs(synth_records(5, baseline, inject=bad_image_text)), baseline, cfg)
    t6 = check("T6 原图字段/路径/扩展名拒收",
               any(e[1] == "ORIGINAL_IMAGE_FORBIDDEN" for e in e6a)
               and any(e[1] == "ORIGINAL_IMAGE_FORBIDDEN" for e in e6b))

    # T7 声明/拒绝/点值/误差来源负例
    def bad_decl(rec, i):
        if i == 0:
            rec["declaration"] = "CONSENT"
    def bad_refusal(rec, i):
        if i == 0:
            rec["refusal_categories"] = ["MINOR"]
    def bad_point(rec, i):
        if i == 0:
            rec["inference_kind"] = "POINT"
    def bad_err(rec, i):
        if i == 0:
            rec["error_sources"] = []
    bad_codes = []
    for fn in (bad_decl, bad_refusal, bad_point, bad_err):
        _, errs = validate_records(_records_to_pairs(synth_records(5, baseline, inject=fn)), baseline, cfg)
        bad_codes.append({e[1] for e in errs})
    t7 = check("T7 声明/拒绝/点值/误差四项负例",
               "DECLARATION_REQUIRED" in bad_codes[0]
               and "REFUSAL_PRESENT" in bad_codes[1]
               and "BAD_INFERENCE_KIND" in bad_codes[2]
               and "BAD_ERROR_SOURCES" in bad_codes[3])

    # T8 偏差方向与幅度精确核对（已知分布 60/25/15 vs 假设 42/33/25）
    known = synth_records(30, baseline)
    for i, rec in enumerate(known):
        rec["tiers"]["corona_sulcus"] = (
            "冠沟明显" if i < 18 else ("冠沟适中" if i < 25 else "冠沟平缓")
        )
    known_ok, known_errs = validate_records(_records_to_pairs(known), baseline, cfg)
    rk = compute_report(known_ok, baseline, cfg)
    crow = next(x for x in rk["rows"] if x["key"] == "corona_sulcus")
    d = crow["details"]["delta_pp"]
    t8 = check("T8 偏差方向/幅度精确",
               not known_errs
               and d == {"冠沟明显": 18.0, "冠沟适中": -9.7, "冠沟平缓": -8.3}
               and "冠沟明显 上升" in crow["direction"]
               and "+18.0 pp" in crow["magnitude"])

    # T9 建议可执行且只提议；基线文件 sha 不变
    sug = r36a["suggestions"]
    t9 = check("T9 建议可执行/只提议/基线未改",
               bool(sug)
               and all(s["target"] and s["action"] and s["requires_new_ticket"] and not s["applied"] for s in sug)
               and sha256_file(BASELINE_FILE) == baseline_sha_before
               and r36a["default_value_modified"] is False)

    # T10 误差报告含 891 五项＋偏倚统计
    er = r36a["error_report"]
    t10 = check("T10 误差五项与偏倚统计",
               set(er["error_sources_disclosure"]) == set(ERROR_SOURCES)
               and er["sample_bias"]["distinct_lens"] == 2
               and er["sample_bias"]["distinct_lighting"] == 3
               and er["sample_bias"]["single_person_repeat"] is True)

    # T11 离线无网络、无图像解码
    src = Path(__file__).read_text(encoding="utf-8")
    no_net = all(("import " + m) not in src for m in ("socket", "urllib", "requests", "http.client", "PIL", "cv2"))
    t11 = check("T11 离线无网络无图像库", no_net)

    # T13 工具目录无图片/特征库落盘（只读扫描文件名，不打开任何图像）
    img_exts = (".png", ".jpg", ".jpeg", ".webp", ".gif", ".bmp", ".heic", ".tiff")
    feats = [p.name for p in HERE.iterdir()
             if p.is_file() and (p.name.lower().endswith(img_exts)
                                 or "feature" in p.name.lower() or "embed" in p.name.lower())]
    t13 = check("T13 无图片/特征库落盘", not feats, str(feats))

    # T14 少见降级提议可执行路径（合成 24/36 低脂高肌；只提议不改 815）
    rare = synth_records(36, baseline)
    for i, rec in enumerate(rare):
        if i < 24:
            rec["tiers"]["body_fat_tier"] = "低"
            rec["tiers"]["muscle_tier"] = "多"
    rare_ok, rare_errs = validate_records(_records_to_pairs(rare), baseline, cfg)
    rr = compute_report(rare_ok, baseline, cfg)
    sug_text = " ".join(s["action"] + s["basis"] for s in rr["suggestions"])
    t14 = check("T14 少见降级提议可执行且只提议",
                not rare_errs and "降级" in sug_text and "815" in sug_text
                and rr["default_value_modified"] is False
                and sha256_file(BASELINE_FILE) == baseline_sha_before)

    # T15 真实日期时间校验矩阵：形状 + 日历/时区标准库解析，负例一律 BAD_TIMESTAMP
    def with_timestamp(ts):
        def inject(rec, i):
            if i == 0:
                rec["timestamp"] = ts
        return inject

    ts_valid = (
        "2026-12-25T10:00:00+08:00",
        "2026-12-25T10:00:00.123Z",
        "2026-12-25T10:00:00.123456789-05:30",
        "2024-02-29T23:59:59Z",
        "2000-02-29T00:00:00+00:00",
        "2026-12-25T00:00:00-23:59",
    )
    ts_invalid = (
        "2026-13-01T25:61:61+99:99",
        "2026-02-29T10:00:00+08:00",
        "1900-02-29T10:00:00Z",
        "2026-04-31T10:00:00Z",
        "2026-06-31T10:00:00Z",
        "2026-09-31T10:00:00Z",
        "2026-11-31T10:00:00Z",
        "2026-12-25T24:00:00+08:00",
        "2026-12-25T10:60:00+08:00",
        "2026-12-25T10:00:60+08:00",
        "2026-12-25T10:00:00+08:60",
        "2026-12-25T10:00:00+24:00",
        "2026-12-25T10:00:00+99:99",
        "2026-12-25T10:00:00",
        "2026-12-25T10:00:00+08",
        "2026-12-25T10:00:00+08:00\n",
        "2026-12-25T10:00:00Z\n",
    )

    def _ts_errors(ts):
        return validate_records(
            _records_to_pairs(synth_records(1, baseline, inject=with_timestamp(ts))), baseline, cfg
        )[1]

    ts_ok = all(not _ts_errors(ts) for ts in ts_valid)
    ts_bad = all(any(e[1] == "BAD_TIMESTAMP" for e in _ts_errors(ts)) for ts in ts_invalid)
    t15 = check("T15 真实日期时间矩阵（闰年/小数秒/Z/偏移正例，非法日历与偏移负例）",
                ts_ok and ts_bad, "正例 %d 条、负例 %d 条" % (len(ts_valid), len(ts_invalid)))

    # T16 session_id 上限：Schema 与 Python 同一常量 32，32 通过 / 33 拒绝
    def with_session_id(sid):
        def inject(rec, i):
            if i == 0:
                rec["capture_meta"]["session_id"] = sid
        return inject

    cm_props = schema["properties"]["capture_meta"]["properties"]
    sid_schema_max = cm_props["session_id"].get("maxLength")
    schema_aligned = (sid_schema_max == CAPTURE_SHORT_LABEL_MAX_LEN
                      and all(cm_props[k].get("maxLength") == CAPTURE_SHORT_LABEL_MAX_LEN
                              for k in ("lens", "lighting", "session_id")))

    def _sid_errors(sid):
        return validate_records(
            _records_to_pairs(synth_records(1, baseline, inject=with_session_id(sid))), baseline, cfg
        )[1]

    e32 = _sid_errors("s" * CAPTURE_SHORT_LABEL_MAX_LEN)
    e33 = _sid_errors("s" * (CAPTURE_SHORT_LABEL_MAX_LEN + 1))
    t16 = check("T16 session_id 上限 Schema/Python 一致 32 通过 33 拒绝",
                schema_aligned and not e32 and any(e[1] == "CAPTURE_META_INCOMPLETE" for e in e33),
                "schema=%s python=%d" % (sid_schema_max, CAPTURE_SHORT_LABEL_MAX_LEN))

    # T17 区间有限数矩阵：合法有限区间通过；反向/相等/±Infinity/NaN/bool/非数字均拒绝
    INTERVAL_KEY = "shoulder_width_interval_cm"

    def _interval_errors(value, in_overrides=False):
        recs = synth_records(1, baseline)
        if in_overrides:
            recs[0]["self_rating"]["overrides"][INTERVAL_KEY] = value
        else:
            recs[0]["tiers"][INTERVAL_KEY] = value
        try:
            return validate_records(_records_to_pairs(recs), baseline, cfg)[1]
        except Exception as exc:  # 自测须把崩溃记成失败，而不是中断整个 selftest
            return [("合成第1条", "SELFTEST_EXCEPTION", repr(exc))]

    interval_valid = (
        [39.0, 45.0],
        [40, 44],
        [-10.5, -2.0],
        [1e300, 1e308],
    )
    interval_invalid = (
        [45.0, 39.0],
        [40.0, 40.0],
        [float("inf"), 45.0],
        [40.0, float("inf")],
        [float("-inf"), 45.0],
        [40.0, float("-inf")],
        [float("nan"), 45.0],
        [40.0, float("nan")],
        [True, 45.0],
        [40.0, False],
        ["40", 44],
        [40, "44"],
        [None, 44],
        42,
        [40],
        [40, 44, 45],
        "40-44",
    )
    iv_valid_ok = all(not _interval_errors(v) for v in interval_valid)
    iv_bad_hits = []
    for v in interval_invalid:
        errs = _interval_errors(v)
        iv_bad_hits.append(any(
            loc == "合成第1条" and code == "BAD_TIER_VALUE" and INTERVAL_KEY in detail
            for loc, code, detail in errs
        ))
    eq_errs = _interval_errors([40.0, 40.0])
    eq_point_ok = any(e[1] == "POINT_VALUE_FORBIDDEN" for e in eq_errs)
    ov_errs = _interval_errors([40.0, float("inf")], in_overrides=True)
    ov_bad_ok = any(
        loc == "合成第1条" and code == "BAD_OVERRIDE_VALUE" and INTERVAL_KEY in detail
        for loc, code, detail in ov_errs
    )
    t17 = check("T17 区间有限数矩阵（有限通过／反向相等／±Infinity/NaN/bool/非数字拒绝）",
                iv_valid_ok and all(iv_bad_hits) and eq_point_ok and ov_bad_ok,
                "正例 %d 条、负例 %d 条＋overrides 1 条" % (len(interval_valid), len(interval_invalid)))

    # T18 JSONL 读入路径：NaN/Infinity/-Infinity 字面量 fail-closed；1e400 溢出由区间校验拒绝
    good_rec = synth_records(1, baseline)[0]
    good_line = json.dumps(good_rec, ensure_ascii=False)
    needle = "[39.0, 45.0]"
    parsed_recs, parsed_errs = parse_samples_text(good_line + "\n", baseline, cfg)
    parse_good_ok = needle in good_line and len(parsed_recs) == 1 and not parsed_errs
    literal_hits = []
    for token, repl in (
        ("Infinity", "[39.0, Infinity]"),
        ("-Infinity", "[39.0, -Infinity]"),
        ("NaN", "[NaN, 45.0]"),
    ):
        recs_p, errs_p = parse_samples_text(good_line.replace(needle, repl) + "\n", baseline, cfg)
        literal_hits.append(
            not recs_p and len(errs_p) == 1
            and errs_p[0][0] == "第1行" and errs_p[0][1] == "NON_FINITE_NUMBER"
            and token in errs_p[0][2]
        )
    overflow_hits = []
    for repl in ("[39.0, 1e400]", "[-1e400, 45.0]"):
        recs_p, errs_p = parse_samples_text(good_line.replace(needle, repl) + "\n", baseline, cfg)
        overflow_hits.append(
            not recs_p and any(
                loc == "第1行" and code == "BAD_TIER_VALUE" and INTERVAL_KEY in detail
                for loc, code, detail in errs_p
            )
        )
    t18 = check("T18 JSONL 读入路径拒绝 NaN/Infinity 字面量与 1e400 溢出",
                parse_good_ok and all(literal_hits) and all(overflow_hits),
                "合法 1 条、字面量 3 条、溢出 2 条")

    # T12 变异自证（4 刀内存变异，核具体哪条自测断言被咬住）
    def mutate_and_test(name, cfg_mut, expected_fail):
        passed = []
        for label, cond, _ in results:
            if label == expected_fail:
                passed.append(cond)
        # 用变异配置重算对应断言
        if expected_fail == "T3 n=29 标样本不足":
            r = compute_report(synth_records(29, baseline), baseline, cfg_mut)
            hit = r["sufficient"]
        elif expected_fail == "T5 缺项判红定位唯一":
            r = compute_report(synth_records(36, baseline, drop_key="corona_sulcus"), baseline, cfg_mut)
            hit = r["gate"] != "RED"
        elif expected_fail == "T1 同批数据两次同表":
            md = render_markdown(r36a, cfg_mut)
            hit = ("NON_DETERMINISTIC" in md)
        elif expected_fail == "T6 原图字段/路径/扩展名拒收":
            _, errs = validate_records(
                _records_to_pairs(synth_records(5, baseline, inject=bad_image_field)), baseline, cfg_mut
            )
            hit = not any(e[1] == "ORIGINAL_IMAGE_FORBIDDEN" for e in errs)
        else:
            hit = False
        check(name, hit and bool(passed and all(passed)), "变异咬住预期断言 " + expected_fail)

    cfg_v1 = Config(baseline); cfg_v1.minimum_for_conclusion = 1
    cfg_v2 = Config(baseline); cfg_v2.gate_missing = False
    cfg_v3 = Config(baseline); cfg_v3.deterministic_render = False
    cfg_v4 = Config(baseline); cfg_v4.check_original_image = False
    mutate_and_test("V1 样本下限变异咬住 T3", cfg_v1, "T3 n=29 标样本不足")
    mutate_and_test("V2 缺项判红变异咬住 T5", cfg_v2, "T5 缺项判红定位唯一")
    mutate_and_test("V3 确定性渲染变异咬住 T1", cfg_v3, "T1 同批数据两次同表")
    mutate_and_test("V4 原图拦截变异咬住 T6", cfg_v4, "T6 原图字段/路径/扩展名拒收")

    return results


def main(argv=None):
    ap = argparse.ArgumentParser(description="893 视觉输入现实校准 · 离线可复算工具链")
    sub = ap.add_subparsers(dest="cmd", required=True)
    sub.add_parser("init", help="生成空样本模板（已存在则不覆盖）")
    p_val = sub.add_parser("validate", help="校验样本 JSONL")
    p_val.add_argument("samples", nargs="?", default=str(EMPTY_SAMPLES_FILE))
    p_rep = sub.add_parser("report", help="生成分布对账表")
    p_rep.add_argument("samples", nargs="?", default=str(EMPTY_SAMPLES_FILE))
    p_rep.add_argument("--out-md", default=None)
    p_rep.add_argument("--out-json", default=None)
    sub.add_parser("selftest", help="合成数据自测（全内存，不落盘）")

    args = ap.parse_args(argv)
    baseline = load_baseline()

    if args.cmd == "init":
        if EMPTY_SAMPLES_FILE.exists():
            print("空样本模板已存在，未覆盖：" + str(EMPTY_SAMPLES_FILE))
        else:
            EMPTY_SAMPLES_FILE.write_text("", encoding="utf-8")
            print("已生成空样本模板：" + str(EMPTY_SAMPLES_FILE))
        return 0

    if args.cmd == "selftest":
        results = selftest()
        for name, ok, detail in results:
            print(("PASS " if ok else "FAIL ") + name + ((" · " + detail) if detail else ""))
        passed = sum(1 for _, ok, _ in results if ok)
        print("SELFTEST %d/%d PASS" % (passed, len(results)))
        return 0 if passed == len(results) else 1

    text = Path(args.samples).read_text(encoding="utf-8")
    records, errors = parse_samples_text(text, baseline)
    if errors:
        print("VALIDATE RED：%d 条错误" % len(errors))
        for loc, code, detail in errors[:50]:
            print("  " + loc + " [" + code + "] " + detail)
        return 2
    if args.cmd == "validate":
        print("VALIDATE GREEN：%d 条样本，0 错误" % len(records))
        return 0

    rep = compute_report(records, baseline)
    md = render_markdown(rep)
    if args.out_md:
        Path(args.out_md).write_text(md, encoding="utf-8")
    if args.out_json:
        Path(args.out_json).write_text(json.dumps(rep, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(md)
    return 0


if __name__ == "__main__":
    sys.exit(main())
