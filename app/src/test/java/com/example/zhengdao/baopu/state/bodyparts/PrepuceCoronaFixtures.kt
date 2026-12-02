// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千零八批 · 夹具：默认三件、完全覆盖＋可完全回缩、无褶断言、四类误写、环切×回缩、乱序。
// 每个夹具只坏一处，坏在哪写在函数名上；判据测试对着名字断言，不靠「差不多红一条」。
package com.example.zhengdao.baopu.state.bodyparts

import com.example.zhengdao.baopu.state.surfaceflow.PrepuceLength
import com.example.zhengdao.baopu.state.subzone.ColorShift

internal object PrepuceCoronaFixtures {

    /**
     * F3 的基数：默认三件（可退至冠后＋中等长度＋可完全回缩）＋无触发。
     *
     * 其余七维不是「默认值」，是这条夹具自己要给的中性取值——763 只给了三件默认，
     * 夹具不替 763 补默认，所以这里逐个显式写出来。
     */
    fun defaultTriple(): PrepuceCoronaReading = PrepuceCoronaReading(
        coverage = PrepuceDefaults.COVERAGE,
        length = PrepuceDefaults.LENGTH,
        orifice = OrificeTier.MODERATE,
        retract = PrepuceDefaults.RETRACT,
        frenulum = FrenulumTier.NORMAL,
        innerSkin = InnerSkinTier.HALF,
        innerColor = ColorShift.SAME,
        circ = CircState.Intact,
        coronaShape = CoronaShapeTier.MEDIUM,
        sulcusDepth = SulcusDepthTier.MID,
        sulcusCoverage = SulcusCoverageTier.HALF,
    )

    /** F1：完全覆盖 ＋ 可完全回缩，且无触发。 */
    fun fullCoverFullRetract(): PrepuceCoronaReading = defaultTriple().copy(
        coverage = CoverageTier.FULL_COVER,
        retract = RetractTier.FULL,
        sulcusCoverage = SulcusCoverageTier.COVERED,
    )

    /** F1b：同一条读数但给了个体设定——763 的「除非」，必须转绿（防止红判据恒真）。 */
    fun fullCoverFullRetractWithProfile(): PrepuceCoronaReading = fullCoverFullRetract().copy(
        trigger = PrepuceTrigger.INDIVIDUAL,
    )

    /** 派工单 F2：完全外翻且无褶，无触发。 */
    fun smoothNoTrigger(): PrepuceCoronaReading = defaultTriple().copy(
        note = "完全外翻且无褶",
    )

    /** 同一条描述但给了手法触发：无褶断言不判。 */
    fun smoothWithTrigger(): PrepuceCoronaReading = smoothNoTrigger().copy(
        trigger = PrepuceTrigger.MANUAL,
    )

    /** 四类误写，一类一条；正文本身过口径闸（无数字、无长度、无判词、无色号）。 */
    fun misfitSwap(): PrepuceCoronaReading = defaultTriple().copy(note = "冠状沟在冠的前面")

    fun misfitSecondGlans(): PrepuceCoronaReading = defaultTriple().copy(note = "龟头冠是第二层龟头")

    fun misfitJoint(): PrepuceCoronaReading = defaultTriple().copy(note = "冠状沟是关节")

    fun misfitPapule(): PrepuceCoronaReading = defaultTriple().copy(note = "龟头冠是丘疹堆成的结构")

    /** 正确说法（669 的 `corona`／`sulcus` 两条口径原文）：一条都不许红。 */
    fun correctCoronaText(): String = "前有冠、后有沟，冠比沟宽且凸"

    /** 辟谣句：否定说法不算误写。 */
    fun denialJointText(): String = "冠状沟不是关节"

    fun denialPapuleText(): String = "沟不是丘疹构成的结构"

    /** 环切后却说可完全回缩（804 判据③）。 */
    fun circumcisedRetractable(): PrepuceCoronaReading = defaultTriple().copy(
        retract = RetractTier.FULL,
        circ = CircState.Circumcised(
            scar = ScarSite.BEHIND_CORONA,
            frenulumKept = true,
            tightMargin = false,
        ),
    )

    /** 环切后且如实记不可回缩：这一条必须绿。 */
    fun circumcisedNotRetractable(): PrepuceCoronaReading = defaultTriple().copy(
        retract = RetractTier.NONE,
        trigger = PrepuceTrigger.INDIVIDUAL,
        circ = CircState.Circumcised(
            scar = ScarSite.IN_SULCUS,
            frenulumKept = false,
            tightMargin = true,
        ),
    )

    /** 紧环却说可完全回缩，无触发。 */
    fun tightNoTrigger(): PrepuceCoronaReading = defaultTriple().copy(orifice = OrificeTier.TIGHT)

    /** 覆盖满格、沟却全露（自相矛盾）。回缩取「只到冠」，免得同时撞上 F1 那条。 */
    fun fullCoverSulcusExposed(): PrepuceCoronaReading = defaultTriple().copy(
        coverage = CoverageTier.FULL_COVER,
        retract = RetractTier.TO_CORONA,
        sulcusCoverage = SulcusCoverageTier.EXPOSED,
    )

    /** 冠与沟对调：站序不再是钉死的那一条。 */
    fun misorderedStations(): PrepuceCoronaReading = defaultTriple().copy(
        stations = listOf(
            StructStation.APEX,
            StructStation.GLANS_BODY,
            StructStation.SULCUS,
            StructStation.CORONA,
            StructStation.NECK,
            StructStation.SHAFT,
        ),
    )

    /** 坏档表一：抽掉「系带」整维。 */
    fun missingFrenulumTable(): Map<PrepuceAxis, List<String>> =
        PrepuceCoronaCatalog.TIERS - PrepuceAxis.FRENULUM

    /** 坏档表二：把「覆盖」的第三档写成空白。 */
    fun blankCoverageTable(): Map<PrepuceAxis, List<String>> {
        val labels = PrepuceCoronaCatalog.tiersOf(PrepuceAxis.COVERAGE).toMutableList()
        labels[2] = "   "
        return PrepuceCoronaCatalog.TIERS + (PrepuceAxis.COVERAGE to labels)
    }

    /** 坏档表三：冠三维抽掉「沟深」。 */
    fun missingSulcusDepth(): Map<CoronaAxis, List<String>> =
        PrepuceCoronaCatalog.CORONA_TIERS - CoronaAxis.SULCUS_DEPTH

    /** V2 的形态：默认覆盖被改成「半覆盖」。 */
    fun driftedDefaults(): List<String> = listOf("半覆盖", "中", "可完全回缩")

    /** 默认件数被改：两件。 */
    fun shortDefaults(): List<String> = listOf("退至冠后", "中")

    /** 默认落到表外：长度写「偏短」（那是 920 的档，不是 806 的三档）。 */
    fun outOfTableDefaults(): List<String> = listOf("退至冠后", "偏短", "可完全回缩")

    /** 长度档的期望值：806 原档，逐字。 */
    fun expectedLengthLabels(): List<String> = listOf("短", "中", "长")

    /** 长度档实例（夹具里只用一次，集中在这里免得各处 import 806）。 */
    fun middleLength(): PrepuceLength = PrepuceLength.MIDDLE
}
