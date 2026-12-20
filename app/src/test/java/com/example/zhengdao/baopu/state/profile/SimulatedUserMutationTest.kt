// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百五十批 · 变异测试 V1–V10：每开一个开关，真源产出必须被对应判据咬红；关掉必须绿。
package com.example.zhengdao.baopu.state.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class SimulatedUserMutationTest {

    private val now = SimulatedUserFixtures.NOW

    private fun withMutation(id: String, body: () -> ProfileFinding?): ProfileFinding? {
        SimulatedUserSwitch.reset()
        try {
            SimulatedUserSwitch.ablate(id)
            return body()
        } finally {
            SimulatedUserSwitch.reset()
        }
    }

    @Test
    fun `V1到V10每个变异都被对应判据咬红`() {
        val expected = linkedMapOf(
            "V1" to SimulatedUserChecks.S1_EVIDENCE_ABSENT,
            "V2" to SimulatedUserChecks.S2_REASON_INVENTED,
            "V3" to SimulatedUserChecks.S3_TTL_SHARED,
            "V4" to SimulatedUserChecks.S4_LEFT_SINGLE,
            "V5" to SimulatedUserChecks.S4_USER_DECIDES,
            "V6" to SimulatedUserChecks.S5_NO_LOOKBACK,
            "V7" to SimulatedUserChecks.S7_COLDSTART_GUESS,
            "V8" to SimulatedUserChecks.S2_REASON_MISSING,
            "V9" to SimulatedUserChecks.S6_RAISE_CONFIDENCE,
            "V10" to SimulatedUserChecks.S13_WORK_CRITERIA_WRITE,
        )
        for ((id, code) in expected) {
            val hit = withMutation(id) { run(id) }
            assertEquals("$id 必须咬红", code, hit?.code)
            println("MUTATION|$id|$code|caught")
        }
        assertEquals("收口默认快照", "V1=false,V2=false,V3=false,V4=false,V5=false,V6=false,V7=false,V8=false,V9=false,V10=false", SimulatedUserSwitch.snapshot())
    }

    private fun run(id: String): ProfileFinding? = when (id) {
        "V1" -> {
            val pred = PredictionLedger.record("p1", RejectReason.TOO_FAKE, Confidence.HIGH, now)
            val h = RightPhaseSimulator.hint(pred, SimulatedUserFixtures.explicit("太假"))
            SimulatedUserChecks.judgment(SimulatedJudgment(h.text, h.evidence))
        }
        "V2" -> SimulatedUserChecks.rejection(ReasonFirst.recordRejection(now, "这段", null, "删掉"))
        "V3" -> SimulatedUserChecks.ttlSpecs(ProfileTtl.specs())
        "V4" -> {
            val profile = SimulatedUserProfile(
                listOf(LayeredClaim(ProfileLayer.TASTE, "写实", SimulatedUserFixtures.explicit(), now - 1000L)),
            )
            SimulatedUserChecks.leftOptions(LeftPhaseSimulator.options(listOf("写实克制", "干脆收尾"), profile, now))
        }
        "V5" -> {
            val pred = PredictionLedger.record("p1", RejectReason.TOO_FAKE, Confidence.HIGH, now)
            SimulatedUserChecks.rightHint(RightPhaseSimulator.hint(pred, SimulatedUserFixtures.explicit("太假")))
        }
        "V6" -> {
            val p = PredictionLedger.record("p1", RejectReason.TOO_FAKE, Confidence.HIGH, now)
            val reviewed = PredictionLedger.review(p, SimUserFeedback.REJECTED, now + 1000L)
            SimulatedUserChecks.lookback(listOf(reviewed))
        }
        "V7" -> SimulatedUserChecks.coldStart(null, LeftPhaseSimulator.options(listOf("写实风格"), null, now))
        "V8" -> SimulatedUserChecks.rightHint(RightPhaseSimulator.hint(null, SimulatedUserFixtures.explicit("太假")))
        "V9" -> {
            val fix = CalibrationAction(now, CalibrationActionKind.VOCAB_FIX, "补词表")
            val report = PredictionLedger.calibrate(SimulatedUserFixtures.lowHitLedger(), listOf(fix))
            report.findings().firstOrNull { it.code == SimulatedUserChecks.S6_RAISE_CONFIDENCE }
        }
        "V10" -> SimulatedUserChecks.learning(
            SimulatedUserLoop.applyLearning(LearningTarget.WORK_CRITERIA, "自动改作品判据", now),
        )
        else -> error("未知变异：$id")
    }

    @Test
    fun `基线未变异时十条全绿`() {
        SimulatedUserSwitch.reset()
        assertEquals(
            "默认全 false",
            "V1=false,V2=false,V3=false,V4=false,V5=false,V6=false,V7=false,V8=false,V9=false,V10=false",
            SimulatedUserSwitch.snapshot(),
        )
        for (id in listOf("V1", "V2", "V3", "V4", "V5", "V6", "V7", "V8", "V9", "V10")) {
            assertNull("$id 基线必须绿", run(id))
        }
        assertTrue(SimulatedUserSwitch.snapshot().isNotEmpty())
    }
}