// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百一十九批 · G1 锚点：rootAnchor(接骨盆) · distalAnchor(接末截面)。
// 锚点带 frameId + Vec3，用 916 的 PointRef 表达，不用裸 Vec3；不含任何几何数值。
package com.example.zhengdao.baopu.state.anatomy

import com.example.zhengdao.baopu.state.geometry.FrameId
import com.example.zhengdao.baopu.state.geometry.PointRef
import com.example.zhengdao.baopu.state.geometry.Vec3

/** 锚点角色：根接骨盆，末接末端截面。闭集两档，不靠序号推断。 */
internal enum class AnchorRole { ROOT, DISTAL }

/**
 * 区域锚点 = 角色 + 916 [PointRef]（帧身份 + 该帧下的一点）。
 * 判据：不持裸 Vec3 字段——几何量经 [point] 的 frameId 绑定，防止跨帧误用。
 */
internal data class RegionAnchor(
    val role: AnchorRole,
    val point: PointRef,
)

/** 锚点目录：root 落骨盆帧原点，distal 落末截面(glans)帧原点。只读、无数值。 */
internal object RegionAnchors {

    fun rootAnchor(): RegionAnchor = RegionAnchor(
        AnchorRole.ROOT,
        PointRef(PelvicFrame.frameId, Vec3.ZERO),
    )

    fun distalAnchor(): RegionAnchor = RegionAnchor(
        AnchorRole.DISTAL,
        PointRef(FrameId.PART("glans"), Vec3.ZERO),
    )

    fun all(): List<RegionAnchor> = listOf(rootAnchor(), distalAnchor())

    /** 只读诊断行（供门面与推演留痕），确定性纯串。 */
    fun line(): String = all().joinToString(";") { it.role.name + "@" + it.point.frameId.text() }
}
