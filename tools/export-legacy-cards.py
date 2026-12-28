#!/usr/bin/env python3
# -*- coding: utf-8 -*-
r"""export-legacy-cards.py —— S10-B 制卡下线后的旧卡只读导出工具（1485 重派）。

用法
    python tools/export-legacy-cards.py --workspace <旧工作区根> --out <导出目录（须在工作区外且为空/不存在）>
    python tools/export-legacy-cards.py --workspace <旧工作区根> --out <导出目录> --include <自定义成品目录或文件> [--include ...]
    python tools/export-legacy-cards.py --selftest

导出范围（只读源文件，绝不写入、改名或删除源工作区任何字节）
  1. 许愿 CARD 账行：`<工作区>/许愿/_流水线.jsonl` 中 `"product":"CARD"` 的原始行内容字节
     （行内字节原样、新文件统一 LF 行尾，抽到 `<out>/ledger/card-rows.jsonl`，不改写原账文件；正常行由 App 的
     WishLedger.readAll 继续读出，不在这里重复导出正文）。
  2. 许愿卡片草稿：`<工作区>/许愿/<wishId>/草稿/母档.json` 与回滚改名件 `母档.json.deleted-*`
     （逐字节复制到 `<out>/drafts/<wishId>/`；其他草稿如 `草稿卡.md` 不混进来）。
  3. 默认成品目录：`<工作区>/成品/**` 全部文件逐字节复制到 `<out>/products/`。
     注意：旧 `card_build` 支持自定义 `out_dir`，旧 `card_export` 支持任意 `out` 路径，
     这类非默认落点用 `--include` 显式指定。
  4. 酒馆 PNG 卡：扫描工作区（跳过 `.git`/`.gradle`/`build`/`node_modules`）里的 `.png`，
     只挑含 `chara` 或 `ccv3` `tEXt` 块的 PNG：
     - 原始 PNG 若尚未在 products/extra 中复制过，复制一份到 `<out>/png-files/`；
     - 把 `tEXt` 里 base64 解码出的原始 JSON 字节分别原样存到 `<out>/png-json/` 下
       `*.chara.json` / `*.ccv3.json`（ccv3 与 chara 不一致时两份都保留，manifest 标注，
       与旧 CardPng.read 的「ccv3 优先、不丢弃另一块」口径一致）。
  5. `<out>/manifest.json`：每个导出项的来源相对路径、落点、字节数、SHA-256 与校验状态。

纪律
  - 只用 Python 标准库；不做任何制卡/卡格式转换，不生成新卡；只搬原字节＋解 PNG tEXt。
  - `--out` 严禁落在 `--workspace` 内部；`--out` 非空目录直接拒绝（不覆盖已有导出）。
"""
import argparse
import base64
import hashlib
import json
import os
import struct
import sys
import tempfile
import zlib

PNG_SIG = b"\x89PNG\r\n\x1a\n"
LEDGER_REL = os.path.join("许愿", "_流水线.jsonl")
WISH_DRAFT_ROOT = os.path.join("许愿")
DEFAULT_PRODUCT_DIR = "成品"
PRUNE_DIRS = {".git", ".gradle", ".idea", "build", "node_modules"}
CARD_PNG_KEYS = ("ccv3", "chara")  # 与旧 CardPng.read 的优先级一致（ccv3 在前）
MAX_TEXT_CHUNK = 512 * 1024 * 1024


def _norm(p):
    return os.path.normcase(os.path.realpath(p))


def _is_under(child, parent):
    c, p = _norm(child), _norm(parent)
    try:
        return os.path.commonpath([c, p]) == p
    except ValueError:
        return False


def _sha256_bytes(data):
    return hashlib.sha256(data).hexdigest()


