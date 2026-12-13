// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百零二批 · 形轨.可达性前置：行为用例（R2 不可能／R3 嘴-手肘／R4 拓扑表／R5 只判可达不判穿模）。
// 夹具只读 docs/facts，零写盘；790 的已知结论直接复用（glans 前可达／后不可达／下远跨距卡死）。
package com.example.zhengdao.baopu.state.reachguard

import com.example.zhengdao.baopu.state.bearing.Bearing6
import com.example.zhengdao.baopu.state.bearing.BearingOutcome
import com.example.zhengdao.baopu.state.bearing.BearingReach
import com.example.zhengdao.baopu.state.bearing.BearingPath
import com.example.zhengdao.baopu.state.bearing.BearingReachState
import com.example.zhengdao.baopu.state.bearing.BearingVerdict
import com.example.zhengdao.baopu.state.bearing.DistanceTier
import com.example.zhengdao.baopu.state.bearing.JointTiers
import com.example.zhengdao.baopu.state.bearing.NotThisOrder
import com.example.zhengdao.baopu.state.bearing.BearingGranularity
import com.example.zhengdao.baopu.state.bearing.BearingBaseline
import com.example.zhengdao.baopu.state.form.BodyState
import com.example.zhengdao.baopu.state.form.FormFixtures
import com.example.zhengdao.baopu.state.geometry.Environment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReachGuardTest {

    private val body: BodyState by lazy { FormFixtures.state() }
    private val env = Environment(0.0, 0.0)

    private fun zone(zoneId: String, b: Bearing6, d: DistanceTier): TouchIntent =
        TouchIntent(ReachPoint.HAND_R, ReachTarget.Zone(zoneId), b, d)

    private fun point(from: ReachPoint, to: ReachPoint): TouchIntent =
        TouchIntent(from, ReachTarget.Point(to))

    private fun precheck(intent: TouchIntent): ReachGuardResult = ReachGuard.precheck(body, env, intent)

    // ── R2：unreachable ⇒ 不可能，并给原因 ──────────────────────────────────

    @Test
    fun R2_790判不可达直接判不可能并给原因() {
        val out = precheck(zone("glans", Bearing6.BACK, DistanceTier.CONTACT))
        assertEquals(ReachVerdict.IMPOSSIBLE, out.verdict)
        val why = out.impossibility
        assertNotNull("不可能必须带原因", why)
        assertTrue("原因必须说清卡在哪段链：${why!!.detail}", why.segment.isNotBlank())
        assertTrue("整行以不可能开头：${out.line()}", out.line().startsWith("[不可能]"))
    }

    @Test
    fun R2_链长三角界说清哪段链不够长() {
        val out = precheck(zone("glans", Bearing6.DOWN, DistanceTier.FAR))
        assertEquals(ReachVerdict.IMPOSSIBLE, out.verdict)
        assertEquals(BlockKind.CHAIN_SPAN, out.impossibility!!.kind)
        assertTrue("须点名臂链：${out.impossibility!!.detail}", out.impossibility!!.detail.contains(ReachImpossibility.ARM_SEGMENT))
        assertTrue("须有『哪段链不够长』：${out.impossibility!!.detail}", out.impossibility!!.detail.contains("哪段链不够长"))
    }

    @Test
    fun R2_关节顶限说清哪个关节到不了() {
        val verdict = verdictWith(BearingReachState.UNREACHABLE, listOf("LIMIT_EXCEEDED"), 1, 1, 5, 1, 1)
        val imp = ReachImpossibility.fromBearing(verdict)
        assertEquals(BlockKind.JOINT_LIMIT, imp.kind)
        assertEquals("wrist", imp.joint)
        assertTrue("须有『哪个关节到不了』：${imp.detail}", imp.detail.contains("哪个关节到不了"))
        assertTrue("须点名腕：${imp.detail}", imp.detail.contains("腕"))
    }

    @Test
    fun R2_790缺轴记未证明不冒充可达() {
        val out = precheck(TouchIntent(ReachPoint.HAND_R, ReachTarget.Zone("glans"), null, DistanceTier.CONTACT))
        assertEquals(ReachVerdict.UNPROVEN, out.verdict)
        assertEquals(BlockKind.INSUFFICIENT, out.impossibility!!.kind)
        assertTrue(out.line().startsWith("[未证明]"))
    }

    @Test
    fun R2_可达才判可能且同输入逐字一致() {
        val intent = zone("glans", Bearing6.FRONT, DistanceTier.CONTACT)
        val a = precheck(intent)
        val b = precheck(intent)
        assertEquals(ReachVerdict.POSSIBLE, a.verdict)
        assertNull("可能不许带不可能读数", a.impossibility)
        assertEquals(a.line(), b.line())
    }

    // ── R3：嘴-手肘必须不可达 ───────────────────────────────────────────────

    @Test
    fun R3_嘴到双肘一律不可达() {
        for (elbow in listOf(ReachPoint.ELBOW_L, ReachPoint.ELBOW_R)) {
            val out = precheck(point(ReachPoint.MOUTH, elbow))
            assertEquals("嘴→${elbow.label}", ReachVerdict.IMPOSSIBLE, out.verdict)
            assertEquals(BlockKind.TOPOLOGY, out.impossibility!!.kind)
            assertTrue("须点名拓扑码：${out.impossibility!!.detail}", out.impossibility!!.detail.contains(TopologyForbidden.CODE_MOUTH_ELBOW))
        }
    }

    @Test
    fun R3_嘴手肘反向查表同样禁() {
        assertNotNull(
            "拓扑表无序：肘→口也要命中",
            TopologyForbidden.of(ReachPoint.ELBOW_L, ReachPoint.MOUTH),
        )
    }

    // ── R4：至少三组拓扑禁触，含手-对侧肩胛正中 ─────────────────────────────

    @Test
    fun R4_至少三组拓扑禁触且含手对侧肩胛正中() {
        assertTrue("拓扑表至少三组，实际 ${TopologyForbidden.ROWS.size}", TopologyForbidden.ROWS.size >= 3)
        assertNotNull(
            "左手-右肩胛正中必须在表",
            TopologyForbidden.of(ReachPoint.HAND_L, ReachPoint.SCAPULA_CENTER_R),
        )
        assertNotNull(
            "右手-左肩胛正中必须在表",
            TopologyForbidden.of(ReachPoint.HAND_R, ReachPoint.SCAPULA_CENTER_L),
        )
        assertEquals(
            listOf(TopologyForbidden.CODE_HAND_CROSS_SCAPULA, TopologyForbidden.CODE_MOUTH_ELBOW),
            TopologyForbidden.codes(),
        )
    }

    @Test
    fun R4_手对侧肩胛正中被判不可能() {
        val out = precheck(point(ReachPoint.HAND_L, ReachPoint.SCAPULA_CENTER_R))
        assertEquals(ReachVerdict.IMPOSSIBLE, out.verdict)
        assertTrue(out.impossibility!!.detail.contains(TopologyForbidden.CODE_HAND_CROSS_SCAPULA))
    }

    @Test
    fun R4_同侧肩胛不误禁_但未证明可达() {
        assertNull("同侧不在禁触表", TopologyForbidden.of(ReachPoint.HAND_L, ReachPoint.SCAPULA_CENTER_L))
        assertEquals(ReachVerdict.UNPROVEN, precheck(point(ReachPoint.HAND_L, ReachPoint.SCAPULA_CENTER_L)).verdict)
    }

    // ── R5：只判可达性，不判穿模（穿模归 901） ──────────────────────────────

    @Test
    fun R5_不可能连接触判定都不进门() {
        var calls = 0
        val gate = ReachGuard.through(body, env, point(ReachPoint.MOUTH, ReachPoint.ELBOW_L)) {
            calls++
            "碰到"
        }
        assertTrue(gate is ReachGate.Stopped)
        assertEquals("不可能时接触判定一次都不许跑", 0, calls)
    }

    @Test
    fun R5_只有可能才进门() {
        var calls = 0
        val gate = ReachGuard.through(body, env, zone("glans", Bearing6.FRONT, DistanceTier.CONTACT)) {
            calls++
            "碰到"
        }
        assertTrue(gate is ReachGate.Passed)
        assertEquals("可达才允许接触判定一次", 1, calls)
        assertEquals("碰到", (gate as ReachGate.Passed).value)
        assertFalse("可达结论不许带不可能读数", gate is ReachGate.Stopped)
    }

    // ── 夹具构造器：合成 790 结论，只用于测原因翻译───────────────────────────

    private fun verdictWith(
        state: BearingReachState,
        blockedBy: List<String>,
        shoulder: Int,
        elbow: Int,
        wrist: Int,
        hip: Int,
        knee: Int,
    ): BearingVerdict = BearingVerdict(
        zoneId = "glans",
        zoneInstance = "glans.left",
        subzoneRequested = false,
        bearing = Bearing6.FRONT,
        distance = DistanceTier.CONTACT,
        state = state,
        jointTiers = JointTiers(shoulder, elbow, wrist, hip, knee),
        path = BearingPath(false, blockedBy, "夹具路径"),
        granularity = BearingGranularity.ZONE,
        granularityReason = "夹具",
        baseline = BearingBaseline.FIXTURE,
        baselineReason = "夹具",
        notThisOrder = listOf(NotThisOrder.PENETRATION_686),
        usedArm = "r",
        samplesTried = 0,
        bestGapMm = 12,
        evidenceNote = "夹具",
    )

    @Test
    fun 夹具自检_真跑790确认前可达后不可达() {
        val front = BearingReach.judge(body, env, zoneId = "glans", bearing = Bearing6.FRONT, distance = DistanceTier.CONTACT)
        val back = BearingReach.judge(body, env, zoneId = "glans", bearing = Bearing6.BACK, distance = DistanceTier.CONTACT)
        assertTrue("790 前档须已判", front is BearingOutcome.Judged)
        assertTrue("790 后档须已判", back is BearingOutcome.Judged)
        assertEquals(BearingReachState.REACHABLE, (front as BearingOutcome.Judged).verdict.state)
        assertEquals(BearingReachState.UNREACHABLE, (back as BearingOutcome.Judged).verdict.state)
    }
}
