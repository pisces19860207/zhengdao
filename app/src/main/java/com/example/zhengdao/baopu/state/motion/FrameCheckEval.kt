// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 第七百二十五批 · 形轨·动作：四项判定（组合 655 现成几何内核，零另造）。
//
// 第九百零一批（穿模防线）：本文件不再直调 655 的 PoseValidity.check，改走姿态出口闸
// PoseOutputGate.emit——动作/姿态结论只有一个出口，闸内必然跑过 selfCollisions，
// 三态里 UNKNOWN 不许当通过（noSelfCollision=false），容差由闸钉死。
package com.example.zhengdao.baopu.state.motion

import com.example.zhengdao.baopu.state.geometry.PoseGateScene
import com.example.zhengdao.baopu.state.geometry.PoseGateState
import com.example.zhengdao.baopu.state.geometry.PoseOutputGate
import com.example.zhengdao.baopu.state.geometry.Reachability
import com.example.zhengdao.baopu.state.geometry.ViolationKind

/**
 * 每帧过四项：
 *  - 限位 / 自碰撞 / 穿地 → 姿态出口闸（闸内一次 655 PoseValidity.check，含 selfCollisions）
 *  - 可达 → Reachability.ofChain（闸不含此项，单独接）
 * 全纯函数，输出只有布尔与三态，不携带任何角度/距离数值。
 */
internal object FrameCheckEval {

    fun evaluate(intensity: Int, action: MotionAction): FrameChecks {
        val gate = PoseOutputGate.emit(
            PoseGateScene(
                segments = RigGeometry.segments(intensity),
                env = RigGeometry.ENV,
                chain = RigGeometry.chainPose(intensity, action),
                adjacent = RigGeometry.ADJACENT,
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
}
