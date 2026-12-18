// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百一十批 · 唯一出口：三输入 → 判定结论 + 现象 + 判据。
// 三前置不全 ⇒ 不写"破裂"结论；只描述可观察现象，出口前过 805 的 BodyPartGuard。
// 不写就医指引、不写手术/缝合/预后/用药、不写 899 的受伤谱账。
package com.example.zhengdao.baopu.state.impact

import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard

internal object FractureSheet {

    /**
     * 唯一出口。纯函数：无随机、无时钟、无 IO；同输入逐字一致。
     * [narrative] 是待判定的叙述原文，可含违规词——违规由判据出账，构造期不拒绝。
     */
    fun of(input: FractureInput, narrative: String = ""): FractureVerdict {
        val signs = FractureSigns()
        val findings = FractureChecks.findings(input, signs, narrative)
        val possible = FractureChecks.possible(input)
        val named = FractureChecks.naming(narrative) == FindingLevel.PASS ||
            !narrative.contains("骨折")
        val lines = render(possible, named, narrative)
        // 出口文本过 805 同一把尺：长度/面积/百分比 + 诊断词。
        lines.forEach { BodyPartGuard.rejectMeasures(it) }
        lines.forEach { BodyPartGuard.rejectDiagnosis(it) }
        return FractureVerdict(
            possible = possible,
            flaccid = input.erection.isFlaccid(),
            named = named,
            signs = signs,
            findings = findings,
            lines = lines,
            why = "三前置缺：" +
                (FractureChecks.missingPreconditions(input).joinToString("、") { PRECONDITION_LABELS[it - 1] }
                    .ifEmpty { "无" }),
        )
    }

    /** 可写行：前置不齐只出"不成立"一行，绝不写破裂现象；命名未纠正只给"提示"不判红。 */
    private fun render(possible: Boolean, named: Boolean, narrative: String): List<String> = when {
        !possible -> listOf("白膜破裂：不成立（三条前置未同时成立，不写破裂现象）")
        !narrative.contains("骨折") -> phenomenonLines()
        else -> buildList {
            add("白膜破裂：俗称骨折——" + FRACTURE_REALNAME)
            addAll(phenomenonLines())
            if (!named) add("提示：仅写骨折未说清白膜破裂")
        }
    }

    /** 五类现象，取自冻结文案表，逐字不重造。 */
    private fun phenomenonLines(): List<String> =
        SIGN_TEXTS.map { (k, v) -> k + "=" + v }
}
