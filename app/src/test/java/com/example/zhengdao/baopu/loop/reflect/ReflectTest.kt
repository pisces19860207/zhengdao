// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段B · 反思对账测试：
// 同一裁决回放两次结果一致；三行差量（取值/规则/时机）指到具体步骤与规则版本；无对象结论负例即红。
package com.example.zhengdao.baopu.loop.reflect

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal class ReflectTest {

    private val dirs = mutableListOf<File>()

    private fun ws(): File = Files.createTempDirectory("reflect-").toFile().also { dirs += it }

    @After
    fun cleanup() {
        dirs.forEach { runCatching { it.deleteRecursively() } }
    }

    private val v1 = RuleVersion("sim.judge", "v1")
    private val v2 = RuleVersion("sim.judge", "v2")

    private fun step(
        id: String = "step:value",
        used: RuleVersion = v1,
        inForce: RuleVersion = v1,
        valueUsed: String = "180",
        valueAtSource: String = "180",
        validFrom: Long = 100L,
        validTo: Long? = null,
        recordedTx: Long = 100L,
        decisionValid: Long = 150L,
        decisionTx: Long = 100L,
    ) = DecisionStep(id, used, inForce, valueUsed, valueAtSource, validFrom, validTo, recordedTx, decisionValid, decisionTx)

    private fun trace(vararg steps: DecisionStep) = DecisionTrace("decision-1", "CONFLICT", steps.toList())

    @Test
    fun `同一裁决回放两次结果一致且落回放账`() {
        val tr = trace(step())
        val a = ReflectReconciler.reconcile(tr)
        val b = ReflectReconciler.reconcile(tr)
        assertEquals(a, b)
        assertEquals(a.text(), b.text())
        assertEquals(3, a.lines.size)
        assertEquals(0, a.diffCount())
        assertTrue(ReflectionGate.violations(a).isEmpty())
        val root = ws()
        val r1 = (ReflectionService.replayAndRecord(root, tr, 1_000L) as ReplayRecordOutcome.Recorded).report
        val r2 = (ReflectionService.replayAndRecord(root, tr, 1_000L) as ReplayRecordOutcome.Recorded).report
        assertEquals(r1, r2)
        val stored = ReflectLedger(root).records()
        assertEquals(2, stored.size)
        assertEquals(r1.lines, stored.first().lines)
        assertEquals("verdict decision-1 replay deterministic", true, stored.all { it.decisionId == "decision-1" })
    }

    @Test
    fun `错在取值差量指到步骤与规则版本`() {
        val tr = trace(step(id = "step:extract-value", used = v2, inForce = v2, valueUsed = "180", valueAtSource = "176"))
        val r = ReflectReconciler.reconcile(tr)
        val line = r.lines[0]
        assertEquals(ReflectCategory.VALUE, line.category)
        assertTrue(line.hasDiff)
        assertEquals("step:extract-value", line.stepId)
        assertEquals("sim.judge@v2", line.rule.label())
        assertTrue(line.detail, line.detail.contains("step=step:extract-value"))
        assertTrue(line.detail, line.detail.contains("rule=sim.judge@v2"))
        assertTrue(line.detail, line.detail.contains("180") && line.detail.contains("176"))
        assertFalse(r.lines[1].hasDiff)
        assertFalse(r.lines[2].hasDiff)
        assertTrue(ReflectionGate.violations(r).isEmpty())
        assertTrue(r.lines[1].detail.contains("step=step:extract-value") && r.lines[1].detail.contains("rule=sim.judge@v2"))
    }

    @Test
    fun `错在规则差量指到所用与现行两个版本`() {
        val tr = trace(step(id = "step:judge-rule", used = v1, inForce = v2))
        val r = ReflectReconciler.reconcile(tr)
        val line = r.lines[1]
        assertEquals(ReflectCategory.RULE, line.category)
        assertTrue(line.hasDiff)
        assertEquals("step:judge-rule", line.stepId)
        assertTrue(line.detail, line.detail.contains("rule=sim.judge@v1"))
        assertTrue(line.detail, line.detail.contains("sim.judge@v2"))
        assertFalse(r.lines[0].hasDiff)
        assertFalse(r.lines[2].hasDiff)
        assertEquals(1, r.diffCount())
    }

    @Test
    fun `错在时机覆盖未来才知道与有效区间外两种`() {
        val lateTx = trace(step(id = "step:late-known", recordedTx = 500L, decisionTx = 400L))
        val r1 = ReflectReconciler.reconcile(lateTx)
        assertEquals(ReflectCategory.TIMING, r1.lines[2].category)
        assertTrue(r1.lines[2].hasDiff)
        assertEquals("step:late-known", r1.lines[2].stepId)
        assertTrue(r1.lines[2].detail, r1.lines[2].detail.contains("晚于裁决"))
        val outOfValid = trace(step(id = "step:out-of-valid", validFrom = 200L, decisionValid = 150L))
        val r2 = ReflectReconciler.reconcile(outOfValid)
        assertTrue(r2.lines[2].hasDiff)
        assertTrue(r2.lines[2].detail, r2.lines[2].detail.contains("step=step:out-of-valid"))
        assertTrue(r2.lines[2].detail, r2.lines[2].detail.contains("rule=sim.judge@v1"))
        val expired = trace(step(id = "step:expired", validFrom = 100L, validTo = 150L, decisionValid = 150L))
        assertTrue("validTo 开区间，到点即失效", ReflectReconciler.reconcile(expired).lines[2].hasDiff)
        assertEquals(1, r1.diffCount())
    }

    @Test
    fun `无对象结论负例即红且生成行指针齐全`() {
        val bad = ReflectionGate.violationsOfText("整体感觉不对")
        assertTrue(bad.contains(ReflectViolation.VAGUE_CONCLUSION))
        assertTrue(bad.contains(ReflectViolation.WRONG_LINE_COUNT))
        assertTrue(bad.contains(ReflectViolation.MISSING_STEP))
        assertTrue(bad.contains(ReflectViolation.MISSING_RULE_VERSION))
        assertFalse(ReflectionGate.acceptableLine("整体感觉不对"))
        val vagueLines = listOf(
            "错在取值｜有差量｜整体感觉不对",
            "错在规则｜无差量｜step=step:judge-rule｜rule=sim.judge@v1",
            "错在时机｜无差量｜step=step:judge-rule｜rule=sim.judge@v1",
        )
        val v = ReflectionGate.violations(vagueLines)
        assertTrue(v.contains(ReflectViolation.VAGUE_CONCLUSION))
        assertTrue(v.contains(ReflectViolation.MISSING_STEP))
        assertTrue(v.contains(ReflectViolation.MISSING_RULE_VERSION))
        val good = listOf(
            "错在取值｜无差量｜step=step:value｜rule=sim.judge@v1｜与真源一致",
            "错在规则｜无差量｜step=step:value｜rule=sim.judge@v1｜与规则一致",
            "错在时机｜无差量｜step=step:value｜rule=sim.judge@v1｜时点一致",
        )
        assertTrue(ReflectionGate.violations(good).isEmpty())
    }
}