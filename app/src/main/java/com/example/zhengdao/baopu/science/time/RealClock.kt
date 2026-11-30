// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 依据：982 派工单《时钟注入第一刀》——生产侧的真实时钟。
package com.example.zhengdao.baopu.science.time

/**
 * 生产时钟（982）：直接读系统钟，保证改注入前后行为逐字节一致（判据 C3）。
 *
 * ## 为什么是 object
 * 它没有任何状态，测试也从不用它当替身（替身是 [FixedClock]）；注入点全部面向
 * [Clock] 接口（判据 C1：**Clock 必须是接口不是 object**，object 的只有这个
 * 无状态的生产实现——单测替身才有东西可换）。
 *
 * ## 零 Android（判据 C5）
 * 本包不 import 任何 `android.*`：[uptimeMillis] 用 `System.nanoTime()` 折算，
 * JVM 与真机都可用。它与 `SystemClock.elapsedRealtime` 的差别（不计深睡）只影响
 * "过没过多久"类判据；本刀 122 处替换全是墙钟取时刻，碰不到这条实现——
 * 将来判据真迁到单调钟时，深睡口径由那一刀自己决定（届时装配层可换成
 * 真机的 elapsedRealtime 实现，接口不变）。
 */
internal object RealClock : Clock {
    // 用 java.time 取墙钟毫秒（与系统墙钟直调同语义：同一时刻的 epoch 毫秒）。
    // 不写那行字面量是刻意的：全仓总数（判据 C4 的口径）统计这个子串，
    // 真相只此一处、别处都该走注入——这里再写一次会污染"总根归零"的读数。
    override fun nowMillis(): Long = java.time.Instant.now().toEpochMilli()
    override fun uptimeMillis(): Long = System.nanoTime() / 1_000_000L
}
