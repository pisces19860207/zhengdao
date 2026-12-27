#!/usr/bin/env python3
# -*- coding: utf-8 -*-
r"""1515 回归测试：旧卡 PNG ≥3 个同名 tEXt 块导出不得中断、不得覆盖、不得丢块。

纯标准库，全合成夹具；独立拼装 PNG 块（不复用被测脚本的 _make_png），交叉验证格式理解。
用法：
    python tools/test-export-legacy-cards-dup-blocks.py
"""
import base64
import hashlib
import importlib.util
import json
import os
import struct
import subprocess
import sys
import tempfile
import zlib

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8")
if hasattr(sys.stderr, "reconfigure"):
    sys.stderr.reconfigure(encoding="utf-8")

TOOL_PATH = os.path.join(os.path.dirname(os.path.abspath(__file__)), "export-legacy-cards.py")
SPEC = importlib.util.spec_from_file_location("export_legacy_cards", TOOL_PATH)
TOOL = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(TOOL)

PNG_SIG = b"\x89PNG\r\n\x1a\n"


def _chunk(ctype, data):
    return (
        struct.pack(">I", len(data))
        + ctype
        + data
        + struct.pack(">I", zlib.crc32(ctype + data) & 0xFFFFFFFF)
    )


def make_png(text_chunks, color=b"\x12\x34\x56"):
    """text_chunks: [(keyword, raw_text_bytes), ...]，按给定顺序逐块写入 tEXt。"""
    ihdr = struct.pack(">IIBBBBB", 1, 1, 8, 2, 0, 0, 0)
    idat = zlib.compress(b"\x00" + color)
    parts = [PNG_SIG, _chunk(b"IHDR", ihdr)]
    for kw, txt in text_chunks:
        parts.append(_chunk(b"tEXt", kw.encode("ascii") + b"\x00" + txt))
    parts.append(_chunk(b"IDAT", idat))
    parts.append(_chunk(b"IEND", b""))
    return b"".join(parts)


def b64_of(obj):
    return base64.b64encode(json.dumps(obj, ensure_ascii=False, separators=(",", ":")).encode("utf-8"))


def tree_fingerprint(root):
    items = []
    for dirpath, dirnames, filenames in os.walk(root):
        dirnames.sort()
        for name in sorted(filenames):
            full = os.path.join(dirpath, name)
            with open(full, "rb") as f:
                digest = hashlib.sha256(f.read()).hexdigest()
            items.append((os.path.relpath(full, root), digest, os.stat(full).st_mtime_ns))
    return items


def read_out(out, dest_rel_path):
    with open(os.path.join(out, dest_rel_path.replace("/", os.sep)), "rb") as f:
        return f.read()


def check_extracted(out, item, expected):
    """expected: [(keyword, suffix, raw_json_or_none), ...]，逐块核对文件名、顺序、内容。"""
    got = item["extracted"]
    assert len(got) == len(expected), "块数不符：期望 %d，实得 %d" % (len(expected), len(got))
    assert [e["keyword"] for e in got] == [k for k, _, _ in expected], "tEXt 块顺序被打乱"
    dests = [e["destRelPath"] for e in got]
    assert len(set(dests)) == len(dests), "导出目标重名（会覆盖）：" + repr(dests)
    for e, (kw, suffix, raw) in zip(got, expected):
        assert e["crcOk"] is True, "CRC 校验未通过：" + repr(e)
        assert e["destRelPath"].endswith("." + kw + suffix + ".json"), (
            "后缀不符：期望 %r，实得 %r" % ("." + kw + suffix + ".json", e["destRelPath"])
        )
        if raw is None:
            assert e["decodeOk"] is False and e.get("rawBase64DestRelPath"), "坏 base64 未留原始文本"
            assert os.path.isfile(os.path.join(out, e["rawBase64DestRelPath"].replace("/", os.sep)))
        else:
            assert e["decodeOk"] is True and e["jsonValid"] is True, "块解码失败：" + repr(e)
            assert read_out(out, e["destRelPath"]) == raw, "导出内容与原块字节不一致：" + e["destRelPath"]
    return dests


