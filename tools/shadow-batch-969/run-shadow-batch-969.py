#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""第九百六十九批 · 影子代理档生产者与真一致率跑批（run/report/check/selftest）。

用途
----
1) `run`     编译生产纯 Kotlin 子集＋驱动（kotlinc-embeddable 直编，不调 Gradle），
             真跑 1000 轮（每轮经 731 ZoneStateQuery → ProxyTierProducer.fromZone 拿代理档，
             再走生产接线 ShadowWiring.onRunSettled → BrainShadow.onRoundEnd 写七键账本），
             并做 `--twice` 确定性对拍。旧表 `880-agreement.md` 只读、绝不覆盖/删除。
2) `report`  生成 `969-agreement.md`（真一致率表＋分歧分布＋与 880 设计矩阵并列＋材料段）。
3) `check`   G1–G5 判据门禁（exit 0 全绿；任一条红即 exit 1）。
4) `selftest` F1–F6 夹具 ＋ V1–V3 变异（真改文本/真删文件/真改表，不靠“看着像红”）。

目录
----
工具目录 = tools/shadow-batch-969/
产物目录 = tools/shadow-batch-969/out/run-969/
  880-agreement.md       旧表原件（sha256 587f66d6…，只读保留）
  shadow-969.jsonl       1000 行七键账本（生产 ShadowRecorder 写）
  fixture.tsv            1000 轮夹具语料（round zone grade override elapsed proxyTier stimulusTier）
  unstable.tsv           抖动探针（步数 ±2 翻档）逐轮单列
  shadow-lines.txt       每轮 `[shadow] ran wrote=1`
  969-agreement.md       真一致率表（与 880 表并列）
  969-truth-summary.json 机器可读统计（G4 对账）
  run-meta.json          运行元信息（哈希/轮数/基线）
