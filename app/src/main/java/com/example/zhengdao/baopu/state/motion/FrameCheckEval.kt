// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 第七百二十五批 · 形轨·动作：四项判定（组合 655 现成几何内核，零另造）。
//
// 第九百零一批（穿模防线）：本文件不再直调 655 的 PoseValidity.check，改走姿态出口闸
// PoseOutputGate.emit——动作/姿态结论只有一个出口，闸内必然跑过 selfCollisions，
// 三态里 UNKNOWN 不许当通过（noSelfCollision=false），容差由闸钉死。
package com.example.zhengdao.baopu.state.motion

import com.example.zhengdao.baopu.state.bearing.BearingOutcome
import com.example.zhengdao.baopu.state.form.BodyState
import com.example.zhengdao.baopu.state.geometry.CompoundProxy
import com.example.zhengdao.baopu.state.geometry.Environment
import com.example.zhengdao.baopu.state.geometry.PoseGateScene
import com.example.zhengdao.baopu.state.geometry.PoseGateState
import com.example.zhengdao.baopu.state.geometry.PoseOutputGate
import com.example.zhengdao.baopu.state.geometry.PoseSelfContact
import com.example.zhengdao.baopu.state.geometry.Reachability
import com.example.zhengdao.baopu.state.geometry.ViolationKind
import com.example.zhengdao.baopu.state.selfcontact.SelfContactJudge
import com.example.zhengdao.baopu.state.selfcontact.SelfContactOutcome
import com.example.zhengdao.baopu.state.selfcontact.SelfContactRequest
import com.example.zhengdao.baopu.state.selfcontact.SelfContactRestriction
import com.example.zhengdao.baopu.state.selfcontact.SelfContactRestrictions
import com.example.zhengdao.baopu.state.zone.ZoneState

/**
 * 每帧过四项：
 *  - 限位 / 自碰撞 / 穿地 → 姿态出口闸（闸内一次 655 PoseValidity.check，含 selfCollisions）
 *  - 可达 → Reachability.ofChain（闸不含此项，单独接）
 * 全纯函数，输出只有布尔与三态，不携带任何角度/距离数值。
 */
internal object FrameCheckEval {

    /**
     * [selfContact] 是 768 自接触结论进 901 姿态出口闸的生产输入（默认空 ⇒ 旧行为不变）。
     * 与 1353 的 concaveParts 同一取向：名单/结论由生产侧给，不在闸里硬编。
     *
     * [concaveParts] 是凹形部位名单，默认取 [RigGeometry.CONCAVE_PARTS]（生产既有段名，
     * 不硬编在闸里）；[compounds] 是已装配的复合代理，默认取 [ConcaveCoverage.compoundsFor]
     * ——与凹形名单同档位配套注册，1403 扩盘后默认生产骨架下凹形保护真正生效。调用方传
     * `compounds = emptyMap()` 可表达「凹形段缺代理」的 fail-closed 场景（见 1353 R2）。
     * 两者都显式送进 [PoseGateScene]，由闸统一出三态——缺复合体的凹形段 ⇒ UNKNOWN，
     * unknown 不算通过（901 fail-closed）；不改 901 的闸结构。
     */
    fun evaluate(
        intensity: Int,
        action: MotionAction,
        selfContact: List<SelfContactOutcome> = emptyList(),
        concaveParts: Set<String> = RigGeometry.CONCAVE_PARTS,
        compounds: Map<String, CompoundProxy> = ConcaveCoverage.compoundsFor(intensity),
    ): FrameChecks {
        val gate = PoseOutputGate.emit(
            PoseGateScene(
                segments = RigGeometry.segments(intensity),
                env = RigGeometry.ENV,
                chain = RigGeometry.chainPose(intensity, action),
                adjacent = RigGeometry.ADJACENT,
                concaveParts = concaveParts,
                compounds = compounds,
                selfContact = selfContact.map(::gateSelfContact),
            ),
        )
        val reach = Reachability.ofChain(RigGeometry.legChain(), RigGeometry.REACH_TARGET_CM)
        val kinds = gate.verdict.violations.map { it.kind }.toSet()
        return FrameChecks(
            limitOk = ViolationKind.LIMIT_EXCEEDED !in kinds,
            reachOk = reach.state == Reachability.State.REACHABLE,
            // 只有闸判 OK 才算「无自碰撞」：COLLISION 与 UNKNOWN（判不了）一律不算通过。
            noSelfCollision = gate.state == PoseGateState.OK,
            noGroundPenetration = ViolationKind.GROUND_PENETRATION !in kinds &&
                ViolationKind.SAND_PENETRATION !in kinds,
        )
    }

    /**
     * 768 → 901 的生产接线：生产侧真调 SelfContactJudge.judge，结论直接进
     * PoseGateScene.selfContact，再由闸统一出三态（不改 901 的闸结构）。
     */
    fun evaluateWithSelfContact(
        intensity: Int,
        action: MotionAction,
        body: BodyState,
        env: Environment,
        request: SelfContactRequest,
        zoneState: ZoneState? = null,
        zoneReach: BearingOutcome? = null,
        restriction: SelfContactRestriction = SelfContactRestrictions.NONE,
    ): FrameChecks = evaluate(
        intensity = intensity,
        action = action,
        concaveParts = RigGeometry.CONCAVE_PARTS,
        selfContact = listOf(
            SelfContactJudge.judge(body, env, request, zoneState, zoneReach, restriction),
        ),
    )

    /**
     * 768 → 901 闸的中性投影：geometry 只许 import kotlin.*，闸不认识 SelfContactOutcome，
     * 所以在这里把结论翻成闸的 [PoseSelfContact]。
     * 条件不足 ⇒ unknown（闸记 UNKNOWN，fail-closed）；SELF_COLLISION ⇒ collision（闸记 COLLISION）；
     * Reached 与不构成碰撞的 Blocked ⇒ 不拦（两者皆空）。
     */
    fun gateSelfContact(outcome: SelfContactOutcome): PoseSelfContact = when (outcome) {
        is SelfContactOutcome.Insufficient -> PoseSelfContact(
            unknown = listOf(
                "768 自接触判不了（条件不足）：" +
                    outcome.absences.joinToString("；") { it.what + "：" + it.reason },
            ),
        )
        is SelfContactOutcome.Blocked ->
            if (ViolationKind.SELF_COLLISION.name in outcome.blockage.blockedBy) {
                PoseSelfContact(collision = listOf("768 自接触判出碰：" + outcome.blockage.detail))
            } else {
                PoseSelfContact()
            }
        is SelfContactOutcome.Reached -> PoseSelfContact()
    }
}
