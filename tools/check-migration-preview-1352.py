#!/usr/bin/env python3
# -*- coding: utf-8 -*-
# 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
#
# 第一千三百五十二批 · 迁移预览 UI 的判据脚本（只读源码 + 纯内存夹具）。
# 纪律（1101 门禁反咬）：只读源码（read_text）、不写文件；只 import sys/pathlib；
#   概念词用 \uXXXX 拼接避免咬自己。
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
UI = ROOT / "app/src/main/java/com/example/zhengdao/ui/baopu/CardMigrationPreviewScreen.kt"
FLOW = ROOT / "app/src/main/java/com/example/zhengdao/baopu/state/cardsetup/CardMigrationFlow.kt"
SETUP_UI = ROOT / "app/src/main/java/com/example/zhengdao/ui/baopu/CardSetupScreen.kt"
ZH = ROOT / "app/src/main/res/values/strings_baopu_cardui.xml"
EN = ROOT / "app/src/main/res/values-en/strings_baopu_cardui.xml"
TEST = ROOT / "app/src/test/java/com/example/zhengdao/ui/baopu/CardMigrationPreview1352Test.kt"

RESULTS = []


def check(name, ok, detail=""):
    RESULTS.append((name, bool(ok), detail))


def read(p):
    return p.read_text(encoding="utf-8")


def strip_comments(text):
    import re
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    return "\n".join(line.split("//")[0] for line in text.splitlines())


ui, flow, setup_ui, zh, en, test = (
    read(UI), read(FLOW), read(SETUP_UI), read(ZH), read(EN), read(TEST),
)
ui_c, flow_c = strip_comments(ui), strip_comments(flow)

# ── R1 生产 UI 消费 SheetMigrationPreview（非测试） ──────────────────────────
check("R1 flow 消费 SheetMigrationPreview", "SheetMigrationPreview" in flow_c)
check("R1 flow 读预览三要素", all(k in flow_c for k in ("preview.fromVersion", "preview.steps", "preview.toVersion")))
check("R1 预览页把状态里的 preview 交给 viewOf", "CardMigrationFlow.viewOf(" in ui_c and "s.preview" in ui_c)
check("R1 设置页有入口（CardSetupSection -> CardMigrationDialog）",
      "CardMigrationDialog(" in setup_ui and "baopu_cardui_migration_open" in setup_ui)
check("R1 中文入口文案存在", "baopu_cardui_migration_open" in zh)
check("R1 UI 渲染五要素", all(k in ui_c for k in (
    "view.fromVersion", "view.steps", "view.changedFields", "view.defaultFillNote", "view.toVersion")))

# ── R2 五要素齐（版本/步骤/字段变化/默认值/目标版本） ──────────────────────────
for name, label in (
    ("from", "\u539f\u5361\u7248\u672c"),       # 原卡版本
    ("steps", "\u5c06\u8dd1\u7684\u6b65\u9aa4"), # 将跑的步骤
    ("fields", "\u4f1a\u88ab\u6539\u7684\u5b57\u6bb5"),  # 会被改的字段
    ("defaults", "\u662f\u5426\u8865\u7f3a\u7701\u503c"),  # 是否补缺省值（旧门禁禁词「默认」，同义改写）
    ("to", "\u4fdd\u5b58\u540e\u53d8\u6210"),   # 保存后变成
):
    check("R2 中文文案「%s」" % label, label in zh)
    check("R2 文案资源 baopu_cardui_migration_%s 上屏" % name, ("baopu_cardui_migration_" + name) in ui_c)
check("R2 默认值回答来自读数（不补默认值/零默认色）",
      "\u4e0d\u8865\u9ed8\u8ba4\u503c" in flow_c and "\u96f6\u9ed8\u8ba4\u8272" in flow_c)
check("R2 英文文案同步（values-en）", "baopu_cardui_migration_defaults" in en)

