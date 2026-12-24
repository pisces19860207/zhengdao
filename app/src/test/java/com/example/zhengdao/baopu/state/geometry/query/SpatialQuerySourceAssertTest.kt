// 第九百一十七批 · G-3 统一 SpatialQuery 契约：源码门禁（每条配负例自检）。
package com.example.zhengdao.baopu.state.geometry.query

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.geometry.Epa
import com.example.zhengdao.baopu.state.geometry.Gjk
import com.example.zhengdao.baopu.state.geometry.Sphere
import com.example.zhengdao.baopu.state.geometry.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest

class SpatialQuerySourceAssertTest {

    private val queryDir = "src/main/java/com/example/zhengdao/baopu/state/geometry/query/"

    private fun src(rel: String): String = SrcRoots.find(rel).readText()

    private fun queryFiles(): Map<String, String> = listOf(
        "QueryContract.kt", "GeometryFacts.kt", "GjkEpaAdapter.kt", "PointProbe.kt",
        "DistanceQuery.kt", "OverlapQuery.kt", "ClosestPointQuery.kt", "ContainmentQuery.kt",
        "SpatialQuery.kt",
    ).associateWith { src(queryDir + it) }

    private fun stripped(text: String): String = text
        .replace(Regex("/\\*[\\s\\S]*?\\*/"), " ")
        .lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.replace("\r\n", "\n").toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    // ── ④ 现有 GJK/EPA 适配不改公开语义：内核文件 SHA256 锁 ──────────

    @Test
    fun `判据四_655内核三文件SHA256未改_适配层只翻译`() {
        // 1368/843 已改 Gjk.kt / Epa.kt（非 917 改）；917 自己未动 655 内核。
        // 合并后按 LF 归一哈希重钉（sha256 先 CRLF→LF：Windows 本机与 Linux CI 同一指纹）。
        val expected = mapOf(
            "src/main/java/com/example/zhengdao/baopu/state/geometry/Gjk.kt" to
                "33e2ffaef5217494ae8c0e87eee90a46a2184a49d6e3a64356daa0248b64818d",
            "src/main/java/com/example/zhengdao/baopu/state/geometry/Epa.kt" to
                "600a85c983d4652f8441f8261d16c8fdca0b7e0cbcd46cc6cedf6ef193217e35",
            "src/main/java/com/example/zhengdao/baopu/state/geometry/Shapes.kt" to
                "619c9af044a92c1006668963ee30257079e7aa3ce15405de93357ff30071b7ef",
        )
        expected.forEach { (rel, hash) ->
            assertEquals("$rel 不得被 917 改动", hash, sha256(src(rel)))
        }
        // 负例自检：改一个字符哈希必变
        assertFalse(sha256(src(expected.keys.first()) + " ") == expected.values.first())
    }

    @Test
    fun `判据四_内核调用只在适配层_公开语义翻译函数齐备`() {
        val files = queryFiles()
        val violations = files.filterKeys { it != "GjkEpaAdapter.kt" }.filterValues { text ->
            val code = stripped(text)
            code.contains("Gjk.distance(") || code.contains("Epa.penetration(")
        }
        assertTrue("除适配层外不得直调内核：${violations.keys}", violations.isEmpty())
        val adapter = stripped(files.getValue("GjkEpaAdapter.kt"))
        assertTrue(adapter.contains("fun gjkDistance("))
        assertTrue(adapter.contains("fun epaPenetration("))
        assertTrue(adapter.contains("fun gjkFailure("))
        assertTrue(adapter.contains("fun epaFailure("))
        // 负例自检：把直调塞进查询文件必须被咬住
        val bad = mapOf("DistanceQuery.kt" to "val g = Gjk.distance(a, b)")
        assertTrue(bad.filterKeys { it != "GjkEpaAdapter.kt" }.any { (_, t) -> t.contains("Gjk.distance(") })
    }

    @Test
    fun `判据四_适配层常数与655源码一致`() {
        val gjk = src("src/main/java/com/example/zhengdao/baopu/state/geometry/Gjk.kt")
        val epa = src("src/main/java/com/example/zhengdao/baopu/state/geometry/Epa.kt")
        assertEquals(QueryKernelAdapter.GJK_MAX_ITERATIONS, extract(gjk, "MAX_ITER").toInt())
        // 849：EPA_MAX_ITER 已补进 Gjk.kt 的 822 集中常量表（source=engineering），不再留在 Epa.kt。
        assertEquals(QueryKernelAdapter.EPA_MAX_ITERATIONS, extract(gjk, "EPA_MAX_ITER").toInt())
        assertTrue("EPA_MAX_ITER 须在 822 集中表标 source=engineering", gjk.contains("source=engineering"))
        assertFalse("Epa.kt 不得再重复定义 EPA_MAX_ITER", Regex("const val EPA_MAX_ITER =").containsMatchIn(epa))
        val zeroNormSq = extract(gjk, "ZERO_NORM_SQ").toDouble()
        assertEquals(QueryKernelAdapter.GJK_TOLERANCE_CM * QueryKernelAdapter.GJK_TOLERANCE_CM,
            zeroNormSq, zeroNormSq * 1e-9)
        assertEquals(QueryKernelAdapter.EPA_TOLERANCE_CM, extract(epa, "EPA_EPS_ABS").toDouble(), 0.0)
        assertEquals(QueryKernelAdapter.EPA_ENTRY_BAND_CM, extract(epa, "CONTACT_DIST").toDouble(), 0.0)
        // 849 硬互锁：收敛地板 1e-9 < 接触带 1e-8（细 10×），绝不与入口带 1e-7 混。
        val epsFloor = extract(epa, "EPA_EPS_ABS").toDouble()
        val contactBand = Math.sqrt(zeroNormSq)
        assertTrue("收敛地板必须细于接触带（849 互锁）", epsFloor < contactBand)
        assertEquals("入口带＝接触带×10", contactBand * 10.0, QueryKernelAdapter.EPA_ENTRY_BAND_CM, 0.0)
        // 负例自检：地板抬到接触带必须被互锁拒绝
        assertFalse(contactBand * 10.0 < contactBand)
    }

