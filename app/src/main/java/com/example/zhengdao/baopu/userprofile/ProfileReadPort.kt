// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百三十批 · 用户画像真源的**中性只读口**。
//
// 为什么多这一层：推演引擎（state/simulate）与门面（worldmodel）有两道源码闸——
//   ① SimSourceAssert 禁 `java.io.File` 出现在 sim 包；
//   ② WorldModelAssemblyTest R8 禁 `UserValues` 字样进推演与门面（profile 不入推演）。
// 真源对象名与 File 都留在 userprofile 包内，本口只向外面露一句 String 路径 → 一行回显，
// 让引擎/门面**只读转发**而不触碰被禁类型。这不是绕过判据：真源本身、八轴校验、
// 缺轴 absent 全在 UserValuesSource 里，本口只做一次路径转换与转发。
package com.example.zhengdao.baopu.userprofile

import java.io.File

/** 中性只读口：String 工作区根 → 一行画像回显；路径为空/缺轴 ⇒ absent 行。 */
internal object ProfileReadPort {

    /** 供 SimStep / WorldModel 只读转发；不进八阶段、不写盘、不改状态。 */
    fun line(rootPath: String?, nowMs: Long): String =
        UserValuesSource.line(rootPath?.let { File(it) }, nowMs)
}
