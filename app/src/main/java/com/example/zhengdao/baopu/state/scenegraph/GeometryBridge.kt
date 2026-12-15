// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百三十六批 · 环境.分层场景图：与 655 的接线。
// 本包只在这里碰几何内核，而且**只调不造**：
//   距离档 ← Gjk.distance（切档用 SceneTolerances，两个界）
//   互穿   ← Gjk.distance ＋ Epa.penetration（深度换整数毫米，与 655 落账口径同）
//   姿态   ← PoseValidity.check（自碰撞／穿地穿沙／限位）
//   可达   ← Reachability.ofChain（够不够得着）
// 这里没有自己写的距离算法、没有开方、没有向量运算——源码断言会把这条钉住。
package com.example.zhengdao.baopu.state.scenegraph

import com.example.zhengdao.baopu.state.containment.AuditItem
import com.example.zhengdao.baopu.state.containment.AuditReading
import com.example.zhengdao.baopu.state.containment.AuditState
import com.example.zhengdao.baopu.state.containment.Grade
import com.example.zhengdao.baopu.state.containment.Stance
import com.example.zhengdao.baopu.state.containment.StanceAudit
import com.example.zhengdao.baopu.state.geometry.ConvexShape
import com.example.zhengdao.baopu.state.geometry.Epa
import com.example.zhengdao.baopu.state.geometry.Gjk
import com.example.zhengdao.baopu.state.geometry.JointChain
import com.example.zhengdao.baopu.state.geometry.KernelStatus
import com.example.zhengdao.baopu.state.geometry.PoseGateReading
import com.example.zhengdao.baopu.state.geometry.PoseGateScene
import com.example.zhengdao.baopu.state.geometry.PoseGateState
import com.example.zhengdao.baopu.state.geometry.PoseOutputGate
import com.example.zhengdao.baopu.state.geometry.PoseVerdict
import com.example.zhengdao.baopu.state.geometry.ReachResult
import com.example.zhengdao.baopu.state.geometry.Reachability
import com.example.zhengdao.baopu.state.geometry.ViolationKind

/** 两个凸体的接触读数：是否互穿、穿进去多少毫米、判没判出来。 */
internal data class ContactReading(
    val penetrating: Boolean,
    val depthMilli: Int,
    val judged: Boolean,
    val detail: String,
)

/** 655 的四个入口：档、穿透、姿态、可达。 */
internal object GeometryBridge {

    /** 655 报「不可判」时走势里带的记号（655 的不可判走 detail 通道）。 */
    private const val UNSUPPORTED_MARK = "不可判"

    /** 把 655 的距离读数切成 741 的档；655 判不了就返回 null（不猜档）。 */
    fun bandOf(a: ConvexShape, b: ConvexShape): Grade? {
        val reading = Gjk.distance(a, b)
        if (reading.status != KernelStatus.Success || !reading.distanceCm.isFinite()) return null
        val cm = reading.distanceCm
        return when {
            cm <= SceneTolerances.CONTACT_CM -> Grade.SMALL
            cm < SceneTolerances.NEAR_CM -> Grade.SMALL
            cm < SceneTolerances.FAR_CM -> Grade.MEDIUM
            else -> Grade.LARGE
        }
    }

    /** 互穿判定：距离 > 0 即分离；贴合才问 EPA 深度；深度 > 容差才算互穿。 */
    fun contactOf(a: ConvexShape, b: ConvexShape): ContactReading {
        val distance = Gjk.distance(a, b)
        if (distance.status != KernelStatus.Success || !distance.distanceCm.isFinite()) {
            return unjudged("穿透不可判：655 距离读数不可判")
        }
        if (distance.distanceCm > SceneTolerances.CONTACT_CM) {
            return ContactReading(penetrating = false, depthMilli = 0, judged = true, detail = "分离")
        }
        val depth = Epa.penetration(a, b)
        if (depth == null || depth.status != KernelStatus.Success || !depth.depthCm.isFinite()) {
            return unjudged("贴合但穿透深度不可判：655 EPA 不可判")
        }
        val milli = Math.round(depth.depthCm * 10.0).toInt()
        val penetrating = milli > 0
        return ContactReading(penetrating, if (penetrating) milli else 0, true, if (penetrating) "互穿" else "恰接触")
    }

