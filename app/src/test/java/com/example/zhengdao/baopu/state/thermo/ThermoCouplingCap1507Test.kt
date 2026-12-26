// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 1507 · Thermo 单步变化上限与整数溢出回归：
// relax＋全部 couplingRaw 的合计变化受同一个配置上限，中间累加用 Long，回 EvolverFixed 前显式限幅。
package com.example.zhengdao.baopu.state.thermo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.roundToLong

class ThermoCouplingCap1507Test {

    private fun env() = EnvironmentSnapshot(
        Present(ThermalBand.MILD),
        Present(HumidityBand.NORMAL),
        Present(WindBand.STILL),
        Present(RadiationBand.NONE),
        Present(ClothingBand.MID),
        Present(ActivityBand.LIGHT),
        Present(ExposureDurationBand.SHORT),
    )

    /** 测试夹具：可指定每维目标与耦合量，全部机制同场并发作用。 */
    private class CouplingMechanism(
        override val id: String,
        private val targets: Map<OutDim, MechanismTarget>,
    ) : ThermoMechanism {
        override val label: String = "夹具·$id"
        override fun evaluate(environment: EnvironmentSnapshot): MechanismEvaluation =
            MechanismEvaluation(targets.mapValues { Present(it.value) })
    }

    private fun target(units: Int, coupling: Int) =
        MechanismTarget(EvolverFixed.ofUnits(units), coupling)

    private fun seedWetFilm(units: Int): EvolverState {
        val base = EvolverState.initial()
        val values = base.values + (OutDim.WET_FILM to EvolverFixed.ofUnits(units))
        return base.copy(values = values, history = listOf(EvolverSample(values)))
    }

    private fun wet(state: EvolverState): Int = state.valueOf(OutDim.WET_FILM).raw

    private fun capRaw(config: ThermoEvolveConfig = ThermoEvolveConfig(), dtTicks: Double = 1.0): Long =
        (config.maxStepChangeUnits.toLong() * EvolverFixed.RAW_ONE_UNIT * dtTicks).roundToLong()

    private fun assertWithinCap(
        step: EvolverStep,
        config: ThermoEvolveConfig = ThermoEvolveConfig(),
        dtTicks: Double = step.dtTicks,
    ) {
        val cap = capRaw(config, dtTicks)
        OutDim.entries.forEach { dim ->
            val before = step.before.valueOf(dim).raw
            val after = step.after.valueOf(dim).raw
            assertTrue("维度越界:$dim=$after", after in 0..EvolverFixed.RAW_MAX)
            assertTrue("单 Tick 变化超上限:$dim Δ=${abs(after - before)} cap=$cap", abs(after - before).toLong() <= cap)
            val sum = step.contributions.filter { it.dim == dim }.sumOf { it.amountRaw.toLong() }
            if (step.boundaries.none { it.dim == dim }) {
                assertEquals("无边界夹紧时贡献合计等于状态变化:$dim", (after - before).toLong(), sum)
            }
        }
    }

    @Test
    fun `1507_默认fixture单Tick行为不变_旧路径不回归`() {
        val step = ThermoEvolver.advance(EvolverState.initial(), env(), 1.0)
        assertEquals("默认 fixture 基线逐位不变(500+500+500+406)", 1906, wet(step.after))
        assertEquals(1906, step.after.valueOf(OutDim.RUGOSITY).raw)
        assertTrue(step.boundaries.isEmpty())
        assertWithinCap(step)
        assertEquals(Confidence.HIGH, step.after.confidence)
        assertEquals(ThermoModelConfig.EVOLVE_MODEL_VERSION, ThermoEvolver.snapshot(step).modelVersion)
    }

    @Test
    fun `1507_多机制正耦合叠加_合计不越上限且逐机制分摊`() {
        val mechanisms = listOf(
            CouplingMechanism("cap-a", mapOf(OutDim.WET_FILM to target(100, 2000))),
            CouplingMechanism("cap-b", mapOf(OutDim.WET_FILM to target(100, 2000))),
            CouplingMechanism("cap-c", mapOf(OutDim.WET_FILM to target(100, 2000))),
        )
        val step = ThermoEvolver.advance(EvolverState.initial(), env(), 1.0, mechanisms = mechanisms)
        val delta = wet(step.after) - wet(step.before)
        assertTrue("确有上升", delta > 0)
        assertTrue("合计≤20/100:$delta", delta.toLong() <= capRaw())
        assertEquals("3 机制×4 子步×shareCap166", 1992, delta)
        assertTrue(step.boundaries.isEmpty())
        assertEquals(listOf("cap-a", "cap-b", "cap-c"), step.contributions.map { it.mechanismId })
        assertTrue(step.contributions.all { it.amountRaw > 0 && it.amountRaw.toLong() <= 166 * 4 })
        assertWithinCap(step)
    }

