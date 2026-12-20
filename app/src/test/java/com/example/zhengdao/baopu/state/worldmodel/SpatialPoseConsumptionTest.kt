// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百二十八批 · 916/917/919 从诊断留痕到真实计算消费：
//   R1 真实姿态 → 916 FrameGraph/Transform3 → 917 SpatialQuery(distance/overlap) → 判定/output；
//   R2 stagePose 不再只由 defaultLine 撑场（真算进 read 与 PoseReading.spatial；没给探针如实标）；
//   R3 不改 901 语义（探针在场/不在场 gate 档相同）。
package com.example.zhengdao.baopu.state.worldmodel

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.anatomy.RegionFrames
import com.example.zhengdao.baopu.state.cavity.ContactBucket
import com.example.zhengdao.baopu.state.geometry.FrameId
import com.example.zhengdao.baopu.state.geometry.PoseGateState
import com.example.zhengdao.baopu.state.geometry.Rot3
import com.example.zhengdao.baopu.state.geometry.Sphere
import com.example.zhengdao.baopu.state.geometry.Transform3
import com.example.zhengdao.baopu.state.geometry.Vec3
import com.example.zhengdao.baopu.state.geometry.query.QueryStatus
import com.example.zhengdao.baopu.state.simulate.PoseTick
import com.example.zhengdao.baopu.state.simulate.SceneState
import com.example.zhengdao.baopu.state.simulate.SimBeat
import com.example.zhengdao.baopu.state.simulate.SimCodes
import com.example.zhengdao.baopu.state.simulate.SimDim
import com.example.zhengdao.baopu.state.simulate.SimEngine
import com.example.zhengdao.baopu.state.simulate.SimRenderer
import com.example.zhengdao.baopu.state.simulate.SimRun
import com.example.zhengdao.baopu.state.simulate.StageStatus
import com.example.zhengdao.baopu.worldmodel.SpatialPoseProbe
import com.example.zhengdao.baopu.worldmodel.WorldModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sqrt

internal class SpatialPoseConsumptionTest {

    private val pelvis = FrameId.PART("pelvis")
    private val perineum = FrameId.PART("perineum")
    private val penis = FrameId.PART("penis")
    private val glans = FrameId.PART("glans")
    private val poseStage = "655/686/727 姿态受力"

    /** 真实位姿（非单位）：骨盆平移到 (2,0,0)，其余帧串联平移，glans 绕 Z 转 90°。 */
    private fun realPose(): Map<FrameId, Transform3> = mapOf(
        pelvis to Transform3(Vec3(2.0, 0.0, 0.0), Rot3.IDENTITY),
        perineum to Transform3(Vec3(0.0, 3.0, 0.0), Rot3.IDENTITY),
        penis to Transform3(Vec3(0.0, 0.0, 4.0), Rot3.IDENTITY),
        glans to Transform3(Vec3(5.0, 0.0, 0.0), requireNotNull(Rot3.fromAxisAngle(Vec3.UNIT_Z, PI / 2.0))),
    )

    /** 单位位姿（对照）：全部恒等变换。 */
    private fun unitPose(): Map<FrameId, Transform3> =
        listOf(pelvis, perineum, penis, glans).associateWith { Transform3.IDENTITY }

    /** A：pelvis 帧原点球 r=1；B：glans 帧局部 (1,0,0) 球 r=1。 */
    private fun probeOf(poses: Map<FrameId, Transform3>): SpatialPoseProbe = SpatialPoseProbe(
        parentFromThis = poses,
        frameA = pelvis,
        shapeA = Sphere(Vec3.ZERO, 1.0),
        frameB = glans,
        shapeB = Sphere(Vec3(1.0, 0.0, 0.0), 1.0),
    )

    private fun src(rel: String): String = SrcRoots.find(rel).readText()

    private fun poseStageBody(text: String): String {
        val start = text.indexOf("private fun stagePose(")
        val end = text.indexOf("private fun gateLevel(")
        require(start in 0 until end) { "找不到 stagePose 边界" }
        return text.substring(start, end)
    }

    // ── R1 真实消费链 ─────────────────────────────────────────────────

