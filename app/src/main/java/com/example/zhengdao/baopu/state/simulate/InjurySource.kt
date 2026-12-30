// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百一十九批 · 748 受伤事件分类与后果映射总装给源：727 冲击 + 775 子区 → state/injury 真源。
//
// 只做逐档搬运，不改 748 任何判据阈值与输出词：
//   · 冲击 0–4 经 [InjuryLink.fromImpactTier] → 3 档强度（0 为无事件，绝不补轻档）；
//   · 775 真子区 code 优先经 [InjuryLink.fromSubzoneCode] 有损落到 13 区，
//     否则经 [InjuryLink.fromImpactSiteId] 落 727 粗桶映射；越界 sentinel 返 null（absent）；
//   · 727 七类力逐类映 748 七机制；负压吸吮无对应伤情机制 ⇒ 明确 absent，不硬塞；
//   · 唯一渲染口 [InjurySheet.line] 自动带「非医疗判断」，本层不另拼伤情结论。
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.baopu.state.impact.ForceKind
import com.example.zhengdao.baopu.state.injury.DepthTier
import com.example.zhengdao.baopu.state.injury.InjuryInput
import com.example.zhengdao.baopu.state.injury.InjuryLink
import com.example.zhengdao.baopu.state.injury.InjuryMechanism
import com.example.zhengdao.baopu.state.injury.InjuryProfile
import com.example.zhengdao.baopu.state.injury.InjurySheet

/** 一拍的受击场景输入：775 子区 code 与 727 粗 site id 二选一，均缺 ⇒ absent。
 * 1532：场景因素（子区/部位、深浅、经过轮次）均无静默默认，显式给或显式 null＝缺席/未知；
 * 唯一有意工程默认是 [profile]，理由见其 KDoc。
 */
internal data class InjurySceneInput(
    val force: ForceKind,
    val impactTier: Int,
    val subzoneCode: String?,
    val siteId: String?,
    val depth: DepthTier?,
    val elapsedRounds: Int?,
    /**
     * 唯一有意工程默认：748 中性基线三轴（[InjuryProfile.default]＝耐受中／恢复中／外显明显、无依据）。
     * 来源：748「男性的耐受与恢复档」追加条款 → `InjuryProfile.kt:66-91`，与 748 核心
     * `InjuryInput.profile`（`InjurySheet.kt:15`）同默认；`InjuryChecks.axesIndependent`
     * （`InjuryChecks.kt:131-132`）亦以它为物理基线。
     * 原因：三轴是主体耐受基线，不是本拍场景观察量；`InjurySheet.evaluate` 要求三轴齐全才渲染，
     *       默认「中」绝不默认「男人能扛」。调用方确有角色三轴读数时显式传入覆盖。
     */
    val profile: InjuryProfile = InjuryProfile.default(),
)

/** 748 生产总装给源：把场景受击读数真正送进 748 判据与唯一渲染出口。 */
internal object InjurySource {

    const val ABSENT_TAG: String = "受击后果=absent(未给748受击输入)"

    fun inputFrom(scene: InjurySceneInput?): InjuryInput? {
        if (scene == null) return null
        val mechanism = mechanismOf(scene.force) ?: return null
        val intensity = InjuryLink.fromImpactTier(scene.impactTier) ?: return null
        val code = scene.subzoneCode
        val zone = if (code != null) {
            // 未知 775 子区码是坏输入：fail-closed 返回 absent，不冒异常进 SimStep、也不静默回落粗桶。
            if (code !in InjuryLink.subzoneCodes()) return null
            InjuryLink.fromSubzoneCode(code) ?: return null
        } else {
            scene.siteId?.let { InjuryLink.fromImpactSiteId(it) } ?: return null
        }
        // 1532：深浅与经过轮次无生产真源，缺就整条 absent，不补 SHALLOW/0 伪装完整。
        val depth = scene.depth ?: return null
        val elapsedRounds = scene.elapsedRounds ?: return null
        return InjuryInput(
            mechanism = mechanism,
            zone = zone,
            intensity = intensity,
            depth = depth,
            profile = scene.profile,
            elapsedRounds = elapsedRounds,
        )
    }

    /** 唯一渲染行：真调 [InjurySheet.evaluate] + [InjurySheet.line]；缺输入 ⇒ 明确 absent。 */
    fun line(input: InjuryInput?): String =
        input?.let { "受击后果=" + InjurySheet.line(InjurySheet.evaluate(it)) } ?: ABSENT_TAG

    fun lineFrom(scene: InjurySceneInput?): String =
        inputFrom(scene)?.let { line(it) } ?: absentOf(scene)

    /** 显式缺席/未知：逐字段列出缺项，供诊断与行为测试；不把缺项补成默认档。 */
    internal fun missingFactors(scene: InjurySceneInput?): List<String> = when {
        scene == null -> listOf("InjurySceneInput")
        else -> buildList {
            if (scene.subzoneCode == null && scene.siteId == null) add("subzoneCode/siteId")
            if (scene.depth == null) add("depth")
            if (scene.elapsedRounds == null) add("elapsedRounds")
        }
    }

    /** 缺席原因说清是哪一路缺，不把未知写成「没事」。 */
    private fun absentOf(scene: InjurySceneInput?): String = when {
        scene == null -> ABSENT_TAG
        mechanismOf(scene.force) == null -> "受击后果=absent(该力不映748七机制)"
        InjuryLink.fromImpactTier(scene.impactTier) == null -> "受击后果=absent(冲击零档无受击)"
        scene.subzoneCode == null && scene.siteId == null -> "受击后果=absent(未给775子区或727部位)"
        scene.depth == null -> "受击后果=absent(未给748深浅档)"
        scene.elapsedRounds == null -> "受击后果=absent(未给748经过轮次)"
        else -> "受击后果=absent(部位映射越界)"
    }

    /** 727 七类力 → 748 七机制；负压吸吮无对应机制，明确不映。 */
    private fun mechanismOf(force: ForceKind): InjuryMechanism? = when (force) {
        ForceKind.BLUNT -> InjuryMechanism.BLUNT
        ForceKind.COMPRESSION -> InjuryMechanism.COMPRESSION
        ForceKind.FRICTION -> InjuryMechanism.FRICTION_ABRASION
        ForceKind.TRACTION, ForceKind.TORSION -> InjuryMechanism.TORSION_TRACTION
        ForceKind.SHEAR -> InjuryMechanism.LACERATION
        ForceKind.SUCTION -> null
    }
}
