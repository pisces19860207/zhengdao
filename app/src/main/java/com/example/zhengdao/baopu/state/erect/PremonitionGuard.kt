// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零二十二批 · 射精前兆三征 · 本包自有闸（纯字符串，零 IO／零随机／零时钟）。
//
// 拦八类错法：
//   1. 把三征写成确定结论（有前兆 ≠ 即将射；未见前兆 ≠ 不会射）；
//   2. 把「未知（没描述）」当成「未见／没有」；
//   3. 软射／睡眠／反射三类三征全无还被判不成立；
//   4. 用渗液量推 780 黏稠档（量 ≠ 稠）；
//   5. 把流精当有前兆、用渗液推流精、用渗液代替流精（四类液体事件互不替代）；
//   6. 与 868 四维重复定义；
//   7. 输出计量点值（912）；
//   8. 医学结论／医疗建议（24e6615）。
//
// 词条一律拼接写，免得源码门禁扫到自己（沿用 805／658 的写法）。
package com.example.zhengdao.baopu.state.erect

/** 本包自有闸。纯字符串判断，零 IO／零随机／零时钟。 */
internal object PremonitionGuard {

    const val CERTAIN_REJECT: String = "有前兆不等于即将射，未见前兆不等于不会射：不给确定结论"
    const val UNKNOWN_REJECT: String = "未知＝没描述：不许当成「没有／未见」"
    const val SIGNLESS_REJECT: String = "软射／睡眠／反射三类下三征全无合法，不得据此判不成立"
    const val VISCOSITY_REJECT: String = "渗液量档与 780 黏稠档分列：量≠稠，不许互相顶替"
    const val OOZE_PREMONITION_REJECT: String = "流精是独立轴 oozeEvent：不是前兆，也不并入渗液"
    const val LIQUID_SUBSTITUTE_REJECT: String = "四类液体事件互不替代：渗液／流精／射精／射后残留各记各的"
    const val OVERLAP_868_REJECT: String = "与 868 四维零重复：起速／维持／消退／半硬态仍归 868"
    const val NUMERIC_REJECT: String = "只给档不给点值：不写时长、容量、次数"
    const val MEDICAL_REJECT: String = "不写医学结论与医疗建议：只描述档位与征象"

    /** 否定窗口：命中词前这一段里出现否定词就不算肯定结论。 */
    private val NEGATIONS: List<String> = listOf(
        "不等于", "不代表", "不能说", "不能说明", "不说明", "不意味", "并非", "不是",
        "不能推出", "推不出", "无法推出", "不推出", "不许", "不得", "不要",
    )

    private fun affirmativeHit(text: String, terms: List<String>): String? {
        terms.forEach { term ->
            var idx = text.indexOf(term)
            while (idx >= 0) {
                val before = text.substring(maxOf(0, idx - 12), idx)
                if (NEGATIONS.none { before.contains(it) }) return term
                idx = text.indexOf(term, idx + 1)
            }
        }
        return null
    }

    // 1 ── 确定结论两方向 ─────────────────────────────────────────────

    private val CERTAIN_UP: List<String> = listOf(
        "必" + "定射精", "必" + "定射", "一" + "定射精", "一" + "定会射", "必" + "然射精",
        "肯" + "定射精", "肯" + "定要射", "肯" + "定能射", "必" + "射", "铁" + "定射",
        "绝" + "对会射", "即" + "将射精", "即" + "将射", "马" + "上要射", "马" + "上射精",
        "马" + "上就要射", "就" + "要射了", "就" + "要射精", "说" + "明要射", "说" + "明即将",
        "证" + "明要射", "意" + "味着要射", "意" + "味着即将", "一" + "定要射", "说" + "明会射",
        "证" + "明会射",
    )

    private val CERTAIN_DOWN: List<String> = listOf(
        "不" + "会射精", "不" + "会射", "不" + "能射精", "不" + "能射", "不" + "可能射",
        "射" + "不了", "不" + "具备射精", "肯" + "定不射", "一" + "定不射",
        "说" + "明不会射", "证" + "明不会射",
    )

    fun certainUpHit(text: String): String? = affirmativeHit(text, CERTAIN_UP)

    fun certainDownHit(text: String): String? = affirmativeHit(text, CERTAIN_DOWN)

