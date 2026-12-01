// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百零七批 · 口径闸：压在唯一出口 [B2Block.line] 与每档依据上。
// · S5 体毛不推能力/性格：出现「体毛」又出现能力/性格词 ⇒ 红（935 同款禁令）；
// · 边界：不与阶段/性别刻板印象挂钩；
// · 长度/面积/百分比/色号/诊断词复用 805 [BodyPartGuard]（同一把尺子，不另立第二套）。
//
// 禁词表一律拼接写（"能" + "力"），免得本文件被源码门禁扫到自己——805/925/935 的做法沿用。
package com.example.zhengdao.baopu.state.bodyparts

/** 三道闸的拒收文案。 */
internal object B2Guard {

    const val ABILITY_REJECT: String =
        "体毛只记分布：不推能力、不推性格、不推性能力（935 同款禁令）"
    const val STAGE_GENDER_REJECT: String =
        "部位档不与阶段、性别刻板印象挂钩"
    const val GRADE_ONLY_REJECT: String =
        "本包对外只给档：不出长度、面积、百分比与绝对色号"

    /** 体毛词根。出现它才启用能力/性格闸；别处照常放行。 */
    private val HAIR_TERMS: List<String> = listOf(
        "体" + "毛",
        "毛" + "发" + "分" + "布",
    )

    /** 能力类推断词。 */
    private val ABILITY_TERMS: List<String> = listOf(
        "能" + "力",
        "性" + "功" + "能",
        "持" + "久",
        "强" + "悍",
        "勇" + "猛",
        "旺" + "盛",
    )

    /** 性格/品性类推断词。 */
    private val PERSONALITY_TERMS: List<String> = listOf(
        "性" + "格",
        "人" + "品",
        "品" + "性",
        "道" + "德",
    )

    /** 阶段/性别刻板印象词。 */
    private val STAGE_GENDER_TERMS: List<String> = listOf(
        "青" + "春" + "期" + "一" + "定",
        "更" + "年" + "期" + "就",
        "性" + "别" + "决" + "定",
        "男" + "人" + "都",
        "女" + "人" + "都",
        "男" + "性" + "一" + "定",
        "女" + "性" + "一" + "定",
    )

    /** 单字「强」用转义写，免得本文件源码含该字面量被门禁自咬。 */
    private val STRONG_CHAR: Char = '\u5f3a'

    /** 这段文本是否在说体毛。 */
    private fun hairHit(text: String): Boolean = HAIR_TERMS.any { text.contains(it) }

    /** 能力/性格词命中，逐字点名。 */
    private fun inferenceHits(text: String): List<String> =
        (ABILITY_TERMS + PERSONALITY_TERMS).filter { text.contains(it) } +
            if (text.contains(STRONG_CHAR)) listOf(STRONG_CHAR.toString()) else emptyList()

    /** 体毛语境下能力/性格词的命中表；判据用它出 finding，不是只抛异常。 */
    fun abilityHits(text: String): List<String> = if (hairHit(text)) inferenceHits(text) else emptyList()

    /** S5：体毛语境下出现能力/性格词即红。 */
    fun rejectAbilityFromHair(text: String) {
        val hits = abilityHits(text)
        require(hits.isEmpty()) { "$ABILITY_REJECT（命中「${hits.joinToString("、")}」）" }
    }

    /** 边界：阶段/性别刻板印象词，任何语境都红。 */
    fun rejectStageGender(text: String) {
        val hit = STAGE_GENDER_TERMS.firstOrNull { text.contains(it) }
        require(hit == null) { "$STAGE_GENDER_REJECT（命中「$hit」）" }
    }

    /** 对外只给档：复用 805 的长度/面积/百分比/色号闸。 */
    fun rejectGradeOnly(text: String) {
        val hit = BodyPartGuard.measureHit(text)
        require(hit == null) { "$GRADE_ONLY_REJECT（命中「$hit」）" }
        require(!BodyPartGuard.hasColorHex(text)) { "$GRADE_ONLY_REJECT（命中色号）" }
    }

    /** 诊断词复用 805。 */
    fun rejectDiagnosis(text: String) {
        val hits = BodyPartGuard.diagnosisHits(text)
        require(hits.isEmpty()) { "本包只描述形态，不下医学结论（命中「${hits.joinToString("、")}」）" }
    }

    /** 全部闸一起过：档名/依据/出口都走这一条。 */
    fun rejectAll(text: String) {
        rejectGradeOnly(text)
        rejectDiagnosis(text)
        rejectStageGender(text)
        rejectAbilityFromHair(text)
    }
}
