// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百五十七批 · 本包自有闸（805 三道闸之外）：
// · E2 禁「一枪倒」：射完立刻完全失能、一晚上废了——一次即废不是默认；
// · E3 不做医学：不写病因与治疗，不写疾病名（POIS/早泄只作「真实可分离」的例，不作默认）；
// · E4/E9 不推能力：二次快≠强、能多轮≠很强、一轮就够≠不行；
// · E5 安全边界只给信号不给处置：不许「应该马上停下来」这类指令；
// · E7 禁神化：越战越勇、五次更猛（除非明确反例与代价）；
// · E8 禁绝对化：三次必废、第三次一定不行；
// · E12 次日性欲与能力分字段：不许合成一个「恢复度 60 分」。
//
// 敏感词与单位全部用拼接写，免得源码门禁扫到自己（沿用 658/805/810/926 做法）。
// 本闸不进源码门禁 files（与 805/810/926 同构），正确性由负例注入自检证明。
package com.example.zhengdao.baopu.state.erect

/** 本包自有闸。纯字符串判断，无 IO、无正则回溯风险。 */
internal object AfterglowGuard {

    const val ONE_SHOT_REJECT: String =
        "禁一枪倒：一次即废不是默认档——当次恢复只会落在短/中/长"
    const val MEDICAL_REJECT: String =
        "不做医学：本包不写病因、治疗与疾病名——只描述档位与风险信号"
    const val ABILITY_REJECT: String =
        "不推能力：二次快慢与轮次多寡都是个体差异档，不等于强或弱"
    const val DISPOSITION_REJECT: String =
        "安全边界只给风险信号，不给处置——不写「该怎么做」"
    const val HEROIC_REJECT: String =
        "禁越战越勇神化：多次不写成一次比一次猛——个体差异，只给档"
    const val ABSOLUTE_REJECT: String =
        "禁绝对化：不写「一定废/必定不行」——个体差异大，只给档"
    const val MERGED_REJECT: String =
        "次日性欲与次日能力分字段：不合成单一「恢复度」、不给数值分"

    /** E2 一枪倒说法（拼接写）。 */
    private val ONE_SHOT_TERMS: List<String> = listOf(
        "一" + "枪倒", "一" + "次就废", "一" + "晚" + "上废", "整" + "晚废",
        "一" + "次之后就" + "彻底不行", "从此" + "不行", "彻底" + "完蛋", "完全" + "失能",
        "一" + "次就" + "垮", "一" + "泄" + "就" + "虚" + "脱",
    )

    /** E3 病因/治疗/疾病名（拼接写；与 805 diagnosisHits 互补，本闸更贴本单）。 */
    private val MEDICAL_TERMS: List<String> = listOf(
        "性" + "腺功能减退", "POIS", "早" + "泄" + "的" + "病" + "因", "早" + "泄" + "的" + "治" + "疗",
        "病" + "因", "病" + "理" + "性", "需" + "要" + "治" + "疗", "药" + "物" + "治" + "疗",
        "疾" + "病" + "导" + "致", "激" + "素" + "缺" + "乏" + "所" + "致", "需" + "就" + "医" + "确" + "诊",
    )

    /** E4/E9 推能力说法（拼接写）。 */
    private val ABILITY_TERMS: List<String> = listOf(
        "能" + "力" + "强", "能" + "力" + "很" + "强", "那" + "方" + "面" + "强", "性" + "能" + "力",
        "强" + "者" + "才" + "快", "快" + "说" + "明" + "强", "多" + "轮" + "可" + "见" + "强",
        "能" + "多" + "轮" + "所" + "以" + "强", "一" + "轮" + "就" + "够" + "说" + "明" + "不" + "行",
        "天" + "赋异禀", "雄" + "风", "持久" + "强悍",
    )

    /** E5 处置说法（拼接写）：安全边界只给信号，不给「该怎么做」。 */
    private val DISPOSITION_TERMS: List<String> = listOf(
        "应" + "该" + "马" + "上" + "停", "应" + "该" + "停" + "下", "马" + "上" + "停" + "下",
        "需" + "要" + "停" + "止", "建" + "议" + "休" + "息", "应" + "该" + "休" + "息",
        "要" + "去" + "看" + "医" + "生", "必" + "须" + "就" + "医", "请" + "立" + "即" + "就" + "诊",
        "停" + "下" + "来" + "休", "先" + "停" + "一" + "停", "赶" + "紧" + "停",
    )

    /** E7 神化说法（拼接写）。 */
    private val HEROIC_TERMS: List<String> = listOf(
        "越" + "战" + "越" + "勇", "一" + "次" + "比" + "一" + "次" + "猛", "五" + "次" + "更" + "猛",
        "越" + "来" + "越" + "猛", "一" + "晚" + "五" + "次" + "还" + "更", "连" + "续" + "更" + "猛",
        "越" + "战" + "越" + "强", "每" + "一" + "次" + "更" + "强",
    )

    /** E8 绝对化说法（拼接写）。 */
    private val ABSOLUTE_TERMS: List<String> = listOf(
        "三" + "次" + "必" + "废", "三" + "次" + "一" + "定" + "不" + "行", "第" + "三" + "次" + "肯" + "定" + "有" + "毛" + "病",
        "必" + "定" + "废", "一" + "定" + "废", "肯" + "定" + "不" + "行", "必" + "然" + "不" + "行",
        "三" + "次" + "以" + "后" + "就" + "废", "肯" + "定" + "有" + "毛" + "病",
    )

