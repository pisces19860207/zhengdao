// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百五十批 · 931 用户画像的真实表达采集（自述 / 回话 → UserExpression）。
//
// 由来（ChatGPT 12-21 审计）：`UserValuesSource.record()` 的调用只有测试；
// `WorldModel.userValues()` / `SimStep.userValuesLine()` 只是读——从真实用户表达到
// 画像落盘之间缺一条生产链。本件只做**从用户亲口说的话里**抽取显式表达：
//   · 只认 [UtteranceSpeaker.USER]（assistant / 模型推断在类型与入口处就被拒）；
//   · 只认自述（SELF_REPORT）与回话（REPLY）两档来源，枚举之外造不出来；
//   · 每条必须带原话引用（quote 取用户原句里的连续子串，不补字、不改写）；
//   · 档位只从用户原话里的**显式措辞**取（最看重=3 / 看重=2 / 不看重=1，或「家庭 3」式显式数字）；
//     没有显式措辞就一条都不抽（不猜、不补默认档、不从别处凑）。
//
// 八轴缺一 ⇒ 落盘可只有已说出的那几轴，但 [com.example.zhengdao.baopu.state.profile.UserValues]
// 构造要求八轴齐全 ⇒ 读侧仍是 absent（1430 口径原样保留，本件不改 931 语义）。
//
// 零 Android / 零 IO / 零时钟：atMs 由调用方按真实消息时刻传入。
package com.example.zhengdao.baopu.userprofile

import com.example.zhengdao.baopu.state.profile.UserValueAxis

/** 说话人：只有用户本人算真实表达；其余来源一律拒收（R2）。 */
internal enum class UtteranceSpeaker {
    USER,
    ASSISTANT,
    MODEL,
}

/**
 * 一条用户实际说出的话。
 *
 * @param speaker 说话人（非 [UtteranceSpeaker.USER] ⇒ 抽取恒空）
 * @param source 自述或回话（枚举只有两档）
 * @param text 用户原话正文
 * @param atMs 这条消息的真实时刻（不取当前时钟）
 * @param question 回话时对应的上一句问话（只用来定位轴，原话引用仍取用户这侧）
 */
internal data class UserUtterance(
    val speaker: UtteranceSpeaker,
    val source: ExpressionSource,
    val text: String,
    val atMs: Long,
    val question: String = "",
)

/** 931 画像真实表达抽取器：用户原话 → 显式八轴表达；没有显式表达就不抽。 */
internal object UserValuesIntake {

    /** 八轴的用户口语关键词（只用于定位轴，不代替原话）。 */
    private val KEYWORDS: Map<UserValueAxis, List<String>> = linkedMapOf(
        UserValueAxis.FAMILY to listOf("家庭", "家人", "家里"),
        UserValueAxis.CAREER to listOf("事业", "工作", "职业"),
        UserValueAxis.FREEDOM to listOf("自由", "无拘无束"),
        UserValueAxis.SECURITY to listOf("安稳", "安全感", "稳定"),
        UserValueAxis.INTIMACY to listOf("亲密", "感情", "伴侣"),
        UserValueAxis.FACE to listOf("面子", "脸面", "体面"),
        UserValueAxis.MONEY to listOf("金钱", "收入", "财富", "钱"),
        UserValueAxis.FAITH to listOf("信念", "信仰", "原则"),
    )

    /** 高（3）：原话里明确的最高级措辞。 */
    private val HIGH_CUES = listOf(
        "最看重", "最重视", "最重要", "第一位", "排第一", "第一重要",
        "首位", "首要", "至高", "不能没有", "离不开", "命根子", "比什么都重要",
    )

    /** 低（1）：原话里明确的否定/看淡措辞（先判，避免「不看重」被「看重」吃掉）。 */
    private val LOW_CUES = listOf(
        "不看重", "不重视", "不在乎", "不在意", "不重要", "无所谓",
        "看淡", "可有可无", "不需要",
    )

    /** 中（2）：原话里明确的肯定措辞（不夹取、不抬档）。 */
    private val MID_CUES = listOf("看重", "重视", "在意", "在乎", "重要", "讲究")

    private val CLAUSE_DELIMS = charArrayOf('。', '！', '？', '!', '?', '；', ';', '\n', '，', ',')

    /** 只认自述与回话两档来源（枚举外来源即便以后扩了也不收）。 */
    private val ALLOWED_SOURCES = setOf(ExpressionSource.SELF_REPORT, ExpressionSource.REPLY)

    /** 原话里出现了哪些价值观轴（只看关键词；不等同于抽取成功）。 */
    fun axesIn(text: String): List<UserValueAxis> {
        if (text.isBlank()) return emptyList()
        return UserValueAxis.entries.filter { axis -> keywordsOf(axis).any { text.contains(it) } }
    }

