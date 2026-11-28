// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百五十六批 · 物理单：一张单子把四类档位与两道前置结论摆齐。
// 惯性、形变是**查既有档**得到的派生量；支撑、形态由装配层按体位与观察给档。
// 可达（902 取 655）与穿模（901）只读结论，本包不重判、不重算。
package com.example.zhengdao.baopu.state.physics

import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard
import com.example.zhengdao.baopu.state.geometry.Reachability
import com.example.zhengdao.baopu.state.impact.AreaTier
import com.example.zhengdao.baopu.state.impact.MassTier
import com.example.zhengdao.baopu.state.topography.DepthGrade

/**
 * 同场一个人的物理读数单。
 *
 * @param volume 924 volumeTier 的只读投影，本包不造档、不求值
 * @param depth 866 的厚档（凸凹属形状，不进形变档）
 * @param contact 895 的接触面积档；917 未落地，不替它造档
 * @param reach 902 既有可达三态的结论，只读
 * @param penetration 901 既有穿模结论，只读
 * @param note 形态说明；干净与否由 [PhysicsChecks] 出账，构造期不替判据说话
 */
internal data class PhysicsSheet(
    val roleId: String,
    val mass: MassTier,
    val volume: VolumePort,
    val depth: DepthGrade,
    val contact: AreaTier,
    val load: LoadPath,
    val curvature: CurvatureTier,
    val torsion: TorsionTier,
    val reach: Reachability.State,
    val penetration: Boolean,
    val note: String = "",
) {
    init {
        require(roleId.isNotBlank()) { "角色缺标识：结论点名不了" }
    }

    /** 查表得到，不在本包求值。 */
    val inertia: InertiaTier get() = PhysicsCatalog.inertia(mass, volume)

    /** 查表得到，不在本包求值。 */
    val deform: DeformTier get() = PhysicsCatalog.deform(depth, contact)

    /**
     * 一行物理快照：这是唯一出口，出门前过 805 的两道闸。
     * 带病因或数值的说明不会从这里漏出去——判据先出账，出口再拦一次。
     */
    fun line(): String {
        val text = listOf(
            PhysicsDimId.INERTIA_TIER.label + "=" + inertia.label,
            PhysicsDimId.DEFORM_TIER.label + "=" + deform.label,
            PhysicsDimId.LOAD_PATH.label + "=" + load.label,
            PhysicsDimId.CURVATURE.label + "=" + curvature.label,
            PhysicsDimId.TORSION.label + "=" + torsion.label,
        ).joinToString("｜") + "\n" +
            "可达=" + reachLabel(reach) + "｜穿模=" + (if (penetration) "有" else "无") +
            (if (note.isEmpty()) "" else "\n说明=" + note)
        BodyPartGuard.rejectMeasures(text)
        BodyPartGuard.rejectDiagnosis(text)
        return text
    }

    private fun reachLabel(state: Reachability.State): String = when (state) {
        Reachability.State.REACHABLE -> "可达"
        Reachability.State.UNREACHABLE -> "不可达"
        Reachability.State.UNKNOWN -> "未证明"
    }
}
