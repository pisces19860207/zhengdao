// 第九百一十七批 · G-3 统一 SpatialQuery 契约：行为测试。
package com.example.zhengdao.baopu.state.geometry.query

import com.example.zhengdao.baopu.state.geometry.Box
import com.example.zhengdao.baopu.state.geometry.Capsule
import com.example.zhengdao.baopu.state.geometry.ConvexShape
import com.example.zhengdao.baopu.state.geometry.Epa
import com.example.zhengdao.baopu.state.geometry.Gjk
import com.example.zhengdao.baopu.state.geometry.GjkResult
import com.example.zhengdao.baopu.state.geometry.Sphere
import com.example.zhengdao.baopu.state.geometry.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpatialQueryContractTest {

    private fun assertClose(expected: Double, actual: Double, tol: Double = 1e-6) {
        assertEquals("期望 $expected，实际 $actual", expected, actual, tol)
    }

    private fun assertVecClose(expected: Vec3, actual: Vec3?, tol: Double = 1e-6) {
        assertNotNull("向量不应为 null", actual)
        assertClose(expected.x, actual!!.x, tol)
        assertClose(expected.y, actual.y, tol)
        assertClose(expected.z, actual.z, tol)
    }

    // ── ① 四件齐 ──────────────────────────────────────────────────────

    @Test
    fun `判据一_四件查询都经统一入口返回事实与诊断`() {
        val a = Sphere(Vec3.ZERO, 1.0)
        val b = Sphere(Vec3(4.0, 0.0, 0.0), 1.0)
        val d = SpatialQuery.distance(a, b)
        val o = SpatialQuery.overlap(a, b)
        val c = SpatialQuery.closestPoint(a, Vec3(5.0, 0.0, 0.0))
        val n = SpatialQuery.containment(a, Vec3.ZERO)
        listOf(
            d.diagnostics to d.hasConclusion,
            o.diagnostics to o.hasConclusion,
            c.diagnostics to c.hasConclusion,
            n.diagnostics to n.hasConclusion,
        ).forEach { (diag, ok) ->
            assertTrue("四件都应可结论：$diag", ok)
            assertEquals(QueryStatus.Success, diag.status)
            assertTrue(diag.algorithm.isNotBlank())
            assertTrue(diag.assumptions.isNotEmpty())
            assertTrue(diag.toleranceCm!! > 0.0)
        }
        assertEquals(DistanceQuery.ALGORITHM, d.diagnostics.algorithm)
        assertEquals(OverlapQuery.ALGORITHM, o.diagnostics.algorithm)
        assertEquals(ClosestPointQuery.ALGORITHM, c.diagnostics.algorithm)
        assertEquals(ContainmentQuery.ALGORITHM, n.diagnostics.algorithm)
    }

    // ── ② facts / diagnostics 分离 ─────────────────────────────────────

    @Test
    fun `判据二_事实类不含诊断字段_诊断类不含事实字段`() {
        // `$stable` 是 Compose 编译器插的合成字段，不是业务字段（同 EvalFeedChainTest/TriggerRowCodecGuardTest 先例，按名字前缀排掉）。
        fun fieldNames(k: Class<*>) = k.declaredFields
            .filterNot { it.isSynthetic || it.name.startsWith("$") }
            .map { it.name }
            .toSet()
        val factFields = mapOf(
            "DistanceFacts" to fieldNames(DistanceFacts::class.java),
            "OverlapFacts" to fieldNames(OverlapFacts::class.java),
            "PenetrationFacts" to fieldNames(PenetrationFacts::class.java),
            "ClosestPointFacts" to fieldNames(ClosestPointFacts::class.java),
            "ContainmentFacts" to fieldNames(ContainmentFacts::class.java),
        )
        assertEquals(setOf("distanceCm", "witnessA", "witnessB", "normal"), factFields["DistanceFacts"])
        assertEquals(setOf("overlap", "penetration"), factFields["OverlapFacts"])
        assertEquals(setOf("depthCm", "normal"), factFields["PenetrationFacts"])
        assertEquals(setOf("point", "distanceCm"), factFields["ClosestPointFacts"])
        assertEquals(setOf("region"), factFields["ContainmentFacts"])
        val diagFields = fieldNames(QueryDiagnostics::class.java)
        assertEquals(
            setOf("status", "quality", "algorithm", "iterations", "toleranceCm", "assumptions"),
            diagFields,
        )
        val diag = QueryDiagnostics::class.java
        assertFalse("诊断类不得有 distanceCm", diagFields.contains("distanceCm"))
        assertFalse("诊断类不得有 witnessA", diagFields.contains("witnessA"))
        assertFalse("诊断类不得有 normal", diagFields.contains("normal"))
        assertFalse("诊断类不得有 point", diagFields.contains("point"))
    }

    // ── ③ status 与 quality 两维 ───────────────────────────────────────

    @Test
    fun `判据三_status与quality是两个独立枚举维度`() {
        assertEquals(
            listOf("Success", "InvalidInput", "Unsupported", "Degenerate", "NonConverged", "OutOfRange"),
            QueryStatus.entries.map { it.name },
        )
        assertEquals(listOf("Exact", "Approximate", "Degenerate"), QueryQuality.entries.map { it.name })
        val q = QueryDiagnostics::class.java
        assertEquals(QueryStatus::class.java, q.getDeclaredField("status").type)
        assertEquals(QueryQuality::class.java, q.getDeclaredField("quality").type)
        assertTrue(QueryStatus::class.java != QueryQuality::class.java)
    }

    // ── ⑤ 语义一致性：相交构型 ────────────────────────────────────────

    @Test
    fun `判据五_相交构型_overlap为真且距离0且双侧status为Success`() {
        val a = Sphere(Vec3.ZERO, 1.0)
        val b = Sphere(Vec3(1.0, 0.0, 0.0), 1.0)
        val overlap = SpatialQuery.overlap(a, b)
        val distance = SpatialQuery.distance(a, b)
        assertEquals("overlap diag=${overlap.diagnostics}", QueryStatus.Success, overlap.diagnostics.status)
        assertTrue("overlap 布尔必须来自 OverlapQuery 事实", overlap.facts!!.overlap)
        val pen = overlap.facts!!.penetration
        assertNotNull("相交且 EPA 有效时应给穿透档", pen)
        assertClose(1.0, pen!!.depthCm, 1e-4)
        // 球面 EPA 常见 96 轮收口：655 语义仍 Success，质量按迭代上限降 Approximate
        assertEquals(QueryQuality.Approximate, overlap.diagnostics.quality)
        assertEquals(QueryStatus.Success, distance.diagnostics.status)
        assertClose(0.0, distance.facts!!.distanceCm, 0.0)
        assertNull("相交/接触时无分离法向", distance.facts!!.normal)
        // 不许靠 0 猜：必须读 OverlapQuery 的布尔，而不是距离字段
        assertTrue(overlap.facts!!.overlap)
        // 与既有 655 内核语义一致（适配层只翻译，不改语义）
        val gjk = Gjk.distance(a, b)
        assertTrue(gjk.intersecting)
        assertEquals(0.0, gjk.distanceCm, 0.0)
        assertNotNull(Epa.penetration(a, b))
    }

    @Test
    fun `判据五_接触构型_仍靠overlap布尔与status判定_无穿透档`() {
        val a = Sphere(Vec3.ZERO, 1.0)
        val b = Sphere(Vec3(2.0, 0.0, 0.0), 1.0)
        val overlap = SpatialQuery.overlap(a, b)
        val distance = SpatialQuery.distance(a, b)
        assertEquals(QueryStatus.Success, overlap.diagnostics.status)
        assertTrue("接触在 655 接触带内一律报相交", overlap.facts!!.overlap)
        assertNull("接触无有效穿透体", overlap.facts!!.penetration)
        assertEquals(QueryStatus.Success, distance.diagnostics.status)
        assertEquals(0.0, distance.facts!!.distanceCm, 0.0)
        assertNull(distance.facts!!.normal)
    }

    @Test
    fun `判据五_分离构型_法向固定A到B且双见证点在两表面`() {
        val a = Sphere(Vec3.ZERO, 1.0)
        val b = Sphere(Vec3(4.0, 0.0, 0.0), 1.0)
        val d = SpatialQuery.distance(a, b)
        assertEquals(QueryStatus.Success, d.diagnostics.status)
        assertEquals(QueryQuality.Exact, d.diagnostics.quality)
        assertClose(2.0, d.facts!!.distanceCm)
        assertVecClose(Vec3(1.0, 0.0, 0.0), d.facts!!.witnessA!!.point)
        assertVecClose(Vec3(3.0, 0.0, 0.0), d.facts!!.witnessB!!.point)
        assertVecClose(Vec3(1.0, 0.0, 0.0), d.facts!!.normal)
        // 反转 A/B ⇒ 法向反号（A→B 语义随参数顺序）
        val reversed = SpatialQuery.distance(b, a)
        assertVecClose(Vec3(-1.0, 0.0, 0.0), reversed.facts!!.normal)
        val o = SpatialQuery.overlap(a, b)
        assertEquals(QueryStatus.Success, o.diagnostics.status)
        assertFalse(o.facts!!.overlap)
        assertNull(o.facts!!.penetration)
    }

    // ── ⑥ 退化构型 ────────────────────────────────────────────────────

    @Test
    fun `判据六_退化构型_quality为Degenerate且status非Success且不发布事实`() {
        val degenerate = Sphere(Vec3.ZERO, 0.0)
        val healthy = Sphere(Vec3(3.0, 0.0, 0.0), 1.0)
        val distance = SpatialQuery.distance(degenerate, healthy)
        val overlap = SpatialQuery.overlap(degenerate, healthy)
        val closest = SpatialQuery.closestPoint(degenerate, Vec3(5.0, 0.0, 0.0))
        val containment = SpatialQuery.containment(degenerate, Vec3.ZERO)
        listOf(distance, overlap, closest, containment).forEach { result ->
            assertEquals(QueryStatus.Degenerate, result.diagnostics.status)
            assertEquals(QueryQuality.Degenerate, result.diagnostics.quality)
            assertTrue("退化不得冒充 Success", result.diagnostics.status != QueryStatus.Success)
            assertNull("退化时不发布数值事实", result.facts)
            assertFalse(result.hasConclusion)
        }
        // 同心等球（655 既有退化口径）
        val twins = SpatialQuery.distance(Sphere(Vec3.ZERO, 1.0), Sphere(Vec3.ZERO, 1.0))
        assertEquals(QueryStatus.Degenerate, twins.diagnostics.status)
        assertEquals(QueryQuality.Degenerate, twins.diagnostics.quality)
        assertNull(twins.facts)
    }

    // ── 其他状态翻译 ──────────────────────────────────────────────────

    @Test
    fun `状态翻译_InvalidInput与OutOfRange与Unsupported`() {
        val a = Sphere(Vec3.ZERO, 1.0)
        val nanPoint = Vec3(Double.NaN, 0.0, 0.0)
        val invalid = SpatialQuery.closestPoint(a, nanPoint)
        assertEquals(QueryStatus.InvalidInput, invalid.diagnostics.status)
        assertNull(invalid.diagnostics.quality)
        assertNull(invalid.facts)
        val invalidContain = SpatialQuery.containment(a, nanPoint)
        assertEquals(QueryStatus.InvalidInput, invalidContain.diagnostics.status)

        val huge = Sphere(Vec3.ZERO, 1e6)
        val outOfRange = SpatialQuery.distance(a, huge)
        assertEquals(QueryStatus.OutOfRange, outOfRange.diagnostics.status)
        assertNull(outOfRange.facts)

        val badShape = object : ConvexShape {
            override fun support(dir: Vec3): Vec3 = Vec3(Double.NaN, 0.0, 0.0)
        }
        val unsupported = SpatialQuery.distance(a, badShape)
        assertEquals(QueryStatus.Unsupported, unsupported.diagnostics.status)
        assertNull(unsupported.facts)
    }

    @Test
    fun `状态翻译_迭代到上限按655语义保Success但质量降Approximate_NonConverged不得带数值`() {
        val capped = GjkResult(
            distanceCm = 0.5, witnessA = Vec3.ZERO, witnessB = Vec3(0.5, 0.0, 0.0),
            iterations = QueryKernelAdapter.GJK_MAX_ITERATIONS, intersecting = false,
        )
        assertNull("655 迭代上限仍按既有语义出读数，不改 Success", QueryKernelAdapter.gjkFailure(capped, DistanceQuery.ALGORITHM))
        assertEquals(
            QueryQuality.Approximate,
            QueryKernelAdapter.qualityFor(capped.iterations, QueryKernelAdapter.GJK_MAX_ITERATIONS),
        )
        assertEquals(QueryQuality.Exact, QueryKernelAdapter.qualityFor(1, QueryKernelAdapter.GJK_MAX_ITERATIONS))
        // NonConverged 是合同里的失败状态：只允许 facts=null，禁止把未收敛表达成数值
        val nonConverged = QueryDiagnostics(
            QueryStatus.NonConverged, null, "future-solver", 64, 1e-8, listOf("未收敛不发布数值"),
        )
        val refused = SpatialQueryResult<DistanceFacts>(null, nonConverged)
        assertFalse(refused.hasConclusion)
        var threw = false
        try {
            SpatialQueryResult(DistanceFacts(0.5, null, null, null), nonConverged)
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("非 Success 带事实必须被构造期守卫拒绝", threw)
        var threw2 = false
        try {
            SpatialQueryResult<DistanceFacts>(
                null,
                QueryDiagnostics(QueryStatus.Success, QueryQuality.Exact, "x", 1, 1e-8, listOf("x")),
            )
        } catch (e: IllegalArgumentException) {
            threw2 = true
        }
        assertTrue("Success 不带事实必须被拒绝", threw2)
    }

    // ── ClosestPoint / Containment 行为 ───────────────────────────────

    @Test
    fun `最近点_点在球外返回球面最近点_点在球内或边界返回点本身`() {
        val ball = Sphere(Vec3.ZERO, 2.0)
        val outside = SpatialQuery.closestPoint(ball, Vec3(5.0, 0.0, 0.0))
        assertEquals(QueryStatus.Success, outside.diagnostics.status)
        assertVecClose(Vec3(2.0, 0.0, 0.0), outside.facts!!.point.point, 1e-4)
        assertClose(3.0, outside.facts!!.distanceCm, 1e-4)
        val inside = SpatialQuery.closestPoint(ball, Vec3(1.0, 0.0, 0.0))
        assertVecClose(Vec3(1.0, 0.0, 0.0), inside.facts!!.point.point)
        assertClose(0.0, inside.facts!!.distanceCm)
        val boundary = SpatialQuery.closestPoint(ball, Vec3(2.0, 0.0, 0.0))
        assertVecClose(Vec3(2.0, 0.0, 0.0), boundary.facts!!.point.point, 1e-4)
        assertClose(0.0, boundary.facts!!.distanceCm, 1e-4)
    }

    @Test
    fun `包容_球的内外边界三态`() {
        val ball = Sphere(Vec3.ZERO, 2.0)
        val inside = SpatialQuery.containment(ball, Vec3(0.5, 0.0, 0.0))
        val boundary = SpatialQuery.containment(ball, Vec3(2.0, 0.0, 0.0))
        val outside = SpatialQuery.containment(ball, Vec3(3.0, 0.0, 0.0))
        assertNotNull("inside diag=${inside.diagnostics}", inside.facts)
        assertEquals(ContainmentRegion.INSIDE, inside.facts!!.region)
        assertEquals(ContainmentRegion.BOUNDARY, boundary.facts!!.region)
        assertEquals(ContainmentRegion.OUTSIDE, outside.facts!!.region)
        listOf(inside, boundary, outside).forEach {
            assertEquals(QueryStatus.Success, it.diagnostics.status)
            assertTrue("质量档必须在 Exact/Approximate 内",
                it.diagnostics.quality == QueryQuality.Exact || it.diagnostics.quality == QueryQuality.Approximate)
        }
        assertEquals(QueryQuality.Exact, outside.diagnostics.quality)
        assertEquals(QueryQuality.Approximate, inside.diagnostics.quality)
        val box = Box(Vec3.ZERO, Vec3(1.0, 1.0, 1.0))
        assertEquals(ContainmentRegion.INSIDE, SpatialQuery.containment(box, Vec3.ZERO).facts!!.region)
        assertEquals(ContainmentRegion.OUTSIDE, SpatialQuery.containment(box, Vec3(2.0, 0.0, 0.0)).facts!!.region)
    }

    // ── ⑦ 消费方接口草稿（860 遮挡判定改造示例，不实施）────────────────

    @Test
    fun `消费方草稿_遮挡判定只认overlap事实与Success诊断`() {
        val eye = Vec3(-5.0, 0.0, 0.0)
        val sample = Vec3(5.0, 0.0, 0.0)
        val sight = Capsule(a = eye, b = sample, radius = 0.05)
        val blocker = Box(Vec3.ZERO, Vec3(1.0, 1.0, 1.0))
        val clear = Box(Vec3(0.0, 5.0, 0.0), Vec3(1.0, 1.0, 1.0))
        val degenerate = Box(Vec3.ZERO, Vec3(1.0, 0.0, 1.0))
        assertTrue(draftSightBlocked(sight, blocker))
        assertFalse(draftSightBlocked(sight, clear))
        assertFalse("退化挡体拒绝结论（fail-closed 不判挡）", draftSightBlocked(sight, degenerate))
    }

    /** 860 OcclusionChecks.sightBlocked 的改造草稿（只演示消费方式，未改生产文件）。 */
    private fun draftSightBlocked(sight: Capsule, occluder: ConvexShape): Boolean {
        val result = SpatialQuery.overlap(sight, occluder)
        val facts = result.facts
        return result.diagnostics.status == QueryStatus.Success &&
            result.diagnostics.quality != QueryQuality.Degenerate &&
            facts != null && facts.overlap
    }
}