#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""973·三类欠账 校验器（纯标准库）。

模式：
  --check     验 docs/批次报告/973-三类欠账-交付-2026-11-29.md ＋ docs/索引-按域.md 标记（F6 绿）
  --selftest  内置夹具 F1–F6＋变异 V1–V3 自测（该红的红，负例没咬中＝自测红）

判据（T1–T5）：
  T1 三类清单每单一行：§1.3 恰 176 行、§2 恰 8 行、§3.1 恰 152 行，单号与批1名单（013ece69d）一致
  T2 A级 ≤20 且＝钉死名单；B级只在索引标「无报告·已合」
  T3 8 单各有裁定（追单＝谁做/做什么/前置；销单＝为什么不做）；「再看看」⇒ 红
  T4 152 单带 absent(reason)；抽样恰 15 且各有结论（真找不到/其实做了）
  T5 只 docs：本工具只读校验，不改任何文件

名单来源：971·批1 `013ece69d` 的 docs/reports/INDEX.md 与 tools/report-index.py --scan JSON
（wt-971 复跑分布 176/8/64/152 与批1逐项一致后钉死于此；改动此处＝改判，须先过批2 扩扫）。
"""
import argparse
import os
import re
import sys
import tempfile

sys.stdout.reconfigure(encoding='utf-8')

WT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
REPORT = os.path.join(WT, 'docs', '批次报告', '973-三类欠账-交付-2026-11-29.md')
INDEX = os.path.join(WT, 'docs', '索引-按域.md')

# 三类名单钉死快照（2026-11-29 wt-971 重跑批1 --scan，与 013ece69d 分布逐项一致；改此名单＝改判，须先过批2扩扫）
# 三类名单钉死快照（2026-11-29 wt-971 重跑批1 --scan，与 013ece69d 分布逐项一致；改此名单＝改判，须先过批2扩扫）
YIHE_176 = [
    241, 242, 243, 245, 246, 248, 249, 250, 253, 255, 256, 258, 259, 261,
    262, 264, 265, 266, 268, 270, 276, 280, 281, 282, 290, 293, 295, 296,
    298, 301, 303, 311, 313, 314, 315, 316, 319, 323, 324, 325, 326, 327,
    328, 329, 330, 331, 332, 335, 336, 337, 339, 340, 342, 343, 345, 346,
    347, 352, 358, 361, 363, 366, 372, 373, 374, 375, 376, 379, 385, 400,
    403, 404, 405, 407, 412, 413, 426, 427, 428, 430, 434, 437, 441, 442,
    450, 452, 454, 465, 466, 490, 491, 493, 494, 495, 500, 513, 528, 536,
    539, 541, 543, 544, 563, 564, 565, 567, 570, 573, 574, 585, 586, 587,
    588, 589, 591, 593, 599, 600, 601, 605, 606, 607, 609, 611, 613, 617,
    618, 619, 620, 621, 625, 627, 628, 631, 632, 633, 634, 635, 636, 638,
    640, 642, 643, 647, 651, 681, 691, 696, 713, 727, 735, 746, 844, 853,
    857, 862, 865, 869, 876, 878, 897, 903, 905, 906, 920, 921, 927, 934,
    935, 937, 940, 941, 942, 946, 954, 960,
]
WEIHE_8 = [247, 925, 931, 936, 944, 953, 956, 959]
WUZONG_152 = [
    267, 305, 318, 338, 355, 397, 402, 414, 416, 425, 439, 444, 446, 448,
    472, 476, 478, 483, 487, 488, 489, 497, 519, 522, 545, 553, 554, 556,
    562, 566, 569, 575, 579, 580, 581, 582, 583, 592, 594, 595, 596, 598,
    604, 608, 650, 652, 653, 656, 659, 664, 667, 668, 679, 687, 688, 692,
    693, 695, 698, 699, 701, 702, 712, 720, 721, 726, 732, 737, 742, 743,
    744, 748, 749, 754, 761, 768, 769, 770, 771, 776, 777, 779, 782, 783,
    784, 785, 787, 789, 791, 793, 794, 799, 801, 802, 803, 807, 809, 813,
    814, 816, 820, 823, 824, 825, 828, 830, 836, 841, 842, 843, 845, 846,
    847, 849, 859, 861, 863, 864, 867, 868, 871, 872, 874, 875, 877, 879,
    889, 891, 892, 893, 898, 899, 901, 902, 908, 909, 910, 911, 912, 913,
    914, 916, 917, 919, 922, 923, 929, 932, 933, 949, 955, 957,
]
GRADE_A_20 = []


def load_sets():
    """默认用钉死快照；设 ZD_973_SCAN 指向批1 --scan JSON 时以机读名单复核（应逐项一致）。"""
    global YIHE_176, WEIHE_8, WUZONG_152, GRADE_A_20
    import json
    scan_path = os.environ.get('ZD_973_SCAN')
    if scan_path and os.path.exists(scan_path):
        recs = json.load(open(scan_path, encoding='utf-8'))['recs']
        y = sorted(int(k) for k, v in recs.items() if v['cls'] == '无报告·已合')
        w8 = sorted(int(k) for k, v in recs.items() if v['cls'] == '无报告·未合')
        wz = sorted(int(k) for k, v in recs.items() if v['cls'] == '无报告·无踪')
        assert (y, w8, wz) == (sorted(YIHE_176), sorted(WEIHE_8), sorted(WUZONG_152)),             '机读名单与钉死快照不一致——名单被改动，先过批2再改'
    GRADE_A_20 = [242, 249, 255, 256, 259, 266, 282, 311, 316, 323, 335, 340,
                  442, 465, 495, 500, 574, 600, 627, 905]
    assert len(YIHE_176) == 176 and len(WEIHE_8) == 8 and len(WUZONG_152) == 152
    assert len(GRADE_A_20) == 20 and set(GRADE_A_20) <= set(YIHE_176)


def _section(text, start, end):
    i = text.find(start)
    j = text.find(end, i + len(start)) if i >= 0 else -1
    if i < 0 or j < 0:
        return None
    return text[i + len(start):j]


def parse_report(text):
    out = {'raw': text}
    s176 = _section(text, '### 1.3 176 全量分级表（每单一行）', '**B级 156 处置**')
    s8 = _section(text, '## 2. ② 无报告·未合 8 单逐单裁定', '**裁定说明**')
    s152 = _section(text, '### 3.1 152 全量 absent 表（每单一行）', '### 3.2')
    ssmp = _section(text, '### 3.2 抽样 15 人工翻结论', '### 3.3')
    out['sections_ok'] = all(s is not None for s in (s176, s8, s152, ssmp))
    grades = {}
    for line in (s176 or '').splitlines():
        parts = line.split('|')
        if len(parts) == 8 and parts[1].strip().isdigit():
            grades[parts[1].strip()] = parts[6].strip()
    out['grades'] = grades
    adj = {}
    for line in (s8 or '').splitlines():
        parts = line.split('|')
        if len(parts) == 9 and parts[1].strip().isdigit():
            adj[parts[1].strip()] = tuple(p.strip() for p in parts[4:8])
    out['adj'] = adj
    absent = {}
    for line in (s152 or '').splitlines():
        parts = line.split('|')
        if len(parts) == 7 and parts[1].strip().isdigit():
            absent[parts[1].strip()] = parts[5].strip()
    out['absent'] = absent
    samples = []
    if ssmp:
        for m in re.finditer(r'^#### 抽样#(\d+) · 单号 (\d+) · 结论＝(.+?)（证据强度：(.+?)）\s*$', ssmp, re.M):
            blk_end = ssmp.find('#### 抽样#', m.end())
            blk = ssmp[m.end():blk_end if blk_end >= 0 else len(ssmp)]
            ev = re.search(r'依据＝(.+)', blk)
            samples.append({'n': int(m.group(1)), 'no': m.group(2), 'verdict': m.group(3),
                            'conf': m.group(4), 'ev': ev.group(1).strip() if ev else ''})
    out['samples'] = samples
    return out


def parse_index_marks(text):
    marks = {}
    for line in text.splitlines():
        parts = line.split('|')
        if len(parts) == 6 and parts[1].strip().isdigit():
            c4 = parts[4]
            if '无报告·已合·A(973)' in c4:
                marks[parts[1].strip()] = 'A'
            elif '无报告·已合·B' in c4:
                marks[parts[1].strip()] = 'B'
            elif '无报告·已合' in c4:
                marks[parts[1].strip()] = '?'
    return marks


def check(report_text, index_text):
    """返回违规列表 [(代码, 说明)]；空列表＝F6 绿。"""
    v = []
    r = parse_report(report_text)
    if not r['sections_ok']:
        v.append(('F1', '报告四节锚点缺失（§1.3/§2/§3.1/§3.2）'))
        return v
    # F1/T1 覆盖：三类名单每单一行、无多无漏无重
    for name, got, want in (('§1.3/176', sorted(map(int, r['grades'])), YIHE_176),
                            ('§2/8', sorted(map(int, r['adj'])), WEIHE_8),
                            ('§3.1/152', sorted(map(int, r['absent'])), WUZONG_152)):
        if got != want:
            miss = set(want) - set(got)
            extra = set(got) - set(want)
            v.append(('F1', f'{name} 覆盖不齐：缺 {len(miss)}（如 {sorted(miss)[:5]}）多 {len(extra)}（如 {sorted(extra)[:5]}）'))
    # F2/T2 A 级分级：恰钉死 20、无超编、无错分
    got_a = sorted(int(k) for k, g in r['grades'].items() if g == 'A')
    if got_a != sorted(GRADE_A_20):
        v.append(('F2', f'A 级名单不符：报告 A={len(got_a)} 个 {got_a[:8]}…，钉死={sorted(GRADE_A_20)[:8]}…（>20 或错分）'))
    # F3/T3 8 单裁定：追单有谁做/做什么/前置，销单有理由；禁「再看看」（只扫裁定表格行，规则散文行不算）
    s8_text = _section(report_text, '## 2. ② 无报告·未合 8 单逐单裁定', '**裁定说明**') or ''
    s8_rows = [ln for ln in s8_text.splitlines() if ln.startswith('|')]
    if any('再看看' in ln for ln in s8_rows):
        v.append(('F3', '裁定行出现「再看看」＝未裁定'))
    if set(r['adj']) != set(map(str, WEIHE_8)):
        v.append(('F3', f'8 单裁定缺失：现有 {len(r["adj"])} 行，缺 {sorted(set(map(str, WEIHE_8)) - set(r["adj"]))[:5]}'))
    for no, (adj, who, what, pre) in r['adj'].items():
        if adj.startswith('追单'):
            if not who or not what:
                v.append(('F3', f'{no} 追单缺谁做/做什么'))
            if not pre:
                v.append(('F3', f'{no} 追单缺前置'))
        elif adj.startswith('销单'):
            if len(what) < 12:
                v.append(('F3', f'{no} 销单缺理由'))
        else:
            v.append(('F3', f'{no} 裁定词非追单/销单：{adj}'))
    # F4/T4 152 absent(reason)
    for no, reason in r['absent'].items():
        if not re.search(r'absent\([^)]{6,}\)', reason):
            v.append(('F4', f'{no} 缺 absent(reason) 或括号为空'))
    # F5/T4 抽样恰 15 且各有结论
    if len(r['samples']) != 15:
        v.append(('F5', f'抽样 {len(r["samples"])} ≠ 15'))
    for s in r['samples']:
        if s['verdict'] not in ('真找不到', '其实做了'):
            v.append(('F5', f"抽样#{s['n']}（{s['no']}）结论非二选一：{s['verdict']}"))
        if len(s['ev']) < 10:
            v.append(('F5', f"抽样#{s['n']}（{s['no']}）缺依据"))
    # F6/T2 索引标记：176 行全标、A/B 与报告分级一致、无多标
    marks = parse_index_marks(index_text)
    if set(marks) != set(map(str, YIHE_176)):
        v.append(('F6', f'索引标记集合不符：标了 {len(marks)} 行，应恰 176 行（无报告·已合）'))
    else:
        bad = [k for k, g in marks.items() if g != r['grades'].get(k)]
        if bad:
            v.append(('F6', f'索引标记与报告分级不一致：{bad[:5]}'))
    return v


def _variant(report_text, index_text, kind):
    """为 selftest 生成负例变体（全部落在临时副本，不动真件）。"""
    if kind == 'F1':  # 只处理 100 单：§3.1 砍到 100 行
        s = _section(report_text, '### 3.1 152 全量 absent 表（每单一行）', '### 3.2')
        lines = [ln for ln in s.splitlines() if ln.startswith('|') and ln.split('|')[1].strip().isdigit()]
        keep = '\n'.join(lines[:100])
        return report_text.replace(s, s.replace('\n'.join(lines), keep)), index_text
    if kind in ('F2', 'V1'):  # F2 夹具／V1 变异：176 全算 A ⇒ F2 红
        s = _section(report_text, '### 1.3 176 全量分级表（每单一行）', '**B级 156 处置**')
        return report_text.replace(s, s.replace('| B |', '| A |')), index_text
    if kind == 'F3':  # 未合单写「再看看」
        s = _section(report_text, '## 2. ② 无报告·未合 8 单逐单裁定', '**裁定说明**')
        lines = s.splitlines()
        for i, ln in enumerate(lines):
            if ln.startswith('| 925 '):
                parts = ln.split('|')
                parts[5] = ' 再看看 '
                lines[i] = '|'.join(parts)
                break
        return report_text.replace(s, '\n'.join(lines)), index_text
    if kind == 'F4':  # 无踪无 reason
        s = _section(report_text, '### 3.1 152 全量 absent 表（每单一行）', '### 3.2')
        lines = s.splitlines()
        for i, ln in enumerate(lines):
            if ln.startswith('| 770 '):
                lines[i] = '| 770 | ⑩ 工具与构建 | L733 | 待派 | （略） |'
                break
        return report_text.replace(s, '\n'.join(lines)), index_text
    if kind == 'F5':  # 抽样无结论（单条）
        return report_text.replace('结论＝其实做了（证据强度：硬）', '结论＝待查（证据强度：硬）', 1), index_text
    if kind == 'V2':  # 删 8 单裁定 ⇒ F1+F3 红
        s = _section(report_text, '## 2. ② 无报告·未合 8 单逐单裁定', '**裁定说明**')
        rows = [ln for ln in s.splitlines() if ln.startswith('|') and ln.split('|')[1].strip().isdigit()]
        return report_text.replace(s, s.replace('\n'.join(rows), '')), index_text
    if kind == 'V3':  # 抽样全不写结论 ⇒ F5 红
        import re as _re
        return _re.sub(r'结论＝(其实做了|真找不到)（证据强度：[硬弱]）', '结论＝（略）', report_text), index_text
    raise ValueError(kind)


def selftest():
    load_sets()
    with io_open(REPORT) as f:
        report_text = f.read()
    with io_open(INDEX) as f:
        index_text = f.read()
    base = check(report_text, index_text)
    ok = True
    print('正例（该绿）：')
    if base:
        ok = False
        for code, msg in base:
            print(f'  ❌ F6 基线检查竟有违规：{code} {msg}')
    else:
        print('  ✅ F6 真件全绿（三类齐＋分级对＋标记对）')
    cases = [('F1', 'F1'), ('F2', 'F2'), ('F3', 'F3'), ('F4', 'F4'), ('F5', 'F5'),
             ('V1', 'F2'), ('V2', 'F3'), ('V3', 'F5')]
    print('负例（该红——没咬中＝自测红）：')
    for kind, want_code in cases:
        rt, it = _variant(report_text, index_text, kind)
        codes = {c for c, _ in check(rt, it)}
        if want_code in codes:
            print(f'  ✅ {kind} ⇒ {want_code} 红（咬中）')
        else:
            ok = False
            print(f'  ❌ {kind} ⇒ 未咬中 {want_code}（实际红：{sorted(codes) or "全绿!"}）')
    print('--selftest：', '绿（全部咬中）' if ok else '红（有夹具失守）')
    return 0 if ok else 1


def io_open(path):
    import io
    return io.open(path, encoding='utf-8')


def main():
    ap = argparse.ArgumentParser(description='973·三类欠账 校验器（check/selftest）')
    ap.add_argument('--check', action='store_true', help='验真件：报告三节＋索引标记（F6）')
    ap.add_argument('--selftest', action='store_true', help='F1–F6 夹具＋V1–V3 变异自测')
    a = ap.parse_args()
    load_sets()
    if a.selftest:
        sys.exit(selftest())
    if a.check:
        with io_open(REPORT) as f:
            rt = f.read()
        with io_open(INDEX) as f:
            it = f.read()
        v = check(rt, it)
        if v:
            for code, msg in v:
                print(f'RED {code}: {msg}')
            sys.exit(1)
        print('GREEN：三类清单 176/8/152 每单一行＋A 级恰 20 与索引标记一致＋8 单裁定齐＋152 absent 齐＋抽样 15 有结论')
        sys.exit(0)
    ap.print_help()


if __name__ == '__main__':
    main()
