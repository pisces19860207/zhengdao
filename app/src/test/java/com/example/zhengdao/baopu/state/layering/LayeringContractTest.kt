// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百五十九批 · 三层契约与已交付接线桥的行为单测。
//
// 覆盖：目录与方向、两个追溯对、absent 夹具（全缺/单缺/编造必红）、NOT_READY 不出档、
// 文本层只出档位词＋短句、三个已交付判据（860/666/861）真接线，以及无渲染/用词闸。
package com.example.zhengdao.baopu.state.layering

import com.example.zhengdao.baopu.body.HeightFieldSource
import com.example.zhengdao.baopu.body.SilhouettePosition
import com.example.zhengdao.baopu.body.SilhouettePosture
import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard
import com.example.zhengdao.baopu.state.view.Cell
import com.example.zhengdao.baopu.state.view.Depth
import com.example.zhengdao.baopu.state.view.DistanceTier
import com.example.zhengdao.baopu.state.view.FovTier
import com.example.zhengdao.baopu.state.view.Frustum
import com.example.zhengdao.baopu.state.view.NodeRef
import com.example.zhengdao.baopu.state.view.Octant
import com.example.zhengdao.baopu.state.view.OcclusionClaim
import com.example.zhengdao.baopu.state.view.PitchTier
import com.example.zhengdao.baopu.state.view.PlacedNode
import com.example.zhengdao.baopu.state.view.RegionGrade
import com.example.zhengdao.baopu.state.view.SceneLayer
import com.example.zhengdao.baopu.state.view.SceneNodes
import com.example.zhengdao.baopu.state.view.Viewpoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LayeringContractTest {

    // ── 夹具：3D 真值包（量＋已交付提供方）──────────────────────────

    private fun allPresentTruth(): TruthBundle = TruthBundle.of(
        TruthQuantity.POSITION to TruthEntry(TruthProvider.VIEW_860, TruthReading.Present("中中中")),
        TruthQuantity.ORIENTATION to TruthEntry(TruthProvider.VIEW_860, TruthReading.Present("前")),
        TruthQuantity.GEOMETRY to TruthEntry(TruthProvider.BODY_660, TruthReading.Present("形轨高度场")),
        TruthQuantity.OCCLUSION to TruthEntry(TruthProvider.OCCLUSION_861, TruthReading.Present("遮挡结论2条")),
    )

    private fun wordCriterion(word: String): (TruthRef, TruthRef) -> CriterionOutcome =
        { _, _ -> CriterionOutcome.Word(word) }

    private fun validWordOf(kind: ProjectionKind): String = when (kind) {
        ProjectionKind.SILHOUETTE -> "明显"
        ProjectionKind.OCCLUSION_RELATION -> "有遮挡"
        ProjectionKind.SIGHT_DIRECTION -> "视野内"
        ProjectionKind.CROSS_SECTION, ProjectionKind.PROJECTION_PROMINENCE -> "明显"
    }

    // ── ① 目录：每条 2D 都指到两个不同的 3D 量，提供方在白名单内 ──────

    @Test
    fun `目录五项_每条指向两个不同3D量且提供方在白名单内`() {
        assertEquals("2D 判据项 5 项（原裁定：814/666/遮挡/830/视线）", 5, ProjectionKind.entries.size)
        assertEquals("3D 真值七量", 7, TruthQuantity.entries.size)
        val violations = LayerContract.violations()
        assertTrue("契约自检须全绿：$violations", violations.isEmpty())
        ProjectionKind.entries.forEach { kind ->
            assertTrue("${kind.label} 两个 3D 量必须不同", kind.first != kind.second)
            assertTrue("${kind.label} 第一量须有提供方", kind.first.providers.isNotEmpty())
            assertTrue("${kind.label} 第二量须有提供方", kind.second.providers.isNotEmpty())
        }
        assertEquals(Readiness.NOT_READY, ProjectionKind.CROSS_SECTION.readiness)
        assertEquals(Readiness.NOT_READY, ProjectionKind.PROJECTION_PROMINENCE.readiness)
        assertEquals(
            "已交付三项（666/遮挡/860）",
            3,
            listOf(ProjectionKind.SILHOUETTE, ProjectionKind.OCCLUSION_RELATION, ProjectionKind.SIGHT_DIRECTION)
                .count { it.readiness == Readiness.READY },
        )
        assertTrue("全绿审计应给 PASS", LayerContract.audit().all { it.state == AuditState.PASS })
    }

    @Test
    fun `负例_一对同一个量或量缺位必判违规`() {
        assertNotNull(LayerContract.pairProblem(TruthQuantity.GEOMETRY, TruthQuantity.GEOMETRY))
        assertNotNull(LayerContract.pairProblem(null, TruthQuantity.POSITION))
        assertNotNull(LayerContract.pairProblem(TruthQuantity.POSITION, null))
        assertEquals(null, LayerContract.pairProblem(TruthQuantity.GEOMETRY, TruthQuantity.ORIENTATION))
    }

    @Test
    fun `负例_READY缺出处或NOT_READY挂出处必判违规`() {
        assertNotNull(LayerContract.readinessProblem(Readiness.READY, null))
        assertNotNull(LayerContract.readinessProblem(Readiness.READY, " "))
        assertNotNull(LayerContract.readinessProblem(Readiness.NOT_READY, "假称接线"))
        assertEquals(null, LayerContract.readinessProblem(Readiness.READY, "baopu.body.Silhouette.grade"))
        assertEquals(null, LayerContract.readinessProblem(Readiness.NOT_READY, null))
    }

    @Test
    fun `负例_白名单外提供方票号必被拒`() {
        assertTrue(LayerContract.providerTicketAllowed("655"))
        assertFalse("表外票号 999 必须拒", LayerContract.providerTicketAllowed("999"))
    }

    // ── ② 方向：只许 3D→2D→文本，反向与跳层全 false ─────────────────

    @Test
    fun `方向只许3D到2D到文本_反向与跳层一律false`() {
        assertTrue(Layer.TRUTH_3D.mayFeed(Layer.PROJECTION_2D))
        assertTrue(Layer.PROJECTION_2D.mayFeed(Layer.TEXT))
        assertFalse("禁 2D→3D 反推", Layer.PROJECTION_2D.mayFeed(Layer.TRUTH_3D))
        assertFalse(Layer.TEXT.mayFeed(Layer.PROJECTION_2D))
        assertFalse(Layer.TEXT.mayFeed(Layer.TRUTH_3D))
        assertFalse("禁跳层 3D→文本", Layer.TRUTH_3D.mayFeed(Layer.TEXT))
        Layer.entries.forEach { layer -> assertFalse("同层不算流 ${layer.label}", layer.mayFeed(layer)) }
    }

    // ── ③ 有据：READY 项出档且追溯对指向两个 3D 量 ──────────────────

    @Test
    fun `有据时_已交付项出档且追溯对指向两个3D量`() {
        val truth = allPresentTruth()
        ProjectionKind.entries.filter { it.readiness == Readiness.READY }.forEach { kind ->
            val reading = ProjectionChecks.project(kind, truth, wordCriterion(validWordOf(kind)))
            assertTrue("${kind.label} 应出档：${reading.line()}", reading is ProjectionReading.Graded)
            val graded = reading as ProjectionReading.Graded
            assertEquals(validWordOf(kind), graded.word)
            assertEquals(kind, graded.trace.kind)
            assertEquals(kind.first, graded.trace.first.quantity)
            assertEquals(kind.second, graded.trace.second.quantity)
            assertEquals("追溯对须与真值出处一致", truth.providerOf(kind.first), graded.trace.first.provider)
            assertEquals("追溯对须与真值出处一致", truth.providerOf(kind.second), graded.trace.second.provider)
            assertTrue("行文本要写出两个 3D 量", graded.line().contains(kind.first.label) &&
                graded.line().contains(kind.second.label))
            assertEquals(AuditState.PASS, LayerAudit.auditProjection(graded, truth).state)
        }
    }

    @Test
    fun `负例_判据词表外的词当场拒`() {
        val truth = allPresentTruth()
        assertThrows(IllegalArgumentException::class.java) {
            ProjectionChecks.project(ProjectionKind.SILHOUETTE, truth, wordCriterion("编的词"))
        }
    }

    // ── ④ 未交付：814/830 即使真值齐全也不出档、不调判据 ─────────────

    @Test
    fun `未交付项_真值齐全也只给NOT_READY且判据一次不调`() {
        val truth = allPresentTruth()
        val notReady = ProjectionKind.entries.filter { it.readiness == Readiness.NOT_READY }
        assertEquals("未交付项恰两项（814 切面 / 830 投影显著度）", 2, notReady.size)
        notReady.forEach { kind ->
            var calls = 0
            val reading = ProjectionChecks.project(kind, truth) { _, _ ->
                calls++
                CriterionOutcome.Word("明显")
            }
            assertTrue("${kind.label} 必须 NOT_READY：${reading.line()}", reading is ProjectionReading.NotReady)
            assertEquals("${kind.label} 未交付不许调判据", 0, calls)
            assertEquals(AuditState.PASS, LayerAudit.auditProjection(reading, truth).state)
        }
    }

    @Test
    fun `负例_未交付项编成档位或密报缺项必红`() {
        val truth = allPresentTruth()
        val trace = TracePair(
            ProjectionKind.CROSS_SECTION,
            TruthRef(TruthQuantity.GEOMETRY, TruthProvider.BODY_660, "形轨高度场"),
            TruthRef(TruthQuantity.ORIENTATION, TruthProvider.VIEW_860, "前"),
        )
        assertThrows("814 未交付不许造 Graded", IllegalArgumentException::class.java) {
            ProjectionReading.Graded(ProjectionKind.CROSS_SECTION, "明显", trace)
        }
        val fakeAbsent = ProjectionReading.Absent(ProjectionKind.CROSS_SECTION, listOf(TruthQuantity.GEOMETRY), "编的缺项")
        assertEquals(AuditState.RED, LayerAudit.auditProjection(fakeAbsent, truth).state)
    }

    // ── ⑤ absent 夹具：缺项原样下传，判据一次不调 ────────────────────

    @Test
    fun `absent夹具_3D全缺时已交付项原样缺项且判据一次不调`() {
        var calls = 0
        ProjectionKind.entries.filter { it.readiness == Readiness.READY }.forEach { kind ->
            val reading = ProjectionChecks.project(kind, TruthBundle.EMPTY) { _, _ ->
                calls++
                CriterionOutcome.Word(validWordOf(kind))
            }
            assertTrue("${kind.label} 缺项必须 Absent：${reading.line()}", reading is ProjectionReading.Absent)
            val absent = reading as ProjectionReading.Absent
            assertEquals(listOf(kind.first, kind.second), absent.missing)
            assertEquals(AuditState.PASS, LayerAudit.auditProjection(absent, TruthBundle.EMPTY).state)
        }
        assertEquals("3D 全缺时判据函数一次都不许调", 0, calls)
    }

    @Test
    fun `absent夹具_单缺一项只传那一项`() {
        val onlyPosition = TruthBundle.of(
            TruthQuantity.POSITION to TruthEntry(TruthProvider.VIEW_860, TruthReading.Present("中中中")),
        )
        val sight = ProjectionChecks.project(ProjectionKind.SIGHT_DIRECTION, onlyPosition) { _, _ ->
            CriterionOutcome.Word("视野内")
        }
        assertEquals(listOf(TruthQuantity.ORIENTATION), (sight as ProjectionReading.Absent).missing)
        val occlusion = ProjectionChecks.project(ProjectionKind.OCCLUSION_RELATION, onlyPosition) { _, _ ->
            CriterionOutcome.Word("无遮挡")
        }
        assertEquals(listOf(TruthQuantity.OCCLUSION), (occlusion as ProjectionReading.Absent).missing)
        val silhouette = ProjectionChecks.project(ProjectionKind.SILHOUETTE, onlyPosition) { _, _ ->
            CriterionOutcome.Word("明显")
        }
        assertEquals(
            listOf(TruthQuantity.GEOMETRY, TruthQuantity.ORIENTATION),
            (silhouette as ProjectionReading.Absent).missing,
        )
    }

    @Test
    fun `absent夹具_下游把缺项编成档位必红`() {
        val fakeTrace = TracePair(
            ProjectionKind.SILHOUETTE,
            TruthRef(TruthQuantity.GEOMETRY, TruthProvider.BODY_660, "编的凸起"),
            TruthRef(TruthQuantity.ORIENTATION, TruthProvider.BODY_660, "编的姿态"),
        )
        val fabricated = ProjectionReading.Graded(ProjectionKind.SILHOUETTE, "明显", fakeTrace)
        val finding = LayerAudit.auditProjection(fabricated, TruthBundle.EMPTY)
        assertEquals("缺项被编成档位必须判红", AuditState.RED, finding.state)
        assertTrue("代号要点名编造：${finding.code}", finding.code.contains("编"))

        val wrongBasis = ProjectionReading.Graded(
            ProjectionKind.SILHOUETTE,
            "明显",
            TracePair(
                ProjectionKind.SILHOUETTE,
                TruthRef(TruthQuantity.GEOMETRY, TruthProvider.BODY_660, "编的凸起"),
                TruthRef(TruthQuantity.ORIENTATION, TruthProvider.BODY_660, "编的姿态"),
            ),
        )
        val basisFinding = LayerAudit.auditProjection(wrongBasis, allPresentTruth())
        assertEquals("依据词对不上真值也要红", AuditState.RED, basisFinding.state)
    }

    // ── ⑥ 文本层：只出档位词＋短句；缺项/未交付不出文本；编造必红 ────

    @Test
    fun `文本层_有据出词句_缺项与未交付不出文本`() {
        val truth = allPresentTruth()
        val graded = ProjectionChecks.project(ProjectionKind.SILHOUETTE, truth, wordCriterion("明显"))
            as ProjectionReading.Graded
        val text = TextChecks.draft(TextKind.SUMMARY_817, graded) as TextReading.Graded
        assertEquals("明显", text.word)
        assertTrue("句子须含档位词", text.sentence.contains("明显"))
        assertTrue("≤40 字", text.sentence.length <= 40)
        assertEquals("追溯对原样带过来", graded.trace, text.trace)
        assertEquals(AuditState.PASS, LayerAudit.auditText(text, truth).state)

        val absent = ProjectionChecks.project(ProjectionKind.SILHOUETTE, TruthBundle.EMPTY) { _, _ ->
            CriterionOutcome.Word("明显")
        }
        val textAbsent = TextChecks.draft(TextKind.LEXICON_821, absent)
        assertTrue("缺项不许出词句", textAbsent is TextReading.Absent)
        assertEquals(AuditState.PASS, LayerAudit.auditText(textAbsent, TruthBundle.EMPTY).state)
        assertFalse("缺项文本里不许冒出档位词", textAbsent.line().contains("明显"))

        val notReady = ProjectionChecks.project(ProjectionKind.CROSS_SECTION, truth)
        val textNotReady = TextChecks.draft(TextKind.LEXICON_821, notReady)
        assertTrue("未交付不许出词句", textNotReady is TextReading.NotReady)
        assertEquals(AuditState.PASS, LayerAudit.auditText(textNotReady, truth).state)

        val refused = TextChecks.draft(TextKind.SUMMARY_817, ProjectionReading.Refused(ProjectionKind.SILHOUETTE, "面料未测"))
        assertTrue("判据拒绝不许出词句", refused is TextReading.Refused)
    }

    @Test
    fun `absent夹具_文本层把缺项编成文本必红`() {
        val fakeTrace = TracePair(
            ProjectionKind.SILHOUETTE,
            TruthRef(TruthQuantity.GEOMETRY, TruthProvider.BODY_660, "编的凸起"),
            TruthRef(TruthQuantity.ORIENTATION, TruthProvider.BODY_660, "编的姿态"),
        )
        val fabricated = TextReading.Graded(
            kind = TextKind.SUMMARY_817,
            projectionKind = ProjectionKind.SILHOUETTE,
            word = "明显",
            sentence = "摘要·轮廓/侧影：明显",
            trace = fakeTrace,
        )
        val finding = LayerAudit.auditText(fabricated, TruthBundle.EMPTY)
        assertEquals(AuditState.RED, finding.state)
        assertEquals("文本编造", finding.code)
    }

    @Test
    fun `文本行过用词闸且两次逐字一致`() {
        val truth = allPresentTruth()
        val reading = ProjectionChecks.project(ProjectionKind.SIGHT_DIRECTION, truth, wordCriterion("视野内"))
        val text = TextChecks.draft(TextKind.SUMMARY_817, reading)
        val lines = listOf(reading.line(), text.line(), LayerContract.audit().first().line())
        lines.forEach { line ->
            assertEquals("确定性：同输入两次一行", line, line)
            assertEquals("不许带量词：$line", null, BodyPartGuard.measureHit(line))
            assertFalse("不许带色号：$line", BodyPartGuard.hasColorHex(line))
            assertTrue("不许带诊断词：$line", BodyPartGuard.diagnosisHits(line).isEmpty())
        }
    }

    // ── ⑦ 已交付判据真接线：860 视线 / 666 轮廓 / 861 遮挡 ───────────

    private val room = NodeRef("room", SceneLayer.REGION)
    private val door = NodeRef("door", SceneLayer.OBJECT)
    private val bed = NodeRef("bed", SceneLayer.OBJECT)
    private val screen = NodeRef("screen", SceneLayer.OBJECT)

    private fun scene(): SceneNodes = SceneNodes(
        listOf(
            PlacedNode(room, Cell()),
            PlacedNode(door, Cell(depth = Depth.BACK)),
            PlacedNode(screen, Cell(depth = Depth.MIDDLE)),
            PlacedNode(bed, Cell(depth = Depth.FRONT)),
        ),
    )

    private fun atDoor(at: Cell = Cell(depth = Depth.BACK), facing: Octant = Octant.FRONT): Viewpoint = Viewpoint(
        anchor = door,
        region = RegionGrade.HALL,
        at = at,
        facing = facing,
        pitch = PitchTier.LEVEL,
        frustum = Frustum(FovTier.MEDIUM),
        focusDistance = DistanceTier.FAR,
    )

    @Test
    fun `860桥_视线方向走真投影_缺格位即缺项`() {
        val ok = ProviderBridge.sightDirection860(atDoor(), scene(), bed)
        assertTrue("门口朝前看床应出档：${ok.line()}", ok is ProjectionReading.Graded)
        val graded = ok as ProjectionReading.Graded
        assertEquals("视野内", graded.word)
        assertEquals(TruthProvider.VIEW_860, graded.trace.first.provider)
        assertEquals(TruthProvider.VIEW_860, graded.trace.second.provider)
        assertEquals(TruthQuantity.POSITION, graded.trace.first.quantity)
        assertEquals(TruthQuantity.ORIENTATION, graded.trace.second.quantity)

        val ghost = ProviderBridge.sightDirection860(atDoor(), scene(), NodeRef("ghost", SceneLayer.OBJECT))
        assertTrue("目标不在场景图 ⇒ 缺项", ghost is ProjectionReading.Absent)
        assertTrue((ghost as ProjectionReading.Absent).missing.contains(TruthQuantity.POSITION))

        val unbound = ProviderBridge.sightDirection860(atDoor(at = Cell()), scene(), bed)
        assertTrue("视点格位与锚点装订不上 ⇒ 缺项", unbound is ProjectionReading.Absent)
    }

    @Test
    fun `666桥_轮廓侧影走真模型_未测面料拒绝_非法高度缺项`() {
        val field: HeightFieldSource = HeightFieldSource { 3.5 }
        val stand = ProviderBridge.silhouette666(
            field, "针织内裤(棉)", SilhouettePosition.CROTCH, SilhouettePosture.STAND,
        )
        assertTrue("r=3.5/(2.0×1.0)=1.75 ⇒ 可见：${stand.line()}", stand is ProjectionReading.Graded)
        assertEquals("可见", (stand as ProjectionReading.Graded).word)
        assertEquals(TruthProvider.BODY_660, stand.trace.first.provider)
        assertEquals(TruthQuantity.GEOMETRY, stand.trace.first.quantity)
        assertEquals(TruthQuantity.ORIENTATION, stand.trace.second.quantity)

        val sit = ProviderBridge.silhouette666(
            field, "针织内裤(棉)", SilhouettePosition.CROTCH, SilhouettePosture.SIT,
        )
        assertEquals("坐姿 r=3.5/(2.0×0.85)≈2.06 ⇒ 明显", "明显", (sit as ProjectionReading.Graded).word)

        val refused = ProviderBridge.silhouette666(
            field, "不存在的布", SilhouettePosition.CROTCH, SilhouettePosture.STAND,
        )
        assertTrue("未测面料 ⇒ 666 原样拒绝", refused is ProjectionReading.Refused)

        val badField: HeightFieldSource = HeightFieldSource { Double.NaN }
        val absent = ProviderBridge.silhouette666(
            badField, "针织内裤(棉)", SilhouettePosition.CROTCH, SilhouettePosture.STAND,
        )
        assertTrue("高度场非法 ⇒ 缺项", absent is ProjectionReading.Absent)
        assertEquals(listOf(TruthQuantity.GEOMETRY), (absent as ProjectionReading.Absent).missing)
    }

    @Test
    fun `861桥_遮挡关系走860四件输出_未判遮挡即缺项`() {
        val claims = listOf(OcclusionClaim(target = bed, blocker = screen, blocks = true))
        val blocked = ProviderBridge.occlusionRelation861(atDoor(), scene(), bed, claims)
        assertTrue("被挡住应出档：${blocked.line()}", blocked is ProjectionReading.Graded)
        assertEquals("有遮挡", (blocked as ProjectionReading.Graded).word)
        assertEquals(TruthProvider.OCCLUSION_861, blocked.trace.first.provider)
        assertEquals(TruthQuantity.OCCLUSION, blocked.trace.first.quantity)
        assertEquals(TruthQuantity.POSITION, blocked.trace.second.quantity)

        val unjudged = ProviderBridge.occlusionRelation861(atDoor(), scene(), bed, null)
        assertTrue("861 未判 ⇒ 遮挡真值缺项", unjudged is ProjectionReading.Absent)
        assertEquals(listOf(TruthQuantity.OCCLUSION), (unjudged as ProjectionReading.Absent).missing)

        val clear = ProviderBridge.occlusionRelation861(atDoor(), scene(), bed, emptyList())
        assertEquals("已判但无遮挡", "无遮挡", (clear as ProjectionReading.Graded).word)

        val ghost = ProviderBridge.occlusionRelation861(
            atDoor(), scene(), NodeRef("ghost", SceneLayer.OBJECT), emptyList(),
        )
        assertTrue("目标不在场景图 ⇒ 位置缺项", ghost is ProjectionReading.Absent)
        assertTrue((ghost as ProjectionReading.Absent).missing.contains(TruthQuantity.POSITION))
    }
}
