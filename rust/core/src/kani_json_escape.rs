// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
//! 986 spike：Kani 有界模型检查 harness（`json_escape`）。
//!
//! 整个模块只在 `cargo kani`（它注入 `--cfg kani`）下编译——
//! `cargo build` / `cargo test` / 生产 .so 一律不含此文件，零参与。

use crate::json::json_escape;

/// harness 侧的 unescape 预言机：只认 `json_escape` 会产出的转义形态，
/// 其余（裸引号、裸控制字符、未知转义）一律判非法 → `None`。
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
                    let mut v: u32 = 0;
                    for _ in 0..4 {
                        let h = chars.next()?;
                        let d = match h {
                            '0'..='9' => h as u32 - '0' as u32,
                            'a'..='f' => h as u32 - 'a' as u32 + 10,
                            'A'..='F' => h as u32 - 'A' as u32 + 10,
                            _ => return None,
                        };
                        v = v * 16 + d;
                    }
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

#[kani::proof]
#[kani::unwind(40)]
fn verify_json_escape() {
    // Kani 0.68 实测：String 不实现 kani::Arbitrary（run #3 编译错误 E0277）
    // ⇒ 用符号字节向量 + lossy 转换造符号字符串（lossy 保证输入恒为合法 String）。
    // run #5 实测 12 字节 + unwind(90) 在 CI 30 分钟未跑完 ⇒ 缩到 6 字节（输出 ≤36 字符），
    // 有界检查的覆盖域本来就是「小输入全域」，6 字节足以踩到所有分支组合。
    let bytes: Vec<u8> = kani::vec::any_vec::<u8, 6>();
    let input = String::from_utf8_lossy(&bytes).into_owned();
    let out = json_escape(&input);
    // E2：输出不含任何原始控制字符（JSON 注入面封死）。
    for c in out.chars() {
        assert!((c as u32) >= 0x20);
    }
    // E3（比 E1 更强）：往返律 unescape(escape(s)) == s——转义无损、可逆、结构不逃逸。
    assert_eq!(unescape(&out), Some(input));
}
