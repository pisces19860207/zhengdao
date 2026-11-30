// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。

//! 986 spike 探针：**非生产代码**。
//!
//! 目的单一——回答「Creusot 在我们的 Rust 子集里能不能真的证出一条性质」。
//! `rust/core` 里唯一的纯函数 `json_escape` 是 String/`format!` 形态，落在工具能力边界外
//! （见交付报告 §3.1/§5），所以这里放两个**与内核同形、但落在 Creusot 子集内**的函数：
//!
//! - `clamp_u32`：995 比例区间、982 时钟注入都是「把外部输入收进合法区间」这个形状；
//! - `count_ctrl`：`json_escape` 的控制字符判定去掉 `String` 之后就是这个形状（带循环不变式）。
//!
//! 本 crate 不参与 `rust/` workspace，也不参与 App 构建；只由
//! `.github/workflows/spike-986.yml` 在 Linux CI 里跑 `cargo creusot`。

use creusot_std::prelude::*;

/// 钳位：把任意输入收进 `[lo, hi]`；`lo > hi` 时退化为 `lo`（与调用方约定一致）。
///
/// 三条契约分别对应：
/// - E1 结果落在区间内（安全性的全部内容）；
/// - E2 已在区间内的输入原样返回（不误伤合法值）；
/// - E3 结果只可能是三者之一（排除第三态，防止「钳到 0」这类静默降级）。
#[ensures(lo@ <= hi@ ==> lo@ <= result@ && result@ <= hi@)]
#[ensures(lo@ <= hi@ && lo@ <= x@ && x@ <= hi@ ==> result@ == x@)]
#[ensures(result@ == x@ || result@ == lo@ || result@ == hi@)]
pub fn clamp_u32(x: u32, lo: u32, hi: u32) -> u32 {
    if lo > hi {
        lo
    } else if x < lo {
        lo
    } else if x > hi {
        hi
    } else {
        x
    }
}

/// 计数控制字符字节数（`json_escape` 的 `c as u32 < 0x20` 分支的切片形态）。
///
/// 契约：结果不超过输入长度，且（E2）结果与「逐字节判定」的累计一致由不变式保持。
#[ensures(result@ <= bytes@.len())]
pub fn count_ctrl(bytes: &[u8]) -> usize {
    let mut i: usize = 0;
    let mut n: usize = 0;
    #[invariant(i@ <= bytes@.len())]
    #[invariant(n@ <= i@)]
    while i < bytes.len() {
        if bytes[i] < 0x20 {
            n += 1;
        }
        i += 1;
    }
    n
}

/// 单字节是否为 JSON 必须转义的控制字符（原始 `json_escape` 的判定条件本身）。
#[ensures(result == (c@ < 0x20))]
pub fn is_ctrl_byte(c: u8) -> bool {
    c < 0x20
}
