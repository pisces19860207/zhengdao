// GZAG · 抱朴 · :policy · 第875批（2026-12-25）· 原创纯判定。
//
// 文本侧只从 875 已出档读数派生（单向，对齐 859 分层原则）：
// 禁数值（cm/mm/度/角度/中文数词）、禁模糊词、≤40 字；不反推本体形状或 687 可见度。
package com.example.zhengdao.baopu.state.projection

internal object GroinTextGuard {
    // 2026-12-26 返修：单位大小写不敏感；中文数词＋单位同样算数值。
    private val ARABIC_NUMBER = Regex(
        "\\d+(?:\\.\\d+)?\\s*(?:厘米|毫米|公分|英寸|inches|inch|cm|mm|寸|度|°|in)(?![A-Za-z])",
        RegexOption.IGNORE_CASE,
    )
    private val CHINESE_NUMBER = Regex(
        "[零〇一二两三四五六七八九十百千万半]+(?:点[零〇一二三四五六七八九]+)?\\s*(?:厘米|毫米|公分|英寸|寸|度|°)",
    )
    private val VAGUE = listOf(
        "大概", "可能", "也许", "或许", "似乎", "好像", "大约", "估计", "大致", "差不多",
    )

    /** 派工单 §四⑥：禁数值（cm/角度）；claimText 与总述同一把尺。 */
    fun hasNumericMeasurement(text: String): Boolean =
        ARABIC_NUMBER.containsMatchIn(text) || CHINESE_NUMBER.containsMatchIn(text)

    /** 模糊词不只查模板句：claimText 同样要查（含糊 ⇒ 提示，不拒档）。 */
    fun hasVagueTerms(text: String): Boolean = VAGUE.any { it in text }

    /** 派工单 §八③：半勃/硬而未标 groinState 却写「顶起」⇒ 红。 */
    fun claimsLiftWithoutState(text: String, state: GroinField<ErectState>): Boolean =
        text.contains("顶起") && state !is GroinField.Known

    /** 派工单 §八④：写「轮廓」却不给 groinSeam 或材质 ⇒ 提示。 */
    fun claimsContourWithoutSurface(
        text: String,
        seam: GroinField<SeamSpec>,
        fabric: GroinField<FabricSpecRef>,
    ): Boolean = text.contains("轮廓") && (seam !is GroinField.Known || fabric !is GroinField.Known)

    /** §七①：只写「裆部明显」而不分两对象 ⇒ 提示。 */
    fun claimsGenericGroin(text: String): Boolean =
        text.contains("裆部") && !text.contains("阴茎") && !text.contains("阴囊")

    /** 只从已出档的 875 读数派生一句话，≤40 字、无模糊词、无尺寸。 */
    fun sentenceOf(data: GroinVerdictData): String {
        val modes = data.groinModeReadings.joinToString("·") { "${it.mode.label}${it.bulge.label}" }
        val text = "外观隆起：${modes}；${data.groinCover.label}·${data.groinPose.label}"
        require(text.length <= 40) { "总述须 ≤40 字：${text.length}" }
        require(!hasVagueTerms(text)) { "总述含模糊词" }
        require(!hasNumericMeasurement(text)) { "总述含数值尺寸" }
        return text
    }
}
