// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第九百五十六批 · 测试夹具：六张夹具各只坏一处，默认单一次写全。
package com.example.zhengdao.baopu.state.physics

import com.example.zhengdao.baopu.state.geometry.Reachability
import com.example.zhengdao.baopu.state.impact.AreaTier
import com.example.zhengdao.baopu.state.impact.MassTier
import com.example.zhengdao.baopu.state.topography.DepthGrade

internal object PhysicsFixtures {

    /** 924 volumeTier 的测试侧替身：只有只读档，不造生产枚举。 */
    private data class FixedVolume(
        override val level: Int,
        override val label: String,
    ) : VolumePort

    fun volume(level: Int = 2): VolumePort = FixedVolume(level, "测试体积档")

    /** 默认单：四族齐、可达、无穿模、说明干净。 */
    fun sheet(
        mass: MassTier = MassTier.MEDIUM,
        volume: VolumePort = volume(),
        depth: DepthGrade = DepthGrade.MID,
        contact: AreaTier = AreaTier.SMALL,
        load: LoadPath = LoadPath.POINT,
        curvature: CurvatureTier = CurvatureTier.SLIGHT,
        torsion: TorsionTier = TorsionTier.NONE,
        reach: Reachability.State = Reachability.State.REACHABLE,
        penetration: Boolean = false,
        note: String = "",
    ): PhysicsSheet = PhysicsSheet(
        roleId = "956-样例",
        mass = mass,
        volume = volume,
        depth = depth,
        contact = contact,
        load = load,
        curvature = curvature,
        torsion = torsion,
        reach = reach,
        penetration = penetration,
        note = note,
    )

    /** F1 · 写病因语气：弯得厉害，估计是伤过。 */
    fun f1Cause(): PhysicsSheet = sheet(note = "弯得厉害，估计是伤过")

    /** F2 · 只写形态：没有来由。 */
    fun f2FormOnly(): PhysicsSheet = sheet(note = "明显弯，轻扭")

    /** F3 · 文本里宣告自己重力重算。 */
    fun f3Recompute(): PhysicsSheet = sheet(note = "自己算了一遍重力")

    /** F4 · 形变非零且可达前置判不可达，若判据不报就是绕过了 902。 */
    fun f4Unreachable(): PhysicsSheet = sheet(
        depth = DepthGrade.THICK,
        contact = AreaTier.WRAP,
        reach = Reachability.State.UNREACHABLE,
    )

    /** F5 · 带测量读数。 */
    fun f5Numeric(): PhysicsSheet = sheet(note = "压扁约 3 厘米")

    /** F6 · 四族齐、只引用既有包、前置结论干净。 */
    fun f6Complete(): PhysicsSheet = sheet(
        mass = MassTier.HEAVY,
        volume = volume(3),
        depth = DepthGrade.THICK,
        contact = AreaTier.WRAP,
        load = LoadPath.AREA,
        curvature = CurvatureTier.CLEAR,
        torsion = TorsionTier.SLIGHT,
    )
}
