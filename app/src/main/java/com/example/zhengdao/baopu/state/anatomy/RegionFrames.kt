// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百一十九批 · G1 各区域 LocalFrame：表驱动的父子关系，方向语义只用 916 parentFromChild。
// 只登记"帧身份 + 父子边"，不承载形态(G2)、不承载拓扑实例(G3)、不写任何几何数值。
// 防环/单根委托 916 FrameGraph.validate；世界位姿与相对变换只委托 916 Transform3。
package com.example.zhengdao.baopu.state.anatomy

import com.example.zhengdao.baopu.state.geometry.FrameEdge
import com.example.zhengdao.baopu.state.geometry.FrameGraph
import com.example.zhengdao.baopu.state.geometry.FrameId
import com.example.zhengdao.baopu.state.geometry.Transform3

/** 一条区域帧父子边（父 key ← 子 key），key 用字符串表驱动，避免造区域实例。 */
internal data class RegionFrameEdge(val parentKey: String, val childKey: String)

/** 一个区域局部帧：身份 + 父身份 + 一个 parentFromThis 变换（916 唯一方向语义）。 */
internal data class RegionLocalFrame(
    val frameId: FrameId,
    val parentFrameId: FrameId,
    val parentFromThis: Transform3,
)

/**
 * 区域帧解析器（919 的 FrameResolver 角色）：经 916 [FrameGraph] 校验父子链可达 world 且无环，
 * 经 916 [Transform3] 做 parentFromChild 方向的世界位姿/相对变换。不自带第二套变换实现。
 */
internal object RegionFrames {

    /** 父子边表：world ← pelvis ← perineum ← penis ← glans(末截面)。单根 world，无环。 */
    private val edges: List<RegionFrameEdge> = listOf(
        RegionFrameEdge("world", "pelvis"),
        RegionFrameEdge("pelvis", "perineum"),
        RegionFrameEdge("perineum", "penis"),
        RegionFrameEdge("penis", "glans"),
    )

    /** key → 916 FrameId（world 是唯一特例，其余为 part:key）。 */
    private fun frameOf(key: String): FrameId =
        if (key == "world") FrameId.WORLD else FrameId.PART(key)

    /** 全部区域帧；本单 parentFromThis 恒为单位（真值留给 G2 注入）。 */
    fun frames(): List<RegionLocalFrame> = edges.map { e ->
        RegionLocalFrame(frameOf(e.childKey), frameOf(e.parentKey), Transform3.IDENTITY)
    }

    /** 区域帧数（接线读数用）。 */
    fun frameCount(): Int = edges.size

    /** 经 916 FrameGraph 校验：单根 world、每帧至多一父、无环。 */
    fun validate(): FrameGraph.Report = FrameGraph.validate(edges.map { e ->
        FrameEdge(frameOf(e.parentKey), frameOf(e.childKey))
    })

    /** world ← frame 的位姿：沿父链自底向上 then，步长守卫防环（校验之外再兜一层）。 */
    fun worldTransform(frameId: FrameId): Transform3 = worldTransform(frameId) { Transform3.IDENTITY }

    /**
     * 可注入每帧 parentFromThis 的世界位姿（协变性测试喂非单位变换用）。
     * 累积顺序：T(pelvis).then(T(perineum)).then(...) = world ← frame。
     */
    fun worldTransform(
        frameId: FrameId,
        parentFromThisOf: (FrameId) -> Transform3,
    ): Transform3 {
        var acc = Transform3.IDENTITY
        var cur = frameId
        var remaining = edges.size
        while (cur != FrameId.WORLD && remaining > 0) {
            val edge = edges.first { frameOf(it.childKey) == cur }
            acc = parentFromThisOf(cur).then(acc)
            cur = frameOf(edge.parentKey)
            remaining -= 1
        }
        return acc
    }

    /**
     * 把某帧坐标下的点搬到 world：唯一入口是 916 的 [Transform3.parentFromChild]，
     * 对应锚点[RegionAnchor]的换算用途。本包不写第二套点变换。
     */
    fun toWorld(
        point: com.example.zhengdao.baopu.state.geometry.Vec3,
        frameId: FrameId,
        parentFromThisOf: (FrameId) -> Transform3,
    ): com.example.zhengdao.baopu.state.geometry.Vec3 =
        worldTransform(frameId, parentFromThisOf).parentFromChild(point)

    /** frame ← 目标帧 的相对变换（两帧世界位姿相消），方向仍是 parentFromChild 语义。 */
    fun relativeTransform(
        from: FrameId,
        to: FrameId,
        parentFromThisOf: (FrameId) -> Transform3,
    ): Transform3 = worldTransform(from, parentFromThisOf).inverse()
        .then(worldTransform(to, parentFromThisOf))

    /** 对骨盆施加刚体变换 G：各帧世界位姿左乘 G（G.then），拓扑边表原样不动。 */
    fun applyRigid(
        frameId: FrameId,
        rigid: Transform3,
        parentFromThisOf: (FrameId) -> Transform3,
    ): Transform3 = rigid.then(worldTransform(frameId, parentFromThisOf))
}
