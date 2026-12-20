// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十四批 · 跨轮压缩 carry（有界状态唯一载体）。
// 跨轮不保留整段历史：只留 quantized 膜电位/迹（各 n 字节，int8）＋窗口步数/累计计数。
// 字节数恒定 = 2*n + 24；windowSteps 恒在 0..1200；状态幅值恒有界（±4 / 0..4）。
package com.example.zhengdao.baopu.reservoir

internal class ReservoirCarry(
    val n: Int,
    val vQ: ByteArray,
    val traceQ: ByteArray,
    val windowSteps: Int,
    val totalSteps: Long,
    val windows: Int,
    val activeEvents: Long,
    val quietEvents: Long,
) {

    init {
        require(ReservoirParams.support(n)) { "carry 规模非法：$n" }
        require(vQ.size == n && traceQ.size == n) { "carry 数组长度必须为 $n" }
        require(windowSteps in 0..ReservoirParams.MAX_STEPS_PER_WINDOW) { "窗口步数越界：$windowSteps" }
    }

    /** 恒定有界字节数（不含 JVM 对象头）。 */
    val bytes: Int get() = vQ.size + traceQ.size + ReservoirParams.CARRY_HEADER_BYTES

    fun sameState(other: ReservoirCarry?): Boolean =
        other != null && n == other.n && windowSteps == other.windowSteps &&
            totalSteps == other.totalSteps && vQ.contentEquals(other.vQ) && traceQ.contentEquals(other.traceQ)

    companion object {
        /** 空状态（全 0）：窗步数 0。 */
        fun zero(n: Int): ReservoirCarry = ReservoirCarry(
            n = n,
            vQ = ByteArray(n),
            traceQ = ByteArray(n),
            windowSteps = 0,
            totalSteps = 0L,
            windows = 0,
            activeEvents = 0L,
            quietEvents = 0L,
        )

        /** 膜电位 [-4,4] → int8 [-127,127]。 */
        fun quantizeSigned(v: Float): Byte {
            val scaled = (v / ReservoirParams.CARRY_SCALE).coerceIn(-1f, 1f)
            return Math.round(scaled * 127f).toByte()
        }

        /** 迹 [0,4] → int8 [0,127]。 */
        fun quantizeUnit(trace: Float): Byte {
            val scaled = (trace / ReservoirParams.CARRY_SCALE).coerceIn(0f, 1f)
            return Math.round(scaled * 127f).toByte()
        }

        fun dequantizeSigned(b: Byte): Float = (b.toInt() / 127f) * ReservoirParams.CARRY_SCALE

        fun dequantizeUnit(b: Byte): Float = (b.toInt().coerceAtLeast(0) / 127f) * ReservoirParams.CARRY_SCALE
    }
}