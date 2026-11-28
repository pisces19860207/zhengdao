// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第九百二十六批 · 事件与声明：默认未证明、必带来源、缺来源按反射、出口过闸、负例注入。
package com.example.zhengdao.baopu.state.erect

import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReflexEventTest {

    /** 不显式传 libido —— 检查默认值方向。 */
    private fun defaultEvent() = ReflexEvent(
        ReflexKind.NOCTURNAL, FrequencyTier.SOMETIMES, DurationTier.BRIEF,
        NoticedTier.ON_WAKE, ResolutionTier.SPONTANEOUS, ErectionSource.NOCTURNAL,
    )

    @Test
    fun `事件默认libido未证明_不是有`() {
        assertEquals(LibidoTier.UNKNOWN, defaultEvent().libido)
        assertFalse(defaultEvent().libido.label == "有")
    }

    @Test
    fun `事件必带来源_来源字段有值`() {
        val e = defaultEvent()
        assertEquals(ErectionSource.NOCTURNAL, e.source)
        assertTrue(e.line().contains("来源=夜勃"))
    }

    @Test
    fun `缺来源声明按反射_未指明不脑补性欲`() {
        val claim = ReflexFixtures.claim(source = null)
        assertEquals(ErectionSource.UNSPECIFIED, claim.effectiveSource())
        assertTrue(claim.effectiveSource().isReflexive())
        val e = claim.toEvent()
        assertEquals(ErectionSource.UNSPECIFIED, e.source)
        assertFalse(e.line().contains("来源=性欲"))
    }

    @Test
    fun `显式性欲来源不被改写为反射`() {
        val claim = ReflexFixtures.claim(source = ErectionSource.SEXUAL, narration = "")
        assertEquals(ErectionSource.SEXUAL, claim.effectiveSource())
        assertFalse(claim.effectiveSource().isReflexive())
    }

    @Test
    fun `出口只出档名与来源_无数值无硬度分级`() {
        val line = defaultEvent().line()
        assertTrue(line.contains("频度=时有"))
        assertTrue(line.contains("察觉=醒来才知"))
        assertFalse(line.contains(HardnessRefProbe.EHS1))
        assertFalse(line.contains("倍"))
    }

    @Test
    fun `闸门自检_注入医学词必被判据咬住`() {
        // 构造期不拒绝原始叙述（否则判据拿不到坏输入）；由 ReflexChecks 出 MEDICAL-LEAK 红结论。
        val c = ReflexFixtures.claim(narration = "勃起异常，建议就医")
        val f = ReflexChecks.noMedical(c)
        assertEquals(ReflexVerdict.DENY, f.verdict)
        assertEquals("MEDICAL-LEAK", f.code)
        assertTrue(BodyPartGuard.diagnosisHits("建议就医").isNotEmpty())
    }

    @Test
    fun `闸门自检_注入推能力词必被判据咬住`() {
        val c = ReflexFixtures.claim(narration = "他这阵子硬得多，肯定那方面强")
        val f = ReflexChecks.noAbility(c)
        assertEquals(ReflexVerdict.DENY, f.verdict)
        assertEquals("ABILITY-LEAK", f.code)
        assertTrue(ReflexGuard.abilityHit("那方面强") != null)
    }
}

/** 硬度字面探针：只用于断言本包出口不带 EHS 分级字样（不 import 810 类型）。 */
private object HardnessRefProbe {
    const val EHS1 = "EHS1"
}
