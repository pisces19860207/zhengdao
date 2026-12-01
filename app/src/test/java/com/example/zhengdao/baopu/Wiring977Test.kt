package com.example.zhengdao.baopu

import com.example.zhengdao.baopu.agent.DataFence
import com.example.zhengdao.baopu.loops.AppendOutcome
import com.example.zhengdao.baopu.loops.Loop
import com.example.zhengdao.baopu.loops.LoopReadingRow
import com.example.zhengdao.baopu.loops.LoopReadingsLedger
import com.example.zhengdao.baopu.loops.SourceKind
import com.example.zhengdao.baopu.loops.Status
import com.example.zhengdao.baopu.loops.validate
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 977 零消费接线 · 行为可观察（W2）：每处接线后设施在真实输入下确实干活。
 *
 * ① buildOffer/openGrant 的行为由 `TaskGrantWireBehaviorTest`（开单/落账/撤销）既有覆盖；
 * ② endRun 的行为由 `ConfirmScopeFlowTest`/`ConfirmScopeTest` 既有覆盖。
 * 本文件补 ③④⑤ 三条此前没有"真喂一次"的行为证据。
 */
class Wiring977Test {

    private var tmp: java.io.File? = null

    @After
    fun cleanup() {
        tmp?.deleteRecursively()
    }

    @Test
    fun `三_工具结果超8k被截断并标注`() {
        val big = "x".repeat(9000)
        assertTrue(big.length > 8192)
        val wrapped = DataFence.wrap("read_file", 1_700_000_000_000L, big)
        assertTrue("超 8k 必须标注截断：$wrapped", wrapped.contains("已截断"))
        assertTrue("正文被压到上限内（不再把 9000 字原样回灌）", wrapped.length < big.length)
    }

    @Test
    fun `四_轮末PLAN行合法且能落盘`() {
        val ws = Files.createTempDirectory("wiring977").toFile()
        tmp = ws
        val row = LoopReadingRow(
            ts = 1_700_000_000_000L,
            sceneId = "run-977",
            loop = Loop.PLAN,
            status = Status.OK,
            reading = mapOf(
                "stepsLeft" to 297L,
                "stuckAt" to null,
                "stepRef" to 3L,
                "reason" to "轮末 步=3 工具=1 耗时=10ms 状态=DONE",
            ),
            source = SourceKind.TOOL,
            ref = "RunTrace:run-977",
        )
        assertEquals("行必须过八环白名单校验", emptyList<String>(), validate(row))
        val out = LoopReadingsLedger.append(ws, row)
        assertTrue("必须落盘成功：$out", out is AppendOutcome.Appended)
        val back = LoopReadingsLedger.read(LoopReadingsLedger.fileOf(ws))
        assertEquals("读回应有 1 行", 1, back.size)
        assertEquals(Loop.PLAN, back[0].loop)
    }

    @Test
    fun `五_预算决策读数含R3阶梯`() {
        val budget = BudgetTable.rows.first { it.providerId == "deepseek" }
        val note = TokenBudget.degradationNote(budget, 90_000)
        assertTrue("必须给出预算读数：$note", note.contains("输入 90000 tokens"))
        assertTrue("必须给出 R3 阶梯：$note", note.contains("R3 阶梯="))
        // 默认不降级：只度量，不 execute
        assertTrue(note.contains("默认关"))
    }
}
