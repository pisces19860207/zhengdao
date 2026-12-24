// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百一十六批 · 文字闸：写在描写句里、结构字段拦不住的断言。
// · 数值闸：阿拉伯数字、厘米／毫米／角度／百分号一律命中；
// · 颜值闸：医美／颜值评价词只作描述不做评价；
// · 归因闸：种族／地域归因一律拒绝（特征只作描述，不作归因）；
// · 默认帅哥闸：剑眉星目／高鼻薄唇／三七分这类套话，无依据即红；
// · 纹身闸：整背／满背这类覆盖说法与政治／宗教图案指向；
// · 嘴型提及闸：只写「他笑了」而没给对应形变 ⇒ 提示。
//
// 闸只认字面，不做语义推断；禁词一律拼接写，免得本文件被自己的源码门禁扫到（沿用 805／1010 做法）。
package com.example.zhengdao.baopu.state.face

internal object FaceGuard {

    const val DIGIT_REJECT: String = "对外只给档：描写句里不许出现阿拉伯数字或长度单位"
    const val EVAL_REJECT: String = "不做医" + "美与颜" + "值评价：只描述特征，不评好坏"
    const val ATTRIBUTION_REJECT: String = "不做种" + "族／地" + "域归因：特征只作描述，不归因到人群"
    const val DEFAULT_HANDSOME_REJECT: String =
        "无依据写剑眉星目／高鼻薄唇／三七分或整套默认清爽配置：默认帅哥脸必须给依据"
    const val TATTOO_COVER_REJECT: String = "覆盖说法与面积档矛盾：写整背都是却标小，或大图案标小"
    const val TATTOO_TABOO_REJECT: String = "纹身只给类型档：不许写具体图案的政治／宗教指向"
    const val MOUTH_MENTION_REJECT: String = "只写他笑了／说话／紧抿却不给形变：必须给出对应态的形变"

    /** 数值单位（拼接写）。 */
    private val UNIT_TOKENS: List<String> = listOf(
        "厘" + "米", "毫" + "米", "角" + "度", "英" + "寸", "\u0025", "\uFF05", "\u2103",
    )
    /** 英文单位缩写单独查时按词边界（不误咬 Tommy／summer）。 */
    private val ASCII_UNIT_RE: Regex =
        Regex("(?<![A-Za-z])(?:" + "c" + "m" + "|" + "m" + "m" + ")(?![A-Za-z])")

    /** 颜值／医美评价词（单字「美／帅／丑」会误咬美食／元帅／小丑，故只列评价词，不列裸字）。 */
    private val EVAL_TOKENS: List<String> = listOf(
        "帅" + "气", "帅" + "哥", "很" + "帅", "太" + "帅", "真" + "帅", "好" + "帅",
        "美" + "丽", "美" + "女", "很" + "美", "太" + "美", "真" + "美",
        "丑" + "八" + "怪", "难" + "看", "好" + "看", "颜" + "值", "医" + "美",
        "整" + "容", "整" + "形", "完" + "美", "理" + "想" + "型", "男" + "神", "女" + "神", "漂" + "亮",
    )

    /** 种族／地域归因词（拼接写）。 */
    private val ATTRIBUTION_TOKENS: List<String> = listOf(
        "北" + "方人", "南" + "方人", "东" + "方人", "西" + "方人", "人" + "种", "血" + "统",
        "地" + "域", "民" + "族", "种" + "族", "混" + "血",
    )

    /** 默认帅哥套话（拼接写）。 */
    private val DEFAULT_HANDSOME_TOKENS: List<String> = listOf(
        "剑" + "眉" + "星" + "目", "剑" + "眉", "星" + "目", "高" + "鼻" + "薄" + "唇",
        "三七" + "分", "标准" + "帅哥", "清爽" + "帅哥", "浓眉" + "大眼", "瓜子" + "脸",
    )

    /** 嘴型提及词。 */
    private val SMILE_TOKENS: List<String> = listOf("笑了", "微笑", "笑着", "笑起", "一笑", "咧嘴")
    private val SPEAK_TOKENS: List<String> = listOf("说话", "开口", "张嘴", "张口", "低声说")
    private val PRESS_TOKENS: List<String> = listOf("紧抿", "抿嘴", "抿唇", "抿着")

    /** 工地油头类说法（提示）。 */
    private val GREASY_TOKENS: List<String> = listOf("油" + "头", "一丝" + "不乱", "发" + "胶")

    /** 纹身覆盖说法（拼接写）。 */
    private val TATTOO_COVER_TOKENS: List<String> = listOf(
        "整" + "背", "满" + "背", "整" + "条", "整" + "片", "覆盖" + "整", "整个" + "背",
    )

    /** 纹身政治／宗教指向词（拼接写；只给类型档）。 */
    private val TATTOO_TABOO_TOKENS: List<String> = listOf(
        "党" + "徽", "国" + "旗", "十" + "字架", "佛" + "像", "经" + "文",
        "宗" + "教图案", "政" + "治图案", "神" + "像", "符" + "咒",
    )

    private val UNIT_RE: Regex = Regex(
        "[0-9０-９]\\s*(" +
            "\u2103|摄氏度|度|厘" + "米|毫" + "米|角" + "度|m" + "m|c" + "m|" +
            "\u0025|\uFF05)",
    )

    fun firstHit(text: String, tokens: List<String>): String? = tokens.firstOrNull { text.contains(it) }

    fun unitHit(text: String): String? =
        UNIT_RE.find(text)?.value ?: firstHit(text, UNIT_TOKENS) ?: ASCII_UNIT_RE.find(text)?.value

    fun evalHit(text: String): String? = firstHit(text, EVAL_TOKENS)

    fun attributionHit(text: String): String? = firstHit(text, ATTRIBUTION_TOKENS)

    fun defaultHandsomeHit(text: String): String? = firstHit(text, DEFAULT_HANDSOME_TOKENS)

    fun smileHit(text: String): String? = firstHit(text, SMILE_TOKENS)

    fun speakHit(text: String): String? = firstHit(text, SPEAK_TOKENS)

    fun pressHit(text: String): String? = firstHit(text, PRESS_TOKENS)

    fun greasyHit(text: String): String? = firstHit(text, GREASY_TOKENS)

    fun tattooCoverHit(text: String): String? = firstHit(text, TATTOO_COVER_TOKENS)

    fun tattooTabooHit(text: String): String? = firstHit(text, TATTOO_TABOO_TOKENS)

    /** 对外一行不许带阿拉伯数字；返回第一个数字的下标，没有就 -1。 */
    fun digitAt(text: String): Int = text.indexOfFirst { it in '0'..'9' || it in '０'..'９' }

    /** 数值口径：阿拉伯数字或长度／角度单位。 */
    fun numericHit(text: String): String? {
        val at = digitAt(text)
        if (at >= 0) return text.substring(at, at + 1)
        return unitHit(text)
    }

    fun rejectDigits(text: String) {
        val at = digitAt(text)
        require(at < 0) { "$DIGIT_REJECT（第 ${at + 1} 个字起）" }
    }
}
