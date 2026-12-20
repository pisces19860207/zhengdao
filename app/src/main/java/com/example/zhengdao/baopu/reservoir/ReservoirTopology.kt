// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十四批 · 固定随机稀疏拓扑（冻结，不在线学习）。
// 每个神经元固定 16 条入边（无放回、不自连），权重按 E/I 符号固定、幅值由 seed 固定采样；
// 8 个输入通道各固定投射到 16 个神经元。同一 (n, seed) 永远是同一张图。
package com.example.zhengdao.baopu.reservoir

internal class ReservoirTopology(val n: Int, val seed: Long = ReservoirParams.SEED) {

    val excCount: Int = ReservoirParams.excitatory(n)
    val pre: ShortArray = ShortArray(ReservoirParams.synapses(n))
    val weight: FloatArray = FloatArray(ReservoirParams.synapses(n))
    val inputTargets: Array<IntArray> = Array(ReservoirParams.CHANNELS) { IntArray(ReservoirParams.INPUT_FAN_IN) }
    val inputWeights: Array<FloatArray> = Array(ReservoirParams.CHANNELS) { FloatArray(ReservoirParams.INPUT_FAN_IN) }

    init {
        require(ReservoirParams.support(n)) { "不支持的 reservoir 规模：$n" }
        val rng = ReservoirRng(seed xor (n.toLong() shl 32))
        buildRecurrent(rng)
        buildInputs(rng)
    }

    private fun buildRecurrent(rng: ReservoirRng) {
        val seen = BooleanArray(n)
        for (post in 0 until n) {
            java.util.Arrays.fill(seen, false)
            seen[post] = true
            var k = 0
            while (k < ReservoirParams.FAN_IN) {
                val source = rng.nextInt(n)
                if (seen[source]) continue
                seen[source] = true
                val idx = post * ReservoirParams.FAN_IN + k
                pre[idx] = source.toShort()
                weight[idx] = weightOf(source, post, rng)
                k++
            }
        }
    }

    private fun weightOf(source: Int, post: Int, rng: ReservoirRng): Float {
        val base = when {
            source < excCount && post < excCount -> W_EE
            source < excCount -> W_EI
            post < excCount -> W_IE
            else -> W_II
        }
        return base * (0.75f + 0.5f * rng.nextUnit())
    }

    private fun buildInputs(rng: ReservoirRng) {
        val seen = BooleanArray(n)
        for (c in 0 until ReservoirParams.CHANNELS) {
            java.util.Arrays.fill(seen, false)
            var k = 0
            while (k < ReservoirParams.INPUT_FAN_IN) {
                val target = rng.nextInt(n)
                if (seen[target]) continue
                seen[target] = true
                inputTargets[c][k] = target
                val mag = 0.28f + 0.32f * rng.nextUnit()
                inputWeights[c][k] = if (rng.nextUnit() < 0.75f) mag else -mag
                k++
            }
        }
    }

    /** 拓扑摘要（同 seed 同摘要、换 seed 不同）：FNV 混入每条边与每个输入位。 */
    fun digest(): Long {
        var hash = 0xcbf29ce484222325uL.toLong()
        for (i in pre.indices) {
            hash = mix(hash, pre[i].toLong())
            hash = mix(hash, weight[i].toRawBits().toLong())
        }
        for (c in inputTargets.indices) {
            for (k in inputTargets[c].indices) {
                hash = mix(hash, inputTargets[c][k].toLong())
                hash = mix(hash, inputWeights[c][k].toRawBits().toLong())
            }
        }
        return hash
    }

    private fun mix(hash: Long, value: Long): Long = (hash xor value) * 0x100000001b3L

    private companion object {
        const val W_EE = 0.050f
        const val W_EI = 0.070f
        const val W_IE = -0.080f
        const val W_II = -0.060f
    }
}