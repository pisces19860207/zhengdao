// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百九十二批 · 推演引擎：步长、步数上限、一拍的时间跨度、全部错误码。
//
// 四件事写死在一处，别处不许再写第二份：
//   ① 步长 = 1 拍（[STEP]）——引擎不接受"这一次跨两拍"这种入参；
//   ② 步数上限 = 6（[MAX_STEPS]）——与 730 的 `ThermoClock.MAX_STEPS` 同一读数（测试钉住两处相等）；
//   ③ 一拍的时间跨度 = 825 的「分钟级」（[BEAT_SPAN]）——引擎不造第二个时间系统；
//   ④ 错误码（[SimCodes]）——拒绝与冲突各自一个码，报告与测试都按码点名，不按文案匹配。
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.baopu.state.causal.Span825

/** 推演的节拍与上限。全部是常量，没有一处从环境或时钟读出来。 */
internal object SimClock {

    /** 固定步长：一拍。 */
    const val STEP = 1

    /** 步数上限：一次推演最多 6 拍（与 730 同口径）。 */
    const val MAX_STEPS = 6

    /**
     * 一拍在 825 四档里落哪一档。
     *
     * 为什么是「分钟级」：一拍是场景里最短的一次推进，滞后项按 825 的档序排队，
     * 6 拍之内跨不到「小时级」——这不是限制，是**不许把拍换算成小时**：
     * 换算一出现，就冒出了第二套时间系统（835 §二禁的就是这个）。
     */
    val BEAT_SPAN: Span825 = Span825.MINUTES
}

/** 全部拒绝／冲突码。测试与报告按码点名。 */
internal object SimCodes {

    /** 走完的终局码。 */
    const val OK = "SIM-OK"

    /** 一拍都没给：推演口不是"空转成功"。 */
    const val NO_BEAT = "SIM-NO-BEAT"

    /** 步数上限被调到 1..6 之外：不许绕过上限。 */
    const val STEP_CAP = "SIM-STEP-CAP"

    /** 请求超过上限：明确拒绝，不截断、不续推。 */
    const val STEP_LIMIT = "SIM-STEP-LIMIT"

    /** 部件入参的步长不是 1 拍：引擎步长固定，不替调用方改值。 */
    const val STEP_SIZE = "SIM-STEP-SIZE"

    /** 部件自己判红（730/780/806/825/835 任一处）：红不出值，引擎不替它圆场。 */
    const val PART_RED = "SIM-PART-RED"

    /** 同一拍两个部件对同一维给出不同档：报冲突，不静默取一。 */
    const val CONFLICT = "SIM-CONFLICT"

    /** 档值越界：写进来的档不在该维闭集里。 */
    const val DIM_RANGE = "SIM-DIM-RANGE"
}