def _sha256_file(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        while True:
            chunk = f.read(1024 * 1024)
            if not chunk:
                break
            h.update(chunk)
    return h.hexdigest()


def _write_new_bytes(out_root, rel_dest, data):
    dest = os.path.join(out_root, rel_dest)
    dest_dir = os.path.dirname(dest)
    if dest_dir:
        os.makedirs(dest_dir, exist_ok=True)
    if os.path.exists(dest):
        raise FileExistsError("导出内部目标重复（拒绝覆盖）：" + rel_dest)
    with open(dest, "wb") as f:
        f.write(data)
    return dest


def _copy_verified(src, out_root, rel_dest, kind, notes=None, expected_sha=None):
    """先算源 sha256，逐字节复制到 out，再复读源 sha256 与副本 sha256 三方核对。

    expected_sha 为 PNG 扫描前记录的 SHA 时，额外核对复制时刻与读到字节的 SHA：
    不一致直接不落盘（返回 data=None、sourceStable=False），绝不导出混合版本。
    """
    before_hash = _sha256_file(src)
    size = os.path.getsize(src)
    with open(src, "rb") as f:
        data = f.read()
    read_hash = _sha256_bytes(data)
    if expected_sha is not None and (
        before_hash != expected_sha or read_hash != expected_sha or len(data) != size
    ):
        mismatch_notes = "source_sha_mismatch_before_copy"
        entry = {
            "kind": kind,
            "sourcePath": src,
            "destRelPath": rel_dest.replace(os.sep, "/"),
            "bytes": len(data),
            "sha256": read_hash,
            "sourceStable": False,
            "sourceSha256Before": before_hash,
            "expectedSourceSha256": expected_sha,
            "notes": (notes + "; " if notes else "") + mismatch_notes,
        }
        return entry, None
    dest = _write_new_bytes(out_root, rel_dest, data)
    after_hash = _sha256_file(src)
    copy_hash = _sha256_file(dest)
    stable = before_hash == after_hash == copy_hash and len(data) == size
    entry = {
        "kind": kind,
        "sourcePath": src,
        "destRelPath": rel_dest.replace(os.sep, "/"),
        "bytes": len(data),
        "sha256": copy_hash,
        "sourceStable": stable,
    }
    if expected_sha is not None:
        entry["sourceSha256Before"] = before_hash
        entry["expectedSourceSha256"] = expected_sha
        entry["sourceStable"] = stable and expected_sha == before_hash == copy_hash
        if not entry["sourceStable"]:
            # 扫描后才知源在复制期间变了：把本轮刚写的副本删掉，故不稳 PNG 不落盘。
            try:
                os.remove(dest)
            except OSError as e:
                entry["notes"] = ((notes + "; ") if notes else "") + "discard_copy_failed:" + str(e)
                return entry, data
    if notes:
        entry["notes"] = notes
    return entry, data


def _scan_ledger_card_rows(ws, out_root):
    path = os.path.join(ws, LEDGER_REL)
    rel_dest = "ledger/card-rows.jsonl"
    result = {"sourceRelPath": LEDGER_REL.replace(os.sep, "/"), "exists": os.path.isfile(path)}
    if not result["exists"]:
        result.update({"totalLines": 0, "cardLineCount": 0, "nonCardLineCount": 0, "destRelPath": None})
        return result, None

    raw = open(path, "rb").read()
    before_hash = _sha256_bytes(raw)
    # 只按 b"\n" 切：去掉行尾分隔符（CRLF 或 LF）后，行内字节原样保留；导出的新 JSONL 统一以 \n 结尾。
    # 原账文件本身全程只读，绝不做行尾归一化或改写。
    raw_lines = raw.split(b"\n")
    if raw_lines and raw_lines[-1] == b"":
        raw_lines = raw_lines[:-1]

    card_lines = []
    non_card = 0
    for part in raw_lines:
        body = part[:-1] if part.endswith(b"\r") else part
        stripped = body.strip()
        if not stripped:
            continue
        try:
            obj = json.loads(body.decode("utf-8-sig"))
            is_card = isinstance(obj, dict) and obj.get("product") == "CARD"
        except Exception:
            is_card = False  # 非 JSON 坏行不是可识别的 CARD 行，不冒充导出
        if is_card:
            card_lines.append(body)
        else:
            non_card += 1

    after_hash = _sha256_file(path)
    payload = b"".join(line + b"\n" for line in card_lines)
    _write_new_bytes(out_root, rel_dest, payload)
    result.update({
        "totalNonEmptyLines": len(card_lines) + non_card,
        "cardLineCount": len(card_lines),
        "nonCardLineCount": non_card,
        "destRelPath": rel_dest.replace(os.sep, "/"),
        "sourceSha256Before": before_hash,
        "sourceUnchanged": before_hash == after_hash,
        "bytes": len(payload),
        "sha256": _sha256_bytes(payload),
    })
    return result, card_lines


def _collect_drafts(ws, out_root):
    entries = []
    base = os.path.join(ws, WISH_DRAFT_ROOT)
    if not os.path.isdir(base):
        return entries
    for wish_id in sorted(os.listdir(base)):
        draft_dir = os.path.join(base, wish_id, "草稿")
        if not os.path.isdir(draft_dir):
            continue
        for name in sorted(os.listdir(draft_dir)):
            full = os.path.join(draft_dir, name)
            if not os.path.isfile(full):
                continue
            is_spec = name == "母档.json" or name.startswith("母档.json.deleted-")
            if not is_spec:
                continue
            rel = os.path.join("drafts", wish_id, name)
            entry, _ = _copy_verified(full, out_root, rel, "wish_draft_spec")
            entries.append(entry)
    return entries


def _walk_files(root_dir):
    for dirpath, dirnames, filenames in os.walk(root_dir):
        dirnames[:] = sorted(d for d in dirnames if d not in PRUNE_DIRS and not d.startswith(".git"))
        for name in sorted(filenames):
            yield os.path.join(dirpath, name)


def _collect_tree(src_dir, out_root, rel_root, kind):
    entries = []
    if not os.path.isdir(src_dir):
        return entries
    for full in _walk_files(src_dir):
        rel_inside = os.path.relpath(full, src_dir)
        rel_dest = os.path.join(rel_root, rel_inside)
        entry, _ = _copy_verified(full, out_root, rel_dest, kind)
        entries.append(entry)
    return entries


def read_png_card_chunks(path):
    """流式读取 PNG 的 tEXt 块（非 tEXt 块用 seek 跳过，不整图入内存）。返回 (chunks_info, error)。"""
    out = []
    try:
        with open(path, "rb") as f:
            if f.read(8) != PNG_SIG:
                return None, "not_png_signature"
            while True:
                head = f.read(8)
                if len(head) < 8:
                    return out, "truncated_chunk_header" if head else None
                length, ctype = struct.unpack(">I4s", head)
                if length > MAX_TEXT_CHUNK:
                    return out, "chunk_too_large:" + repr(ctype)
                if ctype == b"tEXt":
                    data = f.read(length)
                    crc_raw = f.read(4)
                    if len(data) != length or len(crc_raw) != 4:
                        return out, "truncated_text_chunk"
                    crc_expected = struct.unpack(">I", crc_raw)[0]
                    crc_ok = (zlib.crc32(ctype + data) & 0xFFFFFFFF) == crc_expected
                    keyword_raw, sep, text_raw = data.partition(b"\x00")
                    keyword = keyword_raw.decode("ascii", errors="replace")
                    if sep and keyword in CARD_PNG_KEYS:
                        out.append({
                            "keyword": keyword,
                            "base64Text": text_raw.decode("ascii", errors="strict"),
                            "crcOk": crc_ok,
                        })
                else:
                    f.seek(length + 4, os.SEEK_CUR)
                if ctype == b"IEND":
                    break
    except UnicodeDecodeError as e:
        return out, "non_ascii_text:" + str(e)
    except OSError as e:
        return out, "io_error:" + str(e)
    return out, None


def _decode_chunk_b64(text):
    b64 = "".join(text.split())
    raw = base64.b64decode(b64.encode("ascii"), validate=True)
    json_valid = False
    top_keys = None
    try:
        obj = json.loads(raw.decode("utf-8-sig"))
        if isinstance(obj, dict):
            json_valid = True
            top_keys = sorted(str(k) for k in obj.keys())[:10]
        elif isinstance(obj, list):
            json_valid = True
    except Exception:
        json_valid = False
    return raw, json_valid, top_keys


def main_export(workspace, out_dir, includes):
    ws = os.path.abspath(workspace)
    out_abs = os.path.abspath(out_dir)
    if not os.path.isdir(ws):
        raise ValueError("工作区不存在或不是目录：" + ws)
    if _is_under(out_abs, ws):
        raise ValueError("--out 不许落在 --workspace 内部（保证源工作区零写入）：" + out_abs)
    if os.path.exists(out_abs):
        if not os.path.isdir(out_abs):
            raise ValueError("--out 已存在且不是目录：" + out_abs)
        if os.listdir(out_abs):
            raise ValueError("--out 非空（不覆盖既有导出）：" + out_abs)
    os.makedirs(out_abs, exist_ok=True)

    manifest = {
        "tool": "tools/export-legacy-cards.py",
        "sourceWorkspace": ws,
        "readOnlyGuarantee": "源文件零写入；out 拒绝位于 workspace 内或非空目录",
        "ledger": None,
        "drafts": [],
        "products": [],
        "extra": [],
        "pngCards": [],
        "summary": {},
    }

    ledger_info, _ = _scan_ledger_card_rows(ws, out_abs)
    manifest["ledger"] = ledger_info
    manifest["drafts"] = _collect_drafts(ws, out_abs)
    manifest["products"] = _collect_tree(
        os.path.join(ws, DEFAULT_PRODUCT_DIR), out_abs, "products", "default_product_file"
    )

    # 先收集已复制源文件的真实路径，PNG 原件避免重复复制；同时收集 --include 中的 PNG。
    copied_png_sources = set()
    extra_dirs_or_files = []
    for inc in includes:
        inc_path = inc if os.path.isabs(inc) else os.path.join(ws, inc)
        inc_path = os.path.abspath(inc_path)
        if not os.path.exists(inc_path):
            manifest["extra"].append({
                "kind": "include_missing", "sourcePath": inc_path, "notes": "指定路径不存在，未导出"
            })
            continue
        extra_dirs_or_files.append(inc_path)
        if _is_under(inc_path, out_abs) or _norm(inc_path) == _norm(out_abs):
            raise ValueError("--include 不许指向导出目录本身")

    for inc_path in extra_dirs_or_files:
        if os.path.isfile(inc_path):
            files = [inc_path]
            base_rel = os.path.basename(inc_path)
        else:
            files = list(_walk_files(inc_path))
            base_rel = os.path.basename(inc_path.rstrip(os.sep)) or "dir"
        for full in files:
            if _norm(full) == _norm(os.path.join(out_abs, "manifest.json")):
                continue
            rel_in = os.path.basename(full) if os.path.isfile(inc_path) else os.path.relpath(full, inc_path)
            rel_dest = os.path.join("extra", base_rel, rel_in) if os.path.isdir(inc_path) else os.path.join("extra", base_rel)
            entry, _ = _copy_verified(full, out_abs, rel_dest, "include_file")
            manifest["extra"].append(entry)
            if full.lower().endswith(".png"):
                copied_png_sources.add(_norm(full))

    # 成品目录下若已有 PNG 被 products 复制过，同样不重复复制 PNG 原件。
    for entry in manifest["products"] + manifest["extra"]:
        src = entry.get("sourcePath")
        if src and src.lower().endswith(".png"):
            copied_png_sources.add(_norm(src))

    scanned_png = 0
    non_card_png = 0
    for full in _walk_files(ws):
        if not full.lower().endswith(".png"):
            continue
        scanned_png += 1
        rel_ws = os.path.relpath(full, ws)
        rel_ws_posix = rel_ws.replace(os.sep, "/")
        # ① 扫描前先记源 PNG SHA（全程只读，绝不改写源 PNG）
        try:
            sha_before = _sha256_file(full)
        except OSError as e:
            manifest["pngCards"].append({
                "sourceRelPath": rel_ws_posix,
                "sourceSha256Before": None,
                "pngSourceStable": False,
                "pngSourceStabilityReason": "source_sha_unavailable:" + str(e),
                "extracted": [],
            })
            continue
        chunks_info, err = read_png_card_chunks(full)
        # ② 提取文本块后立刻复核：文本块读数必须仍与扫描前 SHA 一致
        try:
            sha_after_extract = _sha256_file(full)
        except OSError:
            sha_after_extract = None
        if chunks_info is None or not chunks_info:
            if sha_after_extract != sha_before or (err or "").startswith("io_error:"):
                manifest["pngCards"].append({
                    "sourceRelPath": rel_ws_posix,
                    "sourceSha256Before": sha_before,
                    "sourceSha256AfterExtract": sha_after_extract,
                    "chunkError": err,
                    "pngSourceStable": False,
                    "pngSourceStabilityReason": (
                        "changed_during_extract" if sha_after_extract != sha_before else "read_io_error"
                    ),
                    "extracted": [],
                })
            else:
                non_card_png += 1
            continue
        try:
            source_bytes = os.path.getsize(full)
        except OSError:
            source_bytes = None
        item = {
            "sourceRelPath": rel_ws_posix,
            "sourceBytes": source_bytes,
            "sourceSha256Before": sha_before,
            "sourceSha256AfterExtract": sha_after_extract,
            "extracted": [],
            "chunkError": err,
        }
        # 提取前后已不一致 ⇒ 明确标 unstable，跳过复制与提取，绝不导出混合版本
        if sha_after_extract != sha_before:
            item["pngSourceStable"] = False
            item["pngSourceStabilityReason"] = "changed_during_extract"
            manifest["pngCards"].append(item)
            continue

        unstable_reason = None
        # ③ 复制原件时核对同一个 SHA（已由 products/extra 复制过的，复核其落盘 SHA）
        if _norm(full) not in copied_png_sources:
            png_dest_rel = os.path.join("png-files", rel_ws)
            png_entry, png_data = _copy_verified(
                full, out_abs, png_dest_rel, "card_png_original", expected_sha=sha_before
            )
            item["sourceSha256AtCopy"] = png_entry.get("sourceSha256Before")
            if png_data is None:
                unstable_reason = "changed_before_copy"
            elif not png_entry["sourceStable"]:
                unstable_reason = "changed_during_copy"
            else:
                item["copiedPngRelPath"] = png_entry["destRelPath"]
                item["pngSha256"] = png_entry["sha256"]
            copied_png_sources.add(_norm(full))
        else:
            for prev in manifest["products"] + manifest["extra"]:
                if prev.get("sourcePath") and _norm(prev["sourcePath"]) == _norm(full):
                    item["copiedPngRelPath"] = prev["destRelPath"]
                    item["pngSha256"] = prev["sha256"]
                    item["sourceSha256AtCopy"] = prev.get("sourceSha256Before") or prev["sha256"]
                    if prev.get("sourceStable") is not True or prev["sha256"] != sha_before:
                        unstable_reason = "prior_copy_sha_mismatch"
                    break
            else:
                unstable_reason = "prior_copy_missing"

        if unstable_reason:
            item["pngSourceStable"] = False
            item["pngSourceStabilityReason"] = unstable_reason
            manifest["pngCards"].append(item)
            continue
        item["pngSourceStable"] = True
        rel_base = os.path.join("png-json", rel_ws)
        kw_seen = {}
        for ch in chunks_info:
            kw = ch["keyword"]
            # 同关键字重复块：第 1 块照原名，第 2 块沿用历史 _dup 名，第 3 块起 _dup3/_dup4…
            # 计数生成唯一后缀，不覆盖、不丢块、顺序稳定；正常 chara+ccv3 两块文件名完全不变。
            n = kw_seen.get(kw, 0) + 1
            kw_seen[kw] = n
            suffix = "" if n == 1 else ("_dup" if n == 2 else "_dup%d" % n)
            out_name = rel_base + "." + kw + suffix + ".json"
            ext_entry = {"keyword": kw, "crcOk": ch["crcOk"]}
            try:
                raw_json, json_valid, top_keys = _decode_chunk_b64(ch["base64Text"])
                dest = _write_new_bytes(out_abs, out_name, raw_json)
                ext_entry.update({
                    "destRelPath": out_name.replace(os.sep, "/"),
                    "bytes": len(raw_json),
                    "sha256": _sha256_file(dest),
                    "jsonValid": json_valid,
                    "topKeysSample": top_keys,
                    "decodeOk": True,
                })
            except Exception as e:
                # base64 坏了也把原始文本存成 .b64.txt，绝不让用户丢原始数据
                txt_dest = out_name + ".b64.txt"
                _write_new_bytes(out_abs, txt_dest, ch["base64Text"].encode("utf-8"))
                ext_entry.update({
                    "decodeOk": False,
                    "error": str(e),
                    "rawBase64DestRelPath": txt_dest.replace(os.sep, "/"),
                })
            item["extracted"].append(ext_entry)
        if len(item["extracted"]) > 1:
            ccs = [e for e in item["extracted"] if e["keyword"] == "ccv3" and e.get("sha256")]
            chs = [e for e in item["extracted"] if e["keyword"] == "chara" and e.get("sha256")]
            if ccs and chs:
                item["ccv3EqualsChara"] = ccs[0]["sha256"] == chs[0]["sha256"]
        manifest["pngCards"].append(item)

    manifest["summary"] = {
        "scannedPngCount": scanned_png,
        "nonCardPngIgnoredCount": non_card_png,
        "cardPngCount": len(manifest["pngCards"]),
        "draftSpecFileCount": len(manifest["drafts"]),
        "defaultProductFileCount": len(manifest["products"]),
        "extraEntryCount": len(manifest["extra"]),
        "ledgerCardLineCount": ledger_info.get("cardLineCount", 0),
        "stablePngCardCount": sum(1 for c in manifest["pngCards"] if c.get("pngSourceStable") is True),
        "unstablePngCardCount": sum(1 for c in manifest["pngCards"] if c.get("pngSourceStable") is not True),
        "allSourceFilesStable": all(
            e.get("sourceStable", True)
            for k in ("drafts", "products", "extra")
            for e in manifest[k]
        ) and ledger_info.get("sourceUnchanged", True) and all(
            c.get("pngSourceStable") is True for c in manifest["pngCards"]
        ),
    }
    manifest_path = os.path.join(out_abs, "manifest.json")
    with open(manifest_path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(manifest, f, ensure_ascii=False, indent=2)
        f.write("\n")
    return manifest


# ─────────────────────────── 自测（全合成夹具，零真实用户数据） ───────────────────────────

def _make_png(text_chunks, base_color=b"\x00\xff\x00"):
    def chunk(ctype, data):
        return struct.pack(">I", len(data)) + ctype + data + struct.pack(">I", zlib.crc32(ctype + data) & 0xFFFFFFFF)

    ihdr = struct.pack(">IIBBBBB", 1, 1, 8, 2, 0, 0, 0)
    raw_scanline = b"\x00" + base_color
    idat = zlib.compress(raw_scanline)
    parts = [PNG_SIG, chunk(b"IHDR", ihdr)]
    for kw, txt in text_chunks:
        parts.append(chunk(b"tEXt", kw.encode("ascii") + b"\x00" + txt.encode("ascii")))
    parts.append(chunk(b"IDAT", idat))
    parts.append(chunk(b"IEND", b""))
    return b"".join(parts)


def _tree_fingerprint(root):
    items = []
    for dirpath, dirnames, filenames in os.walk(root):
        dirnames.sort()
        for name in sorted(filenames):
            full = os.path.join(dirpath, name)
            items.append((os.path.relpath(full, root), _sha256_file(full), os.stat(full).st_mtime_ns))
    return items


def _expect_error(fn, label):
    try:
        fn()
    except Exception:
        return
    raise AssertionError("负例未拒（期望报错但没报）：" + label)


def selftest():
    with tempfile.TemporaryDirectory(prefix="zd-1485-export-selftest-") as tmp:
        ws = os.path.join(tmp, "ws")
        os.makedirs(ws)
        # 1) 混合账：2 CARD（CRLF 中文）＋ 1 SKILL ＋ 1 非 JSON 坏行
        r1 = json.dumps({"wishId": "w1", "product": "CARD", "detail": "旧卡一"}, ensure_ascii=False)
        r2 = json.dumps({"wishId": "w2", "product": "CARD", "detail": "旧卡二"}, ensure_ascii=False)
        ok_row = json.dumps({"wishId": "w3", "product": "SKILL", "detail": "正常技能"}, ensure_ascii=False)
        ledger_raw = (r1 + "\r\n" + r2 + "\r\n" + ok_row + "\r\n{BAD").encode("utf-8")
        os.makedirs(os.path.join(ws, "许愿"))
        with open(os.path.join(ws, "许愿", "_流水线.jsonl"), "wb") as f:
            f.write(ledger_raw)

        # 2) 草稿：母档 + 回滚母档要导出；同目录 草稿卡.md 不得混入
        d1 = os.path.join(ws, "许愿", "w1", "草稿")
        d2 = os.path.join(ws, "许愿", "w2", "草稿")
        os.makedirs(d1)
        os.makedirs(d2)
        spec1 = json.dumps({"name": "卡A", "format": "web", "persona": "人设中文"}, ensure_ascii=False).encode("utf-8")
        open(os.path.join(d1, "母档.json"), "wb").write(spec1)
        open(os.path.join(d2, "母档.json.deleted-20261220"), "wb").write(spec1 + b"\n")
        open(os.path.join(d1, "草稿卡.md"), "wb").write("内容草稿不是制卡草稿".encode("utf-8"))

        # 3) 默认成品：web 五件套子集 + st 成品 card.png（内嵌卡 JSON）
        card_obj = {"name": "酒馆卡B", "description": "描述内容", "first_mes": "开场白"}
        card_bytes = json.dumps(card_obj, ensure_ascii=False, separators=(",", ":")).encode("utf-8")
        b64 = base64.b64encode(card_bytes).decode("ascii")
        prod_a = os.path.join(ws, "成品", "卡A")
        prod_b = os.path.join(ws, "成品", "卡B")
        os.makedirs(prod_a)
        os.makedirs(prod_b)
        wb_bytes = '[{"key":"k1","value":"世界书条目"}]'.encode("utf-8")
        open(os.path.join(prod_a, "world_book.json"), "wb").write(wb_bytes)
        open(os.path.join(prod_a, "提示词.txt"), "wb").write("提示词原文".encode("utf-8"))
        st_png = _make_png([("chara", b64), ("ccv3", b64)])
        open(os.path.join(prod_b, "card.png"), "wb").write(st_png)

        # 4) 自定义落点（--include）：自定义目录 + 只有 ccv3 块的卡 PNG + 普通非卡 PNG
        custom_dir = os.path.join(ws, "自定义输出")
        os.makedirs(custom_dir)
        custom_json = b'{"name":"custom"}'
        open(os.path.join(custom_dir, "card.json"), "wb").write(custom_json)
        only_ccv3_json = b'{"name":"only-ccv3","x":1}'
        only_ccv3_b64 = base64.b64encode(only_ccv3_json).decode("ascii")
        open(os.path.join(custom_dir, "ccv3only.png"), "wb").write(_make_png([("ccv3", only_ccv3_b64)]))
        plain_png = _make_png([])
        open(os.path.join(ws, "普通头像.png"), "wb").write(plain_png)
        root_card_json = b'{"name":"standalone-root-card"}'
        root_card_b64 = base64.b64encode(root_card_json).decode("ascii")
        open(os.path.join(ws, "独立角色卡.png"), "wb").write(_make_png([("chara", root_card_b64)]))
        build_dir = os.path.join(ws, "build")
        os.makedirs(build_dir)
        open(os.path.join(build_dir, "junk.png"), "wb").write(_make_png([("chara", b64)]))

        before_fp = _tree_fingerprint(ws)
        out = os.path.join(tmp, "out1")
        m = main_export(ws, out, ["自定义输出"])

        # 断言①：源工作区零改动（内容 sha + mtime + 文件集三样全对）
        assert _tree_fingerprint(ws) == before_fp, "源工作区被改动（文件/哈希/mtime 变了）"
        # 断言②：账行原样抽出且不含正常行
        expected_ledger = (r1 + "\n" + r2 + "\n").encode("utf-8")
        actual_ledger = open(os.path.join(out, "ledger", "card-rows.jsonl"), "rb").read()
        assert actual_ledger == expected_ledger, "CARD 账行抽出不等于原行字节"
        assert m["ledger"]["cardLineCount"] == 2 and m["ledger"]["sourceUnchanged"] is True
        # 断言③：草稿母档与回滚件导出，非制卡草稿不混入
        assert m["summary"]["draftSpecFileCount"] == 2
        assert open(os.path.join(out, "drafts", "w1", "母档.json"), "rb").read() == spec1
        assert not os.path.exists(os.path.join(out, "drafts", "w1", "草稿卡.md"))
        # 断言④：成品逐字节复制；成品内 card.png 不重复复制且提取 JSON 逐字一致
        assert m["summary"]["defaultProductFileCount"] == 3  # 2 文本 + 1 card.png
        assert open(os.path.join(out, "products", "卡A", "world_book.json"), "rb").read() == wb_bytes
        prod_card_entry = [c for c in m["pngCards"] if "卡B" in c["sourceRelPath"]][0]
        assert prod_card_entry["copiedPngRelPath"].startswith("products/"), "成品里的 PNG 被重复复制"
        # 断言⑤：普通 PNG 与 build/ 下 PNG 不被当卡导出
        assert m["summary"]["cardPngCount"] == 3, "卡 PNG 计数错：" + str(m["summary"])
        assert m["summary"]["nonCardPngIgnoredCount"] == 1, "普通头像.png 未被正确忽略"
        # 断言⑥：只有 ccv3 的 PNG 也能提取且 JSON 逐字一致
        ccv3_only = [c for c in m["pngCards"] if "ccv3only" in c["sourceRelPath"]][0]
        ex0 = ccv3_only["extracted"][0]
        assert ex0["keyword"] == "ccv3" and ex0["decodeOk"] and ex0["jsonValid"]
        assert open(os.path.join(out, ex0["destRelPath"].replace("/", os.sep)), "rb").read() == only_ccv3_json
        assert open(os.path.join(out, prod_card_entry["extracted"][0]["destRelPath"].replace("/", os.sep)), "rb").read() == card_bytes
        # 断言⑦：--include 自定义目录导出
        assert open(os.path.join(out, "extra", "自定义输出", "card.json"), "rb").read() == custom_json
        assert open(os.path.join(out, "manifest.json"), "rb").read().startswith(b"{")

        # 负例①：--out 在 workspace 内 ⇒ 拒；负例②：--out 非空 ⇒ 拒；且源工作区仍零改动
        _expect_error(lambda: main_export(ws, os.path.join(ws, "导出"), []), "out inside workspace")
        _expect_error(lambda: main_export(ws, out, []), "out non-empty")
        assert _tree_fingerprint(ws) == before_fp

        # 空工作区：不报错、计数全零
        empty_ws = os.path.join(tmp, "empty")
        os.makedirs(empty_ws)
        m_empty = main_export(empty_ws, os.path.join(tmp, "out_empty"), [])
        assert m_empty["summary"]["cardPngCount"] == 0 and m_empty["summary"]["ledgerCardLineCount"] == 0

    print("SELFTEST PASS: 账行原样抽出 / 草稿与成品逐字节复制 / chara+ccv3 与仅 ccv3 PNG 提取 / 非卡 PNG 忽略 / 源目录 sha+mtime 零变化 / 越界与非空输出拒绝")
    return 0


def main(argv=None):
    parser = argparse.ArgumentParser(description="S10-B 制卡下线旧卡只读导出（不写源文件、不覆盖目标）")
    parser.add_argument("--workspace", help="旧工作区根目录")
    parser.add_argument("--out", help="导出目录（必须在工作区外，且不存在或为空目录）")
    parser.add_argument("--include", action="append", default=[], help="额外成品目录或文件（自定义 out_dir / card_export 落点），可多次指定")
    parser.add_argument("--selftest", action="store_true", help="用合成夹具自测（含负例与源目录零改动校验）")
    args = parser.parse_args(argv)

    if args.selftest:
        return selftest()
    if not args.workspace or not args.out:
        parser.error("非自测模式必须同时给 --workspace 与 --out")
    try:
        m = main_export(args.workspace, args.out, args.include)
    except Exception as e:
        print("导出失败：" + str(e), file=sys.stderr)
        return 2
    s = m["summary"]
    print("导出完成（只读源工作区）：" + os.path.abspath(args.out))
    print("  CARD 账行：%d 条（原账未改）" % s["ledgerCardLineCount"])
    print("  卡片草稿母档：%d 份；默认成品文件：%d 个" % (s["draftSpecFileCount"], s["defaultProductFileCount"]))
    print("  识别到卡 PNG：%d 张（扫描 PNG 共 %d 张，非卡 PNG 忽略 %d 张）" % (s["cardPngCount"], s["scannedPngCount"], s["nonCardPngIgnoredCount"]))
    print("  源文件稳定性全部通过：%s（PNG 稳定 %d / 不稳 %d）；清单：manifest.json" % (
        s["allSourceFilesStable"], s["stablePngCardCount"], s["unstablePngCardCount"]
    ))
    if not s["allSourceFilesStable"]:
        print("导出失败：源文件在导出期间发生变化，存在不稳定项，未导出混合版本 PNG", file=sys.stderr)
        return 3
    return 0


if __name__ == "__main__":
    sys.exit(main())