    @Test
    fun `R1_真实位姿经FrameGraph与Transform3进SpatialQuery_门面出判定`() {
        val probe = probeOf(realPose())
        // 916 FrameGraph 校验 + 919 帧表在场（先证底层链用的就是这三件）
        assertTrue("FrameGraph 校验须 ok", RegionFrames.validate().ok)
        val expectedWorld = Vec3(7.0, 4.0, 4.0) // (2,0,0)+(0,3,0)+(0,0,4)+(5,0,0)+Rz90·(1,0,0)
        val actualWorld = RegionFrames.worldTransform(glans) { f -> probe.parentFromThis.getValue(f) }
            .parentFromChild(Vec3(1.0, 0.0, 0.0))
        assertEquals(expectedWorld.x, actualWorld.x, 1e-9)
        assertEquals(expectedWorld.y, actualWorld.y, 1e-9)
        assertEquals(expectedWorld.z, actualWorld.z, 1e-9)

        val verdict = WorldModel.spatialPose(probe)
        assertTrue("帧图须 ok", verdict.graphOk)
        assertEquals(QueryStatus.Success, verdict.status)
        assertTrue("必须真算出结论", verdict.concluded)
        assertEquals("两球分离（碰不到）", false, verdict.contact)
        val expectedDistance = sqrt(57.0) - 2.0 // 球心距 sqrt(25+16+16) 减两半径
        assertEquals(expectedDistance, verdict.distanceCm ?: -1.0, 1e-6)
        val line = verdict.line()
        assertTrue(line.contains("空间姿态[1428]"))
        assertTrue(line.contains("contact=false"))
        assertTrue(line.contains("status=Success"))
    }

    @Test
    fun `R1_单位位姿给出不同判定_证明吃的是真实位姿不是常量`() {
        val real = WorldModel.spatialPose(probeOf(realPose()))
        val unit = WorldModel.spatialPose(probeOf(unitPose()))
        assertTrue(real.concluded && unit.concluded)
        assertEquals("单位位姿下两球重叠（球心距 1 < 2）", true, unit.contact)
        assertEquals(0.0, unit.distanceCm ?: -1.0, 0.0)
        assertEquals("真实位姿下分离", false, real.contact)
        assertTrue("真实位姿算出的距离必须不同", (real.distanceCm ?: 0.0) > 1.0)
        // 去掉 glans 的旋转也须改变结论（旋转真的参与了世界支撑函数）
        val noRot = realPose().toMutableMap()
        noRot[glans] = Transform3(Vec3(5.0, 0.0, 0.0), Rot3.IDENTITY)
        val flat = WorldModel.spatialPose(probeOf(noRot))
        assertTrue(flat.concluded)
        assertNotEquals(
            "glans 旋转必须改变距离（否则旋转没进计算）",
            real.distanceCm ?: -1.0,
            flat.distanceCm ?: -2.0,
        )
        assertEquals(sqrt(61.0) - 2.0, flat.distanceCm ?: -1.0, 1e-6) // 球心 (8,3,4) 与 (2,0,0)
    }

    @Test
    fun `R1_推演引擎stagePose真消费_verdict进read与PoseReading并保留诊断行`() {
        val probe = probeOf(realPose())
        val beat = SimBeat(
            pose = PoseTick(
                joint = 3,
                com = 2,
                contact = ContactBucket.FEW,
                gate = PoseGateState.OK,
                violations = 0,
                spatial = probe,
            ),
        )
        val run = WorldModel.simulate(SceneState.start(), listOf(beat))
        assertTrue("应走完：$run", run is SimRun.Done)
        val done = run as SimRun.Done
        val stage = done.trace.steps.single().stages.first { it.part == poseStage }
        assertEquals(StageStatus.RAN, stage.status)
        assertTrue("read 须带真实判定：" + stage.read, stage.read.contains("空间姿态[1428]"))
        assertTrue("read 须带 contact 事实：" + stage.read, stage.read.contains("contact=false"))
        assertTrue("read 须带 distanceCm 事实：" + stage.read, stage.read.contains("distanceCm="))
        assertTrue("契约诊断行仍留痕", stage.note.contains("空间查询契约[917]"))
        assertTrue("note 须标明真算而不是只诊断", stage.note.contains("1428 空间探针已算"))
        val reading = done.state.pose
        assertTrue("判定须进 PoseReading", reading?.spatial != null)
        assertEquals(false, reading?.spatial?.contact)
        assertEquals(sqrt(57.0) - 2.0, reading?.spatial?.distanceCm ?: -1.0, 1e-6)
        assertTrue("终态渲染可读真算输出", SimRenderer.renderState(done.state).contains("空间姿态[1428]"))
    }

