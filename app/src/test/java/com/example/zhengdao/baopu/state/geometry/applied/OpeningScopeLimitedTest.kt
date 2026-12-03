// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千零九十七批 · G1／G4：孔位结论的范围限缩四问（C7）。
// ① 覆盖哪些目标域（站位档） ② 是否缩小 ③ 缩到哪 ④ 为什么缩——每条都钉「改前没有／改后有」。
package com.example.zhengdao.baopu.state.geometry.applied

import com.example.zhengdao.baopu.state.containment.Stance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpeningScopeLimitedTest {

    private fun params(): OpeningParams =
        OpeningParams(CenterHeightTier.HIGH, ApertureTier.LARGE, WallTier.THIN)

    /** 一次判定只吃一档站位 ⇒ 必须把「只判了这档、另三档没判」写进结论，不许装成全判过。 */
    @Test
    fun `C7_单档判定必须标出未判的三档`() {
        val verdict = OpeningJudge.judge(params(), Stance.KNEEL)

        // ① 本次判定覆盖哪些目标域
        assertEquals("覆盖域只有这一档站位", listOf(Stance.KNEEL.label), verdict.scopeCovered)
        // ② 是否缩小了范围
        assertTrue("单档判定＝范围被缩", verdict.scopeNarrowed)
        // ③ 缩小到什么范围：另三档掉在外面
        assertEquals(
            listOf(Stance.STAND_FRONT.label, Stance.SIDLE.label, Stance.PRONE.label),
            verdict.scopeDropped,
        )
        // ④ 为什么缩
        assertTrue("原因须写清单档判定：${verdict.scopeLimitedReason}", verdict.scopeLimitedReason.contains("单档判定"))
        assertTrue("原因须点名这一档", verdict.scopeLimitedReason.contains(Stance.KNEEL.label))

        // G4 出口：唯一出口必须把范围与原因带出来
        val line = OpeningGuard.line(verdict, emptyList(), emptyList())
        assertTrue("出口缺限缩段：$line", line.contains("|限缩=覆盖跪／未判"))
        assertTrue("出口缺原因：$line", line.contains("|原因=" + verdict.scopeLimitedReason))
    }

    /** 四档总表：四份结论各标各的覆盖域，合起来才覆盖四档——每份都不许自称全量。 */
    @Test
    fun `C7_四档总表各标各的覆盖域`() {
        val survey = OpeningJudge.survey(params())

        assertEquals(4, survey.size)
        assertEquals(
            "四份合起来正好覆盖四档",
            Stance.entries.map { it.label }.toSet(),
            survey.flatMap { it.scopeCovered }.toSet(),
        )
        assertTrue("每份仍只覆盖一档，故每份都标限缩", survey.all { it.scopeNarrowed })
        assertEquals("每份掉三档", setOf(3), survey.map { it.scopeDropped.size }.toSet())
    }

    /** 改前／改后能分开：同一条结论，抹掉限缩三格后出口回到「一个字都不加」。 */
    @Test
    fun `C7_改前改后分开_未限缩的结论出口不出现限缩段`() {
        val narrowed = OpeningJudge.judge(params(), Stance.STAND_FRONT)
        val before = narrowed.copy(scopeCovered = emptyList(), scopeDropped = emptyList(), scopeLimitedReason = "")

        assertFalse("抹掉三格＝未限缩", before.scopeNarrowed)
        assertFalse(
            "没缩就一个字都不加：${OpeningGuard.line(before, emptyList(), emptyList())}",
            OpeningGuard.line(before, emptyList(), emptyList()).contains("限缩="),
        )
        assertTrue(
            "改后必须有限缩段：${OpeningGuard.line(narrowed, emptyList(), emptyList())}",
            OpeningGuard.line(narrowed, emptyList(), emptyList()).contains("限缩="),
        )
    }

    /** 缺参不判的结论同样要标范围——「条件不足」不等于「只判了这档」之外还漏了别的事。 */
    @Test
    fun `C7_条件不足的结论也带限缩`() {
        val absent = OpeningJudge.judge(OpeningParams(null, ApertureTier.LARGE, WallTier.THIN), Stance.PRONE)
        assertEquals(OpeningState.ABSENT, absent.state)
        assertTrue("缺参结论也要标覆盖域", absent.scopeNarrowed)
        assertEquals(listOf(Stance.PRONE.label), absent.scopeCovered)
    }

    /** 负例：缩了不给原因、没缩却写原因，两种都必须当场拒。 */
    @Test
    fun `C7_限缩与原因必须同进同出_否则构造即抛`() {
        val base = OpeningJudge.judge(params(), Stance.STAND_FRONT)

        // 只补「掉掉的域」不够——原因必须同时给；这里显式清空原因，模拟只写一半。
        val noReason = runCatching {
            base.copy(scopeDropped = listOf("侧身"), scopeLimitedReason = "")
        }.exceptionOrNull()
        assertTrue("缩了没原因必须当场拒：$noReason", noReason is IllegalArgumentException)

        val reasonOnly = runCatching {
            base.copy(scopeCovered = emptyList(), scopeDropped = emptyList(), scopeLimitedReason = "随便写个原因")
        }.exceptionOrNull()
        assertTrue("没缩却写原因必须当场拒：$reasonOnly", reasonOnly is IllegalArgumentException)
    }
}