    @Test
    fun `1507_正负耦合同维抵消_方向与符号保留且不越上限`() {
        val mechanisms = listOf(
            CouplingMechanism("cap-up", mapOf(OutDim.WET_FILM to target(0, 3000))),
            CouplingMechanism("cap-down-1", mapOf(OutDim.WET_FILM to target(0, -1000))),
            CouplingMechanism("cap-down-2", mapOf(OutDim.WET_FILM to target(0, -3000))),
        )
        val step = ThermoEvolver.advance(seedWetFilm(50), env(), 1.0, mechanisms = mechanisms)
        val delta = wet(step.after) - wet(step.before)
        assertTrue("净负耦合方向保留:$delta", delta < 0)
        assertTrue("合计≤20/100", abs(delta).toLong() <= capRaw())
        assertTrue(step.contributions.first { it.mechanismId == "cap-up" }.amountRaw > 0)
        assertTrue(step.contributions.filter { it.mechanismId.startsWith("cap-down") }.all { it.amountRaw < 0 })
        assertTrue(step.boundaries.isEmpty())
        assertWithinCap(step)
    }

    @Test
    fun `1507_极大耦合接近Int极值_单机制与多机制叠加均不溢出不越上限`() {
        val extremes = listOf(Int.MAX_VALUE, Int.MAX_VALUE - 1, Int.MIN_VALUE, Int.MIN_VALUE + 1)
        extremes.forEach { extreme ->
            val positive = ThermoEvolver.advance(
                EvolverState.initial(), env(), 1.0,
                mechanisms = listOf(CouplingMechanism("max", mapOf(OutDim.WET_FILM to target(100, extreme)))),
            )
            assertTrue("正极大耦合不溢出:$extreme", wet(positive.after) in 0..EvolverFixed.RAW_MAX)
            assertTrue("正极大耦合不越上限:$extreme", abs(wet(positive.after) - wet(positive.before)).toLong() <= capRaw())
            assertWithinCap(positive)

            val negative = ThermoEvolver.advance(
                seedWetFilm(50), env(), 1.0,
                mechanisms = listOf(CouplingMechanism("min", mapOf(OutDim.WET_FILM to target(0, extreme)))),
            )
            assertTrue("负极大耦合不溢出:$extreme", wet(negative.after) in 0..EvolverFixed.RAW_MAX)
            assertTrue("负极大耦合不越上限:$extreme", abs(wet(negative.after) - wet(negative.before)).toLong() <= capRaw())
            assertWithinCap(negative)
        }

        val stackedMax = List(3) { index ->
            CouplingMechanism("stack-max-$index", mapOf(OutDim.WET_FILM to target(100, Int.MAX_VALUE)))
        }
        val maxStep = ThermoEvolver.advance(EvolverState.initial(), env(), 1.0, mechanisms = stackedMax)
        assertEquals("3×Int.MAX 累加不回绕成负", 1992, wet(maxStep.after) - wet(maxStep.before))
        assertWithinCap(maxStep)

        val stackedMin = List(3) { index ->
            CouplingMechanism("stack-min-$index", mapOf(OutDim.WET_FILM to target(0, Int.MIN_VALUE)))
        }
        val minStep = ThermoEvolver.advance(seedWetFilm(50), env(), 1.0, mechanisms = stackedMin)
        assertEquals("3×Int.MIN 累加不回绕成正", -1992, wet(minStep.after) - wet(minStep.before))
        assertWithinCap(minStep)
    }

