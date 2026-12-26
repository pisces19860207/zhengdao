// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 1512 · Thermo dtTicks 资源上限回归：NaN／±Inf／负值明确拒绝；0 不推进；
// 上限 64 拍与子步数 256 临界通过、上限＋1 与极大有限值在分配前明确拒绝。
package com.example.zhengdao.baopu.state.thermo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThermoDtLimit1512Test {

    private fun env() = EnvironmentSnapshot(
        Present(ThermalBand.MILD),
        Present(HumidityBand.NORMAL),
        Present(WindBand.STILL),
        Present(RadiationBand.NONE),
        Present(ClothingBand.MID),
        Present(ActivityBand.LIGHT),
        Present(ExposureDurationBand.SHORT),
    )

    private fun seedWetFilm(units: Int): EvolverState {
        val base = EvolverState.initial()
        val values = base.values + (OutDim.WET_FILM to EvolverFixed.ofUnits(units))
        return base.copy(values = values, history = listOf(EvolverSample(values)))
    }

    private fun wet(state: EvolverState): Int = state.valueOf(OutDim.WET_FILM).raw

    /** 必须抛 IllegalArgumentException 明确拒绝，返回错误文案供核对前缀。 */
    private fun rejection(
        dtTicks: Double,
        config: ThermoEvolveConfig = ThermoEvolveConfig(),
        recover: Boolean = false,
    ): String {
        var message: String? = null
        try {
            val state = EvolverState.initial(config)
            if (recover) {
                ThermoEvolver.recover(state, dtTicks, config = config)
            } else {
                ThermoEvolver.advance(state, env(), dtTicks, config = config)
            }
        } catch (e: IllegalArgumentException) {
            message = e.message
        }
        assertTrue("dt=$dtTicks 必须抛 IllegalArgumentException 拒绝", message != null)
        return message!!
    }

    @Test
    fun `1512_非法dt_NaN正负无穷负值均拒绝`() {
        listOf(
            Double.NaN,
            Double.POSITIVE_INFINITY,
            Double.NEGATIVE_INFINITY,
            -0.0001,
            -1.0,
            -Double.MAX_VALUE,
        ).forEach { dt ->
            val msg = rejection(dt)
            assertTrue("dt=$dt msg=$msg", msg.startsWith("dt 必须为非负有限值"))
        }
        assertTrue(rejection(Double.NaN, recover = true).startsWith("dt 必须为非负有限值"))
        assertTrue(rejection(-1.0, recover = true).startsWith("dt 必须为非负有限值"))
    }

    @Test
    fun `1512_零dt_不推进也不分配子步`() {
        val state = seedWetFilm(20)
        listOf(0.0, -0.0).forEach { dt ->
            val step = ThermoEvolver.advance(state, env(), dt)
            assertEquals(state.step, step.index)
            assertEquals(state, step.after)
            assertEquals(dt, step.dtTicks, 0.0)
            assertTrue(step.contributions.isEmpty())
            assertTrue(step.boundaries.isEmpty())
        }
    }

    @Test
    fun `1512_默认与10拍与上限64拍正常路径零影响`() {
        assertEquals(64, ThermoModelConfig.EVOLVE_MAX_ADVANCE_TICKS)
        assertEquals(256, ThermoModelConfig.EVOLVE_MAX_SUBSTEPS)
        val config = ThermoEvolveConfig()
        assertEquals(
            "默认子步 0.25 拍时上限恰为 256 子步",
            ThermoModelConfig.EVOLVE_MAX_SUBSTEPS.toDouble(),
            ThermoModelConfig.EVOLVE_MAX_ADVANCE_TICKS / config.maxSubStepTicks,
            0.0,
        )
        val one = ThermoEvolver.advance(EvolverState.initial(), env(), 1.0)
        assertEquals("默认 1 拍基线仍为 1906（1507 同值）", 1906, wet(one.after))

        val ten = ThermoEvolver.advance(EvolverState.initial(), env(), 10.0)
        assertEquals(1, ten.index)
        assertEquals(10.0, ten.dtTicks, 0.0)
        assertTrue(ten.after.values.values.all { it.raw in 0..EvolverFixed.RAW_MAX })

        val full = ThermoEvolver.advance(
            EvolverState.initial(), env(), ThermoModelConfig.EVOLVE_MAX_ADVANCE_TICKS.toDouble(),
        )
        assertEquals(1, full.index)
        assertEquals(64.0, full.dtTicks, 0.0)
        assertTrue(full.after.values.values.all { it.raw in 0..EvolverFixed.RAW_MAX })
    }

    @Test
    fun `1512_临界上限与上限加一_明确拒绝`() {
        assertTrue(rejection(65.0).startsWith("dt 超过单次推进上限"))
        assertTrue(rejection(64.000000001).startsWith("dt 超过单次推进上限"))

        // 子步数临界：maxSubStep=0.1 拍时 256 子步允许，257 子步拒绝
        val fine = ThermoEvolveConfig(maxSubStepTicks = 0.1)
        val atMax = ThermoModelConfig.EVOLVE_MAX_SUBSTEPS * fine.maxSubStepTicks
        val ok = ThermoEvolver.advance(EvolverState.initial(), env(), atMax, config = fine)
        assertEquals(1, ok.index)
        val over = rejection((ThermoModelConfig.EVOLVE_MAX_SUBSTEPS + 1) * fine.maxSubStepTicks, config = fine)
        assertTrue("msg=$over", over.startsWith("子步数超过单次上限"))
    }

    @Test
    fun `1512_极大有限值在分配前拒绝_不OOM`() {
        listOf(1e6, 1e9, 1e18, 1e300, Double.MAX_VALUE).forEach { dt ->
            val msg = rejection(dt)
            assertTrue("dt=$dt msg=$msg", msg.startsWith("dt 超过单次推进上限"))
        }
        // 极小 maxSubStep 下，即便 dt 在上限内也按子步数上限拒绝
        val tiny = ThermoEvolveConfig(maxSubStepTicks = 1e-3)
        val over = rejection(1.0, config = tiny)
        assertTrue("msg=$over", over.startsWith("子步数超过单次上限"))
        val ok = ThermoEvolver.advance(EvolverState.initial(), env(), 0.25, config = tiny)
        assertEquals(1, ok.index)

        // recover 走同一上限
        assertTrue(rejection(65.0, recover = true).startsWith("dt 超过单次推进上限"))
        assertTrue(rejection(Double.MAX_VALUE, recover = true).startsWith("dt 超过单次推进上限"))
        assertEquals(1, ThermoEvolver.recover(seedWetFilm(20), 64.0).index)
    }
}
