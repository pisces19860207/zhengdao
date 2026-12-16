// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一百二百八十六批 · 执行锚判据（R1–R6）。
// 每条判据都带负例：把正确实现换成 `executedAt` 缺失／锚后移／永远可执行／
// 结果未知误标未执行，同一判据必须红。只有正例的判据等于没有判据（730/905 教训）。
// 源码读取统一归一换行为 \n，避免 Windows 工作树 CRLF 让字符串锚静默失配。
package com.example.zhengdao.baopu.agent

import com.example.zhengdao.ContentAnchor
import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.PendingRow
import com.example.zhengdao.baopu.PendingStore
import com.example.zhengdao.testkit.TempSandboxPool
import java.util.concurrent.Executors
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExecutedAnchorTest {
    @After
    fun zdCleanSandboxes() = TempSandboxPool.clean()

    private fun src(rel: String): String =
        SrcRoots.find("src/main/java/$rel").readText().replace("\r\n", "\n")

    private fun row(executedAt: Long? = null, verifiedAt: Long? = null) = PendingRow(
        tool = "probe_write",
        argsJson = "{\"path\":\"t.txt\"}",
        at = 1_700_000_000_000L,
        executedAt = executedAt,
        verifiedAt = verifiedAt,
    )

    // ── 判据本体（纯函数，正例与负例共用同一份）────────────────────────

    /** R1：数据层锚点齐全（字段 + 落锚 SQL + 迁移版本）。 */
    private fun anchorViolations(code: String): List<String> {
        val bad = ArrayList<String>()
        if ("val executedAt: Long?" !in code) bad += "R1 缺 executedAt 字段"
        if ("val verifiedAt: Long?" !in code) bad += "R1 缺 verifiedAt 字段"
        if ("pending_executed_at = ?" !in code) bad += "R1 缺落执行锚 SQL"
        if ("const val VERSION = 28" !in code) bad += "R1 缺 v27 迁移版本（v28 现行）"
        return bad
    }

    /** R2：执行锚必须在执行之前、核对锚必须在执行之后（两条恢复路径各查一遍）。 */
    private fun orderViolations(code: String): List<String> {
        val bad = ArrayList<String>()
        // 起点锚**不含 `{`**：从锚之后找第一个 `{`。恢复路径的 `fun restoredExecute(`
        // 参数表没有默认值 lambda，其后第一个 `{` 就是函数体（不会误吃参数表）。
        // 不能用「marker 左侧最近的 `{`」——恢复路径开头的闸门 `if (...) {}` 会顶替函数体。
        val sites = listOf(
            "在线批准" to "            true ->",
            "恢复批准" to "    fun restoredExecute(",
        )
        for ((name, marker) in sites) {
            val block = blockAfter(code, marker)
            val mark = block.indexOf("onMarkExecuted(")
            val exec = block.indexOf("pipeline.executeApproved(")
            val verify = block.indexOf("onMarkVerified(")
            if (mark < 0) bad += "$name 缺执行前锚"
            if (exec < 0) bad += "$name 缺执行调用"
            if (mark >= 0 && exec >= 0 && mark > exec) bad += "$name 锚写在执行之后（F1）"
            if (verify >= 0 && exec >= 0 && verify < exec) bad += "$name 核对锚写在执行之前"
        }
        return bad
    }

    /** 取 marker **之后**的第一个 `{` 所在代码块，再配平 `{}`（跳过普通字符串）。 */
    private fun blockAfter(code: String, marker: String): String {
        val at = code.indexOf(marker)
        check(at >= 0) { "夹具前提不成立：找不到 $marker" }
        val open = code.indexOf('{', at + marker.length)
        check(open >= 0) { "夹具前提不成立：$marker 右侧无代码块" }
        var depth = 0
        var inStr = false
        var escaped = false
        for (i in open until code.length) {
            val c = code[i]
            if (inStr) {
                if (escaped) escaped = false
                else if (c == '\\') escaped = true
                else if (c == '"') inStr = false
                continue
            }
            when (c) {
                '"' -> inStr = true
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return code.substring(open, i + 1)
                }
            }
        }
        error("夹具前提不成立：$marker 所在代码块未配平")
    }

    /** R3：已执行（不管结果已知否）都不许恢复到「可执行」。 */
    private fun noRedoViolations(shouldExecute: (PendingRow?) -> Boolean): List<String> {
        val bad = ArrayList<String>()
        if (!shouldExecute(row())) bad += "未执行的卡应可恢复执行"
        if (shouldExecute(row(executedAt = 1L))) bad += "F2 崩溃残留被判成可重做"
        if (shouldExecute(row(executedAt = 1L, verifiedAt = 2L))) bad += "已核对被判成可重做"
        return bad
    }

    /** R4：三态必须互不相同。 */
    private fun threeStateViolations(stateOf: (PendingRow) -> ExecState): List<String> {
        val bad = ArrayList<String>()
        if (stateOf(row()) != ExecState.NOT_EXECUTED) bad += "未执行标错"
        if (stateOf(row(executedAt = 1L)) != ExecState.EXECUTED_UNKNOWN) bad += "F3 结果未知被标成未执行"
        if (stateOf(row(executedAt = 1L, verifiedAt = 2L)) != ExecState.EXECUTED_VERIFIED) bad += "已核对标错"
        return bad
    }

    // ── R1 ──────────────────────────────────────────────────────────

    @Test
    fun `R1_执行锚存在_正例过删字段负例红`() {
        val db = src("com/example/zhengdao/baopu/BaopuDb.kt")
        assertTrue("R1 正例须过：${anchorViolations(db)}", anchorViolations(db).isEmpty())
        val mutated = db.replace("val executedAt: Long? = null,", "")
        assertTrue("R1 负例（删掉执行锚字段）必须红", anchorViolations(mutated).isNotEmpty())
    }

    // ── R2 ──────────────────────────────────────────────────────────

    @Test
    fun `R2_锚在执行前写_正例过锚后移负例红`() {
        val flow = src("com/example/zhengdao/baopu/agent/ConfirmFlow.kt")
        assertTrue("R2 正例须过：${orderViolations(flow)}", orderViolations(flow).isEmpty())
        // F1：两条路径都把执行锚整行挪到执行之后 ⇒ 两处都必须红。
        // 缩进两档：在线批准在 when 分支里（16 空格），恢复批准在函数体里（8 空格）。
        val a16 = "                onMarkExecuted(sessionId, RealClock.nowMillis())\n"
        val a8 = "        onMarkExecuted(sessionId, RealClock.nowMillis())\n"
        var mutated = flow
        for ((anchor, spaces) in listOf(a16 to "                ", a8 to "        ")) {
            mutated = mutated.replace(
                "$anchor${spaces}val result = pipeline.executeApproved",
                "${spaces}val result = pipeline.executeApproved",
            ).replace(
                "${spaces}store.clear(sessionId)",
                "$anchor${spaces}store.clear(sessionId)",
            )
        }
        val bad = orderViolations(mutated)
        assertTrue("F1 在线批准锚后移必须红（实得 $bad）", bad.any { "在线批准 锚写在执行之后" in it })
        assertTrue("F1 恢复批准锚后移必须红（实得 $bad）", bad.any { "恢复批准 锚写在执行之后" in it })
    }

    // ── R3 / F2 ─────────────────────────────────────────────────────

    @Test
    fun `R3_不重做判据_正例过恒真负例红`() {
        assertTrue(
            "R3 正例须过：${noRedoViolations(ExecutedAnchor::shouldExecute)}",
            noRedoViolations(ExecutedAnchor::shouldExecute).isEmpty(),
        )
        assertTrue("F2 负例（永远可执行）必须红", noRedoViolations { true }.isNotEmpty())
    }

    @Test
    fun `R3_执行中途崩溃_重启后不重复执行且看得出执行过`() = runBlocking {
        val root = TempSandboxPool.create("baopu-1286-crash")
        var executions = 0
        val reg = ToolRegistry().apply {
            register(
                ToolSpec(
                    name = "probe_write",
                    description = "记录执行次数的探针（不写盘，专测重做）",
                    inputSchema = jsonObjectOf(
                        "type" to "object",
                        "properties" to jsonObjectOf("path" to jsonObjectOf("type" to "string")),
                        "required" to jsonArrayOf("path"),
                    ),
                    permission = ToolPermission.CONFIRM,
                ) { _ ->
                    executions++
                    ToolOutcome.Ok("探针真的执行了")
                },
            )
        }
        val store = object : PendingStore {
            var remaining: PendingRow? = row(executedAt = 1_700_000_000_001L)
            var clears = 0
            override fun clear(sessionId: Long) {
                clears++
                remaining = null
            }
            override fun load(sessionId: Long): PendingRow? = remaining
        }
        val flow = ConfirmFlow(
            pipeline = GuardPipeline(reg, { root }, { null }, ToolRunner(Executors.newSingleThreadExecutor())),
            store = store,
        )
        val result = flow.restoredExecute(1L, store.remaining!!) { _, _ -> null }

        assertEquals("F2 崩溃残留 ⇒ 探针零执行（不重做）", 0, executions)
        assertEquals("不重做也不偷偷清库（留痕可查）", 0, store.clears)
        assertTrue("返回 Failed 明示跳过", result is GuardPipeline.Result.Failed)
        assertTrue(
            "跳过消息里能看出它执行过",
            (result as GuardPipeline.Result.Failed).error.contains("已执行"),
        )
    }

    // ── R4 / F3 ─────────────────────────────────────────────────────

    @Test
    fun `R4_三态可区分_正例过误标负例红`() {
        assertTrue(
            "R4 正例须过：${threeStateViolations(ExecutedAnchor::stateOf)}",
            threeStateViolations(ExecutedAnchor::stateOf).isEmpty(),
        )
        assertTrue(
            "F3 负例（结果未知误标未执行）必须红",
            threeStateViolations { r ->
                if (r.verifiedAt != null) ExecState.EXECUTED_VERIFIED else ExecState.NOT_EXECUTED
            }.isNotEmpty(),
        )
    }

    // ── R5：批准／撤销语义一处没改 ───────────────────────────────────

    @Test
    fun `R5_批准与撤销语义未改_原锚仍唯一命中`() {
        val flow = src("com/example/zhengdao/baopu/agent/ConfirmFlow.kt")
        assertTrue("批准完成锚唯一", ContentAnchor.violations(flow, "deferred?.complete(approved)").isEmpty())
        assertTrue("撤销锚唯一", ContentAnchor.violations(flow, "fun abandon() {").isEmpty())
        assertTrue(
            "高风险摁回锚唯一",
            ContentAnchor.violations(flow, "ConfirmRisk.isHighRisk(p.call.name)").isEmpty(),
        )
    }

    // ── R6：新增顶层声明全 internal，公开面零变化 ─────────────────────

    @Test
    fun `R6_新增顶层声明全internal_公开面零变化`() {
        val code = src("com/example/zhengdao/baopu/agent/ExecutedAnchor.kt")
        val topLevel = Regex("(?m)^(public\\s+)?(class|object|data class|enum class|sealed class|interface)\\b")
        val exposed = topLevel.findAll(code).map { it.value }.filterNot { it.startsWith("internal") }.toList()
        assertTrue("R6 公开面零变化：$exposed", exposed.isEmpty())
        assertTrue("R6 负例（public 顶层声明）必须红", topLevel.containsMatchIn("public class Foo"))
    }
}
