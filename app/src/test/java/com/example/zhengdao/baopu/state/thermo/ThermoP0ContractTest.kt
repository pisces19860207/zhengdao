// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 913 · P0 契约与开关判据：七件契约齐 / 三态齐 / 外层零数值 / Config 与旧常量一致 /
// 旧开关默认旧行为（10 例逐字节） / 新契约并行可用且七机制不动。
package com.example.zhengdao.baopu.state.thermo

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThermoP0ContractTest {

    private fun input(
        thermal: ThermalBand = ThermalBand.MILD,
        humidity: HumidityBand = HumidityBand.NORMAL,
        wind: WindBand = WindBand.STILL,
        medium: Medium = Medium.NONE,
        posture: Posture = Posture.STAND,
        trigger: CremasterTrigger = CremasterTrigger.NONE,
        turgor: Direction = Direction.FLAT,
        sweat: Int = 1,
        steps: Int = 3,
    ) = ThermoInput(thermal, humidity, wind, medium, posture, trigger, turgor, sweat, steps)

    private fun presentAll() = EnvironmentSnapshot(
        thermal = Present(ThermalBand.MILD),
        humidity = Present(HumidityBand.NORMAL),
        wind = Present(WindBand.STILL),
        radiation = Present(RadiationBand.NONE),
        clothing = Present(ClothingBand.MID),
        activity = Present(ActivityBand.LIGHT),
        exposureDuration = Present(ExposureDurationBand.SHORT),
    )

    @Test
    fun `C1_七件契约齐_类型可构造且版本可读`() {
        assertEquals("thermo-p0-2026-12-25", ThermoModelConfig.MODEL_VERSION)
        assertEquals(ThermoModelConfig.MODEL_VERSION, ThermoContract.modelVersion)

        val env = presentAll()
        val ctx = ExposureContext(
            posture = Posture.SIT,
            clothing = Present(ClothingBand.MID),
            shelter = Present(ShelterBand.PARTIAL),
            indoor = Present(false),
            timeWindow = Present(TimeWindowBand.DAY),
        )
        val state = MechanismState("film", Fixed100.of(40), 2L)
        val delta = StateDelta(2, Direction.UP)
        val contrib = Contribution(MechanismIds.M3_HEAT, OutDim.VOLUME, Direction.UP, "热方向")
        val target = OutDim.entries.associateWith { delta }
        val exp = ExposureResult(target, Confidence.MEDIUM, listOf("radiation"), listOf(contrib))
        val snap = StateSnapshot(
            stepIndex = 2,
            trendWindow = ThermoModelConfig.TREND_WINDOW_TICKS,
            states = target,
            contributions = listOf(contrib),
            missingInputs = listOf("radiation"),
            modelVersion = ThermoModelConfig.MODEL_VERSION,
            confidence = Confidence.MEDIUM,
        )

        assertEquals(Posture.SIT, ctx.posture)
        assertEquals(40, state.fixedPoint.raw)
        assertEquals(2, exp.target.getValue(OutDim.VOLUME).grade)
        assertEquals(ThermoModelConfig.MODEL_VERSION, snap.modelVersion)
        assertEquals(emptyList<String>(), env.missingInputs())
        assertEquals(3, ThermoModelConfig.RECOVERY_BEATS.size)
    }

    @Test
    fun `C1_三态齐_七项Unknown与NotApplicable都不退化成0或无风`() {
        val base = presentAll()
        val unknownCases = listOf(
            "thermal" to base.copy(thermal = Unknown("缺气温")),
            "humidity" to base.copy(humidity = Unknown("缺湿度")),
            "wind" to base.copy(wind = Unknown("缺风速")),
            "radiation" to base.copy(radiation = Unknown("缺辐射")),
            "clothing" to base.copy(clothing = Unknown("缺衣物")),
            "activity" to base.copy(activity = Unknown("缺活动")),
            "exposureDuration" to base.copy(exposureDuration = Unknown("缺暴露时长")),
        )
        unknownCases.forEach { (code, env) ->
            assertEquals("未知项不得静默填值:$code", listOf(code), env.missingInputs())
            assertTrue("Unknown 不得换成 NotApplicable:$code", env.notApplicableInputs().isEmpty())
        }
        val naCases = listOf(
            "thermal" to base.copy(thermal = NotApplicable("不测")),
            "humidity" to base.copy(humidity = NotApplicable("不测")),
            "wind" to base.copy(wind = NotApplicable("室内")),
            "radiation" to base.copy(radiation = NotApplicable("室内")),
            "clothing" to base.copy(clothing = NotApplicable("不适用")),
            "activity" to base.copy(activity = NotApplicable("不适用")),
            "exposureDuration" to base.copy(exposureDuration = NotApplicable("瞬时")),
        )
        naCases.forEach { (code, env) ->
            assertEquals("不适用项码:$code", listOf(code), env.notApplicableInputs())
            assertTrue("不适用不是缺失:$code", env.missingInputs().isEmpty())
        }

        val unknownWind = base.copy(wind = Unknown("风速缺失"))
        assertFalse("Unknown 风不得被当成 STILL", unknownWind.wind is Present)
        assertEquals(Unknown("风速缺失"), unknownWind.wind)
        assertTrue(unknownWind.missingInputs().contains("wind"))

        var threw = 0
        try { Unknown(" ") } catch (e: IllegalArgumentException) { threw++ }
        try { NotApplicable("") } catch (e: IllegalArgumentException) { threw++ }
        assertEquals(2, threw)
    }

    @Test
    fun `C1_环境构造七参必填_无缺省参数`() {
        val ctors = EnvironmentSnapshot::class.java.constructors
        assertEquals(1, ctors.size)
        assertEquals(7, ctors[0].parameterCount)
        val fromInput = EnvironmentSnapshot.from(input())
        assertEquals(Present(ThermalBand.MILD), fromInput.thermal)
        assertEquals(Present(HumidityBand.NORMAL), fromInput.humidity)
        assertEquals(Present(WindBand.STILL), fromInput.wind)
        assertTrue(fromInput.radiation is Unknown)
        assertTrue(fromInput.clothing is Unknown)
        assertTrue(fromInput.activity is Unknown)
        assertTrue(fromInput.exposureDuration is Unknown)
        assertFalse(fromInput.missingInputs().contains("wind"))
    }

    @Test
    fun `C1_上下文只存档五字段不参与求解`() {
        val ctx = ExposureContext.from(input(posture = Posture.LIE))
        assertEquals(Posture.LIE, ctx.posture)
        assertTrue(ctx.clothing is Unknown)
        assertTrue(ctx.shelter is Unknown)
        assertTrue(ctx.indoor is Unknown)
        assertTrue(ctx.timeWindow is Unknown)
        val explicit = ExposureContext(
            Posture.INVERT,
            Present(ClothingBand.HEAVY),
            Present(ShelterBand.EXPOSED),
            Present(true),
            Present(TimeWindowBand.NIGHT),
        )
        assertEquals(Present(TimeWindowBand.NIGHT), explicit.timeWindow)
        assertEquals(Present(true), explicit.indoor)
    }

    @Test
    fun `C1_MechanismState定点只许0到100_更新时间是Tick`() {
        assertEquals(0, Fixed100.of(0).raw)
        assertEquals(100, Fixed100.of(100).raw)
        var threw = 0
        try { Fixed100.of(-1) } catch (e: IllegalArgumentException) { threw++ }
        try { Fixed100.of(101) } catch (e: IllegalArgumentException) { threw++ }
        assertEquals(2, threw)

        val run = ThermoContract.run(input(steps = 2), ThermoPath.CONTRACT)
        assertFalse(run.verdict.red)
        assertEquals(3, run.mechanisms.size)
        assertEquals(listOf("film", "tempOffset", "lift"), run.mechanisms.map { it.mechanismId })
        run.mechanisms.forEach { st ->
            assertTrue("定点越界:${st.fixedPoint.raw}", st.fixedPoint.raw in 0..100)
            assertEquals(2L, st.updatedAtTick)
        }
    }

    @Test
    fun `C1_ExposureResult与StateSnapshot字段齐且快照不含内部定点`() {
        val run = ThermoContract.run(input(thermal = ThermalBand.COOL, steps = 2), ThermoPath.CONTRACT)
        val snapshot = run.snapshot
        val exposure = run.exposure
        assertNotNull(snapshot)
        assertNotNull(exposure)
        snapshot ?: error("快照必须存在")
        exposure ?: error("暴露结果必须存在")

        assertEquals(OutDim.entries.toSet(), exposure.target.keys)
        assertEquals(snapshot.states, exposure.target)
        assertEquals(snapshot.confidence, exposure.confidence)
        assertEquals(snapshot.missingInputs, exposure.missingInputs)
        assertEquals(snapshot.contributions, exposure.contributions)
        assertEquals(8, snapshot.states.size)
        snapshot.states.values.forEach { d ->
            assertTrue(d.grade in 0..3)
        }
        assertTrue(snapshot.wetFilm.grade in 0..3)
        assertTrue(snapshot.vesselVisible.grade in 0..2)
        assertNotNull(run.context)
        assertFalse(snapshot.missingInputs.isEmpty())
        assertFalse(exposure.contributions.isEmpty())

        val declared = StateSnapshot::class.java.declaredFields.map { it.type }
        assertFalse(declared.contains(Fixed100::class.java))
        assertFalse(declared.contains(MechanismState::class.java))
        val fieldNames = StateSnapshot::class.java.declaredFields.map { it.name.lowercase() }
        listOf("fixed", "temp", "milli", "film", "lift").forEach { banned ->
            assertFalse("快照不得含内部字段:$banned", fieldNames.any { it.contains(banned) })
        }
    }

    @Test
    fun `C2_外层零数值_渲染只出档位方向且过双重守卫`() {
        val run = ThermoContract.run(input(steps = 2), ThermoPath.CONTRACT)
        val snapshot = run.snapshot ?: error("快照必须存在")
        val text = ThermoContract.render(snapshot)

        assertTrue(text.contains("湿膜档="))
        assertTrue(text.contains("档("))
        assertTrue(text.contains("modelVersion="))
        assertEquals("数值禁用命中:$text", emptyList<String>(), NumericalBan.hits(text))
        assertEquals("旧连续量守卫命中:$text", emptyList<String>(), ContinuousGuard.hits(text))

        val bannedTypes = listOf(
            Double::class.javaPrimitiveType,
            Double::class.javaObjectType,
            Float::class.javaPrimitiveType,
            Float::class.javaObjectType,
            java.math.BigDecimal::class.java,
        )
        listOf(
            StateSnapshot::class.java,
            ExposureResult::class.java,
            StateDelta::class.java,
            Contribution::class.java,
        ).forEach { cls ->
            cls.declaredFields.forEach { f ->
                assertFalse("${cls.simpleName}.${f.name} 不得为浮点", bannedTypes.contains(f.type))
                val name = f.name.lowercase()
                listOf("fixed", "milli", "second", "minute", "celsius", "kelvin", "joule", "watt")
                    .forEach { banned ->
                        assertFalse("${cls.simpleName}.${f.name} 含禁用字段词:$banned", name.contains(banned))
                    }
            }
        }
    }

    @Test
    fun `C3_Config与旧常量逐项一致`() {
        assertEquals(ThermoClock.DT, ThermoModelConfig.DELTA_TIME_TICKS)
        assertEquals(ThermoClock.MAX_STEPS, ThermoModelConfig.SUBSTEP_LIMIT)
        assertEquals(ThermoClock.PER_GRADE, ThermoModelConfig.PER_GRADE_MILLI)
        assertEquals(ThermoClock.FILM_MAX, ThermoModelConfig.FILM_MAX_MILLI)
        assertEquals(ThermoClock.TEMP_MAX, ThermoModelConfig.TEMP_MAX_MILLI)
        assertEquals(ThermoClock.PER_GRADE / ThermoModelConfig.FILM_DELTA_UNIT_MILLI, 10)
        assertEquals(ThermoClock.PER_GRADE / ThermoModelConfig.TEMP_STEP_MILLI, 2)
        assertEquals(3 * ThermoClock.PER_GRADE, ThermoModelConfig.LIFT_TOP_MILLI)
        assertEquals(listOf(1, 3, 6), ThermoModelConfig.RECOVERY_BEATS)
        (0..2).forEach { level ->
            assertEquals(ThermoClock.recoveryBeats(level), ThermoModelConfig.recoveryBeats(level))
            assertEquals(ThermoClock.recoveryBeats(level), ThermoModelConfig.RECOVERY_BEATS[level])
        }
        assertEquals(1, ThermoModelConfig.TAU_LOAD_TICKS)
        assertEquals(ThermoClock.recoveryBeats(1), ThermoModelConfig.TAU_RECOVER_TICKS)
        assertEquals(6, ThermoModelConfig.TREND_WINDOW_TICKS)
        assertEquals(EvalBase.LEVEL, ThermoModelConfig.EVAL_BASE_LEVEL)
        assertEquals(SurfaceCodes.WET_FILM_MAX, ThermoModelConfig.SURFACE_WET_MAX)
        assertEquals(SurfaceCodes.COLOR_SHIFT_MAX, ThermoModelConfig.SURFACE_COLOR_MAX)
        assertEquals(SurfaceCodes.VESSEL_VISIBLE_MAX, ThermoModelConfig.SURFACE_VESSEL_MAX)
        assertEquals(ThermoModelConfig.GRADE_MAX, ThermoModelConfig.SURFACE_WET_MAX)
        assertEquals(ThermoModelConfig.GRADE_MAX, ThermoModelConfig.SURFACE_COLOR_MAX)
        assertEquals(-ThermoModelConfig.PER_GRADE_MILLI, ThermoModelConfig.TEMP_TARGET_COOL_MILLI)
        assertEquals(0, ThermoModelConfig.TEMP_TARGET_MILD_MILLI)
        assertEquals(ThermoModelConfig.PER_GRADE_MILLI, ThermoModelConfig.TEMP_TARGET_WARM_MILLI)
        assertEquals(ThermoModelConfig.PER_GRADE_MILLI, ThermoModelConfig.TEMP_TARGET_HOT_MILLI)

        listOf(
            ThermalBand.COOL to ThermoModelConfig.TEMP_TARGET_COOL_MILLI,
            ThermalBand.MILD to ThermoModelConfig.TEMP_TARGET_MILD_MILLI,
            ThermalBand.WARM to ThermoModelConfig.TEMP_TARGET_WARM_MILLI,
            ThermalBand.HOT to ThermoModelConfig.TEMP_TARGET_HOT_MILLI,
        ).forEach { (band, target) ->
            assertEquals("温度偏移初值:$band", target, ThermoInit.tempFromBand(band))
        }
        assertEquals(
            -ThermoModelConfig.TEMP_STEP_MILLI,
            ThermoSolver.tempDelta(input(thermal = ThermalBand.COOL), 0),
        )
        assertEquals(
            ThermoModelConfig.TEMP_STEP_MILLI,
            ThermoSolver.tempDelta(input(thermal = ThermalBand.HOT), 0),
        )
        assertEquals(
            ThermoModelConfig.LIFT_TOP_MILLI,
            ThermoSolver.liftAt(CremasterTrigger.COLD, 1, 1),
        )
        assertFilmDeltaMatchesConfig()
    }

    private fun assertFilmDeltaMatchesConfig() {
        for (t in ThermalBand.entries) for (h in HumidityBand.entries)
            for (w in WindBand.entries) for (m in Medium.entries) {
                val delta = humidityWeight(h) + windWeight(w) + mediumWeight(m) + thermalWeight(t)
                val expected = delta * ThermoModelConfig.FILM_DELTA_UNIT_MILLI
                val actual = ThermoSolver.filmDelta(input(thermal = t, humidity = h, wind = w, medium = m))
                assertEquals("filmDelta:$t/$h/$w/$m", expected, actual)
            }
    }

    private fun humidityWeight(h: HumidityBand): Int = when (h) {
        HumidityBand.DRY -> ThermoModelConfig.FILM_HUMIDITY_DRY
        HumidityBand.NORMAL -> ThermoModelConfig.FILM_HUMIDITY_NORMAL
        HumidityBand.HUMID -> ThermoModelConfig.FILM_HUMIDITY_HUMID
        HumidityBand.SATURATED -> ThermoModelConfig.FILM_HUMIDITY_SATURATED
    }

    private fun windWeight(w: WindBand): Int = when (w) {
        WindBand.STILL -> ThermoModelConfig.FILM_WIND_STILL
        WindBand.BREEZE -> ThermoModelConfig.FILM_WIND_BREEZE
        WindBand.WINDY -> ThermoModelConfig.FILM_WIND_WINDY
        WindBand.GUSTY -> ThermoModelConfig.FILM_WIND_GUSTY
    }

    private fun mediumWeight(m: Medium): Int = when (m) {
        Medium.NONE -> ThermoModelConfig.FILM_MEDIUM_NONE
        Medium.WATER -> ThermoModelConfig.FILM_MEDIUM_WATER
        Medium.SAND -> ThermoModelConfig.FILM_MEDIUM_SAND
        Medium.WET_CLOTH -> ThermoModelConfig.FILM_MEDIUM_WET_CLOTH
    }

    private fun thermalWeight(t: ThermalBand): Int = when (t) {
        ThermalBand.COOL -> ThermoModelConfig.FILM_THERMAL_COOL
        ThermalBand.MILD -> ThermoModelConfig.FILM_THERMAL_MILD
        ThermalBand.WARM -> ThermoModelConfig.FILM_THERMAL_WARM
        ThermalBand.HOT -> ThermoModelConfig.FILM_THERMAL_HOT
    }

    private fun tenCases(): List<ThermoInput> = listOf(
        input(thermal = ThermalBand.COOL, humidity = HumidityBand.DRY, steps = 1),
        input(thermal = ThermalBand.MILD, humidity = HumidityBand.NORMAL, wind = WindBand.BREEZE, steps = 3),
        input(thermal = ThermalBand.WARM, humidity = HumidityBand.HUMID, wind = WindBand.WINDY, sweat = 2, steps = 4),
        input(
            thermal = ThermalBand.HOT, humidity = HumidityBand.SATURATED, wind = WindBand.STILL,
            medium = Medium.WATER, sweat = 3, steps = 6,
        ),
        input(
            thermal = ThermalBand.COOL, humidity = HumidityBand.DRY, wind = WindBand.GUSTY,
            medium = Medium.SAND, trigger = CremasterTrigger.COLD, sweat = 0, steps = 2,
        ),
        input(
            thermal = ThermalBand.HOT, humidity = HumidityBand.DRY, wind = WindBand.GUSTY,
            medium = Medium.WET_CLOTH, trigger = CremasterTrigger.STARTLE,
            turgor = Direction.UP, sweat = 2, steps = 5,
        ),
        input(
            thermal = ThermalBand.COOL, humidity = HumidityBand.HUMID, wind = WindBand.BREEZE,
            medium = Medium.WET_CLOTH, posture = Posture.LIE, trigger = CremasterTrigger.TOUCH,
            turgor = Direction.DOWN, sweat = 3, steps = 6,
        ),
        input(
            thermal = ThermalBand.MILD, humidity = HumidityBand.SATURATED, wind = WindBand.STILL,
            trigger = CremasterTrigger.TOUCH, sweat = 1, steps = 3,
        ),
        input(
            thermal = ThermalBand.HOT, humidity = HumidityBand.NORMAL, wind = WindBand.WINDY,
            posture = Posture.INVERT, turgor = Direction.UP, sweat = 0, steps = 1,
        ),
        input(
            thermal = ThermalBand.COOL, humidity = HumidityBand.NORMAL, wind = WindBand.STILL,
            posture = Posture.SIDE, trigger = CremasterTrigger.COLD, sweat = 99, steps = 999,
        ),
    )

    @Test
    fun `C4_旧开关默认旧行为_十例逐字节一致`() {
        assertTrue(ThermoModelConfig.LEGACY_ENABLED_DEFAULT)
        assertFalse(ThermoModelConfig.NEW_CONTRACT_ENABLED_DEFAULT)
        assertEquals(ThermoPath.LEGACY, LegacySwitch.path())
        assertEquals(ThermoPath.LEGACY, LegacySwitch.pathForNewContract())
        assertEquals(ThermoPath.CONTRACT, LegacySwitch.path(legacyEnabled = false))
        assertEquals(ThermoPath.CONTRACT, LegacySwitch.pathForNewContract(enabled = true))

        val defaultRun = ThermoContract.run(input())
        assertEquals(ThermoPath.LEGACY, defaultRun.path)
        assertNull(defaultRun.snapshot)
        assertNull(defaultRun.exposure)
        assertNull(defaultRun.context)
        assertTrue(defaultRun.mechanisms.isEmpty())

        val cases = tenCases()
        assertEquals(10, cases.size)
        cases.forEachIndexed { index, case ->
            val oldVerdict = Thermo.judge(case)
            val run = ThermoContract.run(case)
            assertEquals("第${index + 1}例结论一致", oldVerdict, run.verdict)
            assertEquals("第${index + 1}例只取结论一致", oldVerdict, ThermoContract.judge(case))
            val oldText = oldVerdict.reading?.let { Thermo.render(it) } ?: oldVerdict.messages.joinToString("|")
            val newText = run.verdict.reading?.let { Thermo.render(it) } ?: run.verdict.messages.joinToString("|")
            assertArrayEquals("第${index + 1}例输出逐字节一致", oldText.toByteArray(), newText.toByteArray())
            assertNull("旧路径不得生成快照", run.snapshot)
        }
    }

    @Test
    fun `C5_七机制仍齐且方向断言与回落夹具仍过`() {
        assertEquals(7, MechanismTable.ALL.size)
        assertEquals(MechanismIds.ALL, MechanismTable.ALL.map { it.id })
        assertTrue(ThermoChecks.mechanismsComplete().isEmpty())
        assertTrue(ThermoChecks.directionsHold().isEmpty())
        assertTrue(ThermoChecks.recoilWorks(CremasterTrigger.COLD, 1).isEmpty())
    }

    @Test
    fun `C6_新契约并行可用_默认旧路径不产快照_新路径产齐且Unknown风进missingInputs`() {
        val case = input(steps = 2)
        val old = Thermo.judge(case)
        val run = ThermoContract.run(case, ThermoPath.CONTRACT)
        assertEquals(ThermoPath.CONTRACT, run.path)
        assertEquals(old, run.verdict)
        assertNotNull(run.snapshot)
        assertNotNull(run.exposure)
        assertEquals(3, run.mechanisms.size)
        assertNotNull(run.context)
        assertEquals(Posture.STAND, run.context?.posture)

        val env = presentAll().copy(wind = Unknown("风速缺失"))
        val unknownRun = ThermoContract.run(case, ThermoPath.CONTRACT, environment = env)
        assertFalse(unknownRun.verdict.red)
        assertTrue("Unknown 风速必须进快照 missingInputs", unknownRun.snapshot?.missingInputs?.contains("wind") == true)
        assertTrue(unknownRun.exposure?.missingInputs?.contains("wind") == true)

        val noContext = ExposureContext.from(input())
        assertTrue(noContext.timeWindow is Unknown)
    }
}
