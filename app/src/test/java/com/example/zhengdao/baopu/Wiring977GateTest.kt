package com.example.zhengdao.baopu

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 977 零消费接线 · 源码门禁。
 *
 * 两件事，各自钉死：
 * - **W1**：五处设施各有一个**生产**调用点（扫 `src/main`，天然排除 `app/src/test`——
 *   测试里调用不算接通，F1/V2 就红在这条）。
 * - **W3**：被接设施的语义锚点一个都没动（只加调用点，不改设施内部）。
 */
class Wiring977GateTest {

    private val root = File("src/main/java/com/example/zhengdao")

    /** 剥掉整行注释后再扫——避免「注释里提了一句」被当成调用点。 */
    private fun code(rel: String): String =
        File(root, rel).readLines(Charsets.UTF_8)
            .filterNot {
                val t = it.trimStart()
                t.startsWith("//") || t.startsWith("*") || t.startsWith("/*")
            }
            .joinToString("\n")

    private fun count(hay: String, needle: String): Int = hay.split(needle).size - 1

    // ── W1：五处各一个生产调用点 ──────────────────────────────────────
    @Test
    fun `W1_一处_契约入效开单口`() {
        val s = code("baopu/agent/PlanController.kt")
        assertEquals("契约入效必须调 buildOffer 恰好一处", 1, count(s, "TaskGrantWire.buildOffer("))
        assertEquals("契约入效必须调 openGrant 恰好一处", 1, count(s, "TaskGrantWire.openGrant("))
    }

    @Test
    fun `W1_二处_run收尾撤授权`() {
        assertEquals(
            "RunEngine 里 confirmFlow.endRun 恰好一处（唯一收口 settle）",
            1,
            count(code("baopu/agent/RunEngine.kt"), "confirmFlow.endRun("),
        )
    }

    @Test
    fun `W1_三处_工具结果回灌硬闸`() {
        val s = code("baopu/agent/GuardPipeline.kt")
        assertTrue(
            "GuardPipeline 必须引用内核 8k 常量（此前零消费）",
            s.contains("BaopuKernel.Tools.TOOL_RESULT_MAX_CHARS"),
        )
    }

    @Test
    fun `W1_四处_轮末环读数写点`() {
        val s = code("baopu/agent/RunEngine.kt")
        assertTrue(
            "RunEngine 必须调 LoopReadingsLedger.append（此前只有测试调用）",
            s.contains("LoopReadingsLedger.append("),
        )
    }

    @Test
    fun `W1_五处_预算决策读数`() {
        assertTrue(
            "RunEngine 必须调 TokenBudget.degradationNote（R3 度量真路径）",
            code("baopu/agent/RunEngine.kt").contains("TokenBudget.degradationNote("),
        )
    }

    // ── W3：被接设施语义锚点一个没动 ─────────────────────────────────
    @Test
    fun `W3_设施语义未改`() {
        assertTrue("buildOffer 签名还在", code("baopu/authz/TaskGrantWire.kt").contains("fun buildOffer("))
        assertTrue("openGrant 签名还在", code("baopu/authz/TaskGrantWire.kt").contains("fun openGrant("))
        assertTrue(
            "endRun 转发原样",
            code("baopu/agent/ConfirmFlow.kt").contains("fun endRun(sessionId: Long) = ConfirmGrants.endRun(sessionId)"),
        )
        assertTrue(
            "8k 常量值没动",
            code("baopu/kernel/BaopuKernel.kt").contains("const val TOOL_RESULT_MAX_CHARS = 8 * 1024"),
        )
        assertTrue("append 签名还在", code("baopu/loops/LoopReadingsLedger.kt").contains("fun append("))
        assertTrue(
            "降级执行仍默认关",
            code("baopu/ContextBudget.kt").contains("const val ENGAGED_BY_DEFAULT = false"),
        )
        assertTrue(
            "execute 默认参数原样",
            code("baopu/ContextBudget.kt")
                .contains("fun execute(plan: DegradationPlan, engaged: Boolean = ENGAGED_BY_DEFAULT): List<BudgetStep>"),
        )
    }
}
