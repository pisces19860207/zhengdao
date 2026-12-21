// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百三十二批 · 决策负载度量的中性只读口（用户 12-17 定：接入推演引擎与世界模型）。
// 推演引擎（state/simulate）与世界模型门面（worldmodel）被 R8 闸禁止直接引用画像包，
// 所以经这里转发一行只读口径；不落账、不进八阶段、不写任何 SimLevel。
package com.example.zhengdao.baopu.userprofile

import com.example.zhengdao.baopu.state.profile.DecisionLoadMetrics

internal object DecisionLoadReadPort {

    /** 只读回显：decisionRounds/redundantInference/suppressedPops 三读数口径与健康带（确定性一行）。 */
    fun line(): String = DecisionLoadMetrics.line()
}