// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
//! 986 spike：Kani 有界模型检查 harness（`json_escape`）。
//!
//! 整个模块只在 `cargo kani`（它注入 `--cfg kani`）下编译——
//! `cargo build` / `cargo test` / 生产 .so 一律不含此文件，零参与。
//!
//! 规模教训（CI 实测）：
//! - run #3：`String` 不实现 `kani::Arbitrary`（E0277）⇒ 改符号字节 + `from_utf8` 校验；
//! - run #5/#7/#8：`from_utf8_lossy` 的 fmt 替换机器、以及 `json_escape` 控制字符分支的
//!   `format!`（core::fmt 全套内联展开）把 CBMC 公式炸到 30 分钟不收敛。
//!   ⇒ 拆两个 proof：**A** 排除控制字符（不走 format!，输入放宽到 6 字节，快速收敛）；
//!     **B** 含控制字符全分支（输入压到 2 字节 + unescape 无嵌套循环，控制公式规模）。

use crate::json::json_escape;

/// 单个十六进制字符 → 数值；非法 → `None`。
fn hex_digit(h: char) -> Option<u32> {
    match h {
        '0'..='9' => Some(h as u32 - '0' as u32),
        'a'..='f' => Some(h as u32 - 'a' as u32 + 10),
        'A'..='F' => Some(h as u32 - 'A' as u32 + 10),
        _ => None,
    }
}

/// harness 侧的 unescape 预言机：只认 `json_escape` 会产出的转义形态，
/// 其余（裸引号、裸控制字符、未知转义）一律判非法 → `None`。
/// `\uXXXX` 的 4 位手工展开——避免嵌套循环把 CBMC 的 unwind 乘起来。
fn unescape(s: &str) -> Option<String> {
    let mut out = String::new();
    let mut chars = s.chars();
    while let Some(c) = chars.next() {
        match c {
            '\\' => match chars.next()? {
                '"' => out.push('"'),
                '\\' => out.push('\\'),
                'n' => out.push('\n'),
                'r' => out.push('\r'),
                't' => out.push('\t'),
                'u' => {
                    let h1 = chars.next()?;
                    let h2 = chars.next()?;
                    let h3 = chars.next()?;
                    let h4 = chars.next()?;
                    let v = hex_digit(h1)? * 0x1000
                        + hex_digit(h2)? * 0x100
                        + hex_digit(h3)? * 0x10
                        + hex_digit(h4)?;
                    out.push(char::from_u32(v)?);
                }
                _ => return None,
            },
            '"' => return None, // 裸引号 = 非法 JSON 体
            c if (c as u32) < 0x20 => return None, // 裸控制字符 = 非法
            c => out.push(c),
        }
    }
    Some(out)
}

/// Proof A（快速收敛版）：输入只含可打印字符 ⇒ `json_escape` 不走 `format!` 分支。
/// 覆盖 7 个分支里除控制字符外的全部（引号/反斜杠/\n\r\t 的转义形态由字面量分支照常触发——
/// 注意 \n 本身就是控制字符，所以 A 实际覆盖 "、\\、可打印透传三类；B 补其余）。
#[kani::proof]
#[kani::unwind(40)]
fn verify_json_escape_printable() {
    let arr: [u8; 6] = kani::any();
    let parsed = std::str::from_utf8(&arr);
    kani::assume(parsed.is_ok());
    let input: &str = parsed.unwrap();
    kani::assume(input.chars().all(|c| (c as u32) >= 0x20));
    let out = json_escape(input);
    // E2：输出不含任何原始控制字符。
    for c in out.chars() {
        assert!((c as u32) >= 0x20);
    }
    // E3：往返律。
    assert_eq!(unescape(&out).as_deref(), Some(input));
}

/// Proof B（全分支小规模版）：允许控制字符（走 `format!` 分支）。
/// run #11 实测 2 字节 + unwind 15 时 UTF-8 校验的嵌套循环 × fmt 展开仍在 35 分钟未收敛
/// ⇒ 压到 1 字节（单字符即可踩满 7 个 match 分支），UTF-8 校验退化为单次迭代。
#[kani::proof]
#[kani::unwind(12)]
fn verify_json_escape_full() {
    let arr: [u8; 1] = kani::any();
    let parsed = std::str::from_utf8(&arr);
    kani::assume(parsed.is_ok());
    let input: &str = parsed.unwrap();
    let out = json_escape(input);
    // E2：输出不含任何原始控制字符（JSON 注入面封死）。
    for c in out.chars() {
        assert!((c as u32) >= 0x20);
    }
    // E3：往返律 unescape(escape(s)) == s——转义无损、可逆、结构不逃逸。
    assert_eq!(unescape(&out).as_deref(), Some(input));
}
