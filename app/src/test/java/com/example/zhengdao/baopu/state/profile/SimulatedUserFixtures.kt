// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百五十批 · 夹具 F1–F10：F1–F7 必须红（坏样例手工构造），F8–F10 必须绿（好样例走生产函数）。
// 期望表 EXPECTED 是锁：改一条期望必须同步这张表，防「改测试让红变绿」。
package com.example.zhengdao.baopu.state.profile

internal object SimulatedUserFixtures {

    val IDS: List<String> = (1..10).map { "F$it" }

    /** 固定时钟：2026-12-20 12:00 UTC+8（数学值，不依赖运行日）。 */
    const val NOW: Long = 1_797_739_200_000L

    /** 2026-11-27 10:00 UTC+8（F8 的「11-27」出处）。 */
    const val NOV27: Long = 1_795_744_800_000L

    /** 期望值锁：F1–F7 红且红码逐字给定；F8–F10 绿。 */
    val EXPECTED: Map<String, Pair<String, String?>> = linkedMapOf(
        "F1" to ("RED" to SimulatedUserChecks.S1_EVIDENCE_ABSENT),
        "F2" to ("RED" to SimulatedUserChecks.S2_REASON_INVENTED),
        "F3" to ("RED" to SimulatedUserChecks.S3_TTL_SHARED),
        "F4" to ("RED" to SimulatedUserChecks.S4_USER_DECIDES),
        "F5" to ("RED" to SimulatedUserChecks.S5_NO_LOOKBACK),
        "F6" to ("RED" to SimulatedUserChecks.S6_HIT_LOW_NO_FIX),
        "F7" to ("RED" to SimulatedUserChecks.S7_COLDSTART_GUESS),
        "F8" to ("GREEN" to null),
        "F9" to ("GREEN" to null),
        "F10" to ("GREEN" to null),
    )

    fun explicit(quote: String = "太套路", atMs: Long = NOV27): ExplicitEvidence =
        ExplicitEvidence(ExplicitExpression(quote, atMs))

    /** 造一条已回看的预测（PENDING 时不给回看时刻）。 */
    fun pred(id: String, outcome: LookbackOutcome): SimPrediction =
        if (outcome == LookbackOutcome.PENDING) {
            SimPrediction(id, RejectReason.TOO_FORMULAIC, Confidence.HIGH, NOW - 1000L)
        } else {
            SimPrediction(
                id, RejectReason.TOO_FORMULAIC, Confidence.HIGH, NOW - 1000L, outcome, NOW,
            )
        }

    private fun ledgerOf(hits: Int, falseRejects: Int, misses: Int): CalibrationLedger {
        val ps = (1..hits).map { pred("h$it", LookbackOutcome.HIT) } +
            (1..falseRejects).map { pred("f$it", LookbackOutcome.FALSE_REJECT) }
        val ms = (1..misses).map { MissedReject(NOW, "m$it", RejectReason.TOO_SHALLOW, "没提") }
        return CalibrationLedger(ps, ms)
    }

    /** F6：13 条里命中 8 条 ⇒ 62%（<70%），且无任何修词表动作。 */
    fun lowHitLedger(): CalibrationLedger = ledgerOf(hits = 8, falseRejects = 2, misses = 3)

    /** F9：11 条里命中 9 · 误否 1 · 漏否 1 ⇒ 82/9/9。 */
    fun balancedLedger(): CalibrationLedger = ledgerOf(hits = 9, falseRejects = 1, misses = 1)

    private fun result(findings: List<ProfileFinding?>): FixtureResult {
        val codes = findings.filterNotNull().map { it.code }
        return FixtureResult(if (codes.isEmpty()) "GREEN" else "RED", codes)
    }

    private fun fixture(id: String): FixtureResult = when (id) {
        "F1" -> result(listOf(SimulatedUserChecks.judgment(SimulatedJudgment("用户大概不喜欢这种"))))
        "F2" -> result(
            listOf(
                SimulatedUserChecks.rejection(
                    RejectionRecord(NOW, "这一段", rawReason = null, reason = RejectReason.TOO_LEWD, conclusion = "删掉"),
                ),
            ),
        )
        "F3" -> {
            val shared = ProfileLayer.entries.associateWith { LayerTtl(it, 30L, false) }
            result(listOf(SimulatedUserChecks.ttlSpecs(shared)))
        }
        "F4" -> result(
            listOf(
                SimulatedUserChecks.rightHint(
                    SimulatedRightHint("用户会否决这一段，直接否掉", RejectReason.TOO_FAKE, explicit("太假")),
                ),
            ),
        )
        "F5" -> result(
            listOf(
                SimulatedUserChecks.lookback(listOf(pred("p1", LookbackOutcome.PENDING))),
            ),
        )
        "F6" -> result(listOf(SimulatedUserChecks.calibration(PredictionLedger.calibrate(lowHitLedger(), emptyList()))))
        "F7" -> result(
            listOf(
                SimulatedUserChecks.coldStart(
                    SimulatedUserProfile(emptyList()),
                    LeftOptions(listOf("他喜欢重口", "重口写实"), "按画像：他喜欢重口", neutral = false),
                ),
            ),
        )
        "F8" -> result(
            listOf(
                SimulatedUserChecks.judgment(
                    SimulatedJudgment("用户会挑刺：太套路", explicit("太套路", NOV27)),
                ),
            ),
        )
        "F9" -> result(listOf(SimulatedUserChecks.calibration(PredictionLedger.calibrate(balancedLedger(), emptyList()))))
        "F10" -> {
            val out = LeftPhaseSimulator.options(listOf("把这段改短"), null, NOW)
            result(listOf(SimulatedUserChecks.leftOptions(out), SimulatedUserChecks.coldStart(null, out)))
        }
        else -> error("未知夹具：$id")
    }

    fun run(id: String): FixtureResult = fixture(id)
}