    @Test
    fun `1507_边界0与100附近极大耦合_留痕且不越过配置上限`() {
        val upper = ThermoEvolver.advance(
            seedWetFilm(99), env(), 1.0,
            mechanisms = listOf(CouplingMechanism("ceiling", mapOf(OutDim.WET_FILM to target(100, Int.MAX_VALUE)))),
        )
        assertEquals(EvolverFixed.RAW_MAX, wet(upper.after))
        assertTrue("首子步夹到上界", abs(wet(upper.after) - wet(upper.before)).toLong() <= capRaw())
        assertTrue(upper.boundaries.isNotEmpty())
        assertTrue(upper.boundaries.all { it.clampedRaw == EvolverFixed.RAW_MAX && it.requestedRaw in 0..Int.MAX_VALUE })

        val lower = ThermoEvolver.advance(
            seedWetFilm(5), env(), 1.0,
            mechanisms = listOf(CouplingMechanism("floor", mapOf(OutDim.WET_FILM to target(0, Int.MIN_VALUE)))),
        )
        assertEquals(0, wet(lower.after))
        assertTrue("下界不越上限", abs(wet(lower.after) - wet(lower.before)).toLong() <= capRaw())
        assertTrue(lower.boundaries.isNotEmpty())
        assertTrue(lower.boundaries.all { it.clampedRaw == 0 && it.requestedRaw < 0 })
    }

    @Test
    fun `1507_单Tick多子步合计与不同dt及配置上限均成立`() {
        val huge = listOf(FixtureMechanisms.overflow(Int.MAX_VALUE))
        val oneTick = ThermoEvolver.advance(EvolverState.initial(), env(), 1.0, mechanisms = huge)
        assertEquals("1 Tick 4 子步合计=20/100", capRaw().toInt(), wet(oneTick.after) - wet(oneTick.before))
        assertWithinCap(oneTick)

        val quarter = ThermoEvolver.advance(EvolverState.initial(), env(), 0.25, mechanisms = huge)
        assertEquals("0.25 Tick 1 子步=5/100", capRaw(dtTicks = 0.25).toInt(), wet(quarter.after) - wet(quarter.before))
        assertWithinCap(quarter, dtTicks = 0.25)

        var repeated = EvolverState.initial()
        repeat(4) { repeated = ThermoEvolver.advance(repeated, env(), 0.25, mechanisms = huge).after }
        assertEquals("4×0.25 Tick 合计=20/100", capRaw().toInt(), wet(repeated))

        val long = ThermoEvolver.advance(EvolverState.initial(), env(), 10.0, mechanisms = huge)
        assertEquals(
            "10 Tick 按比例上限200/100，但受 0–100 边界夹到满量程",
            minOf(capRaw(dtTicks = 10.0), EvolverFixed.RAW_MAX.toLong()).toInt(),
            wet(long.after) - wet(long.before),
        )
        assertWithinCap(long, dtTicks = 10.0)

        val odd = ThermoEvolver.advance(EvolverState.initial(), env(), 0.35, mechanisms = huge)
        assertEquals("0.35 Tick 2 子步按比例", capRaw(dtTicks = 0.35).toInt(), wet(odd.after) - wet(odd.before))
        assertWithinCap(odd, dtTicks = 0.35)

        val strict = ThermoEvolveConfig(maxStepChangeUnits = 5)
        val strictStep = ThermoEvolver.advance(EvolverState.initial(), env(), 1.0, mechanisms = huge, config = strict)
        assertEquals("配置上限 5/100 生效", capRaw(strict).toInt(), wet(strictStep.after) - wet(strictStep.before))
        assertWithinCap(strictStep, strict)
    }

    @Test
    fun `1507_八维同Tick极大耦合_逐维独立受上限`() {
        val allDims = OutDim.entries.associateWith { target(100, Int.MAX_VALUE) }
        val step = ThermoEvolver.advance(
            EvolverState.initial(), env(), 1.0,
            mechanisms = listOf(CouplingMechanism("all-dims", allDims)),
        )
        assertWithinCap(step)
        assertEquals(8, step.contributions.size)
        assertTrue(step.contributions.all { it.amountRaw.toLong() <= capRaw() })
    }

    @Test
    fun `1507_极大耦合trace可重放_逐位一致`() {
        val mechanisms = listOf(
            CouplingMechanism("replay-max", mapOf(OutDim.WET_FILM to target(100, Int.MAX_VALUE))),
            CouplingMechanism("replay-min", mapOf(OutDim.RUGOSITY to target(0, Int.MIN_VALUE))),
        )
        val s1 = ThermoEvolver.advance(seedWetFilm(50), env(), 1.0, mechanisms = mechanisms)
        val s2 = ThermoEvolver.recover(s1.after, 1.0, mechanisms = mechanisms)
        val trace = listOf(s1, s2)
        assertEquals(s2.after, ThermoEvolver.replay(trace, mechanisms))
        assertFalse(s2.after.values.values.any { it.raw !in 0..EvolverFixed.RAW_MAX })
    }
}
