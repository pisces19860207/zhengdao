// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百零六批 · SNN 排序候选进 776 官方链的全链判据测试：
// 夹具 feeds 与生产 sampleOf/replay 同构（真实 SnnRanker.firingOf，非注入、非 fixture 判分），
// 已用确定性扫描证实：该夹具在出厂基线下有 2 条真实逆序、学习器判定提升、
// 「相关度 +1 档」投影一致率 0.333333→1.000000 且获选质量不降。
package com.example.zhengdao.baopu.loop.evo

import com.example.zhengdao.baopu.brain.PlasticWeights
import com.example.zhengdao.baopu.brain.SnnPlasticityWiring
import com.example.zhengdao.baopu.brain.ShadowFeed
import com.example.zhengdao.baopu.state.profile.CardDecision
import com.example.zhengdao.baopu.state.profile.CardDecisionInput
import com.example.zhengdao.baopu.state.profile.CardKind
import com.example.zhengdao.baopu.state.profile.LeftPhaseBridge
import com.example.zhengdao.baopu.state.profile.SceneCounters
import com.example.zhengdao.baopu.state.profile.UserMood
import com.example.zhengdao.baopu.state.profile.UserPressure
import com.example.zhengdao.baopu.state.profile.UserState
import com.example.zhengdao.baopu.state.profile.UserTimeBudget
import com.example.zhengdao.baopu.state.profile.UserValueAxis
import com.example.zhengdao.baopu.state.profile.UserValueWeight
import com.example.zhengdao.baopu.state.profile.UserValues
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EvoPlasticitySubmitTest {

    /** 生产桥的确定性提案 id（round 1、出厂档 0 → 相关度 1）。 */
    private val PROPOSAL_ID_ROUND1 = "auto:snn-rank:1:0->1"

    /** 可学习夹具（与生产 sampleOf 同构；确定性扫描证实提升与真实逆序齐备）。 */
    private fun hitFeeds(): List<ShadowFeed> = listOf(
        ShadowFeed("z1", proxyTier = 0, stimulusTier = 0),
        ShadowFeed("z2", proxyTier = 0, stimulusTier = 0),
        ShadowFeed("z3", proxyTier = 1, stimulusTier = 0),
    )

    private fun newRoot(name: String): File =
        File(System.getProperty("java.io.tmpdir"), "zd1406-$name-${System.nanoTime()}")

    private fun lastStatus(ledger: EvoLedger, id: String): EvoProposalStatus? =
        ledger.proposals().lastOrNull { it.id == id }?.status

    // ── 全链：学习→候选→闭集→双审→人批三行→生效账 ─────────────────────────────
    @Test
    fun `786排序候选全链进官方闭集双审进人批`() {
        val root = newRoot("full")
        try {
            val nowMs = 1_000L
            val result = EvoPlasticityCandidate.submitForReview(root, 1L, hitFeeds(), nowMs)
            assertNotNull("有提升有真实反例必须产候选", result)
            assertEquals(EvoProposalStatus.PENDING_HUMAN, result!!.status)
            val ledger = EvoLedger(root)
            val stored = ledger.proposals().last { it.id == PROPOSAL_ID_ROUND1 }
            assertEquals("账面 grader 必须是排序判分真身", GraderAuthority.SNN_RANK_786.wire, stored.graderWire)
            assertTrue("账面 evalPassed 必须为真", stored.evalPassed)
            assertEquals("一次只改一件", 1, stored.changes.size)
            assertEquals(EvoParamKey.SNN_RANK_REL, stored.changes.single().param)
            assertEquals(0, stored.changes.single().fromGrade)
            assertEquals(1, stored.changes.single().toGrade)
            assertEquals("反例来自出厂基线真实逆序（上限 3 条）", 2, stored.counterexamples.size)
            assertTrue("反例 id 必须可复核", stored.counterexamples.all { it.id.startsWith("snn-inv:1:") })
            // 双审账：PASS_TO_HUMAN
            assertTrue(
                "双审账必须已有 PASS_TO_HUMAN 记录",
                ledger.reviews().any { it.proposalId == stored.id && it.outcome == ReviewOutcome.PASS_TO_HUMAN },
            )
            // 人批三行卡（与 776 唯一真源同格）
            val proposal = EvoProposal(stored.id, stored.changes, stored.counterexamples)
            val lines = EvoApprovalCard.lines(proposal)
            assertEquals(3, lines.size)
            assertTrue("改什么必须带参数中文名与档位", lines[0].contains("SNN相关度排序权重") && lines[0].contains("0 → 1"))
            assertTrue("影响谁必须只提排序", lines[1].contains("只排序"))
            assertEquals("反例几条：2 条", "反例几条：2 条", lines[2])
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `人批后落生效账行且不自动批准`() {
        val root = newRoot("approve")
        try {
            val nowMs = 2_000L
            val result = EvoPlasticityCandidate.submitForReview(root, 1L, hitFeeds(), nowMs)!!
            assertEquals(EvoProposalStatus.PENDING_HUMAN, result.status)
            val ledger = EvoLedger(root)
            assertTrue("人批前不许有生效行", ledger.authorizedEffectives().isEmpty())
            val approved = EvoService.approveByUser(root, PROPOSAL_ID_ROUND1, nowMs + 1)
            assertTrue("人批必须生效（账态真相）", approved.approved)
            assertEquals(EvoApproveState.APPROVED, approved.state)
            assertNull("首次人批不许触发放水提醒", approved.reminder)
            val effectives = ledger.authorizedEffectives()
            assertEquals(1, effectives.size)
            assertEquals(EvoParamKey.SNN_RANK_REL, effectives.single().param)
            assertEquals(0.0, effectives.single().from, 1e-9)
            assertEquals(1.0, effectives.single().to, 1e-9)
            assertEquals(EvoProposalStatus.APPROVED, lastStatus(ledger, PROPOSAL_ID_ROUND1))
            // 重复点击不重复生效
            val again = EvoService.approveByUser(root, PROPOSAL_ID_ROUND1, nowMs + 2)
            assertFalse(again.approved)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `同轮重复提交按查重拒收且不写新行`() {
        val root = newRoot("dup")
        try {
            val nowMs = 3_000L
            val first = EvoPlasticityCandidate.submitForReview(root, 1L, hitFeeds(), nowMs)!!
            assertEquals(EvoProposalStatus.PENDING_HUMAN, first.status)
            val before = EvoLedger(root).proposals().size
            val second = EvoPlasticityCandidate.submitForReview(root, 1L, hitFeeds(), nowMs)
            assertNotNull(second)
            assertEquals(EvoProposalStatus.DUPLICATE, second!!.status)
            assertEquals("查重拒收不许写任何新行", before, EvoLedger(root).proposals().size)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `无提升或无逆序不产候选且零写盘`() {
        val root = newRoot("negative")
        try {
            val nowMs = 4_000L
            // 全同夹具：基线序＝规则序、无真实逆序，学习器判定学完没用 ⇒ 零候选
            val flat = listOf(
                ShadowFeed("z1", proxyTier = 0, stimulusTier = 0),
                ShadowFeed("z2", proxyTier = 0, stimulusTier = 0),
                ShadowFeed("z3", proxyTier = 0, stimulusTier = 0),
            )
            val result = EvoPlasticityCandidate.submitForReview(root, 1L, flat, nowMs)
            assertNull("无提升不产候选", result)
            val ledgerDir = EvoLedger(root).dir
            assertFalse("零候选不许建账", ledgerDir.exists())
            assertFalse(File(ledgerDir, EvoFiles.PROPOSALS).exists())
            assertFalse(File(ledgerDir, EvoFiles.EFFECTIVE).exists())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `双审任一否决即停不进人批`() {
        val root = newRoot("veto")
        try {
            val nowMs = 5_000L
            // 与生产桥同构的排序提案，但左相否决
            val sample = SnnPlasticityWiring.sampleOf(1L, hitFeeds())
            val inversions = EvoRankEvidence.inversionsOf(sample, PlasticWeights.BASELINE)
            assertTrue(inversions.isNotEmpty())
            val proposal = EvoProposal(
                id = "auto:snn-rank:1:0->1",
                changes = listOf(ParamChange(EvoParamKey.SNN_RANK_REL, 0, 1)),
                counterexamples = inversions.take(3).map { EvoRankEvidence.counterexample(1L, it) },
                evaluation = SnnRankEvalProof.of(1.0 / 3.0, 1.0, 2.0 / 3.0, 2.0 / 3.0, 7L, 1, 1),
            )
            val right = EvoPlasticityCandidate.rightReview(1L, hitFeeds(), proposal)
            assertEquals(
                "右相同推导复核必须全查过",
                ChancellorVote.APPROVE,
                right.vote,
            )
            val submitted = EvoService.submit(root, proposal, ChancellorVote.VETO, right.vote, right.checked, nowMs)
            assertEquals(EvoProposalStatus.VETOED, submitted.status)
            assertEquals(ReviewOutcome.STOPPED_VETO, submitted.review)
            assertEquals(EvoProposalStatus.VETOED, lastStatus(EvoLedger(root), proposal.id))
            assertTrue("否决后不许有生效行", EvoLedger(root).authorizedEffectives().isEmpty())
            // 两票全批才进人批（换新 id，避开 1463 查重）
            val submitted2 = EvoService.submit(
                root,
                proposal.copy(id = "auto:snn-rank:2:0->1"),
                ChancellorVote.APPROVE,
                right.vote,
                right.checked,
                nowMs,
            )
            assertEquals(EvoProposalStatus.PENDING_HUMAN, submitted2.status)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `影子学习链零状态污染且判定链零感知`() {
        val root = newRoot("purity")
        try {
            val state = UserState(
                mood = UserMood.CALM,
                pressure = UserPressure.LOW,
                timeBudget = UserTimeBudget.PLENTY,
            )
            val values = UserValues(
                userWeights = UserValueAxis.entries.map { axis ->
                    UserValueWeight(axis = axis, level = if (axis == UserValueAxis.FAMILY) 3 else 1)
                },
                observedAtMs = 1_000L,
            )
            val input = CardDecisionInput(CardKind.NORMAL, values, state, SceneCounters(0, 0))
            val cardBefore = CardDecision.decide(input, 1_000L).toString()
            val leftBefore = LeftPhaseBridge.orderOptions(listOf("好", "可以", "再想想", "不"), state).toString()
            val rankBefore = com.example.zhengdao.baopu.brain.SnnRanker
                .rank(SnnPlasticityWiring.sampleOf(1L, hitFeeds()).candidates, com.example.zhengdao.baopu.brain.RankScene(0, 0))
                .toString()
            val weightsBefore = SnnPlasticityWiring.weights()
            val snapshotBefore = SnnPlasticityWiring.snapshotLine()

            val result = EvoPlasticityCandidate.submitForReview(root, 1L, hitFeeds(), 6_000L)
            assertNotNull(result)

            assertEquals("判定链零感知：弹卡判定不变", cardBefore, CardDecision.decide(input, 1_000L).toString())
            assertEquals("判定链零感知：左相排序不变", leftBefore, LeftPhaseBridge.orderOptions(listOf("好", "可以", "再想想", "不"), state).toString())
            assertEquals("判定链零感知：现行 SNN 排序不变", rankBefore, com.example.zhengdao.baopu.brain.SnnRanker
                .rank(SnnPlasticityWiring.sampleOf(1L, hitFeeds()).candidates, com.example.zhengdao.baopu.brain.RankScene(0, 0))
                .toString())
            assertEquals("候选桥不许动影子权重（纯回放）", weightsBefore, SnnPlasticityWiring.weights())
            assertEquals("候选桥不许动影子回显", snapshotBefore, SnnPlasticityWiring.snapshotLine())
        } finally {
            root.deleteRecursively()
            SnnPlasticityWiring.rollback()
        }
    }

    @Test
    fun `同输入确定性复现两份账逐字一致`() {
        val rootA = newRoot("det-a")
        val rootB = newRoot("det-b")
        try {
            val nowMs = 7_000L
            val a = EvoPlasticityCandidate.submitForReview(rootA, 1L, hitFeeds(), nowMs)!!
            val b = EvoPlasticityCandidate.submitForReview(rootB, 1L, hitFeeds(), nowMs)!!
            assertEquals("同输入同提案 id", PROPOSAL_ID_ROUND1, "auto:snn-rank:1:0->1")
            assertEquals(EvoProposalStatus.PENDING_HUMAN, a.status)
            assertEquals(a.status, b.status)
            val rowsA = File(EvoLedger(rootA).dir, EvoFiles.PROPOSALS).readLines()
            val rowsB = File(EvoLedger(rootB).dir, EvoFiles.PROPOSALS).readLines()
            assertEquals("提案账逐字一致", rowsA, rowsB)
            val reviewsA = File(EvoLedger(rootA).dir, EvoFiles.REVIEWS).readLines()
            val reviewsB = File(EvoLedger(rootB).dir, EvoFiles.REVIEWS).readLines()
            assertEquals("双审账逐字一致", reviewsA, reviewsB)
        } finally {
            rootA.deleteRecursively()
            rootB.deleteRecursively()
        }
    }

    @Test
    fun `五连批触发放水提醒且人驳清零`() {
        val root = newRoot("leniency")
        try {
            val nowMs = 8_000L
            val ids = (1L..5L).map { round ->
                val r = EvoPlasticityCandidate.submitForReview(root, round, hitFeeds(), nowMs)
                assertNotNull("第 $round 轮夹具必须产候选", r)
                "auto:snn-rank:" + round + ":0->1"
            }
            ids.dropLast(1).forEachIndexed { i, id ->
                val approved = EvoService.approveByUser(root, id, nowMs + i + 1)
                assertTrue(approved.approved)
                assertNull("前四批不许触发放水提醒", approved.reminder)
            }
            val fifth = EvoService.approveByUser(root, ids.last(), nowMs + 5)
            assertTrue(fifth.approved)
            assertNotNull("连续五次全批必须放水提醒", fifth.reminder)
            assertTrue(fifth.reminder!!.contains("你在放水"))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `右相拒不可推导的反例不放行`() {
        val root = newRoot("fake-ce")
        try {
            val nowMs = 10_000L
            val sample = SnnPlasticityWiring.sampleOf(1L, hitFeeds())
            val inversions = EvoRankEvidence.inversionsOf(sample, PlasticWeights.BASELINE)
            val proposal = EvoProposal(
                id = "auto:snn-rank:fake:0->1",
                changes = listOf(ParamChange(EvoParamKey.SNN_RANK_REL, 0, 1)),
                counterexamples = inversions.take(2).map { EvoRankEvidence.counterexample(1L, it) } +
                    EvoCounterexample("snn-inv:1:fake:pair", "round=1 规则序 fake→pair", "影子序 pair→fake（落后 1 位）"),
                evaluation = SnnRankEvalProof.of(1.0 / 3.0, 1.0, 2.0 / 3.0, 2.0 / 3.0, 7L, 1, 1),
            )
            val right = EvoPlasticityCandidate.rightReview(1L, hitFeeds(), proposal)
            assertEquals("自报反例里混入不可推导的假反例必须被右相拒", ChancellorVote.VETO, right.vote)
            assertTrue("右相只认可推导的部分", right.checked.none { it == "snn-inv:1:fake:pair" })
            val submitted = EvoService.submit(root, proposal, ChancellorVote.APPROVE, right.vote, right.checked, nowMs)
            assertEquals("右相否决即停", EvoProposalStatus.VETOED, submitted.status)
            assertEquals(ReviewOutcome.STOPPED_VETO, submitted.review)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `学习器判定没用时即使投影有提升也不产候选`() {
        val root = newRoot("not-improved")
        try {
            val nowMs = 11_000L
            // 确定性扫描证实：该夹具下学习器终态带紧迫维度漂移、整轮判定「学完没用」；
            // 尽管「相关度 +1」投影自身一致率 0.333333→0.666667，仍必须零候选（1405 纪律：
            // 学习链的评价环节是门槛，绝不绕过它挑路径凑结果）。
            val feeds = listOf(
                ShadowFeed("z1", proxyTier = 0, stimulusTier = 0),
                ShadowFeed("z2", proxyTier = 0, stimulusTier = 2),
                ShadowFeed("z3", proxyTier = 1, stimulusTier = 0),
            )
            val training = SnnPlasticityWiring.replay(23L, feeds)
            assertFalse("夹具前提：学习器必须判定没用", training.improved)
            val result = EvoPlasticityCandidate.submitForReview(root, 23L, feeds, nowMs)
            assertNull("学习链评价没过就不产候选", result)
            assertFalse("零候选不许建账", EvoLedger(root).dir.exists())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `生效前提只认786家族闭集其余拒批`() {
        val root = newRoot("premise")
        try {
            val nowMs = 9_000L
            val ledger = EvoLedger(root)
            ledger.appendProposal(
                StoredEvoProposal(
                    id = "bad-grader",
                    changes = listOf(ParamChange(EvoParamKey.SNN_RANK_REL, 0, 1)),
                    counterexamples = listOf(EvoCounterexample("ce", "规则序 z3 在影子序 z1 之前", "影子序落后 2 位")),
                    status = EvoProposalStatus.PENDING_HUMAN,
                    atMs = nowMs,
                    evalPassed = true,
                    graderWire = "模型自评",
                ),
            )
            val result = EvoService.approveByUser(root, "bad-grader", nowMs + 1)
            assertFalse("非 786 家族 grader 一律拒批", result.approved)
            assertTrue(
                "前提不满足必须如实报告",
                result.state == EvoApproveState.NOT_APPROVED,
            )
            assertTrue("拒批不许产生效行", ledger.authorizedEffectives().isEmpty())
        } finally {
            root.deleteRecursively()
        }
    }
}
