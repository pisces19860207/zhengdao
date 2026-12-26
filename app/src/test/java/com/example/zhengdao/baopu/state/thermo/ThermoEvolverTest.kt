// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 914 · 730 P1 确定性状态演化内核 · 性质测试（重点不是输入A输出B）。
// 判据：重放10次逐字节一致 / 1000步收敛 / 骤变不跳 / τ_load≠τ_recover /
// 恢复中再暴露不清零 / dt放大10倍不越界不震荡 / Unknown 不伪造并降置信 /
// fixture 接口就位 / 旧开关关主链逐字节同 / 边界记录夹紧 / 对外只档位方向。
package com.example.zhengdao.baopu.state.thermo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ThermoEvolverTest {

    private fun env(
        thermal: Presence<ThermalBand> = Present(ThermalBand.MILD),
        humidity: Presence<HumidityBand> = Present(HumidityBand.NORMAL),
        wind: Presence<WindBand> = Present(WindBand.STILL),
        radiation: Presence<RadiationBand> = Present(RadiationBand.NONE),
        clothing: Presence<ClothingBand> = Present(ClothingBand.MID),
        activity: Presence<ActivityBand> = Present(ActivityBand.LIGHT),
        exposure: Presence<ExposureDurationBand> = Present(ExposureDurationBand.SHORT),
    ) = EnvironmentSnapshot(thermal, humidity, wind, radiation, clothing, activity, exposure)

    private fun saturatedEnv() = env(humidity = Present(HumidityBand.SATURATED))

    private fun normalEnv() = env(humidity = Present(HumidityBand.NORMAL))

    private fun seedWetFilm(units: Int): EvolverState {
        val base = EvolverState.initial()
        val values = base.values + (OutDim.WET_FILM to EvolverFixed.ofUnits(units))
        return base.copy(values = values, history = listOf(EvolverSample(values)))
    }

    private fun wet(state: EvolverState): Int = state.valueOf(OutDim.WET_FILM).raw

    private fun scenario(): List<EvolverStep> {
        var state = EvolverState.initial()
        val trace = ArrayList<EvolverStep>()
        repeat(3) {
            val step = ThermoEvolver.advance(state, saturatedEnv(), 1.0)
            trace.add(step)
            state = step.after
        }
        val recovered = ThermoEvolver.recover(state, 1.0)
        trace.add(recovered)
        state = recovered.after
        repeat(3) {
            val step = ThermoEvolver.advance(state, normalEnv(), 1.0)
            trace.add(step)
            state = step.after
        }
        return trace
    }

    private fun encode(trace: List<EvolverStep>): String = trace.joinToString("\n") {
        it.toString() + "|" + ThermoEvolver.render(it)
    }

    @Test
    fun `P1_确定性_同输入重放十次逐字节一致`() {
        val baseline = scenario()
        val baselineBytes = encode(baseline).toByteArray(Charsets.UTF_8)
        val baselineFinal = baseline.last().after
        repeat(10) {
            val again = scenario()
            val bytes = encode(again).toByteArray(Charsets.UTF_8)
            assertTrue("逐字节一致", baselineBytes.contentEquals(bytes))
            assertEquals(baselineFinal, again.last().after)
        }
        assertEquals(baselineFinal, ThermoEvolver.replay(baseline))
    }

    @Test
    fun `P1_长期不变环境_1000步收敛_不越界`() {
        var state = EvolverState.initial()
        var previous = wet(state)
        repeat(1000) {
            val step = ThermoEvolver.advance(state, saturatedEnv(), 1.0)
            assertTrue("边界不越界", step.after.values.values.all {
                it.raw in 0..EvolverFixed.RAW_MAX
            })
            assertTrue("无越界记录", step.boundaries.isEmpty())
            state = step.after
            previous = wet(step.before)
        }
        val tailDelta = abs(wet(state) - previous)
        assertTrue("末步变化<1/100:$tailDelta", tailDelta < EvolverFixed.RAW_ONE_UNIT)
        assertTrue("趋近满档:${wet(state)}", wet(state) >= EvolverFixed.RAW_MAX - EvolverFixed.RAW_ONE_UNIT)
        assertEquals(Trend.STABLE, ThermoEvolver.trend(state))
    }

    @Test
    fun `P1_环境骤变1到3档_每步变化不超过配置上限`() {
        var state = EvolverState.initial()
        repeat(40) { state = ThermoEvolver.advance(state, normalEnv(), 1.0).after }
        val before = wet(state)
        val capRaw = ThermoModelConfig.EVOLVE_MAX_STEP_CHANGE_UNITS * EvolverFixed.RAW_ONE_UNIT
        repeat(8) {
            val step = ThermoEvolver.advance(state, saturatedEnv(), 1.0)
            val delta = abs(wet(step.after) - wet(step.before))
            assertTrue("单步变化≤20/100:$delta", delta <= capRaw)
            assertTrue("不越界", wet(step.after) in 0..EvolverFixed.RAW_MAX)
            state = step.after
        }
        assertTrue("骤变后确有上升", wet(state) > before)
    }

    @Test
    fun `P1_退出暴露按τrecover回落_τload与τrecover可区分`() {
        val config = ThermoEvolveConfig()
        assertNotEquals(config.tauLoadTicks, config.tauRecoverTicks)

        var state = seedWetFilm(20)
        val before = wet(state)
        val firstDrop = before - wet(ThermoEvolver.recover(state, 1.0).after)
        var previous = before
        repeat(20) {
            val step = ThermoEvolver.recover(state, 1.0)
            assertTrue("回落单调不增", wet(step.after) <= previous)
            previous = wet(step.after)
            state = step.after
        }
        assertTrue("回落接近基线:$previous", previous < EvolverFixed.RAW_ONE_UNIT)

        val fixed = FixedTargetFixture(20)
        val rise = wet(
            ThermoEvolver.advance(
                EvolverState.initial(), saturatedEnv(), 1.0, mechanisms = listOf(fixed),
            ).after,
        )
        assertTrue("τ_load≠τ_recover 可区分 rise=$rise drop=$firstDrop", rise > firstDrop + 200)
    }

    @Test
    fun `P1_恢复中再暴露_保留既有状态不清零`() {
        var state = EvolverState.initial()
        repeat(3) { state = ThermoEvolver.advance(state, saturatedEnv(), 1.0).after }
        val recovered = ThermoEvolver.recover(state, 1.0).after
        assertTrue("恢复中仍有存量", wet(recovered) > 0)
        assertTrue("恢复后低于之前", wet(recovered) < wet(state))

        val reexposed = ThermoEvolver.advance(recovered, saturatedEnv(), 1.0)
        assertTrue("再暴露不置零", wet(reexposed.after) > wet(recovered))
        val cleanFirst = ThermoEvolver.advance(EvolverState.initial(), saturatedEnv(), 1.0).after
        assertTrue(
            "保留存量高于从零重启:${wet(reexposed.after)} vs ${wet(cleanFirst)}",
            wet(reexposed.after) > wet(cleanFirst),
        )
    }

    @Test
    fun `P1_时间步放大10倍_子步拆分不越界不震荡_终态差≤5`() {
        val config = ThermoEvolveConfig()
        assertTrue(config.maxSubStepTicks <= minOf(config.tauLoadTicks, config.tauRecoverTicks) / 4)

        val coarse = ThermoEvolver.advance(EvolverState.initial(), saturatedEnv(), 10.0)
        var fineState = EvolverState.initial()
        var previous = wet(fineState)
        repeat(10) {
            val step = ThermoEvolver.advance(fineState, saturatedEnv(), 1.0)
            assertTrue("细步不回落", wet(step.after) >= previous)
            assertTrue("细步不越界", wet(step.after) in 0..EvolverFixed.RAW_MAX)
            previous = wet(step.after)
            fineState = step.after
        }
        var ultraState = EvolverState.initial()
        repeat(100) { ultraState = ThermoEvolver.advance(ultraState, saturatedEnv(), 0.1).after }

        val tolerance = 5 * EvolverFixed.RAW_ONE_UNIT
        assertTrue(coarse.boundaries.isEmpty())
        assertTrue(abs(wet(coarse.after) - wet(fineState)) <= tolerance)
        assertTrue(abs(wet(coarse.after) - wet(ultraState)) <= tolerance)
        assertTrue(wet(coarse.after) in 0..EvolverFixed.RAW_MAX)
    }

    @Test
    fun `P1_Unknown不伪造更新_降confidence`() {
        var state = EvolverState.initial()
        repeat(3) { state = ThermoEvolver.advance(state, saturatedEnv(), 1.0).after }
        val beforeWet = wet(state)
        val beforeRug = state.valueOf(OutDim.RUGOSITY).raw

        val unknownEnv = env(
            thermal = Unknown("缺气温"),
            humidity = Unknown("缺湿度"),
        )
        val step = ThermoEvolver.advance(state, unknownEnv, 1.0)
        assertEquals("Unknown 不更新湿膜", beforeWet, wet(step.after))
        assertEquals("Unknown 不更新皱缩", beforeRug, step.after.valueOf(OutDim.RUGOSITY).raw)
        assertTrue(step.contributions.none { it.dim == OutDim.WET_FILM || it.dim == OutDim.RUGOSITY })
        assertTrue(step.missingInputs.contains("humidity"))
        assertTrue(step.missingInputs.contains("thermal"))
        assertTrue("置信下降", step.after.confidence.level < Confidence.HIGH.level)
        assertTrue(step.boundaries.isEmpty())
    }

    @Test
    fun `P1_fixture机制接口就位_默认只接fixture`() {
        val mechanisms = FixtureMechanisms.ALL
        assertEquals(2, mechanisms.size)
        assertTrue(mechanisms.all { it.id.startsWith(FixtureMechanisms.ID_PREFIX) })
        assertTrue(mechanisms.none { it.id in MechanismIds.ALL })
        val evaluation = mechanisms[0].evaluate(saturatedEnv())
        assertTrue(evaluation.targets[OutDim.WET_FILM] is Present)
        val contributions = ThermoEvolver.advance(EvolverState.initial(), saturatedEnv(), 1.0).contributions
        assertTrue(contributions.any { it.dim == OutDim.WET_FILM && it.mechanismId == "fixture-humidity" })
        assertTrue(FixtureMechanisms.overflow().id.startsWith(FixtureMechanisms.ID_PREFIX))
    }

    @Test
    fun `P1_旧开关默认旧路径_主链逐字节一致`() {
        val inputs = legacyInputs()
        assertEquals(ThermoPath.LEGACY, LegacySwitch.path())
        assertEquals(ThermoPath.LEGACY, LegacySwitch.pathForNewContract(false))
        inputs.forEach { input ->
            val old = Thermo.judge(input)
            val wrapped = ThermoContract.judge(input)
            assertEquals(old, wrapped)
            assertNotNull(old.reading)
            assertNotNull(wrapped.reading)
            val oldBytes = Thermo.render(old.reading!!).toByteArray(Charsets.UTF_8)
            val newBytes = Thermo.render(wrapped.reading!!).toByteArray(Charsets.UTF_8)
            assertTrue("渲染逐字节一致", oldBytes.contentEquals(newBytes))
            val run = ThermoContract.run(input, LegacySwitch.pathForNewContract(false))
            assertEquals(ThermoPath.LEGACY, run.path)
            assertNull(run.snapshot)
        }
    }

    private fun legacyInputs(): List<ThermoInput> {
        val base = ThermoInput(
            ThermalBand.MILD, HumidityBand.NORMAL, WindBand.STILL, Medium.NONE,
            Posture.STAND, CremasterTrigger.NONE, Direction.FLAT, 1, 3,
        )
        return listOf(
            base,
            base.copy(thermal = ThermalBand.COOL, steps = 1),
            base.copy(thermal = ThermalBand.HOT, humidity = HumidityBand.SATURATED, medium = Medium.WATER, sweatGrade = 3, steps = 6),
            base.copy(humidity = HumidityBand.DRY, wind = WindBand.GUSTY, medium = Medium.SAND, sweatGrade = 0),
            base.copy(trigger = CremasterTrigger.STARTLE, turgor = Direction.UP, sweatGrade = 2),
            base.copy(thermal = ThermalBand.WARM, humidity = HumidityBand.HUMID, wind = WindBand.WINDY, steps = 4),
            base.copy(posture = Posture.LIE, medium = Medium.WET_CLOTH, trigger = CremasterTrigger.TOUCH, turgor = Direction.DOWN),
            base.copy(humidity = HumidityBand.SATURATED, steps = 5),
            base.copy(thermal = ThermalBand.HOT, wind = WindBand.WINDY, posture = Posture.INVERT, steps = 1),
            base.copy(thermal = ThermalBand.COOL, trigger = CremasterTrigger.COLD, sweatGrade = 99, steps = 999),
        )
    }

    @Test
    fun `P1_boundary越界记录并夹紧_负与溢出都不漏`() {
        val low = ThermoEvolver.boundary(-123)
        val high = ThermoEvolver.boundary(EvolverFixed.RAW_MAX + 777)
        assertTrue(low.clamped)
        assertEquals(0, low.clampedRaw)
        assertTrue(high.clamped)
        assertEquals(EvolverFixed.RAW_MAX, high.clampedRaw)
        assertFalse(ThermoEvolver.boundary(EvolverFixed.RAW_MAX).clamped)

        val capRaw = ThermoModelConfig.EVOLVE_MAX_STEP_CHANGE_UNITS * EvolverFixed.RAW_ONE_UNIT
        // 1507：极大耦合与 relax 共用单 Tick 上限，1 Tick 不再直接跳到 10000/0
        val positive = ThermoEvolver.advance(
            EvolverState.initial(), saturatedEnv(), 1.0,
            mechanisms = listOf(FixtureMechanisms.overflow(EvolverFixed.RAW_MAX)),
        )
        assertEquals("单 Tick 变化=20/100", capRaw, wet(positive.after) - wet(positive.before))
        assertTrue("首 Tick 不越界", positive.boundaries.isEmpty())
        assertTrue(positive.contributions.any { it.dim == OutDim.WET_FILM && it.amountRaw > 0 })

        var state = positive.after
        val overflowUp = listOf(FixtureMechanisms.overflow(EvolverFixed.RAW_MAX))
        repeat(4) { state = ThermoEvolver.advance(state, saturatedEnv(), 1.0, mechanisms = overflowUp).after }
        assertEquals(EvolverFixed.RAW_MAX, wet(state))
        val atCeiling = ThermoEvolver.advance(state, saturatedEnv(), 1.0, mechanisms = overflowUp)
        assertTrue(atCeiling.boundaries.any { it.dim == OutDim.WET_FILM })
        assertEquals("1 Tick 拆 4 个等长子步（0.25 Tick）", 4, atCeiling.boundaries.size)
        assertEquals(EvolverFixed.RAW_MAX, wet(atCeiling.after))
        assertTrue(atCeiling.boundaries.all { it.clampedRaw in 0..EvolverFixed.RAW_MAX })

        val negative = ThermoEvolver.advance(
            seedWetFilm(10), saturatedEnv(), 1.0,
            mechanisms = listOf(FixtureMechanisms.overflow(-EvolverFixed.RAW_MAX)),
        )
        assertTrue("单 Tick 不越配置上限", abs(wet(negative.after) - wet(negative.before)) <= capRaw)
        assertTrue(negative.boundaries.any { it.dim == OutDim.WET_FILM })
        assertEquals(0, wet(negative.after))
        assertTrue(negative.boundaries.all { it.requestedRaw < 0 })
    }

    @Test
    fun `P1_每步贡献可加总回状态变化`() {
        var state = EvolverState.initial()
        repeat(5) {
            val step = ThermoEvolver.advance(state, saturatedEnv(), 1.0)
            val delta = wet(step.after) - wet(step.before)
            val sum = step.contributions.filter { it.dim == OutDim.WET_FILM }.sumOf { it.amountRaw }
            assertEquals(delta, sum)
            assertTrue(step.contributions.any { it.mechanismId == "fixture-humidity" })
            state = step.after
        }
    }

    @Test
    fun `P1_趋势三值_窗口进配置`() {
        var state = EvolverState.initial()
        val first = ThermoEvolver.advance(state, saturatedEnv(), 1.0)
        assertEquals(Trend.RISING, first.trend)
        state = first.after
        repeat(30) { state = ThermoEvolver.advance(state, saturatedEnv(), 1.0).after }
        assertEquals(Trend.STABLE, ThermoEvolver.trend(state))
        val down = ThermoEvolver.recover(state, 1.0)
        assertEquals(Trend.FALLING, down.trend)
        assertEquals(Trend.FALLING, ThermoEvolver.trend(down.after, 2))
        assertEquals(6, ThermoEvolveConfig().trendWindowTicks)
    }

    @Test
    fun `P1_对外只出档位与方向_无定点与物理单位`() {
        val state = EvolverState.initial()
        val step = ThermoEvolver.advance(state, saturatedEnv(), 1.0)
        val snapshot = ThermoEvolver.snapshot(step)
        val text = ThermoEvolver.render(step)
        assertEquals(ThermoModelConfig.EVOLVE_MODEL_VERSION, snapshot.modelVersion)
        assertTrue(snapshot.states.values.all { it.grade in ThermoModelConfig.GRADE_MIN..ThermoModelConfig.GRADE_MAX })
        assertTrue(snapshot.vesselVisible.grade <= ThermoModelConfig.SURFACE_VESSEL_MAX)
        assertTrue(NumericalBan.hits(text).isEmpty())
        assertTrue(ContinuousGuard.hits(text).isEmpty())
        assertFalse("渲染不得出现内部定点", text.contains("2000"))
        assertEquals(1, snapshot.stepIndex)
        assertEquals(6, snapshot.trendWindow)
        assertEquals(Confidence.HIGH, snapshot.confidence)
        assertEquals(8, state.values.size)
    }

    @Test
    fun `P1_配置校验_maxSubStep不得超过minτ的四分之一`() {
        val config = ThermoEvolveConfig()
        assertEquals(6, config.trendWindowTicks)
        var threw = 0
        try {
            ThermoEvolveConfig(maxSubStepTicks = 0.30)
        } catch (e: IllegalArgumentException) {
            threw++
        }
        assertEquals(1, threw)
    }

    /** 测试夹具：恒定 20 单位目标，用来比较 τ_load 上升与 τ_recover 回落。 */
    private class FixedTargetFixture(private val units: Int) : ThermoMechanism {
        override val id: String = "fixture-fixed"
        override val label: String = "夹具·固定目标"

        override fun evaluate(environment: EnvironmentSnapshot): MechanismEvaluation =
            MechanismEvaluation(
                mapOf(OutDim.WET_FILM to Present(MechanismTarget(EvolverFixed.ofUnits(units)))),
            )
    }
}
