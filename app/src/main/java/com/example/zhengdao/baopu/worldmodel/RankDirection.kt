// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百一十八批 · SNN 排序方向裁定（effortTier 极性 ＋ 下标干扰）的**单一真源**。
//
// 裁定结论（R2）：「时间预算＝没有」时先看**省力项** ⇒ 短选项档高、被提前。
// 所以 effortTier 极性 = 短高（3 最短 … 0 最长），与 933 旧实现（长=高）相反。
// 证据：1401 §七.2 立此存照的直觉 ＋ ChatGPT 12-19 审计 ＋ 本批 R2 判据，三方一致。
//
// 下标干扰（追加审计）：933 用 `if (index<2)` / `3-index` 伪造「前几个选项天然优先」，
// 排序器实际在排人为下标 ＋ 文本长度，不是选项语义。本批把两处 index 编码换成
// 不随原序变化的中性档；调解器的 relevanceTier 仍按「是否在 base 里」这一真实
// 业务语义取值（那不是下标，保留）。
//
// 放在 worldmodel 包（不是画像包）：SimStep/WorldModel 只读回显本真源，不 import
// 画像包；画像桥反过来委托本真源——单一真源，极性不会在两桥之间漂移。
// 零 Android / 零 IO / 零时钟 / 零画像符号。
package com.example.zhengdao.baopu.worldmodel

/** 排序方向真源：两个画像桥与推演/门面读数都取这里，单一真源，不漂移。 */
internal object RankDirection {

    /** 左相 relevanceTier 的中性档：不再按原始下标给「前两个天然高相关」。 */
    const val NEUTRAL_RELEVANCE: Int = 1

    /** 两个桥 ruleTier 的中性档：不再按原始下标递减。 */
    const val NEUTRAL_RULE: Int = 0

    /**
     * 选项长度 → 省力档（3 最短 … 0 最长）：越短档越高 → 放电越高 → 排越前。
     * 这就是 1418 对 933 旧极性（长=高）的取反；档位仍是 0..3 离散档，不是连续值。
     */
    fun effortTier(option: String): Int = when {
        option.length <= 2 -> 3
        option.length <= 4 -> 2
        option.length <= 8 -> 1
        else -> 0
    }

    /** 只读回显：门面与推演出口回显同一串，供真机/日志取证；不做任何判定。 */
    fun directionLine(): String =
        "排序方向[1418]:effortTier=短高(3短-0长),下标干扰=已去除(rel/rule不按原序)"
}
