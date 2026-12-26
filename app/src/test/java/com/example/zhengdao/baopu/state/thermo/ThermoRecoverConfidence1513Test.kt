// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 1513 · 置信度语义回归：置信度是“当前观测完整度”，不是模型内部确定性。
// RECOVER 不请求、不产生新环境观测，必须沿用推进前置信度，不得借空缺失列表回升 HIGH；
// 只有携带新 EnvironmentSnapshot 的 ADVANCE 经评估后才可按缺失数重算。
// Known/Absent/Unknown 三态分离：Present 已知、NotApplicable 明确不适用（不算缺失）、
// Unknown 失败/读不到仍计为缺失并降置信，绝不伪装成空成功。
package com.example.zhengdao.baopu.state.thermo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThermoRecoverConfidence1513Test {

    private fun env(
        thermal: Presence<ThermalBand> = Present(ThermalBand.MILD),
        humidity: Presence<HumidityBand> = Present(HumidityBand.NORMAL),
        wind: Presence<WindBand> = Present(WindBand.STILL),
        radiation: Presence<RadiationBand> = Present(RadiationBand.NONE),
        clothing: Presence<ClothingBand> = Present(ClothingBand.MID),
        activity: Presence<ActivityBand> = Present(ActivityBand.LIGHT),
        exposure: Presence<ExposureDurationBand> = Present(ExposureDurationBand.SHORT),
    ) = EnvironmentSnapshot(thermal, humidity, wind, radiation, clothing, activity, exposure)

    @Test
    fun `1513_缺观测降置信_recover无新观测保持原置信度不升`() {
        var state = EvolverState.initial()
        repeat(3) { state = ThermoEvolver.advance(state, env(), 1.0).after }
        assertEquals(Confidence.HIGH, state.confidence)

        // 温度 Unknown 同时让环境缺失与夹具机制缺失各计一项 => LOW。
        val failedRead = env(thermal = Unknown("温度读取失败"))
        val degraded = ThermoEvolver.advance(state, failedRead, 1.0)
        assertEquals("两项缺失 => LOW", Confidence.LOW, degraded.after.confidence)
        assertTrue(degraded.missingInputs.contains("thermal"))
        assertFalse("失败读数不得当成空成功", degraded.missingInputs.isEmpty())

        var recoveredState = degraded.after
        repeat(5) { index ->
            val recovered = ThermoEvolver.recover(recoveredState, 1.0)
            assertTrue("recover 无观测请求，missing 为空", recovered.missingInputs.isEmpty())
            assertEquals(
                "第 ${index + 1} 次 recover 不得升置信度",
                Confidence.LOW,
                recovered.after.confidence,
            )
            assertEquals(
                "recover 快照也不得升置信度",
                Confidence.LOW,
                ThermoEvolver.snapshot(recovered).confidence,
            )
            recoveredState = recovered.after
        }
    }

    @Test
    fun `1513_recover对所有置信档位原样沿用_含零dt`() {
        val base = EvolverState.initial()
        Confidence.entries.forEach { confidence ->
            val state = base.copy(confidence = confidence)
            listOf(0.0, 1.0).forEach { dt ->
                val recovered = ThermoEvolver.recover(state, dt)
                assertEquals(
                    "recover(dt=$dt) 应保持 $confidence",
                    confidence,
                    recovered.after.confidence,
                )
            }
        }
    }

    @Test
    fun `1513_只有新观测通过判定才提升置信度`() {
        val failedRead = env(thermal = Unknown("温度读取失败"))
        val degraded = ThermoEvolver.advance(EvolverState.initial(), failedRead, 1.0)
        assertEquals(Confidence.LOW, degraded.after.confidence)
        val recovered = ThermoEvolver.recover(degraded.after, 1.0)
        assertEquals(Confidence.LOW, recovered.after.confidence)

        // 新的观测仍带读取失败（两项缺失）：依旧计缺失，不能跳到 HIGH。
        val stillFailed = ThermoEvolver.advance(
            recovered.after,
            env(wind = Unknown("风档读不到"), radiation = Unknown("辐射读不到")),
            1.0,
        )
        assertEquals(Confidence.LOW, stillFailed.after.confidence)
        assertTrue(stillFailed.missingInputs.containsAll(listOf("wind", "radiation")))

        // 完整新观测经评估后允许提升。
        val observed = ThermoEvolver.advance(stillFailed.after, env(), 1.0)
        assertTrue(observed.missingInputs.isEmpty())
        assertEquals(Confidence.HIGH, observed.after.confidence)

        // 部分新观测按当前缺失数重算：一项 Unknown 为 MEDIUM，不是 HIGH。
        val partial = ThermoEvolver.advance(recovered.after, env(wind = Unknown("风档读不到")), 1.0)
        assertEquals(Confidence.MEDIUM, partial.after.confidence)
        assertEquals(listOf("wind"), partial.missingInputs)
    }

    @Test
    fun `1513_Known_Absent_Unknown三态不混_失败不变空成功`() {
        val known = env()
        assertTrue(known.missingInputs().isEmpty())
        assertTrue(known.notApplicableInputs().isEmpty())
        val knownStep = ThermoEvolver.advance(EvolverState.initial(), known, 1.0)
        assertTrue(knownStep.missingInputs.isEmpty())
        assertEquals(Confidence.HIGH, knownStep.after.confidence)

        val absent = env(radiation = NotApplicable("无辐射源"))
        assertEquals("Absent 不算缺失", emptyList<String>(), absent.missingInputs())
        assertEquals(listOf("radiation"), absent.notApplicableInputs())
        val absentStep = ThermoEvolver.advance(EvolverState.initial(), absent, 1.0)
        assertTrue(absentStep.missingInputs.isEmpty())
        assertEquals(Confidence.HIGH, absentStep.after.confidence)

        val failed = env(wind = Unknown("风速读取失败"))
        assertTrue(failed.wind is Unknown)
        assertEquals("风速读取失败", (failed.wind as Unknown).reason)
        assertEquals("Unknown 不是 Absent", emptyList<String>(), failed.notApplicableInputs())
        assertEquals(listOf("wind"), failed.missingInputs())
        val failedStep = ThermoEvolver.advance(EvolverState.initial(), failed, 1.0)
        assertEquals(listOf("wind"), failedStep.missingInputs)
        assertEquals(Confidence.MEDIUM, failedStep.after.confidence)
        assertTrue(
            "失败观测不得变成空成功",
            failedStep.after.confidence.level < Confidence.HIGH.level,
        )

        val threeUnknown = env(
            wind = Unknown("风速读不到"),
            radiation = Unknown("辐射读不到"),
            clothing = Unknown("衣着读不到"),
        )
        val unknownStep = ThermoEvolver.advance(EvolverState.initial(), threeUnknown, 1.0)
        assertEquals(Confidence.UNKNOWN, unknownStep.after.confidence)
        assertTrue(unknownStep.missingInputs.containsAll(listOf("wind", "radiation", "clothing")))
        val recovered = ThermoEvolver.recover(unknownStep.after, 1.0)
        assertEquals(Confidence.UNKNOWN, recovered.after.confidence)
    }
}
