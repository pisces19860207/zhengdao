// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十四批 · 确定性伪随机（SplitMix64）。
// 只给固定随机拓扑采样用：同一 seed 必得同一张图；不依赖平台哈希、不读时钟。
package com.example.zhengdao.baopu.reservoir

internal class ReservoirRng(seed: Long) {

    private var state: Long = if (seed == 0L) GOLDEN else seed

    fun nextLong(): Long {
        state += GOLDEN
        var z = state
        z = (z xor (z ushr 30)) * MIX_A
        z = (z xor (z ushr 27)) * MIX_B
        return z xor (z ushr 31)
    }

    /** 0 until bound。 */
    fun nextInt(bound: Int): Int {
        require(bound > 0) { "bound 必须为正：$bound" }
        return ((nextLong() ushr 1) % bound).toInt()
    }

    /** [0, 1) 均匀。 */
    fun nextUnit(): Float = ((nextLong() ushr 40).toInt() / SCALE).coerceIn(0f, 0.999999f)

    /** [-1, 1) 对称。 */
    fun nextSigned(): Float = nextUnit() * 2f - 1f

    private companion object {
        val GOLDEN = 0x9E3779B97F4A7C15uL.toLong()
        val MIX_A = 0xBF58476D1CE4E5B9uL.toLong()
        val MIX_B = 0x94D049BB133111EBuL.toLong()
        const val SCALE = 8388608f
    }
}