    @Test
    fun `R2_没给探针如实标诊断不是计算_不造判定输出`() {
        val beat = SimBeat(
            pose = PoseTick(joint = 3, com = 2, contact = ContactBucket.ZERO, gate = PoseGateState.OK),
        )
        val run = SimEngine.advance(SceneState.start(), listOf(beat)) as SimRun.Done
        val stage = run.trace.steps.single().stages.first { it.part == poseStage }
        assertFalse("无探针不许编造空间判定", stage.read.contains("空间姿态[1428]"))
        assertTrue("无探针须如实标不是计算", stage.note.contains("1428 空间探针未给"))
        assertTrue("无探针须说明上列是诊断", stage.note.contains("不是计算"))
        assertNull("无探针不许写 spatial 槽", run.state.pose?.spatial)
    }

    // ── 拒答 fail-closed 与门禁有牙 ────────────────────────────────────

    @Test
    fun `R1_缺帧位姿等坏输入一律拒答_不拿单位位姿顶`() {
        val missing = realPose().toMutableMap()
        missing.remove(glans)
        val missingVerdict = WorldModel.spatialPose(probeOf(missing))
        assertFalse(missingVerdict.concluded)
        assertEquals(QueryStatus.InvalidInput, missingVerdict.status)
        assertNull(missingVerdict.contact)
        assertNull(missingVerdict.distanceCm)
        assertEquals("pose-missing", missingVerdict.reason)
        assertTrue(missingVerdict.line().contains("contact=refused"))

        val outside = SpatialPoseProbe(
            parentFromThis = realPose(),
            frameA = FrameId.PART("chest"),
            shapeA = Sphere(Vec3.ZERO, 1.0),
            frameB = glans,
            shapeB = Sphere(Vec3.ZERO, 1.0),
        )
        val outsideVerdict = WorldModel.spatialPose(outside)
        assertFalse(outsideVerdict.concluded)
        assertEquals("frame-not-in-region-graph", outsideVerdict.reason)

        // 1424（已合）起：非正交旋转在 Transform3 构造期即被 IllegalArgumentException 拒
        //（inverse 用转置当逆的前提：finite=true,unitColumns=false,orthogonal=false）；到不了 poseVerdict。
        // 同样是 fail-closed（不拿单位位姿顶）；poseVerdict 的 pose-not-orthonormal 分支保留作防御。
        assertThrows(IllegalArgumentException::class.java) {
            Transform3(Vec3(2.0, 0.0, 0.0), Rot3(Vec3(2.0, 0.0, 0.0), Vec3.UNIT_Y, Vec3.UNIT_Z))
        }
    }

    @Test
    fun `R1_拒答即整拍收口_不落任何维`() {
        val missing = realPose().toMutableMap()
        missing.remove(glans)
        val beat = SimBeat(
            pose = PoseTick(
                joint = 3,
                com = 2,
                contact = ContactBucket.FEW,
                gate = PoseGateState.COLLISION,
                spatial = probeOf(missing),
            ),
        )
        val run = SimEngine.advance(SceneState.start(), listOf(beat))
        assertTrue("拒答须收口：$run", run is SimRun.Refused)
        val refused = run as SimRun.Refused
        assertEquals(SimCodes.PART_RED, refused.code)
        assertTrue("拒绝详情须点出空间姿态判红", refused.detail.contains("1428 空间姿态判红"))
        val step = refused.trace.steps.single()
        val stage = step.stages.first { it.part == poseStage }
        assertEquals(StageStatus.BLOCKED, stage.status)
        assertTrue("拒答的拍不落任何维", step.wrote.isEmpty())
        assertTrue("拒答不写阶段写账", stage.wrote.isEmpty())
    }

    // ── R3 不改 901 语义 ───────────────────────────────────────────────

