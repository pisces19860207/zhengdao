// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百一十六批 · G-1 坐标契约的"可读"接线：把 geometry 契约的只读诊断
// 收进世界模型门面（经 WorldModel.coord）与推演引擎（SimStep stagePose 留痕）。
// 只读、不落维、不改档、不重写 892 的任何一步。
package com.example.zhengdao.baopu.worldmodel

import com.example.zhengdao.baopu.state.geometry.FrameId
import com.example.zhengdao.baopu.state.geometry.GeometryContext
import com.example.zhengdao.baopu.state.geometry.RotationValidator
import com.example.zhengdao.baopu.state.geometry.Rot3
import com.example.zhengdao.baopu.state.geometry.Transform3

/**
 * 坐标契约只读读数。纯函数：同输入必得同输出，不含浮点字面量、时钟、随机。
 * 返回一串可读诊断，供门面回显与推演留痕；不做任何判定、不写任何状态。
 */
internal object CoordWiring {

    /** 契约身份行：钉住"六件 + 唯一方向 + cm 唯一"。 */
    fun identityLine(): String =
        "坐标契约[916]:frames=world/body/part/camera/object,dir=parentFromChild,unit=cm"

    /**
     * 位姿只读诊断：把一个 parentFromChild 变换的可读摘要给出。
     * 只调用既有契约（[RotationValidator.inspect]、[Transform3]），不复制阈值。
     */
    fun poseLine(frame: FrameId, tf: Transform3): String {
        val d = RotationValidator.inspect(tf.rotation)
        return "坐标契约[916]:frame=" + frame.text() +
            ",rightHanded=" + d.rightHanded + ",orthogonal=" + d.orthogonal
    }

    /** 默认读数（无输入时用）：世界系单位位姿。 */
    fun defaultLine(): String = poseLine(FrameId.WORLD, Transform3.IDENTITY)

    /** 语境行：唯一单位 cm（[GeometryContext] 缺省）。 */
    fun contextLine(): String = "坐标契约[916]:unit=" + GeometryContext.DEFAULT.unit.name

    /** 正交自检：委托既有契约，不写阈值。 */
    fun isOrthonormal(r: Rot3): Boolean = RotationValidator.isOrthonormal(r)
}
