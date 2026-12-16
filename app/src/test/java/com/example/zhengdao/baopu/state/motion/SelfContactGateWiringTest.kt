// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百五十九批 · 768 自接触进 901 姿态出口闸的生产输入（R5）：
// 生产侧 FrameCheckEval 真调 SelfContactJudge.judge 并把结论送进 PoseGateScene.selfContact；
// 条件不足 ⇒ 闸 UNKNOWN（fail-closed，不算通过），判出 SELF_COLLISION ⇒ 闸 COLLISION。
package com.example.zhengdao.baopu.state.motion

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.bearing.Bearing6
import com.example.zhengdao.baopu.state.geometry.PoseGateScene
import com.example.zhengdao.baopu.state.geometry.PoseGateState
import com.example.zhengdao.baopu.state.geometry.PoseOutputGate
import com.example.zhengdao.baopu.state.selfcontact.ContactPart
import com.example.zhengdao.baopu.state.selfcontact.ContactTarget
import com.example.zhengdao.baopu.state.selfcontact.SelfContactBlockage
import com.example.zhengdao.baopu.state.selfcontact.SelfContactFixtures
import com.example.zhengdao.baopu.state.selfcontact.SelfContactJudge
import com.example.zhengdao.baopu.state.selfcontact.SelfContactOutcome
import com.example.zhengdao.baopu.state.selfcontact.SelfContactRequest
import com.example.zhengdao.baopu.state.selfcontact.SelfContactRestrictions
import com.example.zhengdao.baopu.state.selfcontact.TargetKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal class SelfContactGateWiringTest {

    private fun frameEval(): String =
        SrcRoots.find("src/main/java/com/example/zhengdao/baopu/state/motion/FrameCheckEval.kt").readText()

    private fun stripped(text: String): String =
        text.replace(Regex("/\\*[\\s\\S]*?\\*/"), " ").lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }

    private fun mainSources(): List<Pair<String, String>> {
        val dir = java.io.File(SrcRoots.find("src/main/java/com/example/zhengdao/baopu/state").absolutePath)
        return dir.walkTopDown().filter { it.isFile && it.extension == "kt" }
            .map { it.name to stripped(it.readText()) }.toList()
    }

    private fun productionWired(text: String): Boolean =
        text.contains("selfContact = selfContact") && text.contains("SelfContactJudge.judge(")

    @Test
    fun `R5_生产侧FrameCheckEval真调768并送进901闸输入`() {
        val fe = frameEval()
        assertTrue("901 闸的生产输入须传 selfContact", fe.contains("PoseGateScene(") && fe.contains("selfContact = selfContact"))
        assertTrue("生产侧须真调 SelfContactJudge.judge", fe.contains("SelfContactJudge.judge("))
        assertEquals(
            "生产主源码里调 768 判定入口的只有 motion/FrameCheckEval",
            listOf("FrameCheckEval.kt"),
            mainSources().filter { it.second.contains("SelfContactJudge.judge(") }.map { it.first },
        )
    }

    @Test
    fun `夹具F4_selfcontact只测试调生产没接_必须红`() {
        assertTrue(productionWired(frameEval()))
        val onlyInTest = "internal object FrameCheckEval { fun evaluate(intensity: Int): FrameChecks { " +
            "val gate = PoseOutputGate.emit(PoseGateScene(segments = emptyList(), env = RigGeometry.ENV)); return dummy } }"
        assertFalse("生产没接 selfcontact 必须被咬住（F4/R5）", productionWired(onlyInTest))
    }

    @Test
    fun `R5_自接触可达不拦_条件不足降UNKNOWN并不算通过`() {
        val body = SelfContactFixtures.body
        val env = SelfContactFixtures.env
        val zone = SelfContactFixtures.zoneState("glans", cling = 0, flatten = 0)
        val hand = listOf(ContactPart.HAND_L, ContactPart.HAND_R).firstOrNull { part ->
            val req = SelfContactFixtures.req(part, SelfContactFixtures.zone("glans"), Bearing6.FRONT)
            SelfContactJudge.judge(body, env, req, zone, null, SelfContactRestrictions.NONE) is SelfContactOutcome.Reached
        }
        assertTrue("夹具须有至少一只手可达", hand != null)
        val reachedReq = SelfContactFixtures.req(hand!!, SelfContactFixtures.zone("glans"), Bearing6.FRONT)
        val reached = FrameCheckEval.evaluateWithSelfContact(
            1, MotionAction.WALK, body, env, reachedReq, zone, null, SelfContactRestrictions.NONE,
        )
        assertTrue("合法的自身接触不拦姿态", reached.noSelfCollision)
        assertEquals("Reached 不改变原四项结论", FrameCheckEval.evaluate(1, MotionAction.WALK), reached)

        val insufficientReq = SelfContactFixtures.req(
            ContactPart.FOOT_R,
            SelfContactFixtures.zone("glans"),
        )
        val outcome = SelfContactJudge.judge(body, env, insufficientReq, null, null, SelfContactRestrictions.NONE)
        assertTrue(outcome is SelfContactOutcome.Insufficient)
        val gated = FrameCheckEval.evaluateWithSelfContact(
            1, MotionAction.WALK, body, env, insufficientReq, null, null, SelfContactRestrictions.NONE,
        )
        assertFalse("条件不足 ⇒ 闸 UNKNOWN ⇒ 不算通过（fail-closed）", gated.noSelfCollision)

        val scene = PoseGateScene(
            segments = RigGeometry.segments(1),
            env = RigGeometry.ENV,
            chain = RigGeometry.chainPose(1, MotionAction.WALK),
            adjacent = RigGeometry.ADJACENT,
            selfContact = listOf(FrameCheckEval.gateSelfContact(outcome)),
        )
        val read = PoseOutputGate.emit(scene)
        assertEquals(PoseGateState.UNKNOWN, read.state)
        assertTrue(read.unknownReasons.any { it.contains("768") })
    }

    @Test
    fun `R5_自接触判出SELF_COLLISION_闸记COLLISION`() {
        val blocked = SelfContactOutcome.Blocked(
            SelfContactBlockage(
                part = ContactPart.HAND_R,
                target = ContactTarget(TargetKind.SEGMENT, "chest_upper"),
                bearing = Bearing6.FRONT,
                blockedBy = listOf("SELF_COLLISION"),
                detail = "夹具：最近构型被 655 判碰撞",
            ),
        )
        val scene = PoseGateScene(
            segments = RigGeometry.segments(1),
            env = RigGeometry.ENV,
            chain = RigGeometry.chainPose(1, MotionAction.WALK),
            adjacent = RigGeometry.ADJACENT,
            selfContact = listOf(FrameCheckEval.gateSelfContact(blocked)),
        )
        val read = PoseOutputGate.emit(scene)
        assertEquals(PoseGateState.COLLISION, read.state)
        assertFalse(read.passes)
    }
}