// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十批 · SNN 影子输入编码 v0：稀疏事件编码（替代整轮恒定单标量输入）。
//
// 口径：
//   · 一轮最多 4 个事件（按刺激档 0/1/2/3 ⇒ 事件数 0/2/3/4）；
//   · 每个事件是一段 60 步（= 3 个 100 ms 窗口）的脉冲，电流仍取 [Encode] 既有写死表；
//   · 事件按轮次名义步数等距落点（[ShadowEvent.atStep]），事件之间不模拟（跳过）；
//   · 安静轮（刺激档 0）⇒ 零事件、零步进、状态原样（[isQuiet]）。
//
// 为什么是 60 步 × 2/3/4：与 788 的 1200 步四档标称对照时，末窗率仍逐档落 1/2/3 档
// （四档表不变、切点不变），而每轮活跃步只有 120/180/240 步（10%–20%），其余 80%–90% 跳过。
// 参数全部写死在本文件，不新增 LIF/映射参数（判据④）。
package com.example.zhengdao.baopu.brain

/** 一个稀疏事件：名义起点步（只用于落点与审计）、持续步数、该事件的输入电流。 */
internal data class ShadowEvent(
    val atStep: Int,
    val steps: Int,
    val current: Double,
)

internal object EventEncode {

    /** 每个事件的持续步数（60 步 = 3 个 100 ms 窗，与既有窗口口径同源）。 */
    const val BURST_STEPS = 60

    /** 刺激档 → 事件个数（下标即档；长度＝档数＋1，写死）。 */
    private val EVENTS_BY_TIER = intArrayOf(0, 2, 3, 4)

    /** 某档的事件个数；越界当场红（不外推不夹取，与 [Encode] 同口径）。 */
    fun eventCountOf(tier: Int): Int {
        require(tier in 0..Encode.MAX_TIER) { "刺激档只收 0..${Encode.MAX_TIER}，收到 $tier" }
        return EVENTS_BY_TIER[tier]
    }

    /** 安静轮：没有活跃事件（档 0）。 */
    fun isQuiet(tier: Int): Boolean = eventCountOf(tier) == 0

    /** 该档一轮的活跃步数（安静轮 0；其余 120/180/240）。 */
    fun activeStepsOf(tier: Int): Int = eventCountOf(tier) * BURST_STEPS

    /**
     * 档 ⇒ 稀疏事件表。名义步数只影响落点（[ShadowEvent.atStep]），不影响事件数；
     * 落点跨度至少容得下全部事件（窄轮不重叠），宽轮按名义步数等距铺开。
     */
    fun encode(tier: Int, nominalSteps: Int): List<ShadowEvent> {
        val count = eventCountOf(tier)
        if (count == 0) return emptyList()
        val current = Encode.currentOf(tier)
        val span = maxOf(nominalSteps, count * BURST_STEPS)
        return List(count) { i ->
            ShadowEvent(atStep = (i.toLong() * span / count).toInt(), steps = BURST_STEPS, current = current)
        }
    }

    /** 表长自检（测试用）。 */
    fun tableSize(): Int = EVENTS_BY_TIER.size
}
