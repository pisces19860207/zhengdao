// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百零五批 · 学后复标定：64 vs 128 vs 256 同预算对照。
//
// 不碰 788/933 钉死的 64 神经元真源（LifParams.N_TOTAL=64、ShadowNet 原样）；
// 本件只在离线对照夹具里按参数构造 N=64/128/256 的确定性 LIF 网，
// 用 1440 同一套稀疏事件编码与同一 seed/步数预算跑同一批离线样本，
// 读数决定是否支持扩容——没有提升就如实写「没用」，不盲目扩。
// 零 Random、零时钟、零 IO、零 Android、零第三方框架。
package com.example.zhengdao.baopu.brain

import java.util.Locale

/** 离线复标定用的参数化 LIF 网（与 ShadowNet 同 LIF 参数、同事件编码口径）。 */
internal class PlasticScaleNet(val size: Int, seed: Long = SnnPlasticLearner.DEFAULT_SEED) {

    private val excCount = size * 3 / 4
    private val fanIn = 8
    private val neurons: List<LifNeuron>
    private val pre: Array<IntArray>
    private val w: Array<DoubleArray>
    private var lastSpikes = BooleanArray(size)
    private val current = DoubleArray(size)

    init {
        require(size == 64 || size == 128 || size == 256) { "复标定只收 64/128/256，收到 $size" }
        var rng = (seed xor fnv1a("plastic-scale-$size")) and 0x7fffffffL
        fun next(): Long {
            rng = SnnPlasticLearner.nextSeed(rng)
            return rng
        }
        neurons = List(size) { i ->
            val bias = ((next() and 0xffffL).toDouble() / 65535.0 * 2.0 - 1.0) * BIAS_MAX
            LifNeuron(excitatory = i < excCount, bias = bias)
        }
        pre = Array(size) { IntArray(fanIn) }
        w = Array(size) { DoubleArray(fanIn) }
        val seen = BooleanArray(size)
        for (post in 0 until size) {
            java.util.Arrays.fill(seen, false)
            seen[post] = true
            var k = 0
            while (k < fanIn) {
                val source = (next() % size).toInt()
                if (seen[source]) continue
                seen[source] = true
                pre[post][k] = source
                w[post][k] = weightOf(source, post)
                k++
            }
        }
    }

    /** 一组稀疏事件的一轮（事件间隙不模拟，与 ShadowNet.runEvents 同口径）。 */
    fun runEvents(events: List<ShadowEvent>): ShadowRound {
        if (events.isEmpty()) {
            return ShadowRound(doubleArrayOf(0.0), 0.0, meanPotential(), 0.0)
        }
        val perStep = ArrayList<Int>(events.sumOf { it.steps })
        for (event in events) {
            repeat(event.steps) { perStep.add(step(event.current)) }
        }
        val rates = perStep.chunked(LifParams.STEPS_PER_WINDOW)
            .map { win -> win.sum().toDouble() / (size * win.size) }
            .toDoubleArray()
        return ShadowRound(rates, rates.last(), meanPotential(), slopeOf(rates))
    }

    /** 与 SnnRanker.firingOf 同构的档位输出，只换网络规模。 */
    fun firingOf(candidate: RankCandidate, scene: RankScene): RankFiring {
        val tier = SnnRanker.stimulusTier(candidate, scene)
        val events = EventEncode.encode(tier, LifParams.MAX_STEPS)
        val round = runEvents(events)
        return RankFiring(MapToTier.turgor(round.spikeRate), MapToTier.adaptation(round.adaptSlope))
    }

    private fun step(externalCurrent: Double): Int {
        for (post in 0 until size) {
            current[post] = externalCurrent + neurons[post].bias + synapticOf(post)
        }
        val next = BooleanArray(size)
        var fired = 0
        for (i in 0 until size) {
            next[i] = neurons[i].step(current[i])
            if (next[i]) fired++
        }
        lastSpikes = next
        return fired
    }

    private fun synapticOf(post: Int): Double {
        var sum = 0.0
        for (k in 0 until fanIn) {
            if (lastSpikes[pre[post][k]]) sum += w[post][k]
        }
        return sum
    }

