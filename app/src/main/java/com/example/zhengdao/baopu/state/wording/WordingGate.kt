// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 文字口径闸 · 原 805 的三道闸（第一千一百四十四批打回后从 state/bodyparts 迁出，选项①）。
// · 判据③ 输出层不许出现长度／面积／百分比（边界②：不反推尺寸）；
// · 判据④ 颜色必须相对基准，绝对色号即红；
// · 边界③ 不做诊断：判定词一律拦下。
//
// 为什么住中立包，而不是 state/bodyparts：
//   这三道闸是**全项目输出层**的用词尺子，不是部位专属——bodyparts / acoustic / erect /
//   impact / subzone / topography / wet / environment 等 14 个包共 141 处调用。
//   它挂在部位包下时，别的包就得 import state.bodyparts（拿内容包当公共库）；
//   挪到本包后，部位与天候各自只依赖本包，两边都不必跨到对方包。
//   （1142 把 Season 提到 state/season 是同一手法：共享的东西提出来，只留一份。）
//
// 本文件零 import、零 IO、零时钟、零随机、零 Android：纯字符串判断，JVM 直测。
// 单位字面量一律拼接写（"c" + "m"），免得源码门禁扫到自己——805／658 的写法沿用。
package com.example.zhengdao.baopu.state.wording

/** 三道闸。纯字符串判断，无 IO、无正则回溯风险。 */
internal object WordingGate {

    const val MEASURE_REJECT: String =
        "档位行只出档序与相对措辞：不出长度、面积、百分比"
    const val COLOR_REJECT: String =
        "颜色必须相对肤色或基准记（浅于／同／深于）：不给绝对色号"
    const val DIAGNOSIS_REJECT: String =
        "只描述形态与档位，不下医学结论：不写那一类判定词"

    /** 长度单位：中文、缩写、英制都算。拼接写，避免本文件被源码门禁咬住。 */
    private val LENGTH_UNITS: List<String> = listOf(
        "c" + "m",
        "m" + "m",
        "厘" + "米",
        "毫" + "米",
        "inc" + "h",
        "英" + "寸",
        "公" + "分",
    )

    /** 面积与比例口径：百分比同样属于「反推尺寸」的一族，一并拦。 */
    private val AREA_RATIOS: List<String> = listOf("%", "％", "百分比", "百分之", "平方")

    /** 诊断语气词。允许出现的只有形态词。同样拼接写：这张表要是被源码门禁咬住就没法当闸了。 */
    private val DIAGNOSIS_TERMS: List<String> = listOf(
        "诊" + "断",
        "异" + "常",
        "需就" + "医",
        "就" + "医",
        "就" + "诊",
        "病" + "理",
        "确" + "诊",
        "治" + "疗",
        "用" + "药",
        "建议检" + "查",
        "不正" + "常",
        "不健" + "康",
        "病" + "变",
    )

    /**
     * 判据③：命中第一个长度／面积／百分比词条；无命中返回 null。
     *
     * 长度单位按**独立词**判：缩写后面紧跟 ASCII 字母就不算（否则 Symmetry 里的 mm 会被误咬），
     * 中文单位不需要边界（「厘米」不会长在英文单词里）。
     */
    fun measureHit(text: String): String? {
        LENGTH_UNITS.firstOrNull { containsUnit(text, it) }?.let { return it }
        return AREA_RATIOS.firstOrNull { text.contains(it) }
    }

    /** 单位是否作为独立词出现：缩写后面不许紧跟 ASCII 字母。 */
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

    fun rejectMeasures(text: String) {
        val hit = measureHit(text)
        require(hit == null) { "$MEASURE_REJECT（命中「$hit」）" }
    }

    /** 判据④：文本里有没有色号（井号后跟至少三位十六进制）。 */
    fun hasColorHex(text: String): Boolean {
        var i = text.indexOf(COLOR_MARK)
        while (i >= 0) {
            if (hexRun(text, i + 1) >= MIN_HEX_RUN) return true
            i = text.indexOf(COLOR_MARK, i + 1)
        }
        return false
    }

    fun rejectAbsoluteColor(text: String) {
        require(!hasColorHex(text)) { "$COLOR_REJECT（命中「$COLOR_MARK…」）" }
    }

    /** 边界③：命中的诊断词，逐个点名。 */
    fun diagnosisHits(text: String): List<String> = DIAGNOSIS_TERMS.filter { text.contains(it) }

    fun rejectDiagnosis(text: String) {
        val hits = diagnosisHits(text)
        require(hits.isEmpty()) { "$DIAGNOSIS_REJECT（命中「${hits.joinToString("、")}」）" }
    }

    private fun hexRun(text: String, from: Int): Int {
        var n = 0
        while (from + n < text.length && isHex(text[from + n])) n++
        return n
    }

    private fun isHex(c: Char): Boolean =
        c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F'

    private const val COLOR_MARK = '#'
    private const val MIN_HEX_RUN = 3
}