    /**
     * 姿态合法性 —— **必须走 901 的出口闸**（`PoseOutputGate`），不直调 655。
     * 901 的判据「655 直调点只许三个」把第四个口子挡住了：直调＝绕过闸的 UNKNOWN 分类。
     * 读数三态 OK／COLLISION／UNKNOWN，UNKNOWN 不是通过（fail-closed，见 [auditOf] 与 [PoseGateState]）。
     */
    fun poseCheck(posture: PostureInput): PoseGateReading = PoseOutputGate.emit(
        PoseGateScene(
            segments = posture.segments,
            env = posture.env,
            chain = posture.poseChain,
            adjacent = posture.adjacent,
        ),
    )

    /** 655 的可达性：没给链或没给目标距离就不判（返回 null ⇒ 741 记「未证明」）。 */
    fun reachOf(chain: JointChain?, spanCm: Double?): ReachResult? {
        if (chain == null || spanCm == null) return null
        if (!spanCm.isFinite() || spanCm < 0.0) return null
        return Reachability.ofChain(chain, spanCm)
    }

    /** 把出口闸的姿态读数与可达读数装成 741 要的四项台账。 */
    fun auditOf(stance: Stance, pose: PoseGateReading, reach: ReachResult?): StanceAudit = StanceAudit(
        stance = stance,
        readings = listOf(
            postureReading(AuditItem.LIMIT, pose, setOf(ViolationKind.LIMIT_EXCEEDED), "限位"),
            postureReading(AuditItem.SELF_COLLISION, pose, setOf(ViolationKind.SELF_COLLISION), "自碰撞"),
            postureReading(
                AuditItem.GROUND,
                pose,
                setOf(ViolationKind.GROUND_PENETRATION, ViolationKind.SAND_PENETRATION),
                "穿地穿沙",
            ),
            reachReading(reach),
        ),
    )

    private fun unjudged(detail: String): ContactReading =
        ContactReading(penetrating = false, depthMilli = 0, judged = false, detail = detail)

    private fun postureReading(
        item: AuditItem,
        pose: PoseGateReading,
        kinds: Set<ViolationKind>,
        label: String,
    ): AuditReading {
        // 901：UNKNOWN 不是通过 —— 判不了就记未证明，不许当合法放行。
        if (pose.state == PoseGateState.UNKNOWN) {
            return AuditReading(
                item,
                AuditState.UNPROVEN,
                "$label：出口闸判不了（" + pose.unknownReasons.joinToString("；") + "）",
            )
        }
        val hits = pose.verdict.violations.filter { it.kind in kinds }
        if (hits.isEmpty()) return AuditReading(item, AuditState.PASS, "$label：655 未报违规")
        val unsupported = hits.all { UNSUPPORTED_MARK in it.detail }
        val detail = hits.first().detail.ifBlank { "$label：655 报违规" }
        return AuditReading(item, if (unsupported) AuditState.UNPROVEN else AuditState.FAIL, detail)
    }

    private fun reachReading(reach: ReachResult?): AuditReading = when (reach?.state) {
        Reachability.State.REACHABLE -> AuditReading(AuditItem.REACH, AuditState.PASS, "可达：655 判够得着")
        Reachability.State.UNREACHABLE -> AuditReading(AuditItem.REACH, AuditState.FAIL, "可达：655 判够不着")
        Reachability.State.UNKNOWN, null ->
            AuditReading(AuditItem.REACH, AuditState.UNPROVEN, "可达：无 655 读数或采样未中，未证明")
    }
}