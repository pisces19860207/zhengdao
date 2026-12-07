// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百零二批 · 角色卡生成器（纯函数）类型与两张入口表。
// 前置：1201 的卡 schema 未定（分支 feat/character-sheet 与 origin/main 0/0、树干净），
// 按派工单「未定则只做生成器纯函数部分」——本批不落盘、不接 UI、不产工具、零公开面。
//
// 三条结构纪律：
//   ① 顶层声明全 internal ⇒ 公开面零变化（硬规七，978 先例，无需登记入口覆盖账）；
//   ② 生成值只引用既有封闭档名：1222 起 AXIS_WORDS 经 AnchorFields.spec(axis.fieldId)
//      从 747 真源逐轴取回（一次真实引用，不再抄字面），本包一个新档都不造；
//   ③ 输出四态 sealed：拒绝／互斥／冲突两案／单卡——结构上造不出「折中半案」。
package com.example.zhengdao.baopu.state.cardgen

import com.example.zhengdao.baopu.state.anchor.AnchorFields

/** 生成授权。只有 [GRANTED] 能生成；无授权一律拒，绝不静默补全。 */
internal enum class GenAuthorization { GRANTED, NONE }

/** 活动习惯——互斥规则第三维（「从不锻炼」的机器落点）。 */
internal enum class Habit(val label: String) {
    LABOR("劳作"), TRAIN("训练"), SEDENTARY("久坐");
}

/**
 * 来源标注。逐字两态：generated(seed,version) / user。
 * 生成器只产出 [Generated]；[User] 供「用户手填」落卡时标注，本包不代为写入。
 */
internal sealed interface GenSource {
    data class Generated(val seed: Long, val version: String) : GenSource {
        fun tag(): String = "generated($seed,$version)"
    }
    data object User : GenSource {
        fun tag(): String = "user"
    }
}

internal enum class Axis(val fieldId: String) {
    FRAME("body.frame"), MUSCLE("body.muscle"), FAT("body.fat");
}

/** 既有封闭档名：1222 起不再抄字面，逐轴从 747 的 AnchorFields.spec 取回。
 *  Axis.fieldId 即 747 字段 id（body.frame／body.muscle／body.fat）；档表的唯一真相仍在 747。
 *  声明在 [BodyLevels] 之前，避免顶层 `val` 初始化顺序造成的 NPE。 */
internal val AXIS_WORDS: Map<Axis, List<String>> =
    Axis.entries.associateWith { axis -> AnchorFields.spec(axis.fieldId).words }

/** 三轴档序：值即 [AXIS_WORDS] 的下标，不写绝对值、不写比率。 */
internal data class BodyLevels(val frame: Int, val muscle: Int, val fat: Int) {
    init {
        require(frame in AXIS_WORDS.getValue(Axis.FRAME).indices) { "骨架档序越界：$frame" }
        require(muscle in AXIS_WORDS.getValue(Axis.MUSCLE).indices) { "肌量档序越界：$muscle" }
        require(fat in AXIS_WORDS.getValue(Axis.FAT).indices) { "体脂档序越界：$fat" }
    }
}

/** 一轴修正：改哪档、改多少（档序 delta，可为负）。 */
internal data class AxisEdit(val axis: Axis, val delta: Int) {
    init {
        require(delta != 0) { "改档 delta 不许为 0（那是空修正）" }
    }
}

/** 入口 A：一条职业。体型倾向只给坐标，不 deciding；3 必现＋2 不应。 */
internal data class OccupationSpec(
    val id: String,
    val cn: String,
    val tendency: BodyLevels,
    val habit: Habit,
    val mustAppear: List<String>,
    val mustNot: List<String>,
) {
    init {
        require(id.isNotBlank() && cn.isNotBlank()) { "职业 id／中文名不许空" }
        require(mustAppear.size == MUST_COUNT) { "$cn 必现特征须恰好 $MUST_COUNT 条，实为 ${mustAppear.size}" }
        require(mustNot.size == NOT_COUNT) { "$cn 不应出现须恰好 $NOT_COUNT 条，实为 ${mustNot.size}" }
        require((mustAppear + mustNot).all { it.isNotBlank() }) { "$cn 特征文本不许空" }
        require((mustAppear.toSet().size == MUST_COUNT) && (mustNot.toSet().size == NOT_COUNT)) { "$cn 特征不许重复" }
    }

    companion object {
        const val MUST_COUNT = 3
        const val NOT_COUNT = 2
    }
}

