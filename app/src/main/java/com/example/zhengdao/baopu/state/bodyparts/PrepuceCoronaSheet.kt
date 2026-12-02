// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零八批 · 唯一机读出口：一条结构读数读完七维＋三维。
//
// 出口只有 [PrepuceCoronaReading.line]：一行十档＋环切细目，构造时与出线时都过 [PrepuceCoronaGuard]。
//
// 十维全是必填、**除 763 明写的三件外没有默认值**：覆盖／长度／回缩可以在别处按默认三件取，
// 但口／系带／内板／环切／冠沟三维没有默认档——763 没给，本单就不补。
// 默认三件本身不在这里落成字段默认值：落成默认值就等于「谁不写就替谁认领」，
// 与 939 的口径相反；要默认就显式引用 [PrepuceDefaults]。
//
// 触发（[PrepuceTrigger]）只进判据、**不进对外行**：对外只给档（912），
// 触发是「为什么这一档能成立」的依据，属于判据侧，不属于画面描述。
package com.example.zhengdao.baopu.state.bodyparts

import com.example.zhengdao.baopu.state.surfaceflow.PrepuceLength
import com.example.zhengdao.baopu.state.subzone.ColorShift

/**
 * 一条包皮＋冠沟结构读数：七维 ＋ 冠／冠沟三维 ＋ 触发 ＋ 站序。
 *
 * 各字段全部引用既有档：覆盖是 804 六档的投影视图，长度是 806 的原档，
 * 口与回缩是 806／804 三档的一一对应——本类一个档都不新立（S6）。
 */
internal data class PrepuceCoronaReading(
    val coverage: CoverageTier,
    val length: PrepuceLength,
    val orifice: OrificeTier,
    val retract: RetractTier,
    val frenulum: FrenulumTier,
    val innerSkin: InnerSkinTier,
    val innerColor: ColorShift,
    val circ: CircState,
    val coronaShape: CoronaShapeTier,
    val sulcusDepth: SulcusDepthTier,
    val sulcusCoverage: SulcusCoverageTier,
    val trigger: PrepuceTrigger? = null,
    val note: String = "",
    val stations: List<StructStation> = StructStation.PINNED,
    val source: String = PREPUCE_CORONA_SOURCE,
    val asOf: String = PREPUCE_CORONA_AS_OF,
) {
    init {
        require(source.isNotBlank()) { "结构读数必须有来源口径" }
        if (note.isNotBlank()) PrepuceCoronaGuard.rejectAll(note)
        if (circ is CircState.Circumcised) {
            require(circ.label == PrepuceCoronaCatalog.CIRCUMCISED_LABEL) { "环切后档名必须与档表一致" }
        }
    }

    /** 某维此刻的档名。报告与夹具都从这一处取。 */
    fun labelOf(axis: PrepuceAxis): String = when (axis) {
        PrepuceAxis.COVERAGE -> coverage.label
        PrepuceAxis.LENGTH -> length.label
        PrepuceAxis.ORIFICE -> orifice.label
        PrepuceAxis.RETRACTABILITY -> retract.label
        PrepuceAxis.FRENULUM -> frenulum.label
        PrepuceAxis.INNER_SKIN -> innerSkin.label
        PrepuceAxis.CIRC_STATE -> circ.label
    }

    /** 冠某维此刻的档名。 */
    fun coronaLabelOf(axis: CoronaAxis): String = when (axis) {
        CoronaAxis.CORONA_SHAPE -> coronaShape.label
        CoronaAxis.SULCUS_DEPTH -> sulcusDepth.label
        CoronaAxis.SULCUS_COVERAGE -> sulcusCoverage.label
    }

    /** 七维档名，按 [PrepuceAxis] 次序。 */
    fun labels(): List<String> = PrepuceAxis.entries.map { labelOf(it) }

    /** 三维档名，按 [CoronaAxis] 次序。 */
    fun coronaLabels(): List<String> = CoronaAxis.entries.map { coronaLabelOf(it) }

    /** 环切细目：未环切只给档；环切后三项齐给（这三项是 763 写死在「环切后」后面的）。 */
    fun circLine(): String = when (val c = circ) {
        is CircState.Intact -> c.label
        is CircState.Circumcised ->
            c.label + "（瘢痕=" + c.scar.label +
                "；系带保留=" + yesNo(c.frenulumKept) +
                "；余量少=" + yesNo(c.tightMargin) + "）"
    }

    /**
     * 唯一出口：一行七维＋三维。
     * 全行过四闸（不许数字、不许长度百分比、不许判词、不许色号）。
     */
    fun line(): String {
        val prepuce = PrepuceAxis.entries.joinToString("；") { axis ->
            when (axis) {
                PrepuceAxis.INNER_SKIN ->
                    axis.label + "=" + innerSkin.label + "（色=" + innerColor.label + "）"
                PrepuceAxis.CIRC_STATE -> axis.label + "=" + circLine()
                else -> axis.label + "=" + labelOf(axis)
            }
        }
        val corona = CoronaAxis.entries.joinToString("；") { axis ->
            axis.label + "=" + coronaLabelOf(axis)
        }
        val text = LINE_HEAD + " 包皮：" + prepuce + "｜冠沟：" + corona + CORONA_TAIL
        PrepuceCoronaGuard.rejectAll(text)
        return text
    }

    companion object {
        /** 注入行头（738 尾部追加段的身份标记，与 `[比例]`／`[外观]`／`[下体形状]` 并列不冲突）。 */
        const val LINE_HEAD: String = "[包皮冠沟]"

        /** 冠沟段的档源声明：冠沟三维全取 804 子区与 669 区名，没有自造档。 */
        const val CORONA_TAIL: String = "（○本项目约定；档取八〇四／六六九）"

        private fun yesNo(value: Boolean): String = if (value) "是" else "否"
    }
}
