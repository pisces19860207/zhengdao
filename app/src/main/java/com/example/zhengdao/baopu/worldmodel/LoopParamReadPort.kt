// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十七批 · 生效参数只读中性口：把 CONFLICT 上浮门槛挂到世界模型读数面。
// 只回显整数档，不碰判定、不写状态、不进八阶段；Sim 包经此口读数，不把文件/浮点类型带进推演。
package com.example.zhengdao.baopu.worldmodel

import com.example.zhengdao.baopu.loop.LoopEscalation
import java.io.File

/** 1447：生效参数 CONFLICT_SURFACE_MIN 的中性只读口，供推演引擎/世界模型门面查询。 */
internal object LoopParamReadPort {

    /**
     * 现读生效档 1/2/3；路径缺、账读不出或没人批过 ⇒ 默认 1（行为不变）。
     * 只返回整数，不把文件与浮点类型带进 Sim 包（守 Sim 禁字闸）。
     */
    fun conflictSurfaceMin(rootPath: String?): Int =
        if (rootPath.isNullOrBlank()) LoopEscalation.CONFLICT_SURFACE_MIN_DEFAULT
        else LoopEscalation.conflictMinOf(File(rootPath))
}