def build_multi_block_ws(tmp):
    """4 个 chara + 3 个 ccv3 交错同名块 + 1 张正常两块样张 + 1 张普通 PNG。"""
    ws = os.path.join(tmp, "ws-multi")
    os.makedirs(ws)
    chara_payloads = [
        json.dumps({"name": "同名chara-1", "idx": 1}, ensure_ascii=False, separators=(",", ":")).encode("utf-8"),
        json.dumps({"name": "同名chara-2", "idx": 2}, ensure_ascii=False, separators=(",", ":")).encode("utf-8"),
        json.dumps({"name": "同名chara-3", "idx": 3}, ensure_ascii=False, separators=(",", ":")).encode("utf-8"),
        json.dumps({"name": "同名chara-4", "idx": 4}, ensure_ascii=False, separators=(",", ":")).encode("utf-8"),
    ]
    ccv3_payloads = [
        json.dumps({"name": "同名ccv3-1", "idx": 1}, ensure_ascii=False, separators=(",", ":")).encode("utf-8"),
        json.dumps({"name": "同名ccv3-2", "idx": 2}, ensure_ascii=False, separators=(",", ":")).encode("utf-8"),
        json.dumps({"name": "同名ccv3-3", "idx": 3}, ensure_ascii=False, separators=(",", ":")).encode("utf-8"),
    ]
    order = [
        ("chara", chara_payloads[0]),
        ("ccv3", ccv3_payloads[0]),
        ("chara", chara_payloads[1]),
        ("chara", chara_payloads[2]),
        ("ccv3", ccv3_payloads[1]),
        ("chara", chara_payloads[3]),
        ("ccv3", ccv3_payloads[2]),
    ]
    multi_chunks = [(kw, b64_of(json.loads(raw.decode("utf-8")))) for kw, raw in order]
    multi_expected = [
        ("chara", "", chara_payloads[0]),
        ("ccv3", "", ccv3_payloads[0]),
        ("chara", "_dup", chara_payloads[1]),
        ("chara", "_dup3", chara_payloads[2]),
        ("ccv3", "_dup", ccv3_payloads[1]),
        ("chara", "_dup4", chara_payloads[3]),
        ("ccv3", "_dup3", ccv3_payloads[2]),
    ]
    with open(os.path.join(ws, "三块以上同名.png"), "wb") as f:
        f.write(make_png(multi_chunks))

    normal_raw = json.dumps({"name": "正常两块样张", "first_mes": "你好"}, ensure_ascii=False, separators=(",", ":")).encode("utf-8")
    normal_b64 = base64.b64encode(normal_raw)
    with open(os.path.join(ws, "正常样张.png"), "wb") as f:
        f.write(make_png([("chara", normal_b64), ("ccv3", normal_b64)]))
    with open(os.path.join(ws, "普通头像.png"), "wb") as f:
        f.write(make_png([]))
    return ws, multi_expected, (normal_raw, normal_b64.decode("ascii"))


def test_three_plus_same_keyword_blocks():
    with tempfile.TemporaryDirectory(prefix="zd-1515-dup-blocks-") as tmp:
        ws, multi_expected, (normal_raw, _) = build_multi_block_ws(tmp)
        before = tree_fingerprint(ws)
        out = os.path.join(tmp, "out")
        m = TOOL.main_export(ws, out, [])
        assert tree_fingerprint(ws) == before, "源工作区 PNG 被改动（sha/mtime/文件集）"
        assert m["summary"]["cardPngCount"] == 2 and m["summary"]["nonCardPngIgnoredCount"] == 1
        assert m["summary"]["allSourceFilesStable"] is True

        multi_item = [c for c in m["pngCards"] if "三块以上同名" in c["sourceRelPath"]][0]
        dests = check_extracted(out, multi_item, multi_expected)
        assert len(dests) == 7, "七块未全部导出"

        # 旧正常样张不回归：仍为 *.chara.json 与 *.ccv3.json，两块逐字一致
        normal_item = [c for c in m["pngCards"] if "正常样张" in c["sourceRelPath"]][0]
        normal_dests = check_extracted(out, normal_item, [
            ("chara", "", normal_raw),
            ("ccv3", "", normal_raw),
        ])
        assert normal_dests[0].endswith("正常样张.png.chara.json")
        assert normal_dests[1].endswith("正常样张.png.ccv3.json")
        assert normal_item["ccv3EqualsChara"] is True
    print("PASS T1: 4×chara + 3×ccv3 同名块全量导出、唯一后缀、顺序与内容对应；旧正常两块样张不回归；源 PNG 零改动")


