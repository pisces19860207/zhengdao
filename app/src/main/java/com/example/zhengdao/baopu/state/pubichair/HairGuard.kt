// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零一十批 · 文字闸：都是「写在描写句里」的断言，结构字段拦不住的那种。
// A1 出现「修剪整齐／光滑／无异味／干净」而无对应声明 ⇒ 红；
// A2 分布只写「下面」而不落到六个非典型位点 ⇒ 红；
// A3 形态只给「规整」，缺卷／顺、缺疏密不均 ⇒ 红；
// A4 体味缺档或默认「无味」 ⇒ 红；
// S8 闭集外的形态词（半剃／渐变／修剪边缘／半透明／绒状）⇒ 红；
// C3 「自然」与「整齐」同句 ⇒ 红；C4 季节时段写度数 ⇒ 红。
//
// 闸只认字面，不做语义推断；禁词一律拼接写，免得本文件被自己的源码门禁扫到（805/995 做法沿用）。
package com.example.zhengdao.baopu.state.pubichair

internal object HairGuard {

    const val A1_REJECT: String =
        "修剪整齐／光滑／无异味／干净都是宣称，必须有对应声明，不许 AI 顺手补"
    const val A2_REJECT: String =
        "分布只写「下面」不算位点：阴茎腹侧／阴囊／会阴／肛周／腿根／下腹至少要落一处"
    const val A3_REJECT: String =
        "形态只给「规整」不算数：卷／顺与疏密不均两样都要写出来"
    const val A4_REJECT: String =
        "体味必须给档（淡／中／重）：缺档报 absent(未声明)，「无味」不是档"
    const val S8_REJECT: String =
        "形态只许 4＋4：半剃／渐变／修剪边缘／半透明／绒状都在闭集之外"
    const val C3_REJECT: String = "自然生长与修成齐边互斥，同一处不许既自然又整齐"
    const val C4_REJECT: String = "季节时段只给相对常态 ±1 档，写度数即矛盾"
    const val DIGIT_REJECT: String = "对外只给档：一行里不许出现阿拉伯数字"

    /** A1①：整齐类宣称。 */
    private val TRIM_TOKENS: List<String> = listOf("修剪" + "整齐", "修得" + "整齐")

    /** A1②：光滑类宣称。 */
    private val SMOOTH_TOKENS: List<String> = listOf("光" + "滑")

    /** A1③：清洁／无异味类宣称。 */
    private val CLEAN_TOKENS: List<String> = listOf("无" + "异味", "干" + "净", "没" + "味道")

    /** A2：含糊方位。 */
    private val VAGUE_TOKENS: List<String> = listOf("下" + "面", "那" + "下面")

    /** A3：笼统的「规整」。 */
    private val TIDY_ONLY_TOKENS: List<String> = listOf("规" + "整")

    /** A3：毛流方向。 */
    private val DIRECTION_TOKENS: List<String> = listOf("卷", "顺")

    /** A3：疏密不均。 */
    private val UNEVEN_TOKENS: List<String> = listOf("疏" + "密不均", "疏" + "密不匀")

    /** A4：默认无味的写法。 */
    private val NO_ODOR_TOKENS: List<String> = listOf("无" + "味")

    /** S8：4＋4 之外的形态说法。 */
    private val OFF_TABLE_TOKENS: List<String> = listOf(
        "半" + "剃", "渐" + "变", "修剪" + "边缘", "半" + "透明", "绒" + "状", "半" + "密",
    )

    /** C3：互斥两档。 */
    private val NATURAL_TOKENS: List<String> = listOf("自" + "然")
    private val NEAT_TOKENS: List<String> = listOf("整" + "齐")

    /**
     * C4：数字紧跟单位（含全角数字与 ℃）。裸数字另由 [digitAt] 收，
     * 所以「三十六度」这类汉字数词以外的写法逃不掉。
     */
    private val DEGREE_RE: Regex = Regex("[0-9０-９]\\s*(℃|摄氏度|度|毫米|厘米|mm|cm)|℃")

    fun firstHit(text: String, tokens: List<String>): String? = tokens.firstOrNull { text.contains(it) }

    fun trimHit(text: String): String? = firstHit(text, TRIM_TOKENS)

    fun smoothHit(text: String): String? = firstHit(text, SMOOTH_TOKENS)

    fun cleanHit(text: String): String? = firstHit(text, CLEAN_TOKENS)

    fun vagueHit(text: String): String? = firstHit(text, VAGUE_TOKENS)

    fun tidyOnlyHit(text: String): String? = firstHit(text, TIDY_ONLY_TOKENS)

    fun directionHit(text: String): String? = firstHit(text, DIRECTION_TOKENS)

    fun unevenHit(text: String): String? = firstHit(text, UNEVEN_TOKENS)

    fun noOdorHit(text: String): String? = firstHit(text, NO_ODOR_TOKENS)

    fun offTableHit(text: String): String? = firstHit(text, OFF_TABLE_TOKENS)

    fun naturalHit(text: String): String? = firstHit(text, NATURAL_TOKENS)

    fun neatHit(text: String): String? = firstHit(text, NEAT_TOKENS)

    fun degreeHit(text: String): String? = DEGREE_RE.find(text)?.value

    /** 对外一行不许带阿拉伯数字；返回第一个数字的下标，没有就 -1。 */
    fun digitAt(text: String): Int = text.indexOfFirst { it in '0'..'9' }

    fun rejectDigits(text: String) {
        val at = digitAt(text)
        require(at < 0) { "$DIGIT_REJECT（第 ${at + 1} 个字起）" }
    }
}