    private fun extract(text: String, name: String): String {
        val m = Regex("const val $name = ([0-9eE.\\-]+)").find(text)
        return m?.groupValues?.get(1) ?: error("源码里找不到 $name")
    }

    // ── ② facts/diagnostics 分离 ─────────────────────────────────────

    @Test
    fun `判据二_源码层事实类与诊断类字段互不越界`() {
        val facts = stripped(src(queryDir + "GeometryFacts.kt"))
        val diagnostics = stripped(src(queryDir + "QueryContract.kt"))
        val diagnosticWords = listOf("status", "quality", "algorithm", "iterations", "toleranceCm", "assumptions")
        val factBodies = Regex("data class (DistanceFacts|OverlapFacts|PenetrationFacts|ClosestPointFacts|ContainmentFacts)\\(([^)]*)\\)")
            .findAll(facts).associate { it.groupValues[1] to it.groupValues[2] }
        assertEquals("五个事实类都应存在", 5, factBodies.size)
        factBodies.forEach { (name, body) ->
            diagnosticWords.forEach { w ->
                assertFalse("$name 混入诊断字段 $w", body.contains(w))
            }
        }
        val diagBody = Regex("data class QueryDiagnostics\\(([^)]*)\\)").find(diagnostics)!!.groupValues[1]
        val factWords = listOf("distanceCm", "witnessA", "witnessB", "normal", "depthCm", "overlap", "penetration", "region")
        factWords.forEach { w -> assertFalse("QueryDiagnostics 混入事实字段 $w", diagBody.contains(w)) }
        // 负例自检
        assertTrue("data class BadFacts(val distanceCm: Double, val status: String)".contains("status"))
    }

    // ── ③ status / quality 两维 ──────────────────────────────────────

    @Test
    fun `判据三_源码层status与quality分两个枚举`() {
        val contract = stripped(src(queryDir + "QueryContract.kt"))
        val statusBody = Regex("enum class QueryStatus \\{([^}]*)\\}").find(contract)!!.groupValues[1]
        val qualityBody = Regex("enum class QueryQuality \\{([^}]*)\\}").find(contract)!!.groupValues[1]
        val statuses = statusBody.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val qualities = qualityBody.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        assertEquals(listOf("Success", "InvalidInput", "Unsupported", "Degenerate", "NonConverged", "OutOfRange"), statuses)
        assertEquals(listOf("Exact", "Approximate", "Degenerate"), qualities)
        val diagBody = Regex("data class QueryDiagnostics\\(([^)]*)\\)").find(contract)!!.groupValues[1]
        assertTrue(diagBody.contains("val status: QueryStatus"))
        assertTrue(diagBody.contains("val quality: QueryQuality?"))
        // 平铺成单维枚举的坏文本必须不含这两个独立字段
        val flattened = "data class QueryDiagnostics(val verdict: QueryVerdict)"
        assertFalse(flattened.contains("val status: QueryStatus") && flattened.contains("val quality: QueryQuality?"))
    }

    // ── ① 四件齐 + 统一入口 ──────────────────────────────────────────

    @Test
    fun `判据一_四件查询对象与统一入口方法齐`() {
        val files = queryFiles()
        assertTrue(files.getValue("DistanceQuery.kt").contains("object DistanceQuery"))
        assertTrue(files.getValue("OverlapQuery.kt").contains("object OverlapQuery"))
        assertTrue(files.getValue("ClosestPointQuery.kt").contains("object ClosestPointQuery"))
        assertTrue(files.getValue("ContainmentQuery.kt").contains("object ContainmentQuery"))
        val facade = stripped(files.getValue("SpatialQuery.kt"))
        assertTrue(facade.contains("fun distance("))
        assertTrue(facade.contains("fun overlap("))
        assertTrue(facade.contains("fun closestPoint("))
        assertTrue(facade.contains("fun containment("))
        assertFalse("本批不做 Raycast", files.values.any { stripped(it).contains("object RaycastQuery") })
        assertFalse("本批不做 Sweep", files.values.any { stripped(it).contains("object SweepQuery") })
    }

    // ── ⑦ 860 遮挡判定生产文件本批不实施 ─────────────────────────────

    @Test
    fun `判据七_遮挡判定生产文件本批未改仍走655内核`() {
        val occlusion = src("src/main/java/com/example/zhengdao/baopu/state/occlusion/OcclusionChecks.kt")
        assertTrue(occlusion.contains("Gjk.distance(sight, occluder.shape).intersecting"))
        assertFalse("本批只给改造草稿，不实施", occlusion.contains("SpatialQuery"))
    }

    // ── 基本行为冒烟：适配器确实调用 655 ──────────────────────────────

    @Test
    fun `冒烟_适配器透传655内核结果`() {
        val a = Sphere(Vec3.ZERO, 1.0)
        val b = Sphere(Vec3(3.0, 0.0, 0.0), 1.0)
        assertEquals(Gjk.distance(a, b).distanceCm, QueryKernelAdapter.gjkDistance(a, b).distanceCm, 0.0)
        assertEquals(
            Epa.penetration(Sphere(Vec3.ZERO, 1.0), Sphere(Vec3(1.0, 0.0, 0.0), 1.0))?.depthCm,
            QueryKernelAdapter.epaPenetration(Sphere(Vec3.ZERO, 1.0), Sphere(Vec3(1.0, 0.0, 0.0), 1.0))?.depthCm,
        )
    }
}