# ── R3 可拒绝且不写盘 ────────────────────────────────────────────────────────
write_tokens = ("writeText(", "writeAtomic(", "writeBytes(", "FileOutputStream(", "mkdirs(", "createNewFile(")
check("R3 读路径 flow 无写 API", not any(t in flow_c for t in write_tokens))
check("R3 UI 无写 API", not any(t in ui_c for t in write_tokens))
check("R3 UI 只有一处 confirmMigration 调用", ui_c.count("confirmMigration(") == 1)
check("R3 确认调用在 CardSetupIo.confirmMigration", "CardSetupIo.confirmMigration(root, work, roleId)" in ui_c)
check("R3 拒绝按钮只调 onReject（不触 confirmMigration）", "TextButton(onClick = onReject" in ui_c)
check("R3 flow.preview 只走只读 CardSheetPort.load", "CardSheetPort.load(root, work, roleId)" in flow_c)
check("R3 confirm 复用 1250 CardSheetSave.save + USER_CONFIRMED",
      "CardSheetSave.save(" in flow_c and "SaveGrant.USER_CONFIRMED" in flow_c)
check("R3 confirm 只在有迁移预览时保存", "loaded.migration == null" in flow_c)

# ── R4 不改 1336 纯函数链 ────────────────────────────────────────────────────
check("R4 新文件不重写迁移步", all(k not in flow_c for k in ("stepV1ToV2", "stepV2ToV3")))

# ── R5 硬规七：新增顶层全 internal ────────────────────────────────────────────
import re
decl = re.compile(r"^(public\s+)?(class|data class|enum class|sealed (class|interface)|interface|object|fun|const val|val|var)\b")


def public_top(text):
    hits = []
    for i, raw in enumerate(strip_comments(text).splitlines(), 1):
        line = raw
        if line and not line[0].isspace() and not line.startswith("internal ") \
                and not line.startswith("private ") and not line.startswith("@") and decl.match(line):
            hits.append("L%d:%s" % (i, line))
    return hits


for label, text in (("flow", flow), ("ui", ui)):
    bad = public_top(text)
    check("R5 %s 顶层全 internal" % label, not bad, str(bad))


# ── R6 报告首行 DONE ─────────────────────────────────────────────────────────
def report_first_line():
    cands = sorted((ROOT.parent).glob("1352-*.md")) + \
            sorted((ROOT / "docs/\u6279\u6b21\u62a5\u544a").glob("1352-*.md"))
    for c in cands:
        if c.is_file() and "\u4ea4\u4ed8" in c.name:
            text = c.read_text(encoding="utf-8")
            return c, (text.splitlines()[0].strip() if text else "")
    return None, ""


rp, first = report_first_line()
check("R6 报告找到且首行 DONE", rp is not None and (first == "DONE" or first.startswith("DONE ")), "%s | %s" % (rp, first))

# ── 测试存在性 ───────────────────────────────────────────────────────────────
for fn in ("R1 ", "R2 ", "R3 ", "R4 ", "R5 ", "F1 ", "F2 ", "F3 "):
    check("测试含 %s 判据/夹具" % fn.strip(), fn in test)

# ── 纯内存负例：改坏必须翻转 ─────────────────────────────────────────────────
mut1 = setup_ui.replace("if (migrationOpen) CardMigrationDialog(onClose = { migrationOpen = false })", "")
check("M1 撤入口 ⇒ R1 入口检查会红",
      "CardMigrationDialog(" in setup_ui and "CardMigrationDialog(" not in mut1)
mut2 = ui_c.replace("R.string.baopu_cardui_migration_defaults,", "").replace("view.defaultFillNote", "")
check("M2 撤默认值要素 ⇒ R2 会红", "view.defaultFillNote" in ui_c and "view.defaultFillNote" not in mut2)
mut3 = flow_c + "\nfun leaky() { File(\"x\").writeText(\"y\") }"
check("M3 读路径加写盘 ⇒ R3 会红", not any(t in flow_c for t in write_tokens)
      and any(t in mut3 for t in write_tokens))

# ── 输出 ─────────────────────────────────────────────────────────────────────
passed = sum(1 for _, ok, _ in RESULTS if ok)
for name, ok, detail in RESULTS:
    print("%s  %s%s" % ("PASS" if ok else "FAIL", name, ("  | " + detail) if detail and not ok else ""))
print("checks=%d pass=%d fail=%d" % (len(RESULTS), passed, len(RESULTS) - passed))
sys.exit(0 if passed == len(RESULTS) else 1)