    /**
     * 从一条用户表达抽取显式表达列表。
     *
     * 非用户来源（R2）、空话、无时刻、无显式档位措辞 ⇒ 空列表（不抽、不凑）。
     * 每条返回的 quote 都是 [utterance.text] 的连续子串（原话引用）。
     */
    fun extract(utterance: UserUtterance): List<UserExpression> {
        if (!acceptable(utterance)) return emptyList()
        val replyAxes = replyAxesOf(utterance)
        val out = LinkedHashMap<String, UserExpression>()
        for (clause in clausesOf(utterance.text)) {
            val trimmed = clause.trim()
            if (trimmed.isEmpty()) continue
            val numeric = numericOf(trimmed, utterance)
            if (numeric != null) {
                out.putIfAbsent(keyOf(numeric), numeric)
                continue
            }
            val axes = axesFor(trimmed, replyAxes)
            val level = levelOf(trimmed) ?: continue
            for (axis in axes) {
                val expr = UserExpression(axis, level, trimmed, utterance.source, utterance.atMs)
                out.putIfAbsent(keyOf(expr), expr)
            }
        }
        return out.values.toList()
    }

    /** 入口三道闸：只认用户本人、只认自述/回话、要有原话与真实时刻。 */
    private fun acceptable(utterance: UserUtterance): Boolean {
        if (utterance.speaker != UtteranceSpeaker.USER) return false
        if (utterance.source !in ALLOWED_SOURCES) return false
        return utterance.atMs > 0L && !utterance.text.isBlank()
    }

    /** 回话时问句里唯一的轴（仅用于用户这句没再重复轴名时定位）。 */
    private fun replyAxesOf(utterance: UserUtterance): List<UserValueAxis> =
        if (utterance.source == ExpressionSource.REPLY) axesIn(utterance.question) else emptyList()

    /** 本句提到的轴；本句没提且是回话时，退回问句里唯一那一个轴。 */
    private fun axesFor(clause: String, replyAxes: List<UserValueAxis>): List<UserValueAxis> {
        val own = axesIn(clause)
        if (own.isNotEmpty()) return own
        if (replyAxes.size == 1) return replyAxes
        return emptyList()
    }

    private fun keywordsOf(axis: UserValueAxis): List<String> = KEYWORDS[axis].orEmpty()

    /** 按标点切成原句片段（不重写原话，保证 quote 是原话连续子串）。 */
    private fun clausesOf(text: String): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        for (ch in text) {
            if (ch in CLAUSE_DELIMS) {
                if (sb.isNotEmpty()) {
                    out += sb.toString()
                    sb.clear()
                }
            } else {
                sb.append(ch)
            }
        }
        if (sb.isNotEmpty()) out += sb.toString()
        return out
    }

    /**
     * 显式数字式表达：「家庭 3」「家庭：3」「家庭3」——整句就是一个轴＋档位。
     * 句子夹带别的字（如「我工作3年」）不认，避免把普通叙述误读成档位。
     */
    private fun numericOf(clause: String, utterance: UserUtterance): UserExpression? {
        for ((axis, words) in KEYWORDS) {
            for (word in words) {
                val pattern = Regex("^" + Regex.escape(word) + "\\s*[:：]?\\s*([123])$")
                val level = pattern.matchEntire(clause)?.groupValues?.get(1)?.toIntOrNull() ?: continue
                return UserExpression(axis, level, clause, utterance.source, utterance.atMs)
            }
        }
        return null
    }

    /**
     * 从原话片段里取显式档位措辞：否定措辞＝1、最高级＝3、普通肯定＝2；都没有 ⇒ null。
     *
     * 前置否定（不是/并不/没有 + 措辞）不算显式档位，直接跳过该措辞（不替用户改口）。
     */
    private fun levelOf(clause: String): Int? {
        if (LOW_CUES.any { clause.contains(it) }) return 1
        val high = firstCueIndex(clause, HIGH_CUES)
        if (high != null && !negatedAt(clause, high)) return 3
        val mid = firstCueIndex(clause, MID_CUES)
        if (mid != null && !negatedAt(clause, mid) && !precededByBest(clause, mid)) return 2
        return null
    }

    private fun firstCueIndex(clause: String, cues: List<String>): Int? {
        for (cue in cues) {
            val idx = clause.indexOf(cue)
            if (idx >= 0) return idx
        }
        return null
    }

    /** 措辞前面紧跟否定词（不/没/别/非，或「不是/并不/没有」）⇒ 不算显式肯定。 */
    private fun negatedAt(clause: String, idx: Int): Boolean {
        if (idx <= 0) return false
        val before = clause.substring(0, idx).trimEnd()
        if (before.isEmpty()) return false
        if (before.last() in "不没别非") return true
        return before.endsWith("不是") || before.endsWith("并不") || before.endsWith("没有")
    }

    /** 中档措辞「重要」若前面是「最」（最高级）则不按中档记。 */
    private fun precededByBest(clause: String, idx: Int): Boolean =
        idx > 0 && clause[idx - 1] == '最'

    private fun keyOf(expr: UserExpression): String =
        "${expr.axis.name}|${expr.level}|${expr.source.name}|${expr.atMs}|${expr.quote}"
}
