// 独立开发声明：本文件为本项目原创，不含对第三方源码的读数拷贝。
//
// 第八百二十八批 · 规模标定与子群拆分实验。所有判定都从这里的实测读数触发（判据②）。
// 镜像 CalibNet 只在测试侧；生产 ShadowNet 的 N_TOTAL=64 与源码门禁一字不动。
package com.example.zhengdao.baopu.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class ScaleCalibrationTest {

    private val zones = listOf("glans", "shaft", "scrotum", "mons", "corona", "frenulum")
    private val phases = 16
    private val amp = 0.60 // 初始相位幅度：把初始膜电位铺在 0..0.6（阈值 1.0 之内，不会瞬间全放电）

    // ── 统计小工具 ──────────────────────────────────────────────
    private fun mean(xs: DoubleArray): Double = if (xs.isEmpty()) 0.0 else xs.sum() / xs.size
    private fun sd(xs: DoubleArray): Double {
        if (xs.size < 2) return 0.0
        val m = mean(xs)
        return sqrt(xs.sumOf { (it - m) * (it - m) } / xs.size)
    }
    private fun cv(xs: DoubleArray): Double {
        val m = mean(xs)
        return if (m == 0.0) 0.0 else sd(xs) / m
    }
    private fun pearson(a: DoubleArray, b: DoubleArray): Double {
        require(a.size == b.size && a.size >= 2)
        val ma = mean(a); val mb = mean(b)
        var num = 0.0; var da = 0.0; var db = 0.0
        for (i in a.indices) { val x = a[i] - ma; val y = b[i] - mb; num += x * y; da += x * x; db += y * y }
        return if (da == 0.0 || db == 0.0) 0.0 else num / sqrt(da * db)
    }
    private fun fmt(x: Double) = String.format(java.util.Locale.ROOT, "%.5f", x)

    /** 每个初始相位跑一轮，收集全部读数（列=相位）。 */
    private data class PhaseSample(
        val spikeRates: DoubleArray,
        val windowRates: DoubleArray,
        val steadyMeans: DoubleArray,
        val pooledSteady: DoubleArray,
        val adapts: DoubleArray,
        val potentials: DoubleArray,
        val riseSlopes: DoubleArray,
        val halfSteps: IntArray,
        val excRates: DoubleArray,
        val inhRates: DoubleArray,
    )

    private fun sample(
        tier: Int,
        zone: String = "glans",
        scale: Int = 64,
        phases: Int = this.phases,
    ): PhaseSample {
        val sr = DoubleArray(phases); val sm = DoubleArray(phases); val ad = DoubleArray(phases)
        val po = DoubleArray(phases); val rs = DoubleArray(phases); val hs = IntArray(phases)
        val er = DoubleArray(phases); val ir = DoubleArray(phases)
        var windows: DoubleArray = DoubleArray(0)
        val pooled = ArrayList<Double>()
        val cur = Encode.currentOf(tier)
        for (p in 0 until phases) {
            val phase = p.toDouble() / phases
            val r = CalibNet(zone, phase = phase, phaseAmp = amp, nTotal = scale).run(cur)
            sr[p] = r.spikeRate; sm[p] = r.steadyRates.average(); ad[p] = r.adaptSlope
            po[p] = r.meanPotential; rs[p] = r.riseSlope; hs[p] = r.halfStep
            er[p] = r.excRate; ir[p] = r.inhRate
            windows = r.windowRates
            r.steadyRates.forEach { pooled.add(it) }
        }
        return PhaseSample(sr, windows, sm, pooled.toDoubleArray(), ad, po, rs, hs, er, ir)
    }

    // ── ① 镜像一致性：相位 0 必须逐帧等于生产 ────────────────────
    @Test
    fun `镜像一致性_与生产逐帧相同`() {
        for (zone in zones) for (tier in 0..Encode.MAX_TIER) {
            val prod = ShadowNet(zone).runRound(Encode.currentOf(tier)).frame()
            val mirror = CalibNet(zone, phase = 0.0, phaseAmp = 0.0).run(Encode.currentOf(tier)).frame()
            assertEquals("$zone/tier$tier 镜像与生产帧不一致（常量/公式抄错）", prod, mirror)
        }
    }

    // ── ②&③ CV + 切点间距（64 规模）─────────────────────────────
    @Test
    fun `读数_六十四规模_CV与切点`() {
        println("[828:CV] 规模=64 zone=glans 相位数=$phases amp=$amp（口径：稳态窗口率 pooled 的 std/mean）")
        val stats = mutableMapOf<Int, PhaseSample>()
        for (tier in 0..Encode.MAX_TIER) {
            val s = sample(tier); stats[tier] = s
            println(
                "[828:CV] tier=$tier 末窗率均值=${fmt(mean(s.spikeRates))} " +
                    "末窗率CV=${fmt(cv(s.spikeRates))} " +
                    "稳态率均值=${fmt(mean(s.steadyMeans))} 稳态均值跨相位CV=${fmt(cv(s.steadyMeans))} " +
                    "稳态窗口率CV(pooled)=${fmt(cv(s.pooledSteady))} n=${s.pooledSteady.size}"
            )
        }
        // 切点间距：相邻档稳态窗口率区间（pooled 的 min..max）与 2×CV
        println("[828:CUT] 相邻档切点间距（区间是否重叠 / 间距 vs 2×CV）")
        for (t in 1..Encode.MAX_TIER) {
            val lo = stats[t - 1]!!; val hi = stats[t]!!
            val loMin = lo.pooledSteady.min(); val loMax = lo.pooledSteady.max()
            val hiMin = hi.pooledSteady.min(); val hiMax = hi.pooledSteady.max()
            val overlap = loMax >= hiMin
            val gap = mean(hi.pooledSteady) - mean(lo.pooledSteady)
            // 单位一致：CV 是无量纲，×均值还原成绝对标准差 sd，再比 2×sd。
            val sdLo = cv(lo.pooledSteady) * mean(lo.pooledSteady)
            val sdHi = cv(hi.pooledSteady) * mean(hi.pooledSteady)
            val twoSd = 2 * maxOf(sdLo, sdHi)
            println(
                "[828:CUT] tier${t - 1}->$t lo=[${fmt(loMin)},${fmt(loMax)}] " +
                    "hi=[${fmt(hiMin)},${fmt(hiMax)}] 重叠=$overlap " +
                    "绝对间距=${fmt(gap)} 2×sd=${fmt(twoSd)} 可用=${!overlap && gap > twoSd}"
            )
        }
    }

    // ── ③ 三读数相关矩阵（档内为主判据；跨档只作伪相关对照）──────
    @Test
    fun `读数_三读数相关矩阵`() {
        // 跨档混合会把"三读数都随档位单调"当成高相关（伪相关），必须控制档位。
        // 主判据＝档内相关：同一刺激档下跨 6 物类 × 8 相位，看三读数是否仍同步抖动
        // （若档内高相关 ⇒ 三条读数结构冗余 ⇒ 必须通道化 A）。
        val allT = ArrayList<Double>(); val allA = ArrayList<Double>(); val allV = ArrayList<Double>()
        println("[828:CORR] === 档内相关（主判据：控制刺激档，6 物类 × 8 相位）===")
        for (tier in 1..Encode.MAX_TIER) {
            val t = ArrayList<Double>(); val a = ArrayList<Double>(); val v = ArrayList<Double>()
            for (zone in zones) for (p in 0 until 8) {
                val r = CalibNet(zone, phase = p / 8.0, phaseAmp = amp).run(Encode.currentOf(tier))
                t.add(r.spikeRate); a.add(-r.adaptSlope); v.add(r.meanPotential)
                allT.add(r.spikeRate); allA.add(-r.adaptSlope); allV.add(r.meanPotential)
            }
            val ta = t.toDoubleArray(); val aa = a.toDoubleArray(); val vv = v.toDoubleArray()
            println(
                "[828:CORR] tier$tier n=${ta.size} " +
                    "r(t,a)=${fmt(pearson(ta, aa))} r(t,v)=${fmt(pearson(ta, vv))} r(a,v)=${fmt(pearson(aa, vv))}"
            )
        }
        println("[828:CORR] === 跨档相关（伪相关对照：三读数都随档位递增）===")
        val tt = allT.toDoubleArray(); val aaa = allA.toDoubleArray(); val vvv = allV.toDoubleArray()
        println("[828:CORR] n=${tt.size} r(t,a)=${fmt(pearson(tt, aaa))} r(t,v)=${fmt(pearson(tt, vvv))} r(a,v)=${fmt(pearson(aaa, vvv))}")
    }

    // ── ③b 替换后三读数相关（膜电位路作废 → 首达时间倒数代理）─────
    @Test
    fun `读数_替换后三读数相关矩阵`() {
        // 追加指令：兴奋度（群体平均膜电位）路作废，改用代理量。
        // 用候选 B（首达时间倒数）替换 v 后，重算档内三读数相关——判据③"|r|>0.7 必须通道化"的最终依据。
        println("[828:CORR2] === 替换后（turgor, adapt, 首达倒数）档内相关 ===")
        for (tier in 1..Encode.MAX_TIER) {
            val t = ArrayList<Double>(); val a = ArrayList<Double>(); val pv = ArrayList<Double>()
            for (zone in zones) for (p in 0 until 8) {
                val r = CalibNet(zone, phase = p / 8.0, phaseAmp = amp).run(Encode.currentOf(tier))
                t.add(r.spikeRate); a.add(-r.adaptSlope)
                pv.add(if (r.firstSpikeStep == 0) 0.0 else LifParams.MAX_STEPS.toDouble() / r.firstSpikeStep)
            }
            val ta = t.toDoubleArray(); val aa = a.toDoubleArray(); val pp = pv.toDoubleArray()
            println(
                "[828:CORR2] tier$tier n=${ta.size} " +
                    "r(t,a)=${fmt(pearson(ta, aa))} r(t,p)=${fmt(pearson(ta, pp))} r(a,p)=${fmt(pearson(aa, pp))}"
            )
        }
    }

    // ── ④ 三规模重测（CV 与切点）────────────────────────────────
    @Test
    fun `读数_三规模重测`() {
        for (scale in listOf(64, 256, 1024)) {
            val ph = if (scale == 64) phases else 12
            val s1 = sample(1, scale = scale, phases = ph)
            val s2 = sample(2, scale = scale, phases = ph)
            val s3 = sample(3, scale = scale, phases = ph)
            println(
                "[828:SCALE] scale=$scale 相位=$ph " +
                    "tier1 CV=${fmt(cv(s1.pooledSteady))} tier2 CV=${fmt(cv(s2.pooledSteady))} " +
                    "tier3 CV=${fmt(cv(s3.pooledSteady))} " +
                    "率(1/2/3)=${fmt(mean(s1.pooledSteady))}/${fmt(mean(s2.pooledSteady))}/${fmt(mean(s3.pooledSteady))}"
            )
        }
    }

    // ── ⑤ 代理量候选：四档单调 + 间距 > 2×CV ────────────────────
    @Test
    fun `读数_代理量候选`() {
        // 三候选（用户拍板三选一）：
        //   A rise  = 群体速率上升斜率 d(rate)/dt：全程窗率线性斜率（LIF 实为衰减， slope<0）
        //   B invFirst = 首达时间倒数 = MAX_STEPS / 首次放电步（档0无放电⇒0）；刺激越强越快放电
        //   C ei     = 兴奋群/抑制群放电率比
        // 标准条件 amp=0（不用初始相位污染物理测量）；跨 6 物类 × 8 相位求档均。
        fun mono(x: DoubleArray) = (1..3).all { x[it] > x[it - 1] }
        fun gaps(x: DoubleArray) = (1..3).map { x[it] - x[it - 1] }
        val riseA = DoubleArray(4); val invB = DoubleArray(4); val eiC = DoubleArray(4)
        val risePools = Array(4) { ArrayList<Double>() }
        val firstPools = Array(4) { ArrayList<Double>() }
        val eiPools = Array(4) { ArrayList<Double>() }
        for (tier in 0..Encode.MAX_TIER) {
            for (zone in zones) for (p in 0 until 8) {
                val r = CalibNet(zone, phase = p / 8.0, phaseAmp = 0.0).run(Encode.currentOf(tier))
                risePools[tier].add(-r.adaptSlope) // 取衰减量（正值）当"上升强度"最有利的版本
                firstPools[tier].add(if (r.firstSpikeStep == 0) 0.0 else LifParams.MAX_STEPS.toDouble() / r.firstSpikeStep)
                eiPools[tier].add(r.excRate / (r.inhRate + 1e-6))
            }
            riseA[tier] = mean(risePools[tier].toDoubleArray())
            invB[tier] = mean(firstPools[tier].toDoubleArray())
            eiC[tier] = mean(eiPools[tier].toDoubleArray())
        }
        fun maxCv(perTier: Array<ArrayList<Double>>): Double =
            (1..Encode.MAX_TIER).map { cv(perTier[it].toDoubleArray()) }.maxOrNull() ?: 0.0
        println("[828:PROXY] 候选A rise(衰减量)=[${riseA.joinToString(",") { fmt(it) }}] 单调=${mono(riseA)} 间距=${gaps(riseA).joinToString(",") { fmt(it) }} 最大CV=${fmt(maxCv(risePools))}")
        println("[828:PROXY] 候选B invFirst(首达时间倒数)=[${invB.joinToString(",") { fmt(it) }}] 单调=${mono(invB)} 间距=${gaps(invB).joinToString(",") { fmt(it) }} 最大CV=${fmt(maxCv(firstPools))}")
        println("[828:PROXY] 候选C ei(E/I比)=[${eiC.joinToString(",") { fmt(it) }}] 单调=${mono(eiC)} 间距=${gaps(eiC).joinToString(",") { fmt(it) }} 最大CV=${fmt(maxCv(eiPools))}")
        // 单调性证明的逐档读数（首达步本身，确定性）
        val firstSteps = IntArray(4)
        for (tier in 0..Encode.MAX_TIER) {
            val r = CalibNet("glans", phaseAmp = 0.0).run(Encode.currentOf(tier))
            firstSteps[tier] = r.firstSpikeStep
        }
        println("[828:PROXY] 单调性证明·首次放电步(glans,完全确定)=${firstSteps.joinToString(",")} ⇒ 档越高步数越少")
    }

    // ── ⑤b 时间窗平均对 CV 的影响（判据②"改编码"出路）──────────
    @Test
    fun `读数_时间窗平均降CV`() {
        // 把 60 个窗口率按每 k 窗平均（等效把计数窗口拉长 k×100ms），看 pooled CV 降幅。
        for (k in listOf(1, 2, 3, 6)) {
            val out = StringBuilder()
            for (tier in 1..Encode.MAX_TIER) {
                val s = sample(tier)
                val pooled = ArrayList<Double>()
                var i = 0
                while (i + k <= s.windowRates.size) {
                    var acc = 0.0
                    for (j in 0 until k) acc += s.windowRates[i + j]
                    pooled.add(acc / k)
                    i += k
                }
                // 只取后半程（稳态）
                val steady = pooled.drop(pooled.size / 2).toDoubleArray()
                out.append("tier$tier=${fmt(cv(steady))} ")
            }
            println("[828:WINAVG] 平均窗数 k=$k（窗口=${k * 100}ms）稳态CV: $out")
        }
    }

    // ── ⑦ 兴奋度路下线的源码/行为守卫见 ArousalRouteDownTest（独立类，需生产编译集）──

    // ── ⑥ 性能：三规模单轮耗时（镜像口径，对照组）────────────────
    @Test
    fun `读数_性能三规模`() {
        for (scale in listOf(64, 256, 1024)) {
            repeat(2) { CalibNet("glans", nTotal = scale).run(Encode.currentOf(2)) }
            val ms = (1..3).minOf {
                val t0 = System.nanoTime()
                CalibNet("glans", nTotal = scale).run(Encode.currentOf(2))
                (System.nanoTime() - t0) / 1e6
            }
            println("[828:PERF] scale=$scale 单物类单轮(1200步)=${fmt(ms)} ms（含构造）")
        }
        assertTrue("占位：性能读数仅供报告，不在此断言", true)
    }
}
