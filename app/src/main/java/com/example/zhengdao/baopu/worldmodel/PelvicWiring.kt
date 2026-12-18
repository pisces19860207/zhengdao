// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百一十九批 · G1 骨盆 Frame 与区域锚点的"可读"接线：把 geometry 契约上的帧/锚点
// 只读诊断收进世界模型门面（WorldModel.pelvicFrame）与推演引擎（SimStep stagePose 留痕）。
// 只读、不落维、不改档、不重写 892 的任何一步。
package com.example.zhengdao.baopu.worldmodel

import com.example.zhengdao.baopu.state.anatomy.PelvicFrame
import com.example.zhengdao.baopu.state.anatomy.RegionAnchors
import com.example.zhengdao.baopu.state.anatomy.RegionFrames

/**
 * 骨盆 Frame 只读读数。纯函数：同输入必得同输出，不含浮点字面量、时钟、随机。
 * 返回可读诊断，供门面回显与推演留痕；不做判定、不写状态。
 */
internal object PelvicWiring {

    /** 身份行：钉住唯一骨盆帧、父系 world、帧数、锚点两端。 */
    fun identityLine(): String =
        PelvicFrame.line() + ",regions=" + RegionFrames.frameCount() +
            ",anchors=" + RegionAnchors.line()

    /** 帧图校验行：委托 616→916 的 FrameGraph（本单只回显，不另判）。 */
    fun graphLine(): String {
        val report = RegionFrames.validate()
        return "骨盆Frame[919]:graphOk=" + report.ok + ",roots=" + report.roots.size
    }

    /** 默认读数（无输入时用）：身份行；确定性纯串。 */
    fun defaultLine(): String = identityLine()
}
