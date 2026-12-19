// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千四百二十六批 · 1378 血流动力学的生产给源：给 HemodynamicInput 一个真生产者。
//
// 由来（ChatGPT 2026-12-19 审计）：1378 的机制链成立，但 `HemodynamicInput(` 构造只出现在测试里，
// 生产侧没有「动脉流入档」的给源。
//
// 给源（找的是已有驱动源，不新造刻度）：
//   868 的三源驱动里，「性刺激」通道（SexualDrive，档 StimulusTier 四档）正是勃起的驱动源；
//   它四档与 1378 的动脉流入档四档一一对应（不越档、不夹取）：
//     无直接刺激 → 静息（BASAL）
//     轻度       → 略增（SLIGHT）
//     明确       → 明显增（CLEAR）
//     持续强化   → 显著增（STRONG）
//   不并 868 的反射／时相通道（868 D2：三源分开，不合成一个「兴奋度」）——先接性刺激这一条。
//
// 缺输入 absent：drive 为 null ⇒ 返回 null，**不造 BASAL 默认档**。
//   「无直接刺激」（显式给了 StimulusTier.NONE）是驱动源自己给的一档（=静息），
//   与「没给驱动」（null → absent）是两回事：前者照常出档，后者整条链缺席。
//
// 链路：SexualDrive → [HemodynamicSource.inputFrom]（HemodynamicInput）→
//   ErectHemodynamics.evaluate → HemodynamicReading；只给档、不出数值。
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.baopu.science.bio.circulation.ArterialInflowTier
import com.example.zhengdao.baopu.science.bio.circulation.ErectHemodynamics
import com.example.zhengdao.baopu.science.bio.circulation.HemodynamicInput
import com.example.zhengdao.baopu.science.bio.circulation.HemodynamicReading
import com.example.zhengdao.baopu.state.erect.SexualDrive
import com.example.zhengdao.baopu.state.erect.StimulusTier

/** 1378 的生产给源：868 性刺激通道 → 动脉流入档；缺驱动 → null（absent）。 */
internal object HemodynamicSource {

    /** 868 性刺激档 → 1378 动脉流入档：四档一一对应，不越档、不夹取。 */
    fun inflowOf(tier: StimulusTier): ArterialInflowTier = when (tier) {
        StimulusTier.NONE -> ArterialInflowTier.BASAL
        StimulusTier.LIGHT -> ArterialInflowTier.SLIGHT
        StimulusTier.CLEAR -> ArterialInflowTier.CLEAR
        StimulusTier.SUSTAINED -> ArterialInflowTier.STRONG
    }

    /** 生产构造点：给 868 驱动就造出 HemodynamicInput；drive 缺 ⇒ null（absent，不造默认档）。 */
    fun inputFrom(drive: SexualDrive?): HemodynamicInput? =
        drive?.let { HemodynamicInput(inflowOf(it.tier)) }

    /** 给源 → 机制 → 输出档：drive 缺 ⇒ null（整条链 absent，不造默认档）。 */
    fun readingFrom(drive: SexualDrive?): HemodynamicReading? =
        inputFrom(drive)?.let { ErectHemodynamics.evaluate(it) }
}
