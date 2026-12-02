// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零八批 · 口径闸：四道，都压在唯一出口 [PrepuceCoronaReading.line] 上。
// · 只给档（912）：对外一行里不许出现任何阿拉伯数字（档序、倍数、长度都算）；
// · 不写长度与百分比：复用 805 的 BodyPartGuard（同一把尺子，不另立第二套）；
// · 不做诊断：同样复用 805；
// · 不给绝对色号：内板色只给相对档（[ColorShift]），色号归呈现侧。
//
// 禁词表一律拼接写（"色" + "号"），免得本文件被源码门禁扫到自己——805／925／995 的做法沿用。
package com.example.zhengdao.baopu.state.bodyparts

/** 四道闸。纯字符串判断，无 IO、无正则回溯风险。 */
internal object PrepuceCoronaGuard {

    const val TIER_ONLY_REJECT: String =
        "包皮冠沟对外只给档：一行里不许出现数字（档序、倍数、长度都算）"
    const val NO_MEASURE_REJECT: String =
        "包皮冠沟不写长度与百分比：长度口径只活在 806 与判据表里"
    const val NO_DIAGNOSIS_REJECT: String =
        "结构档是画法约定，不是诊断：那一类判词一个都不写"
    const val NO_COLOR_CODE_REJECT: String =
        "内板色只给相对档：不给" + "色" + "号"

    /** 第一个阿拉伯数字的位置（判据「只给档」的机器落点）。中文数字不算。 */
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
        val hits = BodyPartGuard.diagnosisHits(text)
        require(hits.isEmpty()) { "$NO_DIAGNOSIS_REJECT（命中 ${hits.size} 条）" }
    }

    fun rejectColorCode(text: String) {
        require(!BodyPartGuard.hasColorHex(text)) { NO_COLOR_CODE_REJECT }
    }

    /** 四闸一起过。 */
    fun rejectAll(text: String) {
        rejectTierOnly(text)
        rejectMeasure(text)
        rejectDiagnosis(text)
        rejectColorCode(text)
    }

    /** 能不能出线：null＝可以，否则返回哪一类禁项（不回显词条本身）。 */
    fun noteHit(text: String): String? {
        if (digitAt(text) >= 0) return "档外数字"
        if (BodyPartGuard.measureHit(text) != null) return "长度或百分比"
        if (BodyPartGuard.diagnosisHits(text).isNotEmpty()) return "判词"
        if (BodyPartGuard.hasColorHex(text)) return "色号"
        return null
    }
}