def test_two_same_keyword_blocks_keeps_legacy_dup_name():
    with tempfile.TemporaryDirectory(prefix="zd-1515-two-dup-") as tmp:
        ws = os.path.join(tmp, "ws")
        os.makedirs(ws)
        p1 = b'{"name":"first"}'
        p2 = b'{"name":"second"}'
        b1 = base64.b64encode(p1)
        b2 = base64.b64encode(p2)
        with open(os.path.join(ws, "两块同名.png"), "wb") as f:
            f.write(make_png([("chara", b1), ("chara", b2)]))
        out = os.path.join(tmp, "out")
        m = TOOL.main_export(ws, out, [])
        item = m["pngCards"][0]
        dests = check_extracted(out, item, [("chara", "", p1), ("chara", "_dup", p2)])
        assert dests[0].endswith("两块同名.png.chara.json")
        assert dests[1].endswith("两块同名.png.chara_dup.json")
    print("PASS T2: 两块同名仍守旧命名 chara.json / chara_dup.json")


def test_bad_base64_duplicate_chunks_do_not_collide():
    with tempfile.TemporaryDirectory(prefix="zd-1515-bad-b64-") as tmp:
        ws = os.path.join(tmp, "ws")
        os.makedirs(ws)
        p1 = b'{"name":"ok-1"}'
        p3 = b'{"name":"ok-3"}'
        chunks = [
            ("chara", base64.b64encode(p1)),
            ("chara", b"!!!not-base64!!!"),
            ("chara", base64.b64encode(p3)),
        ]
        with open(os.path.join(ws, "坏块同名.png"), "wb") as f:
            f.write(make_png(chunks))
        out = os.path.join(tmp, "out")
        m = TOOL.main_export(ws, out, [])
        got = m["pngCards"][0]["extracted"]
        assert len(got) == 3, "三个同名块（含坏 base64）未全留档"
        dests = [e.get("destRelPath") or e.get("rawBase64DestRelPath") for e in got]
        assert len(set(dests)) == 3, "坏块兜底路径重名（会覆盖）：" + repr(dests)
        assert read_out(out, got[0]["destRelPath"]) == p1
        assert read_out(out, got[2]["destRelPath"]) == p3
        assert got[1]["decodeOk"] is False
    print("PASS T3: 同名块含坏 base64 时 .json/.b64.txt 兜底路径亦互不覆盖")


def test_cli_end_to_end():
    with tempfile.TemporaryDirectory(prefix="zd-1515-cli-") as tmp:
        ws, multi_expected, _ = build_multi_block_ws(tmp)
        before = tree_fingerprint(ws)
        out = os.path.join(tmp, "out-cli")
        proc = subprocess.run(
            [sys.executable, TOOL_PATH, "--workspace", ws, "--out", out],
            stdout=subprocess.PIPE, stderr=subprocess.PIPE,
        )
        assert proc.returncode == 0, "CLI 导出中断 rc=%d stderr=%r" % (proc.returncode, proc.stderr.decode("utf-8", "replace"))
        assert tree_fingerprint(ws) == before, "CLI 改动了源工作区"
        with open(os.path.join(out, "manifest.json"), "r", encoding="utf-8") as f:
            m = json.load(f)
        multi_item = [c for c in m["pngCards"] if "三块以上同名" in c["sourceRelPath"]][0]
        check_extracted(out, multi_item, multi_expected)
        assert m["summary"]["cardPngCount"] == 2
    print("PASS T4: 独立子进程 CLI 端到端 rc=0、7 块齐全、源工作区零改动")


if __name__ == "__main__":
    test_three_plus_same_keyword_blocks()
    test_two_same_keyword_blocks_keeps_legacy_dup_name()
    test_bad_base64_duplicate_chunks_do_not_collide()
    test_cli_end_to_end()
    print("ALL_1515_DUP_BLOCK_TESTS_PASS")
