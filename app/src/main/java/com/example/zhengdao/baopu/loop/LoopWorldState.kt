// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段A · 世界状态只读读数（769 未做 ⇒ 本单按 766 State 口径落最小只读入账）。
//
// 只读、不改世界模型：活动/重量/方向走 WorldModel 门面（门面转发 SimStep 既有只读读数），
// 最近一次推演读数取 WorldSimRuntime.lastReading()（其 trace 来自 WorldModel.simulate ⇒
// SimEngine.advance ⇒ SimStep.run）。唯一副作用是调用方把返回值写进事件账（WORLD_STATE 行）。
package com.example.zhengdao.baopu.loop

import com.example.zhengdao.baopu.state.activity.ActivityView
import com.example.zhengdao.baopu.state.bodyparts.WeightMassView
import com.example.zhengdao.baopu.worldmodel.WorldModel
import com.example.zhengdao.baopu.worldmodel.WorldSimRuntime

/** 一轮的世界状态只读读数（最小入账字段；全部原样来自门面/推演 trace，不加工不推断）。 */
internal data class WorldStateRead(
    val activityGrades: List<String>,
    val activityWindow: String,
    val activitySource: String,
    val weightMassSource: String,
    val weightVolume: List<String>,
    val rankDirection: String,
    val sim: WorldSimRuntime.SimReading?,
)

/** 769 未做时的最小只读入账口径：WorldModel 门面可读、SimStep 可达、Sim trace 可取。 */
internal object LoopWorldState {

    fun read(): WorldStateRead {
        val activity: ActivityView = WorldModel.activityFrequency()   // WorldModel.kt:238 → SimStep.kt:790
        val weight: WeightMassView = WorldModel.weightMassVolume()    // WorldModel.kt:189 → SimStep.kt:632
        val rank: String = WorldModel.rankDirection()                 // WorldModel.kt:196 → SimStep.kt:706
        return WorldStateRead(
            activityGrades = activity.grades,
            activityWindow = activity.window,
            activitySource = activity.source,
            weightMassSource = weight.source,
            weightVolume = weight.volume,
            rankDirection = rank,
            sim = WorldSimRuntime.lastReading(),                      // ← WorldSimRuntime.kt:135 WorldModel.simulate
        )
    }
}