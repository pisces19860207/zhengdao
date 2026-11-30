// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。

//! 986 spike：`rust/core/src/json.rs` 里 `json_escape` 的**逐字副本** + Creusot 契约。
//!
//! 函数体与生产版一字不差（含 `format!` 分支）；只额外挂了 `#[ensures]`。
//! 放在独立 crate 的原因见 `Cargo.toml` 顶部：生产源码受同源门禁管，spike 不许碰 .so。
//!
//! 期望结果是**证不出来**——本 crate 存在的意义就是把「证不出来」钉成可复现的原始输出
//! （V3 要求说清是浮点/unsafe/泛型中的哪一种）。结果见交付报告 §3.1。

use creusot_std::prelude::*;

/// JSON 字符串值转义：只动必须动的字符，其余（含中文）原样。
///
/// 契约（与生产版同义）：
/// - E1 输出字节数不减（转义只膨胀、不丢数据）；
/// - E2 输出不含任何原始控制字符（JSON 注入面封死——这是本函数的安全语义）。
#[ensures(result.len()@ >= s.len()@)]
#[ensures(forall<i: Int> 0 <= i && i < result.len()@ ==> (result.as_bytes()@[i])@ >= 0x20)]
pub fn json_escape(s: &str) -> String {
    let mut out = String::with_capacity(s.len() + 2);
    for c in s.chars() {
        match c {
            '"' => out.push_str("\\\""),
            '\\' => out.push_str("\\\\"),
            '\n' => out.push_str("\\n"),
            '\r' => out.push_str("\\r"),
            '\t' => out.push_str("\\t"),
            c if (c as u32) < 0x20 => out.push_str(&format!("\\u{:04x}", c as u32)),
            c => out.push(c),
        }
    }
    out
}
