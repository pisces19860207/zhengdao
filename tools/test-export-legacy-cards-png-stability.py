#!/usr/bin/env python3
# -*- coding: utf-8 -*-
r"""1516 回归测试：旧卡 PNG 源文件 SHA 三重核对与 manifest 稳定性汇总纳入全部 PNG。

纯标准库，全合成夹具；独立拼装 PNG 块（不复用被测脚本的 _make_png），
用 monkeypatch 在「提取前／提取后／复制前／products 复制后」注入外部改动，
模拟源 PNG 在导出过程中被第三方改写（测试夹具改源，导出工具自身始终只读）。

用法：
    python tools/test-export-legacy-cards-png-stability.py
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
    """text_chunks: [(keyword, base64_bytes), ...]；color 变化时 PNG 字节必变。"""
    ihdr = struct.pack(">IIBBBBB", 1, 1, 8, 2, 0, 0, 0)
    idat = zlib.compress(b"\x00" + color)
    parts = [PNG_SIG, _chunk(b"IHDR", ihdr)]
    for kw, txt in text_chunks:
        parts.append(_chunk(b"tEXt", kw.encode("ascii") + b"\x00" + txt))
    parts.append(_chunk(b"IDAT", idat))
    parts.append(_chunk(b"IEND", b""))
    return b"".join(parts)


def card_png(payload, color=b"\x12\x34\x56", keyword="chara"):
    raw = json.dumps(payload, ensure_ascii=False, separators=(",", ":")).encode("utf-8")
    return make_png([(keyword, base64.b64encode(raw))], color), raw


def sha_file(path):
    with open(path, "rb") as f:
        return hashlib.sha256(f.read()).hexdigest()


def tree_fingerprint(root):
    items = []
    for dirpath, dirnames, filenames in os.walk(root):
        dirnames.sort()
        for name in sorted(filenames):
            full = os.path.join(dirpath, name)
            items.append((os.path.relpath(full, root), sha_file(full), os.stat(full).st_mtime_ns))
    return items


def out_files(out):
    return sorted(
        os.path.relpath(os.path.join(dp, n), out).replace(os.sep, "/")
        for dp, _, names in os.walk(out)
        for n in names
    )


def patch(attr):
    """临时替换 TOOL 的模块级函数，返回上下文管理器。"""
    class _Patch:
        def __init__(self, name, replacement):
            self.name = name
            self.replacement = replacement
            self.original = getattr(TOOL, name)

        def __enter__(self):
            setattr(TOOL, self.name, self.replacement)
            return self

        def __exit__(self, *_):
            setattr(TOOL, self.name, self.original)

    return lambda replacement: _Patch(attr, replacement)


def build_basic_ws(tmp):
    """1 张 products 内卡 PNG + 1 张独立卡 PNG + 1 张普通 PNG。"""
    ws = os.path.join(tmp, "ws")
    os.makedirs(os.path.join(ws, "成品", "卡B"))
    prod_png, prod_raw = card_png({"name": "成品卡", "first_mes": "你好"})
    root_png, root_raw = card_png({"name": "独立卡"}, color=b"\xaa\xbb\xcc", keyword="ccv3")
    prod_path = os.path.join(ws, "成品", "卡B", "card.png")
    root_path = os.path.join(ws, "独立角色卡.png")
    with open(prod_path, "wb") as f:
        f.write(prod_png)
    with open(root_path, "wb") as f:
        f.write(root_png)
    with open(os.path.join(ws, "普通头像.png"), "wb") as f:
        f.write(make_png([]))
    return ws, {
        "prod": (prod_path, prod_png, prod_raw),
        "root": (root_path, root_png, root_raw),
    }


def find_png_card(m, keyword):
    hits = [c for c in m["pngCards"] if keyword in c["sourceRelPath"]]
    assert len(hits) == 1, "期望恰好 1 张匹配 %s 的卡 PNG，实得 %d" % (keyword, len(hits))
    return hits[0]


def test_stable_png_triple_sha_and_summary():
    with tempfile.TemporaryDirectory(prefix="zd-1516-stable-") as tmp:
        ws, fixtures = build_basic_ws(tmp)
        before = tree_fingerprint(ws)
        out = os.path.join(tmp, "out")
        m = TOOL.main_export(ws, out, [])

        assert tree_fingerprint(ws) == before, "稳定路径下源工作区 sha/mtime/文件集发生变化"
        s = m["summary"]
        assert s["cardPngCount"] == 2 and s["nonCardPngIgnoredCount"] == 1
        assert s["stablePngCardCount"] == 2 and s["unstablePngCardCount"] == 0
        assert s["allSourceFilesStable"] is True, "正常 PNG 总汇总应稳定"
        for key, expected_raw in (("prod", fixtures["prod"][2]), ("root", fixtures["root"][2])):
            path, png_bytes, _ = fixtures[key]
            item = find_png_card(m, "独立角色卡" if key == "root" else "卡B")
            want_sha = hashlib.sha256(png_bytes).hexdigest()
            assert item["pngSourceStable"] is True
            assert item["sourceSha256Before"] == want_sha == sha_file(path)
            assert item["sourceSha256AfterExtract"] == want_sha
            assert item["sourceSha256AtCopy"] == want_sha
            assert item["pngSha256"] == want_sha
            assert "pngSourceStabilityReason" not in item
            assert os.path.isfile(os.path.join(out, item["copiedPngRelPath"].replace("/", os.sep)))
            assert open(os.path.join(out, item["extracted"][0]["destRelPath"].replace("/", os.sep)), "rb").read() == expected_raw

        proc = subprocess.run(
            [sys.executable, "-X", "utf8", TOOL_PATH, "--workspace", ws, "--out", os.path.join(tmp, "out-cli")],
            stdout=subprocess.PIPE, stderr=subprocess.PIPE,
        )
        assert proc.returncode == 0, "稳定 PNG CLI 应 rc=0：" + proc.stderr.decode("utf-8", "replace")
    print("PASS T1: 正常 PNG 三重 SHA 一致、逐张 pngSourceStable=True、总汇总 True、源目录零改动、CLI rc=0")


def test_changed_between_extract_and_copy():
    with tempfile.TemporaryDirectory(prefix="zd-1516-midchange-") as tmp:
        ws, fixtures = build_basic_ws(tmp)
        root_path, _, _ = fixtures["root"]
        mutated_png, _ = card_png({"name": "被外部替换的版本"}, color=b"\xff\x00\x00", keyword="ccv3")
        orig_copy = TOOL._copy_verified

        def mutate_before_copy(src, out_root, rel_dest, kind, notes=None, expected_sha=None):
            if kind == "card_png_original" and os.path.normcase(os.path.realpath(src)) == os.path.normcase(os.path.realpath(root_path)):
                with open(root_path, "wb") as f:
                    f.write(mutated_png)
            return orig_copy(src, out_root, rel_dest, kind, notes, expected_sha)

        out = os.path.join(tmp, "out")
        with patch("_copy_verified")(mutate_before_copy):
            m = TOOL.main_export(ws, out, [])
        item = find_png_card(m, "独立角色卡")
        assert item["pngSourceStable"] is False
        assert item["pngSourceStabilityReason"] == "changed_before_copy"
        assert item["sourceSha256AfterExtract"] == item["sourceSha256Before"]
        assert item["sourceSha256AtCopy"] == hashlib.sha256(mutated_png).hexdigest()
        assert item["sourceSha256AtCopy"] != item["sourceSha256Before"]
        assert "copiedPngRelPath" not in item and "pngSha256" not in item
        assert m["summary"]["unstablePngCardCount"] == 1
        assert m["summary"]["allSourceFilesStable"] is False, "旧汇总漏项：PNG 改动后总汇总不得假绿"
        # fail-closed：不稳 PNG 既未落原件、也未落提取 JSON，杜绝混合版本
        files = out_files(out)
        assert not any("独立角色卡" in p for p in files), "不稳 PNG 仍被导出混合版本：" + repr(files)
        # 同批正常 PNG 不受影响
        assert find_png_card(m, "卡B")["pngSourceStable"] is True
    print("PASS T2: 提取后/复制前源 PNG 被改→changed_before_copy、pngSourceStable=False、总汇总 False、零混合版本落盘")


def test_changed_during_copy_discards_written_copy():
    with tempfile.TemporaryDirectory(prefix="zd-1516-copywritechange-") as tmp:
        ws, fixtures = build_basic_ws(tmp)
        root_path = fixtures["root"][0]
        mutated_png, _ = card_png({"name": "复制期间被替换"}, color=b"\x01\x02\x03", keyword="ccv3")
        orig_write = TOOL._write_new_bytes
        hit = [False]

        def mutate_after_write(out_root, rel_dest, data):
            written = orig_write(out_root, rel_dest, data)
            if not hit[0] and rel_dest.replace(os.sep, "/").startswith("png-files/") and "独立角色卡" in rel_dest:
                hit[0] = True
                with open(root_path, "wb") as f:
                    f.write(mutated_png)
            return written

        out = os.path.join(tmp, "out")
        with patch("_write_new_bytes")(mutate_after_write):
            m = TOOL.main_export(ws, out, [])
        assert hit[0], "测试未命中复制期间改源窗口"
        item = find_png_card(m, "独立角色卡")
        assert item["pngSourceStable"] is False
        assert item["pngSourceStabilityReason"] == "changed_during_copy"
        assert "copiedPngRelPath" not in item and "pngSha256" not in item
        assert m["summary"]["allSourceFilesStable"] is False
        assert not any("独立角色卡" in p for p in out_files(out)), "changed_during_copy 仍把副本留在输出目录"
    print("PASS T7: 复制期间改源→changed_during_copy、刚写副本已清、总汇总 False")


def test_changed_during_extract():
    with tempfile.TemporaryDirectory(prefix="zd-1516-extractchange-") as tmp:
        ws, fixtures = build_basic_ws(tmp)
        root_path, _, _ = fixtures["root"]
        mutated_png, _ = card_png({"name": "读取期间被替换"}, color=b"\x00\x00\xff", keyword="ccv3")
        orig_read = TOOL.read_png_card_chunks

        def mutate_before_read(path):
            if os.path.normcase(os.path.realpath(path)) == os.path.normcase(os.path.realpath(root_path)):
                with open(root_path, "wb") as f:
                    f.write(mutated_png)
            return orig_read(path)

        out = os.path.join(tmp, "out")
        with patch("read_png_card_chunks")(mutate_before_read):
            m = TOOL.main_export(ws, out, [])
        item = find_png_card(m, "独立角色卡")
        assert item["pngSourceStable"] is False
        assert item["pngSourceStabilityReason"] == "changed_during_extract"
        assert item["sourceSha256Before"] == hashlib.sha256(fixtures["root"][1]).hexdigest()
        assert item["sourceSha256AfterExtract"] == hashlib.sha256(mutated_png).hexdigest()
        assert m["summary"]["allSourceFilesStable"] is False
        assert not any("独立角色卡" in p for p in out_files(out))
    print("PASS T3: 扫描前/提取后 SHA 不一致→changed_during_extract、总汇总 False、未导出混合版本")


def test_products_png_changed_after_copy():
    with tempfile.TemporaryDirectory(prefix="zd-1516-productchange-") as tmp:
        ws, fixtures = build_basic_ws(tmp)
        prod_path, _, _ = fixtures["prod"]
        mutated_png, _ = card_png({"name": "products复制后被替换"}, color=b"\xfe\x01\x02")
        orig_copy = TOOL._copy_verified

        def mutate_after_product_copy(src, out_root, rel_dest, kind, notes=None, expected_sha=None):
            entry, data = orig_copy(src, out_root, rel_dest, kind, notes, expected_sha)
            if kind == "default_product_file" and os.path.normcase(os.path.realpath(src)) == os.path.normcase(os.path.realpath(prod_path)):
                with open(prod_path, "wb") as f:
                    f.write(mutated_png)
            return entry, data

        out = os.path.join(tmp, "out")
        with patch("_copy_verified")(mutate_after_product_copy):
            m = TOOL.main_export(ws, out, [])
        item = find_png_card(m, "卡B")
        assert item["pngSourceStable"] is False
        assert item["pngSourceStabilityReason"] == "prior_copy_sha_mismatch"
        assert item["pngSha256"] == hashlib.sha256(fixtures["prod"][1]).hexdigest()
        assert item["sourceSha256Before"] == hashlib.sha256(mutated_png).hexdigest()
        assert m["summary"]["allSourceFilesStable"] is False
        assert not any("卡B" in p and p.endswith(".json") for p in out_files(out)), "已复制 PNG 与提取 JSON 来自不同版本"
    print("PASS T4: products 已复制 PNG 与扫描 SHA 不符→prior_copy_sha_mismatch、总汇总 False")


def test_png_failure_and_missing_paths():
    with tempfile.TemporaryDirectory(prefix="zd-1516-failure-") as tmp:
        ws, fixtures = build_basic_ws(tmp)
        root_path, _, _ = fixtures["root"]
        orig_read = TOOL.read_png_card_chunks

        def delete_before_read(path):
            if os.path.normcase(os.path.realpath(path)) == os.path.normcase(os.path.realpath(root_path)):
                os.remove(root_path)
            return orig_read(path)

        out = os.path.join(tmp, "out-missing-png")
        with patch("read_png_card_chunks")(delete_before_read):
            m = TOOL.main_export(ws, out, ["不存在的自定义落点"])
        item = find_png_card(m, "独立角色卡")
        assert item["pngSourceStable"] is False, "源 PNG 缺失必须明确 unstable"
        assert item["pngSourceStabilityReason"] == "changed_during_extract"
        assert (item.get("chunkError") or "").startswith("io_error:")
        assert m["summary"]["allSourceFilesStable"] is False
        assert any(e.get("kind") == "include_missing" for e in m["extra"]), "缺失 --include 路径仍按既有口径留痕"

        # 扫描前 SHA 读取即失败（源 PNG 不存在）：记录 source_sha_unavailable 且总汇总红
        ws2, fixtures2 = build_basic_ws(os.path.join(tmp, "sha-fail"))
        root2 = fixtures2["root"][0]
        base_sha = TOOL._sha256_file
        deleted = [False]

        def delete_on_first_sha(path):
            if not deleted[0] and os.path.normcase(os.path.realpath(path)) == os.path.normcase(os.path.realpath(root2)):
                deleted[0] = True
                os.remove(root2)
            return base_sha(path)

        with patch("_sha256_file")(delete_on_first_sha):
            m2 = TOOL.main_export(ws2, os.path.join(tmp, "out-sha-fail"), [])
        item2 = find_png_card(m2, "独立角色卡")
        assert item2["pngSourceStable"] is False
        assert item2["pngSourceStabilityReason"].startswith("source_sha_unavailable:")
        assert m2["summary"]["allSourceFilesStable"] is False

        # 坏签名 .png 不是卡 PNG：按既有口径忽略，不假报不稳
        ws2 = os.path.join(tmp, "ws-bad-sig")
        os.makedirs(ws2)
        with open(os.path.join(ws2, "坏文件.png"), "wb") as f:
            f.write(b"NOT_A_PNG")
        m2 = TOOL.main_export(ws2, os.path.join(tmp, "out-bad-sig"), [])
        assert m2["summary"]["cardPngCount"] == 0
        assert m2["summary"]["nonCardPngIgnoredCount"] == 1
        assert m2["summary"]["allSourceFilesStable"] is True
    print("PASS T5: 源 PNG 缺失/读盘失败→unstable＋总汇总 False；缺失 --include 留痕；坏签名 PNG 按旧口径忽略")


def test_cli_explicit_failure_on_unstable_png():
    with tempfile.TemporaryDirectory(prefix="zd-1516-cli-fail-") as tmp:
        ws, fixtures = build_basic_ws(tmp)
        root_path, _, _ = fixtures["root"]
        mutated_png, _ = card_png({"name": "CLI注入改动"}, color=b"\x11\x22\x33", keyword="ccv3")
        driver = os.path.join(tmp, "drive_inject.py")
        with open(driver, "w", encoding="utf-8", newline="\n") as f:
            f.write("\n".join([
                "# -*- coding: utf-8 -*-",
                "import importlib.util, os, sys",
                "spec = importlib.util.spec_from_file_location('tool', sys.argv[1])",
                "tool = importlib.util.module_from_spec(spec)",
                "spec.loader.exec_module(tool)",
                "orig = tool.read_png_card_chunks",
                "target = os.path.normcase(os.path.realpath(sys.argv[4]))",
                "payload = open(sys.argv[5], 'rb').read()",
                "def injected(path):",
                "    got = orig(path)",
                "    if os.path.normcase(os.path.realpath(path)) == target:",
                "        with open(target, 'wb') as h: h.write(payload)",
                "    return got",
                "tool.read_png_card_chunks = injected",
                "sys.exit(tool.main(['--workspace', sys.argv[2], '--out', sys.argv[3]]))",
                "",
            ]))
        payload_file = os.path.join(tmp, "mutated.png")
        with open(payload_file, "wb") as f:
            f.write(mutated_png)
        out = os.path.join(tmp, "out")
        proc = subprocess.run(
            [sys.executable, "-X", "utf8", driver, TOOL_PATH, ws, out, root_path, payload_file],
            stdout=subprocess.PIPE, stderr=subprocess.PIPE,
        )
        assert proc.returncode == 3, "不稳 PNG CLI 应明确失败 rc=3，实得 %d：%s" % (
            proc.returncode, proc.stdout.decode("utf-8", "replace")
        )
        assert "导出失败" in proc.stderr.decode("utf-8", "replace")
        with open(os.path.join(out, "manifest.json"), "r", encoding="utf-8") as f:
            m = json.load(f)
        assert m["summary"]["allSourceFilesStable"] is False
        assert find_png_card(m, "独立角色卡")["pngSourceStable"] is False
    print("PASS T6: 独立子进程 CLI 遇不稳 PNG→rc=3＋manifest allSourceFilesStable=False")


if __name__ == "__main__":
    test_stable_png_triple_sha_and_summary()
    test_changed_between_extract_and_copy()
    test_changed_during_copy_discards_written_copy()
    test_changed_during_extract()
    test_products_png_changed_after_copy()
    test_png_failure_and_missing_paths()
    test_cli_explicit_failure_on_unstable_png()
    print("ALL_1516_PNG_STABILITY_TESTS_PASS")
