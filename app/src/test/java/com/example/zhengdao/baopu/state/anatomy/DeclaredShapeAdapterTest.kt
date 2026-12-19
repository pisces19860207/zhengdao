// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百二十七批 · 918 ShapeAdapter 实现测试：独立预期来自 918 语义与几何支撑函数，不拿实现常量自证。
package com.example.zhengdao.baopu.state.anatomy

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.geometry.Box
import com.example.zhengdao.baopu.state.geometry.Capsule
import com.example.zhengdao.baopu.state.geometry.ConvexHull
import com.example.zhengdao.baopu.state.geometry.Ellipsoid
import com.example.zhengdao.baopu.state.geometry.Sphere
import com.example.zhengdao.baopu.state.geometry.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal class DeclaredShapeAdapterTest {

    private fun admitted(vararg pairs: Pair<String, String>): AdmittedParameters {
        val declarations = pairs.map { (name, _) ->
            ParameterDeclaration(name, setOf(ParameterConsumer.GEOMETRY_KERNEL_QUERY))
        }
        val declared = RegionSpec.declare(
            ANATOMY_SCHEMA_VERSION,
            ANATOMY_REGION_CATALOG_VERSION,
            RegionId("torso"),
            RegionType("torso"),
            emptyList(),
            setOf(Capability.SHAPE),
            declarations,
            listOf(PERINEAL_EXTENSION_SLOT),
        )
        val spec = when (declared) {
            is Resolution.Present -> declared.value
            is Resolution.Absent -> throw AssertionError("spec 声明失败：$declared")
        }
        val resolved = spec.resolveParameters(pairs.toMap())
        return when (resolved) {
            is Resolution.Present -> resolved.value
            is Resolution.Absent -> throw AssertionError("参数准入失败：$resolved")
        }
    }

    private fun valueOf(result: Resolution<List<ShapePrimitive>>): List<ShapePrimitive> = when (result) {
        is Resolution.Present -> result.value
        is Resolution.Absent -> throw AssertionError("期望 Present，实际 $result")
    }

    private fun absentOf(result: Resolution<*>): Resolution.Absent = when (result) {
        is Resolution.Absent -> result
        is Resolution.Present -> throw AssertionError("期望 Absent，实际 $result")
    }

    private fun stripped(text: String): String {
        val noBlock = text.replace(Regex("/\\*[\\s\\S]*?\\*/"), " ")
        return noBlock.lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }
    }

    @Test
    fun `R1_五类形状逐类适配_输出单位位姿且忽略非形态参数`() {
        val params = admitted(
            "torso.provenance.reference" to "fixture-ref",
            "shape.sphere" to "1,2,3,4",
            "shape.capsule.ventral" to "0,0,0, 0,5,0, 1.5",
            "shape.box" to "-1,0,2,3,4,5",
            "shape.ellipsoid" to "0.5,0.5,0.5,2,3,4",
            "shape.hull" to "0,0,0,1,0,0,0,1,0,0,0,1",
        )
        val result = DeclaredShapeAdapter.adapt(params)
        val primitives = valueOf(result)
        println("FIXTURE=shape-adapter-five-kinds threshold=explicit-five-kinds fixture-side=accept distance=0")
        println("OUTPUT=$result")

        assertEquals("只适配 shape. 命名空间：五个形态参数，prov 参数被忽略", 5, primitives.size)
        assertEquals(Sphere(Vec3(1.0, 2.0, 3.0), 4.0), primitives[0].shape)
        assertEquals(Capsule(Vec3(0.0, 0.0, 0.0), Vec3(0.0, 5.0, 0.0), 1.5), primitives[1].shape)
        assertEquals(Box(Vec3(-1.0, 0.0, 2.0), Vec3(3.0, 4.0, 5.0)), primitives[2].shape)
        assertEquals(Ellipsoid(Vec3(0.5, 0.5, 0.5), Vec3(2.0, 3.0, 4.0)), primitives[3].shape)
        assertEquals(
            ConvexHull(
                listOf(
                    Vec3(0.0, 0.0, 0.0),
                    Vec3(1.0, 0.0, 0.0),
                    Vec3(0.0, 1.0, 0.0),
                    Vec3(0.0, 0.0, 1.0),
                ),
            ),
            primitives[4].shape,
        )
        assertTrue("适配层不做坐标：变换恒为单位位姿", primitives.all { it.transform == Transform3.IDENTITY })
    }

    @Test
    fun `R1_五类形体支撑函数按语义返回`() {
        val params = admitted(
            "shape.sphere" to "1,2,3,4",
            "shape.capsule" to "0,0,0,0,5,0,1.5",
            "shape.box" to "-1,0,2,3,4,5",
            "shape.ellipsoid" to "0.5,0.5,0.5,2,3,4",
            "shape.hull" to "0,0,0,1,0,0,0,1,0,0,0,1",
        )
        val shapes = valueOf(DeclaredShapeAdapter.adapt(params)).map { it.shape }
        println("FIXTURE=shape-adapter-support threshold=convex-support-semantics fixture-side=accept distance=0")

        assertEquals(Vec3(5.0, 2.0, 3.0), shapes[0].support(Vec3.UNIT_X))
        assertEquals(Vec3(0.0, 6.5, 0.0), shapes[1].support(Vec3.UNIT_Y))
        assertEquals("盒沿 +X：逐轴取半宽符号（零轴取正）", Vec3(2.0, 4.0, 7.0), shapes[2].support(Vec3.UNIT_X))
        assertEquals(Vec3(0.5, 0.5, 4.5), shapes[3].support(Vec3.UNIT_Z))
        assertEquals(Vec3(1.0, 0.0, 0.0), shapes[4].support(Vec3.UNIT_X))
    }

    @Test
    fun `R3_无形态参数absent不造空列表`() {
        val result = DeclaredShapeAdapter.adapt(admitted("torso.provenance.reference" to "fixture-ref"))
        val absent = absentOf(result)
        println("FIXTURE=shape-adapter-no-param params=[torso.provenance.reference] fixture-side=reject distance=0")
        println("OUTPUT=$result")

        assertEquals("anatomy.shape", absent.subject)
        assertEquals(AbsenceReason.NOT_OBSERVED, absent.reason)
    }

    @Test
    fun `R3_坏值负半径与个数不符一律absent不兜底`() {
        val badValues = listOf(
            Triple("shape.sphere", "1,2,3", AbsenceReason.NOT_OBSERVED),
            Triple("shape.sphere", "0,0,0,-1", AbsenceReason.NOT_OBSERVED),
            Triple("shape.sphere", "0,0,0,NaN", AbsenceReason.NOT_OBSERVED),
            Triple("shape.capsule", "0,0,0,0,5,0,abc", AbsenceReason.NOT_OBSERVED),
            Triple("shape.capsule", "0,0,0,0,5,0", AbsenceReason.NOT_OBSERVED),
            Triple("shape.box", "0,0,0,1,-2,3", AbsenceReason.NOT_OBSERVED),
            Triple("shape.ellipsoid", "0,0,0,1,2,-3", AbsenceReason.NOT_OBSERVED),
            Triple("shape.hull", "0,0,0,1,0,0,0,1", AbsenceReason.NOT_OBSERVED),
            Triple("shape.hull", "", AbsenceReason.NOT_OBSERVED),
            Triple("shape.torus", "0,0,0,1", AbsenceReason.UNDECLARED_PARAMETER),
            Triple("shape.sphere.", "0,0,0,1", AbsenceReason.UNDECLARED_PARAMETER),
        )
        for ((name, raw, expected) in badValues) {
            val result = DeclaredShapeAdapter.adapt(admitted(name to raw))
            val absent = absentOf(result)
            println("FIXTURE=shape-adapter-bad name=$name raw=$raw expected=$expected")
            println("OUTPUT=$result")
            assertEquals("坏值主体应是参数名", name, absent.subject)
            assertEquals("坏值原因：$name=$raw", expected, absent.reason)
        }
    }

    @Test
    fun `R2_918接口文件零改动_实现另落新文件`() {
        val shapeApi = SrcRoots.find(
            "src/main/java/com/example/zhengdao/baopu/state/anatomy/ShapeAdapter.kt",
        ).readText()
        val constraintApi = SrcRoots.find(
            "src/main/java/com/example/zhengdao/baopu/state/anatomy/ConstraintEngine.kt",
        ).readText()
        val shapeImpl = SrcRoots.find(
            "src/main/java/com/example/zhengdao/baopu/state/anatomy/DeclaredShapeAdapter.kt",
        ).readText()
        val constraintImpl = SrcRoots.find(
            "src/main/java/com/example/zhengdao/baopu/state/anatomy/DeclaredConstraintEngine.kt",
        ).readText()

        assertTrue(shapeApi.contains("internal interface ShapeAdapter"))
        assertTrue(shapeApi.contains("fun adapt(parameters: AdmittedParameters): Resolution<List<ShapePrimitive>>"))
        assertFalse("918 接口文件不得混入实现", shapeApi.contains("object DeclaredShapeAdapter"))
        assertTrue(constraintApi.contains("internal interface ConstraintEngine"))
        assertTrue(constraintApi.contains("fun evaluate(input: ConstraintInput): Resolution<List<ConstraintFinding>>"))
        assertFalse("918 接口文件不得混入实现", constraintApi.contains("object DeclaredConstraintEngine"))
        assertTrue(shapeImpl.contains("internal object DeclaredShapeAdapter : ShapeAdapter"))
        assertTrue(constraintImpl.contains("internal object DeclaredConstraintEngine : ConstraintEngine"))
    }

    @Test
    fun `R3_适配层不碰坐标拓扑约束_源码闸带负例`() {
        val forbidden = listOf(
            "FrameResolver", "TopologyGraph", "ConstraintEngine", "LocalTransform",
            "parentFromChild", "rotation", "offset", "state.frame", "state.geombase",
            "Map<", "?:",
        )
        fun violations(text: String): List<String> = forbidden.filter { text.contains(it) }
        val code = stripped(
            SrcRoots.find(
                "src/main/java/com/example/zhengdao/baopu/state/anatomy/DeclaredShapeAdapter.kt",
            ).readText(),
        )
        listOf(
            "state.geometry.Sphere", "state.geometry.Capsule", "state.geometry.Box",
            "state.geometry.Ellipsoid", "state.geometry.ConvexHull", "Transform3.IDENTITY",
        ).forEach { assertTrue("适配层须引用形状闭集：$it", code.contains(it)) }
        assertTrue("适配层不许碰坐标系/拓扑/约束：${violations(code)}", violations(code).isEmpty())

        val bad = "import com.example.zhengdao.baopu.state.anatomy.FrameResolver\n" +
            "val t = LocalTransform(Vec3.ZERO, Rot3.IDENTITY)\nval m: Map<String, String> = mapOf()\n"
        assertTrue("负例：坐标/拓扑/Map 原始读取必须被咬住", violations(bad).containsAll(
            listOf("FrameResolver", "LocalTransform", "Map<"),
        ))
    }
}
