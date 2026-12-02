// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零九批 · 夹具：F1–F4 与几条边界件。
//
// 夹具只做一件事——把「一句话」写成结构：四维、形数三组、位置、驱动、搏动来源。
// F4 是全绿样本：四维齐、驱动齐、来源标、敏感度齐；F1–F3 各坏一条，用来证明判据有牙。
package com.example.zhengdao.baopu.state.vein

import com.example.zhengdao.baopu.state.prepuce.Circumcision

internal object VeinFixtures {

    /** 造一条断言。缺省值是一份「普通青筋」：可见、单干、微鼓、直、背侧主干、两条驱动。 */
    fun claim(
        visible: Int? = 1,
        firm: Int? = 0,
        mobile: Int? = 0,
        pulse: Int? = 0,
        pattern: VeinPattern? = VeinPattern.SINGLE,
        prominence: VeinProminence? = VeinProminence.SLIGHT,
        course: VeinCourse? = VeinCourse.STRAIGHT,
        sites: List<VeinSite> = listOf(VeinSite.DORSAL_TRUNK),
        drivers: Set<VeinDriver> = setOf(VeinDriver.SKIN_THICKNESS, VeinDriver.ENGORGEMENT),
        pulseSource: PulseSource? = null,
        note: String = "",
        rareMarked: Boolean = false,
    ): VeinClaim = VeinClaim.of(
        dims = mapOf(
            VeinDimension.VISIBLE to visible,
            VeinDimension.FIRM to firm,
            VeinDimension.MOBILE to mobile,
            VeinDimension.PULSE to pulse,
        ),
        pattern = pattern,
        prominence = prominence,
        course = course,
        sites = sites,
        drivers = drivers,
        pulseSource = pulseSource,
        note = note,
        rareMarked = rareMarked,
    )

    /** F4 的那一条：四维齐＋驱动齐＋来源标＋三组齐＋位置按从属序。 */
    val fullClaim: VeinClaim = claim(
        visible = 2,
        firm = 1,
        mobile = 1,
        pulse = 1,
        pattern = VeinPattern.DOUBLE,
        prominence = VeinProminence.OBVIOUS,
        course = VeinCourse.BRANCHED,
        sites = listOf(VeinSite.DORSAL_TRUNK, VeinSite.LATERAL, VeinSite.SHAFT_TERMINAL),
        drivers = setOf(VeinDriver.SKIN_THICKNESS, VeinDriver.ENGORGEMENT),
        pulseSource = PulseSource.ADJACENT_ARTERY,
        note = "沿背侧走，与旁边动脉同步起伏",
    )

    /** F4 的敏感度：五区齐，驱动逐区给，上限内。 */
    val fullSens: List<SensClaim> = listOf(
        SensClaim(SensZone.PREPUCE_ORIFICE, SensGrade.MILD, setOf(VeinDriver.MUCOSA_KERATIN)),
        SensClaim(SensZone.FRENULUM, SensGrade.KEEN, setOf(VeinDriver.INDIVIDUAL, VeinDriver.AGE)),
        SensClaim(SensZone.SULCUS, SensGrade.KEEN, setOf(VeinDriver.MUCOSA_KERATIN)),
        SensClaim(SensZone.GLANS, SensGrade.KEEN, setOf(VeinDriver.EXPOSURE)),
        SensClaim(SensZone.SHAFT, SensGrade.MILD, setOf(VeinDriver.SKIN_THICKNESS)),
    )

    /** F1：显度「盘曲」，一条驱动都不给。 */
    val f1: VeinClaim = claim(
        visible = 2,
        prominence = VeinProminence.TORTUOUS,
        drivers = emptySet(),
    )

    /** F2：写「青筋跳」，来源没标。 */
    val f2: VeinClaim = claim(
        visible = 2,
        pulse = 2,
        prominence = VeinProminence.OBVIOUS,
        note = "青筋一跳一跳的",
        pulseSource = null,
    )

    /** F3：环切之后，口缘仍写「较敏」。 */
    val f3Claim: VeinClaim = claim(
        visible = 2,
        pulse = 1,
        prominence = VeinProminence.OBVIOUS,
        pulseSource = PulseSource.ADJACENT_ARTERY,
        note = "背侧一条主干，旁边有动脉同步",
    )

    val f3Sens: List<SensClaim> = listOf(
        SensClaim(SensZone.PREPUCE_ORIFICE, SensGrade.KEEN, setOf(VeinDriver.MUCOSA_KERATIN)),
    )

    val circumcised: PrepuceFacts = PrepuceFacts(circumcision = Circumcision.DONE)
}
