// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 依据：982 派工单《时钟注入第一刀》——测试替身。
package com.example.zhengdao.baopu.science.time

/**
 * 固定时钟（982 · 测试替身）：把"现在"钉在任意值上，回放/超时/重试/节流
 * 从此都确定可断言——这就是 663 处直调挡住的"测试可注入"本身。
 *
 * 用法：`FixedClock(1_000L)` 起件；[advance] 模拟正常流逝（墙钟与单调钟同步走）；
 * 直接改 [now]／[uptime] 可模拟"墙钟被改时跳变"（未来判据迁单调钟时的病根素材）。
 */
internal class FixedClock(
    /** 墙钟当前值（测试可直改：模拟改时跳变）。 */
    var now: Long,
    /** 单调钟当前值（默认与墙钟同起点；测试可直改）。 */
    var uptime: Long = now,
) : Clock {
    override fun nowMillis(): Long = now

    override fun uptimeMillis(): Long = uptime

    /** 正常流逝：两个钟一起推进（现实里墙钟没被改时两者同步走）。 */
    fun advance(millis: Long) {
        now += millis
        uptime += millis
    }
}
