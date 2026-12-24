// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百四十八批 · 2026-11-24 追加「男性的耐受与恢复档」：三档齐、默认中、
// 高耐受须依据、外显与承受不绑定、恢复能力只改恢复档不改观察子档、不做医学分级。
package com.example.zhengdao.baopu.state.injury

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class InjuryProfileTest {

    @Test
    fun `追加_三档齐各四档且标签逐字对齐`() {
        assertEquals(4, ToleranceTier.COUNT)
        assertEquals(listOf("低", "中", "偏高", "高"), ToleranceTier.entries.map { it.label })
        assertEquals(4, RecoverySpeedTier.COUNT)
        assertEquals(listOf("慢", "中", "快", "很快"), RecoverySpeedTier.entries.map { it.label })
        assertEquals(4, PainShowTier.COUNT)
        assertEquals(listOf("不显", "忍着", "明显", "失能"), PainShowTier.entries.map { it.label })
        for (label in ToleranceTier.entries.map { it.label } + RecoverySpeedTier.entries.map { it.label } +
            PainShowTier.entries.map { it.label }) {
            assertFalse("档名不得用「度」式分级：$label", label.contains("度"))
        }
    }

    @Test
    fun `追加_默认三档为中_不许把男人能扛或高耐受当默认`() {
        val profile = InjuryProfile.default()
        assertTrue(profile.complete)
        assertEquals(ToleranceTier.MEDIUM, profile.tolerance)
        assertEquals(RecoverySpeedTier.MEDIUM, profile.recoverySpeed)
        assertNotEquals("默认不得是不显", PainShowTier.HIDDEN, profile.painShow)
        assertTrue("默认不得带高耐受依据", profile.toleranceBasis.isEmpty())
        assertNotEquals("默认不得是高耐受", ToleranceTier.HIGH, profile.tolerance)
        assertTrue("默认三档检查须全绿", InjuryChecks.profileOk(profile))
        assertTrue(InjuryChecks.profileFindings(profile).none { it.level == InjuryFindingLevel.RED })
    }

    @Test
    fun `追加_三档缺一即红且渲染前必须齐全`() {
        val full = InjuryProfile.default()
        val missingTolerance = full.copy(tolerance = null)
        val missingRecovery = full.copy(recoverySpeed = null)
        val missingShow = full.copy(painShow = null)
        for (p in listOf(missingTolerance, missingRecovery, missingShow)) {
            assertFalse("缺档不得算完整", p.complete)
            assertFalse("缺档必须判红", InjuryChecks.profileOk(p))
            assertTrue(InjuryChecks.profileFindings(p).any { it.level == InjuryFindingLevel.RED })
            assertThrows(IllegalArgumentException::class.java) {
                InjurySheet.render(
                    InjuryInput(
                        mechanism = InjuryMechanism.BLUNT, zone = InjuryZone.TESTIS,
                        intensity = InjuryIntensity.MEDIUM, profile = p,
                    ),
                )
            }
        }
    }

    @Test
    fun `追加_高耐受无依据判红_有任一依据才通过`() {
        val noBasis = InjuryProfile(ToleranceTier.HIGH, RecoverySpeedTier.MEDIUM, PainShowTier.OBVIOUS)
        assertFalse("写高耐受无依据必须判红", InjuryChecks.profileOk(noBasis))
        val findings = InjuryChecks.profileFindings(noBasis)
        assertTrue(findings.any { it.level == InjuryFindingLevel.RED && it.code == "高耐受无依据" })
        assertThrows("高耐受无依据不得通过渲染", IllegalArgumentException::class.java) {
            InjurySheet.render(
                InjuryInput(
                    mechanism = InjuryMechanism.BLUNT, zone = InjuryZone.TESTIS,
                    intensity = InjuryIntensity.MEDIUM, profile = noBasis,
                ),
            )
        }
        for (basis in ToleranceBasis.entries) {
            val withBasis = noBasis.copy(toleranceBasis = setOf(basis))
            assertTrue("有依据 ${basis.label} 应通过", InjuryChecks.profileOk(withBasis))
        }
        val elevated = InjuryProfile(ToleranceTier.ELEVATED, RecoverySpeedTier.MEDIUM, PainShowTier.OBVIOUS)
        assertTrue("偏高档不等同高耐受，无依据不判红", InjuryChecks.profileOk(elevated))
        assertEquals(listOf("年龄档", "体型与肌量", "训练/劳动史", "既往伤"), ToleranceBasis.entries.map { it.label })
    }

    @Test
    fun `追加_承受档与外显档互不绑定_4乘4组合都成立且不改身体后果`() {
        assertTrue("两轴独立自检须通过", InjuryChecks.axesIndependent())
        val baseline = InjurySheet.evaluate(
            InjuryInput(InjuryMechanism.BLUNT, InjuryZone.TESTIS, InjuryIntensity.HEAVY),
        )
        for (tol in ToleranceTier.entries) for (show in PainShowTier.entries) {
            val basis = if (tol == ToleranceTier.HIGH) setOf(ToleranceBasis.TRAINING) else emptySet()
            val profile = InjuryProfile(tol, RecoverySpeedTier.MEDIUM, show, basis)
            assertTrue("$tol/$show 应成立", InjuryChecks.profileOk(profile))
            val out = InjurySheet.evaluate(
                InjuryInput(InjuryMechanism.BLUNT, InjuryZone.TESTIS, InjuryIntensity.HEAVY, profile = profile),
            )
            assertEquals("承受档不得改色变", baseline.color, out.color)
            assertEquals("承受档不得改肿起", baseline.swell, out.swell)
            assertEquals("承受档不得改形态", baseline.shape, out.shape)
            assertEquals("外显档不得改活动受限", baseline.motionLimit, out.motionLimit)
            assertEquals("外显档不得改触碰敏感", baseline.touchSensitive, out.touchSensitive)
            assertEquals("外显档不得改观察档", baseline.observation, out.observation)
            assertEquals("外显档不得改疼痛强度", baseline.painIntensity, out.painIntensity)
            assertEquals("两轴不得改恢复档", baseline.recoveryStart, out.recoveryStart)
            assertEquals("两轴不得改长期痕迹", baseline.trace, out.trace)
            assertEquals(tol, out.tolerance)
            assertEquals(show, out.painShow)
            val text = InjurySheet.line(out)
            assertTrue("输出须带承受档：$text", text.contains("承受档=${tol.label}"))
            assertTrue("输出须带外显档：$text", text.contains("外显=${show.label}"))
            assertFalse("输出不得出现度：$text", text.contains("度"))
        }
    }

    @Test
    fun `追加_恢复能力档越快恢复档不更慢_且不改观察子档`() {
        assertTrue(InjuryChecks.recoverySpeedMonotonic())
        val base = InjurySheet.evaluate(InjuryInput(InjuryMechanism.BLUNT, InjuryZone.TESTIS, InjuryIntensity.MEDIUM))
        val shifts = RecoverySpeedTier.entries.map { speed ->
            val profile = InjuryProfile(ToleranceTier.MEDIUM, speed, PainShowTier.OBVIOUS)
            val out = InjurySheet.evaluate(
                InjuryInput(InjuryMechanism.BLUNT, InjuryZone.TESTIS, InjuryIntensity.MEDIUM, profile = profile),
            )
            assertEquals("恢复能力不得改色变", base.color, out.color)
            assertEquals("恢复能力不得改肿起", base.swell, out.swell)
            assertEquals("恢复能力不得改观察档", base.observation, out.observation)
            assertEquals("恢复能力不得改长期痕迹", base.trace, out.trace)
            out.recoveryStart.level
        }
        assertTrue("慢档不得比快档更快：$shifts", shifts[0] >= shifts[1] && shifts[1] >= shifts[2] && shifts[2] >= shifts[3])
        assertEquals("慢档把最重档钳在三档", 3, RecoverySpeedTier.SLOW.shift(3))
        assertEquals("很快档把恢复压到快速消", 1, RecoverySpeedTier.VERY_FAST.shift(1))
        assertEquals("很快档把最重档压到一档", 1, RecoverySpeedTier.VERY_FAST.shift(3))
    }
}
