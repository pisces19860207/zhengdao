// 第九百一十七批 · G-3 统一 SpatialQuery 契约：世界模型门面可读 + SimStep 可达。
package com.example.zhengdao.baopu.state.worldmodel

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.geometry.Sphere
import com.example.zhengdao.baopu.state.geometry.Vec3
import com.example.zhengdao.baopu.worldmodel.SpatialQueryWiring
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal class SpatialQueryWiringTest {

    private fun src(rel: String): String = SrcRoots.find(rel).readText()

    @Test
    fun `门面可读_WorldModel暴露spatial口并登记file行`() {
        val wm = src("src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt")
        assertTrue("WorldModel 须有 spatial 口", wm.contains("fun spatial(): String = SpatialQueryWiring.identityLine()"))
        assertTrue("须登记 SpatialQueryWiring file:行", wm.contains("worldmodel/SpatialQueryWiring.kt:19"))
        // 四个既有口仍只转发不动
        assertTrue(wm.contains("CalcEngine.evaluate(expression)"))
        assertTrue(wm.contains("ArtifactVerifier.check(root, touched)"))
        assertTrue(wm.contains("RehearsalRunner.run(plan, cacheRoot, env, availableBytes, stop)"))
        assertTrue(wm.contains("SimEngine.advance(initial, beats, maxSteps)"))
        val line = SpatialQueryWiring.identityLine()
        assertTrue(line.contains("queries=distance/overlap/closestPoint/containment"))
        assertTrue(line.contains("status=6"))
        assertTrue(line.contains("quality=3"))
        assertTrue(line.contains("unit=cm"))
    }

    @Test
    fun `SimStep可达_stagePose留痕且不改步序不改档`() {
        val step = src("src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt")
        assertTrue(step.contains("import com.example.zhengdao.baopu.worldmodel.SpatialQueryWiring"))
        assertTrue(step.contains("val spatialNote = SpatialQueryWiring.defaultLine()"))
        assertTrue(step.contains("note = coordNote + \"｜\" + spatialNote"))
        val poseStart = step.indexOf("private fun stagePose(")
        val poseEnd = step.indexOf("private fun gateLevel(")
        assertTrue("stagePose 应存在", poseStart >= 0 && poseEnd > poseStart)
        val poseBody = step.substring(poseStart, poseEnd)
        assertTrue("留痕必须在 stagePose 内", poseBody.contains("SpatialQueryWiring.defaultLine()"))
        assertTrue("留痕必须写进 StageTrace.note", poseBody.contains("note = coordNote + \"｜\" + spatialNote"))
        // 调度顺序不变（仍八段固定顺序）
        val names = listOf(
            "stageEnv(", "stageThermo(", "stageFluid(", "stagePose(",
            "stagePenile(", "stageSurface(", "stageCausal(", "stageCarry(",
        )
        val order = names.map { it to step.indexOf(it) }.filter { it.second >= 0 }
            .sortedBy { it.second }.map { it.first }
        assertEquals(names, order)
    }

    @Test
    fun `file行登记每条都指向真实行`() {
        val line = SpatialQueryWiring.defaultLine()
        val entries = Regex("(state/geometry/query/[A-Za-z]+\\.kt):(\\d+)").findAll(line).associate {
            it.groupValues[1] to it.groupValues[2].toInt()
        }
        assertEquals(4, entries.size)
        entries.forEach { (rel, lineNo) ->
            val text = src("src/main/java/com/example/zhengdao/baopu/$rel")
            val actual = text.lines()[lineNo - 1]
            assertTrue("$rel:$lineNo 应指向 fun query(，实际：$actual", actual.contains("fun query("))
        }
        assertTrue(line.contains("state/geometry/query/DistanceQuery.kt:"))
    }

    @Test
    fun `只读回显_成功给读数_退化拒绝不冒充数值`() {
        val a = Sphere(Vec3.ZERO, 1.0)
        val b = Sphere(Vec3(4.0, 0.0, 0.0), 1.0)
        val d = SpatialQueryWiring.distanceLine(a, b)
        assertTrue(d.contains("status=Success"))
        assertTrue(d.contains("quality=Exact"))
        assertTrue(d.contains("distanceCm="))
        val overlap = SpatialQueryWiring.overlapLine(a, b)
        assertTrue(overlap.contains("overlap=false"))
        assertTrue(overlap.contains("status=Success"))
        val deg = SpatialQueryWiring.distanceLine(Sphere(Vec3.ZERO, 0.0), b)
        assertTrue("退化必须拒绝回显数值", deg.contains("refused,status=Degenerate"))
        assertFalse(deg.contains("distanceCm="))
    }

    // ── 1423 · EPA 异常语义接线 ────────────────────────────────────────

    @Test
    fun `1423门面可读_WorldModel暴露spatialEpa口并登记file行`() {
        val wm = src("src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt")
        assertTrue(
            "WorldModel 须有 spatialEpa 口",
            wm.contains("fun spatialEpa(): String = SpatialQueryWiring.epaLine()"),
        )
        assertTrue("须登记 SpatialQueryWiring.epaLine file:行", wm.contains("worldmodel/SpatialQueryWiring.kt:62"))
        // 门面转发目标 epaLine 的内容由 SpatialQueryWiring 直接验收（见 EpaExceptionSemanticsTest）。
        val line = SpatialQueryWiring.epaLine()
        assertTrue(line.contains("executionFailureStatus=NonConverged"))
        assertTrue(line.contains("outcomes="))
    }

    @Test
    fun `1423SimStep可达_stagePose留痕epaNote且不改步序`() {
        val step = src("src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt")
        assertTrue(step.contains("val epaNote = SpatialQueryWiring.epaLine()"))
        assertTrue(step.contains("note = coordNote + \"｜\" + spatialNote + \"｜\" + pelvicNote + \"｜\" + epaNote"))
        val poseStart = step.indexOf("private fun stagePose(")
        val poseEnd = step.indexOf("private fun gateLevel(")
        val poseBody = step.substring(poseStart, poseEnd)
        assertTrue("epaNote 留痕必须在 stagePose 内", poseBody.contains("val epaNote = SpatialQueryWiring.epaLine()"))
        // 八段顺序不变
        val names = listOf(
            "stageEnv(", "stageThermo(", "stageFluid(", "stagePose(",
            "stagePenile(", "stageSurface(", "stageCausal(", "stageCarry(",
        )
        val order = names.map { it to step.indexOf(it) }.filter { it.second >= 0 }
            .sortedBy { it.second }.map { it.first }
        assertEquals(names, order)
    }
}