/** 入口 B：一条形容词。每档写清「改哪几档」。 */
internal data class AdjectiveSpec(
    val id: String,
    val cn: String,
    val edits: List<AxisEdit>,
    val habit: Habit? = null,
) {
    init {
        require(id.isNotBlank() && cn.isNotBlank()) { "形容词 id／中文名不许空" }
        require(edits.isNotEmpty()) { "$cn 缺改档说明（每档须写改哪几档）" }
        require(edits.map { it.axis }.toSet().size == edits.size) { "$cn 同一轴不许改两次" }
    }
}

/** 一条互斥规则：命中即不产出（不满足 [test] 的组合才允许生成）。 */
internal data class MutexRule(val id: String, val why: String, val test: (BodyLevels, Habit) -> Boolean) {
    init {
        require(id.isNotBlank() && why.isNotBlank()) { "互斥规则 id／理由不许空" }
    }
}

/** 一张建议卡。字段值引用既有档名；[source] 逐字标注；不可变。 */
internal data class CardProposal(
    val seed: Long,
    val version: String,
    val source: GenSource,
    val values: Map<String, List<String>>,
    val mustAppear: List<String>,
    val mustNot: List<String>,
    val cause: String?,
    val habit: Habit,
    val caseTag: String = "main",
) {
    init {
        require(values.isNotEmpty()) { "建议卡不许无值" }
        require(source is GenSource.Generated && source.seed == seed && source.version == version) {
            "来源标注须与 seed/version 一致，不许张冠李戴"
        }
        values.forEach { (field, words) ->
            require(words.isNotEmpty()) { "字段 $field 不许空值" }
            val axis = Axis.entries.firstOrNull { it.fieldId == field }
            require(axis != null) { "字段 $field 不在本包三轴白名单内" }
            require(words.all { it in AXIS_WORDS.getValue(axis) }) { "字段 $field 出现表外档：$words" }
        }
    }

    /** 稳定快照：同卡逐字一致；字段按 Axis 声明序输出，不随 map 迭代序变。 */
    fun line(): String = buildString {
        append("src=").append((source as GenSource.Generated).tag())
        append("|case=").append(caseTag)
        Axis.entries.forEach { axis ->
            append('|').append(axis.fieldId).append('=').append(values.getValue(axis.fieldId).joinToString("+"))
        }
        append("|must=").append(mustAppear.joinToString("+"))
        append("|not=").append(mustNot.joinToString("+"))
        append("|cause=").append(cause ?: "absent")
    }
}

/** 生成结果四态。冲突出两案且两案各自独立，绝不合成折中档。 */
internal sealed interface GenOutcome {
    data class Refused(val reason: String) : GenOutcome
    data class Mutex(val rule: MutexRule) : GenOutcome
    data class TwoOptions(val occupationLed: CardProposal, val adjectiveLed: CardProposal, val why: String) : GenOutcome
    data class Single(val proposal: CardProposal) : GenOutcome
}

/** 三态判定，Severity 取最严。 */
internal enum class GenVerdict(val cn: String, val severity: Int) {
    PASS("通过", 0), HINT("提示", 1), RED("红", 2);

    companion object {
        fun worst(a: GenVerdict, b: GenVerdict): GenVerdict = if (a.severity >= b.severity) a else b
    }
}

/** 一条判据结论。code 逐字固定，供夹具断言「红在哪条判据上」。 */
internal data class GenFinding(val verdict: GenVerdict, val code: String, val why: String) {
    init {
        require(code.isNotBlank() && why.isNotBlank()) { "判据结论须带 code 与理由" }
    }

    fun line(): String = "[${verdict.cn}] $code：$why"
}
