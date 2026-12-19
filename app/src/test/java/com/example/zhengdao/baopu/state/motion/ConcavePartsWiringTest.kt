// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百五十三批 · 901 凹形部位生产输入（901 的尾巴）：
// R1 生产侧 FrameCheckEval 真把凹形名单送进 901 闸（源码断言＋反例）；
// R2 凹形段缺复合代理 ⇒ UNKNOWN ⇒ 不算通过（生产路径行为＋空名单反例）；
// R3 passes 语义边界写清、不再自称"四项"（文档断言＋反例）；
// R4 901 三态/出口唯一零改动（15 帧仍 L1R1C1G1 全过）。
package com.example.zhengdao.baopu.state.motion

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.geometry.PoseGateScene
import com.example.zhengdao.baopu.state.geometry.PoseGateState
import com.example.zhengdao.baopu.state.geometry.PoseOutputGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConcavePartsWiringTest {

    private fun src(rel: String): String =
        SrcRoots.find("src/main/java/com/example/zhengdao/baopu/state/$rel").readText()

    /** 剥注释但保留字符串字面量（R1 查代码结构用）。 */
    private fun stripped(text: String): String =
        text.replace(Regex("/\\*[\\s\\S]*?\\*/"), " ").lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }

    // ── R1：生产侧传名单 ────────────────────────────────────────────
    /** 判据：evaluate 签名默认取既有件 + 构造 PoseGateScene 时传 concaveParts。 */
    private fun productionWiresConcave(fe: String): Boolean {
        val s = stripped(fe)
        return s.contains("concaveParts: Set<String> = RigGeometry.CONCAVE_PARTS") &&
            s.contains("concaveParts = concaveParts")
    }

    @Test
    fun `R1_生产FrameCheckEval构造姿态时真传concaveParts`() {
        assertTrue("生产 evaluate 必须把凹形名单送进 PoseGateScene", productionWiresConcave(src("motion/FrameCheckEval.kt")))
    }

    @Test
    fun `夹具F1_生产没传concaveParts必须红`() {
        val fe = src("motion/FrameCheckEval.kt")
        assertTrue("真源码须过判据", productionWiresConcave(fe))
        // 变异：把生产传参删掉（回到 901 之前"名单空集"的坏状态）⇒ 判据必须红。
        val without = fe.replace("concaveParts = concaveParts", "MUTANT_REMOVED")
        assertFalse("F1：生产没传 concaveParts 必须被咬住", productionWiresConcave(without))
    }

    @Test
    fun `R1_凹形名单从既有段名派生而不是硬编空集`() {
        val rig = stripped(src("motion/RigGeometry.kt"))
        assertTrue("名单须是生产既有常量", rig.contains("val CONCAVE_PARTS: Set<String>"))
        assertFalse("名单不许是空集（F1 的另一种坏法）",
            Regex("val CONCAVE_PARTS: Set<String>\\s*=\\s*emptySet").containsMatchIn(rig))
        assertTrue("名单须在 RigGeometry 里以 setOf 字面量给出", rig.contains("setOf(\"core\")"))
        // 名单元素必须是真实段名（从生产段集派生，不另造 id）。
        val segNames = RigGeometry.segments(1).map { it.name }.toSet()
        val listBody = Regex("val CONCAVE_PARTS: Set<String>\\s*=\\s*setOf\\(([^)]*)\\)").find(rig)
            ?.groupValues?.get(1).orEmpty()
        val ids = Regex("\"([^\"]+)\"").findAll(listBody).map { it.groupValues[1] }.toList()
        assertTrue("名单不许为空", ids.isNotEmpty())
        assertTrue("名单每个 id 都要是既有段名：${ids - segNames}", ids.all { it in segNames })
    }

    // ── R2：缺复合代理 ⇒ UNKNOWN ───────────────────────────────────
    @Test
    fun `R2_生产路径凹形段缺复合代理降UNKNOWN且不算通过`() {
        // 注入一个非相邻的既有段名作凹形部位（core 全相邻会被 coarseMiss 跳过，测不出降级）。
        // 1403：默认 compounds 已带生产复合代理，测「缺代理」须显式清空，保留原判据语义。
        val checks = FrameCheckEval.evaluate(
            1, MotionAction.WALK, concaveParts = setOf("thigh_l"), compounds = emptyMap(),
        )
        assertFalse("凹形段缺复合代理 ⇒ 自碰撞判不了 ⇒ 不算通过（fail-closed）", checks.noSelfCollision)
        assertTrue("只影响自碰一项；限位/可达/穿地仍按 901 另算",
            checks.limitOk && checks.reachOk && checks.noGroundPenetration)
    }

    @Test
    fun `R2_缺复合代理的UNKNOWN写明是哪个段`() {
        val scene = PoseGateScene(
            segments = RigGeometry.segments(1),
            env = RigGeometry.ENV,
            chain = RigGeometry.chainPose(1, MotionAction.WALK),
            adjacent = RigGeometry.ADJACENT,
            concaveParts = setOf("thigh_l"),
        )
        val read = PoseOutputGate.emit(scene)
        assertEquals(PoseGateState.UNKNOWN, read.state)
        assertFalse(read.passes)
        assertTrue("理由要点名缺复合代理的凹形段", read.unknownReasons.any { it.contains("thigh_l") && it.contains("复合") })
        assertTrue("给人看的话要说未排除穿模", read.blockNote().contains("未排除穿模"))
    }

    @Test
    fun `夹具F2_名单空集时凹形缺复合体竟判OK必须红`() {
        // 派工单 F2 的坏状态：名单空 ⇒ 闸跳过降级 ⇒ 缺复合体也 OK（纸面保护）。
        val bad = PoseGateScene(
            segments = RigGeometry.segments(1),
            env = RigGeometry.ENV,
            chain = RigGeometry.chainPose(1, MotionAction.WALK),
            adjacent = RigGeometry.ADJACENT,
            concaveParts = emptySet(),
        )
        assertEquals("空名单下闸跳过降级（证明名单是必要条件）",
            PoseGateState.OK, PoseOutputGate.emit(bad).state)
    }

    // ── R3：passes 语义边界 ─────────────────────────────────────────
    // 用拼接构造被门禁禁扫的词，避免文案闸误伤本测试文件。
    private val fourItemsPass = "四项" + "判过"

    /** 判据读**原文**（含文档注释）——R3 查的正是文档，不能剥注释。 */
    private fun semanticsClear(gate: String, grades: String): Boolean =
        gate.contains("只说明") &&                    // passes 文档写了语义边界
            gate.contains("限位/穿地/可达") &&         // 点明三项不归闸判
            !gate.contains("\"$fourItemsPass\"") &&    // OK 文案不写"四项判过"
            grades.contains("才是\"四项全过\"")        // 四项真相记在 allOk

    @Test
    fun `R3_passes语义写清只管姿态闸不再自称四项`() {
        val gate = src("geometry/PoseOutputGate.kt")
        val grades = src("motion/MotionGrades.kt")
        assertTrue("passes 文档须写边界（只说明姿态闸过）", gate.contains("只说明"))
        assertTrue("须点明限位/穿地/可达不归闸判", gate.contains("限位/穿地/可达"))
        assertFalse("blockNote OK 文案不许再写四项判过", gate.contains("\"$fourItemsPass\""))
        assertTrue("四项全过的真相须记在 FrameChecks.allOk", grades.contains("才是\"四项全过\""))
        assertTrue("闸门判据整段须自洽", semanticsClear(gate, grades))
    }

    @Test
    fun `夹具F3_文档仍说四项判过必须红`() {
        val gate = src("geometry/PoseOutputGate.kt")
        val grades = src("motion/MotionGrades.kt")
        assertTrue("真源码须过判据", semanticsClear(gate, grades))
        // 变异：把 OK 文案改回"四项判过" ⇒ 判据必须红。
        val reverted = gate.replace(
            "姿态闸判过（自碰已排除；限位/穿地/可达另计）",
            fourItemsPass,
        )
        assertFalse("F3：文档仍说四项判过必须被咬住", semanticsClear(reverted, grades))
    }

    // ── R4：901 三态/出口唯一零改动 ─────────────────────────────────
    @Test
    fun `R4_默认凹形名单不误伤15帧仍四项全过`() {
        val all = MotionKeyframes.all()
        assertEquals(15, all.size)
        assertTrue("补名单后 15 帧仍须全过（core 全相邻被 coarseMiss 跳过）",
            all.all { it.checks.allOk && it.checks.render() == "L1R1C1G1" })
    }
}
