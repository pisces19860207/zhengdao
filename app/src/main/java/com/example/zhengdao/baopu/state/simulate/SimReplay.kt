// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百九十二批 · 推演引擎：回放（判据②）。
//
// 两件事分开做，谁也替不了谁：
//   · [fold] **只吃 trace 的"写"**：从起点状态起，把每拍落下的那几条档一条条折上去，
//     折出来的终态必须与引擎当时返回的终态**逐字节一致**。这条一红，就说明"trace 少记了一笔
//     写"或者"引擎写了没记账"——trace 就不再是账。
//   · [rerun] **拿 trace 里的入参再跑一遍**：同入参同 trace，用来证明"同输入同输出"。
//
// 两条都不读时钟、不读随机、不重新判任何一次——回放就是把**记下来的事实**重放一遍。
package com.example.zhengdao.baopu.state.simulate

internal object SimReplay {

    /**
     * 从起点折出终态：每拍按记录次序把 [BeatTrace.wrote] 折进档表。
     *
     * 档表之外的槽（各部件产出）**不重算**，直接取 trace 里最后留下的那一份——
     * 它们是"下一拍要喂给下游的原料"，不是判定结论，没有"算第二遍"这回事。
     */
    fun fold(trace: SimTrace, initial: SceneState): SceneState {
        var state = initial
        trace.steps.forEach { step ->
            state = state.copy(
                beat = step.beat,
                levels = mergeLevels(state.levels, step.wrote),
                env = step.slots.env,
                thermo = step.slots.thermo,
                fluid = step.slots.fluid,
                pose = step.slots.pose,
                log = step.slots.log,
                carry = step.slots.carry,
            )
        }
        return state
    }

    /**
     * 拿 trace 里记的入参重跑一遍。
     *
     * 注意：重跑走的是**同一个** [SimEngine.advance]，不是另一条简化路径——
     * 否则"回放一致"证明的只是"两条路径写得一样"，不是"推演是确定性的"。
     */
    fun rerun(trace: SimTrace, initial: SceneState, maxSteps: Int = SimClock.MAX_STEPS): SimRun =
        SimEngine.advance(initial, trace.beats, maxSteps)

    /** 把一次推演折到第 [upto] 拍（含）：给"回放到第 N 拍"用。 */
    fun foldTo(trace: SimTrace, initial: SceneState, upto: Int): SceneState =
        fold(trace.copy(steps = trace.steps.filter { it.beat <= upto }), initial)
}