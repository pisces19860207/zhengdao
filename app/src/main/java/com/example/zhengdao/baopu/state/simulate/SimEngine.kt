// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百九十二批 · 推演引擎：**唯一推演口** advance(世界状态, 几拍) → (新状态, trace)。
//
// 这个口只做四件事，别的都不做：
//   ① **排班**：一拍一拍走，七段顺序由 `SimStep` 定死（这里不决定顺序）；
//   ② **限量**：步数上限 6，超了就当场拒绝——不截断、不续推、"再来一次自动续上"都没有；
//   ③ **收账**：每拍一条 `BeatTrace`，全体收成一条 `SimTrace`；每拍都落，拒绝也落；
//   ④ **收口**：部件判红／同维冲突／步长不对，一律停在这一拍，返回 `Refused`。
//
// 不是什么（派工单 §明确"不是什么"，写在这里免得后来人误会）：
//   · **不是连续物理仿真**：没有积分器、没有微积分、没有连续碰撞检测；一拍就是"按档跳一格"。
//   · **不是预测**：引擎不知道"他三分钟后会怎样"；它只知道"调用方给的第 k 拍发生了什么"。
//   · **不是新判定**：判定留在 657/730/780/806/686/727/810/926/731/835/825 各自的单里；
//     引擎只把它们的档按次序串起来，并把互相矛盾的地方**报出来**。
package com.example.zhengdao.baopu.state.simulate

/** 推演结果：走完（[Done]）或当场拒绝（[Refused]）。两条路都带 trace。 */
internal sealed interface SimRun {

    val trace: SimTrace

    /** 走完了：终态 ＋ 全账。 */
    data class Done(val state: SceneState, override val trace: SimTrace) : SimRun

    /** 拒绝了：拒绝码 ＋ 一句为什么 ＋ 已经走完的那几拍的账。 */
    data class Refused(val code: String, val detail: String, override val trace: SimTrace) : SimRun
}

internal object SimEngine {

    /**
     * 推进 [steps] 拍。
     *
     * @param initial 起点状态（首场用 [SceneState.start]；首场若要带液体体／余量清单，从起点就给）
     * @param beats 每拍的输入，**一拍一项、次序即拍序**（引擎不接受"这一拍跨两拍"）
     * @param maxSteps 调用方自定的上限，只能往小调（1..6）；调大了一律拒绝
     */
    fun advance(
        initial: SceneState,
        beats: List<SimBeat>,
        maxSteps: Int = SimClock.MAX_STEPS,
    ): SimRun {
        val guard = guardOf(beats, maxSteps)
        if (guard != null) return guard
        return walk(initial, beats)
    }

    /** 限量三道闸：上限出界、一拍没给、请求超限。三者都在开跑前判，不跑一半再说。 */
    private fun guardOf(beats: List<SimBeat>, maxSteps: Int): SimRun.Refused? {
        if (maxSteps !in 1..SimClock.MAX_STEPS) {
            return refuse(SimCodes.STEP_CAP, "步数上限只能取 1.." + SimClock.MAX_STEPS + "，收到 " + maxSteps, emptyList())
        }
        if (beats.isEmpty()) {
            return refuse(SimCodes.NO_BEAT, "一拍都没给：推演口不空转", emptyList())
        }
        if (beats.size > maxSteps) {
            return refuse(
                SimCodes.STEP_LIMIT,
                "请求 " + beats.size + " 拍，超过上限 " + maxSteps + "：不推（不截断、不续推）",
                emptyList(),
            )
        }
        return null
    }

    /** 逐拍走。任何一拍收口，就把已经走完的账一起交出去。 */
    private fun walk(initial: SceneState, beats: List<SimBeat>): SimRun {
        var state = initial
        val steps = ArrayList<BeatTrace>()
        beats.forEachIndexed { index, beat ->
            val seq = initial.beat + index + 1
            when (val run = SimStep.run(state, beat, seq)) {
                is StepRun.Ok -> {
                    state = run.state
                    steps.add(run.trace)
                }
                is StepRun.Stop -> {
                    steps.add(run.trace)
                    return SimRun.Refused(run.code, run.detail, traceOf(beats, steps, run.code, run.detail))
                }
            }
        }
        return SimRun.Done(state, traceOf(beats, steps, SimCodes.OK, "走完 " + steps.size + " 拍"))
    }

    private fun traceOf(beats: List<SimBeat>, steps: List<BeatTrace>, code: String, detail: String): SimTrace {
        val conflicts = steps.flatMap { it.conflicts }
        return SimTrace(
            beats = beats,
            steps = steps.toList(),
            conflicts = conflicts,
            code = code,
            detail = detail,
        )
    }

    /** 开跑前的拒绝：一拍拍都没走，账是空的——但账本身要在（拒绝也要可对账）。 */
    private fun refuse(code: String, detail: String, beats: List<SimBeat>): SimRun.Refused =
        SimRun.Refused(code, detail, SimTrace(beats, emptyList(), emptyList(), code, detail))
}