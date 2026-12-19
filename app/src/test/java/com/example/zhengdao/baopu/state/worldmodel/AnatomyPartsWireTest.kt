// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百二十七批 · 918 余两件（ShapeAdapter / ConstraintEngine）接门面与推演引擎：
// 源码闸（门面只转发、出口真调实现、不进八阶段）＋ 行为同结果 ＋ 八阶段不回退。
package com.example.zhengdao.baopu.state.worldmodel

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.anatomy.ANATOMY_REGION_CATALOG_VERSION
import com.example.zhengdao.baopu.state.anatomy.ANATOMY_SCHEMA_VERSION
import com.example.zhengdao.baopu.state.anatomy.AdmittedParameters
import com.example.zhengdao.baopu.state.anatomy.Capability
import com.example.zhengdao.baopu.state.anatomy.ConstraintFinding
import com.example.zhengdao.baopu.state.anatomy.ConstraintInput
import com.example.zhengdao.baopu.state.anatomy.DeclaredConstraintEngine
import com.example.zhengdao.baopu.state.anatomy.DeclaredShapeAdapter
import com.example.zhengdao.baopu.state.anatomy.FrameResolution
import com.example.zhengdao.baopu.state.anatomy.PERINEAL_EXTENSION_SLOT
import com.example.zhengdao.baopu.state.anatomy.ParameterConsumer
import com.example.zhengdao.baopu.state.anatomy.ParameterDeclaration
import com.example.zhengdao.baopu.state.anatomy.RegionId
import com.example.zhengdao.baopu.state.anatomy.RegionSpec
import com.example.zhengdao.baopu.state.anatomy.RegionType
import com.example.zhengdao.baopu.state.anatomy.Resolution
import com.example.zhengdao.baopu.state.anatomy.ShapePrimitive
import com.example.zhengdao.baopu.state.anatomy.ValidationLevel
import com.example.zhengdao.baopu.state.geometry.Sphere
import com.example.zhengdao.baopu.state.geometry.Vec3
import com.example.zhengdao.baopu.state.simulate.SceneState
import com.example.zhengdao.baopu.state.simulate.SimBeat
import com.example.zhengdao.baopu.state.simulate.SimRun
import com.example.zhengdao.baopu.state.simulate.SimStep
import com.example.zhengdao.baopu.worldmodel.WorldModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal class AnatomyPartsWireTest {

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun stripped(text: String): String {
        val noBlock = text.replace(Regex("/\\*[\\s\\S]*?\\*/"), " ")
        return noBlock.lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }
    }

    private fun admittedSphere(): AdmittedParameters {
        val declaration = ParameterDeclaration("shape.sphere", setOf(ParameterConsumer.GEOMETRY_KERNEL_QUERY))
        val spec = when (
            val declared = RegionSpec.declare(
                ANATOMY_SCHEMA_VERSION,
                ANATOMY_REGION_CATALOG_VERSION,
                RegionId("torso"),
                RegionType("torso"),
                emptyList(),
                setOf(Capability.SHAPE),
                listOf(declaration),
                listOf(PERINEAL_EXTENSION_SLOT),
            )
        ) {
            is Resolution.Present -> declared.value
            is Resolution.Absent -> throw AssertionError("spec 声明失败：$declared")
        }
        val resolved = spec.resolveParameters(mapOf("shape.sphere" to "1,2,3,4"))
        return when (resolved) {
            is Resolution.Present -> resolved.value
            is Resolution.Absent -> throw AssertionError("参数准入失败：$resolved")
        }
    }

    private fun shapesOf(result: Resolution<List<ShapePrimitive>>): List<ShapePrimitive> =
        when (result) {
            is Resolution.Present -> result.value
            is Resolution.Absent -> throw AssertionError("期望 Present，实际 $result")
        }

    private fun findingsOf(result: Resolution<List<ConstraintFinding>>): List<ConstraintFinding> =
        when (result) {
            is Resolution.Present -> result.value
            is Resolution.Absent -> throw AssertionError("期望 Present，实际 $result")
        }

    @Test
    fun `R2_门面anatomyShape与anatomyConstraints口只转发SimStep_不自己调实现`() {
        val raw = source("src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt")
        val code = stripped(raw)
        assertTrue(
            "门面须有 anatomyShape 口",
            code.contains("fun anatomyShape(parameters: AdmittedParameters): Resolution<List<ShapePrimitive>>"),
        )
        assertTrue("anatomyShape 口须转 SimStep.anatomyShape", code.contains("SimStep.anatomyShape(parameters)"))
        assertTrue(
            "门面须有 anatomyConstraints 口",
            code.contains("fun anatomyConstraints(input: ConstraintInput): Resolution<List<ConstraintFinding>>"),
        )
        assertTrue(
            "anatomyConstraints 口须转 SimStep.anatomyConstraints",
            code.contains("SimStep.anatomyConstraints(input)"),
        )
        assertFalse("门面不许直调 ShapeAdapter 实现", code.contains("DeclaredShapeAdapter"))
        assertFalse("门面不许直调 ConstraintEngine 实现", code.contains("DeclaredConstraintEngine"))
        assertTrue("门面登记须写 file:行", raw.contains("state/simulate/SimStep.kt:anatomyShape"))
        assertTrue("门面登记须写 file:行", raw.contains("state/simulate/SimStep.kt:anatomyConstraints"))

        val bad = "internal object WorldModel {\n" +
            "    fun anatomyShape(parameters: AdmittedParameters) = DeclaredShapeAdapter.adapt(parameters)\n" +
            "    fun anatomyConstraints(input: ConstraintInput) = DeclaredConstraintEngine.evaluate(input)\n" +
            "}"
        assertFalse("负例：绕过 SimStep 必须被咬住", bad.contains("SimStep.anatomyShape(parameters)"))
        assertFalse("负例：绕过 SimStep 必须被咬住", bad.contains("SimStep.anatomyConstraints(input)"))
        assertTrue("负例确含绕过痕迹", bad.contains("DeclaredShapeAdapter") && bad.contains("DeclaredConstraintEngine"))
    }

    @Test
    fun `R2_SimStep两口真调实现且注明不进八阶段`() {
        val raw = source("src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt")
        val code = stripped(raw)
        assertTrue(code.contains("fun anatomyShape(parameters: AdmittedParameters)"))
        assertTrue("出口须真调 DeclaredShapeAdapter.adapt", code.contains("DeclaredShapeAdapter.adapt(parameters)"))
        assertTrue(code.contains("fun anatomyConstraints(input: ConstraintInput)"))
        assertTrue(
            "出口须真调 DeclaredConstraintEngine.evaluate",
            code.contains("DeclaredConstraintEngine.evaluate(input)"),
        )
        val at = raw.indexOf("fun anatomyShape(")
        assertTrue("找不到 anatomyShape 出口", at >= 0)
        val segment = raw.substring(at, minOf(raw.length, at + 1400))
        assertTrue("只读出口须注明不进八阶段", segment.contains("不进八阶段"))
    }

    @Test
    fun `R1_门面推演与直调同一结果_两件链路走通`() {
        val params = admittedSphere()
        val viaFacade = WorldModel.anatomyShape(params)
        val viaStep = SimStep.anatomyShape(params)
        val direct = DeclaredShapeAdapter.adapt(params)
        println("FIXTURE=anatomy-shape-wire params=[shape.sphere=1,2,3,4] fixture-side=accept distance=0")
        println("OUTPUT=$viaFacade")
        assertEquals("门面与直调同一结果", direct, viaFacade)
        assertEquals("SimStep 与直调同一结果", direct, viaStep)

        val shapes = shapesOf(viaFacade)
        assertEquals(1, shapes.size)
        assertEquals(Sphere(Vec3(1.0, 2.0, 3.0), 4.0), shapes.first().shape)

        val input = ConstraintInput(
            shapes = shapes,
            frame = FrameResolution("part:pelvis", "part:glans", listOf(Vec3(1.0, 2.0, 3.0))),
            topology = WorldModel.anatomy(),
        )
        val findingsResult = WorldModel.anatomyConstraints(input)
        println("OUTPUT=$findingsResult")
        assertEquals("门面与直调同一结果", DeclaredConstraintEngine.evaluate(input), findingsResult)
        assertEquals("SimStep 与直调同一结果", SimStep.anatomyConstraints(input), findingsResult)
        val findings = findingsOf(findingsResult)
        assertEquals("完整链路（ShapeAdapter→ConstraintEngine←TopologyGraph）六条规则", 6, findings.size)
        assertTrue("干净链路应全 PASS：$findings", findings.all { it.level == ValidationLevel.PASS })
    }

    @Test
    fun `R3_接线不回退八阶段_一拍仍落九条stage`() {
        val run = WorldModel.simulate(SceneState.start(), listOf(SimBeat()))
        assertTrue(run is SimRun.Done)
        val done = run as SimRun.Done
        assertEquals("八阶段 + 收口 = 9 条 stage，接线不许多落一条", 9, done.trace.steps.single().stages.size)
    }
}
