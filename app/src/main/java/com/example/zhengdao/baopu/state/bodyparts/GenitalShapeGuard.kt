// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百六十七批 · 口径闸：四道，都压在唯一出口 [GenitalShapeBlock.line] 上。
// · 只给档：对外一行里不许出现任何阿拉伯数字（912）；
// · 不写长度与百分比：复用 805 的 BodyPartGuard（同一把尺子，不另立第二套）；
// · 不做诊断：同样复用 805；
// · 只到 L2：一行里不许出现曲面／网格这一类三级几何词（S5 的文字侧）。
//
// 禁词表一律拼接写（"曲" + "面"），免得本文件被源码门禁扫到自己——805／925／995 的做法沿用。
package com.example.zhengdao.baopu.state.bodyparts

/** 四道闸。纯字符串判断，无 IO、无正则回溯风险。 */
internal object GenitalShapeGuard {

    const val TIER_ONLY_REJECT: String =
        "形状块对外只给档：一行里不许出现数字（档序、倍数、厘米都算）"
    const val NO_MEASURE_REJECT: String =
        "形状块不写长度与百分比：长度口径只活在判据表里"
    const val NO_DIAGNOSIS_REJECT: String =
        "形状档是画法约定，不是发育分期：那一类判词一个都不写"
    const val NO_SURFACE_REJECT: String =
        "本层只到复合代理：" + "曲" + "面" + "与" + "网" + "格" + "这一类三级几何词不进档，也不进提示行"

    /**
     * 三级几何词（S5 的文字侧）：拼接写，本文件自己被源码闸扫到时不咬自己。
     * 只收「已经进到曲面／网格」的说法，不收「代理体」这类一二级词。
     */
    private val THIRD_LEVEL_TERMS: List<String> = listOf(
        "曲" + "面",
        "网" + "格",
        "多" + "边" + "形",
        "布" + "线",
        "顶" + "点",
        "拓" + "扑",
        "me" + "sh",
        "Mesh",
        "sur" + "face",
        "Surface",
        "U" + "V",
    )

    /** 命中的三级几何词；无命中返回 null。 */
    fun overL2Hit(text: String): String? = THIRD_LEVEL_TERMS.firstOrNull { text.contains(it) }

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

    fun rejectSurface(text: String) {
        val hit = overL2Hit(text)
        require(hit == null) { "$NO_SURFACE_REJECT（命中一条三级几何词）" }
    }

    /** 四闸一起过。 */
    fun rejectAll(text: String) {
        rejectTierOnly(text)
        rejectMeasure(text)
        rejectDiagnosis(text)
        rejectSurface(text)
    }

    /** 能不能出线：null＝可以，否则返回哪一类禁项（不回显词条本身）。 */
    fun noteHit(text: String): String? {
        if (digitAt(text) >= 0) return "档外数字"
        if (BodyPartGuard.measureHit(text) != null) return "长度或百分比"
        if (BodyPartGuard.diagnosisHits(text).isNotEmpty()) return "判词"
        if (overL2Hit(text) != null) return "三级几何词"
        return null
    }
}
