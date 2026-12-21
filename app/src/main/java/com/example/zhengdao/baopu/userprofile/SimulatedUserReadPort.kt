// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百五十批 · 950 左右相拟真用户的中性只读口（用户 12-17 定：接入推演引擎与世界模型）。
// 推演引擎（state/simulate）与世界模型门面（worldmodel）被 R8 闸禁止直接引用画像包，
// 所以经这里转发一行只读口径；不落账、不进八阶段、不写任何 SimLevel、不猜口味。
//
// 第一千四百四十九批：接上真反馈闭环的落盘账——每次读盘折算动态视图绑给
// [SimulatedUserReading]，无数据/未装配 ⇒ 冷启动中立/absent 行；仍只读、不写账。
package com.example.zhengdao.baopu.userprofile

import com.example.zhengdao.baopu.state.profile.SimulatedUserReading

internal object SimulatedUserReadPort {

    /** 只读回显：先按落盘账刷新动态视图，再转发口径行（冷启动中立/absent；有数据给三率与计数）。 */
    fun line(): String {
        val view = runCatching { SimulatedUserStore.viewNow() }.getOrNull()
        SimulatedUserReading.bind(view)
        return SimulatedUserReading.line()
    }
}