    /** E12 合成「恢复度」＋数值分（拼接写）。 */
    private val MERGED_TERMS: List<String> = listOf(
        "恢" + "复" + "度", "恢" + "复" + "指" + "数", "恢" + "复" + "评" + "分", "恢" + "复" + "打" + "分",
    )
    private val SCORE_PATTERN: String = "分"

    /** E10 长恢复宣称（拼接写）：无背景因素时「要养数日」不是默认。 */
    private val LONG_RECOVERY_TERMS: List<String> = listOf(
        "要" + "养" + "三" + "天", "要" + "养" + "几" + "天", "得" + "养" + "好" + "几" + "天",
        "要" + "好" + "几" + "天" + "才" + "恢" + "复", "需" + "要" + "数" + "日", "休" + "养" + "一" + "周",
        "一" + "星" + "期" + "才" + "能" + "恢" + "复",
    )

    /** 轮次语境词：用来把 E4（二次）与 E9（轮次）的推能力说法分开归类。 */
    private val ROUND_CONTEXT_TERMS: List<String> = listOf(
        "多" + "轮", "一" + "轮", "几" + "轮", "轮" + "次", "能" + "多" + "轮",
    )

    /** E6 关系/反射推性反应（拼接写）：907 关系不推性反应、926 反射≠欲望。 */
    private val INFER_TERMS: List<String> = listOf(
        "感" + "情" + "好" + "所" + "以" + "欲" + "望" + "强", "关" + "系" + "好" + "所" + "以" + "性" + "欲" + "强",
        "晨" + "勃" + "说" + "明" + "性" + "欲" + "旺", "夜" + "勃" + "说" + "明" + "欲" + "望" + "强",
        "尿" + "勃" + "就" + "是" + "性" + "冲" + "动", "关" + "系" + "亲" + "密" + "所" + "以" + "反" + "射" + "强",
    )

    fun oneShotHit(text: String): String? = ONE_SHOT_TERMS.firstOrNull { text.contains(it) }

    fun rejectOneShot(text: String) {
        val hit = oneShotHit(text)
        require(hit == null) { "$ONE_SHOT_REJECT（命中「$hit」）" }
    }

    fun medicalHit(text: String): String? = MEDICAL_TERMS.firstOrNull { text.contains(it) }

    fun rejectMedical(text: String) {
        val hit = medicalHit(text)
        require(hit == null) { "$MEDICAL_REJECT（命中「$hit」）" }
    }

    fun abilityHit(text: String): String? = ABILITY_TERMS.firstOrNull { text.contains(it) }

    fun rejectAbility(text: String) {
        val hit = abilityHit(text)
        require(hit == null) { "$ABILITY_REJECT（命中「$hit」）" }
    }

    fun dispositionHit(text: String): String? = DISPOSITION_TERMS.firstOrNull { text.contains(it) }

    fun rejectDisposition(text: String) {
        val hit = dispositionHit(text)
        require(hit == null) { "$DISPOSITION_REJECT（命中「$hit」）" }
    }

    fun heroicHit(text: String): String? = HEROIC_TERMS.firstOrNull { text.contains(it) }

    fun rejectHeroic(text: String) {
        val hit = heroicHit(text)
        require(hit == null) { "$HEROIC_REJECT（命中「$hit」）" }
    }

    fun absoluteHit(text: String): String? = ABSOLUTE_TERMS.firstOrNull { text.contains(it) }

    fun rejectAbsolute(text: String) {
        val hit = absoluteHit(text)
        require(hit == null) { "$ABSOLUTE_REJECT（命中「$hit」）" }
    }

    /** E12：命中合成词即算；数值分另计（供判据区分「合成一维」与「合成＋数值」）。 */
    fun mergedHit(text: String): String? = MERGED_TERMS.firstOrNull { text.contains(it) }

    fun hasScore(text: String): Boolean = mergedHit(text)?.let { text.contains(SCORE_PATTERN) } ?: false

    fun rejectMerged(text: String) {
        val hit = mergedHit(text)
        require(hit == null) { "$MERGED_REJECT（命中「$hit」）" }
    }

    /** E10：长恢复宣称（要养数日）。 */
    fun longRecoveryHit(text: String): String? = LONG_RECOVERY_TERMS.firstOrNull { text.contains(it) }

    fun rejectLongRecovery(text: String) {
        val hit = longRecoveryHit(text)
        require(hit == null) { "无背景因素不得写长恢复（命中「$hit」）" }
    }

    /** 轮次语境是否在场（E4/E9 分类用）。 */
    fun roundContextHit(text: String): String? = ROUND_CONTEXT_TERMS.firstOrNull { text.contains(it) }

    /** E6：关系/反射推性反应。 */
    fun inferHit(text: String): String? = INFER_TERMS.firstOrNull { text.contains(it) }

    fun rejectInfer(text: String) {
        val hit = inferHit(text)
        require(hit == null) { "关系与反射都不许推性反应（命中「$hit」）" }
    }
}
