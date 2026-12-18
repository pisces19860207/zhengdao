// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百二十四批 · 唯一出口：四件显式输入 → 逐字回显 + 判据账。
// 缺任一档 ⇒ 只出"不成立"一行，绝不写任何档、更不替调用方推导。
// 出口逐字回显输入档（不是从别的档算出来）——这一条正是变异必红的落点：
// 谁把质量档换成 f(体积档)、把坠感档换成 f(质量档)，行为测试立刻咬住。
// 出口前过 805 的 BodyPartGuard：不写计量、不写医学判断。
package com.example.zhengdao.baopu.state.bodyparts

internal object WeightMassSheet {

    /**
     * 唯一出口。纯函数：无随机、无时钟、无 IO；同输入逐字一致。
     * [narrative] 是待判定的叙述原文，可含违规词——违规由判据出账，构造期不拒绝。
     */
    fun of(input: WeightMassInput, narrative: String = ""): WeightMassVerdict {
        val findings = WeightMassChecks.findings(input, narrative)
        val missing = WeightMassChecks.missing(input)
        val lines = render(input, missing)
        // 出口文本过 805 同一把尺：长度/面积/百分比 + 诊断词。
        lines.forEach { BodyPartGuard.rejectMeasures(it) }
        lines.forEach { BodyPartGuard.rejectDiagnosis(it) }
        return WeightMassVerdict(
            complete = missing.isEmpty(),
            missing = missing,
            combination = WeightMassChecks.combination(input),
            findings = findings,
            lines = lines,
            worst = WeightMassChecks.worst(findings),
        )
    }

    /**
     * 缺件只出"不成立"一行；四件齐才逐字回显四行。
     * 每一行都是输入档的原样照抄，行内只写"依据的语境"，不写任何计算关系。
     */
    private fun render(input: WeightMassInput, missing: List<Int>): List<String> = when {
        missing.isNotEmpty() -> listOf(
            "重量·质量·体积：不成立（缺" +
                missing.joinToString("、") { WeightMassChecks.PIECE_LABELS[it - 1] } +
                "，不写任何档、不推导）",
        )
        else -> listOf(
            "体积档=" + input.volumeTier!!.label + "（只表达占位，不推出质量）",
            "质量档=" + input.massTier!!.label + "(密度=" + input.densityTier!!.label + "，不由体积推)",
            "重量感档=" + input.pendulousLoad!!.label +
                "（体位=" + input.posture.label + "／支撑=" + input.support.label + "，不由质量推）",
            "密度档=" + input.densityTier.label + "（充血态只经 810/730 读）",
        )
    }
}
