// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百一十批 · 910 判定表接 WorldModel 门面与推演引擎：源码闸（带负例自检）＋
// 行为同表 ＋ 八阶段不回退。用户 2026-12-17 定：门面可读 + SimStep 可达（至少一条 file:行）。
package com.example.zhengdao.baopu.state.worldmodel

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.erect.ErectionSource
import com.example.zhengdao.baopu.state.erect.HardnessState
import com.example.zhengdao.baopu.state.erect.HardnessTier
import com.example.zhengdao.baopu.state.erect.ReflexEvent
import com.example.zhengdao.baopu.state.impact.ErectionWitness
import com.example.zhengdao.baopu.state.impact.FRACTURE_READ
import com.example.zhengdao.baopu.state.impact.ReadingBatch
import com.example.zhengdao.baopu.state.impact.SourcedRead
import com.example.zhengdao.baopu.state.simulate.SceneState
import com.example.zhengdao.baopu.state.simulate.SimBeat
import com.example.zhengdao.baopu.state.simulate.SimRun
import com.example.zhengdao.baopu.state.simulate.SimStep
import com.example.zhengdao.baopu.worldmodel.WorldModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

internal class FractureWireTest {

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun stripped(text: String): String {
        val noBlock = text.replace(Regex("/\\*[\\s\\S]*?\\*/"), " ")
        return noBlock.lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }
    }

    /** 门面 fracture() 函数体：只准转 SimStep，不准自己造表。 */
    private fun fractureBody(code: String): String {
        val start = code.indexOf("fun fracture()")
        if (start < 0) return ""
        val end = code.indexOf("\n    }", start).let { if (it < 0) code.length else it }
        return code.substring(start, minOf(code.length, end + 6))
    }

    @Test
    fun `R2_门面fracture口只转发SimStep_不自己造表`() {
        val raw = source("src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt")
        val body = fractureBody(stripped(raw))
        assertTrue("门面须有 fracture() 口", body.contains("fun fracture()"))
        assertTrue("fracture 口须转 SimStep.fractureRupture()", body.contains("SimStep.fractureRupture()"))
        assertFalse("门面不许自己拼 FractureView", body.contains("FractureView("))
        assertTrue("门面登记须写 file:行", raw.contains("state/simulate/SimStep.kt:fractureRupture"))
    }

    @Test
    fun `夹具F_门面绕过SimStep自造表必须红`() {
        val bad = "internal object WorldModel { fun fracture() = FractureView(emptyList(), emptyMap(), \"\", \"\", \"\") }"
        val body = fractureBody(stripped(bad))
        assertFalse("绕过门面转发必须被咬住", body.contains("SimStep.fractureRupture()"))
        assertTrue("自造表也必须被咬住", body.contains("FractureView("))
    }

    @Test
    fun `R2_SimStep只读出口真读判定表`() {
        val code = stripped(source("src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt"))
        val start = code.indexOf("fun fractureRupture()")
        assertTrue("SimStep 须有只读出口", start >= 0)
        val body = code.substring(start, minOf(code.length, start + 200))
        assertTrue("出口须真读 FRACTURE_READ", body.contains("FRACTURE_READ"))
        assertFalse("出口不许自己拼表", body.contains("FractureView("))
        val raw = source("src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt")
        assertTrue("出口须注明不进八阶段", raw.contains("不进八阶段"))
    }

    /** 取剥注释后含 marker 的那一行（单行表达式函数体用）。 */
    private fun lineOf(code: String, marker: String): String {
        val at = code.indexOf(marker)
        if (at < 0) return ""
        val end = code.indexOf('\n', at).let { if (it < 0) code.length else it }
        return code.substring(at, end)
    }

    @Test
    fun `R2_门面fractureSourceProof口只转发SimStep_不自己判`() {
        val raw = source("src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt")
        val line = lineOf(stripped(raw), "fun fractureSourceProof(")
        assertTrue("门面须有 fractureSourceProof() 口", line.isNotEmpty())
        assertTrue("须转发 SimStep.fractureSourceProof", line.contains("SimStep.fractureSourceProof("))
        assertFalse("门面不许自己调判据", line.contains("erectionReadsOnlyExisting"))
        assertFalse("门面不许自己比批号", line.contains("ReadingBatch"))
        assertTrue("门面登记须写 file:行", raw.contains("state/simulate/SimStep.kt:fractureSourceProof"))
    }

    @Test
    fun `R2_SimStep来源证明出口真调判据`() {
        val raw = source("src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt")
        val line = lineOf(stripped(raw), "fun fractureSourceProof(")
        assertTrue("SimStep 须有来源证明只读出口", line.isNotEmpty())
        assertTrue("出口须真调判据", line.contains("FractureChecks.erectionReadsOnlyExisting("))
        assertFalse("出口不许自己重写来源比对", line.contains("ReadingBatch"))
        assertTrue("出口须注明不进八阶段", raw.contains("不进八阶段"))
    }

    @Test
    fun `R2_经门面来源证明_生产装配必过_缺出处伪造必红`() {
        val valid = ErectionWitness.from810(HardnessState(HardnessTier.EHS3))
        assertTrue("810 生产读数装配经门面必过", WorldModel.fractureSourceProof(valid))
        assertTrue(SimStep.fractureSourceProof(valid))
        val with926 = valid.copy(source = SourcedRead.forTest(ErectionSource.MORNING, ReadingBatch.BATCH_926))
        assertTrue("810＋926 装配经门面必过", WorldModel.fractureSourceProof(with926))
        val missing = ErectionWitness(hardness = SourcedRead.forTest(HardnessTier.EHS3))
        assertFalse("缺出处经门面必红", WorldModel.fractureSourceProof(missing))
        assertFalse(SimStep.fractureSourceProof(missing))
        val forged = ErectionWitness(hardness = SourcedRead.forTest(HardnessTier.EHS3, ReadingBatch.BATCH_926))
        assertFalse("伪造出处经门面必红", WorldModel.fractureSourceProof(forged))
        assertFalse("空见证经门面必红", WorldModel.fractureSourceProof(ErectionWitness()))
    }

    @Test
    fun `1435_门面生产读口只转发SimStep_不自己盖章`() {
        val raw = source("src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt")
        val code = stripped(raw)
        // 门面是多行签名：取函数块窗口（含末行 = 转发），不取单行声明行。
        val at = code.indexOf("fun fractureErectionWitness(")
        assertTrue("门面须有生产读口", at >= 0)
        val body = code.substring(at, minOf(code.length, at + 260))
        assertTrue("须转发 SimStep.fractureErectionWitness", body.contains("SimStep.fractureErectionWitness("))
        assertFalse("门面不许自己造批号", body.contains("ReadingBatch"))
        assertFalse("门面不许自己 new SourcedRead", body.contains("SourcedRead("))
        assertTrue("门面登记须写 file:行", raw.contains("state/simulate/SimStep.kt:fractureErectionWitness"))
    }

    @Test
    fun `1435_经门面从生产对象装配必过_自报批号伪造必红`() {
        // 生产对象 → 门面生产读口 → 盖章见证 → 来源证明（全链路绿）
        val w = WorldModel.fractureErectionWitness(HardnessState(HardnessTier.EHS3))
        assertTrue("810 生产对象经门面装配须带出处", WorldModel.fractureSourceProof(w))
        assertEquals(ReadingBatch.BATCH_810, w.hardness?.batch)
        val both = WorldModel.fractureErectionWitness(
            HardnessState(HardnessTier.EHS3),
            reflexOf(ErectionSource.MORNING),
        )
        assertTrue("810＋926 生产对象经门面装配须带出处", WorldModel.fractureSourceProof(both))
        assertEquals(ReadingBatch.BATCH_926, both.source?.batch)
        // 空生产对象（无 810/926 读数）⇒ 门面来源证明红
        assertFalse("空生产对象经门面装配必红", WorldModel.fractureSourceProof(WorldModel.fractureErectionWitness()))
    }

    /** 造一条 926 生产事件（字段齐，来源可换）。 */
    private fun reflexOf(source: ErectionSource) = ReflexEvent(
        com.example.zhengdao.baopu.state.erect.ReflexKind.NOCTURNAL,
        com.example.zhengdao.baopu.state.erect.FrequencyTier.SOMETIMES,
        com.example.zhengdao.baopu.state.erect.DurationTier.BRIEF,
        com.example.zhengdao.baopu.state.erect.NoticedTier.ON_WAKE,
        com.example.zhengdao.baopu.state.erect.ResolutionTier.SPONTANEOUS,
        source,
    )

    @Test
    fun `R2_门面推演实现三处同一张表`() {
        val fromStep = SimStep.fractureRupture()
        val fromFacade = WorldModel.fracture()
        assertSame(FRACTURE_READ, fromStep)
        assertSame(fromStep, fromFacade)
        assertEquals(3, fromFacade.preconditions.size)
        assertEquals(5, fromFacade.signs.size)
    }

    @Test
    fun `R3_接线不回退八阶段_一拍仍落九条stage`() {
        val run = WorldModel.simulate(SceneState.start(), listOf(SimBeat()))
        assertTrue(run is SimRun.Done)
        val done = run as SimRun.Done
        assertEquals("八阶段 + 收口 = 9 条 stage，接线不许多落一条", 9, done.trace.steps.single().stages.size)
    }

    @Test
    fun `R4_只读出口无医疗指引成词`() {
        val raw = source("src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt") +
            source("src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt")
        val bad = listOf("立刻就医", "要手术", "忍忍就好", "过几天自己好", "要缝合", "要用药")
        bad.forEach { tok -> assertFalse("门面与引擎出口不得写医疗指引：$tok", stripped(raw).contains(tok)) }
    }
}