    @Test
    fun `R3_不改901语义_探针在场与否gate档相同`() {
        listOf(PoseGateState.OK to 0, PoseGateState.COLLISION to 1, PoseGateState.UNKNOWN to 2).forEach {
            (gate, expected) ->
            val base = PoseTick(joint = 3, com = 2, contact = ContactBucket.ZERO, gate = gate, violations = 0)
            val without = SimEngine.advance(SceneState.start(), listOf(SimBeat(pose = base))) as SimRun.Done
            val withProbe = SimEngine.advance(
                SceneState.start(),
                listOf(SimBeat(pose = base.copy(spatial = probeOf(realPose())))),
            ) as SimRun.Done
            assertEquals("无探针时 901 档", expected, without.state.level(SimDim.POSE_GATE))
            assertEquals("探针在场不得改 901 档", expected, withProbe.state.level(SimDim.POSE_GATE))
            assertEquals("探针不得改 901 三态槽", gate, withProbe.state.pose?.gate)
        }
    }

    // ── R2 源码链 + 负例自检 ───────────────────────────────────────────

    private fun consumesSpatialInPose(body: String): Boolean =
        body.contains("SpatialQueryWiring.poseVerdict(") &&
            body.contains("spatialRefused(spatialVerdict)") &&
            body.contains("blockSpatialRefusal(") &&
            body.contains("spatialTailOf(spatialVerdict)") &&
            body.contains("SpatialQueryWiring.defaultLine()")

    private fun realSpatialChain(code: String): Boolean =
        code.contains("RegionFrames.validate()") &&
            code.contains("RegionFrames.worldTransform(") &&
            code.contains("SpatialQuery.distance(") &&
            code.contains("SpatialQuery.overlap(") &&
            code.contains("world.parentFromChild(base.support(")

    @Test
    fun `R2_源码链_stagePose真算且不是只靠defaultLine`() {
        val step = src("src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt")
        val body = poseStageBody(step)
        assertTrue("stagePose 须真调 poseVerdict 并保留诊断行", consumesSpatialInPose(body))
        assertTrue("默认行仍留痕", body.contains("val spatialNote = SpatialQueryWiring.defaultLine()"))
        assertTrue("note 不再只有默认行", body.contains("+ spatialTail"))
        assertTrue("verdict 须写进 PoseReading",
            body.contains("PoseReading(tick.joint, tick.com, tick.contact, tick.gate, tick.violations, spatialVerdict)"))
        assertTrue("verdict 须进 read", body.contains("blockSpatialRefusal(requireNotNull(spatialVerdict), box)") &&
            step.contains("read = verdict.line()"))
        assertTrue("未给探针的说明须在", step.contains("1428 空间探针已算") && step.contains("不是计算"))
        // 负例自检：只留 defaultLine 的旧形态必须被咬
        val oldOnly = body.replace("SpatialQueryWiring.poseVerdict(", "// ")
            .replace("spatialRefused(spatialVerdict)", "false")
            .replace("blockSpatialRefusal(", "// ")
            .replace("spatialTailOf(spatialVerdict)", "\"\"")
        assertFalse("只靠 defaultLine 的坏文本不许通过", consumesSpatialInPose(oldOnly))
    }

    @Test
    fun `R1_源码链_位姿经帧图与变换进SpatialQuery且门面直达`() {
        val wiring = src("src/main/java/com/example/zhengdao/baopu/worldmodel/SpatialQueryWiring.kt")
        assertTrue("SpatialQueryWiring 须走 916/919/917 全链", realSpatialChain(wiring))
        assertTrue("缺位姿须拒答", wiring.contains("pose-missing"))
        assertTrue("旋转非正交须拒答", wiring.contains("pose-not-orthonormal"))
        // 负例自检：去掉 overlap 调用必须被咬
        val bad = wiring.replace("SpatialQuery.overlap(", "OverlapQuery.query(")
        assertFalse("绕过 SpatialQuery 的坏文本不许通过", realSpatialChain(bad))

        val model = src("src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt")
        assertTrue("门面须有 spatialPose 且只转发 SimStep",
            model.contains("fun spatialPose(probe: SpatialPoseProbe): SpatialPoseReading = SimStep.spatialPoseVerdict(probe)"))
        val step = src("src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt")
        assertTrue("SimStep 只读出口须转发 SpatialQueryWiring.poseVerdict",
            step.contains("fun spatialPoseVerdict(probe: SpatialPoseProbe): SpatialPoseReading =") &&
                step.contains("SpatialQueryWiring.poseVerdict(probe)"))
    }
}
