// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百三十批（P0 契约扩展）· 可解释边界：拍↔时间参照、数值禁用、量级守卫。
//
// 我们不声称什么：
// ① 不声称连续物理量。
// ② 不声称热传递方程。
// ③ 不声称实测校准。
// ④ 固定步数不代表真实时间；方向合理不代表数值准确。
// ⑤ 所有档位是 ○ 工程假设，待实测/校准（校准若无数据来源，就长期保持 ○）；环境装配只接 657 的档，不接完整场景（836 未派）。
package com.example.zhengdao.baopu.state.thermo

/**
 * “我们不声称什么”的机读清单：与文件头和交付 docs 逐字一致，缺一条即由源码门禁判红。
 */
internal object NoClaimBoundary {
    val STATEMENTS: List<String> = listOf(
        "不声称连续物理量",
        "不声称热传递方程",
        "不声称实测校准",
        "固定步数不代表真实时间；方向合理不代表数值准确",
        "所有档位是 ○ 工程假设，待实测/校准（校准若无数据来源，就长期保持 ○）；环境装配只接 657 的档，不接完整场景（836 未派）",
    )

    /** 返回缺失的声明原文；空列表才允许交付。 */
    fun missing(text: String): List<String> = STATEMENTS.filter { it !in text }
}

/**
 * 拍↔时间参照：只作叙事参照（○ 工程假设）。
 * 一拍 ≈ 一个动作节拍（数秒级），不给精确秒数；禁止把 steps/拍数直接换算成秒或分钟。
 */
internal object BeatReference {
    const val DEFINITION = "一拍≈一个动作节拍（数秒级）"

    private val BEAT_EQUALS_TIME =
        Regex("(?:\\d+|[零一二三四五六七八九十两]+)\\s*(?:拍|步|steps?)\\s*(?:=|＝|等于|就是)\\s*(?:\\d+|[零一二三四五六七八九十两]+)\\s*(?:秒|分钟)")
    private val STEPS_TO_TIME = Regex("(?i)(?:steps?|步数?).{0,10}(?:秒|分钟|seconds?)")
    private val TIME_TO_STEPS = Regex("(?i)(?:秒|分钟|seconds?).{0,10}(?:steps?|步数?)")

    /** 叙事描述：只写拍与“动作节拍”，不输出时间换算。 */
    fun describe(beats: Int): String {
        require(beats >= ThermoModelConfig.INDEX_MIN) { "拍数不能为负" }
        return "$beats 拍（动作节拍，不是精确时间）"
    }

    /** 禁用换算扫描：代码/文档/示例里出现拍↔秒或 steps↔秒的等式即命中。 */
    fun violations(text: String): List<String> {
        val hits = ArrayList<String>()
        BEAT_EQUALS_TIME.findAll(text).forEach { hits.add(it.value) }
        STEPS_TO_TIME.findAll(text).forEach { hits.add(it.value) }
        TIME_TO_STEPS.findAll(text).forEach { hits.add(it.value) }
        return hits
    }
}

/**
 * 数值禁用清单（只管外层）：输出/日志不得出现物理单位、秒/分钟、小数读数或“温度”字样；
 * 只许 0–3 档与方向。内层定点与 deltaTime 不在此列。
 */
internal object NumericalBan {
    const val CODE = "E-NUMERICAL-LEAK"

    private val UNIT_TOKENS = listOf(
        "℃", "°C", "焦耳", "瓦", "毫升", "ml", "秒", "分钟", "小时", "温度",
    )
    private val DECIMAL = Regex("\\d+\\.\\d+")
    private val STANDALONE_K = Regex("(?<![A-Za-z])K(?![A-Za-z])")
    private val ANY_ML = Regex("(?i)(?<![A-Za-z])ml(?![A-Za-z])")

    /** 命中的禁用词/读数；空列表才允许作为对外输出。 */
    fun hits(text: String): List<String> {
        val found = ArrayList<String>()
        UNIT_TOKENS.filter { it in text }.forEach { found.add(it) }
        if (DECIMAL.containsMatchIn(text)) found.add("小数读数")
        if (STANDALONE_K.containsMatchIn(text)) found.add("K")
        if (ANY_ML.containsMatchIn(text)) found.add("ml")
        return found.distinct()
    }

    fun issues(text: String): List<String> = hits(text).map { "$CODE:命中「$it」" }
}

/** 显著事件：出现其中之一才允许量级跳变（>2 档）。 */
internal enum class SignificantEvent(val label: String) {
    IMMERSION("浸水"),
    STRONG_SUN("暴晒"),
    LONG_EXPOSURE("长时间暴露"),
}

/** 一维输入/输出档差记录：只含档位，不含连续量。 */
internal data class GradeChange(
    val dim: OutDim,
    val from: Int,
    val to: Int,
) {
    init {
        require(from in ThermoModelConfig.GRADE_MIN..ThermoModelConfig.GRADE_MAX) { "输入档越界" }
        require(to in ThermoModelConfig.GRADE_MIN..ThermoModelConfig.GRADE_MAX) { "输出档越界" }
    }
}

/**
 * 量级守卫：输入档与输出档相差 >2 档时，必须有显著事件（浸水/暴晒/长时间暴露），
 * 否则红；有事件才放行。不是精度判断，只防“一拍离谱跳档”。
 */
internal object MagnitudeGuard {
    const val CODE = "E-MAGNITUDE-JUMP"

    fun check(changes: List<GradeChange>, events: Set<SignificantEvent>): List<String> {
        if (events.isNotEmpty()) return emptyList()
        return changes
            .filter { kotlin.math.abs(it.to - it.from) > ThermoModelConfig.MAX_MAGNITUDE_JUMP }
            .map { "$CODE:${it.dim.label}由${it.from}档跳到${it.to}档 缺显著事件" }
    }

    /** 对快照的湿膜输入档（658 出汗档）与输出档做量级检查。 */
    fun checkSnapshot(
        input: ThermoInput,
        snapshot: StateSnapshot,
        events: Set<SignificantEvent>,
    ): List<String> {
        val baseline = input.sweatGrade.coerceIn(
            ThermoModelConfig.GRADE_MIN,
            ThermoModelConfig.GRADE_MAX,
        )
        val change = GradeChange(OutDim.WET_FILM, baseline, snapshot.wetFilm.grade)
        return check(listOf(change), events)
    }
}
