// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百九十二批 · 推演引擎：**唯一**的机读出口（trace 与状态的文本）。
//
// 为什么要有它：判据①要"同输入两次 trace 逐字节一致"，判据②要"回放得到同一终态"——
// 两句话都要落到**同一段文本**上才可判。所以渲染只有这一个出口，别处不许自己拼字符串
// （源码闸钉住：除本文件外不许出现 `fun render(`）。
//
// 文本必须稳：不依赖 HashMap 顺序、不带对象地址、不带墙钟、不带随机数。
package com.example.zhengdao.baopu.state.simulate

internal object SimRenderer {

    /** 一拍的账：拍头 ＋ 六行阶段 ＋ 冲突 ＋ 缺项行。 */
    fun renderBeat(step: BeatTrace): String = buildString {
        append("拍").append(step.beat).append("｜调件 ").append(step.calledCount())
        append("｜写 ").append(step.wrote.size)
        append("｜一致 ").append(step.agreements)
        append("｜冲突 ").append(step.conflicts.size)
        append("｜缺项 ").append(step.pending.size)
        step.stages.forEach { append('\n').append("  ").append(it.line()) }
        step.conflicts.forEach { append('\n').append("  ").append(it.line()) }
        step.pending.forEach { append('\n').append("  ").append(it.line()) }
    }

    /** 一次推演的全账（逐拍，按拍序）。 */
    fun renderTrace(trace: SimTrace): String = buildString {
        append("推演｜").append(trace.code)
        append("｜").append(trace.detail)
        append("｜拍数 ").append(trace.steps.size)
        append("｜冲突 ").append(trace.conflicts.size)
        append("｜缺项 ").append(trace.pendingTotal())
        trace.steps.forEach { append('\n').append(renderBeat(it)) }
    }

    /**
     * 终态的机读一行一段：拍号、档表（按维度声明序、没写过的印「未给」）、四个槽。
     *
     * 「未给」与「0」是两个值：没人写过的维度印「未给」，写过且为零才印 0（825 §二 的口径）。
     */
    fun renderState(state: SceneState): String = buildString {
        append("状态｜拍").append(state.beat).append('\n')
        SimDim.entries.forEach { dim ->
            append(dim.name).append('=').append(state.level(dim)?.toString() ?: "未给").append('\n')
        }
        append("槽｜环境 ").append(state.env?.line() ?: "未给")
        append("｜姿态 ").append(state.pose?.line() ?: "未给")
        append("｜液体 ").append(fluidLine(state))
        append("｜日志 ").append(state.log.events.size).append(" 条")
        append("｜余量 ").append(if (state.carry == null) "未给" else "十项清单")
        state.carry?.let { carry ->
            carry.slots.forEach { append('\n').append("  ").append(it.line()) }
        }
    }

    private fun fluidLine(state: SceneState): String {
        val body = state.fluid ?: return "未给"
        return "量" + body.volume.grade.label + "/黏" + body.viscosity.grade.label +
            "/温" + body.temperature.grade.label + "/干涸" + body.dryness.grade.label
    }
}