    private fun meanPotential(): Double =
        neurons.sumOf { it.potential } / (size * LifParams.THETA_BASE)

    private fun weightOf(source: Int, post: Int): Double = when {
        source < excCount && post < excCount -> W_EE
        source < excCount -> W_EI
        post < excCount -> W_IE
        else -> W_II
    }

    private fun slopeOf(rates: DoubleArray): Double {
        if (rates.size < 2) return 0.0
        val n = rates.size
        val meanX = (n - 1) / 2.0
        val meanY = rates.average()
        var num = 0.0
        var den = 0.0
        for (i in 0 until n) {
            val dx = i - meanX
            num += dx * (rates[i] - meanY)
            den += dx * dx
        }
        return if (den == 0.0) 0.0 else num / den
    }

    private companion object {
        const val BIAS_MAX = 0.02
        const val W_EE = 0.05
        const val W_EI = 0.06
        const val W_IE = -0.07
        const val W_II = -0.05

        fun fnv1a(text: String): Long {
            var hash = 0x811c9dc5L
            for (ch in text) {
                hash = hash xor ch.code.toLong()
                hash = (hash * 0x01000193L) and 0xffffffffL
            }
            return hash
        }
    }
}

/** 一个规模的同预算读数。 */
internal data class ScaleRow(
    val size: Int,
    val baselineAgreement: Double?,
    val finalAgreement: Double?,
    val baselineQuality: Double?,
    val finalQuality: Double?,
    val improved: Boolean,
    val activeSteps: Int,
    val weights: String,
) {
    fun line(): String = "N=$size|steps=$activeSteps|" +
        "agree=${fmt(baselineAgreement)}->${fmt(finalAgreement)}|" +
        "quality=${fmt(baselineQuality)}->${fmt(finalQuality)}|" +
        "improved=${if (improved) "是" else "没用"}|w=$weights"

    private fun fmt(v: Double?): String =
        if (v == null) "absent" else String.format(Locale.ROOT, "%.6f", v)
}

/** 复标定测量报告（不是判定结论）：只有 128/256 相对 64 严格更好才支持扩容。 */
internal data class PlasticScaleReport(
    val rows: List<ScaleRow>,
    val expandSupported: Boolean,
    val reason: String,
)

/** 64/128/256 同预算对照器。 */
internal object SnnPlasticScaleBench {

    val SIZES = listOf(64, 128, 256)

    fun benchmark(
        samples: List<PlasticSample>,
        seed: Long = SnnPlasticLearner.DEFAULT_SEED,
        budgetSteps: Int = samples.size,
    ): PlasticScaleReport {
        require(samples.isNotEmpty()) { "复标定样本不许为空" }
        val rows = SIZES.map { size ->
            val net = PlasticScaleNet(size, seed)
            val training = SnnPlasticLearner.learn(
                samples = samples,
                initial = PlasticWeights.BASELINE,
                seed = seed,
                maxSteps = budgetSteps,
                firingOf = net::firingOf,
            )
            ScaleRow(
                size = size,
                baselineAgreement = training.baselineAgreement,
                finalAgreement = training.finalAgreement,
                baselineQuality = training.baselineQuality,
                finalQuality = training.finalQuality,
                improved = training.improved,
                activeSteps = EventEncode.activeStepsOf(3) * samples.size,
                weights = training.final.line(),
            )
        }
        val base = rows.first()
        val bigger = rows.drop(1)
        val support = bigger.any { row ->
            strictlyBetter(row.finalAgreement, base.finalAgreement) &&
                (row.finalQuality ?: 0.0) >= (base.finalQuality ?: 0.0)
        }
        return PlasticScaleReport(
            rows = rows,
            expandSupported = support,
            reason = if (support) "64/128/256 同预算对照显示扩容有数据支持" else "扩容没用：128/256 未严格优于 64，维持 64",
        )
    }

    private fun strictlyBetter(a: Double?, b: Double?): Boolean =
        a != null && b != null && a > b + 1e-9
}
