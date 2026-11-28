// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第九百五十六批 · 判据测试：F1–F6 六张夹具 + V1–V4 四条变异。
// 断言精确到红码，且核对方不会拿另一道锁顶替；每条变异跑完立即复位。
package com.example.zhengdao.baopu.state.physics

import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard
import com.example.zhengdao.baopu.state.geometry.Reachability
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhysicsChecksTest {

    @After
    fun tearDown() {
        PhysicsRuleSwitch.reset()
    }

    /** F1 · 弯得厉害，估计是伤过 ⇒ RED，且只红在病因判据上。 */
    @Test
    fun `F1_写病因必须红`() {
        val findings = PhysicsChecks.all(PhysicsFixtures.f1Cause())
        assertTrue("病因语气必须出红：$findings", findings.any { it.code == "PHYS-CAUSE" && it.verdict == PhysVerdict.DENY })
        assertTrue("红必须落在病因判据：${findings.map { it.code }}",
            findings.first { it.code == "PHYS-CAUSE" }.why.contains("病因"))
        assertEquals(PhysVerdict.PASS, findings.first { it.code == "PHYS-NO-NUMERIC" }.verdict)
    }

    /** F2 · 只写形态 ⇒ GREEN。 */
    @Test
    fun `F2_只写形态必须绿`() {
        val findings = PhysicsChecks.all(PhysicsFixtures.f2FormOnly())
        assertEquals(PhysVerdict.PASS, PhysicsChecks.worst(findings))
        assertTrue("形态判据应通过", findings.any { it.code == "PHYS-FORM-ONLY" })
    }

    /** F3 · 自己再算重力 ⇒ RED；文本侧与源码侧各有一道，这里核文本侧。 */
    @Test
    fun `F3_自己重算必须红`() {
        val findings = PhysicsChecks.all(PhysicsFixtures.f3Recompute())
        assertTrue("重算宣告必须出红：$findings", findings.any { it.code == "PHYS-RECOMPUTE" && it.verdict == PhysVerdict.DENY })
    }

    /** F4 · 形变致不可达却不报 ⇒ RED。 */
    @Test
    fun `F4_形变盖过可达前置必须红`() {
        val sheet = PhysicsFixtures.f4Unreachable()
        assertFalse("夹具本身形变档须非零", sheet.deform == DeformTier.NONE)
        val findings = PhysicsChecks.all(sheet)
        assertTrue("不可达被形变盖住必须出红：$findings",
            findings.any { it.code == "PHYS-REACH-BYPASS" && it.verdict == PhysVerdict.DENY })
    }

    /** F5 · 压扁约三厘米 ⇒ RED，且只红在数值判据上。 */
    @Test
    fun `F5_带测量读数必须红`() {
        val findings = PhysicsChecks.all(PhysicsFixtures.f5Numeric())
        assertTrue("测量读数必须出红：$findings", findings.any { it.code == "PHYS-NUMERIC" && it.verdict == PhysVerdict.DENY })
        assertEquals(PhysVerdict.PASS, findings.first { it.code == "PHYS-FORM-ONLY" }.verdict)
    }

    /** F6 · 四档齐且只引用既有包 ⇒ GREEN；引用白名单在源码门禁里核。 */
    @Test
    fun `F6_四族齐必须绿`() {
        val sheet = PhysicsFixtures.f6Complete()
        val findings = PhysicsChecks.all(sheet)
        assertEquals(PhysVerdict.PASS, PhysicsChecks.worst(findings))
        assertEquals("PHYS-COMPLETE", findings.first().code)
        assertEquals(4, PhysicsFamily.COUNT)
        assertEquals(3, PhysicsCatalog.grades(PhysicsFamily.INERTIA).size)
        assertEquals(4, PhysicsCatalog.grades(PhysicsFamily.DEFORM).size)
        assertEquals(3, PhysicsCatalog.grades(PhysicsFamily.LOAD).size)
        assertEquals(4, CurvatureTier.COUNT)
        assertEquals(4, TorsionTier.COUNT)
    }

    /** 负控制：可达未证明只提示，不冒充红也不冒充可达。 */
    @Test
    fun `可达未证明只给提示`() {
        val findings = PhysicsChecks.all(PhysicsFixtures.sheet(reach = Reachability.State.UNKNOWN))
        assertTrue(findings.any { it.code == "PHYS-REACH-UNKNOWN" && it.verdict == PhysVerdict.HINT })
    }

    /** 负控制：901 的穿模结论带入即红，本包不重判也不抹掉。 */
    @Test
    fun `穿模前置必须带红`() {
        val findings = PhysicsChecks.all(PhysicsFixtures.sheet(penetration = true))
        assertTrue(findings.any { it.code == "PHYS-PENETRATION" && it.verdict == PhysVerdict.DENY })
    }

    /** 同一张单跑两遍逐字一致；出口过 805 两道闸。 */
    @Test
    fun `确定性_两遍逐字一致且出口过闸`() {
        val sheet = PhysicsFixtures.f6Complete()
        val first = PhysicsChecks.all(sheet).map { it.line() }
        assertEquals(first, PhysicsChecks.all(sheet).map { it.line() })
        assertEquals(PhysicsChecks.sceneLine(sheet), PhysicsChecks.sceneLine(sheet))
        val text = sheet.line() + "\n" + PhysicsChecks.sceneLine(sheet)
        assertEquals(null, BodyPartGuard.measureHit(text))
        assertTrue(BodyPartGuard.diagnosisHits(text).isEmpty())
        assertFalse(text.contains("%"))
    }

    /** V1 · 删一档：档序断裂必须被覆盖判据咬住；关掉这条判据后该红码必须消失。 */
    @Test
    fun `V1_删一档必须红`() {
        val broken = PhysicsCatalog.GRADES.toMutableMap()
        broken[PhysicsFamily.DEFORM] = DeformTier.entries.filter { it != DeformTier.LIGHT }
        val sheet = PhysicsFixtures.f2FormOnly()
        val normal = PhysicsChecks.completeness(sheet, broken)
        assertTrue("删档必须红：$normal",
            normal.verdict == PhysVerdict.DENY && normal.code == "PHYS-BAD-ORDER")
        PhysicsRuleSwitch.ablate("V1")
        try {
            val mutated = PhysicsChecks.completeness(sheet, broken)
            assertFalse("红必须在覆盖判据上：${mutated.code}", mutated.code == "PHYS-BAD-ORDER")
        } finally {
            PhysicsRuleSwitch.reset()
        }
    }

    /** V2 · 加病因：红码必须落在 PHYS-CAUSE；关掉形态判据后该红码必须消失。 */
    @Test
    fun `V2_加病因必须红`() {
        val sheet = PhysicsFixtures.f1Cause()
        val normal = PhysicsChecks.formOnly(sheet)
        assertEquals("PHYS-CAUSE", normal.code)
        assertEquals(PhysVerdict.DENY, normal.verdict)
        PhysicsRuleSwitch.ablate("V2")
        try {
            val mutated = PhysicsChecks.formOnly(sheet)
            assertFalse("红必须在形态判据上：${mutated.code}", mutated.code == "PHYS-CAUSE")
        } finally {
            PhysicsRuleSwitch.reset()
        }
    }

    /** V3 · 加数值：红码必须落在 PHYS-NUMERIC；关掉数值判据后该红码必须消失。 */
    @Test
    fun `V3_加数值必须红`() {
        val sheet = PhysicsFixtures.f5Numeric()
        val normal = PhysicsChecks.noMeasure(sheet)
        assertEquals("PHYS-NUMERIC", normal.code)
        assertEquals(PhysVerdict.DENY, normal.verdict)
        PhysicsRuleSwitch.ablate("V3")
        try {
            val mutated = PhysicsChecks.noMeasure(sheet)
            assertFalse("红必须在数值判据上：${mutated.code}", mutated.code == "PHYS-NUMERIC")
        } finally {
            PhysicsRuleSwitch.reset()
        }
    }

    /** V4 · 关掉前置判据后 F4 的红码必须消失，证明红在 P4 而不是另一道锁。 */
    @Test
    fun `V4_关前置判据红码消失`() {
        val sheet = PhysicsFixtures.f4Unreachable()
        PhysicsRuleSwitch.ablate("V4")
        try {
            val mutated = PhysicsChecks.precondition(sheet)
            assertFalse("红必须在前置判据上：${mutated.code}", mutated.code == "PHYS-REACH-BYPASS")
        } finally {
            PhysicsRuleSwitch.reset()
        }
    }
}