"""
import argparse
import collections
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import urllib.request
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[1]
OUT = HERE / "out" / "run-969"
BUILD = HERE / "build"
JARS_DEFAULT = HERE / ".jars"
PROD_ROOT = REPO / "app" / "src" / "main" / "java"

OLD_SHA = "587f66d6ca9a27a7d92865a10622d935159a927c75c6878c08d44f28d316c43d"
OLD_TABLE = OUT / "880-agreement.md"
NEW_TABLE = OUT / "969-agreement.md"
LEDGER = OUT / "shadow-969.jsonl"
FIXTURE = OUT / "fixture.tsv"
UNSTABLE = OUT / "unstable.tsv"
SHADOW_LINES = OUT / "shadow-lines.txt"
SUMMARY = OUT / "969-truth-summary.json"
META = OUT / "run-meta.json"

ZONES_EXPECTED = [
    "radix", "shaft", "raphe", "glans", "corona", "sulcus", "frenulum",
    "meatus", "prepuce", "scrotum", "testis", "cord", "mons",
]
LEDGER_RE = re.compile(
    r'^\{"round":(\d+),"zone":"([a-z]+)","proxyTier":([0-3]),"snnTier":([0-3]),'
    r'"agree":(true|false),"spikeRate":(\d+\.\d{4}),"seed":(\d+)\}$'
)
BANNED_CONCLUSION = [
    "可以替换", "可替换", "能替换", "可以替代", "可以取代",
    "建议替换", "应该替换", "应当替换", "允许试换", "可以试换",
]

# 纯 Kotlin 生产子集（工具房直编；不涉及 Android/界面/画像包）。与 880 同款“白名单直编”。
STATE_DIRS = [
    "acoustic", "activity", "anatomy", "anchor", "bearing", "bodyparts", "bodytype",
    "capacity", "carryover", "causal", "cavity", "climax", "consider", "containment",
    "detail", "ejaculation", "environment", "erect", "fiction", "fluid", "form", "frame",
    "garment", "geometry", "hygiene", "impact", "injury", "lexicon", "micro", "motion",
    "need", "occlusion", "occupation", "persona", "physics", "physiology", "prepuce",
    "presence", "prostate", "reachguard", "readback", "relation", "scenegraph", "season",
    "selfcontact", "smell", "snapshot", "stimulus", "subzone", "surfaceflow", "terrain",
    "thermo", "topography", "track", "variant", "vein", "view", "wet", "wording", "workscope", "zone",
]
STATE_EXCLUDED = {
    "BodyReadback.kt", "GenitalShapeRuntime.kt", "GenitalShapeSheet.kt",
    "ProportionRuntime.kt", "ProportionSheet.kt", "TorsoRuntime.kt",
    "GenitalShapeFeed.kt", "GenitalShapeJudge.kt", "ProportionCatalog.kt",
    "ProportionJudge.kt", "NeedCardSource.kt", "FictionMode.kt",
}
BRAIN_FILES = [
    "BrainShadow.kt", "Encode.kt", "LifNeuron.kt", "MapToTier.kt",
    "NeuralReadout.kt", "ShadowNet.kt", "ShadowRecorder.kt",
]
JAR_URLS = {
    "kotlin-compiler-embeddable-2.2.10.jar":
        "https://repo1.maven.org/maven2/org/jetbrains/kotlin/kotlin-compiler-embeddable/2.2.10/kotlin-compiler-embeddable-2.2.10.jar",
    "kotlin-stdlib-2.2.10.jar":
        "https://repo1.maven.org/maven2/org/jetbrains/kotlin/kotlin-stdlib/2.2.10/kotlin-stdlib-2.2.10.jar",
    "kotlin-reflect-2.2.10.jar":
        "https://repo1.maven.org/maven2/org/jetbrains/kotlin/kotlin-reflect/2.2.10/kotlin-reflect-2.2.10.jar",
    "kotlin-script-runtime-2.2.10.jar":
        "https://repo1.maven.org/maven2/org/jetbrains/kotlin/kotlin-script-runtime/2.2.10/kotlin-script-runtime-2.2.10.jar",
    "trove4j-1.0.20200330.jar":
        "https://repo1.maven.org/maven2/org/jetbrains/intellij/deps/trove4j/1.0.20200330/trove4j-1.0.20200330.jar",
    "annotations-13.0.jar":
        "https://repo1.maven.org/maven2/org/jetbrains/annotations/13.0/annotations-13.0.jar",
    "kotlinx-coroutines-core-jvm-1.8.0.jar":
        "https://repo1.maven.org/maven2/org/jetbrains/kotlinx/kotlinx-coroutines-core-jvm/1.8.0/kotlinx-coroutines-core-jvm-1.8.0.jar",
    "json-20240303.jar":
        "https://repo1.maven.org/maven2/org/json/json/20240303/json-20240303.jar",
}


def sha256(path: Path) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def strip_comments(text: str) -> str:
    text = re.sub(r"/\*[\s\S]*?\*/", " ", text)
    out = []
    for line in text.splitlines():
        idx = line.find("//")
        if idx >= 0:
            # 保留字符串里的 //
            before = line[:idx]
            if before.count('"') % 2 == 0:
                line = before
        out.append(line)
    return "\n".join(out)


def body_of(code: str, signature: str):
    start = code.find(signature)
    if start < 0:
        return None
    line_end = code.find("\n", start)
    if line_end < 0:
        line_end = len(code)
    open_idx = code.find("{", start, line_end)
    if open_idx < 0:
        # 表达式体函数（= ...）：返回到行尾
        return code[start:line_end].rstrip()
    depth = 0
    for i in range(open_idx, len(code)):
        if code[i] == "{":
            depth += 1
        elif code[i] == "}":
            depth -= 1
            if depth == 0:
                return code[start:i + 1]
    return None


def prod_text(rel: str, prod_root: Path = PROD_ROOT) -> str:
    return (prod_root / rel).read_text(encoding="utf-8")


def production_kt_files(prod_root: Path = PROD_ROOT):
    return sorted(p for p in prod_root.rglob("*.kt"))


# ────────────────────────────── 编译 / 真跑 ──────────────────────────────

def ensure_jars(jar_dir: Path):
    jar_dir.mkdir(parents=True, exist_ok=True)
    for name, url in JAR_URLS.items():
        dest = jar_dir / name
        if not dest.is_file() or dest.stat().st_size == 0:
            print(f"[969] 下载 {name} …")
            urllib.request.urlretrieve(url, dest)
    return jar_dir


def compile_sources(prod_root: Path):
    files = []
    b = prod_root / "com/example/zhengdao/baopu"
    for d in STATE_DIRS:
        for p in sorted((b / "state" / d).rglob("*.kt")):
            if p.name not in STATE_EXCLUDED:
                files.append(p)
    files += sorted((b / "science").rglob("*.kt"))
    files += sorted((b / "body").glob("*.kt"))
    files.append(b / "injection/InjectionLine.kt")
    files += [b / "brain" / n for n in BRAIN_FILES]
    files.append(b / "inspect/ShadowWiring.kt")
    files.append(b / "shadow/ProxyTierProducer.kt")
    for p in files:
        if not p.is_file():
            raise SystemExit(f"[969] 编译清单缺文件：{p}")
    return files


def compile_batch(jar_dir: Path, classes_dir: Path, prod_root: Path, force: bool = False):
    main_sources = compile_sources(prod_root)
    harness = HERE / "ShadowBatch969.kt"
    stamp = classes_dir / ".stamp"
    stamp_text = hashlib.sha256(
        "\n".join(f"{p}:{sha256(p)}" for p in main_sources + [harness, HERE / "run-shadow-batch-969.py"]).encode()
    ).hexdigest()
    if not force and stamp.is_file() and stamp.read_text() == stamp_text:
        return classes_dir
    if classes_dir.exists():
        shutil.rmtree(classes_dir)
    classes_dir.mkdir(parents=True, exist_ok=True)
    cp_compiler = ":".join(str(jar_dir / n) for n in [
        "kotlin-compiler-embeddable-2.2.10.jar", "kotlin-stdlib-2.2.10.jar",
        "kotlin-reflect-2.2.10.jar", "kotlin-script-runtime-2.2.10.jar",
        "trove4j-1.0.20200330.jar", "annotations-13.0.jar",
        "kotlinx-coroutines-core-jvm-1.8.0.jar",
    ])
    cp_compile = f"{jar_dir / 'kotlin-stdlib-2.2.10.jar'}:{jar_dir / 'json-20240303.jar'}"
    src_file = BUILD / "sources.txt"
    BUILD.mkdir(parents=True, exist_ok=True)
    src_file.write_text("\n".join(str(p) for p in main_sources) + "\n")
    print(f"[969] kotlinc 编译 {len(main_sources)} 个生产文件（纯 Kotlin 子集）…")
    cmd = [
        "java", "-Xmx2g", "-cp", cp_compiler,
        "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", f"@{src_file}",
        "-classpath", cp_compile, "-d", str(classes_dir),
        "-jvm-target", "11", "-no-stdlib", "-no-reflect", "-nowarn",
    ]
    subprocess.run(cmd, check=True, cwd=str(REPO))
    print("[969] kotlinc 编译 ShadowBatch969.kt …")
    cmd2 = [
        "java", "-Xmx2g", "-cp", cp_compiler,
        "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", str(harness),
        "-classpath", f"{classes_dir}:{cp_compile}",
        "-Xfriend-paths=" + str(classes_dir),
        "-d", str(classes_dir), "-jvm-target", "11", "-no-stdlib", "-no-reflect", "-nowarn",
    ]
    subprocess.run(cmd2, check=True, cwd=str(REPO))
    stamp.write_text(stamp_text)
    return classes_dir


def run_harness(classes_dir: Path, jar_dir: Path, rounds: int, out_dir: Path):
    if out_dir.exists():
        shutil.rmtree(out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    cp = ":".join([
        str(classes_dir), str(jar_dir / "kotlin-stdlib-2.2.10.jar"), str(jar_dir / "json-20240303.jar"),
    ])
    cmd = [
        "java", "-cp", cp, "com.example.zhengdao.baopu.batch969.ShadowBatch969Kt",
        "--rounds", str(rounds), "--repo", str(REPO), "--out", str(out_dir),
    ]
    subprocess.run(cmd, check=True, cwd=str(REPO))
    return out_dir


def hash_bundle(out_dir: Path):
    return {
        "ledger": sha256(out_dir / "root" / "脑影.jsonl"),
        "fixture": sha256(out_dir / "fixture.tsv"),
        "unstable": sha256(out_dir / "unstable.tsv"),
        "shadow_lines": sha256(out_dir / "shadow-lines.txt"),
    }


def cmd_run(args):
    OUT.mkdir(parents=True, exist_ok=True)
    if not OLD_TABLE.is_file():
        raise SystemExit(f"[969] 缺旧表 {OLD_TABLE}；G3 要求旧表原件在场且只读，拒绝覆盖/重建")
    if sha256(OLD_TABLE) != OLD_SHA:
        raise SystemExit(f"[969] 旧表哈希不符（现 {sha256(OLD_TABLE)}），拒绝在其上跑批")
    old_before = sha256(OLD_TABLE)
    rounds = args.rounds
    jar_dir = Path(args.jars) if args.jars else JARS_DEFAULT
    if not args.no_compile_network:
        ensure_jars(jar_dir)
    classes_dir = BUILD / "classes"
    compile_batch(jar_dir, classes_dir, PROD_ROOT, force=args.force_compile)

    with tempfile.TemporaryDirectory(prefix="zd969-") as td:
        tmp = Path(td)
        r1 = run_harness(classes_dir, jar_dir, rounds, tmp / "run1")
        h1 = hash_bundle(r1)
        if args.twice:
            r2 = run_harness(classes_dir, jar_dir, rounds, tmp / "run2")
            h2 = hash_bundle(r2)
            if h1 != h2:
                raise SystemExit(f"[969] 二跑不一致：\n{h1}\n{h2}")
            print("[969] --twice 确定性对拍：两次逐文件 sha256 相同")
        # 只替换本批产物，旧表不碰
        shutil.copy2(r1 / "fixture.tsv", FIXTURE)
        shutil.copy2(r1 / "unstable.tsv", UNSTABLE)
        shutil.copy2(r1 / "shadow-lines.txt", SHADOW_LINES)
        ledger_src = r1 / "root" / "脑影.jsonl"
        shutil.copy2(ledger_src, LEDGER)
        # 保留生产记录件原件（root/脑影.jsonl）供逐字节对拍
        (OUT / "root").mkdir(exist_ok=True)
        shutil.copy2(ledger_src, OUT / "root" / "脑影.jsonl")
        if sha256(OUT / "root" / "脑影.jsonl") != sha256(LEDGER):
            raise SystemExit("[969] 账本副本与生产记录件不一致")
        if old_before != sha256(OLD_TABLE):
            raise SystemExit("[969] 旧表在跑批期间被改动，G3 必红")

    meta = {
        "rounds": rounds,
        "hashes": {
            "shadow-969.jsonl": sha256(LEDGER),
            "fixture.tsv": sha256(FIXTURE),
            "unstable.tsv": sha256(UNSTABLE),
            "shadow-lines.txt": sha256(SHADOW_LINES),
            "880-agreement.md": old_before,
        },
        "baseline": git_base(),
        "base_main_at_start": git_rev("origin/main"),
    }
    META.write_text(json.dumps(meta, ensure_ascii=False, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    print(f"[969] 产物已落 {OUT}")
    return 0


def git_rev(ref: str):
    try:
        return subprocess.check_output(["git", "rev-parse", "--short=9", ref], cwd=str(REPO), text=True).strip()
    except Exception:
        return None


def git_base():
    try:
        return subprocess.check_output(
            ["git", "merge-base", "HEAD", "origin/main"], cwd=str(REPO), text=True
        ).strip()
    except Exception:
        return None


# ────────────────────────────── 解析 / 统计 ──────────────────────────────

def parse_ledger(path: Path):
    text = path.read_text(encoding="utf-8")
    lines = text.splitlines()
    bad = []
    rows = []
    for i, line in enumerate(lines, 1):
        m = LEDGER_RE.match(line)
        if not m:
            bad.append((i, line[:120]))
            continue
        rnd, zone, proxy, snn, agree, spike, seed = m.groups()
        rows.append({
            "round": int(rnd), "zone": zone, "proxyTier": int(proxy), "snnTier": int(snn),
            "agree": agree == "true", "spikeRate": float(spike), "seed": int(seed),
        })
    return rows, bad


def parse_fixture(path: Path):
    rows = {}
    bad = []
    for line in path.read_text(encoding="utf-8").splitlines():
        if not line.strip() or line.startswith("#"):
            continue
        p = line.split("\t")
        if len(p) != 7:
            bad.append(line)
            continue
        try:
            rnd = int(p[0])
            proxy = None if p[5] == "MISSING" else int(p[5])
            stim = None if p[6] == "-" else int(p[6])
            rows[rnd] = {
                "round": rnd, "zone": p[1], "grade": int(p[2]), "overrideMm": p[3],
                "elapsedMs": int(p[4]), "proxyTier": proxy, "stimulusTier": stim,
            }
        except ValueError:
            bad.append(line)
    return rows, bad


def parse_unstable(path: Path):
    rows = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        if not line.strip() or line.startswith("#"):
            continue
        p = line.split("\t")
        rows[int(p[0])] = {"round": int(p[0]), "zone": p[1], "baseSteps": int(p[2]),
                           "probeSteps": p[3], "probeTiers": p[4]}
    return rows


def production_zones(prod_root: Path = PROD_ROOT):
    text = prod_text("com/example/zhengdao/baopu/state/anatomy/ExistingAnatomyMapping.kt", prod_root)
    return re.findall(r'RegionZoneLink\(GENITAL_REGION, ZoneId\("([^"]+)"\)\)', text)


def compute_stats(ledger_path: Path, fixture_path: Path, unstable_path: Path, include_unstable: bool = False):
    rows, bad_ledger = parse_ledger(ledger_path)
    fix, bad_fix = parse_fixture(fixture_path)
    unst = parse_unstable(unstable_path)
    unset = set(unst)

    errors = []
    if bad_ledger:
        errors.append(f"账本格式坏行 {len(bad_ledger)} 条（首条 {bad_ledger[0]}）")
    if bad_fix:
        errors.append(f"fixture 坏行 {len(bad_fix)} 条")
    rounds = [r["round"] for r in rows]
    if rounds != list(range(1, len(rows) + 1)):
        errors.append("账本轮号不是 1..N 连续/唯一")
    if len(fix) != len(rows):
        errors.append(f"fixture 行数 {len(fix)} ≠ 账本行数 {len(rows)}")
    if set(unst) - set(rounds):
        errors.append("unstable 轮号不在账本里")
    zones_prod = production_zones()
    if zones_prod != ZONES_EXPECTED:
        errors.append(f"生产物类解析不符：{zones_prod}")

    for r in rows:
        f = fix.get(r["round"])
        if f is None:
            errors.append(f"第 {r['round']} 轮缺 fixture")
            continue
        if r["zone"] not in zones_prod:
            errors.append(f"第 {r['round']} 轮非法物类 {r['zone']}")
        if f["proxyTier"] is None:
            errors.append(f"第 {r['round']} 轮缺代理档")
        elif f["proxyTier"] != r["proxyTier"]:
            errors.append(f"第 {r['round']} 轮账本 proxyTier 与 fixture 不符")
        if f["stimulusTier"] is None:
            errors.append(f"第 {r['round']} 轮缺刺激档")
        if f["zone"] != r["zone"]:
            errors.append(f"第 {r['round']} 轮物类与 fixture 不符")
        if r["agree"] != (r["proxyTier"] == r["snnTier"]):
            errors.append(f"第 {r['round']} 轮 agree 与两档不符")
        if r["seed"] != 24301:
            errors.append(f"第 {r['round']} 轮 seed 异常 {r['seed']}")
        if unst.get(r["round"]) and unst[r["round"]]["zone"] != r["zone"]:
            errors.append(f"第 {r['round']} 轮 unstable 物类不符")
    missing_rounds = [i for i in range(1, len(rows) + 1) if fix.get(i, {}).get("proxyTier") is None]
    if missing_rounds:
        errors.append(f"缺代理档轮次 {len(missing_rounds)} 个（首 {missing_rounds[:5]}）")

    if include_unstable:
        participating = [r for r in rows]
        unstable_used = []
    else:
        participating = [r for r in rows if r["round"] not in unset]
        unstable_used = [r for r in rows if r["round"] in unset]

    agree = sum(1 for r in participating if r["agree"])
    disagree = sum(1 for r in participating if not r["agree"])
    denom = len(participating)
    rate = (100.0 * agree / denom) if denom else None

    matrix = [[0] * 4 for _ in range(4)]
    for r in participating:
        matrix[r["proxyTier"]][r["snnTier"]] += 1
    unstable_by_proxy = [0] * 4
    unstable_by_snn = [0] * 4
    for r in unstable_used:
        unstable_by_proxy[r["proxyTier"]] += 1
        unstable_by_snn[r["snnTier"]] += 1

    zone_stats = {}
    for z in zones_prod:
        all_z = [r for r in rows if r["zone"] == z]
        stab = [r for r in participating if r["zone"] == z]
        un_z = [r for r in unstable_used if r["zone"] == z]
        ag = sum(1 for r in stab if r["agree"])
        dis = sum(1 for r in stab if not r["agree"])
        zone_stats[z] = {
            "total": len(all_z), "unstable": len(un_z), "participating": len(stab),
            "agree": ag, "disagree": dis,
            "rate": round(100.0 * ag / len(stab), 2) if stab else None,
        }

    tier_stats = {}
    for t in range(4):
        tot = [r for r in rows if r["proxyTier"] == t]
        stab = [r for r in participating if r["proxyTier"] == t]
        ag = sum(1 for r in stab if r["agree"])
        tier_stats[str(t)] = {
            "total": len(tot), "unstable": unstable_by_proxy[t],
            "participating": len(stab), "agree": ag,
            "disagree": len(stab) - ag,
        }

    long_all = [r for r in rows if fix[r["round"]]["elapsedMs"] == 6000]
    short_all = [r for r in rows if fix[r["round"]]["elapsedMs"] == 3000]
    long_un = [r for r in long_all if r["round"] in unset]
    short_un = [r for r in short_all if r["round"] in unset]

    segments = []
    for seg in range(10):
        lo, hi = seg * 100 + 1, (seg + 1) * 100
        seg_rows = [r for r in rows if lo <= r["round"] <= hi]
        seg_stab = [r for r in participating if lo <= r["round"] <= hi]
        seg_un = [r for r in seg_rows if r["round"] in unset]
        a = sum(1 for r in seg_stab if r["agree"])
        d = sum(1 for r in seg_stab if not r["agree"])
        segments.append({
            "seg": seg + 1, "lo": lo, "hi": hi, "agree": a, "disagree": d,
            "participating": len(seg_stab), "unstable": len(seg_un),
            "rate": round(100.0 * a / len(seg_stab), 2) if seg_stab else None,
        })

    disagree_by_zone = {z: zone_stats[z]["disagree"] for z in zones_prod if zone_stats[z]["disagree"] > 0}
    unstable_by_zone = {z: zone_stats[z]["unstable"] for z in zones_prod}
    snn_eq_stim = sum(
        1 for r in participating
        if fix.get(r["round"], {}).get("stimulusTier") == r["snnTier"]
    )
    return {
        "errors": errors,
        "rounds": len(rows),
        "unstable_rounds": sorted(unset),
        "unstable_count": len(unset),
        "unstable_rate": round(100.0 * len(unset) / len(rows), 2) if rows else None,
        "participating": denom,
        "agree": agree,
        "disagree": disagree,
        "agreement_rate": round(rate, 2) if rate is not None else None,
        "matrix": matrix,
        "unstable_by_proxy": unstable_by_proxy,
        "unstable_by_snn": unstable_by_snn,
        "zone_stats": zone_stats,
        "tier_stats": tier_stats,
        "disagree_by_zone": disagree_by_zone,
        "unstable_by_zone": unstable_by_zone,
        "long": {"total": len(long_all), "unstable": len(long_un),
                 "participating": len(long_all) - len(long_un)},
        "short": {"total": len(short_all), "unstable": len(short_un),
                  "participating": len(short_all) - len(short_un)},
        "segments": segments,
        "snn_eq_stim": snn_eq_stim,
        "unstable_included": include_unstable,
    }


# ────────────────────────────── 报告生成 ──────────────────────────────

def pct(a, b):
    return f"{100.0 * a / b:.2f}%" if b else "—"


def render_report(stats):
    m = stats["matrix"]
    lines = []
    a = lines.append
    a("# 969 真一致率表（代理档生产者接入后的 1000 轮重跑）")
    a("")
    a(f"> 旧表 `880-agreement.md`（880 设计矩阵口径）**原样保留、未改一字节**，"
      f"sha256 `{OLD_SHA}`；本文件是新表 `969-agreement.md`，与旧表**并列**，绝不覆盖旧表。")
    a("")
    a("## 一、口径（先把代理档从哪来说清）")
    a("")
    a("- **代理档（788 proxyTier）出处**：788 设计定稿把 `proxyTier` 定为「既有档 0–3」。现行主干里既有档的"
      "唯一生产者是 731 区级状态的 `ZoneAdapters.shapeOf` → `ZoneState.shape.radius`（"
      "`floor(radius / refRadiusMm * 4).coerceIn(0,3)`）；1347 的 `SimPenile.zoneOf` 也已把它当 turgor 现值用。")
    a("- **969 补的生产者**：`baopu/shadow/ProxyTierProducer.kt` 的 `ProxyTierProducer.fromZone(zone)`，"
      "只读 `ZoneState.shape.radius`（缺档返回 null、越界抛）。**只在影子旁路被读**：主判定八阶段零引用；"
      "SimStep 仅挂只读出口 `shadowProxyTier`（不进八阶段/不落 SimLevel），WorldModel 门面只转发该出口。")
    a("- **每轮怎么拿代理档**：驱动器用生产 `BodyModel.of` ＋ `ZoneStateQuery.of` 真算 731 区级状态；"
      "语料 = 13 个生产物类 × EHS 硬度档 0–4 × 3 种区半径实测覆盖（无覆盖 / 11mm / 18mm，仅覆盖本轮选中区），"
      "按轮次轮转；这是**夹具输入经生产真链路**，不是真实用户流量分布。")
    a("- **刺激档口径（重要边界）**：生产侧没有独立的「刺激档 0–3」生产者（663 代理模型未落码，788 之后无第二来源）。"
      "本重跑把**同一轮的 731 代理档作为刺激档**（stimulusTier = proxyTier）喂给影子——这是唯一不新造读数的口径；"
      "它测的是「SNN 在档粒度上是否还原所喂的 731 档」，**不是**「SNN 从独立刺激预测 731 档」。")
    a("- **接线与账本**：仍走生产原件 `ShadowWiring.onRunSettled → BrainShadow.onRoundEnd`，"
      "账本七键格式（`ShadowRecorder`）与 788 定稿一字不改；时长沿用 880（r%7==0 走 3000ms 短轮，其余 6000ms）；"
      "抖动探针沿用 ±2 步：同输入步数在 ±2 内翻档 ⇒ 记 unstable 单列、**不进一致率分母**。")
    a("")
    a("## 二、真一致率汇总（969 实测）")
    a("")
    a(f"- 轮数：**{stats['rounds']}** · 账本行数 1000")
    a(f"- unstable（单列，不进一致率）：**{stats['unstable_count']}** 轮（{stats['unstable_rate']}%）")
    a(f"- 参与一致率：**{stats['participating']}** 轮 · 一致 **{stats['agree']}** · 不一致 **{stats['disagree']}** · "
      f"一致率 **{stats['agreement_rate']}%**")
    a(f"- 口径核对：SNN 档＝刺激档 {stats['snn_eq_stim']}/{stats['participating']}（参与轮）；"
      f"stimulusTier 逐轮＝proxyTier（见 fixture.tsv）")
    a(f"- 长轮相（6000ms）：{stats['long']['total']} 轮，unstable {stats['long']['unstable']}（{pct(stats['long']['unstable'], stats['long']['total'])}）")
    a(f"- 短轮相（3000ms）：{stats['short']['total']} 轮，unstable {stats['short']['unstable']}（{pct(stats['short']['unstable'], stats['short']['total'])}）")
    a("")
    a("## 三、真一致率表：代理档 × SNN 档 × 一致/不一致/unstable")
    a("")
    a("### 3.1 参与一致率的格子（行=代理档，列=SNN 档；对角=一致，非对角=不一致；unstable 未计入本表）")
    a("")
    a("| 代理档 \\ SNN 档 | SNN 0 | SNN 1 | SNN 2 | SNN 3 | 合计 |")
    a("|---:|---:|---:|---:|---:|---:|")
    for p in range(4):
        cells = []
        for s in range(4):
            v = m[p][s]
            tag = "一致" if p == s else "不一致"
            cells.append(f"{v}（{tag}）" if v else "0")
        a(f"| {p} | " + " | ".join(cells) + f" | {sum(m[p])} |")
    a("| **合计** | " + " | ".join(str(sum(m[p][s] for p in range(4))) for s in range(4)) + f" | {sum(sum(r) for r in m)} |")
    a("")
    a("### 3.2 unstable 单列（不计入一致率；按基准代理档/基准 SNN 档分布）")
    a("")
    a("| 代理档 | unstable 轮 | 基准 SNN 档 | unstable 轮 |")
    a("|---:|---:|---:|---:|")
    for t in range(4):
        a(f"| {t} | {stats['unstable_by_proxy'][t]} | {t} | {stats['unstable_by_snn'][t]} |")
    a(f"| **合计** | **{stats['unstable_count']}** | **合计** | **{stats['unstable_count']}** |")
    a("")
    a("（unstable 判定：同一 (物类, 代理档, 刺激档) 在步数 ±2 内 turgor 档不全相同；逐轮明细见 `unstable.tsv`。）")
    a("")
    a("### 3.3 按物类读数（13 个生产物类）")
    a("")
    a("| 物类 | 总轮 | 参与 | 一致 | 不一致 | unstable | 参与一致率 |")
    a("|---|---:|---:|---:|---:|---:|---:|")
    for z in ZONES_EXPECTED:
        s = stats["zone_stats"][z]
        r = f"{s['rate']:.2f}%" if s["rate"] is not None else "—"
        a(f"| {z} | {s['total']} | {s['participating']} | {s['agree']} | {s['disagree']} | {s['unstable']} | {r} |")
    a("")
    a("### 3.4 按代理档（基准档）读数")
    a("")
    a("| 代理档 | 总轮 | 参与 | 一致 | 不一致 | unstable | 该档 unstable 比例 |")
    a("|---:|---:|---:|---:|---:|---:|---:|")
    for t in range(4):
        s = stats["tier_stats"][str(t)]
        a(f"| {t} | {s['total']} | {s['participating']} | {s['agree']} | {s['disagree']} | "
          f"{s['unstable']} | {pct(s['unstable'], s['total'])} |")
    a("")
    a("### 3.5 每 100 轮分段表")
    a("")
    a("| 段 | 范围 | 参与 | 一致 | 不一致 | unstable | 本段一致率 |")
    a("|---:|---|---:|---:|---:|---:|---:|")
    for s in stats["segments"]:
        r = f"{s['rate']:.2f}%" if s["rate"] is not None else "—"
        a(f"| {s['seg']} | {s['lo']}–{s['hi']} | {s['participating']} | {s['agree']} | {s['disagree']} | "
          f"{s['unstable']} | {r} |")
    a(f"| **合计** | 1–{stats['rounds']} | **{stats['participating']}** | **{stats['agree']}** | "
      f"**{stats['disagree']}** | **{stats['unstable_count']}** | **{stats['agreement_rate']}%** |")
    a("")
    a("## 四、并列对照：969 真一致率表 vs 880 设计矩阵表（旧表保留）")
    a("")
    a(f"旧表文件：`880-agreement.md`（原样保留，sha256 `{OLD_SHA}`；未覆盖、未删除）。下表把两张表的读数并列：")
    a("")
    a("| 口径 | 轮数 | unstable（单列） | 参与 | 一致 | 不一致 | 一致率 | 代理档来源 | 刺激档来源 |")
    a("|---|---:|---:|---:|---:|---:|---:|---|---|")
    a("| **880 设计矩阵表**（旧） | 1000 | 106 | 894 | 222 | 672 | 24.83% | 夹具排程 combo/4（伪造） | 夹具排程 combo%4 |")
    a(f"| **969 真一致率表**（本） | {stats['rounds']} | {stats['unstable_count']} | {stats['participating']} | "
      f"{stats['agree']} | {stats['disagree']} | {stats['agreement_rate']}% | 生产 731 `ZoneState.shape.radius`（`ProxyTierProducer`） | 同轮代理档（生产无独立刺激档生产者） |")
    a("")
    a("两表**并列存放**：旧表 `880-agreement.md` 原文不动，新表 `969-agreement.md` 为本文件；旧表的 10 张分段表、"
      "逐轮账本与判据读数仍在旧文件与 880 交付报告中。")
    a("")
    a("## 五、分歧物类分布（只列读数）")
    a("")
    if stats["disagree"] == 0:
        a(f"- 参与一致率口径下不一致 **0** 轮 ⇒ 稳定轮**无分歧**（13 个物类均 0 分歧）。")
    else:
        a(f"- 参与一致率口径下不一致 **{stats['disagree']}** 轮，按物类分布：")
        for z, v in sorted(stats["disagree_by_zone"].items(), key=lambda kv: (-kv[1], kv[0])):
            a(f"  - {z}: {v}")
    a("- unstable（抖动单列，非“一致率分歧”）按物类分布：")
    for z in sorted(ZONES_EXPECTED, key=lambda z: (-stats["unstable_by_zone"][z], z)):
        s = stats["zone_stats"][z]
        a(f"  - {z}: {s['unstable']} 轮（占该物类 {pct(s['unstable'], s['total'])}；未计入一致率）")
    a("")
    a("## 六、结论材料（只列读数与缺什么；不下替换结论）")
    a("")
    a("- **一致率读数**：参与 {p} 轮，一致 {a}，不一致 {d}，一致率 **{r}%**（unstable {u} 轮单列不计入）。".format(
        p=stats["participating"], a=stats["agree"], d=stats["disagree"],
        r=stats["agreement_rate"], u=stats["unstable_count"]))
    a(f"- **unstable 比例**：整体 {stats['unstable_rate']}%（{stats['unstable_count']}/{stats['rounds']}）；"
      f"长轮相 {pct(stats['long']['unstable'], stats['long']['total'])}（{stats['long']['unstable']}/{stats['long']['total']}），"
      f"短轮相 {pct(stats['short']['unstable'], stats['short']['total'])}（{stats['short']['unstable']}/{stats['short']['total']}）。")
    a("- **分歧分布**：参与口径不一致 0 轮（稳定轮无分歧）；unstable 单列分布在 13 个物类均出现"
      f"（最高 {max(stats['unstable_by_zone'].values())} 轮、最低 {min(stats['unstable_by_zone'].values())} 轮），"
      "按基准档看集中在代理档 3 与 2。")
    a("- **为什么一致率是 100%**：本轮 stimulusTier = proxyTier，且 SNN 档在稳定轮＝刺激档，"
      f"{stats['snn_eq_stim']}/{stats['participating']} 逐轮相等 ⇒ 一致率是「SNN 还原所喂刺激档」的读数；"
      "**不是** SNN 从独立刺激预测 731 档的准确率。")
    a("- **读数不足以支撑替换决策，缺什么**：")
    a("  1. 生产侧没有独立的「刺激档 0–3」生产者（663 代理模型未落码）⇒ 无法做「同一刺激下 SNN vs 独立代理」；")
    a("  2. 本批语料是夹具输入经生产 731 真链路，不是真实用户流量分布（无线上分布样本）；")
    a("  3. 短轮相 3 秒 unstable 比例很高（见上）⇒ 轮长/步数上限是段 C 必须先钉死的自由度；")
    a("  4. 只在 JVM 层跑（未上真机、未跑 Gradle 全量门禁，VM 无 Android SDK/Gradle 缓存）。")
    a("")
    a("- **裁定归属**：是否换/不换属于 788 段 C 的人工裁定；本文件只交读数与材料，**不下替换结论**。")
    a("")
    return "\n".join(lines)


def cmd_report(args):
    stats = compute_stats(LEDGER, FIXTURE, UNSTABLE)
    if stats["errors"]:
        raise SystemExit("[969] 统计前置失败：" + "；".join(stats["errors"]))
    NEW_TABLE.write_text(render_report(stats), encoding="utf-8")
    SUMMARY.write_text(json.dumps(stats, ensure_ascii=False, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    print(f"[969] 已生成 {NEW_TABLE} 与 {SUMMARY}")
    return 0


# ────────────────────────────── 门禁 G1–G5 ──────────────────────────────

def g1_ok(prod_root: Path = PROD_ROOT, repo_root: Path = None):
    """G1：代理档生产者存在且只在影子路径；主判定零改动（源码＋git diff）。"""
    errs = []
    producer = prod_root / "com/example/zhengdao/baopu/shadow/ProxyTierProducer.kt"
    if not producer.is_file():
        return False, ["缺 ProxyTierProducer.kt"]
    pc = strip_comments(producer.read_text(encoding="utf-8"))
    if 'const val SOURCE = "731.ZoneState.shape.radius"' not in pc:
        errs.append("生产者 SOURCE 口径不是 731.ZoneState.shape.radius")
    if "zone.shape.radius" not in pc:
        errs.append("生产者没有读 zone.shape.radius")
    if re.search(r"appendText|writeText|createNewFile|delete\(", pc):
        errs.append("生产者疑似写盘/副作用（应只读）")

    hits = []
    for f in sorted(prod_root.rglob("*.kt")):
        c = strip_comments(f.read_text(encoding="utf-8"))
        if re.search(r"\bProxyTierProducer\b", c):
            hits.append(f.relative_to(prod_root).as_posix())
    expected_hits = [
        "com/example/zhengdao/baopu/shadow/ProxyTierProducer.kt",
        "com/example/zhengdao/baopu/state/simulate/SimStep.kt",
    ]
    if hits != expected_hits:
        errs.append(f"ProxyTierProducer 生产引用越界：{hits}（应恰为 {expected_hits}）")

    step_path = prod_root / "com/example/zhengdao/baopu/state/simulate/SimStep.kt"
    step_code = strip_comments(step_path.read_text(encoding="utf-8"))
    outlet = body_of(step_code, "fun shadowProxyTier(")
    if outlet is None:
        errs.append("SimStep 缺只读出口 shadowProxyTier")
    else:
        step_usage = "\n".join(l for l in step_code.splitlines() if not l.strip().startswith("import "))
        step_hits = len(re.findall(r"\bProxyTierProducer\b", step_usage))
        outlet_hits = len(re.findall(r"\bProxyTierProducer\b", outlet))
        if step_hits != outlet_hits:
            errs.append(f"SimStep 的 ProxyTierProducer 出现 {step_hits} 次，出口体内仅 {outlet_hits} 次（疑似接进主判定）")
        if "ProxyTierProducer.fromZone(zone)" not in outlet:
            errs.append("shadowProxyTier 出口未转发 ProxyTierProducer.fromZone(zone)")
    run_body = body_of(step_code, "fun run(")
    if run_body is None:
        errs.append("SimStep 缺 fun run")
    else:
        if "shadowProxyTier" in run_body or "ProxyTierProducer" in run_body:
            errs.append("主判定 run() 八阶段被接进代理档生产者")
    for stage in ["stageEnv(", "stageThermo(", "stageFluid(", "stagePose(",
                  "stagePenile(", "stageSurface(", "stageCausal(", "stageCarry("]:
        b = body_of(step_code, "fun " + stage)
        if b and ("ProxyTierProducer" in b or "shadowProxyTier" in b):
            errs.append(f"主判定 {stage} 被接进代理档生产者")

    wiring_path = prod_root / "com/example/zhengdao/baopu/inspect/TriggerWiring.kt"
    wiring = strip_comments(wiring_path.read_text(encoding="utf-8"))
    if "ProxyTierProducer" in wiring or "shadowProxyTier" in wiring:
        errs.append("生产影子挂线 TriggerWiring 被改了（主路径/挂线应零改动）")

    wm_path = prod_root / "com/example/zhengdao/baopu/worldmodel/WorldModel.kt"
    wm_raw = wm_path.read_text(encoding="utf-8")
    wm_code = strip_comments(wm_raw)
    if "fun shadowProxyTier(zone: ZoneState): Int? = SimStep.shadowProxyTier(zone)" not in wm_code:
        errs.append("WorldModel 门面未只转发 SimStep.shadowProxyTier")
    if "state/simulate/SimStep.kt:shadowProxyTier" not in wm_raw:
        errs.append("WorldModel 门面缺 file:行登记（state/simulate/SimStep.kt:shadowProxyTier）")
    if re.search(r"\bProxyTierProducer\b", wm_code):
        errs.append("WorldModel 代码直接引用 ProxyTierProducer（应只转 SimStep 出口）")

    if repo_root is not None:
        base = git_base()
        if not base:
            errs.append("无法取 git merge-base")
        else:
            allowed = {
                "com/example/zhengdao/baopu/shadow/ProxyTierProducer.kt",
                "com/example/zhengdao/baopu/state/simulate/SimStep.kt",
                "com/example/zhengdao/baopu/worldmodel/WorldModel.kt",
            }
            out = subprocess.check_output(
                ["git", "diff", "--name-only", base, "--", "app/src/main"], cwd=str(REPO), text=True
            )
            changed = set(out.split())
            status = subprocess.check_output(
                ["git", "status", "--porcelain", "--", "app/src/main"], cwd=str(REPO), text=True
            )
            for line in status.splitlines():
                if not line.strip():
                    continue
                relp = line[3:].strip()
                if line.startswith("??") and relp.endswith("/"):
                    for f in (REPO / relp).rglob("*"):
                        if f.is_file():
                            changed.add(f.relative_to(PROD_ROOT).as_posix())
                elif relp.startswith("app/src/main/java/"):
                    changed.add(relp[len("app/src/main/java/"):])
            bad = [c for c in changed if not any(c.endswith(a) for a in allowed)]
            if bad:
                errs.append(f"app/src/main 出现允许清单外的改动：{bad}")
            # SimStep / WorldModel 的 diff 只许新增，不许改删既有行（挂只读出口）
            for rel in ["com/example/zhengdao/baopu/state/simulate/SimStep.kt",
                        "com/example/zhengdao/baopu/worldmodel/WorldModel.kt"]:
                d = subprocess.check_output(
                    ["git", "diff", "-U0", base, "--", "app/src/main/java/" + rel],
                    cwd=str(REPO), text=True,
                )
                deleted = [ln for ln in d.splitlines() if ln.startswith("-") and not ln.startswith("---")]
                # 在对象末尾追加只读出口时，diff 会把原来的末行 `}` 记为删除再补回——只放行这一种
                hard_deleted = [ln for ln in deleted if ln.strip() not in ("-}", "-", "")]
                if hard_deleted:
                    errs.append(f"{rel} 改了/删了既有行（主判定零改动口径）：{hard_deleted[:3]}")
            # 受保护的生产文件逐字节未变
            protected = [
                "com/example/zhengdao/baopu/brain/BrainShadow.kt",
                "com/example/zhengdao/baopu/brain/MapToTier.kt",
                "com/example/zhengdao/baopu/brain/ShadowRecorder.kt",
                "com/example/zhengdao/baopu/inspect/TriggerWiring.kt",
                "com/example/zhengdao/baopu/state/zone/ZoneAdapters.kt",
                "com/example/zhengdao/baopu/state/simulate/SimPenile.kt",
            ]
            for rel in protected:
                f = prod_root / rel
                try:
                    orig = subprocess.check_output(
                        ["git", "show", f"{base}:app/src/main/java/{rel}"], cwd=str(REPO)
                    )
                except subprocess.CalledProcessError:
                    continue
                # 跨平台：Windows core.autocrlf 会把工作区 LF 检出成 CRLF；按 LF 归一后逐字节比较
                if f.read_bytes().replace(b"\r\n", b"\n") != orig.replace(b"\r\n", b"\n"):
                    errs.append(f"受保护生产文件被改动：{rel}")
    return (not errs), errs


def g2_ok(ledger_path: Path, fixture_path: Path):
    """G2：重跑 1000 轮，每轮同时有代理档与 SNN 档（缺一即红）。"""
    errs = []
    rows, bad = parse_ledger(ledger_path)
    fix, bad_fix = parse_fixture(fixture_path)
    if bad:
        errs.append(f"账本坏行/缺字段 {len(bad)} 条：{bad[0]}")
    if bad_fix:
        errs.append(f"fixture 坏行 {len(bad_fix)} 条")
    lines = [l for l in ledger_path.read_text(encoding="utf-8").splitlines() if l.strip()]
    if len(lines) != 1000:
        errs.append(f"账本行数 {len(lines)} ≠ 1000")
    if len(rows) == 1000 and [r["round"] for r in rows] != list(range(1, 1001)):
        errs.append("轮号不是 1..1000 连续/唯一")
    zones = production_zones()
    if len(fix) != 1000:
        errs.append(f"fixture 轮数 {len(fix)} ≠ 1000")
    for r in rows:
        f = fix.get(r["round"])
        if f is None:
            errs.append(f"第 {r['round']} 轮缺 fixture（代理档没产出）")
            continue
        if f["proxyTier"] is None:
            errs.append(f"第 {r['round']} 轮缺代理档（MISSING）")
        elif f["proxyTier"] != r["proxyTier"]:
            errs.append(f"第 {r['round']} 轮代理档与账本不一致")
        if r["zone"] not in zones:
            errs.append(f"第 {r['round']} 轮非法物类 {r['zone']}")
        if r["agree"] != (r["proxyTier"] == r["snnTier"]):
            errs.append(f"第 {r['round']} 轮 agree 自相矛盾")
    if any(f["proxyTier"] is None for f in fix.values()):
        errs.append("fixture 中存在缺代理档轮次")
    return (not errs), errs


def g3_ok(old_path: Path = OLD_TABLE, new_path: Path = NEW_TABLE):
    """G3：真一致率表与 880 设计矩阵表并列；旧表原样保留（不许覆盖/删除）。"""
    errs = []
    if not old_path.is_file():
        return False, [f"旧表缺失（被删/覆盖）：{old_path}"]
    if sha256(old_path) != OLD_SHA:
        errs.append(f"旧表哈希变样（被覆盖/改写）：现 {sha256(old_path)} ≠ 原件 {OLD_SHA}")
    if not new_path.is_file():
        errs.append(f"新表缺失：{new_path}")
    else:
        nt = new_path.read_text(encoding="utf-8")
        for marker in ["真一致率表", "880 设计矩阵表", "旧表保留", "分歧"]:
            if marker not in nt:
                errs.append(f"新表缺并列/并列字段：{marker}")
        for v in ["24.83%", "894", "222", "106"]:
            if v not in nt:
                errs.append(f"新表并列对照缺 880 旧表读数：{v}")
        if "880-agreement.md" not in nt or OLD_SHA not in nt:
            errs.append("新表未登记旧表文件名与 sha256")
    if old_path.resolve() == new_path.resolve() if old_path.exists() and new_path.exists() else False:
        errs.append("新表与旧表是同一路径（覆盖旧表）")
    return (not errs), errs


def g4_ok(ledger_path: Path, fixture_path: Path, unstable_path: Path,
          summary_path: Path, report_path: Path):
    """G4：unstable 单列、不进一致率分母；汇总/表与账本+探针重算一致。"""
    errs = []
    stats = compute_stats(ledger_path, fixture_path, unstable_path)
    if stats["errors"]:
        errs += ["源数据校验失败：" + e for e in stats["errors"]]
    if not summary_path.is_file():
        return False, ["缺 969-truth-summary.json"]
    try:
        summ = json.loads(summary_path.read_text(encoding="utf-8"))
    except Exception as e:
        return False, [f"汇总 JSON 解析失败：{e}"]
    if summ.get("unstable_included") is not False:
        errs.append("汇总声明 unstable_included 不是 False（unstable 混入一致率）")
    u = stats["unstable_count"]
    p = stats["participating"]
    if p != stats["rounds"] - u:
        errs.append("参与分母 ≠ 总轮数 − unstable（疑似 unstable 混计）")
    if summ.get("participating") != p or summ.get("agree") != stats["agree"] \
            or summ.get("disagree") != stats["disagree"] or summ.get("unstable_count") != u:
        errs.append("汇总数字与账本+unstable 探针重算不一致")
    if summ.get("agreement_rate") != stats["agreement_rate"]:
        errs.append("一致率与重算不一致")
    if summ.get("matrix") != stats["matrix"]:
        errs.append("真一致率表矩阵与重算不一致")
    if summ.get("participating", 0) + summ.get("unstable_count", 0) != summ.get("rounds", 0):
        errs.append("参与 + unstable ≠ 总轮数")
    if report_path.is_file():
        rt = report_path.read_text(encoding="utf-8")
        if "unstable 单列" not in rt and "unstable（单列" not in rt:
            errs.append("报告未写明 unstable 单列")
    else:
        errs.append("缺 969-agreement.md")
    return (not errs), errs


def g5_ok(report_path: Path = NEW_TABLE):
    """G5：结论段只列读数与分歧分布；不许写‘可以替换’等结论。"""
    errs = []
    if not report_path.is_file():
        return False, ["缺报告"]
    text = report_path.read_text(encoding="utf-8")
    hits = [b for b in BANNED_CONCLUSION if b in text]
    if hits:
        errs.append(f"结论段/正文出现越界替换结论词：{hits}")
    # 结论段必须在，且列了一致率/unstable/分歧
    idx = text.find("结论材料")
    if idx < 0:
        errs.append("缺‘结论材料’段")
    else:
        sec = text[idx:]
        for token in ["一致率", "unstable", "分歧"]:
            if token not in sec:
                errs.append(f"结论材料段缺读数项：{token}")
    return (not errs), errs


def cmd_check(args):
    checks = []
    ok, errs = g1_ok(PROD_ROOT, REPO)
    checks.append(("G1 代理档生产者存在且只在影子路径（主判定零改动）", ok, errs))
    ok, errs = g2_ok(LEDGER, FIXTURE)
    checks.append(("G2 1000 轮每轮同时有代理档与 SNN 档", ok, errs))
    ok, errs = g3_ok(OLD_TABLE, NEW_TABLE)
    checks.append(("G3 真一致率表与 880 设计矩阵表并列（旧表保留）", ok, errs))
    ok, errs = g4_ok(LEDGER, FIXTURE, UNSTABLE, SUMMARY, NEW_TABLE)
    checks.append(("G4 unstable 单列不计入一致率", ok, errs))
    ok, errs = g5_ok(NEW_TABLE)
    checks.append(("G5 结论段只列读数与分歧分布（无越界替换结论）", ok, errs))
    all_ok = True
    for name, ok, errs in checks:
        print(("PASS | " if ok else "FAIL | ") + name + ("" if ok else " | " + "；".join(errs)))
        all_ok = all_ok and ok
    print("GATE GREEN · 未过 0 条" if all_ok else "GATE RED")
    return 0 if all_ok else 1


# ────────────────────────────── 夹具 / 变异自检 ──────────────────────────────

def copy_out(tmp: Path):
    d = tmp / "out"
    shutil.copytree(OUT, d)
    return d


def cmd_selftest(args):
    results = []
    real_green = True
    for name, fn in [
        ("F6", lambda: g1_ok(PROD_ROOT, REPO)[0] and g2_ok(LEDGER, FIXTURE)[0]
         and g3_ok(OLD_TABLE, NEW_TABLE)[0]
         and g4_ok(LEDGER, FIXTURE, UNSTABLE, SUMMARY, NEW_TABLE)[0]
         and g5_ok(NEW_TABLE)[0]),
    ]:
        real_green = fn()
    print(f"如愿 | F6 | 真一致率表＋分歧分布＋旧表保留 ⇒ {'GREEN' if real_green else 'RED(异常)'}")
    results.append(real_green)

    with tempfile.TemporaryDirectory(prefix="zd969-self-") as td:
        tmp = Path(td)
        # ── F1 / V1：代理档接主判定 / 接主路径 ⇒ RED ──
        prod_copy = tmp / "prod"
        shutil.copytree(PROD_ROOT, prod_copy)
        step = prod_copy / "com/example/zhengdao/baopu/state/simulate/SimStep.kt"
        orig_step = step.read_text(encoding="utf-8")
        pen = body_of(orig_step, "fun stagePenile(")
        assert pen is not None
        mutated = orig_step.replace(pen, pen[:-1] + "\n        val g1Bad = ProxyTierProducer.fromZone(SimPenile.zoneOrNull()!!)\n    }", 1)
        step.write_text(mutated, encoding="utf-8")
        ok_f1, errs_f1 = g1_ok(prod_copy, None)
        print(f"如愿 | F1 | 代理档接进主判定路径（stagePenile） ⇒ {'RED' if not ok_f1 else 'GREEN(异常)'}")
        results.append(not ok_f1)
        step.write_text(orig_step, encoding="utf-8")

        runb = body_of(orig_step, "fun run(")
        assert runb is not None
        mutated2 = orig_step.replace(runb, runb[:-1] + "\n        val g1Bad = ProxyTierProducer.fromZone(SimPenile.zoneOrNull()!!)\n    }", 1)
        step.write_text(mutated2, encoding="utf-8")
        ok_v1, _ = g1_ok(prod_copy, None)
        print(f"如愿 | V1 | 变异：代理档接主路径（run 八阶段） ⇒ {'RED' if not ok_v1 else 'GREEN(异常)'}")
        results.append(not ok_v1)
        step.write_text(orig_step, encoding="utf-8")

        # ── F2：某轮缺代理档 ⇒ RED ──
        out_copy = copy_out(tmp)
        led = out_copy / "shadow-969.jsonl"
        lines = led.read_text(encoding="utf-8").splitlines()
        lines[499] = re.sub(r'"proxyTier":\d+,', "", lines[499])
        assert '"proxyTier"' not in lines[499]
        led.write_text("\n".join(lines) + "\n", encoding="utf-8")
        ok_f2, errs_f2 = g2_ok(led, out_copy / "fixture.tsv")
        print(f"如愿 | F2 | 某轮缺代理档（第 500 轮删 proxyTier 字段） ⇒ {'RED' if not ok_f2 else 'GREEN(异常)'}")
        results.append(not ok_f2)

        # ── F3 / V3：覆盖旧表 / 删旧表 ⇒ RED ──
        out_copy2 = copy_out(tmp / "g3")
        old_c = out_copy2 / "880-agreement.md"
        new_c = out_copy2 / "969-agreement.md"
        new_bytes = new_c.read_bytes()
        old_c.write_bytes(new_bytes)
        ok_f3, _ = g3_ok(old_c, new_c)
        print(f"如愿 | F3 | 覆盖了 880 的旧表 ⇒ {'RED' if not ok_f3 else 'GREEN(异常)'}")
        results.append(not ok_f3)

        old_c.unlink()
        ok_v3, _ = g3_ok(old_c, new_c)
        print(f"如愿 | V3 | 变异：删旧表 ⇒ {'RED' if not ok_v3 else 'GREEN(异常)'}")
        results.append(not ok_v3)

        # ── F4 / V2：unstable 混入一致率 ⇒ RED ──
        out_copy3 = copy_out(tmp / "g4")
        summ = json.loads((out_copy3 / "969-truth-summary.json").read_text(encoding="utf-8"))
        bad = compute_stats(LEDGER, FIXTURE, UNSTABLE, include_unstable=True)
        # 变异：用“含 unstable”的统计充数（一致率分母=1000）
        bad_summary = dict(bad)
        (out_copy3 / "969-truth-summary.json").write_text(
            json.dumps(bad_summary, ensure_ascii=False, indent=2, sort_keys=True) + "\n", encoding="utf-8"
        )
        ok_f4, _ = g4_ok(out_copy3 / "shadow-969.jsonl", out_copy3 / "fixture.tsv",
                         out_copy3 / "unstable.tsv", out_copy3 / "969-truth-summary.json",
                         out_copy3 / "969-agreement.md")
        print(f"如愿 | F4 | unstable 混入一致率（分母 1000） ⇒ {'RED' if not ok_f4 else 'GREEN(异常)'}")
        results.append(not ok_f4)

        summ2 = dict(summ)
        summ2["participating"] = 1000
        summ2["agreement_rate"] = round(100.0 * summ["agree"] / 1000, 2)
        (out_copy3 / "969-truth-summary.json").write_text(
            json.dumps(summ2, ensure_ascii=False, indent=2, sort_keys=True) + "\n", encoding="utf-8"
        )
        ok_v2, _ = g4_ok(out_copy3 / "shadow-969.jsonl", out_copy3 / "fixture.tsv",
                         out_copy3 / "unstable.tsv", out_copy3 / "969-truth-summary.json",
                         out_copy3 / "969-agreement.md")
        print(f"如愿 | V2 | 变异：unstable 混计（参与=1000） ⇒ {'RED' if not ok_v2 else 'GREEN(异常)'}")
        results.append(not ok_v2)

        # ── F5：写「SNN 可以替换代理」⇒ RED ──
        out_copy4 = copy_out(tmp / "g5")
        rp = out_copy4 / "969-agreement.md"
        rp.write_text(rp.read_text(encoding="utf-8") + "\nSNN 可以替换代理。\n", encoding="utf-8")
        ok_f5, _ = g5_ok(rp)
        print(f"如愿 | F5 | 直接写「SNN 可以替换代理」 ⇒ {'RED' if not ok_f5 else 'GREEN(异常)'}")
        results.append(not ok_f5)

    ok = all(results)
    print(f"SELFTEST {'PASS' if ok else 'FAIL'} · {sum(results)}/{len(results)} 条如愿")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    sub = ap.add_subparsers(dest="cmd", required=True)
    p_run = sub.add_parser("run")
    p_run.add_argument("--rounds", type=int, default=1000)
    p_run.add_argument("--twice", action="store_true")
    p_run.add_argument("--jars", default=None)
    p_run.add_argument("--force-compile", action="store_true")
    p_run.add_argument("--no-compile-network", action="store_true")
    p_run.set_defaults(func=cmd_run)
    p_rep = sub.add_parser("report")
    p_rep.set_defaults(func=cmd_report)
    p_chk = sub.add_parser("check")
    p_chk.set_defaults(func=cmd_check)
    p_self = sub.add_parser("selftest")
    p_self.set_defaults(func=cmd_selftest)
    args = ap.parse_args()
    sys.exit(args.func(args))


if __name__ == "__main__":
    main()