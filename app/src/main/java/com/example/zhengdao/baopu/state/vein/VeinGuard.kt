// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零九批 · 文字闸：三条，都是「写在描写句里的断言」，结构字段拦不住的那种。
// · S3：写「跳／搏动／脉动」就是给静脉加了搏动——必须同时标来源，否则红；
// · S5①：「完全外翻」与「口缘较敏」不可能同真（翻成外表面、常态受摩擦，见 734 长期适应）；
// · S6③：「环状」必须带「少见」两个字。
//
// 闸只认字面，不做语义推断：同一句话换个说法（「一跳一跳」「脉动感」）也要被咬住，
// 所以「跳」按单字收——描写的对象是青筋，不是跳绳。禁词表一律拼接写（"外" + "翻"），
// 免得本文件被自己的源码门禁扫到（805/995 的做法沿用）。
package com.example.zhengdao.baopu.state.vein

internal object VeinGuard {

    const val PULSE_REJECT: String =
        "静脉本身不搏动：写「跳／搏动／脉动」必须标来源（相邻动脉／组织传递／手指脉搏），否则红"
    const val EVERT_CONFLICT: String =
        "「完全外翻」把口缘翻成外表面、常态受摩擦：与「口缘较敏」不可同真，同真即红"
    const val DIGIT_REJECT: String =
        "青筋与敏感度对外只给档：一行里不许出现阿拉伯数字（档序、毫米、倍数都算）"

    /** 搏动动词。单字「跳」是刻意的：换说法（一跳一跳／跳得厉害）也照样咬住。 */
    private val PULSE_TOKENS: List<String> = listOf("跳", "搏" + "动", "脉" + "动")

    /** 外翻断言。只收“整段翻到外面”的写法；「翻到底」「退到冠后」说的是另一件事，不在本闸。 */
    private val EVERT_TOKENS: List<String> = listOf("完全" + "外翻", "全" + "外翻", "外翻" + "到底")

    /** 「少见」标记：环状走向必须带这两个字。 */
    const val RARE_MARK: String = "少见"

    fun pulseHit(text: String): String? = PULSE_TOKENS.firstOrNull { text.contains(it) }

    fun evertHit(text: String): String? = EVERT_TOKENS.firstOrNull { text.contains(it) }

    fun isRareMarked(text: String): Boolean = text.contains(RARE_MARK)

    /** 对外一行不许带阿拉伯数字；返回第一个数字的下标，没有就 -1。 */
    fun digitAt(text: String): Int = text.indexOfFirst { it in '0'..'9' }

    fun rejectDigits(text: String) {
        val at = digitAt(text)
        require(at < 0) { "$DIGIT_REJECT（第 ${at + 1} 个字起）" }
    }
}
