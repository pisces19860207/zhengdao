// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百三十批 · 931 用户画像真源：一条「用户实际表达」的形状。
//
// 为什么单独建这个类型（而不是直接喂档位）：真源的硬约束是「只从用户实际表达取」——
// 结构上有两道闸，缺一不可：
//   ① source 只有 SELF_REPORT（自述）与 REPLY（回话）两档——从枚举上就拿不到
//      930 角色人格 / 280 画像黑箱 / 模型推断的档，想凑也凑不出来；
//   ② quote 是用户的原话引用，非空——没有原话支撑的档位不算「实际表达」，intake 不收。
//
// 零 Android / 零 IO / 零时钟：atMs 由录入方给出。
package com.example.zhengdao.baopu.userprofile

import com.example.zhengdao.baopu.state.profile.UserValueAxis

/** 用户实际表达的来源：只有自述与回话两种（结构性排除 persona / 280 / 推断）。 */
internal enum class ExpressionSource {
    /** 用户自述（「我最看重家庭」这类主动陈述）。 */
    SELF_REPORT,

    /** 用户回话（对提问的回答里带出的档位）。 */
    REPLY,
}

/**
 * 一条用户实际表达：某轴 + 显式档位 + 用户原话引用 + 来源 + 表达时刻。
 *
 * 铁律（构造即校验）：
 *   · quote 不许空——没有原话引用的档位不是「用户实际表达」，不进 intake；
 *   · level 只取 1–3，与画像 UserValueWeight 的档位闭集一致（不放宽、不夹取）；
 *   · atMs > 0，观测时刻由录入方传入，本类型不读时钟。
 */
internal data class UserExpression(
    val axis: UserValueAxis,
    val level: Int,
    val quote: String,
    val source: ExpressionSource,
    val atMs: Long,
) {
    init {
        require(level in 1..3) { "表达档位越界（1–3）：$level" }
        require(quote.isNotBlank()) { "用户表达必须有原话引用（无引用不算实际表达）" }
        require(atMs > 0L) { "表达时刻不合法：$atMs" }
    }

    /** 与画像权重同一写法的可核对字样：「家庭 3」。 */
    fun line(): String = "${axis.label} $level"
}
