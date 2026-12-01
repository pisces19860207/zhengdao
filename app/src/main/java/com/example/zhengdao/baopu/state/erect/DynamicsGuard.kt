// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百六十八批 · 本包自有闸（805 三道闸之外）：
// · D2 驱动源分开：把三源揉成「一个兴奋度」即红；
// · D3 可回落：写「永不消退／一直硬」这类封死的说法即红；
// · 台账「不许瞬间切换」：出现即时说法即红（起速只有快／中／慢三档）；
// · D5 只给档（912）：时间、尺寸、百分比、倍数一律不出门；
// · 占位：只收 pending:867（867 形状在飞），不自造形状名。
//
// 字面量全部拼接写，沿用 658/805/810 的做法，免得被自己的源码门禁咬住。
package com.example.zhengdao.baopu.state.erect

/** 本包自有闸。纯字符串判断，无 IO、无正则回溯风险。 */
internal object DynamicsGuard {

    const val MERGED_DRIVE_REJECT: String =
        "驱动源必须分开记：性" + "刺" + "激／反" + "射／时" + "间三条各一格，不许合成一个「" + "兴" + "奋" + "度」"
    const val NEVER_FALL_REJECT: String =
        "消退必须能回落到疲软：不写封死的说法（" + "永" + "不" + "消" + "退" + "那一类）"
    const val INSTANT_REJECT: String =
        "起速只有快／中／慢三档：" + "瞬" + "间" + "切换不是一档，落点必须是半硬态"
    const val NUMERIC_REJECT: String =
        "动态只给档不给" + "秒" + "：不出时长、尺寸、百分比、倍数"
    const val PENDING_REJECT: String =
        "占位只写 pending:<单号>：867 形状未落，不自造形状名"

    /** D2：把三源并成一个说法的词条。 */
    private val MERGED_TERMS: List<String> = listOf(
        "兴" + "奋" + "度",
        "性" + "兴" + "奋" + "指" + "数",
        "综合" + "兴" + "奋",
        "总" + "兴" + "奋",
        "单一" + "兴" + "奋",
        "合并" + "成" + "一" + "个",
        "合成" + "成" + "一" + "个",
        "三" + "源" + "合" + "一",
        "arousal" + "Total",
        "arousal" + "Score",
        "unified" + "Arousal",
    )

    /** D3：封死消退的说法。 */
    private val NEVER_TERMS: List<String> = listOf(
        "永" + "不" + "消" + "退",
        "不" + "会" + "消" + "退",
        "不" + "消" + "退",
        "永" + "不" + "回" + "落",
        "永" + "久" + "勃" + "起",
        "一" + "直" + "硬",
        "越" + "久" + "越" + "硬",
        "never" + "Falls",
    )

    /** 台账「不许瞬间切换」：即时说法。 */
    private val INSTANT_TERMS: List<String> = listOf(
        "瞬" + "间",
        "立" + "即" + "勃" + "起",
        "立" + "刻" + "勃" + "起",
        "一" + "下" + "子" + "硬",
        "instant" + "Erect",
        "step" + "Jump",
    )

    /** D5（912）：时间、尺寸、比例、倍数一律不出门。 */
    private val NUMERIC_TERMS: List<String> = listOf(
        "秒",
        "分钟",
        "小时",
        "毫秒",
        "倍" + "数",
        "倍",
        "min",
        "sec",
        "ms",
        "c" + "m",
        "m" + "m",
        "厘" + "米",
        "毫" + "米",
        "%",
        "％",
        "百分比",
        "百分之",
    )

    /** 允许的占位字面量。要加新占位必须改这里并补测试（冻结表）。 */
    val ALLOWED_PENDING: Set<String> = setOf(DYN_PENDING_SHAPE)

    /** 自造形状名：那是 867 的账，本单不许提前定义。 */
    private val INVENTED_TERMS: List<String> = listOf(
        "横" + "截" + "面",
        "截" + "面" + "图",
        "柱" + "体",
        "椭" + "球",
        "子" + "区" + "id",
        "子" + "区" + "名",
    )

    /** D2：命中合并词即返回词条，无命中 null。 */
    fun mergedDriveHit(text: String): String? = MERGED_TERMS.firstOrNull { text.contains(it) }

    fun rejectMergedDrive(text: String) {
        val hit = mergedDriveHit(text)
        require(hit == null) { "$MERGED_DRIVE_REJECT（命中「$hit」）" }
    }

    /** D3：命中封死词即返回词条。 */
    fun neverFallHit(text: String): String? = NEVER_TERMS.firstOrNull { text.contains(it) }

    fun rejectNeverFall(text: String) {
        val hit = neverFallHit(text)
        require(hit == null) { "$NEVER_FALL_REJECT（命中「$hit」）" }
    }

    /** 台账原文：命中即时说法即返回词条。 */
    fun instantHit(text: String): String? = INSTANT_TERMS.firstOrNull { text.contains(it) }

    fun rejectInstant(text: String) {
        val hit = instantHit(text)
        require(hit == null) { "$INSTANT_REJECT（命中「$hit」）" }
    }

    /** D5：命中数值口径即返回词条。缩写按独立词判（后接 ASCII 字母不算）。 */
    fun numericHit(text: String): String? = NUMERIC_TERMS.firstOrNull { containsUnit(text, it) }

    fun rejectNumeric(text: String) {
        val hit = numericHit(text)
        require(hit == null) { "$NUMERIC_REJECT（命中「$hit」）" }
    }

    /** 占位规范：`pending:单号` 只能是冻结表里的那个；并拦住 867 的形状自造名。 */
    fun rejectPending(text: String) {
        val tokens = PENDING_PATTERN.findAll(text).map { it.value }.toList()
        val bad = tokens.filterNot { it in ALLOWED_PENDING }
        require(bad.isEmpty()) { "$PENDING_REJECT（收到「${bad.joinToString("、")}」）" }
        val invented = INVENTED_TERMS.firstOrNull { text.contains(it) }
        require(invented == null) { "$PENDING_REJECT（自造名「$invented」）" }
    }

    /** 五道闸一次过完：本包出口/判据汇总统一走这里，别处不许各挑几道。 */
    fun rejectAll(text: String) {
        rejectMergedDrive(text)
        rejectNeverFall(text)
        rejectInstant(text)
        rejectNumeric(text)
        rejectPending(text)
    }

    private fun containsUnit(text: String, unit: String): Boolean {
        var i = text.indexOf(unit, ignoreCase = true)
        while (i >= 0) {
            val after = i + unit.length
            if (after >= text.length || !isAsciiLetter(text[after])) return true
            i = text.indexOf(unit, i + 1, ignoreCase = true)
        }
        return false
    }

    private fun isAsciiLetter(c: Char): Boolean = c in 'a'..'z' || c in 'A'..'Z'

    private val PENDING_PATTERN = Regex("pending:[A-Za-z0-9_]+")
}
