// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百九十五批 · 口径闸：三道，都压在唯一出口 [ProportionBlock.line] 上。
// · 判据六：对外只给档——一行里不许出现任何阿拉伯数字（厘米、比值、倍数都是"外泄的数"）；
// · 判据一：不做像素测量——本包不碰像素，闸只做静态兜底（见源码门禁 ProportionSourceAssertTest）；
// · 边界：不宣称医学标准——档名与理由都不带判词。
//
// 长度单位与百分比复用 805 的 [BodyPartGuard]（同一把尺子），不另立第二套。
// 禁词表一律拼接写（"诊" + "断"），免得本文件被源码门禁扫到自己——805/925 的做法沿用。
package com.example.zhengdao.baopu.state.bodyparts

/** 三道闸。纯字符串判断，无 IO、无正则回溯风险。 */
object ProportionGuard {

    const val TIER_ONLY_REJECT: String =
        "比例块对外只给档：一行里不许出现数字（比值、厘米、倍数都算）"
    const val NO_MEASURE_REJECT: String =
        "比例块不写长度与百分比：长度口径只活在判据表里"
    const val NO_DIAGNOSIS_REJECT: String =
        "比例档是画风约定，不是发育分期：那一类判词一个都不写"

    /**
     * 判词表。拼接写：本文件自己被源码闸扫到时不许自咬。
     * 只收"把人当病例说"的完整说法；「矮」「高」这类纯高低词照常放行——
     * 它们说的是档位，不是评价。
     */
    private val DIAGNOSIS_TERMS: List<String> = listOf(
        "诊" + "断",
        "病" + "理",
        "确" + "诊",
        "畸" + "形",
        "侏" + "儒",
        "矮" + "小" + "症",
        "发" + "育" + "迟" + "缓",
        "比" + "例" + "失" + "调",
    )

    /** 医学口吻：这几条只用来挡"把约定写成标准"的句子。 */
    private val CLINICAL_TERMS: List<String> = listOf(
        "医" + "学" + "标" + "准",
        "临" + "床",
        "参" + "考" + "值",
        "正" + "常" + "范" + "围",
    )

    /** 命中的判词；无命中返回 null。 */
    fun diagnosisHit(text: String): String? = DIAGNOSIS_TERMS.firstOrNull { text.contains(it) }

    /** 命中的医学口吻；无命中返回 null。 */
    fun clinicalHit(text: String): String? = CLINICAL_TERMS.firstOrNull { text.contains(it) }

    /**
     * 判据六的机器落点：第一个阿拉伯数字的位置。
     * 中文数字（"九头身"写作「超九头」）不算——档名用语文本就是本单的写法。
     */
    fun digitAt(text: String): Int = text.indexOfFirst { it in '0'..'9' }

    fun rejectTierOnly(text: String) {
        val at = digitAt(text)
        require(at < 0) { "$TIER_ONLY_REJECT（第 ${at + 1} 个字起）" }
    }

    fun rejectMeasure(text: String) {
        val hit = BodyPartGuard.measureHit(text)
        require(hit == null) { "$NO_MEASURE_REJECT（命中「$hit」）" }
    }

    fun rejectDiagnosis(text: String) {
        val hit = diagnosisHit(text) ?: clinicalHit(text)
        require(hit == null) { "$NO_DIAGNOSIS_REJECT（命中一条判词）" }
    }

    /** 三闸一起过：只给档／不写长度／不写判词。 */
    fun rejectAll(text: String) {
        rejectTierOnly(text)
        rejectMeasure(text)
        rejectDiagnosis(text)
    }

    /** 一段文字能不能出线：返回 null＝可以，否则返回哪一类禁项（不回显词条本身）。 */
    fun noteHit(text: String): String? {
        if (digitAt(text) >= 0) return "档外数字"
        if (BodyPartGuard.measureHit(text) != null) return "长度或百分比"
        if (diagnosisHit(text) != null || clinicalHit(text) != null) return "判词"
        return null
    }
}
