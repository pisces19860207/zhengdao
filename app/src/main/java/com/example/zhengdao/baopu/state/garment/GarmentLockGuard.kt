// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百二十九批 · 文本闸门：动作事件／外力下滑／连续动作／过渡写法／体位评价。
// 词表拼接写，免得源码门禁扫到自己的黑名单就自咬（沿用 805／926／928 做法）。
// 只认字面命中，不做语义扩展；不评价体位与表演方式。
package com.example.zhengdao.baopu.state.garment

internal object GarmentLockGuard {

    /** 看得见的动作：拽、褪、蹬、解及同类。只认这些才叫「挂了动作事件」。 */
    private val ACTION_TERMS: List<String> = listOf(
        "拽", "褪", "蹬", "解", "扒", "扯", "掀", "撩",
        "拉下", "解开", "蹬掉", "卷起", "扒下", "褪下",
    )

    /** 外力与随之写出的下滑：不做布料仿真，只有这两件同时出现才允许状态变动。 */
    private val FORCE_TERMS: List<String> = listOf(
        "往下一蹲", "一蹲", "蹲下", "塌下", "垮下", "挂到", "绊了",
    )

    private val SLIDE_TERMS: List<String> = listOf("滑到", "滑至", "滑落", "下滑")

    /** 连续动作：写了它才允许一步跨多档。 */
    private val CONTINUOUS_TERMS: List<String> = listOf(
        "三下两下", "一点一点", "一点点", "一层层", "一件件", "逐件", "慢慢", "接连",
    )

    /** 过渡腔：只有过渡词＋空泛变化，没有真动作。 */
    private val TRANSITION_TERMS: List<String> = listOf(
        "接着", "然后", "随后", "转眼", "突然", "不知怎么",
    )

    private val BARE_CHANGE_TERMS: List<String> = listOf(
        "就脱了", "就没了", "就光了", "脱光了", "没穿了",
    )

    /** K7：体位与方式的评价词。拼接构造，源码里不留整词。 */
    private val EVALUATION_TERMS: List<String> = listOf(
        "不" + "雅", "低" + "级", "下" + "流", "恶" + "心",
        "淫" + "秽", "羞" + "耻", "很" + "糟", "不" + "体" + "面",
        "做" + "作", "浮" + "夸",
    )

    /** K7：给体位/方式设限也算评价。 */
    private val POSTURE_LIMIT_TERMS: List<String> = listOf(
        "不能坐", "只能站", "必须躺", "不许侧", "不能躺", "必须站", "不许坐",
    )

    fun actionHit(text: String): String? = ACTION_TERMS.firstOrNull { text.contains(it) }

    fun forceHit(text: String): String? = FORCE_TERMS.firstOrNull { text.contains(it) }

    fun slideHit(text: String): String? = SLIDE_TERMS.firstOrNull { text.contains(it) }

    fun continuousHit(text: String): String? = CONTINUOUS_TERMS.firstOrNull { text.contains(it) }

    fun evaluationHit(text: String): String? = EVALUATION_TERMS.firstOrNull { text.contains(it) }

    fun postureLimitHit(text: String): String? = POSTURE_LIMIT_TERMS.firstOrNull { text.contains(it) }

    /** 外力＋写出来的下滑，才允许「没有手部动作也变档」。 */
    fun writtenSlide(text: String): Boolean = forceHit(text) != null && slideHit(text) != null

    /** 只有过渡词带过、无实动作、无连续动作：给提示，不判红。 */
    fun transitionOnly(text: String): Boolean {
        if (TRANSITION_TERMS.none { text.contains(it) }) return false
        if (actionHit(text) != null || continuousHit(text) != null) return false
        return BARE_CHANGE_TERMS.any { text.contains(it) }
    }
}
