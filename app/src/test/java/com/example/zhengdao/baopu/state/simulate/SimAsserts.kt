// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百九十二批 · 测试小工具：把"应当是走完／应当是拒绝"写成一行，失败时带上终局码。
package com.example.zhengdao.baopu.state.simulate

import org.junit.Assert.assertTrue

/** 断言走完，并交回 [SimRun.Done]（失败时把终局码一起报出来，免得只知道"不是 Done"）。 */
internal fun doneOf(run: SimRun): SimRun.Done {
    assertTrue("应当走完，实际终局码=" + run.trace.code + "｜" + run.trace.detail, run is SimRun.Done)
    return run as SimRun.Done
}

/** 断言拒绝，并交回 [SimRun.Refused]。 */
internal fun refusedOf(run: SimRun): SimRun.Refused {
    assertTrue("应当拒绝，实际终局码=" + run.trace.code, run is SimRun.Refused)
    return run as SimRun.Refused
}