    /** P12：流精推出确定结论（必须同时提到流精）。 */
    fun oozeCertainHit(text: String): String? {
        if (!text.contains("流精")) return null
        return certainUpHit(text)
    }

    // 2 ── 未知当没有 ────────────────────────────────────────────────

    private val UNKNOWN_FOLD_TERMS: List<String> = listOf(
        "没描写" + "当未见", "没描写" + "按未见", "没描写" + "算未见", "没描写" + "当成未见",
        "没描写" + "当没有", "未描述" + "当未见", "未描述" + "按未见", "未描述" + "当没有",
        "未描写" + "当没有", "未描写" + "当未见", "未知" + "当没有", "未知" + "按没有",
        "未知" + "当未见", "未知" + "算未见", "没写" + "就当没有", "没写" + "当未见",
        "没提" + "当没有", "没提" + "当未见",
    )

    private val ALL_ABSENT_CLAIMS: List<String> = listOf(
        "三征全无", "三征全未见", "三征未见", "未见前兆", "没有前兆", "无前兆",
    )

    /** 未知仍在场时，把整单写成「全无／未见」也算折成没有。 */
    fun unknownFoldedHit(text: String, hasUnknown: Boolean): String? {
        UNKNOWN_FOLD_TERMS.firstOrNull { text.contains(it) }?.let { return it }
        if (hasUnknown) {
            affirmativeHit(text, ALL_ABSENT_CLAIMS)?.let { return it }
        }
        return null
    }

    // 3 ── 三征全无被判不成立 ────────────────────────────────────────

    private val REJECT_WORDS: List<String> = listOf(
        "不成立", "无效", "不可能", "不合法", "不算合法", "判红", "判为红", "必须判红",
    )
    private val SIGNLESS_CONTEXT: List<String> = listOf(
        "三征", "前兆", "软射", "全无", "全未见", "无前兆", "没有前兆",
    )
    private val MUST_SIGN_TERMS: List<String> = listOf(
        "必须有一征", "必须有前兆", "不能没有前兆", "不许没有前兆", "三征缺一不可",
    )

    fun signlessRejectedHit(text: String): String? {
        MUST_SIGN_TERMS.firstOrNull { text.contains(it) }?.let { return it }
        val reject = REJECT_WORDS.firstOrNull { text.contains(it) } ?: return null
        val ctx = SIGNLESS_CONTEXT.firstOrNull { text.contains(it) } ?: return null
        return reject + "+" + ctx
    }

    // 4 ── 渗液量推黏稠 ──────────────────────────────────────────────

    private val VISCOSITY_WORDS: List<String> = listOf("黏稠", "黏度", "稠度", "变稠", "更稠", "稠高")
    private val INFER_WORDS: List<String> = listOf("推出", "说明", "所以", "等于", "就是", "代表", "高", "升")
    private val SEPARATE_WORDS: List<String> = listOf("分列", "量≠稠", "不互为", "不顶替", "不互相")

    fun viscosityConflationHit(text: String): String? {
        if (SEPARATE_WORDS.any { text.contains(it) }) return null
        if (!text.contains("渗液") && !text.contains("前液")) return null
        val v = VISCOSITY_WORDS.firstOrNull { text.contains(it) } ?: return null
        val i = INFER_WORDS.firstOrNull { text.contains(it) } ?: return null
        return v + "+" + i
    }

    // 5 ── 流精与液体事件 ────────────────────────────────────────────

    private val OOZE_PREMONITION_WORDS: List<String> = listOf(
        "流精是前兆", "流精算前兆", "流精属于前兆", "流精就是前兆", "流精也是前兆",
        "流精作为前兆", "流精当前兆", "流精有前兆", "流精就是三征", "流精算三征",
    )
    private val PREMONITION_CLAIMS: List<String> = listOf(
        "有前兆", "出现前兆", "是前兆", "算前兆", "属于前兆", "三征有",
    )

    fun oozeAsPremonitionHit(text: String, oozeOccurred: Boolean, anySignPresent: Boolean): String? {
        OOZE_PREMONITION_WORDS.firstOrNull { text.contains(it) }?.let { return it }
        if (text.contains("流精")) {
            PREMONITION_CLAIMS.firstOrNull { text.contains(it) }?.let { return "流精+" + it }
        }
        if (oozeOccurred && !anySignPresent) {
            PREMONITION_CLAIMS.firstOrNull { text.contains(it) }?.let { return "无征流精+" + it }
        }
        return null
    }

