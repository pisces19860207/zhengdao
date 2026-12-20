// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百五十批 · 950 左右相拟真用户的中性只读口（用户 12-17 定：接入推演引擎与世界模型）。
// 推演引擎（state/simulate）与世界模型门面（worldmodel）被 R8 闸禁止直接引用画像包，
// 所以经这里转发一行只读口径；不落账、不进八阶段、不写任何 SimLevel、不猜口味。
package com.example.zhengdao.baopu.userprofile

import com.example.zhengdao.baopu.state.profile.SimulatedUserReading

internal object SimulatedUserReadPort {

    /** 只读回显：三源/词表/三层 TTL/双相/冷启动/回看口径（确定性一行）。 */
    fun line(): String = SimulatedUserReading.line()
}