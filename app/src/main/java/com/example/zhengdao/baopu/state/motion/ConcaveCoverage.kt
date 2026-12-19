// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 第一千四百零三批 · 凹形几何覆盖扩盘：把真实凹形部位接进 concaveParts。
//
// 1353 把 concaveParts 接进 901 姿态闸，但名单只有 core，而 core 与全部四肢段在
// RigGeometry.ADJACENT 里天然相邻 —— coarseMiss 逐对跳过，默认生产骨架下凹形降级
// 是死代码。本单把名单扩到有真实几何承载的凹形段（胯/腹股沟 → thigh_l / thigh_r），
// 并为它们装配复合代理：注册后 coarseMiss 跳过（粗凸代理的「没碰到」不再算数），
// 碰撞判定改走 895 复合代理，合法凹口穿越与真实穿模由此分得开。
package com.example.zhengdao.baopu.state.motion

import com.example.zhengdao.baopu.state.geometry.CompoundDecompose
import com.example.zhengdao.baopu.state.geometry.CompoundProxy
import com.example.zhengdao.baopu.state.geometry.PartSpec
import com.example.zhengdao.baopu.state.geometry.Vec3

/** 一处真实凹形部位：人体区域名 + 生产骨架里的承载段名 + 凹口几何说明。 */
internal data class ConcaveSite(
    val region: String,
    val carrier: String,
    val notch: String,
)

/**
 * 凹形部位真相源与复合代理工厂。
 *
 * [SITES] 只收「承载段真实存在于 [RigGeometry.segments]」的部位——段名必须与段集同源，
 * 另造的 id 在 coarseMiss 里永远不命中，只会又是纸面保护。[UNWIRED] 记骨架暂不支持的部位。
 *
 * [compoundsFor] 按 [PartSpec] 规则化分解（895 现成算法，零另造）：主干沿大腿轴、分支沿
 * 前后轴，L 形凹口开在两轴夹角内侧；档位决定 joint 高度。块数恒在 2..6，同输入逐位一致。
 */
internal object ConcaveCoverage {

    /** 胯部/腹股沟：躯干下端与大腿根交界的凹口，承载段是左右大腿上端。 */
    val SITES: List<ConcaveSite> = listOf(
        ConcaveSite("胯部/腹股沟·左", "thigh_l", "大腿轴(0,-1,0)与前后轴(0,0,1)的L形凹口内侧"),
        ConcaveSite("胯部/腹股沟·右", "thigh_r", "大腿轴(0,-1,0)与前后轴(0,0,1)的L形凹口内侧"),
    )

    /** 已接部位承载段集合（去重），作为 CONCAVE_PARTS 的扩盘来源。 */
    val PARTS: Set<String> = SITES.map { it.carrier }.toSet()

    /**
     * 暂未接的真实凹形区域，原因写死在档位里：骨架七段没有上臂/肩、也没有颈/头段，
     * 凹口没有承载段，硬塞段名只会不命中。要接须先扩 [RigGeometry.segments] 与 ADJACENT。
     */
    val UNWIRED: List<Pair<String, String>> = listOf(
        "腋下" to "骨架无上臂/肩段，凹口无承载段",
        "颈侧" to "骨架无颈/头段，凹口无承载段",
    )

    private const val THIGH_SCALE_CM: Double = 45.0
    private const val LEFT_X_CM: Double = -10.0
    private const val RIGHT_X_CM: Double = 10.0

    /** 大腿轴：从髋点向下（与 RigGeometry.segments 的 thigh 胶囊同向）。 */
    private val SPINE_DIR = Vec3(0.0, -1.0, 0.0)

    /** 分支轴：前后向，与大腿轴正交，凹口落在两者夹角内侧。 */
    private val BRANCH_DIR = Vec3(0.0, 0.0, 1.0)

    /**
     * 生产复合代理工厂：按当前强度档把 [SITES] 每个承载段分解成复合代理。
     * 块数由 [CompoundDecompose] 规则化生成（凹深满档 2，其余 0 ⇒ 4 块），恒在 2..6。
     */
    fun compoundsFor(intensity: Int): Map<String, CompoundProxy> {
        val hipY = RigGeometry.hipY(intensity)
        return SITES.associate { site ->
            val x = if (site.carrier == "thigh_l") LEFT_X_CM else RIGHT_X_CM
            val spec = PartSpec(
                id = site.carrier,
                joint = Vec3(x, hipY, 0.0),
                spineDir = SPINE_DIR,
                branchDir = BRANCH_DIR,
                scaleCm = THIGH_SCALE_CM,
                notchTier = 2,
                bodyFatTier = 0,
                muscleTier = 0,
                skeletonTier = 0,
            )
            site.carrier to CompoundDecompose.decompose(spec)
        }
    }
}