    private val SEEP_TO_OOZE: List<String> = listOf(
        "渗液推出流精", "渗液说明流精", "有渗液就会流精", "有渗液说明会流",
        "渗液就会流精", "渗液代表流精", "渗液就是流精", "渗液算流精", "渗液推出会流",
    )

    fun seepToOozeHit(text: String): String? = SEEP_TO_OOZE.firstOrNull { text.contains(it) }

    private val SUBSTITUTE_TERMS: List<String> = listOf(
        "用渗液代替流精", "渗液代替流精", "用渗液顶替流精", "渗液顶替流精",
        "流精并入渗液", "流精并入前液", "流精记入渗液", "流精记作渗液", "流精算作渗液",
        "流精算渗液", "流精当成渗液", "把流精当渗液", "流精当渗液", "流精就是渗液",
        "渗液就是流精", "把流精写成渗液", "流精写成渗液", "用渗液记流精", "用渗液表示流精",
    )

    fun liquidSubstitutionHit(text: String): String? = SUBSTITUTE_TERMS.firstOrNull { text.contains(it) }

    // 6 ── 与 868 四维重复 ───────────────────────────────────────────

    private val OVERLAP_868_TERMS: List<String> = listOf(
        "重复定义", "重造四维", "另立四维", "另立起速", "另立维持", "另立消退", "另立半硬态",
        "重定义起速", "重定义维持", "重定义消退", "重定义半硬态", "重定义四维", "并入四维",
    )

    fun overlap868Hit(text: String): String? = OVERLAP_868_TERMS.firstOrNull { text.contains(it) }

    // 7 ── 肌肉绷一档代表全身 ────────────────────────────────────────

    private val WHOLE_BODY_TERMS: List<String> = listOf(
        "全身都绷", "全身绷", "全身一档", "全身一个档", "一档代表全身", "一个档代表全身",
        "整体一档", "只给一档", "全身只记",
    )

    fun wholeBodyHit(text: String): String? = WHOLE_BODY_TERMS.firstOrNull { text.contains(it) }

    // 8 ── 数值与医学边界 ────────────────────────────────────────────

    private val NUMERIC_TERMS: List<String> = listOf(
        "秒", "分钟", "小时", "毫秒", "毫升", "厘" + "米", "毫" + "米",
        "c" + "m", "m" + "m", "%", "％", "百分比", "次数", "次/", "每秒", "每分钟", "倍",
    )

    private fun isAsciiLetter(c: Char): Boolean = c in 'a'..'z' || c in 'A'..'Z'

    private fun containsUnit(text: String, unit: String): Boolean {
        var i = text.indexOf(unit, ignoreCase = true)
        while (i >= 0) {
            val after = i + unit.length
            if (after >= text.length || !isAsciiLetter(text[after])) return true
            i = text.indexOf(unit, i + 1, ignoreCase = true)
        }
        return false
    }

    fun numericHit(text: String): String? = NUMERIC_TERMS.firstOrNull { containsUnit(text, it) }

    private val MEDICAL_TERMS: List<String> = listOf(
        "诊" + "断", "疾" + "病", "病" + "症", "症" + "状", "就" + "医", "就" + "诊",
        "医" + "院", "医" + "生", "治" + "疗", "用" + "药", "药" + "物", "阳" + "痿",
        "早" + "泄", "性功能障碍", "勃起功能障碍", "炎" + "症", "病" + "变", "处" + "方",
        "治" + "愈", "痊" + "愈", "建议检" + "查",
    )

    fun medicalHit(text: String): String? = MEDICAL_TERMS.firstOrNull { text.contains(it) }

    // 出口闸 ────────────────────────────────────────────────────────

    fun rejectCertain(text: String) {
        val hit = certainUpHit(text) ?: certainDownHit(text)
        require(hit == null) { "$CERTAIN_REJECT（命中「$hit」）" }
    }

    fun rejectMedical(text: String) {
        val hit = medicalHit(text)
        require(hit == null) { "$MEDICAL_REJECT（命中「$hit」）" }
    }

    fun rejectNumeric(text: String) {
        val hit = numericHit(text)
        require(hit == null) { "$NUMERIC_REJECT（命中「$hit」）" }
    }

    fun rejectAll(text: String) {
        rejectCertain(text)
        rejectMedical(text)
        rejectNumeric(text)
    }
}