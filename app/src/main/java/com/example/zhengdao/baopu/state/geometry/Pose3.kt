// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百一十六批 · G-1 空间坐标与变换契约 ③：位姿（身份 + 变换）。
// ⚠️ 与 865 的 `state/frame/`（骨点目录／骨性标志）无关。
package com.example.zhengdao.baopu.state.geometry

/**
 * 位姿 = 坐标系身份 [frameId] + 一个 [parentFromThis] 变换。
 *
 * 判据④：不重复定义 [Transform3]——本类**只持两个字段**（一个 [FrameId]、一个
 * [Transform3]），没有自己的 offset/rotation/点数组；所有换算委托 [parentFromThis]。
 * 命名 `parentFromThis` 与 [Transform3.parentFromChild] 同一种方向语义：
 * "把 this 系的点搬到其父系"。
 */
data class Pose3(
    val frameId: FrameId,
    val parentFromThis: Transform3,
) {
    /** 把 this 系的点搬到父系（薄封装，不重算）。 */
    fun toParent(pointInThis: Vec3): Vec3 = parentFromThis.parentFromChild(pointInThis)

    companion object {
        /** 某帧位于父系原点的单位位姿。 */
        fun atOrigin(frameId: FrameId): Pose3 = Pose3(frameId, Transform3.IDENTITY)
    }
}

/**
 * 点引用：判据②要求不做全泛型 `Point3<TFrame>`。
 * 点的帧身份用运行时字段 [frameId] 表达，几何量仍是朴素 [Vec3]；
 * 热点路径允许直接用 Vec3 + [GeometryContext]（不额外包一层）。
 */
data class PointRef(val frameId: FrameId, val vec: Vec3)
