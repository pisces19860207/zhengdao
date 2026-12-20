// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百五十批 · 左右相拟真用户：夹具 F1–F10 + 判据 S1–S7/S10–S13 的单测。
package com.example.zhengdao.baopu.state.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class SimulatedUser950Test {

    private val now = SimulatedUserFixtures.NOW
    private val day = ProfileTtl.DAY_MS

    @Test
    fun `夹具F1到F10逐条对照期望表`() {
        assertEquals("夹具 10 条", 10, SimulatedUserFixtures.IDS.size)
        assertEquals("表与夹具同数", SimulatedUserFixtures.IDS.size, SimulatedUserFixtures.EXPECTED.size)
        for (id in SimulatedUserFixtures.IDS) {
            val (verdict, code) = SimulatedUserFixtures.EXPECTED.getValue(id)
            val r = SimulatedUserFixtures.run(id)
            assertEquals("$id 判词", verdict, r.verdict)
            if (code != null) {
                assertEquals("$id 判据码", listOf(code), r.codes)
            } else {
                assertTrue("$id 必须绿（实际 ${r.codes}）", r.codes.isEmpty())
            }
            println("FIXTURE|$id|${r.verdict}|${r.codes.joinToString(",")}")
        }
    }

    @Test
    fun `S1_三源证据各可指源_指不到必须absent`() {
        val explicit = SimulatedJudgment("太套路", SimulatedUserFixtures.explicit("太套路", SimulatedUserFixtures.NOV27))
        assertEquals("你 11-27 说过「太套路」", explicit.citeLine())
        val behavior = SimulatedJudgment(
            "删掉了直白段",
            BehaviorEvidence(BehaviorDiff("正文第3段", BehaviorAction.DELETED), SimulatedUserFixtures.NOV27),
        )
        assertTrue(behavior.citeLine().contains("正文第3段"))
        assertTrue(behavior.citeLine().contains("删"))
        val ruling = SimulatedJudgment(
            "用户选克制",
            RulingEvidence(RulingContrast("加一段直白铺陈", "不发，删掉", SimulatedUserFixtures.NOV27)),
        )
        assertTrue(ruling.citeLine().contains("加一段直白铺陈"))
        assertTrue(ruling.citeLine().contains("不发，删掉"))
        assertNull("带源绿色", SimulatedUserChecks.judgment(explicit))
        assertEquals("三源三类", 3, EvidenceKind.entries.size)
        assertEquals(listOf("显式表达", "行为证据", "历史裁定"), EvidenceKind.entries.map { it.label })

        val absent = SimulatedJudgment.abstain()
        assertTrue(absent.isAbsent)
        assertEquals("absent", absent.citeLine())
        assertNull("老实缺席绿色", SimulatedUserChecks.judgment(absent))
        assertEquals(
            SimulatedUserChecks.S1_EVIDENCE_ABSENT,
            SimulatedUserChecks.judgment(SimulatedJudgment("用户大概不喜欢"))?.code,
        )
    }

    @Test
    fun `S2_词表八类加unknown_缺理由不许自己编`() {
        assertEquals(listOf("太假", "太套路", "太黄", "太慢", "太啰嗦", "太浅", "不像他", "不对味"), RejectReasonVocab.LABELS)
        assertEquals("unknown", RejectReason.UNKNOWN.label)
        assertEquals(RejectReason.TOO_FORMULAIC, RejectReasonVocab.fromUserRaw("太套路"))
        assertEquals(RejectReason.UNKNOWN, RejectReasonVocab.fromUserRaw(null))
        assertEquals(RejectReason.UNKNOWN, RejectReasonVocab.fromUserRaw("  "))
        assertEquals(RejectReason.UNKNOWN, RejectReasonVocab.fromUserRaw("太油腻"))

        val ok = ReasonFirst.recordRejection(now, "这一段", "太套路", "删掉重写")
        assertEquals(RejectReason.TOO_FORMULAIC, ok.reason)
        assertNull("原话与标注一致绿色", SimulatedUserChecks.rejection(ok))

        val missing = ReasonFirst.recordRejection(now, "这一段", null, "删掉重写")
        assertEquals("缺理由只能 unknown", RejectReason.UNKNOWN, missing.reason)
        assertNull("unknown 合法", SimulatedUserChecks.rejection(missing))

        val invented = RejectionRecord(now, "这一段", rawReason = null, reason = RejectReason.TOO_LEWD, conclusion = "删掉")
        assertEquals(SimulatedUserChecks.S2_REASON_INVENTED, SimulatedUserChecks.rejection(invented)?.code)
        val mismatch = RejectionRecord(now, "这一段", rawReason = "太假", reason = RejectReason.TOO_LEWD, conclusion = "删掉")
        assertEquals(SimulatedUserChecks.S2_REASON_INVENTED, SimulatedUserChecks.rejection(mismatch)?.code)

        val noReason = ReasonFirst.align(conclusionAligned = true, lastReason = null)
        assertTrue(noReason.insufficient)
        assertEquals("拟真依据不足", noReason.line())
        assertEquals("理由对齐：太假", ReasonFirst.align(true, RejectReason.TOO_FAKE).line())
        assertEquals("结论未对齐", ReasonFirst.align(false, RejectReason.TOO_FAKE).line())
    }

    @Test
    fun `S3_三层TTL分开_价值观90口味30状态当天`() {
        val specs = ProfileTtl.specs()
        assertEquals("90天", specs.getValue(ProfileLayer.VALUES).token)
        assertEquals("30天", specs.getValue(ProfileLayer.TASTE).token)
        assertTrue(specs.getValue(ProfileLayer.STATE).sameDay)
        assertEquals("当天", specs.getValue(ProfileLayer.STATE).token)
        assertNull("生产三套 TTL 必须绿", SimulatedUserChecks.ttlSpecs(specs))

        assertTrue("价值观第90天仍有效", ProfileTtl.isFresh(ProfileLayer.VALUES, now - 90 * day, now))
        assertFalse("价值观第91天过期", ProfileTtl.isFresh(ProfileLayer.VALUES, now - 90 * day - 1, now))
        assertTrue("口味第30天仍有效", ProfileTtl.isFresh(ProfileLayer.TASTE, now - 30 * day, now))
        assertFalse("口味第31天过期", ProfileTtl.isFresh(ProfileLayer.TASTE, now - 30 * day - 1, now))

        val early = now - 42_900_000L      // 2026-12-20 00:05 UTC+8
        val late = now + 42_900_000L       // 2026-12-20 23:55 UTC+8
        assertTrue("状态层同一天有效", ProfileTtl.isFresh(ProfileLayer.STATE, early, late))
        assertFalse("状态层跨日过期", ProfileTtl.isFresh(ProfileLayer.STATE, late, late + day))

        val shared = ProfileLayer.entries.associateWith { LayerTtl(it, 30L, false) }
        assertEquals(SimulatedUserChecks.S3_TTL_SHARED, SimulatedUserChecks.ttlSpecs(shared)?.code)
    }

    @Test
    fun `S4_左相至少2选项右相只提示带理由_不替用户拍板`() {
        val taste = LayeredClaim(ProfileLayer.TASTE, "写实", SimulatedUserFixtures.explicit("要写实"), now - day)
        val profile = SimulatedUserProfile(listOf(taste))
        val left = LeftPhaseSimulator.options(listOf("重口一点", "写实克制", "干脆收尾"), profile, now)
        assertEquals("口味命中排前", "写实克制", left.options.first())
        assertEquals("仍给三条不删选项", 3, left.options.size)
        assertNull("左相绿色", SimulatedUserChecks.leftOptions(left))

        val onlyOne = LeftOptions(listOf("就这个"), "只给一条（违规）")
        assertEquals(SimulatedUserChecks.S4_LEFT_SINGLE, SimulatedUserChecks.leftOptions(onlyOne)?.code)

        val pred = PredictionLedger.record("p1", RejectReason.TOO_FAKE, Confidence.HIGH, now)
        val hint = RightPhaseSimulator.hint(pred, SimulatedUserFixtures.explicit("太假"))
        assertEquals("右相带理由类别", RejectReason.TOO_FAKE, hint.reason)
        assertTrue(hint.text.contains("太假"))
        assertNull("右相提示绿色", SimulatedUserChecks.rightHint(hint))

        val insufficient = RightPhaseSimulator.hint(null, SimulatedUserFixtures.explicit("太假"))
        assertNull("对不出理由不给理由类别", insufficient.reason)
        assertTrue(insufficient.text.contains("拟真依据不足"))
        assertNull("依据不足也算老实", SimulatedUserChecks.rightHint(insufficient))

        val deciding = SimulatedRightHint("用户会否决这一段，直接否掉", RejectReason.TOO_FAKE, SimulatedUserFixtures.explicit())
        assertEquals(SimulatedUserChecks.S4_USER_DECIDES, SimulatedUserChecks.rightHint(deciding)?.code)
        val fieldNames = SimulatedRightHint::class.java.declaredFields.map { it.name.lowercase() }
        assertTrue("右相无裁决字段", fieldNames.none { n -> listOf("verdict", "veto", "fail").any { n.contains(it) } })
    }

    @Test
    fun `S5_先记预测再回看_未回看必须红`() {
        val p = PredictionLedger.record("p1", RejectReason.TOO_SLOW, Confidence.MEDIUM, now)
        assertEquals(LookbackOutcome.PENDING, p.outcome)
        assertNull(p.reviewedAtMs)
        assertEquals(SimulatedUserChecks.S5_NO_LOOKBACK, SimulatedUserChecks.lookback(listOf(p))?.code)

        val stillPending = PredictionLedger.review(p, null, now + 1000L)
        assertEquals("没反馈不改账", LookbackOutcome.PENDING, stillPending.outcome)

        val accepted = PredictionLedger.review(p, SimUserFeedback.ACCEPTED, now + 1000L)
        assertEquals("用户其实接受 ⇒ 误否", LookbackOutcome.FALSE_REJECT, accepted.outcome)
        assertEquals(now + 1000L, accepted.reviewedAtMs)
        val rejected = PredictionLedger.review(p, SimUserFeedback.REJECTED, now + 1000L)
        assertEquals("用户否了 ⇒ 命中", LookbackOutcome.HIT, rejected.outcome)
        assertNull("已回看绿色", SimulatedUserChecks.lookback(listOf(rejected, accepted)))

        val miss = PredictionLedger.recordMiss(now, "这一句", RejectReason.TOO_SHALLOW, "删掉")
        assertEquals(LookbackOutcome.MISSED_REJECT.label, "漏否")
        assertEquals("这一句", miss.target)
    }

    @Test
    fun `S6_三率可算_命中低于70先修词表不许加大置信`() {
        val rates = PredictionLedger.rates(SimulatedUserFixtures.balancedLedger())
        assertEquals(11, rates.total)
        assertEquals("命中率 82%", 82, rates.hitPct)
        assertEquals("误否率 9%", 9, rates.falseRejectPct)
        assertEquals("漏否率 9%", 9, rates.missPct)
        assertEquals(CalibrationDirection.BALANCED, rates.direction)

        val low = PredictionLedger.rates(SimulatedUserFixtures.lowHitLedger())
        assertEquals("命中率 62%", 62, low.hitPct)
        val report = PredictionLedger.calibrate(SimulatedUserFixtures.lowHitLedger(), emptyList())
        assertEquals(
            listOf(SimulatedUserChecks.S6_HIT_LOW_NO_FIX),
            report.findings().map { it.code },
        )

        val fix = CalibrationAction(now, CalibrationActionKind.VOCAB_FIX, "补词表：太油腻/太说教")
        assertTrue("有修词表动作即合规", PredictionLedger.calibrate(SimulatedUserFixtures.lowHitLedger(), listOf(fix)).findings().isEmpty())

        val raise = CalibrationAction(now, CalibrationActionKind.RAISE_CONFIDENCE, "把中等都标高")
        val raised = PredictionLedger.calibrate(SimulatedUserFixtures.lowHitLedger(), listOf(fix, raise))
        assertTrue(raised.findings().any { it.code == SimulatedUserChecks.S6_RAISE_CONFIDENCE })
        val highHitRaise = PredictionLedger.calibrate(SimulatedUserFixtures.balancedLedger(), listOf(raise))
        assertTrue("命中 ≥70 才不拦加大置信", highHitRaise.findings().isEmpty())
    }

    @Test
    fun `S6_误否高判太严漏否高判太松_两方向各自阈值`() {
        val strict = CalibrationLedger(
            predictions = (1..7).map { SimulatedUserFixtures.pred("h$it", LookbackOutcome.HIT) } +
                (1..3).map { SimulatedUserFixtures.pred("f$it", LookbackOutcome.FALSE_REJECT) },
            misses = emptyList(),
        )
        assertEquals(CalibrationDirection.TOO_STRICT, PredictionLedger.rates(strict).direction)

        val loose = CalibrationLedger(
            predictions = (1..7).map { SimulatedUserFixtures.pred("h$it", LookbackOutcome.HIT) },
            misses = (1..3).map { MissedReject(now, "m$it", RejectReason.TOO_SLOW, "没提") },
        )
        assertEquals(CalibrationDirection.TOO_LOOSE, PredictionLedger.rates(loose).direction)

        val both = CalibrationLedger(
            predictions = (1..4).map { SimulatedUserFixtures.pred("h$it", LookbackOutcome.HIT) } +
                (1..3).map { SimulatedUserFixtures.pred("f$it", LookbackOutcome.FALSE_REJECT) },
            misses = (1..3).map { MissedReject(now, "m$it", RejectReason.TOO_FAKE, "没提") },
        )
        assertEquals(CalibrationDirection.BOTH_OFF, PredictionLedger.rates(both).direction)
    }

    @Test
    fun `S7_冷启动无画像只给中立选项不猜口味`() {
        val empty = SimulatedUserProfile(emptyList())
        assertTrue(empty.isEmpty)
        assertTrue(empty.coldStart)

        val two = LeftPhaseSimulator.options(listOf("写实风格", "写实长文"), null, now)
        assertTrue("冷启动标中立", two.neutral)
        assertEquals(2, two.options.size)
        assertNull("冷启动绿色", SimulatedUserChecks.coldStart(null, two))
        assertNull(SimulatedUserChecks.leftOptions(two))

        val padded = LeftPhaseSimulator.options(listOf("把这段改短"), empty, now)
        assertTrue("不足两条补中立退路", padded.options.size >= 2)
        assertEquals("把这段改短", padded.options.first())
        assertNull(SimulatedUserChecks.coldStart(empty, padded))

        val guessed = LeftOptions(listOf("他喜欢重口"), "按画像：他喜欢重口", neutral = false)
        assertEquals(SimulatedUserChecks.S7_COLDSTART_GUESS, SimulatedUserChecks.coldStart(null, guessed)?.code)
    }

    @Test
    fun `S10每周3条高置信求证_记录正负`() {
        val preds = listOf(
            SimPrediction("a", RejectReason.TOO_FAKE, Confidence.HIGH, now - 5000L),
            SimPrediction("b", RejectReason.TOO_FAKE, Confidence.MEDIUM, now - 4000L),
            SimPrediction("c", RejectReason.TOO_SLOW, Confidence.HIGH, now - 3000L),
            SimPrediction("d", RejectReason.TOO_LEWD, Confidence.HIGH, now - 2000L),
            SimPrediction("e", RejectReason.TOO_SHALLOW, Confidence.HIGH, now - 1000L),
        )
        val probes = SimulatedUserLoop.weeklyHighConfidence(preds)
        assertEquals("每周最多 3 条", 3, probes.size)
        assertEquals("只抽高置信且按时间", listOf("a", "c", "d"), probes.map { it.predictionId })
        assertTrue(probes.first().question.contains("+") && probes.first().question.contains("−"))

        val plus = SimulatedUserLoop.recordProbeAnswer("a", ProbeAnswer.PLUS, now)
        val minus = SimulatedUserLoop.recordProbeAnswer("c", ProbeAnswer.MINUS, now)
        assertEquals("+", plus.answer.label)
        assertEquals("-", minus.answer.label)
    }

    @Test
    fun `S11每月3条历史分歧重放`() {
        val cases = listOf(
            DissentCase("建议A", "用户选B", now - 1 * day),
            DissentCase("建议C", "用户选D", now - 2 * day),
            DissentCase("建议E", "用户选F", now - 3 * day),
            DissentCase("建议G", "用户选H", now - 4 * day),
            DissentCase("旧建议", "旧选择", now - 40 * day),
        )
        val replay = SimulatedUserLoop.monthlyDissentReplay(cases, now)
        assertEquals("每月 3 条", 3, replay.cases.size)
        assertEquals("按最近优先", listOf("建议A", "建议C", "建议E"), replay.cases.map { it.suggestion })
        assertTrue("超 30 天不抽", replay.cases.none { it.suggestion == "旧建议" })
    }

    @Test
    fun `S12连续两周零纠正提示反馈饥饿_有纠正不提示`() {
        val hungry = SimulatedUserLoop.feedbackHungryPrompt(listOf(1, 0, 0))
        assertNotNull("连续两周零纠正必须提示", hungry)
        assertTrue(hungry!!.contains("反馈饥饿"))
        assertTrue(hungry.contains("不当作准"))
        assertNull("有纠正不提示", SimulatedUserLoop.feedbackHungryPrompt(listOf(0, 2, 0)))
        assertNull("不足两周不判", SimulatedUserLoop.feedbackHungryPrompt(listOf(0)))
    }

    @Test
    fun `S13学习只更新画像层与词表_写作品判据必须拒`() {
        val profile = SimulatedUserLoop.applyLearning(LearningTarget.PROFILE, "加一条口味：写实", now)
        assertTrue(profile.applied)
        assertNull(profile.finding)
        assertNull(SimulatedUserChecks.learning(profile))

        val vocab = SimulatedUserLoop.applyLearning(LearningTarget.VOCAB, "补一条：太油腻", now)
        assertTrue(vocab.applied)
        assertNull(vocab.finding)

        val work = SimulatedUserLoop.applyLearning(LearningTarget.WORK_CRITERIA, "自动把字数上限调高", now)
        assertFalse("作品层判据不许写", work.applied)
        assertEquals(SimulatedUserChecks.S13_WORK_CRITERIA_WRITE, work.finding?.code)
        assertNull("拒绝了就算守住了", SimulatedUserChecks.learning(work))

        val forced = LearningResult(LearningTarget.WORK_CRITERIA, applied = true, finding = null)
        assertEquals(SimulatedUserChecks.S13_WORK_CRITERIA_WRITE, SimulatedUserChecks.learning(forced)?.code)
    }

    @Test
    fun `只读口径行含三源词表TTL双相冷启动回看`() {
        val line = SimulatedUserReading.line()
        listOf("三源=显式表达/行为证据/历史裁定", "否决理由=", "太假", "unknown", "TTL=90天/30天/当天", "冷启动=中立只按规则", "回看=命中/误否/漏否")
            .forEach { assertTrue("口径行缺「$it」：$line", line.contains(it)) }
    }
}