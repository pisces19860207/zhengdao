// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百二十七批 · 918 ConstraintEngine 实现测试：独立预期来自 918 三档语义（PASS／WARN／INVALID），
// 正向用 1376 声明拓扑（13/7/2），反向逐条喂坏输入，缺输入一律 absent。
package com.example.zhengdao.baopu.state.anatomy

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.geometry.Rot3
import com.example.zhengdao.baopu.state.geometry.Sphere
import com.example.zhengdao.baopu.state.geometry.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal class DeclaredConstraintEngineTest {

    private val goodShape = ShapePrimitive(Sphere(Vec3.ZERO, 1.0), Transform3.IDENTITY)
    private val goodFrame = FrameResolution(
        regionFrameId = "part:pelvis",
        targetFrameId = "part:glans",
        points = listOf(Vec3(1.0, 2.0, 3.0)),
    )

    private fun input(
        shapes: List<ShapePrimitive> = listOf(goodShape),
        frame: FrameResolution = goodFrame,
        topology: TopologyRelations = DeclaredTopologyGraph.relations,
    ): ConstraintInput = ConstraintInput(shapes, frame, topology)

    private fun valueOf(result: Resolution<List<ConstraintFinding>>): List<ConstraintFinding> =
        when (result) {
            is Resolution.Present -> result.value
            is Resolution.Absent -> throw AssertionError("期望 Present，实际 $result")
        }

    private fun absentOf(result: Resolution<*>): Resolution.Absent = when (result) {
        is Resolution.Absent -> result
        is Resolution.Present -> throw AssertionError("期望 Absent，实际 $result")
    }

    private fun finding(result: Resolution<List<ConstraintFinding>>, id: String): ConstraintFinding =
        valueOf(result).first { it.constraintId == id }

    @Test
    fun `R1_对声明拓扑给六条PASS且规则id对descriptors`() {
        val result = DeclaredConstraintEngine.evaluate(input())
        val findings = valueOf(result)
        println("FIXTURE=constraint-clean topology=DeclaredTopologyGraph shape=Sphere frame=1point " +
            "threshold=all-rules-pass fixture-side=accept distance=0")
        println("OUTPUT=$result")

        assertEquals("规则表恰好六条", 6, DeclaredConstraintEngine.descriptors.size)
        assertEquals(
            DeclaredConstraintEngine.descriptors.map { it.id },
            findings.map { it.constraintId },
        )
        assertTrue("descriptor 字段不许为空", DeclaredConstraintEngine.descriptors.all {
            it.id.isNotBlank() && it.description.isNotBlank()
        })
        assertTrue("干净输入应全部 PASS：$findings", findings.all { it.level == ValidationLevel.PASS })
        assertEquals("拓扑：无自环（挂接13/邻接7/迁移2）", finding(result, "topology.self_loop").detail)
        assertEquals("拓扑：端点均在登记节点内（节点14）", finding(result, "topology.endpoints").detail)
        assertTrue(finding(result, "frame.resolution").detail.contains("part:pelvis -> part:glans"))
    }

    @Test
    fun `R1_未观测采样点只记WARN_不升INVALID`() {
        val frame = FrameResolution("part:pelvis", "part:glans", emptyList())
        val result = DeclaredConstraintEngine.evaluate(input(frame = frame))
        val findings = valueOf(result)
        println("FIXTURE=constraint-unobserved-samples frame=0point threshold=unobserved-warn " +
            "fixture-side=accept distance=0")
        println("OUTPUT=$result")

        val samples = finding(result, "frame.samples")
        assertEquals(ValidationLevel.WARN, samples.level)
        assertTrue(samples.detail.contains("未观测"))
        assertEquals(ValidationLevel.PASS, finding(result, "frame.resolution").level)
        assertEquals("只有未观测那一项是 WARN", 1, findings.count { it.level == ValidationLevel.WARN })
        assertEquals("未观测不许升 INVALID", 0, findings.count { it.level == ValidationLevel.INVALID })
    }

    @Test
    fun `R2_形体变换非正交或平移非有限判INVALID`() {
        val skewed = Rot3(Vec3(2.0, 0.0, 0.0), Vec3(0.0, 1.0, 0.0), Vec3(0.0, 0.0, 1.0))
        val badRotation = ShapePrimitive(Sphere(Vec3.ZERO, 1.0), Transform3(Vec3.ZERO, skewed))
        val rotatedResult = DeclaredConstraintEngine.evaluate(input(shapes = listOf(badRotation)))
        println("FIXTURE=constraint-bad-rotation rotation=ax(2,0,0) threshold=orthonormal fixture-side=reject distance=0")
        println("OUTPUT=$rotatedResult")
        assertEquals(ValidationLevel.INVALID, finding(rotatedResult, "shape.transform").level)
        assertTrue(finding(rotatedResult, "shape.transform").detail.contains("1 件"))
        assertEquals("其余规则照常评估", 6, valueOf(rotatedResult).size)

        val badOffset = ShapePrimitive(
            Sphere(Vec3.ZERO, 1.0),
            Transform3(Vec3(Double.NaN, 0.0, 0.0), Rot3.IDENTITY),
        )
        val offsetResult = DeclaredConstraintEngine.evaluate(input(shapes = listOf(badOffset)))
        println("OUTPUT=$offsetResult")
        assertEquals(ValidationLevel.INVALID, finding(offsetResult, "shape.transform").level)
    }

    @Test
    fun `R2_帧身份为空或采样点非有限判INVALID`() {
        val blankResult = DeclaredConstraintEngine.evaluate(
            input(frame = FrameResolution("", "part:glans", listOf(Vec3.ZERO))),
        )
        println("FIXTURE=constraint-blank-frame regionFrameId=blank threshold=identity-nonblank fixture-side=reject distance=0")
        println("OUTPUT=$blankResult")
        val blankFinding = finding(blankResult, "frame.resolution")
        assertEquals(ValidationLevel.INVALID, blankFinding.level)
        assertTrue(blankFinding.detail.contains("为空"))

        val nanResult = DeclaredConstraintEngine.evaluate(
            input(frame = FrameResolution("part:pelvis", "part:glans", listOf(Vec3(Double.NaN, 0.0, 0.0)))),
        )
        println("OUTPUT=$nanResult")
        val nanFinding = finding(nanResult, "frame.resolution")
        assertEquals(ValidationLevel.INVALID, nanFinding.level)
        assertTrue(nanFinding.detail.contains("非有限"))
    }

    @Test
    fun `R2_拓扑自环与重复边判INVALID`() {
        val base = DeclaredTopologyGraph.relations
        val root = RegionId("genital")
        val selfLoop = TopologyRelations(
            attachments = base.attachments + Attachment(root, root),
            adjacency = base.adjacency,
            transitions = base.transitions,
        )
        val loopResult = DeclaredConstraintEngine.evaluate(input(topology = selfLoop))
        println("FIXTURE=constraint-self-loop edge=genital->genital threshold=no-self-loop fixture-side=reject distance=0")
        println("OUTPUT=$loopResult")
        assertEquals(ValidationLevel.INVALID, finding(loopResult, "topology.self_loop").level)
        assertEquals(ValidationLevel.PASS, finding(loopResult, "topology.duplicate").level)

        val duplicateAdjacency = TopologyRelations(
            attachments = base.attachments,
            adjacency = base.adjacency + base.adjacency.first(),
            transitions = base.transitions,
        )
        val dupResult = DeclaredConstraintEngine.evaluate(input(topology = duplicateAdjacency))
        println("OUTPUT=$dupResult")
        assertEquals(ValidationLevel.INVALID, finding(dupResult, "topology.duplicate").level)
        assertEquals(ValidationLevel.PASS, finding(dupResult, "topology.self_loop").level)

        val duplicateTransition = TopologyRelations(
            attachments = base.attachments,
            adjacency = base.adjacency,
            transitions = base.transitions + base.transitions.first(),
        )
        val dupTransitionResult = DeclaredConstraintEngine.evaluate(input(topology = duplicateTransition))
        assertEquals(ValidationLevel.INVALID, finding(dupTransitionResult, "topology.duplicate").level)
    }

    @Test
    fun `R2_拓扑边端点不在登记节点内判INVALID`() {
        val partial = TopologyRelations(
            attachments = listOf(Attachment(RegionId("genital"), RegionId("radix"))),
            adjacency = listOf(Adjacency(RegionId("radix"), RegionId("ghost"))),
            transitions = emptyList(),
        )
        val result = DeclaredConstraintEngine.evaluate(input(topology = partial))
        println("FIXTURE=constraint-unknown-endpoint edge=radix->ghost nodes=[genital,radix] " +
            "threshold=endpoints-in-nodes fixture-side=reject distance=0")
        println("OUTPUT=$result")

        val endpoints = finding(result, "topology.endpoints")
        assertEquals(ValidationLevel.INVALID, endpoints.level)
        assertTrue(endpoints.detail.contains("1 个"))
        assertEquals(ValidationLevel.PASS, finding(result, "topology.self_loop").level)
        assertEquals(ValidationLevel.PASS, finding(result, "topology.duplicate").level)
    }

    @Test
    fun `R3_缺形体或缺拓扑absent不编默认结论`() {
        val noShapes = DeclaredConstraintEngine.evaluate(input(shapes = emptyList()))
        val shapesAbsent = absentOf(noShapes)
        println("FIXTURE=constraint-no-shapes shapes=[] fixture-side=reject distance=missing")
        println("OUTPUT=$noShapes")
        assertEquals("anatomy.constraint.shapes", shapesAbsent.subject)
        assertEquals(AbsenceReason.NOT_OBSERVED, shapesAbsent.reason)

        val noTopology = DeclaredConstraintEngine.evaluate(
            input(topology = TopologyRelations(emptyList(), emptyList(), emptyList())),
        )
        val topologyAbsent = absentOf(noTopology)
        println("FIXTURE=constraint-no-topology topology=[] fixture-side=reject distance=missing")
        println("OUTPUT=$noTopology")
        assertEquals("anatomy.constraint.topology", topologyAbsent.subject)
        assertEquals(AbsenceReason.NOT_OBSERVED, topologyAbsent.reason)
    }

    @Test
    fun `R3_约束引擎不重算几何碰撞_只复用校验谓词_源码闸带负例`() {
        val forbidden = listOf(
            "Gjk", "Epa", "support(", "Collision", "penetration", "distance",
            "state.geombase", "state.frame", "Map<", "?:",
        )
        fun violations(text: String): List<String> = forbidden.filter { text.contains(it) }
        val raw = SrcRoots.find(
            "src/main/java/com/example/zhengdao/baopu/state/anatomy/DeclaredConstraintEngine.kt",
        ).readText()
        val noBlock = raw.replace(Regex("/\\*[\\s\\S]*?\\*/"), " ")
        val code = noBlock.lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }
        listOf("vec3IsFinite", "isOrthonormal", "ValidationLevel.WARN", "ValidationLevel.INVALID").forEach {
            assertTrue("约束引擎须复用既有谓词/档位：$it", code.contains(it))
        }
        assertTrue("约束引擎不许重算几何/碰撞：${violations(code)}", violations(code).isEmpty())

        val bad = "val gap = Gjk.distance(a, b)\nval hit = shape.support(dir)\nval pen = Epa.penetration()\n"
        assertTrue(
            "负例：碰撞/支撑函数必须被咬住",
            violations(bad).containsAll(listOf("Gjk", "support(", "Epa", "penetration")),
        )
    }

    @Test
    fun `R2_不改918规则档位_三档闭集固定`() {
        assertEquals(
            listOf(ValidationLevel.PASS, ValidationLevel.WARN, ValidationLevel.INVALID),
            ValidationLevel.entries.toList(),
        )
    }
}
