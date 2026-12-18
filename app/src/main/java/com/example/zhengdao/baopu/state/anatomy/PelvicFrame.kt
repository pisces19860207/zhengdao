// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百一十九批 · G1 骨盆参考系：唯一，由 916 的 FrameId 表达，父系 = world。
// 只给"帧身份 + 一条父子边 + 单位位姿"，不含几何量、不含形态(G2)、不含拓扑实例(G3)。
// 方向语义只走 916 Transform3.parentFromChild；本包不写第二套变换。
package com.example.zhengdao.baopu.state.anatomy

import com.example.zhengdao.baopu.state.geometry.FrameEdge
import com.example.zhengdao.baopu.state.geometry.FrameId
import com.example.zhengdao.baopu.state.geometry.Pose3
import com.example.zhengdao.baopu.state.geometry.Transform3

/**
 * 骨盆参考系（919 G1）：全仓唯一的骨盆帧，用 object 单例保证"唯一"。
 *
 * 身份取 916 部位系 [FrameId.PART]("pelvis")；父系固定 [FrameId.WORLD]；
 * 两者组成唯一一条 [FrameEdge]。位姿取 916 [Pose3.atOrigin]（单位变换），
 * 即"骨盆系位于 world 原点"——真值留给姿态批(G2)注入，本单不造数值。
 */
internal object PelvicFrame {

    /** 骨盆帧身份：part:pelvis。 */
    val frameId: FrameId = FrameId.PART("pelvis")

    /** 父系：世界系（唯一根，见 916 FrameGraph）。 */
    val parent: FrameId = FrameId.WORLD

    /** 唯一那条父子边 world ← pelvis。 */
    val edge: FrameEdge = FrameEdge(parent, frameId)

    /** 骨盆系单位位姿：委托 916 Pose3，不重定义 offset/rotation。 */
    val pose: Pose3 = Pose3.atOrigin(frameId)

    /** 只读诊断行（供门面与推演留痕），确定性纯串。 */
    fun line(): String = "骨盆Frame[919]:frame=" + frameId.text() + ",parent=" + parent.text()
}
