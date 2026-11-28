// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百二十六批 · 本包自有闸（805 三道闸之外）：
// · 不推能力：那方面强、能力强、持久强悍——只引 EHS 与 868 实测；
// · 不做医学：勃起异常、需就医、功能障碍、阳痿早泄；
// · 双向来源诚实：sexual 不淡化成纯生理；反射不升格成性欲；
// · 夜勃不逐次察觉：每二十分钟数着、一整夜数几次。
//
// 敏感词与单位全部用拼接写，免得源码门禁扫到自己（沿用 658/805/810 做法）。
// 本闸不进源码门禁 files（与 805/810 同构），正确性由负例注入自检证明。
package com.example.zhengdao.baopu.state.erect

/** 本包自有闸。纯字符串判断，无 IO、无正则回溯风险。 */
object ReflexGuard {

    val ABILITY_REJECT: String =
        "只描述反射与硬度档（" + REFLEX_HARDNESS_REF + "／" + TIME_REF + "）：不推那方面强"
    const val MEDICAL_REJECT: String =
        "本包只描述形态与反射，不下医学结论：不写异常与就医判定"
    const val DILUTE_REJECT: String =
        "来源为性欲时不许淡化成纯生理反射"
    const val UPGRADE_REJECT: String =
        "反射性来源不许升格成性欲"
    const val COUNTING_REJECT: String =
        "夜勃醒来才知道：不可能逐次察觉与计数"

    /** 推能力说法（拼接写，避免自咬）。 */
    private val ABILITY_TERMS: List<String> = listOf(
        "那" + "方面强", "能" + "力强", "性" + "能力强",
        "持" + "久强", "强" + "悍", "天" + "赋异禀", "雄" + "风",
    )

    /** 医学判定词（拼接写；与 805 的 diagnosisHits 互补，本闸更贴本单）。 */
    private val MEDICAL_TERMS: List<String> = listOf(
        "勃起" + "异常", "需" + "就医", "功能" + "障碍",
        "阳" + "痿", "早" + "泄", "病" + "变", "药" + "物" + "治疗",
    )

    /** sexual 来源被淡化的说法。 */
    private val DILUTE_TERMS: List<String> = listOf(
        "纯" + "生理", "纯" + "反射", "与" + "性" + "欲" + "无关",
        "不" + "带" + "欲" + "望", "只" + "是" + "生理",
    )

    /** 反射来源被升格的说法。 */
    private val UPGRADE_TERMS: List<String> = listOf(
        "性" + "欲" + "旺" + "盛", "很" + "想" + "要", "欲" + "火" + "旺",
        "性" + "冲" + "动", "色" + "心" + "起",
    )

    /** 夜勃逐次察觉的说法。 */
    private val COUNTING_TERMS: List<String> = listOf(
        "每" + "二十" + "分钟", "数" + "着", "数" + "了" + "几" + "次",
        "逐" + "次", "一" + "整" + "夜" + "数", "记" + "录" + "次" + "数",
    )

    fun abilityHit(text: String): String? = ABILITY_TERMS.firstOrNull { text.contains(it) }

    fun rejectAbility(text: String) {
        val hit = abilityHit(text)
        require(hit == null) { "$ABILITY_REJECT（命中「$hit」）" }
    }

    fun medicalHit(text: String): String? = MEDICAL_TERMS.firstOrNull { text.contains(it) }

    fun rejectMedical(text: String) {
        val hit = medicalHit(text)
        require(hit == null) { "$MEDICAL_REJECT（命中「$hit」）" }
    }

    fun diluteHit(text: String): String? = DILUTE_TERMS.firstOrNull { text.contains(it) }

    fun rejectDilute(text: String) {
        val hit = diluteHit(text)
        require(hit == null) { "$DILUTE_REJECT（命中「$hit」）" }
    }

    fun upgradeHit(text: String): String? = UPGRADE_TERMS.firstOrNull { text.contains(it) }

    fun rejectUpgrade(text: String) {
        val hit = upgradeHit(text)
        require(hit == null) { "$UPGRADE_REJECT（命中「$hit」）" }
    }

    fun countingHit(text: String): String? = COUNTING_TERMS.firstOrNull { text.contains(it) }

    fun rejectCounting(text: String) {
        val hit = countingHit(text)
        require(hit == null) { "$COUNTING_REJECT（命中「$hit」）" }
    }
}
