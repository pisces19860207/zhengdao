// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 978 批 · 批 C（Completion 硬闸）行为测试：#14 验收可拦 + #15 显式收工。
// F1（红样例仍放行⇒RED）、F2（无证据也 done⇒RED）在这里机器钉住。
package com.example.zhengdao.baopu.harness

import com.example.zhengdao.baopu.kernel.BaopuKernel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HarnessCompletionTest {

    // ── #14 三层验收可拦 ────────────────────────────────────────────────

    @Test
    fun `红档条数线来自kernel`() {
        assertEquals(BaopuKernel.Harness.ACCEPT_RED_LIMIT, AcceptanceGate.RED_LIMIT)
        assertEquals(1, AcceptanceGate.RED_LIMIT)
    }

    @Test
    fun `三态映射_PASS绿_FAIL红_UNVERIFIABLE黄`() {
        assertEquals(AcceptanceTier.GREEN, AcceptanceGate.fromContract("PASS"))
        assertEquals(AcceptanceTier.RED, AcceptanceGate.fromContract("FAIL"))
        assertEquals(AcceptanceTier.YELLOW, AcceptanceGate.fromContract("UNVERIFIABLE"))
        assertEquals(AcceptanceTier.GREEN, AcceptanceGate.fromContract(null))
    }

    @Test
    fun `F1_红样例必须拦_只报不拦则红`() {
        val layers = listOf(
            AcceptanceLayer("产物闸", AcceptanceGate.fromArtifacts(1)),
            AcceptanceLayer("契约", AcceptanceGate.fromContract("FAIL")),
            AcceptanceLayer("回答自检", AcceptanceGate.fromAnswer(0)),
        )
        val verdict = AcceptanceGate.judge(layers)
        assertEquals("红样例总档必须红", AcceptanceTier.RED, verdict.tier)
        assertTrue("H2：红样例必须拦（mustStop）", verdict.mustStop)
        assertTrue("必须点名拦在哪层", AcceptanceGate.stopNotice(verdict).contains("产物闸"))
    }

    @Test
    fun `黄绿不拦_开关关时红也不拦`() {
        val yellow = AcceptanceGate.judge(listOf(AcceptanceLayer("回答", AcceptanceTier.YELLOW)))
        assertEquals(AcceptanceTier.YELLOW, yellow.tier)
        assertFalse("黄只报不拦", yellow.mustStop)
        val green = AcceptanceGate.judge(listOf(AcceptanceLayer("产物", AcceptanceTier.GREEN)))
        assertFalse(green.mustStop)
        val redOff = AcceptanceGate.judge(
            listOf(AcceptanceLayer("契约", AcceptanceTier.RED)),
            enabled = false,
        )
        assertFalse("开关关 ⇒ 退回旧行为（只报不拦）", redOff.mustStop)
    }

    // ── #15 显式收工需证据 ──────────────────────────────────────────────

    @Test
    fun `证据线下限来自kernel`() {
        assertEquals(BaopuKernel.Harness.DONE_MIN_EVIDENCE, DoneJudge.MIN_EVIDENCE)
        assertEquals(1, DoneJudge.MIN_EVIDENCE)
    }

    @Test
    fun `F2_无证据不得done_并说明缺什么`() {
        val verdict = DoneJudge.judge(DoneEvidence(false, false, false))
        assertTrue("H3：无证据必须不 done", verdict is DoneVerdict.NotDone)
        val missing = (verdict as DoneVerdict.NotDone).missing
        assertEquals("三条缺口全列", 3, missing.size)
        assertTrue("缺验收行要说清", missing.any { it.contains("验收结论行") })
        assertTrue("缺回答要说清", missing.any { it.contains("回答") })
        assertTrue("不 done 要给人话", DoneJudge.notice(verdict)!!.contains("还不能算完成"))
    }

    @Test
    fun `有一条实证据且验收放行才done`() {
        assertEquals(DoneVerdict.Done, DoneJudge.judge(DoneEvidence(true, true, true)))
        // 纯问答轮没有契约验收行：只有回答正文也算一条实证据（否则每轮纯问答都被拦）。
        assertEquals(DoneVerdict.Done, DoneJudge.judge(DoneEvidence(false, true, true)))
        val redBlocked = DoneJudge.judge(DoneEvidence(true, true, false))
        assertTrue("验收有红档不 done", redBlocked is DoneVerdict.NotDone)
        val belowMin = DoneJudge.judge(DoneEvidence(false, true, true), minEvidence = 3)
        assertTrue("证据条数不到线不 done", belowMin is DoneVerdict.NotDone)
    }

    @Test
    fun `done开关可关`() {
        assertEquals(DoneVerdict.Disabled, DoneJudge.judge(DoneEvidence(false, false, false), enabled = false))
    }
}
