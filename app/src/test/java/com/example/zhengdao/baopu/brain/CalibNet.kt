// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百二十八批 · 规模标定实验镜像。逐行镜像生产 ShadowNet + LifNeuron，
// 所有物理参数读 LifParams（单一真源）；本文件只在测试侧，不进生产、不被源码门禁扫。
//
// 与生产的唯一差异（实验自由度）：
//   1. nTotal/nExc 可传入 ⇒ 能实测 64/256/1024 三档规模（生产 N_TOTAL=64 钉死不动）；
//   2. phase∈[0,1) 初始相位 ⇒ 固定拓扑、只变初始膜电位，测"重复跑"的抖动；
//   3. 记录兴奋/抑制群分步放电 ⇒ 供 E/I ratio 代理量候选。
//
// 硬校验：phase=0 且 nTotal=64 时，本镜像的帧必须与生产 ShadowNet 逐字相同
// （见 ScaleCalibrationTest.镜像一致性_与生产逐帧相同），常量或公式抄错会当场红。
package com.example.zhengdao.baopu.brain

import kotlin.random.Random

internal class CalibNet(
    zoneId: String,
    seed: Long = LifParams.SEED,
    /** 初始相位 [0,1)：0 ⇒ 初始膜电位=V_REST，与生产一致。 */
    val phase: Double = 0.0,
    /** 初始相位的膜电位幅度（0 ⇒ 与生产完全一致）。 */
    val phaseAmp: Double = 0.0,
    /** 规模；64 为生产值，256/1024 为实验档。 */
    val nTotal: Int = LifParams.N_TOTAL,
    /** 兴奋群数量；默认 3/4（保持生产 48/64 比例）。 */
    val nExc: Int = (nTotal * LifParams.N_EXC / LifParams.N_TOTAL),
) {
    private val nInh = nTotal - nExc
    private val rng = Random(seed xor fnv1a(zoneId))
    private val bias = DoubleArray(nTotal) { (rng.nextDouble() * 2 - 1) * BIAS_MAX }
    private val exc = BooleanArray(nTotal) { it < nExc }
    private val pre = Array(nTotal) { IntArray(LifParams.FAN_IN) }
    private val w = Array(nTotal) { DoubleArray(LifParams.FAN_IN) }
    private val v = DoubleArray(nTotal)
    private val theta = DoubleArray(nTotal) { LifParams.THETA_BASE }
    private val refr = IntArray(nTotal)
    private val spikes = IntArray(nTotal)
    private val lastSpikes = BooleanArray(nTotal)
    private val current = DoubleArray(nTotal)

    init {
        require(phase in 0.0..1.0) { "初始相位须在 0..1，收到 $phase" }
        require(nTotal > LifParams.FAN_IN && nExc > 0 && nInh > 0) { "规模非法：$nTotal/$nExc" }
        // 拓扑采样次序与 ShadowNet.buildTopology 完全一致（先 bias、再逐 post 无放回采样入边）
        val seen = BooleanArray(nTotal)
        for (post in 0 until nTotal) {
            java.util.Arrays.fill(seen, false)
            seen[post] = true
            var k = 0
            while (k < LifParams.FAN_IN) {
                val s = rng.nextInt(nTotal)
                if (seen[s]) continue
                seen[s] = true
                pre[post][k] = s
                w[post][k] = weightOf(s, post)
                k++
            }
        }
        // 初始相位：全体神经元同一偏移（phase=0 ⇒ V_REST，与生产一致）
        val v0 = LifParams.V_REST + phaseAmp * phase
        java.util.Arrays.fill(v, v0)
    }

    private fun weightOf(s: Int, post: Int): Double = when {
        exc[s] && exc[post] -> W_EE
        exc[s] -> W_EI
        exc[post] -> W_IE
        else -> W_II
    }

    /** 镜像 LifNeuron.step：先回落阈值→不应期→泄漏→放电。 */
    private fun stepOne(i: Int, dtMs: Double): Boolean {
        theta[i] -= (dtMs / LifParams.TAU_ADAPT_MS) * (theta[i] - LifParams.THETA_BASE)
        if (theta[i] < LifParams.THETA_BASE) theta[i] = LifParams.THETA_BASE
        if (refr[i] > 0) { refr[i]--; v[i] = LifParams.V_RESET; return false }
        val leak = dtMs / LifParams.TAU_M_MS
        v[i] += leak * (-v[i] + current[i])
        if (v[i] < theta[i]) return false
        v[i] = LifParams.V_RESET
        theta[i] += LifParams.ADAPT_INC
        refr[i] = LifParams.REFRACTORY_STEPS
        spikes[i]++
        return true
    }

    /** 与 ShadowRound 同字段（供镜像比对）＋ E/I 分解（供代理量）。 */
    data class Round(
        val windowRates: DoubleArray,
        val spikeRate: Double,
        val meanPotential: Double,
        val adaptSlope: Double,
        /** 稳态段兴奋群放电率（放电数/兴奋神经元数/步数）。 */
        val excRate: Double,
        /** 稳态段抑制群放电率。 */
        val inhRate: Double,
        /** 上升斜率 d(rate)/dt：前 UP_WIN 窗的线性斜率（每窗）。 */
        val riseSlope: Double,
        /** 首达时间：达到半稳态速率的第一个窗口结束步数（越大越慢）。 */
        val halfStep: Int,
        /** 首次放电步（1-based；0=全程不放）。由编码表决定，严格单调递减于刺激档。 */
        val firstSpikeStep: Int,
        /** 峰值窗口率所在窗号（0-based）。 */
        val peakWindow: Int,
        /** 稳态段窗口率（后半程），CV 用。 */
        val steadyRates: DoubleArray,
    ) {
        fun frame(): String = buildString {
            append(windowRates.joinToString(",") { fmt(it) })
            append("|rate=").append(fmt(spikeRate))
            append("|v=").append(fmt(meanPotential))
            append("|slope=").append(fmt(adaptSlope))
        }
        private fun fmt(x: Double): String = String.format(java.util.Locale.ROOT, "%.6f", x)
    }

    fun run(external: Double, steps: Int = LifParams.MAX_STEPS, dtMs: Double = LifParams.DT_MS): Round {
        require(steps in LifParams.STEPS_PER_WINDOW..LifParams.MAX_STEPS)
        val fired = IntArray(steps)
        val firedExc = IntArray(steps)
        val firedInh = IntArray(steps)
        for (t in 0 until steps) {
            for (i in 0 until nTotal) {
                var syn = 0.0
                val pi = pre[i]; val wi = w[i]
                for (k in 0 until LifParams.FAN_IN) if (lastSpikes[pi[k]]) syn += wi[k]
                current[i] = external + bias[i] + syn
            }
            var f = 0; var fe = 0; var fi = 0
            val next = BooleanArray(nTotal)
            for (i in 0 until nTotal) {
                val sp = stepOne(i, dtMs)
                next[i] = sp
                if (sp) { f++; if (exc[i]) fe++ else fi++ }
            }
            next.copyInto(lastSpikes)
            fired[t] = f; firedExc[t] = fe; firedInh[t] = fi
        }
        var firstSpikeStep = 0
        for (t in fired.indices) if (fired[t] > 0) { firstSpikeStep = t + 1; break }
        val win = LifParams.STEPS_PER_WINDOW
        val nw = steps / win
        val rates = DoubleArray(nw) { wi ->
            var s = 0
            for (j in 0 until win) s += fired[wi * win + j]
            s.toDouble() / (nTotal * win)
        }
        var peakWindow = 0
        for (wi in 1 until nw) if (rates[wi] > rates[peakWindow]) peakWindow = wi
        val half = nw / 2
        val steady = rates.copyOfRange(half, nw)
        val steadyRate = steady.average()
        // E/I ratio：稳态段（后半程）兴奋/抑制群放电率
        var se = 0; var si = 0
        for (t in half * win until steps) { se += firedExc[t]; si += firedInh[t] }
        val excRate = se.toDouble() / (nExc * (steps - half * win))
        val inhRate = si.toDouble() / (nInh * (steps - half * win))
        // 上升斜率：前 UP_WIN 窗做两点斜率（第 0 窗 → 第 UP_WIN-1 窗）
        val up = minOf(UP_WIN, nw)
        val riseSlope = if (up >= 2) (rates[up - 1] - rates[0]) / (up - 1) else 0.0
        // 首达时间：第一个 ≥ 半稳态速率的窗口结束步
        val target = 0.5 * steadyRate
        var halfStep = steps
        for (wi in rates.indices) {
            if (target > 0.0 && rates[wi] >= target) { halfStep = (wi + 1) * win; break }
        }
        return Round(
            windowRates = rates,
            spikeRate = rates.last(),
            meanPotential = v.indices.sumOf { v[it] } / (nTotal * LifParams.THETA_BASE),
            adaptSlope = slopeOf(rates),
            excRate = excRate,
            inhRate = inhRate,
            riseSlope = riseSlope,
            halfStep = halfStep,
            firstSpikeStep = firstSpikeStep,
            peakWindow = peakWindow,
            steadyRates = steady,
        )
    }

    private fun slopeOf(rates: DoubleArray): Double {
        if (rates.size < 2) return 0.0
        val n = rates.size
        val meanX = (n - 1) / 2.0
        val meanY = rates.average()
        var num = 0.0; var den = 0.0
        for (i in 0 until n) {
            val dx = i - meanX
            num += dx * (rates[i] - meanY); den += dx * dx
        }
        return if (den == 0.0) 0.0 else num / den
    }

    private companion object {
        const val BIAS_MAX = 0.02
        const val W_EE = 0.05
        const val W_EI = 0.06
        const val W_IE = -0.07
        const val W_II = -0.05
        const val UP_WIN = 4
        fun fnv1a(text: String): Long {
            var hash = 0x811c9dc5L
            for (ch in text) { hash = hash xor ch.code.toLong(); hash = (hash * 0x01000193L) and 0xffffffffL }
            return hash
        }
    }
}
