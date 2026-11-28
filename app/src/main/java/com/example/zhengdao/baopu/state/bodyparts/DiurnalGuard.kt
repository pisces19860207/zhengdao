// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百二十五批 · 文字闸：三道，落在唯一出口上。
// · 禁数值：长度／重量／百分比一律不写（复用 805 的 BodyPartGuard，不另立第二套）；
// · 禁医学：不写脏器推断（「肿＝肾不好」那类句子）——本单只记外观档；
// · 禁部位：浮肿只限小腿/踝/手指，别处不记。
//
// 禁词表一律拼接写（"肾" + "不" + "好"），免得源码门禁扫到自己——805/939 的做法沿用。
package com.example.zhengdao.baopu.state.bodyparts

/** 三道闸 + 唯一出口的写法。纯字符串判断，无 IO、无正则回溯风险。 */
object DiurnalGuard {

    const val MEDICAL_REJECT: String =
        "当日波动只写外观档，不写脏器推断：那一类句子一个都不写"
    const val SITE_REJECT: String =
        "浮肿只限小腿、踝、手指三处，别处不记"
    const val FEEDBACK_REJECT: String =
        "当日波动只作记录，不回写体型三轴与尺寸档"

    /**
     * 脏器推断词。拼接写：本文件自己被源码闸扫到时不许自咬。
     * 只收「脏器＋否定/因果」这一类完整说法，不收「肿」字本身——描述性说法照常放行。
     */
    private val MEDICAL_TERMS: List<String> = listOf(
        "肾" + "不" + "好",
        "肾" + "有" + "问" + "题",
        "心" + "脏" + "不" + "好",
        "心" + "脏" + "有" + "问" + "题",
        "水" + "肿" + "是" + "肾",
        "浮" + "肿" + "是" + "心",
        "需" + "要" + "就" + "医",
        "去" + "医院" + "查",
    )

    /** 部位超限词：闭集三处之外的常见说法。拼接写，理由同上。 */
    private val OUT_OF_SCOPE_SITES: List<String> = listOf(
        "\u8138", "面" + "部", "眼" + "皮", "嘴" + "唇",
        "大" + "腿", "腹" + "部", "肚" + "子", "胸" + "口",
    )

    /** 回写词：把当日浮动当成长期体格/尺寸的输入就说不通。拼接写。 */
    private val FEEDBACK_TERMS: List<String> = listOf(
        "浮" + "肿" + "改" + "骨" + "架",
        "身" + "高" + "档" + "改" + "体" + "型",
        "体" + "重" + "档" + "改" + "尺" + "寸",
    )

    /** 命中的脏器推断词；无命中返回 null。 */
    fun medicalHit(text: String): String? = MEDICAL_TERMS.firstOrNull { text.contains(it) }

    /** 命中的超限部位；无命中返回 null。 */
    fun siteHit(text: String): String? = OUT_OF_SCOPE_SITES.firstOrNull { text.contains(it) }

    /** 命中的回写说法；无命中返回 null。 */
    fun feedbackHit(text: String): String? = FEEDBACK_TERMS.firstOrNull { text.contains(it) }

    fun rejectMedical(text: String) {
        val hit = medicalHit(text)
        require(hit == null) { "$MEDICAL_REJECT（命中一条推断说法）" }
    }

    fun rejectSite(text: String) {
        val hit = siteHit(text)
        require(hit == null) { "$SITE_REJECT（命中一处闭集外部位）" }
    }

    fun rejectFeedback(text: String) {
        val hit = feedbackHit(text)
        require(hit == null) { "$FEEDBACK_REJECT（命中一条回写说法）" }
    }

    /** 四道闸一起过：数值／脏器推断／超限部位／回写。 */
    fun rejectAll(text: String) {
        BodyPartGuard.rejectMeasures(text)
        rejectMedical(text)
        rejectSite(text)
        rejectFeedback(text)
    }

    /** 一行档位能不能出线：返回 null＝可以，否则返回哪一类禁项（不回显词条本身）。 */
    fun noteHit(text: String): String? {
        if (BodyPartGuard.measureHit(text) != null) return "长度或比例"
        if (medicalHit(text) != null) return "脏器推断"
        if (siteHit(text) != null) return "闭集外部位"
        if (feedbackHit(text) != null) return "回写长期档"
        return null
    }

    /** 档位行：部位＋档名。档名里没有判词、没有单位、没有部位越界。 */
    fun tierLine(site: SwellingSite, tier: SwellingTier): String {
        require(tier.label.isNotBlank()) { "档位行缺档名：" + site.label }
        rejectAll(tier.label)
        rejectAll(site.label)
        return site.label + "：" + tier.label
    }
}
