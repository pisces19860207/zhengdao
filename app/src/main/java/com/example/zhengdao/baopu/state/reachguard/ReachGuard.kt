// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百零二批 · 形轨.可达性前置：唯一前置闸。
// 任何接触判定之前先过本闸：拓扑禁触直接不可能；其余先跑 790，UNREACHABLE 直接不可能并给原因。
// 只判够不够得着；穿模归 901 的姿态出口闸，本包不另判、不重算、不抹掉。
package com.example.zhengdao.baopu.state.reachguard

import com.example.zhengdao.baopu.state.bearing.BearingOutcome
import com.example.zhengdao.baopu.state.bearing.BearingReach
import com.example.zhengdao.baopu.state.bearing.BearingReachState
import com.example.zhengdao.baopu.state.form.BodyState
import com.example.zhengdao.baopu.state.geometry.Environment

internal object ReachGuard {

    const val SOURCE: String =
        "工程前置：拓扑禁触由结构表定死；其余目标先跑 790 区级方位可达，" +
            "UNREACHABLE 直接判不可能，incomplete 记未证明；接触判定只许从 through 的 Passed 分支进门"

    /**
     * 前置唯一入口。拓扑禁触先短路（结构 impossibility，没有可跑的区链）；
     * 其余一律先跑 790，再决定可能／不可能／未证明。
     */
    fun precheck(
        body: BodyState,
        env: Environment,
        intent: TouchIntent,
    ): ReachGuardResult {
        val point = (intent.to as? ReachTarget.Point)?.point
        if (point != null) {
            val row = TopologyForbidden.of(intent.from, point)
            if (row != null) {
                return ReachGuardResult(
                    ReachVerdict.IMPOSSIBLE,
                    ReachImpossibility.fromTopology(row),
                    "拓扑表命中：${intent.ref}",
                )
            }
            return ReachGuardResult(
                ReachVerdict.UNPROVEN,
                ReachImpossibility.fromIncomplete(listOf("区目标（点对目标不在 790 的区表）")),
                "点对目标 ${intent.ref} 无区可跑 790，不冒充可达",
            )
        }
        val zoneId = (intent.to as ReachTarget.Zone).zoneId
        val outcome = BearingReach.judge(
            body,
            env,
            zoneId = zoneId,
            bearing = intent.bearing,
            distance = intent.distance,
        )
        return ofBearing(outcome, intent)
    }

    /** 把 790 的二选一出口翻成本层三态；不重跑、不重算，只读已出的结论对象。 */
    private fun ofBearing(outcome: BearingOutcome, intent: TouchIntent): ReachGuardResult = when (outcome) {
        is BearingOutcome.Incomplete -> ReachGuardResult(
            ReachVerdict.UNPROVEN,
            ReachImpossibility.fromIncomplete(outcome.incomplete.missing),
            "790 缺轴：${intent.ref}",
        )
        is BearingOutcome.Judged -> when (outcome.verdict.state) {
            BearingReachState.UNREACHABLE -> ReachGuardResult(
                ReachVerdict.IMPOSSIBLE,
                ReachImpossibility.fromBearing(outcome.verdict),
                "790 判不可达：${intent.ref}",
            )
            else -> ReachGuardResult(
                ReachVerdict.POSSIBLE,
                null,
                "790 判可达（${outcome.verdict.state.name}）：${intent.ref}",
            )
        }
    }

    /**
     * 接触判定的唯一进门路径：先跑前置闸，只有 POSSIBLE 才调 [determine]；
     * 不可能／未证明连调的机会都不给（结构上绕不过 790）。
     */
    fun <T> through(
        body: BodyState,
        env: Environment,
        intent: TouchIntent,
        determine: () -> T,
    ): ReachGate<T> {
        val gate = precheck(body, env, intent)
        return if (gate.verdict == ReachVerdict.POSSIBLE) {
            ReachGate.Passed(determine())
        } else {
            ReachGate.Stopped(gate)
        }
    }
}
