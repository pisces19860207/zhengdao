// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 912 · 可解释边界判据：BeatReference / NumericalBan / MagnitudeGuard / 文件头五条。
package com.example.zhengdao.baopu.state.thermo

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThermoBoundary912Test {

    private fun input(
        thermal: ThermalBand = ThermalBand.MILD,
        humidity: HumidityBand = HumidityBand.NORMAL,
        wind: WindBand = WindBand.STILL,
        medium: Medium = Medium.NONE,
        trigger: CremasterTrigger = CremasterTrigger.NONE,
        sweat: Int = 0,
        steps: Int = 1,
    ) = ThermoInput(
        thermal, humidity, wind, medium, Posture.STAND, trigger,
        Direction.FLAT, sweat, steps,
    )

    @Test
    fun `912一_BeatReference只给动作节拍不给精确秒数`() {
        assertEquals("一拍≈一个动作节拍（数秒级）", BeatReference.DEFINITION)
        assertTrue(BeatReference.DEFINITION.contains("一拍≈一个动作节拍"))
        assertTrue(BeatReference.describe(5).contains("5 拍"))
        assertTrue(BeatReference.violations(BeatReference.DEFINITION).isEmpty())
        assertTrue(BeatReference.violations(BeatReference.describe(6)).isEmpty())
        assertTrue(BeatReference.violations("六拍后他凉了").isEmpty())

        val forbidden = listOf(
            "六拍=六秒",
            "6拍＝6秒",
            "三步等于一分钟",
            "一拍就是2秒",
            "steps 直接当秒",
            "60秒 等于 60 steps",
        )
        forbidden.forEach { text ->
            assertTrue("应咬住拍↔秒换算:$text", BeatReference.violations(text).isNotEmpty())
        }
    }

    @Test
    fun `912二_NumericalBan禁用清单逐项命中_档位文本放行`() {
        val badTexts = listOf(
            "36.5℃", "37°C", "300K", "5焦耳", "10瓦", "5ml", "3秒", "2分钟", "36.5", "温度=2",
        )
        badTexts.forEach { text ->
            assertTrue("应命中数值禁用:$text", NumericalBan.hits(text).isNotEmpty())
            assertTrue("issues 应带红码:$text", NumericalBan.issues(text).first().startsWith(NumericalBan.CODE))
        }
        val clean = "体积=2档(升) · surface[湿膜档=1档(平)] · modelVersion=thermo-p0-2026-12-25"
        assertEquals(emptyList<String>(), NumericalBan.hits(clean))
        assertTrue(NumericalBan.issues(clean).isEmpty())
    }

    @Test
    fun `912三_外层契约反射无物理数值字段`() {
        val forbiddenFieldTokens = listOf(
            "fixed", "milli", "second", "minute", "celsius", "kelvin", "joule", "watt", "ml",
        )
        val forbiddenTypes = listOf(
            Double::class.javaPrimitiveType,
            Double::class.javaObjectType,
            Float::class.javaPrimitiveType,
            Float::class.javaObjectType,
        )
        listOf(
            StateSnapshot::class.java,
            ExposureResult::class.java,
            StateDelta::class.java,
            Contribution::class.java,
        ).forEach { cls ->
            cls.declaredFields.forEach { f ->
                assertFalse(
                    "${cls.simpleName}.${f.name} 不得为浮点",
                    forbiddenTypes.contains(f.type),
                )
                forbiddenFieldTokens.forEach { token ->
                    assertFalse(
                        "${cls.simpleName}.${f.name} 不得含 $token",
                        f.name.lowercase().contains(token),
                    )
                }
            }
        }
    }

    @Test
    fun `912四_量级守卫_一拍0到3无事件红_浸水事件后放行`() {
        val changes = listOf(GradeChange(OutDim.WET_FILM, 0, 3))
        val blocked = MagnitudeGuard.check(changes, emptySet())
        assertTrue(blocked.isNotEmpty())
        assertTrue(blocked.first().startsWith(MagnitudeGuard.CODE))
        assertTrue(MagnitudeGuard.check(changes, setOf(SignificantEvent.IMMERSION)).isEmpty())
        assertTrue(MagnitudeGuard.check(changes, setOf(SignificantEvent.STRONG_SUN)).isEmpty())
        assertTrue(MagnitudeGuard.check(changes, setOf(SignificantEvent.LONG_EXPOSURE)).isEmpty())

        // 差恰为 2 档不算“超过 2 档”，应放行。
        assertTrue(MagnitudeGuard.check(listOf(GradeChange(OutDim.WET_FILM, 0, 2)), emptySet()).isEmpty())
        assertTrue(MagnitudeGuard.check(listOf(GradeChange(OutDim.WET_FILM, 1, 3)), emptySet()).isEmpty())
        assertTrue(MagnitudeGuard.check(listOf(GradeChange(OutDim.WET_FILM, 3, 0)), emptySet()).isNotEmpty())

        // 一拍夹具：steps=1，输出湿膜 3 档；无事件红，浸水事件放行。
        val oneBeat = input(sweat = 0, steps = 1)
        val reading = ThermoReading(
            volume = 1,
            hang = 1,
            rugosity = 1,
            cling = 1,
            cremasteric = 0,
            surface = SurfaceReading(3, 1, 1, emptyList()),
        )
        val snapshot = ThermoSnapshotBuilder.build(oneBeat, reading, EnvironmentSnapshot.from(oneBeat))
        assertEquals(1, snapshot.stepIndex)
        assertEquals(3, snapshot.wetFilm.grade)
        assertTrue(MagnitudeGuard.checkSnapshot(oneBeat, snapshot, emptySet()).isNotEmpty())
        assertTrue(MagnitudeGuard.checkSnapshot(oneBeat, snapshot, setOf(SignificantEvent.IMMERSION)).isEmpty())
    }

    @Test
    fun `912四_新契约路径_真实大幅跳档无事件红_浸水放行`() {
        val heavy = input(
            thermal = ThermalBand.HOT,
            humidity = HumidityBand.SATURATED,
            wind = WindBand.STILL,
            medium = Medium.WATER,
            sweat = 0,
            steps = 6,
        )
        val old = Thermo.judge(heavy)
        assertFalse(old.red)
        assertEquals(3, old.reading?.surface?.wetFilm)

        val blocked = ThermoContract.run(heavy, ThermoPath.CONTRACT)
        assertTrue("无事件大幅跳档必须红", blocked.verdict.red)
        assertTrue(blocked.verdict.codes.contains(MagnitudeGuard.CODE))
        assertNull(blocked.snapshot)
        assertNull(blocked.exposure)

        val allowed = ThermoContract.run(
            heavy,
            ThermoPath.CONTRACT,
            events = setOf(SignificantEvent.IMMERSION),
        )
        assertFalse("浸水事件后应放行", allowed.verdict.red)
        assertEquals(old, allowed.verdict)
        assertNotNull(allowed.snapshot)
        assertEquals(3, allowed.snapshot?.wetFilm?.grade)
        assertEquals(3, allowed.exposure?.target?.getValue(OutDim.WET_FILM)?.grade)
    }

    @Test
    fun `912五_文件头五条不声称缺一即红`() {
        val path = "app/src/main/java/com/example/zhengdao/baopu/state/thermo/ThermoBoundary.kt"
        val source = SrcRoots.find(path).readText()
        assertEquals(5, NoClaimBoundary.STATEMENTS.size)
        assertTrue("实际文件头缺声明:${NoClaimBoundary.missing(source)}", NoClaimBoundary.missing(source).isEmpty())

        NoClaimBoundary.STATEMENTS.forEach { statement ->
            val mutated = source.replace(statement, "")
            assertTrue("删掉一条应红:$statement", NoClaimBoundary.missing(mutated).contains(statement))
        }

        val facade = SrcRoots.find(
            "app/src/main/java/com/example/zhengdao/baopu/state/thermo/Thermo.kt",
        ).readText()
        val facadeHeader = facade.substringBefore("package ")
        assertTrue("730 门面文件头缺声明", NoClaimBoundary.missing(facadeHeader).isEmpty())
        NoClaimBoundary.STATEMENTS.forEach { statement ->
            val mutated = facadeHeader.replace(statement, "")
            assertTrue("730 文件头删一条应红:$statement", NoClaimBoundary.missing(mutated).contains(statement))
        }
    }

    @Test
    fun `912_旧730方向断言不改变`() {
        assertTrue(ThermoChecks.directionsHold().isEmpty())
        assertEquals(7, MechanismTable.ALL.size)
        assertTrue(ThermoChecks.mechanismsComplete().isEmpty())
    }
}
