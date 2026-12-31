// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百零五批 · 776 段C 候选参数桥测试（只走双审/三行/放水提醒，不自动生效）。
package com.example.zhengdao.baopu.loop.evo

import com.example.zhengdao.baopu.brain.PlasticTraining
import com.example.zhengdao.baopu.brain.PlasticWeights
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class EvoPlasticityCandidateTest {

    private fun training(improved: Boolean): PlasticTraining = PlasticTraining(
        seed = 77L,
        initial = PlasticWeights.BASELINE,
        final = PlasticWeights(relevanceW = 1),
        baselineAgreement = 0.5,
        finalAgreement = if (improved) 1.0 else 0.5,
        baselineQuality = 0.5,
        finalQuality = if (improved) 1.0 else 0.5,
        steps = 1,
        history = emptyList(),
        improved = improved,
    )

    private fun counterexamples(): List<EvoCounterexample> = listOf(
        EvoCounterexample("ce-1", "规则序 c3 在影子序 c0 之后", "代理档一致 +1"),
    )

    @Test
    fun `只产候选不自动生效且三行卡合规`() {
        val root = File(System.getProperty("java.io.tmpdir"), "zd1405-evo-${System.nanoTime()}")
        val candidate = EvoPlasticityCandidate.of(PlasticWeights.BASELINE, training(true), counterexamples())
        assertNotNull("有提升有反例才产候选", candidate)
        assertEquals(3, candidate!!.cardLines.size)
        assertTrue("三行卡必须合规", EvoPlasticityCandidate.cardViolations(candidate).isEmpty())
        assertEquals(
            // 第一千四百零六批：闭集已扩，合格候选走官方链，不再停在「待扩闭集」。
            PlasticCandidateGate.OFFICIAL_ELIGIBLE,
            EvoPlasticityCandidate.gate(candidate),
        )
        val reminders = listOf(true, true, true, true, true)
        val draft = EvoPlasticityCandidate.reviewDraft(
            candidate = candidate,
            left = ChancellorVote.APPROVE,
            right = ChancellorVote.APPROVE,
            checkedCounterexampleIds = listOf("ce-1"),
            approvalFlags = reminders,
        )
        assertEquals(ReviewOutcome.PASS_TO_HUMAN, draft.review)
        assertNotNull("连续全批必须有放水提醒", draft.reminder)
        assertTrue("草案故意不满足 EvoGuard，无法误当生效提案", draft.guardViolations.isNotEmpty())
        assertFalse("不得产生效参数行", File(root, "生效参数.jsonl").exists())
    }

    @Test
    fun `双审任一否决与反例未查都停`() {
        val candidate = EvoPlasticityCandidate.of(PlasticWeights.BASELINE, training(true), counterexamples())!!
        val vetoLeft = EvoPlasticityCandidate.reviewDraft(
            candidate, ChancellorVote.VETO, ChancellorVote.APPROVE, listOf("ce-1"), emptyList(),
        )
        val vetoRight = EvoPlasticityCandidate.reviewDraft(
            candidate, ChancellorVote.APPROVE, ChancellorVote.VETO, listOf("ce-1"), emptyList(),
        )
        val unchecked = EvoPlasticityCandidate.reviewDraft(
            candidate, ChancellorVote.APPROVE, ChancellorVote.APPROVE, emptyList(), emptyList(),
        )
        assertEquals(ReviewOutcome.STOPPED_VETO, vetoLeft.review)
        assertEquals(ReviewOutcome.STOPPED_VETO, vetoRight.review)
        assertEquals(ReviewOutcome.INVALID_COUNTEREXAMPLE, unchecked.review)
        assertNull("一次人驳即清零放水提醒", LeniencyReminder.of(listOf(true, true, false, true)))
    }

    @Test
    fun `学完没用或没有真反例就不产候选`() {
        assertNull(
            "无提升不产候选",
            EvoPlasticityCandidate.of(PlasticWeights.BASELINE, training(false), counterexamples()),
        )
        assertNull(
            "无真反例不产候选",
            EvoPlasticityCandidate.of(PlasticWeights.BASELINE, training(true), emptyList()),
        )
    }
}
