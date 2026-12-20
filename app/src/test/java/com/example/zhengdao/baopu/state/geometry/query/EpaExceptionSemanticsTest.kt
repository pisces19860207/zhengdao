// 第一千四百二十三批 · 917 EPA 异常语义：四态分类 + 执行异常不落接触档。
package com.example.zhengdao.baopu.state.geometry.query

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.geometry.EpaResult
import com.example.zhengdao.baopu.state.geometry.KernelStatus
import com.example.zhengdao.baopu.state.geometry.Sphere
import com.example.zhengdao.baopu.state.geometry.Vec3
import com.example.zhengdao.baopu.worldmodel.SpatialQueryWiring
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EpaExceptionSemanticsTest {

    private fun epa(depth: Double, status: KernelStatus, reason: String? = null) = EpaResult(
        depthCm = depth,
        normal = Vec3.UNIT_Y,
        iterations = 4,
        status = status,
        reason = reason,
    )

    // ── R1：四态＋有效穿透各有枚举/结果，classify 各归其位 ─────────────

    @Test
    fun `R1_五态枚举齐备且result携带分类`() {
        assertEquals(
            listOf(
                "ValidPenetration", "NoValidPenetration", "Degenerate", "Unsupported", "ExecutionError",
            ),
            EpaOutcome.entries.map { it.name },
        )
        // 只有 NoValidPenetration 是几何接触；执行异常绝不冒充。
        assertTrue(EpaClassification(EpaOutcome.NoValidPenetration).isGeometricContact)
        assertFalse(EpaClassification(EpaOutcome.ExecutionError, "EPA 执行异常：X").isGeometricContact)
        assertFalse(EpaClassification(EpaOutcome.Degenerate).isGeometricContact)
        assertFalse(EpaClassification(EpaOutcome.Unsupported).isGeometricContact)
        assertFalse(EpaClassification(EpaOutcome.ValidPenetration).isGeometricContact)
    }

    @Test
    fun `R1_classify四种正常结果各自归类`() {
        // 正常返回无有效穿透体
        assertEquals(EpaOutcome.NoValidPenetration, QueryKernelAdapter.classify(null, null).outcome)
        assertEquals(
            EpaOutcome.NoValidPenetration,
            QueryKernelAdapter.classify(null, epa(0.0, KernelStatus.Success)).outcome,
        )
        // 退化
        assertEquals(
            EpaOutcome.Degenerate,
            QueryKernelAdapter.classify(null, epa(0.0, KernelStatus.Degenerate, "EPA 退化")).outcome,
        )
        // 不支持
        assertEquals(
            EpaOutcome.Unsupported,
            QueryKernelAdapter.classify(null, epa(Double.NaN, KernelStatus.Unsupported, "超域")).outcome,
        )
        // 有效穿透体
        assertEquals(
            EpaOutcome.ValidPenetration,
            QueryKernelAdapter.classify(null, epa(1.0, KernelStatus.Success)).outcome,
        )
    }

    @Test
    fun `R1_classify异常态优先于任何epa结果且保留原因`() {
        val thrown = AssertionError("boom")
        val verdict = QueryKernelAdapter.classify(thrown, epa(1.0, KernelStatus.Success))
        assertEquals(EpaOutcome.ExecutionError, verdict.outcome)
        assertTrue("故障原因必须保留", verdict.reason!!.contains("AssertionError"))
        assertFalse("异常态绝不标为几何接触", verdict.isGeometricContact)
    }

    // ── R2：抛异常路径不落到 Success 普通接触 ──────────────────────────

    @Test
    fun `R2_executionFailure是NonConverged且quality空_构造期拒事实`() {
        val gjk = com.example.zhengdao.baopu.state.geometry.Gjk.distance(
            Sphere(Vec3.ZERO, 1.0), Sphere(Vec3(1.0, 0.0, 0.0), 1.0),
        )
        val diag = QueryKernelAdapter.executionFailure("EPA 执行异常：OOM", OverlapQuery.ALGORITHM, gjk)
        assertEquals(QueryStatus.NonConverged, diag.status)
        assertNull("求解失败不得给质量档", diag.quality)
        assertTrue(diag.assumptions.any { it.contains("OOM") })
        // 非 Success 带事实必须被守卫拒绝
        var rejected = false
        try {
            SpatialQueryResult(OverlapFacts(true, null), diag)
        } catch (e: IllegalArgumentException) {
            rejected = true
        }
        assertTrue("求解失败不得发布 overlap 接触事实", rejected)
    }

    @Test
    fun `R2_异常注入路径经query不返回Success接触`() {
        // 走完整 SpatialQuery.overlap 链路：GJK 正常判相交，EPA 由注入点抛 Error（内核 catch Exception 抓不住的那类）。
        // 这正是原 runCatching{}.getOrNull() 会吞成 null → contactBand 的故障形态。
        val a = Sphere(Vec3.ZERO, 1.0)
        val b = Sphere(Vec3(1.0, 0.0, 0.0), 1.0)
        QueryKernelAdapter.epaForTest = { _, _ -> throw AssertionError("EPA 支撑面崩溃") }
        val result = try {
            SpatialQuery.overlap(a, b)
        } finally {
            QueryKernelAdapter.epaForTest = null
        }
        assertEquals("执行异常必须是 NonConverged，不得静默落 Success 接触档",
            QueryStatus.NonConverged, result.diagnostics.status)
        assertEquals("求解失败质量档为空", null, result.diagnostics.quality)
        assertNull("求解失败绝不发布 overlap 接触事实", result.facts)
        assertFalse(result.hasConclusion)
        assertTrue("故障原因须保留在诊断里",
            result.diagnostics.assumptions.any { it.contains("AssertionError") })
    }

    // ── R3：既有 Success 行为不回归 ─────────────────────────────────────

    @Test
    fun `R3_相交接触分离三构型仍Success且形态不变`() {
        val a = Sphere(Vec3.ZERO, 1.0)
        val penetrated = SpatialQuery.overlap(a, Sphere(Vec3(1.0, 0.0, 0.0), 1.0))
        assertEquals(QueryStatus.Success, penetrated.diagnostics.status)
        assertTrue(penetrated.facts!!.overlap)
        assertNotNull(penetrated.facts!!.penetration)

        val contact = SpatialQuery.overlap(a, Sphere(Vec3(2.0, 0.0, 0.0), 1.0))
        assertEquals(QueryStatus.Success, contact.diagnostics.status)
        assertTrue(contact.facts!!.overlap)
        assertNull(contact.facts!!.penetration)
        assertEquals(QueryQuality.Approximate, contact.diagnostics.quality)

        val separated = SpatialQuery.overlap(a, Sphere(Vec3(4.0, 0.0, 0.0), 1.0))
        assertEquals(QueryStatus.Success, separated.diagnostics.status)
        assertFalse(separated.facts!!.overlap)
        assertNull(separated.facts!!.penetration)
    }

    // ── 接线：门面可读 + 引擎可达 ────────────────────────────────────────

    @Test
    fun `接线_epaLine登记五态与失败映射且file行真实`() {
        val line = SpatialQueryWiring.epaLine()
        assertTrue(line.contains("executionError"))
        assertTrue(line.contains("executionFailureStatus=NonConverged"))
        assertTrue(line.contains("executionFailureFacts=none"))
        // file:行逐条指向真实符号行
        val cls = Regex("classify=GjkEpaAdapter\\.kt:(\\d+)").find(line)!!.groupValues[1].toInt()
        val enm = Regex("enum=QueryContract\\.kt:(\\d+)").find(line)!!.groupValues[1].toInt()
        val adapter = SrcRoots.find("src/main/java/com/example/zhengdao/baopu/state/geometry/query/GjkEpaAdapter.kt")
            .readText().lines()[cls - 1]
        val contract = SrcRoots.find("src/main/java/com/example/zhengdao/baopu/state/geometry/query/QueryContract.kt")
            .readText().lines()[enm - 1]
        assertTrue("classify 行应真指向 fun classify(，实际：$adapter", adapter.contains("fun classify("))
        assertTrue("enum 行应真指向 EpaOutcome，实际：$contract", contract.contains("enum class EpaOutcome"))
    }

    @Test
    fun `接线_overlapEpaLine接触态给Success_分离拒绝时不冒充`() {
        val a = Sphere(Vec3.ZERO, 1.0)
        val line = SpatialQueryWiring.overlapEpaLine(a, Sphere(Vec3(1.0, 0.0, 0.0), 1.0))
        assertTrue(line.contains("overlap=true"))
        assertTrue(line.contains("status=Success"))
        assertTrue(line.contains("penetration=true"))
    }
}
