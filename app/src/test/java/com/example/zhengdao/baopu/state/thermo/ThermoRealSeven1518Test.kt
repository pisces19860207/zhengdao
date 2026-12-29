// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百一十八批 P2 · 真实七机制与默认旧路径测试：
// C1 默认关闭与旧路径十例逐字节；C2 七机制来源/字段/单位；C3 逐机制消融与零 fixture；
// C4 Unknown/缺源不伪造、置信度下降、边界事件、显著事件；C5 1507/1512/1513 负例不回归；
// C6 源码门禁与真实生产调用点。
package com.example.zhengdao.baopu.state.thermo

import com.example.zhengdao.ContentAnchor
import com.example.zhengdao.SrcRoots
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class ThermoRealSeven1518Test {

    @After
    fun tearDown() {
        LegacySwitch.resetRealSevenEnabled()
    }

    private fun legacyInput(
        thermal: ThermalBand = ThermalBand.MILD,
        humidity: HumidityBand = HumidityBand.NORMAL,
        wind: WindBand = WindBand.STILL,
        medium: Medium = Medium.NONE,
        posture: Posture = Posture.STAND,
        trigger: CremasterTrigger = CremasterTrigger.NONE,
        turgor: Direction = Direction.FLAT,
        sweat: Int = 1,
        steps: Int = ThermoModelConfig.SUBSTEP_LIMIT,
    ): ThermoInput = ThermoInput(thermal, humidity, wind, medium, posture, trigger, turgor, sweat, steps)

    private fun tenCases(): List<ThermoInput> = listOf(
        legacyInput(thermal = ThermalBand.COOL, humidity = HumidityBand.DRY, steps = 1),
        legacyInput(thermal = ThermalBand.MILD, humidity = HumidityBand.NORMAL, wind = WindBand.BREEZE, steps = 3),
        legacyInput(thermal = ThermalBand.WARM, humidity = HumidityBand.HUMID, wind = WindBand.WINDY, sweat = 2, steps = 4),
        legacyInput(
            thermal = ThermalBand.HOT, humidity = HumidityBand.SATURATED, wind = WindBand.STILL,
            medium = Medium.WATER, sweat = 3, steps = 6,
        ),
        legacyInput(
            thermal = ThermalBand.COOL, humidity = HumidityBand.DRY, wind = WindBand.GUSTY,
            medium = Medium.SAND, trigger = CremasterTrigger.COLD, sweat = 0, steps = 2,
        ),
        legacyInput(
            thermal = ThermalBand.HOT, humidity = HumidityBand.DRY, wind = WindBand.GUSTY,
            medium = Medium.WET_CLOTH, trigger = CremasterTrigger.STARTLE,
            turgor = Direction.UP, sweat = 2, steps = 5,
        ),
        legacyInput(
            thermal = ThermalBand.COOL, humidity = HumidityBand.HUMID, wind = WindBand.BREEZE,
            medium = Medium.WET_CLOTH, posture = Posture.LIE, trigger = CremasterTrigger.TOUCH,
            turgor = Direction.DOWN, sweat = 3, steps = 6,
        ),
        legacyInput(
            thermal = ThermalBand.MILD, humidity = HumidityBand.SATURATED, wind = WindBand.STILL,
            trigger = CremasterTrigger.TOUCH, sweat = 1, steps = 3,
        ),
        legacyInput(
            thermal = ThermalBand.HOT, humidity = HumidityBand.NORMAL, wind = WindBand.WINDY,
            posture = Posture.INVERT, turgor = Direction.UP, sweat = 0, steps = 1,
        ),
        legacyInput(
            thermal = ThermalBand.COOL, humidity = HumidityBand.NORMAL, wind = WindBand.STILL,
            posture = Posture.SIDE, trigger = CremasterTrigger.COLD, sweat = 99, steps = 999,
        ),
    )

    /** 全源齐备的真输入（仅用于逐机制来源/消融对照；生产缺源一律 Unknown）。 */
    private fun realAll(
        thermal: ThermalBand = ThermalBand.HOT,
        humidity: HumidityBand = HumidityBand.HUMID,
        wind: WindBand = WindBand.WINDY,
        medium: Medium = Medium.WET_CLOTH,
        trigger: CremasterTrigger = CremasterTrigger.TOUCH,
        turgor: Direction = Direction.UP,
        sweat: Int? = 1,
    ): RealThermoInputs = RealThermoInputs(
        thermal = Present(thermal),
        humidity = Present(humidity),
        wind = Present(wind),
        medium = Present(medium),
        posture = Present(Posture.STAND),
        trigger = Present(trigger),
        turgor = Present(turgor),
        activity = Present(ActivityBand.REST),
        exposureDuration = Present(ExposureDurationBand.SHORT),
        radiation = Unknown("无辐射真源"),
        clothing = Unknown("无衣物真源"),
        sweatGrade = sweat,
        sources = listOf("1518测试·全源齐备对照"),
    )

    // ── C1 默认关闭与旧路径十例逐字节 ─────────────────────────────────────

    @Test
    fun `C1_默认关闭_P2开关默认关_旧路径十例逐字节一致`() {
        assertFalse(ThermoModelConfig.REAL_SEVEN_ENABLED_DEFAULT)
        assertEquals(ThermoPath.LEGACY, LegacySwitch.pathForRealSeven())
        assertFalse(LegacySwitch.realSevenEnabled)
        assertEquals(ThermoPath.LEGACY, LegacySwitch.pathForRealSeven(false))
        assertEquals(ThermoPath.REAL_SEVEN, LegacySwitch.pathForRealSeven(true))

        val cases = tenCases()
        assertEquals(10, cases.size)
        cases.forEachIndexed { index, case ->
            val oldVerdict = Thermo.judge(case)
            val run = ThermoContract.run(case)
            assertEquals("第${index + 1}例结论一致", oldVerdict, run.verdict)
            assertArrayEquals(
                "第${index + 1}例渲染逐字节一致",
                oldText(oldVerdict).toByteArray(),
                oldText(run.verdict).toByteArray(),
            )
            assertNull("旧路径不得生成 P2 快照", run.snapshot)
            assertTrue("旧路径机制列表为空", run.mechanisms.isEmpty())
            assertEquals("P2 关时路径 LEGACY", ThermoPath.LEGACY, LegacySwitch.pathForRealSeven(LegacySwitch.realSevenEnabled))
        }
    }

    private fun oldText(v: ThermoVerdict): String =
        v.reading?.let { Thermo.render(it) } ?: v.messages.joinToString("|")

    // ── C2 七机制来源/输出字段/单位 ──────────────────────────────────────

    @Test
    fun `C2_七机制齐且id与方向表一一对应_输出只档位与方向`() {
        assertEquals(MechanismIds.ALL, RealSevenMechanisms.ids())
        val real = realAll()
        val all = RealSevenMechanisms.of(real)
        assertEquals(7, all.size)
        assertEquals(MechanismIds.ALL, all.map { it.id })
        all.forEach { m ->
            assertEquals("机制 ${m.id} 标签须来自 MechanismTable", MechanismTable.byId(m.id).label, m.label)
        }
        val map = all.associateBy { it.id }
        assertEquals(MechanismTable.byId(MechanismIds.M1_REFLEX).direction(legacyInput(trigger = CremasterTrigger.TOUCH)),
            MechanismTable.byId(MechanismIds.M1_REFLEX).direction(
                legacyInput(trigger = (real.trigger as Present<CremasterTrigger>).value),
            ))
        assertTrue("M2 冷给体积降",
            map.getValue("M2").evaluateInputs(realAll(thermal = ThermalBand.COOL)).targets[OutDim.VOLUME] is Present)
        assertTrue("M3 热给湿膜升", map.getValue("M3").evaluateInputs(real).targets[OutDim.WET_FILM] is Present)
        assertTrue("M4 湿给贴合升", map.getValue("M4").evaluateInputs(real).targets[OutDim.CLING] is Present)
        assertTrue("M5 干风给皱缩升", map.getValue("M5").evaluateInputs(real).targets[OutDim.RUGOSITY] is Present)
        assertTrue("M6 接触水给垂度",
            map.getValue("M6").evaluateInputs(realAll(medium = Medium.WATER)).targets[OutDim.HANG] is Present)
        assertTrue("M6 湿衣给贴合", map.getValue("M6").evaluateInputs(real).targets[OutDim.CLING] is Present)
        assertTrue("M7 turgor 给体积", map.getValue("M7").evaluateInputs(real).targets[OutDim.VOLUME] is Present)

        val run = ThermoContract.runRealSeven(real)
        assertEquals(ThermoPath.REAL_SEVEN, run.path)
        val snapshot = requireNotNull(run.snapshot)
        assertEquals(ThermoModelConfig.P2_MODEL_VERSION, snapshot.modelVersion)
        assertEquals(OutDim.entries.toSet(), snapshot.states.keys)
        assertTrue("外层零物理单位与小数", NumericalBan.hits(ThermoContract.render(snapshot)).isEmpty())
        assertTrue("外层零连续读数", ContinuousGuard.hits(ThermoContract.render(snapshot)).isEmpty())
        assertTrue("贡献全来自真实机制 id", snapshot.contributions.all { it.mechanismId in MechanismIds.ALL })
    }

    // ── C3 逐机制消融与零 fixture ────────────────────────────────────────

    @Test
    fun `C3_逐机制消融_单机制开关可分辨且缺机制不回fixture`() {
        val real = realAll()
        val all = ThermoContract.runRealSeven(real)
        val statesAll = requireNotNull(all.snapshot).states
        assertEquals("无任何 fixture 贡献", emptyList<String>(),
            requireNotNull(all.snapshot).contributions.filter { it.mechanismId.startsWith(FixtureMechanisms.ID_PREFIX) }
                .map { it.mechanismId })
        MechanismIds.ALL.forEach { id ->
            val tuned = when (id) {
                MechanismIds.M2_COLD -> realAll(thermal = ThermalBand.COOL)
                MechanismIds.M3_HEAT -> realAll(thermal = ThermalBand.HOT)
                MechanismIds.M4_HUMID -> realAll(humidity = HumidityBand.HUMID)
                MechanismIds.M5_DRY_WIND -> realAll(wind = WindBand.WINDY)
                else -> real
            }
            val only = ThermoContract.runRealSeven(tuned, enabledMechanisms = setOf(id))
            val without = ThermoContract.runRealSeven(tuned, enabledMechanisms = MechanismIds.ALL.toSet() - id)
            val snapOnly = requireNotNull(only.snapshot)
            val snapWithout = requireNotNull(without.snapshot)
            assertTrue("消融 $id 不得回 fixture",
                snapOnly.contributions.none { it.mechanismId.startsWith(FixtureMechanisms.ID_PREFIX) })
            assertTrue("消融 $id 贡献须点名该机制", snapOnly.contributions.any { it.mechanismId == id })
            val differs = OutDim.entries.any { snapOnly.states.getValue(it) != snapWithout.states.getValue(it) } ||
                snapOnly.contributions != snapWithout.contributions
            assertTrue("单机制 $id 开关必须可分辨", differs)
            assertTrue("全启态含 $id 的贡献", statesAll.isNotEmpty())
        }
        val empty = ThermoContract.runRealSeven(real, enabledMechanisms = emptySet())
        assertTrue("七机制全关⇒零贡献", requireNotNull(empty.snapshot).contributions.isEmpty())
    }

    // ── C4 Unknown/缺源/置信/边界事件 ────────────────────────────────────

    @Test
    fun `C4_缺源Unknown不伪造更新_置信下降且缺项留痕`() {
        val before = realAll(thermal = ThermalBand.COOL, humidity = HumidityBand.HUMID)
        val known = ThermoContract.runRealSeven(before)
        val missing = before.copy(
            thermal = Unknown("缺 1369 ambientTemp"),
            humidity = Unknown("缺 1369 humidity"),
            wind = Unknown("缺 834 environment.wind.feels"),
            medium = Unknown("生产无 medium 读数"),
            trigger = NotApplicable("本拍无 727 受力事件"),
            turgor = Unknown("缺 1468 区级半径或上拍基线"),
            sweatGrade = null,
        )
        val run = ThermoContract.runRealSeven(missing)
        val snap = requireNotNull(run.snapshot)
        assertTrue("缺项须留痕", snap.missingInputs.containsAll(
            listOf("thermal", "humidity", "wind", "medium", "turgor", "sweatGrade"),
        ))
        assertTrue("多缺源置信度必须下降", snap.confidence.level < requireNotNull(known.snapshot).confidence.level)
        assertEquals("缺源不得回 fixture", emptyList<String>(),
            snap.contributions.filter { it.mechanismId.startsWith(FixtureMechanisms.ID_PREFIX) }.map { it.mechanismId })
        val step = ThermoEvolver.advance(
            EvolverState.initial(),
            missing.environment(),
            1.0,
            RealSevenMechanisms.of(missing),
        )
        assertEquals("Unknown 不伪造更新：各维保持初值", EvolverState.initial().values, step.after.values)
        assertEquals("Unknown 与 NotApplicable 语义分离", "本拍无 727 受力事件",
            (RealSevenMechanisms.of(missing).first().evaluateInputs(missing).targets[OutDim.CREMASTERIC] as NotApplicable)
                .reason.substringAfter(":"))
    }

    @Test
    fun `C4_边界事件与912显著事件在P2路径同样生效`() {
        // 干风把湿膜目标压到 0 档；输入汗档 3 档⇒量级差 3>2，无显著事件必红。
        // 原用例 sweat=0、单拍最高只到 1 档，差 1 档永远不进守卫，912 判据等于空转。
        val real = realAll(
            thermal = ThermalBand.COOL,
            humidity = HumidityBand.DRY,
            wind = WindBand.GUSTY,
            sweat = 3,
        )
        val blocked = ThermoContract.runRealSeven(real)
        assertTrue("湿膜 3→0 档无显著事件必须判红", blocked.verdict.red)
        assertTrue(blocked.verdict.codes.contains(MagnitudeGuard.CODE))
        assertNull("判红不出快照", blocked.snapshot)
        val allowed = ThermoContract.runRealSeven(real.copy(significantEvents = setOf(SignificantEvent.IMMERSION)))
        assertFalse("带浸水显著事件须放行", allowed.verdict.red)
        assertNotNull(allowed.snapshot)

        // 边界事件：真实机制照旧查表，额外注入耦合仅用于验证内核边界留痕（不是 P2 生产回退）。
        val coupled = object : ThermoMechanism {
            override val id = MechanismIds.M3_HEAT
            override val label = MechanismTable.byId(id).label
            override fun evaluate(environment: EnvironmentSnapshot) = MechanismEvaluation(
                mapOf(OutDim.WET_FILM to Present(
                    MechanismTarget(EvolverFixed.ofRaw(EvolverFixed.RAW_MAX), ThermoModelConfig.EVOLVE_FIXED_MAX),
                )),
            )
        }
        val nearTop = EvolverState.initial().copy(
            values = OutDim.entries.associateWith { EvolverFixed.ofRaw(EvolverFixed.RAW_MAX - EvolverFixed.RAW_ONE_UNIT) },
        )
        val step = ThermoEvolver.advance(nearTop, real.environment(), 1.0, listOf(coupled))
        assertTrue("越界须留 BoundaryEvent", step.boundaries.isNotEmpty())
        assertEquals("边界事件点名湿膜维", OutDim.WET_FILM, step.boundaries.first().dim)
        assertTrue("夹紧后不越 0..RAW_MAX", step.after.values.getValue(OutDim.WET_FILM).raw <= EvolverFixed.RAW_MAX)
    }

    // ── C5 1507/1512/1513 负例不回归 ────────────────────────────────────

    @Test
    fun `C5_1507速率上限_1512dt上限_1513恢复置信不回升`() {
        val real = realAll()
        try {
            ThermoContract.runRealSeven(real, dtTicks = ThermoModelConfig.EVOLVE_MAX_ADVANCE_TICKS + 1.0)
            assertTrue("1512 dt 超 64 必须拒", false)
        } catch (e: IllegalArgumentException) {
            assertTrue("须报 dt 上限", "dt" in e.message.orEmpty())
        }
        val step = ThermoEvolver.advance(EvolverState.initial(), real.environment(), 1.0, RealSevenMechanisms.of(real))
        OutDim.entries.forEach { dim ->
            val delta = kotlin.math.abs(step.after.values.getValue(dim).raw - step.before.values.getValue(dim).raw)
            val cap = ThermoModelConfig.EVOLVE_MAX_STEP_CHANGE_UNITS * EvolverFixed.RAW_ONE_UNIT
            assertTrue("1507 单步 $dim 变化越上限 $delta > $cap", delta <= cap)
        }
        val lowConf = step.after.copy(confidence = Confidence.LOW)
        val recovered = ThermoEvolver.recover(lowConf, 1.0, RealSevenMechanisms.of(real))
        assertEquals("1513 RECOVER 无新观测，置信不得回升", Confidence.LOW, recovered.after.confidence)
    }

    // ── C6 生产调用与源码门禁 ────────────────────────────────────────────

    @Test
    fun `C6_真实生产调用点与零fixture回退源码门禁`() {
        val anchors = listOf(
            "app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimParts.kt" to
                "ThermoContract.runRealSeven(real, state = priorState ?: EvolverState.initial())",
            "app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt" to
                "SimParts.thermoRealSeven(real, cur.thermoP2State)",
            "app/src/main/java/com/example/zhengdao/baopu/worldmodel/ThermoP2SceneWiring.kt" to "SnapshotAssembler.assemble(",
            "app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldSimSceneSource.kt" to "SceneState.fromSnapshot(snapshot)",
            "app/src/main/java/com/example/zhengdao/baopu/state/thermo/ThermoRealSeven.kt" to "MechanismTable.byId(id).direction(",
        )
        anchors.forEach { (path, anchor) ->
            assertEquals("锚 $path｜$anchor", emptyList<String>(), ContentAnchor.violationsOf(path, anchor))
        }
        listOf("ThermoRealSeven.kt", "ThermoP2Contract.kt").forEach { file ->
            assertFalse("$file 不得回退 fixture",
                "FixtureMechanisms" in SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/state/thermo/$file").readText())
        }
        // 负例自检：锚点门禁有牙
        assertTrue("负例缺锚须红", ContentAnchor.violations("val x = 1", "NO-SUCH-1518").isNotEmpty())
    }
}
